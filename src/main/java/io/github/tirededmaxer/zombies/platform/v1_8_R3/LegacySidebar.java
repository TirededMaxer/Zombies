package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.presentation.SidebarLine;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.server.v1_8_R3.*;

/** Per-viewer private board projection. Only acknowledged packets advance its resource state. */
public final class LegacySidebar {
  public interface Sink {
    /** Must validate the current viewer/frame and acknowledge actual permitted transport. */
    boolean send(Packet<?> packet);
  }

  private static final int ROWS = 15;
  private final Thread owner = Thread.currentThread();
  private Sink sink;
  private final String objective;
  private final String[] teams = new String[ROWS], entries = new String[ROWS];
  private final SidebarLine[] acknowledged = new SidebarLine[ROWS];
  private final Integer[] scores = new Integer[ROWS];
  private boolean created, displayed, closing, closed, flushing;
  private boolean healthCreated, healthDisplayed;
  private final Map<String, Integer> health = new LinkedHashMap<>();
  private Map<String, Integer> desiredHealth;
  private Packet<?> offered;
  private Runnable offeredAck;
  private boolean oldWorldOffer;
  private ClientChunkTracker.Ticket oldOfferTicket, cleanupTicket;
  private String title;
  private long desiredRevision = -1;
  private String desiredTitle;
  private List<SidebarLine> desired = Collections.emptyList();

  /** Namespace must be reserved by the viewer resource registry before constructing this board. */
  public LegacySidebar(String namespace, Sink sink) {
    Checks.require(
        namespace != null && namespace.matches("[A-Za-z0-9_]{1,12}"),
        "Invalid private sidebar namespace");
    this.sink = Objects.requireNonNull(sink);
    objective = namespace;
    UUID stable = UUID.nameUUIDFromBytes(namespace.getBytes(StandardCharsets.UTF_8));
    String hash = String.format(Locale.ROOT, "%016x", stable.getMostSignificantBits());
    StringBuilder invisible = new StringBuilder();
    for (char c : hash.toCharArray()) invisible.append('§').append(c);
    for (int i = 0; i < ROWS; i++) {
      teams[i] = namespace + "_" + String.format(Locale.ROOT, "%02d", i);
      entries[i] = invisible.toString() + '§' + Integer.toHexString(i) + "§r";
    }
  }

  private void checkThread() {
    Checks.require(Thread.currentThread() == owner, "Sidebar off owner thread");
  }

  /** Immutable desired read view. Equal revisions must describe exactly the same board. */
  public boolean update(long revision, String title, List<String> lines) {
    checkThread();
    Checks.require(
        !flushing && !closing && !closed && revision >= 0 && revision >= desiredRevision,
        "Stale/closed sidebar update");
    Objects.requireNonNull(lines);
    Checks.require(lines.size() <= ROWS, "Too many sidebar rows");
    // Validate the whole batch before replacing desired state or sending any packet.
    LegacyPacketFactory.objective(
        objective, 0, title, IScoreboardCriteria.EnumScoreboardHealthDisplay.INTEGER);
    List<SidebarLine> compiled = new ArrayList<>();
    for (String line : lines) compiled.add(SidebarLine.split(line));
    if (revision == desiredRevision)
      Checks.require(
          title.equals(desiredTitle) && compiled.equals(desired), "Sidebar revision reused");
    desiredRevision = revision;
    desiredTitle = title;
    desired = Collections.unmodifiableList(compiled);
    return flush();
  }

  /** A separate objective in this same owned scoreboard epoch, displayed below real names. */
  public boolean health(Map<String, Integer> values) {
    checkThread();
    Checks.require(!closing && !closed && !flushing, "Closed/reentrant health display");
    for (Map.Entry<String, Integer> entry : values.entrySet()) {
      Checks.require(entry.getValue() >= 0, "Negative displayed health");
      LegacyPacketFactory.score(entry.getKey(), objective + "_hp", entry.getValue(),
          PacketPlayOutScoreboardScore.EnumScoreboardAction.CHANGE);
    }
    desiredHealth = new LinkedHashMap<>(values);
    return flush();
  }

  private boolean reconcileHealth() {
    if (desiredHealth == null) return true;
    String id = objective + "_hp";
    if (!healthCreated && !offer(LegacyPacketFactory.objective(id, 0, "§c♥",
        IScoreboardCriteria.EnumScoreboardHealthDisplay.INTEGER), () -> healthCreated = true)) return false;
    for (String name : new ArrayList<>(health.keySet())) {
      if (!desiredHealth.containsKey(name)
          && !offer(LegacyPacketFactory.score(name, id, 0,
              PacketPlayOutScoreboardScore.EnumScoreboardAction.REMOVE), () -> health.remove(name))) return false;
    }
    for (Map.Entry<String, Integer> entry : desiredHealth.entrySet()) {
      String name = entry.getKey();
      Integer value = entry.getValue();
      if (!value.equals(health.get(name))
          && !offer(LegacyPacketFactory.score(name, id, value,
              PacketPlayOutScoreboardScore.EnumScoreboardAction.CHANGE), () -> health.put(name, value))) return false;
    }
    return healthDisplayed || offer(LegacyPacketFactory.displayObjective(2, id), () -> healthDisplayed = true);
  }

  /** Retry from the first unacknowledged change; prior successful creates are never repeated. */
  public boolean flush() {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar send");
    flushing = true;
    try {
      return reconcile();
    } finally {
      flushing = false;
    }
  }

  private boolean reconcile() {
    if (closed) return true;
    if (!drain()) return false;
    if (closing) return clear();
    if (desiredRevision < 0) return true;
    for (int i = desired.size(); i < ROWS; i++) if (!removeRow(i)) return false;
    if (!created) {
      String captured = desiredTitle;
      if (!offer(
          LegacyPacketFactory.objective(
              objective, 0, captured, IScoreboardCriteria.EnumScoreboardHealthDisplay.INTEGER),
          () -> {
            created = true;
            title = captured;
          })) return false;
    } else if (!title.equals(desiredTitle)) {
      String captured = desiredTitle;
      if (!offer(
          LegacyPacketFactory.objective(
              objective, 2, captured, IScoreboardCriteria.EnumScoreboardHealthDisplay.INTEGER),
          () -> title = captured)) return false;
    }
    for (int i = 0; i < desired.size(); i++) {
      final int row = i;
      SidebarLine line = desired.get(i);
      if (!line.equals(acknowledged[i])) {
        if (!offer(
            LegacyPacketFactory.team(
                teams[i],
                acknowledged[i] == null ? 0 : 2,
                teams[i],
                line.prefix,
                line.suffix,
                ScoreboardTeamBase.EnumNameTagVisibility.NEVER,
                -1,
                0,
                Collections.singletonList(entries[i])),
            () -> acknowledged[row] = line)) return false;
      }
      int score = desired.size() - i;
      if (!Integer.valueOf(score).equals(scores[i])) {
        if (!offer(
            LegacyPacketFactory.score(
                entries[i],
                objective,
                score,
                PacketPlayOutScoreboardScore.EnumScoreboardAction.CHANGE),
            () -> scores[row] = score)) return false;
      }
    }
    if (!displayed) {
      if (!offer(LegacyPacketFactory.displayObjective(1, objective), () -> displayed = true))
        return false;
    }
    return reconcileHealth();
  }

  private boolean offer(Packet<?> packet, Runnable acknowledge) {
    Checks.require(offered == null, "Sidebar pending phase changed");
    offered = packet;
    offeredAck = acknowledge;
    oldWorldOffer = false;
    return drain();
  }

  private boolean drain() {
    if (offered == null) return true;
    if (oldWorldOffer || !sink.send(offered)) return false;
    offeredAck.run();
    offered = null;
    offeredAck = null;
    return true;
  }

  /** Called before replacing its world; only this offered receipt may still complete. */
  public void prepareHandoff() {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar detach");
    oldWorldOffer = offered != null;
  }

  public void prepareHandoff(ClientChunkTracker.Ticket source) {
    prepareHandoff();
    oldOfferTicket = oldWorldOffer ? Objects.requireNonNull(source) : null;
  }

  public boolean settlePrevious(
      BiFunction<ClientChunkTracker.Ticket, Packet<?>, LegacyCorpseProjection.Delivery> lookup) {
    checkThread();
    if (!oldWorldOffer) return true;
    Checks.require(oldOfferTicket != null, "Missing sidebar receipt origin");
    return settlePrevious(packet -> lookup.apply(oldOfferTicket, packet));
  }

  public boolean settlePrevious(Function<Packet<?>, LegacyCorpseProjection.Delivery> lookup) {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar receipt");
    if (!oldWorldOffer) return true;
    flushing = true;
    try {
      LegacyCorpseProjection.Delivery delivery = Objects.requireNonNull(lookup.apply(offered));
      if (delivery == LegacyCorpseProjection.Delivery.PENDING) return false;
      if (delivery == LegacyCorpseProjection.Delivery.DELIVERED) offeredAck.run();
      offered = null;
      offeredAck = null;
      oldWorldOffer = false;
      oldOfferTicket = null;
      return true;
    } finally {
      flushing = false;
    }
  }

  private boolean removeRow(int i) {
    if (scores[i] != null) {
      if (!offer(
          LegacyPacketFactory.score(
              entries[i], objective, 0, PacketPlayOutScoreboardScore.EnumScoreboardAction.REMOVE),
          () -> scores[i] = null)) return false;
    }
    if (acknowledged[i] != null) {
      if (!offer(
          LegacyPacketFactory.team(teams[i], 1, null, null, null, null, 0, 0, null),
          () -> acknowledged[i] = null)) return false;
    }
    return true;
  }

  public boolean close() {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar close");
    closing = true;
    return flush();
  }

  /** Scoreboards survive Respawn: continue owned cleanup on an explicitly guarded new frame. */
  public boolean closeWith(Sink currentFrame) {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar handoff");
    // Deleting the old objective clears its own display binding. A blind slot1 clear could
    // instead erase the new world's freshly installed private or external sidebar.
    displayed = false;
    Sink previous = sink;
    sink = Objects.requireNonNull(currentFrame);
    try {
      return close();
    } finally {
      sink = previous;
    }
  }

  /** A second world replacement must resolve the first cleanup frame's offered packet too. */
  public boolean closeWith(
      ClientChunkTracker.Ticket target,
      Sink sink,
      BiFunction<ClientChunkTracker.Ticket, Packet<?>, LegacyCorpseProjection.Delivery> lookup) {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar handoff");
    if (cleanupTicket != null && cleanupTicket != target && offered != null && !oldWorldOffer) {
      oldWorldOffer = true;
      oldOfferTicket = cleanupTicket;
    }
    if (!settlePrevious(lookup)) return false;
    cleanupTicket = Objects.requireNonNull(target);
    return closeWith(sink);
  }

  private boolean clear() {
    if (displayed) {
      if (!offer(LegacyPacketFactory.displayObjective(1, ""), () -> displayed = false))
        return false;
    }
    for (int i = 0; i < ROWS; i++) if (!removeRow(i)) return false;
    if (created) {
      if (!offer(LegacyPacketFactory.objective(objective, 1, null, null), () -> created = false))
        return false;
    }
    if (healthCreated) {
      if (!offer(LegacyPacketFactory.objective(objective + "_hp", 1, null, null),
          () -> { healthCreated = healthDisplayed = false; health.clear(); })) return false;
    }
    desiredHealth = null;
    closed = true;
    desired = Collections.emptyList();
    desiredTitle = null;
    title = null;
    return true;
  }

  /** Dead connection/world epoch: drop server bookkeeping, never send into a replacement world. */
  public void abandon() {
    checkThread();
    Checks.require(!flushing, "Reentrant sidebar abandon");
    offered = null;
    offeredAck = null;
    oldWorldOffer = false;
    oldOfferTicket = cleanupTicket = null;
    Arrays.fill(acknowledged, null);
    Arrays.fill(scores, null);
    created = displayed = healthCreated = healthDisplayed = false;
    health.clear();
    desiredHealth = null;
    closing = closed = true;
    desired = Collections.emptyList();
    desiredTitle = title = null;
  }

  public boolean closed() {
    checkThread();
    return closed;
  }
}

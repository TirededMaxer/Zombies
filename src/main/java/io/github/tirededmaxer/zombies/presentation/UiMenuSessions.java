package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import java.util.*;
import java.util.function.Predicate;

/**
 * Server-issued holder/nonce/revision registry. A valid-looking item alone authorizes no action.
 */
public final class UiMenuSessions {
  public static final class Intent {
    public final UUID request;
    public final long sequence;
    public final UiRenderer.Menu menu;
    public final UiRenderer.Action action;

    private Intent(UUID request, long sequence, UiRenderer.Menu menu, UiRenderer.Action action) {
      this.request = request;
      this.sequence = sequence;
      this.menu = menu;
      this.action = action;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Predicate<LegacyPacketSender.Frame> current;
  private final Map<UUID, UiRenderer.Menu> menus = new HashMap<>();
  private final java.util.function.LongSupplier nextSequence;
  private final Map<UUID, Set<UUID>> usedNonces = new HashMap<>();
  private final Map<UUID, Long> nonceConnections = new HashMap<>();
  private long sequence;

  public UiMenuSessions(
      Predicate<LegacyPacketSender.Frame> current, java.util.function.LongSupplier nextSequence) {
    this.current = Objects.requireNonNull(current);
    this.nextSequence = Objects.requireNonNull(nextSequence);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Menu registry off owner thread");
  }

  public void open(UiRenderer.Menu menu) {
    primary();
    Objects.requireNonNull(menu);
    Checks.require(current.test(menu.frame), "Expired menu frame");
    Long connection = nonceConnections.get(menu.frame.viewer);
    Checks.require(
        connection == null || menu.frame.connection >= connection, "Old menu connection");
    if (connection == null || connection != menu.frame.connection) {
      nonceConnections.put(menu.frame.viewer, menu.frame.connection);
      usedNonces.put(menu.frame.viewer, new HashSet<>());
    }
    Checks.require(usedNonces.get(menu.frame.viewer).add(menu.nonce), "Reused menu open nonce");
    menus.put(menu.frame.viewer, menu);
  }

  public boolean refresh(UiRenderer.Menu menu) {
    primary();
    UiRenderer.Menu old = menus.get(menu.frame.viewer);
    if (old == null
        || !old.frame.equals(menu.frame)
        || !old.nonce.equals(menu.nonce)
        || !current.test(menu.frame)) return false;
    Checks.require(
        old.type == menu.type && Objects.equals(old.interaction,menu.interaction)
            && menu.revision > old.revision,
        "Invalid menu refresh revision/type");
    menus.put(menu.frame.viewer, menu);
    return true;
  }

  public boolean close(LegacyPacketSender.Frame frame, UUID nonce) {
    primary();
    UiRenderer.Menu old = menus.get(frame.viewer);
    if (old == null || !old.frame.equals(frame) || !old.nonce.equals(nonce)) return false;
    menus.remove(frame.viewer);
    return true;
  }

  public boolean current(UiRenderer.Menu menu) {
    primary();
    return menus.get(menu.frame.viewer) == menu && current.test(menu.frame);
  }

  public boolean matchesOpen(LegacyPacketSender.Frame frame, UUID nonce) {
    primary();
    UiRenderer.Menu menu = menus.get(frame.viewer);
    return menu != null
        && menu.frame.equals(frame)
        && menu.nonce.equals(nonce)
        && current.test(frame);
  }

  /** Caller cancels every vanilla move first; only normal left/right top clicks call this. */
  public Optional<Intent> click(
      LegacyPacketSender.Frame frame, UUID nonce, long revision, int rawSlot) {
    primary();
    UiRenderer.Menu menu = menus.get(frame.viewer);
    if (menu == null
        || !menu.frame.equals(frame)
        || !menu.nonce.equals(nonce)
        || menu.revision != revision
        || !current.test(frame)
        || rawSlot < 0
        || rawSlot >= menu.contents.size()) return Optional.empty();
    UiRenderer.Action action = menu.actions.get(rawSlot);
    if (action == null) return Optional.empty();
    long next = nextSequence.getAsLong();
    Checks.require(next > sequence, "Menu input sequence is not globally increasing");
    sequence = next;
    return Optional.of(new Intent(UUID.randomUUID(), sequence, menu, action));
  }

  public void disconnected(UUID viewer, long connection) {
    primary();
    UiRenderer.Menu old = menus.get(viewer);
    if (old != null && old.frame.connection == connection) menus.remove(viewer);
    if (Objects.equals(nonceConnections.get(viewer), connection)) {
      usedNonces.remove(viewer);
      nonceConnections.remove(viewer);
    }
  }
}

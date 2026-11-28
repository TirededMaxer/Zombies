package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.Packet;

/** Native HUD adapter. Frame bindings and the shared output remain owned by the arena factory. */
public final class LegacyHudPort implements ArenaHudScene.Port {
  public interface Bindings {
    boolean current(LegacyPacketSender.Frame frame);

    ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame);

    LegacyViewerResources resources(ClientChunkTracker.Ticket ticket);

    String locale(LegacyPacketSender.Frame frame);

    TextCatalog.Value displayName(PlayerSession player);

    boolean repairing(PlayerSession player);

    long kills(UUID player);

    String region(PlayerSession player);

    int childAlive();

    int queuedChildren();

    void failed(LegacyPacketSender.Frame frame, Throwable error);
  }

  private static final class Entry {
    final ArenaHudScene.Emission emission;
    final ClientChunkTracker.Ticket ticket;
    final List<Packet<?>> packets;
    int cursor;
    Packet<?> pending;
    boolean faulted;

    Entry(ArenaHudScene.Emission emission, ClientChunkTracker.Ticket ticket) {
      this.emission = emission;
      this.ticket = ticket;
      packets = packets(emission);
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProtocolPacketOutput output;
  private final Bindings bindings;
  private final Map<ArenaHudScene.Emission, Entry> active = new IdentityHashMap<>();
  private final List<Entry> retired = new ArrayList<>();

  public LegacyHudPort(ProtocolPacketOutput output, Bindings bindings) {
    this.output = Objects.requireNonNull(output);
    this.bindings = Objects.requireNonNull(bindings);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && org.bukkit.Bukkit.isPrimaryThread(),
        "Native HUD off server owner");
  }

  /** Standalone native data factory; no server/world/player/ProtocolLib initialization. */
  public static List<Packet<?>> packets(ArenaHudScene.Emission emission) {
    switch (emission.kind) {
      case TITLE:
        return LegacyPacketFactory.title(
            emission.text, emission.subtitle, emission.fadeIn, emission.stay, emission.fadeOut);
      case CHAT:
        return Collections.singletonList(LegacyPacketFactory.chat(emission.text, 0));
      case ACTIONBAR:
        return Collections.singletonList(LegacyPacketFactory.chat(emission.text, 2));
      default:
        throw new IllegalArgumentException("Unknown HUD kind");
    }
  }

  private ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame) {
    ClientChunkTracker.Ticket ticket = bindings.ticket(frame);
    return ticket != null && ticket.frame.equals(frame) && output.current(ticket) ? ticket : null;
  }

  @Override
  public boolean current(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.current(frame) && ticket(frame) != null;
  }

  @Override
  public String locale(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.locale(frame);
  }

  @Override
  public TextCatalog.Value displayName(PlayerSession player) {
    primary();
    return bindings.displayName(player);
  }

  @Override
  public boolean repairing(PlayerSession player) {
    primary();
    return bindings.repairing(player);
  }

  @Override
  public long kills(UUID player) {
    primary();
    return bindings.kills(player);
  }

  @Override
  public String region(PlayerSession player) {
    primary();
    return bindings.region(player);
  }

  @Override
  public int childAlive() {
    primary();
    return bindings.childAlive();
  }

  @Override
  public int queuedChildren() {
    primary();
    return bindings.queuedChildren();
  }

  @Override
  public void failed(LegacyPacketSender.Frame frame, Throwable error) {
    primary();
    bindings.failed(frame, error);
  }

  @Override
  public boolean sidebar(HudRenderer.View view) {
    primary();
    if (!current(view.frame)) return false;
    ClientChunkTracker.Ticket ticket = ticket(view.frame);
    LegacyViewerResources resources = bindings.resources(ticket);
    Checks.require(resources != null && resources.scope() == ticket, "Foreign HUD resource owner");
    return resources.sidebar(view.serviceTick, view.title, view.lines);
  }

  @Override
  public boolean send(ArenaHudScene.Emission emission) {
    primary();
    if (!current(emission.frame)) return false;
    tick();
    for (Entry old : retired)
      if (old.emission.frame.viewer.equals(emission.frame.viewer)
          && old.emission.frame.connection == emission.frame.connection) return false;
    Entry entry = active.get(emission);
    if (entry == null) {
      entry = new Entry(emission, Objects.requireNonNull(ticket(emission.frame)));
      active.put(emission, entry);
    }
    Checks.require(entry.ticket == ticket(emission.frame), "HUD scope changed under offer");
    while (entry.cursor < entry.packets.size()) {
      entry.pending = entry.packets.get(entry.cursor);
      if (!output.event(entry.ticket, "hud/" + emission.id + "/" + entry.cursor, entry.pending))
        return false;
      entry.pending = null;
      entry.cursor++;
    }
    active.remove(emission);
    return true;
  }

  @Override
  public void retire(ArenaHudScene.Emission emission) {
    primary();
    Entry entry = active.remove(emission);
    if (entry != null && entry.pending != null) retired.add(entry);
    tick();
  }

  /** Read-only settlement, including a superseded title on a still-current connection. */
  public void tick() {
    primary();
    for (Iterator<Entry> it = retired.iterator(); it.hasNext(); ) {
      Entry e = it.next();
      if (e.faulted) continue;
      try {
        output.cancelBeforeEncoding(e.ticket, e.pending);
        if (output.delivery(e.ticket, e.pending) != LegacyCorpseProjection.Delivery.PENDING)
          it.remove();
      } catch (RuntimeException failure) {
        e.faulted = true;
        bindings.failed(e.emission.frame, failure);
      }
    }
  }

  /** Call before the shared output clears receipts on a genuine disconnect. */
  public void disconnected(UUID viewer, long connection) {
    primary();
    active
        .entrySet()
        .removeIf(
            e ->
                e.getKey().frame.viewer.equals(viewer)
                    && e.getKey().frame.connection == connection);
    retired.removeIf(
        e -> e.emission.frame.viewer.equals(viewer) && e.emission.frame.connection == connection);
  }

  public boolean fullyReleased() {
    primary();
    return active.isEmpty() && retired.isEmpty();
  }

  public boolean released(LegacyPacketSender.Frame frame) {
    primary();
    for (ArenaHudScene.Emission e : active.keySet()) if (e.frame.equals(frame)) return false;
    for (Entry e : retired) if (e.emission.frame.equals(frame)) return false;
    return true;
  }
}

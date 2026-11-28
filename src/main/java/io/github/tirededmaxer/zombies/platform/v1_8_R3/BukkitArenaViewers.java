package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.*;
import com.comphenix.protocol.events.*;
import com.comphenix.protocol.wrappers.EnumWrappers;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Actual per-connection native output, chunk evidence and scoped virtual-entity input. */
public final class BukkitArenaViewers implements AutoCloseable {
  public static final class Viewer {
    public final Player player;
    public final LegacyPacketSender.Frame frame;
    public final ClientChunkTracker.Ticket ticket;
    public final LegacyViewerResources resources;
    private volatile boolean valid = true;
    private boolean transferring, returning;

    private Viewer(
        Player player,
        LegacyPacketSender.Frame frame,
        ClientChunkTracker.Ticket ticket,
        LegacyViewerResources resources,
        boolean transferring) {
      this.player = player;
      this.frame = frame;
      this.ticket = ticket;
      this.resources = resources;
      this.transferring = transferring;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitRecoveryManager recovery;
  private final BukkitWorldLifecycle.Instance world;
  private final Supplier<BukkitArenaGraph> graph;
  private final Supplier<LegacyViewerResources.CorpseAccess> corpses;
  private final BiConsumer<ClientChunkTracker.Ticket, Throwable> failures;
  private final MainThreadDispatcher dispatcher;
  private final ClientChunkTracker chunks;
  private final ProtocolPacketOutput output;
  private final ProtocolChunkTracker tracker;
  private final ProtocolManager protocol;
  private final PacketListener inbound;
  private final Map<UUID, Viewer> viewers = new LinkedHashMap<>();
  private final Map<Player, Viewer> handles = new ConcurrentHashMap<>();
  private final Map<UUID, LegacyPacketSender.Frame> preparing = new HashMap<>();
  private final AtomicInteger queued = new AtomicInteger();
  private long names;
  private boolean closed;

  public BukkitArenaViewers(
      Plugin plugin,
      ProtocolManager protocol,
      BukkitRecoveryManager recovery,
      BukkitWorldLifecycle.Instance world,
      Supplier<BukkitArenaGraph> graph,
      Supplier<LegacyViewerResources.CorpseAccess> corpses,
      BiConsumer<ClientChunkTracker.Ticket, LegacyViewerResources.Key> cancelTasks,
      BiConsumer<ClientChunkTracker.Ticket, Throwable> failures) {
    primary();
    this.protocol = Objects.requireNonNull(protocol);
    this.recovery = Objects.requireNonNull(recovery);
    this.world = Objects.requireNonNull(world);
    this.graph = Objects.requireNonNull(graph);
    this.corpses = Objects.requireNonNull(corpses);
    this.failures = Objects.requireNonNull(failures);
    dispatcher = new MainThreadDispatcher(error -> failures.accept(null, error));
    chunks =
        new ClientChunkTracker(
            (ticket, columns) -> {
              Viewer viewer = viewers.get(ticket.frame.viewer);
              if (viewer != null && viewer.ticket == ticket)
                viewer.resources.chunkChanged(ticket, columns);
            });
    BiConsumer<ClientChunkTracker.Ticket, Throwable> transportFailures =
        (ticket, error) -> {
          primary();
          if (ticket == null) {
            failures.accept(null, error);
            return;
          }
          Viewer viewer = viewers.get(ticket.frame.viewer);
          // A late failure for an old epoch cannot disconnect a replacement connection.
          if (viewer == null || viewer.ticket != ticket || !viewer.valid) return;
          viewer.valid = false;
          plugin.getLogger().log(java.util.logging.Level.WARNING,
              "Closing failed arena connection " + ticket.frame.viewer
                  + " match=" + ticket.frame.match, error);
          // Receipt inspection is iterating owned maps. Quit/cleanup must run after that pass.
          org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (viewer.player.isOnline()
                && recovery.online(ticket.frame.viewer) == viewer.player
                && recovery.connectionGeneration(viewer.player) == ticket.frame.connection)
              viewer.player.kickPlayer(
                  new io.github.tirededmaxer.zombies.presentation.TextCatalog(graph.get().loop().profile())
                      .render("operation.connection_failed", graph.get().players().locale(ticket.frame.viewer),
                          Collections.emptyMap()));
          });
        };
    output =
        new ProtocolPacketOutput(
            plugin, protocol, chunks, dispatcher, this::transportCurrent, transportFailures);
    tracker =
        new ProtocolChunkTracker(
            plugin, protocol, dispatcher, chunks, output, this::transportCurrent, transportFailures);
    inbound =
        new PacketAdapter(plugin, ListenerPriority.HIGHEST, PacketType.Play.Client.USE_ENTITY) {
          @Override
          public void onPacketReceiving(PacketEvent event) {
            Viewer viewer = handles.get(event.getPlayer());
            // Worker callbacks read immutable identities and the revoked flag only.
            if (viewer == null || viewer.player != event.getPlayer() || !viewer.valid) return;
            event.setCancelled(true);
            try {
              int id = event.getPacket().getIntegers().read(0);
              EnumWrappers.EntityUseAction action = event.getPacket().getEntityUseActions().read(0);
              boolean attack = action == EnumWrappers.EntityUseAction.ATTACK;
              if (!attack
                  && action != EnumWrappers.EntityUseAction.INTERACT
                  && action != EnumWrappers.EntityUseAction.INTERACT_AT) return;
              if (queued.incrementAndGet() > 256) {
                queued.decrementAndGet();
                return;
              }
              dispatcher.execute(
                  () -> {
                    try {
                      if (active(viewer.frame))
                        graph.get().input().virtualInteraction(viewer.player, id, attack);
                    } finally {
                      queued.decrementAndGet();
                    }
                  });
            } catch (RuntimeException error) {
              dispatcher.execute(() -> failures.accept(viewer.ticket, error));
            }
          }
        };
    this.cancelTasks = Objects.requireNonNull(cancelTasks);
    try {
      protocol.addPacketListener(inbound);
    } catch (RuntimeException failure) {
      protocol.removePacketListener(inbound);
      try {
        tracker.close();
      } catch (RuntimeException error) {
        failure.addSuppressed(error);
      }
      try {
        output.close();
      } catch (RuntimeException error) {
        failure.addSuppressed(error);
      }
      dispatcher.close();
      throw failure;
    }
  }

  private final BiConsumer<ClientChunkTracker.Ticket, LegacyViewerResources.Key> cancelTasks;

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena viewers off owner");
  }

  private boolean transportCurrent(Player player, LegacyPacketSender.Frame frame) {
    primary();
    if (closed
        || player == null
        || !player.isOnline()
        || recovery.online(frame.viewer) != player
        || recovery.connectionGeneration(player) != frame.connection
        || !frame.match.equals(world.matchId)) return false;
    Viewer viewer = viewers.get(frame.viewer);
    LegacyPacketSender.Frame staged = preparing.get(frame.viewer);
    if (viewer != null && viewer.valid && viewer.player == player && viewer.frame.equals(frame))
      return player.getWorld().getUID().equals(frame.world)
          || viewer.transferring && recovery.assetGate().protectedPlayer(frame.viewer);
    return frame.equals(staged) && recovery.assetGate().protectedPlayer(frame.viewer);
  }

  /** Must run inside the durable original-state mutation gate before native teleport/inventory. */
  public Viewer prepare(Player player, long connection) {
    primary();
    Checks.require(
        !closed
            && world.stage() == BukkitWorldLifecycle.Stage.READY
            && recovery.connectionGeneration(player) == connection
            && recovery.assetGate().protectedPlayer(player.getUniqueId()),
        "Unprotected/stale viewer preparation");
    UUID id = player.getUniqueId();
    Viewer old = viewers.get(id);
    if (old != null) {
      if (old.player == player && old.frame.connection == connection && old.valid && !old.returning)
        return old;
      Checks.require(
          !old.player.isOnline()
              || recovery.connectionGeneration(old.player) != old.frame.connection,
          "Previous live viewer still owns output");
      disconnected(old.player, old.frame.connection);
    }
    LegacyPacketSender.Frame frame =
        new LegacyPacketSender.Frame(
            id, world.world().getUID(), world.matchId, connection, world.generation);
    preparing.put(id, frame);
    ClientChunkTracker.Ticket ticket = null;
    LegacyViewerResources preparedResources = null;
    try {
      boolean transferring = player.getWorld() != world.world();
      ticket =
          transferring ? tracker.prepareTransfer(player, frame) : tracker.attach(player, frame);
      String namespace = "z" + Long.toString(Math.addExact(names, 1), 36);
      Checks.require(namespace.length() <= 12, "Viewer namespace exhausted");
      names++;
      LegacyViewerResources resources =
          new LegacyViewerResources(ticket, chunks, output.viewerPort(cancelTasks), namespace);
      preparedResources = resources;
      BukkitVirtualBlockPort blocks =
          new BukkitVirtualBlockPort(
              (CraftWorld) world.world(), chunks, output::current, output::state);
      resources.attachBeds(new VirtualBlockOverlay(ticket, blocks));
      resources.attachCorpseAccess(Objects.requireNonNull(corpses.get()));
      Viewer viewer = new Viewer(player, frame, ticket, resources, transferring);
      viewers.put(id, viewer);
      handles.put(player, viewer);
      return viewer;
    } catch (RuntimeException error) {
      if (preparedResources != null) {
        try {
          preparedResources.abandon(LegacyViewerResources.Departure.DISCONNECT);
        } catch (RuntimeException cleanup) {
          error.addSuppressed(cleanup);
        }
      }
      if (ticket != null) {
        try {
          tracker.detach(player, ticket);
          output.release(ticket);
        } catch (RuntimeException cleanup) {
          error.addSuppressed(cleanup);
        }
      }
      throw error;
    } finally {
      preparing.remove(id);
    }
  }

  public LegacyPacketSender.Frame frame(UUID player, long connection) {
    primary();
    Viewer viewer = viewers.get(player);
    return viewer != null && viewer.valid && viewer.frame.connection == connection
        ? viewer.frame
        : null;
  }

  public Viewer viewer(LegacyPacketSender.Frame frame) {
    primary();
    Viewer viewer = viewers.get(frame.viewer);
    return viewer != null && viewer.frame.equals(frame) && viewer.valid ? viewer : null;
  }

  public boolean active(LegacyPacketSender.Frame frame) {
    Viewer viewer = viewer(frame);
    return viewer != null
        && !viewer.returning
        && !viewer.transferring
        && transportCurrent(viewer.player, frame)
        && output.current(viewer.ticket);
  }

  /** Native player/slot projection can precede channel installation; effects require active(). */
  public boolean current(LegacyPacketSender.Frame frame) {
    Viewer viewer = viewer(frame);
    return viewer != null
        && transportCurrent(viewer.player, frame)
        && viewer.player.getWorld().getUID().equals(frame.world);
  }

  public ProtocolPacketOutput output() {
    return output;
  }

  public ClientChunkTracker chunks() {
    return chunks;
  }

  public MainThreadDispatcher dispatcher() {
    return dispatcher;
  }

  public void tick(long serviceTick) {
    primary();
    if (closed) return;
    dispatcher.drain(512);
    tracker.tick(serviceTick);
    output.tick(serviceTick);
    for (Viewer viewer : new ArrayList<>(viewers.values())) {
      if (recovery.online(viewer.frame.viewer) != viewer.player
          || recovery.connectionGeneration(viewer.player) != viewer.frame.connection) {
        disconnected(viewer.player, viewer.frame.connection);
      } else if (viewer.transferring
          && viewer.player.getWorld().getUID().equals(viewer.frame.world)) {
        if (tracker.completeTransfer(viewer.player, viewer.ticket)) viewer.transferring = false;
      }
    }
  }

  /** Return uses the still-live owned world; pending native cleanup prevents asset restoration. */
  public boolean release(Player player) {
    primary();
    Viewer viewer = viewers.get(player.getUniqueId());
    if (viewer == null) return true;
    Checks.require(viewer.player == player, "Cannot release another native connection");
    viewer.returning = true;
    if (!viewer.resources.close()) return false;
    viewer.valid = false;
    handles.remove(player, viewer);
    tracker.detach(player, viewer.ticket);
    output.release(viewer.ticket);
    viewers.remove(viewer.frame.viewer, viewer);
    return true;
  }

  /** A disconnected channel needs no entity/bed writes into a later connection. */
  public void disconnected(Player player, long connection) {
    primary();
    Viewer viewer = viewers.get(player.getUniqueId());
    if (viewer == null || viewer.player != player || viewer.frame.connection != connection) return;
    viewer.valid = false;
    handles.remove(player, viewer);
    viewer.resources.abandon(LegacyViewerResources.Departure.DISCONNECT);
    tracker.detach(player, viewer.ticket);
    output.disconnected(viewer.frame.viewer, connection);
    viewers.remove(viewer.frame.viewer, viewer);
  }

  public boolean released() {
    primary();
    return viewers.isEmpty() && preparing.isEmpty();
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    Checks.require(released(), "Native viewer resources still owned");
    protocol.removePacketListener(inbound);
    tracker.close();
    output.close();
    dispatcher.close();
    closed = true;
  }
}

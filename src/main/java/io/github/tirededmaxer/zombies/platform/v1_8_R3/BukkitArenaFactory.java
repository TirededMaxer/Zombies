package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.persistence.MatchRecordStore;
import io.github.tirededmaxer.zombies.persistence.RestoreCoordinator;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.security.SecureRandom;
import java.util.*;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Native room allocation/retirement. Preparing maps consume capacity but admit no players. */
public final class BukkitArenaFactory implements BukkitArenaDirectory.Factory, AutoCloseable {
  public interface Presentations {
    BukkitArenaGraph.Presentation create(String arena, BukkitWorldLifecycle.Instance world);
  }

  private static final class Entry {
    final String arena;
    final BukkitWorldLifecycle.Instance instance;
    final long seed;
    BukkitArenaGraph.Presentation presentation;
    BukkitArenaGraph graph;
    ArenaManager.Room room;
    UUID world;
    boolean failed;

    Entry(String arena, BukkitWorldLifecycle.Instance instance, long seed) {
      this.arena = arena;
      this.instance = instance;
      this.seed = seed;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final JavaPlugin plugin;
  private final BukkitRecoveryManager recovery;
  private final BukkitWorldLifecycle worlds;
  private final RuntimeConfiguration config;
  private final Presentations presentations;
  private final MatchRecordStore storage;
  private final SortedMap<String, Entry> entries = new TreeMap<>();
  private final SortedSet<String> enabled = new TreeSet<>();
  private final Map<String, Long> retryAfter = new HashMap<>();
  private final SecureRandom seeds = new SecureRandom();
  private ArenaManager manager;
  private long tick = -1;
  private boolean closing, closed;

  public BukkitArenaFactory(
      JavaPlugin plugin,
      BukkitRecoveryManager recovery,
      BukkitWorldLifecycle worlds,
      RuntimeConfiguration config,
      MatchRecordStore storage,
      Presentations presentations) {
    primary();
    this.plugin = Objects.requireNonNull(plugin);
    this.recovery = Objects.requireNonNull(recovery);
    this.worlds = Objects.requireNonNull(worlds);
    this.config = Objects.requireNonNull(config);
    this.presentations = Objects.requireNonNull(presentations);
    this.storage = Objects.requireNonNull(storage);
    for (RuntimeConfiguration.Arena arena : config.arenas) if (arena.enabled) enabled.add(arena.id);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena factory off owner");
  }

  public void attach(BukkitArenaDirectory directory) {
    primary();
    Checks.require(manager == null && !closing, "Factory directory already attached/closing");
    manager = Objects.requireNonNull(directory).manager();
  }

  /** Runtime calls this before the single directory tick; it never ticks an arena a second time. */
  public void tick(long serviceTick) {
    primary();
    Checks.require(
        !closed && manager != null && serviceTick > tick, "Invalid factory service clock");
    tick = serviceTick;
    worlds.tick(serviceTick);
    for (Entry entry : new ArrayList<>(entries.values())) {
      if (entry.failed) {
        releaseFailed(entry);
        continue;
      }
      if (entry.instance.stage() == BukkitWorldLifecycle.Stage.FAILED
          || entry.instance.stage() == BukkitWorldLifecycle.Stage.ORPHAN_PENDING_DELETE
              && entry.graph == null) {
        fail(
            entry,
            new IllegalStateException(
                "Arena world preparation failed: " + entry.instance.failure()));
        continue;
      }
      if (entry.graph == null
          && entry.instance.stage() == BukkitWorldLifecycle.Stage.READY
          && storage.ready()) {
        try {
          entry.world = entry.instance.world().getUID();
          entry.presentation =
              Objects.requireNonNull(presentations.create(entry.arena, entry.instance));
          entry.graph =
              new BukkitArenaGraph(
                  plugin,
                  recovery,
                  worlds,
                  entry.instance,
                  config.arena(entry.arena).profile,
                  entry.seed,
                  storage,
                  entry.presentation);
        } catch (RuntimeException failure) {
          fail(entry, failure);
        }
      }
      if (!entry.failed && entry.graph != null && entry.room == null && entry.graph.ready()) {
        try {
          entry.graph.loop().prepared();
          entry.room = manager.install(entry.arena, entry.world, entry.graph.loop());
        } catch (RuntimeException failure) {
          fail(entry, failure);
        }
      } else if (entry.graph != null
          && entry.room != null
          && entry.graph.loop().flow().state() == MatchStateMachine.State.DISPOSED) {
        if (manager.retire(entry.arena)) entries.remove(entry.arena, entry);
      }
    }
    if (!closing && worlds.startupReady()) {
      int capacity = config.maxConcurrentArenas - entries.size();
      for (String arena : enabled) {
        if (capacity <= 0) break;
        if (entries.containsKey(arena) || serviceTick < retryAfter.getOrDefault(arena, 0L))
          continue;
        try {
          BukkitWorldLifecycle.Instance instance = worlds.prepare(UUID.randomUUID(), config.arena(arena));
          entries.put(arena, new Entry(arena, instance, seeds.nextLong()));
          capacity--;
        } catch (RuntimeException error) {
          retryAfter.put(arena, Math.addExact(serviceTick, 200));
          plugin.getLogger().log(Level.SEVERE, "Cannot prepare room " + arena, error);
        }
      }
    }
  }

  private void fail(Entry entry, RuntimeException failure) {
    entry.failed = true;
    retryAfter.put(entry.arena, Math.addExact(tick, 200));
    plugin
        .getLogger()
        .log(Level.SEVERE, "Native room installation failed for " + entry.arena, failure);
    releaseFailed(entry);
  }

  private void releaseFailed(Entry entry) {
    try {
      if (entry.graph != null) {
        if (entry.graph.loop().flow().state() != MatchStateMachine.State.DISPOSED) {
          entry.graph.loop().abort();
          entry.graph.loop().tick();
          return;
        }
        if (!entry.graph.released()) return;
        entry.graph.close();
      } else if (entry.presentation != null) {
        entry.presentation.close();
        if (!entry.presentation.released()) return;
      }
      worlds.dispose(entry.instance.matchId);
      if (entry.instance.stage() == BukkitWorldLifecycle.Stage.DISPOSED)
        entries.remove(entry.arena, entry);
    } catch (RuntimeException error) {
      plugin
          .getLogger()
          .log(Level.WARNING, "Native room cleanup still owned for " + entry.arena, error);
    }
  }

  public Optional<BukkitArenaGraph> graph(String arena) {
    primary();
    Entry entry = entries.get(arena);
    return entry == null || entry.failed ? Optional.empty() : Optional.ofNullable(entry.graph);
  }

  public MatchRecordStore storage() {
    primary();
    return storage;
  }

  public boolean drained() {
    primary();
    return entries.isEmpty();
  }

  public String cleanupState() {
    primary();
    List<String> remaining = new ArrayList<>();
    for (Entry entry : entries.values())
      remaining.add(entry.arena + "[" + (entry.graph == null
          ? "world=" + entry.instance.stage()
          : entry.graph.cleanupState()) + "]");
    return String.join("; ", remaining);
  }

  public boolean stopRoom(String arena) {
    primary();
    Entry entry = entries.get(arena);
    if (entry == null) return false;
    if (entry.room == null) {
      entry.failed = true;
      retryAfter.put(arena, Math.addExact(tick, 200));
      if (entry.graph == null) worlds.dispose(entry.instance.matchId);
    }
    if (entry.graph != null) entry.graph.loop().abort();
    return true;
  }

  public Optional<BukkitArenaGraph> graph(UUID match) {
    primary();
    for (Entry entry : entries.values())
      if (!entry.failed && entry.instance.matchId.equals(match))
        return Optional.ofNullable(entry.graph);
    return Optional.empty();
  }

  public boolean preparing(String arena) {
    primary();
    Entry entry = entries.get(arena);
    return entry != null && !entry.failed && entry.room == null;
  }

  @Override
  public boolean ready(String arena, UUID world, ArenaEventLoop loop) {
    primary();
    Entry entry = entries.get(arena);
    return !closing
        && entry != null
        && !entry.failed
        && entry.graph != null
        && world.equals(entry.world)
        && loop == entry.graph.loop()
        && entry.graph.ready();
  }

  private Entry entry(ArenaManager.Ticket ticket) {
    Entry entry = entries.get(ticket.arena);
    Checks.require(
        entry != null
            && !entry.failed
            && entry.graph != null
            && entry.room != null
            && entry.room.match.equals(ticket.match)
            && entry.room.generation == ticket.roomGeneration
            && manager.member(ticket.player).orElse(null) == ticket,
        "Foreign/stale native room ticket");
    return entry;
  }

  @Override
  public PlayerSession stageWaiting(Player player, ArenaManager.Ticket ticket) throws Exception {
    primary();
    Checks.require(!closing, "Native ingress stopped");
    return entry(ticket).graph.stageWaiting(player, ticket);
  }

  @Override
  public void stageDead(Player player, ArenaManager.Ticket ticket) throws Exception {
    primary();
    Checks.require(!closing, "Native rebind stopped");
    entry(ticket).graph.stageDead(player, ticket);
  }

  @Override
  public void releaseOwned(Player player) throws Exception {
    primary();
    RuntimeException failure = null;
    RestoreCoordinator.PendingCleanup pending = null;
    for (Entry entry : entries.values())
      if (entry.graph != null) {
        try {
          entry.graph.releasePlayer(player);
        } catch (RestoreCoordinator.PendingCleanup waiting) {
          if (pending == null) pending = waiting;
        } catch (RuntimeException error) {
          if (failure == null) failure = error;
          else failure.addSuppressed(error);
        }
      }
    if (failure != null) throw failure;
    if (pending != null) throw pending;
  }

  @Override
  public boolean ownedWorld(UUID world) {
    primary();
    for (BukkitWorldLifecycle.Instance instance : worlds.instances())
      if (instance.world() != null
          && world.equals(instance.world().getUID())
          && instance.stage() != BukkitWorldLifecycle.Stage.DISPOSED) return true;
    return false;
  }

  @Override
  public boolean released(ArenaManager.Room room) {
    primary();
    Entry entry = entries.get(room.id);
    if (entry == null) return true;
    if (entry.room != room
        || entry.graph == null
        || !entry.graph.released()
        || entry.instance.stage() != BukkitWorldLifecycle.Stage.DISPOSED) return false;
    entry.graph.close();
    return true;
  }

  /** Stop allocation immediately; the runtime continues directory/factory ticks through returns. */
  public void stop() {
    primary();
    if (closing) return;
    closing = true;
    if (manager != null) manager.stopMatches();
    for (Entry entry : entries.values())
      if (entry.room == null) {
        entry.failed = true;
        if (entry.graph == null) worlds.dispose(entry.instance.matchId);
        else entry.graph.loop().abort();
      }
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    stop();
    Checks.require(entries.isEmpty(), "Native room return/cleanup is still pending");
    closed = true;
  }
}

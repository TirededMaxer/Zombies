package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.MainThreadDispatcher;
import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.TextCatalog;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Bootstrap recovery remains usable before gameplay is installed or when gameplay validation fails.
 */
public final class BukkitRecoveryManager implements Listener, AutoCloseable {
  public interface Gameplay
      extends BukkitRestorePlatform.Arenas, BukkitPlayerSnapshots.Presentation {
    boolean ownedWorld(UUID world);

    boolean disconnected(Player player, long generation);

    void recovered(UUID player, long generation, RestoreCoordinator.Outcome outcome);

    void stopIngressAndMatches();

    default void shutdownTick() {}
  }

  private final JavaPlugin plugin;
  private final Supplier<RuntimeConfiguration> configuration;
  private final Supplier<TextCatalog> texts;
  private final ConnectionRegistry<Player> connections = new ConnectionRegistry<>();
  private final PlayerAssetGate gate = new PlayerAssetGate();
  private final ThreadPoolExecutor io;
  private final MainThreadDispatcher main;
  private final BukkitExternalLocations locations;
  private final RestoreCoordinator coordinator;
  private final PlayerRestoreStore store;
  private final RecoverySupervisor<Player> supervisor;
  private final PlayerAssetListener assets;
  private final Map<UUID, Long> lastFailure = new HashMap<>();
  private Gameplay gameplay;
  private BukkitTask task;
  private long serviceTick;
  private boolean closing, closed;
  private boolean restoreAuditComplete;
  private boolean auditStarted;
  private int restoreAuditFailures;

  public BukkitRecoveryManager(
      JavaPlugin plugin, Supplier<RuntimeConfiguration> configuration, Supplier<TextCatalog> texts)
      throws IOException {
    primary();
    this.plugin = Objects.requireNonNull(plugin);
    this.configuration = Objects.requireNonNull(configuration);
    this.texts = Objects.requireNonNull(texts);
    store = new PlayerRestoreStore(plugin.getDataFolder().toPath().resolve("state/restore"));
    io =
        new ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(),
            r -> {
              Thread t = new Thread(r, "Zombies-assets-io");
              t.setDaemon(true);
              return t;
            });
    main =
        new MainThreadDispatcher(
            error -> plugin.getLogger().log(Level.SEVERE, "Recovery callback failed", error));
    locations =
        new BukkitExternalLocations(
            id -> gameplay != null && gameplay.ownedWorld(id),
            () -> {
              RuntimeConfiguration config = configuration.get();
              return config == null ? null : config.lobby;
            },
            io,
            main);
    BukkitPlayerSnapshots snapshots =
        new BukkitPlayerSnapshots(
            gate,
            id -> gameplay != null && gameplay.ownedWorld(id),
            locations,
            p -> {
              if (gameplay != null) gameplay.releaseOwned(p);
            });
    BukkitRestorePlatform.Connections bridge =
        new BukkitRestorePlatform.Connections() {
          public Player online(UUID id) {
            return connections.get(id).map(c -> c.handle).orElse(null);
          }

          public boolean matches(UUID id, long generation) {
            return connections.matches(id, generation)
                && connections.get(id).map(c -> Bukkit.getPlayer(id) == c.handle).orElse(false);
          }
        };
    BukkitRestorePlatform.Arenas arenas =
        new BukkitRestorePlatform.Arenas() {
          public void stageIngress(Player p, UUID match) throws Exception {
            if (gameplay == null || closing)
              throw new IllegalStateException("Gameplay integration unavailable");
            gameplay.stageIngress(p, match);
          }

          public boolean canResume(UUID id, UUID match) {
            return !closing && gameplay != null && gameplay.canResume(id, match);
          }

          public void stageDeadRebind(Player p, UUID match) throws Exception {
            if (gameplay == null || closing)
              throw new IllegalStateException("Gameplay integration unavailable");
            gameplay.stageDeadRebind(p, match);
          }
        };
    coordinator =
        new RestoreCoordinator(
            store, new BukkitRestorePlatform(bridge, arenas, gate, snapshots), io, main);
    supervisor = new RecoverySupervisor<>(connections, gate, coordinator, this::completed);
    assets = new PlayerAssetListener(gate);
    try {
      Bukkit.getPluginManager().registerEvents(assets, plugin);
      Bukkit.getPluginManager().registerEvents(this, plugin);
      task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
      refreshRestoreAudit();
      for (Player p : Bukkit.getOnlinePlayers()) supervisor.joined(p.getUniqueId(), p);
    } catch (RuntimeException failure) {
      HandlerList.unregisterAll(this);
      HandlerList.unregisterAll(assets);
      if (task != null) task.cancel();
      main.close();
      locations.close();
      io.shutdown();
      throw failure;
    }
  }

  private static void primary() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Recovery manager off main thread");
  }

  public void refreshRestoreAudit() {
    primary();
    if (closing) throw new IllegalStateException("Recovery manager closing");
    if (!restoreAuditComplete && auditStarted) return;
    auditStarted = true;
    restoreAuditComplete = false;
    io.execute(
        () -> {
          List<String> failures = new ArrayList<>();
          try {
            for (UUID id : store.knownPlayers()) {
              try {
                Optional<RestoreRecord> record = store.load(id);
                if (record.isPresent()
                    && record.get().stage.ordinal() < RestoreRecord.Stage.RESTORED_DURABLE.ordinal()
                    && record.get().original.schemaVersion != 2)
                  failures.add(id + ": legacy original requires manual migration");
              } catch (Exception invalid) {
                failures.add(id + ": " + invalid.getMessage());
              }
            }
          } catch (Exception invalid) {
            failures.add("restore directory: " + invalid.getMessage());
          }
          main.execute(
              () -> {
                restoreAuditComplete = true;
                restoreAuditFailures = failures.size();
                for (String failure : failures)
                  plugin.getLogger().severe("Original record audit: " + failure);
              });
        });
  }

  public void installGameplay(Gameplay binding) {
    primary();
    if (closing || gameplay != null)
      throw new IllegalStateException("Gameplay bridge already bound or closing");
    RuntimeConfiguration config = configuration.get();
    if (config == null
        || config.lobby == null
        || !restoreAuditComplete
        || restoreAuditFailures != 0)
      throw new IllegalStateException(
          "Gameplay requires valid lobby/configuration and completed original record audit");
    org.bukkit.plugin.Plugin protocol = Bukkit.getPluginManager().getPlugin("ProtocolLib");
    if (protocol == null
        || !protocol.isEnabled()
        || !"4.8.0".equals(protocol.getDescription().getVersion()))
      throw new IllegalStateException("Gameplay requires ProtocolLib 4.8.0");
    gameplay = Objects.requireNonNull(binding);
  }

  public boolean canInstallGameplay() {
    primary();
    RuntimeConfiguration config = configuration.get();
    org.bukkit.plugin.Plugin protocol = Bukkit.getPluginManager().getPlugin("ProtocolLib");
    return !closing
        && gameplay == null
        && config != null
        && config.lobby != null
        && restoreAuditComplete
        && restoreAuditFailures == 0
        && protocol != null
        && protocol.isEnabled()
        && "4.8.0".equals(protocol.getDescription().getVersion());
  }

  public void uninstallGameplay(Gameplay expected) {
    primary();
    if (gameplay != expected) throw new IllegalStateException("Foreign gameplay binding");
    gameplay = null;
  }

  public boolean ready(UUID player) {
    primary();
    return supervisor.ready(player);
  }

  /**
   * Exact live handle proof for admission/input; stale Quit/player handles return no generation.
   */
  public long connectionGeneration(Player player) {
    primary();
    Optional<ConnectionRegistry.Connection<Player>> current = connections.get(player.getUniqueId());
    return current.isPresent()
            && current.get().handle == player
            && player.isOnline()
            && Bukkit.getPlayer(player.getUniqueId()) == player
        ? current.get().generation
        : 0;
  }

  public Player online(UUID player) {
    primary();
    Player current = connections.get(player).map(c -> c.handle).orElse(null);
    return current != null && connectionGeneration(current) > 0 ? current : null;
  }

  public PlayerAssetGate assetGate() {
    primary();
    return gate;
  }

  public void enter(Player player, UUID match, RestoreCoordinator.Completion completion) {
    primary();
    if (gameplay == null || closing) {
      completion.complete(
          RestoreCoordinator.Outcome.FAILED,
          new IllegalStateException("Gameplay integration unavailable"));
      return;
    }
    supervisor.enter(player.getUniqueId(), match, completion);
  }

  public void returnPlayer(UUID id) {
    primary();
    supervisor.requestReturn(id);
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void joined(PlayerJoinEvent e) {
    if (!closing) supervisor.joined(e.getPlayer().getUniqueId(), e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void quit(PlayerQuitEvent e) {
    Player player = e.getPlayer();
    Optional<ConnectionRegistry.Connection<Player>> connection =
        connections.get(player.getUniqueId());
    if (!connection.isPresent() || connection.get().handle != player) return;
    boolean eligible = false;
    try {
      eligible =
          !closing
              && gameplay != null
              && gameplay.disconnected(player, connection.get().generation);
    } catch (RuntimeException failure) {
      plugin.getLogger().log(Level.SEVERE, "Gameplay disconnect failed", failure);
    }
    supervisor.disconnected(player.getUniqueId(), player, eligible);
    lastFailure.remove(player.getUniqueId());
  }

  private void tick() {
    if (closing) return;
    try {
      maintenance();
    } catch (RuntimeException failure) {
      plugin
          .getLogger()
          .log(Level.SEVERE, "Recovery maintenance failed; originals remain protected", failure);
    }
  }

  private void maintenance() {
    primary();
    main.drain(1024);
    locations.tick(++serviceTick);
    supervisor.tick(serviceTick);
  }

  private void completed(
      UUID id, long generation, RestoreCoordinator.Outcome outcome, Throwable error) {
    boolean offline = generation == 0 && !connections.get(id).isPresent();
    if (!offline && !connections.matches(id, generation)) return;
    if (error != null || outcome == RestoreCoordinator.Outcome.FAILED) {
      Long old = lastFailure.get(id);
      if (old == null || serviceTick - old >= 200) {
        lastFailure.put(id, serviceTick);
        plugin.getLogger().log(Level.WARNING, "Original restoration pending for " + id, error);
        if (!offline) {
          Player player = connections.get(id).get().handle;
          if (player.isOnline()) notice(player, "operation.recovery_failed");
        }
      }
    }
    if (outcome == RestoreCoordinator.Outcome.RESTORED
        || outcome == RestoreCoordinator.Outcome.NO_RECORD) lastFailure.remove(id);
    if (gameplay != null) {
      try {
        gameplay.recovered(id, generation, outcome);
      } catch (RuntimeException failure) {
        plugin
            .getLogger()
            .log(Level.SEVERE, "Ready commit failed; returning protected original", failure);
        supervisor.requestReturn(id);
      }
    }
  }

  private String message(String key) {
    TextCatalog catalog = texts.get();
    RuntimeConfiguration config = configuration.get();
    if (catalog == null)
      return TextCatalog.legacy("&cRestoration is pending. Please contact an administrator.");
    return catalog.render(key, config == null ? "zh_cn" : config.language, Collections.emptyMap());
  }

  private void notice(Player p, String key) {
    p.sendMessage(message(key));
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    closing = true;
    if (task != null) task.cancel();
    try {
      if (gameplay != null) gameplay.stopIngressAndMatches();
    } catch (RuntimeException error) {
      plugin
          .getLogger()
          .log(Level.SEVERE, "Match shutdown failed; continuing original recovery", error);
    }
    try {
      supervisor.beginShutdown();
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2), nextTick = System.nanoTime();
      while (System.nanoTime() < deadline) {
        main.drain(1024);
        long now = System.nanoTime();
        if (now >= nextTick) {
          if (gameplay != null) gameplay.shutdownTick();
          locations.tick(++serviceTick);
          supervisor.tick(serviceTick);
          nextTick = now + TimeUnit.MILLISECONDS.toNanos(50);
        }
        if (!supervisor.busy()
            && io.getActiveCount() == 0
            && io.getQueue().isEmpty()
            && main.pending() == 0
            && supervisor.pending() == 0) break;
        LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
      }
    } catch (RuntimeException error) {
      plugin.getLogger().log(Level.SEVERE, "Original shutdown drain failed", error);
    } finally {
      // A disabled plugin cannot enforce its asset listener. Do not leave an unresolved online
      // player trading partially restored arena inventory when the plugin is unloaded.
      for (UUID id : gate.players()) {
        Player player = Bukkit.getPlayer(id);
        if (player != null && player.isOnline()) {
          plugin
              .getLogger()
              .severe(
                  "Unresolved original for "
                      + id
                      + "; retain login restrictions until recovery is enabled.");
          try {
            player.kickPlayer(message("operation.recovery_failed"));
          } catch (RuntimeException error) {
            plugin
                .getLogger()
                .log(Level.SEVERE, "Could not disconnect protected player " + id, error);
          }
        }
      }
      main.close();
      locations.close();
      io.shutdown();
      HandlerList.unregisterAll(this);
      HandlerList.unregisterAll(assets);
      closed = true;
    }
  }
}

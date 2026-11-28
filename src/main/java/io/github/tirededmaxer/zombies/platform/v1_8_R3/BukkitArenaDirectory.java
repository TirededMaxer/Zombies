package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.persistence.RestoreCoordinator;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Real recovery/room bridge. Full native Factory supplies projections and release proofs. */
public final class BukkitArenaDirectory implements BukkitRecoveryManager.Gameplay {
  public interface Factory {
    boolean ready(String arena, UUID world, ArenaEventLoop loop);

    PlayerSession stageWaiting(Player player, ArenaManager.Ticket ticket) throws Exception;

    void stageDead(Player player, ArenaManager.Ticket ticket) throws Exception;

    void releaseOwned(Player player) throws Exception;

    boolean ownedWorld(UUID world);

    boolean released(ArenaManager.Room room);
  }

  private final JavaPlugin plugin;
  private final BukkitRecoveryManager recovery;
  private final Factory factory;
  private final ArenaManager manager;
  private Runnable shutdownTick = () -> {};

  public BukkitArenaDirectory(
      JavaPlugin plugin,
      BukkitRecoveryManager recovery,
      RuntimeConfiguration config,
      Factory factory) {
    primary();
    this.plugin = Objects.requireNonNull(plugin);
    this.recovery = Objects.requireNonNull(recovery);
    this.factory = Objects.requireNonNull(factory);
    manager =
        new ArenaManager(
            config,
            new ArenaManager.Port() {
              public boolean connected(UUID id, long connection) {
                Player p = recovery.online(id);
                return p != null && recovery.connectionGeneration(p) == connection;
              }

              public boolean recoveryReady(UUID player) {
                return recovery.ready(player);
              }

              public boolean roomReady(String arena, UUID world, ArenaEventLoop loop) {
                return factory.ready(arena, world, loop);
              }

              public void enter(ArenaManager.Ticket t) {
                Player player = requirePlayer(t.player, t.connection);
                recovery.enter(
                    player,
                    t.match,
                    (outcome, error) -> manager.completed(t, t.connection, outcome, error));
              }

              public PlayerSession stageWaiting(ArenaManager.Ticket t) throws Exception {
                return factory.stageWaiting(requirePlayer(t.player, t.connection), t);
              }

              public void stageDead(ArenaManager.Ticket t, long connection) throws Exception {
                factory.stageDead(requirePlayer(t.player, connection), t);
              }

              public void returnOriginal(UUID player) {
                recovery.returnPlayer(player);
              }

              public boolean roomReleased(ArenaManager.Room room) {
                return factory.released(room);
              }

              public void failed(String arena, Throwable failure) {
                plugin
                    .getLogger()
                    .log(Level.SEVERE, "Arena " + arena + " admission/lifecycle failed", failure);
              }
            });
  }

  private static void primary() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Bukkit arena directory off main thread");
  }

  private Player requirePlayer(UUID id, long connection) {
    primary();
    Player p = recovery.online(id);
    if (p == null || recovery.connectionGeneration(p) != connection)
      throw new IllegalStateException("Stale arena player handle");
    return p;
  }

  public ArenaManager manager() {
    primary();
    return manager;
  }

  public void shutdownPump(Runnable pump) {
    primary();
    shutdownTick = Objects.requireNonNull(pump);
  }

  @Override
  public void shutdownTick() {
    primary();
    shutdownTick.run();
  }

  public ArenaManager.Join join(Player player, String room) {
    primary();
    long generation = recovery.connectionGeneration(player);
    if (generation <= 0) throw new IllegalArgumentException("Unavailable player connection");
    return manager.join(player.getUniqueId(), generation, room);
  }

  public ArenaManager.Join joinMap(Player player, String profileId) {
    primary();
    return manager.joinMap(player.getUniqueId(), recovery.connectionGeneration(player), profileId);
  }

  @Override
  public void stageIngress(Player player, UUID match) throws Exception {
    primary();
    manager.stageIngress(player.getUniqueId(), match, recovery.connectionGeneration(player));
  }

  @Override
  public boolean canResume(UUID player, UUID match) {
    primary();
    return manager.canResume(player, match);
  }

  @Override
  public void stageDeadRebind(Player player, UUID match) throws Exception {
    primary();
    manager.stageDead(player.getUniqueId(), match, recovery.connectionGeneration(player));
  }

  @Override
  public boolean ownedWorld(UUID world) {
    primary();
    return factory.ownedWorld(world);
  }

  @Override
  public void releaseOwned(Player player) throws Exception {
    primary();
    factory.releaseOwned(player);
  }

  @Override
  public boolean disconnected(Player player, long generation) {
    primary();
    return manager.disconnected(player.getUniqueId(), generation);
  }

  @Override
  public void recovered(UUID player, long generation, RestoreCoordinator.Outcome outcome) {
    primary();
    // ENTERED is committed by the callback capturing the exact admission Ticket, never UUID alone.
    if (outcome != RestoreCoordinator.Outcome.ENTERED)
      manager.completed(player, generation, outcome, null);
  }

  @Override
  public void stopIngressAndMatches() {
    primary();
    manager.stopMatches();
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.PlayerAssetGate;
import java.util.*;
import java.util.concurrent.Callable;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Real player bridge for RestoreCoordinator; arena readiness is committed by its completion. */
public final class BukkitRestorePlatform implements RestoreCoordinator.Platform {
  public interface Connections {
    Player online(UUID player);

    boolean matches(UUID player, long generation);
  }

  public interface Arenas {
    /** Protected waiting projection only; must not register ready before ARENA_BOUND is durable. */
    void stageIngress(Player player, UUID match) throws Exception;

    boolean canResume(UUID player, UUID match);

    /** Rebuild authoritative DEAD projection using the original restoreId, never new capture. */
    void stageDeadRebind(Player player, UUID match) throws Exception;
  }

  private final Connections connections;
  private final Arenas arenas;
  private final PlayerAssetGate gate;
  private final BukkitPlayerSnapshots snapshots;

  public BukkitRestorePlatform(
      Connections connections,
      Arenas arenas,
      PlayerAssetGate gate,
      BukkitPlayerSnapshots snapshots) {
    this.connections = Objects.requireNonNull(connections);
    this.arenas = Objects.requireNonNull(arenas);
    this.gate = Objects.requireNonNull(gate);
    this.snapshots = Objects.requireNonNull(snapshots);
  }

  private static void primary() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Restore platform off main thread");
  }

  private Player player(UUID id) {
    primary();
    Player p = connections.online(id);
    if (p == null || !p.isOnline() || !p.getUniqueId().equals(id))
      throw new IllegalStateException("Player connection unavailable");
    return p;
  }

  @Override
  public boolean connected(UUID id, long generation) {
    primary();
    Player p = connections.online(id);
    return connections.matches(id, generation)
        && p != null
        && p.isOnline()
        && p.getUniqueId().equals(id);
  }

  @Override
  public void protect(UUID id, boolean locked) {
    primary();
    gate.protect(id, locked);
  }

  @Override
  public PlayerSnapshot capture(UUID id, UUID restoreId) throws Exception {
    return snapshots.capture(player(id), restoreId);
  }

  @Override
  public void enterArena(UUID id, UUID match) throws Exception {
    gate.mutate(
        id,
        () -> {
          arenas.stageIngress(player(id), match);
          return null;
        });
  }

  @Override
  public boolean canResume(UUID id, UUID match) {
    primary();
    return arenas.canResume(id, match);
  }

  @Override
  public void rebindDead(UUID id, UUID match) throws Exception {
    gate.mutate(
        id,
        () -> {
          arenas.stageDeadRebind(player(id), match);
          return null;
        });
  }

  @Override
  public void applyOriginal(UUID id, PlayerSnapshot original) throws Exception {
    snapshots.apply(player(id), original);
  }

  @Override
  public Callable<Boolean> saveVerification(UUID id, PlayerSnapshot original) throws Exception {
    return snapshots.saveVerification(player(id), original);
  }

  @Override
  public void originalReleased(UUID id, UUID restoreId) {
    snapshots.released(restoreId);
  }

  @Override
  public void noOriginalRecord(UUID id) {
    snapshots.noOriginalRecord(id);
  }
}

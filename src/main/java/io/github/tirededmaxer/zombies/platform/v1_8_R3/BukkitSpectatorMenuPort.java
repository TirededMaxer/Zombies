package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * Actual same-world spectator movement/speed; caller already validates domain death and safe shape.
 */
public final class BukkitSpectatorMenuPort implements PlayerMenuActions.Port {
  public interface NativeOperations {
    boolean teleport(Player player, Location target);

    void flySpeed(Player player, float speed);
  }

  public interface Bindings {
    Player viewer(LegacyPacketSender.Frame frame);

    LegacyPacketSender.Frame frame(PlayerSession player);

    ReasonCode guard(LegacyPacketSender.Frame frame, UiRenderer.Menu menu);

    void result(UiMenuSessions.Intent intent, ReasonCode reason);
  }

  private final Thread owner = Thread.currentThread();
  private final Bindings bindings;
  private final BukkitUiProjection ui;
  private final NativeOperations nativeOperations;

  public BukkitSpectatorMenuPort(
      Bindings bindings, BukkitUiProjection ui, NativeOperations nativeOperations) {
    this.bindings = Objects.requireNonNull(bindings);
    this.ui = Objects.requireNonNull(ui);
    this.nativeOperations = Objects.requireNonNull(nativeOperations);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Spectator menu off server owner");
  }

  private Player player(LegacyPacketSender.Frame frame) {
    Player p = bindings.viewer(frame);
    return p != null
            && p.isOnline()
            && p.getUniqueId().equals(frame.viewer)
            && p.getWorld().getUID().equals(frame.world)
        ? p
        : null;
  }

  private boolean spectator(Player p) {
    return p != null && p.getGameMode() == GameMode.ADVENTURE && p.getAllowFlight() && p.isFlying();
  }

  @Override
  public ReasonCode guard(LegacyPacketSender.Frame frame, UiRenderer.Menu menu) {
    primary();
    return player(frame) == null
        ? ReasonCode.STALE_SESSION
        : Objects.requireNonNull(bindings.guard(frame, menu));
  }

  @Override
  public PlayerMenuActions.Size body(PlayerSession viewer) {
    primary();
    Player p = player(Objects.requireNonNull(bindings.frame(viewer)));
    Checks.require(p instanceof CraftPlayer, "Native spectator handle missing");
    net.minecraft.server.v1_8_R3.EntityPlayer n = ((CraftPlayer) p).getHandle();
    return new PlayerMenuActions.Size(n.width, n.length);
  }

  @Override
  public ReasonCode teleport(
      LegacyPacketSender.Frame frame, Vec3 destination, float yaw, float pitch) {
    primary();
    Player p = player(frame);
    if (!spectator(p)) return ReasonCode.STALE_SESSION;
    Location before = p.getLocation();
    org.bukkit.util.Vector velocity = p.getVelocity();
    Location target =
        new Location(p.getWorld(), destination.x, destination.y, destination.z, yaw, pitch);
    boolean moved = nativeOperations.teleport(p, target);
    if (!moved) return ReasonCode.NO_SAFE_POSITION;
    Location actual = p.getLocation();
    if (player(frame) != p
        || !spectator(p)
        || actual.distanceSquared(target) > 1e-12
        || Float.compare(actual.getYaw(), yaw) != 0
        || Float.compare(actual.getPitch(), pitch) != 0) {
      if (player(frame) == p && spectator(p)) {
        Checks.require(nativeOperations.teleport(p, before), "Spectator teleport undo refused");
        p.setVelocity(velocity);
      }
      throw new IllegalStateException("Spectator teleport changed by platform");
    }
    p.setVelocity(new org.bukkit.util.Vector());
    p.setFallDistance(0);
    return ReasonCode.OK;
  }

  @Override
  public ReasonCode flySpeed(LegacyPacketSender.Frame frame, float speed) {
    primary();
    Player p = player(frame);
    if (!spectator(p)) return ReasonCode.STALE_SESSION;
    float old = p.getFlySpeed();
    try {
      nativeOperations.flySpeed(p, speed);
      Checks.require(Float.compare(p.getFlySpeed(), speed) == 0, "Spectator speed setter mismatch");
      return ReasonCode.OK;
    } catch (RuntimeException failure) {
      nativeOperations.flySpeed(p, old);
      throw failure;
    }
  }

  @Override
  public void close(LegacyPacketSender.Frame frame, UUID nonce) {
    primary();
    ui.close(frame, nonce);
  }

  @Override
  public void result(UiMenuSessions.Intent intent, ReasonCode reason) {
    primary();
    bindings.result(intent, reason);
  }
}

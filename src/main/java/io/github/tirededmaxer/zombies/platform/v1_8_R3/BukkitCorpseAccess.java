package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.ArenaEventLoop;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Actual Bukkit camera position plus roster/connection and frozen scene; no permissive fallback.
 */
public final class BukkitCorpseAccess implements LegacyViewerResources.CorpseAccess {
  public interface Viewers {
    Player viewer(ClientChunkTracker.Ticket ticket);

    /** Explicit spectator binding, including exact match/world/connection and admission policy. */
    boolean spectator(ClientChunkTracker.Ticket ticket);
  }

  private final ArenaEventLoop loop;
  private final LegacyCorpseScene scene;
  private final PlayerVisibilityLeases visibility;
  private final ProtocolPacketOutput output;
  private final Viewers viewers;

  public BukkitCorpseAccess(
      ArenaEventLoop loop,
      LegacyCorpseScene scene,
      PlayerVisibilityLeases visibility,
      ProtocolPacketOutput output,
      Viewers viewers) {
    this.loop = Objects.requireNonNull(loop);
    this.scene = Objects.requireNonNull(scene);
    this.visibility = Objects.requireNonNull(visibility);
    this.output = Objects.requireNonNull(output);
    this.viewers = Objects.requireNonNull(viewers);
    Checks.require(loop.matchId().equals(scene.match), "Corpse arena scene mismatch");
  }

  private static void primary() {
    Checks.require(Bukkit.isPrimaryThread(), "Corpse access off server thread");
  }

  public boolean eligible(ClientChunkTracker.Ticket ticket, LegacyCorpseView view) {
    primary();
    if (!ticket.frame.match.equals(scene.match)
        || !ticket.frame.world.equals(scene.world)
        || !output.current(ticket)
        || !scene.current(view)) return false;
    Player viewer = viewers.viewer(ticket);
    if (viewer == null
        || !viewer.isOnline()
        || !viewer.getUniqueId().equals(ticket.frame.viewer)
        || !viewer.getWorld().getUID().equals(scene.world)) return false;
    boolean member = false;
    if (loop.flow().roster().contains(ticket.frame.viewer)
        && loop.currentConnection(ticket.frame.viewer, ticket.frame.connection)) {
      PlayerSession p = loop.life().player(ticket.frame.viewer);
      member = p.connected() && !p.permanentlyLeft();
    }
    if (!member && !viewers.spectator(ticket)) return false;
    Location camera = viewer.getLocation();
    return withinRange(new Vec3(camera.getX(), camera.getY(), camera.getZ()), view.feet);
  }

  public static boolean withinRange(Vec3 viewerFeet, Vec3 downFeet) {
    return viewerFeet.distanceSquared(downFeet) <= 48D * 48D;
  }

  public boolean hide(ClientChunkTracker.Ticket ticket, UUID actor) {
    primary();
    return visibility.acquire(ticket.frame, ticket, actor);
  }

  public boolean reveal(
      ClientChunkTracker.Ticket owner, ClientChunkTracker.Ticket current, UUID actor) {
    primary();
    Checks.require(
        owner.frame.viewer.equals(current.frame.viewer)
            && owner.frame.connection == current.frame.connection,
        "Foreign corpse visibility release");
    return visibility.release(current.frame, owner, actor);
  }

  public LegacyCorpseProjection.Delivery oldDelivery(
      ClientChunkTracker.Ticket source, net.minecraft.server.v1_8_R3.Packet<?> packet) {
    primary();
    return output.oldDelivery(source, packet);
  }
}

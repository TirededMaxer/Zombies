package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/** Actual legacy visibility relation, with a separate confirmed client overlay for self. */
public final class BukkitVisibilityPort implements PlayerVisibilityLeases.Port {
  public interface Bindings {
    /**
     * Exact current viewer/connection/world/match/generation, including protected return frames.
     */
    Player viewer(LegacyPacketSender.Frame frame);

    /** Only a currently bound actor in this viewer's match; retained offline corpses are null. */
    Player actor(LegacyPacketSender.Frame viewer, UUID actor);

    boolean externallyProtected(LegacyPacketSender.Frame frame, UUID actor);

    ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame);
  }

  private final Bindings bindings;
  private final BukkitSelfConcealment self;
  private final ProtocolPacketOutput output;

  private static final class Hide {
    Packet<?> pending;
    Object subject, confirmed;
    int id, confirmedId;
    boolean tabAdded, tabPending, preserveTab;
    Object tabSubject;
    LegacyPacketFactory.PlayerInfo realTab;
  }

  private final Map<ClientChunkTracker.Ticket, Map<UUID, Hide>> hides = new IdentityHashMap<>();

  public BukkitVisibilityPort(
      Bindings bindings, BukkitSelfConcealment self, ProtocolPacketOutput output) {
    this.bindings = Objects.requireNonNull(bindings);
    this.self = Objects.requireNonNull(self);
    this.output = Objects.requireNonNull(output);
  }

  private static void primary() {
    Checks.require(Bukkit.isPrimaryThread(), "Bukkit visibility off server thread");
  }

  private Player viewer(LegacyPacketSender.Frame frame) {
    Player player = bindings.viewer(frame);
    return player != null
            && player.isOnline()
            && player.getUniqueId().equals(frame.viewer)
            && player.getWorld().getUID().equals(frame.world)
        ? player
        : null;
  }

  private static CraftPlayer actor(UUID actor, Object subject) {
    Player player = Bukkit.getPlayer(actor);
    if (!(player instanceof CraftPlayer) || !player.isOnline()) return null;
    CraftPlayer craft = (CraftPlayer) player;
    return craft.getHandle().playerConnection != null
            && craft.getHandle().playerConnection.networkManager == subject
        ? craft
        : null;
  }

  public boolean current(LegacyPacketSender.Frame frame) {
    primary();
    return viewer(frame) != null;
  }

  public Object subject(LegacyPacketSender.Frame frame, UUID actor) {
    primary();
    Player player = bindings.actor(frame, actor);
    if (!(player instanceof CraftPlayer) || !player.isOnline()) return null;
    PlayerConnection connection = ((CraftPlayer) player).getHandle().playerConnection;
    return connection == null ? null : connection.networkManager;
  }

  public boolean visible(LegacyPacketSender.Frame frame, UUID actor, Object subject) {
    primary();
    Player viewer = viewer(frame);
    CraftPlayer target = actor(actor, subject);
    Checks.require(viewer != null && target != null, "Expired visibility subject");
    return viewer.getUniqueId().equals(actor) ? !self.wanted(viewer) : viewer.canSee(target);
  }

  public boolean hide(
      LegacyPacketSender.Frame frame, UUID actor, Object subject, boolean originallyVisible) {
    primary();
    Player viewer = viewer(frame);
    CraftPlayer target = actor(actor, subject);
    if (viewer == null) return false;
    if (target == null) return true; // Old target connection is gone; never show its replacement.
    ClientChunkTracker.Ticket ticket = bindings.ticket(frame);
    if (ticket == null || !ticket.frame.equals(frame) || !output.current(ticket)) return false;
    if (viewer.getUniqueId().equals(actor)) return self.set(viewer, ticket, true);
    if (!settleOld(ticket, actor)) return false;
    Hide hide =
        hides.computeIfAbsent(ticket, t -> new HashMap<>()).computeIfAbsent(actor, a -> new Hide());
    if (hide.pending != null && !drain(ticket, hide)) return false;
    boolean wasVisible = viewer.canSee(target);
    if (hide.tabSubject != subject) {
      hide.tabSubject = subject;
      hide.preserveTab = originallyVisible;
      hide.tabAdded = false;
      EntityPlayer nativePlayer = target.getHandle();
      hide.realTab =
          LegacyPacketFactory.PlayerInfo.nativeDisplay(
              nativePlayer.getProfile(),
              nativePlayer.playerInteractManager.getGameMode(),
              nativePlayer.ping,
              nativePlayer.getPlayerListName());
    }
    viewer.hidePlayer(target);
    if (viewer.canSee(target)) return false;
    // Bukkit's relation prevents future tracking; this confirmed destroy covers an existing model
    // even if a third-party packet listener refused Bukkit's unobserved internal destroy.
    if (wasVisible) {
      hide.confirmed = null;
      hide.tabAdded = false;
    }
    if (hide.confirmed != subject || hide.confirmedId != target.getEntityId()) {
      hide.subject = subject;
      hide.id = target.getEntityId();
      hide.tabPending = false;
      hide.pending = LegacyPacketFactory.destroy(hide.id);
      if (!drain(ticket, hide)) return false;
    }
    if (hide.preserveTab && !hide.tabAdded) {
      hide.tabPending = true;
      hide.pending =
          LegacyPacketFactory.playerInfo(
              PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
              Collections.singletonList(hide.realTab));
      if (!drain(ticket, hide)) return false;
    }
    return true;
  }

  public boolean show(LegacyPacketSender.Frame frame, UUID actor, Object subject) {
    primary();
    Player viewer = viewer(frame);
    CraftPlayer target = actor(actor, subject);
    if (viewer == null) return false;
    if (target == null) return true;
    if (viewer.getUniqueId().equals(actor)) {
      ClientChunkTracker.Ticket ticket = bindings.ticket(frame);
      return ticket != null && ticket.frame.equals(frame) && self.set(viewer, ticket, false);
    }
    viewer.showPlayer(target);
    return viewer.canSee(target); // Server relation evidence, not a client spawn acknowledgement.
  }

  public boolean externallyProtected(LegacyPacketSender.Frame frame, UUID actor) {
    primary();
    // Removing our self overlay sends the current native flags, preserving server invisibility.
    return !actor.equals(frame.viewer) && bindings.externallyProtected(frame, actor);
  }

  private boolean drain(ClientChunkTracker.Ticket ticket, Hide hide) {
    if (!output.state(ticket, hide.pending)) return false;
    if (hide.tabPending) hide.tabAdded = true;
    else {
      hide.confirmed = hide.subject;
      hide.confirmedId = hide.id;
    }
    hide.pending = null;
    return true;
  }

  private boolean settleOld(ClientChunkTracker.Ticket current, UUID actor) {
    for (Map.Entry<ClientChunkTracker.Ticket, Map<UUID, Hide>> row : hides.entrySet()) {
      ClientChunkTracker.Ticket source = row.getKey();
      if (source == current
          || !source.frame.viewer.equals(current.frame.viewer)
          || source.frame.connection != current.frame.connection) continue;
      Hide hide = row.getValue().get(actor);
      if (hide != null && hide.pending != null) {
        LegacyCorpseProjection.Delivery result = output.oldDelivery(source, hide.pending);
        if (result == LegacyCorpseProjection.Delivery.PENDING) return false;
        hide.pending = null;
      }
    }
    return true;
  }

  public boolean settle(LegacyPacketSender.Frame frame, UUID actor) {
    primary();
    ClientChunkTracker.Ticket ticket = bindings.ticket(frame);
    if (ticket == null || !output.current(ticket) || !settleOld(ticket, actor)) return false;
    Map<UUID, Hide> rows = hides.get(ticket);
    Hide hide = rows == null ? null : rows.get(actor);
    return hide == null || hide.pending == null || drain(ticket, hide);
  }

  public void released(LegacyPacketSender.Frame frame, UUID actor) {
    primary();
    for (Map.Entry<ClientChunkTracker.Ticket, Map<UUID, Hide>> row :
        new ArrayList<>(hides.entrySet())) {
      if (row.getKey().frame.viewer.equals(frame.viewer)
          && row.getKey().frame.connection == frame.connection) {
        row.getValue().remove(actor);
        if (row.getValue().isEmpty()) hides.remove(row.getKey());
      }
    }
  }

  public void disconnected(UUID viewer, long connection) {
    primary();
    hides.keySet().removeIf(t -> t.frame.viewer.equals(viewer) && t.frame.connection == connection);
  }
}

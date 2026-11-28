package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.*;
import com.comphenix.protocol.events.NetworkMarker;
import com.comphenix.protocol.events.PacketContainer;
import io.github.tirededmaxer.zombies.core.Checks;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Real ProtocolLib send boundary. A frame must still be bound to its exact viewer/session/world.
 */
public final class LegacyPacketSender {
  public static final class Frame {
    public final UUID viewer, world, match;
    public final long connection, generation;

    public Frame(UUID viewer, UUID world, UUID match, long connection, long generation) {
      this.viewer = Objects.requireNonNull(viewer);
      this.world = Objects.requireNonNull(world);
      this.match = Objects.requireNonNull(match);
      Checks.require(connection > 0 && generation >= 0, "Invalid presentation frame");
      this.connection = connection;
      this.generation = generation;
    }

    @Override
    public boolean equals(Object other) {
      if (!(other instanceof Frame)) return false;
      Frame frame = (Frame) other;
      return viewer.equals(frame.viewer)
          && world.equals(frame.world)
          && match.equals(frame.match)
          && connection == frame.connection
          && generation == frame.generation;
    }

    @Override
    public int hashCode() {
      return Objects.hash(viewer, world, match, connection, generation);
    }
  }

  public interface Guard {
    /**
     * Includes current match/generation, connection handle, world ownership and channel readiness.
     */
    boolean current(Player player, Frame frame);
  }

  private final ProtocolManager protocol;
  private final Guard guard;

  public LegacyPacketSender(ProtocolManager protocol, Guard guard) {
    this.protocol = Objects.requireNonNull(protocol);
    this.guard = Objects.requireNonNull(guard);
  }

  public boolean send(Player player, Frame frame, Packet<?> packet)
      throws InvocationTargetException {
    return submit(player, frame, packet, null);
  }

  /** Queue admission only. Use a receipt-backed output before recording delivery. */
  public boolean submit(Player player, Frame frame, Packet<?> packet, NetworkMarker marker)
      throws InvocationTargetException {
    Checks.require(Bukkit.isPrimaryThread(), "Packet send off server thread");
    Objects.requireNonNull(player);
    Objects.requireNonNull(frame);
    Objects.requireNonNull(packet);
    if (!player.isOnline()
        || !player.getUniqueId().equals(frame.viewer)
        || !player.getWorld().getUID().equals(frame.world)
        || !guard.current(player, frame)) return false;
    protocol.sendServerPacket(player, new PacketContainer(type(packet), packet), marker, true);
    return true; // Submitted, not a transport or client acknowledgement.
  }

  public static PacketType type(Packet<?> p) {
    Class<?> c = Objects.requireNonNull(p).getClass();
    if (c == PacketPlayOutCustomPayload.class) return PacketType.Play.Server.CUSTOM_PAYLOAD;
    if (c == PacketPlayOutSetSlot.class) return PacketType.Play.Server.SET_SLOT;
    if (c == PacketPlayOutChat.class) return PacketType.Play.Server.CHAT;
    if (c == PacketPlayOutAnimation.class) return PacketType.Play.Server.ANIMATION;
    if (c == PacketPlayOutEntityStatus.class) return PacketType.Play.Server.ENTITY_STATUS;
    if (c == PacketPlayOutSpawnEntity.class) return PacketType.Play.Server.SPAWN_ENTITY;
    if (c == PacketPlayOutEntityVelocity.class) return PacketType.Play.Server.ENTITY_VELOCITY;
    if (c == PacketPlayOutTitle.class) return PacketType.Play.Server.TITLE;
    if (c == PacketPlayOutBed.class) return PacketType.Play.Server.BED;
    if (c == PacketPlayOutEntityEquipment.class) return PacketType.Play.Server.ENTITY_EQUIPMENT;
    if (c == PacketPlayOutEntityMetadata.class) return PacketType.Play.Server.ENTITY_METADATA;
    if (c == PacketPlayOutSpawnEntityLiving.class)
      return PacketType.Play.Server.SPAWN_ENTITY_LIVING;
    if (c == PacketPlayOutNamedEntitySpawn.class) return PacketType.Play.Server.NAMED_ENTITY_SPAWN;
    if (c == PacketPlayOutEntityTeleport.class) return PacketType.Play.Server.ENTITY_TELEPORT;
    if (c == PacketPlayOutEntityHeadRotation.class)
      return PacketType.Play.Server.ENTITY_HEAD_ROTATION;
    if (c == PacketPlayOutEntityDestroy.class) return PacketType.Play.Server.ENTITY_DESTROY;
    if (c == PacketPlayOutBlockChange.class) return PacketType.Play.Server.BLOCK_CHANGE;
    if (c == PacketPlayOutNamedSoundEffect.class) return PacketType.Play.Server.NAMED_SOUND_EFFECT;
    if (c == PacketPlayOutWorldParticles.class) return PacketType.Play.Server.WORLD_PARTICLES;
    if (c == PacketPlayOutPlayerInfo.class) return PacketType.Play.Server.PLAYER_INFO;
    if (c == PacketPlayOutWorldBorder.class) return PacketType.Play.Server.WORLD_BORDER;
    if (c == PacketPlayOutScoreboardObjective.class)
      return PacketType.Play.Server.SCOREBOARD_OBJECTIVE;
    if (c == PacketPlayOutScoreboardScore.class) return PacketType.Play.Server.SCOREBOARD_SCORE;
    if (c == PacketPlayOutScoreboardTeam.class) return PacketType.Play.Server.SCOREBOARD_TEAM;
    if (c == PacketPlayOutScoreboardDisplayObjective.class)
      return PacketType.Play.Server.SCOREBOARD_DISPLAY_OBJECTIVE;
    throw new IllegalArgumentException("Unsupported fixed native packet " + c.getName());
  }
}

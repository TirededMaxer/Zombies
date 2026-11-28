package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;

/** Read-only real world substrate plus confirmed packet output. Never calls a world setter. */
public final class BukkitVirtualBlockPort implements VirtualBlockOverlay.Port {
  public interface ConfirmedOutput {
    boolean send(ClientChunkTracker.Ticket ticket, PacketPlayOutBlockChange packet);
  }

  private final CraftWorld world;
  private final ClientChunkTracker chunks;
  private final Predicate<ClientChunkTracker.Ticket> guard;
  private final ConfirmedOutput output;
  private final Field tile;

  public BukkitVirtualBlockPort(
      CraftWorld world,
      ClientChunkTracker chunks,
      Predicate<ClientChunkTracker.Ticket> guard,
      ConfirmedOutput output) {
    this.world = Objects.requireNonNull(world);
    this.chunks = Objects.requireNonNull(chunks);
    this.guard = Objects.requireNonNull(guard);
    this.output = Objects.requireNonNull(output);
    try {
      tile = Block.class.getDeclaredField("isTileEntity");
      Checks.require(
          tile.getType() == boolean.class && !Modifier.isStatic(tile.getModifiers()),
          "Native tile flag mismatch");
      tile.setAccessible(true);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Native tile flag binding", e);
    }
  }

  private static void primary() {
    Checks.require(Bukkit.isPrimaryThread(), "Virtual blocks off server thread");
  }

  @Override
  public boolean current(ClientChunkTracker.Ticket ticket) {
    primary();
    return chunks.current(ticket)
        && world.getUID().equals(ticket.frame.world)
        && guard.test(ticket);
  }

  @Override
  public boolean known(ClientChunkTracker.Ticket ticket, BlockPos position) {
    primary();
    return current(ticket)
        && position.y >= 0
        && position.y <= 255
        && chunks.known(ticket, Math.floorDiv(position.x, 16), Math.floorDiv(position.z, 16))
        && world.isChunkLoaded(Math.floorDiv(position.x, 16), Math.floorDiv(position.z, 16));
  }

  private IBlockData data(ClientChunkTracker.Ticket ticket, BlockPos position) {
    Checks.require(known(ticket, position), "Unknown/unloaded virtual block column");
    return world.getHandle().getType(new BlockPosition(position.x, position.y, position.z));
  }

  @Override
  public boolean permitted(ClientChunkTracker.Ticket ticket, BlockPos position) {
    primary();
    if (!known(ticket, position)) return false;
    try {
      return !tile.getBoolean(data(ticket, position).getBlock());
    } catch (IllegalAccessException e) {
      throw new IllegalStateException("Native tile flag access", e);
    }
  }

  @Override
  public LegacyBlockState live(ClientChunkTracker.Ticket ticket, BlockPos position) {
    primary();
    Checks.require(
        permitted(ticket, position), "Tile entity restore requires a full tile protocol");
    IBlockData data = data(ticket, position);
    return new LegacyBlockState(
        position, Block.getId(data.getBlock()), data.getBlock().toLegacyData(data));
  }

  @Override
  public boolean send(ClientChunkTracker.Ticket ticket, LegacyBlockState state) {
    primary();
    if (!known(ticket, state.position)) return false;
    Checks.require(permitted(ticket, state.position), "Virtual bed substrate became a tile entity");
    Block block = Block.getById(state.id);
    Checks.require(block != null && Block.getId(block) == state.id, "Unknown native block ID");
    IBlockData data = block.fromLegacyData(state.data);
    Checks.require(
        block.toLegacyData(data) == state.data && Block.d.b(data) >= 0,
        "Noncanonical native block data");
    return output.send(ticket, LegacyPacketFactory.block(state.position, data));
  }
}

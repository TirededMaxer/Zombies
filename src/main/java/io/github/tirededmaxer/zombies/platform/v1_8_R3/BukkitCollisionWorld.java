package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.lang.reflect.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;

/** Every Bukkit/NMS call is confined here and guarded against implicit unloaded-chunk access. */
public final class BukkitCollisionWorld implements CollisionWorld {
  private final World world;
  private final Object handle;
  private final NativeCollisionBinding nativeCollision;
  private int mutationDepth;

  public BukkitCollisionWorld(World world) {
    requireMain();
    this.world = Objects.requireNonNull(world);
    if (!world.getClass().getPackage().getName().equals("org.bukkit.craftbukkit.v1_8_R3"))
      throw new IllegalArgumentException("Unsupported CraftWorld " + world.getClass());
    try {
      handle = world.getClass().getMethod("getHandle").invoke(world);
      nativeCollision = new NativeCollisionBinding(world.getClass().getClassLoader());
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Cannot bind v1_8_R3 collision adapter", e);
    }
  }

  public World bukkitWorld() {
    return world;
  }

  public boolean mutating() {
    return mutationDepth > 0;
  }

  private static void requireMain() {
    if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Bukkit access off main thread");
  }

  private void requireLoaded(BlockPos p) {
    requireMain();
    if (!world.isChunkLoaded(Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16)))
      throw new IllegalStateException("Missing collision chunk at " + p);
  }

  @Override
  public boolean chunkLoaded(int x, int z) {
    requireMain();
    return world.isChunkLoaded(x, z);
  }

  @Override
  public List<Bounds> blockBoxes(BlockPos p) {
    requireLoaded(p);
    if (p.y < 0 || p.y > 255) return Collections.emptyList();
    for (int dx = -1; dx <= 1; dx++)
      for (int dz = -1; dz <= 1; dz++) requireLoaded(p.offset(dx, 0, dz));
    return nativeCollision.query(handle, p);
  }

  @Override
  public boolean hazardous(BlockPos p) {
    if (p.y < 0 || p.y > 255) return false;
    int id = readBlock(p).id;
    return id == 8 || id == 9 || id == 10 || id == 11 || id == 51 || id == 81;
  }

  @Override
  public LegacyBlockState readBlock(BlockPos p) {
    requireLoaded(p);
    if (p.y < 0 || p.y > 255) return new LegacyBlockState(p, 0, 0);
    Block block = world.getBlockAt(p.x, p.y, p.z);
    return new LegacyBlockState(p, block.getTypeId(), block.getData() & 15);
  }

  @Override
  public void writeBlock(LegacyBlockState state) {
    requireLoaded(state.position);
    if (state.position.y < 0 || state.position.y > 255)
      throw new IllegalArgumentException("Block outside world height");
    mutationDepth++;
    try {
      Block block = world.getBlockAt(state.position.x, state.position.y, state.position.z);
      if (!readBlock(state.position).equals(state)
          && !block.setTypeIdAndData(state.id, (byte) state.data, false))
        throw new IllegalStateException("Native block update rejected");
      if (!readBlock(state.position).equals(state))
        throw new IllegalStateException("Native block update mismatch");
    } finally {
      mutationDepth--;
    }
  }
}

package io.github.tirededmaxer.zombies.platform;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.List;

/** Main-thread world port. Never generates terrain or supplies guessed full-cube shapes. */
public interface CollisionWorld {
  boolean chunkLoaded(int chunkX, int chunkZ);

  List<Bounds> blockBoxes(BlockPos block);

  boolean hazardous(BlockPos block);

  LegacyBlockState readBlock(BlockPos block);

  void writeBlock(LegacyBlockState state);
}

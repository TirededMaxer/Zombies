package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;
import java.util.function.Predicate;

/**
 * Window-only original board exceptions for a ray starting in the owning opened room's interior.
 */
public final class WindowBulletPolicy {
  private final SpatialDefinition spatial;
  private final RegionGraph regions;
  private final CollisionWorld world;

  public WindowBulletPolicy(SpatialDefinition spatial, RegionGraph regions, CollisionWorld world) {
    this.spatial = Objects.requireNonNull(spatial);
    this.regions = Objects.requireNonNull(regions);
    this.world = Objects.requireNonNull(world);
  }

  public Predicate<BlockPos> from(Vec3 origin) {
    Objects.requireNonNull(origin);
    Set<BlockPos> ignored = new HashSet<>();
    String room = regions.regionAt(origin);
    if (room == null || !regions.isOpen(room)) return p -> false;
    for (SpatialDefinition.Window window : spatial.windows.values()) {
      if (!window.region.equals(room)) continue;
      Vec3 normal = window.landing.subtract(window.spawn);
      Vec3 offset = origin.subtract(window.breakAnchor);
      if (normal.x * normal.x + normal.z * normal.z <= 1e-12) continue;
      // Use the horizontal window plane. Head height does not change which side a ray starts on.
      if (offset.x * normal.x + offset.z * normal.z < -1e-9) continue;
      for (LegacyBlockState board : window.boards) {
        BlockPos p = board.position;
        if (world.chunkLoaded(Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16))
            && board.equals(world.readBlock(p))) ignored.add(p);
      }
    }
    Set<BlockPos> snapshot = Collections.unmodifiableSet(ignored);
    return snapshot::contains;
  }
}

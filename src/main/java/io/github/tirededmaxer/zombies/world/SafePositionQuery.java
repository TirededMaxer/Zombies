package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Deterministic local placement and recovery onto real floors in allowed regions. */
public final class SafePositionQuery {
  private final SpatialDefinition spatial;
  private final RegionGraph regions;
  private final CollisionWorld world;

  public SafePositionQuery(SpatialDefinition spatial, RegionGraph regions, CollisionWorld world) {
    this.spatial = spatial;
    this.regions = regions;
    this.world = world;
  }

  public static Bounds body(Vec3 feet, double width, double height) {
    Checks.require(width > 0 && height > 0, "invalid body size");
    return new Bounds(
        new Vec3(feet.x - width / 2, feet.y, feet.z - width / 2),
        new Vec3(feet.x + width / 2, feet.y + height, feet.z + width / 2));
  }

  public boolean safe(
      Vec3 feet,
      double width,
      double height,
      Set<String> allowed,
      Collection<Vec3> avoid,
      double avoidRadius) {
    if (!spatial.gameplayBounds.contains(feet)) return false;
    String region = regions.regionAt(feet);
    if (region == null || !allowed.contains(region)) return false;
    for (Vec3 p : avoid) if (feet.distanceSquared(p) < avoidRadius * avoidRadius) return false;
    return StandingSpace.safe(world, feet, width, height);
  }

  public Optional<Vec3> find(
      Vec3 preferred,
      double width,
      double height,
      Set<String> allowed,
      Collection<Vec3> avoid,
      double avoidRadius) {
    if (safe(preferred, width, height, allowed, avoid, avoidRadius)) return Optional.of(preferred);
    int baseX = (int) Math.floor(preferred.x), baseZ = (int) Math.floor(preferred.z);
    for (int shell = 0; shell <= 3; shell++) {
      List<Vec3> candidates = new ArrayList<>();
      for (int dx = -shell; dx <= shell; dx++)
        for (int dz = -shell; dz <= shell; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) != shell) continue;
          double x = baseX + dx + .5, z = baseZ + dz + .5;
          for (double y :
              regions.surfaces(
                  new BlockPos(baseX + dx, (int) Math.floor(preferred.y), baseZ + dz), x, z)) {
            if (Math.abs(y - preferred.y) <= 2) candidates.add(new Vec3(x, y, z));
          }
        }
      candidates.sort(
          Comparator.comparingDouble((Vec3 p) -> p.distanceSquared(preferred))
              .thenComparingDouble(p -> Math.abs(p.y - preferred.y))
              .thenComparing((Vec3 p) -> -p.y)
              .thenComparingDouble(p -> p.x)
              .thenComparingDouble(p -> p.z));
      for (Vec3 candidate : candidates)
        if (safe(candidate, width, height, allowed, avoid, avoidRadius))
          return Optional.of(candidate);
    }
    return Optional.empty();
  }

  /** Recovery/drop placement can outlive the local search's height and radius limits. */
  public Optional<Vec3> findOnRegionFloor(
      Vec3 preferred, double width, double height, Set<String> allowed,
      Collection<Vec3> avoid, double avoidRadius) {
    Optional<Vec3> nearby = find(preferred, width, height, allowed, avoid, avoidRadius);
    if (nearby.isPresent()) return nearby;
    List<BlockPos> floors = new ArrayList<>();
    for (String region : allowed) floors.addAll(spatial.regions.get(region).floorCells);
    floors.sort(
        Comparator.comparingDouble((BlockPos p) ->
                new Vec3(p.x + .5, p.y, p.z + .5).distanceSquared(preferred))
            .thenComparingInt(p -> p.x).thenComparingInt(p -> p.y).thenComparingInt(p -> p.z));
    for (BlockPos proxy : floors) {
      double x = proxy.x + .5, z = proxy.z + .5;
      List<Double> heights = regions.surfaces(proxy, x, z);
      heights.sort(Comparator.comparingDouble(y -> Math.abs(y - preferred.y)));
      for (double y : heights) {
        Vec3 point = new Vec3(x, y, z);
        if (safe(point, width, height, allowed, avoid, avoidRadius)) return Optional.of(point);
      }
    }
    return Optional.empty();
  }
}

package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;
import java.util.function.Predicate;

/**
 * Outside-arena original/lobby search: Euclidean horizontal radius3, vertical +/-2, actual shapes.
 */
public final class ExternalSafePositionQuery {
  private final CollisionWorld world;
  private final Predicate<Vec3> eligible;

  public ExternalSafePositionQuery(CollisionWorld world, Predicate<Vec3> eligible) {
    this.world = Objects.requireNonNull(world);
    this.eligible = Objects.requireNonNull(eligible);
  }

  public boolean safe(Vec3 feet) {
    return eligible.test(feet) && StandingSpace.safe(world, feet, .6, 1.8);
  }

  public Optional<Vec3> find(Vec3 preferred) {
    if (Math.abs(preferred.x) > 29999983
        || Math.abs(preferred.z) > 29999983
        || preferred.y < -3
        || preferred.y > 258) return Optional.empty();
    if (safe(preferred)) return Optional.of(preferred);
    List<Vec3> candidates = new ArrayList<>();
    int x0 = (int) Math.floor(preferred.x),
        z0 = (int) Math.floor(preferred.z),
        y0 = (int) Math.floor(preferred.y);
    for (int x = x0 - 3; x <= x0 + 3; x++)
      for (int z = z0 - 3; z <= z0 + 3; z++) {
        double px = x + .5, pz = z + .5;
        if ((px - preferred.x) * (px - preferred.x) + (pz - preferred.z) * (pz - preferred.z) > 9)
          continue;
        boolean loaded = true;
        for (int dx = -1; dx <= 1; dx++)
          for (int dz = -1; dz <= 1; dz++)
            if (!world.chunkLoaded(Math.floorDiv(x + dx, 16), Math.floorDiv(z + dz, 16)))
              loaded = false;
        if (!loaded) continue;
        Set<Double> surfaces = new TreeSet<>();
        for (int y = Math.max(0, y0 - 3); y <= Math.min(255, y0 + 2); y++)
          for (Bounds shape : world.blockBoxes(new BlockPos(x, y, z)))
            if (shape.min.x <= px
                && shape.max.x >= px
                && shape.min.z <= pz
                && shape.max.z >= pz
                && Math.abs(shape.max.y - preferred.y) <= 2) surfaces.add(shape.max.y);
        for (double y : surfaces) candidates.add(new Vec3(px, y, pz));
      }
    candidates.sort(
        Comparator.comparingDouble((Vec3 p) -> p.distanceSquared(preferred))
            .thenComparingDouble(p -> Math.abs(p.y - preferred.y))
            .thenComparingDouble(p -> -p.y)
            .thenComparingDouble(p -> p.x)
            .thenComparingDouble(p -> p.z));
    for (Vec3 p : candidates) if (safe(p)) return Optional.of(p);
    return Optional.empty();
  }
}

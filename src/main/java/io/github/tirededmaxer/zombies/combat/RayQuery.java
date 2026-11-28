package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;
import java.util.function.Predicate;

/** Supercover DDA + native block AABBs; equal axis crossings include touched side cells. */
public final class RayQuery {
  public static final class BlockHit {
    public final BlockPos block;
    public final Bounds shape;
    public final double distance;
    public final Vec3 point;

    BlockHit(BlockPos b, Bounds s, double t, Vec3 p) {
      block = b;
      shape = s;
      distance = t;
      point = p;
    }
  }

  private static final double EPS = 1e-9;
  private final CollisionWorld world;

  public RayQuery(CollisionWorld world) {
    this.world = Objects.requireNonNull(world);
  }

  public BlockHit firstBlock(
      Vec3 origin, Vec3 direction, double range, Predicate<BlockPos> ignored) {
    return query(origin, direction, range, 0, ignored);
  }

  public BlockHit sweepBlock(
      Vec3 origin, Vec3 direction, double range, double radius, Predicate<BlockPos> ignored) {
    Checks.require(radius >= 0 && radius <= 1, "Unsupported sweep radius");
    return query(origin, direction, range, radius, ignored);
  }

  private BlockHit query(
      Vec3 origin, Vec3 direction, double range, double radius, Predicate<BlockPos> ignored) {
    Checks.require(range >= 0 && Double.isFinite(range), "invalid ray range");
    Vec3 d = direction.normalize();
    BlockPos cell = BlockPos.floor(origin);
    int[] steps = {step(d.x), step(d.y), step(d.z)};
    double[] coords = {origin.x, origin.y, origin.z}, components = {d.x, d.y, d.z};
    int[] current = {cell.x, cell.y, cell.z};
    double[] next = new double[3], delta = new double[3];
    for (int a = 0; a < 3; a++) {
      if (steps[a] == 0) {
        next[a] = delta[a] = Double.POSITIVE_INFINITY;
      } else {
        delta[a] = Math.abs(1 / components[a]);
        next[a] = ((steps[a] > 0 ? current[a] + 1 : current[a]) - coords[a]) / components[a];
      }
    }
    Set<BlockPos> visited = new HashSet<>();
    BlockHit best = visit(origin, d, range, radius, cell, ignored, visited, null);
    int limit = 3 * (int) Math.ceil(range) + 12;
    for (int count = 0; count < limit; count++) {
      double t = Math.min(next[0], Math.min(next[1], next[2]));
      if (t > range + EPS || best != null && t > best.distance + EPS || !Double.isFinite(t)) break;
      int mask = 0;
      for (int a = 0; a < 3; a++) if (Math.abs(next[a] - t) <= EPS) mask |= 1 << a;
      for (int subset = 1; subset < 8; subset++)
        if ((subset & mask) == subset) {
          BlockPos touched =
              new BlockPos(
                  current[0] + ((subset & 1) != 0 ? steps[0] : 0),
                  current[1] + ((subset & 2) != 0 ? steps[1] : 0),
                  current[2] + ((subset & 4) != 0 ? steps[2] : 0));
          best = visit(origin, d, range, radius, touched, ignored, visited, best);
        }
      for (int a = 0; a < 3; a++)
        if ((mask & (1 << a)) != 0) {
          current[a] += steps[a];
          next[a] += delta[a];
        }
    }
    return best;
  }

  private BlockHit visit(
      Vec3 origin,
      Vec3 d,
      double range,
      double radius,
      BlockPos cell,
      Predicate<BlockPos> ignored,
      Set<BlockPos> visited,
      BlockHit best) {
    int margin = radius > 0 ? 1 : 0;
    for (int dx = -margin; dx <= margin; dx++)
      for (int dz = -margin; dz <= margin; dz++)
        for (int below = -margin; below <= 1 + margin; below++) {
          BlockPos p = cell.offset(dx, -below, dz);
          if (!visited.add(p) || ignored.test(p)) continue;
          if (!world.chunkLoaded(Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16)))
            throw new IllegalStateException("collision query into unloaded chunk " + p);
          for (Bounds box : world.blockBoxes(p)) {
            double t =
                radius == 0
                    ? box.ray(origin, d, range)
                    : SphereSweep.first(origin, d, range, radius, box);
            if (!Double.isFinite(t)) continue;
            if (best == null
                || t < best.distance - EPS
                || Math.abs(t - best.distance) <= EPS && p.compareTo(best.block) < 0)
              best = new BlockHit(p, box, t, origin.add(d.scale(t)));
          }
        }
    return best;
  }

  private static int step(double v) {
    return Math.abs(v) < 1e-12 ? 0 : v > 0 ? 1 : -1;
  }

  public boolean clear(Vec3 from, Vec3 to) {
    Vec3 delta = to.subtract(from);
    double distance = Math.sqrt(delta.lengthSquared());
    if (distance < 1e-12) return true;
    BlockHit hit = firstBlock(from, delta, distance, b -> false);
    return hit == null || hit.distance > distance - 1e-9;
  }

  public List<HostileHit> hostiles(
      Vec3 origin,
      Vec3 direction,
      double range,
      double radius,
      Collection<Hostile> hostiles,
      Predicate<BlockPos> ignored) {
    Vec3 d = direction.normalize();
    BlockHit block = firstBlock(origin, d, range, ignored);
    double stop = block == null ? range : block.distance;
    List<HostileHit> hits = new ArrayList<>();
    for (Hostile h : hostiles) {
      if (!h.alive()) continue;
      double t = h.bounds().expand(radius).ray(origin, d, range);
      if (Double.isFinite(t) && (block == null ? t <= range : t < stop - EPS))
        hits.add(new HostileHit(h, t, origin.add(d.scale(t))));
    }
    hits.sort(
        Comparator.comparingDouble((HostileHit h) -> h.distance)
            .thenComparingLong(h -> h.hostile.id));
    return Collections.unmodifiableList(hits);
  }

  public static final class HostileHit {
    public final Hostile hostile;
    public final double distance;
    public final Vec3 point;

    HostileHit(Hostile h, double t, Vec3 p) {
      hostile = h;
      distance = t;
      point = p;
    }
  }
}

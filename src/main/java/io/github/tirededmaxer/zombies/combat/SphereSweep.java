package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Exact moving sphere vs AABB: distance is piecewise quadratic, including rounded corners. */
public final class SphereSweep {
  private SphereSweep() {}

  public static double first(Vec3 start, Vec3 direction, double limit, double radius, Bounds box) {
    Checks.require(
        limit >= 0 && Double.isFinite(limit) && radius >= 0 && Double.isFinite(radius),
        "Invalid sphere sweep");
    if (radius == 0) return box.ray(start, direction, limit);
    double[] s = {start.x, start.y, start.z},
        d = {direction.x, direction.y, direction.z},
        min = {box.min.x, box.min.y, box.min.z},
        max = {box.max.x, box.max.y, box.max.z};
    TreeSet<Double> breaks = new TreeSet<>();
    breaks.add(0d);
    breaks.add(limit);
    for (int i = 0; i < 3; i++)
      if (Math.abs(d[i]) > 1e-12)
        for (double edge : new double[] {min[i], max[i]}) {
          double t = (edge - s[i]) / d[i];
          if (t > 0 && t < limit) breaks.add(t);
        }
    List<Double> times = new ArrayList<>(breaks);
    if (box.distanceSquared(start) <= radius * radius) return 0;
    for (int k = 0; k + 1 < times.size(); k++) {
      double lo = times.get(k),
          hi = times.get(k + 1),
          mid = (lo + hi) / 2,
          a = 0,
          b = 0,
          c = -radius * radius;
      for (int i = 0; i < 3; i++) {
        double p = s[i] + mid * d[i], offset;
        if (p < min[i]) offset = s[i] - min[i];
        else if (p > max[i]) offset = s[i] - max[i];
        else continue;
        a += d[i] * d[i];
        b += 2 * offset * d[i];
        c += offset * offset;
      }
      if (a * lo * lo + b * lo + c <= 1e-12) return lo;
      if (a <= 1e-24) continue;
      double disc = b * b - 4 * a * c;
      if (disc < -1e-12) continue;
      double root = (-b - Math.sqrt(Math.max(0, disc))) / (2 * a);
      if (root >= lo - 1e-9 && root <= hi + 1e-9) return Math.max(lo, Math.min(hi, root));
    }
    return Double.POSITIVE_INFINITY;
  }
}

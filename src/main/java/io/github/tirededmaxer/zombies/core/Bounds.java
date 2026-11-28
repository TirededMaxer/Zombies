package io.github.tirededmaxer.zombies.core;

/** Immutable closed collision AABB. Distance to its surface is zero inside. */
public final class Bounds {
  public final Vec3 min, max;

  public Bounds(Vec3 min, Vec3 max) {
    Checks.require(min.x <= max.x && min.y <= max.y && min.z <= max.z, "inverted bounds");
    this.min = min;
    this.max = max;
  }

  public Bounds expand(double r) {
    Checks.require(r >= 0, "negative radius");
    return new Bounds(min.add(new Vec3(-r, -r, -r)), max.add(new Vec3(r, r, r)));
  }

  public double distanceSquared(Vec3 p) {
    double x = Math.max(Math.max(min.x - p.x, 0), p.x - max.x),
        y = Math.max(Math.max(min.y - p.y, 0), p.y - max.y),
        z = Math.max(Math.max(min.z - p.z, 0), p.z - max.z);
    return x * x + y * y + z * z;
  }

  public boolean contains(Vec3 p) {
    return p.x >= min.x
        && p.x <= max.x
        && p.y >= min.y
        && p.y <= max.y
        && p.z >= min.z
        && p.z <= max.z;
  }

  public boolean overlaps(Bounds b) {
    return min.x < b.max.x
        && max.x > b.min.x
        && min.y < b.max.y
        && max.y > b.min.y
        && min.z < b.max.z
        && max.z > b.min.z;
  }

  /** Ray parameter t in [0,maxT]; the caller chooses unit or displacement direction. */
  public double ray(Vec3 start, Vec3 direction, double maxT) {
    Checks.require(maxT >= 0 && !Double.isNaN(maxT), "bad ray limit");
    double lo = 0, hi = maxT;
    double[] a = {start.x, start.y, start.z},
        d = {direction.x, direction.y, direction.z},
        mn = {min.x, min.y, min.z},
        mx = {max.x, max.y, max.z};
    for (int i = 0; i < 3; i++) {
      if (Math.abs(d[i]) < 1e-12) {
        if (a[i] < mn[i] || a[i] > mx[i]) return Double.POSITIVE_INFINITY;
      } else {
        double t1 = (mn[i] - a[i]) / d[i], t2 = (mx[i] - a[i]) / d[i];
        if (t1 > t2) {
          double tmp = t1;
          t1 = t2;
          t2 = tmp;
        }
        lo = Math.max(lo, t1);
        hi = Math.min(hi, t2);
        if (lo > hi) return Double.POSITIVE_INFINITY;
      }
    }
    return lo;
  }
}

package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.EffectContent.Preset;
import java.util.*;

/** Bounded deterministic sampling. No world reads, target search, or gameplay RNG. */
public final class EffectGeometry {
  private EffectGeometry() {}

  public static List<Vec3> sample(Preset p, EffectRequest r, int frame) {
    int cap = p.frameCap(frame);
    if (cap == 0) return Collections.emptyList();
    int elapsed = frame * p.interval;
    List<Vec3> points = new ArrayList<>();
    switch (p.geometry) {
      case LINE:
      case ACTUAL_HIT_RAY:
      case ACTUAL_PELLET_LINES:
      case SEGMENTED_CHAIN:
        Checks.require(!r.paths.isEmpty(), "Resolved effect paths required for " + p.id);
        int[] allocation = allocate(r.paths, cap, p.step);
        for (int segment = 0; segment < r.paths.size(); segment++) {
          EffectRequest.Segment s = r.paths.get(segment);
          double length = s.length();
          long raw = natural(length, p.step);
          Vec3 delta = s.end.subtract(s.start);
          Vec3 u = null, v = null;
          if (p.jitter > 0 && length > 1e-12) {
            Vec3 direction = delta.scale(1 / length);
            Vec3 helper = Math.abs(direction.y) > .99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            u = direction.cross(helper).normalize();
            v = direction.cross(u);
          }
          for (int j = 0; j < allocation[segment]; j++) {
            long index = index(j, allocation[segment], raw);
            double distance = Math.min(length, index * p.step);
            // Last natural sample is the exact endpoint, even for a non-step-aligned length.
            if (index == raw - 1 && raw > 1) distance = length;
            Vec3 point = length <= 1e-12 ? s.start : s.start.add(delta.scale(distance / length));
            if (u != null && index > 0 && index < raw - 1) {
              long seed = r.visualSeed ^ mix(segment) ^ mix(index);
              point =
                  point
                      .add(u.scale(unit(seed) * p.jitter))
                      .add(v.scale(unit(seed ^ 0x9e3779b97f4a7c15L) * p.jitter));
            }
            points.add(point);
          }
        }
        break;
      case HORIZONTAL_RING:
        double radius =
            p.radiusStart
                + (p.radiusEnd - p.radiusStart)
                    * (p.conditional ? 0 : (double) elapsed / p.duration);
        int count = Math.min(p.samples, cap);
        for (int j = 0; j < count; j++) {
          long i = index(j, count, p.samples);
          double a = 2 * Math.PI * i / p.samples;
          points.add(r.anchor.add(new Vec3(Math.cos(a) * radius, .12, Math.sin(a) * radius)));
        }
        break;
      case DOUBLE_HELIX:
        int n = Math.min(2 * p.strandSamples, cap);
        for (int j = 0; j < n; j++) {
          long i = index(j, n, 2L * p.strandSamples);
          int strand = (int) (i / p.strandSamples);
          double t = (double) (i % p.strandSamples) / (p.strandSamples - 1);
          double a = 2 * Math.PI * (p.turns * t + (double) elapsed / p.duration) + strand * Math.PI;
          points.add(
              r.anchor.add(new Vec3(p.radius * Math.cos(a), p.height * t, p.radius * Math.sin(a))));
        }
        break;
      case HIT_POINT:
        Checks.require(!r.hits.isEmpty(), "Actual hit surface required for " + p.id);
        for (int j = 0; j < cap; j++) points.add(r.hits.get(j % r.hits.size()));
        break;
      case POINT:
      case PROJECTILE_POSITION:
        for (int j = 0; j < cap; j++) points.add(r.anchor);
        break;
      default:
        throw new IllegalArgumentException("Unsupported effect geometry");
    }
    return Collections.unmodifiableList(points);
  }

  /** Exact step sequence plus endpoint, without allocating an unbounded raw ray. */
  private static long natural(double length, double step) {
    double ratio = length / step;
    Checks.require(Double.isFinite(ratio) && ratio < Long.MAX_VALUE / 2.0, "Effect step too small");
    long full = (long) Math.floor(ratio);
    return full + 1 + (full * step < length ? 1 : 0);
  }

  /** Largest remainder with initial one-per-ray and saturation at natural sample count. */
  public static int[] allocate(List<EffectRequest.Segment> paths, int cap, double step) {
    Checks.require(cap >= 0 && step > 0, "Invalid ray allocation");
    int[] a = new int[paths.size()];
    long[] limit = new long[paths.size()];
    int remaining = cap;
    if (paths.size() > cap) {
      for (int j = 0; j < cap; j++) a[(int) index(j, cap, paths.size())] = 1;
      return a;
    }
    for (int i = 0; i < paths.size(); i++) {
      limit[i] = natural(paths.get(i).length(), step);
      if (remaining > 0) {
        a[i] = 1;
        remaining--;
      }
    }
    while (remaining > 0) {
      List<Integer> active = new ArrayList<>();
      double sum = 0;
      for (int i = 0; i < paths.size(); i++)
        if (a[i] < limit[i]) {
          active.add(i);
          sum += paths.get(i).length();
        }
      if (active.isEmpty()) break;
      final double[] fractions = new double[paths.size()];
      int before = remaining, pool = remaining;
      for (int i : active) {
        double share = pool * (sum == 0 ? 1.0 / active.size() : paths.get(i).length() / sum);
        int grant = (int) Math.min(limit[i] - a[i], Math.floor(share));
        a[i] += grant;
        remaining -= grant;
        fractions[i] = share - Math.floor(share);
      }
      active.sort(
          (x, y) -> {
            int c = Double.compare(fractions[y], fractions[x]);
            return c == 0 ? Integer.compare(x, y) : c;
          });
      for (int i : active)
        if (remaining > 0 && a[i] < limit[i]) {
          a[i]++;
          remaining--;
        }
      Checks.require(remaining < before, "Ray quota made no progress");
    }
    return a;
  }

  /** Stable thinning includes both ends when at least two samples fit. */
  public static long index(int selected, int count, long raw) {
    Checks.require(
        count > 0 && selected >= 0 && selected < count && raw >= count,
        "Invalid effect thinning index");
    return count == 1 ? 0 : Math.round((double) selected * (raw - 1) / (count - 1));
  }

  private static long mix(long value) {
    value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
    value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
    return value ^ (value >>> 31);
  }

  private static double unit(long value) {
    return (mix(value) >>> 11) * 0x1.0p-52 - 1;
  }
}

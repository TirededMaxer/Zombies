package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.Vec3;

/** Tracks deviation from a native navigation leg, including shortcut legs spanning many cells. */
public final class NavigationLeg {
  private Object path;
  private int index = -1;
  private Vec3 start;

  public boolean offPath(Object nativePath, int nextIndex, Vec3 feet, Vec3 next) {
    if (path != nativePath || index != nextIndex) {
      path = nativePath;
      index = nextIndex;
      start = feet;
    }
    Vec3 direction = next.subtract(start);
    double length = direction.lengthSquared();
    Vec3 delta = feet.subtract(start);
    double along = length == 0 ? 0
        : Math.max(0, Math.min(1, delta.dot(direction) / length));
    return feet.distanceSquared(start.add(direction.scale(along))) > 2.25;
  }
}

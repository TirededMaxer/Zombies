package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;

public final class CombatMath {
  private CombatMath() {}

  public static double armor(double damage, double points) {
    Checks.require(damage >= 0 && points >= 0, "negative damage or armor");
    return Checks.finite(damage, "damage")
        * (1 - Math.min(20, Checks.finite(points, "armor")) / 25);
  }

  public static long gold(int base, boolean rangedHeadshot, boolean doubleGold) {
    Checks.require(base >= 0, "negative reward");
    return (long) Math.floor(base * (rangedHeadshot ? 1.5 : 1) * (doubleGold ? 2 : 1));
  }

  public static boolean headshot(Bounds box, Vec3 expandedHit, boolean smallChild) {
    if (smallChild) return false;
    double y = Math.max(box.min.y, Math.min(box.max.y, expandedHit.y));
    return y >= box.min.y + .7 * (box.max.y - box.min.y) && y <= box.max.y;
  }

  public static double blast(double damage, Vec3 center, Vec3 target, double radius) {
    Checks.require(radius > 0, "invalid blast radius");
    return damage * Math.max(0, 1 - Math.sqrt(center.distanceSquared(target)) / radius);
  }

  public static boolean meleeReach(double width, double targetWidth, Vec3 mob, Vec3 target) {
    return mob.distanceSquared(target) <= width * width * 2 + targetWidth;
  }
}

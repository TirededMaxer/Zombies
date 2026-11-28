package io.github.tirededmaxer.zombies.core;

public final class Checks {
  private Checks() {}

  public static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  public static double finite(double value, String name) {
    require(!Double.isNaN(value) && !Double.isInfinite(value), name + " must be finite");
    return value;
  }

  public static long nonnegative(long value, String name) {
    require(value >= 0, name + " must be nonnegative");
    return value;
  }
}

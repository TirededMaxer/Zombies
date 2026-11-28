package io.github.tirededmaxer.zombies.core;

public final class Vec3 {
  public final double x, y, z;

  public Vec3(double x, double y, double z) {
    this.x = Checks.finite(x, "x");
    this.y = Checks.finite(y, "y");
    this.z = Checks.finite(z, "z");
  }

  public Vec3 add(Vec3 v) {
    return new Vec3(x + v.x, y + v.y, z + v.z);
  }

  public Vec3 subtract(Vec3 v) {
    return new Vec3(x - v.x, y - v.y, z - v.z);
  }

  public Vec3 scale(double s) {
    return new Vec3(x * s, y * s, z * s);
  }

  public double lengthSquared() {
    return x * x + y * y + z * z;
  }

  public double distanceSquared(Vec3 v) {
    return subtract(v).lengthSquared();
  }

  public Vec3 normalize() {
    double l = Math.sqrt(lengthSquared());
    Checks.require(l > 1e-12, "zero direction");
    return scale(1 / l);
  }

  public double dot(Vec3 v) {
    return x * v.x + y * v.y + z * v.z;
  }

  public Vec3 cross(Vec3 v) {
    return new Vec3(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x);
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Vec3)) return false;
    Vec3 v = (Vec3) o;
    return Double.compare(x, v.x) == 0
        && Double.compare(y, v.y) == 0
        && Double.compare(z, v.z) == 0;
  }

  @Override
  public int hashCode() {
    return java.util.Objects.hash(x, y, z);
  }

  @Override
  public String toString() {
    return x + "," + y + "," + z;
  }
}

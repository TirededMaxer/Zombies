package io.github.tirededmaxer.zombies.core;

import java.util.Objects;

public final class BlockPos implements Comparable<BlockPos> {
  public final int x, y, z;

  public BlockPos(int x, int y, int z) {
    this.x = x;
    this.y = y;
    this.z = z;
  }

  public static BlockPos floor(Vec3 p) {
    return new BlockPos((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
  }

  public Vec3 center() {
    return new Vec3(x + .5, y + .5, z + .5);
  }

  public BlockPos offset(int x, int y, int z) {
    return new BlockPos(this.x + x, this.y + y, this.z + z);
  }

  @Override
  public int compareTo(BlockPos p) {
    int c = Integer.compare(y, p.y);
    if (c == 0) c = Integer.compare(x, p.x);
    if (c == 0) c = Integer.compare(z, p.z);
    return c;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof BlockPos)) return false;
    BlockPos p = (BlockPos) o;
    return x == p.x && y == p.y && z == p.z;
  }

  @Override
  public int hashCode() {
    return Objects.hash(x, y, z);
  }

  @Override
  public String toString() {
    return x + "," + y + "," + z;
  }
}

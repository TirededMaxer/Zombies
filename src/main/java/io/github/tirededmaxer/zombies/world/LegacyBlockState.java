package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import java.util.Objects;

/** Door/window blocks have no TileEntity. Original opaque map NBT stays in the template. */
public final class LegacyBlockState {
  public final BlockPos position;
  public final int id, data;

  public LegacyBlockState(BlockPos position, int id, int data) {
    Checks.require(id >= 0 && id <= 4095 && data >= 0 && data <= 15, "invalid legacy block");
    this.position = Objects.requireNonNull(position);
    this.id = id;
    this.data = data;
  }

  public LegacyBlockState air() {
    return new LegacyBlockState(position, 0, 0);
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof LegacyBlockState)) return false;
    LegacyBlockState b = (LegacyBlockState) o;
    return position.equals(b.position) && id == b.id && data == b.data;
  }

  @Override
  public int hashCode() {
    return Objects.hash(position, id, data);
  }
}

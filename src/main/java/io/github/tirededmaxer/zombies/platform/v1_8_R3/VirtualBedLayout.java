package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;

/** Cosmetic legacy bed below ground; body placement remains captured feet +Y0.05. */
public final class VirtualBedLayout {
  public final BlockPos foot, head;
  public final List<LegacyBlockState> blocks;
  public final int direction;

  public VirtualBedLayout(Vec3 feet, double yaw) {
    Checks.finite(yaw, "bed yaw");
    double x = Math.floor(feet.x), y = Math.floor(feet.y), z = Math.floor(feet.z);
    Checks.require(
        x >= -33554432 && x <= 33554431 && z >= -33554432 && z <= 33554431 && y >= 2 && y <= 255,
        "Virtual bed outside legacy block range");
    foot = new BlockPos((int) x, (int) y - 2, (int) z);
    direction = Math.floorMod((int) Math.floor((yaw % 360) / 90 + .5), 4);
    int[] dx = {0, -1, 0, 1}, dz = {1, 0, -1, 0};
    head =
        new BlockPos(
            Math.addExact(foot.x, dx[direction]), foot.y, Math.addExact(foot.z, dz[direction]));
    Checks.require(
        head.x >= -33554432 && head.x <= 33554431 && head.z >= -33554432 && head.z <= 33554431,
        "Virtual bed head outside packed block range");
    blocks =
        Collections.unmodifiableList(
            Arrays.asList(
                new LegacyBlockState(foot, 26, direction),
                new LegacyBlockState(head, 26, direction | 12)));
  }
}

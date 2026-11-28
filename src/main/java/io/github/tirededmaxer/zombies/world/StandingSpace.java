package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Shared real-shape standing/support validation without arena-region assumptions. */
public final class StandingSpace {
  // Native 1.8 dimensions are floats (0.6F), while client collision positions use 0.6D.
  // Their contact faces can differ by about 1.2e-8 blocks without actual penetration.
  private static final double CONTACT_EPSILON = 1e-7;

  private StandingSpace() {}

  private static boolean penetrates(Bounds body, Bounds shape) {
    return Math.min(body.max.x, shape.max.x) - Math.max(body.min.x, shape.min.x)
            > CONTACT_EPSILON
        && Math.min(body.max.y, shape.max.y) - Math.max(body.min.y, shape.min.y)
            > CONTACT_EPSILON
        && Math.min(body.max.z, shape.max.z) - Math.max(body.min.z, shape.min.z)
            > CONTACT_EPSILON;
  }

  public static boolean safe(CollisionWorld world, Vec3 feet, double width, double height) {
    return check(world, feet, width, height, true,Collections.emptySet());
  }

  /** Allows airborne poses but rejects penetration into live solid/hazardous blocks. */
  public static boolean clearBody(CollisionWorld world, Vec3 feet, double width, double height) {
    return check(world, feet, width, height, false,Collections.emptySet());
  }

  /** Player contact with declared dynamic water is gameplay; safe spawn queries still reject it. */
  public static boolean clearBodyInOwnedWater(CollisionWorld world,Vec3 feet,double width,double height,Set<BlockPos> water) {
    return check(world,feet,width,height,false,water);
  }

  private static boolean check(
      CollisionWorld world, Vec3 feet, double width, double height, boolean requireSupport,Set<BlockPos> water) {
    if (feet.y < 0
        || feet.y + height > 256
        || Math.abs(feet.x) > 29999983
        || Math.abs(feet.z) > 29999983) return false;
    Bounds box = SafePositionQuery.body(feet, width, height);
    Bounds support =
        new Bounds(
            new Vec3(box.min.x, feet.y - .05, box.min.z),
            new Vec3(box.max.x, feet.y + 1e-9, box.max.z));
    boolean supported = false;
    for (int x = (int) Math.floor(box.min.x); x <= (int) Math.floor(box.max.x); x++)
      for (int z = (int) Math.floor(box.min.z); z <= (int) Math.floor(box.max.z); z++) {
        // Native fence/stair geometry can inspect adjacent cells; none may be implicitly loaded.
        for (int dx = -1; dx <= 1; dx++)
          for (int dz = -1; dz <= 1; dz++)
            if (!world.chunkLoaded(Math.floorDiv(x + dx, 16), Math.floorDiv(z + dz, 16)))
              return false;
        for (int y = (int) Math.floor(feet.y) - 2; y <= (int) Math.floor(box.max.y); y++) {
          BlockPos block = new BlockPos(x, y, z);
          Bounds full = new Bounds(new Vec3(x, y, z), new Vec3(x + 1, y + 1, z + 1));
          if (world.hazardous(block) && !(water.contains(block)&&world.readBlock(block).id==9)
              && (box.overlaps(full) || support.overlaps(full)))
            return false;
          for (Bounds shape : world.blockBoxes(block)) {
            if (penetrates(box, shape)) return false;
            if (support.overlaps(shape) && shape.max.y <= feet.y + 1e-9) supported = true;
          }
        }
      }
    return !requireSupport || supported;
  }
}

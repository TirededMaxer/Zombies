package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Explicit test geometry, never a production substitute for native collision. */
public class ExternalSafePositionTest {
  @Test
  public void preservesValidOriginalHalfSlabHeightAndRejectsHazard() {
    FakeCollisionWorld world = new FakeCollisionWorld();
    BlockPos slab = new BlockPos(8, 63, 8);
    world.shape(slab, new Bounds(new Vec3(8, 63, 8), new Vec3(9, 63.5, 9)));
    Vec3 original = new Vec3(8.5, 63.5, 8.5);
    ExternalSafePositionQuery query = new ExternalSafePositionQuery(world, p -> true);
    assertEquals(original, query.find(original).get());
    world.hazards.add(slab);
    assertFalse(query.safe(original));
  }

  @Test
  public void findsNegativeCoordinateSupportWithoutArenaRegionsAndRespectsEligibility() {
    FakeCollisionWorld world = new FakeCollisionWorld();
    world.floor(new BlockPos(-1, 64, -1));
    Vec3 preferred = new Vec3(-.2, 64.4, -.2);
    ExternalSafePositionQuery query = new ExternalSafePositionQuery(world, p -> true);
    Vec3 found = query.find(preferred).get();
    assertEquals(-.5, found.x, 0);
    assertEquals(64, found.y, 0);
    assertEquals(-.5, found.z, 0);
    assertFalse(new ExternalSafePositionQuery(world, p -> false).find(preferred).isPresent());
  }

  @Test
  public void radiusIsCircularAndExtremeOriginalCoordinatesCannotOverflowSearch() {
    FakeCollisionWorld world = new FakeCollisionWorld();
    world.floor(new BlockPos(3, 64, 3));
    ExternalSafePositionQuery query = new ExternalSafePositionQuery(world, p -> true);
    assertFalse(query.find(new Vec3(.5, 64, .5)).isPresent());
    assertFalse(query.find(new Vec3(Double.MAX_VALUE, 64, 0)).isPresent());
    assertFalse(query.find(new Vec3(0, Double.MAX_VALUE, 0)).isPresent());
  }

  @Test
  public void missingAdjacentShapeChunkIsRejectedWithoutImplicitAccessOrGeneration() {
    FakeCollisionWorld base = new FakeCollisionWorld();
    base.floor(new BlockPos(15, 64, 8));
    final int[] shapeQueries = {0};
    CollisionWorld limited =
        new CollisionWorld() {
          public boolean chunkLoaded(int x, int z) {
            return x == 0 && z == 0;
          }

          public List<Bounds> blockBoxes(BlockPos block) {
            shapeQueries[0]++;
            return base.blockBoxes(block);
          }

          public boolean hazardous(BlockPos block) {
            return base.hazardous(block);
          }

          public LegacyBlockState readBlock(BlockPos block) {
            return base.readBlock(block);
          }

          public void writeBlock(LegacyBlockState state) {
            throw new AssertionError("No writes in return search");
          }
        };
    assertFalse(new ExternalSafePositionQuery(limited, p -> true).safe(new Vec3(15.7, 64, 8.5)));
    assertEquals(0, shapeQueries[0]);
  }
}

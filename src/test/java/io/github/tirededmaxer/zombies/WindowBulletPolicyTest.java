package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/** Actual adopted room/window geometry and ray query with explicit test-only floor/board boxes. */
public class WindowBulletPolicyTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;

  private static final class Fixture {
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final RegionGraph regions = new RegionGraph(P.spatial, world);
    final WindowBulletPolicy policy = new WindowBulletPolicy(P.spatial, regions, world);

    Fixture() {
      for (SpatialDefinition.Region r : P.spatial.regions.values())
        for (BlockPos floor : r.floorCells) world.floor(floor);
      for (SpatialDefinition.Window w : P.spatial.windows.values())
        for (LegacyBlockState board : w.boards) world.put(board);
    }

    Vec3 inside(SpatialDefinition.Window w) {
      return w.landing.add(new Vec3(0, 1, 0));
    }
  }

  @Test
  public void adoptedInsideWindowBoardsCanBeShotThroughButOrdinaryBlocksRemainOpaque() {
    Fixture f = new Fixture();
    SpatialDefinition.Window w = P.spatial.windows.get("window_01");
    Vec3 eye = f.inside(w);
    assertEquals(w.region, f.regions.regionAt(eye));
    Predicate<BlockPos> allow = f.policy.from(eye);
    for (LegacyBlockState b : w.boards) assertTrue(b.position.toString(), allow.test(b.position));
    assertFalse(allow.test(new BlockPos(1000, 1000, 1000)));
    for (SpatialDefinition.Door door : P.spatial.doors.values())
      for (LegacyBlockState b : door.closed)
        if (w.boards.stream().noneMatch(board -> board.position.equals(b.position)))
          assertFalse(allow.test(b.position));
  }

  @Test
  public void exteriorRayCannotBorrowTheSameInsideBoardWhitelist() {
    Fixture f = new Fixture();
    SpatialDefinition.Window w = P.spatial.windows.get("window_01");
    f.regions.unlock(w.region);
    Predicate<BlockPos> outside = f.policy.from(w.spawn.add(new Vec3(0, 1, 0)));
    for (LegacyBlockState b : w.boards) assertFalse(outside.test(b.position));
    Vec3 in = f.inside(w), out = w.spawn.add(new Vec3(0, 1, 0));
    RayQuery rays = new RayQuery(f.world);
    assertNotNull(
        rays.firstBlock(
            out, in.subtract(out).normalize(), out.subtract(in).lengthSquared(), outside));
  }

  @Test
  public void unopenedOwnerRoomNeverMakesItsBoardsTransparent() {
    Fixture f = new Fixture();
    SpatialDefinition.Window w =
        P.spatial.windows.values().stream()
            .filter(
                q ->
                    !f.regions.isOpen(q.region) && q.region.equals(f.regions.regionAt(f.inside(q))))
            .findFirst()
            .get();
    Predicate<BlockPos> before = f.policy.from(f.inside(w));
    for (LegacyBlockState b : w.boards) assertFalse(before.test(b.position));
    f.regions.unlock(w.region);
    Predicate<BlockPos> after = f.policy.from(f.inside(w));
    assertTrue(w.boards.stream().anyMatch(b -> after.test(b.position)));
    for (LegacyBlockState b : w.boards) assertFalse(before.test(b.position));
  }

  @Test
  public void changedBoardMaterialIsNotSilentlyTreatedAsAnOriginalWindow() {
    Fixture f = new Fixture();
    SpatialDefinition.Window w = P.spatial.windows.get("window_01");
    LegacyBlockState board = w.boards.get(0);
    f.world.put(new LegacyBlockState(board.position, 1, 0));
    assertFalse(f.policy.from(f.inside(w)).test(board.position));
    f.world.put(board);
    assertTrue(f.policy.from(f.inside(w)).test(board.position));
  }

  @Test
  public void anotherOpenedRegionCannotLendItsWindowExceptionToTheRayOrigin() {
    Fixture f = new Fixture();
    SpatialDefinition.Window origin = P.spatial.windows.get("window_01");
    for (String region : P.spatial.regions.keySet()) f.regions.unlock(region);
    Predicate<BlockPos> allowed = f.policy.from(f.inside(origin));
    int tested = 0;
    for (SpatialDefinition.Window other : P.spatial.windows.values())
      if (!other.region.equals(origin.region))
        for (LegacyBlockState b : other.boards) {
          assertFalse(allowed.test(b.position));
          tested++;
        }
    assertTrue(tested > 0);
  }

  @Test
  public void actualRayStopsAtTheNextWallAfterThePermittedBoard() {
    Fixture f = new Fixture();
    SpatialDefinition.Window w = P.spatial.windows.get("window_01");
    Vec3 eye = f.inside(w);
    LegacyBlockState board = w.boards.get(0);
    Vec3 center = new Vec3(board.position.x + .5, board.position.y + .5, board.position.z + .5);
    Vec3 direction = center.subtract(eye).normalize();
    BlockPos wall =
        new BlockPos(
            (int) Math.floor(center.x + direction.x * 4),
            (int) Math.floor(center.y + direction.y * 4),
            (int) Math.floor(center.z + direction.z * 4));
    f.world.put(new LegacyBlockState(wall, 1, 0));
    RayQuery rays = new RayQuery(f.world);
    RayQuery.BlockHit direct = rays.firstBlock(eye, direction, 10, p -> false);
    assertNotNull(direct);
    assertTrue(w.boards.stream().anyMatch(b -> b.position.equals(direct.block)));
    RayQuery.BlockHit through = rays.firstBlock(eye, direction, 10, f.policy.from(eye));
    assertNotNull(through);
    assertEquals(wall, through.block);
  }
}

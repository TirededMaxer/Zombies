package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

public class WindowAndPreloadTest {
  private static final class Fixture {
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final SpatialDefinition.Window definition = PROFILE.spatial.windows.get("window_01");
    final RegionGraph regions = new RegionGraph(PROFILE.spatial, world);
    final WindowService windows = new WindowService(PROFILE, world, regions);
    final PlayerSession player = player(1, definition.landing);
    final Hostile enemy =
        new Hostile(
            1,
            PROFILE.mobs.get("Zombie"),
            PROFILE.attributes("Zombie", "normal", 1, 1),
            false,
            definition.breakAnchor,
            new Bounds(
                definition.breakAnchor.subtract(new Vec3(.3, 2, .3)),
                definition.breakAnchor.add(new Vec3(.3, 1, .3))));
    int now;

    Fixture() {
      for (SpatialDefinition.Window w : PROFILE.spatial.windows.values())
        for (LegacyBlockState b : w.boards) world.put(b);
      player.setSneaking(true);
    }

    void breakOne() {
      assertEquals(
          ReasonCode.OK, windows.claimBreak(definition.id, enemy.id, definition.breakAnchor));
      for (int i = 0; i < 20; i++)
        windows.tick(
            now++,
            Collections.singletonMap(1L, enemy),
            Collections.singletonMap(1L, definition.breakAnchor),
            Collections.singletonMap(player.id, player),
            false);
    }

    void repairTicks(int n, boolean doubled) {
      for (int i = 0; i < n; i++)
        windows.tick(
            now++,
            Collections.emptyMap(),
            Collections.emptyMap(),
            Collections.singletonMap(player.id, player),
            doubled);
    }
  }

  @Test
  public void singleOwnersAndTwentyTickBreakAndRepairHaveExactCounts() {
    Fixture f = new Fixture();
    assertEquals(
        ReasonCode.TOO_FAR,
        f.windows.claimBreak(f.definition.id, 2, f.definition.breakAnchor.add(new Vec3(3, 0, 0))));
    assertEquals(ReasonCode.OK, f.windows.claimBreak(f.definition.id, 1, f.definition.breakAnchor));
    assertEquals(
        ReasonCode.OCCUPIED, f.windows.claimBreak(f.definition.id, 2, f.definition.breakAnchor));
    f.breakOne();
    assertEquals(1, f.windows.missing(f.definition.id));
    assertEquals(
        ReasonCode.OK, f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList()));
    f.repairTicks(19, false);
    assertEquals(0, f.player.wallet.balance());
    f.repairTicks(1, false);
    assertEquals(10, f.player.wallet.balance());
    assertEquals(0, f.windows.missing(f.definition.id));
    assertTrue(f.windows.drainEvents().get(0).fullWindow);
  }

  @Test
  public void cancelledRepairClearsProgressAndOnlyLastBoardShowsFullWindow() {
    Fixture f = new Fixture();
    f.breakOne();
    f.breakOne();
    assertEquals(2, f.windows.missing(f.definition.id));
    f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList());
    f.repairTicks(10, false);
    f.player.setSneaking(false);
    f.repairTicks(1, false);
    assertEquals(0, f.windows.repairProgress(f.definition.id));
    assertNull(f.windows.repairOwner(f.definition.id));
    f.player.setSneaking(true);
    f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList());
    f.repairTicks(30, false);
    List<WindowService.RepairEvent> one = f.windows.drainEvents();
    assertEquals(1, one.size());
    assertFalse(one.get(0).fullWindow);
    f.repairTicks(30, false);
    assertTrue(f.windows.drainEvents().get(0).fullWindow);
    assertEquals(20, f.player.wallet.balance());
  }

  @Test
  public void smallBodiesStopAfterOneLowerBoardAndLeaveTheOtherBoardsIntact() {
    Fixture f = new Fixture();
    Vec3 feet = f.definition.breakAnchor;
    Hostile small = new Hostile(2, PROFILE.mobs.get("Zombie"),
        PROFILE.attributes("Zombie", "normal", 1, 1), false, feet,
        new Bounds(feet.subtract(new Vec3(.3, 0, .3)), feet.add(new Vec3(.3, .9, .3))));
    assertEquals(ReasonCode.OK, f.windows.claimBreak(f.definition.id, small.id, feet));
    for (int i = 0; i < 20; i++) f.windows.breaks(i, Collections.singletonMap(2L, small),
        Collections.singletonMap(2L, feet), id -> true);
    assertEquals(1, f.windows.missing(f.definition.id));
    assertTrue(f.windows.openingReady(f.definition.id, .6, .9));
    assertFalse(f.windows.allMissing(f.definition.id));
    assertNull(f.windows.breakOwner(f.definition.id));
  }

  @Test
  public void enemyBodySphereBlocksRepairEvenWhenFeetAreFarBelowBoard() {
    Fixture f = new Fixture();
    f.breakOne();
    Vec3 center = f.definition.boards.get(0).position.center();
    Vec3 feet = center.subtract(new Vec3(0, 3, 0));
    Hostile blocker =
        new Hostile(
            2,
            PROFILE.mobs.get("Zombie"),
            PROFILE.attributes("Zombie", "normal", 1, 1),
            false,
            feet,
            new Bounds(feet.subtract(new Vec3(.3, 0, .3)), feet.add(new Vec3(.3, 1.8, .3))));
    assertTrue(blocker.feet().distanceSquared(center) > 4);
    assertEquals(
        ReasonCode.REPAIR_BLOCKED,
        f.windows.claimRepair(f.definition.id, f.player, Collections.singleton(blocker)));
    assertEquals(0, f.player.wallet.balance());
  }

  @Test
  public void everyBoardPaysTenBaseGoldWithoutRoundCapAndDoubleGoldStillApplies() {
    Fixture f = new Fixture();
    for (int i = 0; i < 11; i++) {
      f.breakOne();
      assertEquals(
          ReasonCode.OK, f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList()));
      f.repairTicks(30, true);
    }
    assertEquals(110, f.windows.earnedBase(f.player.id));
    assertEquals(220, f.player.wallet.balance());
    f.windows.nextRound();
    assertEquals(0, f.windows.missing(f.definition.id));
    f.breakOne();
    f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList());
    f.repairTicks(30, true);
    assertEquals(240, f.player.wallet.balance());
  }

  @Test
  public void repairAcceptsVerticalTwoBlockBoundaryWithoutLineOfSight() {
    Fixture f = new Fixture();
    f.breakOne();
    f.player.move(f.definition.landing.add(new Vec3(0, 2, 0)));
    assertEquals(
        ReasonCode.OK, f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList()));
    f.player.move(f.definition.landing.add(new Vec3(0, 2.000001, 0)));
    f.repairTicks(1, false);
    assertNull(f.windows.repairOwner(f.definition.id));
  }

  @Test
  public void blockFailureDoesNotCreateRepairRewardOrDifferentBoardState() {
    Fixture f = new Fixture();
    f.breakOne();
    BlockPos broken = f.windows.drainBreakEvents().get(0).board;
    f.windows.claimRepair(f.definition.id, f.player, Collections.emptyList());
    f.repairTicks(19, false);
    f.world.failWrite = f.world.writes + 1;
    try {
      f.repairTicks(1, false);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(0, f.player.wallet.balance());
    assertEquals(1, f.windows.missing(f.definition.id));
    assertEquals(0, f.world.readBlock(broken).id);
  }

  private static final class Chunks implements ChunkPreloader.Port {
    final Set<ChunkPreloader.ChunkKey> loaded = new HashSet<>();
    boolean succeed = true;
    int calls;
    ChunkPreloader.ChunkKey missing;

    public boolean diskExists(int x, int z) {
      return !new ChunkPreloader.ChunkKey(x, z).equals(missing);
    }

    public boolean loaded(int x, int z) {
      return loaded.contains(new ChunkPreloader.ChunkKey(x, z));
    }

    public boolean loadExisting(int x, int z) {
      calls++;
      if (succeed) loaded.add(new ChunkPreloader.ChunkKey(x, z));
      return succeed;
    }
  }

  @Test
  public void currentMapChunksLoadAtTwoCallsPerTickBeforeReady() {
    Chunks port = new Chunks();
    ChunkPreloader loader = new ChunkPreloader(PROFILE, port, 0);
    assertEquals(110, loader.required().size());
    for (int t = 0; t < 55; t++) {
      int before = port.calls;
      loader.tick(t);
      assertTrue(port.calls - before <= 2);
      if (t < 54) assertEquals(ChunkPreloader.Status.LOADING, loader.status());
    }
    assertEquals(ChunkPreloader.Status.READY, loader.status());
    assertEquals(110, port.calls);
  }

  @Test
  public void missingDiskChunkFailsAndSlowLoadHasStrictServiceTimeout() {
    Chunks port = new Chunks();
    port.missing = new ChunkPreloader.ChunkKey(-4, -3);
    ChunkPreloader missing = new ChunkPreloader(PROFILE, port, 0);
    port.missing = missing.required().first();
    assertEquals(ChunkPreloader.Status.FAILED, missing.tick(0));
    assertEquals(0, port.calls);
    Chunks slow = new Chunks();
    slow.succeed = false;
    ChunkPreloader timeout = new ChunkPreloader(PROFILE, slow, 0);
    assertEquals(ChunkPreloader.Status.LOADING, timeout.tick(1199));
    assertEquals(ChunkPreloader.Status.FAILED, timeout.tick(1200));
    assertTrue(timeout.error().contains("timeout"));
  }
}

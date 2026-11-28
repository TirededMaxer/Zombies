package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

public class SpatialAndDoorTest {
  @Test
  public void actualSlabTopDefinesRegionAndStandingSafety() {
    SpatialDefinition s = PROFILE.spatial;
    BlockPos proxy = s.regions.get("alley").floorCells.get(0);
    FakeCollisionWorld world = new FakeCollisionWorld();
    world.shape(
        proxy,
        new Bounds(
            new Vec3(proxy.x, proxy.y, proxy.z), new Vec3(proxy.x + 1, proxy.y + .5, proxy.z + 1)));
    RegionGraph regions = new RegionGraph(s, world);
    Vec3 feet = new Vec3(proxy.x + .5, proxy.y + .5, proxy.z + .5);
    assertEquals("alley", regions.regionAt(feet));
    SafePositionQuery safe = new SafePositionQuery(s, regions, world);
    assertTrue(safe.safe(feet, .6, 1.8, regions.opened(), Collections.emptyList(), 0));
    Vec3 stale = new Vec3(feet.x, proxy.y, feet.z);
    assertFalse(safe.safe(stale, .6, 1.8, regions.opened(), Collections.emptyList(), 0));
    assertEquals(
        feet, safe.find(stale, .6, 1.8, regions.opened(), Collections.emptyList(), 0).get());
  }

  @Test
  public void unsafeHazardAndClosedRegionCannotBeUsedAsRecoveryPoint() {
    SpatialDefinition s = PROFILE.spatial;
    BlockPos p = s.regions.get("hotel").floorCells.get(0);
    FakeCollisionWorld world = new FakeCollisionWorld();
    world.floor(p);
    RegionGraph regions = new RegionGraph(s, world);
    SafePositionQuery safe = new SafePositionQuery(s, regions, world);
    Vec3 feet = new Vec3(p.x + .5, p.y, p.z + .5);
    assertEquals("hotel", regions.regionAt(feet));
    assertFalse(safe.safe(feet, .6, 1.8, regions.opened(), Collections.emptyList(), 0));
    regions.unlock("hotel");
    assertTrue(safe.safe(feet, .6, 1.8, regions.opened(), Collections.emptyList(), 0));
    world.hazards.add(p.offset(0, -1, 0));
    assertFalse(safe.safe(feet, .6, 1.8, regions.opened(), Collections.emptyList(), 0));
    assertFalse(StandingSpace.clearBody(world, feet, (double) .6F, (double) 1.8F));
    world.hazards.clear();
    world.put(new LegacyBlockState(p.offset(1, 0, 0), 1, 0));
    Vec3 touching = feet.add(new Vec3(.2, 0, 0));
    assertTrue(StandingSpace.safe(world, touching, (double) .6F, (double) 1.8F));
    assertTrue(StandingSpace.clearBody(world, touching, (double) .6F, (double) 1.8F));
    assertTrue(
        safe.safe(touching, (double) .6F, (double) 1.8F, regions.opened(), Collections.emptyList(), 0));
    assertFalse(
        safe.safe(touching.add(new Vec3(.0001, 0, 0)), (double) .6F, (double) 1.8F,
            regions.opened(), Collections.emptyList(), 0));
    assertFalse(
        StandingSpace.clearBody(
            world, touching.add(new Vec3(.0001, 0, 0)), (double) .6F, (double) 1.8F));
  }

  @Test
  public void rayUsesMultipartShapesAndIncludesFencesExtendingIntoCellAbove() {
    FakeCollisionWorld w = new FakeCollisionWorld();
    BlockPos slab = new BlockPos(1, 0, 0);
    w.shape(slab, new Bounds(new Vec3(1, 0, 0), new Vec3(2, .5, 1)));
    RayQuery ray = new RayQuery(w);
    assertNull(ray.firstBlock(new Vec3(0, .75, .5), new Vec3(1, 0, 0), 3, p -> false));
    assertEquals(
        1, ray.firstBlock(new Vec3(0, .25, .5), new Vec3(1, 0, 0), 3, p -> false).distance, 0);
    w.shape(slab, new Bounds(new Vec3(1.4, 0, .4), new Vec3(1.6, 1.5, .6)));
    assertEquals(
        1.4,
        ray.firstBlock(new Vec3(0, 1.4, .5), new Vec3(1, 0, 0), 3, p -> false).distance,
        1e-12);
  }

  @Test
  public void diagonalCornerTouchBlocksAndBlockEntityTieDoesNotHitThroughWall() {
    FakeCollisionWorld w = new FakeCollisionWorld();
    w.put(new LegacyBlockState(new BlockPos(1, 0, 0), 1, 0));
    RayQuery ray = new RayQuery(w);
    assertEquals(
        Math.sqrt(.5),
        ray.firstBlock(new Vec3(.5, .5, .5), new Vec3(1, 0, 1), 4, p -> false).distance,
        1e-12);
    Hostile h =
        new Hostile(
            1,
            PROFILE.mobs.get("Zombie"),
            PROFILE.attributes("Zombie", "normal", 1, 1),
            false,
            new Vec3(1, 0, .5),
            new Bounds(new Vec3(1, 0, 0), new Vec3(2, 1.8, 1)));
    assertTrue(
        ray.hostiles(
                new Vec3(0, .5, .5), new Vec3(1, 0, 0), 4, 0, Collections.singleton(h), p -> false)
            .isEmpty());
  }

  private static final class Doors {
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final RegionGraph regions = new RegionGraph(PROFILE.spatial, world);
    final TransactionService tx = new TransactionService();
    final DoorService doors = new DoorService(PROFILE.spatial, world, regions, tx);
    final PlayerSession player;

    Doors() {
      for (SpatialDefinition.Door d : PROFILE.spatial.doors.values())
        for (LegacyBlockState b : d.closed) world.put(b);
      SpatialDefinition.Door d = PROFILE.spatial.doors.get("door_1");
      BlockPos cell =
          PROFILE.spatial.regions.get("alley").floorCells.stream()
              .filter(p -> new Vec3(p.x + .5, p.y, p.z + .5).distanceSquared(d.anchor) <= 9)
              .min(
                  Comparator.comparingDouble(
                      p -> new Vec3(p.x + .5, p.y, p.z + .5).distanceSquared(d.anchor)))
              .get();
      world.floor(cell);
      player = player(1, new Vec3(cell.x + .5, cell.y, cell.z + .5));
      player.wallet.credit(2000);
      assertEquals("alley", regions.regionAt(player.feet()));
    }
  }

  @Test
  public void successfulDoorPurchaseCostsOnceAndRetryReturnsSameReceipt() {
    Doors d = new Doors();
    UUID id = UUID.randomUUID();
    TransactionService.Receipt receipt = d.doors.open(id, d.player, "door_1", true);
    assertEquals(ReasonCode.OK, receipt.reason);
    assertEquals(750, receipt.chargedGold);
    assertEquals(1250, d.player.wallet.balance());
    assertTrue(d.regions.isOpen("hotel"));
    assertSame(receipt, d.doors.open(id, d.player, "door_1", true));
    assertEquals(
        ReasonCode.ALREADY_OWNED, d.doors.open(UUID.randomUUID(), d.player, "door_1", true).reason);
    assertEquals(1250, d.player.wallet.balance());
    assertEquals(1, d.doors.drainEvents().size());
  }

  @Test
  public void partiallyAppliedBlockFailureRollsBackWalletEveryBlockAndRegion() {
    Doors d = new Doors();
    d.world.failWrite = 2;
    TransactionService.Receipt r = d.doors.open(UUID.randomUUID(), d.player, "door_1", true);
    assertEquals(ReasonCode.TECHNICAL_ERROR, r.reason);
    assertEquals(2000, d.player.wallet.balance());
    assertFalse(d.regions.isOpen("hotel"));
    assertFalse(d.doors.physicallyOpen("door_1"));
    for (LegacyBlockState state : PROFILE.spatial.doors.get("door_1").closed)
      assertEquals(state, d.world.readBlock(state.position));
    assertTrue(d.doors.drainEvents().isEmpty());
  }

  @Test
  public void bothOpenRegionsStillChargeForTheirClosedConnection() {
    Doors d = new Doors();
    d.regions.unlock("hotel");
    TransactionService.Receipt r = d.doors.open(UUID.randomUUID(), d.player, "door_1", true);
    assertEquals(ReasonCode.OK, r.reason);
    assertEquals(750, r.chargedGold);
    assertEquals(1250, d.player.wallet.balance());
    assertTrue(d.doors.physicallyOpen("door_1"));
  }

  @Test
  public void purchaseDoesNotAutomaticallyRemoveOtherUnlockedConnections() {
    Doors d = new Doors();
    for (String region : PROFILE.spatial.regions.keySet())
      if (!region.equals("hotel")) d.regions.unlock(region);
    assertEquals(ReasonCode.OK, d.doors.open(UUID.randomUUID(), d.player, "door_1", true).reason);
    assertEquals(Collections.singleton("door_1"), d.doors.drainEvents().get(0).removedDoors);
    for (SpatialDefinition.Door door : PROFILE.spatial.doors.values()) {
      if (door.id.equals("door_1")) continue;
      assertFalse(d.doors.physicallyOpen(door.id));
      for (LegacyBlockState block : door.closed)
        assertEquals(block, d.world.readBlock(block.position));
    }
  }

  @Test
  public void irreversibleUndoPropagatesAbortFaultButStillRefundsWallet() {
    Doors d = new Doors();
    d.world.failWrite = 2;
    d.world.failRollback = true;
    try {
      d.doors.open(UUID.randomUUID(), d.player, "door_1", true);
      fail();
    } catch (TransactionService.TransactionFault e) {
      assertEquals(2000, d.player.wallet.balance());
      assertFalse(d.regions.isOpen("hotel"));
    }
  }

  @Test
  public void doorRejectsRemoteActorWithoutCharging() {
    Doors d = new Doors();
    d.player.move(new Vec3(20, 68, 30));
    assertEquals(
        ReasonCode.TOO_FAR, d.doors.open(UUID.randomUUID(), d.player, "door_1", true).reason);
    assertEquals(2000, d.player.wallet.balance());
    assertFalse(d.regions.isOpen("hotel"));
  }
}

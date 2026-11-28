package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import org.junit.Test;

/** Adopted real pad coordinates with explicit full-cube test supports, not native shape proof. */
public class PrisonTeleporterAccessTest {
  private final ProfileSnapshot profile=PrisonProfileCompileTest.compile();
  private final FakeCollisionWorld world=new FakeCollisionWorld();
  private final RegionGraph regions=new RegionGraph(profile.spatial,world);
  private final PrisonTeleporterAccess access=new PrisonTeleporterAccess(profile.prisonTeleporters,world,regions);
  private PrisonTeleporterContent.Pad prepare() {
    for(SpatialDefinition.Region region:profile.spatial.regions.values())for(BlockPos floor:region.floorCells)world.floor(floor);
    for(PrisonTeleporterContent.Pad pad:profile.prisonTeleporters.pads.values())for(BlockPos block:pad.blocks)world.put(new LegacyBlockState(block,1,0));
    return profile.prisonTeleporters.pads.get("teleporter_shower_room");
  }
  @Test public void closedUnsupportedAndHazardousLandingsCannotBecomeDestinations() {
    PrisonTeleporterContent.Pad pad=prepare();assertFalse(access.usable(pad.id));regions.unlock(pad.region);
    assertTrue(access.usable(pad.id));assertTrue(access.destinations().contains(pad.id));
    BlockPos support=BlockPos.floor(pad.selection);world.put(new LegacyBlockState(support,0,0));
    assertFalse(access.usable(pad.id));world.put(new LegacyBlockState(support,1,0));world.hazards.add(BlockPos.floor(pad.landing));
    assertFalse(access.usable(pad.id));assertFalse(access.destinations().contains(pad.id));
  }
  @Test public void passengerBoundsEyeReachAndOcclusionApplyToTheSamePad() {
    PrisonTeleporterContent.Pad pad=prepare();regions.unlock(pad.region);
    assertTrue(access.standingOn(pad.landing,pad.id));assertEquals(ReasonCode.OK,access.guard(pad.landing,pad.id));
    assertFalse(access.standingOn(pad.landing.add(new Vec3(1.5,0,0)),pad.id));
    assertFalse(access.standingOn(pad.landing.add(new Vec3(0,.26,0)),pad.id));
    for(String region:profile.spatial.regions.keySet())regions.unlock(region);
    Vec3 far=profile.prisonTeleporters.pads.get("teleporter_yard").landing;
    assertEquals(ReasonCode.TOO_FAR,access.guard(far,pad.id));
    Vec3 beside=pad.landing.add(new Vec3(0,0,-2));world.floor(BlockPos.floor(beside));
    assertEquals(ReasonCode.OK,access.guard(beside,pad.id));
    BlockPos wall=BlockPos.floor(pad.landing.add(new Vec3(0,0,-1)));world.put(new LegacyBlockState(wall,1,0));
    assertEquals(ReasonCode.NOT_ACCESSIBLE,access.guard(beside,pad.id));
  }
}

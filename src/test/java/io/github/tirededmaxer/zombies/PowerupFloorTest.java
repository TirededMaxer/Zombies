package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import org.junit.Test;

public class PowerupFloorTest {
  @Test public void airborneDeathKeepsDropOnAnAccessibleRealFloorInBothMaps() {
    ProfileSnapshot badBlood=new DefinitionCompiler(DefinitionSource.classpath(
        getClass().getClassLoader())).compile("profiles/bad_blood_v1/profile-manifest.json");
    for(ProfileSnapshot p:new ProfileSnapshot[]{DomainFixtures.PROFILE,badBlood}) {
      FakeCollisionWorld world=new FakeCollisionWorld();
      Vec3 spawn=p.spatial.playerSpawns.get(0).feet;
      BlockPos floor=new BlockPos((int)Math.floor(spawn.x),(int)Math.floor(spawn.y),
          (int)Math.floor(spawn.z));
      world.floor(floor);
      RegionGraph regions=new RegionGraph(p.spatial,world);
      EconomyWorldAccess access=new EconomyWorldAccess(p,regions,world);
      Vec3 drop=access.powerup(spawn.add(new Vec3(0,8.7,0)));
      assertTrue(p.id,regions.opened().contains(regions.regionAt(drop.add(new Vec3(0,-.7,0)))));
      assertTrue(p.id,StandingSpace.safe(world,drop.add(new Vec3(0,-.7,0)),.5,1.2));
      assertEquals(spawn.y+.7,drop.y,1e-8);
      // The same floor fallback keeps displaced monsters in an opened region,
      // while respecting the recovery exclusion around their old position.
      SafePositionQuery query=new SafePositionQuery(p.spatial,regions,world);
      Vec3 airborne=spawn.add(new Vec3(0,8,0));
      assertTrue(query.findOnRegionFloor(airborne,.6,1.8,regions.opened(),
          java.util.Collections.singletonList(airborne),.6).isPresent());
      assertFalse(query.findOnRegionFloor(airborne,.6,1.8,regions.opened(),
          java.util.Collections.singletonList(spawn),100).isPresent());
    }
  }
}

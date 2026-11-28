package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.util.*;
import org.junit.Test;

public class MeleeMapRulesTest {
  @Test public void bothMapsUseVanillaOnlyForKnifeAndSpecialOnlyForPuncher() {
    for (ProfileSnapshot profile : new ProfileSnapshot[] {DomainFixtures.PROFILE,BadBloodCombatTest.P})
      for (String family : new String[] {"knife","the_puncher"}) {
        TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1,71,profile);
        f.reachRound(1,230);
        List<Hostile> mobs = new ArrayList<>(f.combat.mobs().hostiles().values());
        assertFalse(mobs.isEmpty());
        Hostile target=mobs.get(0);
        for (Hostile h : mobs) {
          Vec3 at=f.stand.add(new Vec3(h==target?0:10,0,2));
          f.combat.mobs().move(h.id,new io.github.tirededmaxer.zombies.mob.MobLifecycleService.Geometry(
              at,io.github.tirededmaxer.zombies.world.SafePositionQuery.body(at,.6,1.8)));
        }
        WeaponInstance weapon=new WeaponInstance(UUID.randomUUID(),profile.weapon(family),0);
        f.buyer().loadout.replaceWeapon(0,weapon); f.buyer().loadout.select(0);
        double hp=target.hp();
        f.submit(f.buyer(),()->assertEquals(ReasonCode.OK,
            f.combat.fire(UUID.randomUUID(),f.buyer().id,1,weapon.id).reason));
        f.loop.tick();
        assertTrue(target.hp()<hp);
        assertEquals(profile.id+"/"+family,family.equals("knife")?1:0,f.nativeMeleeKnockbacks);
        assertEquals(profile.id+"/"+family,family.equals("knife")?0:1,f.weaponImpulses);
        assertEquals(4,f.buyer().rules.miningFatigueAmplifier);
        assertTrue(f.faults.toString(),f.faults.isEmpty());
      }
  }
}

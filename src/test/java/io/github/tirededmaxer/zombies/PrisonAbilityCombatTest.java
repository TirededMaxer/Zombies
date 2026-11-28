package io.github.tirededmaxer.zombies;
import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.CombatMath;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import org.junit.Test;

public class PrisonAbilityCombatTest {
  @Test public void skillAndTurretDamageUseActualArmorLifecycleNativeRemovalAndOneDeath() {
    TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,195,PrisonProfileCompileTest.compile());
    boolean[] ran={false};
    f.combatAction=()->{
      if(ran[0])return;ran[0]=true;long tick=f.loop.clock().simulationTick();
      Long id;try{id=f.combat.mobs().spawnEncounter("ability/probe","Prisoner Zombie",f.stand,tick);}catch(Exception failure){throw new IllegalStateException(failure);}assertNotNull(id);
      MobLifecycleService.Entry entry=f.combat.mobs().entry(id);double hp=entry.hostile.hp();
      double amount=f.combat.prisonAbility(f.buyer().id,id,5,"TURRET");assertEquals(CombatMath.armor(5,entry.plan.attributes.armor),amount,1e-9);
      assertEquals(hp-amount,entry.hostile.hp(),1e-9);assertTrue(f.nativeEntities.contains(id));
      assertTrue(f.combat.prisonAbility(f.buyer().id,id,10000,"LIGHTNING")>0);assertFalse(entry.hostile.alive());
      assertFalse(f.nativeEntities.contains(id));assertEquals(0,f.combat.prisonAbility(f.buyer().id,id,10000,"LIGHTNING"),0);
    };
    f.loop.tick();assertTrue(ran[0]);assertTrue(f.faults.toString(),f.faults.isEmpty());
    assertTrue(f.hitEvents.values().stream().anyMatch(e->e.damageKind.equals("TURRET")&&e.gold==0&&!e.critical));
    assertEquals(1,f.hitEvents.values().stream().filter(e->e.damageKind.equals("LIGHTNING")&&e.killed).count());
    assertThrows(IllegalArgumentException.class,()->f.combat.prisonAbility(f.buyer().id,1,5,"TURRET"));
  }
}

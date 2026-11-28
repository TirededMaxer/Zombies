package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Source20 HP/8 ammo; shortened lifetime, radius and forces are explicit synthetic fixtures. */
public class PrisonBlackHoleCombatTest {
  static JsonObject parameters() {return JsonParser.parseString("{\"speed_blocks_per_tick\":0.5,\"lifetime_ticks\":6,\"collision_radius\":0.1,"
      +"\"pull_radius\":4,\"pull_horizontal\":0.3,\"pull_vertical\":0.1,\"blast_radius\":4,\"pull_line_of_sight\":true,\"blast_line_of_sight\":true}").getAsJsonObject();}
  static WeaponInstance equip(PrisonWeaponRuntimeTest.Arena a,boolean configured) throws Exception {
    JsonObject row=PrisonWeaponRuntimeTest.row("black_hole_gun");if(configured)row.add("black_hole",parameters());else row.remove("black_hole");
    WeaponInstance gun=new WeaponInstance(UUID.randomUUID(),new WeaponDefinition(row,"black-hole-fixture"),0);
    a.player.loadout.replaceWeapon(1,gun);a.player.loadout.select(1);return gun;
  }
  @Test public void missingConfigurationCannotFallThroughToInstantHitscanOrConsumeAmmo() throws Exception {
    PrisonWeaponRuntimeTest.Arena a=new PrisonWeaponRuntimeTest.Arena();WeaponInstance gun=equip(a,false);Hostile h=a.mob(1,"Zombie",11);double hp=h.hp();
    assertEquals(ReasonCode.NOT_READY,a.fire(UUID.randomUUID(),gun,0).reason);assertEquals(8,gun.clip()+gun.reserve());
    assertEquals(hp,h.hp(),0);assertEquals(0,a.hits);assertEquals(0,a.combat.damagingProjectiles());assertTrue(a.traces.isEmpty());
  }
  @Test public void adoptedGunUsesItsFullWorkingLifetimeBeforeOneExplosionAndStillAwardsNoHitGold() throws Exception {
    PrisonWeaponRuntimeTest.Arena a=new PrisonWeaponRuntimeTest.Arena();WeaponInstance gun=a.equip("black_hole_gun",0);
    assertNotNull(gun.definition.blackHole);Hostile target=a.mob(1,"Zombie",11);double hp=target.hp();
    a.world.put(new LegacyBlockState(new BlockPos(8,64,12),1,0));a.world.put(new LegacyBlockState(new BlockPos(8,65,12),1,0));
    UUID request=UUID.randomUUID();assertEquals(ReasonCode.OK,a.fire(request,gun,0).reason);a.fire(request,gun,0);
    for(int tick=0;tick<140;tick++){a.combat.tick(tick,true);assertEquals(hp,target.hp(),0);}
    assertEquals(1,a.combat.blackHoles().size());assertEquals(0,a.combat.blackHoles().get(0).velocity.lengthSquared(),0);
    assertTrue(a.impulses.containsKey(target.id));a.combat.tick(140,true);
    assertEquals(CombatMath.armor(20,target.attributes.armor),hp-target.hp(),1e-9);assertEquals(0,a.player.wallet.balance());
    assertEquals(1,a.hits);assertEquals(7,gun.clip()+gun.reserve());assertTrue(a.combat.blackHoles().isEmpty());
    assertEquals(1,Collections.frequency(a.traces,"black_hole_explode"));
  }
  @Test public void oneReceiptProducesOnePersistentHoleThenOneNonCriticalExplosionWithoutGold() throws Exception {
    PrisonWeaponRuntimeTest.Arena a=new PrisonWeaponRuntimeTest.Arena();WeaponInstance gun=equip(a,true);Hostile h=a.mob(1,"Zombie",11);double hp=h.hp();UUID request=UUID.randomUUID();
    assertEquals(ReasonCode.OK,a.fire(request,gun,0).reason);a.fire(request,gun,0);assertEquals(7,gun.clip()+gun.reserve());assertEquals(1,a.combat.damagingProjectiles());
    for(int t=0;t<6;t++) {a.combat.tick(t,true);assertEquals(hp,h.hp(),0);}
    a.combat.tick(6,true);assertEquals(CombatMath.armor(20,h.attributes.armor),hp-h.hp(),1e-9);assertEquals(0,a.player.wallet.balance());assertEquals(1,a.hits);
    assertTrue(a.combat.blackHoles().isEmpty());assertEquals(0,a.combat.damagingProjectiles());a.combat.tick(7,true);assertEquals(1,a.hits);
    assertEquals(1,Collections.frequency(a.traces,"black_hole_spawn"));assertEquals(1,Collections.frequency(a.traces,"black_hole_explode"));
  }
  @Test public void terrainStopsMotionButNotLifetimeAndBlocksConfiguredPullAndBlast() throws Exception {
    PrisonWeaponRuntimeTest.Arena a=new PrisonWeaponRuntimeTest.Arena();WeaponInstance gun=equip(a,true);Hostile behind=a.mob(1,"Zombie",11);double hp=behind.hp();
    a.world.put(new LegacyBlockState(new BlockPos(8,64,10),1,0));a.world.put(new LegacyBlockState(new BlockPos(8,65,10),1,0));a.fire(UUID.randomUUID(),gun,0);
    for(int t=0;t<=3;t++)a.combat.tick(t,true);Vec3 stopped=a.combat.blackHoles().get(0).position;
    assertTrue(stopped.z<10);assertEquals(0,a.combat.blackHoles().get(0).velocity.lengthSquared(),0);
    assertFalse(a.impulses.containsKey(1L));a.combat.tick(4,true);assertEquals(stopped,a.combat.blackHoles().get(0).position);a.combat.tick(6,true);
    assertEquals(hp,behind.hp(),0);assertEquals(0,a.hits);assertEquals(1,Collections.frequency(a.traces,"black_hole_stop"));assertTrue(a.combat.blackHoles().isEmpty());
  }
  @Test public void attractionIncludesWalkingBossesAndIgnoresOrdinaryKnockbackImmunity() throws Exception {
    PrisonWeaponRuntimeTest.Arena a=new PrisonWeaponRuntimeTest.Arena();WeaponInstance gun=equip(a,true);Hostile boss=a.mob(1,"Bombie",11),outside=a.mob(2,"Zombie",25);
    assertTrue(boss.definition.boss());a.fire(UUID.randomUUID(),gun,0);a.combat.tick(0,true);
    assertTrue(a.impulses.containsKey(1L));assertTrue(a.impulses.get(1L).z<0);assertTrue(Math.abs(a.impulses.get(1L).z)<=.3);
    assertFalse(a.impulses.containsKey(outside.id));assertEquals(0,a.hits);
    a.damageAllowed=false;a.impulses.clear();a.combat.tick(1,true);assertTrue(a.impulses.isEmpty());
  }
  @Test public void switchingDoesNotEraseCommittedHoleButRoundCleanupAndTerminationDo() throws Exception {
    PrisonWeaponRuntimeTest.Arena a=new PrisonWeaponRuntimeTest.Arena();WeaponInstance gun=equip(a,true);a.fire(UUID.randomUUID(),gun,0);
    a.player.loadout.select(0);a.combat.cancelInstance(gun.id);assertEquals(1,a.combat.damagingProjectiles());
    a.combat.clearRound();assertEquals(0,a.combat.damagingProjectiles());assertTrue(a.combat.blackHoles().isEmpty());a.combat.tick(20,false);
    assertFalse(a.traces.contains("black_hole_explode"));a.combat.terminate();a.combat.tick(21,true);assertTrue(a.combat.blackHoles().isEmpty());
  }
  @Test public void missingParametersAndAnotherWeaponCannotEnableThisBehavior() throws Exception {
    JsonObject missing=parameters();missing.add("speed_blocks_per_tick",JsonNull.INSTANCE);
    try {new PrisonBlackHoleContent(missing,"research");fail();}catch(DefinitionException expected) {}
    JsonObject rifle=PrisonWeaponRuntimeTest.row("rifle");rifle.add("black_hole",parameters());
    try {new WeaponDefinition(rifle,"rifle");fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Black hole behavior requires its single-level gun"));}
  }
}

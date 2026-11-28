package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import org.junit.Test;

/** Real Prison stats/AI/lifecycle, explicit 8block/quarter-HP working rules and physical test ports. */
public class PrisonConditionalEnemyTest {
  static final String BOSS="Corrupeted Pigman",CHILD="Headless Pigman",SHADY="Shady Skeleton";
  static ProfileSnapshot profile() throws Exception {
    return PrisonEnemyCombatTest.profile(1,null,BOSS,CHILD,SHADY);
  }
  static MobLifecycleService.Entry spawn(EnemyAiFixture f,String family,long tick) throws Exception {
    return f.mobs.entry(f.mobs.spawnEncounter(family+"/"+tick,family,new Vec3(0,64,0),tick));
  }
  static void damage(EnemyAiFixture f,MobLifecycleService.Entry e,double hp) {
    assertTrue(new DamageService(f.profile).periodic(f.player().id,e.hostile,hp,"test").appliedHp>0);
  }
  @Test public void shadyUpdatesEveryTickForAnyLivingPlayerIncludingAcrossAWallAndRevealsWhenTheyLeave() throws Exception {
    ProfileSnapshot p=profile();PlayerSession far=DomainFixtures.player(1,new Vec3(0,64,20),p),near=DomainFixtures.player(2,new Vec3(0,64,9),p);
    EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal",far,near);MobLifecycleService.Entry shady=spawn(f,SHADY,60);
    f.frame(60);assertEquals(Boolean.FALSE,f.invisibleBodies.get(shady.plan.id));
    f.world.shape(new BlockPos(0,64,4),new Bounds(new Vec3(-2,64,3.8),new Vec3(2,67,4.2)));
    near.move(new Vec3(0,64,8));f.frame(61);assertEquals(Boolean.TRUE,f.invisibleBodies.get(shady.plan.id));
    f.frame(62);assertEquals(2,f.invisibilityChanges);
    near.move(new Vec3(0,73,0));f.frame(63);assertEquals(Boolean.FALSE,f.invisibleBodies.get(shady.plan.id));
    far.move(new Vec3(0,64,1));f.frame(64);assertEquals(Boolean.TRUE,f.invisibleBodies.get(shady.plan.id));
    f.life.damage(far.id,1000,0,65);assertEquals(PlayerSession.LifeState.DOWNED,far.life());f.frame(65);
    assertEquals(Boolean.FALSE,f.invisibleBodies.get(shady.plan.id));
    near.move(new Vec3(0,64,1));f.frame(66);assertEquals(Boolean.TRUE,f.invisibleBodies.get(shady.plan.id));
    f.life.disconnect(near.id,false);f.frame(67);assertEquals(Boolean.FALSE,f.invisibleBodies.get(shady.plan.id));
    MobLifecycleService.Entry ordinary=spawn(f,"Zombie",68);f.frame(68);assertFalse(f.invisibleBodies.containsKey(ordinary.plan.id));
  }
  @Test public void eachLivingQuarterThresholdReservesThreeChildrenOnceAndHealingDoesNotRearmIt() throws Exception {
    ProfileSnapshot p=profile();for(String mode:Arrays.asList("normal","hard","rip")) {
      EnemyAiFixture f=new EnemyAiFixture(p,"Zombie",mode);f.mobs.startRound(mode,20);MobLifecycleService.Entry boss=spawn(f,BOSS,60);
      double max=boss.hostile.hp();f.frame(60);assertEquals(0,f.mobs.queuedChildren());
      damage(f,boss,max*.25-.01);f.frame(61);assertEquals(0,f.mobs.queuedChildren());
      damage(f,boss,.02);f.frame(62);assertEquals(3,f.mobs.queuedChildren());f.mobs.children(62);
      assertEquals(4,f.mobs.childAlive());for(MobLifecycleService.Entry child:f.mobs.entries())if(child!=boss) {
        assertEquals(CHILD,child.plan.mob);assertEquals(boss.plan.id,child.plan.parent);
        assertEquals(p.attributes(CHILD,mode,20,1).health,child.hostile.hp(),0);
      }
      boss.hostile.heal(max);damage(f,boss,max*.25+.01);f.frame(63);assertEquals(0,f.mobs.queuedChildren());
      damage(f,boss,max*.5);f.frame(64);assertEquals(6,f.mobs.queuedChildren());f.mobs.children(64);
      f.frame(65);assertEquals(0,f.mobs.queuedChildren());assertEquals(10,f.mobs.childAlive());
      f.kill(boss,66);assertEquals(0,f.mobs.queuedChildren());assertEquals(9,f.mobs.childAlive());
      f.ai.terminate();f.mobs.terminate(67);assertEquals(0,f.mobs.childAlive());
    }
  }
  @Test public void damageInsideWindowDefersSummonsUntilExitAndLethalDamageNeverProducesThem() throws Exception {
    ProfileSnapshot p=profile();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");f.mobs.startRound("normal",20);
    f.spawnFeet=f.window.spawn;MobLifecycleService.Entry boss=f.mobs.entry(f.mobs.spawnWindowEncounter("inside",BOSS,"window_01",60));
    assertFalse(boss.exitedWindow());damage(f,boss,boss.hostile.hp()*.3);f.frame(60);assertEquals(0,f.mobs.queuedChildren());
    f.mobs.exitedWindow(boss.plan.id);f.ai.cancel(boss.plan.id);f.frame(61);assertEquals(3,f.mobs.queuedChildren());
    f.ai.cancel(boss.plan.id);f.mobs.clearRound(62);assertEquals(0,f.mobs.queuedChildren());
    MobLifecycleService.Entry lethal=spawn(f,BOSS,63);f.kill(lethal,63);f.frame(63);assertEquals(0,f.mobs.queuedChildren());
  }
  @Test public void twoParentsHaveIndependentReceiptsAndCapacityDoesNotDuplicateSuppressedGroups() throws Exception {
    ProfileSnapshot p=profile();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");
    MobLifecycleService.Entry a=spawn(f,BOSS,60),b=spawn(f,BOSS,61);f.frame(61);
    damage(f,a,a.hostile.hp()*.26);damage(f,b,b.hostile.hp()*.26);f.frame(62);assertEquals(6,f.mobs.queuedChildren());
    f.mobs.children(62);assertEquals(3,f.mobs.entries().stream().filter(e->e.plan.parent==a.plan.id).count());
    assertEquals(3,f.mobs.entries().stream().filter(e->e.plan.parent==b.plan.id).count());
    Map<String,Integer> fill=Collections.singletonMap(CHILD,88);assertTrue(f.mobs.summonAbility(new UUID(71,1),a.plan.id,fill,63));
    assertEquals(96,f.mobs.childAlive()+f.mobs.queuedChildren());
    damage(f,a,a.plan.attributes.health*.25);f.frame(63);int queued=f.mobs.queuedChildren();
    f.mobs.children(63);f.frame(64);assertEquals(0,f.mobs.queuedChildren());assertEquals(96,f.mobs.childAlive());assertEquals(queued,88);
  }
  @Test public void prisonFieldsRejectOldMapsUnknownChildrenAndMalformedThresholds() throws Exception {
    for(String map:Arrays.asList("dead_end_v1","bad_blood_v1"))for(boolean invisibility:Arrays.asList(true,false)) {
      JsonObject combat=DomainFixtures.PROFILE.document("mob-combat-adopted"),mob=combat.getAsJsonArray("mobs").get(0).getAsJsonObject();
      JsonObject fields=new JsonObject();if(invisibility){fields.addProperty("proximity_invisibility_radius",8);mob.add("traits",fields);}
      else{fields.addProperty("health_fraction",.25);JsonObject quotas=new JsonObject();quotas.addProperty("Zombie",3);fields.add("mob_quotas",quotas);mob.add("damage_summons",fields);}
      try{DomainFixtures.withDocuments(Collections.singletonMap("mob-combat-adopted",combat),m->m.addProperty("profileId",map));fail();}
      catch(DefinitionException expected){assertTrue(expected.getMessage().contains("Prison combat extension"));}
    }
    JsonObject combat=DomainFixtures.PROFILE.document("mob-combat-adopted"),mob=combat.getAsJsonArray("mobs").get(0).getAsJsonObject();
    JsonObject fields=new JsonObject(),quotas=new JsonObject();fields.addProperty("health_fraction",.25);quotas.addProperty("missing",3);fields.add("mob_quotas",quotas);mob.add("damage_summons",fields);
    try{DomainFixtures.withDocuments(Collections.singletonMap("mob-combat-adopted",combat),m->m.addProperty("profileId","prison_v1"));fail();}
    catch(DefinitionException expected){assertTrue(expected.getMessage().contains("unknown child family"));}
    quotas.remove("missing");quotas.addProperty("Zombie",3);
    for(JsonElement value:Arrays.asList(new JsonPrimitive(0),new JsonPrimitive(-.1),new JsonPrimitive(1),new JsonPrimitive(".25"))) {
      fields.add("health_fraction",value);
      try{DomainFixtures.withDocuments(Collections.singletonMap("mob-combat-adopted",combat),m->m.addProperty("profileId","prison_v1"));fail();}
      catch(DefinitionException expected){}
    }
  }
}

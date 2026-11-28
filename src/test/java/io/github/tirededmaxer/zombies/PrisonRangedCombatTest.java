package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.match.*;
import java.util.*;
import org.junit.Test;

/** Source roles and selected working parameters; physical geometry/base attributes are process fixtures. */
public class PrisonRangedCombatTest {
  static ProfileSnapshot profile() throws Exception {
    return PrisonEnemyCombatTest.profile(1,null,"Bomb","Human Zombie","Drowned","King Drowned","Prisoner Skeleton","Shady Skeleton","Inferno Pigman","Fly Zombie","Fly Pigman");
  }
  static MobLifecycleService.Entry spawn(EnemyAiFixture f,String family,Vec3 at,long tick) throws Exception {
    return f.mobs.entry(f.mobs.spawnEncounter("ranged/"+family+"/"+tick,family,at,tick));
  }
  @Test public void humanThreeShotBurstRunsInActualAiAndCancelsAfterTargetLeavesRange() throws Exception {
    ProfileSnapshot p=profile();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");
    spawn(f,"Human Zombie",new Vec3(0,64,0),60);
    for(int tick=60;tick<=80;tick++)f.frame(tick);
    List<MobAiService.SkillEvent> emitted=new ArrayList<>();for(MobAiService.SkillEvent event:f.ai.skillEvents())if(event.phase==MobAiService.SkillPhase.EMITTING)emitted.add(event);
    assertEquals(3,emitted.size());assertEquals(71,emitted.get(0).tick);assertEquals(74,emitted.get(1).tick);assertEquals(77,emitted.get(2).tick);
    // The shared player damage cooldown remains authoritative within a rapid burst.
    List<EnemyCombatService.DamageEvent> events=f.enemy.drainEvents();assertEquals(1,events.size());
    for(EnemyCombatService.DamageEvent event:events){assertEquals("Human Zombie",event.family);assertEquals(EnemyCombatService.Kind.PROJECTILE,event.kind);assertEquals(2,event.rawHp,0);}
    assertEquals(18,f.player().hp(),0);assertEquals(0,f.enemy.damagingProjectiles());
    f.player().move(new Vec3(0,64,50));for(int tick=81;tick<=150;tick++)f.frame(tick);assertTrue(f.enemy.drainEvents().isEmpty());
  }
  @Test public void thrownBombIsOneDistanceReducedBlastWithoutAnExtraDirectHit() throws Exception {
    ProfileSnapshot p=profile();PlayerSession near=DomainFixtures.player(1,new Vec3(0,64,5),p),far=DomainFixtures.player(2,new Vec3(1.8,64,5),p);
    EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal",near,far);MobLifecycleService.Entry bomb=spawn(f,"Bomb",new Vec3(0,64,0),60);
    assertFalse(bomb.plan.definition.meleeEnabled);near.move(new Vec3(0,64,.6));assertEquals(0,f.enemy.melee(bomb,near,60),0);near.move(new Vec3(0,64,5));
    assertTrue(f.enemy.launch(bomb,near,60));assertEquals(MobAppearance.Material.TNT,f.enemy.projectiles().get(0).item);
    for(int tick=60;tick<120 && f.enemy.damagingProjectiles()>0;tick++)f.enemy.tick(tick,true);
    assertEquals(0,f.enemy.damagingProjectiles());List<EnemyCombatService.DamageEvent> events=f.enemy.drainEvents();assertEquals(2,events.size());
    assertTrue(near.hp()<far.hp());for(EnemyCombatService.DamageEvent e:events){assertEquals(EnemyCombatService.Kind.BLAST,e.kind);assertTrue(e.rawHp>0 && e.rawHp<=4);}
    EnemyCombatService.Shot last=f.frames.get(f.frames.size()-1);double expected=4*(1-Math.sqrt(f.playerBounds(near).distanceSquared(last.position()))/3);
    assertEquals(expected,20-near.hp(),1e-9);f.enemy.tick(121,true);assertEquals(0,f.enemy.drainEvents().size());
  }
  @Test public void sourcePrismarineShotPassesAlliedMobsAndScalesDifficultyOnce() throws Exception {
    ProfileSnapshot p=profile();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","hard");
    MobLifecycleService.Entry drowned=spawn(f,"Drowned",new Vec3(0,64,0),60),ally=spawn(f,"Zombie",new Vec3(0,64,4),60);
    double hp=ally.hostile.hp();f.player().move(new Vec3(0,64,8));assertTrue(f.enemy.launch(drowned,f.player(),60));
    assertEquals(MobAppearance.Material.PRISMARINE_SHARD,f.enemy.projectiles().get(0).item);
    for(int tick=60;tick<120 && f.enemy.damagingProjectiles()>0;tick++)f.enemy.tick(tick,true);
    assertEquals(hp,ally.hostile.hp(),0);List<EnemyCombatService.DamageEvent> events=f.enemy.drainEvents();assertEquals(1,events.size());
    assertEquals(EnemyCombatService.Kind.PROJECTILE,events.get(0).kind);assertEquals(6*1.15,events.get(0).rawHp,1e-12);
    assertTrue(f.enemy.launch(drowned,f.player(),121));assertEquals(1,f.enemy.damagingProjectiles());
    f.enemy.clearRound();assertEquals(0,f.enemy.damagingProjectiles());
  }
  @Test public void bombCombatDeathExplodesOnceButTechnicalRemovalNeverDoes() throws Exception {
    ProfileSnapshot p=profile();PlayerSession near=DomainFixtures.player(1,new Vec3(0,64,1),p),far=DomainFixtures.player(2,new Vec3(0,64,2),p),hidden=DomainFixtures.player(3,new Vec3(-1,64,0),p);
    EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal",near,far,hidden);
    f.world.shape(new BlockPos(-1,64,0),new Bounds(new Vec3(-.8,63,-1),new Vec3(-.6,67,1)));
    MobLifecycleService.Entry bomb=spawn(f,"Bomb",new Vec3(0,64,0),60);f.kill(bomb,60);
    assertTrue(near.hp()<far.hp());assertEquals(20,hidden.hp(),0);assertEquals(2,f.enemy.drainEvents().size());
    assertFalse(f.mobs.combatDeath(bomb.plan.id,near.id,60));double after=near.hp();
    spawn(f,"Bomb",new Vec3(0,64,0),61);f.mobs.clearRound(61);
    assertEquals(after,near.hp(),0);assertTrue(f.enemy.drainEvents().isEmpty());assertEquals(1,f.mobs.kills(near.id));
  }
  @Test public void anAlreadyThrownBombSurvivesItsSourceAndStillHasOneImpact() throws Exception {
    ProfileSnapshot p=profile();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");
    MobLifecycleService.Entry bomb=spawn(f,"Bomb",new Vec3(0,64,0),60);assertTrue(f.enemy.launch(bomb,f.player(),60));f.kill(bomb,61);
    assertEquals(1,f.enemy.damagingProjectiles());assertEquals(20,f.player().hp(),0);
    for(int tick=61;tick<120 && f.enemy.damagingProjectiles()>0;tick++)f.enemy.tick(tick,true);
    assertEquals(0,f.enemy.damagingProjectiles());List<EnemyCombatService.DamageEvent> events=f.enemy.drainEvents();assertEquals(1,events.size());
    assertEquals(EnemyCombatService.Kind.BLAST,events.get(0).kind);assertEquals(bomb.plan.id,events.get(0).source);
  }
  @Test public void lethalDeathExplosionTakesTheActualLoopToWipeBeforeAnyRoundProgress() throws Exception {
    ProfileSnapshot p=profile();TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,71,p);f.to(61);
    f.life.damage(f.buyer().id,19,0,61);assertEquals(1,f.buyer().hp(),0);f.to(71);f.enemyTargets=true;
    Long id=f.combat.mobs().spawnEncounter("last-bomb","Bomb",f.buyer().feet().add(new Vec3(0,0,1)),71);
    f.submit(f.buyer(),()->{assertTrue(new DamageService(p).periodic(f.buyer().id,f.combat.mobs().entry(id).hostile,10000,"test").killed);assertTrue(f.combat.mobs().combatDeath(id,f.buyer().id,f.loop.clock().simulationTick()));});
    f.loop.tick();assertEquals(MatchStateMachine.State.LOST,f.loop.flow().state());assertEquals("WIPE",f.loop.flow().terminalReason());
    assertEquals(1,f.loop.flow().round());assertTrue(f.nativeEntities.isEmpty());assertTrue(f.faults.toString(),f.faults.isEmpty());
  }
  @Test public void sourceIgnitingFamiliesUseOneCustomFireContainerAndCleanup() throws Exception {
    ProfileSnapshot p=profile();for(String family:Arrays.asList("Inferno Pigman","Fly Zombie","Fly Pigman")) {
      EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");f.player().move(new Vec3(0,64,.6));
      MobLifecycleService.Entry e=spawn(f,family,new Vec3(0,64,0),60);assertTrue(f.enemy.melee(e,f.player(),60)>0);
      assertEquals(100,f.enemy.fire(f.player().id).endTick);f.enemy.terminate();assertNull(f.enemy.fire(f.player().id));
    }
  }
  @Test public void prisonCombatFieldsAreRejectedInBothExistingMaps() throws Exception {
    for(String map:Arrays.asList("dead_end_v1","bad_blood_v1")) {
      JsonObject combat=DomainFixtures.PROFILE.document("mob-combat-adopted");combat.getAsJsonArray("mobs").get(0).getAsJsonObject().addProperty("melee_enabled",false);
      try{DomainFixtures.withDocuments(Collections.singletonMap("mob-combat-adopted",combat),m->m.addProperty("profileId",map));fail();}
      catch(DefinitionException expected){assertTrue(expected.getMessage().contains("Prison combat extension"));}
    }
  }
}

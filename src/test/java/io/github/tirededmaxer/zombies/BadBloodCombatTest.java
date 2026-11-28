package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import org.junit.Test;

public class BadBloodCombatTest {
  static final ProfileSnapshot P=new DefinitionCompiler(DefinitionSource.classpath(
      BadBloodCombatTest.class.getClassLoader())).compile("profiles/bad_blood_v1/profile-manifest.json");

  @Test public void witherAbilitiesHaveWindupSingleTargetsAndTeamFireAndStopAfterDeath() throws Exception {
    PlayerSession one=DomainFixtures.player(1,new Vec3(0,64,5),P);
    PlayerSession outside=DomainFixtures.player(2,new Vec3(10,64,5),P);
    EnemyAiFixture f=new EnemyAiFixture(P,"Wither","normal",one,outside);
    f.outsideHall.add(outside.id);
    MobLifecycleService.Entry boss=f.spawn("Wither",new Vec3(0,65,0),0,true);
    assertTrue(f.enemy.livingWither());
    assertFalse(f.enemy.launch(boss,outside,60));
    f.enemy.tick(100,true);assertEquals(20,one.hp(),0);
    assertEquals(Arrays.asList("windup/lightning"),f.abilities);
    f.enemy.tick(130,true);assertEquals(17,one.hp(),0);assertEquals(20,outside.hp(),0);
    int before=f.knockbacks;
    f.enemy.tick(290,true);f.enemy.tick(320,true);
    assertEquals(before+1,f.knockbacks);assertEquals(17,one.hp(),0);
    f.enemy.tick(480,true);f.enemy.tick(510,true);
    assertEquals(15,one.hp(),0);assertEquals(18,outside.hp(),0);
    assertNotNull(f.enemy.fire(one.id));assertNotNull(f.enemy.fire(outside.id));
    f.enemy.tick(530,true);assertEquals(14,one.hp(),0);assertEquals(17,outside.hp(),0);
    f.kill(boss,531);assertFalse(f.enemy.livingWither());
    int events=f.abilities.size();f.enemy.tick(1000,true);assertEquals(events,f.abilities.size());
    f.enemy.clearRound();assertNull(f.enemy.fire(one.id));
  }

  @Test public void witherHealsOnePerSecondWithoutMovingOrExceedingFullHealth() throws Exception {
    EnemyAiFixture f=new EnemyAiFixture(P,"Wither","normal");
    MobLifecycleService.Entry boss=f.spawn("Wither",new Vec3(0,64,0),0,true);
    assertEquals(1900,boss.hostile.hp(),0);
    new DamageService(P).periodic(f.player().id,boss.hostile,2,"test");
    for(int t=0;t<=60;t++)f.frame(t);
    assertEquals(1900,boss.hostile.hp(),0);assertEquals(0,f.navigations);
    assertEquals(new Vec3(0,64,0),boss.hostile.feet());assertTrue(f.pins>0);
  }

  @Test public void witherSkeletonFirstHeadshotBreaksPumpkinOnceAndDoesNotBypassArmor() throws Exception {
    EnemyAiFixture f=new EnemyAiFixture(P,"Wither Skeleton","normal");
    MobLifecycleService.Entry e=f.spawn("Wither Skeleton");
    DamageService damage=new DamageService(P);
    DamageService.HitKey key=new DamageService.HitKey(new UUID(8,1),0,e.plan.id,"head");
    DamageService.Result first=damage.direct(key,f.player().id,e.hostile,P.weapon("pistol"),0,true,1,1,false,false);
    assertTrue(first.appliedHp>0);assertFalse(first.critical);assertFalse(e.hostile.headshotShield());
    assertTrue(damage.direct(key,f.player().id,e.hostile,P.weapon("pistol"),0,true,1,1,false,false).duplicate);
    DamageService.Result second=damage.direct(new DamageService.HitKey(new UUID(8,2),0,e.plan.id,"head"),
        f.player().id,e.hostile,P.weapon("pistol"),0,true,1,1,false,false);
    assertTrue(second.critical);assertTrue(second.appliedHp>first.appliedHp);
  }

  @Test public void slimeRainBuffIsHardAndRipOnlyAndRequiresExposure() throws Exception {
    for(String mode:new String[]{"normal","hard","rip"}) {
      EnemyAiFixture f=new EnemyAiFixture(P,"Slime Zombie",mode);
      MobLifecycleService.Entry e=f.spawn("Slime Zombie");
      f.wet=true;f.frame(60);
      boolean enabled=!mode.equals("normal");
      assertEquals(enabled,e.hostile.wet());
      assertEquals(e.plan.attributes.movement*(enabled?1.25:1),f.movements.get(e.plan.id),1e-9);
      f.wet=false;f.frame(61);assertFalse(e.hostile.wet());
      assertEquals(e.plan.attributes.movement,f.movements.get(e.plan.id),1e-9);
    }
  }

  @Test public void heroSummonsBothFamiliesUnderOneCapAndLightningCrossingsFireOnce() throws Exception {
    EnemyAiFixture f=new EnemyAiFixture(P,"Herobrine","normal");
    MobLifecycleService.Entry hero=f.spawn("Herobrine",new Vec3(0,64,0),0,true);
    f.mobs.periodic(120,id -> true);f.mobs.children(120);
    Set<String> families=new HashSet<>();
    for(MobLifecycleService.Entry e:f.mobs.entries())if(e.plan.parent==hero.plan.id)families.add(e.plan.mob);
    assertEquals(new HashSet<>(Arrays.asList("Herobrine's Minion","Invisible Zombie")),families);
    assertEquals(2,f.mobs.childAlive());
    f.mobs.periodic(240,id -> true);f.mobs.children(240);assertEquals(2,f.mobs.childAlive());
    DamageService d=new DamageService(P);
    d.periodic(f.player().id,hero.hostile,hero.plan.attributes.health*.5,"test");
    f.enemy.tick(240,true);assertEquals(12,f.player().hp(),0);
    f.enemy.tick(241,true);assertEquals(1,f.abilities.size());
    d.periodic(f.player().id,hero.hostile,hero.plan.attributes.health*.25,"test");
    f.enemy.tick(300,true);assertEquals(4,f.player().hp(),0);
    f.enemy.tick(301,true);assertEquals(2,f.abilities.size());
  }

  @Test public void lilyCompanionsUseSameOutsideWindowAndDifficultyCountWithoutPrimaryQuota() throws Exception {
    int index=0;
    for(String mode:new String[]{"normal","hard","rip"}) {
      EnemyAiFixture f=new EnemyAiFixture(P,"Lily",mode);
      MobLifecycleService.Entry lily=f.spawn("Lily",new Vec3(0,64,0),60,false);
      f.mobs.children(61);
      assertEquals(1,f.mobs.primaryAlive());assertEquals(++index,f.mobs.childAlive());
      for(MobLifecycleService.Entry e:f.mobs.entries())if(e.plan.mob.equals("Ellie")) {
        assertEquals(lily.window,e.window);assertFalse(e.exitedWindow());
        assertEquals(new int[]{30,53,65}[index-1],e.hostile.hp(),0);
        assertTrue(e.plan.visual.baby);assertEquals("WOLF",e.plan.visual.entityType);
      }
    }
  }

  @Test public void witchPotionActuallyPoisonsAfterFlightAndPoisonDoesNotKill() throws Exception {
    PlayerSession p=DomainFixtures.player(1,new Vec3(0,64,5),P);
    EnemyAiFixture f=new EnemyAiFixture(P,"Witch","normal",p);
    MobLifecycleService.Entry witch=f.spawn("Witch",new Vec3(0,64,0),0,true);
    assertTrue(f.enemy.launch(witch,p,60));
    assertEquals(32660,f.enemy.projectiles().get(0).potion);assertEquals(20,p.hp(),0);
    for(int t=61;t<=100;t++)f.enemy.tick(t,true);
    assertTrue(f.enemy.debuffTicks(p.id,"poison",100)>0);
    assertTrue(f.life.damage(p.id,p.hp()-2,0,100)>0);
    for(int t=101;t<=350;t++)f.enemy.tick(t,true);
    assertEquals(1,p.hp(),0);assertEquals(PlayerSession.LifeState.ALIVE,p.life());
    assertEquals(0,f.enemy.debuffTicks(p.id,"poison",350));
    f.enemy.clearRound();assertEquals(0,f.enemy.weaknessPenalty(p.id,350),0);
  }

  @Test public void onlyChargedCreeperExplodesFromDamageWithoutAnyTarget() throws Exception {
    for(String name:new String[]{"Creeper","Charged Creeper"}) {
      EnemyAiFixture f=new EnemyAiFixture(P,name,"normal");
      MobLifecycleService.Entry e=f.spawn(name);
      f.invalidTargets.add(f.player().id);
      new DamageService(P).periodic(f.player().id,e.hostile,.1,"test");
      for(int t=61;t<=85;t++)f.frame(t);
      assertEquals(name.equals("Charged Creeper"),f.mobs.entry(e.plan.id)==null);
    }
  }

  @Test public void ellieCocoaArmsThenExplodesAndClarenceOnlyFlashesOutdoorPlayers() throws Exception {
    EnemyAiFixture f=new EnemyAiFixture(P,"Lily","normal");
    f.spawn("Lily",new Vec3(0,64,0),60,false);f.mobs.children(61);
    MobLifecycleService.Entry puppy=null;
    for(MobLifecycleService.Entry e:f.mobs.entries())if(e.plan.mob.equals("Ellie"))puppy=e;
    assertNotNull(puppy);f.mobs.exitedWindow(puppy.plan.id);
    f.mobs.move(puppy.plan.id,EnemyAiFixture.body(new Vec3(0,64,0)));
    f.enemy.tick(62,true);assertEquals(1,f.enemy.cocoaMines().size());
    f.player().move(new Vec3(0,64,.5));f.enemy.tick(71,true);assertEquals(20,f.player().hp(),0);
    f.enemy.tick(72,true);assertTrue(f.enemy.cocoaMines().isEmpty());assertEquals(18,f.player().hp(),0);
    f.enemy.clearRound();assertEquals(0,f.enemy.damagingProjectiles());
    EnemyAiFixture c=new EnemyAiFixture(P,"Zombie","normal");
    c.mobs.spawnEncounter("clarence","Clarence",new Vec3(0,64,0),0);
    c.enemy.tick(100,true);assertEquals(20,c.player().hp(),0);
    c.outdoorPlayers.add(c.player().id);c.enemy.tick(200,true);assertEquals(19.5,c.player().hp(),0);
    assertEquals(Arrays.asList("lightning"),c.abilities);
  }
}

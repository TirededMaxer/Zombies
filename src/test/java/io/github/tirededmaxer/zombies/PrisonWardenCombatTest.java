package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import java.util.stream.*;
import org.junit.Test;

/** Real lifecycle/damage services; timing, geometry, models and ballistics are explicit fixtures. */
public class PrisonWardenCombatTest {
  static ProfileSnapshot adopted() throws Exception {
    return PrisonEnemyCombatTest.profile(1,
        io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.runtime("prison-warden-candidate"),
        "Warden","Guard Zombie","Drowned Wolf");
  }
  static ProfileSnapshot profile() throws Exception {
    return PrisonEnemyCombatTest.profile(1,PrisonWardenTest.fixture(),"Warden","Guard Zombie","Drowned Wolf");
  }
  static EnemyAiFixture fixture(PrisonWardenAbilities.Ability next,PlayerSession... roster) throws Exception {
    return new EnemyAiFixture(profile(),"Zombie","normal",new DeterministicRandom(PrisonWardenTest.seedFor(next)),roster);
  }
  static MobLifecycleService.Entry boss(EnemyAiFixture f,String key) throws Exception {
    return f.mobs.entry(f.mobs.spawnEncounter(key,"Warden",new Vec3(0,64,0),60));
  }
  static void advance(EnemyAiFixture f,int from,int to) {for(int i=from;i<=to;i++)f.enemy.tick(i,true);}

  @Test public void adoptedFirstPatternUsesActualSourceHpAndSixPlusSixAcrossAllModes() throws Exception {
    ProfileSnapshot p=adopted();
    for(String mode:Arrays.asList("normal","hard","rip")) {
      EnemyAiFixture f=new EnemyAiFixture(p,"Zombie",mode);f.mobs.startRound(mode,30);MobLifecycleService.Entry boss=boss(f,"adopted");
      assertEquals(p.attributes("Warden",mode,30,1).health,boss.hostile.hp(),0);
      advance(f,60,419);assertEquals(0,f.mobs.queuedChildren());f.enemy.tick(420,true);assertEquals(12,f.mobs.queuedChildren());
      f.mobs.children(420);int guards=0,wolves=0;
      for(MobLifecycleService.Entry e:f.mobs.entries())if(e!=boss) {
        if(e.plan.mob.equals("Guard Zombie")){guards++;assertEquals(mode.equals("normal")?27:mode.equals("hard")?37:47,e.hostile.hp(),0);}
        if(e.plan.mob.equals("Drowned Wolf"))wolves++;
      }assertEquals(6,guards);assertEquals(6,wolves);assertEquals(1,Collections.frequency(f.abilities,"warden/summon"));
      f.mobs.terminate(421);assertEquals(0,f.mobs.childAlive());
    }
  }
  @Test public void adoptedVolleyHasTwelveFiniteActualProjectilesAndCleanupRemovesThem() throws Exception {
    ProfileSnapshot p=adopted();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","rip",new DeterministicRandom(PrisonWardenTest.seedFor(PrisonWardenAbilities.Ability.FIREBALL)));
    f.player().move(new Vec3(0,64,1000));boss(f,"adopted-volley");advance(f,60,795);
    Map<Long,EnemyCombatService.Shot> shots=new TreeMap<>();for(EnemyCombatService.Shot s:f.frames)shots.put(s.id,s);
    assertEquals(12,shots.size());int i=0;for(EnemyCombatService.Shot s:shots.values()) {
      assertEquals(740+5*i++,s.bornTick);assertEquals(6*1.3,s.damage,1e-9);assertEquals(100,s.lifetimeTicks);
    }
    assertTrue(f.enemy.damagingProjectiles()>0);f.enemy.clearRound();assertEquals(0,f.enemy.damagingProjectiles());
  }
  @Test public void adoptedLightningKeepsSixSecondWarningAndAppliesOneDifficultyFactorInsideRadius() throws Exception {
    ProfileSnapshot p=adopted();PlayerSession near=DomainFixtures.player(1,new Vec3(0,64,6),p),far=DomainFixtures.player(2,new Vec3(0,64,9),p);
    EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","hard",new DeterministicRandom(PrisonWardenTest.seedFor(PrisonWardenAbilities.Ability.LIGHTNING)),near,far);
    boss(f,"adopted-lightning");f.world.shape(new BlockPos(0,64,3),new Bounds(new Vec3(-1,64,2.8),new Vec3(1,67,3.2)));
    advance(f,60,839);assertEquals(20,near.hp(),0);f.enemy.tick(840,true);
    List<EnemyCombatService.DamageEvent> events=f.enemy.drainEvents();assertEquals(1,events.size());
    assertEquals(12*1.15,events.get(0).rawHp,1e-9);assertEquals(20-12*1.15,near.hp(),1e-9);assertEquals(20,far.hp(),0);
  }

  @Test public void completedFirstCastReservesSixGuardsAndSixWolvesExactlyOnce() throws Exception {
    EnemyAiFixture f=fixture(PrisonWardenAbilities.Ability.SUMMON);MobLifecycleService.Entry boss=boss(f,"warden");
    assertEquals(2000,boss.hostile.hp(),0);advance(f,60,64);assertEquals(0,f.mobs.queuedChildren());
    f.enemy.tick(65,true);assertEquals(12,f.mobs.queuedChildren());
    try {f.enemy.tick(65,true);fail();}catch(IllegalArgumentException expected) {assertTrue(expected.getMessage().contains("Duplicate/backward"));}
    assertEquals(12,f.mobs.queuedChildren());
    f.mobs.children(65);assertEquals(13,f.mobs.childAlive());assertEquals(0,f.mobs.primaryAlive());
    Map<String,Long> counts=f.mobs.entries().stream().filter(e->e.plan.origin==MobLifecycleService.Origin.CHILD)
        .peek(e->{assertEquals(boss.plan.id,e.plan.parent);assertEquals(MobLifecycleService.ChildReason.ABILITY,e.plan.childReason);})
        .collect(Collectors.groupingBy(e->e.plan.mob,Collectors.counting()));
    assertEquals(Long.valueOf(6),counts.get("Guard Zombie"));assertEquals(Long.valueOf(6),counts.get("Drowned Wolf"));
    assertEquals(1,Collections.frequency(f.abilities,"warden/summon"));
  }
  @Test public void summonReceiptsCannotDuplicateOrCrossParentsAndRespectTheGlobalChildCap() throws Exception {
    EnemyAiFixture f=fixture(PrisonWardenAbilities.Ability.SUMMON);MobLifecycleService.Entry a=boss(f,"a"),b=boss(f,"b");
    Map<String,Integer> quotas=f.profile.prisonWarden.summons;UUID cast=new UUID(70,1);
    assertTrue(f.mobs.summonAbility(cast,a.plan.id,quotas,60));assertTrue(f.mobs.summonAbility(cast,a.plan.id,quotas,60));
    assertFalse(f.mobs.summonAbility(cast,b.plan.id,quotas,60));assertEquals(12,f.mobs.queuedChildren());
    for(int i=2;i<=10;i++)assertTrue(f.mobs.summonAbility(new UUID(70,i),b.plan.id,quotas,60));
    assertEquals(f.profile.mobContent.childCap,f.mobs.childAlive()+f.mobs.queuedChildren());
    f.mobs.children(60);assertEquals(f.profile.mobContent.childCap,f.mobs.childAlive());assertEquals(0,f.mobs.queuedChildren());
    assertEquals(0,f.mobs.primaryAlive());
  }
  @Test public void lightningUsesUnifiedDamageRadiusAndLineOfSightWithoutVanillaDamage() throws Exception {
    ProfileSnapshot p=profile();PlayerSession near=DomainFixtures.player(1,new Vec3(0,64,2),p),far=DomainFixtures.player(2,new Vec3(0,64,6),p);
    EnemyAiFixture f=fixture(PrisonWardenAbilities.Ability.LIGHTNING,near,far);boss(f,"warden");double hp=near.hp();
    advance(f,60,73);assertEquals(hp,near.hp(),0);f.enemy.tick(74,true);assertEquals(hp-4,near.hp(),0);assertEquals(hp,far.hp(),0);
    List<EnemyCombatService.DamageEvent> damage=f.enemy.drainEvents();assertEquals(1,damage.size());
    assertEquals("Warden",damage.get(0).family);assertEquals(EnemyCombatService.Kind.BLAST,damage.get(0).kind);
    assertEquals(1,Collections.frequency(f.abilities,"warden/lightning"));
    EnemyAiFixture blocked=fixture(PrisonWardenAbilities.Ability.LIGHTNING);blocked.player().move(new Vec3(0,64,2));boss(blocked,"warden");
    blocked.world.shape(new BlockPos(0,64,1),new Bounds(new Vec3(-1,64,.8),new Vec3(1,66,1.2)));
    double initial=blocked.player().hp();advance(blocked,60,74);assertEquals(initial,blocked.player().hp(),0);assertTrue(blocked.enemy.drainEvents().isEmpty());
  }
  @Test public void finiteFireballVolleyStopsAfterDeathAndAlreadyEmittedShotsExpire() throws Exception {
    EnemyAiFixture f=fixture(PrisonWardenAbilities.Ability.FIREBALL);f.player().move(new Vec3(0,64,50));MobLifecycleService.Entry warden=boss(f,"warden");
    advance(f,60,75);Map<Long,EnemyCombatService.Shot> shots=new TreeMap<>();for(EnemyCombatService.Shot shot:f.frames)shots.put(shot.id,shot);
    assertEquals(3,shots.size());assertEquals(Arrays.asList(71L,73L,75L),shots.values().stream().map(s->s.bornTick).collect(Collectors.toList()));
    for(EnemyCombatService.Shot shot:shots.values()) {assertEquals("Warden",shot.family);assertEquals(12,shot.lifetimeTicks);assertEquals(2,shot.damage,0);}
    f.kill(warden,76);advance(f,76,100);assertEquals(3,f.frames.stream().map(s->s.id).distinct().count());
    int ended=f.frames.size();advance(f,101,120);assertEquals(ended,f.frames.size());
    assertEquals(12,f.mobs.queuedChildren());f.mobs.children(120);assertEquals(0,f.mobs.queuedChildren()); // Timed-out reservations do not respawn after death.
  }
  @Test public void roundCleanupCancelsWindupsAndExistingProjectiles() throws Exception {
    EnemyAiFixture f=fixture(PrisonWardenAbilities.Ability.FIREBALL);f.player().move(new Vec3(0,64,50));boss(f,"warden");advance(f,60,71);
    assertFalse(f.frames.isEmpty());f.enemy.clearRound();f.mobs.clearRound(72);int frames=f.frames.size(),abilities=f.abilities.size();
    advance(f,72,100);assertEquals(frames,f.frames.size());assertEquals(abilities,f.abilities.size());assertEquals(0,f.mobs.queuedChildren());
  }
  @Test public void deathDuringFirstWarningCannotSummonAndCommittedChildrenSurviveParentDeath() throws Exception {
    EnemyAiFixture pending=fixture(PrisonWardenAbilities.Ability.SUMMON);MobLifecycleService.Entry a=boss(pending,"a");
    advance(pending,60,63);pending.kill(a,64);advance(pending,64,70);assertEquals(0,pending.mobs.queuedChildren());
    assertFalse(pending.abilities.contains("warden/summon"));
    EnemyAiFixture committed=fixture(PrisonWardenAbilities.Ability.SUMMON);MobLifecycleService.Entry b=boss(committed,"b");
    advance(committed,60,65);committed.kill(b,66);committed.mobs.children(66);assertEquals(12,committed.mobs.childAlive());
    advance(committed,66,100);assertEquals(1,Collections.frequency(committed.abilities,"warden/summon"));
  }
  @Test public void wardenWarningIsLocalizedAndScopedToPrison() throws Exception {
    TextCatalog text=new TextCatalog(profile());Map<String,TextCatalog.Value> args=Collections.singletonMap("ability",TextCatalog.Value.plain("Summon Minions"));
    String warning=text.render("prison.warden.warning","en_us",args);
    Map<String,TextCatalog.Value> chineseArgs=Collections.singletonMap("ability",
        TextCatalog.Value.plain(profile().prisonWarden.abilityName("summon","zh_cn")));
    assertEquals("§6典狱长§7即将使用§a召唤仆从§7！",
        text.render("prison.warden.warning","zh_cn",chineseArgs));
    assertEquals("The Warden is about to use Summon Minions!",warning.replaceAll("\u00a7[0-9a-fk-or]",""));
    assertFalse(new TextCatalog(DomainFixtures.PROFILE).keys().contains("prison.warden.warning"));
  }
}

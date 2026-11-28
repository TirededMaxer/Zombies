package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import org.junit.Test;

public class EnemyCombatTest {
  @Test
  public void broodmotherBeamHitsEveryVisibleAlivePlayerAndExcludesThePlayerBehindWall() throws Exception {
    PlayerSession one = DomainFixtures.player(1, new Vec3(0, 64, 5));
    PlayerSession two = DomainFixtures.player(2, new Vec3(5, 64, 0));
    PlayerSession hidden = DomainFixtures.player(3, new Vec3(0, 64, -5));
    EnemyAiFixture f = new EnemyAiFixture("The Broodmother", "normal", one, two, hidden);
    MobLifecycleService.Entry e = f.spawn("The Broodmother");
    f.world.shape(new BlockPos(0, 64, -3), new Bounds(new Vec3(-1, 63, -3), new Vec3(1, 67, -2)));
    assertTrue(f.enemy.launch(e, one, 60));
    assertEquals(12, one.hp(), 0);
    assertEquals(12, two.hp(), 0);
    assertEquals(20, hidden.hp(), 0);
    assertEquals(0, f.enemy.damagingProjectiles());
  }

  @Test
  public void guardianBeamDealsImmediateDamageAndWallCancelsTheNextWindup() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Guardian Zombie");
    MobLifecycleService.Entry e = f.spawn("Guardian Zombie");
    for (long t = 60; t <= 77; t++) f.frame(t);
    assertEquals(15, f.player().hp(), 0);
    assertEquals(0, f.enemy.damagingProjectiles());
    assertEquals(MobAiService.SkillPhase.COOLDOWN, f.ai.view(e.plan.id).skill);
    f.world.shape(new BlockPos(0, 64, 2), new Bounds(new Vec3(-1, 63, 2), new Vec3(1, 67, 3)));
    for (long t = 78; t <= 140; t++) f.frame(t);
    assertEquals(15, f.player().hp(), 0);
    assertEquals(0, f.spread.drawCount());
  }

  @Test
  public void infernoLeavesIgnitingFireUntilExpiryAndRoundCleanupRemovesIt() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Inferno");
    MobLifecycleService.Entry e = f.spawn("Inferno");
    f.world.put(new io.github.tirededmaxer.zombies.world.LegacyBlockState(new BlockPos(0, 63, 0), 1, 0));
    f.world.put(new io.github.tirededmaxer.zombies.world.LegacyBlockState(new BlockPos(1, 63, 0), 1, 0));
    f.enemy.tick(60, true);
    assertEquals(1, f.enemy.firePatches().size());
    f.moveNative(e, new Vec3(1.5, 64, .5));
    f.mobs.move(e.plan.id, f.nativeGeometry.get(e.plan.id));
    f.enemy.tick(61, true);
    assertEquals(2, f.enemy.firePatches().size());
    f.player().move(new Vec3(.5, 64, .5));
    f.enemy.tick(62, true);
    assertNotNull(f.enemy.fire(f.player().id));
    f.kill(e, 63);
    for (long t = 63; t <= 82; t++) f.enemy.tick(t, true);
    assertEquals(19, f.player().hp(), 0);
    assertEquals(2, f.enemy.firePatches().size());
    f.enemy.tick(161, true);
    assertTrue(f.enemy.firePatches().isEmpty());
    f.enemy.clearRound();
    assertNull(f.enemy.fire(f.player().id));
  }

  @Test
  public void positiveDamageCancelsRescueButImmunityAndCooldownDoNot() throws Exception {
    PlayerSession owner = DomainFixtures.player(1, new Vec3(0, 64, .6));
    PlayerSession down = DomainFixtures.player(2, new Vec3(0, 64, 1));
    EnemyAiFixture f = new EnemyAiFixture("Zombie", "normal", owner, down);
    MobLifecycleService.Entry e = f.spawn("Zombie", new Vec3(0, 64, 0), 0, true);
    f.life.damage(down.id, 1000, 0, 60);
    f.life.damage(owner.id, 1000, 0, 60);
    assertEquals(
        ReasonCode.OK,
        f.life.machineRevive(Collections.singletonMap(owner.id, owner.downAnchor()), 61));
    owner.setSneaking(true);
    assertEquals(ReasonCode.OK, f.life.attemptRescue(owner.id, 62));
    f.life.tick(62);
    assertEquals(1, down.rescueProgress());
    assertEquals(0, f.enemy.melee(e, owner, 120), 0); // machine immunity [61,121)
    assertEquals(owner.id, down.rescueOwner());
    assertEquals(0, f.repairsCancelled);
    assertTrue(f.enemy.melee(e, owner, 121) > 0);
    assertNull(down.rescueOwner());
    assertEquals(0, down.rescueProgress());
    assertEquals(1, f.repairsCancelled);
    assertEquals(1, f.knockbacks);
    owner.setSneaking(true);
    assertEquals(ReasonCode.OK, f.life.attemptRescue(owner.id, 122));
    assertEquals(0, f.enemy.melee(e, owner, 130), 0);
    assertEquals(owner.id, down.rescueOwner());
    assertTrue(f.enemy.melee(e, owner, 131) > 0);
    assertNull(down.rescueOwner());
    assertEquals(2, f.enemy.drainEvents().size());
    assertEquals(131, e.progressDamageTick());
  }

  @Test
  public void lethalAppliedHpIsCappedAndDoesNotIgniteDownedPlayer() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Fire Zombie");
    MobLifecycleService.Entry e = f.spawn("Fire Zombie");
    f.player().move(new Vec3(0, 64, .5));
    f.armor = 10;
    f.life.damage(f.player().id, 18, 0, 60);
    double applied = f.enemy.melee(e, f.player(), 70);
    assertEquals(2, applied, 1e-12);
    assertEquals(PlayerSession.LifeState.DOWNED, f.player().life());
    assertNull(f.enemy.fire(f.player().id));
    assertEquals(0, f.knockbacks);
    EnemyCombatService.DamageEvent event = f.enemy.drainEvents().get(0);
    assertEquals(e.plan.attributes.meleeDamage, event.rawHp, 1e-12);
    assertEquals(2, event.appliedHp, 1e-12);
    assertEquals(PlayerSession.LifeState.DOWNED, event.life);
    assertEquals(0, f.enemy.melee(e, f.player(), 80), 0);
  }

  @Test
  public void allPrimaryFamiliesUseFrozenDifficultyMeleeAndSingleArmorReduction() throws Exception {
    int tested = 0;
    for (String difficulty : EnemyAiFixture.P.rounds.keySet())
      for (String family : EnemyAiFixture.P.mobs.keySet()) {
        int round;
        try {
          round = EnemyAiFixture.firstRound(family, difficulty);
        } catch (AssertionError child) {
          continue;
        }
        EnemyAiFixture f = new EnemyAiFixture(family, difficulty);
        MobLifecycleService.Entry e = f.spawn(family);
        f.armor = 10;
        f.player().move(new Vec3(0, 64, .5));
        assertEquals(
            Math.min(20, e.plan.attributes.meleeDamage * .6),
            f.enemy.melee(e, f.player(), 60),
            1e-10);
        assertEquals(0, f.player().wallet.balance());
        tested++;
      }
    assertEquals(42, tested);
  }

  @Test
  public void skillDamageHasNoRoundGrowthAndLaunchSnapshotNeverMutates() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze", "hard");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    assertTrue(f.enemy.launch(e, f.player(), 60));
    EnemyCombatService.Shot first = f.frames.get(0), queried = f.enemy.projectiles().get(0);
    assertEquals(4 * EnemyAiFixture.P.damageFactor("hard"), first.damage, 1e-12);
    Vec3 origin = first.position(), velocity = first.velocity();
    f.enemy.tick(60, true);
    f.enemy.tick(61, true);
    assertEquals(0, first.position().distanceSquared(origin), 0);
    assertEquals(0, queried.position().distanceSquared(origin), 0);
    assertEquals(0, first.velocity().distanceSquared(velocity), 0);
    assertTrue(f.enemy.projectiles().get(0).position().distanceSquared(origin) > 0);
    assertEquals(2, f.spread.drawCount());
  }

  @Test
  public void launchedShotPersistsAfterEmitterDeathThenHitsExactlyOnce() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    f.player().move(new Vec3(0, 64, 4));
    f.enemy.launch(e, f.player(), 60);
    f.kill(e, 60);
    for (long t = 60; t <= 75; t++) f.enemy.tick(t, true);
    assertEquals(0, f.enemy.damagingProjectiles());
    assertEquals(16, f.player().hp(), 1e-12);
    List<EnemyCombatService.DamageEvent> events = f.enemy.drainEvents();
    assertEquals(1, events.size());
    assertEquals(e.plan.id, events.get(0).source);
    assertEquals(EnemyCombatService.Kind.PROJECTILE, events.get(0).kind);
    assertNotNull(f.enemy.fire(f.player().id));
  }

  @Test
  public void arrowGravityMovesFirstAndExpiresBeforeDeadlineFlight() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Skelefish");
    MobLifecycleService.Entry e = f.spawn("Skelefish");
    f.enemy.launch(e, f.player(), 60);
    EnemyCombatService.Shot first = f.enemy.projectiles().get(0);
    Vec3 start = first.position(), v = first.velocity();
    f.invalidTargets.add(f.player().id);
    f.enemy.tick(60, true);
    EnemyCombatService.Shot moved = f.enemy.projectiles().get(0);
    assertEquals(0, moved.position().distanceSquared(start.add(v)), 1e-10);
    assertEquals(v.y - .05, moved.velocity().y, 1e-12);
    for (long t = 61; t < 160; t++) f.enemy.tick(t, true);
    assertEquals(1, f.enemy.damagingProjectiles());
    int frames = f.frames.size();
    f.enemy.tick(160, true);
    assertEquals(0, f.enemy.damagingProjectiles());
    assertEquals(frames, f.frames.size());
    assertTrue(f.enemy.drainEvents().isEmpty());
  }

  @Test
  public void wallCollisionProtectsPlayerAndRemovedOrForeignTargetsCannotBeHit() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    f.enemy.launch(e, f.player(), 60);
    f.world.shape(new BlockPos(0, 64, 2), new Bounds(new Vec3(-2, 63, 2), new Vec3(2, 67, 3)));
    for (long t = 60; t < 80; t++) f.enemy.tick(t, true);
    assertEquals(20, f.player().hp(), 0);
    assertTrue(f.enemy.drainEvents().isEmpty());
    PlayerSession alien = DomainFixtures.player(1, new Vec3(0, 64, .5));
    assertFalse(f.enemy.target(alien));
    assertEquals(0, f.enemy.melee(e, alien, 80), 0);
    f.life.disconnect(f.player().id, false);
    assertFalse(f.enemy.target(f.player()));
  }

  @Test
  public void infernoDirectVictimAndSplashVictimEachReceiveOneFullDamage() throws Exception {
    PlayerSession one = DomainFixtures.player(1, new Vec3(0, 64, 3));
    PlayerSession two = DomainFixtures.player(2, new Vec3(.7, 64, 3));
    EnemyAiFixture f = new EnemyAiFixture("Inferno", "normal", one, two);
    MobLifecycleService.Entry e = f.spawn("Inferno");
    f.enemy.launch(e, one, 60);
    for (long t = 60; t <= 70; t++) f.enemy.tick(t, true);
    assertEquals(14, one.hp(), 1e-12);
    assertEquals(14, two.hp(), 1e-12);
    List<EnemyCombatService.DamageEvent> events = f.enemy.drainEvents();
    assertEquals(2, events.size());
    assertEquals(EnemyCombatService.Kind.PROJECTILE, events.get(0).kind);
    assertEquals(EnemyCombatService.Kind.BLAST, events.get(1).kind);
    assertEquals(6, events.get(1).rawHp, 0);
    assertEquals(0, f.enemy.damagingProjectiles());
  }

  @Test
  public void explosionUsesEyeLosFullSphereAndDoesNotDamageTerrainOrSplitOnSelfDeath()
      throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Lil Bombie");
    MobLifecycleService.Entry e = f.spawn("Lil Bombie");
    f.player().move(new Vec3(0, 64, 1));
    f.world.floor(new BlockPos(0, 64, 0));
    assertTrue(f.enemy.explosion(e, f.player(), 60));
    assertEquals(14, f.player().hp(), 0);
    assertEquals(MobLifecycleService.Removal.SELF_EXPLOSION, f.mobs.removedReason(e.plan.id));
    assertEquals(0, f.mobs.kills(f.player().id));
    assertEquals(0, f.mobs.queuedChildren());
    assertEquals(0, f.world.writes);
    assertEquals(1, f.primaryRemovals.size());
    EnemyAiFixture b = new EnemyAiFixture("Bombie");
    MobLifecycleService.Entry boss = b.spawn("Bombie");
    b.player().move(new Vec3(0, 64, 2));
    b.enemy.explosion(boss, b.player(), 60);
    assertEquals(10, b.player().hp(), 0);
    assertNotNull(b.mobs.entry(boss.plan.id));
  }

  @Test
  public void unauthorizedSelfExplosionCannotEraseRegularQuota() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie");
    try {
      f.mobs.remove(e.plan.id, MobLifecycleService.Removal.SELF_EXPLOSION, 60);
      fail();
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("self-exploding"));
    }
    assertEquals(1, f.mobs.primaryAlive());
    assertNotNull(f.nativeGeometry.get(e.plan.id));
  }

  @Test
  public void fireRefreshPreservesPulseAndUsesActualOneHpWithoutArmor() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Fire Zombie");
    MobLifecycleService.Entry e = f.spawn("Fire Zombie");
    f.player().move(new Vec3(0, 64, .5));
    f.armor = 20;
    f.enemy.melee(e, f.player(), 60);
    double initial = f.player().hp();
    f.enemy.melee(e, f.player(), 70);
    double beforePulse = f.player().hp();
    assertEquals(80, f.enemy.fire(f.player().id).nextPulse);
    assertEquals(110, f.enemy.fire(f.player().id).endTick);
    f.kill(e, 70);
    f.active = false;
    for (long t = 70; t <= 110; t++) f.enemy.tick(t, false);
    assertEquals(beforePulse - 2, f.player().hp(), 1e-12);
    assertNull(f.enemy.fire(f.player().id));
    assertTrue(initial < 20);
    assertEquals(2, f.knockbacks);
    assertEquals(
        2,
        f.enemy.drainEvents().stream().filter(x -> x.kind == EnemyCombatService.Kind.FIRE).count());
  }

  @Test
  public void fireTailOccursAndRevivalCannotCarryOldFireIntoAliveGeneration() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Fire Zombie");
    MobLifecycleService.Entry e = f.spawn("Fire Zombie");
    f.player().move(new Vec3(0, 64, .5));
    f.enemy.melee(e, f.player(), 60);
    double hp = f.player().hp();
    for (long t = 60; t <= 100; t++) f.enemy.tick(t, true);
    assertEquals(hp - 2, f.player().hp(), 1e-12);
    assertNull(f.enemy.fire(f.player().id));
    f.enemy.melee(e, f.player(), 110);
    assertNotNull(f.enemy.fire(f.player().id));
    f.life.damage(f.player().id, 1000, 0, 120);
    f.life.machineRevive(Collections.singletonMap(f.player().id, new Vec3(0, 64, 1)), 120);
    f.enemy.tick(120, true);
    assertNull(f.enemy.fire(f.player().id));
    assertEquals(20, f.player().hp(), 0);
  }

  @Test
  public void rejectedFirePulseIsConsumedAndTerminalCannotLeakDamageOrFire() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Fire Zombie");
    MobLifecycleService.Entry e = f.spawn("Fire Zombie");
    f.player().move(new Vec3(0, 64, .5));
    f.enemy.melee(e, f.player(), 60);
    f.life.damage(f.player().id, 1, 0, 79);
    double hp = f.player().hp();
    for (long t = 79; t <= 90; t++) f.enemy.tick(t, true);
    assertEquals(hp, f.player().hp(), 0);
    assertEquals(100, f.enemy.fire(f.player().id).nextPulse);
    f.enemy.terminate();
    f.enemy.tick(100, true);
    assertNull(f.enemy.fire(f.player().id));
    assertEquals(hp, f.player().hp(), 0);
    assertFalse(f.enemy.launch(e, f.player(), 101));
    assertEquals(0, f.enemy.melee(e, f.player(), 101), 0);
  }
}

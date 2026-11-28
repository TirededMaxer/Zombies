package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

public class MobAiTest {
  @Test
  public void blazeStaysPinnedWithNoRouteOrStuckRecoveryWhileStillShooting() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    Vec3 original = e.hostile.feet();
    for (long t = 60; t <= 720; t++) f.ai.tick(t);
    assertEquals(0, f.navigations);
    assertEquals(0, f.recoveryCalls);
    assertEquals(0, f.movements.get(e.plan.id), 0);
    assertEquals(original, e.hostile.feet());
    assertEquals(661, f.pins);
    assertTrue(f.enemy.damagingProjectiles() > 0);
  }

  @Test
  public void exactSkillWindupsBurstsAndCooldownsUseActualFrozenDefinitions() throws Exception {
    for (String family : Arrays.asList("Blaze", "Inferno", "Skelefish")) {
      EnemyAiFixture f = new EnemyAiFixture(family);
      MobLifecycleService.Entry e = f.spawn(family);
      long start = 61, first = start + e.plan.definition.skill.windupTicks;
      long last =
          first + (e.plan.definition.skill.count - 1) * e.plan.definition.skill.intervalTicks;
      for (long t = 60; t <= last; t++) {
        f.ai.tick(t);
        if (t == 60) assertEquals(MobAiService.SkillPhase.READY, f.ai.view(e.plan.id).skill);
        if (t == 61) assertEquals(MobAiService.SkillPhase.WINDUP, f.ai.view(e.plan.id).skill);
        int emitted =
            t < first
                ? 0
                : Math.min(
                    e.plan.definition.skill.count,
                    1 + (int) (t - first) / Math.max(1, e.plan.definition.skill.intervalTicks));
        assertEquals(emitted, f.enemy.damagingProjectiles());
      }
      MobAiService.View view = f.ai.view(e.plan.id);
      assertEquals(MobAiService.SkillPhase.COOLDOWN, view.skill);
      assertEquals(last + e.plan.definition.skill.cooldownTicks, view.skillReady);
      for (long t = last + 1; t < view.skillReady; t++) f.ai.tick(t);
      assertEquals(MobAiService.SkillPhase.COOLDOWN, f.ai.view(e.plan.id).skill);
      f.ai.tick(view.skillReady);
      assertEquals(MobAiService.SkillPhase.WINDUP, f.ai.view(e.plan.id).skill);
      assertEquals(e.plan.definition.skill.count, f.enemy.damagingProjectiles());
      assertEquals(2L * e.plan.definition.skill.count, f.spread.drawCount());
    }
  }

  @Test
  public void meleeStartsAtBornPlusTenAndReachFailuresDoNotConsumeCooldown() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie");
    for (long t = 60; t <= 70; t++) f.ai.tick(t);
    assertEquals(20, f.player().hp(), 0);
    assertEquals(70, f.ai.view(e.plan.id).meleeReady);
    f.player().move(new Vec3(0, 64, .5));
    f.ai.tick(71);
    assertEquals(80 + 1, f.ai.view(e.plan.id).meleeReady);
    assertTrue(f.player().hp() < 20);
    double hp = f.player().hp();
    for (long t = 72; t < 81; t++) f.ai.tick(t);
    assertEquals(hp, f.player().hp(), 0);
    f.ai.tick(81);
    assertTrue(f.player().hp() < hp);
    EnemyAiFixture g = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry close = g.spawn("Zombie");
    g.player().move(new Vec3(0, 64, .5));
    for (long t = 60; t <= 69; t++) g.ai.tick(t);
    assertEquals(20, g.player().hp(), 0);
    g.ai.tick(70);
    assertTrue(g.player().hp() < 20);
    java.lang.reflect.Field immunity = PlayerSession.class.getDeclaredField("invulnerableUntil");
    immunity.setAccessible(true);
    immunity.setLong(g.player(), Long.MAX_VALUE);
    double immuneHp = g.player().hp();
    for (long t = 71; t <= 2700; t++) g.ai.tick(t);
    assertEquals(immuneHp, g.player().hp(), 0);
    assertEquals(0, g.ai.view(close.plan.id).recoveries);
    assertEquals(0, g.recoveryCalls);
  }

  @Test
  public void invalidLockedTargetCancelsUnlaunchedBurstWithoutTransferringCast() throws Exception {
    PlayerSession first = DomainFixtures.player(1, new Vec3(0, 64, 5));
    PlayerSession other = DomainFixtures.player(2, new Vec3(0, 64, 6));
    EnemyAiFixture f = new EnemyAiFixture("Blaze", "normal", first, other);
    MobLifecycleService.Entry e = f.spawn("Blaze");
    for (long t = 60; t <= 81; t++) f.ai.tick(t);
    assertEquals(1, f.enemy.damagingProjectiles());
    assertEquals(first.id, f.ai.view(e.plan.id).skillTarget);
    f.life.disconnect(first.id, false);
    f.ai.tick(82);
    MobAiService.View state = f.ai.view(e.plan.id);
    assertEquals(other.id, state.target);
    assertNull(state.skillTarget);
    assertEquals(MobAiService.SkillPhase.COOLDOWN, state.skill);
    assertEquals(162, state.skillReady);
    for (long t = 83; t <= 93; t++) f.ai.tick(t);
    assertEquals(
        1, f.enemy.damagingProjectiles()); // already launched stays, remaining two cancelled
  }

  @Test
  public void losChangeCancelsWindupAndTargetSelectionStillIncludesBehindWall() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    f.ai.tick(60);
    f.ai.tick(61);
    f.world.shape(new BlockPos(0, 64, 2), new Bounds(new Vec3(-1, 63, 2), new Vec3(1, 67, 3)));
    f.ai.tick(62);
    assertEquals(MobAiService.SkillPhase.COOLDOWN, f.ai.view(e.plan.id).skill);
    assertEquals(f.player().id, f.ai.view(e.plan.id).target);
    assertEquals(0, f.enemy.damagingProjectiles());
    assertEquals(142, f.ai.view(e.plan.id).skillReady);
    assertEquals(0, f.spread.drawCount());
  }

  @Test
  public void retargetingUsesRosterTieAndTwentyTicksOrImmediateInvalidation() throws Exception {
    PlayerSession laterUuid = DomainFixtures.player(9, new Vec3(0, 64, 10));
    PlayerSession earlierUuid = DomainFixtures.player(1, new Vec3(0, 64, -10));
    EnemyAiFixture f = new EnemyAiFixture("Zombie", "normal", laterUuid, earlierUuid);
    MobLifecycleService.Entry e = f.spawn("Zombie");
    f.ai.tick(60);
    assertEquals(laterUuid.id, f.ai.view(e.plan.id).target);
    earlierUuid.move(new Vec3(0, 64, 3));
    for (long t = 61; t < 80; t++) f.ai.tick(t);
    assertEquals(laterUuid.id, f.ai.view(e.plan.id).target);
    f.ai.tick(80);
    assertEquals(earlierUuid.id, f.ai.view(e.plan.id).target);
    f.invalidTargets.add(earlierUuid.id);
    f.ai.tick(81);
    assertEquals(laterUuid.id, f.ai.view(e.plan.id).target);
  }

  @Test
  public void movementIsAbsoluteStrongestSlowAndTopologyRevisionRepathsImmediately()
      throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie");
    f.ai.tick(60);
    double base = e.plan.attributes.movement;
    f.statuses.apply(e.hostile, StatusService.Kind.FROZEN, f.player().id, 60, 10, 0, 0, .65);
    f.statuses.apply(e.hostile, StatusService.Kind.DART_SLOW, f.player().id, 60, 20, 0, 0, .8);
    f.frame(61);
    assertEquals(base * .65, f.movements.get(e.plan.id), 1e-12);
    int before = f.navigations;
    f.revision++;
    f.frame(62);
    assertEquals(before + 1, f.navigations);
    f.frame(70);
    assertEquals(base * .8, f.movements.get(e.plan.id), 1e-12);
    f.frame(80);
    assertEquals(base, f.movements.get(e.plan.id), 1e-12);
  }

  @Test
  public void adultsClearFourBoardsAndWalkAcrossBeforeStartingPlayerNavigation() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie", f.window.approach, 60, false);
    for (long t = 60; t <= 139; t++) f.ai.tick(t);
    assertEquals(4, f.windows.missing(f.window.id));
    Vec3 before = f.geometry(e).feet;
    f.ai.tick(140);
    assertEquals(MobAiService.Phase.VAULT, f.ai.view(e.plan.id).phase);
    assertEquals(before, f.geometry(e).feet);
    assertEquals(f.window.landing, f.destinations.get(e.plan.id));
    assertEquals(0, f.navigations);
    assertFalse(e.exitedWindow());
    f.moveNative(e, f.window.landing);
    f.ai.tick(141);
    assertTrue(e.exitedWindow());
    assertEquals(MobAiService.Phase.INSIDE, f.ai.view(e.plan.id).phase);
    assertEquals(f.player().feet(), f.destinations.get(e.plan.id));
    assertEquals(1, f.navigations);
    assertEquals(0, f.landingCalls);
  }

  @Test
  public void openWindowStillRoutesDeepTunnelMobsToTheirOwnOutsideMouth() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry opener = f.spawn("Zombie", f.window.approach, 60, false);
    for (long t = 60; t <= 140; t++) f.ai.tick(t);
    assertTrue(f.windows.openingReady(f.window.id, .6, 1.8));
    f.moveNative(opener, f.window.landing);
    MobLifecycleService.Entry follower = f.spawn("Zombie", f.window.spawn, 141, false);
    f.ai.tick(141);
    assertEquals(MobAiService.Phase.APPROACH, f.ai.view(follower.plan.id).phase);
    assertEquals(f.window.approach, f.destinations.get(follower.plan.id));
    assertFalse(follower.exitedWindow());

    // Native grid navigation can finish0.85 blocks from a fractional mouth coordinate.
    f.moveNative(follower, f.window.approach.add(new Vec3(.85, 0, 0)));
    f.ai.tick(142);
    assertEquals(MobAiService.Phase.VAULT, f.ai.view(follower.plan.id).phase);
    assertEquals(f.window.landing, f.destinations.get(follower.plan.id));
    f.moveNative(follower, f.window.landing);
    f.ai.tick(143);
    assertTrue(follower.exitedWindow());
    assertEquals(MobAiService.Phase.INSIDE, f.ai.view(follower.plan.id).phase);
    assertEquals(f.player().feet(), f.destinations.get(follower.plan.id));
    assertEquals(0, f.recoveryCalls);
  }

  @Test
  public void crowdedWindowKeepsBreakingRemainingUpperBoardsUntilBodiesCanExit() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry first = f.spawn("Zombie", f.window.approach, 60, false);
    MobLifecycleService.Entry second = f.spawn("Zombie", f.window.approach, 60, false);
    for (long t = 60; t <= 140; t++) f.ai.tick(t);
    assertEquals(4, f.windows.missing(f.window.id));
    assertFalse(first.exitedWindow());
    assertFalse(second.exitedWindow());
    int approachRoutes = f.navigations;
    for (long t = 141; t <= 230; t++) f.ai.tick(t);
    assertEquals(f.window.boards.size(), f.windows.missing(f.window.id));
    assertEquals(approachRoutes, f.navigations);
    assertEquals(0, f.recoveryCalls);
    assertEquals(f.window.approach, f.geometry(first).feet);
    assertEquals(f.window.approach, f.geometry(second).feet);
    f.moveNative(first, f.window.landing);
    f.moveNative(second, f.window.landing.add(new Vec3(.3, 0, 0)));
    f.ai.tick(231);
    assertTrue(first.exitedWindow());
    assertTrue(second.exitedWindow());
    assertTrue(f.navigations > approachRoutes);
  }

  @Test
  public void stunPinsTheBodyDuringNativeWindowTraversal() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie", f.window.approach, 60, false);
    for (long t = 60; t <= 140; t++) f.ai.tick(t);
    f.statuses.apply(e.hostile, StatusService.Kind.STUN, f.player().id, 140, 5, 0, 0, 1);
    Vec3 before = f.geometry(e).feet;
    int pins = f.pins;
    f.frame(141);
    assertTrue(f.pins > pins);
    assertEquals(before, f.geometry(e).feet);
    assertFalse(e.exitedWindow());
    f.frame(145);
    f.moveNative(e, f.window.landing);
    f.frame(146);
    assertTrue(e.exitedWindow());
  }

  @Test
  public void stunnedBreakerReleasesOwnerAndDoesNotFinishPartialBoard() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie", f.window.approach, 60, false);
    for (long t = 60; t < 79; t++) f.ai.tick(t);
    assertEquals(Long.valueOf(e.plan.id), f.windows.breakOwner(f.window.id));
    f.statuses.apply(e.hostile, StatusService.Kind.STUN, f.player().id, 79, 3, 0, 0, 1);
    f.frame(79);
    assertNull(f.windows.breakOwner(f.window.id));
    assertEquals(0, f.windows.missing(f.window.id));
    f.frame(80);
    f.frame(81);
    for (long t = 82; t <= 100; t++) f.frame(t);
    assertEquals(0, f.windows.missing(f.window.id));
    f.frame(101);
    assertEquals(1, f.windows.missing(f.window.id));
  }

  @Test
  public void stuckRecoveryRepathsForTwentyThenKeepsIdentityHpAndLifetimeAttempts()
      throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie");
    for (long t = 60; t < 660; t++) {
      // The native rooftop wolf oscillates within one block while repeatedly jumping.
      f.moveNative(e, new Vec3((t % 2) * .95, 64 + (t % 12) * .13, 0));
      f.ai.tick(t);
    }
    f.moveNative(e, new Vec3(0, 64, 0));
    assertEquals(0, f.ai.view(e.plan.id).recoveries);
    f.ai.tick(660);
    assertEquals(1, f.ai.view(e.plan.id).recoveries);
    assertEquals(0, f.recoveryCalls);
    for (long t = 661; t < 680; t++) f.ai.tick(t);
    assertEquals(0, f.recoveryCalls);
    f.ai.tick(680);
    assertEquals(1, f.recoveryCalls);
    assertSame(e, f.mobs.entry(e.plan.id));
    assertEquals(e.plan.attributes.health, e.hostile.hp(), 0);
    for (long t = 681; t <= 1920; t++) f.ai.tick(t);
    assertEquals(3, f.ai.view(e.plan.id).recoveries);
    assertEquals(3, f.recoveryCalls);
    for (long t = 1921; t <= 2540; t++) f.ai.tick(t);
    assertEquals(4, f.ai.view(e.plan.id).recoveries);
    assertEquals(4, f.recoveryCalls);
    assertSame(e, f.mobs.entry(e.plan.id));
    assertEquals(e.plan.attributes.health, e.hostile.hp(), 0);
    assertEquals(1, f.mobs.primaryAlive());
    assertEquals(0, f.mobs.kills(f.player().id));
  }

  @Test
  public void progressCancelsRecoveryGraceWithoutResettingLifetimeBudget() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie");
    for (long t = 60; t <= 660; t++) f.ai.tick(t);
    f.moveNative(e, new Vec3(1.25, 64, 0));
    f.ai.tick(661);
    assertEquals(661, f.ai.view(e.plan.id).stuckSince);
    assertEquals(1, f.ai.view(e.plan.id).recoveries);
    for (long t = 662; t <= 1261; t++) f.ai.tick(t);
    assertEquals(2, f.ai.view(e.plan.id).recoveries);
    f.mobs.progress(e.plan.id, 1262);
    f.ai.tick(1262);
    assertEquals(1262, f.ai.view(e.plan.id).stuckSince);
    for (long t = 1263; t <= 1282; t++) f.ai.tick(t);
    assertEquals(0, f.recoveryCalls);
    assertEquals(2, f.ai.view(e.plan.id).recoveries);
  }

  @Test
  public void impossibleSafeRecoveryAndMissingNativeHandleFailRatherThanDeleteHostile()
      throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Zombie");
    MobLifecycleService.Entry e = f.spawn("Zombie");
    f.blockRecovery = true;
    try {
      for (long t = 60; t <= 680; t++) f.ai.tick(t);
      fail();
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("safe"));
    }
    assertNotNull(f.mobs.entry(e.plan.id));
    assertEquals(1, f.mobs.primaryAlive());
    f.nativeGeometry.remove(e.plan.id);
    try {
      f.ai.tick(681);
      fail();
    } catch (NullPointerException expected) {
      assertTrue(expected.getMessage().contains("handle"));
    }
  }

  @Test
  public void suspendPinsAllNativeBodiesWithoutAdvancingSkillTimers() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    f.ai.tick(60);
    f.ai.tick(61);
    MobAiService.View before = f.ai.view(e.plan.id);
    int beforePins = f.pins;
    for (int i = 0; i < 100; i++) f.ai.suspend();
    assertEquals(beforePins + 100, f.pins);
    assertEquals(before.skillDue, f.ai.view(e.plan.id).skillDue);
    f.ai.tick(62);
    assertEquals(MobAiService.SkillPhase.WINDUP, f.ai.view(e.plan.id).skill);
    assertEquals(0, f.enemy.damagingProjectiles());
    f.enemy.terminate();
    f.ai.terminate();
    f.mobs.terminate(62);
    assertTrue(f.nativeGeometry.isEmpty());
    assertNull(f.ai.view(e.plan.id));
  }
}

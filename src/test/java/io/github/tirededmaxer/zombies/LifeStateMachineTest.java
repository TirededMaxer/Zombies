package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import org.junit.Test;

public class LifeStateMachineTest {
  @Test
  public void sphericalBoundaryIncludesVerticalAndNeedsNoLineOfSight() {
    PlayerSession a = player(1, new Vec3(0, 2, 0)), b = player(2, new Vec3(0, 0, 0));
    LifeStateMachine l = life(a, b);
    l.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    assertEquals(ReasonCode.OK, l.attemptRescue(a.id, 60));
    l.tick(60);
    assertEquals(500, b.bleedRemaining());
    assertEquals(1, b.rescueProgress());
    a.move(new Vec3(0, 2.000001, 0));
    l.tick(61);
    assertNull(b.rescueOwner());
    assertEquals(0, b.rescueProgress());
    assertEquals(499, b.bleedRemaining());
  }

  @Test
  public void normalRescueCompletesOnThirtiethValidatedTickWithFullHealthAndThreeSecondImmunity() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    b.loadout.setPerk(0, "extra_health");
    LifeStateMachine l = life(a, b);
    l.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    l.attemptRescue(a.id, 60);
    for (int t = 60; t < 89; t++) l.tick(t);
    assertEquals(DOWNED, b.life());
    l.tick(89);
    assertEquals(ALIVE, b.life());
    assertEquals(30, b.hp(), 0);
    assertEquals(149, b.invulnerableUntil());
    assertEquals(1, a.revives());
    assertEquals(0, l.damage(b.id, 2, 0, 148), 0);
    assertEquals(2, l.damage(b.id, 2, 0, 149), 0);
  }

  @Test
  public void fastReviveAlwaysCompletesInSixTicks() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    a.loadout.setPerk(0, "fast_revive");
    LifeStateMachine l = life(a, b);
    l.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    l.attemptRescue(a.id, 60);
    for (int t = 60; t <= 65; t++) l.tick(t);
    assertEquals(ALIVE, b.life());
    l.damage(b.id, 100, 0, 125);
    l.attemptRescue(a.id, 125);
    for (int t = 125; t <= 130; t++) l.tick(t);
    assertEquals(ALIVE, b.life());
    assertEquals(2, a.revives());
  }

  @Test
  public void firstOwnerOnlyAndWaitingRescuerNeverAutomaticallyTakesOver() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)),
        b = player(2, new Vec3(1, 0, 0)),
        c = player(3, new Vec3(0, 0, 1));
    LifeStateMachine l = life(a, b, c);
    l.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    c.setSneaking(true);
    assertEquals(ReasonCode.OK, l.attemptRescue(a.id, 60));
    assertEquals(ReasonCode.OCCUPIED, l.attemptRescue(c.id, 60));
    l.tick(60);
    a.setSneaking(false);
    l.tick(61);
    l.tick(62);
    assertNull(b.rescueOwner());
    assertNull(c.rescueTarget());
    assertEquals(498, b.bleedRemaining());
    assertEquals(ReasonCode.OK, l.attemptRescue(c.id, 63));
    l.tick(63);
    assertEquals(1, b.rescueProgress());
  }

  @Test
  public void positiveDamageCancelsProgressAndDisallowsSameTickNewAttempt() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    LifeStateMachine l = life(a, b);
    l.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    l.attemptRescue(a.id, 60);
    for (int t = 60; t < 89; t++) l.tick(t);
    assertEquals(1, l.damage(a.id, 1, 0, 89), 0);
    assertEquals(ReasonCode.WRONG_STATE, l.attemptRescue(a.id, 89));
    l.tick(89);
    assertEquals(DOWNED, b.life());
    assertEquals(499, b.bleedRemaining());
    assertEquals(0, b.rescueProgress());
  }

  @Test
  public void immuneDamageDoesNotCancelAndOrdinaryCooldownRejectsEvenLargerDamage() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    LifeStateMachine l = life(a, b);
    l.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    l.attemptRescue(a.id, 60);
    assertEquals(0, l.damage(a.id, 0, 0, 60), 0);
    assertNotNull(b.rescueOwner());
    l.damage(a.id, 1, 0, 61);
    assertEquals(0, l.damage(a.id, 999, 0, 62), 0);
    assertEquals(ALIVE, a.life());
  }

  @Test
  public void bleedoutHasNoCreationTickDecrementAndDeathCountsOnce() {
    PlayerSession p = player(1, new Vec3(0, 0, 0));
    LifeStateMachine l = life(p);
    l.damage(p.id, 100, 0, 60);
    l.tick(60);
    assertEquals(500, p.bleedRemaining());
    for (int t = 61; t < 560; t++) l.tick(t);
    assertEquals(DOWNED, p.life());
    assertEquals(1, p.bleedRemaining());
    l.tick(560);
    assertEquals(DEAD, p.life());
    assertEquals(1, p.deaths());
    l.disconnect(p.id, false);
    assertEquals(1, p.deaths());
    assertEquals(ReasonCode.OK, l.reconnect(p.id));
    assertEquals(DEAD, p.life());
  }

  @Test
  public void machineRevivalRetainsPerksUntilRoundBoundaryWhileReconnectionAlwaysClears() {
    PlayerSession p = player(1, new Vec3(0, 0, 0));
    p.loadout.setPerk(0, "extra_health");
    LifeStateMachine l = life(p);
    l.damage(p.id, 100, 0, 60);
    for (int t = 60; t <= 560; t++) l.tick(t);
    assertTrue(p.loadout.hasPerk("extra_health"));
    assertEquals(20, p.maxHealth(), 0);
    assertEquals(
        ReasonCode.OK, l.machineRevive(Collections.singletonMap(p.id, new Vec3(2, 0, 0)), 561));
    assertEquals(30, p.hp(), 0);
    l.disconnect(p.id, false);
    assertEquals(ReasonCode.OK, l.reconnect(p.id));
    assertFalse(p.loadout.hasPerk("extra_health"));
    assertEquals(DEAD, p.life());
    l.roundBoundary(Collections.singletonMap(p.id, new Vec3(0, 0, 0)), 562);
    assertEquals(ALIVE, p.life());
    assertEquals(20, p.hp(), 0);
  }

  @Test
  public void downedRoundRespawnPreservesPerksButDeadRespawnDeletesExtraWeaponOnly() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    for (PlayerSession p : new PlayerSession[] {a, b}) p.loadout.setPerk(0, "extra_weapon");
    a.loadout.replaceWeapon(
        3,
        new io.github.tirededmaxer.zombies.weapon.WeaponInstance(
            UUID.randomUUID(), PROFILE.weapon("rifle"), 1));
    LifeStateMachine l = life(a, b);
    l.disconnect(a.id, false);
    l.reconnect(a.id);
    l.damage(b.id, 100, 0, 60);
    Map<UUID, Vec3> sp = new HashMap<>();
    sp.put(a.id, new Vec3(0, 0, 0));
    sp.put(b.id, new Vec3(1, 0, 0));
    l.roundBoundary(sp, 61);
    assertNull(a.loadout.weapon(3));
    assertNotNull(a.loadout.weapon(1));
    assertTrue(b.loadout.hasPerk("extra_weapon"));
  }

  @Test
  public void ammoRefillDuringDownIsNotOverwrittenByAnOldSnapshot() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    b.loadout.weapon(1).fire(60, false);
    LifeStateMachine l = life(a, b);
    l.damage(b.id, 100, 0, 60);
    b.loadout.refill();
    a.setSneaking(true);
    l.attemptRescue(a.id, 60);
    for (int t = 60; t <= 89; t++) l.tick(t);
    assertEquals(10, b.loadout.weapon(1).clip());
    assertEquals(b.loadout.weapon(1).stats().reserveCapacity, b.loadout.weapon(1).reserve());
  }

  @Test
  public void regenerationContinuesEveryTwelveTicksEvenUnderRepeatedDamage() {
    PlayerSession p = player(1, new Vec3(0, 0, 0));
    LifeStateMachine l = life(p);
    for (int tick = 0; tick <= 60; tick++) l.regenerate(tick);
    l.damage(p.id, 5, 0, 60);
    for (int tick = 61; tick <= 71; tick++) {
      l.regenerate(tick);
      if (tick == 70) l.damage(p.id, 2, 0, tick);
    }
    assertEquals(13, p.hp(), 0);
    l.regenerate(72);
    assertEquals(14, p.hp(), 0);
    for (int tick = 73; tick <= 83; tick++) {
      l.regenerate(tick);
      if (tick == 80) l.damage(p.id, 2, 0, tick);
    }
    assertEquals(12, p.hp(), 0);
    l.regenerate(84);
    assertEquals(13, p.hp(), 0);
    assertEquals(4, p.rules.miningFatigueAmplifier);
    assertEquals(2, p.rules.regenerationAmplifier);
    assertEquals(0, p.rules.regenDelayTicks);
  }

  @Test
  public void regenerationCapsAtMaxHealthAndNeverHealsDownedPlayers() {
    PlayerSession p = player(1, new Vec3(0, 0, 0));
    LifeStateMachine l = life(p);
    for (int tick = 0; tick <= 60; tick++) l.regenerate(tick);
    l.damage(p.id, .5, 0, 60);
    l.regenerate(72);
    assertEquals(p.maxHealth(), p.hp(), 0);
    l.damage(p.id, 100, 0, 80);
    for (int tick = 81; tick <= 200; tick++) l.regenerate(tick);
    assertEquals(DOWNED, p.life());
    assertEquals(1, p.hp(), 0);
  }

  @Test
  public void adminRegenerationHealsEveryTickAndToggleRestoresNormalCadence() {
    PlayerSession p = player(1, new Vec3(0,0,0));
    LifeStateMachine l = life(p);
    l.regenerate(60);
    l.damage(p.id, 6, 0, 60);
    assertTrue(l.toggleAdminRegeneration(p.id,60));
    assertEquals(254,p.regenerationAmplifier());
    for(int tick=61;tick<=66;tick++) l.regenerate(tick);
    assertEquals(p.maxHealth(),p.hp(),0);
    assertFalse(l.toggleAdminRegeneration(p.id,66));
    assertEquals(2,p.regenerationAmplifier());
    l.damage(p.id,3,0,70);
    l.regenerate(77);
    assertEquals(17,p.hp(),0);
    l.regenerate(78);
    assertEquals(18,p.hp(),0);
    assertTrue(l.toggleAdminRegeneration(p.id,78));
    l.damage(p.id,100,0,80);
    l.regenerate(81);
    assertEquals(DOWNED,p.life());
    assertEquals(1,p.hp(),0);
  }

  @Test
  public void permanentLeaveCannotRebindAndMachinePrevalidationIsAllOrNothing() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    LifeStateMachine l = life(a, b);
    l.damage(a.id, 100, 0, 60);
    Map<UUID, Vec3> targets = new HashMap<>();
    targets.put(a.id, new Vec3(1, 0, 0));
    targets.put(b.id, new Vec3(1, 0, 0));
    assertEquals(ReasonCode.INVALID_TARGET, l.machineRevive(targets, 61));
    assertEquals(DOWNED, a.life());
    l.disconnect(a.id, true);
    assertEquals(ReasonCode.STALE_SESSION, l.reconnect(a.id));
  }
}

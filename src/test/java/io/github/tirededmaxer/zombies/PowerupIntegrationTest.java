package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PowerupContent.Kind;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.lang.reflect.Field;
import java.util.*;
import org.junit.Test;

/**
 * Frozen round plans and actual lifecycle/economy/combat loop; native/placement ports are explicit.
 */
public class PowerupIntegrationTest {
  private static final Set<MatchStateMachine.State> ACTIVE =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE);

  private static long seed(Kind kind, int round) {
    for (long s = 0; s < 500; s++)
      if ((DeterministicRandom.stream(s, "powerup").nextInt(3) + round / 3 - 1) % 3
          == kind.ordinal()) return s;
    throw new AssertionError();
  }

  private final class Fixture {
    final TeamMachineIntegrationTest.Fixture f;
    final PowerupController powerups;

    Fixture(Kind kind) {
      this(kind, 3, 2);
    }

    Fixture(Kind kind, int round, int players) {
      f = new TeamMachineIntegrationTest().new Fixture(players, seed(kind, round));
      powerups = f.economy.powerups();
      f.reachRound(round, round == 3 ? 230 : 205);
    }

    long primary() {
      return f.combat.mobs().entries().stream()
          .filter(e -> e.plan.origin == MobLifecycleService.Origin.PRIMARY)
          .findFirst()
          .get()
          .plan
          .id;
    }

    void kill(long id) {
      f.combatAction =
          () -> {
            f.combatAction = null;
            assertTrue(f.combat.spell(f.buyer().id, id));
          };
      f.loop.tick();
      assertTrue(f.faults.toString(), f.faults.isEmpty());
    }

    PowerupController.Drop drop() {
      if (f.loop.flow().round() == 3) {
        assertEquals(5, powerups.spawnedPrimaries());
        f.to(f.loop.clock().simulationTick() + (430 - f.loop.clock().roundTick()));
      }
      kill(primary());
      return powerups.drops().stream()
          .filter(d -> d.state == PowerupController.State.AVAILABLE)
          .findFirst()
          .get();
    }

    void pickup(PowerupController.Drop drop) {
      f.buyer().move(drop.position);
      f.loop.tick();
      assertEquals(PowerupController.State.CLAIMED, current(drop.id).state);
    }

    PowerupController.Drop current(long id) {
      return powerups.drops().stream().filter(d -> d.id == id).findFirst().get();
    }

    long count(String name) {
      return f.powerupEvents.values().stream().filter(e -> e.name.equals(name)).count();
    }

    Hostile aimAtNonboss() {
      Hostile target =
          f.combat.mobs().hostiles().values().stream()
              .filter(h -> !h.definition.boss() && !h.child)
              .findFirst()
              .get();
      for (Hostile h : new ArrayList<>(f.combat.mobs().hostiles().values())) {
        Vec3 pos = f.stand.add(new Vec3(h.id == target.id ? 0 : 10, 0, 2));
        f.combat
            .mobs()
            .move(
                h.id, new MobLifecycleService.Geometry(pos, SafePositionQuery.body(pos, .6, 1.8)));
      }
      f.buyer().move(f.stand);
      f.buyer().loadout.select(1);
      return target;
    }

    void shoot() {
      PlayerSession p = f.buyer();
      WeaponInstance gun = p.loadout.weapon(1);
      assertTrue(
          f.loop.submit(
              p.id,
              ++f.input,
              1,
              "powerup-shot-" + f.input,
              ACTIVE,
              false,
              () ->
                  assertEquals(
                      ReasonCode.OK, f.combat.fire(UUID.randomUUID(), p.id, 1, gun.id).reason)));
      f.loop.tick();
      assertTrue(f.faults.toString(), f.faults.isEmpty());
    }
  }

  @Test
  public void actualSpawnThresholdIgnoresEarlyKillsAndOnlyFirstLaterPrimaryDrops() {
    Fixture t = new Fixture(Kind.MAX_AMMO);
    assertEquals(6, t.powerups.threshold());
    assertEquals(5, t.powerups.spawnedPrimaries());
    t.kill(t.primary());
    assertTrue(t.powerups.drops().isEmpty());
    assertFalse(t.powerups.dropIssued());
    t.f.to(t.f.loop.clock().simulationTick() + (430 - t.f.loop.clock().roundTick()));
    assertEquals(9, t.powerups.spawnedPrimaries());
    long id = t.primary();
    Vec3 feet = t.f.combat.mobs().hostiles().get(id).feet();
    t.kill(id);
    PowerupController.Drop d = t.powerups.drops().get(0);
    assertEquals(feet.add(new Vec3(0, .7, 0)), d.position);
    assertEquals(Kind.MAX_AMMO, d.kind);
    assertEquals(1200, d.expiry - d.created);
    t.kill(t.primary());
    assertEquals(1, t.count("PowerupDropped"));
    assertEquals(1, t.powerups.drops().size());
  }

  @Test
  public void seededKindsFollowRoundScheduleAndBossRoundsNeverQualify() {
    for (String difficulty : Arrays.asList("normal", "hard", "rip"))
      for (int r = 1; r <= 30; r++) {
        boolean boss =
            PROFILE.round(difficulty, r).waves.stream().anyMatch(w -> w.prefixes.contains("BOSS"));
        assertEquals(
            r >= 3 && r % 3 == 0 && !boss, PROFILE.powerups.scheduled(PROFILE, difficulty, r));
      }
    for (Kind kind : Kind.values()) {
      Fixture t = new Fixture(kind, 6, 2);
      t.f.to(t.f.loop.clock().simulationTick() + (500 - t.f.loop.clock().roundTick()));
      t.kill(t.primary());
      PowerupController.Drop d =
          t.powerups.drops().stream().filter(x -> x.round == 6).findFirst().get();
      assertEquals(kind, d.kind);
    }
  }

  @Test
  public void p5KillCannotBorrowLaterP6SpawnsToMeetDropThreshold() {
    Fixture t = new Fixture(Kind.MAX_AMMO);
    t.f.to(t.f.loop.clock().simulationTick() + (400 - t.f.loop.clock().roundTick()));
    assertEquals(5, t.powerups.spawnedPrimaries());
    Hostile target = t.aimAtNonboss();
    Vec3 close = t.f.stand.add(new Vec3(0, 0, .7));
    t.f
        .combat
        .mobs()
        .move(
            target.id,
            new MobLifecycleService.Geometry(close, SafePositionQuery.body(close, .6, 1.8)));
    t.f
        .buyer()
        .loadout
        .replaceWeapon(1, new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("shotgun"), 1));
    t.shoot();
    assertFalse(target.alive());
    assertEquals(6, t.powerups.spawnedPrimaries());
    assertTrue(t.powerups.drops().isEmpty());
    assertFalse(t.powerups.dropIssued());
    t.kill(t.primary());
    assertEquals(1, t.powerups.drops().size());
    assertTrue(t.powerups.dropIssued());
  }

  @Test
  public void maxAmmoIncludesOnlineDeadDownedAndPreservesPerksButExcludesOffline() {
    Fixture t = new Fixture(Kind.MAX_AMMO, 3, 4);
    PowerupController.Drop d = t.drop();
    PlayerSession dead = t.f.players.get(1), down = t.f.players.get(2), off = t.f.players.get(3);
    dead.loadout.setPerk(0, "extra_health");
    t.f.down(dead);
    t.f.to(t.f.loop.clock().simulationTick() + 501);
    assertEquals(PlayerSession.LifeState.DEAD, dead.life());
    t.f.down(down);
    t.f.loop.disconnect(off.id, false);
    for (PlayerSession p : t.f.players) p.loadout.weapon(1).restoreAmmo(1, 2);
    WeaponInstance gun = t.f.buyer().loadout.weapon(1);
    gun.beginReload(t.f.loop.clock().simulationTick());
    long wallet = t.f.buyer().wallet.balance();
    t.pickup(d);
    for (PlayerSession p : Arrays.asList(t.f.buyer(), dead, down))
      assertTrue(p.loadout.weapon(1).full());
    assertEquals(1, off.loadout.weapon(1).clip());
    assertEquals(2, off.loadout.weapon(1).reserve());
    assertEquals(-1, gun.reloadEndTick());
    assertEquals(wallet, t.f.buyer().wallet.balance());
    assertTrue(dead.loadout.hasPerk("extra_health"));
    assertEquals(PlayerSession.LifeState.DEAD, dead.life());
    assertEquals(PlayerSession.LifeState.DOWNED, down.life());
    assertEquals(1, t.count("PowerupPickedUp"));
  }

  @Test
  public void exactPickupSphereAndStableUuidOrderConsumeOnlyOnce() {
    Fixture t = new Fixture(Kind.DOUBLE_GOLD);
    PowerupController.Drop d = t.drop();
    PlayerSession first = t.f.buyer(), second = t.f.players.get(1);
    first.move(d.position.add(new Vec3(0, 1.5001, 0)));
    t.f.loop.tick();
    assertEquals(PowerupController.State.AVAILABLE, t.current(d.id).state);
    first.move(d.position.add(new Vec3(0, 1.5, 0)));
    second.move(d.position);
    long pickedAt = t.f.loop.clock().simulationTick();
    t.f.loop.tick();
    assertEquals(first.id, t.current(d.id).picker);
    assertEquals(pickedAt + 600, t.powerups.goldEnd());
    t.f.loop.tick();
    assertEquals(1, t.count("PowerupPickedUp"));
    assertEquals(pickedAt + 600, t.powerups.goldEnd());
  }

  @Test
  public void instaKillFlowsThroughActualWeaponAndExpiresBeforeDeadlineShot() {
    Fixture t = new Fixture(Kind.INSTA_KILL);
    PowerupController.Drop d = t.drop();
    t.pickup(d);
    long end = t.powerups.instaEnd();
    assertTrue(t.powerups.instaKill(end - 1));
    assertFalse(t.powerups.instaKill(end));
    Hostile target = t.aimAtNonboss();
    double health = target.hp();
    t.shoot();
    assertFalse(target.alive());
    assertEquals(MobLifecycleService.Removal.COMBAT, t.f.combat.mobs().removedReason(target.id));
    ArenaCombatServices.HitEvent hit =
        t.f.hitEvents.values().stream()
            .filter(h -> h.target == target.id && h.damageKind.equals("WEAPON"))
            .findFirst()
            .get();
    assertEquals(health, hit.appliedHp, 0);
    assertTrue(hit.gold > 0);
    t.f.to(end);
    Hostile afterExpiry = t.aimAtNonboss();
    t.shoot();
    assertTrue(afterExpiry.alive());
    assertEquals(0, t.powerups.instaEnd());
    assertEquals(1, t.count("BuffExpired"));
  }

  @Test
  public void doubleGoldUsesActualHitWalletAndExpiryDoesNotDoublePurchases() {
    Fixture t = new Fixture(Kind.DOUBLE_GOLD);
    PowerupController.Drop d = t.drop();
    t.pickup(d);
    long end = t.powerups.goldEnd();
    Hostile target = t.aimAtNonboss();
    long wallet = t.f.buyer().wallet.balance();
    t.shoot();
    ArenaCombatServices.HitEvent hit =
        t.f.hitEvents.values().stream()
            .filter(h -> h.target == target.id && h.damageKind.equals("WEAPON"))
            .findFirst()
            .get();
    assertEquals(30, hit.gold);
    assertEquals(wallet + 30, t.f.buyer().wallet.balance());
    long beforePurchase = t.f.buyer().wallet.balance();
    t.f.buyer().move(PROFILE.spatial.interactions.get("weapon_3").stand);
    t.f.submit(
        t.f.buyer(),
        () -> {
          TransactionService.Receipt receipt =
              t.f.economy.shop(
                  new ShopService.Request(
                      UUID.randomUUID(),
                      t.f.loop.matchId(),
                      t.f.buyer().id,
                      1,
                      ShopService.Action.BUY_WEAPON,
                      "weapon_3",
                      null));
          assertTrue(receipt.accepted());
          assertEquals(500, receipt.chargedGold);
        });
    t.f.loop.tick();
    assertEquals(beforePurchase - 500, t.f.buyer().wallet.balance());
    assertTrue(t.powerups.doubleGold(end - 1));
    assertFalse(t.powerups.doubleGold(end));
    t.f.to(end);
    t.f.loop.tick();
    assertEquals(0, t.powerups.goldEnd());
    assertEquals(1, t.count("BuffExpired"));
  }

  @Test
  public void instaKillDoesNotTurnPeriodicFireIntoLethalDamageOrHitGold() {
    Fixture t = new Fixture(Kind.INSTA_KILL);
    PowerupController.Drop d = t.drop();
    t.pickup(d);
    Hostile target = t.aimAtNonboss();
    double hp = target.hp();
    long wallet = t.f.buyer().wallet.balance(), start = t.f.loop.clock().simulationTick();
    t.f.combatAction =
        () -> {
          t.f.combatAction = null;
          assertTrue(
              t.f
                  .combat
                  .weapons()
                  .statuses()
                  .apply(target, StatusService.Kind.FIRE, t.f.buyer().id, start, 20, 20, 1, 1));
        };
    t.f.loop.tick();
    t.f.to(start + 20);
    t.f.loop.tick();
    assertTrue(t.powerups.instaKill(t.f.loop.clock().simulationTick()));
    assertTrue(target.alive());
    assertEquals(hp - 1, target.hp(), 0);
    assertEquals(wallet, t.f.buyer().wallet.balance());
    ArenaCombatServices.HitEvent hit =
        t.f.hitEvents.values().stream()
            .filter(h -> h.target == target.id && h.damageKind.equals("PERIODIC"))
            .findFirst()
            .get();
    assertEquals(1, hit.appliedHp, 0);
    assertEquals(0, hit.gold);
  }

  @Test
  public void unpickedItemBlinksOnFiveTickClockAndExpiresWithoutReward() {
    Fixture t = new Fixture(Kind.DOUBLE_GOLD);
    PowerupController.Drop d = t.drop();
    t.f.to(d.created + 1000);
    assertTrue(t.current(d.id).visible);
    t.f.loop.tick();
    assertFalse(t.current(d.id).visible);
    t.f.to(d.created + 1005);
    t.f.loop.tick();
    assertTrue(t.current(d.id).visible);
    t.f.to(d.expiry);
    t.f.loop.tick();
    assertEquals(PowerupController.State.EXPIRED, t.current(d.id).state);
    assertFalse(t.current(d.id).visible);
    assertEquals("LIFETIME", t.current(d.id).closeReason);
    assertEquals(1, t.count("DropExpired"));
    assertEquals(0, t.count("PowerupPickedUp"));
  }

  @Test
  public void doubleGoldFeedsActualBreakAndRepairPipelineWithBaseCapUnchanged() {
    Fixture t = new Fixture(Kind.DOUBLE_GOLD);
    PowerupController.Drop d = t.drop();
    t.pickup(d);
    io.github.tirededmaxer.zombies.definition.SpatialDefinition.Window window =
        PROFILE.spatial.windows.get("window_01");
    long id = t.primary();
    Vec3 feet = window.breakAnchor.add(new Vec3(0, -1.4, 0));
    t.f
        .combat
        .mobs()
        .move(id, new MobLifecycleService.Geometry(feet, SafePositionQuery.body(feet, .6, 1.8)));
    t.f.windowWalker = id;
    for (int step = 0; step < 120 && t.f.windows.missing(window.id) == 0; step++) t.f.loop.tick();
    assertEquals(1, t.f.windows.missing(window.id));
    t.kill(id);
    PlayerSession p = t.f.buyer();
    p.move(window.landing);
    p.setSneaking(true);
    long wallet = p.wallet.balance();
    t.f.submit(
        p,
        () ->
            assertEquals(
                ReasonCode.OK,
                t.f.windows.claimRepair(window.id, p, t.f.combat.mobs().hostiles().values())));
    t.f.loop.tick();
    t.f.ticks(29);
    assertEquals(0, t.f.windows.missing(window.id));
    assertEquals(wallet + 20, p.wallet.balance());
    assertEquals(10, t.f.windows.earnedBase(p.id));
  }

  @Test
  public void bossBoundaryClearsUnclaimedDropAndPauseFreezesLifetime() {
    Fixture t = new Fixture(Kind.INSTA_KILL, 9, 2);
    t.f.to(t.f.loop.clock().simulationTick() + (500 - t.f.loop.clock().roundTick()));
    t.kill(t.primary());
    PowerupController.Drop d =
        t.powerups.drops().stream().filter(x -> x.round == 9).findFirst().get();
    long before = t.f.loop.clock().simulationTick();
    t.f.ready = false;
    t.f.ticks(25);
    assertEquals(before, t.f.loop.clock().simulationTick());
    assertEquals(d.expiry, t.current(d.id).expiry);
    t.f.ready = true;
    t.f.ticks(25);
    t.f.reachRound(10, 5);
    assertEquals(PowerupController.State.EXPIRED, t.current(d.id).state);
    assertEquals("BOSS_BOUNDARY", t.current(d.id).closeReason);
  }

  @Test
  public void failedTeamAmmoRollsBackAllInstancesThenSameAvailableDropCanRetry() throws Exception {
    Fixture t = new Fixture(Kind.MAX_AMMO);
    PowerupController.Drop d = t.drop();
    WeaponInstance a = t.f.buyer().loadout.weapon(1), b = t.f.players.get(1).loadout.weapon(1);
    a.restoreAmmo(1, 2);
    b.restoreAmmo(2, 3);
    long aGeneration = a.generation(), bGeneration = b.generation();
    Field field = WeaponInstance.class.getDeclaredField("generation");
    field.setAccessible(true);
    field.setLong(b, Long.MAX_VALUE);
    t.f.pickupsAllowed = false;
    t.f.buyer().move(d.position);
    t.f.worldAction =
        () -> {
          t.f.worldAction = null;
          t.f.pickupsAllowed = true;
          assertThrows(
              ArithmeticException.class,
              () -> t.powerups.pickup(t.f.buyer().id, 1, d.id, t.f.loop.clock().simulationTick()));
          t.f.pickupsAllowed = false;
        };
    t.f.loop.tick();
    assertTrue(t.f.faults.isEmpty());
    assertEquals(1, a.clip());
    assertEquals(2, a.reserve());
    assertEquals(aGeneration, a.generation());
    assertEquals(2, b.clip());
    assertEquals(3, b.reserve());
    assertEquals(Long.MAX_VALUE, b.generation());
    assertEquals(PowerupController.State.AVAILABLE, t.current(d.id).state);
    assertEquals(0, t.count("PowerupPickedUp"));
    field.setLong(b, bGeneration);
    t.f.pickupsAllowed = true;
    t.f.loop.tick();
    assertTrue(a.full());
    assertTrue(b.full());
    assertEquals(1, t.count("PowerupPickedUp"));
  }

  @Test
  public void publicationFailureNeverRepeatsSpawnOrPickupAndTerminalClearsBuffs() {
    Fixture t = new Fixture(Kind.INSTA_KILL);
    PowerupController.Drop d = t.drop();
    t.f.failPublish = true;
    t.pickup(d);
    assertFalse(t.powerups.events().isEmpty());
    long end = t.powerups.instaEnd();
    assertEquals(1, t.count("PowerupPickedUp"));
    assertEquals(1, t.f.faults.size());
    t.f.faults.clear();
    t.f.loop.tick();
    assertTrue(t.powerups.events().isEmpty());
    assertEquals(end, t.powerups.instaEnd());
    assertEquals(1, t.count("PowerupPickedUp"));
    t.f.loop.abort();
    t.f.loop.tick();
    assertEquals(0, t.powerups.instaEnd());
    assertEquals(0, t.powerups.goldEnd());
  }
}

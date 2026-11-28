package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.lang.reflect.Field;
import java.util.*;
import org.junit.Test;

/** Actual combat/economy/loop graph with explicit test geometry/native ports; no MC process. */
public class ChestIntegrationTest {
  private static final Set<MatchStateMachine.State> ACTIVE =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION);

  private final class Fixture {
    final TeamMachineIntegrationTest.Fixture f;
    final ChestController chest;

    Fixture() {
      this(71);
    }

    Fixture(long seed) {
      f = new TeamMachineIntegrationTest().new Fixture(2, seed);
      chest = f.economy.chest();
      at(f.buyer());
    }

    void at(PlayerSession p) {
      p.move(chest.site().stand);
      assertEquals(chest.site().region, f.regions.regionAt(p.feet()));
    }

    ChestController.Request request(PlayerSession p, ChestController.Action action, UUID tx) {
      return new ChestController.Request(
          UUID.randomUUID(),
          f.loop.matchId(),
          p.id,
          f.loop.connectionGeneration(p.id),
          chest.site().id,
          chest.generation(),
          action,
          tx);
    }

    TransactionService.Receipt run(ChestController.Request r) {
      TransactionService.Receipt[] result = {null};
      assertTrue(
          f.loop.submit(
              r.actor,
              ++f.input,
              r.connection,
              "chest-input-" + f.input,
              ACTIVE,
              false,
              () -> result[0] = f.economy.chest(r)));
      f.loop.tick();
      assertNotNull(result[0]);
      return result[0];
    }

    ChestController.Transaction open() {
      assertTrue(run(request(f.buyer(), ChestController.Action.OPEN, null)).accepted());
      return Objects.requireNonNull(chest.transaction());
    }

    TransactionService.Receipt claim(ChestController.Transaction tx) {
      return run(request(f.buyer(), ChestController.Action.CLAIM, tx.receipt));
    }

    long count(String kind) {
      return f.chestEvents.values().stream().filter(e -> e.kind.equals(kind)).count();
    }
  }

  private static long seed(String prize) {
    for (long seed = 0; seed < 500; seed++)
      if (PROFILE
          .chest
          .pool
          .get(DeterministicRandom.stream(seed, "chestPrize").nextInt(PROFILE.chest.pool.size()))
          .equals(prize)) return seed;
    throw new AssertionError("No deterministic test seed");
  }

  @Test
  public void exactAwardTickWorksInP5AndRetryDoesNotChargeDrawOrPublishTwice() {
    Fixture t = new Fixture();
    ChestController.Request open = t.request(t.f.buyer(), ChestController.Action.OPEN, null);
    long balance = t.f.buyer().wallet.balance();
    TransactionService.Receipt receipt = t.run(open);
    ChestController.Transaction tx = t.chest.transaction();
    assertEquals(80, tx.award - tx.started);
    assertEquals(200, tx.deadline - tx.award);
    assertSame(receipt, t.run(open));
    assertEquals(1, t.chest.prizeDraws());
    assertEquals(balance - 1000, t.f.buyer().wallet.balance());
    assertEquals(1, t.count("ChestOpened"));
    for (ChestController.Event e : t.f.chestEvents.values())
      if (e.kind.equals("ChestOpened") || e.kind.equals("ChestRollFrame"))
        assertNull("Unawarded result must not enter the presentation stream", e.transaction.prize);
    t.f.to(tx.award - 5);
    assertEquals(ReasonCode.WRONG_STATE, t.claim(tx).reason);
    assertEquals(ChestController.Stage.ROLLING, t.chest.stage());
    t.f.to(tx.award); // No P8 at this tick has run yet.
    assertEquals(ReasonCode.OK, t.claim(tx).reason);
    assertEquals(1, t.count("ChestAwarded"));
    assertEquals(1, t.count("ChestClaimed"));
    assertEquals(ChestController.Stage.IDLE, t.chest.stage());
    assertNull(t.chest.transaction());
    assertEquals(ChestController.TransactionStage.ROLLING, tx.stage); // Frozen old view.
    assertEquals(1, t.chest.prizeDraws());
    assertEquals(15, t.chest.visualDraws());
  }

  @Test
  public void allPrizeKindsUseBaseLevelAndPuncherReplacesOnlyMelee() {
    for (String prize : PROFILE.chest.pool) {
      Fixture t = new Fixture(seed(prize));
      WeaponInstance pistol = t.f.buyer().loadout.weapon(1);
      t.f.buyer().loadout.select(2);
      ChestController.Transaction tx = t.open();
      assertEquals(prize, tx.prize);
      t.f.to(tx.award);
      assertTrue(t.claim(tx).accepted());
      boolean melee = PROFILE.weapon(prize).melee();
      WeaponInstance awarded = t.f.buyer().loadout.weapon(melee ? 0 : 2);
      assertEquals(prize, awarded.definition.id);
      assertEquals(0, awarded.level());
      assertTrue(awarded.full());
      assertSame(pistol, t.f.buyer().loadout.weapon(1));
      if (melee) assertNull(t.f.buyer().loadout.weapon(2));
      else assertEquals("knife", t.f.buyer().loadout.weapon(0).definition.id);
      assertEquals(ChestController.TransactionStage.CLAIMED, t.chest.transactions().get(0).stage);
    }
  }

  @Test
  public void duplicatePreservesUpgradedInstanceAndCancelsReloadEvenWhenAnotherSlotSelected() {
    Fixture t = new Fixture(seed("elder_gun"));
    PlayerSession p = t.f.buyer();
    p.loadout.setPerk(0, "extra_weapon");
    WeaponInstance existing = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("elder_gun"), 1);
    p.loadout.replaceWeapon(3, existing);
    existing.restoreAmmo(1, 2);
    assertEquals(ReasonCode.OK, existing.beginReload(1));
    long generation = existing.generation();
    p.loadout.select(0);
    ChestController.Transaction tx = t.open();
    t.f.to(tx.award);
    assertTrue(t.claim(tx).accepted());
    assertSame(existing, p.loadout.weapon(3));
    assertEquals(1, existing.level());
    assertTrue(existing.full());
    assertEquals(-1, existing.reloadEndTick());
    assertEquals(generation + 1, existing.generation());
    assertNull(p.loadout.weapon(2));
    ChestController.Claim claim =
        t.f.chestEvents.values().stream()
            .filter(e -> e.kind.equals("ChestClaimed"))
            .findFirst()
            .get()
            .claim;
    assertEquals(existing.id, claim.weapon);
    assertEquals(3, claim.slot);
    assertEquals(1, claim.level);
    assertTrue(claim.duplicate);
    assertEquals(2, p.loadout.weapons().stream().filter(w -> !w.definition.melee()).count());
  }

  @Test
  public void averageDoubleChestCenterDefinesInclusiveThreeDimensionalRange() {
    Fixture t = new Fixture();
    Vec3 center = t.chest.site().center;
    assertEquals(
        t.chest
            .site()
            .blocks
            .get(0)
            .position
            .center()
            .add(t.chest.site().blocks.get(1).position.center())
            .scale(.5),
        center);
    Vec3 far = center.add(new Vec3(0, 0, -3.0001));
    t.f.buyer().move(far);
    assertEquals(t.chest.site().region, t.f.regions.regionAt(far));
    assertTrue(
        "Old first-block anchor would incorrectly accept this point",
        far.distanceSquared(t.chest.site().block.center()) < 9);
    assertEquals(
        ReasonCode.TOO_FAR,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    assertEquals(0, t.chest.prizeDraws());
    Vec3 near = center.add(new Vec3(0, 0, -3));
    t.f.buyer().move(near);
    ChestController.Transaction tx = t.open();
    t.f.to(tx.award);
    t.f.buyer().move(far);
    assertEquals(ReasonCode.TOO_FAR, t.claim(tx).reason);
    t.f.buyer().move(near);
    assertTrue(t.claim(tx).accepted());
  }

  @Test
  public void noSlotLeavesPrizeAndDeadlineUntilPlayerSelectsReplacement() {
    Fixture t = new Fixture(seed("blow_dart"));
    PlayerSession p = t.f.buyer();
    p.loadout.replaceWeapon(2, new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 0));
    p.loadout.select(4);
    ChestController.Transaction tx = t.open();
    t.f.to(tx.award);
    assertEquals(ReasonCode.NEED_WEAPON_SLOT, t.claim(tx).reason);
    assertEquals(tx.deadline, t.chest.transaction().deadline);
    assertEquals(ChestController.Stage.CLAIMABLE, t.chest.stage());
    p.loadout.select(2);
    t.f.ticks(4);
    assertTrue(t.claim(tx).accepted());
    assertEquals("blow_dart", p.loadout.weapon(2).definition.id);
    assertEquals("pistol", p.loadout.weapon(1).definition.id);
  }

  @Test
  public void ownerOnlyAndExclusiveDeadlineHaveNoExtensionOrExtraDebit() {
    Fixture t = new Fixture(seed("elder_gun"));
    ChestController.Transaction tx = t.open();
    PlayerSession other = t.f.players.get(1);
    t.at(other);
    t.f.to(tx.award);
    assertEquals(
        ReasonCode.NOT_OWNER,
        t.run(t.request(other, ChestController.Action.CLAIM, tx.receipt)).reason);
    assertEquals(30000, other.wallet.balance());
    assertEquals(tx.deadline, t.chest.transaction().deadline);
    t.f.to(tx.deadline - 1);
    assertTrue(t.claim(tx).accepted());
    Fixture expired = new Fixture();
    tx = expired.open();
    expired.f.to(tx.deadline);
    assertEquals(ReasonCode.EXPIRED, expired.claim(tx).reason);
    assertNull(expired.chest.transaction());
    assertEquals(1, expired.count("ChestExpired"));
    assertEquals(1, expired.f.expiryNotices.size());
    assertEquals(
        ChestController.MessageState.DELIVERED, expired.chest.transactions().get(0).message);
    expired.f.ticks(4);
    assertEquals(1, expired.f.expiryNotices.size());
    assertEquals(28000, expired.f.buyer().wallet.balance());
  }

  @Test
  public void downAndOfflineKeepPaidClockWhileNoticeWaitsForSameMatchRejoin() {
    Fixture t = new Fixture();
    ChestController.Transaction tx = t.open();
    t.f.to(60);
    t.f.down(t.f.buyer());
    t.f.to(tx.award);
    assertEquals(ReasonCode.NOT_ALIVE, t.claim(tx).reason);
    t.f.loop.disconnect(t.f.buyer().id, false);
    t.f.to(tx.deadline + 1);
    assertEquals(1, t.chest.notices().size());
    assertTrue(t.f.expiryNotices.isEmpty());
    assertEquals(28000, t.f.buyer().wallet.balance());
    assertEquals(ReasonCode.OK, t.f.loop.reconnect(t.f.buyer().id, 2));
    assertEquals(PlayerSession.LifeState.DEAD, t.f.buyer().life());
    t.f.loop.tick();
    assertTrue(t.chest.notices().isEmpty());
    assertEquals(Long.valueOf(2), t.f.expiryNotices.get(tx.receipt));
    t.f.loop.tick();
    assertEquals(1, t.f.expiryNotices.size());
  }

  @Test
  public void failedClaimRestoresInstanceGenerationAndPrizeThenFreshRequestCanSucceed()
      throws Exception {
    Fixture t = new Fixture(seed("elder_gun"));
    WeaponInstance existing = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("elder_gun"), 1);
    t.f.buyer().loadout.replaceWeapon(2, existing);
    existing.restoreAmmo(1, 2);
    ChestController.Transaction tx = t.open();
    t.f.to(tx.award);
    Field field = WeaponInstance.class.getDeclaredField("generation");
    field.setAccessible(true);
    long generation = existing.generation();
    field.setLong(existing, Long.MAX_VALUE);
    long balance = t.f.buyer().wallet.balance();
    assertEquals(ReasonCode.TECHNICAL_ERROR, t.claim(tx).reason);
    assertEquals(balance, t.f.buyer().wallet.balance());
    assertEquals(1, existing.clip());
    assertEquals(2, existing.reserve());
    assertEquals(Long.MAX_VALUE, existing.generation());
    assertEquals(tx.receipt, t.chest.transaction().receipt);
    assertEquals(ChestController.Stage.CLAIMABLE, t.chest.stage());
    assertEquals(0, t.count("ChestClaimed"));
    field.setLong(existing, generation);
    t.f.ticks(4);
    assertTrue(t.claim(tx).accepted());
    assertTrue(existing.full());
    assertEquals(1, t.count("ChestClaimed"));
  }

  @Test
  public void postDebitFailureRollsBackRandomWalletAndPendingDomainEvents() throws Exception {
    Fixture t = new Fixture();
    Field sequence = ChestController.class.getDeclaredField("sequence");
    sequence.setAccessible(true);
    sequence.setLong(t.chest, Long.MAX_VALUE);
    long balance = t.f.buyer().wallet.balance();
    assertEquals(
        ReasonCode.TECHNICAL_ERROR,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    assertEquals(balance, t.f.buyer().wallet.balance());
    assertEquals(0, t.chest.prizeDraws());
    assertTrue(t.chest.transactions().isEmpty());
    assertEquals(ChestController.Stage.IDLE, t.chest.stage());
    assertEquals(0, t.count("ChestOpened"));
    sequence.setLong(t.chest, 0);
    t.f.ticks(4);
    ChestController.Transaction tx = t.open();
    assertEquals(
        PROFILE.chest.pool.get(DeterministicRandom.stream(71, "chestPrize").nextInt(PROFILE.chest.pool.size())), tx.prize);
    assertEquals(1, t.chest.prizeDraws());
  }

  @Test
  public void pendingClearWaitsForPaidExpiryThenMigratesTwentyTicksBeforeNextRound() {
    Fixture t = new Fixture();
    t.f.to(425);
    ChestController.Transaction tx = t.open();
    t.f.repeatChestClear = true;
    t.f.autoUntilRound = 2;
    t.f.loop.tick();
    assertEquals(MatchStateMachine.State.INTERMISSION, t.f.loop.flow().state());
    assertFalse(t.chest.migrationComplete());
    assertEquals(1, t.count("ChestMigrationRequested"));
    t.f.to(tx.award);
    t.f.loop.tick();
    assertEquals(ChestController.Stage.CLAIMABLE, t.chest.stage());
    assertEquals(
        ReasonCode.OCCUPIED,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    t.f.to(tx.deadline);
    assertEquals(1, t.f.loop.flow().round());
    t.f.loop.tick();
    assertEquals(ChestController.Stage.MIGRATING, t.chest.stage());
    assertEquals("chest_hotel", t.chest.site().id);
    String target = t.chest.migrationTarget();
    assertFalse(PROFILE.chest.sites.get(target).region.equals("hotel"));
    long end = t.chest.migrationEnd();
    assertEquals(tx.deadline + 20, end);
    assertEquals(2, t.chest.migrationDraws());
    assertEquals(
        ReasonCode.OCCUPIED,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    t.f.to(end);
    assertEquals("chest_hotel", t.chest.site().id);
    t.f.loop.tick();
    assertEquals(target, t.chest.site().id);
    assertEquals(1, t.chest.generation());
    assertTrue(t.chest.migrationComplete());
    assertEquals(1, t.count("ChestMigrationCompleted"));
    t.f.ticks(2);
    assertEquals(2, t.f.loop.flow().round());
  }

  @Test
  public void noValidOtherRegionStaysWithoutDrawAndInvalidatedChosenSiteAborts() {
    Fixture stay = new Fixture();
    for (String site : PROFILE.chest.sites.keySet())
      if (!site.equals("chest_hotel")) stay.f.invalidSites.add(site);
    stay.f.autoUntilRound = 2;
    stay.f.to(420);
    stay.f.loop.tick();
    assertEquals("chest_hotel", stay.chest.site().id);
    assertEquals(0, stay.chest.migrationDraws());
    assertTrue(stay.chest.migrationComplete());
    assertEquals(1, stay.count("ChestMigrationStayed"));
    Fixture invalid = new Fixture();
    invalid.f.autoUntilRound = 2;
    invalid.f.to(420);
    invalid.f.loop.tick();
    assertEquals(ChestController.Stage.MIGRATING, invalid.chest.stage());
    invalid.f.invalidSites.add(invalid.chest.migrationTarget());
    invalid.f.to(invalid.chest.migrationEnd());
    invalid.f.loop.tick();
    assertEquals(MatchStateMachine.State.ABORTED, invalid.f.loop.flow().state());
    assertFalse(invalid.f.faults.isEmpty());
    assertEquals("chest_hotel", invalid.chest.site().id);
    assertEquals(2, invalid.chest.migrationDraws());
  }

  @Test
  public void lockedInitialHotelStaysInitialUntilClearAndOldLocationQuoteCannotOpenNewSite() {
    Fixture t = new Fixture();
    Set<String> open = new TreeSet<>(t.f.regions.opened());
    open.remove("hotel");
    t.f.regions.restore(open, t.f.regions.revision() + 1);
    assertEquals("chest_hotel", t.chest.site().id);
    ChestController.Request old = t.request(t.f.buyer(), ChestController.Action.OPEN, null);
    assertEquals(ReasonCode.NOT_ACCESSIBLE, t.run(old).reason);
    assertEquals(0, t.chest.prizeDraws());
    t.f.reachRound(2, 5);
    t.at(t.f.buyer());
    assertNotEquals("hotel", t.chest.site().region);
    assertEquals(ReasonCode.STALE_VIEW, t.run(old).reason);
    assertNotNull(t.open());
    assertEquals(1, t.chest.prizeDraws());
  }

  @Test
  public void successfulIntermissionClaimStartsMigrationInSameP8WithoutDiscardingAward() {
    Fixture t = new Fixture();
    t.f.to(425);
    ChestController.Transaction tx = t.open();
    t.f.autoUntilRound = 2;
    t.f.loop.tick();
    assertFalse(t.chest.migrationComplete());
    t.f.to(tx.award);
    assertTrue(t.claim(tx).accepted());
    assertEquals(ChestController.TransactionStage.CLAIMED, t.chest.transactions().get(0).stage);
    assertEquals(ChestController.Stage.MIGRATING, t.chest.stage());
    assertEquals(tx.award + 20, t.chest.migrationEnd());
    assertEquals(1, t.count("ChestClaimed"));
    assertEquals(0, t.count("ChestExpired"));
    assertTrue(t.f.expiryNotices.isEmpty());
    assertEquals(1, t.chest.prizeDraws());
  }

  @Test
  public void refusedPrivateNoticeRemainsQueuedUntilDeliveryAndOnlyMessageStateChanges() {
    Fixture t = new Fixture();
    t.f.refuseNotice = true;
    ChestController.Transaction tx = t.open();
    t.f.to(tx.deadline + 1);
    assertEquals(1, t.chest.notices().size());
    assertTrue(t.f.expiryNotices.isEmpty());
    assertEquals(ChestController.MessageState.QUEUED, t.chest.transactions().get(0).message);
    ChestController.Notice notice = t.chest.notices().get(0);
    assertEquals(tx.prize, notice.weapon);
    assertEquals(1, t.count("ChestExpired"));
    t.f.refuseNotice = false;
    t.f.loop.tick();
    assertTrue(t.chest.notices().isEmpty());
    assertEquals(1, t.f.expiryNotices.size());
    assertEquals(ChestController.MessageState.DELIVERED, t.chest.transactions().get(0).message);
    assertEquals(1, t.count("ChestExpired"));
    assertNull(t.chest.transaction());
  }

  @Test
  public void technicalPauseFreezesPrizeClockAndTerminalDiscardsOfflineNoticeWithoutRefund() {
    Fixture t = new Fixture();
    ChestController.Transaction tx = t.open();
    long before = t.f.loop.clock().simulationTick();
    t.f.ready = false;
    t.f.ticks(25);
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, t.f.loop.flow().state());
    assertEquals(before, t.f.loop.clock().simulationTick());
    assertEquals(tx.deadline, t.chest.transaction().deadline);
    t.f.ready = true;
    t.f.ticks(25);
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, t.f.loop.flow().state());
    t.f.loop.disconnect(t.f.buyer().id, false);
    t.f.to(tx.deadline + 1);
    assertEquals(1, t.chest.notices().size());
    t.f.loop.abort();
    t.f.loop.tick();
    assertTrue(t.chest.notices().isEmpty());
    assertEquals(ChestController.MessageState.DISCARDED, t.chest.transactions().get(0).message);
    assertEquals(28000, t.f.buyer().wallet.balance());
    assertTrue(t.f.expiryNotices.isEmpty());
  }

  @Test
  public void samePlayerRateNativeGuardMissingBlocksAndInsufficientGoldDrawNothing() {
    Fixture t = new Fixture();
    assertTrue(
        t.f
            .transactions
            .execute(
                UUID.randomUUID(),
                "test-fixture-expense",
                t.f.buyer().wallet,
                29000,
                new TransactionService.Mutation() {
                  public ReasonCode validate() {
                    return ReasonCode.OK;
                  }

                  public void commit() {}

                  public void rollback() {}
                })
            .accepted());
    assertEquals(
        ReasonCode.INSUFFICIENT_GOLD,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    assertEquals(
        ReasonCode.COOLDOWN,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    t.f.ticks(4);
    t.f.nativeGuard = ReasonCode.STALE_VIEW;
    assertEquals(
        ReasonCode.STALE_VIEW,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    t.f.nativeGuard = ReasonCode.OK;
    t.f.world.put(t.chest.site().blocks.get(0).air());
    assertEquals(
        ReasonCode.NOT_READY,
        t.run(t.request(t.f.buyer(), ChestController.Action.OPEN, null)).reason);
    assertEquals(0, t.chest.prizeDraws());
    assertNull(t.chest.transaction());
  }

  @Test
  public void publisherRetryDoesNotRerollAndAbortedPaidRollKeepsOnlyDiagnosticResult() {
    Fixture t = new Fixture();
    t.f.failPublish = true;
    ChestController.Transaction tx = t.open();
    assertFalse(t.chest.events().isEmpty());
    assertEquals(1, t.count("ChestOpened"));
    assertEquals(1, t.f.faults.size());
    t.f.faults.clear();
    t.f.loop.tick();
    assertTrue(t.chest.events().isEmpty());
    assertEquals(tx.prize, t.chest.transaction().prize);
    assertEquals(1, t.chest.prizeDraws());
    assertEquals(28000, t.f.buyer().wallet.balance());
    t.f.loop.abort();
    t.f.loop.tick();
    assertNull(t.chest.transaction());
    assertEquals(ChestController.TransactionStage.ABORTED, t.chest.transactions().get(0).stage);
    assertEquals(28000, t.f.buyer().wallet.balance());
    assertEquals(0, t.count("ChestAwarded"));
  }
  @Test
  public void intermissionAllowsFireReloadAndNewPaidChestRoll() {
    Fixture t = new Fixture();
    assertEquals(ReasonCode.OK, t.f.loop.skipToRound(2));
    assertEquals(MatchStateMachine.State.INTERMISSION, t.f.loop.flow().state());
    PlayerSession p = t.f.buyer();
    p.loadout.select(1);
    WeaponInstance weapon = p.loadout.selectedWeapon();
    int clip = weapon.clip();
    WeaponCombatService.Result[] fired = {null};
    t.f.submit(p, () -> {
      fired[0] = t.f.combat.fire(UUID.randomUUID(), p.id,
          t.f.loop.connectionGeneration(p.id), weapon.id);
    });
    t.f.loop.tick();
    assertEquals(ReasonCode.OK, fired[0].reason);
    assertEquals(clip - 1, weapon.clip());
    t.f.ticks(25); // Let the physical chest finish its existing 20-tick migration.
    t.at(p);
    long gold = p.wallet.balance();
    ChestController.Transaction roll = t.open();
    assertNotNull(roll);
    assertEquals(gold - PROFILE.chest.price, p.wallet.balance());
    assertEquals(ChestController.Stage.ROLLING, t.chest.stage());
    assertEquals(MatchStateMachine.State.INTERMISSION, t.f.loop.flow().state());
  }

}

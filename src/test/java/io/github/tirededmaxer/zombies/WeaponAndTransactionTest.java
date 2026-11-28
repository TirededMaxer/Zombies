package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.util.*;
import org.junit.Test;

public class WeaponAndTransactionTest {
  private WeaponInstance gun(String id, int level) {
    return new WeaponInstance(UUID.randomUUID(), PROFILE.weapon(id), level);
  }

  @Test
  public void switchCannotResetCooldownAndQuickFireUsesCeiling() {
    WeaponInstance g = gun("pistol", 0);
    assertEquals(ReasonCode.OK, g.fire(0, true));
    g.cancelActions();
    assertEquals(ReasonCode.COOLDOWN, g.fire(7, true));
    assertEquals(ReasonCode.OK, g.fire(8, true));
    assertEquals(8, g.clip());
  }

  @Test
  public void reloadMovesOnlyMissingRoundsAndCancellationDoesNotMoveReserve() {
    WeaponInstance g = gun("pistol", 0);
    assertEquals(300, g.clip() + g.reserve());
    assertEquals(290, g.reserve());
    g.restoreAmmo(3, 4);
    assertEquals(ReasonCode.OK, g.beginReload(0));
    assertEquals(3, g.clip());
    assertEquals(4, g.reserve());
    assertFalse(g.finishReload(29));
    assertTrue(g.finishReload(30));
    assertEquals(7, g.clip());
    assertEquals(0, g.reserve());
    assertEquals(7, g.clip() + g.reserve());
    g.restoreAmmo(3, 290);
    g.beginReload(40);
    g.cancelActions();
    assertFalse(g.finishReload(70));
    assertEquals(3, g.clip());
    assertEquals(290, g.reserve());
  }

  @Test
  public void reloadCompletionPrecedesFireAndUpgradeRefillsNewCapacities() {
    WeaponInstance g = gun("pistol", 0);
    g.restoreAmmo(0, 290);
    g.beginReload(10);
    assertTrue(g.finishReload(40));
    assertEquals(ReasonCode.OK, g.fire(40, false));
    assertEquals(9, g.clip());
    g.upgrade();
    assertEquals(14, g.clip());
    assertEquals(434, g.reserve());
    assertEquals(448, g.clip() + g.reserve());
    assertEquals(ReasonCode.MAX_LEVEL, g.upgrade());
  }

  @Test
  public void burstConsumesEachBulletAndCancelsByGeneration() {
    WeaponInstance g = gun("pistol", 1);
    g.restoreAmmo(1, 434);
    long generation = g.generation();
    g.fire(0, false);
    assertFalse(g.burstEmission(generation));
    assertEquals(0, g.clip());
    g.refill();
    generation = g.generation();
    g.fire(8, false);
    g.cancelActions();
    assertFalse(g.burstEmission(generation));
    assertEquals(13, g.clip());
  }

  @Test
  public void transactionRetryNeverDoubleChargesAndFailureRestoresAllState() {
    Wallet wallet = new Wallet(100);
    TransactionService service = new TransactionService();
    UUID id = UUID.randomUUID();
    int[] effect = {0};
    TransactionService.Mutation m =
        new TransactionService.Mutation() {
          public ReasonCode validate() {
            return ReasonCode.OK;
          }

          public void commit() {
            effect[0]++;
          }

          public void rollback() {
            effect[0]--;
          }
        };
    TransactionService.Receipt first = service.execute(id, "player/door1/50", wallet, 50, m);
    assertTrue(first.accepted());
    assertSame(first, service.execute(id, "player/door1/50", wallet, 50, m));
    assertEquals(1, effect[0]);
    assertEquals(50, wallet.balance());
    assertEquals(
        ReasonCode.STALE_SESSION, service.execute(id, "player/door2/50", wallet, 50, m).reason);
    TransactionService.Mutation fail =
        new TransactionService.Mutation() {
          public ReasonCode validate() {
            return ReasonCode.OK;
          }

          public void commit() {
            effect[0] = 99;
            throw new IllegalStateException("adapter failed");
          }

          public void rollback() {
            effect[0] = 1;
          }
        };
    assertEquals(
        ReasonCode.TECHNICAL_ERROR,
        service.execute(UUID.randomUUID(), "failure", wallet, 10, fail).reason);
    assertEquals(50, wallet.balance());
    assertEquals(1, effect[0]);
    assertEquals(1, service.revision());
  }

  @Test
  public void rejectedPurchaseHasNoDebitAndCrossAccountReceiptCannotBeReused() {
    Wallet a = new Wallet(100), b = new Wallet(100);
    TransactionService s = new TransactionService();
    TransactionService.Mutation invalid =
        new TransactionService.Mutation() {
          public ReasonCode validate() {
            return ReasonCode.ALREADY_OWNED;
          }

          public void commit() {
            throw new AssertionError();
          }

          public void rollback() {
            throw new AssertionError();
          }
        };
    UUID id = UUID.randomUUID();
    assertEquals(ReasonCode.ALREADY_OWNED, s.execute(id, "same", a, 10, invalid).reason);
    assertEquals(100, a.balance());
    assertEquals(ReasonCode.STALE_SESSION, s.execute(id, "same", b, 10, invalid).reason);
    assertEquals(100, b.balance());
  }
}

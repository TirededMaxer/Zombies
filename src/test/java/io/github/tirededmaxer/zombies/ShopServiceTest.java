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
import java.util.*;
import org.junit.Test;

/** Actual ten-phase domain loop and adopted map anchors; explicit collision test port, no MC. */
public class ShopServiceTest {
  private static final Set<MatchStateMachine.State> ACTIVE =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION);

  static final class Fixture {
    final ProfileSnapshot profile;
    final ArenaEventLoopTest.Fixture arena;
    final PlayerSession p;
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final RegionGraph regions;
    final TransactionService transactions = new TransactionService();
    ReasonCode nativeGuard = ReasonCode.OK;
    final ShopService shops;

    Fixture() {
      this(1);
    }

    Fixture(int count) { this(count, PROFILE); }

    Fixture(int count, ProfileSnapshot profile) {
      this(count, profile, id -> false);
    }

    Fixture(int count, ProfileSnapshot profile, java.util.function.Predicate<String> unlocked) {
      this.profile = profile;
      regions = new RegionGraph(profile.spatial, world);
      arena = new ArenaEventLoopTest().new Fixture(count, "normal", true, new UUID(0, 100), profile);
      p = arena.players.get(0);
      shops =
          new ShopService(
              arena.loop.matchId(),
              profile,
              arena.life,
              regions,
              transactions,
              (actor, product, request) -> nativeGuard,
              unlocked);
      for (SpatialDefinition.Region r : profile.spatial.regions.values()) {
        regions.unlock(r.id);
        for (BlockPos proxy : r.floorCells) world.floor(proxy);
      }
      shops.attach(arena.loop);
      p.wallet.credit(20000);
    }

    void at(String id) {
      SpatialDefinition.Interaction at = profile.spatial.interactions.get(id);
      p.move(at.stand);
      assertEquals(
          "Fixture must model recorded region at stand " + id,
          at.region,
          regions.regionAt(p.feet()));
      assertTrue(p.feet().distanceSquared(profile.shops.products.get(id).center) <= 9);
    }

    ShopService.Request request(ShopService.Action a, String target) {
      return new ShopService.Request(
          UUID.randomUUID(),
          arena.loop.matchId(),
          p.id,
          1,
          a,
          target,
          a == ShopService.Action.UPGRADE && p.loadout.selectedWeapon() != null
              ? p.loadout.selectedWeapon().id
              : null);
    }

    TransactionService.Receipt run(ShopService.Request r) {
      TransactionService.Receipt[] out = {null};
      arena.submit(0, false, () -> out[0] = shops.execute(r, arena.loop.clock().simulationTick()));
      arena.loop.tick();
      assertNotNull(out[0]);
      assertTrue(arena.faults.toString(), arena.faults.isEmpty());
      return out[0];
    }

    TransactionService.Receipt buy(ShopService.Action a, String target) {
      at(target);
      return run(request(a, target));
    }

    void power() {
      assertEquals(ReasonCode.OK, buy(ShopService.Action.POWER_ON, "power_switch").reason);
    }
  }

  @Test
  public void prisonCrossPairsAndSingleDiamondPurchaseOnlyReplaceTheirActualSlots() {
    Fixture f=new Fixture(1,PrisonArmorTest.profile());
    assertTrue(f.buy(ShopService.Action.BUY_ARMOR,"armor_1").accepted());
    assertEquals(4,f.p.loadout.armorPoints(),0);
    assertNull(f.p.loadout.armor(ShopContent.ArmorSlot.HELMET));
    assertTrue(f.buy(ShopService.Action.BUY_ARMOR,"armor_5").accepted());
    assertEquals(7,f.p.loadout.armorPoints(),0);
    assertTrue(f.buy(ShopService.Action.BUY_ARMOR,"armor_4").accepted());
    assertEquals(ShopContent.ArmorQuality.LEATHER,f.p.loadout.armor(ShopContent.ArmorSlot.HELMET));
    assertTrue(f.buy(ShopService.Action.BUY_ARMOR,"armor_2").accepted());
    assertEquals(13,f.p.loadout.armorPoints(),0);
    assertTrue(f.buy(ShopService.Action.BUY_ARMOR,"armor_3").accepted());
    assertEquals(16,f.p.loadout.armorPoints(),0);
    assertEquals(ShopContent.ArmorQuality.DIAMOND,f.p.loadout.armor(ShopContent.ArmorSlot.CHESTPLATE));
    assertEquals(ShopContent.ArmorQuality.CHAINMAIL,f.p.loadout.armor(ShopContent.ArmorSlot.BOOTS));
    assertEquals(ShopContent.ArmorQuality.IRON,f.p.loadout.armor(ShopContent.ArmorSlot.LEGGINGS));
    long gold=f.p.wallet.balance();
    assertEquals(ReasonCode.ALREADY_OWNED,f.buy(ShopService.Action.BUY_ARMOR,"armor_3").reason);
    assertEquals(ReasonCode.DOWNGRADE,f.buy(ShopService.Action.BUY_ARMOR,"armor_4").reason);
    assertEquals(gold,f.p.wallet.balance());
    assertEquals(16,f.p.loadout.armorPoints(),0);
  }

  @Test
  public void prisonSevenHealthTiersChargeTheirOwnPriceAndStopAtFortyEightHp() {
    Fixture f = new Fixture(1, PrisonPerkTiersTest.profile());
    f.power();
    long before=f.p.wallet.balance();
    long charged=0;
    for (int level=1;level<=7;level++) {
      TransactionService.Receipt receipt=f.buy(ShopService.Action.BUY_PERK,"perk_3");
      assertEquals(ReasonCode.OK,receipt.reason);
      assertEquals(PrisonPerkTiersTest.PRICES[level-1],receipt.chargedGold);
      charged+=receipt.chargedGold;
      assertEquals(before-charged,f.p.wallet.balance());
      assertEquals(level,f.p.loadout.perkLevel("extra_health"));
      assertEquals(20+4*level,f.p.maxHealth(),0);
      assertEquals(f.p.maxHealth(),f.p.hp(),0);
      assertEquals(0,f.p.loadout.perks().indexOf("extra_health"));
    }
    assertEquals(ReasonCode.ALREADY_OWNED,f.buy(ShopService.Action.BUY_PERK,"perk_3").reason);
    assertEquals(before-charged,f.p.wallet.balance());
    assertEquals(48,f.p.maxHealth(),0);
  }

  @Test
  public void weaponPurchaseAndDuplicateCommitUseSameInstanceAndPrice() {
    Fixture f = new Fixture();
    f.at("weapon_3");
    ShopService.Request r = f.request(ShopService.Action.BUY_WEAPON, "weapon_3");
    TransactionService.Receipt first = f.run(r);
    WeaponInstance rifle = f.p.loadout.weapon(2);
    assertEquals(ReasonCode.OK, first.reason);
    assertEquals(500, first.chargedGold);
    assertEquals("rifle", rifle.definition.id);
    assertSame(first, f.run(r));
    assertSame(rifle, f.p.loadout.weapon(2));
    assertEquals(19500, f.p.wallet.balance());
    assertEquals(1, f.shops.events().size());
    assertEquals("WeaponPurchased", f.shops.events().get(0).kind);
    f.shops.acknowledgeThrough(f.shops.events().get(0).sequence);
    assertTrue(f.shops.events().isEmpty());
    assertSame(first, f.run(r));
    assertTrue(f.shops.events().isEmpty());
  }

  @Test
  public void existingGunRefillKeepsUpgradeAndCancelsReloadWithoutSecondGun() {
    Fixture f = new Fixture();
    WeaponInstance rifle = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 1);
    f.p.loadout.replaceWeapon(2, rifle);
    rifle.restoreAmmo(2, 3);
    rifle.beginReload(f.arena.loop.clock().simulationTick());
    assertEquals(250, f.buy(ShopService.Action.BUY_WEAPON, "weapon_3").chargedGold);
    assertSame(rifle, f.p.loadout.weapon(2));
    assertEquals(1, rifle.level());
    assertTrue(rifle.full());
    assertEquals(-1, rifle.reloadEndTick());
    assertEquals("AmmoRefilled", f.shops.events().get(0).kind);
    long balance = f.p.wallet.balance(), generation = rifle.generation();
    assertEquals(ReasonCode.FULL_AMMO, f.buy(ShopService.Action.REFILL, "weapon_3").reason);
    assertEquals(balance, f.p.wallet.balance());
    assertEquals(generation, rifle.generation());
  }

  @Test
  public void slotGuardsDoNotReplaceHiddenOrUnselectedGuns() {
    Fixture f = new Fixture();
    f.p.loadout.replaceWeapon(2, new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 0));
    assertEquals(
        ReasonCode.NEED_WEAPON_SLOT, f.buy(ShopService.Action.BUY_WEAPON, "weapon_2").reason);
    assertEquals(20000, f.p.wallet.balance());
    assertNull(f.p.loadout.weapon(3));
    WeaponInstance old = f.p.loadout.weapon(2);
    f.p.loadout.select(2);
    old.restoreAmmo(1, 10);
    old.beginReload(f.arena.loop.clock().simulationTick());
    assertTrue(old.reloadEndTick() >= 0);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_WEAPON, "weapon_2").reason);
    assertEquals("shotgun", f.p.loadout.weapon(2).definition.id);
    assertEquals(-1, old.reloadEndTick());
    assertEquals(ReasonCode.INVALID_ITEM, f.buy(ShopService.Action.REFILL, "weapon_1").reason);
  }

  @Test
  public void powerAndPerkNoEffectGuardsNeverDebitTwice() {
    Fixture f = new Fixture();
    assertEquals(ReasonCode.POWER_OFF, f.buy(ShopService.Action.BUY_PERK, "perk_7").reason);
    assertEquals(20000, f.p.wallet.balance());
    f.power();
    assertTrue(f.shops.powerOn());
    assertEquals(
        ReasonCode.ALREADY_OWNED, f.buy(ShopService.Action.POWER_ON, "power_switch").reason);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_7").reason);
    assertEquals("fast_revive", f.p.loadout.perks().get(0));
    assertEquals(ReasonCode.ALREADY_OWNED, f.buy(ShopService.Action.BUY_PERK, "perk_7").reason);
    assertEquals(18500, f.p.wallet.balance());
  }

  @Test
  public void perkReplacementAppliesFinalHealthAndRemovesOnlyThirdWeapon() {
    Fixture f = new Fixture();
    f.power();
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_5").reason);
    f.p.loadout.replaceWeapon(3, new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 0));
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_3").reason);
    assertEquals(30, f.p.maxHealth(), 0);
    assertEquals(30, f.p.hp(), 0);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_7").reason);
    assertEquals(ReasonCode.NEED_PERK_SLOT, f.buy(ShopService.Action.BUY_PERK, "perk_2").reason);
    WeaponInstance pistol = f.p.loadout.weapon(1);
    f.p.loadout.select(6);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_2").reason);
    assertNull(f.p.loadout.weapon(3));
    assertSame(pistol, f.p.loadout.weapon(1));
    assertEquals(.24, f.p.walkSpeed(), 1e-9);
    f.p.loadout.select(7);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_1").reason);
    assertEquals(20, f.p.maxHealth(), 0);
    assertEquals(20, f.p.hp(), 0);
  }

  @Test
  public void armorUpgradesOnlyItsPairNoHealingAndRejectsDowngrade() {
    Fixture f = new Fixture();
    assertEquals(50, f.buy(ShopService.Action.BUY_ARMOR, "armor_1").chargedGold);
    assertEquals(75, f.buy(ShopService.Action.BUY_ARMOR, "armor_5").chargedGold);
    assertEquals(7, f.p.loadout.armorPoints(), 0);
    f.arena.to(100);
    assertEquals(2, f.arena.life.damage(f.p.id, 2, 0, f.arena.loop.clock().simulationTick()), 0);
    double hp = f.p.hp();
    assertEquals(800, f.buy(ShopService.Action.BUY_ARMOR, "armor_3").chargedGold);
    assertEquals(11, f.p.loadout.armorPoints(), 0);
    assertEquals(hp, f.p.hp(), 0);
    long balance = f.p.wallet.balance();
    assertEquals(ReasonCode.DOWNGRADE, f.buy(ShopService.Action.BUY_ARMOR, "armor_4").reason);
    assertEquals(ReasonCode.ALREADY_OWNED, f.buy(ShopService.Action.BUY_ARMOR, "armor_3").reason);
    assertEquals(balance, f.p.wallet.balance());
    assertEquals(ShopContent.ArmorQuality.LEATHER, f.p.loadout.armor(false));
  }

  @Test
  public void upgradeRequiresPowerAndExactHandInstanceAndKeepsCooldown() {
    Fixture f = new Fixture();
    f.p.loadout.select(1);
    WeaponInstance pistol = f.p.loadout.weapon(1);
    assertEquals(
        ReasonCode.POWER_OFF, f.buy(ShopService.Action.UPGRADE, "ultimate_machine").reason);
    f.power();
    pistol.fire(f.arena.loop.clock().simulationTick() + 100, false);
    long cooldown = pistol.nextAttackTick();
    assertEquals(1500, f.buy(ShopService.Action.UPGRADE, "ultimate_machine").chargedGold);
    assertEquals(1, pistol.level());
    assertTrue(pistol.full());
    assertEquals(cooldown, pistol.nextAttackTick());
    assertEquals(
        ReasonCode.MAX_LEVEL, f.buy(ShopService.Action.UPGRADE, "ultimate_machine").reason);
    f.p.loadout.select(0);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.UPGRADE, "ultimate_machine").reason);
    assertEquals(1, f.p.loadout.weapon(0).level());
    f.p.loadout.select(4);
    assertEquals(
        ReasonCode.INVALID_ITEM, f.buy(ShopService.Action.UPGRADE, "ultimate_machine").reason);
  }

  @Test
  public void guardAndInsufficientFundsPreserveAmmoTasksAndState() {
    Fixture f = new Fixture();
    f.at("weapon_3");
    f.nativeGuard = ReasonCode.STALE_VIEW;
    assertEquals(
        ReasonCode.STALE_VIEW, f.run(f.request(ShopService.Action.BUY_WEAPON, "weapon_3")).reason);
    assertEquals(20000, f.p.wallet.balance());
    assertNull(f.p.loadout.weapon(2));
    f.nativeGuard = ReasonCode.OK;
    Fixture poor = new Fixture();
    poor.transactions.execute(
        UUID.randomUUID(),
        "drain",
        poor.p.wallet,
        19999,
        new TransactionService.Mutation() {
          public ReasonCode validate() {
            return ReasonCode.OK;
          }

          public void commit() {}

          public void rollback() {}
        });
    WeaponInstance pistol = poor.p.loadout.weapon(1);
    pistol.restoreAmmo(1, 1);
    pistol.beginReload(poor.arena.loop.clock().simulationTick());
    long generation = pistol.generation(), end = pistol.reloadEndTick();
    assertEquals(
        ReasonCode.INSUFFICIENT_GOLD, poor.buy(ShopService.Action.BUY_WEAPON, "weapon_3").reason);
    assertEquals(1, poor.p.wallet.balance());
    assertEquals(generation, pistol.generation());
    assertEquals(end, pistol.reloadEndTick());
    assertTrue(poor.shops.events().isEmpty());
  }

  @Test
  public void staleConnectionForeignMatchAndClosedCannotReuseOldReceipt() {
    Fixture f = new Fixture();
    f.at("weapon_3");
    ShopService.Request r = f.request(ShopService.Action.BUY_WEAPON, "weapon_3");
    assertTrue(f.run(r).accepted());
    assertEquals(
        ReasonCode.STALE_SESSION,
        f.run(new ShopService.Request(r.id, r.match, r.actor, 2, r.action, r.target, null)).reason);
    assertEquals(
        ReasonCode.STALE_SESSION,
        f.run(
                new ShopService.Request(
                    r.id, UUID.randomUUID(), r.actor, 1, r.action, r.target, null))
            .reason);
    f.shops.terminate();
    assertEquals(ReasonCode.WRONG_STATE, f.run(r).reason);
    assertEquals(19500, f.p.wallet.balance());
    assertEquals(1, f.shops.events().size());
  }

  @Test
  public void badBloodHealthTiersShareOneSlotChargeEachLevelAndSurviveUndo() {
    com.google.gson.JsonObject perks = PROFILE.document("perks-player-adopted");
    for (com.google.gson.JsonElement row : perks.getAsJsonArray("perks"))
      if (row.getAsJsonObject().get("id").getAsString().equals("extra_health")) {
        row.getAsJsonObject().addProperty("max_level", 3);
        row.getAsJsonObject().getAsJsonObject("effect").addProperty("max_health_add", 4);
      }
    Fixture f = new Fixture(1, DomainFixtures.withDocument("perks-player-adopted", perks));
    f.power();
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_3").reason);
    assertEquals(24, f.p.maxHealth(), 0);
    assertEquals(24, f.p.hp(), 0);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_7").reason);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_2").reason);
    assertEquals(-1, f.p.loadout.freePerkSlot());
    f.p.loadout.select(0);
    assertEquals(ReasonCode.OK, f.buy(ShopService.Action.BUY_PERK, "perk_3").reason);
    assertEquals(28, f.p.maxHealth(), 0);
    f.at("perk_3");
    ShopService.Request third = f.request(ShopService.Action.BUY_PERK, "perk_3");
    TransactionService.Receipt receipt = f.run(third);
    assertEquals(ReasonCode.OK, receipt.reason);
    assertEquals(1000, receipt.chargedGold);
    assertEquals(32, f.p.maxHealth(), 0);
    assertEquals(32, f.p.hp(), 0);
    assertEquals(3, f.p.loadout.perkLevel("extra_health"));
    assertSame(receipt, f.run(third));
    assertEquals(15000, f.p.wallet.balance());
    assertEquals(ReasonCode.ALREADY_OWNED, f.buy(ShopService.Action.BUY_PERK, "perk_3").reason);
    assertEquals(15000, f.p.wallet.balance());
    assertEquals(3, f.shops.events().get(f.shops.events().size()-1).perkLevel);
    assertNull(f.shops.events().get(f.shops.events().size()-1).replacedPerk);
    Loadout.Snapshot snapshot = f.p.loadout.snapshot();
    f.p.loadout.setPerk(0, "frozen_bullets");
    f.p.applyPerkHealthChange(32);
    assertEquals(20, f.p.maxHealth(), 0);
    f.p.loadout.undo(snapshot);
    f.p.undoPerkHealth(32, PlayerSession.LifeState.ALIVE);
    assertEquals(3, f.p.loadout.perkLevel("extra_health"));
    assertEquals(32, f.p.hp(), 0);
    f.p.loadout.clearPerks();
    assertEquals(0, f.p.loadout.perkLevel("extra_health"));
    assertEquals(20, f.p.maxHealth(), 0);
  }

  @Test
  public void fullUndoRestoresPerksThirdWeaponReloadCooldownAndHealth() {
    PlayerSession p = player(99, new Vec3(0, 68, 0));
    p.loadout.setPerk(0, "extra_weapon");
    p.loadout.setPerk(1, "extra_health");
    p.applyPerkHealthChange(20);
    WeaponInstance third = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 0);
    p.loadout.replaceWeapon(3, third);
    third.restoreAmmo(1, 10);
    third.fire(0, false);
    third.beginReload(1);
    Loadout.Snapshot before = p.loadout.snapshot();
    double hp = p.hp();
    long generation = third.generation(),
        end = third.reloadEndTick(),
        cooldown = third.nextAttackTick();
    p.loadout.setPerk(0, "speed");
    p.loadout.setPerk(1, "fast_revive");
    p.applyPerkHealthChange(30);
    p.loadout.undo(before);
    p.undoPerkHealth(hp, p.life());
    assertSame(third, p.loadout.weapon(3));
    assertEquals(generation, third.generation());
    assertEquals(end, third.reloadEndTick());
    assertEquals(cooldown, third.nextAttackTick());
    assertEquals(30, p.hp(), 0);
    assertEquals("extra_weapon", p.loadout.perks().get(0));
    try {
      player(100, p.feet()).loadout.undo(before);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void successfulPaymentCancelsRescueButGuardFailureKeepsOwnerAndProgress() {
    Fixture f = new Fixture(2);
    f.arena.to(100);
    f.at("perk_7");
    PlayerSession target = f.arena.players.get(1);
    target.move(f.p.feet());
    assertTrue(f.arena.life.damage(target.id, 100, 0, f.arena.loop.clock().simulationTick()) > 0);
    f.p.setSneaking(true);
    assertEquals(
        ReasonCode.OK, f.arena.life.attemptRescue(f.p.id, f.arena.loop.clock().simulationTick()));
    assertEquals(
        ReasonCode.POWER_OFF, f.run(f.request(ShopService.Action.BUY_PERK, "perk_7")).reason);
    assertEquals(f.p.id, target.rescueOwner());
    assertTrue(target.rescueProgress() > 0);
    f.arena.life.cancelRescue(f.p.id, "rescue.cancelled");
    f.power();
    f.at("perk_7");
    target = f.arena.players.get(1);
    // Keep the original fixed corpse anchor; actor returned to that same recorded stand.
    assertEquals(
        ReasonCode.OK, f.arena.life.attemptRescue(f.p.id, f.arena.loop.clock().simulationTick()));
    int bleed = target.bleedRemaining();
    assertEquals(ReasonCode.OK, f.run(f.request(ShopService.Action.BUY_PERK, "perk_7")).reason);
    assertNull(target.rescueOwner());
    assertNull(f.p.rescueTarget());
    assertEquals(0, target.rescueProgress());
    assertEquals(bleed - 1, target.bleedRemaining());
    assertEquals(PlayerSession.LifeState.DOWNED, target.life());
  }

  @Test
  public void spaceAndActualHeldInstanceAreRevalidatedAtExecution() {
    Fixture f = new Fixture();
    f.at("weapon_3");
    Set<String> opened = f.regions.opened();
    Set<String> locked = new TreeSet<>(opened);
    locked.remove("hotel");
    f.regions.restore(locked, f.regions.revision() + 1);
    assertEquals(
        ReasonCode.NOT_ACCESSIBLE,
        f.run(f.request(ShopService.Action.BUY_WEAPON, "weapon_3")).reason);
    f.regions.restore(opened, f.regions.revision() + 1);
    Vec3 center = PROFILE.shops.products.get("weapon_3").center;
    f.p.move(new Vec3(center.x, center.y, center.z + 3.01));
    assertEquals(
        ReasonCode.TOO_FAR, f.run(f.request(ShopService.Action.BUY_WEAPON, "weapon_3")).reason);
    f.power();
    f.at("ultimate_machine");
    f.p.loadout.select(1);
    ShopService.Request wrong =
        new ShopService.Request(
            UUID.randomUUID(),
            f.arena.loop.matchId(),
            f.p.id,
            1,
            ShopService.Action.UPGRADE,
            "ultimate_machine",
            UUID.randomUUID(),
            "captured-menu-nonce",
            f.transactions.revision());
    assertEquals(ReasonCode.INVALID_ITEM, f.run(wrong).reason);
    assertEquals(0, f.p.loadout.weapon(1).level());
    assertEquals(19000, f.p.wallet.balance());
  }
}

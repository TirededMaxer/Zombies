package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Adopted layouts, native NBT and domain P5 machine integration. */
public class UiProjectionTest {
  final UiRenderer renderer = new UiRenderer(PROFILE);

  static LegacyPacketSender.Frame frame(PlayerSession player) {
    return new LegacyPacketSender.Frame(player.id, new UUID(44, 1), new UUID(45, 1), 1, 1);
  }

  static UiRenderer.TeamState team(ReasonCode reason) {
    Map<String, ReasonCode> reasons = new HashMap<>();
    for (String id : Arrays.asList("ammo_supply", "full_revive", "dragons_wrath"))
      reasons.put(id, reason);
    return new UiRenderer.TeamState(3, 1000, 2000, 6000, reasons);
  }

  UiRenderer.Menu menu(LegacyPacketSender.Frame f, UiContent.MenuType type, UUID nonce, long rev) {
    return renderer.menu(
        f, "en_us", type, nonce, rev, team(ReasonCode.OK), Collections.emptyList(), 2, "normal");
  }

  @Test
  public void everyWeaponLevelInBothLanguagesUsesAdoptedNameMaterialEnchantsAndActualStats() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    int count = 0;
    for (String locale : Arrays.asList("en_us", "zh_cn"))
      for (WeaponDefinition def : PROFILE.weapons.values())
        for (WeaponDefinition.Level level : def.levels) {
          WeaponInstance w = new WeaponInstance(UUID.randomUUID(), def, level.index);
          ItemView view = renderer.weapon(frame(p), locale, w);
          UiContent.Item spec = PROFILE.ui.weapon(def.id, level.index);
          if (locale.equals("zh_cn") && level.index > 0 && !def.id.equals("gold_digger"))
            assertTrue(view.name, view.name.endsWith("终极强化"));
          assertEquals(spec.material, view.material);
          assertEquals(spec.enchantments, view.enchantments);
          assertEquals(
              new TextCatalog(PROFILE).template(spec.nameKey, locale).replace('&', '\u00a7'),
              view.name);
          assertTrue(
              view.lore
                  .get(spec.descriptionKeys.isEmpty() ? 0 : spec.descriptionKeys.size() + 1)
                  .contains(UiRenderer.number(level.damage)));
          if (level.index > 0) {
            String damageLine = view.lore.get(spec.descriptionKeys.isEmpty() ? 0 : spec.descriptionKeys.size() + 1);
            assertTrue(damageLine.contains(UiRenderer.number(def.level(level.index - 1).damage)
                + " -> \u00a7a" + UiRenderer.number(level.damage)));
          }
          assertEquals(def.melee() ? 1 : w.clip(), view.amount);
          if (!def.melee()) {
            w.restoreAmmo(0, Math.min(3, level.reserveCapacity));
            ItemView empty = renderer.weapon(frame(p), locale, w);
            assertEquals(0, empty.amount);
            assertEquals(0, NativeUiItems.compound(empty).getByte("Count"));
            assertTrue(ItemView.sameIdentity(view, empty));
          }
          assertEquals(w.id, view.identity.instance);
          NBTTagCompound tag = NativeUiItems.compound(view).getCompound("tag");
          assertEquals(63, tag.getInt("HideFlags"));
          assertTrue(tag.getBoolean("Unbreakable"));
          assertEquals(w.id.toString(), tag.getString("zombies.instance"));
          assertEquals(frame(p).match.toString(), tag.getString("zombies.match"));
          assertEquals(level.index, tag.getInt("zombies.level"));
          assertEquals(def.id, tag.getString("zombies.weapon"));
          assertEquals(view.name, tag.getCompound("display").getString("Name"));
          assertEquals(view.lore.size(), tag.getCompound("display").getList("Lore", 8).size());
          assertEquals(spec.enchantments.size(), tag.getList("ench", 10).size());
          count++;
        }
    assertEquals(60, count);
  }

  @Test
  public void meleeOmitsAmmunitionAndPuncherUsesTargetsAndItsSeparateKnockbackCooldown() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    for (String id : Arrays.asList("knife", "the_puncher")) {
      ItemView v =
          renderer.weapon(
              frame(p), "en_us", new WeaponInstance(UUID.randomUUID(), PROFILE.weapon(id), 0));
      assertFalse(v.lore.toString().contains("Ammo:"));
      assertFalse(v.lore.toString().contains("Reload:"));
      if (id.equals("the_puncher")) {
        assertTrue(v.lore.contains("\u00a77• Enemies Affected: \u00a7a3"));
        assertTrue(v.lore.contains("\u00a77• Knockback Cooldown: \u00a7a5s"));
        assertTrue(
            v.lore.toString().contains("3 \u00a77")
                || v.lore.toString().contains("\u00a783 -> \u00a7a5"));
      }
    }
    ItemView pistol =
        renderer.weapon(
            frame(p), "en_us", new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("pistol"), 1));
    assertTrue(pistol.lore.contains("\u00a77• Ammo: \u00a78300 -> \u00a7a448"));
    assertTrue(pistol.lore.contains("\u00a77• Clip Ammo: \u00a7810 -> \u00a7a14"));
  }

  @Test
  public void reloadingUsesTheRealDurabilityBarWithoutChangingLoadedAmmoOrIdentity() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    WeaponInstance gun = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("pistol"), 0);
    gun.restoreAmmo(3, 17);
    assertEquals(ReasonCode.OK, gun.beginReload(100));
    ItemView start = renderer.weapon(frame(p), "en_us", gun, 100);
    ItemView middle = renderer.weapon(frame(p), "en_us", gun, 115);
    assertEquals(start.material.maximumDurability(), start.data);
    assertTrue(middle.data < start.data && middle.data > 0);
    assertFalse(start.unbreakable);
    assertEquals(3, start.amount);
    assertTrue(ItemView.sameIdentity(start, middle));
    assertTrue(gun.finishReload(130));
    ItemView end = renderer.weapon(frame(p), "en_us", gun, 130);
    assertEquals(0, end.data);
    assertTrue(end.unbreakable);
    assertEquals(10, end.amount);
    assertEquals(20, gun.clip() + gun.reserve());
  }

  @Test
  public void aliveProjectsAll36SlotsFourArmorSlotsAndExtraWeaponGateWithoutChangingLoadout() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    p.loadout.armor(true, ShopContent.ArmorQuality.IRON);
    p.loadout.armor(false, ShopContent.ArmorQuality.GOLD);
    UiRenderer.Inventory a =
        renderer.inventory(frame(p), "en_us", UiContent.InventoryState.ALIVE, p);
    assertEquals(36, a.contents.size());
    assertEquals(4, a.armor.size());
    assertNull(a.contents.get(3));
    assertEquals(UiContent.Material.INK_SACK, a.contents.get(2).material);
    assertEquals(7, a.contents.get(2).data);
    assertEquals("\u00a76Gun #2", a.contents.get(2).name);
    for (int i = 9; i < 36; i++) assertNull(a.contents.get(i));
    assertEquals(UiContent.Material.GOLD_BOOTS, a.armor.get(0).material);
    assertEquals(UiContent.Material.IRON_HELMET, a.armor.get(3).material);
    p.loadout.setPerk(0, "extra_weapon");
    UiRenderer.Inventory b =
        renderer.inventory(frame(p), "en_us", UiContent.InventoryState.ALIVE, p);
    assertEquals("\u00a76Gun #3", b.contents.get(3).name);
    assertTrue(p.loadout.hasPerk("extra_weapon"));
    assertNull(p.loadout.weapon(3));
    assertNull(a.contents.get(3)); // Earlier read view remains frozen.
    assertThrows(UnsupportedOperationException.class, () -> a.contents.clear());
  }

  @Test
  public void sevenPerksUseAdoptedIconsBlueNamesAndLifecycleAndEmptySlotsAreGrayDye() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    for (String perk : PROFILE.ui.perks.keySet()) {
      p.loadout.setPerk(0, perk);
      UiRenderer.Inventory view =
          renderer.inventory(frame(p), "zh_cn", UiContent.InventoryState.ALIVE, p);
      assertEquals(PROFILE.ui.perks.get(perk), view.contents.get(6).material);
      assertTrue(view.contents.get(6).name.startsWith("\u00a79\u00a7l"));
      assertEquals(3, view.contents.get(6).lore.size());
      assertEquals(8, view.contents.get(7).data);
      assertEquals(ItemView.Kind.PLACEHOLDER, view.contents.get(8).identity.kind);
    }
  }

  @Test
  public void downedClearsNativeProjectionOnlyAndDeadUsesExactlyFourSpectatorTools() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    p.loadout.setPerk(0, "speed");
    UiRenderer.Inventory oldNative =
        renderer.inventory(frame(p), "en_us", UiContent.InventoryState.ALIVE, p);
    WeaponInstance purchased = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 1);
    p.loadout.replaceWeapon(2, purchased);
    assertEquals(ReasonCode.OK, p.loadout.select(2));
    p.loadout.armor(true, ShopContent.ArmorQuality.IRON);
    p.loadout.armor(false, ShopContent.ArmorQuality.LEATHER);
    LifeStateMachine life = life(p);
    assertTrue(life.damage(p.id, 100, 0, 100) > 0);
    List<ItemView> corpse = renderer.corpseEquipment(frame(p), "en_us", p);
    assertEquals(5, corpse.size());
    assertEquals("rifle", corpse.get(0).weapon);
    assertEquals(1, corpse.get(0).level);
    assertEquals(purchased.id, corpse.get(0).identity.instance);
    assertEquals(UiContent.Material.LEATHER_BOOTS, corpse.get(1).material);
    assertEquals(UiContent.Material.IRON_CHESTPLATE, corpse.get(3).material);
    assertEquals(UiContent.Material.IRON_HELMET, corpse.get(4).material);
    assertNull(oldNative.armor.get(3));
    assertNotEquals(purchased.id, oldNative.contents.get(1).identity.instance);
    UiRenderer.Inventory down =
        renderer.inventory(frame(p), "en_us", UiContent.InventoryState.DOWNED, p);
    assertTrue(down.contents.stream().allMatch(Objects::isNull));
    assertTrue(down.armor.stream().allMatch(Objects::isNull));
    assertNotNull(p.loadout.weapon(1));
    assertTrue(p.loadout.hasPerk("speed"));
    life.disconnect(p.id, false);
    UiRenderer.Inventory dead =
        renderer.inventory(frame(p), "en_us", UiContent.InventoryState.DEAD_SPECTATOR, p);
    assertEquals(UiContent.Material.COMPASS, dead.contents.get(0).material);
    assertEquals(UiContent.Material.REDSTONE, dead.contents.get(4).material);
    assertEquals(UiContent.Material.PAPER, dead.contents.get(7).material);
    assertEquals(UiContent.Material.BED, dead.contents.get(8).material);
    assertEquals(4, dead.contents.stream().filter(Objects::nonNull).count());
    assertTrue(p.loadout.hasPerk("speed"));
    assertThrows(
        IllegalArgumentException.class,
        () -> renderer.inventory(frame(p), "en_us", UiContent.InventoryState.ALIVE, p));
  }

  @Test
  public void waitingBookPagesRemainNativeJsonWithExactAdoptedColorsAndPracticeNotACombatWeapon() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    UiRenderer.Inventory v =
        renderer.inventory(frame(p), "zh_cn", UiContent.InventoryState.WAITING, p);
    assertEquals(4, v.contents.stream().filter(Objects::nonNull).count());
    assertEquals(UiContent.Material.CHEST, v.contents.get(4).material);
    assertEquals(ItemView.Kind.TOOL, v.contents.get(4).identity.kind);
    ItemView book = v.contents.get(0);
    NBTTagCompound tag = NativeUiItems.compound(book).getCompound("tag");
    NBTTagList pages = tag.getList("pages", 8);
    assertEquals(2, pages.size());
    assertTrue(tag.getBoolean("resolved"));
    assertEquals(
        book.bookPages.get(0), IChatBaseComponent.ChatSerializer.a(pages.getString(0)).getText());
    assertTrue(book.bookPages.get(0).startsWith("\u00a70"));
    assertEquals("Zombies", tag.getString("author"));
    assertEquals(ItemView.Kind.PRACTICE, v.contents.get(1).identity.kind);
    assertNull(v.contents.get(1).weapon);
    assertEquals("\u00a76练习枪", v.contents.get(1).name);
  }

  @Test
  public void menuShapesCloseSlotsSelectedSpeedAndAllEmptyCellsMatchAdoptedLayout() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    LegacyPacketSender.Frame f = frame(p);
    for (UiContent.MenuType type : PROFILE.ui.menus.keySet()) {
      UiRenderer.Menu menu = menu(f, type, UUID.randomUUID(), 1);
      assertEquals(PROFILE.ui.menus.get(type).size, menu.contents.size());
      assertEquals(PROFILE.ui.menus.get(type).buttons.keySet(), menu.actions.keySet());
      for (int slot = 0; slot < menu.contents.size(); slot++)
        if (!menu.actions.containsKey(slot)) assertNull(menu.contents.get(slot));
    }
    UiRenderer.Menu settings = menu(f, UiContent.MenuType.SPECTATOR_SETTINGS, UUID.randomUUID(), 1);
    assertTrue(settings.contents.get(3).lore.contains("\u00a7aSelected"));
    assertTrue(settings.contents.get(1).lore.isEmpty());
    assertEquals(.4, settings.actions.get(7).flySpeed, 0);
  }

  @Test
  public void eachDisabledTeamReasonPreservesBaseLoreAndCostAndUsesAppropriateFooterAndName() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    for (ReasonCode reason :
        Arrays.asList(
            ReasonCode.OK,
            ReasonCode.INSUFFICIENT_GOLD,
            ReasonCode.POWER_OFF,
            ReasonCode.COOLDOWN,
            ReasonCode.NO_TARGETS,
            ReasonCode.NOT_ALIVE,
            ReasonCode.NO_SAFE_POSITION)) {
      UiRenderer.Menu m =
          renderer.menu(
              frame(p),
              "en_us",
              UiContent.MenuType.TEAM,
              UUID.randomUUID(),
              1,
              team(reason),
              Collections.emptyList(),
              1,
              "normal");
      for (int slot : new int[] {11, 13, 15}) {
        ItemView item = m.contents.get(slot);
        assertTrue(item.lore.get(0).startsWith("\u00a77"));
        assertTrue(item.lore.stream().anyMatch(x -> x.contains(slot == 15 ? "6,000" : "Cost:")));
        assertTrue(
            item.name.startsWith(reason == ReasonCode.INSUFFICIENT_GOLD ? "\u00a7c" : "\u00a7a"));
        assertTrue(
            item.lore
                .get(item.lore.size() - 1)
                .startsWith(reason == ReasonCode.OK ? "\u00a7e" : "\u00a7c"));
        assertFalse(item.lore.toString().contains("%"));
      }
      if (reason == ReasonCode.POWER_OFF)
        assertTrue(m.contents.get(11).lore.toString().contains("Team Machines"));
    }
  }

  @Test
  public void teleportKeepsRosterSeatAndTargetIdentityAndSignedSkinWithoutNameColorInjection() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    UUID target = UUID.randomUUID();
    List<ItemView.Skin.Texture> textures =
        new ArrayList<>(
            Collections.singletonList(new ItemView.Skin.Texture("existing", "signature")));
    ItemView.Skin skin = new ItemView.Skin(target, "Target", textures);
    textures.clear();
    List<UiRenderer.Teammate> roster =
        Arrays.asList(
            null,
            new UiRenderer.Teammate(target, true, "Target\u00a7cBAD", skin),
            new UiRenderer.Teammate(UUID.randomUUID(), false, "Offline", null));
    UiRenderer.Menu m =
        renderer.menu(
            frame(p), "en_us", UiContent.MenuType.TELEPORT, UUID.randomUUID(), 1, null, roster, 1, "normal");
    assertNull(m.contents.get(10));
    assertNull(m.contents.get(14));
    assertEquals(target, m.actions.get(12).target);
    assertTrue(m.contents.get(12).name.startsWith("\u00a7aTargetBAD"));
    assertFalse(m.contents.get(12).name.contains("\u00a7c"));
    NBTTagCompound skull =
        NativeUiItems.compound(m.contents.get(12)).getCompound("tag").getCompound("SkullOwner");
    assertEquals(target.toString(), skull.getString("Id"));
    assertEquals(
        "signature",
        skull.getCompound("Properties").getList("textures", 10).get(0).getString("Signature"));
  }

  @Test
  public void registryRejectsStaleNonceFrameRevisionBottomSlotsAndLateOldCloseAndNonceReuse() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    LegacyPacketSender.Frame f = frame(p);
    AtomicLong seq = new AtomicLong();
    UiMenuSessions registry = new UiMenuSessions(x -> x.equals(f), seq::incrementAndGet);
    UiRenderer.Menu first = menu(f, UiContent.MenuType.TEAM, UUID.randomUUID(), 1);
    registry.open(first);
    assertFalse(registry.click(f, UUID.randomUUID(), 1, 11).isPresent());
    assertFalse(registry.click(f, first.nonce, 2, 11).isPresent());
    assertFalse(registry.click(f, first.nonce, 1, 27).isPresent());
    assertFalse(registry.click(f, first.nonce, 1, 0).isPresent());
    LegacyPacketSender.Frame wrong =
        new LegacyPacketSender.Frame(f.viewer, f.world, f.match, 2, f.generation);
    assertFalse(registry.click(wrong, first.nonce, 1, 11).isPresent());
    UiMenuSessions.Intent intent = registry.click(f, first.nonce, 1, 11).get();
    assertEquals(1, intent.sequence);
    UiRenderer.Menu next = menu(f, UiContent.MenuType.TEAM, UUID.randomUUID(), 1);
    registry.open(next);
    assertFalse(registry.close(f, first.nonce));
    assertTrue(registry.current(next));
    registry.close(f, next.nonce);
    assertThrows(IllegalArgumentException.class, () -> registry.open(first));
  }

  @Test
  public void
      registryRefreshInvalidatesOldRenderedClicksButPreservesAlreadyCapturedPurchaseQuote() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    LegacyPacketSender.Frame f = frame(p);
    AtomicLong seq = new AtomicLong();
    UiMenuSessions registry = new UiMenuSessions(x -> true, seq::incrementAndGet);
    UiRenderer.Menu m = menu(f, UiContent.MenuType.TEAM, UUID.randomUUID(), 1);
    registry.open(m);
    UiMenuSessions.Intent old = registry.click(f, m.nonce, 1, 15).get();
    UiRenderer.Menu update = menu(f, UiContent.MenuType.TEAM, m.nonce, 2);
    assertTrue(registry.refresh(update));
    assertFalse(registry.click(f, m.nonce, 1, 15).isPresent());
    assertEquals(3, old.action.quotedWrathPurchases);
    assertTrue(registry.matchesOpen(old.menu.frame, old.menu.nonce));
    assertFalse(registry.current(old.menu));
    registry.disconnected(f.viewer, 99);
    assertTrue(registry.current(update));
    registry.disconnected(f.viewer, 1);
    assertFalse(registry.current(update));
  }

  @Test
  public void nativeCompoundsAndReadViewsRemainIndependentOfLaterUpgradeAndNbtChanges() {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    WeaponInstance w = p.loadout.weapon(1);
    ItemView old = renderer.weapon(frame(p), "en_us", w);
    NBTTagCompound a = NativeUiItems.compound(old);
    a.getCompound("tag").getCompound("display").setString("Name", "changed");
    w.upgrade();
    assertEquals(0, old.level);
    assertTrue(
        NativeUiItems.compound(old)
            .getCompound("tag")
            .getCompound("display")
            .getString("Name")
            .endsWith("Pistol"));
    assertEquals(1, renderer.weapon(frame(p), "en_us", w).level);
    assertThrows(UnsupportedOperationException.class, () -> old.lore.add("mutable"));
  }

  @Test
  public void rendererAndMenuRegistryRejectWorkerUseAndForeignPlayerFrame() throws Exception {
    PlayerSession p = player(1, new Vec3(0, 65, 0));
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                renderer.inventory(frame(p), "en_us", UiContent.InventoryState.ALIVE, p);
              } catch (Throwable t) {
                error.set(t);
              }
            });
    worker.start();
    worker.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            renderer.inventory(
                frame(player(2, new Vec3(0, 65, 0))), "en_us", UiContent.InventoryState.ALIVE, p));
  }

  @Test
  public void actualTeamQuoteAndMenuClickBuyOnlyThroughRealP5AndRemainOpenOnSuccess() {
    TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1);
    PlayerSession p = f.buyer();
    p.loadout.weapon(1).restoreAmmo(1, 1);
    LegacyPacketSender.Frame frame =
        new LegacyPacketSender.Frame(p.id, new UUID(44, 1), f.loop.matchId(), 1, 1);
    UiMenuSessions registry =
        new UiMenuSessions(x -> f.loop.currentConnection(x.viewer, x.connection), () -> ++f.input);
    List<TransactionService.Receipt> receipts = new ArrayList<>();
    TeamMenuActions controller =
        new TeamMenuActions(f.loop, f.economy.machine(), registry, receipts::add);
    UUID nonce = UUID.randomUUID();
    long balance = p.wallet.balance(),
        revision = f.transactions.revision(),
        generation = p.loadout.weapon(1).generation();
    UiRenderer.TeamState quote = controller.quote(frame, nonce);
    assertEquals(ReasonCode.OK, quote.reasons.get("ammo_supply"));
    assertEquals(ReasonCode.NO_TARGETS, quote.reasons.get("full_revive"));
    assertEquals(balance, p.wallet.balance());
    assertEquals(revision, f.transactions.revision());
    assertEquals(generation, p.loadout.weapon(1).generation());
    UiRenderer.Menu menu =
        renderer.menu(
            frame, "en_us", UiContent.MenuType.TEAM, nonce, 1, quote, Collections.emptyList(), 1, "normal");
    registry.open(menu);
    UiMenuSessions.Intent click = registry.click(frame, nonce, 1, 11).get();
    assertTrue(controller.submit(click));
    assertEquals(1, p.loadout.weapon(1).clip());
    f.loop.tick();
    assertEquals(1, receipts.size());
    assertEquals(ReasonCode.OK, receipts.get(0).reason);
    assertEquals(balance - 1000, p.wallet.balance());
    assertTrue(p.loadout.weapon(1).full());
    assertTrue(registry.current(menu));
    assertTrue(f.faults.toString(), f.faults.isEmpty());
  }

  @Test
  public void closingAfterQueueingTeamPurchasePreventsPaymentAndReplacedWrathQuoteIsRejected() {
    TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1);
    f.to(205);
    PlayerSession p = f.buyer();
    LegacyPacketSender.Frame frame =
        new LegacyPacketSender.Frame(p.id, new UUID(44, 1), f.loop.matchId(), 1, 1);
    UiMenuSessions registry = new UiMenuSessions(x -> true, () -> ++f.input);
    List<TransactionService.Receipt> receipts = new ArrayList<>();
    TeamMenuActions controller =
        new TeamMenuActions(f.loop, f.economy.machine(), registry, receipts::add);
    UUID nonce = UUID.randomUUID();
    UiRenderer.Menu m =
        renderer.menu(
            frame,
            "en_us",
            UiContent.MenuType.TEAM,
            nonce,
            1,
            controller.quote(frame, nonce),
            Collections.emptyList(),
            1,
            "normal");
    registry.open(m);
    UiMenuSessions.Intent canceled = registry.click(frame, nonce, 1, 15).get();
    long balance = p.wallet.balance();
    assertTrue(controller.submit(canceled));
    registry.close(frame, nonce);
    f.loop.tick();
    assertTrue(receipts.isEmpty());
    assertEquals(balance, p.wallet.balance());
    nonce = UUID.randomUUID();
    m =
        renderer.menu(
            frame,
            "en_us",
            UiContent.MenuType.TEAM,
            nonce,
            1,
            controller.quote(frame, nonce),
            Collections.emptyList(),
            1,
            "normal");
    registry.open(m);
    UiMenuSessions.Intent stale = registry.click(frame, nonce, 1, 15).get();
    assertTrue(controller.submit(stale));
    f.loop.tick();
    assertEquals(ReasonCode.OK, receipts.get(0).reason);
    f.to(f.economy.machine().readyTick());
    assertFalse(controller.submit(stale)); // Same input identity cannot pay twice.
    assertEquals(1, receipts.size());
    assertEquals(balance - 3000, p.wallet.balance());
    UiMenuSessions.Intent another = registry.click(frame, nonce, 1, 15).get();
    assertTrue(controller.submit(another));
    f.loop.tick();
    assertEquals(ReasonCode.STALE_VIEW, receipts.get(1).reason);
    assertEquals(balance - 3000, p.wallet.balance());
  }
}

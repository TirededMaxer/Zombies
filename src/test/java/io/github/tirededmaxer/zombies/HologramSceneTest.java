package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Actual arena/domain state and native glyph/NBT data; icons' native registry is compiled only. */
public class HologramSceneTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;

  private static final class Fixture implements ArenaHologramScene.Port {
    final TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(2);
    final DoorService doors = new DoorService(P.spatial, f.world, f.regions, f.transactions);
    final HologramRenderer renderer = new HologramRenderer(P);
    final LegacyPacketSender.Frame frame =
        new LegacyPacketSender.Frame(f.buyer().id, new UUID(44, 1), f.loop.matchId(), 1, 1);
    final ArenaHologramScene scene = new ArenaHologramScene(f.loop, f.economy, doors, this);
    final Map<LegacyViewerResources.Key, HologramRenderer.Model> shown = new LinkedHashMap<>();
    final List<LegacyViewerResources.Key> removed = new ArrayList<>(),
        attempted = new ArrayList<>();
    final List<Throwable> faults = new ArrayList<>();
    Vec3 feet = P.holograms.entries.get("weapon_1").anchor;
    String locale = "en_us";
    boolean allow = true, admit = true, removal = true;

    Fixture() {
      for (SpatialDefinition.Door door : P.spatial.doors.values())
        for (LegacyBlockState block : door.closed) f.world.put(block);
      scene.attach(frame);
      f.statusPublish = () -> scene.publish();
    }

    List<HologramRenderer.Model> render(String id, boolean power, long tick) {
      return renderer.render(
          frame,
          locale,
          f.buyer(),
          feet,
          f.regions,
          doors,
          power,
          f.economy.chest().renderView(),
          TextCatalog.Value.plain("Roller"),
          tick);
    }

    List<HologramRenderer.Model> at(String id, boolean power, long tick) {
      feet = P.holograms.entries.get(id).anchor;
      List<HologramRenderer.Model> values = new ArrayList<>();
      for (HologramRenderer.Model m : render(id, power, tick))
        if (id.equals(m.interaction) || (id + "#claim").equals(m.interaction)) values.add(m);
      return values;
    }

    String lines(List<HologramRenderer.Model> models) {
      StringBuilder b = new StringBuilder();
      for (HologramRenderer.Model m : models) if (m.icon == null) b.append(m.text).append('\n');
      return b.toString();
    }

    ChestController.Transaction openChest() {
      ChestController c = f.economy.chest();
      f.buyer().move(c.site().stand);
      ChestController.Request r =
          new ChestController.Request(
              UUID.randomUUID(),
              f.loop.matchId(),
              f.buyer().id,
              1,
              c.site().id,
              c.generation(),
              ChestController.Action.OPEN,
              null);
      TransactionService.Receipt[] receipt = {null};
      f.submit(f.buyer(), () -> receipt[0] = f.economy.chest(r));
      f.loop.tick();
      assertTrue(receipt[0].accepted());
      return c.transaction();
    }

    @Override
    public boolean current(LegacyPacketSender.Frame frame) {
      return this.frame.equals(frame) && allow;
    }

    @Override
    public String locale(LegacyPacketSender.Frame frame) {
      return locale;
    }

    @Override
    public Vec3 feet(LegacyPacketSender.Frame frame) {
      return feet;
    }

    @Override
    public TextCatalog.Value name(UUID actor) {
      return TextCatalog.Value.plain("Roller");
    }

    @Override
    public boolean put(
        LegacyPacketSender.Frame frame,
        LegacyViewerResources.Key key,
        long revision,
        HologramRenderer.Model model) {
      assertEquals(this.frame, frame);
      attempted.add(key);
      // Native text views and full icon compound are executed independently of Bukkit item
      // registry.
      if (model.icon == null) model.nativeView(null);
      else
        assertEquals(
            model.icon.material.nativeId, NativeUiItems.compound(model.icon).getString("id"));
      if (!admit) return false;
      shown.put(key, model);
      return true;
    }

    @Override
    public boolean remove(LegacyPacketSender.Frame frame, LegacyViewerResources.Key key) {
      assertEquals(this.frame, frame);
      if (!removal) return false;
      shown.remove(key);
      removed.add(key);
      return true;
    }

    @Override
    public void failed(LegacyPacketSender.Frame frame, Throwable error) {
      faults.add(error);
    }
  }

  @Test
  public void all32AnchorsCompileAndAllEnabledNonChestLabelsRenderBothLocales() {
    Fixture x = new Fixture();
    assertEquals(32, P.holograms.entries.size());
    for (String locale : Arrays.asList("en_us", "zh_cn")) {
      x.locale = locale;
      for (HologramContent.Entry e : P.holograms.entries.values()) {
        if (e.kind == HologramContent.Kind.CHEST && !e.id.equals(x.f.economy.chest().site().id))
          continue;
        List<HologramRenderer.Model> models = x.at(e.id, true, 15);
        assertFalse(e.id, models.isEmpty());
        Vec3 label = models.get(0).at;
        if (e.kind == HologramContent.Kind.DOOR) {
          assertEquals(e.anchor.y, label.y, 0);
          for (io.github.tirededmaxer.zombies.world.LegacyBlockState block :
              P.spatial.doors.get(e.id).closed) {
            BlockPos p = block.position;
            assertTrue(
                e.id + " text must be outside the shutter",
                label.x < p.x || label.x > p.x + 1 || label.z < p.z || label.z > p.z + 1);
          }
        } else assertEquals(e.kind == HologramContent.Kind.CHEST
            ? e.anchor.add(new Vec3(0,e.idleYOffset,0)).add(e.idleHorizontalOffset) : e.anchor, label);
        for (HologramRenderer.Model m : models) {
          assertFalse(m.text.contains("%"));
          if (m.role.equals("map_armor")) {
            ShopContent.Product product = P.shops.products.get(e.id);
            assertNull(m.icon);
            assertNull(m.equipment.get(0));
            assertEquals(2, m.equipment.stream().filter(Objects::nonNull).count());
            for (int slot = 1; slot <= 4; slot++)
              assertEquals(product.upper == (slot >= 3), m.equipment.get(slot) != null);
            SpatialDefinition.Interaction panel = P.spatial.interactions.get(e.id);
            double panelY = (panel.clickBlocks.stream().mapToInt(b -> b.y).min().getAsInt()
                + panel.clickBlocks.stream().mapToInt(b -> b.y).max().getAsInt() + 1) / 2D;
            assertEquals(panelY, e.iconAnchor.y, 1e-9);
            assertEquals(panelY, m.at.y + .9875 / 2, 1e-9);
            Vec3 buyer = P.spatial.interactions.get(e.id).stand.subtract(m.at);
            double angle = Math.toRadians(m.yaw);
            assertTrue(e.id + " mannequin must face away from the wall toward the buyer",
                -Math.sin(angle) * buyer.x + Math.cos(angle) * buyer.z > 0);
          }
          if (m.icon == null) m.nativeView(null);
          else assertEquals(e.icon, m.icon.material);
        }
      }
    }
    assertThrows(UnsupportedOperationException.class, () -> P.holograms.entries.clear());
  }

  @Test
  public void weaponOwnershipUsesActualUpgradedNameAndRefillCostAndExactLineSpacing() {
    Fixture x = new Fixture();
    List<HologramRenderer.Model> before = x.at("weapon_1", false, 0);
    assertTrue(x.lines(before).contains("700"));
    x.f
        .buyer()
        .loadout
        .replaceWeapon(2, new WeaponInstance(new UUID(12, 1), P.weapon("sniper"), 1));
    List<HologramRenderer.Model> after = x.at("weapon_1", false, 0);
    assertTrue(x.lines(after).contains("200"));
    assertTrue(x.lines(after).contains("Ammo"));
    assertEquals(after.get(0).at.y - .25, after.get(1).at.y, 0);
    assertTrue(x.lines(after).contains("Sniper"));
  }

  @Test
  public void powerAndOwnedPerkStatesHaveAdoptedColorsAndLocaleNames() {
    Fixture x = new Fixture();
    String off = x.lines(x.at("perk_2", false, 0));
    String on = x.lines(x.at("perk_2", true, 0));
    assertNotEquals(off, on);
    x.f.buyer().loadout.setPerk(0, "speed");
    String owned = x.lines(x.at("perk_2", true, 0));
    assertTrue(owned.contains("§aACTIVE"));
    x.locale = "zh_cn";
    assertTrue(x.lines(x.at("perk_2", true, 0)).contains("速度"));
    assertNotEquals(
        x.lines(x.at("power_switch", false, 0)), x.lines(x.at("power_switch", true, 0)));
    assertNotEquals(
        x.lines(x.at("ultimate_machine", false, 0)), x.lines(x.at("ultimate_machine", true, 0)));
  }

  @Test
  public void iconIndependentAnchorAndFiveTickDeterministicPoseUseNoGameRandom() {
    Fixture x = new Fixture();
    HologramContent.Entry entry = P.holograms.entries.get("weapon_1");
    HologramRenderer.Model a =
        x.at("weapon_1", false, 15).stream().filter(m -> m.icon != null).findFirst().get();
    HologramRenderer.Model b =
        x.at("weapon_1", false, 19).stream().filter(m -> m.icon != null).findFirst().get();
    assertEquals(entry.iconAnchor.y + .08, a.at.y + 1, 1e-9);
    assertEquals(45, a.yaw, 0);
    assertEquals(a.at, b.at);
    assertEquals(a.yaw, b.yaw, 0);
    HologramRenderer.Model full =
        x.at("weapon_1", false, 60).stream().filter(m -> m.icon != null).findFirst().get();
    assertEquals(entry.iconAnchor.y, full.at.y + 1, 1e-9);
    x.feet = entry.iconAnchor.add(new Vec3(0, -32, 0));
    List<HologramRenderer.Model> independent = x.render("weapon_1", false, 0);
    assertTrue(
        independent.stream().anyMatch(m -> m.interaction.equals(entry.id) && m.icon != null));
    assertFalse(
        independent.stream().anyMatch(m -> m.interaction.equals(entry.id) && m.icon == null));
  }

  @Test
  public void doorBothOpenRegionsShowsFreePhysicalOpeningAndOpenedDoorIsHidden() {
    Fixture x = new Fixture();
    List<HologramRenderer.Model> before = x.at("door_1", false, 0);
    assertTrue(x.lines(before).contains("0"));
    SpatialDefinition.Door door = P.spatial.doors.get("door_1");
    Vec3 stand = null;
    for (SpatialDefinition.Region r : P.spatial.regions.values())
      if (door.regions.contains(r.id))
        for (BlockPos p : r.floorCells) {
          Vec3 q = new Vec3(p.x + .5, p.y, p.z + .5);
          if (q.distanceSquared(door.anchor) <= 9 && r.id.equals(x.f.regions.regionAt(q))) {
            stand = q;
            break;
          }
        }
    assertNotNull(stand);
    x.f.buyer().move(stand);
    assertTrue(x.doors.open(UUID.randomUUID(), x.f.buyer(), door.id, true).accepted());
    assertTrue(x.at(door.id, false, 0).isEmpty());
  }

  @Test
  public void chestRollingSnapshotUsesOnlyLastVisualAndAwardRevealsAtBoundary() {
    Fixture x = new Fixture();
    ChestController.Transaction tx = x.openChest();
    ChestController c = x.f.economy.chest();
    ChestController.RenderView rolling = c.renderView();
    assertEquals(ChestController.Stage.ROLLING, rolling.stage);
    assertEquals(
        x.f.chestEvents.values().stream()
            .filter(e -> e.kind.equals("ChestRollFrame"))
            .reduce((a, b) -> b)
            .get()
            .displayWeapon,
        rolling.displayWeapon);
    x.feet = P.holograms.entries.get(c.site().id).anchor;
    assertTrue(
        x.lines(x.render(c.site().id, false, x.f.loop.clock().simulationTick()))
            .contains("Roller"));
    x.f.to(tx.award);
    x.f.loop.tick();
    assertEquals(ChestController.Stage.CLAIMABLE, c.renderView().stage);
    assertEquals(tx.prize, c.renderView().displayWeapon);
    List<HologramRenderer.Model> rendered = x.at(c.site().id, false, x.f.loop.clock().simulationTick());
    HologramRenderer.Model prize = rendered.stream().filter(m -> m.role.equals("chest_prize")).findFirst().get();
    assertEquals(P.ui.weapon(tx.prize, P.chest.awardLevel).material, prize.icon.material);
    double angle = Math.toRadians(prize.yaw);
    assertEquals(c.site().center.x,
        prize.at.x - .1875 * Math.cos(angle) - .25 * Math.sin(angle), 1e-9);
    assertEquals(c.site().center.z,
        prize.at.z - .1875 * Math.sin(angle) + .25 * Math.cos(angle), 1e-9);
    assertEquals(c.site().id + "#claim", prize.interaction);
    assertTrue(Math.abs(prize.at.y - c.site().block.y - .45) <= .041);
    assertEquals(1, rendered.stream().filter(m -> m.role.equals("chest_prize")).count());
    String lines = x.lines(x.at(c.site().id, false, x.f.loop.clock().simulationTick()));
    assertTrue(lines.contains("RIGHT-CLICK TO CLAIM"));
    assertNotEquals(rolling.stage, c.renderView().stage);
    assertEquals(ChestController.Stage.ROLLING, rolling.stage);
  }

  @Test
  public void inactiveChestSitesAreHiddenAndMigrationDoesNotKeepOldLabels() {
    Fixture x = new Fixture();
    ChestController c = x.f.economy.chest();
    String initial = c.site().id;
    for (String id : P.spatial.chestSites.keySet())
      if (!id.equals(initial)) assertTrue(x.at(id, false, 0).isEmpty());
    x.f.autoUntilRound = 2;
    while (c.generation() == 0) x.f.loop.tick();
    assertNotEquals(initial, c.site().id);
    assertTrue(x.at(initial, false, x.f.loop.clock().simulationTick()).isEmpty());
    assertFalse(x.at(c.site().id, false, x.f.loop.clock().simulationTick()).isEmpty());
  }

  @Test
  public void realP10SceneRetiresOutOfRangeAndReentersWithNewDisplayGenerations() {
    Fixture x = new Fixture();
    x.f.loop.tick();
    assertFalse(x.shown.isEmpty());
    long generation = x.shown.keySet().stream().mapToLong(k -> k.generation).max().getAsLong();
    x.feet = new Vec3(2000, 64, 2000);
    x.f.loop.tick();
    assertTrue(x.shown.isEmpty());
    assertFalse(x.removed.isEmpty());
    x.feet = P.holograms.entries.get("weapon_1").anchor;
    x.f.loop.tick();
    assertFalse(x.shown.isEmpty());
    assertTrue(x.shown.keySet().stream().allMatch(k -> k.generation > generation));
    assertTrue(x.faults.isEmpty());
  }

  @Test
  public void pendingRetirementCannotResurrectOwnerWhenViewerReenters() {
    Fixture x = new Fixture();
    x.f.loop.tick();
    Set<LegacyViewerResources.Key> old = new HashSet<>(x.shown.keySet());
    x.removal = false;
    x.feet = new Vec3(2000, 64, 2000);
    x.f.loop.tick();
    x.feet = P.holograms.entries.get("weapon_1").anchor;
    x.f.loop.tick();
    assertEquals(old, x.shown.keySet());
    x.removal = true;
    x.f.loop.tick();
    assertFalse(x.shown.isEmpty());
    assertTrue(Collections.disjoint(old, x.shown.keySet()));
  }

  @Test
  public void lostScopeAndTerminalRetireOnlyThisScenesModels() {
    Fixture x = new Fixture();
    x.f.loop.tick();
    x.allow = false;
    x.f.loop.tick();
    assertTrue(x.shown.isEmpty());
    assertTrue(x.scene.detach(x.frame));
    Fixture end = new Fixture();
    end.f.loop.tick();
    end.f.loop.flow().abort(end.f.loop.clock().serviceTick(), end.f.loop.clock().simulationTick());
    end.f.loop.tick();
    assertTrue(end.shown.isEmpty());
  }

  @Test
  public void publishOutsideP10IsRejectedWithoutProjection() {
    Fixture x = new Fixture();
    assertThrows(IllegalArgumentException.class, () -> x.scene.publish());
    assertTrue(x.shown.isEmpty());
  }

  @Test
  public void allArmorPairsUseOwnedOrHigherQualityStateWithoutMutatingLoadout() {
    for (int i = 1; i <= 5; i++) {
      Fixture x = new Fixture();
      String id = "armor_" + i;
      ShopContent.Product product = P.shops.products.get(id);
      String unowned = x.lines(x.at(id, false, 0));
      x.f.buyer().loadout.armor(product.upper, product.armor);
      String owned = x.lines(x.at(id, false, 0));
      assertNotEquals(unowned, owned);
      assertTrue(owned.contains("§6UNLOCKED"));
      x.f.buyer().loadout.armor(product.upper, ShopContent.ArmorQuality.IRON);
      assertTrue(x.lines(x.at(id, false, 0)).contains("§6UNLOCKED"));
      assertEquals(ShopContent.ArmorQuality.IRON, x.f.buyer().loadout.armor(product.upper));
    }
  }

  @Test
  public void unopenedRegionsHideTheirShopsAndChestWithoutHidingAlleyPerk() {
    Fixture x = new Fixture();
    RegionGraph initial = new RegionGraph(P.spatial, x.f.world);
    DoorService doors = new DoorService(P.spatial, x.f.world, initial, x.f.transactions);
    for (String id : Arrays.asList("weapon_1", "chest_hotel", "perk_7")) {
      Vec3 feet = P.holograms.entries.get(id).anchor;
      List<HologramRenderer.Model> models =
          x.renderer.render(
              x.frame,
              "en_us",
              x.f.buyer(),
              feet,
              initial,
              doors,
              false,
              x.f.economy.chest().renderView(),
              TextCatalog.Value.plain(""),
              0);
      assertEquals(id.equals("perk_7"), models.stream().anyMatch(m -> m.interaction.equals(id)));
    }
  }
}

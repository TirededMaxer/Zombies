package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Complete actual candidate inputs; compilation is not native/client game acceptance. */
public class PrisonProfileCompileTest {
  @Test public void inactivePrisonChestReportsTheLocalizedActiveRegion() {
    ProfileSnapshot p=compile();TextCatalog text=new TextCatalog(p);
    for (String locale : Arrays.asList("en_us", "zh_cn")) {
      for (SpatialDefinition.ChestSite site : p.chest.sites.values()) {
        SpatialDefinition.Region region=p.spatial.regions.get(site.region);
        String area=locale.equals("zh_cn") ? region.zhName : region.enName;
        Map<String,TextCatalog.Value> values=new HashMap<>();
        values.put("prefix",TextCatalog.Value.styled(""));
        values.put("area",TextCatalog.Value.plain(area));
        String message=text.render("WeaponsChest/NotActive",locale,values);
        assertTrue(message,message.contains(area));
        assertFalse(message,message.contains("%"));
      }
    }
  }
  @Test public void powerInstructionsPointToPrisonPowerRoom() {
    ProfileSnapshot p=compile();TextCatalog text=new TextCatalog(p);
    for(String locale:Arrays.asList("en_us","zh_cn")) {
      for(String key:new String[]{"Shop/Perks/RequiresPower","UltimateMachine/RequiresPower","TeamMachine/RequiresPower"}) {
        String instruction=text.render(key,locale,Collections.singletonMap("prefix",TextCatalog.Value.styled("&a[Zombies] ")));
        assertTrue(instruction,instruction.contains(locale.equals("en_us")?"The Deep":"深渊"));
        assertFalse(instruction,instruction.contains("Power Station")||instruction.contains("发电站"));
      }
    }
  }
  @Test public void equippedHealthPerkDescribesPrisonIncrementAndTierLimit() {
    ProfileSnapshot p=compile();UiRenderer ui=new UiRenderer(p);
    PlayerSession player=DomainFixtures.player(1,p.spatial.playerSpawns.get(0).feet,p);
    player.loadout.setPerk(0,"extra_health");
    Frame frame=new Frame(player.id,new UUID(81,2),new UUID(82,2),1,1);
    for(String locale:Arrays.asList("en_us","zh_cn")) {
      UiRenderer.Inventory inventory=ui.inventory(frame,locale,UiContent.InventoryState.ALIVE,player);
      ItemView health=inventory.contents.get(6);
      String lore=health.lore.get(0);assertTrue(lore,lore.contains("4")&&lore.contains("7"));assertFalse(lore,lore.contains("10"));
    }
  }
  @Test public void everyCommittedBossAndAttackerNameRendersInBothLanguagesAcrossAllMaps() {
    ProfileSnapshot blood=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader())).compile("profiles/bad_blood_v1/profile-manifest.json");
    for(ProfileSnapshot p:new ProfileSnapshot[]{DomainFixtures.PROFILE,blood,compile()}){
      TextCatalog text=new TextCatalog(p);
      for(String family:p.mobs.keySet())for(String locale:Arrays.asList("en_us","zh_cn")){
        String value=text.render(TextCatalog.mobNameKey(family),locale,Collections.emptyMap());
        assertFalse(p.id+"/"+family,value.trim().isEmpty());assertFalse(value,value.contains("%"));
      }
    }
  }
  static ProfileSnapshot compile() {
    return new DefinitionCompiler(DefinitionSource.classpath(PrisonProfileCompileTest.class.getClassLoader()))
        .compile("profiles/prison_v1/profile-manifest.json");
  }
  @Test public void completeIndependentPrisonProfileCompilesAllMapsSystemsAndDifficultyQuotas() {
    ProfileSnapshot p=compile();assertEquals("prison_v1",p.id);assertEquals(15,p.weapons.size());assertEquals(3,p.skills.size());
    assertEquals(35,p.mobs.size());assertEquals(46,p.mobAppearances.size());assertEquals(22,p.spatial.regions.size());assertEquals(25,p.spatial.doors.size());assertEquals(62,p.spatial.windows.size());
    assertEquals(31,p.shops.products.size());assertNotNull(p.prisonBuildables);assertNotNull(p.prisonWorkbenches);assertNotNull(p.prisonCrafting);assertNotNull(p.prisonParts);
    assertEquals(96,p.archiveModels.models.size());
    assertNotNull(p.prisonBoiler);assertNotNull(p.prisonEscape);assertNotNull(p.prisonWarden);assertNotNull(p.prisonTurret);
    assertEquals(6,p.prisonTeleporters.pads.size());
    assertNotNull(p.weapon("black_hole_gun").blackHole);assertEquals(6,p.chest.pool.size());assertEquals(2,p.chest.skillPrizes.size());
    assertEquals(6, p.chest.initialSites.size());
    assertFalse(p.chest.initialSites.contains("chest_cell_block"));
    assertTrue(p.chest.sites.containsKey("chest_cell_block"));
    SpatialDefinition.ChestSite cellChest=p.chest.sites.get("chest_cell_block");
    assertEquals(93.5,cellChest.center.x,1e-9);
    assertEquals(6,cellChest.center.z,1e-9);
    assertEquals(4,cellChest.blocks.get(0).data);
    SpatialDefinition.ChestSite stockageChest=p.chest.sites.get("chest_stockage");
    assertNotNull(stockageChest);
    assertEquals(98.5,stockageChest.center.x,1e-9);
    assertEquals(-18,stockageChest.center.z,1e-9);
    assertEquals(5,stockageChest.blocks.get(0).data);
    for (String site : p.chest.initialSites) {
      assertNotEquals("cell_block", p.chest.sites.get(site).region);
    }
    int mode=0;for(String difficulty:new String[]{"normal","hard","rip"}) {
      assertEquals(30,p.rounds.get(difficulty).size());assertEquals(new int[]{1220,1343,1583}[mode++],p.rounds.get(difficulty).stream().mapToInt(r->r.scheduledCount).sum());
    }
    assertFalse(p.spatial.regions.containsKey("alley"));assertFalse(p.spatial.regions.containsKey("mansion"));
    for (SpatialDefinition.ChestSite site : p.spatial.chestSites.values()) {
      HologramContent.Entry display = p.holograms.entries.get(site.id);
      double blockY = site.blocks.stream().mapToDouble(block -> block.position.y).average().getAsDouble();
      assertEquals(site.id, blockY + 2.1, display.anchor.y, 1e-9);
      assertEquals(site.id, -.6, display.idleYOffset, 0);
    }
    for (SpatialDefinition.Interaction point : p.spatial.interactions.values()) {
      if (Arrays.asList("weapon", "armor", "skill").contains(point.kind)) {
        HologramContent.Entry display = p.holograms.entries.get(point.id);
        assertTrue(point.id, display.anchor.y <= point.stand.y + .85 + 1e-9);
        if (point.id.contains("helmet")) {
          assertEquals(point.id, .95, display.iconAnchor.y - display.anchor.y, 1e-9);
        }
        if (point.kind.equals("skill")) {
          assertEquals(point.id, .25, display.iconAnchor.y - display.anchor.y, 1e-9);
        }
      }
    }
  }
  @Test public void allWeaponsSkillsAndShopLabelsRenderFromTheSameCompleteSnapshotInBothLanguages() {
    ProfileSnapshot p=compile();UiRenderer ui=new UiRenderer(p);TextCatalog text=new TextCatalog(p);
    PlayerSession player=DomainFixtures.player(1,p.spatial.playerSpawns.get(0).feet,p);Frame frame=new Frame(player.id,new UUID(81,1),new UUID(82,1),1,1);
    for(String locale:Arrays.asList("en_us","zh_cn")) {
      for(WeaponDefinition weapon:p.weapons.values())for(int level=0;level<weapon.levels.size();level++) {
        ItemView item=ui.weapon(frame,locale,new WeaponInstance(UUID.randomUUID(),weapon,level));assertFalse(item.name.isEmpty());assertFalse(item.name.contains("%"));
      }
      for(SkillDefinition skill:p.skills.values()) {
        ItemView item=ui.skill(frame,locale,new SkillInstance(UUID.randomUUID(),skill),0);assertFalse(item.name.isEmpty());
        if (locale.equals("zh_cn"))
          assertFalse(item.name, item.name.replaceAll("§.", "").matches(".*[A-Za-z].*"));
        assertFalse(item.lore.isEmpty());for(String line:item.lore)assertFalse(line.trim().isEmpty());
      }
      assertFalse(text.render("legacy/Perks/MegaCriticalBullets/DisplayName",locale,Collections.emptyMap()).isEmpty());
    }
    TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,91,p);
    for(String region:p.spatial.regions.keySet())f.regions.unlock(region);
    HologramRenderer labels=new HologramRenderer(p);DoorService doors=new DoorService(p.spatial,f.world,f.regions,f.transactions);
    for(String locale:Arrays.asList("en_us","zh_cn"))for(ShopContent.Product product:p.shops.products.values()) {
      List<HologramRenderer.Model> models=labels.render(frame,locale,player,product.center,f.regions,doors,true,
          f.economy.chest().renderView(),TextCatalog.Value.plain("Player"),0);
      assertTrue(product.id,models.stream().anyMatch(m->product.id.equals(m.interaction)&&m.role.equals("map_text")&&!m.text.isEmpty()));
      for(HologramRenderer.Model m:models)assertFalse(m.text,m.text.contains("%"));
      if (locale.equals("zh_cn") && product.kind == ShopContent.Kind.ARMOR) {
        for (HologramRenderer.Model model : models)
          if (product.id.equals(model.interaction) && model.role.equals("map_text"))
            assertFalse(model.text, model.text.replaceAll("§.", "").matches(".*[A-Za-z].*"));
      }
    }
    for(String locale:Arrays.asList("en_us","zh_cn"))for(PrisonTeleporterContent.Pad pad:p.prisonTeleporters.pads.values())
      for(boolean power:new boolean[]{false,true}) {
        List<HologramRenderer.Model> models=labels.render(frame,locale,player,pad.landing,f.regions,doors,power,
            f.economy.chest().renderView(),TextCatalog.Value.plain("Player"),0);
        assertEquals(2,models.stream().filter(m->pad.id.equals(m.interaction)&&m.role.equals("map_text")&&!m.text.isEmpty()).count());
      }
  }
}

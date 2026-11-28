package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.Test;

/** Actual shared renderer with Bad Blood's products, languages, ownership and chest lifecycle. */
public class BadBloodHologramStatesTest {
  private final ProfileSnapshot p = new DefinitionCompiler(DefinitionSource.classpath(
      getClass().getClassLoader())).compile("profiles/bad_blood_v1/profile-manifest.json");
  private final TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1,71,p);
  private final HologramRenderer renderer = new HologramRenderer(p);
  private final DoorService doors = new DoorService(p.spatial,f.world,f.regions,f.transactions);
  private final Frame frame = new Frame(f.buyer().id,UUID.randomUUID(),f.loop.matchId(),1,1);

  @Test public void everyPerkIconSharesTextHorizontalCenterInBothMaps() {
    for (ProfileSnapshot profile:Arrays.asList(p,DomainFixtures.PROFILE))
      for (ShopContent.Product product:profile.shops.products.values())
        if(product.kind==ShopContent.Kind.PERK) {
          HologramContent.Entry entry=profile.holograms.entries.get(product.id);
          assertEquals(product.id,entry.anchor.x,entry.iconAnchor.x,1e-9);
          assertEquals(product.id,entry.anchor.z,entry.iconAnchor.z,1e-9);
        }
  }

  private List<HologramRenderer.Model> render(String id,Vec3 feet,String locale,boolean power) {
    List<HologramRenderer.Model> models=renderer.render(frame,locale,f.buyer(),feet,f.regions,doors,
        power,f.economy.chest().renderView(),TextCatalog.Value.plain("Roller"),f.loop.clock().simulationTick());
    models=models.stream().filter(m->id.equals(m.interaction)||(id+"#claim").equals(m.interaction)).collect(Collectors.toList());
    assertFalse(id,models.isEmpty());
    for(HologramRenderer.Model m:models)assertFalse(id+": "+m.text,m.text.contains("%"));
    return models;
  }
  private String text(List<HologramRenderer.Model> models) {
    return models.stream().filter(m->m.role.equals("map_text")).map(m->m.text).collect(Collectors.joining("\n"));
  }

  @Test public void everyMapLabelResolvesBothLanguagesAndAllPurchaseStates() {
    for(String locale:Arrays.asList("en_us","zh_cn"))for(HologramContent.Entry h:p.holograms.entries.values()) {
      if(h.kind==HologramContent.Kind.CHEST&&!h.id.equals(f.economy.chest().site().id))continue;
      io.github.tirededmaxer.zombies.player.Loadout.Snapshot before=f.buyer().loadout.snapshot();
      String off=text(render(h.id,h.anchor,locale,false));
      String on=text(render(h.id,h.anchor,locale,true));
      ShopContent.Product product=p.shops.products.get(h.id);
      if(product!=null) {
        switch(product.kind) {
          case WEAPON:f.buyer().loadout.replaceWeapon(2,new WeaponInstance(UUID.randomUUID(),p.weapon(product.item),1));break;
          case ARMOR:f.buyer().loadout.armor(product.upper,product.armor);break;
          case PERK:f.buyer().loadout.setPerk(0,product.item,p.shops.perkMaxLevels.get(product.item));break;
          default:break;
        }
        String owned=text(render(h.id,h.anchor,locale,true));
        if(product.kind==ShopContent.Kind.WEAPON||product.kind==ShopContent.Kind.ARMOR||product.kind==ShopContent.Kind.PERK)
          assertNotEquals(h.id,on,owned);
        if(product.kind==ShopContent.Kind.PERK||product.kind==ShopContent.Kind.POWER||product.kind==ShopContent.Kind.UPGRADE)
          assertNotEquals(h.id,off,on);
      }
      f.buyer().loadout.undo(before);
    }
  }

  @Test public void stairDoorUsesTheMeasuredHeightOnEachSide() {
    HologramContent.Entry h=p.holograms.entries.get("door_library_dungeon");
    assertEquals(Arrays.asList(74D,71D),h.doorSideY);
    for(String locale:Arrays.asList("en_us","zh_cn")) {
      assertEquals(74,render(h.id,new Vec3(-32.5,73,-32.5),locale,false).get(0).at.y,0);
      List<HologramRenderer.Model> below=render(h.id,new Vec3(-32.5,69,-25.5),locale,false);
      assertEquals(71,below.get(0).at.y,0);
      assertTrue(text(below),text(below).contains(locale.equals("zh_cn")?"图书馆":"Library"));
    }
    for(HologramContent.Entry e:DomainFixtures.PROFILE.holograms.entries.values())assertTrue(e.doorSideY.isEmpty());
  }

  @Test public void allChestStandsBelongToTheirDeclaredRoomAndStayInPurchaseRange() {
    for(SpatialDefinition.ChestSite site:p.spatial.chestSites.values()) {
      assertEquals(site.id,site.region,f.regions.regionAt(site.stand));
      assertTrue(site.id,site.stand.distanceSquared(site.center)<=9);
    }
  }

  @Test public void idleBoxLabelsSitCloserToTheChestInBothMaps() {
    for (ProfileSnapshot profile : Arrays.asList(p,DomainFixtures.PROFILE)) {
      TeamMachineIntegrationTest.Fixture fixture = new TeamMachineIntegrationTest().new Fixture(1,71,profile);
      HologramRenderer view = new HologramRenderer(profile);
      ChestController chest = fixture.economy.chest();
      HologramContent.Entry entry = profile.holograms.entries.get(chest.site().id);
      Frame owner = new Frame(fixture.buyer().id,UUID.randomUUID(),fixture.loop.matchId(),1,1);
      List<HologramRenderer.Model> lines = view.render(owner,"zh_cn",fixture.buyer(),chest.site().stand,
          fixture.regions,new DoorService(profile.spatial,fixture.world,fixture.regions,fixture.transactions),
          false,chest.renderView(),TextCatalog.Value.plain("Roller"),0).stream()
          .filter(m -> m.role.equals("map_text") && entry.id.equals(m.interaction)).collect(Collectors.toList());
      assertEquals(2,lines.size());
      assertEquals(entry.anchor.y-.6,lines.get(0).at.y,1e-9);
      assertEquals(entry.anchor.y-.6-profile.holograms.lineSpacing,lines.get(1).at.y,1e-9);
      for(HologramContent.Entry h:profile.holograms.entries.values())
        if(h.kind==HologramContent.Kind.CHEST)assertEquals(-.6,h.idleYOffset,0);
    }
  }

  @Test public void actualBadBloodChestRendersRollingThenClaimableWithoutMovingPrizeOffDoubleCenter() {
    ChestController c=f.economy.chest();f.buyer().move(c.site().stand);
    assertEquals(c.site().id+" "+c.site().stand,c.site().region,f.regions.regionAt(f.buyer().feet()));
    ChestController.Request request=new ChestController.Request(UUID.randomUUID(),f.loop.matchId(),f.buyer().id,
        1,c.site().id,c.generation(),ChestController.Action.OPEN,null);
    f.submit(f.buyer(),()->{TransactionService.Receipt receipt=f.economy.chest(request);assertTrue(receipt.reason.toString(),receipt.accepted());});f.loop.tick();
    assertEquals(ChestController.Stage.ROLLING,c.renderView().stage);
    for(String locale:Arrays.asList("en_us","zh_cn"))assertTrue(text(render(c.site().id,c.site().center,locale,true)).contains("Roller"));
    f.to(c.transaction().award);f.loop.tick();
    assertEquals(ChestController.Stage.CLAIMABLE,c.renderView().stage);
    for(String locale:Arrays.asList("en_us","zh_cn")) {
      List<HologramRenderer.Model> models=render(c.site().id,c.site().center,locale,true);
      HologramRenderer.Model hit=models.stream().filter(m->m.role.equals("chest_prize_hitbox")).findFirst().get();
      assertEquals(c.site().center.x,hit.at.x,1e-9);assertEquals(c.site().center.z,hit.at.z,1e-9);
      HologramRenderer.Model line=models.stream().filter(m->m.role.equals("map_text")).findFirst().get();
      assertEquals(p.holograms.entries.get(c.site().id).anchor.y+.4,line.at.y,1e-9);
    }
  }
}

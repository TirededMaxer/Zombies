package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.definition.ShopContent.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.Test;

/** Mixed equipment and Prison shop shapes tested on explicit legacy geometry fixtures. */
public class PrisonArmorTest {
  @Test public void slotProtectionMatchesTheActualNativeOneEightArmorMaterial() {
    for (ArmorQuality quality:ArmorQuality.values()) {
      net.minecraft.server.v1_8_R3.ItemArmor.EnumArmorMaterial nativeMaterial=
          net.minecraft.server.v1_8_R3.ItemArmor.EnumArmorMaterial.valueOf(
              quality==ArmorQuality.CHAINMAIL?"CHAIN":quality.name());
      for (ArmorSlot slot:ArmorSlot.values())
        assertEquals(quality+"/"+slot,nativeMaterial.b(3-slot.ordinal()),quality.points(slot));
    }
  }

  static ProfileSnapshot profile() {
    JsonObject spatial=DomainFixtures.PROFILE.document("spatial-adopted");
    JsonObject perks=DomainFixtures.PROFILE.document("perks-player-adopted");
    Map<String,JsonObject> byPosition=new HashMap<>();
    for (JsonElement e:spatial.getAsJsonArray("interactions")) {
      JsonObject row=e.getAsJsonObject();
      if (!row.get("kind").getAsString().equals("armor")) continue;
      JsonObject source=row.getAsJsonObject("source");
      String id=row.get("id").getAsString();
      switch(id) {
        case "armor_1": source.addProperty("part","CHEST_AND_BOOTS");break;
        case "armor_5": source.addProperty("part","HELMET_AND_LEGGINGS");break;
        case "armor_4":
          source.addProperty("part","CHEST_AND_BOOTS");
          source.addProperty("quality","CHAINMAIL");break;
        case "armor_2": source.addProperty("part","HELMET_AND_LEGGINGS");break;
        case "armor_3":
          source.addProperty("part","CHESTPLATE");
          source.addProperty("quality","DIAMOND");break;
        default:throw new AssertionError(id);
      }
      byPosition.put(source.get("position").toString(),source);
    }
    for (JsonElement e:perks.getAsJsonObject("armor").getAsJsonArray("shops")) {
      JsonObject row=e.getAsJsonObject();
      JsonObject source=byPosition.get(row.getAsJsonObject("source").get("position").toString());
      row.add("source",source.deepCopy());
      JsonArray slots=new JsonArray();
      for (ArmorSlot slot:ArmorPart.valueOf(source.get("part").getAsString()).slots)slots.add(slot.name());
      row.add("slots",slots);
    }
    Map<String,JsonElement> documents=new HashMap<>();
    documents.put("spatial-adopted",spatial);
    documents.put("perks-player-adopted",perks);
    return DomainFixtures.withDocuments(documents);
  }

  @Test public void mixedPairsAndSingleDiamondPiecesPreserveOtherSlotsAndSnapshot() {
    Loadout l=new Loadout();
    l.armor(ArmorPart.CHEST_AND_BOOTS,ArmorQuality.LEATHER);
    assertEquals(4,l.armorPoints(),0);
    assertNull(l.armor(ArmorSlot.HELMET));
    assertNull(l.armor(ArmorSlot.LEGGINGS));
    l.armor(ArmorPart.HELMET_AND_LEGGINGS,ArmorQuality.CHAINMAIL);
    assertEquals(10,l.armorPoints(),0);
    Loadout.Snapshot before=l.snapshot();
    l.armor(ArmorPart.BOOTS,ArmorQuality.DIAMOND);
    assertEquals(12,l.armorPoints(),0);
    assertEquals(ArmorQuality.LEATHER,l.armor(ArmorSlot.CHESTPLATE));
    assertEquals(ArmorQuality.CHAINMAIL,l.armor(ArmorSlot.LEGGINGS));
    assertEquals(ReasonCode.DOWNGRADE,l.armorPurchaseStatus(ArmorPart.CHEST_AND_BOOTS,ArmorQuality.IRON));
    assertEquals(ReasonCode.OK,l.armorPurchaseStatus(ArmorPart.CHESTPLATE,ArmorQuality.DIAMOND));
    l.armor(ArmorPart.CHESTPLATE,ArmorQuality.DIAMOND);
    l.armor(ArmorPart.HELMET,ArmorQuality.DIAMOND);
    l.armor(ArmorPart.LEGGINGS,ArmorQuality.DIAMOND);
    assertEquals(20,l.armorPoints(),0);
    assertEquals(ReasonCode.ALREADY_OWNED,l.armorPurchaseStatus(ArmorPart.BOOTS,ArmorQuality.DIAMOND));
    l.undo(before);
    assertEquals(10,l.armorPoints(),0);
    assertEquals(ArmorQuality.LEATHER,l.armor(ArmorSlot.BOOTS));
    assertEquals(ArmorQuality.CHAINMAIL,l.armor(ArmorSlot.HELMET));
    l.resetForMatch();
    assertEquals(0,l.armorPoints(),0);
    for (ArmorSlot slot:ArmorSlot.values())assertNull(l.armor(slot));
  }

  @Test public void mixedEquipmentProtectionIsUsedByActualLifeDamage() {
    PlayerSession p=DomainFixtures.player(1,new Vec3(0,70,0));
    p.loadout.armor(ArmorPart.CHEST_AND_BOOTS,ArmorQuality.CHAINMAIL);
    p.loadout.armor(ArmorPart.HELMET_AND_LEGGINGS,ArmorQuality.IRON);
    LifeStateMachine life=DomainFixtures.life(p);
    assertEquals(13,p.loadout.armorPoints(),0);
    assertEquals(4.8,life.damage(p.id,10,p.loadout.armorPoints(),60),1e-9);
    assertEquals(15.2,p.hp(),1e-9);
  }

  @Test public void everyArmorItemProjectsToCorrectNativeSlotAndNbt() {
    PlayerSession p=DomainFixtures.player(1,new Vec3(0,70,0));
    UiRenderer renderer=new UiRenderer(DomainFixtures.PROFILE);
    for (ArmorQuality quality:ArmorQuality.values()) {
      for (ArmorSlot slot:ArmorSlot.values())p.loadout.armor(ArmorPart.valueOf(slot.name()),quality);
      UiRenderer.Inventory view=renderer.inventory(UiProjectionTest.frame(p),"en_us",UiContent.InventoryState.ALIVE,p);
      for (ArmorSlot slot:ArmorSlot.values()) {
        ItemView item=view.armor.get(slot.ordinal());
        UiContent.Material material=UiContent.Material.valueOf(quality.name()+"_"+slot.name());
        assertEquals(material,item.material);
        assertEquals(material.nativeId,NativeUiItems.compound(item).getString("id"));
        assertEquals(0,NativeUiItems.compound(item).getShort("Damage"));
        assertTrue(NativeUiItems.compound(item).getCompound("tag").getBoolean("Unbreakable"));
      }
    }
  }

  @Test public void shopMannequinsShowOnlyTheConfiguredSlotsForBothLanguages() {
    ProfileSnapshot profile=profile();
    TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,71,profile);
    HologramRenderer renderer=new HologramRenderer(profile);
    LegacyPacketSender.Frame frame=new LegacyPacketSender.Frame(f.buyer().id,UUID.randomUUID(),f.loop.matchId(),1,1);
    DoorService doors=new DoorService(profile.spatial,f.world,f.regions,f.transactions);
    for (ShopContent.Product product:profile.shops.products.values()) {
      if (product.kind!=ShopContent.Kind.ARMOR)continue;
      for (String locale:Arrays.asList("en_us","zh_cn")) {
        List<HologramRenderer.Model> models=renderer.render(frame,locale,f.buyer(),
            profile.holograms.entries.get(product.id).anchor,f.regions,doors,true,
            f.economy.chest().renderView(),TextCatalog.Value.plain("Roller"),0).stream()
            .filter(m->m.role.equals("map_armor") && product.id.equals(m.interaction)).collect(Collectors.toList());
        assertEquals(product.id,1,models.size());
        HologramRenderer.Model model=models.get(0);
        assertNull(model.equipment.get(0));
        for (ArmorSlot slot:ArmorSlot.values()) {
          ItemView item=model.equipment.get(slot.ordinal()+1);
          assertEquals(product.id,product.armorPart.slots.contains(slot),item!=null);
          if (item!=null)assertEquals(product.armor.name()+"_"+slot.name(),item.material.name());
        }
      }
    }
  }
}

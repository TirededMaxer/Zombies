package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.RoundScheduler;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import net.minecraft.server.v1_8_R3.NBTTagCompound;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;

/** Independent Prison enemy definitions, appearance IDs and Normal quotas. */
public class PrisonEnemyAppearanceTest {
  static JsonElement read(String name) throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/"+name+".json"))){return JsonParser.parseReader(r);}
  }
  static final class Bundle {
    final JsonObject source=read("mob-visuals-candidate").getAsJsonObject();
    final JsonArray textures=read("mob-head-textures-candidate").getAsJsonArray();
    final Map<String,MobDefinition> mobs=new LinkedHashMap<>();
    final MobContent content;
    final Map<String,MobAppearance> appearances;
    Bundle() throws Exception {
      PrisonEnemyContent data=new PrisonEnemyContent(PrisonEnemyContentTest.source());
      for(String name:data.names())mobs.put(name,PrisonEnemyContentTest.mob(data,name));
      JsonObject waves=DomainFixtures.PROFILE.document("wave-design");waves.add("lifecycle",new JsonArray());
      content=new MobContent("prison_v1",mobs,source,waves);appearances=MobAppearance.compile(content,textures);
    }
    MobAppearance model(String id){return appearances.get(id);}
  }
  @Test public void sourceNativeTypesAndHandsCompileForAllThirtyFiveFamiliesWithoutModernDrowned() throws Exception {
    Bundle b=new Bundle();assertEquals(35,b.mobs.size());assertEquals(46,b.appearances.size());
    assertEquals(MobAppearance.EntityKind.ZOMBIE,b.model("prison_celled_prisoner_pigman_follower_base").entity);
    assertEquals(MobAppearance.EntityKind.ZOMBIE,b.model("prison_inferno_pigman_base").entity);
    assertEquals(MobAppearance.EntityKind.PIG_ZOMBIE,b.model("prison_fly_pigman_base").entity);
    assertEquals(MobAppearance.EntityKind.ZOMBIE,b.model("prison_drowned_base").entity);
    assertTrue(b.model("prison_baby_prisoner_pigman_base").baby);assertTrue(b.model("prison_angry_prisoner_zombie_follower_base").baby);
    assertEquals(MobAppearance.Material.PRISMARINE_SHARD,b.model("prison_drowned_base").equipment.get(MobAppearance.Slot.HAND).material);
    assertEquals(MobAppearance.Material.STICK,b.model("prison_guard_zombie_base").equipment.get(MobAppearance.Slot.HAND).material);
    assertEquals(MobAppearance.Material.DIAMOND_SPADE,b.model("prison_corrupeted_pigman_base").equipment.get(MobAppearance.Slot.HAND).material);
    assertEquals(MobAppearance.Material.GOLD_AXE,b.model("prison_murder_pigman_base").equipment.get(MobAppearance.Slot.HAND).material);
    assertEquals(MobAppearance.Material.LEATHER_HELMET,b.model("prison_fly_zombie_base").equipment.get(MobAppearance.Slot.HELMET).material);
    assertFalse(b.model("prison_shady_skeleton_base").invisible);
    assertFalse(b.source.get("heads_and_exact_dyes_certified").getAsBoolean());
  }
  @Test public void allThreeDifficultyWavesSelectRealAppearancesAndPreserveTheirDistinctTotals() throws Exception {
    Bundle b=new Bundle();
    for(String mode:Arrays.asList("normal","hard","rip")) {
    JsonObject rounds=read("rounds-designed-"+mode).getAsJsonObject();int total=0,mixed=0,waves=0;
    for(JsonElement r:rounds.getAsJsonArray("rounds")) {
      RoundDefinition round=new RoundDefinition(r.getAsJsonObject(),"normal");total+=round.scheduledCount;
      for(RoundDefinition.Wave w:round.waves) {
        waves++;
        Set<String> selected=new HashSet<>(w.variants.keySet());selected.addAll(w.variantQuotas.keySet());assertEquals(w.quotas.keySet(),selected);
        for(String name:w.quotas.keySet()) {
          Map<String,Integer> variants=w.variantQuotas.get(name);
          if(variants==null)variants=Collections.singletonMap(w.variants.get(name),w.quotas.get(name));else mixed++;
          int count=0;for(Map.Entry<String,Integer> v:variants.entrySet()) {
            assertEquals(name,b.content.visual(name,v.getKey(),round.round,w.index,false,mode).mob);count+=v.getValue();
          }assertEquals(w.quotas.get(name).intValue(),count);
        }
      }
    }assertEquals(mode.equals("normal")?1220:mode.equals("hard")?1343:1583,total);assertEquals(8,mixed);assertEquals(91,waves);
    if(!mode.equals("normal")) {
      assertFalse(rounds.get("original_per_wave_compositions_certified").getAsBoolean());
      JsonObject last=rounds.getAsJsonArray("rounds").get(29).getAsJsonObject().getAsJsonArray("waves").get(0).getAsJsonObject();
      assertEquals(mode.equals("rip")?2:1,last.getAsJsonObject("mob_quotas").get("Warden").getAsInt());
      JsonObject extra=rounds.getAsJsonArray("rounds").get(6).getAsJsonObject().getAsJsonArray("waves").get(2).getAsJsonObject();
      assertEquals(2,extra.getAsJsonObject("mob_quotas").get("Zombie Wolf").getAsInt());assertTrue(extra.has("round7_adjustment"));
    }
    }
    JsonObject rounds=read("rounds-designed-normal").getAsJsonObject();
    JsonObject six=rounds.getAsJsonArray("rounds").get(5).getAsJsonObject().getAsJsonArray("waves").get(1).getAsJsonObject();
    JsonObject quota=six.getAsJsonObject("equipment_variant_quotas").getAsJsonObject("Prisoner Zombie");
    assertEquals(3,quota.get("prison_prisoner_zombie_base").getAsInt());assertEquals(2,quota.get("prison_prisoner_zombie_wood").getAsInt());
    assertNull(b.model("prison_prisoner_zombie_base").equipment.get(MobAppearance.Slot.HAND));
    assertEquals(MobAppearance.Material.WOOD_SWORD,b.model("prison_prisoner_zombie_wood").equipment.get(MobAppearance.Slot.HAND).material);
    assertEquals(4,rounds.getAsJsonArray("source_equipment_subsets_unresolved").size());
  }
  @Test public void structuredHeldBasketballKeepsItsFrozenTextureAndNewLegacyItemsRoundTrip() throws Exception {
    Bundle b=new Bundle();MobAppearance.Item basketball=b.model("prison_basketball_zombie_base").equipment.get(MobAppearance.Slot.HAND);
    assertNotNull(basketball.texture);assertEquals(MobAppearance.Material.SKULL_ITEM,basketball.material);assertEquals(3,basketball.data);
    for(MobAppearance appearance:b.appearances.values())for(MobAppearance.Item item:appearance.equipment.values()) {
      NBTTagCompound nbt=NativeMobEquipment.compound(item);assertEquals(item.material.nativeId,nbt.getString("id"));
      assertEquals(nbt,NativePlayerAssets.decodeCompound(NativePlayerAssets.encodeCompound(nbt)));
      if(item==basketball)assertEquals(item.texture.value,nbt.getCompound("tag").getCompound("SkullOwner").getCompound("Properties").getList("textures",10).get(0).getString("Value"));
    }
    JsonObject invalid=b.source.deepCopy();invalid.getAsJsonArray("variants").get(0).getAsJsonObject().addProperty("main_hand",true);
    JsonObject waves=DomainFixtures.PROFILE.document("wave-design");waves.add("lifecycle",new JsonArray());
    try{MobAppearance.compile(new MobContent("prison_v1",b.mobs,invalid,waves),b.textures);fail();}catch(DefinitionException expected){}
  }
  @Test public void sourceEscapePrisonerUsesDiamondEquipmentEvenWhenCalledInAnEarlyRound() throws Exception {
    Bundle b=new Bundle();PrisonEscapeContent escape=new PrisonEscapeContent(read("prison-escape-candidate").getAsJsonObject());
    String id=escape.visuals.get("Prisoner Zombie");assertNotNull(id);
    assertEquals(id,b.content.visual("Prisoner Zombie",id,2,1,false,"normal").id);
    MobAppearance m=b.model(id);assertEquals(MobAppearance.Material.DIAMOND_SWORD,m.equipment.get(MobAppearance.Slot.HAND).material);
    assertEquals(MobAppearance.Material.IRON_LEGGINGS,m.equipment.get(MobAppearance.Slot.LEGGINGS).material);
    assertEquals(MobAppearance.Material.DIAMOND_BOOTS,m.equipment.get(MobAppearance.Slot.BOOTS).material);
    assertNotEquals(id,b.content.visual("Prisoner Zombie",null,2,1,false,"normal").id);
  }
  @Test public void adoptedArmorMatchesNativeItemsAndIncludesInnateZombieArmorButNoSkullArmor() throws Exception {
    net.minecraft.server.v1_8_R3.DispenserRegistry.c();
    for(MobAppearance.Material material:MobAppearance.Material.values()) {
      net.minecraft.server.v1_8_R3.Item nativeItem=net.minecraft.server.v1_8_R3.Item.getById(material.legacyId);
      assertEquals(material.name(),nativeItem instanceof net.minecraft.server.v1_8_R3.ItemArmor
          ?((net.minecraft.server.v1_8_R3.ItemArmor)nativeItem).c:0,material.armorPoints());
    }
    Bundle b=new Bundle();
    assertEquals(7,b.model("prison_prisoner_zombie_base").armorPoints);
    assertEquals(8,b.model("prison_prisoner_zombie_stone_chain_boots").armorPoints);
    assertEquals(9,b.model("prison_prisoner_zombie_iron_iron_boots").armorPoints);
    assertEquals(10,b.model("prison_prisoner_zombie_iron_diamond_boots").armorPoints);
    assertEquals(13,b.model("prison_prisoner_zombie_escape_diamond").armorPoints);
    assertEquals(14,b.model("prison_tank_zombie_base").armorPoints);
    assertEquals(13,b.model("prison_tank_drowned_base").armorPoints);
    assertEquals(2,b.model("prison_human_zombie_base").armorPoints);
    assertEquals(0,b.model("prison_shady_skeleton_base").armorPoints);
    for(MobContent.Visual v:b.content.visuals.values())assertTrue(v.armorFromEquipment);
    JsonObject bad=b.source.deepCopy();bad.getAsJsonArray("variants").get(0).getAsJsonObject().addProperty("armor_from_equipment","true");
    try{new MobContent("prison_v1",b.mobs,bad,DomainFixtures.PROFILE.document("wave-design"));fail();}catch(DefinitionException expected){}
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.presentation.StatusRenderer;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

public class SourceDataAuditTest {
  private JsonObject read(String path) throws Exception {
    return JsonParser.parseString(new String(Files.readAllBytes(Paths.get(path)),StandardCharsets.UTF_8)).getAsJsonObject();
  }
  @Test public void compiledBadBloodAttributesMatchEveryRecordedNumericDelta() throws Exception {
    ProfileSnapshot p=BadBloodCombatTest.P;
    int checked=0;
    for(String mode:new String[]{"normal","hard","rip"}) {
      JsonObject raw=read("docs/implementation-kit/bad-blood/data/source-rounds-"+mode+".json");
      for(String section:new String[]{"attribute_deltas","area_triggered_mobs"})
        for(JsonElement e:raw.getAsJsonArray(section)) {
          JsonObject row=e.getAsJsonObject(), fields=row.getAsJsonObject("fields");
          if(!fields.has("health")&&!fields.has("movement_attribute")&&!fields.has("armor_points"))continue;
          String name=row.get("mob").getAsString();
          int r=section.equals("area_triggered_mobs")?1:row.get("round").getAsInt();
          int w=section.equals("area_triggered_mobs")?1:row.get("wave").getAsInt();
          String parent=row.has("child_of")&&!row.get("child_of").isJsonNull()?row.get("child_of").getAsString():null;
          MobDefinition.Attributes a=parent==null?p.attributes(name,mode,r,w):p.attributes(name,mode,r,w,parent);
          for(String key:new String[]{"health","movement_attribute","armor_points"})if(fields.has(key)) {
            double value=key.equals("health")?a.health:key.equals("movement_attribute")?a.movement:a.armor;
            assertEquals(mode+"/"+name+"/"+r+"/"+w+"/"+key,fields.get(key).getAsDouble(),value,1e-12);checked++;
          }
        }
    }
    assertTrue(checked>250);
  }
  @Test public void bothMapsCompileAllWeaponLevelsWithTotalAmmoAndNoDifficultyMutation() throws Exception {
    JsonArray rows=read("docs/implementation-kit/working-profile/data/weapon-runtime-adopted.json").getAsJsonArray("weapons");
    for(ProfileSnapshot p:new ProfileSnapshot[]{DomainFixtures.PROFILE,BadBloodCombatTest.P})
      for(JsonElement entry:rows) {
        JsonObject row=entry.getAsJsonObject();WeaponDefinition weapon=p.weapon(row.get("weapon_id").getAsString());
        for(JsonElement e:row.getAsJsonArray("levels")) {
          JsonObject level=e.getAsJsonObject();WeaponDefinition.Level actual=weapon.level(level.get("level").getAsInt());
          assertEquals(level.get("damage_hp").getAsDouble(),actual.damage,0);
          assertEquals(level.get("fire_ticks").getAsInt(),actual.fireTicks);
          assertEquals(level.get("reload_ticks").getAsInt(),actual.reloadTicks);
          if(!level.get("reserve_capacity").isJsonNull()) {
            assertEquals(level.get("reserve_capacity").getAsInt(),actual.totalCapacity);
            assertEquals(actual.totalCapacity,actual.clipCapacity+actual.reserveCapacity);
          }
        }
      }
  }
  @Test public void allDeadEndDifficultyHpStagesApplyAbsolutelyAndMovementScalesOnce() throws Exception {
    ProfileSnapshot p=DomainFixtures.PROFILE;
    JsonObject raw=read("docs/implementation-kit/working-profile/data/mob-attributes-adopted.json");
    int checked=0;
    for(JsonElement e:raw.getAsJsonArray("families")) {
      JsonObject f=e.getAsJsonObject();String name=f.get("name").getAsString();
      JsonObject first=f.getAsJsonArray("changes").get(0).getAsJsonObject();
      int available=first.get(first.has("available_from_round")?"available_from_round":"round_as_stated").getAsInt();
      for(String mode:new String[]{"normal","hard","rip"}) {
        double movement=raw.getAsJsonObject("difficulty_modifiers").getAsJsonObject(mode).get("movement").getAsDouble();
        for(JsonElement item:f.getAsJsonObject("health_by_difficulty").getAsJsonArray(mode)) {
          JsonObject stage=item.getAsJsonObject();int r=Math.max(available,stage.get("round").getAsInt()),w=stage.get("wave").getAsInt();
          MobDefinition.Attributes actual=p.attributes(name,mode,r,w);
          MobDefinition.Attributes unscaled=p.mobs.get(name).attributes(r,w,1,1,1,false);
          assertEquals(name+"/"+mode+"/"+r,stage.get("hp").getAsDouble(),actual.health,0);
          assertEquals(name+"/"+mode+"/"+r,unscaled.movement*movement,actual.movement,1e-12);checked++;
        }
      }
    }
    assertTrue(checked>50);
  }
  @Test public void witherRetainsOverheadBossIndicatorAtFullAndHalfHealth() {
    ProfileSnapshot p=BadBloodCombatTest.P;Vec3 at=new Vec3(-27.5,73,.5);
    Hostile h=new Hostile(11,p.mobs.get("Wither"),p.attributes("Wither","normal",20,2),false,at,
        new Bounds(at,at.add(new Vec3(.9,3.5,.9))));
    StatusRenderer renderer=new StatusRenderer(p);
    StatusRenderer.Model full=renderer.boss(new UUID(0,1),"zh_cn",at,h);
    assertNotNull(full);assertEquals("§8[§c||||||||||||||||||||§8]",full.name);
    new io.github.tirededmaxer.zombies.combat.DamageService(p).periodic(new UUID(0,2),h,950,"test");
    StatusRenderer.Model half=renderer.boss(new UUID(0,1),"zh_cn",at,h);
    assertEquals(.5,half.fraction,0);assertEquals("§8[§c||||||||||§8||||||||||§8]",half.name);
  }
  @Test public void mixedArmorAndRegionalDyesKeepTheirRecordedSlots() throws Exception {
    JsonArray variants=read("docs/implementation-kit/bad-blood/data/mob-visuals-adopted.json").getAsJsonArray("variants");
    boolean mixed=false,leggings=false,clarence=false,gertrude=false;
    for(JsonElement e:variants) {
      JsonObject v=e.getAsJsonObject(),eq=v.getAsJsonObject("equipment");
      if(v.get("id").getAsString().equals("bb_clarence_hard_1_1")) {
        assertEquals(16701501,eq.getAsJsonObject("LEGGINGS").get("display_color_rgb").getAsInt());clarence=true;
      }
      if(v.get("id").getAsString().equals("bb_gertrude_rip_1_1")) {
        assertEquals(eq.getAsJsonObject("CHESTPLATE").get("display_color_rgb"),eq.getAsJsonObject("BOOTS").get("display_color_rgb"));gertrude=true;
      }
      if(eq.has("CHESTPLATE")&&eq.has("LEGGINGS")) {
        if(eq.getAsJsonObject("CHESTPLATE").get("material").getAsString().equals("IRON_CHESTPLATE")
            &&eq.getAsJsonObject("LEGGINGS").get("material").getAsString().equals("CHAINMAIL_LEGGINGS"))mixed=true;
        if(eq.getAsJsonObject("CHESTPLATE").get("material").getAsString().equals("LEATHER_CHESTPLATE")
            &&!eq.has("BOOTS")&&eq.getAsJsonObject("LEGGINGS").get("material").getAsString().equals("LEATHER_LEGGINGS"))leggings=true;
      }
    }
    assertTrue(mixed&&leggings&&clarence&&gertrude);
  }
}

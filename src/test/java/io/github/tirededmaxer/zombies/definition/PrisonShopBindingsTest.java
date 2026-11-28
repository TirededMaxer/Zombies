package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** All actual Prison shop inputs compiled together; source identity and native access are separate. */
public class PrisonShopBindingsTest {
  static JsonObject read(String name) throws Exception {return PrisonEnemyContentTest.runtime(name);}
  static ShopContent compile() throws Exception {
    SpatialDefinition spatial=new SpatialDefinition(read("spatial-adopted"));Map<String,WeaponDefinition> weapons=new LinkedHashMap<>();
    for(JsonElement e:read("weapon-runtime-adopted").getAsJsonArray("weapons")){WeaponDefinition w=new WeaponDefinition(e.getAsJsonObject(),"Prison");weapons.put(w.id,w);}
    Map<String,SkillDefinition> skills=new LinkedHashMap<>();
    try(Reader r=Files.newBufferedReader(Paths.get("src/main/resources/profiles/prison_v1/data/prison-skills.json"))) {
      for(JsonElement e:JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("skills")){SkillDefinition s=new SkillDefinition(e.getAsJsonObject());skills.put(s.id,s);}
    }
    return new ShopContent(spatial,weapons,skills,read("economy-adopted"),read("perks-player-adopted"));
  }
  @Test public void allSourceProductsCompileWithTwoShotgunsTenArmorShopsNinePerksAndTurretRecipeGate() throws Exception {
    ShopContent shops=compile();assertEquals(32,shops.products.size());
    assertEquals(10,shops.products.values().stream().filter(p->p.kind==ShopContent.Kind.WEAPON).count());
    assertEquals(10,shops.products.values().stream().filter(p->p.kind==ShopContent.Kind.ARMOR).count());
    assertEquals(9,shops.products.values().stream().filter(p->p.kind==ShopContent.Kind.PERK).count());
    ShopContent.Product a=shops.products.get("weapon_shotgun_corridors"),b=shops.products.get("weapon_shotgun_shower_room");
    assertNotNull(a);assertNotNull(b);assertEquals(500,a.price);assertEquals(500,b.price);assertNotEquals(a.center,b.center);
    assertEquals(800,shops.products.get("weapon_sniper").price);assertEquals(1330,shops.products.get("weapon_double_barrel_shotgun").price);
    assertEquals("the_baller",shops.products.get("weapon_the_baller").requiredBuildable);
    assertEquals("deployable_turret",shops.products.get("skill_deployable_turret").requiredBuildable);
    assertEquals(1450,shops.products.get("skill_deployable_turret").price);
    assertEquals(500,shops.perkPrice("extra_health",1));assertEquals(5000,shops.perkPrice("extra_health",7));
    TeamMachineContent team=new TeamMachineContent(new SpatialDefinition(read("spatial-adopted")),read("economy-adopted"));
    assertEquals("alleyway",team.region);assertEquals(1000,team.ammoPrice);
  }
  @Test public void bindingsRetainSourceRecordsAndIdentifyTheVideoVerifiedSpeedMachine() throws Exception {
    JsonObject data;
    try(Reader r=Files.newBufferedReader(Paths.get("docs/research/prison/extracted/map-interaction-bindings.json"))){data=JsonParser.parseReader(r).getAsJsonObject();}
    assertEquals(41,data.getAsJsonArray("anchors").size());assertEquals(33,data.getAsJsonArray("interactions").size());
    assertEquals(6,data.getAsJsonArray("unverified_same_room_panel_assignments").size());
    assertFalse(data.get("full_profile_compiled").getAsBoolean());assertFalse(data.get("released").getAsBoolean());
    Set<String> verified = new TreeSet<>();
    for (JsonElement entry : data.getAsJsonArray("interactions")) {
      JsonObject interaction = entry.getAsJsonObject();
      if (interaction.getAsJsonObject("evidence").get("original_shop_identity_certified").getAsBoolean())
        verified.add(interaction.get("id").getAsString());
    }
    assertEquals(Collections.singleton("perk_speed"), verified);
  }
}

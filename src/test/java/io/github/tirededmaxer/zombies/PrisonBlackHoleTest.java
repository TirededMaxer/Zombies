package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Original gun stats and wall rule; old layout/geometry is an explicit transaction fixture. */
public class PrisonBlackHoleTest {
  static JsonObject gun() throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/weapon-runtime-adopted.json"),StandardCharsets.UTF_8)) {
      for(JsonElement e:JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("weapons"))
        if(e.getAsJsonObject().get("weapon_id").getAsString().equals("black_hole_gun"))return e.getAsJsonObject();
    }
    throw new AssertionError();
  }
  static ProfileSnapshot profile(String map) throws Exception {
    Map<String,JsonElement> docs=new HashMap<>();
    JsonObject runtime=DomainFixtures.PROFILE.document("weapon-runtime-adopted");runtime.getAsJsonArray("weapons").add(gun());docs.put("weapon-runtime-adopted",runtime);
    JsonObject ui=DomainFixtures.PROFILE.document("ui-layouts");JsonObject item=ui.getAsJsonArray("active_weapon_items").get(0).getAsJsonObject().deepCopy();
    item.addProperty("weapon_id","black_hole_gun");item.addProperty("level",0);item.addProperty("material","FLINT");
    item.getAsJsonObject("identity_nbt").addProperty("zombies.weapon","black_hole_gun");item.getAsJsonObject("identity_nbt").addProperty("zombies.level",0);
    ui.getAsJsonArray("active_weapon_items").add(item);docs.put("ui-layouts",ui);
    JsonObject economy=DomainFixtures.PROFILE.document("economy-adopted");economy.getAsJsonObject("prices").addProperty("black_hole_gun",2150);
    economy.getAsJsonObject("refill_prices").addProperty("black_hole_gun",400);economy.getAsJsonObject("hit_gold_all_levels").addProperty("black_hole_gun",0);
    JsonArray walls=economy.getAsJsonArray("wall_weapons");walls.remove(new JsonPrimitive("rifle"));walls.add("black_hole_gun");docs.put("economy-adopted",economy);
    JsonObject chest=DomainFixtures.PROFILE.document("chest-migration"),pool=chest.getAsJsonObject("prize_pool");
    pool.getAsJsonArray("weapons").add("rifle");pool.getAsJsonObject("weights").addProperty("rifle",1);
    pool.getAsJsonArray("direct_purchase_weapons").remove(new JsonPrimitive("rifle"));pool.getAsJsonArray("direct_purchase_weapons").add("black_hole_gun");docs.put("chest-migration",chest);
    JsonObject spatial=DomainFixtures.PROFILE.document("spatial-adopted");for(JsonElement e:spatial.getAsJsonArray("interactions")) {
      JsonObject at=e.getAsJsonObject();if(!at.get("id").getAsString().equals("weapon_3"))continue;
      JsonObject source=at.getAsJsonObject("source");source.addProperty("weaponType","BLACK_HOLE_GUN");source.addProperty("purchasePrice",2150);source.addProperty("refillPrice",400);
    }
    docs.put("spatial-adopted",spatial);
    JsonObject labels=DomainFixtures.PROFILE.document("holograms-adopted");for(JsonElement e:labels.getAsJsonArray("entries")) {
      JsonObject row=e.getAsJsonObject();if(!row.get("id").getAsString().equals("weapon_3"))continue;
      row.getAsJsonObject("params").addProperty("weaponName","black_hole_gun");row.getAsJsonObject("params").addProperty("goldValue",2150);
      row.addProperty("owned_price",400);row.addProperty("icon","FLINT");
    }
    docs.put("holograms-adopted",labels);
    JsonObject effects=DomainFixtures.PROFILE.document("effects-adopted");effects.getAsJsonObject("weapon_profiles")
        .add("black_hole_gun",effects.getAsJsonObject("weapon_profiles").get("rifle").deepCopy());docs.put("effects-adopted",effects);
    return DomainFixtures.withDocuments(docs,m->{m.addProperty("profileId",map);JsonObject c=m.getAsJsonObject("expectedCounts");
      c.addProperty("weaponFamilies",c.get("weaponFamilies").getAsInt()+1);c.addProperty("weaponLevels",c.get("weaponLevels").getAsInt()+1);
      c.addProperty("chestPool",c.get("chestPool").getAsInt()+1);});
  }
  @Test public void firstPurchaseGetsEightRoundsButWallRefillCannotChargeOrResetActions() throws Exception {
    ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,profile("prison_v1"));
    assertEquals(2150,f.buy(ShopService.Action.BUY_WEAPON,"weapon_3").chargedGold);WeaponInstance gun=f.p.loadout.weapon(2);
    assertEquals("black_hole_gun",gun.definition.id);assertEquals(8,gun.clip()+gun.reserve());assertEquals(ReasonCode.MAX_LEVEL,gun.upgrade());
    assertEquals(ReasonCode.OK,gun.fire(0,false));assertEquals(ReasonCode.OK,gun.beginReload(1));
    long gold=f.p.wallet.balance(),generation=gun.generation(),end=gun.reloadEndTick();int events=f.shops.events().size();
    for(ShopService.Action action:Arrays.asList(ShopService.Action.BUY_WEAPON,ShopService.Action.REFILL)) {
      assertEquals(ReasonCode.WALL_REFILL_BLOCKED,f.buy(action,"weapon_3").reason);
      assertEquals(gold,f.p.wallet.balance());assertEquals(0,gun.clip());assertEquals(7,gun.reserve());
      assertEquals(generation,gun.generation());assertEquals(end,gun.reloadEndTick());assertEquals(events,f.shops.events().size());
    }
    assertTrue(gun.finishReload(61));assertEquals(1,gun.clip());assertEquals(6,gun.reserve());
  }
  @Test public void teamMachineSupplyRefillsBlackHoleGunAndOtherGunsNormally() throws Exception {
    ProfileSnapshot p=profile("prison_v1");TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(2,71,p);
    WeaponInstance gun=new WeaponInstance(new UUID(73,1),p.weapon("black_hole_gun"),0);
    f.buyer().loadout.replaceWeapon(2,gun);gun.restoreAmmo(0,0);long gold=f.buyer().wallet.balance();
    assertEquals(ReasonCode.OK,f.run(f.request(f.buyer(),TeamMachineService.Action.AMMO)).reason);
    assertEquals(8,gun.clip()+gun.reserve());assertTrue(gun.full());assertEquals(gold-p.teamMachine.ammoPrice,f.buyer().wallet.balance());
  }
  @Test public void wallRestrictionAndSourceFeedbackCannotLeakToOtherProfiles() throws Exception {
    JsonObject runtime=DomainFixtures.PROFILE.document("weapon-runtime-adopted");
    for (JsonElement entry : runtime.getAsJsonArray("weapons")) {
      JsonObject weapon=entry.getAsJsonObject();
      if (weapon.get("weapon_id").getAsString().equals("rifle"))
        weapon.addProperty("wall_refill_allowed", false);
    }
    for (String map : Arrays.asList("dead_end_v1", "bad_blood_v1")) {
      try {
        DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted", runtime),
            manifest -> manifest.addProperty("profileId", map));
        fail("Wall refill restriction accepted in " + map);
      } catch (DefinitionException expected) {
        assertTrue(expected.getMessage(),
            expected.getMessage().contains("Wall refill restriction requires the Prison"));
      }
    }
    TextCatalog texts=new TextCatalog(profile("prison_v1"));assertEquals("\u00a7cYou cannot refill this weapon's ammo!",texts.render("prison.weapon.wall_refill_blocked","en_us",Collections.emptyMap()));
    assertEquals("§c这把武器无法在墙购点补充弹药！",
        texts.render("prison.weapon.wall_refill_blocked","zh_cn",Collections.emptyMap()));
    assertFalse(new TextCatalog(DomainFixtures.PROFILE).keys().contains("prison.weapon.wall_refill_blocked"));
    assertTrue(DomainFixtures.PROFILE.weapon("rifle").wallRefillAllowed);
  }
}

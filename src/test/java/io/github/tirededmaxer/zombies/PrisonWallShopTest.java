package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

/** Existing geometry/weapon IDs are explicit fixtures, not Prison map or weapon evidence. */
public class PrisonWallShopTest {
  static JsonObject buildablesOnTestGeometry() throws Exception {
    try (Reader r=new InputStreamReader(PrisonWallShopTest.class.getResourceAsStream(
        "/profiles/prison_v1/data/prison-buildables.json"),StandardCharsets.UTF_8)) {
      JsonObject data=JsonParser.parseReader(r).getAsJsonObject();
      for (JsonElement e:data.getAsJsonArray("parts")) {
        JsonArray regions=new JsonArray();regions.add("hotel");
        e.getAsJsonObject().add("regions",regions);
      }
      return data;
    }
  }

  static ProfileSnapshot profile(String weapon, boolean gated) throws Exception {
    Map<String,JsonElement> documents=new HashMap<>();
    JsonObject spatial=DomainFixtures.PROFILE.document("spatial-adopted");
    JsonObject perks=DomainFixtures.PROFILE.document("perks-player-adopted");
    JsonObject economy=DomainFixtures.PROFILE.document("economy-adopted");
    JsonObject chest=DomainFixtures.PROFILE.document("chest-migration");
    JsonObject labels=DomainFixtures.PROFILE.document("holograms-adopted");
    JsonObject target=null;
    for (JsonElement e:spatial.getAsJsonArray("interactions")) {
      JsonObject row=e.getAsJsonObject();
      if (!row.get("id").getAsString().equals("armor_1"))continue;
      target=row;
      JsonObject source=row.getAsJsonObject("source");
      JsonElement position=source.get("position");
      source.entrySet().clear();
      source.add("position",position);
      source.addProperty("weaponType",weapon.toUpperCase(Locale.ROOT));
      source.addProperty("purchasePrice",weapon.equals("shotgun")?500:1200);
      source.addProperty("refillPrice",weapon.equals("shotgun")?250:0);
      if (gated)source.addProperty("requires_buildable","the_baller");
      row.addProperty("kind","weapon");
    }
    assertNotNull(target);
    JsonArray armor=perks.getAsJsonObject("armor").getAsJsonArray("shops");
    for (int i=armor.size()-1;i>=0;i--)
      if (armor.get(i).getAsJsonObject().getAsJsonObject("source").get("position")
          .equals(target.getAsJsonObject("source").get("position")))armor.remove(i);
    JsonObject prototype=null;
    for (JsonElement e:labels.getAsJsonArray("entries"))
      if (e.getAsJsonObject().get("id").getAsString().equals("weapon_2"))prototype=e.getAsJsonObject();
    for (JsonElement e:labels.getAsJsonArray("entries")) {
      JsonObject row=e.getAsJsonObject();
      if (!row.get("id").getAsString().equals("armor_1"))continue;
      row.add("line_keys",prototype.get("line_keys").deepCopy());
      row.add("state_sets",prototype.get("state_sets").deepCopy());
      row.add("params",prototype.get("params").deepCopy());
      row.getAsJsonObject("params").addProperty("weaponName",weapon);
      row.getAsJsonObject("params").addProperty("goldValue",weapon.equals("shotgun")?500:1200);
      row.addProperty("owned_price",weapon.equals("shotgun")?250:0);
      row.addProperty("icon",DomainFixtures.PROFILE.ui.weapon(weapon,0).material.name());
    }
    if (!weapon.equals("shotgun")) {
      economy.getAsJsonArray("wall_weapons").add(weapon);
      economy.getAsJsonObject("prices").addProperty(weapon,1200);
      JsonObject pool=chest.getAsJsonObject("prize_pool");
      pool.getAsJsonArray("weapons").remove(new JsonPrimitive(weapon));
      pool.getAsJsonArray("direct_purchase_weapons").add(weapon);
      pool.getAsJsonObject("weights").remove(weapon);
    }
    documents.put("spatial-adopted",spatial);
    documents.put("perks-player-adopted",perks);
    documents.put("economy-adopted",economy);
    documents.put("chest-migration",chest);
    documents.put("holograms-adopted",labels);
    if (gated)documents.put("prison-buildables",buildablesOnTestGeometry());
    return DomainFixtures.withDocuments(documents,manifest->{
      manifest.getAsJsonObject("expectedCounts").addProperty("chestPool",
          chest.getAsJsonObject("prize_pool").getAsJsonArray("weapons").size());
      if (gated) {
        manifest.addProperty("profileId","prison_v1");
        JsonObject entry=new JsonObject();
        entry.addProperty("path","profiles/prison_v1/data/prison-buildables.json");
        manifest.getAsJsonArray("files").add(entry);
        manifest.getAsJsonObject("expectedCounts").addProperty("documents",33);
      }
    });
  }

  @Test public void twoPhysicalShopsSellAndRefillOneWeaponWithoutCreatingDuplicates() throws Exception {
    ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,profile("shotgun",false));
    assertEquals(2,f.profile.shops.products.values().stream()
        .filter(p->p.kind==ShopContent.Kind.WEAPON && p.item.equals("shotgun")).count());
    assertTrue(f.buy(ShopService.Action.BUY_WEAPON,"weapon_2").accepted());
    WeaponInstance gun=f.p.loadout.weapon(2);
    gun.restoreAmmo(1,2);
    assertEquals(250,f.buy(ShopService.Action.BUY_WEAPON,"armor_1").chargedGold);
    assertSame(gun,f.p.loadout.weapon(2));
    assertTrue(gun.full());
    assertEquals(2,f.p.loadout.weapons().stream().filter(w->!w.definition.melee()).count());
    assertEquals(ReasonCode.FULL_AMMO,f.buy(ShopService.Action.BUY_WEAPON,"weapon_2").reason);
  }

  @Test public void assembledTeamRecipeUnlocksMeleePurchaseWithoutReplacingGuns() throws Exception {
    ProfileSnapshot profile=profile("the_puncher",true);
    PrisonBuildables[] progress={null};
    ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,profile,
        id->progress[0]!=null && progress[0].unlocked(id));
    progress[0]=new PrisonBuildables(f.arena.loop.matchId(),profile.prisonBuildables,f.arena.life,
        f.transactions,new PrisonBuildables.Port() {
          public ReasonCode collect(PlayerSession p,PrisonBuildableContent.Part part){return ReasonCode.OK;}
          public ReasonCode craft(PlayerSession p,PrisonBuildableContent.Recipe recipe){return ReasonCode.OK;}
          public void removePart(String id){}
          public void restorePart(String id){}
        });
    WeaponInstance pistol=f.p.loadout.weapon(1),knife=f.p.loadout.weapon(0);
    assertEquals(ReasonCode.NOT_READY,f.buy(ShopService.Action.BUY_WEAPON,"armor_1").reason);
    assertEquals(20000,f.p.wallet.balance());
    for (String id:profile.prisonBuildables.recipes.get("the_baller").parts)
      assertTrue(progress[0].collect(UUID.randomUUID(),f.p,id,true).accepted());
    assertTrue(progress[0].unlocked("the_baller"));
    assertEquals(ReasonCode.INVALID_TARGET,progress[0].craft(UUID.randomUUID(),f.p,"the_baller",true).reason);
    ShopService.Request request=f.request(ShopService.Action.BUY_WEAPON,"armor_1");
    TransactionService.Receipt receipt=f.run(request);
    assertEquals(1200,receipt.chargedGold);
    WeaponInstance melee=f.p.loadout.weapon(0);
    assertNotSame(knife,melee);
    assertEquals("the_puncher",melee.definition.id);
    assertSame(pistol,f.p.loadout.weapon(1));
    assertEquals(19200,f.p.wallet.balance());
    assertSame(receipt,f.run(request));
    assertEquals(ReasonCode.ALREADY_OWNED,f.buy(ShopService.Action.BUY_WEAPON,"armor_1").reason);
    assertEquals(ReasonCode.ALREADY_OWNED,f.buy(ShopService.Action.REFILL,"armor_1").reason);
    assertEquals(19200,f.p.wallet.balance());
  }

  @Test public void unboundRecipeGateCannotBePurchased() throws Exception {
    ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,profile("the_puncher",true));
    assertEquals(ReasonCode.NOT_READY,f.buy(ShopService.Action.BUY_WEAPON,"armor_1").reason);
    assertEquals(20000,f.p.wallet.balance());
    assertEquals("knife",f.p.loadout.weapon(0).definition.id);
  }
}

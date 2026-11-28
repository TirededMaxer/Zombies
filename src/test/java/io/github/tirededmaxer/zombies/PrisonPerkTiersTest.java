package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.world.DoorService;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.Test;

/** Prison's health schedule on existing test geometry; not a playable Prison profile. */
public class PrisonPerkTiersTest {
  static final int[] PRICES = {500,1000,1500,2000,2500,3500,5000};

  static ProfileSnapshot profile() {
    JsonObject perks=DomainFixtures.PROFILE.document("perks-player-adopted");
    for (JsonElement element:perks.getAsJsonArray("perks")) {
      JsonObject row=element.getAsJsonObject();
      if (!row.get("id").getAsString().equals("extra_health")) continue;
      row.addProperty("max_level",7);
      row.addProperty("price",500);
      row.getAsJsonObject("effect").addProperty("max_health_add",4);
      JsonArray prices=new JsonArray();
      for (int value:PRICES) prices.add(value);
      row.add("level_prices",prices);
    }
    JsonObject economy=DomainFixtures.PROFILE.document("economy-adopted");
    economy.getAsJsonObject("perk_prices").addProperty("extra_health",500);
    JsonObject spatial=DomainFixtures.PROFILE.document("spatial-adopted");
    for (JsonElement element:spatial.getAsJsonArray("interactions")) {
      JsonObject row=element.getAsJsonObject();
      // The spatial source retains original option fields in its source object.
      JsonObject options=row.getAsJsonObject("source");
      if (options != null && options.has("perk")
          && options.get("perk").getAsString().equalsIgnoreCase("extra_health"))
        options.addProperty("gold",500);
    }
    Map<String,JsonElement> changed=new HashMap<>();
    changed.put("perks-player-adopted",perks);
    changed.put("economy-adopted",economy);
    changed.put("spatial-adopted",spatial);
    JsonObject holograms=DomainFixtures.PROFILE.document("holograms-adopted");
    for (JsonElement element:holograms.getAsJsonArray("entries")) {
      JsonObject row=element.getAsJsonObject();
      if (row.get("id").getAsString().equals("perk_3"))
        row.getAsJsonObject("params").addProperty("goldValue",500);
    }
    changed.put("holograms-adopted",holograms);
    return DomainFixtures.withDocuments(changed);
  }

  @Test public void allSevenPricesAndRomanLabelsRenderForBothLanguages() {
    ProfileSnapshot profile=profile();
    TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,71,profile);
    ShopContent.Product product=profile.shops.products.values().stream()
        .filter(p->p.kind==ShopContent.Kind.PERK && p.item.equals("extra_health")).findFirst().get();
    HologramRenderer renderer=new HologramRenderer(profile);
    DoorService doors=new DoorService(profile.spatial,f.world,f.regions,f.transactions);
    Frame frame=new Frame(f.buyer().id,UUID.randomUUID(),f.loop.matchId(),1,1);
    for (int owned=0;owned<7;owned++) {
      f.buyer().loadout.setPerk(0,owned==0?null:"extra_health",owned);
      for (String locale:Arrays.asList("zh_cn","en_us")) {
        String rendered=renderer.render(frame,locale,f.buyer(),product.center,f.regions,doors,
            true,f.economy.chest().renderView(),TextCatalog.Value.plain("Roller"),0).stream()
            .filter(m->m.role.equals("map_text") && product.id.equals(m.interaction))
            .map(m->m.text).collect(Collectors.joining("\n"));
        assertTrue(rendered,rendered.contains(UiRenderer.gold(PRICES[owned])));
        assertTrue(rendered,rendered.contains(UiRenderer.perkTierSuffix(owned+1,7)));
        assertFalse(rendered,rendered.contains("%"));
      }
      assertEquals(PRICES[owned],profile.shops.perkPrice("extra_health",owned+1));
    }
    f.buyer().loadout.setPerk(0,"extra_health",7);
    assertEquals(48,f.buyer().maxHealth(),0);
    assertEquals(" VII",UiRenderer.perkTierSuffix(7,7));
  }

  @Test public void oldMapsKeepTheirOriginalHealthLimitsAndFlatPrices() {
    ProfileSnapshot de=DomainFixtures.PROFILE;
    ProfileSnapshot bb=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader()))
        .compile("profiles/bad_blood_v1/profile-manifest.json");
    assertEquals(1,(int)de.shops.perkMaxLevels.get("extra_health"));
    assertEquals(3,(int)bb.shops.perkMaxLevels.get("extra_health"));
    assertEquals(1000,de.shops.perkPrice("extra_health",1));
    for (int level=1;level<=3;level++)assertEquals(1000,bb.shops.perkPrice("extra_health",level));
    io.github.tirededmaxer.zombies.player.PlayerSession deadEnd=DomainFixtures.player(1,
        new io.github.tirededmaxer.zombies.core.Vec3(0,70,0),de);
    io.github.tirededmaxer.zombies.player.PlayerSession badBlood=DomainFixtures.player(2,
        new io.github.tirededmaxer.zombies.core.Vec3(0,70,0),bb);
    deadEnd.loadout.setPerk(0,"extra_health",1);
    badBlood.loadout.setPerk(0,"extra_health",3);
    assertEquals(30,deadEnd.maxHealth(),0);
    assertEquals(32,badBlood.maxHealth(),0);
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Source1450 turret skill; old armor shop geometry and generic label states are explicit fixtures. */
public class PrisonSkillShopTest {
  static ProfileSnapshot profile() throws Exception {
    return PrisonSkillPrizeTest.profile(docs->{
      JsonObject spatial=DomainFixtures.PROFILE.document("spatial-adopted"),perks=DomainFixtures.PROFILE.document("perks-player-adopted"),
          economy=DomainFixtures.PROFILE.document("economy-adopted"),labels=DomainFixtures.PROFILE.document("holograms-adopted");
      JsonObject target=null;for(JsonElement e:spatial.getAsJsonArray("interactions"))if(e.getAsJsonObject().get("id").getAsString().equals("armor_1"))target=e.getAsJsonObject();
      JsonObject source=target.getAsJsonObject("source");JsonElement position=source.get("position");source.entrySet().clear();source.add("position",position);
      source.addProperty("skillType","DEPLOYABLE_TURRET");source.addProperty("purchasePrice",1450);source.addProperty("requires_buildable","deployable_turret");target.addProperty("kind","skill");
      JsonArray armor=perks.getAsJsonObject("armor").getAsJsonArray("shops");for(int i=armor.size()-1;i>=0;i--)
        if(armor.get(i).getAsJsonObject().getAsJsonObject("source").get("position").equals(position))armor.remove(i);
      JsonObject prototype=null;for(JsonElement e:labels.getAsJsonArray("entries"))if(e.getAsJsonObject().get("id").getAsString().equals("weapon_2"))prototype=e.getAsJsonObject();
      for(JsonElement e:labels.getAsJsonArray("entries"))if(e.getAsJsonObject().get("id").getAsString().equals("armor_1")) {
        JsonObject row=e.getAsJsonObject();row.add("line_keys",prototype.get("line_keys").deepCopy());row.add("state_sets",prototype.get("state_sets").deepCopy());
        row.add("params",prototype.get("params").deepCopy());row.getAsJsonObject("params").addProperty("weaponName","deployable_turret");row.getAsJsonObject("params").addProperty("goldValue",1450);
        row.addProperty("owned_price",0);row.addProperty("icon","TRIPWIRE_HOOK");
      }
      economy.getAsJsonObject("prices").addProperty("deployable_turret",1450);
      docs.put("spatial-adopted",spatial);docs.put("perks-player-adopted",perks);docs.put("economy-adopted",economy);docs.put("holograms-adopted",labels);
      try {docs.put("prison-buildables",PrisonWallShopTest.buildablesOnTestGeometry());}catch(Exception e){throw new RuntimeException(e);}
    },m->{JsonObject file=new JsonObject();file.addProperty("path","profiles/prison_v1/data/prison-buildables.json");m.getAsJsonArray("files").add(file);m.getAsJsonObject("expectedCounts").addProperty("documents",34);});
  }
  @Test public void gateAndMoneyAreCheckedBeforeReplacingSkillAndOneReceiptCannotResetCooldown() throws Exception {
    ProfileSnapshot p=profile();boolean[] unlocked={false};ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,p,id->unlocked[0]);
    WeaponInstance knife=f.p.loadout.weapon(0),pistol=f.p.loadout.weapon(1);SkillInstance heal=new SkillInstance(new UUID(95,1),p.skills.get("heal"));f.p.loadout.replaceSkill(heal);
    assertEquals(ReasonCode.NOT_READY,f.buy(ShopService.Action.BUY_SKILL,"armor_1").reason);assertSame(heal,f.p.loadout.skill());assertEquals(20000,f.p.wallet.balance());
    unlocked[0]=true;
    assertTrue(f.transactions.execute(UUID.randomUUID(),"fixture-spend",f.p.wallet,19999,new TransactionService.Mutation() {
      public ReasonCode validate(){return ReasonCode.OK;}public void commit(){}public void rollback(){}
    }).accepted());
    assertEquals(ReasonCode.INSUFFICIENT_GOLD,f.buy(ShopService.Action.BUY_SKILL,"armor_1").reason);assertSame(heal,f.p.loadout.skill());f.p.wallet.credit(20000);
    ShopService.Request request=f.request(ShopService.Action.BUY_SKILL,"armor_1");TransactionService.Receipt result=f.run(request);assertEquals(1450,result.chargedGold);
    SkillInstance turret=f.p.loadout.skill();assertEquals("deployable_turret",turret.definition.id);assertSame(knife,f.p.loadout.weapon(0));assertSame(pistol,f.p.loadout.weapon(1));
    assertEquals(ReasonCode.OK,turret.use(100));long remaining=turret.remaining(100);assertSame(result,f.run(request));assertSame(turret,f.p.loadout.skill());assertEquals(remaining,turret.remaining(100));
    long gold=f.p.wallet.balance();assertEquals(ReasonCode.ALREADY_OWNED,f.buy(ShopService.Action.BUY_SKILL,"armor_1").reason);assertEquals(gold,f.p.wallet.balance());assertEquals(1,f.shops.events().size());assertEquals("SkillPurchased",f.shops.events().get(0).kind);
  }
  @Test public void wrongActionCannotBuyTheSkillAndConfiguredItemIsNotAChestReward() throws Exception {
    ProfileSnapshot p=profile();ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,p,id->true);
    assertEquals(ReasonCode.INVALID_TARGET,f.buy(ShopService.Action.BUY_WEAPON,"armor_1").reason);
    assertEquals(ReasonCode.INVALID_TARGET,f.buy(ShopService.Action.REFILL,"armor_1").reason);assertNull(f.p.loadout.skill());assertEquals(20000,f.p.wallet.balance());
    assertFalse(p.chest.pool.contains("deployable_turret"));assertEquals(ShopContent.Kind.SKILL,p.shops.products.get("armor_1").kind);
  }
  @Test public void sourceSkillNameAndModelRenderBeforeAndAfterPurchase() throws Exception {
    ProfileSnapshot p=profile();TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,71,p);
    PlayerSession player=f.buyer();player.move(p.spatial.interactions.get("armor_1").stand);
    HologramRenderer renderer=new HologramRenderer(p);DoorService doors=new DoorService(p.spatial,f.world,f.regions,f.transactions);
    for(int state=0;state<2;state++) {
      List<HologramRenderer.Model> rows=renderer.render(UiProjectionTest.frame(player),"en_us",player,player.feet(),f.regions,doors,true,f.economy.chest().renderView(),TextCatalog.Value.plain("Player"),100);
      assertTrue(rows.stream().anyMatch(r->r.text.contains("Deployable Turret")));
      assertTrue(rows.stream().anyMatch(r->r.icon!=null && r.icon.material==UiContent.Material.TRIPWIRE_HOOK));
      if(state==0)player.loadout.replaceSkill(new SkillInstance(new UUID(96,1),p.skills.get("deployable_turret")));
    }
  }
}

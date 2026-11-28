package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.v1_8_R3.NBTTagCompound;
import org.junit.Test;

/** Real chest/economy/UI graph on explicit old test geometry, not a Prison world/odds fixture. */
public class PrisonSkillPrizeTest {
  static JsonObject resource() throws Exception {
    try (Reader r=new InputStreamReader(PrisonSkillPrizeTest.class.getResourceAsStream(
        "/profiles/prison_v1/data/prison-skills.json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }

  static ProfileSnapshot profile() throws Exception {return profile(docs->{},manifest->{});}

  static ProfileSnapshot profile(java.util.function.Consumer<Map<String,JsonElement>> edit,
      java.util.function.Consumer<JsonObject> manifestEdit) throws Exception {
    Map<String,JsonElement> docs=new HashMap<>();
    JsonObject skills=resource(), catalog=DomainFixtures.PROFILE.document("ui-catalog"),
        layouts=DomainFixtures.PROFILE.document("ui-layouts"),
        chest=DomainFixtures.PROFILE.document("chest-migration");
    for(JsonElement e:skills.getAsJsonArray("texts"))catalog.getAsJsonArray("entries").add(e);
    for(JsonElement e:layouts.getAsJsonObject("inventory").getAsJsonArray("alive"))
      if(e.getAsJsonObject().get("slot").getAsInt()==4)
        e.getAsJsonObject().addProperty("content","SKILL");
    JsonObject pool=chest.getAsJsonObject("prize_pool");
    JsonArray prizes=new JsonArray();prizes.add("heal");prizes.add("lightning_rod");
    pool.add("skills",prizes);
    pool.getAsJsonObject("weights").addProperty("heal",1);
    pool.getAsJsonObject("weights").addProperty("lightning_rod",1);
    docs.put("prison-skills",skills);docs.put("ui-catalog",catalog);
    docs.put("ui-layouts",layouts);docs.put("chest-migration",chest);
    edit.accept(docs);
    return DomainFixtures.withDocuments(docs,manifest->{
      manifest.addProperty("profileId","prison_v1");
      JsonObject file=new JsonObject();
      file.addProperty("path","profiles/prison_v1/data/prison-skills.json");
      manifest.getAsJsonArray("files").add(file);
      JsonObject counts=manifest.getAsJsonObject("expectedCounts");
      counts.addProperty("documents",33);counts.addProperty("skillFamilies",3);
      counts.addProperty("chestPool",9);
      manifestEdit.accept(manifest);
    });
  }

  static long seed(ProfileSnapshot p,String prize) {
    for(long seed=0;seed<1000;seed++)
      if(p.chest.pool.get(DeterministicRandom.stream(seed,"chestPrize")
          .nextInt(p.chest.pool.size())).equals(prize))return seed;
    throw new AssertionError("No prize seed");
  }

  static class Fixture {
    final ProfileSnapshot profile;
    final TeamMachineIntegrationTest.Fixture f;
    final ChestController chest;
    Fixture(String prize) throws Exception {
      profile=profile();f=new TeamMachineIntegrationTest().new Fixture(1,seed(profile,prize),profile);
      chest=f.economy.chest();f.buyer().move(chest.site().stand);
    }
    ChestController.Request request(ChestController.Action action,UUID tx) {
      PlayerSession p=f.buyer();
      return new ChestController.Request(UUID.randomUUID(),f.loop.matchId(),p.id,
          f.loop.connectionGeneration(p.id),chest.site().id,chest.generation(),action,tx);
    }
    TransactionService.Receipt run(ChestController.Request r) {
      TransactionService.Receipt[] result={null};
      assertTrue(f.loop.submit(r.actor,++f.input,r.connection,"skill-prize-"+f.input,
          EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE,MatchStateMachine.State.INTERMISSION),
          false,()->result[0]=f.economy.chest(r)));
      f.loop.tick();assertNotNull(result[0]);return result[0];
    }
    ChestController.Transaction open() {
      assertTrue(run(request(ChestController.Action.OPEN,null)).accepted());
      return chest.transaction();
    }
    TransactionService.Receipt claim(ChestController.Transaction tx) {
      return run(request(ChestController.Action.CLAIM,tx.receipt));
    }
  }

  @Test public void bothSkillPrizesEnterSlotFiveWithoutReplacingAnyGunOrMelee() throws Exception {
    for(String prize:Arrays.asList("heal","lightning_rod")) {
      Fixture t=new Fixture(prize);PlayerSession p=t.f.buyer();
      WeaponInstance knife=p.loadout.weapon(0),pistol=p.loadout.weapon(1);
      WeaponInstance gun=new WeaponInstance(UUID.randomUUID(),t.profile.weapon("rifle"),1);
      p.loadout.replaceWeapon(2,gun);p.loadout.select(2);
      ChestController.Transaction tx=t.open();assertEquals(prize,tx.prize);
      t.f.to(tx.award);
      ChestController.Request request=t.request(ChestController.Action.CLAIM,tx.receipt);
      TransactionService.Receipt receipt=t.run(request);assertTrue(receipt.accepted());
      SkillInstance skill=p.loadout.skill();assertEquals(prize,skill.definition.id);
      assertEquals(0,skill.remaining(t.f.loop.clock().simulationTick()));
      assertSame(receipt,t.run(request));assertSame(skill,p.loadout.skill());
      assertSame(knife,p.loadout.weapon(0));assertSame(pistol,p.loadout.weapon(1));
      assertSame(gun,p.loadout.weapon(2));assertEquals(2,p.loadout.selectedSlot());
      ChestController.Claim claim=t.f.chestEvents.values().stream()
          .filter(e->e.kind.equals("ChestClaimed")).findFirst().get().claim;
      assertNull(claim.weapon);assertEquals(prize,claim.skill);
      assertEquals(skill.id,claim.skillInstance);assertEquals(4,claim.slot);
      assertEquals(1,t.f.chestEvents.values().stream().filter(e->e.kind.equals("ChestClaimed")).count());
      assertTrue(t.f.faults.toString(),t.f.faults.isEmpty());
    }
  }

  @Test public void aDifferentSkillReplacesOnlyTheSkillAndSameSkillPreservesItsCooldown() throws Exception {
    Fixture t=new Fixture("heal");PlayerSession p=t.f.buyer();
    SkillInstance existing=new SkillInstance(UUID.randomUUID(),t.profile.skills.get("lightning_rod"));
    p.loadout.replaceSkill(existing);p.loadout.setPerk(0,"speed");
    ChestController.Transaction tx=t.open();t.f.to(tx.award);
    assertTrue(t.claim(tx).accepted());assertNotSame(existing,p.loadout.skill());
    assertTrue(p.loadout.hasPerk("speed"));
    Fixture duplicate=new Fixture("heal");
    SkillInstance owned=new SkillInstance(UUID.randomUUID(),duplicate.profile.skills.get("heal"));
    duplicate.f.buyer().loadout.replaceSkill(owned);
    ChestController.Transaction repeat=duplicate.open();duplicate.f.to(repeat.award);
    long tick=duplicate.f.loop.clock().simulationTick();assertEquals(ReasonCode.OK,owned.use(tick));
    assertEquals(ReasonCode.ALREADY_OWNED,duplicate.claim(repeat).reason);
    assertSame(owned,duplicate.f.buyer().loadout.skill());
    assertEquals(repeat.deadline,duplicate.chest.transaction().deadline);
    assertEquals(600-(duplicate.f.loop.clock().simulationTick()-tick),
        owned.remaining(duplicate.f.loop.clock().simulationTick()));
  }

  @Test public void readyCooldownAndInventoryUseSkillIdentityAndNativeTagsInBothLanguages() throws Exception {
    ProfileSnapshot profile=profile();UiRenderer renderer=new UiRenderer(profile);
    PlayerSession p=DomainFixtures.player(1,new Vec3(0,65,0),profile);
    for(String id:profile.skills.keySet())for(String locale:Arrays.asList("en_us","zh_cn")) {
      SkillInstance skill=new SkillInstance(UUID.randomUUID(),profile.skills.get(id));p.loadout.replaceSkill(skill);
      LegacyPacketSender.Frame frame=UiProjectionTest.frame(p);
      ItemView ready=renderer.skill(frame,locale,skill,100);
      assertEquals(profile.ui.skills.get(id).material,ready.material);
      assertEquals(1,ready.amount);assertEquals(ItemView.Kind.SKILL,ready.identity.kind);
      assertEquals(id,ready.skill);assertNull(ready.weapon);
      NBTTagCompound tag=NativeUiItems.compound(ready).getCompound("tag");
      assertEquals(id,tag.getString("zombies.skill"));assertFalse(tag.hasKey("zombies.weapon"));
      assertEquals(skill.id.toString(),tag.getString("zombies.instance"));
      assertEquals(ReasonCode.OK,skill.use(100));
      ItemView cooldown=renderer.skill(frame,locale,skill,101);
      assertEquals(UiContent.Material.GUNPOWDER,cooldown.material);
      assertEquals((skill.definition.cooldownTicks+18)/20,cooldown.amount);
      assertTrue(cooldown.name.startsWith("\u00a7c"));assertTrue(ItemView.sameIdentity(ready,cooldown));
      assertEquals(ReasonCode.COOLDOWN,skill.use(101));
      UiRenderer.Inventory inv=renderer.inventory(frame,locale,UiContent.InventoryState.ALIVE,p,101);
      assertTrue(ItemView.sameIdentity(cooldown,inv.contents.get(4)));
      ItemView end=renderer.skill(frame,locale,skill,100+skill.definition.cooldownTicks);
      assertEquals(ready.material,end.material);assertEquals(ready.name,end.name);
      LifeStateMachine life=DomainFixtures.life(p);LifeStateMachine.Snapshot alive=life.snapshot();
      assertTrue(life.damage(p.id,1000,0,100)>0);
      assertNull(renderer.inventory(frame,locale,UiContent.InventoryState.DOWNED,p,101).contents.get(4));
      life.undo(alive);
    }
  }

  @Test public void chestRollAndAwardHologramsRenderSkillNamesAndModels() throws Exception {
    for(String prize:Arrays.asList("heal","lightning_rod")) {
      Fixture t=new Fixture(prize);ChestController.Transaction tx=t.open();
      HologramRenderer renderer=new HologramRenderer(t.profile);
      DoorService doors=new DoorService(t.profile.spatial,t.f.world,t.f.regions,t.f.transactions);
      boolean seen=false;
      while(t.f.loop.clock().simulationTick()<=tx.award+1) {
        List<HologramRenderer.Model> models=renderer.render(UiProjectionTest.frame(t.f.buyer()),"en_us",
            t.f.buyer(),t.chest.site().center,t.f.regions,doors,true,t.chest.renderView(),
            TextCatalog.Value.plain("Player"),t.f.loop.clock().simulationTick());
        for(HologramRenderer.Model m:models)
          if(m.icon!=null && m.icon.material==t.profile.ui.skills.get(prize).material)seen=true;
        t.f.loop.tick();
      }
      assertTrue("Skill award model is visible",seen);
      assertTrue(t.f.faults.toString(),t.f.faults.isEmpty());
    }
  }

  @Test public void expiredSkillPrizeDoesNotGrantOwnership() throws Exception {
    Fixture t=new Fixture("heal");ChestController.Transaction tx=t.open();
    t.f.to(tx.deadline+1);assertNull(t.f.buyer().loadout.skill());
    assertEquals(ChestController.TransactionStage.EXPIRED,t.chest.transactions().get(0).stage);
    assertEquals(ReasonCode.EXPIRED,t.claim(tx).reason);
  }

  @Test public void failedSkillClaimRestoresThePreviousSkillAndAwardForRetry() throws Exception {
    Fixture t=new Fixture("heal");PlayerSession p=t.f.buyer();
    SkillInstance old=new SkillInstance(UUID.randomUUID(),t.profile.skills.get("lightning_rod"));
    p.loadout.replaceSkill(old);
    ChestController.Transaction tx=t.open();t.f.to(tx.award+1);
    long tick=t.f.loop.clock().simulationTick();old.use(tick);
    java.lang.reflect.Field sequence=ChestController.class.getDeclaredField("sequence");
    sequence.setAccessible(true);long saved=sequence.getLong(t.chest);
    sequence.setLong(t.chest,Long.MAX_VALUE);
    assertEquals(ReasonCode.TECHNICAL_ERROR,t.claim(tx).reason);
    assertSame(old,p.loadout.skill());assertEquals(tx.receipt,t.chest.transaction().receipt);
    assertEquals(ChestController.Stage.CLAIMABLE,t.chest.stage());
    assertEquals(400-(t.f.loop.clock().simulationTick()-tick),
        old.remaining(t.f.loop.clock().simulationTick()));
    assertFalse(t.f.chestEvents.values().stream().anyMatch(e->e.kind.equals("ChestClaimed")));
    sequence.setLong(t.chest,saved);t.f.ticks(4);
    assertTrue(t.claim(tx).accepted());assertEquals("heal",p.loadout.skill().definition.id);
  }

  @Test public void snapshotsRestoreSkillIdentityAndCooldownAndNewMatchClearsIt() throws Exception {
    ProfileSnapshot profile=profile();PlayerSession p=DomainFixtures.player(1,new Vec3(0,65,0),profile);
    SkillInstance original=new SkillInstance(UUID.randomUUID(),profile.skills.get("heal"));
    p.loadout.replaceSkill(original);Loadout.Snapshot initial=p.loadout.snapshot();
    original.use(50);Loadout.Snapshot cooling=p.loadout.snapshot();
    p.loadout.replaceSkill(new SkillInstance(UUID.randomUUID(),profile.skills.get("lightning_rod")));
    p.loadout.undo(cooling);assertSame(original,p.loadout.skill());assertEquals(550,original.remaining(100));
    p.loadout.undo(initial);assertEquals(0,original.remaining(100));
    p.loadout.resetForMatch();assertNull(p.loadout.skill());
  }

  @Test public void invalidSkillPoolRoleAndForeignProfileAreRejected() throws Exception {
    assertThrows(DefinitionException.class,()->profile(docs->{
      docs.get("chest-migration").getAsJsonObject().getAsJsonObject("prize_pool")
          .getAsJsonArray("skills").set(0,new JsonPrimitive("deployable_turret"));
    },m->{}));
    assertThrows(DefinitionException.class,()->profile(docs->{
      for(JsonElement e:docs.get("ui-layouts").getAsJsonObject().getAsJsonObject("inventory").getAsJsonArray("alive"))
        if(e.getAsJsonObject().get("slot").getAsInt()==4)e.getAsJsonObject().addProperty("content","EMPTY");
    },m->{}));
    assertThrows(DefinitionException.class,()->profile(docs->{},m->m.addProperty("profileId","bad_blood_v1")));
    assertTrue(DomainFixtures.PROFILE.skills.isEmpty());
    ProfileSnapshot blood=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader()))
        .compile("profiles/bad_blood_v1/profile-manifest.json");
    assertTrue(blood.skills.isEmpty());assertTrue(blood.chest.skillPrizes.isEmpty());
  }
}

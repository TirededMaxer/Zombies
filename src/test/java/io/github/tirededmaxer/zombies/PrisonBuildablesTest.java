package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

public class PrisonBuildablesTest {
  private static JsonObject source() throws Exception {
    try (Reader r = new InputStreamReader(Objects.requireNonNull(
        PrisonBuildablesTest.class.getResourceAsStream(
            "/profiles/prison_v1/data/prison-buildables.json")), StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }

  private static final class Fixture implements PrisonBuildables.Port {
    final PlayerSession a = DomainFixtures.player(1, new Vec3(0, 70, 0));
    final PlayerSession b = DomainFixtures.player(2, new Vec3(1, 70, 0));
    final LifeStateMachine life = DomainFixtures.life(a, b);
    final TransactionService transactions = new TransactionService();
    final PrisonBuildableContent content;
    final PrisonBuildables buildables;
    final Set<String> hidden = new HashSet<>();
    ReasonCode pickupGuard = ReasonCode.OK, craftGuard = ReasonCode.OK;
    boolean failRemove, failRestore;
    int next;

    Fixture() throws Exception {
      content = new PrisonBuildableContent(source());
      buildables = new PrisonBuildables(new UUID(10,1), content, life, transactions, this);
    }

    UUID receipt() { return new UUID(20, ++next); }
    TransactionService.Receipt collect(String id) {
      return buildables.collect(receipt(), a, id, true);
    }
    TransactionService.Receipt craft(String id) {
      return buildables.craft(receipt(), b, id, true);
    }
    public ReasonCode collect(PlayerSession actor, PrisonBuildableContent.Part part) {
      return pickupGuard;
    }
    public ReasonCode craft(PlayerSession actor, PrisonBuildableContent.Recipe recipe) {
      return craftGuard;
    }
    public void removePart(String id) {
      hidden.add(id);
      if (failRemove) throw new IllegalStateException("partial native part removal");
    }
    public void restorePart(String id) {
      if (failRestore) throw new IllegalStateException("native restore failed");
      hidden.remove(id);
    }
  }

  @Test public void recipesCoverAllNineteenPartsAndKeepAlternativeRegions() throws Exception {
    PrisonBuildableContent c = new PrisonBuildableContent(source());
    assertEquals(19, c.parts.size());
    assertEquals(6, c.recipes.size());
    assertEquals(100, c.goldPerPartPerPlayer);
    assertTrue(c.recipes.get("green_key_pass").automatic);
    assertFalse(c.recipes.get("yellow_key_pass").automatic);
    assertEquals(new HashSet<>(Arrays.asList("yard", "the_courts")),
        c.parts.get("broken_key_pass").regions);
    assertEquals(4, c.recipes.get("deployable_turret").parts.size());
    assertEquals(4, c.recipes.get("the_baller").parts.size());
    JsonObject invalid = source();
    invalid.addProperty("profileId", "bad_blood_v1");
    try { new PrisonBuildableContent(invalid); fail(); }
    catch (DefinitionException expected) { assertTrue(expected.getMessage().contains("Not a Prison")); }
  }

  @Test public void greenPickupUnlocksForTeamAndEachPartPaysExactlyOnce() throws Exception {
    Fixture f = new Fixture();
    UUID id = f.receipt();
    TransactionService.Receipt first = f.buildables.collect(id,f.a,"green_key_pass",true);
    assertTrue(first.accepted());
    assertEquals(0,first.chargedGold);
    assertTrue(f.buildables.unlocked("green_key_pass"));
    assertEquals(100,f.a.wallet.balance());
    assertEquals(100,f.b.wallet.balance());
    assertSame(first,f.buildables.collect(id,f.a,"green_key_pass",true));
    assertEquals(ReasonCode.ALREADY_OWNED,f.collect("green_key_pass").reason);
    assertEquals(ReasonCode.STALE_SESSION,
        f.buildables.collect(id,f.b,"green_key_pass",true).reason);
    assertEquals(100,f.a.wallet.balance());
    assertEquals(100,f.b.wallet.balance());
    assertEquals(2,f.buildables.drainEvents().size());
    assertTrue(f.buildables.drainEvents().isEmpty());
  }

  @Test public void teammatesSharePartsButMustCraftCompositeKeyAtAValidTable() throws Exception {
    Fixture f = new Fixture();
    assertEquals(ReasonCode.NOT_READY,f.craft("yellow_key_pass").reason);
    assertTrue(f.collect("faded_yellow_key_pass").accepted());
    assertTrue(f.buildables.collect(f.receipt(),f.b,"yellow_ink",true).accepted());
    assertTrue(f.collect("sharpened_tool").accepted());
    assertFalse(f.buildables.unlocked("yellow_key_pass"));
    f.craftGuard = ReasonCode.TOO_FAR;
    assertEquals(ReasonCode.TOO_FAR,f.craft("yellow_key_pass").reason);
    f.craftGuard = ReasonCode.OK;
    assertTrue(f.craft("yellow_key_pass").accepted());
    assertTrue(f.buildables.unlocked("yellow_key_pass"));
    assertEquals(ReasonCode.ALREADY_OWNED,f.craft("yellow_key_pass").reason);
    assertEquals(300,f.a.wallet.balance());
    assertEquals(300,f.b.wallet.balance());
    assertFalse(f.buildables.unlocked("red_key_pass"));
  }

  @Test public void fourthBasketballUnlocksImmediatelyWithoutCraftingAndRollbackDoesNotLoseEarlierParts() throws Exception {
    Fixture f=new Fixture();List<String> balls=new ArrayList<>(f.content.recipes.get("the_baller").parts);
    assertTrue(f.content.recipes.get("the_baller").automatic);
    for(int i=0;i<3;i++) {
      assertTrue(f.collect(balls.get(i)).accepted());
      assertFalse(f.buildables.unlocked("the_baller"));
    }
    f.buildables.drainEvents();f.failRemove=true;
    assertEquals(ReasonCode.TECHNICAL_ERROR,f.collect(balls.get(3)).reason);
    assertEquals(3,f.buildables.collectedParts().size());assertFalse(f.buildables.unlocked("the_baller"));
    assertEquals(300,f.a.wallet.balance());assertTrue(f.buildables.drainEvents().isEmpty());
    f.failRemove=false;UUID last=f.receipt();
    TransactionService.Receipt receipt=f.buildables.collect(last,f.a,balls.get(3),true);
    assertTrue(receipt.accepted());assertTrue(f.buildables.unlocked("the_baller"));
    assertSame(receipt,f.buildables.collect(last,f.a,balls.get(3),true));
    assertEquals(400,f.a.wallet.balance());assertEquals(400,f.b.wallet.balance());
    assertEquals(2,f.buildables.drainEvents().size());
    assertEquals(ReasonCode.INVALID_TARGET,f.craft("the_baller").reason);
  }

  @Test public void committedFeedbackRetainsPickupCountsAndSuppressesAutomaticCompletionDuplicate() throws Exception {
    Fixture f=new Fixture();PrisonCraftingContent ui;
    try(Reader r=new FileReader("docs/implementation-kit/prison/data/prison-crafting-ui.json")) {
      ui=new PrisonCraftingContent(JsonParser.parseReader(r).getAsJsonObject(),f.content);
    }
    TextCatalog texts=new TextCatalog(ui);
    f.collect("faded_yellow_key_pass");f.collect("yellow_ink");f.collect("sharpened_tool");
    List<PrisonBuildables.Event> events=f.buildables.drainEvents();
    assertEquals(3,events.size());assertEquals(1,events.get(0).collected);assertEquals(2,events.get(1).collected);
    PrisonBuildableFeedback.Message first=PrisonBuildableFeedback.message(events.get(0),f.content,ui,"en_us",TextCatalog.Value.plain("Alice"));
    assertEquals("§7Alice collected Faded Yellow Key Pass! §8(1/3)",texts.render(first.key,"en_us",first.context));
    PrisonBuildableFeedback.Message complete=PrisonBuildableFeedback.message(events.get(2),f.content,ui,"en_us",TextCatalog.Value.plain("Alice"));
    assertEquals("prison.parts_complete",complete.key);
    assertTrue(texts.render(complete.key,"en_us",complete.context).contains("Yellow Key Pass"));
    f.craft("yellow_key_pass");
    PrisonBuildableFeedback.Message crafted=PrisonBuildableFeedback.message(f.buildables.drainEvents().get(0),f.content,ui,"zh_cn",TextCatalog.Value.plain("Alice"));
    assertEquals("prison.buildable_crafted",crafted.key);assertTrue(texts.render(crafted.key,"zh_cn",crafted.context).contains("制作了"));
    f.collect("green_key_pass");events=f.buildables.drainEvents();
    assertNull(PrisonBuildableFeedback.message(events.get(0),f.content,ui,"en_us",TextCatalog.Value.plain("Alice")));
    PrisonBuildableFeedback.Message green=PrisonBuildableFeedback.message(events.get(1),f.content,ui,"en_us",TextCatalog.Value.plain("§cAlice\n%partName%"));
    String rendered=texts.render(green.key,"en_us",green.context);
    assertFalse(rendered.contains("§cAlice"));assertFalse(rendered.contains("\n"));
    assertTrue(rendered.contains("collected a §aGreen Key Pass"));
    for(String ball:f.content.recipes.get("the_baller").parts)f.collect(ball);
    events=f.buildables.drainEvents();assertEquals(5,events.size());
    assertNull(PrisonBuildableFeedback.message(events.get(3),f.content,ui,"en_us",TextCatalog.Value.plain("Alice")));
    PrisonBuildableFeedback.Message baller=PrisonBuildableFeedback.message(events.get(4),f.content,ui,"en_us",TextCatalog.Value.plain("Alice"));
    String ballerText=texts.render(baller.key,"en_us",baller.context);
    assertEquals("Alice collected a Baller for the team!",org.bukkit.ChatColor.stripColor(ballerText));
    assertTrue(ballerText.contains("§6Baller"));
    assertFalse(new TextCatalog(DomainFixtures.PROFILE).keys().contains("prison.part_collected"));
  }

  @Test public void closedAreaAndWrongActorCannotCollectOrRewardTheTeam() throws Exception {
    Fixture f = new Fixture();
    f.pickupGuard = ReasonCode.NOT_ACCESSIBLE;
    assertEquals(ReasonCode.NOT_ACCESSIBLE,f.collect("green_key_pass").reason);
    f.pickupGuard = ReasonCode.OK;
    PlayerSession foreign = DomainFixtures.player(999,new Vec3(0,70,0));
    assertEquals(ReasonCode.STALE_SESSION,
        f.buildables.collect(f.receipt(),foreign,"green_key_pass",true).reason);
    assertEquals(ReasonCode.INVALID_TARGET,f.collect("not_a_part").reason);
    assertEquals(ReasonCode.WRONG_STATE,
        f.buildables.collect(f.receipt(),f.a,"green_key_pass",false).reason);
    assertTrue(f.hidden.isEmpty());
    assertEquals(0,f.a.wallet.balance());
    assertEquals(0,f.b.wallet.balance());
  }

  @Test public void downedTeammateReceivesRewardButCannotCollectAndLeaverIsExcluded() throws Exception {
    Fixture f = new Fixture();
    f.life.damage(f.b.id,100,0,60);
    assertEquals(PlayerSession.LifeState.DOWNED,f.b.life());
    assertEquals(ReasonCode.NOT_ALIVE,
        f.buildables.collect(f.receipt(),f.b,"green_key_pass",true).reason);
    assertTrue(f.collect("green_key_pass").accepted());
    assertEquals(100,f.b.wallet.balance());
    f.life.disconnect(f.b.id,true);
    assertTrue(f.collect("yellow_ink").accepted());
    assertEquals(200,f.a.wallet.balance());
    assertEquals(100,f.b.wallet.balance());
  }

  @Test public void partialWorldFailureRollsBackAllWalletsUnlocksAndEvents() throws Exception {
    Fixture f = new Fixture();
    f.failRemove = true;
    assertEquals(ReasonCode.TECHNICAL_ERROR,f.collect("green_key_pass").reason);
    assertEquals(0,f.a.wallet.balance());
    assertEquals(0,f.b.wallet.balance());
    assertFalse(f.buildables.collected("green_key_pass"));
    assertFalse(f.buildables.unlocked("green_key_pass"));
    assertTrue(f.hidden.isEmpty());
    assertTrue(f.buildables.drainEvents().isEmpty());
    f.failRemove = false;
    assertTrue(f.collect("green_key_pass").accepted());
    assertEquals(100,f.a.wallet.balance());
    assertEquals(100,f.b.wallet.balance());
  }

  @Test public void worldRollbackFailureRetainsTheActualFailure() throws Exception {
    Fixture f = new Fixture();
    f.failRemove = f.failRestore = true;
    try { f.collect("green_key_pass"); fail(); }
    catch (TransactionService.TransactionFault expected) {
      assertEquals("partial native part removal",expected.getCause().getMessage());
      assertEquals(1,expected.getCause().getSuppressed().length);
    }
    assertEquals(0,f.a.wallet.balance());
    assertEquals(0,f.b.wallet.balance());
    assertFalse(f.buildables.unlocked("green_key_pass"));
  }

  @Test public void everyRecipeCanBeCompletedAndASecondMatchHasFreshProgress() throws Exception {
    Fixture f = new Fixture();
    for (String id : f.content.parts.keySet()) assertTrue(f.collect(id).accepted());
    for (PrisonBuildableContent.Recipe recipe : f.content.recipes.values()) {
      if (!recipe.automatic) assertTrue(f.craft(recipe.id).accepted());
      assertTrue(f.buildables.unlocked(recipe.id));
    }
    assertEquals(1900,f.a.wallet.balance());
    assertEquals(1900,f.b.wallet.balance());
    f.buildables.terminate();
    assertTrue(f.buildables.collectedParts().isEmpty());
    assertEquals(ReasonCode.WRONG_STATE,f.collect("green_key_pass").reason);
    Fixture fresh = new Fixture();
    assertFalse(fresh.buildables.unlocked("green_key_pass"));
    assertTrue(fresh.collect("green_key_pass").accepted());
  }
}

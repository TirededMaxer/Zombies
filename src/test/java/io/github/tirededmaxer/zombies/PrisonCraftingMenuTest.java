package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.junit.Test;

/** Actual menu registry, P5 queue, recipes and native NBT; arena geometry uses an explicit old-map process fixture. */
public class PrisonCraftingMenuTest {
  private static JsonObject read(String file) throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get(file),StandardCharsets.UTF_8)) {return JsonParser.parseReader(r).getAsJsonObject();}
  }
  private static final class Fixture implements PrisonBuildables.Port,PrisonCraftingActions.Port {
    final ArenaEventLoopTest.Fixture arena=new ArenaEventLoopTest().new Fixture(1,"normal");
    final PlayerSession actor=arena.players.get(0);
    final PrisonBuildableContent content;
    final PrisonCraftingContent layout;
    final PrisonBuildables progress;
    final PrisonCraftingMenu renderer;
    final UiMenuSessions menus=new UiMenuSessions(f->arena.loop.currentConnection(f.viewer,f.connection),()->++arena.sequence);
    final PrisonCraftingActions actions;
    final LegacyPacketSender.Frame frame=MenuBookActionsTest.frame(arena.loop,actor);
    final List<ReasonCode> results=new ArrayList<>();
    ReasonCode nativeGuard=ReasonCode.OK;
    String guardedTable;
    Fixture() throws Exception {
      content=new PrisonBuildableContent(read("src/main/resources/profiles/prison_v1/data/prison-buildables.json"));
      layout=new PrisonCraftingContent(read("docs/implementation-kit/prison/data/prison-crafting-ui.json"),content);
      progress=new PrisonBuildables(arena.loop.matchId(),content,arena.life,new TransactionService(),this);
      renderer=new PrisonCraftingMenu(layout,content,progress);
      actions=new PrisonCraftingActions(arena.loop,menus,progress,this);
    }
    void parts() {for(String p:Arrays.asList("faded_yellow_key_pass","yellow_ink","sharpened_tool"))
      assertTrue(progress.collect(UUID.randomUUID(),actor,p,true).accepted());}
    UiRenderer.Menu open(String locale) {
      UiRenderer.Menu menu=renderer.render(frame,locale,UUID.randomUUID(),0,"workbench_29");menus.open(menu);return menu;
    }
    UiMenuSessions.Intent click(UiRenderer.Menu menu,int slot) {return menus.click(frame,menu.nonce,menu.revision,slot).get();}
    public ReasonCode collect(PlayerSession p,PrisonBuildableContent.Part part) {return ReasonCode.OK;}
    public ReasonCode craft(PlayerSession p,PrisonBuildableContent.Recipe recipe) {return ReasonCode.OK;}
    public void removePart(String id) {}
    public void restorePart(String id) {}
    public ReasonCode guard(LegacyPacketSender.Frame f,String table) {guardedTable=table;return nativeGuard;}
    public void close(LegacyPacketSender.Frame f,UUID nonce) {menus.close(f,nonce);}
    public void result(UiMenuSessions.Intent i,ReasonCode r) {results.add(r);}
  }

  @Test public void liveProjectionShowsFourManualRecipesAndBothLanguages() throws Exception {
    Fixture f=new Fixture();UiRenderer.Menu en=f.open("en_us");
    assertEquals(27,en.contents.size());assertEquals(5,en.actions.size());assertEquals("workbench_29",en.interaction);
    assertTrue(en.contents.get(11).lore.contains("\u00a7c[-] Yellow Ink"));
    f.parts();UiRenderer.Menu ready=f.renderer.render(f.frame,"zh_cn",en.nonce,1,en.interaction);
    assertTrue(ready.contents.get(11).lore.contains("\u00a7e点击合成！"));
    assertTrue(ready.contents.get(11).lore.contains("\u00a7a[+] 黄色墨水"));
    f.menus.refresh(ready);assertTrue(f.actions.submit(f.click(ready,11)));f.arena.loop.tick();
    assertTrue(f.progress.unlocked("yellow_key_pass"));
    UiRenderer.Menu crafted=f.renderer.render(f.frame,"en_us",en.nonce,2,en.interaction);
    assertTrue(crafted.contents.get(11).lore.contains("\u00a7aCrafted"));
    assertEquals(300,f.actor.wallet.balance());
    assertEquals("minecraft:record_13",NativeUiItems.compound(crafted.contents.get(11)).getString("id"));
  }

  @Test public void acceptedIntentKeepsTableAcrossRefreshAndCommitsOnlyInInputPhase() throws Exception {
    Fixture f=new Fixture();f.parts();UiRenderer.Menu menu=f.open("en_us");
    assertTrue(f.actions.submit(f.click(menu,11)));assertFalse(f.progress.unlocked("yellow_key_pass"));
    f.menus.refresh(f.renderer.render(f.frame,"en_us",menu.nonce,1,menu.interaction));f.arena.loop.tick();
    assertEquals("workbench_29",f.guardedTable);assertTrue(f.progress.unlocked("yellow_key_pass"));
    assertEquals(Collections.singletonList(ReasonCode.OK),f.results);
  }

  @Test public void changingTableWithinSameNonceOrUsingStaleRevisionCannotRetargetInput() throws Exception {
    Fixture f=new Fixture();UiRenderer.Menu menu=f.open("en_us");
    assertFalse(f.menus.click(f.frame,menu.nonce,9,11).isPresent());
    assertFalse(f.menus.click(f.frame,menu.nonce,0,0).isPresent());
    try {f.menus.refresh(f.renderer.render(f.frame,"en_us",menu.nonce,1,"workbench_34"));fail();}
    catch(IllegalArgumentException|IllegalStateException expected) {}
    assertTrue(f.menus.current(menu));
  }

  @Test public void closingAndReopeningDropsQueuedOldRecipe() throws Exception {
    Fixture f=new Fixture();f.parts();UiRenderer.Menu old=f.open("en_us");
    assertTrue(f.actions.submit(f.click(old,11)));f.menus.close(f.frame,old.nonce);f.open("en_us");
    f.arena.loop.tick();assertFalse(f.progress.unlocked("yellow_key_pass"));assertTrue(f.results.isEmpty());
  }

  @Test public void currentWorldRejectionAndMissingPartsNeverUnlockOrCharge() throws Exception {
    Fixture f=new Fixture();UiRenderer.Menu menu=f.open("en_us");
    assertTrue(f.actions.submit(f.click(menu,11)));f.arena.loop.tick();
    assertEquals(ReasonCode.NOT_READY,f.results.get(0));assertEquals(0,f.actor.wallet.balance());
    f.parts();f.nativeGuard=ReasonCode.TOO_FAR;
    assertTrue(f.actions.submit(f.click(menu,11)));f.arena.loop.tick();
    assertEquals(ReasonCode.TOO_FAR,f.results.get(1));assertFalse(f.progress.unlocked("yellow_key_pass"));
    assertEquals(300,f.actor.wallet.balance());
  }

  @Test public void foreignMatchCannotRenderOrBindAnotherTeamsProgress() throws Exception {
    Fixture f=new Fixture();LegacyPacketSender.Frame foreign=new LegacyPacketSender.Frame(f.actor.id,
        f.frame.world,UUID.randomUUID(),f.frame.connection,f.frame.generation);
    try {f.renderer.render(foreign,"en_us",UUID.randomUUID(),0,"workbench_29");fail();}
    catch(IllegalArgumentException|IllegalStateException expected) {}
    PrisonBuildables other=new PrisonBuildables(UUID.randomUUID(),f.content,f.arena.life,new TransactionService(),f);
    try {new PrisonCraftingActions(f.arena.loop,f.menus,other,f);fail();}
    catch(IllegalArgumentException|IllegalStateException expected) {}
  }

  @Test public void closeUsesServerMenuSessionAndOldMapsRetainTheirFourLayouts() throws Exception {
    Fixture f=new Fixture();UiRenderer.Menu menu=f.open("en_us");
    assertTrue(f.actions.submit(f.click(menu,22)));f.arena.loop.tick();assertFalse(f.menus.matchesOpen(f.frame,menu.nonce));
    assertEquals(4,DomainFixtures.PROFILE.ui.menus.size());assertNull(DomainFixtures.PROFILE.prisonCrafting);
    JsonObject invalid=read("docs/implementation-kit/prison/data/prison-crafting-ui.json");
    invalid.getAsJsonArray("recipes").get(0).getAsJsonObject().addProperty("id","green_key_pass");
    try {new PrisonCraftingContent(invalid,f.content);fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Invalid or repeated manual recipe"));}
  }
}

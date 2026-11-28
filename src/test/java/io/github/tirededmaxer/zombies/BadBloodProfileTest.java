package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import java.util.*;
import org.junit.Test;

/** Compile the real map delta and resolve every scheduled enemy, not a renamed Dead End profile. */
public class BadBloodProfileTest {
  private ProfileSnapshot profile() {
    return new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader()))
        .compile("profiles/bad_blood_v1/profile-manifest.json");
  }

  @Test public void everyScheduledInvisiblePrimaryRetainsInvisibleBodyAndGhostHead() {
    ProfileSnapshot p=profile();
    assertEquals(MobSpawnRule.Kind.WINDOW,p.mobs.get("Invisible Zombie").spawn.kind);
    for(String mode:Arrays.asList("normal","hard","rip")) {
      int checked=0;
      for(RoundDefinition round:p.rounds.get(mode))
        for(RoundDefinition.Wave wave:round.waves)
          if(wave.quotas.containsKey("Invisible Zombie")) {
            String context=mode+"/"+round.round+"/"+wave.index;
            MobAppearance appearance=p.mobAppearances.get(p.mobContent.visual(
                "Invisible Zombie",wave.variants.get("Invisible Zombie"),round.round,
                wave.index,false,mode).id);
            assertTrue(context,appearance.invisible);
            MobAppearance.Item head=appearance.equipment.get(MobAppearance.Slot.HELMET);
            assertNotNull(context,head);
            assertEquals(context,MobAppearance.Material.SKULL_ITEM,head.material);
            assertEquals(context,3,head.data);
            assertNotNull(context,head.texture);
            assertEquals(context,"BB_Invisible_Ghost",head.texture.name);
            String texture=new String(Base64.getDecoder().decode(head.texture.value),
                java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(context,texture.contains(
                "c70c7e7e4932e7f8bedae6fea90d8e31ae7c1f25eef6ac5e92a94d7ec1c753af"));
            assertEquals(context,1,appearance.equipment.size());
            net.minecraft.server.v1_8_R3.NBTTagCompound nativeHead=
                io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeMobEquipment.compound(head);
            assertEquals(context,3,nativeHead.getShort("Damage"));
            assertEquals(context,head.texture.value,nativeHead.getCompound("tag")
                .getCompound("SkullOwner").getCompound("Properties")
                .getList("textures",10).get(0).getString("Value"));
            checked++;
          }
      assertTrue(mode,checked>0);
    }
  }

  @Test public void threeRecordedSchedulesCompileWithTheirActualEquipmentAndAttributes() {
    ProfileSnapshot p = profile();
    assertEquals("bad_blood_v1", p.id);
    int index = 0;
    for (String difficulty : new String[] {"normal", "hard", "rip"}) {
      int total = 0;
      for (RoundDefinition round : p.rounds.get(difficulty)) {
        total += round.scheduledCount;
        for (RoundDefinition.Wave wave : round.waves)
          for (String mob : wave.quotas.keySet()) {
            MobDefinition.Attributes a = p.attributes(mob, difficulty, round.round, wave.index);
            assertTrue(a.health > 0);
            assertTrue(a.movement >= 0);
            assertNotNull(p.mobContent.visual(mob, wave.variants.get(mob), round.round,
                wave.index, false, difficulty));
          }
      }
      assertEquals(new int[] {958,1109,1288}[index++], total);
    }
  }

  @Test public void initialBoxAndPrizePoolAreMapBound() {
    ProfileSnapshot p = profile();
    assertEquals("chest_mansion", p.chest.initialSite);
    assertEquals(5, p.chest.initialSites.size());
    assertFalse(p.chest.initialSites.contains("chest_courtyard"));
    assertEquals("mansion", p.chest.sites.get(p.chest.initialSite).region);
    assertTrue(p.chest.pool.contains("rocket_launcher"));
    assertEquals(8, p.chest.pool.size());
    assertEquals(MobSpawnRule.Kind.WINDOW, p.mobs.get("Invisible Zombie").spawn.kind);
    assertFalse(p.chest.pool.contains("rifle"));
    assertEquals(3, (int) p.shops.perkMaxLevels.get("extra_health"));
    assertEquals(4, p.attributes("Slime","normal",2,1).health,0);
    assertEquals(9, p.attributes("Slime","rip",25,3).health,0);
    assertEquals(14, p.attributes("Slime","rip",25,3,"King Slime").health,0);
    assertEquals(.37, p.attributes("Slime","normal",10,3,"King Slime").movement,0);
    MobAppearance king = p.mobAppearances.get(p.mobContent.visual("King Slime",null,10,3,false,"normal").id);
    MobAppearance.Item crown = king.equipment.get(MobAppearance.Slot.HELMET);
    assertEquals("BB_KingSlime_Crowned",crown.texture.name);
    assertNull(crown.texture.signature);
    assertEquals("MHF_Slime",p.mobAppearances.get(p.mobContent.visual("Slime Zombie",null,2,1,false,"normal").id)
        .equipment.get(MobAppearance.Slot.HELMET).texture.name);
    assertEquals(4, p.document("perks-player-adopted").getAsJsonArray("perks")
        .get(1).getAsJsonObject().getAsJsonObject("effect").get("max_health_add").getAsInt());
    ProfileSnapshot deadEnd = new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader())).compile();
    assertEquals("chest_hotel", deadEnd.chest.initialSite);
    assertEquals(7, deadEnd.chest.pool.size());
  }

  @Test public void waitingAndActiveHudUseSelectedMapInBothLanguages() {
    for (ProfileSnapshot p : new ProfileSnapshot[] {profile(), DomainFixtures.PROFILE}) {
      TextCatalog catalog = new TextCatalog(p);
      for (String locale : new String[] {"zh_cn", "en_us"}) {
        String map = catalog.render(GameMap.forProfile(p.id).textKey, locale,
            Collections.emptyMap()).replaceAll("§.", "");
        assertTrue(catalog.render("score.map", locale, Collections.emptyMap()).contains(map));
        Map<String, TextCatalog.Value> summary = new HashMap<>();
        summary.put("mapName",TextCatalog.Value.plain(map));
        summary.put("difficulty",TextCatalog.Value.plain("Normal"));
        summary.put("time",TextCatalog.Value.plain("01:00"));
        assertTrue(catalog.render("result.overview",locale,summary).contains(map));
        if (p.badBlood != null)
          for (List<String> keys : p.badBlood.deathLineKeys.values())
            for (String key : keys) assertFalse(catalog.render(key,locale,
                Collections.singletonMap("name", TextCatalog.Value.plain("Mob"))).isEmpty());
        for (boolean start : new boolean[] {false, true}) {
          ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(
              1, "normal", start, UUID.randomUUID(), p);
          Frame frame = new Frame(f.players.get(0).id, UUID.randomUUID(), f.loop.matchId(), 1, 1);
          HudRenderer renderer = new HudRenderer(p);
          f.publishAction = () -> {
            HudRenderer.View view = renderer.capture(f.loop, frame, locale,
                Collections.singletonMap(frame.viewer, TextCatalog.Value.plain("Player")),
                false, 0, 0, 0, p.spatial.regions.keySet().iterator().next());
            if (!start) assertTrue(view.lines.toString(),
                view.lines.stream().anyMatch(line -> line.contains(map)));
            if (p.id.equals("bad_blood_v1"))
              for (String line : view.lines) {
                assertFalse(line, line.contains("Dead End"));
                assertFalse(line, line.contains("穷途末路"));
              }
          };
          f.loop.tick();
          assertTrue(f.faults.toString(), f.faults.isEmpty());
        }
      }
    }
  }

  @Test public void mapSpecificInstructionsAndDialogueHaveCorrectContentAndPunctuation() {
    ProfileSnapshot p = profile(); TextCatalog texts = new TextCatalog(p);
    assertTrue(texts.template("perk.extra_health.lore","zh_cn").contains("4"));
    assertFalse(texts.template("perk.extra_health.lore","zh_cn").contains("10"));
    for (String key : new String[] {"Shop/Perks/RequiresPower","UltimateMachine/RequiresPower","TeamMachine/RequiresPower"}) {
      assertTrue(texts.template(key,"zh_cn").contains("露台"));
      assertFalse(texts.template(key,"zh_cn").contains("发电站"));
    }
    for (List<String> keys : p.badBlood.deathLineKeys.values())
      for (String key : keys) {
        assertTrue(texts.template(key,"en_us"),texts.template(key,"en_us").matches(".*[.!?]$"));
        assertTrue(texts.template(key,"zh_cn"),texts.template(key,"zh_cn").matches(".*[。！？…]$"));
      }
  }

  @Test public void allThreeDifficultiesCompleteThirtyRoundsThroughRealLifecycle() {
    ProfileSnapshot p = profile();
    for (String mode : new String[] {"normal", "hard", "rip"}) {
      TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1, 71, p, mode);
      f.autoUntilRound = 31;
      boolean won = false;
      for (int i = 0; i < 65000; i++) {
        f.loop.tick();
        assertTrue(mode + ": " + f.faults, f.faults.isEmpty());
        if (f.loop.flow().state() == io.github.tirededmaxer.zombies.match.MatchStateMachine.State.WON) {
          won = true;
          break;
        }
      }
      assertTrue(mode + " completed", won);
      assertEquals(30, f.loop.flow().round());
      assertTrue(f.nativeEntities.isEmpty());
    }
  }
}

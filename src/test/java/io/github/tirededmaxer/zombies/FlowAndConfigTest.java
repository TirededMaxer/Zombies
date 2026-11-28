package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.bootstrap.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import org.junit.Test;

public class FlowAndConfigTest {
  private JsonObject configuration() {
    return JsonParser.parseString(
            "{\"schemaVersion\":1,\"languageDefault\":\"zh_cn\",\"maxConcurrentArenas\":1,\"lobbyLocation\":null,\"templatePath\":\"templates/dead_end\",\"logRetentionDays\":30,\"diagnosticsEnabled\":false,\"profileId\":\"dead_end_v1\",\"arenas\":[{\"id\":\"dead_end_1\",\"profileId\":\"dead_end_v1\",\"enabled\":true}]}")
        .getAsJsonObject();
  }

  @Test
  public void strictConfigRejectsBooleanAsIntegerUnknownKeysAndUnsafePath() {
    JsonObject c = configuration();
    RuntimeConfiguration parsed = new RuntimeConfiguration(c, PROFILE);
    assertNull(parsed.lobby);
    assertEquals(1, parsed.maxConcurrentArenas);
    ConfigSchema s = new ConfigSchema(PROFILE.document("config.schema"));
    c.addProperty("maxConcurrentArenas", true);
    assertFalse(s.errors(c).isEmpty());
    c = configuration();
    c.addProperty("templatePath", "../../Minecraft");
    assertFalse(s.errors(c).isEmpty());
    c = configuration();
    c.addProperty("unknown", 123);
    assertFalse(s.errors(c).isEmpty());
    c = configuration();
    c.getAsJsonArray("arenas").add(c.getAsJsonArray("arenas").get(0).deepCopy());
    try {
      new RuntimeConfiguration(c, PROFILE);
      fail();
    } catch (DefinitionException expected) {
    }
  }

  @Test
  public void configuredMapMustExistInCompiledCatalog() {
    JsonObject c = configuration();
    c.getAsJsonArray("arenas").get(0).getAsJsonObject().addProperty("profileId", "bad_blood_v1");
    assertTrue(new ConfigSchema(PROFILE.document("config.schema")).errors(c).isEmpty());
    try {
      new RuntimeConfiguration(c, PROFILE);
      fail("An uncompiled map must not silently use Dead End");
    } catch (DefinitionException expected) {
      assertTrue(expected.getMessage().contains("bad_blood_v1"));
    }
  }

  @Test
  public void packagedCatalogCompilesAndKeepsLegacyTemplateConfiguration() throws Exception {
    ProfileCatalog catalog = ProfileCatalog.compile(DefinitionSource.classpath(getClass().getClassLoader()));
    RuntimeConfiguration c = new RuntimeConfiguration(configuration(), catalog);
    assertSame(catalog.require("dead_end_v1").profile, c.arena("dead_end_1").profile);
    assertEquals("templates/dead_end", c.arena("dead_end_1").templatePath);
  }

  @Test public void installedPrisonRoomUsesItsCompiledProfileWithoutChangingFrozenSchemaDocuments() {
    ProfileSnapshot prison=PrisonProfileCompileTest.compile();
    ProfileCatalog catalog=new ProfileCatalog(Arrays.asList(
        new ProfileCatalog.MapProfile(PROFILE,"templates/dead_end","template-manifest.json"),
        new ProfileCatalog.MapProfile(prison,"templates/prison","profiles/prison_v1/template-manifest.json")));
    JsonObject config=configuration(),arena=config.getAsJsonArray("arenas").get(0).getAsJsonObject();
    arena.addProperty("id","prison_1");arena.addProperty("profileId","prison_v1");
    RuntimeConfiguration parsed=new RuntimeConfiguration(config,catalog);
    assertSame(prison,parsed.arena("prison_1").profile);assertEquals("templates/prison",parsed.arena("prison_1").templatePath);
    assertEquals(2,PROFILE.document("config.schema").getAsJsonObject("properties").getAsJsonObject("arenas")
        .getAsJsonObject("items").getAsJsonObject("properties").getAsJsonObject("profileId").getAsJsonArray("enum").size());
    try{new RuntimeConfiguration(config,PROFILE);fail();}catch(DefinitionException expected){}
    config.addProperty("templatePath","../../Minecraft");
    try{new RuntimeConfiguration(config,catalog);fail();}catch(DefinitionException expected){}
  }

  @Test
  public void fourReadyAutoCountdownCancelsBelowFourAndManualCountdownSurvivesWithOne() {
    MatchStateMachine m = new MatchStateMachine(PROFILE);
    m.prepared(0);
    for (int i = 1; i <= 4; i++) m.join(new UUID(0, i));
    for (int i = 1; i <= 3; i++) m.ready(new UUID(0, i), 0);
    assertEquals(MatchStateMachine.State.WAITING, m.state());
    m.ready(new UUID(0, 4), 0);
    assertEquals(MatchStateMachine.State.COUNTDOWN, m.state());
    m.leaveWaiting(new UUID(0, 4), 1);
    assertEquals(MatchStateMachine.State.WAITING, m.state());
    assertEquals(ReasonCode.OK, m.start(new UUID(0, 1), 1));
    m.leaveWaiting(new UUID(0, 2), 2);
    m.leaveWaiting(new UUID(0, 3), 2);
    assertFalse(m.countdown(400));
    assertTrue(m.countdown(401));
    assertEquals(1, m.round());
  }

  @Test
  public void countdownDifficultyKeepsDeadlineAndLeaderAuthority() {
    MatchStateMachine m = new MatchStateMachine(PROFILE);
    UUID leader = new UUID(0, 1), member = new UUID(0, 2);
    m.prepared(0);
    assertEquals(ReasonCode.NOT_LEADER, m.difficultyAllowed(null));
    assertEquals(ReasonCode.NOT_LEADER, m.difficulty(null, "rip"));
    m.join(leader);
    m.join(member);
    m.ready(leader, 0);
    m.ready(member, 0);
    assertEquals(ReasonCode.OK, m.start(leader, 20));
    assertFalse(m.countdown(300));
    assertEquals(ReasonCode.NOT_LEADER, m.difficulty(member, "rip"));
    assertEquals(ReasonCode.OK, m.difficulty(leader, "hard"));
    assertFalse(m.countdown(419));
    assertTrue(m.countdown(420));
    assertEquals("hard", m.difficulty());
    assertEquals(ReasonCode.WRONG_STATE, m.difficulty(leader, "normal"));
  }

  @Test
  public void wipePreemptsQueuedNextRoundAndLastRoundWinAndResultUsesServiceClock() {
    MatchStateMachine m = started();
    m.endTick(401, 0, 1, true, true);
    m.endTick(601, 200, 1, false, true);
    assertTrue(m.terminalGuard(602, 201, 0, false));
    assertEquals(MatchStateMachine.State.LOST, m.state());
    assertFalse(m.startPendingRound(602, 201));
    assertFalse(m.returnDue(1001));
    assertTrue(m.returnDue(1002));
    m.abort(1003, 201);
    assertEquals(MatchStateMachine.State.LOST, m.state());
  }

  @Test
  public void allThirtyRoundsCanClearWithIntermissionAndPauseDoesNotResetItsAge() {
    MatchStateMachine m = started();
    long sim = 0, service = 400;
    for (int r = 1; r < 30; r++) {
      m.endTick(service, sim, 1, true, false);
      assertEquals(MatchStateMachine.State.INTERMISSION, m.state());
      m.endTick(service + 198, sim + 198, 1, false, true);
      assertFalse(m.startPendingRound(service + 198, sim + 198));
      if (r == 1) {
        m.pause(service + 198, sim + 198);
        m.resume(service + 298, sim + 198);
        service += 100;
      }
      m.endTick(service + 199, sim + 199, 1, false, true);
      assertTrue(m.startPendingRound(service + 200, sim + 200));
      assertEquals(r + 1, m.round());
      sim += 200;
      service += 200;
    }
    m.endTick(service, sim, 1, true, true);
    assertEquals(MatchStateMachine.State.WON, m.state());
    assertEquals("ROUND30_CLEAR", m.terminalReason());
  }

  @Test
  public void technicalAbortBeatsWipeAndTimeLimit() {
    MatchStateMachine m = started();
    assertTrue(m.terminalGuard(400, 144000, 0, true));
    assertEquals(MatchStateMachine.State.ABORTED, m.state());
    assertTrue(m.returnDue(400));
    MatchStateMachine timeout = started();
    timeout.terminalGuard(400, 144000, 1, false);
    assertEquals("TIMEOUT", timeout.terminalReason());
  }

  private MatchStateMachine started() {
    MatchStateMachine m = new MatchStateMachine(PROFILE);
    m.prepared(0);
    UUID leader = new UUID(0, 1);
    m.join(leader);
    m.ready(leader, 0);
    m.start(leader, 0);
    m.countdown(400);
    return m;
  }

  @Test
  public void safetyInputsCannotBeLostBySpamAndDuplicateEventCannotShootTwice() {
    InputQueue q = new InputQueue();
    UUID actor = new UUID(0, 1);
    for (int i = 0; i < 100; i++)
      assertTrue(q.offer(new InputQueue.Input(actor, i, 1, "shot" + i, () -> {}), false));
    assertFalse(q.offer(new InputQueue.Input(actor, 101, 1, "overflow", () -> {}), false));
    assertTrue(q.offer(new InputQueue.Input(actor, 102, 1, "disconnect", () -> {}), true));
    assertFalse(q.offer(new InputQueue.Input(actor, 0, 1, "shot0", () -> {}), false));
    assertEquals(1, q.drainSafety().size());
    assertEquals(20, q.drainGameplay().size());
  }

  @Test
  public void fourClocksFreezeGameplayButAdvanceServiceResults() {
    ArenaClock c = new ArenaClock();
    c.service();
    c.finish(true, true, false);
    assertEquals(1, c.simulationTick());
    assertEquals(1, c.roundTick());
    c.service();
    c.finish(true, true, true);
    assertEquals(2, c.serviceTick());
    assertEquals(1, c.simulationTick());
    c.startRound();
    assertEquals(0, c.roundTick());
    c.finish(true, false, false);
    assertEquals(2, c.simulationTick());
    assertEquals(0, c.roundTick());
  }

  @Test
  public void textRenderingPreservesTemplateColorsAndPreventsNameStyleInjection() {
    TextCatalog c = new TextCatalog(PROFILE);
    Map<String, TextCatalog.Value> values = new HashMap<>();
    values.put("prefix", TextCatalog.Value.styled(""));
    values.put("displayName", TextCatalog.Value.plain("\u00a74Attacker&c"));
    values.put("revivedDisplayName", TextCatalog.Value.plain("Target"));
    String r = c.render("Revived", "en_us", values);
    assertFalse(r.contains("\u00a74"));
    assertTrue(r.contains("Attacker&c"));
    assertTrue(r.contains("\u00a7e"));
    try {
      c.render("Revived", "en_us", Collections.emptyMap());
      fail();
    } catch (DefinitionException expected) {
    }
  }

  @Test
  public void statusColorControlCarriesIntoPlainNameAndNumbersCannotInjectStyle() {
    TextCatalog c = new TextCatalog(PROFILE);
    Map<String, TextCatalog.Value> values = new HashMap<>();
    values.put("status_color", TextCatalog.Value.styled("&a"));
    values.put("displayName", TextCatalog.Value.plain("Player"));
    values.put("state", TextCatalog.Value.plain("Alive"));
    assertTrue(c.render("score.player", "en_us", values).startsWith("\u00a7aPlayer"));
    try {
      c.render(
          "score.zombies",
          "en_us",
          Collections.singletonMap("count", TextCatalog.Value.styled("&c5")));
      fail();
    } catch (DefinitionException expected) {
    }
  }
}

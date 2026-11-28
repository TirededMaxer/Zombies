package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.persistence.MatchRecordStore;
import io.github.tirededmaxer.zombies.presentation.LeaderboardRenderer;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class MapStatisticsTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  private final UUID player = new UUID(0, 7);
  private long tick;
  private final List<Throwable> failures = new ArrayList<>();

  private void pump(MatchRecordStore store, BooleanSupplier done) throws Exception {
    long deadline = System.nanoTime() + 5_000_000_000L;
    while (!done.getAsBoolean() && System.nanoTime() < deadline) {
      store.tick(++tick);
      Thread.sleep(1);
    }
    assertTrue("Storage did not settle: " + failures, done.getAsBoolean());
    assertTrue(failures.toString(), failures.isEmpty());
  }

  private void result(MatchRecordStore store, String map, long duration, long rounds) throws Exception {
    result(store,map,duration,rounds,null);
  }
  private void result(MatchRecordStore store, String map, long duration, long rounds,String reason) throws Exception {
    UUID match = UUID.randomUUID();
    JsonObject value = new JsonObject();
    value.addProperty("schemaVersion", 1);
    value.addProperty("matchId", match.toString());
    if (map != null) value.addProperty("profileId", map);
    if(reason!=null)value.addProperty("terminalReason",reason);
    value.addProperty("outcome", "WON");
    value.addProperty("ranked", true);
    value.addProperty("difficulty", "normal");
    value.addProperty("durationTicks", duration);
    value.addProperty("endUtc", "2026-10-21T00:00:00Z");
    JsonObject member = new JsonObject();
    member.addProperty("uuid", player.toString());
    member.addProperty("name", "Alice");
    for (String field : MatchRecordStore.COUNTERS) member.addProperty(field, field.equals("roundsSurvived") ? rounds : 0);
    JsonArray roster = new JsonArray(); roster.add(member); value.add("roster", roster);
    MatchRecordStore.Match record = store.begin(match, new JsonObject());
    record.result(value);
    pump(store, record::durable);
    record.release();
  }

  private void verify(JsonObject statistics) {
    JsonObject dead = statistics.getAsJsonObject("maps").getAsJsonObject("dead_end_v1")
        .getAsJsonObject("players").getAsJsonObject(player.toString());
    JsonObject blood = statistics.getAsJsonObject("maps").getAsJsonObject("bad_blood_v1")
        .getAsJsonObject("players").getAsJsonObject(player.toString());
    assertEquals(30, dead.get("roundsSurvived").getAsLong());
    assertEquals(60, blood.get("roundsSurvived").getAsLong());
    assertEquals(1, dead.get("games").getAsInt());
    assertEquals(2, blood.get("games").getAsInt());
    assertEquals(36000, dead.getAsJsonObject("fastestWins").getAsJsonObject("normal").get("ticks").getAsLong());
    assertEquals(24000, blood.getAsJsonObject("fastestWins").getAsJsonObject("normal").get("ticks").getAsLong());
    List<String> board = LeaderboardRenderer.lines(statistics, player, "Alice", true, 0,
        "zh_cn", LocalDate.of(2026, 10, 21), "bad_blood_v1", "坏血之宫");
    assertEquals("§b坏血之宫", board.get(0));
    assertTrue(board.get(2).endsWith("20:00"));
    assertEquals(90, statistics.getAsJsonObject("players").getAsJsonObject(player.toString()).get("roundsSurvived").getAsLong());
  }

  @Test
  public void prisonEscapeCannotReplaceThirtyRoundRecordsAndBothSurviveRestart() throws Exception {
    Path root=temporary.newFolder().toPath().toRealPath();
    try(MatchRecordStore store=new MatchRecordStore(root,failures::add)) {
      pump(store,store::ready);result(store,"prison_v1",4160,1,"PRISON_ESCAPE");
      JsonObject first=store.statistics().getAsJsonObject("maps").getAsJsonObject("prison_v1").getAsJsonObject("players").getAsJsonObject(player.toString());
      assertFalse(first.has("fastestWins"));result(store,"prison_v1",24000,30,"ROUNDS_COMPLETE");
    }
    try(MatchRecordStore store=new MatchRecordStore(root,failures::add)) {
      pump(store,store::ready);JsonObject statistics=store.statistics();
      for(JsonObject totals:Arrays.asList(statistics,statistics.getAsJsonObject("maps").getAsJsonObject("prison_v1"))) {
        JsonObject p=totals.getAsJsonObject("players").getAsJsonObject(player.toString());
        assertEquals(4160,p.getAsJsonObject("escapeFastestWins").getAsJsonObject("normal").get("ticks").getAsLong());
        assertEquals(24000,p.getAsJsonObject("fastestWins").getAsJsonObject("normal").get("ticks").getAsLong());
        assertEquals(31,p.get("roundsSurvived").getAsInt());assertEquals(2,p.get("wins").getAsInt());
      }
      List<String> board=LeaderboardRenderer.lines(statistics,player,"Alice",true,0,"en_us",LocalDate.of(2026,10,21),"prison_v1","Prison");
      assertTrue(board.get(2),board.get(2).endsWith("20:00"));
      List<String> escape=LeaderboardRenderer.lines(statistics,player,"Alice",true,3,"en_us",LocalDate.of(2026,10,21),"prison_v1","Prison");
      assertTrue(escape.get(1).contains("Escape"));assertTrue(escape.get(2),escape.get(2).endsWith("03:28"));
    }
  }
  @Test
  public void mapsKeepSeparateRecordsAcrossRestartAndLegacyResultsRemainInDeadEnd() throws Exception {
    Path root = temporary.newFolder().toPath().toRealPath();
    try (MatchRecordStore store = new MatchRecordStore(root, failures::add)) {
      pump(store, store::ready);
      result(store, null, 36000, 30);
      result(store, "bad_blood_v1", 30000, 30);
      result(store, "bad_blood_v1", 24000, 30);
      verify(store.statistics());
    }
    try (MatchRecordStore store = new MatchRecordStore(root, failures::add)) {
      pump(store, store::ready);
      verify(store.statistics());
    }
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.persistence.RoundLeaderboardTotals;
import io.github.tirededmaxer.zombies.presentation.LeaderboardRenderer;
import java.time.*;
import java.util.*;
import org.junit.Test;

public class LeaderboardRendererTest {
  private static JsonObject result(UUID player, long rounds, String end, boolean ranked) {
    JsonObject result = new JsonObject();
    result.addProperty("ranked", ranked);
    result.addProperty("outcome", "LOST");
    result.addProperty("endUtc", end);
    JsonObject member = new JsonObject();
    member.addProperty("uuid", player.toString());
    member.addProperty("name", "Alice");
    member.addProperty("roundsSurvived", rounds);
    JsonArray roster = new JsonArray(); roster.add(member); result.add("roster", roster);
    return result;
  }

  @Test
  public void calendarBucketsRollAtLocalMondayAndMonthWithoutImportingOlderResults() {
    UUID player = new UUID(0, 1);
    JsonObject stats = new JsonObject();
    ZoneId zone = ZoneId.of("Asia/Shanghai");
    RoundLeaderboardTotals.add(stats, result(player, 10, "2026-10-18T15:59:00Z", true), zone);
    RoundLeaderboardTotals.add(stats, result(player, 20, "2026-10-18T16:01:00Z", true), zone);
    RoundLeaderboardTotals.add(stats, result(player, 99, "2026-10-20T00:00:00Z", false), zone);
    JsonObject boards = stats.getAsJsonObject("roundLeaderboards");
    assertEquals("2026-10-19", boards.getAsJsonObject("week").get("period").getAsString());
    assertEquals(20, boards.getAsJsonObject("week").getAsJsonObject("players").getAsJsonObject(player.toString()).get("roundsSurvived").getAsLong());
    assertEquals(30, boards.getAsJsonObject("month").getAsJsonObject("players").getAsJsonObject(player.toString()).get("roundsSurvived").getAsLong());
    RoundLeaderboardTotals.add(stats, result(player, 5, "2026-11-01T00:00:00Z", true), zone);
    RoundLeaderboardTotals.add(stats, result(player, 100, "2026-10-01T00:00:00Z", true), zone);
    assertEquals(5, boards.getAsJsonObject("month").getAsJsonObject("players").getAsJsonObject(player.toString()).get("roundsSurvived").getAsLong());
  }

  @Test
  public void rankedRowsShowPersonalRankOutsideTopAndIndependentDifficulty() {
    JsonObject stats = new JsonObject(), players = new JsonObject(); stats.add("players", players);
    UUID own = new UUID(0, 15);
    for (int i = 1; i <= 15; i++) {
      JsonObject player = new JsonObject(); player.addProperty("name", "Player" + i);
      player.addProperty("roundsSurvived", 1000 - i);
      JsonObject win = new JsonObject(); win.addProperty("ticks", (1200 + i) * 20);
      win.addProperty("endUtc", "2026-10-20T00:00:00Z");
      JsonObject fastest = new JsonObject(); fastest.add("normal", win); player.add("fastestWins", fastest);
      players.add(new UUID(0, i).toString(), player);
    }
    List<String> rounds = LeaderboardRenderer.lines(stats, own, "Player15", false, 0, "zh_cn", LocalDate.of(2026,10,20));
    assertEquals(17, rounds.size());
    assertTrue(rounds.get(2).contains("Player1"));
    assertTrue(rounds.get(13).contains("15. §7Player15"));
    List<String> speed = LeaderboardRenderer.lines(stats, own, "Player15", true, 0, "zh_cn", LocalDate.of(2026,10,20));
    assertEquals(19, speed.size());
    assertTrue(speed.get(speed.size() - 1).contains("§a普通"));
    assertFalse(speed.get(speed.size() - 1).contains("模式"));
    assertTrue(speed.get(2).endsWith("20:01"));
    assertTrue(speed.get(15).contains("15. §7Player15"));
    List<String> hard = LeaderboardRenderer.lines(stats, own, "Player15", true, 1, "en_us", LocalDate.of(2026,10,20));
    assertFalse(hard.get(2).contains("Player1"));
    assertTrue(hard.get(hard.size()-1).contains("§aHard"));
  }

  @Test
  public void prisonCyclesSixIndependentSpeedBoardsAndOldMapsKeepThree() {
    UUID own=new UUID(0,19);JsonObject stats=new JsonObject(),maps=new JsonObject(),prison=new JsonObject(),players=new JsonObject(),player=new JsonObject();
    stats.add("maps",maps);maps.add("prison_v1",prison);prison.add("players",players);players.add(own.toString(),player);player.addProperty("name","Alice");
    for(String board:Arrays.asList("fastestWins","escapeFastestWins")) {
      JsonObject rows=new JsonObject();player.add(board,rows);int index=0;
      for(String difficulty:Arrays.asList("normal","hard","rip")) {
        JsonObject win=new JsonObject();win.addProperty("ticks",(board.equals("fastestWins")?1200:120)*20+index++*1200);
        win.addProperty("endUtc","2026-11-02T00:00:00Z");rows.add(difficulty,win);
      }
    }
    String[] expected={"20:00","21:00","22:00","02:00","03:00","04:00"};
    for(int selection=0;selection<6;selection++) {
      List<String> lines=LeaderboardRenderer.lines(stats,own,"Alice",true,selection,"en_us",LocalDate.of(2026,11,2),"prison_v1","Prison");
      assertEquals(19,lines.size());assertTrue(lines.get(1),lines.get(1).contains(selection>=3?"Escape":"30 Rounds"));
      assertTrue(lines.get(2),lines.get(2).endsWith(expected[selection]));
      assertTrue(lines.get(18),lines.get(18).contains("§a"+new String[]{"Normal","Hard","RIP"}[selection%3]));
    }
    assertEquals(6,LeaderboardRenderer.speedSelections("prison_v1"));assertEquals(3,LeaderboardRenderer.speedSelections("dead_end_v1"));assertEquals(3,LeaderboardRenderer.speedSelections("bad_blood_v1"));
  }
  @Test
  public void oldCalendarBucketDoesNotAppearInNewWeekAndNoFakeRanksAreCreated() {
    UUID own = new UUID(0,1); JsonObject stats = new JsonObject();
    RoundLeaderboardTotals.add(stats, result(own, 10, "2026-10-18T00:00:00Z", true), ZoneOffset.UTC);
    List<String> lines = LeaderboardRenderer.lines(stats, own, "Alice", false, 1, "zh_cn", LocalDate.of(2026,10,20));
    assertEquals("§e1. §7—", lines.get(2));
    assertEquals("§e—. §7Alice §7- §e0", lines.get(13));
  }
}

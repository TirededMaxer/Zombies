package io.github.tirededmaxer.zombies.presentation;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.persistence.RoundLeaderboardTotals;
import java.time.LocalDate;
import java.util.*;

/** Two viewer-local waiting boards backed by committed match statistics. */
public final class LeaderboardRenderer {
  private LeaderboardRenderer() {}
  public static int speedSelections(String mapId){return mapId.equals("prison_v1")?6:3;}

  public static List<String> lines(JsonObject stats, UUID viewer, String viewerName,
      boolean speed, int selection, String locale, LocalDate today) {
    return lines(stats, viewer, viewerName, speed, selection, locale, today, "dead_end_v1",
        locale.equals("zh_cn") ? "穷途末路" : "Dead End");
  }

  public static List<String> lines(JsonObject statistics, UUID viewer, String viewerName,
      boolean speed, int selection, String locale, LocalDate today, String mapId, String mapName) {
    JsonObject stats = mapStatistics(statistics, mapId);
    boolean zh = locale.equals("zh_cn");
    String[] periods = {"lifetime", "week", "month"};
    String[] difficulties = {"normal", "hard", "rip"};
    String difficulty = difficulties[Math.floorMod(selection, 3)];
    boolean prison=mapId.equals("prison_v1"),escape=speed && prison && Math.floorMod(selection,6)>=3;
    String speedBoard=escape?"escapeFastestWins":"fastestWins";
    JsonObject players = stats.has("players") ? stats.getAsJsonObject("players") : new JsonObject();
    if (!speed && selection != 0) {
      String period = periods[Math.floorMod(selection, 3)];
      JsonObject buckets = stats.has("roundLeaderboards") ? stats.getAsJsonObject("roundLeaderboards") : new JsonObject();
      JsonObject bucket = buckets.has(period) ? buckets.getAsJsonObject(period) : null;
      players = bucket != null && bucket.get("period").getAsString().equals(
          RoundLeaderboardTotals.period(today, selection == 1))
          ? bucket.getAsJsonObject("players") : new JsonObject();
    }
    List<Map.Entry<String, JsonElement>> sorted = new ArrayList<>(players.entrySet());
    sorted.removeIf(e -> speed ? !e.getValue().getAsJsonObject().has(speedBoard)
        || !e.getValue().getAsJsonObject().getAsJsonObject(speedBoard).has(difficulty)
        : !e.getValue().getAsJsonObject().has("roundsSurvived")
            || e.getValue().getAsJsonObject().get("roundsSurvived").getAsLong() <= 0);
    sorted.sort((a, b) -> {
      long av = value(a.getValue().getAsJsonObject(), speed, difficulty,speedBoard);
      long bv = value(b.getValue().getAsJsonObject(), speed, difficulty,speedBoard);
      int compared = speed ? Long.compare(av, bv) : Long.compare(bv, av);
      if (compared == 0 && speed) {
        String at = a.getValue().getAsJsonObject().getAsJsonObject(speedBoard)
            .getAsJsonObject(difficulty).get("endUtc").getAsString();
        String bt = b.getValue().getAsJsonObject().getAsJsonObject(speedBoard)
            .getAsJsonObject(difficulty).get("endUtc").getAsString();
        compared = java.time.Instant.parse(at).compareTo(java.time.Instant.parse(bt));
      }
      return compared == 0 ? a.getKey().compareTo(b.getKey()) : compared;
    });
    List<String> lines = new ArrayList<>();
    lines.add("§b" + mapName);
    lines.add("§7" + (speed && prison?(escape?zh?"逃脱 · ":"Escape · ":zh?"30 回合 · ":"30 Rounds · "):"")
        + (speed ? zh ? "最快胜利" : "Fastest Wins" : zh ? "生存总回合数" : "Rounds Survived"));
    int limit = speed ? 12 : 10;
    int ownRank = -1;
    for (int i = 0; i < sorted.size(); i++) if (sorted.get(i).getKey().equals(viewer.toString())) ownRank = i;
    for (int i = 0; i < limit; i++) {
      if (i >= sorted.size()) { lines.add("§e" + (i + 1) + ". §7—"); continue; }
      Map.Entry<String, JsonElement> entry = sorted.get(i);
      String color = "§7";
      lines.add(row(i + 1, entry.getValue().getAsJsonObject().get("name").getAsString(),
          color, format(value(entry.getValue().getAsJsonObject(), speed, difficulty,speedBoard), speed)));
    }
    lines.add("");
    lines.add(ownRank < 0 ? "§e—. §7" + viewerName + " §7- §e" + (speed ? "—" : "0")
        : row(ownRank + 1, viewerName, "§7", format(value(sorted.get(ownRank).getValue().getAsJsonObject(), speed, difficulty,speedBoard), speed)));
    lines.add("");
    lines.add("§6" + (zh ? "点击切换!" : "Click to toggle!"));
    String[] labels = speed ? zh ? new String[]{"普通", "困难", "安息"}
        : new String[]{"Normal", "Hard", "RIP"} : zh ? new String[]{"生涯", "每周", "每月"}
        : new String[]{"Lifetime", "Weekly", "Monthly"};
    List<String> footer = new ArrayList<>();
    for (int i = 0; i < 3; i++) footer.add((i == Math.floorMod(selection,3) ? "§a" : "§7") + labels[i]);
    lines.add(String.join(" §7", footer));
    return lines;
  }

  private static JsonObject mapStatistics(JsonObject stats, String mapId) {
    if (stats.has("maps")) {
      JsonObject maps = stats.getAsJsonObject("maps");
      return maps.has(mapId) ? maps.getAsJsonObject(mapId) : new JsonObject();
    }
    return mapId.equals("dead_end_v1") ? stats : new JsonObject();
  }

  private static long value(JsonObject player, boolean speed, String difficulty,String speedBoard) {
    return speed ? player.getAsJsonObject(speedBoard).getAsJsonObject(difficulty).get("ticks").getAsLong()
        : player.get("roundsSurvived").getAsLong();
  }

  private static String format(long value, boolean speed) {
    if (!speed) return String.format(Locale.ROOT, "%,d", value);
    long seconds = value / 20;
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
  }

  private static String row(int rank, String name, String color, String value) {
    return "§e" + String.format(Locale.ROOT, "%,d", rank) + ". " + color + name + " §7- §e" + value;
  }

  public static List<HologramRenderer.Model> models(UUID match, String id, Vec3 top,
      double spacing, List<String> lines) {
    List<HologramRenderer.Model> models = new ArrayList<>();
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).isEmpty()) continue;
      models.add(HologramRenderer.label(match, id + "/" + i,
          top.add(new Vec3(0, -i * spacing, 0)), lines.get(i), null));
    }
    models.add(HologramRenderer.label(match, id + "/hitbox",
        top.add(new Vec3(0, -(lines.size() - 2) * spacing - .65, 0)), "", "leaderboard." + id));
    return models;
  }
}

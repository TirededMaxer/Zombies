package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;

/** Calendar totals rebuilt from durable ranked results; weeks begin on Monday. */
public final class RoundLeaderboardTotals {
  private RoundLeaderboardTotals() {}

  public static String period(LocalDate day, boolean week) {
    return week ? day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
        : day.toString().substring(0, 7);
  }

  public static void add(JsonObject statistics, JsonObject result, ZoneId zone) {
    if (!result.get("ranked").getAsBoolean()
        || !java.util.Arrays.asList("WON", "LOST").contains(result.get("outcome").getAsString())) return;
    LocalDate day = Instant.parse(result.get("endUtc").getAsString()).atZone(zone).toLocalDate();
    if (!statistics.has("roundLeaderboards")) statistics.add("roundLeaderboards", new JsonObject());
    JsonObject boards = statistics.getAsJsonObject("roundLeaderboards");
    for (String kind : new String[]{"week", "month"}) {
      String key = period(day, kind.equals("week"));
      JsonObject bucket = boards.has(kind) ? boards.getAsJsonObject(kind) : null;
      if (bucket != null && bucket.get("period").getAsString().compareTo(key) > 0) continue;
      if (bucket == null || !bucket.get("period").getAsString().equals(key)) {
        bucket = new JsonObject();
        bucket.addProperty("period", key);
        bucket.add("players", new JsonObject());
        boards.add(kind, bucket);
      }
      JsonObject players = bucket.getAsJsonObject("players");
      for (JsonElement item : result.getAsJsonArray("roster")) {
        JsonObject entry = item.getAsJsonObject();
        String id = entry.get("uuid").getAsString();
        JsonObject player = players.has(id) ? players.getAsJsonObject(id) : new JsonObject();
        player.addProperty("name", entry.get("name").getAsString());
        long count = entry.get("roundsSurvived").getAsLong();
        if (count < 0) throw new IllegalArgumentException("Negative rounds");
        player.addProperty("roundsSurvived", Math.addExact(count,
            player.has("roundsSurvived") ? player.get("roundsSurvived").getAsLong() : 0));
        players.add(id, player);
      }
    }
  }
}

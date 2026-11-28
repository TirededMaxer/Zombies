package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Map-owned powerup sequences; legacy profiles retain their adopted schedule. */
public final class PowerupContent {
  public enum Kind {
    MAX_AMMO("max_ammo"),
    INSTA_KILL("insta_kill"),
    DOUBLE_GOLD("double_gold");
    public final String id;

    Kind(String id) {
      this.id = id;
    }
  }

  public static final class Type {
    public final Kind kind;
    public final String material;
    public final int data, duration;

    private Type(Kind kind, JsonObject source) {
      this.kind = kind;
      material = JsonFields.string(source, "material", "powerups-adopted/types/" + kind.id);
      data = source.has("data") ? JsonFields.integer(source, "data", kind.id) : 0;
      duration = JsonFields.integer(source, "duration_ticks", kind.id);
      JsonFields.require(
          data >= 0
              && data <= 15
              && duration >= 0
              && (kind == Kind.MAX_AMMO ? duration == 0 : duration > 0),
          kind.id,
          "invalid powerup type");
    }
  }

  public final Map<Kind, Type> types;
  public final int lifetime, blinkStart, blinkInterval;
  public final double pickupRadiusSquared;
  public final double visualHeight = .7;
  public final Map<Kind, List<Set<Integer>>> patterns;
  public final Set<Integer> cleanupRounds;
  public final double randomGoldChance;

  PowerupContent(JsonObject data) {
    String path = "powerups-adopted";
    Map<Kind, Type> compiled = new EnumMap<>(Kind.class);
    JsonObject source = JsonFields.object(data, "types", path);
    JsonFields.require(
        source.entrySet().size() == Kind.values().length, path, "three types required");
    for (Kind kind : Kind.values())
      compiled.put(kind, new Type(kind, JsonFields.object(source, kind.id, path + "/types")));
    types = Collections.unmodifiableMap(compiled);
    lifetime = positive(data, "lifetime_ticks", path);
    blinkStart = positive(data, "blink_start_ticks", path);
    blinkInterval = positive(data, "blink_interval_ticks", path);
    JsonFields.require(blinkStart < lifetime, path, "blink must precede expiry");
    double radius = JsonFields.number(data, "pickup_radius", path);
    JsonFields.require(radius > 0 && radius <= 16, path, "invalid pickup sphere");
    pickupRadiusSquared = radius * radius;
    Map<Kind, List<Set<Integer>>> sequences = new EnumMap<>(Kind.class);
    Set<Integer> cleanup = new TreeSet<>();
    if (data.has("round_patterns")) {
      JsonObject rows = JsonFields.object(data, "round_patterns", path);
      for (Kind kind : new Kind[] {Kind.MAX_AMMO, Kind.INSTA_KILL}) {
        List<Set<Integer>> alternatives = new ArrayList<>();
        for (JsonElement sequence : JsonFields.array(rows, kind.id, path)) {
          Set<Integer> rounds = new TreeSet<>();
          for (JsonElement r : sequence.getAsJsonArray()) {
            int round = r.getAsInt();
            JsonFields.require(round >= 1 && round <= 30 && rounds.add(round), path,
                "invalid/repeated powerup round");
          }
          JsonFields.require(!rounds.isEmpty(), path, "empty powerup sequence");
          alternatives.add(Collections.unmodifiableSet(rounds));
        }
        JsonFields.require(alternatives.size() == 2, path, "two sequences required");
        sequences.put(kind, Collections.unmodifiableList(alternatives));
      }
      for (JsonElement r : JsonFields.array(data, "cleanup_rounds", path)) {
        int round = r.getAsInt();
        JsonFields.require(round >= 1 && round <= 30 && cleanup.add(round), path,
            "invalid cleanup round");
      }
      randomGoldChance = JsonFields.number(data, "random_double_gold_chance", path);
      JsonFields.require(randomGoldChance >= 0 && randomGoldChance <= 1, path,
          "invalid random drop chance");
    } else randomGoldChance = 0;
    patterns = Collections.unmodifiableMap(sequences);
    cleanupRounds = Collections.unmodifiableSet(cleanup);
    JsonFields.require(
        JsonFields.string(data, "position", path).equals("death position +Y0.7; floor-safe clamp"),
        path,
        "unsupported placement contract");
  }

  private static int positive(JsonObject o, String field, String path) {
    int value = JsonFields.integer(o, field, path);
    JsonFields.require(value > 0, path + "/" + field, "positive clock required");
    return value;
  }

  public boolean bossRound(ProfileSnapshot profile, String difficulty, int round) {
    for (RoundDefinition.Wave wave : profile.round(difficulty, round).waves) {
      if (wave.prefixes.contains("BOSS")) return true;
      for (String mob : wave.quotas.keySet()) if (profile.mobs.get(mob).boss()) return true;
    }
    return false;
  }

  public boolean scheduled(ProfileSnapshot profile, String difficulty, int round) {
    if (!patterns.isEmpty()) {
      for (List<Set<Integer>> alternatives : patterns.values())
        for (Set<Integer> sequence : alternatives) if (sequence.contains(round)) return true;
      return false;
    }
    return round >= 3 && round % 3 == 0 && !bossRound(profile, difficulty, round);
  }

  public boolean clearsDrops(ProfileSnapshot profile, String difficulty, int round) {
    return patterns.isEmpty() ? bossRound(profile, difficulty, round) : cleanupRounds.contains(round);
  }
}

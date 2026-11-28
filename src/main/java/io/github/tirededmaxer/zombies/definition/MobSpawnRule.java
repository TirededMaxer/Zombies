package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;

/** A boss may still enter through a window; model, boss status and placement are independent. */
public final class MobSpawnRule {
  public enum Kind { WINDOW, FIXED, SITES }

  public static final class Site {
    public final String region;
    public final Vec3 feet;
    public final float yaw, pitch;

    Site(JsonObject row, String path) {
      region = JsonFields.string(row, "region", path);
      JsonArray xyz = JsonFields.array(row, "position", path);
      JsonFields.require(xyz.size() == 3, path, "spawn needs XYZ");
      feet = new Vec3(xyz.get(0).getAsDouble(), xyz.get(1).getAsDouble(), xyz.get(2).getAsDouble());
      yaw = row.has("yaw") ? row.get("yaw").getAsFloat() : 0;
      pitch = row.has("pitch") ? row.get("pitch").getAsFloat() : 0;
      JsonFields.require(Float.isFinite(yaw) && Float.isFinite(pitch)
          && pitch >= -90 && pitch <= 90, path, "invalid spawn orientation");
    }
  }

  public final Kind kind;
  public final boolean stationary, airborne;
  public final double overflowDistance, separation, avoidPlayers;
  public final List<Site> sites;

  MobSpawnRule(JsonObject row, String path) {
    try {
      kind = Kind.valueOf(JsonFields.string(row, "kind", path));
    } catch (IllegalArgumentException invalid) {
      throw new DefinitionException(path, "unknown spawn kind", invalid);
    }
    stationary = row.has("stationary") && row.get("stationary").getAsBoolean();
    airborne = row.has("airborne") && row.get("airborne").getAsBoolean();
    overflowDistance = number(row, "overflow_distance", path);
    separation = number(row, "separation", path);
    avoidPlayers = number(row, "avoid_players", path);
    List<Site> points = new ArrayList<>();
    if (row.has("sites"))
      for (JsonElement point : row.getAsJsonArray("sites")) points.add(new Site(point.getAsJsonObject(), path));
    JsonFields.require(kind == Kind.WINDOW ? points.isEmpty() && !stationary && !airborne
        : kind == Kind.FIXED ? points.size() == 1 : !points.isEmpty(), path, "invalid spawn sites");
    sites = Collections.unmodifiableList(points);
  }

  private static double number(JsonObject row, String field, String path) {
    double value = row.has(field) ? JsonFields.number(row, field, path) : 0;
    JsonFields.require(Double.isFinite(value) && value >= 0, path, "invalid placement radius");
    return value;
  }
}

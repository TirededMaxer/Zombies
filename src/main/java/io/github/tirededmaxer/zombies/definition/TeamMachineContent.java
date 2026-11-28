package io.github.tirededmaxer.zombies.definition;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.core.Vec3;

/** Typed adopted team-machine prices, clock parameters and map anchor. */
public final class TeamMachineContent {
  public final String id, region;
  public final Vec3 center;
  public final int ammoPrice,
      revivePrice,
      wrathInitial,
      wrathIncrement,
      cooldownTicks,
      wrathDelayTicks;
  public final double wrathRadiusSquared;

  TeamMachineContent(SpatialDefinition spatial, JsonObject economy) {
    SpatialDefinition.Interaction at = null;
    for (SpatialDefinition.Interaction i : spatial.interactions.values())
      if (i.kind.equals("team_machine")) {
        JsonFields.require(at == null, "spatial-adopted/team_machine", "duplicate team machine");
        at = i;
      }
    JsonFields.require(at != null, "spatial-adopted/team_machine", "missing team machine");
    id = at.id;
    region = at.region;
    center = new Vec3(at.block.x + .5, at.block.y + .5, at.block.z + .5);
    JsonObject prices = JsonFields.object(economy, "prices", "economy-adopted");
    ammoPrice = positive(prices, "ammo_supply", "economy-adopted/prices");
    revivePrice = positive(prices, "full_revive", "economy-adopted/prices");
    wrathInitial = positive(prices, "dragons_wrath_initial", "economy-adopted/prices");
    wrathIncrement = positive(prices, "dragons_wrath_increment", "economy-adopted/prices");
    JsonObject machine = JsonFields.object(economy, "team_machine", "economy-adopted");
    cooldownTicks = positive(machine, "shared_cooldown_ticks", "economy-adopted/team_machine");
    JsonObject wrath = JsonFields.object(machine, "wrath", "economy-adopted/team_machine");
    wrathDelayTicks = positive(wrath, "delay_ticks", "economy-adopted/team_machine/wrath");
    double radius = JsonFields.number(wrath, "radius_blocks", "economy-adopted/team_machine/wrath");
    JsonFields.require(
        radius > 0 && radius <= 128,
        "economy-adopted/team_machine/wrath/radius_blocks",
        "invalid sphere");
    wrathRadiusSquared = radius * radius;
    JsonFields.require(
        wrath.has("line_of_sight")
            && wrath.get("line_of_sight").isJsonPrimitive()
            && wrath.get("line_of_sight").getAsJsonPrimitive().isBoolean()
            && !wrath.get("line_of_sight").getAsBoolean(),
        "economy-adopted/team_machine/wrath/line_of_sight",
        "adopted no-LOS rule required");
  }

  public long wrathPrice(long successfulPurchases) {
    if (successfulPurchases < 0)
      throw new IllegalArgumentException("Negative Wrath purchase count");
    return Math.addExact(
        wrathInitial, Math.multiplyExact((long) wrathIncrement, successfulPurchases));
  }

  private static int positive(JsonObject o, String key, String path) {
    int v = JsonFields.integer(o, key, path);
    JsonFields.require(v > 0, path + "/" + key, "positive value required");
    return v;
  }
}

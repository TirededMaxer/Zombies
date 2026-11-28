package io.github.tirededmaxer.zombies.player;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;

public final class PlayerRules {
  public final int bleedTicks,
      rescueTicks,
      fastRescueTicks,
      reviveInvulnerabilityTicks,
      damageCooldownTicks,
      regenDelayTicks,
      regenIntervalTicks;
  public final int miningFatigueAmplifier, regenerationAmplifier, extraHealthMaxLevel;
  public final double baseHealth, extraHealth, walkSpeed, regenHp, radiusSquared;

  public PlayerRules(ProfileSnapshot p) {
    JsonObject d = p.document("revive-death"),
        duration = d.getAsJsonObject("selected_durations"),
        u = d.getAsJsonObject("user_fixed"),
        s = p.document("perks-player-adopted"),
        player = s.getAsJsonObject("player"),
        regen = player.getAsJsonObject("regeneration");
    bleedTicks = duration.get("bleedout_ticks").getAsInt();
    rescueTicks = duration.get("normal_rescue_ticks").getAsInt();
    fastRescueTicks = duration.get("fast_rescue_ticks").getAsInt();
    reviveInvulnerabilityTicks = u.get("invulnerability_ticks").getAsInt();
    radiusSquared = u.get("radius_squared").getAsDouble();
    baseHealth = player.get("base_max_health").getAsDouble();
    walkSpeed = player.get("walk_speed_bukkit").getAsDouble();
    regenDelayTicks = regen.get("delay_after_applied_damage_ticks").getAsInt();
    regenIntervalTicks = regen.get("interval_ticks").getAsInt();
    regenHp = regen.get("heal_hp").getAsDouble();
    JsonObject defaults = player.getAsJsonObject("default_potions");
    miningFatigueAmplifier = defaults.get("mining_fatigue_amplifier").getAsInt();
    regenerationAmplifier = defaults.get("regeneration_amplifier").getAsInt();
    double extra = 0;
    for (com.google.gson.JsonElement e : s.getAsJsonArray("perks"))
      if (e.getAsJsonObject().get("id").getAsString().equals("extra_health"))
        extra = e.getAsJsonObject().getAsJsonObject("effect").get("max_health_add").getAsDouble();
    extraHealth = extra;
    extraHealthMaxLevel = p.shops.perkMaxLevels.getOrDefault("extra_health", 1);
    damageCooldownTicks = 10;
  }
}

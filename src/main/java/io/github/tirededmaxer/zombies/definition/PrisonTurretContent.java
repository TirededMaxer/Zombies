package io.github.tirededmaxer.zombies.definition;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.core.GameMap;

/** Prison turret parameters, with sources and unresolved native behavior retained in its resource. */
public final class PrisonTurretContent {
  public final int price, shotsPerSecond, quantumShotsPerSecond, activeTicks, cooldownTicks;
  public final double damageHp, rangeSquared;
  public final String requiredBuildable;

  public PrisonTurretContent(JsonObject source) {
    String path="prison/turret";
    JsonFields.require(JsonFields.integer(source,"schemaVersion",path)==1
        && GameMap.PRISON.profileId.equals(JsonFields.string(source,"profileId",path)),
        path,"Not a Prison turret definition");
    price=JsonFields.integer(source,"price",path);
    requiredBuildable=JsonFields.string(source,"required_buildable",path);
    damageHp=JsonFields.number(source,"damage_hp",path);
    shotsPerSecond=JsonFields.integer(source,"shots_per_second",path);
    quantumShotsPerSecond=JsonFields.integer(source,"quantum_shots_per_second",path);
    double range=JsonFields.number(source,"range_blocks",path);
    rangeSquared=range*range;
    activeTicks=JsonFields.integer(source,"active_ticks",path);
    cooldownTicks=JsonFields.integer(source,"cooldown_ticks",path);
    JsonFields.require(price>0 && damageHp>0 && range>0 && shotsPerSecond>0
        && quantumShotsPerSecond>shotsPerSecond && quantumShotsPerSecond<=20
        && activeTicks>0 && cooldownTicks>=activeTicks
        && requiredBuildable.matches("[a-z][a-z0-9_]*"),path,"Invalid turret parameters");
  }
}

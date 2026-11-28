package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.Locale;

/** Exact typed active skill parameters; summons are compiled independently by MobContent. */
public final class MobSkill {
  public enum Kind {
    NONE,
    MELEE_ONLY,
    MELEE_IGNITE,
    SELF_EXPLOSION,
    RADIAL_EXPLOSION,
    FIREBALL_BURST,
    HITSCAN,
    ARROW,
    POTION,
    THROWN_ITEM,
    SUMMON
  }

  public final Kind kind;
  public final double range, blastRadius, damage, spreadDegrees, speed, gravity;
  public final int windupTicks, cooldownTicks, count, intervalTicks, fireTicks;
  public final boolean killSelf, allTargets;
  public final boolean triggerOnDamage;
  public final boolean linearBlast;
  public final MobAppearance.Material projectileItem;

  MobSkill(JsonElement element, String path) {
    JsonObject o =
        element == null || element.isJsonNull() ? new JsonObject() : element.getAsJsonObject();
    try {
      kind =
          o.has("kind")
              ? Kind.valueOf(JsonFields.string(o, "kind", path).toUpperCase(Locale.ROOT))
              : Kind.NONE;
    } catch (IllegalArgumentException unsupported) {
      throw new DefinitionException(path, "unknown skill kind");
    }
    range = number(o, o.has("trigger_radius") ? "trigger_radius" : "range", path);
    blastRadius = number(o, o.has("radius") ? "radius" : "blast_radius", path);
    damage = number(o, "damage_hp", path);
    spreadDegrees = number(o, "spread_degrees", path);
    speed = number(o, "speed", path);
    gravity = number(o, "gravity", path);
    windupTicks = integer(o, "windup_ticks", path);
    cooldownTicks = integer(o, "cooldown_ticks", path);
    count = integer(o, "count", path);
    intervalTicks = kind == Kind.SUMMON ? 0 : integer(o, "interval_ticks", path);
    fireTicks = integer(o, "fire_ticks", path);
    killSelf = o.has("kill_self") && o.get("kill_self").getAsBoolean();
    allTargets = o.has("all_targets") && o.get("all_targets").getAsBoolean();
    triggerOnDamage = o.has("trigger_on_damage") && o.get("trigger_on_damage").getAsBoolean();
    JsonElement falloff=o.get("blast_linear_falloff");JsonFields.require(falloff==null || falloff.isJsonPrimitive() && falloff.getAsJsonPrimitive().isBoolean(),path,"Expected blast falloff boolean");
    linearBlast=falloff!=null && falloff.getAsBoolean();
    if(kind==Kind.THROWN_ITEM) {
      try {projectileItem=MobAppearance.Material.valueOf(JsonFields.string(o,"projectile_material",path));}
      catch(IllegalArgumentException bad){throw new DefinitionException(path,"Unknown thrown item material",bad);}
    }else {JsonFields.require(!o.has("projectile_material"),path,"Thrown item material on another skill");projectileItem=null;}
    JsonFields.require(
        range >= 0
            && blastRadius >= 0
            && damage >= 0
            && spreadDegrees >= 0
            && spreadDegrees <= 90
            && speed >= 0
            && gravity >= 0
            && windupTicks >= 0
            && cooldownTicks >= 0
            && count >= 0
            && intervalTicks >= 0
            && fireTicks >= 0,
        path,
        "invalid skill parameter");
    if (projectile() || kind == Kind.HITSCAN)
      JsonFields.require(
          range > 0
              && windupTicks > 0
              && (kind == Kind.HITSCAN || speed > 0)
              && count > 0
              && (count == 1 || intervalTicks > 0)
              && cooldownTicks > 0,
          path,
          "invalid ranged skill");
    if (explosion())
      JsonFields.require(
          range > 0
              && windupTicks > 0
              && blastRadius > 0
              && damage > 0
              && killSelf == (kind == Kind.SELF_EXPLOSION),
          path,
          "invalid radial skill");
    JsonFields.require(!linearBlast || kind==Kind.THROWN_ITEM && blastRadius>0,path,"Blast falloff requires a thrown blast");
  }

  public boolean projectile() {
    return kind == Kind.FIREBALL_BURST || kind == Kind.ARROW || kind == Kind.POTION || kind==Kind.THROWN_ITEM;
  }

  public boolean explosion() {
    return kind == Kind.SELF_EXPLOSION || kind == Kind.RADIAL_EXPLOSION;
  }

  public boolean active() {
    return projectile() || explosion() || kind == Kind.HITSCAN;
  }

  private static double number(JsonObject o, String key, String path) {
    return o.has(key) ? JsonFields.number(o, key, path) : 0;
  }

  private static int integer(JsonObject o, String key, String path) {
    return o.has(key) ? JsonFields.integer(o, key, path) : 0;
  }
}

package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

public final class WeaponDefinition {
  public final String id;
  public final List<Level> levels;
  public final double range, coneDegrees, headshotMultiplier, penetrationMultiplier;
  /** Zero penetrationTargets means all intersected targets within range, for Prison only. */
  public final int pellets, penetrationTargets;
  public final boolean headshotBypass;
  public final boolean headshotsEnabled;
  /** Optional Prison reward per damaging critical hit, before Double Gold. */
  public final Integer headshotGold;
  public final double radius, knockbackHorizontal, knockbackVertical;
  public final boolean rocketDamageSplit,rocketDirectReceivesBlast,rocketBlastRewards;
  public final double rocketDirectDamageMultiplier,rocketBlastDamageMultiplier;
  /** Wall purchase restriction; team supplies and Max Ammo still use normal refill. */
  public final boolean wallRefillAllowed;
  public final PrisonBlackHoleContent blackHole;
  private final JsonObject options;

  WeaponDefinition(JsonObject o, String path) {
    id = JsonFields.string(o, "weapon_id", path);
    range = JsonFields.number(o, "range_blocks", path);
    coneDegrees = JsonFields.number(o, "cone_degrees", path);
    pellets = JsonFields.integer(o, "pellets", path);
    penetrationTargets = JsonFields.integer(o, "penetration_targets", path);
    headshotMultiplier = JsonFields.number(o, "headshot_multiplier", path);
    penetrationMultiplier = JsonFields.number(o, "penetration_damage_multiplier", path);
    headshotBypass = o.get("headshot_bypass_armor").getAsBoolean();
    if (o.has("headshots_enabled"))
      JsonFields.require(o.get("headshots_enabled").isJsonPrimitive()
          && o.getAsJsonPrimitive("headshots_enabled").isBoolean(),path,"Expected headshot flag");
    headshotsEnabled = o.has("headshots_enabled")
        ? o.get("headshots_enabled").getAsBoolean() : headshotMultiplier > 1;
    headshotGold = o.has("headshot_gold") ? JsonFields.integer(o,"headshot_gold",path) : null;
    JsonFields.require(headshotGold == null || headshotGold >= 0,path,"negative headshot gold");
    radius = JsonFields.number(o, o.has("beam_radius") ? "beam_radius" : "projectile_radius", path);
    knockbackHorizontal = JsonFields.number(o, "knockback_horizontal", path);
    knockbackVertical = JsonFields.number(o, "knockback_vertical", path);
    options = o.deepCopy();
    if(o.has("wall_refill_allowed"))
      JsonFields.require(id.equals("black_hole_gun") && o.get("wall_refill_allowed").isJsonPrimitive()
          && o.getAsJsonPrimitive("wall_refill_allowed").isBoolean(),path,"Wall refill flag requires Black Hole Gun");
    wallRefillAllowed=!o.has("wall_refill_allowed") || o.get("wall_refill_allowed").getAsBoolean();
    List<Level> ls = new ArrayList<>();
    int i = 0;
    for (JsonElement e : JsonFields.array(o, "levels", path)) {
      Level l = new Level(e.getAsJsonObject(), path + "/levels/" + i);
      JsonFields.require(l.index == i++, path, "non-contiguous levels");
      ls.add(l);
    }
    levels = Collections.unmodifiableList(ls);
    if(o.has("black_hole"))JsonFields.require(id.equals("black_hole_gun") && ls.size()==1 && !melee(),path,
        "Black hole behavior requires its single-level gun");
    blackHole=o.has("black_hole")?new PrisonBlackHoleContent(JsonFields.object(o,"black_hole",path),path+"/black_hole"):null;
    JsonFields.require(
        !ls.isEmpty() && range > 0 && pellets > 0 && penetrationTargets >= 0,
        path,
        "invalid weapon dimensions");
    JsonFields.require(headshotGold == null || !melee(),path,"melee cannot override headshot gold");
    JsonFields.require(penetrationTargets != 0 || !melee(),path,"melee cannot use unlimited penetration");
    if(o.has("stun_ticks_by_level")) {
      JsonArray ticks=JsonFields.array(o,"stun_ticks_by_level",path);
      JsonFields.require(id.equals("the_baller") && melee() && ticks.size()==ls.size(),path,
          "Baller stun must match its melee levels");
      for(int level=0;level<ticks.size();level++) {
        JsonObject value=new JsonObject();value.add("ticks",ticks.get(level));
        JsonFields.require(JsonFields.integer(value,"ticks",path)>0,path,"Invalid Baller stun duration");
      }
    }
    if(o.has("rocket_direct_damage_multiplier")) {
      JsonFields.require(id.equals("rocket_launcher"),path,"Rocket split on another weapon");
      for(String key:Arrays.asList("rocket_direct_damage_multiplier","rocket_blast_damage_multiplier"))
        JsonFields.require(JsonFields.number(o,key,path)>0,path,"Invalid rocket damage split");
      for(String key:Arrays.asList("rocket_direct_receives_blast","rocket_blast_rewards"))
        JsonFields.require(JsonFields.field(o,key,path).isJsonPrimitive()
            && o.getAsJsonPrimitive(key).isBoolean(),path,"Expected rocket behavior flag");
    }
    rocketDamageSplit=o.has("rocket_direct_damage_multiplier");
    rocketDirectDamageMultiplier=rocketDamageSplit?o.get("rocket_direct_damage_multiplier").getAsDouble():1;
    rocketBlastDamageMultiplier=rocketDamageSplit?o.get("rocket_blast_damage_multiplier").getAsDouble():1;
    rocketDirectReceivesBlast=rocketDamageSplit && o.get("rocket_direct_receives_blast").getAsBoolean();
    rocketBlastRewards=!rocketDamageSplit || o.get("rocket_blast_rewards").getAsBoolean();
  }

  public Level level(int index) {
    if (index < 0 || index >= levels.size())
      throw new IllegalArgumentException("unknown level " + id + ":" + index);
    return levels.get(index);
  }

  public boolean melee() {
    return level(0).clipCapacity < 0;
  }

  public JsonObject options() {
    return options.deepCopy();
  }

  public static final class Level {
    public final int index, clipCapacity, reserveCapacity, totalCapacity, fireTicks, reloadTicks, upgradePrice;
    public final double damage;
    public final int knockbackSkillTicks;

    Level(JsonObject o, String path) {
      index = JsonFields.integer(o, "level", path);
      damage = JsonFields.number(o, "damage_hp", path);
      clipCapacity = JsonFields.nullableInt(o, "magazine_capacity", path, -1);
      // Historical profile key contains the original Ammo total, including the loaded magazine.
      totalCapacity = JsonFields.nullableInt(o, "reserve_capacity", path, -1);
      reserveCapacity = totalCapacity < 0 ? -1 : totalCapacity - Math.max(0, clipCapacity);
      fireTicks = JsonFields.integer(o, "fire_ticks", path);
      reloadTicks = JsonFields.integer(o, "reload_ticks", path);
      upgradePrice = JsonFields.integer(o, "upgrade_price", path);
      knockbackSkillTicks = JsonFields.nullableInt(o, "knockback_skill_ticks", path, 0);
      JsonFields.require(
          damage >= 0 && fireTicks > 0 && reloadTicks >= 0 && upgradePrice >= 0,
          path,
          "invalid weapon level");
      JsonFields.require(
          (clipCapacity == -1 && reserveCapacity == -1)
              || (clipCapacity > 0 && clipCapacity <= 64 && reserveCapacity >= 0 && reloadTicks > 0),
          path,
          "invalid ammunition");
    }
  }
}

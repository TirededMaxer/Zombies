package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;

/** Bad Blood's finite, once-per-match region encounters and automatic hall opening. */
public final class BadBloodContent {
  /** Attack types are source-backed; unmeasured timing/damage stay explicit profile choices. */
  public static final class Wither {
    public final int firstTicks, cooldownTicks, windupTicks, infernoTicks;
    public final double lightningHp, infernoHp, quakeMin, quakeMax;
    Wither(JsonObject row) {
      firstTicks=JsonFields.integer(row,"first_ticks","bad_blood/wither");
      cooldownTicks=JsonFields.integer(row,"cooldown_ticks","bad_blood/wither");
      windupTicks=JsonFields.integer(row,"windup_ticks","bad_blood/wither");
      infernoTicks=JsonFields.integer(row,"inferno_ticks","bad_blood/wither");
      lightningHp=JsonFields.number(row,"lightning_hp","bad_blood/wither");
      infernoHp=JsonFields.number(row,"inferno_hp","bad_blood/wither");
      quakeMin=JsonFields.number(row,"quake_velocity_min","bad_blood/wither");
      quakeMax=JsonFields.number(row,"quake_velocity_max","bad_blood/wither");
      JsonFields.require(firstTicks>0 && cooldownTicks>0 && windupTicks>0 && infernoTicks>0
          && lightningHp>0 && infernoHp>0 && quakeMin>0 && quakeMax>=quakeMin,
          "bad_blood/wither","Invalid Wither ability");
    }
  }
  public static final class Spawn {
    public final String mob;
    public final Vec3 feet;
    Spawn(JsonObject row, ProfileSnapshot profile) {
      mob = JsonFields.string(row, "mob", "bad_blood/encounter");
      JsonArray p = JsonFields.array(row, "position", "bad_blood/encounter");
      JsonFields.require(p.size() == 3 && profile.mobs.containsKey(mob), mob, "Invalid encounter family/point");
      feet = new Vec3(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble());
      JsonFields.require(profile.spatial.gameplayBounds.contains(feet), mob, "Encounter outside map");
    }
  }
  public static final class Encounter {
    public final String id, region;
    public final boolean power;
    public final List<Spawn> spawns;
    Encounter(JsonObject row, ProfileSnapshot profile) {
      id = JsonFields.string(row, "id", "bad_blood/encounter");
      region = JsonFields.string(row, "region", id);
      power = row.has("power") && row.get("power").getAsBoolean();
      JsonFields.require(profile.spatial.regions.containsKey(region), id, "Unknown encounter region");
      List<Spawn> list = new ArrayList<>();
      for (JsonElement spawn : JsonFields.array(row, "spawns", id)) list.add(new Spawn(spawn.getAsJsonObject(), profile));
      JsonFields.require(!list.isEmpty(), id, "Empty encounter");
      spawns = Collections.unmodifiableList(list);
    }
  }
  public final String rainRegion, hallRegion;
  public final int hallRound;
  public final Wither wither;
  public final Map<String,Double> heroLightning;
  public final Map<String,Integer> lilyCompanions;
  public final int cocoaLifetime, cocoaArming, clarenceInterval;
  public final double cocoaRadius, cocoaDamage, clarenceDamage;
  public final List<Encounter> encounters;
  public final Map<String, List<String>> deathLineKeys;

  BadBloodContent(ProfileSnapshot profile, JsonObject source) {
    rainRegion = JsonFields.string(source, "rain_after_region", "bad_blood");
    hallRegion = JsonFields.string(source, "hall_region", "bad_blood");
    hallRound = JsonFields.integer(source, "hall_round", "bad_blood");
    wither = new Wither(JsonFields.object(source,"wither","bad_blood"));
    Map<String,Double> hero=new HashMap<>();
    JsonObject hp=JsonFields.object(source,"hero_lightning_hp","bad_blood");
    for(String mode : Arrays.asList("normal","hard","rip")) {
      double value=JsonFields.number(hp,mode,"bad_blood/hero_lightning_hp");
      JsonFields.require(value>0,"bad_blood","Invalid Herobrine lightning damage");
      hero.put(mode,value);
    }
    heroLightning=Collections.unmodifiableMap(hero);
    Map<String,Integer> puppies=new HashMap<>();
    JsonObject amounts=JsonFields.object(source,"lily_companions","bad_blood");
    for(String mode:Arrays.asList("normal","hard","rip")) {
      int count=JsonFields.integer(amounts,mode,"bad_blood/lily_companions");
      JsonFields.require(count>0 && count<=3,"bad_blood","Invalid Ellie count");
      puppies.put(mode,count);
    }
    lilyCompanions=Collections.unmodifiableMap(puppies);
    JsonObject cocoa=JsonFields.object(source,"ellie_cocoa","bad_blood");
    cocoaLifetime=JsonFields.integer(cocoa,"lifetime_ticks","ellie_cocoa");
    cocoaArming=JsonFields.integer(cocoa,"arming_ticks","ellie_cocoa");
    cocoaRadius=JsonFields.number(cocoa,"radius","ellie_cocoa");
    cocoaDamage=JsonFields.number(cocoa,"damage_hp","ellie_cocoa");
    JsonObject clarence=JsonFields.object(source,"clarence_lightning","bad_blood");
    clarenceInterval=JsonFields.integer(clarence,"interval_ticks","clarence_lightning");
    clarenceDamage=JsonFields.number(clarence,"damage_hp","clarence_lightning");
    JsonFields.require(cocoaArming>0 && cocoaLifetime>cocoaArming && cocoaRadius>0 && cocoaDamage>0
        && clarenceInterval>0 && clarenceDamage>=0,"bad_blood","Invalid special attacks");
    JsonFields.require(profile.spatial.regions.containsKey(rainRegion)
        && profile.spatial.regions.containsKey(hallRegion) && hallRound >= 1 && hallRound <= 30,
        "bad_blood", "Invalid map progression");
    Set<String> ids = new HashSet<>();
    List<Encounter> list = new ArrayList<>();
    for (JsonElement row : JsonFields.array(source, "encounters", "bad_blood")) {
      Encounter e = new Encounter(row.getAsJsonObject(), profile);
      JsonFields.require(ids.add(e.id), e.id, "Duplicate encounter");
      list.add(e);
    }
    encounters = Collections.unmodifiableList(list);
    Map<String, List<String>> lines = new TreeMap<>();
    for (Map.Entry<String, JsonElement> row : JsonFields.object(source, "death_line_keys", "bad_blood").entrySet()) {
      JsonFields.require(profile.mobs.containsKey(row.getKey()), "bad_blood", "Unknown dialogue family");
      List<String> keys = new ArrayList<>();
      for (JsonElement key : row.getValue().getAsJsonArray()) keys.add(key.getAsString());
      JsonFields.require(!keys.isEmpty(), "bad_blood", "Empty death dialogue");
      lines.put(row.getKey(), Collections.unmodifiableList(keys));
    }
    deathLineKeys = Collections.unmodifiableMap(lines);
  }
}

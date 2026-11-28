package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

public final class MobDefinition {
  public static final class DamageSummons {
    public final double fraction;
    public final Map<String,Integer> quotas;
    DamageSummons(JsonObject source,String path) {
      fraction=JsonFields.number(source,"health_fraction",path);
      JsonFields.require(fraction>0 && fraction<1,path,"Invalid damage summon fraction");
      Map<String,Integer> counts=new LinkedHashMap<>();int total=0;
      JsonObject rows=JsonFields.object(source,"mob_quotas",path);
      for(String family:rows.keySet()) {
        int count=JsonFields.integer(rows,family,path);
        JsonFields.require(count>0 && count<=96-total,path,"Invalid damage summon quota");
        total+=count;counts.put(family,count);
      }
      JsonFields.require(total>0,path,"Empty damage summon quota");
      quotas=Collections.unmodifiableMap(counts);
    }
  }
  public final DamageSummons damageSummons;
  public final double proximityInvisibilityRadius;
  public static final class DeathBlast {
    public final double radius,damage;
    public final boolean linear;
    DeathBlast(JsonObject row,String path) {
      radius=JsonFields.number(row,"radius",path);damage=JsonFields.number(row,"damage_hp",path);
      JsonElement falloff=JsonFields.field(row,"linear_falloff",path);
      JsonFields.require(falloff.isJsonPrimitive() && falloff.getAsJsonPrimitive().isBoolean(),path,"Expected falloff boolean");
      linear=falloff.getAsBoolean();JsonFields.require(radius>0 && damage>0,path,"Invalid death explosion");
    }
  }
  public final DeathBlast deathBlast;
  public final boolean meleeEnabled;
  public static final class MeleeSlowness {
    public final int duration,amplifier;
    public final double probability;
    MeleeSlowness(JsonObject row,String path) {
      duration=JsonFields.integer(row,"duration_ticks",path);
      amplifier=JsonFields.integer(row,"amplifier",path);
      probability=JsonFields.number(row,"probability",path);
      JsonFields.require(duration>0 && amplifier>=0 && amplifier<=255
          && probability>=0 && probability<=1,path,"Invalid melee slowness");
    }
  }
  public final MeleeSlowness meleeSlowness;
  public final String name;
  public final double meleeBase, knockbackHorizontal, knockbackVertical;
  public final MobSkill skill;
  public final MobSpawnRule spawn;
  public final boolean headshotShield;
  public final double teleportDamageFraction, healHp, ageMovementGain, ageMovementCap;
  public final double rainMovement, rainDamage;
  public final double distantHasteGain, distantHasteCap;
  public final int distantHasteTicks;
  public final int healTicks;
  public final boolean repeatTeleport;
  public final MobSpawnRule teleportSites;
  private final boolean boss;
  public final int attackTicks, firstAttackDelay, entitySize;
  private final JsonObject combat;
  private final List<JsonObject> changes;
  private final JsonObject difficultyHealth;
  private final JsonObject childDeltas;

  MobDefinition(JsonObject c, JsonObject attributes, MobSpawnRule spawn, String path) {
    JsonArray delta = JsonFields.array(attributes, "changes", path);
    difficultyHealth = JsonFields.object(attributes, "health_by_difficulty", path).deepCopy();
    childDeltas = attributes.has("child_attribute_deltas")
        ? JsonFields.object(attributes, "child_attribute_deltas", path).deepCopy() : new JsonObject();
    for (String difficulty : Arrays.asList("normal", "hard", "rip")) {
      int previous = 0;
      JsonArray stages = JsonFields.array(difficultyHealth, difficulty, path);
      JsonFields.require(stages.size() > 0, path, "missing difficulty health");
      for (JsonElement stage : stages) {
        JsonObject row = stage.getAsJsonObject();
        int r = JsonFields.integer(row, "round", path), w = JsonFields.integer(row, "wave", path);
        double hp = JsonFields.number(row, "hp", path);
        int key = r * 100 + w;
        JsonFields.require(r >= 1 && r <= 30 && w >= 1 && w <= 5 && key > previous
            && Double.isFinite(hp) && hp > 0, path, "invalid difficulty health stage");
        previous = key;
      }
    }
    name = JsonFields.string(c, "name", path);
    this.spawn = Objects.requireNonNull(spawn);
    JsonElement bossFlag = JsonFields.field(c, "boss", path);
    JsonFields.require(bossFlag.isJsonPrimitive() && bossFlag.getAsJsonPrimitive().isBoolean(), path, "expected boss boolean");
    boss = bossFlag.getAsBoolean();
    meleeBase = JsonFields.number(c, "melee_base_hp", path);
    attackTicks = JsonFields.integer(c, "attack_ticks", path);
    firstAttackDelay = JsonFields.integer(c, "first_attack_delay_ticks", path);
    entitySize = JsonFields.nullableInt(c, "size", path, 0);
    skill = new MobSkill(c.get("skill"), path + "/skill");
    damageSummons=c.has("damage_summons")
        ?new DamageSummons(JsonFields.object(c,"damage_summons",path),path):null;
    JsonElement melee=c.get("melee_enabled");
    JsonFields.require(melee==null || melee.isJsonPrimitive() && melee.getAsJsonPrimitive().isBoolean(),path,"Expected melee-enabled boolean");
    meleeEnabled=melee==null || melee.getAsBoolean();
    deathBlast=c.has("on_death_explosion")?new DeathBlast(JsonFields.object(c,"on_death_explosion",path),path):null;
    JsonArray kb = JsonFields.array(c, "player_knockback", path);
    JsonFields.require(kb.size() == 2, path, "invalid player knockback");
    knockbackHorizontal = kb.get(0).getAsDouble();
    knockbackVertical = kb.get(1).getAsDouble();
    JsonFields.require(
        Double.isFinite(knockbackHorizontal)
            && Double.isFinite(knockbackVertical)
            && knockbackHorizontal >= 0
            && knockbackVertical >= 0,
        path,
        "invalid knockback");
    combat = c.deepCopy();
    meleeSlowness=c.has("melee_slowness")
        ?new MeleeSlowness(JsonFields.object(c,"melee_slowness",path),path):null;
    headshotShield = c.has("headshot_shield") && c.get("headshot_shield").getAsBoolean();
    JsonObject traits = c.has("traits") ? c.getAsJsonObject("traits") : new JsonObject();
    proximityInvisibilityRadius=traits.has("proximity_invisibility_radius")
        ?JsonFields.number(traits,"proximity_invisibility_radius",path):0;
    JsonFields.require(proximityInvisibilityRadius>=0,path,"Invalid proximity invisibility radius");
    teleportDamageFraction = traits.has("teleport_damage_fraction") ? JsonFields.number(traits, "teleport_damage_fraction", path) : 0;
    repeatTeleport = traits.has("repeat_teleport") && traits.get("repeat_teleport").getAsBoolean();
    teleportSites = traits.has("teleport_sites") ? new MobSpawnRule(traits.getAsJsonObject("teleport_sites"), path) : null;
    healHp = traits.has("heal_hp") ? JsonFields.number(traits, "heal_hp", path) : 0;
    healTicks = traits.has("heal_ticks") ? JsonFields.integer(traits, "heal_ticks", path) : 0;
    ageMovementGain = traits.has("age_movement_gain") ? JsonFields.number(traits, "age_movement_gain", path) : 0;
    ageMovementCap = traits.has("age_movement_cap") ? JsonFields.number(traits, "age_movement_cap", path) : 1;
    rainMovement = traits.has("rain_movement") ? JsonFields.number(traits, "rain_movement", path) : 1;
    rainDamage = traits.has("rain_damage") ? JsonFields.number(traits, "rain_damage", path) : 1;
    distantHasteGain=traits.has("distant_haste_gain")?JsonFields.number(traits,"distant_haste_gain",path):0;
    distantHasteCap=traits.has("distant_haste_cap")?JsonFields.number(traits,"distant_haste_cap",path):1;
    distantHasteTicks=traits.has("distant_haste_ticks")?JsonFields.integer(traits,"distant_haste_ticks",path):0;
    JsonFields.require(teleportDamageFraction >= 0 && teleportDamageFraction <= 1
        && (teleportDamageFraction == 0 || teleportSites != null)
        && healHp >= 0 && (healHp == 0 || healTicks > 0)
        && ageMovementGain >= 0 && ageMovementCap >= 1
        && rainMovement >= 1 && rainDamage >= 1 && distantHasteGain>=0 && distantHasteCap>=1
        && (distantHasteGain==0 || distantHasteTicks>0), path, "Invalid mob traits");
    List<JsonObject> copy = new ArrayList<>();
    for (JsonElement e : delta) copy.add(e.getAsJsonObject().deepCopy());
    changes = Collections.unmodifiableList(copy);
    JsonFields.require(
        meleeBase >= 0 && attackTicks > 0 && !changes.isEmpty(), path, "invalid mob combat");
  }

  public JsonObject combat() {
    return combat.deepCopy();
  }

  public boolean immune(String kind) {
    JsonObject i = combat.getAsJsonObject("immune");
    return i.has(kind) && i.get(kind).getAsBoolean();
  }

  public boolean boss() {
    return boss;
  }

  public Attributes attributes(
      int round,
      int wave,
      double healthFactor,
      double movementFactor,
      double damageFactor,
      boolean earlyBoss) {
    JsonObject merged = new JsonObject();
    boolean found = false;
    for (JsonObject c : changes) {
      int r = c.get("round_as_stated").getAsInt();
      int w =
          c.get("wave_as_stated").isJsonNull()
              ? c.get("source_default_wave").getAsInt()
              : c.get("wave_as_stated").getAsInt();
      if (r > round || r == round && w > wave) break;
      for (Map.Entry<String, JsonElement> e : c.getAsJsonObject("changed_fields_only").entrySet())
        merged.add(e.getKey(), e.getValue());
      found = true;
    }
    JsonObject first = changes.get(0);
    boolean availableEarly = first.has("available_from_round")
        && round >= first.get("available_from_round").getAsInt();
    if (!found && (availableEarly || earlyBoss && name.equals("Bombie")))
      merged = changes.get(0).getAsJsonObject("changed_fields_only").deepCopy();
    else if (!found)
      throw new DefinitionException(name, "no attributes for round " + round + " wave " + wave);
    if (name.equals("Fire Zombie") && round >= 19) merged.addProperty("movement_attribute", 0.34);
    String p = name + "@" + round + ":" + wave;
    return new Attributes(
        JsonFields.number(merged, "health", p) * healthFactor,
        JsonFields.number(merged, "movement_attribute", p) * movementFactor,
        JsonFields.number(merged, "armor_points", p),
        JsonFields.number(merged, "follow_range", p),
        meleeBase * (1 + .02 * (round - 1)) * damageFactor);
  }

  /** Absolute Wiki HP replaces the provisional factor; source speed and damage are applied once. */
  public Attributes attributes(String difficulty, int round, int wave,
      double movementFactor, double damageFactor, boolean summonedByBombie) {
    Attributes base = attributes(round, wave, 1, movementFactor, damageFactor, false);
    double hp = -1, armor = base.armor, movement = base.movement, follow = base.followRange;
    double meleeDamage = base.meleeDamage;
    for (JsonElement stage : difficultyHealth.getAsJsonArray(difficulty)) {
      JsonObject row = stage.getAsJsonObject();
      int r = row.get("round").getAsInt(), w = row.get("wave").getAsInt();
      if (r > round || r == round && w > wave) break;
      hp = row.get("hp").getAsDouble();
      if (row.has("armor_points")) armor = row.get("armor_points").getAsDouble();
      if (row.has("movement_attribute")) movement = JsonFields.number(row, "movement_attribute", name) * movementFactor;
      if (row.has("follow_range")) follow = JsonFields.number(row, "follow_range", name);
      if (row.has("melee_damage_hp")) meleeDamage = JsonFields.number(row,"melee_damage_hp",name) * damageFactor;
    }
    if (summonedByBombie && difficultyHealth.has("bombie_summoned")) {
      for (JsonElement stage : difficultyHealth.getAsJsonObject("bombie_summoned").getAsJsonArray(difficulty)) {
        JsonObject row = stage.getAsJsonObject();
        if (row.get("round").getAsInt() > round) break;
        hp = row.get("hp").getAsDouble();
      }
    }
    JsonFields.require(hp > 0, name, "missing health for difficulty/stage");
    JsonFields.require(movement >= 0 && armor >= 0 && follow > 0 && meleeDamage >= 0, name, "invalid difficulty attributes");
    return new Attributes(hp, movement, armor, follow, meleeDamage);
  }

  public static final class Attributes {
    public final double health, movement, armor, followRange, meleeDamage;

    Attributes(double h, double m, double a, double f, double d) {
      health = h;
      movement = m;
      armor = a;
      followRange = f;
      meleeDamage = d;
    }
  }

  Attributes childAttributes(Attributes base, String parent, String mode, int round, int wave,
      double movementFactor) {
    if (parent == null || !childDeltas.has(parent)
        || !childDeltas.getAsJsonObject(parent).has(mode)) return base;
    double hp=base.health, movement=base.movement, armor=base.armor, follow=base.followRange;
    for (JsonElement stage : childDeltas.getAsJsonObject(parent).getAsJsonArray(mode)) {
      JsonObject row=stage.getAsJsonObject();
      int r=JsonFields.integer(row,"round",name), w=JsonFields.integer(row,"wave",name);
      if (r>round || r==round && w>wave) break;
      JsonObject fields=JsonFields.object(row,"fields",name);
      if (fields.has("health")) hp=JsonFields.number(fields,"health",name);
      if (fields.has("movement_attribute")) movement=JsonFields.number(fields,"movement_attribute",name)*movementFactor;
      if (fields.has("armor_points")) armor=JsonFields.number(fields,"armor_points",name);
      if (fields.has("follow_range")) follow=JsonFields.number(fields,"follow_range",name);
    }
    JsonFields.require(hp>0 && movement>=0 && armor>=0 && follow>0,name,"Invalid child attributes");
    return new Attributes(hp,movement,armor,follow,base.meleeDamage);
  }
}

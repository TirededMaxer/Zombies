package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Typed lifecycle/model definitions compiled independently from source attribute inheritance. */
public final class MobContent {
  public enum DeathTrigger {
    NONE,
    AFTER_WINDOW,
    COMBAT
  }

  public static final class Children {
    public final String mob;
    public final List<String> families;
    public final int count, intervalTicks, parentCap;
    public final DeathTrigger deathTrigger;

    Children(String mob, int count, int interval, int cap, DeathTrigger trigger) {
      this(Collections.singletonList(mob),count,interval,cap,trigger);
    }

    Children(List<String> families, int count, int interval, int cap, DeathTrigger trigger) {
      JsonFields.require(!families.isEmpty(),"children","empty summon families");
      this.families=Collections.unmodifiableList(new ArrayList<>(families));
      String mob=families.get(0);
      this.mob = mob;
      this.count = count;
      intervalTicks = interval;
      parentCap = cap;
      deathTrigger = trigger;
      JsonFields.require(count > 0 && interval >= 0 && cap > 0, "children", "invalid lifecycle");
    }
  }

  public static final class Visual {
    public final String id, mob, entityType;
    public final int round, wave, size;
    public final int availableRound;
    private final Set<String> difficulties;
    public final boolean baby, angry, armorFromEquipment;
    private final JsonObject source;

    Visual(JsonObject v, MobDefinition family) {
      id = JsonFields.string(v, "id", "mob-visuals");
      mob = JsonFields.string(v, "mob", id);
      entityType = JsonFields.string(v, "entity_type_1_8", id);
      round = JsonFields.integer(v, "from_round", id);
      wave = JsonFields.integer(v, "from_wave", id);
      availableRound = v.has("available_from_round") ? v.get("available_from_round").getAsInt() : round;
      Set<String> modes = new HashSet<>();
      if (v.has("difficulties"))
        for (JsonElement mode : v.getAsJsonArray("difficulties")) modes.add(mode.getAsString());
      else modes.addAll(Arrays.asList("normal", "hard", "rip"));
      JsonFields.require(!modes.isEmpty() && Arrays.asList("normal", "hard", "rip").containsAll(modes)
          && availableRound > 0 && availableRound <= round, id, "invalid appearance difficulty/availability");
      difficulties = Collections.unmodifiableSet(modes);
      size = Objects.requireNonNull(family, "Unknown visual family").entitySize;
      baby = v.has("baby") && v.get("baby").getAsBoolean();
      angry = v.has("angry") && v.get("angry").getAsBoolean();
      JsonElement armor = v.get("armor_from_equipment");
      JsonFields.require(armor == null || armor.isJsonPrimitive()
          && armor.getAsJsonPrimitive().isBoolean(), id, "Expected equipment armor boolean");
      armorFromEquipment = armor != null && armor.getAsBoolean();
      source = v.deepCopy();
      JsonFields.require(round > 0 && wave > 0 && size >= 0, id, "invalid appearance stage");
    }

    /** Equipment/head texture/attachment payload remains opaque but defensively copied. */
    public JsonObject source() {
      return source.deepCopy();
    }
  }

  public final Map<String, Visual> visuals;
  public static Children abilityChildren(List<String> families) {
    return new Children(families,families.size(),0,Integer.MAX_VALUE,DeathTrigger.NONE);
  }
  public final Map<String, Children> deathChildren, periodicChildren;
  public final int primaryCap, childCap, childLifetimeTicks;

  /** Explicit D11/D51 engineering limits; not parsed from prose. */
  public final int childQueueTicks = 20;

  public final double childOffsetRadius = .5;
  private final Map<String, List<Visual>> byFamily;

  MobContent(String profileId,Map<String, MobDefinition> families, JsonObject models, JsonObject waves) {
    Map<String, Visual> index = new TreeMap<>();
    Map<String, List<Visual>> grouped = new TreeMap<>();
    for (JsonElement e : JsonFields.array(models, "variants", "mob-visuals")) {
      JsonObject raw = e.getAsJsonObject();
      JsonFields.require(!raw.has("armor_from_equipment") || profileId.equals("prison_v1"),
          "mob-visuals", "Equipment armor policy requires the Prison profile");
      Visual v = new Visual(raw, families.get(JsonFields.string(raw, "mob", "mob-visuals")));
      JsonFields.require(
          families.containsKey(v.mob) && index.put(v.id, v) == null,
          v.id,
          "unknown family or duplicate appearance");
      grouped.computeIfAbsent(v.mob, key -> new ArrayList<>()).add(v);
    }
    for (String family : families.keySet()) {
      List<Visual> variants = grouped.get(family);
      JsonFields.require(variants != null && !variants.isEmpty(), family, "missing visual");
      variants.sort(Comparator.comparingInt((Visual v) -> v.round).thenComparingInt(v -> v.wave));
      Set<String> stages = new HashSet<>();
      for (Visual v : variants)
        JsonFields.require(stages.add(v.round + ":" + v.wave + ":" + new TreeSet<>(v.difficulties)),
            v.id, "duplicate appearance stage");
      grouped.put(family, Collections.unmodifiableList(variants));
    }
    visuals = Collections.unmodifiableMap(index);
    byFamily = Collections.unmodifiableMap(grouped);
    JsonObject caps = JsonFields.object(waves, "scheduler_choices", "wave-design");
    primaryCap = JsonFields.integer(caps, "primary_alive_cap", "scheduler");
    childCap = JsonFields.integer(caps, "child_alive_cap", "scheduler");
    JsonObject defaults = JsonFields.object(waves, "child_defaults", "wave-design");
    childLifetimeTicks = JsonFields.integer(defaults, "lifetime_ticks", "children");
    JsonFields.require(
        primaryCap == 128 && childCap == 96 && childLifetimeTicks == 600,
        "children",
        "frozen capacity/lifetime changed");
    Map<String, Children> death = new TreeMap<>(), periodic = new TreeMap<>();
    for (JsonElement e : JsonFields.array(waves, "lifecycle", "wave-design")) {
      JsonObject row = e.getAsJsonObject();
      String parent = JsonFields.string(row, "parent", "lifecycle"),
          child = JsonFields.string(row, "child", parent),
          trigger = JsonFields.string(row, "trigger", parent);
      int count = JsonFields.integer(row, "count", parent);
      requireFamily(families, parent, child);
      if (trigger.equals("death_after_window_exit"))
        death.put(
            parent, new Children(child, count, 0, Integer.MAX_VALUE, DeathTrigger.AFTER_WINDOW));
      else if (trigger.equals("every100ticks_after_window_exit_while_parent_alive"))
        periodic.put(
            parent,
            new Children(
                child,
                count,
                100,
                JsonFields.integer(row, "max_live_children_per_parent", parent),
                DeathTrigger.NONE));
      else throw new DefinitionException(parent, "unrecognized lifecycle contract");
    }
    for (MobDefinition family : families.values()) {
      if(family.damageSummons!=null) {
        JsonFields.require(profileId.equals("prison_v1"),family.name,"Damage summons require Prison");
        for(String child:family.damageSummons.quotas.keySet())requireFamily(families,family.name,child);
      }
      JsonElement skillElement = family.combat().get("skill");
      if (skillElement == null || skillElement.isJsonNull()) continue;
      JsonObject skill = skillElement.getAsJsonObject();
      String kind = JsonFields.string(skill, "kind", family.name);
      JsonObject summon = kind.equals("summon") ? skill : skill.getAsJsonObject("summon");
      if (summon != null) {
        String child = JsonFields.string(summon, "mob", family.name);
        requireFamily(families, family.name, child);
        List<String> children=new ArrayList<>();
        if (summon.has("families"))
          for (JsonElement name : summon.getAsJsonArray("families")) {
            requireFamily(families,family.name,name.getAsString());
            children.add(name.getAsString());
          }
        else children.add(child);
        Children previous =
            periodic.put(
                family.name,
                new Children(
                    children,
                    JsonFields.integer(summon, "count", family.name),
                    JsonFields.integer(summon, "interval_ticks", family.name),
                    JsonFields.integer(summon, "max_alive", family.name),
                    DeathTrigger.NONE));
        JsonFields.require(previous == null, family.name, "duplicate periodic summon");
      }
      if (skill.has("on_death")) {
        JsonObject rule = JsonFields.object(skill, "on_death", family.name);
        if(rule.has("mob_quotas")) {
          JsonFields.require(profileId.equals("prison_v1"),family.name,
              "Mixed death offspring requires the Prison profile");
          JsonFields.require(!rule.has("mob") && !rule.has("count"),family.name,
              "Mixed death quotas conflict with legacy mob/count");
          JsonObject quotas=JsonFields.object(rule,"mob_quotas",family.name);
          List<String> offspring=new ArrayList<>();
          for(Map.Entry<String,JsonElement> row:quotas.entrySet()) {
            requireFamily(families,family.name,row.getKey());
            int count=JsonFields.integer(quotas,row.getKey(),family.name+"/on_death/mob_quotas");
            JsonFields.require(count>0 && count<=childCap-offspring.size(),family.name,
                "Death offspring quota must fit the child capacity");
            for(int i=0;i<count;i++)offspring.add(row.getKey());
          }
          JsonFields.require(!offspring.isEmpty() && !death.containsKey(family.name),family.name,
              "Empty or duplicate death offspring rule");
          death.put(family.name,new Children(offspring,offspring.size(),0,Integer.MAX_VALUE,
              DeathTrigger.COMBAT));
          continue;
        }
        String child = JsonFields.string(rule, "mob", family.name);
        requireFamily(families, family.name, child);
        death.put(
            family.name,
            new Children(
                child,
                JsonFields.integer(rule, "count", family.name),
                0,
                Integer.MAX_VALUE,
                DeathTrigger.COMBAT));
      }
    }
    deathChildren = Collections.unmodifiableMap(death);
    for (Map.Entry<String, Children> rule : periodic.entrySet())
      JsonFields.require(
          rule.getValue().intervalTicks > 0, rule.getKey(), "invalid summon interval");
    periodicChildren = Collections.unmodifiableMap(periodic);
  }

  private static void requireFamily(
      Map<String, MobDefinition> families, String parent, String child) {
    JsonFields.require(
        families.containsKey(parent) && families.containsKey(child),
        parent,
        "unknown child family");
  }

  public Visual visual(String family, String explicitId, int round, int wave, boolean earlyBoss) {
    return visual(family, explicitId, round, wave, earlyBoss, "normal");
  }

  public Visual visual(String family, String explicitId, int round, int wave, boolean earlyBoss,
      String difficulty) {
    if (explicitId != null) {
      Visual chosen = visuals.get(explicitId);
      JsonFields.require(chosen != null && chosen.mob.equals(family)
          && chosen.difficulties.contains(difficulty), "visual", "wrong family/id/difficulty");
      JsonFields.require(
          chosen.round < round
              || chosen.round == round && chosen.wave <= wave
              || chosen.availableRound <= round && chosen.availableRound < chosen.round
              || earlyBoss && family.equals("Bombie"),
          chosen.id,
          "future appearance selected");
      return chosen;
    }
    List<Visual> choices = byFamily.get(family);
    JsonFields.require(choices != null, family, "unknown visual family");
    Visual chosen = null;
    for (Visual v : choices) {
      if (!v.difficulties.contains(difficulty)) continue;
      if (v.round > round || v.round == round && v.wave > wave) {
        if (chosen == null && v.availableRound <= round && v.availableRound < v.round) chosen = v;
        continue;
      }
      chosen = v;
    }
    if (chosen == null && earlyBoss && family.equals("Bombie")) chosen = choices.get(0);
    JsonFields.require(chosen != null, family, "missing appearance at stage");
    return chosen;
  }
}

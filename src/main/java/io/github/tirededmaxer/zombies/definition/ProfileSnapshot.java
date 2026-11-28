package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Immutable compiled content. Opaque documents are defensively copied on access. */
public final class ProfileSnapshot {
  public final String id, revision;
  public final SpatialDefinition spatial;
  public final MobContent mobContent;
  public final Map<String, MobAppearance> mobAppearances;
  public final ShopContent shops;
  public final TeamMachineContent teamMachine;
  public final ChestContent chest;
  public final PowerupContent powerups;
  public final UiContent ui;
  public final HologramContent holograms;
  public final ArchiveModelContent archiveModels;
  public final EffectContent effects;
  public final BadBloodContent badBlood;
  public final PrisonBuildableContent prisonBuildables;
  public final PrisonWorkbenchContent prisonWorkbenches;
  public final PrisonCraftingContent prisonCrafting;
  public final PrisonPartsContent prisonParts;
  public final PrisonTurretContent prisonTurret;
  public final PrisonWardenContent prisonWarden;
  public final PrisonBoilerContent prisonBoiler;
  public final PrisonEscapeContent prisonEscape;
  public final PrisonTeleporterContent prisonTeleporters;
  public final PrisonSkillRuntimeContent prisonSkillRuntime;
  public final Map<String, WeaponDefinition> weapons;
  public final Map<String, SkillDefinition> skills;
  public final Map<String, MobDefinition> mobs;
  public final Map<String, List<RoundDefinition>> rounds;
  private final Map<String, JsonElement> documents;

  ProfileSnapshot(
      String id,
      String revision,
      Map<String, WeaponDefinition> w,
      Map<String, MobDefinition> m,
      Map<String, List<RoundDefinition>> r,
      Map<String, JsonElement> d) {
    this.id = id;
    this.revision = revision;
    spatial = new SpatialDefinition(d.get("spatial-adopted").getAsJsonObject());
    for (MobDefinition mob : m.values())
      for (MobSpawnRule.Site site : mob.spawn.sites)
        JsonFields.require(spatial.regions.containsKey(site.region)
            && spatial.gameplayBounds.contains(site.feet), mob.name, "spawn outside map/unknown region");
    mobContent =
        new MobContent(
            id,
            m,
            d.get("mob-visuals-adopted").getAsJsonObject(),
            d.get("wave-design").getAsJsonObject());
    mobAppearances = MobAppearance.compile(mobContent, d.get("mob-head-textures").getAsJsonArray());
    weapons = Collections.unmodifiableMap(new LinkedHashMap<>(w));
    Map<String, SkillDefinition> activeSkills = new LinkedHashMap<>();
    JsonElement skillSource = d.get("prison-skills");
    if (skillSource != null) {
      JsonObject source = skillSource.getAsJsonObject();
      JsonFields.require(id.equals("prison_v1")
          && JsonFields.string(source,"profileId","prison/skills").equals(id)
          && JsonFields.integer(source,"schemaVersion","prison/skills")==1
          && JsonFields.integer(source,"slot","prison/skills")==4,
          id,"Prison skills require their own profile and slot");
      for (JsonElement row : JsonFields.array(source,"skills","prison/skills")) {
        SkillDefinition skill = new SkillDefinition(row.getAsJsonObject());
        JsonFields.require(!weapons.containsKey(skill.id)
            && activeSkills.put(skill.id,skill)==null,skill.id,"Duplicate skill or weapon identity");
      }
      JsonFields.require(!activeSkills.isEmpty(),id,"Empty Prison skill definitions");
    }
    skills = Collections.unmodifiableMap(activeSkills);
    shops =
        new ShopContent(
            spatial,
            weapons,
            skills,
            d.get("economy-adopted").getAsJsonObject(),
            d.get("perks-player-adopted").getAsJsonObject());
    teamMachine = new TeamMachineContent(spatial, d.get("economy-adopted").getAsJsonObject());
    chest =
        new ChestContent(
            spatial,
            weapons,
            skills,
            shops,
            d.get("chest-migration").getAsJsonObject(),
            d.get("economy-adopted").getAsJsonObject());
    mobs = Collections.unmodifiableMap(new LinkedHashMap<>(m));
    JsonElement escape=d.get("prison-escape");
    JsonFields.require(escape==null || id.equals("prison_v1"),id,"Prison escape in another map profile");
    prisonEscape=escape==null?null:new PrisonEscapeContent(escape.getAsJsonObject());
    if(prisonEscape!=null) {
      JsonFields.require(spatial.regions.containsKey(prisonEscape.region) && mobs.containsKey("Warden") && mobs.get("Warden").boss(),id,"Missing escape room/Warden");
      for(List<String> group:prisonEscape.groups)JsonFields.require(mobs.keySet().containsAll(group),id,"Missing escape enemy family");
      for(Map.Entry<String,String> visual:prisonEscape.visuals.entrySet())JsonFields.require(mobContent.visuals.containsKey(visual.getValue())
          && mobContent.visuals.get(visual.getValue()).mob.equals(visual.getKey()),id,"Wrong escape appearance family");
      for(String window:prisonEscape.windows)JsonFields.require(spatial.windows.containsKey(window)
          && spatial.windows.get(window).region.equals(prisonEscape.region),id,"Escape window outside its room");
      for(io.github.tirededmaxer.zombies.core.Vec3 point:Arrays.asList(prisonEscape.stand,prisonEscape.selection,prisonEscape.wardenSite))
        JsonFields.require(spatial.gameplayBounds.contains(point),id,"Escape position outside Prison");
      for(io.github.tirededmaxer.zombies.core.BlockPos cell:prisonEscape.sealCells)JsonFields.require(spatial.gameplayBounds.contains(cell.center()),id,"Escape seal outside Prison");
      for(io.github.tirededmaxer.zombies.core.BlockPos cell:prisonEscape.terminal.keySet())JsonFields.require(spatial.gameplayBounds.contains(cell.center()),id,"Helicopter terminal outside Prison");
    }
    JsonElement boiler=d.get("prison-boiler");
    JsonFields.require(boiler==null || id.equals("prison_v1"),id,"Prison boiler in another map profile");
    prisonBoiler=boiler==null?null:new PrisonBoilerContent(boiler.getAsJsonObject());
    if(prisonBoiler!=null) {
      JsonFields.require(mobs.containsKey("Blaze") && spatial.regions.containsKey(prisonBoiler.region)
          && spatial.regions.containsKey("the_deep") && spatial.gameplayBounds.contains(prisonBoiler.stand)
          && spatial.gameplayBounds.contains(prisonBoiler.selection),id,"Missing boiler mob/region or invalid switch");
      for(io.github.tirededmaxer.zombies.core.Vec3 site:prisonBoiler.blazeSites)
        JsonFields.require(spatial.gameplayBounds.contains(site),id,"Blaze site outside Prison");
      for(io.github.tirededmaxer.zombies.core.BlockPos cell:prisonBoiler.floodCells)
        JsonFields.require(spatial.gameplayBounds.contains(cell.center()),id,"Flood cell outside Prison");
    }
    JsonElement teleporters=d.get("prison-teleporters");
    JsonFields.require(teleporters==null || id.equals("prison_v1"),id,"Prison teleporters in another map");
    prisonTeleporters=teleporters==null?null:new PrisonTeleporterContent(teleporters.getAsJsonObject());
    if(prisonTeleporters!=null)for(PrisonTeleporterContent.Pad pad:prisonTeleporters.pads.values()) {
      JsonFields.require(spatial.regions.containsKey(pad.region) && spatial.gameplayBounds.contains(pad.landing)
          && spatial.gameplayBounds.contains(pad.selection),pad.id,"Pad outside Prison");
      for(io.github.tirededmaxer.zombies.core.BlockPos block:pad.blocks)
        JsonFields.require(spatial.gameplayBounds.contains(block.center()),pad.id,"Pad block outside Prison");
    }
    JsonElement skillRuntime=d.get("prison-skill-runtime");
    JsonFields.require(skillRuntime==null||id.equals("prison_v1"),id,"Prison skill runtime in another map");
    prisonSkillRuntime=skillRuntime==null?null:new PrisonSkillRuntimeContent(skillRuntime.getAsJsonObject());
    powerups = new PowerupContent(d.get("powerups-adopted").getAsJsonObject());
    rounds = Collections.unmodifiableMap(new LinkedHashMap<>(r));
    documents = Collections.unmodifiableMap(new LinkedHashMap<>(d));
    JsonObject combat = document("mob-combat-adopted");
    JsonElement warden=d.get("prison-warden");
    JsonFields.require(warden==null || id.equals("prison_v1"),id,"Warden abilities require the Prison profile");
    prisonWarden=warden==null?null:new PrisonWardenContent(warden.getAsJsonObject());
    if(prisonWarden!=null) {
      JsonFields.require(mobs.containsKey("Warden") && mobs.get("Warden").boss(),id,"Missing Warden boss family");
      JsonFields.require(mobs.keySet().containsAll(prisonWarden.summons.keySet()),id,"Missing Warden summon families");
    }
    badBlood = combat.has("bad_blood")
        ? new BadBloodContent(this, combat.getAsJsonObject("bad_blood")) : null;
    JsonFields.require(!id.equals("bad_blood_v1") || badBlood != null,
        id, "Missing Bad Blood progression");
    JsonElement buildables = d.get("prison-buildables");
    JsonFields.require(buildables == null || id.equals("prison_v1"),
        id, "Prison buildables in another map profile");
    prisonBuildables = buildables == null ? null
        : new PrisonBuildableContent(buildables.getAsJsonObject());
    if (prisonBuildables != null)
      for (PrisonBuildableContent.Part part : prisonBuildables.parts.values())
        JsonFields.require(spatial.regions.keySet().containsAll(part.regions),
            part.id,"Prison part references an unknown map region");
    JsonElement workbenches=d.get("prison-workbenches");
    JsonFields.require(workbenches==null || id.equals("prison_v1") && prisonBuildables!=null,
        id,"Prison workbenches require Prison buildables");
    prisonWorkbenches=workbenches==null?null:new PrisonWorkbenchContent(workbenches.getAsJsonObject());
    if(prisonWorkbenches!=null)
      for(PrisonWorkbenchContent.Table table:prisonWorkbenches.tables.values())
        JsonFields.require(spatial.regions.containsKey(table.region),table.id,"Unknown workbench region");
    JsonElement crafting=d.get("prison-crafting-ui");
    JsonFields.require(crafting==null || id.equals("prison_v1") && prisonBuildables!=null && prisonWorkbenches!=null,
        id,"Prison crafting menu requires its world bindings");
    prisonCrafting=crafting==null?null:new PrisonCraftingContent(crafting.getAsJsonObject(),prisonBuildables);
    JsonElement parts=d.get("prison-parts");
    JsonFields.require(parts==null || id.equals("prison_v1") && prisonBuildables!=null
        && prisonWorkbenches!=null && prisonCrafting!=null,id,"Prison parts require their world/crafting bindings");
    prisonParts=parts==null?null:new PrisonPartsContent(parts.getAsJsonObject(),prisonBuildables);
    if(prisonParts!=null) {
      prisonParts.requireComplete(prisonBuildables);
      for(PrisonPartsContent.Model model:prisonParts.models.values())
        for(PrisonPartsContent.Site site:model.sites)
          JsonFields.require(spatial.regions.containsKey(site.region) && spatial.gameplayBounds.contains(site.origin)
              && spatial.gameplayBounds.contains(site.stand),site.id,"Part site outside Prison world");
    }
    JsonElement turret = d.get("prison-turret");
    JsonFields.require(turret == null || id.equals("prison_v1"),
        id,"Prison turret in another map profile");
    prisonTurret = turret == null ? null : new PrisonTurretContent(turret.getAsJsonObject());
    JsonFields.require(prisonTurret == null || (prisonBuildables != null
        && prisonBuildables.recipes.containsKey(prisonTurret.requiredBuildable)),
        id,"Prison turret requires its buildable recipe");
    JsonFields.require(prisonTurret == null || !skills.containsKey("deployable_turret")
        || skills.get("deployable_turret").cooldownTicks==prisonTurret.cooldownTicks,
        id,"Turret skill cooldown disagreement");
    for (SpatialDefinition.Door door : spatial.doors.values()) {
      JsonFields.require(door.requiredKey == null || (id.equals("prison_v1")
          && prisonBuildables != null && prisonBuildables.recipes.containsKey(door.requiredKey)),
          door.id,"Key-gated door outside a configured Prison profile");
      JsonFields.require((door.purchasable && door.oneWayFrom == null && !door.customNavigation) || id.equals("prison_v1"),
          door.id,"Prison-only scripted or one-way door outside Prison");
    }
    for (ShopContent.Product product : shops.products.values())
      JsonFields.require(product.requiredBuildable == null || (id.equals("prison_v1")
          && prisonBuildables != null && prisonBuildables.recipes.containsKey(product.requiredBuildable)),
          product.id,"Buildable shop outside a configured Prison profile");
    ui = new UiContent(this);
    holograms = new HologramContent(this);
    archiveModels =
        new ArchiveModelContent(document("map-models-adopted"), holograms.entries.keySet());
    effects =
        new EffectContent(
            document("effects-adopted"),
            document("particle-presets"),
            weapons.keySet(),
            mobs.keySet());
  }

  public WeaponDefinition weapon(String id) {
    WeaponDefinition d = weapons.get(id);
    if (d == null) throw new IllegalArgumentException("unknown weapon " + id);
    return d;
  }

  public JsonObject document(String name) {
    JsonElement d = documents.get(name);
    if (d == null) throw new IllegalArgumentException("unknown document " + name);
    return d.getAsJsonObject().deepCopy();
  }

  public JsonElement resource(String name) {
    JsonElement d = documents.get(name);
    if (d == null) throw new IllegalArgumentException("unknown resource " + name);
    return d.deepCopy();
  }

  public RoundDefinition round(String difficulty, int round) {
    List<RoundDefinition> rs = rounds.get(difficulty);
    if (rs == null || round < 1 || round > rs.size())
      throw new IllegalArgumentException("unknown round");
    return rs.get(round - 1);
  }

  public double damageFactor(String difficulty) {
    JsonObject modifiers =
        documents
            .get("wave-design")
            .getAsJsonObject()
            .getAsJsonObject("provisional_difficulty_modifiers");
    if (!modifiers.has(difficulty)) throw new IllegalArgumentException("Unknown difficulty");
    return modifiers.getAsJsonObject(difficulty).get("final_attack_damage").getAsDouble();
  }

  public MobDefinition.Attributes attributes(String mob, String difficulty, int round, int wave) {
    return attributes(mob, difficulty, round, wave, false);
  }

  public MobDefinition.Attributes attributes(String mob, String difficulty, int round, int wave,
      boolean summonedByBombie) {
    JsonObject mods =
        documents
            .get("wave-design")
            .getAsJsonObject()
            .getAsJsonObject("provisional_difficulty_modifiers")
            .getAsJsonObject(difficulty);
    return mobs.get(mob)
        .attributes(
            difficulty,
            round,
            wave,
            mods.get("movement").getAsDouble(),
            mods.get("final_attack_damage").getAsDouble(),
            summonedByBombie);
  }

  public MobDefinition.Attributes attributes(String mob, String difficulty, int round, int wave,
      String parentMob) {
    double movement = documents.get("wave-design").getAsJsonObject().getAsJsonObject("provisional_difficulty_modifiers")
        .getAsJsonObject(difficulty).get("movement").getAsDouble();
    return mobs.get(mob).childAttributes(attributes(mob,difficulty,round,wave,
        "Bombie".equals(parentMob)),parentMob,difficulty,round,wave,movement);
  }

  /** Freeze the selected wardrobe's armor alongside the per-difficulty and parent HP. */
  public MobDefinition.Attributes attributes(String mob, String difficulty, int round, int wave,
      String parentMob, MobContent.Visual visual) {
    JsonFields.require(mob.equals(visual.mob) && mobContent.visuals.get(visual.id) == visual,
        mob, "Appearance is not from this profile/family");
    MobDefinition.Attributes base = attributes(mob, difficulty, round, wave, parentMob);
    if (!visual.armorFromEquipment) return base;
    return new MobDefinition.Attributes(base.health, base.movement,
        mobAppearances.get(visual.id).armorPoints, base.followRange, base.meleeDamage);
  }
}

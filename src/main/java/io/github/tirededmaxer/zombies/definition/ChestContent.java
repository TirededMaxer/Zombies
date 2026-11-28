package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Typed fixed prize pool, clock parameters and migration sites compiled before arena admission. */
public final class ChestContent {
  public final String initialSite;
  public final List<String> initialSites;
  public final int price, awardTicks, claimTicks, migrationTicks, awardLevel;
  public final List<String> pool;
  public final Set<String> skillPrizes;
  public final List<Integer> animationTicks;
  public final Map<String, SpatialDefinition.ChestSite> sites;

  ChestContent(
      SpatialDefinition spatial,
      Map<String, WeaponDefinition> weapons,
      Map<String, SkillDefinition> skills,
      ShopContent shops,
      JsonObject chest,
      JsonObject economy) {
    String path = "chest-migration";
    // The adopted file contains a human annotation here; bind its exact known form explicitly,
    // rather than silently parsing prose as a runtime identity or editing research inputs.
    String initial = JsonFields.string(chest, "initial_site", path);
    initialSite = initial.startsWith("chest_hotel;") ? "chest_hotel" : initial;
    JsonFields.require(
        initial.equals(initialSite)
            || initial.equals(
                "chest_hotel; initial box may be in locked Hotel and becomes usable after opening"
                    + " it"),
        path + "/initial_site",
        "unsupported annotated initial site");
    sites = spatial.chestSites;
    JsonFields.require(sites.containsKey(initialSite), path + "/initial_site", "unknown site");
    List<String> starts = new ArrayList<>();
    if (chest.has("initial_sites")) {
      for (JsonElement value : JsonFields.array(chest, "initial_sites", path)) {
        String id = value.getAsString();
        JsonFields.require(sites.containsKey(id) && !starts.contains(id), path, "invalid initial chest site");
        starts.add(id);
      }
      JsonFields.require(!starts.isEmpty() && starts.contains(initialSite), path, "empty initial chest choices");
    } else starts.add(initialSite);
    initialSites = Collections.unmodifiableList(starts);
    JsonObject rules = JsonFields.object(chest, "transaction_rules", path);
    price = positive(rules, "price_gold", path + "/transaction_rules");
    JsonFields.require(
        price
            == JsonFields.integer(
                JsonFields.object(economy, "prices", "economy-adopted"),
                "chest",
                "economy-adopted/prices"),
        path,
        "chest price disagreement");
    JsonObject tx = JsonFields.object(chest, "transaction", path);
    claimTicks = positive(tx, "claim_window_ticks", path + "/transaction");
    migrationTicks = positive(tx, "duration_ticks", path + "/transaction");
    JsonObject presentation = JsonFields.object(chest, "roll_presentation", path);
    awardTicks = positive(presentation, "award_at_ticks", path + "/roll_presentation");
    List<Integer> updates = new ArrayList<>();
    for (JsonElement tick : JsonFields.array(presentation, "update_at_ticks", path)) {
      JsonObject boxed = new JsonObject();
      boxed.add("tick", tick);
      int value = JsonFields.integer(boxed, "tick", path + "/roll_presentation/update_at_ticks");
      JsonFields.require(
          value >= 0
              && value < awardTicks
              && (updates.isEmpty() || value > updates.get(updates.size() - 1)),
          path,
          "invalid animation clock order");
      updates.add(value);
    }
    JsonFields.require(!updates.isEmpty() && updates.get(0) == 0, path, "animation starts at zero");
    animationTicks = Collections.unmodifiableList(updates);
    JsonObject prizes = JsonFields.object(chest, "prize_pool", path);
    awardLevel = JsonFields.integer(prizes, "upgrade_level_on_award", path + "/prize_pool");
    JsonFields.require(awardLevel == 0, path + "/prize_pool", "awards must be base level");
    SortedSet<String> eligible = new TreeSet<>(weapons.keySet());
    eligible.removeAll(Arrays.asList("knife", "pistol", "practice_gun"));
    SortedSet<String> wall = new TreeSet<>();
    for (ShopContent.Product product : shops.products.values())
      if (product.kind == ShopContent.Kind.WEAPON) wall.add(product.item);
    eligible.removeAll(wall);
    SortedSet<String> adopted = strings(prizes, "weapons", path + "/prize_pool");
    JsonFields.require(
        adopted.equals(eligible),
        path + "/prize_pool/weapons",
        "pool must cover all and only non-wall, non-starter weapons");
    SortedSet<String> adoptedSkills = prizes.has("skills")
        ? strings(prizes,"skills",path+"/prize_pool") : new TreeSet<>();
    SortedSet<String> eligibleSkills = new TreeSet<>();
    for (SkillDefinition skill : skills.values()) if (skill.chestReward) eligibleSkills.add(skill.id);
    JsonFields.require(adoptedSkills.equals(eligibleSkills),path,"Skill prize coverage disagreement");
    SortedSet<String> combined = new TreeSet<>(adopted);
    JsonFields.require(Collections.disjoint(combined,adoptedSkills),path,"Ambiguous prize kind");
    combined.addAll(adoptedSkills);
    JsonFields.require(!combined.isEmpty(),path,"Empty chest pool");
    skillPrizes = Collections.unmodifiableSet(adoptedSkills);
    JsonFields.require(
        strings(prizes, "direct_purchase_weapons", path + "/prize_pool").equals(wall),
        path + "/prize_pool/direct_purchase_weapons",
        "wall weapon disagreement");
    JsonFields.require(
        strings(prizes, "explicit_starter_exclusions", path + "/prize_pool")
            .equals(new TreeSet<>(Arrays.asList("knife", "pistol", "practice_gun"))),
        path,
        "starter exclusion disagreement");
    JsonObject weights = JsonFields.object(prizes, "weights", path + "/prize_pool");
    JsonFields.require(
        weights.entrySet().size() == combined.size(), path, "extra or missing weights");
    for (String weapon : combined) {
      JsonFields.require(
          JsonFields.integer(weights, weapon, path + "/prize_pool/weights") == 1,
          path,
          "pool must be uniform");
      if (weapons.containsKey(weapon)) weapons.get(weapon).level(awardLevel);
    }
    pool = Collections.unmodifiableList(new ArrayList<>(combined));
    Set<String> seen = new TreeSet<>();
    for (JsonElement entry : JsonFields.array(chest, "candidate_sites", path)) {
      JsonObject candidate = entry.getAsJsonObject();
      String id = JsonFields.string(candidate, "site_id", path + "/candidate_sites");
      SpatialDefinition.ChestSite site = sites.get(id);
      JsonFields.require(seen.add(id) && site != null, path, "duplicate or unknown migration site");
      JsonFields.require(
          site.region.equals(JsonFields.string(candidate, "region_id", path))
              && site.price == price
              && JsonFields.integer(candidate, "gold", path) == price,
          path + "/candidate_sites/" + id,
          "site binding or price disagreement");
      JsonObject position = JsonFields.object(candidate, "position", path);
      JsonFields.require(
          site.block.x == JsonFields.integer(position, "x", path)
              && site.block.y == JsonFields.integer(position, "y", path)
              && site.block.z == JsonFields.integer(position, "z", path),
          path,
          "site coordinate disagreement");
      JsonArray blocks = JsonFields.array(candidate, "pair_blocks", path);
      JsonFields.require(
          site.blocks.size() == 2 && blocks.size() == 2, path, "paired chest required");
      for (int i = 0; i < 2; i++) {
        JsonObject block = blocks.get(i).getAsJsonObject();
        io.github.tirededmaxer.zombies.world.LegacyBlockState actual = site.blocks.get(i);
        JsonArray xyz = JsonFields.array(block, "position", path);
        JsonFields.require(xyz.size() == 3, path, "invalid chest coordinate");
        JsonObject numbers = new JsonObject();
        numbers.add("x", xyz.get(0));
        numbers.add("y", xyz.get(1));
        numbers.add("z", xyz.get(2));
        JsonFields.require(
            actual.position.x == JsonFields.integer(numbers, "x", path)
                && actual.position.y == JsonFields.integer(numbers, "y", path)
                && actual.position.z == JsonFields.integer(numbers, "z", path)
                && actual.id == 54
                && actual.id == JsonFields.integer(block, "id", path)
                && actual.data == JsonFields.integer(block, "data", path),
            path,
            "physical paired chest disagreement");
      }
    }
    JsonFields.require(
        seen.equals(sites.keySet()), path, "migration sites must match spatial profile");
  }

  private static SortedSet<String> strings(JsonObject o, String key, String path) {
    SortedSet<String> result = new TreeSet<>();
    for (JsonElement item : JsonFields.array(o, key, path)) {
      JsonFields.require(
          item.isJsonPrimitive() && item.getAsJsonPrimitive().isString(),
          path,
          "expected string entry");
      JsonFields.require(result.add(item.getAsString()), path + "/" + key, "duplicate entry");
    }
    return result;
  }

  private static int positive(JsonObject o, String key, String path) {
    int value = JsonFields.integer(o, key, path);
    JsonFields.require(value > 0, path + "/" + key, "positive clock or price required");
    return value;
  }
}

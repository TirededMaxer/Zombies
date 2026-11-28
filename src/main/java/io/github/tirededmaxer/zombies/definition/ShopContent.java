package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;

/** Frozen map-bound shop identities and prices. No runtime parsing of lore or prose. */
public final class ShopContent {
  public enum Kind {
    WEAPON,
    SKILL,
    ARMOR,
    PERK,
    POWER,
    UPGRADE
  }

  /** Native inventory order: boots, leggings, chestplate, helmet. */
  public enum ArmorSlot {
    BOOTS, LEGGINGS, CHESTPLATE, HELMET
  }

  public enum ArmorPart {
    UPPER_BODY(ArmorSlot.HELMET, ArmorSlot.CHESTPLATE),
    LOWER_BODY(ArmorSlot.LEGGINGS, ArmorSlot.BOOTS),
    CHEST_AND_BOOTS(ArmorSlot.CHESTPLATE, ArmorSlot.BOOTS),
    HELMET_AND_LEGGINGS(ArmorSlot.HELMET, ArmorSlot.LEGGINGS),
    HELMET(ArmorSlot.HELMET),
    CHESTPLATE(ArmorSlot.CHESTPLATE),
    LEGGINGS(ArmorSlot.LEGGINGS),
    BOOTS(ArmorSlot.BOOTS);

    public final Set<ArmorSlot> slots;

    ArmorPart(ArmorSlot... slots) {
      this.slots = Collections.unmodifiableSet(EnumSet.copyOf(Arrays.asList(slots)));
    }
  }

  /** Native 1.8 ItemArmor.EnumArmorMaterial points for each actual equipment slot. */
  public enum ArmorQuality {
    LEATHER(1, 2, 3, 1),
    GOLD(1, 3, 5, 2),
    CHAINMAIL(1, 4, 5, 2),
    IRON(2, 5, 6, 2),
    DIAMOND(3, 6, 8, 3);
    public final int upperPoints, lowerPoints;
    private final int[] points;

    ArmorQuality(int boots, int leggings, int chestplate, int helmet) {
      points = new int[] {boots, leggings, chestplate, helmet};
      upperPoints = chestplate + helmet;
      lowerPoints = boots + leggings;
    }

    public int points(ArmorSlot slot) {
      return points[slot.ordinal()];
    }
  }

  public static final class Product {
    public final String id, region, item, material;
    public final String requiredBuildable;
    public final Kind kind;
    public final Vec3 center;
    public final int price, refillPrice;
    public final boolean requiresPower, upper;
    public final ArmorQuality armor;
    public final ArmorPart armorPart;

    private Product(
        SpatialDefinition.Interaction at,
        Kind kind,
        String item,
        String material,
        int price,
        int refill,
        boolean power,
        ArmorPart armorPart,
        ArmorQuality armor) {
      id = at.id;
      region = at.region;
      center = new Vec3(at.block.x + .5, at.block.y + .5, at.block.z + .5);
      this.kind = kind;
      this.item = item;
      this.material = material;
      this.price = price;
      refillPrice = refill;
      requiresPower = power;
      this.armorPart = armorPart;
      this.upper = armorPart == ArmorPart.UPPER_BODY;
      this.armor = armor;
      JsonObject options = at.options();
      requiredBuildable = options.has("requires_buildable")
          ? JsonFields.string(options,"requires_buildable",at.id) : null;
    }
  }

  public final Map<String, Product> products;
  public final Map<String, Integer> perkPrices, perkMaxLevels;
  public final Map<String, List<Integer>> perkLevelPrices;
  public final int ultimatePrice, powerPrice;

  ShopContent(
      SpatialDefinition spatial,
      Map<String, WeaponDefinition> weapons,
      Map<String, SkillDefinition> skills,
      JsonObject economy,
      JsonObject player) {
    String ep = "economy-adopted";
    JsonObject prices = JsonFields.object(economy, "prices", ep);
    ultimatePrice = positive(prices, "ultimate_per_level", ep + "/prices");
    powerPrice = positive(prices, "power", ep + "/prices");
    JsonObject pp = JsonFields.object(economy, "perk_prices", ep);
    Map<String, Integer> perks = new TreeMap<>(), levels = new TreeMap<>();
    Map<String, List<Integer>> tierPrices = new TreeMap<>();
    Map<String, String> materials = new TreeMap<>();
    for (JsonElement entry : JsonFields.array(player, "perks", "perks-player-adopted")) {
      JsonObject p = entry.getAsJsonObject();
      String id = JsonFields.string(p, "id", "perk");
      int price = positive(p, "price", "perk/" + id);
      JsonFields.require(
          price == positive(pp, id, ep + "/perk_prices"),
          ep + "/perk_prices/" + id,
          "perk price disagreement");
      JsonFields.require(perks.put(id, price) == null, "perk/" + id, "duplicate perk");
      int maximum = p.has("max_level") ? JsonFields.integer(p, "max_level", "perk/" + id) : 1;
      JsonFields.require(maximum >= 1 && maximum <= 7 && (maximum == 1 || id.equals("extra_health")),
          id, "unsupported perk tiers");
      levels.put(id, maximum);
      List<Integer> pricesByLevel = new ArrayList<>();
      if (p.has("level_prices")) {
        JsonArray configured = JsonFields.array(p, "level_prices", "perk/" + id);
        JsonFields.require(configured.size() == maximum, id, "perk tier price count");
        for (JsonElement value : configured) {
          int tierPrice = value.getAsInt();
          JsonFields.require(tierPrice > 0, id, "positive perk tier price required");
          pricesByLevel.add(tierPrice);
        }
        JsonFields.require(pricesByLevel.get(0) == price, id, "first perk tier price disagreement");
      } else for (int level = 0; level < maximum; level++) pricesByLevel.add(price);
      tierPrices.put(id, Collections.unmodifiableList(pricesByLevel));
      materials.put(id, JsonFields.string(p, "material", "perk/" + id));
    }
    JsonFields.require(
        !perks.isEmpty() && JsonFields.integer(player, "perk_limit", "perks-player-adopted") == 3,
        "perks-player-adopted",
        "expected map perks and limit three");
    Map<String, JsonObject> armorByPosition = new HashMap<>();
    for (JsonElement entry :
        JsonFields.array(
            JsonFields.object(player, "armor", "perks-player-adopted"), "shops", "armor")) {
      JsonObject source = JsonFields.object(entry.getAsJsonObject(), "source", "armor/shops");
      JsonArray slots = JsonFields.array(entry.getAsJsonObject(), "slots", "armor/shops");
      String part = JsonFields.string(source, "part", "armor/shops/source");
      ArmorPart armorPart = armorPart(part, "armor/shops/source");
      Set<String> expected = new HashSet<>();
      for (ArmorSlot slot : armorPart.slots) expected.add(slot.name());
      Set<String> actual = new HashSet<>();
      for (JsonElement slot : slots) {
        JsonFields.require(
            slot.isJsonPrimitive() && slot.getAsJsonPrimitive().isString(),
            "armor/shops/slots",
            "expected named slot");
        actual.add(slot.getAsString());
      }
      JsonFields.require(
          slots.size() == expected.size() && actual.equals(expected),
          "armor/shops/slots",
          "armor pair disagreement");
      JsonObject pos = JsonFields.object(source, "position", "armor/shops/source");
      String key = position(pos);
      JsonFields.require(
          armorByPosition.put(key, source) == null, "armor/shops", "duplicate position");
    }
    Map<String, Product> out = new TreeMap<>();
    Set<String> wallIds = new TreeSet<>(), perkIds = new TreeSet<>(), armorIds = new TreeSet<>();
    int wallShops = 0,skillShops=0;
    for (SpatialDefinition.Interaction at : spatial.interactions.values()) {
      JsonObject source = at.options();
      String path = "spatial-adopted/interactions/" + at.id;
      Product p;
      switch (at.kind) {
        case "skill": {
          String item=JsonFields.string(source,"skillType",path).toLowerCase(Locale.ROOT);
          JsonFields.require(skills.containsKey(item) && !skills.get(item).chestReward,path,"Unknown/non-wall skill");
          int price=positive(prices,item,ep+"/prices");
          JsonFields.require(price==positive(source,"purchasePrice",path),path,"Skill price disagreement");
          p=new Product(at,Kind.SKILL,item,null,price,0,false,null,null);skillShops++;break;
        }
        case "weapon":
          {
            String item = JsonFields.string(source, "weaponType", path).toLowerCase(Locale.ROOT);
            JsonFields.require(
                weapons.containsKey(item), path, "unknown wall weapon");
            int price = positive(prices, item, ep + "/prices");
            int refill = weapons.get(item).melee() ? 0 : positive(
                    JsonFields.object(economy, "refill_prices", ep), item, ep + "/refill_prices");
            JsonFields.require(
                price == positive(source, "purchasePrice", path)
                    && refill == JsonFields.integer(source, "refillPrice", path),
                path,
                "wall price disagreement");
            wallIds.add(item);
            wallShops++;
            p = new Product(at, Kind.WEAPON, item, null, price, refill, false, null, null);
            break;
          }
        case "perk":
          {
            String item = JsonFields.string(source, "perk", path).toLowerCase(Locale.ROOT);
            JsonFields.require(
                perks.containsKey(item) && perkIds.add(item),
                path,
                "unknown/duplicate perk machine");
            JsonFields.require(
                perks.get(item) == positive(source, "gold", path),
                path,
                "perk machine price disagreement");
            p =
                new Product(
                    at,
                    Kind.PERK,
                    item,
                    materials.get(item),
                    perks.get(item),
                    0,
                    true,
                    null,
                    null);
            break;
          }
        case "armor":
          {
            String key = at.block.x + "," + at.block.y + "," + at.block.z;
            JsonObject canonical = armorByPosition.get(key);
            JsonFields.require(
                canonical != null && canonical.equals(source),
                path,
                "armor shop source disagreement");
            ArmorQuality quality;
            try {
              quality = ArmorQuality.valueOf(JsonFields.string(source, "quality", path));
            } catch (IllegalArgumentException e) {
              throw new DefinitionException(path + "/quality", "unsupported armor");
            }
            String part = JsonFields.string(source, "part", path);
            ArmorPart armorPart = armorPart(part, path);
            armorIds.add(key);
            p =
                new Product(
                    at,
                    Kind.ARMOR,
                    quality.name(),
                    null,
                    positive(source, "price", path),
                    0,
                    false,
                    armorPart,
                    quality);
            break;
          }
        case "power_switch":
          p = new Product(at, Kind.POWER, "power", null, powerPrice, 0, false, null, null);
          break;
        case "ultimate_machine":
          p = new Product(at, Kind.UPGRADE, "ultimate", null, ultimatePrice, 0, true, null, null);
          break;
        case "team_machine":
          continue; // Team commands use a separate atomic multi-target controller.
        default:
          throw new DefinitionException(path + "/kind", "unknown interaction kind");
      }
      out.put(p.id, p);
    }
    Set<String> expectedWall = new TreeSet<>();
    for (JsonElement weapon : JsonFields.array(economy, "wall_weapons", ep))
      JsonFields.require(expectedWall.add(weapon.getAsString())
          && weapons.containsKey(weapon.getAsString()), ep, "invalid wall weapon list");
    long powers = out.values().stream().filter(p -> p.kind == Kind.POWER).count();
    long upgrades = out.values().stream().filter(p -> p.kind == Kind.UPGRADE).count();
    JsonFields.require(
        !expectedWall.isEmpty() && wallIds.equals(expectedWall)
            && perkIds.equals(perks.keySet())
            && armorIds.equals(armorByPosition.keySet())
            && powers == 1 && upgrades == 1
            && out.size() == wallShops + skillShops + perkIds.size() + armorIds.size() + 2,
        "shops",
        "incomplete map-bound shop coverage");
    products = Collections.unmodifiableMap(out);
    perkPrices = Collections.unmodifiableMap(perks);
    perkMaxLevels = Collections.unmodifiableMap(levels);
    perkLevelPrices = Collections.unmodifiableMap(tierPrices);
  }

  public int perkPrice(String id, int level) {
    List<Integer> prices = perkLevelPrices.get(id);
    JsonFields.require(prices != null && level >= 1 && level <= prices.size(), id,
        "unknown perk tier price");
    return prices.get(level - 1);
  }

  private static int positive(JsonObject o, String key, String path) {
    int v = JsonFields.integer(o, key, path);
    JsonFields.require(v > 0, path + "/" + key, "positive price required");
    return v;
  }

  private static ArmorPart armorPart(String part, String path) {
    try { return ArmorPart.valueOf(part); }
    catch (IllegalArgumentException bad) {
      throw new DefinitionException(path + "/part", "unsupported armor slots", bad);
    }
  }

  private static String position(JsonObject p) {
    return JsonFields.integer(p, "x", "armor/position")
        + ","
        + JsonFields.integer(p, "y", "armor/position")
        + ","
        + JsonFields.integer(p, "z", "armor/position");
  }
}

package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** All adopted model slots and signed heads compiled without Bukkit or native item registries. */
public final class MobAppearance {
  public enum Slot {
    HAND(0),
    BOOTS(1),
    LEGGINGS(2),
    CHESTPLATE(3),
    HELMET(4);
    public final int nativeIndex;

    Slot(int index) {
      nativeIndex = index;
    }
  }

  public enum Material {
    WOOD_SWORD(268, "wooden_sword"),
    STICK(280, "stick"),
    GOLD_AXE(286, "golden_axe"),
    STONE_SPADE(273, "stone_shovel"),
    DIAMOND_SPADE(277, "diamond_shovel"),
    WOOD_HOE(290, "wooden_hoe"),
    STONE_HOE(291, "stone_hoe"),
    PRISMARINE_SHARD(409, "prismarine_shard"),
    WOOL(35, "wool"),
    WOOD_AXE(271, "wooden_axe"),
    STONE_SWORD(272, "stone_sword"),
    IRON_SWORD(267, "iron_sword"),
    SLIME_BALL(341, "slime_ball"),
    PUMPKIN(86, "pumpkin"),
    STONE_AXE(275, "stone_axe"),
    IRON_AXE(258, "iron_axe"),
    DIAMOND_AXE(279, "diamond_axe"),
    DIAMOND_SWORD(276, "diamond_sword"),
    GOLD_SWORD(283, "golden_sword"),
    BOW(261, "bow"),
    BLAZE_ROD(369, "blaze_rod"),
    LEATHER_HELMET(298, "leather_helmet"),
    LEATHER_CHESTPLATE(299, "leather_chestplate"),
    LEATHER_LEGGINGS(300, "leather_leggings"),
    LEATHER_BOOTS(301, "leather_boots"),
    CHAINMAIL_CHESTPLATE(303, "chainmail_chestplate"),
    CHAINMAIL_LEGGINGS(304, "chainmail_leggings"),
    CHAINMAIL_BOOTS(305, "chainmail_boots"),
    IRON_CHESTPLATE(307, "iron_chestplate"),
    IRON_LEGGINGS(308, "iron_leggings"),
    IRON_BOOTS(309, "iron_boots"),
    DIAMOND_CHESTPLATE(311, "diamond_chestplate"),
    DIAMOND_LEGGINGS(312, "diamond_leggings"),
    DIAMOND_BOOTS(313, "diamond_boots"),
    GOLD_CHESTPLATE(315, "golden_chestplate"),
    GOLD_LEGGINGS(316, "golden_leggings"),
    GOLD_BOOTS(317, "golden_boots"),
    TNT(46, "tnt"),
    SKULL_ITEM(397, "skull");
    public final int legacyId;
    public final String nativeId;

    Material(int id, String nativeId) {
      legacyId = id;
      this.nativeId = "minecraft:" + nativeId;
    }

    /** ItemArmor points, including an armor item used as a head or held item. */
    public int armorPoints() {
      String name = name();
      int split = name.lastIndexOf('_');
      if (split < 0) return 0;
      try {
        return ShopContent.ArmorQuality.valueOf(name.substring(0, split))
            .points(ShopContent.ArmorSlot.valueOf(name.substring(split + 1)));
      } catch (IllegalArgumentException nonArmor) {
        return 0;
      }
    }
  }

  public enum EntityKind {
    ZOMBIE,
    PIG_ZOMBIE,
    WOLF,
    MAGMA_CUBE,
    SLIME,
    WITCH,
    CREEPER,
    CAVE_SPIDER,
    WITHER_SKELETON,
    WITHER,
    BLAZE,
    SKELETON,
    SILVERFISH,
    ENDERMITE
  }

  public static final class Texture {
    public final String name, value, signature;
    public final UUID uuid;

    Texture(JsonObject object, String path) {
      name = JsonFields.string(object, "name", path);
      String compact = JsonFields.string(object, "uuid", path);
      JsonFields.require(
          compact.matches("[0-9a-fA-F]{32}"), path + "/uuid", "expected compact UUID");
      uuid =
          UUID.fromString(
              compact.substring(0, 8)
                  + "-"
                  + compact.substring(8, 12)
                  + "-"
                  + compact.substring(12, 16)
                  + "-"
                  + compact.substring(16, 20)
                  + "-"
                  + compact.substring(20));
      JsonObject property = JsonFields.object(object, "textures_property", path);
      JsonFields.require(
          JsonFields.string(property, "name", path).equals("textures"),
          path,
          "expected textures property");
      value = JsonFields.string(property, "value", path);
      boolean unsigned = object.has("unsigned_skull") && object.get("unsigned_skull").getAsBoolean();
      signature = unsigned && !property.has("signature") ? null : JsonFields.string(property, "signature", path);
      try {
        JsonFields.require(
            Base64.getDecoder().decode(value).length > 0
                && (signature == null || Base64.getDecoder().decode(signature).length > 0),
            path,
            "empty texture");
        if (signature == null) {
          JsonObject texture = JsonParser.parseString(new String(Base64.getDecoder().decode(value),
              java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
          String url = JsonFields.string(JsonFields.object(JsonFields.object(texture,"textures",path),
              "SKIN",path),"url",path);
          JsonFields.require(url.matches("https?://textures\\.minecraft\\.net/texture/[0-9a-f]{32,64}"),
              path,"unsigned skull requires a frozen Minecraft texture URL");
        }
      } catch (IllegalArgumentException bad) {
        throw new DefinitionException(path, "invalid texture base64", bad);
      }
    }
  }

  public static final class Item {
    public final Material material;
    public final int data;
    public final Integer color;
    public final Texture texture;

    Item(JsonObject object, String path, Map<String, Texture> textures) {
      try {
        material = Material.valueOf(JsonFields.string(object, "material", path));
      } catch (IllegalArgumentException invalid) {
        throw new DefinitionException(
            path + "/material", "unsupported adopted legacy material", invalid);
      }
      data = object.has("data") ? JsonFields.integer(object, "data", path) : 0;
      JsonFields.require(data >= 0 && data <= 32767, path + "/data", "invalid legacy item data");
      color =
          object.has("display_color_rgb")
              ? JsonFields.integer(object, "display_color_rgb", path)
              : null;
      JsonFields.require(
          color == null
              || color >= 0 && color <= 0xffffff && material.name().startsWith("LEATHER_"),
          path,
          "invalid leather color");
      String ref =
          object.has("texture_ref") ? JsonFields.string(object, "texture_ref", path) : null;
      texture = ref == null ? null : textures.get(ref);
      JsonFields.require(
          ref == null || texture != null && material == Material.SKULL_ITEM && data == 3,
          path + "/texture_ref",
          "invalid skull texture reference");
    }
  }

  public final String visualId, family;
  public final EntityKind entity;
  public final boolean baby, angry, invisible, charged;
  public final int size, armorPoints;
  public final Map<Slot, Item> equipment;

  private MobAppearance(MobContent.Visual v, Map<String, Texture> textures) {
    visualId = v.id;
    family = v.mob;
    baby = v.baby;
    angry = v.angry;
    invisible = v.source().has("invisible") && v.source().get("invisible").getAsBoolean();
    charged = v.source().has("charged") && v.source().get("charged").getAsBoolean();
    size = v.size;
    try {
      entity = EntityKind.valueOf(v.entityType);
    } catch (IllegalArgumentException bad) {
      throw new DefinitionException(v.id, "unsupported adopted native entity", bad);
    }
    JsonFields.require(
        !baby || entity == EntityKind.ZOMBIE || entity == EntityKind.PIG_ZOMBIE || entity == EntityKind.WOLF,
        v.id,
        "baby visual requires an ageable entity");
    JsonFields.require(
        entity != EntityKind.MAGMA_CUBE || size == 2, v.id, "adopted magma children require medium size2");
    JsonFields.require(entity != EntityKind.SLIME || size >= 1 && size <= 8, v.id, "invalid slime size");
    JsonFields.require(!charged || entity == EntityKind.CREEPER, v.id, "charged visual requires creeper");
    JsonObject source = v.source();
    EnumMap<Slot, Item> gear = new EnumMap<>(Slot.class);
    JsonObject armor = JsonFields.object(source, "equipment", v.id);
    for (Map.Entry<String, JsonElement> entry : armor.entrySet()) {
      Slot slot;
      try {
        slot = Slot.valueOf(entry.getKey());
      } catch (IllegalArgumentException bad) {
        throw new DefinitionException(v.id + "/equipment/" + entry.getKey(), "unknown slot", bad);
      }
      JsonFields.require(slot != Slot.HAND, v.id, "hand belongs to main_hand");
      Item item =
          new Item(
              entry.getValue().getAsJsonObject(), v.id + "/equipment/" + entry.getKey(), textures);
      JsonFields.require(
          item.material.name().endsWith(slot.name()),
          v.id + "/equipment/" + entry.getKey(),
          "wrong armor material for slot");
      gear.put(slot, item);
    }
    JsonElement hand = source.get("main_hand");
    if (hand != null && !hand.isJsonNull()) {
      JsonObject item;
      if(hand.isJsonObject())item=hand.getAsJsonObject();
      else {JsonFields.require(hand.isJsonPrimitive() && hand.getAsJsonPrimitive().isString(),v.id,"Invalid main-hand item");
        item=new JsonObject();item.addProperty("material",hand.getAsString());}
      gear.put(Slot.HAND, new Item(item, v.id + "/main_hand", textures));
    }
    JsonElement head = source.get("head");
    if (head != null && !head.isJsonNull()) {
      JsonObject object = head.getAsJsonObject();
      JsonFields.require(!gear.containsKey(Slot.HELMET), v.id + "/head", "ambiguous head slots");
      gear.put(Slot.HELMET, new Item(object, v.id + "/head", textures));
    }
    equipment = Collections.unmodifiableMap(gear);
    int points = entity == EntityKind.ZOMBIE || entity == EntityKind.PIG_ZOMBIE ? 2 : 0;
    for (Item item : gear.values()) points += item.material.armorPoints();
    armorPoints = Math.min(20, points);
  }

  public static Map<String, MobAppearance> compile(MobContent content, JsonArray textureRows) {
    Map<String, Texture> textures = new TreeMap<>();
    int i = 0;
    for (JsonElement row : textureRows) {
      Texture t = new Texture(row.getAsJsonObject(), "mob-head-textures/" + i++);
      JsonFields.require(
          textures.put(t.name, t) == null, "mob-head-textures", "duplicate texture name");
    }
    Map<String, MobAppearance> models = new TreeMap<>();
    for (MobContent.Visual visual : content.visuals.values())
      models.put(visual.id, new MobAppearance(visual, textures));
    return Collections.unmodifiableMap(models);
  }
}

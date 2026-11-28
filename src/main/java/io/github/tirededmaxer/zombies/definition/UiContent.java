package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;

/** Frozen inventory and menu layouts; no Bukkit item registry or account lookup. */
public final class UiContent {
  public enum Material {
    AIR(0, "air"),
    GOLD_RECORD(2256,"record_13"),
    GREEN_RECORD(2257,"record_cat"),
    WHITE_RECORD(2264,"record_strad"),
    RECORD_11(2266,"record_11"),
    BOOK(340,"book"),
    STICK(280,"stick"),
    IRON_BARDING(417,"iron_horse_armor"),
    IRON_FENCE(101,"iron_bars"),
    REDSTONE_TORCH_ON(76,"redstone_torch"),
    RECORD_4(2259,"record_chirp"),
    RECORD_8(2263,"record_stal"),
    FIREBALL(385,"fire_charge"),
    ARROW(262, "arrow"),
    BARRIER(166, "barrier"),
    BLAZE_POWDER(377, "blaze_powder"),
    BLAZE_ROD(369, "blaze_rod"),
    GUNPOWDER(289, "gunpowder"),
    TRIPWIRE_HOOK(131, "tripwire_hook"),
    CHEST(54, "chest"),
    COOKIE(357, "cookie"),
    DIAMOND_AXE(279, "diamond_axe"),
    DIAMOND_HOE(293, "diamond_hoe"),
    DIAMOND_PICKAXE(278, "diamond_pickaxe"),
    DRAGON_EGG(122, "dragon_egg"),
    FEATHER(288, "feather"),
    FLINT(318, "flint"),
    GHAST_TEAR(370, "ghast_tear"),
    GOLDEN_APPLE(322, "golden_apple"),
    GOLD_AXE(286, "golden_axe"),
    GOLD_HOE(294, "golden_hoe"),
    GOLD_NUGGET(371, "gold_nugget"),
    GOLD_INGOT(266, "gold_ingot"),
    GOLD_ORE(14, "gold_ore"),
    GOLD_PICKAXE(285, "golden_pickaxe"),
    INK_SACK(351, "dye"),
    IRON_HOE(292, "iron_hoe"),
    IRON_INGOT(265, "iron_ingot"),
    IRON_SWORD(267, "iron_sword"),
    REDSTONE(331, "redstone"),
    SHEARS(359, "shears"),
    SKULL_ITEM(397, "skull"),
    STONE_HOE(291, "stone_hoe"),
    STONE_SPADE(273, "stone_shovel"),
    SUGAR(353, "sugar"),
    WOOD_HOE(290, "wooden_hoe"),
    WOOD_SPADE(269, "wooden_shovel"),
    COMPASS(345, "compass"),
    PAPER(339, "paper"),
    BED(355, "bed"),
    WRITTEN_BOOK(387, "written_book"),
    LEATHER_BOOTS(301, "leather_boots"),
    LEATHER_LEGGINGS(300, "leather_leggings"),
    LEATHER_CHESTPLATE(299, "leather_chestplate"),
    LEATHER_HELMET(298, "leather_helmet"),
    GOLD_BOOTS(317, "golden_boots"),
    GOLD_LEGGINGS(316, "golden_leggings"),
    GOLD_CHESTPLATE(315, "golden_chestplate"),
    GOLD_HELMET(314, "golden_helmet"),
    IRON_BOOTS(309, "iron_boots"),
    IRON_LEGGINGS(308, "iron_leggings"),
    IRON_CHESTPLATE(307, "iron_chestplate"),
    IRON_HELMET(306, "iron_helmet"),
    CHAINMAIL_BOOTS(305, "chainmail_boots"),
    CHAINMAIL_LEGGINGS(304, "chainmail_leggings"),
    CHAINMAIL_CHESTPLATE(303, "chainmail_chestplate"),
    CHAINMAIL_HELMET(302, "chainmail_helmet"),
    DIAMOND_BOOTS(313, "diamond_boots"),
    DIAMOND_LEGGINGS(312, "diamond_leggings"),
    DIAMOND_CHESTPLATE(311, "diamond_chestplate"),
    DIAMOND_HELMET(310, "diamond_helmet");
    public final int legacyId;
    public final String nativeId;

    Material(int id, String name) {
      legacyId = id;
      nativeId = "minecraft:" + name;
    }

    public int maximumDurability() {
      switch (this) {
        case WOOD_HOE: case WOOD_SPADE: return 59;
        case STONE_HOE: case STONE_SPADE: return 131;
        case IRON_HOE: case IRON_SWORD: return 250;
        case GOLD_HOE: case GOLD_PICKAXE: case GOLD_AXE: return 32;
        case DIAMOND_HOE: case DIAMOND_AXE: case DIAMOND_PICKAXE: return 1561;
        case SHEARS: return 238;
        default: return 0;
      }
    }
  }

  public enum Enchantment {
    DURABILITY(34),
    DAMAGE_UNDEAD(17);
    public final int legacyId;

    Enchantment(int id) {
      legacyId = id;
    }
  }

  public enum MenuType {
    TEAM,
    DIFFICULTY,
    TELEPORT,
    SPECTATOR_SETTINGS,
    CRAFTING
  }

  public enum InventoryState {
    ALIVE,
    DOWNED,
    DEAD_SPECTATOR,
    WAITING
  }

  public static final class Item {
    public final Material material;
    public final int data, amount, hideFlags;
    public final boolean unbreakable;
    public final String nameKey;
    public final List<String> descriptionKeys;
    public final Map<Enchantment, Integer> enchantments;

    Item(JsonObject source, Set<String> keys, String nameField, String loreField, String path) {
      try {
        material = Material.valueOf(JsonFields.string(source, "material", path));
      } catch (IllegalArgumentException bad) {
        throw new DefinitionException(path, "invalid material", bad);
      }
      data = source.has("data") ? JsonFields.integer(source, "data", path) : 0;
      amount = source.has("amount") ? JsonFields.integer(source, "amount", path) : 1;
      hideFlags = source.has("hide_flags") ? JsonFields.integer(source, "hide_flags", path) : 63;
      unbreakable = !source.has("unbreakable") || source.get("unbreakable").getAsBoolean();
      JsonFields.require(
          data >= 0
              && data <= 32767
              && amount >= 1
              && amount <= 64
              && hideFlags == 63
              && unbreakable,
          path,
          "invalid cosmetic item values");
      nameKey = nameField == null ? null : text(source, nameField, keys, path);
      List<String> lore = new ArrayList<>();
      if (loreField != null && source.has(loreField))
        for (JsonElement e : JsonFields.array(source, loreField, path)) {
          String key = e.getAsString();
          JsonFields.require(
              key.equals("blank") || keys.contains(key), path, "missing lore key " + key);
          lore.add(key);
        }
      descriptionKeys = Collections.unmodifiableList(lore);
      Map<Enchantment, Integer> ench = new EnumMap<>(Enchantment.class);
      if (source.has("enchantments"))
        for (Map.Entry<String, JsonElement> e :
            JsonFields.object(source, "enchantments", path).entrySet()) {
          Enchantment id;
          try {
            id = Enchantment.valueOf(e.getKey());
          } catch (IllegalArgumentException bad) {
            throw new DefinitionException(path, "unsupported enchantment", bad);
          }
          JsonObject one = new JsonObject();
          one.add("value", e.getValue());
          int level = JsonFields.integer(one, "value", path);
          JsonFields.require(level > 0 && level <= 32767, path, "invalid enchantment level");
          ench.put(id, level);
        }
      enchantments = Collections.unmodifiableMap(ench);
    }
  }

  public static final class Button {
    public final int slot, speed;
    public final double flySpeed;
    public final String action, insufficientNameKey;
    public final Item item;

    Button(JsonObject o, Set<String> keys, String path) {
      slot = JsonFields.integer(o, "slot", path);
      action = JsonFields.string(o, "action", path);
      JsonObject rendered = o.deepCopy();
      if (o.has("name_by_state")) {
        JsonObject names = JsonFields.object(o, "name_by_state", path);
        rendered.addProperty("name_key", text(names, "enabled", keys, path));
        insufficientNameKey = text(names, "insufficient_gold", keys, path);
      } else insufficientNameKey = null;
      item = new Item(rendered, keys, "name_key", "lore", path);
      speed = o.has("speed") ? JsonFields.integer(o, "speed", path) : 0;
      flySpeed = o.has("fly_speed") ? JsonFields.number(o, "fly_speed", path) : 0;
      JsonFields.require(
          speed >= 0 && speed <= 4 && flySpeed >= 0 && flySpeed <= 1,
          path,
          "invalid spectator speed");
    }
  }

  public static final class Menu {
    public final MenuType type;
    public final int size;
    public final String titleKey;
    public final Map<Integer, Button> buttons;
    public final List<Integer> playerSlots;

    Menu(MenuType type, JsonObject o, Set<String> keys) {
      this.type = type;
      String path = "ui-layouts/menus/" + type;
      size = JsonFields.integer(o, "size", path);
      JsonFields.require(size >= 9 && size <= 54 && size % 9 == 0, path, "invalid menu size");
      titleKey = text(o, "title_key", keys, path);
      Map<Integer, Button> buttons = new TreeMap<>();
      if (o.has("items"))
        for (JsonElement e : JsonFields.array(o, "items", path)) {
          Button b = new Button(e.getAsJsonObject(), keys, path);
          JsonFields.require(
              b.slot >= 0 && b.slot < size && buttons.put(b.slot, b) == null,
              path,
              "duplicate/outside menu slot");
        }
      List<Integer> slots = new ArrayList<>();
      Set<String> allowed = new HashSet<>();
      switch (type) {
        case TEAM:
          allowed.addAll(Arrays.asList("ammo_supply", "full_revive", "dragons_wrath", "close"));
          break;
        case DIFFICULTY:
          allowed.addAll(Arrays.asList("select_normal", "select_hard", "select_rip", "close"));
          break;
        case SPECTATOR_SETTINGS:
          allowed.add("set_fly_speed");
          break;
        case TELEPORT:
          allowed.add("close");
          break;
      }
      for (Button button : buttons.values())
        JsonFields.require(allowed.contains(button.action), path, "invalid declared menu action");
      if (type == MenuType.TELEPORT) {
        for (JsonElement e : JsonFields.array(o, "dynamic_player_slots", path)) {
          int slot = e.getAsInt();
          JsonFields.require(
              slot >= 0 && slot < size && !slots.contains(slot), path, "invalid target slot");
          slots.add(slot);
        }
        JsonObject close = new JsonObject();
        close.add("slot", o.get("close_slot"));
        close.addProperty("action", "close");
        close.addProperty("material", "BARRIER");
        close.addProperty("name_key", "TeamMachine/CloseItem/DisplayName");
        Button b = new Button(close, keys, path);
        JsonFields.require(
            b.slot >= 0 && b.slot < size && !slots.contains(b.slot), path, "invalid close slot");
        buttons.put(b.slot, b);
      }
      this.buttons = Collections.unmodifiableMap(buttons);
      playerSlots = Collections.unmodifiableList(slots);
    }
  }

  public final Map<MenuType, Menu> menus;
  public final Map<String, List<Item>> weapons;
  public final Map<String, Material> perks;
  public final Item emptyGun, emptyPerk, emptySkill;
  public final Map<Integer,String> buildableSlots;
  public final List<List<String>> bookPages;
  public final Map<String, Item> skills;
  public final String bookTitleKey, bookAuthor;
  public final Vec3 practiceAnchor;
  public final double practiceYaw;
  private final Map<InventoryState, List<String>> inventories;

  UiContent(ProfileSnapshot p) {
    JsonObject layouts = p.document("ui-layouts");
    JsonObject practice = JsonFields.object(layouts, "practice", "ui-layouts");
    JsonFields.require(
        JsonFields.integer(practice, "count", "practice") == 1,
        "practice",
        "expected one stationary zombie");
    JsonFields.require(
        JsonFields.string(practice, "entity_type", "practice").equals("ZOMBIE"),
        "practice",
        "expected native zombie model");
    JsonArray at = JsonFields.array(practice, "position", "practice");
    JsonFields.require(at.size() == 3, "practice", "expected xyz");
    practiceAnchor =
        new Vec3(at.get(0).getAsDouble(), at.get(1).getAsDouble(), at.get(2).getAsDouble());
    practiceYaw = practice.get("yaw").getAsDouble();
    JsonFields.require(Double.isFinite(practiceYaw), "practice", "invalid yaw");
    Set<String> keys = new HashSet<>();
    for (String source : Arrays.asList("ui-catalog", "engineering-messages"))
      for (JsonElement e : p.document(source).getAsJsonArray("entries"))
        keys.add(e.getAsJsonObject().get("key").getAsString());
    Map<String, List<Item>> weaponItems = new TreeMap<>();
    for (String id : p.weapons.keySet())
      weaponItems.put(id, new ArrayList<>(Collections.nCopies(p.weapon(id).levels.size(), null)));
    for (JsonElement e : JsonFields.array(layouts, "active_weapon_items", "ui-layouts")) {
      JsonObject o = e.getAsJsonObject();
      String id = JsonFields.string(o, "weapon_id", "item");
      int level = JsonFields.integer(o, "level", "item");
      List<Item> items = weaponItems.get(id);
      JsonFields.require(
          items != null && level >= 0 && level < items.size() && items.get(level) == null,
          "ui-layouts/active_weapon_items",
          "unknown/duplicate weapon level");
      JsonObject identity = JsonFields.object(o, "identity_nbt", "item");
      JsonFields.require(
          JsonFields.string(identity, "zombies.weapon", "identity").equals(id)
              && JsonFields.integer(identity, "zombies.level", "identity") == level,
          "item",
          "weapon identity mismatch");
      items.set(
          level,
          new Item(o, keys, "display_name_key", "description_keys", "item/" + id + "/" + level));
    }
    for (Map.Entry<String, List<Item>> e : weaponItems.entrySet()) {
      JsonFields.require(
          !e.getValue().contains(null), "ui-layouts", "incomplete active weapon " + e.getKey());
      e.setValue(Collections.unmodifiableList(e.getValue()));
    }
    weapons = Collections.unmodifiableMap(weaponItems);
    Map<String,Item> skillItems = new TreeMap<>();
    for (SkillDefinition skill : p.skills.values())
      skillItems.put(skill.id,new Item(skill.item(),keys,"name_key","description_keys",
          "skill/"+skill.id));
    skills = Collections.unmodifiableMap(skillItems);
    Map<MenuType, Menu> menus = new EnumMap<>(MenuType.class);
    JsonObject sourceMenus = JsonFields.object(layouts, "menus", "ui-layouts");
    for (MenuType type : MenuType.values()) {
      if(type==MenuType.CRAFTING) continue; // Prison uses its own live recipe projection.
      menus.put(
          type,
          new Menu(
              type,
              JsonFields.object(sourceMenus, type.name().toLowerCase(Locale.ROOT), "menus"),
              keys));
    }
    this.menus = Collections.unmodifiableMap(menus);
    Map<InventoryState, List<String>> inv = new EnumMap<>(InventoryState.class);
    JsonObject inventory = JsonFields.object(layouts, "inventory", "ui-layouts");
    for (InventoryState state : InventoryState.values()) {
      String name = state.name().toLowerCase(Locale.ROOT);
      List<String> slots = new ArrayList<>(Collections.nCopies(36, null));
      for (JsonElement e : JsonFields.array(inventory, name, "inventory")) {
        JsonObject o = e.getAsJsonObject();
        int slot = JsonFields.integer(o, "slot", name);
        JsonFields.require(
            slot >= 0 && slot < 36 && slots.get(slot) == null, name, "invalid inventory slot");
        slots.set(slot, JsonFields.string(o, "content", name));
      }
      JsonFields.require(!slots.contains(null), name, "incomplete36slot inventory");
      inv.put(state, Collections.unmodifiableList(slots));
    }
    inventories = Collections.unmodifiableMap(inv);
    JsonFields.require(p.skills.isEmpty()
        ? !inventories.get(InventoryState.ALIVE).contains("SKILL")
        : inventories.get(InventoryState.ALIVE).get(4).equals("SKILL"),
        "inventory/alive","Skill slot/profile disagreement");
    JsonObject roles = inventory.getAsJsonObject("placeholder").getAsJsonObject("by_role");
    emptyGun = new Item(roles.getAsJsonObject("empty_gun"), keys, "name_key", null, "empty_gun");
    emptyPerk = new Item(roles.getAsJsonObject("empty_perk"), keys, "name_key", null, "empty_perk");
    emptySkill = roles.has("empty_skill")
        ? new Item(roles.getAsJsonObject("empty_skill"),keys,"name_key",null,"empty_skill") : null;
    Map<Integer,String> trackers=new LinkedHashMap<>();
    if (inventory.has("buildables"))
      for (JsonElement value:inventory.getAsJsonArray("buildables")) {
        JsonObject row=value.getAsJsonObject();
        int slot=JsonFields.integer(row,"slot","inventory/buildables");
        String recipe=JsonFields.string(row,"recipe","inventory/buildables");
        JsonFields.require(slot>=9 && slot<36 && p.prisonBuildables!=null
            && p.prisonBuildables.recipes.containsKey(recipe)
            && inventories.get(InventoryState.ALIVE).get(slot).equals("BUILDABLE")
            && trackers.put(slot,recipe)==null,"inventory/buildables","Invalid buildable slot");
      }
    buildableSlots=Collections.unmodifiableMap(trackers);
    Map<String, Material> perks = new TreeMap<>();
    for (JsonElement e : p.document("perks-player-adopted").getAsJsonArray("perks")) {
      JsonObject o = e.getAsJsonObject();
      perks.put(o.get("id").getAsString(), Material.valueOf(o.get("material").getAsString()));
    }
    this.perks = Collections.unmodifiableMap(perks);
    JsonObject book = layouts.getAsJsonObject("book");
    bookTitleKey = text(book, "title_key", keys, "book");
    bookAuthor = JsonFields.string(book, "author", "book");
    List<List<String>> pages = new ArrayList<>();
    for (JsonElement page : JsonFields.array(book, "page_keys", "book")) {
      List<String> lines = new ArrayList<>();
      for (JsonElement e : page.getAsJsonArray()) {
        JsonFields.require(keys.contains(e.getAsString()), "book", "unknown page text");
        lines.add(e.getAsString());
      }
      pages.add(Collections.unmodifiableList(lines));
    }
    bookPages = Collections.unmodifiableList(pages);
  }

  private static String text(JsonObject o, String field, Set<String> keys, String path) {
    String key = JsonFields.string(o, field, path);
    JsonFields.require(keys.contains(key), path, "missing text key " + key);
    return key;
  }

  public List<String> inventory(InventoryState state) {
    return inventories.get(state);
  }

  public Item weapon(String id, int level) {
    return weapons.get(id).get(level);
  }

  public Item prize(String id,int level) {
    return skills.containsKey(id) ? skills.get(id) : weapon(id,level);
  }
}

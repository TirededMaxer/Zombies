package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Owner-thread projection only; no authority is read back from rendered inventory contents. */
public final class UiRenderer {
  public static final class Inventory {
    public final LegacyPacketSender.Frame frame;
    public final UiContent.InventoryState state;
    public final int selected;
    public final List<ItemView> contents, armor;

    private Inventory(
        LegacyPacketSender.Frame frame,
        UiContent.InventoryState state,
        int selected,
        ItemView[] contents,
        ItemView[] armor) {
      this.frame = frame;
      this.state = state;
      this.selected = selected;
      this.contents = Collections.unmodifiableList(Arrays.asList(contents.clone()));
      this.armor = Collections.unmodifiableList(Arrays.asList(armor.clone()));
    }
  }

  public static final class Action {
    public final String id;
    public final UUID target;
    public final int speed;
    public final double flySpeed;
    public final long quotedWrathPurchases;

    Action(String id, UUID target, int speed, double flySpeed, long purchases) {
      this.id = id;
      this.target = target;
      this.speed = speed;
      this.flySpeed = flySpeed;
      quotedWrathPurchases = purchases;
    }
  }

  public static final class Menu {
    public final LegacyPacketSender.Frame frame;
    public final UiContent.MenuType type;
    public final UUID nonce;
    public final long revision;
    public final String title;
    public final String interaction;
    public final List<ItemView> contents;
    public final Map<Integer, Action> actions;

    private Menu(
        LegacyPacketSender.Frame frame,
        UiContent.MenuType type,
        UUID nonce,
        long revision,
        String title,
        ItemView[] contents,
        Map<Integer, Action> actions) {
      this(frame,type,nonce,revision,title,contents,actions,null);
    }

    Menu(LegacyPacketSender.Frame frame,UiContent.MenuType type,UUID nonce,long revision,
        String title,ItemView[] contents,Map<Integer,Action> actions,String interaction) {
      this.interaction=interaction;
      this.frame = frame;
      this.type = type;
      this.nonce = nonce;
      this.revision = revision;
      this.title = title;
      this.contents = Collections.unmodifiableList(Arrays.asList(contents.clone()));
      this.actions = Collections.unmodifiableMap(new TreeMap<>(actions));
    }
  }

  public static final class TeamState {
    public final long wrathPurchases, ammoPrice, revivePrice, wrathPrice;
    public final Map<String, ReasonCode> reasons;

    public TeamState(
        long purchases, long ammo, long revive, long wrath, Map<String, ReasonCode> reasons) {
      Checks.require(
          purchases >= 0 && ammo > 0 && revive > 0 && wrath > 0, "Invalid machine quote");
      wrathPurchases = purchases;
      ammoPrice = ammo;
      revivePrice = revive;
      wrathPrice = wrath;
      Map<String, ReasonCode> copy = new HashMap<>();
      for (String action : Arrays.asList("ammo_supply", "full_revive", "dragons_wrath"))
        copy.put(action, Objects.requireNonNull(reasons.get(action)));
      this.reasons = Collections.unmodifiableMap(copy);
    }
  }

  public static final class Teammate {
    public final UUID id;
    public final boolean eligible;
    public final String displayName;
    public final ItemView.Skin skin;

    public Teammate(UUID id, boolean eligible, String displayName, ItemView.Skin skin) {
      this.id = Objects.requireNonNull(id);
      this.eligible = eligible;
      this.displayName = Objects.requireNonNull(displayName);
      this.skin = skin;
      Checks.require(skin == null || skin.id.equals(id), "Foreign teammate skin");
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final TextCatalog texts;
  private io.github.tirededmaxer.zombies.economy.PrisonBuildables buildables;
  private final Map<ReasonCode, String> rejection = new EnumMap<>(ReasonCode.class);

  public UiRenderer(ProfileSnapshot profile) {
    this.profile = Objects.requireNonNull(profile);
    texts = new TextCatalog(profile);
    for (com.google.gson.JsonElement e : profile.document("reason-codes").getAsJsonArray("codes")) {
      com.google.gson.JsonObject o = e.getAsJsonObject();
      rejection.put(
          ReasonCode.valueOf(o.get("code").getAsString()), o.get("default_text_key").getAsString());
    }
  }

  public void bindPrisonBuildables(io.github.tirededmaxer.zombies.economy.PrisonBuildables progress) {
    primary();Checks.require(buildables==null && profile.prisonBuildables!=null,"Invalid inventory progression binding");
    buildables=Objects.requireNonNull(progress);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "UI renderer off owner thread");
  }

  private String text(String key, String locale) {
    return texts.render(key, locale, Collections.emptyMap());
  }

  private String value(String key, String locale, String token, String value) {
    return texts.render(
        key, locale, Collections.singletonMap(token, TextCatalog.Value.plain(value)));
  }

  public static String number(double n) {
    Checks.finite(n, "UI number");
    return BigDecimal.valueOf(n).stripTrailingZeros().toPlainString();
  }

  public static String perkTierSuffix(int level, int maximum) {
    if (maximum <= 1) return "";
    Checks.require(level >= 1 && level <= maximum && maximum <= 7, "Invalid displayed perk tier");
    return new String[]{"", " I", " II", " III", " IV", " V", " VI", " VII"}[level];
  }

  public static String gold(long n) {
    Checks.require(n >= 0, "Negative gold display");
    return String.format(Locale.ROOT, "%,d", n);
  }

  private UUID cosmetic(LegacyPacketSender.Frame f, String key) {
    return UUID.nameUUIDFromBytes(
        (f.match + "/" + f.generation + "/" + f.viewer + "/" + key)
            .getBytes(StandardCharsets.UTF_8));
  }

  private ItemView simple(
      LegacyPacketSender.Frame f,
      ItemView.Kind kind,
      String id,
      UiContent.Material material,
      int data,
      String name,
      Collection<String> lore) {
    return new ItemView(
        material,
        data,
        1,
        name,
        lore,
        Collections.emptyMap(),
        new ItemView.Identity(f, kind, cosmetic(f, id)),
        null,
        0,
        null,
        null,
        null,
        Collections.emptyList());
  }

  public ItemView weapon(LegacyPacketSender.Frame frame, String locale, WeaponInstance instance) {
    return weapon(frame, locale, instance, -1);
  }

  public ItemView skill(LegacyPacketSender.Frame frame,String locale,SkillInstance instance,long tick) {
    primary();
    Checks.require(profile.skills.get(instance.definition.id)==instance.definition,
        "Foreign UI skill definition");
    UiContent.Item item=profile.ui.skills.get(instance.definition.id);
    long remaining=tick<0?0:instance.remaining(tick);
    String name=text(item.nameKey,locale);
    if(remaining>0)name="\u00a7c"+name.replaceAll("(?i)\u00a7[0-9a-fk-or]","");
    List<String> lore=new ArrayList<>();
    for(String key:item.descriptionKeys)lore.add(text(key,locale));
    return ItemView.skill(remaining>0?instance.definition.cooldownMaterial:item.material,
        remaining>0?instance.definition.cooldownData:item.data,
        remaining>0?(int)Math.min(64,(remaining+19)/20):1,name,lore,
        new ItemView.Identity(frame,ItemView.Kind.SKILL,instance.id),instance.definition.id);
  }

  public ItemView weapon(LegacyPacketSender.Frame frame, String locale, WeaponInstance instance,
      long tick) {
    primary();
    Objects.requireNonNull(instance);
    Checks.require(
        profile.weapon(instance.definition.id) == instance.definition,
        "Foreign UI weapon definition");
    WeaponDefinition weapon = instance.definition;
    int level = instance.level();
    UiContent.Item item = profile.ui.weapon(weapon.id, level);
    List<String> lore = new ArrayList<>();
    for (String key : item.descriptionKeys) lore.add(text(key, locale));
    if (!lore.isEmpty()) lore.add("");
    Map<String, String> stats = stats(weapon, level, locale);
    Map<String, String> previous = level > 0 ? stats(weapon, level - 1, locale) : null;
    for (Map.Entry<String, String> stat : stats.entrySet()) {
      if (previous == null) {
        lore.add(value("weapon.stat." + stat.getKey(), locale, "value", stat.getValue()));
      } else {
        Map<String, TextCatalog.Value> context = new HashMap<>();
        context.put("label", TextCatalog.Value.plain(text("weapon.label." + stat.getKey(), locale)));
        context.put("old", TextCatalog.Value.plain(previous.get(stat.getKey())));
        context.put("new", TextCatalog.Value.plain(stat.getValue()));
        lore.add(texts.render("weapon.stat.upgrade", locale, context));
      }
    }
    if (!weapon.melee()) {
      lore.add("");
      lore.add(text("weapon.shoot", locale));
      lore.add(text("weapon.reload", locale));
    }
    if (level == 0 && level + 1 < weapon.levels.size()) {
      Map<String, String> next = stats(weapon, level + 1, locale);
      boolean first = true;
      for (String key : stats.keySet())
        if (!stats.get(key).equals(next.get(key))) {
          if (first) {
            lore.add("");
            first = false;
          }
          Map<String, TextCatalog.Value> context = new HashMap<>();
          context.put("label", TextCatalog.Value.plain(text("weapon.label." + key, locale)));
          context.put("old", TextCatalog.Value.plain(stats.get(key)));
          context.put("new", TextCatalog.Value.plain(next.get(key)));
          lore.add(texts.render("weapon.stat.upgrade", locale, context));
        }
    }
    int damage = item.data;
    if (!weapon.melee() && item.material.maximumDurability() > 0
        && tick >= 0 && instance.reloadEndTick() > tick) {
      double remaining = (instance.reloadEndTick() - tick) / (double) instance.stats().reloadTicks;
      damage = Math.max(1, (int) Math.ceil(item.material.maximumDurability()
          * Math.max(0, Math.min(1, remaining))));
    }
    return new ItemView(
        item.material,
        damage,
        weapon.melee() ? item.amount : instance.clip(),
        text(item.nameKey, locale),
        lore,
        item.enchantments,
        new ItemView.Identity(frame, ItemView.Kind.WEAPON, instance.id),
        weapon.id,
        level,
        null,
        null,
        null,
        Collections.emptyList());
  }

  private Map<String, String> stats(WeaponDefinition weapon, int level, String locale) {
    WeaponDefinition.Level stat = weapon.level(level);
    Map<String, String> values = new LinkedHashMap<>();
    String seconds = locale.equals("zh_cn") ? "秒" : "s";
    values.put("damage", number(stat.damage));
    if (!weapon.melee()) {
      values.put("ammo", Integer.toString(stat.totalCapacity));
      values.put("clip", Integer.toString(stat.clipCapacity));
    }
    if (weapon.id.equals("the_puncher")) {
      values.put(
          "targets", weapon.options().getAsJsonArray("targets_by_level").get(level).getAsString());
      values.put("knockback", number(stat.knockbackSkillTicks / 20D) + seconds);
    } else values.put("fire_interval", number(stat.fireTicks / 20D) + seconds);
    if (!weapon.melee()) values.put("reload", number(stat.reloadTicks / 20D) + seconds);
    return values;
  }

  public Inventory inventory(
      LegacyPacketSender.Frame frame,
      String locale,
      UiContent.InventoryState state,
      PlayerSession player) {
    return inventory(frame, locale, state, player, -1);
  }

  public Inventory inventory(LegacyPacketSender.Frame frame, String locale,
      UiContent.InventoryState state, PlayerSession player, long tick) {
    primary();
    Objects.requireNonNull(frame);
    Objects.requireNonNull(player);
    Checks.require(frame.viewer.equals(player.id), "Foreign inventory owner");
    Checks.require(
        state == UiContent.InventoryState.WAITING
            || state.name().equals(player.life().name())
            || state == UiContent.InventoryState.DEAD_SPECTATOR
                && player.life() == PlayerSession.LifeState.DEAD,
        "Inventory life mismatch");
    return renderInventory(frame, locale, state, player, tick);
  }

  /** Frozen cosmetics from the committed loadout, never an alive inventory for a ghost player. */
  public List<ItemView> corpseEquipment(
      LegacyPacketSender.Frame frame, String locale, PlayerSession player) {
    primary();
    Checks.require(frame.viewer.equals(player.id), "Foreign corpse equipment owner");
    Inventory appearance = renderInventory(frame, locale, UiContent.InventoryState.ALIVE, player);
    List<ItemView> equipment = new ArrayList<>();
    equipment.add(appearance.contents.get(appearance.selected));
    equipment.addAll(appearance.armor);
    return Collections.unmodifiableList(equipment);
  }

  private Inventory renderInventory(
      LegacyPacketSender.Frame frame,
      String locale,
      UiContent.InventoryState state,
      PlayerSession player) {
    return renderInventory(frame, locale, state, player, -1);
  }

  private Inventory renderInventory(LegacyPacketSender.Frame frame, String locale,
      UiContent.InventoryState state, PlayerSession player, long tick) {
    ItemView[] contents = new ItemView[36], armor = new ItemView[4];
    List<String> layout = profile.ui.inventory(state);
    for (int slot = 0; slot < 36; slot++) {
      String role = layout.get(slot);
      if (role.equals("EMPTY") || role.equals("BUILDABLE")) continue;
      if (state == UiContent.InventoryState.ALIVE) {
        if (slot < 4) {
          WeaponInstance w = player.loadout.weapon(slot);
          if (slot == 3 && !player.loadout.hasPerk("extra_weapon")) continue;
          if (w != null) contents[slot] = weapon(frame, locale, w, tick);
          else if (slot == 2 || slot == 3)
            contents[slot] =
                simple(
                    frame,
                    ItemView.Kind.PLACEHOLDER,
                    "empty-gun/" + slot,
                    profile.ui.emptyGun.material,
                    profile.ui.emptyGun.data,
                    value(
                        profile.ui.emptyGun.nameKey, locale, "slotNumber", Integer.toString(slot)),
                    Collections.emptyList());
        } else if (slot == 4 && role.equals("SKILL")) {
          if (player.loadout.skill()!=null)
            contents[slot]=skill(frame,locale,player.loadout.skill(),tick);
          else if (profile.ui.emptySkill!=null)
            contents[slot]=simple(frame,ItemView.Kind.PLACEHOLDER,"empty-skill",
                profile.ui.emptySkill.material,profile.ui.emptySkill.data,
                text(profile.ui.emptySkill.nameKey,locale),
                Collections.singletonList(text("inventory.empty_skill.lore",locale)));
        } else if (slot >= 6 && slot <= 8) {
          String perk = player.loadout.perks().get(slot - 6);
          if (perk == null)
            contents[slot] =
                simple(
                    frame,
                    ItemView.Kind.PLACEHOLDER,
                    "empty-perk/" + slot,
                    profile.ui.emptyPerk.material,
                    profile.ui.emptyPerk.data,
                    text(profile.ui.emptyPerk.nameKey, locale),
                    Collections.emptyList());
          else {
            StringBuilder pascal = new StringBuilder();
            for (String word : perk.split("_"))
              pascal.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            contents[slot] =
                simple(
                    frame,
                    ItemView.Kind.PERK,
                    "perk/" + perk,
                    profile.ui.perks.get(perk),
                    0,
                    text("legacy/Perks/" + pascal + "/DisplayName", locale)
                        + perkTierSuffix(player.loadout.perkLevel(perk), profile.shops.perkMaxLevels.get(perk)),
                    Arrays.asList(
                        text("perk." + perk + ".lore", locale),
                        "",
                        text("perk.lifecycle", locale)));
          }
        } else throw new IllegalStateException("Unsupported active inventory role " + role);
      } else {
        String action = role.substring(role.indexOf(':') + 1);
        UiContent.Material material =
            UiContent.Material.valueOf(role.substring(0, role.indexOf(':')));
        String nameKey;
        switch (action) {
          case "how_to_play":
            contents[slot] = book(frame, locale);
            continue;
          case "practice_gun":
            contents[slot] =
                simple(
                    frame,
                    ItemView.Kind.PRACTICE,
                    "practice",
                    material,
                    0,
                    text("practice.gun.name", locale),
                    Collections.singletonList(text("practice.gun.lore", locale)));
            continue;
          case "teleporter":
            nameKey = "Spectator/Teleporter/ItemName";
            break;
          case "spectator_settings":
            nameKey = "spectator.settings";
            break;
          case "play_again":
            nameKey = "spectator.again";
            break;
          case "return_lobby":
            nameKey = "lobby.leave";
            break;
          case "difficulty":
            nameKey = "menu.difficulty";
            break;
          default:
            throw new IllegalStateException("Unsupported inventory tool " + role);
        }
        contents[slot] =
            simple(
                frame,
                ItemView.Kind.TOOL,
                action,
                material,
                0,
                text(nameKey, locale),
                Collections.emptyList());
      }
    }
    if (state == UiContent.InventoryState.ALIVE && buildables!=null) {
      Checks.require(frame.match.equals(buildables.matchId()),"Foreign inventory progression");
      for (Map.Entry<Integer,String> entry:profile.ui.buildableSlots.entrySet()) {
        PrisonBuildableContent.Recipe recipe=profile.prisonBuildables.recipes.get(entry.getValue());
        List<String> lore=new ArrayList<>();int collected=0;
        for (String part:recipe.parts) {
          boolean found=buildables.collected(part);if(found)collected++;
          lore.add((found?"§a[+] ":"§c[-] ")+profile.prisonCrafting.name(part,locale));
        }
        lore.add(0,text("inventory.buildable.parts",locale)+" "+collected+"/"+recipe.parts.size());
        lore.add("");boolean unlocked=buildables.unlocked(recipe.id);
        lore.add(text(unlocked?"inventory.buildable.unlocked"
            :collected==recipe.parts.size()?"inventory.buildable.craft":"inventory.buildable.missing",locale));
        contents[entry.getKey()]=simple(frame,ItemView.Kind.PLACEHOLDER,"buildable/"+recipe.id,
            UiContent.Material.INK_SACK,unlocked?10:8,
            (unlocked?"§a":"§7")+profile.prisonCrafting.name(recipe.id,locale),lore);
      }
    }
    if (state == UiContent.InventoryState.ALIVE)
      for (int slot = 0; slot < 4; slot++) {
        ShopContent.ArmorQuality q = player.loadout.armor(ShopContent.ArmorSlot.values()[slot]);
        if (q == null) continue;
        String suffix = new String[] {"BOOTS", "LEGGINGS", "CHESTPLATE", "HELMET"}[slot];
        armor[slot] =
            simple(
                frame,
                ItemView.Kind.ARMOR,
                "armor/" + slot,
                UiContent.Material.valueOf(q.name() + "_" + suffix),
                0,
                "",
                Collections.emptyList());
      }
    int selected = state == UiContent.InventoryState.ALIVE ? player.loadout.selectedSlot() : 0;
    if (selected < 0 || selected > 8 || selected == 3 && contents[3] == null) selected = 0;
    return new Inventory(frame, state, selected, contents, armor);
  }

  public ItemView book(LegacyPacketSender.Frame frame, String locale) {
    primary();
    List<String> pages = new ArrayList<>();
    for (List<String> keys : profile.ui.bookPages) {
      List<String> lines = new ArrayList<>();
      for (String key : keys) lines.add(text(key, locale));
      pages.add(String.join("\n\n", lines));
    }
    String title = text(profile.ui.bookTitleKey, locale);
    return new ItemView(
        UiContent.Material.WRITTEN_BOOK,
        0,
        1,
        title,
        Collections.emptyList(),
        Collections.emptyMap(),
        new ItemView.Identity(frame, ItemView.Kind.BOOK, cosmetic(frame, "book")),
        null,
        0,
        null,
        title,
        profile.ui.bookAuthor,
        pages);
  }

  /**
   * Waiting and dead spectators keep all nine native hotbar selections, including empty cells.
   * Live weapons use Loadout selection; downed players keep their locked selection.
   */
  public static int selectedProjection(Inventory view, int currentSlot) {
    if (view.state == UiContent.InventoryState.ALIVE) return view.selected;
    if (view.state == UiContent.InventoryState.WAITING
        || view.state == UiContent.InventoryState.DEAD_SPECTATOR)
      return currentSlot >= 0 && currentSlot <= 8 ? currentSlot : view.selected;
    return currentSlot >= 0 && currentSlot <= 8 && view.contents.get(currentSlot) != null
        ? currentSlot
        : view.selected;
  }

  private String teammateName(String locale, String name) {
    Map<String, TextCatalog.Value> context = new HashMap<>();
    context.put("status_color", TextCatalog.Value.styled("&a"));
    context.put("displayName", TextCatalog.Value.plain(name));
    context.put("state", TextCatalog.Value.plain(""));
    return texts.render("score.player", locale, context);
  }

  public Menu menu(
      LegacyPacketSender.Frame frame,
      String locale,
      UiContent.MenuType type,
      UUID nonce,
      long revision,
      TeamState team,
      List<Teammate> roster,
      int selectedSpeed,
      String selectedDifficulty) {
    primary();
    Objects.requireNonNull(nonce);
    Checks.require(revision >= 0, "Negative menu revision");
    Checks.require(
        type != UiContent.MenuType.DIFFICULTY
            || Arrays.asList("normal", "hard", "rip").contains(selectedDifficulty),
        "Unknown selected difficulty");
    UiContent.Menu layout = profile.ui.menus.get(type);
    ItemView[] contents = new ItemView[layout.size];
    Map<Integer, Action> actions = new TreeMap<>();
    for (UiContent.Button button : layout.buttons.values()) {
      Map<String, TextCatalog.Value> context = new HashMap<>();
      context.put("prefix", TextCatalog.Value.styled(""));
      context.put("speed", TextCatalog.Value.plain(Integer.toString(button.speed)));
      String nameKey = button.item.nameKey;
      ReasonCode reason = ReasonCode.OK;
      if (type == UiContent.MenuType.TEAM && !button.action.equals("close")) {
        Objects.requireNonNull(team);
        reason = team.reasons.get(button.action);
        long price =
            button.action.equals("ammo_supply")
                ? team.ammoPrice
                : button.action.equals("full_revive") ? team.revivePrice : team.wrathPrice;
        context.put("goldValue", TextCatalog.Value.plain(gold(price)));
        if (reason == ReasonCode.INSUFFICIENT_GOLD) nameKey = button.insufficientNameKey;
      }
      List<String> lore = new ArrayList<>();
      for (String key : button.item.descriptionKeys) {
        if (key.equals("blank")) lore.add("");
        else if (type == UiContent.MenuType.DIFFICULTY
            && button.action.equals("select_" + selectedDifficulty)
            && key.equals("menu.select")) lore.add(text("detail.selected", locale));
        else if (key.equals("menu.purchase") && reason != ReasonCode.OK) {
          String error =
              reason == ReasonCode.POWER_OFF ? "TeamMachine/RequiresPower" : rejection.get(reason);
          Checks.require(error != null && !error.equals("none"), "Missing menu rejection text");
          lore.add(texts.render(error, locale, context));
        } else lore.add(texts.render(key, locale, context));
      }
      if (type == UiContent.MenuType.SPECTATOR_SETTINGS && button.speed == selectedSpeed)
        lore.add(text("detail.selected", locale));
      contents[button.slot] =
          new ItemView(
              button.item.material,
              button.item.data,
              button.item.amount,
              texts.render(nameKey, locale, context),
              lore,
              button.item.enchantments,
              new ItemView.Identity(
                  frame, ItemView.Kind.MENU, cosmetic(frame, "menu/" + nonce + "/" + button.slot)),
              null,
              0,
              null,
              null,
              null,
              Collections.emptyList());
      actions.put(
          button.slot,
          new Action(
              button.action,
              null,
              button.speed,
              button.flySpeed,
              team == null ? -1 : team.wrathPurchases));
    }
    if (type == UiContent.MenuType.TELEPORT) {
      Checks.require(roster.size() <= layout.playerSlots.size(), "Roster outside teleport layout");
      for (int seat = 0; seat < roster.size(); seat++) {
        Teammate target = roster.get(seat);
        if (target == null || !target.eligible) continue;
        int slot = layout.playerSlots.get(seat);
        contents[slot] =
            new ItemView(
                UiContent.Material.SKULL_ITEM,
                3,
                1,
                teammateName(locale, target.displayName),
                Collections.emptyList(),
                Collections.emptyMap(),
                new ItemView.Identity(
                    frame, ItemView.Kind.HEAD, cosmetic(frame, "menu/" + nonce + "/" + slot)),
                null,
                0,
                target.skin,
                null,
                null,
                Collections.emptyList());
        actions.put(slot, new Action("teleport", target.id, 0, 0, -1));
      }
    }
    return new Menu(frame, type, nonce, revision, text(layout.titleKey, locale), contents, actions);
  }
}

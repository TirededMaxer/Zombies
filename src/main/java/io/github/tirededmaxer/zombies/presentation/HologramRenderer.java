package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.ChestController;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.v1_8_R3.ItemStack;

/** Per-viewer frozen adopted map label and independent spinning stand-icon models. */
public final class HologramRenderer {
  public static final class Model {
    public final UUID owner;
    public final String role, interaction, text;
    public final Vec3 at;
    public final double yaw;
    public final ItemView icon;
    public final List<ItemView> equipment;

    private Model(
        UUID owner,
        String role,
        String interaction,
        String text,
        Vec3 at,
        double yaw,
        ItemView icon) {
      this(owner, role, interaction, text, at, yaw, icon,
          Arrays.asList(icon, null, null, null, null));
    }

    private Model(UUID owner, String role, String interaction, String text, Vec3 at,
        double yaw, ItemView icon, List<ItemView> equipment) {
      this.owner = owner;
      this.role = role;
      this.interaction = interaction;
      this.text = text;
      this.at = at;
      this.yaw = yaw;
      this.icon = icon;
      this.equipment = Collections.unmodifiableList(new ArrayList<>(equipment));
    }

    /** Native registry construction of icon items belongs to the real Bukkit adapter. */
    public LegacyViewerResources.LivingView nativeView(ItemStack iconStack) {
      if (icon == null) Checks.require(iconStack == null, "Unexpected icon equipment");
      else Checks.require(iconStack != null, "Missing native hologram icon");
      return nativeEquipmentView(Arrays.asList(iconStack, null, null, null, null));
    }

    public LegacyViewerResources.LivingView nativeEquipmentView(List<ItemStack> equipment) {
      Checks.require(equipment.size() == 5, "Hologram equipment slot count");
      boolean armor = role.equals("map_armor");
      Map<Integer, Object> values = new TreeMap<>();
      values.put(0, (byte) 0x20);
      values.put(4, (byte) 1);
      boolean clickBody = icon != null || (role.equals("map_hitbox") || role.equals("chest_prize_hitbox"));
      values.put(10, (byte) (armor || role.equals("chest_prize_hitbox") ? 0x0B
          : role.equals("map_perk_icon") ? 0x1F : icon != null ? 0x0F : clickBody ? 0x0A : 0x1A));
      // 1.8 head layers ignore ordinary tools/items. An invisible armed stand renders its hand.
      if (icon != null) values.put(14, new net.minecraft.server.v1_8_R3.Vector3f(-90, 0, 0));
      if (icon == null) {
        values.put(2, text);
        values.put(3, (byte) (text.isEmpty() || armor || role.equals("map_hitbox") || role.equals("chest_prize_hitbox") ? 0 : 1));
      } else {
        values.put(2, "");
        values.put(3, (byte) 0);
      }
      return new LegacyViewerResources.LivingView(
          LegacyPacketFactory.Role.ARMOR_STAND,
          at,
          yaw,
          0,
          yaw,
          LegacyPacketFactory.watcher(LegacyPacketFactory.Role.ARMOR_STAND, values),
          equipment,
          interaction);
    }
  }

  public static Model label(UUID match, String id, Vec3 at, String text, String interaction) {
    UUID owner = UUID.nameUUIDFromBytes((match + "/leaderboard/" + id).getBytes(StandardCharsets.UTF_8));
    return new Model(owner, interaction == null ? "leaderboard_line" : "map_hitbox",
        interaction, text, at, 0, null);
  }

  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final TextCatalog texts;

  public HologramRenderer(ProfileSnapshot profile) {
    this.profile = Objects.requireNonNull(profile);
    texts = new TextCatalog(profile);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Hologram renderer off owner");
  }

  private String text(String key, String locale) {
    return texts.render(key, locale, Collections.emptyMap());
  }

  private UUID owner(LegacyPacketSender.Frame frame, String id) {
    return UUID.nameUUIDFromBytes(
        (frame.match + "/hologram/" + id).getBytes(StandardCharsets.UTF_8));
  }

  private String perkName(String id, String locale) {
    StringBuilder name = new StringBuilder();
    for (String word : id.split("_"))
      name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
    return text("legacy/Perks/" + name + "/DisplayName", locale);
  }

  private List<String> state(HologramContent.Entry entry, String state) {
    List<String> result = entry.states.get(state);
    Checks.require(result != null, "Unknown adopted hologram state " + entry.id + "/" + state);
    return result;
  }

  public List<Model> render(
      LegacyPacketSender.Frame frame,
      String locale,
      PlayerSession player,
      Vec3 feet,
      RegionGraph regions,
      DoorService doors,
      boolean power,
      ChestController.RenderView chest,
      TextCatalog.Value rollingPlayer,
      long simulationTick) {
    primary();
    Checks.require(
        player.id.equals(frame.viewer) && simulationTick >= 0, "Foreign hologram viewer");
    List<Model> result = new ArrayList<>();
    HologramContent content = profile.holograms;
    for (HologramContent.Entry entry : content.entries.values()) {
      boolean textVisible = feet.distanceSquared(entry.anchor) <= content.distanceSquared;
      boolean iconVisible =
          entry.icon != null && feet.distanceSquared(entry.iconAnchor) <= content.distanceSquared;
      if (!textVisible && !iconVisible) continue;
      if (entry.region != null && !regions.isOpen(entry.region)) continue;
      List<String> keys = entry.lines;
      Vec3 textAnchor = entry.anchor;
      Map<String, TextCatalog.Value> values = new HashMap<>();
      for (Map.Entry<String, String> value : entry.params.entrySet())
        values.put(value.getKey(), TextCatalog.Value.plain(value.getValue()));
      if (entry.kind == HologramContent.Kind.DOOR) {
        if (doors.physicallyOpen(entry.id)) continue;
        SpatialDefinition.Door door = profile.spatial.doors.get(entry.id);
        textAnchor = doorTextAnchor(entry,door,feet,profile.prisonParts!=null);
        String side = regions.regionAt(feet);
        String target =
            door.regions.contains(side)
                ? door.regions.get(door.regions.get(0).equals(side) ? 1 : 0)
                : entry.params.get("doorName");
        SpatialDefinition.Region region = profile.spatial.regions.get(target);
        values.put(
            "doorName",
            TextCatalog.Value.plain(locale.equals("zh_cn") ? region.zhName : region.enName));
        values.put(
            "goldValue",
            TextCatalog.Value.plain(
                UiRenderer.gold(door.price)));
      } else if (entry.kind == HologramContent.Kind.CHEST) {
        if (!entry.id.equals(chest.site) || chest.stage == ChestController.Stage.MIGRATING)
          continue;
        if (chest.stage == ChestController.Stage.IDLE) {
          keys = state(entry, "Inactive");
          textAnchor = textAnchor.add(entry.idleHorizontalOffset);
        }
        else {
          keys =
              state(
                  entry,
                  chest.stage == ChestController.Stage.ROLLING ? "Active" : "ActiveFinished");
          values.put(
              "displayName",
              Objects.requireNonNull(rollingPlayer, "Missing captured chest player"));
          values.put(
              "weaponName",
              chest.displayWeapon == null
                  ? TextCatalog.Value.plain("")
                  : TextCatalog.Value.styled(
                      text(
                          profile.ui.prize(chest.displayWeapon,profile.chest.awardLevel).nameKey,
                          locale)));
          long ticks = Math.max(0, chest.deadline - simulationTick);
          values.put("time", TextCatalog.Value.plain(HudRenderer.seconds(Math.toIntExact(ticks))));
        }
        values.put("goldValue", TextCatalog.Value.plain(UiRenderer.gold(profile.chest.price)));
        if (chest.displayWeapon != null && (chest.stage == ChestController.Stage.ROLLING
            || chest.stage == ChestController.Stage.CLAIMABLE)) {
          UUID iconOwner = owner(frame, entry.id + "/prize");
          UiContent.Item definition = profile.ui.prize(chest.displayWeapon, profile.chest.awardLevel);
          ItemView item = new ItemView(definition.material, definition.data, 1, "",
              Collections.emptyList(), Collections.emptyMap(),
              new ItemView.Identity(frame, ItemView.Kind.TOOL, iconOwner), null, 0, null,
              null, null, Collections.emptyList());
          SpatialDefinition.ChestSite site = profile.spatial.chestSites.get(entry.id);
          double x = 0, y = 0, z = 0;
          for (LegacyBlockState block : site.blocks) {
            x += block.position.x + .5;
            y += block.position.y;
            z += block.position.z + .5;
          }
          double count = site.blocks.size();
          long sampled = simulationTick - simulationTick % content.updateTicks;
          double bob = .04 * Math.sin(2 * Math.PI * (sampled % content.bobTicks) / content.bobTicks);
          if (chest.stage == ChestController.Stage.CLAIMABLE)
            result.add(new Model(owner(frame, entry.id + "/prize-hitbox"), "chest_prize_hitbox",
                entry.id + "#claim", "", new Vec3(x / count, y / count + .65 + bob, z / count), 0, null));
          result.add(new Model(iconOwner, "chest_prize",
              chest.stage == ChestController.Stage.CLAIMABLE ? entry.id + "#claim" : null, "",
              handOrigin(new Vec3(x / count, y / count + .45 + bob, z / count),
                  sampled * content.rotation % 360, item.material),
              sampled * content.rotation % 360, item));
        }
      } else if(entry.kind==HologramContent.Kind.TELEPORTER)keys=state(entry,power?"on":"off");
      else if (entry.id.equals(profile.teamMachine.id)) keys = state(entry, power ? "on" : "off");
      else {
        ShopContent.Product product = profile.shops.products.get(entry.id);
        values.put("goldValue", TextCatalog.Value.plain(UiRenderer.gold(product.price)));
        switch (product.kind) {
          case SKILL:
            keys=state(entry,player.loadout.skill()!=null
                && player.loadout.skill().definition.id.equals(product.item)?"owned":"unowned");
            values.put("weaponName",TextCatalog.Value.plain(text(profile.ui.skills.get(product.item).nameKey,locale)));
            break;
          case WEAPON:
            WeaponInstance owned = null;
            for (WeaponInstance w : player.loadout.weapons())
              if (w.definition.id.equals(product.item)) {
                owned = w;
                break;
              }
            keys = state(entry, owned == null ? "unowned" : "owned");
            values.put(
                "goldValue",
                TextCatalog.Value.plain(
                    UiRenderer.gold(owned == null ? product.price : product.refillPrice)));
            values.put(
                "weaponName",
                TextCatalog.Value.plain(
                    text(
                        "weapon.active." + product.item + "." + (owned == null ? 0 : owned.level()),
                        locale)));
            break;
          case ARMOR:
            ReasonCode armorStatus = player.loadout.armorPurchaseStatus(product.armorPart, product.armor);
            keys =
                state(
                    entry,
                    armorStatus != ReasonCode.OK
                        ? "owned"
                        : "unowned");
            break;
          case PERK:
            int level=player.loadout.perkLevel(product.item);
            int maximum=profile.shops.perkMaxLevels.get(product.item);
            String label=perkName(product.item,locale);
            int nextLevel = Math.min(maximum,level+1);
            label += UiRenderer.perkTierSuffix(nextLevel,maximum);
            values.put("perkName", TextCatalog.Value.plain(label));
            values.put("goldValue", TextCatalog.Value.plain(
                UiRenderer.gold(profile.shops.perkPrice(product.item,nextLevel))));
            keys =
                state(
                    entry, !power ? "off" : level>=maximum ? "owned" : "on");
            break;
          case POWER:
            keys = state(entry, power ? "on" : "off");
            break;
          case UPGRADE:
            keys = state(entry, power ? "on" : "off");
            break;
          default:
            throw new IllegalArgumentException("Unknown hologram shop");
        }
      }
      for (int i = 0; textVisible && i < keys.size(); i++) {
        String id = entry.id + "/line/" + i;
        if(entry.kind==HologramContent.Kind.DOOR && profile.prisonParts!=null) {
          SpatialDefinition.Door door=profile.spatial.doors.get(entry.id);
          boolean positive=door.normalAxis==0?feet.x>=entry.anchor.x:feet.z>=entry.anchor.z;
          id+=positive?"/positive":"/negative";
        }
        result.add(
            new Model(
                owner(frame, id),
                "map_text",
                entry.id,
                texts.render(keys.get(i), locale, values),
                textAnchor.add(new Vec3(0,
                    (entry.kind == HologramContent.Kind.CHEST
                        ? chest.stage == ChestController.Stage.CLAIMABLE ? .4
                            : chest.stage == ChestController.Stage.IDLE ? entry.idleYOffset : 0
                        : 0)
                        - i * content.lineSpacing, 0)),
                0,
                null));
      }
      if (textVisible && entry.kind == HologramContent.Kind.SHOP && entry.icon == null) {
        SpatialDefinition.Interaction at = profile.spatial.interactions.get(entry.id);
        Vec3 center = new Vec3(at.block.x + .5, at.block.y + .5, at.block.z + .5);
        result.add(
            new Model(
                owner(frame, entry.id + "/hitbox"),
                "map_hitbox",
                entry.id,
                "",
                center.add(new Vec3(0, -1.975 / 2, 0)),
                0,
                null));
      }
      if (entry.icon != null && feet.distanceSquared(entry.iconAnchor) <= content.distanceSquared) {
        ShopContent.Product product = profile.shops.products.get(entry.id);
        if (product != null && product.kind == ShopContent.Kind.ARMOR) {
          UUID mannequin = owner(frame, entry.id + "/armor");
          List<ItemView> armor = new ArrayList<>(Arrays.asList(null, null, null, null, null));
          for (ShopContent.ArmorSlot slot : product.armorPart.slots) {
              UiContent.Material material = UiContent.Material.valueOf(product.armor.name() + "_" + slot.name());
              armor.set(slot.ordinal() + 1, new ItemView(material, 0, 1, "", Collections.emptyList(),
                  Collections.emptyMap(), new ItemView.Identity(frame, ItemView.Kind.ARMOR, mannequin),
                  null, 0, null, null, null, Collections.emptyList()));
            }
          SpatialDefinition.Interaction shop = profile.spatial.interactions.get(entry.id);
          boolean wallX = shop.clickBlocks.stream().mapToInt(b -> b.x).distinct().count() == 1;
          // Minecraft yaw faces (-sin(yaw), cos(yaw)); use the panel normal, not its corner.
          double outwardX = wallX ? Math.signum(shop.stand.x - textAnchor.x) : 0;
          double outwardZ = wallX ? 0 : Math.signum(shop.stand.z - textAnchor.z);
          double yaw = Math.toDegrees(Math.atan2(-outwardX, outwardZ));
          result.add(new Model(mannequin, "map_armor", entry.id, "",
              entry.iconAnchor.add(new Vec3(0, -.9875 / 2, 0)), yaw, null, armor));
          continue;
        }
        String id = entry.id + "/icon";
        UUID iconOwner = owner(frame, id);
        ItemView item =
            new ItemView(
                entry.icon,
                0,
                1,
                "",
                Collections.emptyList(),
                Collections.emptyMap(),
                new ItemView.Identity(frame, ItemView.Kind.TOOL, iconOwner),
                null,
                0,
                null,
                null,
                null,
                Collections.emptyList());
        long sampleTick = simulationTick - simulationTick % content.updateTicks;
        double bob =
            content.bobAmplitude
                * Math.sin(2 * Math.PI * (sampleTick % content.bobTicks) / content.bobTicks);
        double yaw =
            content.rotation == 0 ? 0 : (sampleTick % (360D / content.rotation)) * content.rotation;
        result.add(
            new Model(
                iconOwner,
                product != null && product.kind == ShopContent.Kind.PERK ? "map_perk_icon" : "map_icon",
                entry.id,
                "",
                handOrigin(product != null && product.kind == ShopContent.Kind.WEAPON
                    ? entry.iconAnchor.add(new Vec3(0, bob - 1, 0))
                    : entry.iconAnchor.add(new Vec3(0, bob, 0)), yaw, item.material),
                yaw,
                item));
      }
    }
    return Collections.unmodifiableList(result);
  }

  /** Undo the small stand's right-hand and 1.8 third-person item transform. */
  private static Vec3 handOrigin(Vec3 anchor, double yaw, UiContent.Material material) {
    double angle = Math.toRadians(yaw);
    double forward = material == UiContent.Material.SKULL_ITEM ? .28125 : .25;
    return anchor.add(new Vec3(.1875 * Math.cos(angle) + forward * Math.sin(angle), 0,
        .1875 * Math.sin(angle) - forward * Math.cos(angle)));
  }

  /** Put door labels in front of the shutter on the viewer's side, avoiding dim occluded text. */
  private static Vec3 doorTextAnchor(HologramContent.Entry entry, SpatialDefinition.Door door, Vec3 feet,boolean nearFace) {
    Vec3 anchor = entry.anchor;
    int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
    int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
    for (LegacyBlockState block : door.closed) {
      minX = Math.min(minX, block.position.x);
      maxX = Math.max(maxX, block.position.x);
      minZ = Math.min(minZ, block.position.z);
      maxZ = Math.max(maxZ, block.position.z);
    }
    double offset=nearFace?.05:1.1;
    if (nearFace ? door.normalAxis==0 : maxX-minX<=maxZ-minZ) {
      double x = feet.x >= anchor.x ? maxX + 1 + offset : minX - offset;
      return new Vec3(x, entry.doorSideY.isEmpty() ? anchor.y
          : entry.doorSideY.get(feet.x >= anchor.x ? 1 : 0), anchor.z);
    }
    double z = feet.z >= anchor.z ? maxZ + 1 + offset : minZ - offset;
    return new Vec3(anchor.x, entry.doorSideY.isEmpty() ? anchor.y
        : entry.doorSideY.get(feet.z >= anchor.z ? 1 : 0), z);
  }
}

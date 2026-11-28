package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Exact adopted31 map labels, compiled once with text/shop/map identity checks. */
public final class HologramContent {
  public enum Kind {
    SHOP,
    TELEPORTER,
    DOOR,
    CHEST
  }

  public static final class Entry {
    public final String id, region;
    public final Kind kind;
    public final Vec3 anchor, iconAnchor, idleHorizontalOffset;
    public final double idleYOffset;
    public final List<Double> doorSideY;
    public final UiContent.Material icon;
    public final List<String> lines;
    public final Map<String, List<String>> states;
    public final Map<String, String> params;

    private Entry(JsonObject o, ProfileSnapshot p, Set<String> keys) {
      id = JsonFields.string(o, "id", "hologram");
      kind = p.prisonTeleporters!=null && p.prisonTeleporters.pads.containsKey(id)
          ? Kind.TELEPORTER :
          p.shops.products.containsKey(id) || id.equals(p.teamMachine.id)
              ? Kind.SHOP
              : p.spatial.doors.containsKey(id) ? Kind.DOOR : Kind.CHEST;
      JsonFields.require(
          kind != Kind.CHEST || p.spatial.chestSites.containsKey(id), id, "unknown label identity");
      region = o.has("region_id") ? o.get("region_id").getAsString() : null;
      JsonFields.require(
          region == null || p.spatial.regions.containsKey(region), id, "unknown region");
      if (kind == Kind.SHOP) {
        String expected =
            id.equals(p.teamMachine.id) ? p.teamMachine.region : p.shops.products.get(id).region;
        JsonFields.require(expected.equals(region), id, "shop region mismatch");
      } else if(kind==Kind.TELEPORTER)
        JsonFields.require(p.prisonTeleporters.pads.get(id).region.equals(region),id,"Teleporter region mismatch");
      else if (kind == Kind.CHEST)
        JsonFields.require(
            p.spatial.chestSites.get(id).region.equals(region), id, "chest region mismatch");
      anchor = vector(o.getAsJsonArray("anchor"));
      idleYOffset = o.has("idle_y_offset") ? o.get("idle_y_offset").getAsDouble() : 0;
      idleHorizontalOffset = o.has("idle_horizontal_offset")
          ? vector(o.getAsJsonArray("idle_horizontal_offset")) : new Vec3(0, 0, 0);
      JsonFields.require(idleHorizontalOffset.y == 0
          && (!o.has("idle_horizontal_offset") || kind == Kind.CHEST), id, "invalid idle chest horizontal offset");
      JsonFields.require(Double.isFinite(idleYOffset)
          && (!o.has("idle_y_offset") || kind == Kind.CHEST), id, "invalid idle chest height offset");
      iconAnchor = o.has("icon_anchor") ? vector(o.getAsJsonArray("icon_anchor")) : null;
      List<Double> heights = new ArrayList<>();
      if (o.has("door_side_y")) {
        JsonArray sides = JsonFields.array(o,"door_side_y",id);
        JsonFields.require(kind == Kind.DOOR && sides.size() == 2,id,"expected two door-side heights");
        for (JsonElement side : sides) {
          double y = side.getAsDouble();
          JsonFields.require(Double.isFinite(y),id,"invalid door-side height");heights.add(y);
        }
      }
      doorSideY = Collections.unmodifiableList(heights);
      icon =
          !o.has("icon") || o.get("icon").isJsonNull()
              ? null
              : UiContent.Material.valueOf(o.get("icon").getAsString());
      JsonFields.require(icon == null || iconAnchor != null, id, "icon missing own anchor");
      lines = lines(o.getAsJsonArray("line_keys"), keys, id);
      Map<String, List<String>> choices = new LinkedHashMap<>();
      if (o.has("state_sets"))
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("state_sets").entrySet())
          choices.put(e.getKey(), lines(e.getValue().getAsJsonArray(), keys, id));
      states = Collections.unmodifiableMap(choices);
      List<String> required=Collections.emptyList();
      if(kind==Kind.TELEPORTER)required=Arrays.asList("on","off");
      else if(kind==Kind.CHEST)required=Arrays.asList("Inactive","Active","ActiveFinished");
      else if(kind==Kind.SHOP) {
        if(id.equals(p.teamMachine.id))required=Arrays.asList("on","off");
        else switch(p.shops.products.get(id).kind) {
          case WEAPON: case SKILL: case ARMOR: required=Arrays.asList("unowned","owned");break;
          case PERK: required=Arrays.asList("off","on","owned");break;
          case POWER: case UPGRADE: required=Arrays.asList("off","on");break;
          default:throw new DefinitionException(id,"Unsupported hologram product");
        }
      }
      JsonFields.require(states.keySet().containsAll(required),id,"Missing runtime hologram states "+required);
      Map<String, String> values = new LinkedHashMap<>();
      for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("params").entrySet()) {
        JsonFields.require(
            Arrays.asList("weaponName", "perkName", "doorName", "goldValue").contains(e.getKey())
                && e.getValue().isJsonPrimitive(),
            id,
            "invalid label parameter");
        values.put(e.getKey(), e.getValue().getAsString());
      }
      params = Collections.unmodifiableMap(values);
      if (kind == Kind.SHOP && p.shops.products.containsKey(id)) {
        ShopContent.Product product = p.shops.products.get(id);
        JsonFields.require(
            !params.containsKey("goldValue")
                || Integer.toString(product.price).equals(params.get("goldValue")),
            id,
            "label price differs from shop");
        if (product.kind == ShopContent.Kind.WEAPON) {
          JsonFields.require(
              product.item.equals(params.get("weaponName")), id, "label weapon mismatch");
          JsonFields.require(
              o.get("owned_price").getAsInt() == product.refillPrice,
              id,
              "refill label price mismatch");
        }
        if (product.kind == ShopContent.Kind.PERK)
          JsonFields.require(
              product.item.equals(params.get("perkName")), id, "perk label mismatch");
      }
      if (kind == Kind.DOOR) {
        JsonFields.require(
            Integer.toString(p.spatial.doors.get(id).price).equals(params.get("goldValue")),
            id,
            "door label price mismatch");
        JsonFields.require(
            p.spatial.regions.containsKey(params.get("doorName")),
            id,
            "unknown target label region");
      }
      if (kind == Kind.CHEST)
        JsonFields.require(
            Integer.toString(p.chest.price).equals(params.get("goldValue")),
            id,
            "chest label price mismatch");
    }
  }

  public final Map<String, Entry> entries;
  public final double lineSpacing, rotation, bobAmplitude, distanceSquared;
  public final int bobTicks, updateTicks;

  HologramContent(ProfileSnapshot profile) {
    Set<String> keys = new HashSet<>();
    for (String name : Arrays.asList("ui-catalog", "engineering-messages"))
      for (JsonElement e : profile.document(name).getAsJsonArray("entries"))
        keys.add(e.getAsJsonObject().get("key").getAsString());
    JsonObject source = profile.document("holograms-adopted");
    Map<String, Entry> data = new LinkedHashMap<>();
    for (JsonElement e : source.getAsJsonArray("entries")) {
      Entry item = new Entry(e.getAsJsonObject(), profile, keys);
      JsonFields.require(data.put(item.id, item) == null, item.id, "duplicate hologram");
    }
    Set<String> expected = new HashSet<>(profile.shops.products.keySet());
    expected.add(profile.teamMachine.id);
    if(profile.prisonTeleporters!=null)expected.addAll(profile.prisonTeleporters.pads.keySet());
    for (SpatialDefinition.Door door : profile.spatial.doors.values())
      if (door.purchasable) expected.add(door.id);
    expected.addAll(profile.spatial.chestSites.keySet());
    JsonFields.require(
        data.keySet().equals(expected),
        "holograms-adopted",
        "incomplete adopted map labels");
    entries = Collections.unmodifiableMap(data);
    lineSpacing = JsonFields.number(source, "line_spacing", "holograms-adopted");
    rotation = JsonFields.number(source, "icon_rotation_degrees_per_tick", "holograms-adopted");
    bobAmplitude = JsonFields.number(source, "icon_bob_amplitude", "holograms-adopted");
    bobTicks = JsonFields.integer(source, "icon_bob_period_ticks", "holograms-adopted");
    updateTicks = JsonFields.integer(source, "update_ticks", "holograms-adopted");
    double distance = JsonFields.number(source, "view_distance", "holograms-adopted");
    distanceSquared = distance * distance;
    JsonFields.require(
        lineSpacing > 0
            && rotation >= 0
            && bobAmplitude >= 0
            && bobTicks > 0
            && updateTicks > 0
            && distance > 0,
        "holograms-adopted",
        "invalid label geometry");
  }

  private static Vec3 vector(JsonArray a) {
    JsonFields.require(a != null && a.size() == 3, "hologram", "expected xyz anchor");
    return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
  }

  private static List<String> lines(JsonArray a, Set<String> keys, String path) {
    List<String> values = new ArrayList<>();
    for (JsonElement e : a) {
      String key = e.getAsString();
      JsonFields.require(keys.contains(key), path, "unknown hologram text " + key);
      values.add(key);
    }
    JsonFields.require(!values.isEmpty(), path, "empty hologram layout");
    return Collections.unmodifiableList(values);
  }
}

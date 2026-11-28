package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;

/** Exact geometry and IDs compiled from the adopted map, independent of Bukkit. */
public final class SpatialDefinition {
  public final Map<String, Region> regions;
  public final Map<String, Door> doors;
  public final Map<String, Window> windows;
  public final Map<String, ChestSite> chestSites;
  public final Map<String, Interaction> interactions;
  public final List<Spawn> playerSpawns;
  public final Bounds gameplayBounds;
  public final List<LegacyBlockState> sceneBlocks;

  SpatialDefinition(JsonObject o) {
    sceneBlocks = o.has("scene_blocks") ? blocks(o.getAsJsonArray("scene_blocks")) : Collections.emptyList();
    Map<String, Region> rs = new TreeMap<>();
    for (JsonElement e : o.getAsJsonArray("regions")) {
      Region r = new Region(e.getAsJsonObject());
      put(rs, r.id, r, "regions");
    }
    regions = immutable(rs);
    Map<String, Door> ds = new TreeMap<>();
    for (JsonElement e : o.getAsJsonArray("doors")) {
      Door d = new Door(e.getAsJsonObject());
      put(ds, d.id, d, "doors");
      for (String region : d.regions) requireRegion(region);
    }
    doors = immutable(ds);
    Map<String, Window> ws = new TreeMap<>();
    for (JsonElement e : o.getAsJsonArray("windows")) {
      Window w = new Window(e.getAsJsonObject());
      put(ws, w.id, w, "windows");
      requireRegion(w.region);
    }
    windows = immutable(ws);
    Map<String, ChestSite> cs = new TreeMap<>();
    for (JsonElement e : o.getAsJsonArray("chest_sites")) {
      ChestSite c = new ChestSite(e.getAsJsonObject());
      put(cs, c.id, c, "chest_sites");
      requireRegion(c.region);
    }
    chestSites = immutable(cs);
    Map<String, Interaction> is = new TreeMap<>();
    for (JsonElement e : o.getAsJsonArray("interactions")) {
      Interaction i = new Interaction(e.getAsJsonObject());
      put(is, i.id, i, "interactions");
      requireRegion(i.region);
    }
    interactions = immutable(is);
    List<Spawn> spawns = new ArrayList<>();
    for (JsonElement e : o.getAsJsonArray("player_spawns"))
      spawns.add(new Spawn(e.getAsJsonObject()));
    playerSpawns = Collections.unmodifiableList(spawns);
    JsonObject b = o.getAsJsonObject("gameplay_bounds");
    gameplayBounds =
        new Bounds(
            new Vec3(
                b.getAsJsonArray("x").get(0).getAsDouble(),
                b.getAsJsonArray("y").get(0).getAsDouble(),
                b.getAsJsonArray("z").get(0).getAsDouble()),
            new Vec3(
                b.getAsJsonArray("x").get(1).getAsDouble(),
                b.getAsJsonArray("y").get(1).getAsDouble(),
                b.getAsJsonArray("z").get(1).getAsDouble()));
    JsonFields.require(playerSpawns.size() == 4, "spatial/player_spawns", "expected four seats");
  }

  private void requireRegion(String id) {
    JsonFields.require(regions.containsKey(id), "spatial", "unknown region " + id);
  }

  private static <T> Map<String, T> immutable(Map<String, T> m) {
    return Collections.unmodifiableMap(m);
  }

  private static <T> void put(Map<String, T> m, String id, T v, String group) {
    JsonFields.require(m.put(id, v) == null, group, "duplicate ID " + id);
  }

  private static Vec3 vec(JsonArray a) {
    JsonFields.require(a.size() == 3, "spatial", "expected xyz");
    return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
  }

  private static BlockPos pos(JsonArray a) {
    Vec3 v = vec(a);
    JsonFields.require(
        v.x == Math.floor(v.x) && v.y == Math.floor(v.y) && v.z == Math.floor(v.z),
        "spatial",
        "fractional block coordinate");
    return new BlockPos((int) v.x, (int) v.y, (int) v.z);
  }

  private static List<LegacyBlockState> blocks(JsonArray a) {
    List<LegacyBlockState> out = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    for (JsonElement e : a) {
      JsonObject b = e.getAsJsonObject();
      LegacyBlockState block =
          new LegacyBlockState(
              pos(b.getAsJsonArray("position")),
              JsonFields.integer(b, "id", "block"),
              JsonFields.integer(b, "data", "block"));
      JsonFields.require(seen.add(block.position), "spatial/blocks", "duplicate block");
      out.add(block);
    }
    out.sort(Comparator.comparing(b -> b.position));
    return Collections.unmodifiableList(out);
  }

  private static Vec3 blockCenter(List<LegacyBlockState> blocks) {
    Checks.require(!blocks.isEmpty(), "empty geometry");
    double x0 = Double.POSITIVE_INFINITY,
        y0 = x0,
        z0 = x0,
        x1 = Double.NEGATIVE_INFINITY,
        y1 = x1,
        z1 = x1;
    for (LegacyBlockState b : blocks) {
      x0 = Math.min(x0, b.position.x);
      y0 = Math.min(y0, b.position.y);
      z0 = Math.min(z0, b.position.z);
      x1 = Math.max(x1, b.position.x + 1);
      y1 = Math.max(y1, b.position.y + 1);
      z1 = Math.max(z1, b.position.z + 1);
    }
    return new Vec3((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
  }

  public static final class Region {
    public final String id, enName, zhName;
    public final boolean initiallyOpen;
    public final List<BlockPos> floorCells;

    Region(JsonObject o) {
      id = o.get("id").getAsString();
      enName = o.get("en_name").getAsString();
      zhName = o.get("zh_name").getAsString();
      initiallyOpen = o.get("initially_open").getAsBoolean();
      List<BlockPos> cells = new ArrayList<>();
      Set<BlockPos> seen = new HashSet<>();
      for (JsonElement e : o.getAsJsonArray("floor_cells")) {
        BlockPos p = pos(e.getAsJsonArray());
        JsonFields.require(seen.add(p), id, "duplicate floor");
        cells.add(p);
      }
      Collections.sort(cells);
      floorCells = Collections.unmodifiableList(cells);
    }
  }

  public static final class Door {
    public final String id, requiredKey, oneWayFrom;
    public final boolean purchasable;
    public final int normalAxis;
    public final boolean customNavigation;
    public final Map<String, Vec3> navigationTargets;
    public final List<String> regions;
    public final int price;
    public final List<LegacyBlockState> closed, opened;
    public final Vec3 anchor;

    Door(JsonObject o) {
      id = o.get("id").getAsString();
      requiredKey = o.has("required_key")
          ? JsonFields.string(o,"required_key",id) : null;
      JsonFields.require(requiredKey == null || Arrays.asList("green_key_pass",
          "yellow_key_pass","red_key_pass","black_key_pass").contains(requiredKey),
          id,"Unknown Prison door key");
      List<String> rs = new ArrayList<>();
      for (JsonElement e : o.getAsJsonArray("regions")) rs.add(e.getAsString());
      regions = Collections.unmodifiableList(rs);
      JsonFields.require(rs.size() == 2 && !rs.get(0).equals(rs.get(1)), id, "invalid endpoints");
      oneWayFrom = o.has("one_way_from") ? JsonFields.string(o,"one_way_from",id) : null;
      JsonFields.require(oneWayFrom == null || rs.contains(oneWayFrom),id,"Invalid one-way door origin");
      JsonElement purchase = o.get("purchase_enabled");
      JsonFields.require(purchase == null || purchase.isJsonPrimitive()
          && purchase.getAsJsonPrimitive().isBoolean(),id,"purchase_enabled must be boolean");
      purchasable = purchase == null || purchase.getAsBoolean();
      price = JsonFields.integer(o, "price", id);
      closed = blocks(o.getAsJsonArray("closed_blocks"));
      opened = blocks(o.getAsJsonArray("open_blocks"));
      JsonFields.require(closed.size() == opened.size() && price >= 0, id, "invalid door blocks");
      for (int i = 0; i < closed.size(); i++)
        JsonFields.require(
            closed.get(i).position.equals(opened.get(i).position), id, "door coordinate mismatch");
      anchor = blockCenter(closed);
      customNavigation = o.has("normal_axis") || o.has("navigation_targets");
      normalAxis = o.has("normal_axis") ? JsonFields.integer(o,"normal_axis",id)
          : closed.stream().mapToInt(b->b.position.x).min().getAsInt()
              == closed.stream().mapToInt(b->b.position.x).max().getAsInt() ? 0 : 2;
      JsonFields.require(normalAxis == 0 || normalAxis == 2,id,"Invalid door normal axis");
      Map<String, Vec3> targets = new LinkedHashMap<>();
      if (o.has("navigation_targets"))
        for (Map.Entry<String, JsonElement> entry : JsonFields.object(o,"navigation_targets",id).entrySet()) {
          JsonFields.require(rs.contains(entry.getKey()) && entry.getValue().isJsonArray(),id,"Invalid door navigation target");
          targets.put(entry.getKey(),vec(entry.getValue().getAsJsonArray()));
        }
      navigationTargets = Collections.unmodifiableMap(targets);
    }
  }

  public static final class Window {
    public final String id, region;
    public final Vec3 spawn, approach, landing, breakAnchor;
    public final float yaw, pitch;
    public final List<LegacyBlockState> boards;
    public final int vaultTicks;
    public final double arcHeight;

    Window(JsonObject o) {
      id = o.get("id").getAsString();
      region = o.get("region_id").getAsString();
      spawn = vec(o.getAsJsonArray("spawn"));
      approach = o.has("approach") ? vec(o.getAsJsonArray("approach")) : spawn;
      landing = vec(o.getAsJsonArray("inside_landing"));
      yaw = o.get("spawn_yaw").getAsFloat();
      pitch = o.get("spawn_pitch").getAsFloat();
      boards = blocks(o.getAsJsonArray("board_blocks"));
      breakAnchor = blockCenter(boards);
      JsonObject vault = o.getAsJsonObject("vault");
      vaultTicks = JsonFields.integer(vault, "duration_ticks", id);
      arcHeight = JsonFields.number(vault, "arc_height", id);
      JsonFields.require(vaultTicks > 0 && arcHeight >= 0, id, "invalid vault");
    }

    public Vec3 vaultPoint(int step) {
      Checks.require(step >= 0 && step <= vaultTicks, "invalid vault step");
      double u = (double) step / vaultTicks;
      return approach
          .scale(1 - u)
          .add(landing.scale(u))
          .add(new Vec3(0, 4 * arcHeight * u * (1 - u), 0));
    }
  }

  public static final class ChestSite {
    public final String id, region;
    public final BlockPos block;
    public final Vec3 stand, center;
    public final List<LegacyBlockState> blocks;
    public final int price;

    ChestSite(JsonObject o) {
      id = o.get("site_id").getAsString();
      region = o.get("region_id").getAsString();
      JsonObject p = o.getAsJsonObject("position");
      block =
          new BlockPos(
              JsonFields.integer(p, "x", id),
              JsonFields.integer(p, "y", id),
              JsonFields.integer(p, "z", id));
      stand = vec(o.getAsJsonArray("interaction_stand"));
      blocks = blocks(o.getAsJsonArray("pair_blocks"));
      JsonFields.require(blocks.size() == 2, id, "paired chest required");
      center = blocks.get(0).position.center().add(blocks.get(1).position.center()).scale(.5);
      price = JsonFields.integer(o, "gold", id);
    }
  }

  public static final class Interaction {
    public final String id, kind, region;
    public final BlockPos block;
    public final Vec3 stand;
    public final Set<BlockPos> clickBlocks;
    private final JsonObject options;

    Interaction(JsonObject o) {
      id = o.get("id").getAsString();
      kind = o.get("kind").getAsString();
      region = o.get("region_id").getAsString();
      block = pos(o.getAsJsonArray("position"));
      stand = vec(o.getAsJsonArray("stand"));
      Set<BlockPos> clicks = new HashSet<>();
      if (o.has("click_blocks"))
        for (JsonElement value : o.getAsJsonArray("click_blocks")) clicks.add(pos(value.getAsJsonArray()));
      else clicks.add(block);
      clickBlocks = Collections.unmodifiableSet(clicks);
      options = o.has("source") ? o.getAsJsonObject("source").deepCopy() : new JsonObject();
    }

    public JsonObject options() {
      return options.deepCopy();
    }
  }

  public static final class Spawn {
    public final Vec3 feet;
    public final float yaw, pitch;

    Spawn(JsonObject o) {
      feet = vec(o.getAsJsonArray("position"));
      yaw = o.get("yaw").getAsFloat();
      pitch = o.get("pitch").getAsFloat();
    }
  }
}

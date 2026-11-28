package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.DefinitionCompiler;
import java.util.*;

/** Complete immutable pre-arena state. No Bukkit, NMS or mutable inventory handles. */
public final class PlayerSnapshot {
  public enum GameMode {
    SURVIVAL,
    CREATIVE,
    ADVENTURE,
    SPECTATOR
  }

  public static final class Pose {
    public final UUID worldId;
    public final String worldName;
    public final Vec3 feet;
    public final float yaw, pitch;

    public Pose(UUID id, String name, Vec3 feet, float yaw, float pitch) {
      worldId = Objects.requireNonNull(id);
      Checks.require(name != null && !name.isEmpty() && name.length() <= 256, "Invalid world name");
      worldName = name;
      this.feet = Objects.requireNonNull(feet);
      Checks.finite(yaw, "yaw");
      Checks.finite(pitch, "pitch");
      Checks.require(pitch >= -90 && pitch <= 90, "Invalid pitch");
      this.yaw = (float) (((yaw + 180.0) % 360 + 360) % 360 - 180);
      this.pitch = pitch;
    }

    JsonObject toJson() {
      JsonObject object = new JsonObject();
      object.addProperty("worldId", worldId.toString());
      object.addProperty("worldName", worldName);
      object.addProperty("x", feet.x);
      object.addProperty("y", feet.y);
      object.addProperty("z", feet.z);
      object.addProperty("yaw", yaw);
      object.addProperty("pitch", pitch);
      return object;
    }

    static Pose fromJson(JsonObject o) {
      SnapshotJson.keys(o, "worldId", "worldName", "x", "y", "z", "yaw", "pitch");
      return new Pose(
          SnapshotJson.uuid(o, "worldId"),
          SnapshotJson.text(o, "worldName"),
          new Vec3(
              SnapshotJson.number(o, "x"),
              SnapshotJson.number(o, "y"),
              SnapshotJson.number(o, "z")),
          (float) SnapshotJson.number(o, "yaw"),
          (float) SnapshotJson.number(o, "pitch"));
    }
  }

  public static final class Potion {
    public final int typeId, duration, amplifier;
    public final boolean ambient, particles;

    public Potion(int id, int duration, int amplifier, boolean ambient, boolean particles) {
      Checks.require(
          id > 0 && id <= 255 && duration >= 0 && amplifier >= 0 && amplifier <= 255,
          "Invalid potion");
      typeId = id;
      this.duration = duration;
      this.amplifier = amplifier;
      this.ambient = ambient;
      this.particles = particles;
    }

    JsonObject toJson() {
      JsonObject o = new JsonObject();
      o.addProperty("typeId", typeId);
      o.addProperty("duration", duration);
      o.addProperty("amplifier", amplifier);
      o.addProperty("ambient", ambient);
      o.addProperty("particles", particles);
      return o;
    }

    static Potion fromJson(JsonObject o) {
      SnapshotJson.keys(o, "typeId", "duration", "amplifier", "ambient", "particles");
      return new Potion(
          SnapshotJson.smallInteger(o, "typeId"),
          SnapshotJson.smallInteger(o, "duration"),
          SnapshotJson.smallInteger(o, "amplifier"),
          SnapshotJson.bool(o, "ambient"),
          SnapshotJson.bool(o, "particles"));
    }
  }

  /** Capture builder is local to one main-thread capture and never escapes as stored state. */
  public static final class Builder {
    private int schemaVersion = 2;
    public UUID restoreId;
    public List<ItemSnapshot> inventory = new ArrayList<>(Collections.nCopies(36, null));
    public List<ItemSnapshot> armor = new ArrayList<>(Collections.nCopies(4, null));
    public int heldSlot, food, level, totalExp, fireTicks;
    public double hp, maxHp, saturation, exp, flySpeed, walkSpeed, fallDistance, absorption;
    public double exhaustion, healthScale = 20, lastDamage;
    public boolean healthScaled;
    public int remainingAir = 300,
        maximumAir = 300,
        noDamageTicks,
        maximumNoDamageTicks = 20,
        invulnerableTicks;
    public List<Potion> potions = new ArrayList<>();
    public GameMode gamemode;
    public boolean allowFlight, flying;
    public Pose location;
    public Vec3 velocity = new Vec3(0, 0, 0);
    public BinarySnapshot attributes;
    public JsonObject scoreboard;
    public Set<UUID> hiddenByPlugin = new HashSet<>();

    public PlayerSnapshot build() {
      return new PlayerSnapshot(this);
    }
  }

  public final UUID restoreId;
  public final int schemaVersion;
  public final List<ItemSnapshot> inventory, armor;
  public final List<Potion> potions;
  public final Set<UUID> hiddenByPlugin;
  public final int heldSlot, food, level, totalExp, fireTicks;
  public final double hp, maxHp, saturation, exp, flySpeed, walkSpeed, fallDistance, absorption;
  public final double exhaustion, healthScale, lastDamage;
  public final boolean healthScaled;
  public final int remainingAir, maximumAir, noDamageTicks, maximumNoDamageTicks, invulnerableTicks;
  public final GameMode gamemode;
  public final boolean allowFlight, flying;
  public final Pose location;
  public final Vec3 velocity;
  public final BinarySnapshot attributes;
  private final JsonObject scoreboard;

  private PlayerSnapshot(Builder b) {
    schemaVersion = b.schemaVersion;
    restoreId = Objects.requireNonNull(b.restoreId);
    Checks.require(
        b.inventory.size() == 36 && b.armor.size() == 4, "Incomplete original inventory/armor");
    inventory = Collections.unmodifiableList(new ArrayList<>(b.inventory));
    armor = Collections.unmodifiableList(new ArrayList<>(b.armor));
    Checks.require(
        b.heldSlot >= 0 && b.heldSlot <= 8 && b.food >= 0 && b.food <= 20,
        "Invalid original slot/food");
    Checks.require(b.level >= 0 && b.totalExp >= 0, "Invalid original XP");
    // Fire ticks may be negative in native entities while not burning; preserve the actual value.
    heldSlot = b.heldSlot;
    food = b.food;
    level = b.level;
    totalExp = b.totalExp;
    fireTicks = b.fireTicks;
    hp = Checks.finite(b.hp, "hp");
    maxHp = Checks.finite(b.maxHp, "maxHp");
    Checks.require(
        maxHp > 0 && hp > 0 && hp <= maxHp, "Original player must be alive with legal HP");
    saturation = Checks.finite(b.saturation, "saturation");
    exp = Checks.finite(b.exp, "exp");
    Checks.require(saturation >= 0 && exp >= 0 && exp <= 1, "Invalid original hunger/XP fraction");
    flySpeed = Checks.finite(b.flySpeed, "flySpeed");
    walkSpeed = Checks.finite(b.walkSpeed, "walkSpeed");
    Checks.require(Math.abs(flySpeed) <= 1 && Math.abs(walkSpeed) <= 1, "Invalid original speed");
    fallDistance = Checks.finite(b.fallDistance, "fallDistance");
    absorption = Checks.finite(b.absorption, "absorption");
    Checks.require(fallDistance >= 0 && absorption >= 0, "Invalid original fall/absorption");
    exhaustion = Checks.finite(b.exhaustion, "exhaustion");
    healthScale = Checks.finite(b.healthScale, "healthScale");
    lastDamage = Checks.finite(b.lastDamage, "lastDamage");
    Checks.require(
        exhaustion >= 0 && healthScale > 0 && lastDamage >= 0, "Invalid extended original state");
    Checks.require(
        b.maximumAir >= 0 && b.noDamageTicks >= 0 && b.maximumNoDamageTicks >= 0,
        "Invalid original air/damage window");
    healthScaled = b.healthScaled;
    remainingAir = b.remainingAir;
    maximumAir = b.maximumAir;
    noDamageTicks = b.noDamageTicks;
    maximumNoDamageTicks = b.maximumNoDamageTicks;
    invulnerableTicks = b.invulnerableTicks;
    gamemode = Objects.requireNonNull(b.gamemode);
    allowFlight = b.allowFlight;
    flying = b.flying;
    Checks.require(!flying || allowFlight, "Flying requires flight permission");
    location = Objects.requireNonNull(b.location);
    velocity = Objects.requireNonNull(b.velocity);
    attributes = Objects.requireNonNull(b.attributes);
    potions = Collections.unmodifiableList(new ArrayList<>(b.potions));
    Set<Integer> ids = new HashSet<>();
    for (Potion p : potions)
      Checks.require(p != null && ids.add(p.typeId), "Duplicate original potion");
    hiddenByPlugin = Collections.unmodifiableSet(new HashSet<>(b.hiddenByPlugin));
    Checks.require(!hiddenByPlugin.contains(null), "Invalid hidden player");
    scoreboard = Objects.requireNonNull(b.scoreboard).deepCopy();
    CanonicalJson.bytes(
        scoreboard); // reject NaN or unserializable values now, before asset capture is accepted
  }

  public JsonObject scoreboard() {
    return scoreboard.deepCopy();
  }

  public JsonObject toJson() {
    JsonObject o = new JsonObject();
    if (schemaVersion == 2) {
      o.addProperty("schemaVersion", 2);
      o.addProperty("exhaustion", exhaustion);
      o.addProperty("healthScale", healthScale);
      o.addProperty("healthScaled", healthScaled);
      o.addProperty("remainingAir", remainingAir);
      o.addProperty("maximumAir", maximumAir);
      o.addProperty("noDamageTicks", noDamageTicks);
      o.addProperty("maximumNoDamageTicks", maximumNoDamageTicks);
      o.addProperty("lastDamage", lastDamage);
      o.addProperty("invulnerableTicks", invulnerableTicks);
      JsonObject motion = new JsonObject();
      motion.addProperty("x", velocity.x);
      motion.addProperty("y", velocity.y);
      motion.addProperty("z", velocity.z);
      o.add("velocity", motion);
    }
    o.addProperty("restoreId", restoreId.toString());
    o.add("inventory", items(inventory));
    o.add("armor", items(armor));
    o.addProperty("heldSlot", heldSlot);
    o.addProperty("hp", hp);
    o.addProperty("maxHp", maxHp);
    o.addProperty("food", food);
    o.addProperty("saturation", saturation);
    o.addProperty("exp", exp);
    o.addProperty("level", level);
    o.addProperty("totalExp", totalExp);
    o.addProperty("fireTicks", fireTicks);
    o.addProperty("fallDistance", fallDistance);
    o.addProperty("absorption", absorption);
    o.addProperty("gamemode", gamemode.name());
    o.addProperty("allowFlight", allowFlight);
    o.addProperty("flying", flying);
    o.addProperty("flySpeed", flySpeed);
    o.addProperty("walkSpeed", walkSpeed);
    o.add("location", location.toJson());
    o.add("attributes", attributes.toJson());
    o.add("scoreboard", scoreboard.deepCopy());
    JsonArray effects = new JsonArray();
    for (Potion p : potions) effects.add(p.toJson());
    o.add("potions", effects);
    JsonArray hidden = new JsonArray();
    List<UUID> ordered = new ArrayList<>(hiddenByPlugin);
    ordered.sort(Comparator.comparing(UUID::toString));
    for (UUID id : ordered) hidden.add(id.toString());
    o.add("hiddenByPlugin", hidden);
    return o;
  }

  private static JsonArray items(List<ItemSnapshot> items) {
    JsonArray a = new JsonArray();
    for (ItemSnapshot item : items) a.add(item == null ? JsonNull.INSTANCE : item.toJson());
    return a;
  }

  private static List<ItemSnapshot> readItems(JsonArray items) {
    List<ItemSnapshot> result = new ArrayList<>();
    for (JsonElement item : items)
      result.add(item.isJsonNull() ? null : ItemSnapshot.fromJson(item.getAsJsonObject()));
    return result;
  }

  public String sha256() {
    return DefinitionCompiler.sha256(CanonicalJson.bytes(toJson()));
  }

  public static PlayerSnapshot fromJson(JsonObject o) {
    Builder b = new Builder();
    JsonObject base = o.deepCopy();
    if (base.has("schemaVersion")) {
      Checks.require(
          SnapshotJson.integer(base, "schemaVersion") == 2, "Unsupported original schema");
      b.exhaustion = SnapshotJson.number(base, "exhaustion");
      b.healthScale = SnapshotJson.number(base, "healthScale");
      b.healthScaled = SnapshotJson.bool(base, "healthScaled");
      b.remainingAir = SnapshotJson.smallInteger(base, "remainingAir");
      b.maximumAir = SnapshotJson.smallInteger(base, "maximumAir");
      b.noDamageTicks = SnapshotJson.smallInteger(base, "noDamageTicks");
      b.maximumNoDamageTicks = SnapshotJson.smallInteger(base, "maximumNoDamageTicks");
      b.lastDamage = SnapshotJson.number(base, "lastDamage");
      b.invulnerableTicks = SnapshotJson.smallInteger(base, "invulnerableTicks");
      JsonObject motion = SnapshotJson.object(base, "velocity");
      SnapshotJson.keys(motion, "x", "y", "z");
      b.velocity =
          new Vec3(
              SnapshotJson.number(motion, "x"),
              SnapshotJson.number(motion, "y"),
              SnapshotJson.number(motion, "z"));
      base.remove("velocity");
      for (String key :
          Arrays.asList(
              "schemaVersion",
              "exhaustion",
              "healthScale",
              "healthScaled",
              "remainingAir",
              "maximumAir",
              "noDamageTicks",
              "maximumNoDamageTicks",
              "lastDamage",
              "invulnerableTicks")) base.remove(key);
    } else {
      // Preserve historical JSON/hash exactly. Platform application must reject missing originals,
      // rather than silently guessing arena values for the fields not recorded in v1.
      b.schemaVersion = 1;
    }
    SnapshotJson.keys(
        base,
        "restoreId",
        "inventory",
        "armor",
        "heldSlot",
        "hp",
        "maxHp",
        "food",
        "saturation",
        "exp",
        "level",
        "totalExp",
        "fireTicks",
        "fallDistance",
        "absorption",
        "gamemode",
        "allowFlight",
        "flying",
        "flySpeed",
        "walkSpeed",
        "location",
        "attributes",
        "scoreboard",
        "potions",
        "hiddenByPlugin");
    b.restoreId = SnapshotJson.uuid(o, "restoreId");
    b.inventory = readItems(SnapshotJson.array(o, "inventory"));
    b.armor = readItems(SnapshotJson.array(o, "armor"));
    b.heldSlot = SnapshotJson.smallInteger(o, "heldSlot");
    b.hp = SnapshotJson.number(o, "hp");
    b.maxHp = SnapshotJson.number(o, "maxHp");
    b.food = SnapshotJson.smallInteger(o, "food");
    b.saturation = SnapshotJson.number(o, "saturation");
    b.exp = SnapshotJson.number(o, "exp");
    b.level = SnapshotJson.smallInteger(o, "level");
    b.totalExp = SnapshotJson.smallInteger(o, "totalExp");
    b.fireTicks = SnapshotJson.smallInteger(o, "fireTicks");
    b.fallDistance = SnapshotJson.number(o, "fallDistance");
    b.absorption = SnapshotJson.number(o, "absorption");
    b.gamemode = GameMode.valueOf(SnapshotJson.text(o, "gamemode"));
    b.allowFlight = SnapshotJson.bool(o, "allowFlight");
    b.flying = SnapshotJson.bool(o, "flying");
    b.flySpeed = SnapshotJson.number(o, "flySpeed");
    b.walkSpeed = SnapshotJson.number(o, "walkSpeed");
    b.location = Pose.fromJson(SnapshotJson.object(o, "location"));
    b.attributes = BinarySnapshot.fromJson(SnapshotJson.object(o, "attributes"));
    b.scoreboard = SnapshotJson.object(o, "scoreboard");
    for (JsonElement p : SnapshotJson.array(o, "potions"))
      b.potions.add(Potion.fromJson(p.getAsJsonObject()));
    for (JsonElement id : SnapshotJson.array(o, "hiddenByPlugin")) {
      Checks.require(
          id.isJsonPrimitive() && id.getAsJsonPrimitive().isString(), "Invalid hidden UUID");
      UUID parsed = UUID.fromString(id.getAsString());
      Checks.require(
          parsed.toString().equals(id.getAsString()) && b.hiddenByPlugin.add(parsed),
          "Invalid/duplicate hidden UUID");
    }
    return b.build();
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.tirededmaxer.zombies.core.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** Fixed native data packets only. No Entity/World/Player is created by this factory. */
public final class LegacyPacketFactory {
  private static final Map<String, Field> FIELDS = new HashMap<>();

  private LegacyPacketFactory() {}

  /** Fixed 1.8 has no hand byte in MC|BOpen; empty storage is reusable and reference-free. */
  public static PacketPlayOutCustomPayload openBook() {
    return new PacketPlayOutCustomPayload(
        "MC|BOpen", new PacketDataSerializer(io.netty.buffer.Unpooled.EMPTY_BUFFER));
  }

  public static PacketPlayOutSetSlot bookSlot(ItemStack book) {
    return new PacketPlayOutSetSlot(0, 36, book == null ? null : book.cloneItemStack());
  }

  private static void set(Object packet, String name, Class<?> type, Object value) {
    String key = packet.getClass().getName() + "/" + name;
    Field field;
    synchronized (FIELDS) {
      field = FIELDS.get(key);
      if (field == null) {
        try {
          field = packet.getClass().getDeclaredField(name);
          Checks.require(
              field.getType() == type && !Modifier.isStatic(field.getModifiers()),
              "Native packet field mismatch " + key);
          field.setAccessible(true);
          FIELDS.put(key, field);
        } catch (ReflectiveOperationException e) {
          throw new IllegalStateException("Native packet binding " + key, e);
        }
      }
    }
    Checks.require(field.getType() == type, "Inconsistent native packet field binding");
    try {
      field.set(packet, value);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException("Native packet write " + key, e);
    }
  }

  private static void entity(int id) {
    Checks.require(id >= 0, "Invalid native entity ID");
  }

  private static void text(String value, int maxCharacters) {
    Objects.requireNonNull(value);
    Checks.require(
        value.length() <= maxCharacters && value.getBytes(StandardCharsets.UTF_8).length <= 32767,
        "Native string limit");
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (Character.isHighSurrogate(c)) {
        Checks.require(
            i + 1 < value.length() && Character.isLowSurrogate(value.charAt(++i)),
            "Unpaired UTF16 surrogate");
      } else Checks.require(!Character.isLowSurrogate(c), "Unpaired UTF16 surrogate");
    }
  }

  public static int entityCoordinate(double value) {
    Checks.finite(value, "entity coordinate");
    double scaled = Math.floor(value * 32);
    Checks.require(
        scaled >= Integer.MIN_VALUE && scaled <= Integer.MAX_VALUE, "Entity coordinate overflow");
    return (int) scaled;
  }

  public static int soundCoordinate(double value) {
    Checks.finite(value, "sound coordinate");
    double scaled = value * 8;
    Checks.require(
        scaled >= Integer.MIN_VALUE && scaled <= Integer.MAX_VALUE, "Sound coordinate overflow");
    return (int) scaled;
  }

  public static byte angle(double value) {
    Checks.finite(value, "angle");
    double normalized = value % 360;
    return (byte) (int) (normalized * 256 / 360);
  }

  private static byte pitch(double value) {
    Checks.finite(value, "pitch");
    Checks.require(value >= -90 && value <= 90, "Pitch outside player range");
    return angle(value);
  }

  private static float coordinateFloat(double value) {
    Checks.finite(value, "particle coordinate");
    float result = (float) value;
    Checks.require(Float.isFinite(result), "Particle coordinate float overflow");
    return result;
  }

  private static int velocity(double value) {
    Checks.finite(value, "velocity");
    return (int) (Math.max(-3.9, Math.min(3.9, value)) * 8000);
  }

  public static IChatBaseComponent component(String literal) {
    text(literal, 32767);
    IChatBaseComponent result = new ChatComponentText(literal);
    // Escaping can expand a valid literal beyond the actual wire string limit.
    text(IChatBaseComponent.ChatSerializer.a(result), 32767);
    return result;
  }

  public enum ProjectileType {
    ITEM(2),
    ARROW(60),
    FIREBALL(63),
    SMALL_FIREBALL(64),
    WITHER_SKULL(66),
    COAL_BLOCK(70,173),
    POTION_POISON(73,32660),
    POTION_HARM(73,32732),
    POTION_WEAKNESS(73,32696);
    final int wire, data;

    ProjectileType(int wire) {
      this(wire,1);
    }

    ProjectileType(int wire,int data) {
      this.wire = wire;
      this.data=data;
    }
  }

  /** Packet-only object spawn: no server projectile or second damage source is created. */
  public static PacketPlayOutSpawnEntity projectile(
      int id, ProjectileType type, Vec3 at, double yaw, double pitch, Vec3 motion) {
    entity(id);
    Objects.requireNonNull(type);
    int vx = velocity(motion.x), vy = velocity(motion.y), vz = velocity(motion.z);
    // Fireball constructors normalize this direction: three zeros produce NaN on the client.
    if (type != ProjectileType.ARROW && type!=ProjectileType.COAL_BLOCK && type!=ProjectileType.ITEM && vx == 0 && vy == 0 && vz == 0) vz = 1;
    PacketPlayOutSpawnEntity packet = new PacketPlayOutSpawnEntity();
    set(packet, "a", int.class, id);
    set(packet, "b", int.class, entityCoordinate(at.x));
    set(packet, "c", int.class, entityCoordinate(at.y));
    set(packet, "d", int.class, entityCoordinate(at.z));
    set(packet, "e", int.class, vx);
    set(packet, "f", int.class, vy);
    set(packet, "g", int.class, vz);
    set(packet, "h", int.class, (int) pitch(pitch));
    set(packet, "i", int.class, (int) angle(yaw));
    set(packet, "j", int.class, type.wire);
    set(packet, "k", int.class, type.data);
    return packet;
  }

  public static PacketPlayOutEntityVelocity motion(int id, Vec3 velocity) {
    entity(id);
    Checks.finite(velocity.x, "motion x");
    Checks.finite(velocity.y, "motion y");
    Checks.finite(velocity.z, "motion z");
    return new PacketPlayOutEntityVelocity(id, velocity.x, velocity.y, velocity.z);
  }

  /** Dropped-item object2 uses watcher slot10/ItemStack; no live item/pickup exists. */
  public static PacketPlayOutEntityMetadata itemMetadata(int id,ItemStack item) {
    entity(id);Checks.require(item!=null && item.getItem()!=null && item.count>0,"Missing projectile item");
    DataWatcher watcher=new DataWatcher(null);watcher.a(10,item.cloneItemStack());
    return new PacketPlayOutEntityMetadata(id,watcher,true);
  }

  public static PacketPlayOutChat chat(String literal, int position) {
    Checks.require(position >= 0 && position <= 2, "Invalid 1.8 chat channel");
    return new PacketPlayOutChat(component(literal), (byte) position);
  }

  public static List<Packet<?>> title(
      String title, String subtitle, int fadeIn, int stay, int fadeOut) {
    Checks.require(fadeIn >= 0 && stay >= 0 && fadeOut >= 0, "Negative title time");
    List<Packet<?>> result =
        Arrays.asList(
            new PacketPlayOutTitle(fadeIn, stay, fadeOut),
            new PacketPlayOutTitle(
                PacketPlayOutTitle.EnumTitleAction.SUBTITLE, component(subtitle)),
            new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TITLE, component(title)));
    return Collections.unmodifiableList(result);
  }

  public static PacketPlayOutTitle clearTitle(boolean reset) {
    return new PacketPlayOutTitle(
        reset ? PacketPlayOutTitle.EnumTitleAction.RESET : PacketPlayOutTitle.EnumTitleAction.CLEAR,
        null);
  }

  public static PacketPlayOutEntityTeleport teleport(
      int id, Vec3 at, double yaw, double pitch, boolean onGround) {
    entity(id);
    return new PacketPlayOutEntityTeleport(
        id,
        entityCoordinate(at.x),
        entityCoordinate(at.y),
        entityCoordinate(at.z),
        angle(yaw),
        pitch(pitch),
        onGround);
  }

  public static PacketPlayOutEntityHeadRotation headRotation(int id, double yaw) {
    entity(id);
    PacketPlayOutEntityHeadRotation p = new PacketPlayOutEntityHeadRotation();
    set(p, "a", int.class, id);
    set(p, "b", byte.class, angle(yaw));
    return p;
  }

  public static PacketPlayOutBed bed(int id, BlockPos at) {
    entity(id);
    PacketPlayOutBed p = new PacketPlayOutBed();
    set(p, "a", int.class, id);
    set(p, "b", BlockPosition.class, new BlockPosition(at.x, at.y, at.z));
    return p;
  }

  public static PacketPlayOutEntityEquipment equipment(int id, int slot, ItemStack item) {
    entity(id);
    Checks.require(slot >= 0 && slot <= 4, "Invalid 1.8 single equipment slot");
    return new PacketPlayOutEntityEquipment(id, slot, item == null ? null : item.cloneItemStack());
  }

  public static PacketPlayOutEntityDestroy destroy(int... ids) {
    Checks.require(ids != null && ids.length > 0 && ids.length <= 4096, "Invalid destroy batch");
    Set<Integer> distinct = new HashSet<>();
    for (int id : ids) {
      entity(id);
      Checks.require(distinct.add(id), "Repeated destroy ID");
    }
    return new PacketPlayOutEntityDestroy(ids.clone());
  }

  public static PacketPlayOutEntityMetadata metadata(int id, Metadata watcher) {
    entity(id);
    Objects.requireNonNull(watcher);
    return new PacketPlayOutEntityMetadata(id, watcher.copyWatcher(), true);
  }

  public enum Role {
    PLAYER,
    ARMOR_STAND,
    ZOMBIE,
    GUARDIAN,
    WITHER
  }

  public static final class Metadata {
    private final Role role;
    private final SortedMap<Integer, Object> values;

    private Metadata(Role role, SortedMap<Integer, Object> values) {
      this.role = role;
      this.values = Collections.unmodifiableSortedMap(new TreeMap<>(values));
    }

    private DataWatcher copyWatcher() {
      DataWatcher result = new DataWatcher(null);
      for (Map.Entry<Integer, Object> entry : values.entrySet()) {
        Object value = entry.getValue();
        if (value instanceof Vector3f) {
          Vector3f vector = (Vector3f) value;
          value = new Vector3f(vector.getX(), vector.getY(), vector.getZ());
        }
        result.a(entry.getKey(), value);
      }
      return result;
    }
  }

  public static Metadata watcher(Role role, Map<Integer, Object> entries) {
    Objects.requireNonNull(role);
    Objects.requireNonNull(entries);
    SortedMap<Integer, Class<?>> types = new TreeMap<>();
    types.put(0, Byte.class);
    types.put(1, Short.class);
    types.put(2, String.class);
    types.put(3, Byte.class);
    types.put(4, Byte.class);
    types.put(6, Float.class);
    types.put(7, Integer.class);
    types.put(8, Byte.class);
    types.put(9, Byte.class);
    if (role == Role.PLAYER) {
      types.put(10, Byte.class);
      types.put(16, Byte.class);
      types.put(17, Float.class);
      types.put(18, Integer.class);
    }
    if (role == Role.ARMOR_STAND) {
      types.put(10, Byte.class);
      for (int i = 11; i <= 16; i++) types.put(i, Vector3f.class);
    }
    if (role == Role.ZOMBIE) for (int i = 12; i <= 15; i++) types.put(i, Byte.class);
    if (role == Role.GUARDIAN) {
      types.put(16, Integer.class);
      types.put(17, Integer.class);
    }
    if (role == Role.WITHER) for (int i = 17; i <= 20; i++) types.put(i, Integer.class);
    SortedMap<Integer, Object> snapshot = new TreeMap<>();
    for (Map.Entry<Integer, Object> e : new TreeMap<>(entries).entrySet()) {
      Checks.require(
          e.getValue() != null && types.get(e.getKey()) == e.getValue().getClass(),
          "Wrong 1.8 metadata index/type for " + role + "/" + e.getKey());
      if (e.getValue() instanceof Float) Checks.finite((Float) e.getValue(), "metadata float");
      if (e.getValue() instanceof String) text((String) e.getValue(), 32767);
      Object value = e.getValue();
      if (value instanceof Vector3f) {
        Vector3f v = (Vector3f) value;
        Checks.finite(v.getX(), "metadata rotation X");
        Checks.finite(v.getY(), "metadata rotation Y");
        Checks.finite(v.getZ(), "metadata rotation Z");
        value = new Vector3f(v.getX(), v.getY(), v.getZ());
      }
      snapshot.put(e.getKey(), value);
    }
    return new Metadata(role, snapshot);
  }

  public static Metadata hologram(String name) {
    text(name, 32767);
    Map<Integer, Object> values = new TreeMap<>();
    values.put(0, (byte) 0x20);
    values.put(2, name);
    values.put(3, (byte) 1);
    values.put(4, (byte) 1);
    values.put(10, (byte) 0x1A);
    return watcher(Role.ARMOR_STAND, values);
  }

  public static PacketPlayOutSpawnEntityLiving living(
      int id,
      Role role,
      Vec3 at,
      double yaw,
      double pitch,
      double headYaw,
      Vec3 initialVelocity,
      Metadata metadata) {
    entity(id);
    Objects.requireNonNull(role);
    Checks.require(role != Role.PLAYER, "Player uses NAMED_ENTITY_SPAWN");
    Checks.require(Objects.requireNonNull(metadata).role == role, "Wrong living metadata role");
    PacketPlayOutSpawnEntityLiving p = new PacketPlayOutSpawnEntityLiving();
    set(p, "a", int.class, id);
    set(
        p,
        "b",
        int.class,
        role == Role.ARMOR_STAND ? 30 : role == Role.ZOMBIE ? 54 : role == Role.WITHER ? 64 : 68);
    set(p, "c", int.class, entityCoordinate(at.x));
    set(p, "d", int.class, entityCoordinate(at.y));
    set(p, "e", int.class, entityCoordinate(at.z));
    set(p, "f", int.class, velocity(initialVelocity.x));
    set(p, "g", int.class, velocity(initialVelocity.y));
    set(p, "h", int.class, velocity(initialVelocity.z));
    set(p, "i", byte.class, angle(yaw));
    set(p, "j", byte.class, pitch(pitch));
    set(p, "k", byte.class, angle(headYaw));
    set(p, "l", DataWatcher.class, metadata.copyWatcher());
    return p;
  }

  public static PacketPlayOutNamedEntitySpawn player(
      int id, UUID fake, Vec3 at, double yaw, double pitch, int heldItemId, Metadata metadata) {
    entity(id);
    Checks.require(heldItemId >= 0 && heldItemId <= 32767, "Invalid held item ID");
    Checks.require(
        Objects.requireNonNull(metadata).role == Role.PLAYER, "Wrong player metadata role");
    PacketPlayOutNamedEntitySpawn p = new PacketPlayOutNamedEntitySpawn();
    set(p, "a", int.class, id);
    set(p, "b", UUID.class, Objects.requireNonNull(fake));
    set(p, "c", int.class, entityCoordinate(at.x));
    set(p, "d", int.class, entityCoordinate(at.y));
    set(p, "e", int.class, entityCoordinate(at.z));
    set(p, "f", byte.class, angle(yaw));
    set(p, "g", byte.class, pitch(pitch));
    set(p, "h", int.class, heldItemId);
    set(p, "i", DataWatcher.class, metadata.copyWatcher());
    return p;
  }

  /**
   * Vanilla 1.8 listener mix without a resource pack. Its client clamps source gain to one,
   * then applies linear attenuation over 16 * packetVolume. A distant vertical source keeps
   * azimuth changes negligible; choose that range so attenuation restores the requested gain.
   * This is a perceptual mix, not a new protocol flag. One packet per recipient, no replay loop.
   */
  public static PacketPlayOutNamedSoundEffect listenerSound(
      String registry, Vec3 ears, float volume, float pitch) {
    Checks.finite(volume, "listener sound volume");
    Checks.require(volume >= 0, "Negative listener sound volume");
    if (volume == 0) return sound(registry, ears, 0, pitch);
    double height = 1_000_000D;
    // Exact binary ceiling avoids an infinite range at unity; loss is below 0.009 dB.
    double gain = Math.min(volume, 1D - 1D / 1024D);
    float packetVolume = (float) (height / (16D * (1D - gain)));
    return sound(registry, ears.add(new Vec3(0, height, 0)), packetVolume, pitch);
  }

  public static PacketPlayOutNamedSoundEffect sound(
      String registry, Vec3 at, float volume, float pitch) {
    text(registry, 256);
    Checks.require(!registry.isEmpty(), "Empty sound registry name");
    Checks.finite(volume, "sound volume");
    Checks.finite(pitch, "sound pitch");
    Checks.require(
        volume >= 0 && pitch >= 0 && (int) (pitch * 63) <= 255, "Sound volume/pitch range");
    soundCoordinate(at.x);
    soundCoordinate(at.y);
    soundCoordinate(at.z);
    return new PacketPlayOutNamedSoundEffect(registry, at.x, at.y, at.z, volume, pitch);
  }

  /** Status2 lets the vanilla client play the mob's own hurt sound as well as its red flash. */
  public static PacketPlayOutEntityStatus hurtStatus(int id) {
    Checks.require(id >= 0, "Invalid hurt entity ID");
    PacketPlayOutEntityStatus packet = new PacketPlayOutEntityStatus();
    set(packet, "a", int.class, id);
    set(packet, "b", byte.class, (byte) 2);
    return packet;
  }

  public static PacketPlayOutAnimation hurtAnimation(int id) {
    Checks.require(id >= 0, "Invalid hurt entity ID");
    PacketPlayOutAnimation packet = new PacketPlayOutAnimation();
    set(packet, "a", int.class, id);
    set(packet, "b", int.class, 1);
    return packet;
  }

  public static PacketPlayOutWorldParticles particles(
      EnumParticle type,
      boolean longDistance,
      Vec3 at,
      Vec3 offset,
      float speed,
      int count,
      int... data) {
    Objects.requireNonNull(type);
    Objects.requireNonNull(data);
    Checks.finite(speed, "particle speed");
    Checks.require(
        count >= 0 && count <= 160 && speed >= 0 && data.length == type.d(),
        "Invalid particle payload");
    return new PacketPlayOutWorldParticles(
        type,
        longDistance,
        coordinateFloat(at.x),
        coordinateFloat(at.y),
        coordinateFloat(at.z),
        coordinateFloat(offset.x),
        coordinateFloat(offset.y),
        coordinateFloat(offset.z),
        speed,
        count,
        data.clone());
  }

  public static PacketPlayOutBlockChange block(BlockPos at, IBlockData liveOrVirtual) {
    PacketPlayOutBlockChange p = new PacketPlayOutBlockChange();
    set(p, "a", BlockPosition.class, new BlockPosition(at.x, at.y, at.z));
    p.block = Objects.requireNonNull(liveOrVirtual);
    return p;
  }

  /** Snapshot existing skin properties; never performs a network lookup or creates a player. */
  public static final class PlayerInfo {
    private final GameProfile profile;
    private final WorldSettings.EnumGamemode mode;
    private final int latency;
    private final IChatBaseComponent display;

    public PlayerInfo(
        GameProfile source, WorldSettings.EnumGamemode mode, int latency, String display) {
      this(source, mode, latency, display == null ? null : component(display), true);
    }

    private PlayerInfo(
        GameProfile source,
        WorldSettings.EnumGamemode mode,
        int latency,
        IChatBaseComponent display,
        boolean nativeComponent) {
      Objects.requireNonNull(source);
      profile = new GameProfile(Objects.requireNonNull(source.getId()), source.getName());
      if (source.getName() != null) text(source.getName(), 16);
      for (Property property : source.getProperties().values()) {
        text(property.getName(), 32767);
        text(property.getValue(), 32767);
        if (property.hasSignature()) text(property.getSignature(), 32767);
        profile
            .getProperties()
            .put(
                property.getName(),
                property.hasSignature()
                    ? new Property(property.getName(), property.getValue(), property.getSignature())
                    : new Property(property.getName(), property.getValue()));
      }
      Checks.require(latency >= 0, "Negative player latency");
      this.mode = mode;
      this.latency = latency;
      if (display == null) this.display = null;
      else {
        String json = IChatBaseComponent.ChatSerializer.a(display);
        Checks.require(
            json.length() <= 32767
                && json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 32767,
            "Native player display exceeds component budget");
        this.display = IChatBaseComponent.ChatSerializer.a(json);
      }
    }

    public static PlayerInfo nativeDisplay(
        GameProfile source,
        WorldSettings.EnumGamemode mode,
        int latency,
        IChatBaseComponent display) {
      return new PlayerInfo(source, mode, latency, display, true);
    }
  }

  public static PacketPlayOutPlayerInfo playerInfo(
      PacketPlayOutPlayerInfo.EnumPlayerInfoAction action, List<PlayerInfo> entries) {
    Objects.requireNonNull(action);
    Checks.require(entries != null && !entries.isEmpty(), "Empty player info batch");
    PacketPlayOutPlayerInfo packet = new PacketPlayOutPlayerInfo(action, new EntityPlayer[0]);
    List<PacketPlayOutPlayerInfo.PlayerInfoData> data = new ArrayList<>();
    Set<UUID> distinct = new HashSet<>();
    for (PlayerInfo entry : entries) {
      Objects.requireNonNull(entry);
      Checks.require(distinct.add(entry.profile.getId()), "Repeated player info UUID");
      if (action == PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER) {
        Checks.require(
            entry.profile.getName() != null && !entry.profile.getName().isEmpty(),
            "ADD_PLAYER needs a profile name");
      }
      if (action == PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER
          || action == PacketPlayOutPlayerInfo.EnumPlayerInfoAction.UPDATE_GAME_MODE) {
        Checks.require(
            entry.mode != null && entry.mode.getId() >= 0 && entry.mode.getId() <= 3,
            "Player info needs a valid game mode");
      }
      // Each returned packet gets its own mutable native profile/component objects.
      PlayerInfo copy =
          PlayerInfo.nativeDisplay(entry.profile, entry.mode, entry.latency, entry.display);
      data.add(packet.new PlayerInfoData(copy.profile, copy.latency, copy.mode, copy.display));
    }
    try {
      Field list = PacketPlayOutPlayerInfo.class.getDeclaredField("b");
      Checks.require(
          list.getType() == List.class && !Modifier.isStatic(list.getModifiers()),
          "Native player info list mismatch");
      list.setAccessible(true);
      @SuppressWarnings("unchecked")
      List<PacketPlayOutPlayerInfo.PlayerInfoData> target =
          (List<PacketPlayOutPlayerInfo.PlayerInfoData>) list.get(packet);
      target.addAll(data); // Preserve native final list; do not reflectively replace it.
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Native player info list binding", e);
    }
    return packet;
  }

  /** Captured border data, independent of a native World or ticking WorldBorder instance. */
  public static final class Border {
    public final double x, z, currentSize, targetSize;
    public final long lerpMillis;
    public final int portalBoundary, warningDistance, warningTime;

    public Border(
        double x,
        double z,
        double currentSize,
        double targetSize,
        long lerpMillis,
        int portalBoundary,
        int warningDistance,
        int warningTime) {
      Checks.finite(x, "border x");
      Checks.finite(z, "border z");
      Checks.finite(currentSize, "border current size");
      Checks.finite(targetSize, "border target size");
      Checks.require(
          currentSize >= 0
              && targetSize >= 0
              && lerpMillis >= 0
              && portalBoundary >= 0
              && warningDistance >= 0
              && warningTime >= 0,
          "Invalid border data");
      this.x = x;
      this.z = z;
      this.currentSize = currentSize;
      this.targetSize = targetSize;
      this.lerpMillis = lerpMillis;
      this.portalBoundary = portalBoundary;
      this.warningDistance = warningDistance;
      this.warningTime = warningTime;
    }
  }

  public static PacketPlayOutWorldBorder border(
      PacketPlayOutWorldBorder.EnumWorldBorderAction action, Border border) {
    Objects.requireNonNull(action);
    Objects.requireNonNull(border);
    PacketPlayOutWorldBorder packet = new PacketPlayOutWorldBorder();
    set(packet, "a", PacketPlayOutWorldBorder.EnumWorldBorderAction.class, action);
    set(packet, "b", int.class, border.portalBoundary);
    set(packet, "c", double.class, border.x);
    set(packet, "d", double.class, border.z);
    set(packet, "e", double.class, border.targetSize);
    set(packet, "f", double.class, border.currentSize);
    set(packet, "g", long.class, border.lerpMillis);
    set(packet, "h", int.class, border.warningTime);
    set(packet, "i", int.class, border.warningDistance);
    return packet;
  }

  private static void identifier(String value, int length) {
    text(value, length);
    Checks.require(!value.isEmpty(), "Empty native scoreboard identifier");
  }

  public static PacketPlayOutScoreboardObjective objective(
      String name,
      int mode,
      String display,
      IScoreboardCriteria.EnumScoreboardHealthDisplay render) {
    identifier(name, 16);
    Checks.require(mode >= 0 && mode <= 2, "Invalid objective mode");
    if (mode != 1) {
      text(display, 32);
      Objects.requireNonNull(render);
    }
    PacketPlayOutScoreboardObjective packet = new PacketPlayOutScoreboardObjective();
    set(packet, "a", String.class, name);
    set(packet, "d", int.class, mode);
    if (mode != 1) {
      set(packet, "b", String.class, display);
      set(packet, "c", IScoreboardCriteria.EnumScoreboardHealthDisplay.class, render);
    }
    return packet;
  }

  public static PacketPlayOutScoreboardDisplayObjective displayObjective(int slot, String name) {
    Checks.require(slot >= 0 && slot <= 18, "Invalid scoreboard display slot");
    text(name, 16); // Empty name explicitly clears this slot.
    PacketPlayOutScoreboardDisplayObjective packet = new PacketPlayOutScoreboardDisplayObjective();
    set(packet, "a", int.class, slot);
    set(packet, "b", String.class, name);
    return packet;
  }

  public static PacketPlayOutScoreboardScore score(
      String entry,
      String objective,
      int value,
      PacketPlayOutScoreboardScore.EnumScoreboardAction action) {
    identifier(entry, 40);
    text(objective, 16);
    Objects.requireNonNull(action);
    if (action == PacketPlayOutScoreboardScore.EnumScoreboardAction.CHANGE)
      identifier(objective, 16);
    PacketPlayOutScoreboardScore packet = new PacketPlayOutScoreboardScore();
    set(packet, "a", String.class, entry);
    set(packet, "b", String.class, objective);
    set(packet, "c", int.class, value);
    set(packet, "d", PacketPlayOutScoreboardScore.EnumScoreboardAction.class, action);
    return packet;
  }

  public static PacketPlayOutScoreboardTeam team(
      String name,
      int mode,
      String display,
      String prefix,
      String suffix,
      ScoreboardTeamBase.EnumNameTagVisibility visibility,
      int color,
      int flags,
      Collection<String> members) {
    identifier(name, 16);
    Checks.require(mode >= 0 && mode <= 4, "Invalid team mode");
    boolean properties = mode == 0 || mode == 2;
    boolean membership = mode == 0 || mode == 3 || mode == 4;
    if (properties) {
      text(display, 32);
      text(prefix, 16);
      text(suffix, 16);
      Objects.requireNonNull(visibility);
      Checks.require(
          color >= -1 && color <= 15 && flags >= 0 && flags <= 3,
          "Invalid legacy team color/options");
    }
    List<String> copy = new ArrayList<>();
    if (membership) {
      Objects.requireNonNull(members);
      Set<String> distinct = new HashSet<>();
      for (String entry : members) {
        identifier(entry, 40);
        Checks.require(distinct.add(entry), "Repeated team member");
        copy.add(entry);
      }
      Checks.require(mode == 0 || !copy.isEmpty(), "Empty team join/leave");
    }
    PacketPlayOutScoreboardTeam packet = new PacketPlayOutScoreboardTeam();
    set(packet, "a", String.class, name);
    set(packet, "h", int.class, mode);
    if (properties) {
      set(packet, "b", String.class, display);
      set(packet, "c", String.class, prefix);
      set(packet, "d", String.class, suffix);
      set(packet, "e", String.class, visibility.e);
      set(packet, "f", int.class, color);
      set(packet, "i", int.class, flags);
    }
    if (membership) set(packet, "g", Collection.class, copy);
    return packet;
  }
}

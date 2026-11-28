package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.tirededmaxer.zombies.core.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** Frozen player skin, pose and full equipment. No player/entity creation or account lookup. */
public final class LegacyCorpseView {
  public final UUID player;
  public final long downGeneration;
  public final Vec3 feet, body;
  public final double yaw, pitch;
  public final VirtualBedLayout bed;
  private final List<Property> textures;
  private final List<ItemStack> equipment;
  private final byte skinParts;

  /** Native single-slot order: hand, boots, leggings, chestplate, helmet. */
  public LegacyCorpseView(
      GameProfile profile,
      long downGeneration,
      Vec3 feet,
      double yaw,
      double pitch,
      byte skinParts,
      List<ItemStack> equipment) {
    player = Objects.requireNonNull(Objects.requireNonNull(profile).getId());
    Checks.require(
        downGeneration >= 0 && equipment != null && equipment.size() == 5,
        "Invalid corpse capture");
    Checks.finite(yaw, "corpse yaw");
    Checks.finite(pitch, "corpse pitch");
    Checks.require(pitch >= -90 && pitch <= 90, "Corpse pitch range");
    this.downGeneration = downGeneration;
    this.feet = Objects.requireNonNull(feet);
    this.yaw = yaw;
    this.pitch = pitch;
    this.skinParts = skinParts;
    body = feet.add(new Vec3(0, .05, 0));
    bed = new VirtualBedLayout(feet, yaw);
    List<Property> copied = new ArrayList<>();
    for (Property property : profile.getProperties().get("textures"))
      copied.add(
          property.hasSignature()
              ? new Property("textures", property.getValue(), property.getSignature())
              : new Property("textures", property.getValue()));
    textures = Collections.unmodifiableList(copied);
    List<ItemStack> items = new ArrayList<>();
    for (ItemStack item : equipment) items.add(item == null ? null : item.cloneItemStack());
    this.equipment = Collections.unmodifiableList(items);
  }

  public UUID fakeUuid(ClientChunkTracker.Ticket ticket) {
    String key =
        ticket.frame.match
            + "/"
            + ticket.frame.viewer
            + "/"
            + ticket.epoch
            + "/"
            + player
            + "/"
            + downGeneration
            + "/corpse";
    UUID fake = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    // 1.8.9 DefaultPlayerSkin selects Steve/Alex and arm width by UUID.hashCode() parity.
    // Preserve that fallback too, including offline players and a failed texture download.
    if (((fake.hashCode() ^ player.hashCode()) & 1) != 0)
      fake = new UUID(fake.getMostSignificantBits(), fake.getLeastSignificantBits() ^ 1);
    Checks.require(!fake.equals(player), "Corpse UUID collides with real player");
    return fake;
  }

  public GameProfile profile(ClientChunkTracker.Ticket ticket) {
    UUID fake = fakeUuid(ticket);
    GameProfile result =
        new GameProfile(fake, "_z" + fake.toString().replace("-", "").substring(0, 14));
    for (Property property : textures)
      result
          .getProperties()
          .put(
              "textures",
              property.hasSignature()
                  ? new Property("textures", property.getValue(), property.getSignature())
                  : new Property("textures", property.getValue()));
    return result;
  }

  public LegacyPacketFactory.PlayerInfo info(ClientChunkTracker.Ticket ticket) {
    return new LegacyPacketFactory.PlayerInfo(
        profile(ticket), WorldSettings.EnumGamemode.ADVENTURE, 0, null);
  }

  public LegacyPacketFactory.Metadata metadata() {
    Map<Integer, Object> values = new TreeMap<>();
    values.put(0, (byte) 0);
    values.put(1, (short) 300);
    values.put(2, "");
    values.put(3, (byte) 0);
    values.put(4, (byte) 1);
    values.put(6, 20F);
    values.put(7, 0);
    values.put(8, (byte) 0);
    values.put(9, (byte) 0);
    values.put(10, skinParts);
    values.put(16, (byte) 0);
    values.put(17, 0F);
    values.put(18, 0);
    return LegacyPacketFactory.watcher(LegacyPacketFactory.Role.PLAYER, values);
  }

  public ItemStack equipment(int slot) {
    Checks.require(slot >= 0 && slot < 5, "Corpse equipment slot");
    ItemStack item = equipment.get(slot);
    return item == null ? null : item.cloneItemStack();
  }

  /** Same down generation has exactly one capture, even after range culling and reconstruction. */
  public boolean sameCapture(LegacyCorpseView other) {
    if (other == null
        || !player.equals(other.player)
        || downGeneration != other.downGeneration
        || !feet.equals(other.feet)
        || Double.compare(yaw, other.yaw) != 0
        || Double.compare(pitch, other.pitch) != 0
        || skinParts != other.skinParts
        || textures.size() != other.textures.size()) return false;
    for (int i = 0; i < textures.size(); i++) {
      Property a = textures.get(i), b = other.textures.get(i);
      if (!a.getValue().equals(b.getValue()) || !Objects.equals(a.getSignature(), b.getSignature()))
        return false;
    }
    for (int i = 0; i < 5; i++)
      if (!ItemStack.matches(equipment.get(i), other.equipment.get(i))) return false;
    return true;
  }
}

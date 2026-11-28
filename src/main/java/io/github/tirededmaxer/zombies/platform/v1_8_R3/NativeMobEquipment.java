package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.definition.MobAppearance;
import net.minecraft.server.v1_8_R3.*;

/** Native item data only. Creating equipment does not fetch skins or require a world. */
public final class NativeMobEquipment {
  private NativeMobEquipment() {}

  public static NBTTagCompound compound(MobAppearance.Item item) {
    if (item == null) throw new IllegalArgumentException("Missing mob equipment definition");
    NBTTagCompound root = new NBTTagCompound();
    root.setString("id", item.material.nativeId);
    root.setByte("Count", (byte) 1);
    root.setShort("Damage", (short) item.data);
    NBTTagCompound tag = new NBTTagCompound();
    tag.set(
        "AttributeModifiers", new NBTTagList()); // Cosmetic equipment cannot change native combat.
    tag.setBoolean("Unbreakable", true);
    tag.setInt("HideFlags", 63);
    if (item.color != null) {
      NBTTagCompound display = new NBTTagCompound();
      display.setInt("color", item.color);
      tag.set("display", display);
    }
    if (item.texture != null) {
      NBTTagCompound owner = new NBTTagCompound();
      owner.setString("Id", item.texture.uuid.toString());
      owner.setString("Name", item.texture.name);
      NBTTagCompound property = new NBTTagCompound();
      property.setString("Value", item.texture.value);
      if (item.texture.signature != null) property.setString("Signature", item.texture.signature);
      NBTTagList list = new NBTTagList();
      list.add(property);
      NBTTagCompound properties = new NBTTagCompound();
      properties.set("textures", list);
      owner.set("Properties", properties);
      tag.set("SkullOwner", owner);
    }
    root.set("tag", tag);
    return root;
  }

  /** Main-thread factory calls this only after the server's item registry has initialized. */
  public static ItemStack stack(MobAppearance.Item item) {
    if (!org.bukkit.Bukkit.isPrimaryThread())
      throw new IllegalStateException("Native mob ItemStack construction off main thread");
    ItemStack result = ItemStack.createStack(compound(item));
    if (result == null || Item.getId(result.getItem()) != item.material.legacyId)
      throw new IllegalStateException("Native item registry mismatch: " + item.material.nativeId);
    return result;
  }
}

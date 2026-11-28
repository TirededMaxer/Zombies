package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.presentation.ItemView;
import java.util.Map;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;

/** Full native cosmetic NBT; pure compound generation is independent of initialized registries. */
public final class NativeUiItems {
  private NativeUiItems() {}

  public static NBTTagCompound compound(ItemView item) {
    if (item == null) throw new IllegalArgumentException("Missing UI item");
    NBTTagCompound root = new NBTTagCompound();
    root.setString("id", item.material.nativeId);
    root.setByte("Count", (byte) item.amount);
    root.setShort("Damage", (short) item.data);
    NBTTagCompound tag = new NBTTagCompound(), display = new NBTTagCompound();
    if (!item.name.isEmpty()) display.setString("Name", item.name);
    if (!item.lore.isEmpty()) {
      NBTTagList lore = new NBTTagList();
      for (String line : item.lore) lore.add(new NBTTagString(line));
      display.set("Lore", lore);
    }
    if (!display.isEmpty()) tag.set("display", display);
    tag.setBoolean("Unbreakable", item.unbreakable);
    tag.setInt("HideFlags", item.hideFlags);
    tag.set("AttributeModifiers", new NBTTagList());
    if (!item.enchantments.isEmpty()) {
      NBTTagList enchants = new NBTTagList();
      for (Map.Entry<UiContent.Enchantment, Integer> e : item.enchantments.entrySet()) {
        NBTTagCompound enchant = new NBTTagCompound();
        enchant.setShort("id", (short) e.getKey().legacyId);
        enchant.setShort("lvl", e.getValue().shortValue());
        enchants.add(enchant);
      }
      tag.set("ench", enchants);
    }
    tag.setString("zombies.match", item.identity.match.toString());
    tag.setLong("zombies.generation", item.identity.generation);
    tag.setString("zombies.owner", item.identity.owner.toString());
    tag.setString("zombies.kind", item.identity.kind.name());
    tag.setString("zombies.instance", item.identity.instance.toString());
    if (item.weapon != null) {
      tag.setString("zombies.weapon", item.weapon);
      tag.setInt("zombies.level", item.level);
    }
    if (item.skill != null) tag.setString("zombies.skill",item.skill);
    if (item.skin != null) {
      NBTTagCompound owner = new NBTTagCompound();
      owner.setString("Id", item.skin.id.toString());
      owner.setString("Name", item.skin.name);
      if (!item.skin.textures.isEmpty()) {
        NBTTagCompound properties = new NBTTagCompound();
        NBTTagList textures = new NBTTagList();
        for (ItemView.Skin.Texture texture : item.skin.textures) {
          NBTTagCompound property = new NBTTagCompound();
          property.setString("Value", texture.value);
          if (texture.signature != null) property.setString("Signature", texture.signature);
          textures.add(property);
        }
        properties.set("textures", textures);
        owner.set("Properties", properties);
      }
      tag.set("SkullOwner", owner);
    }
    if (item.bookTitle != null) {
      tag.setString("title", item.bookTitle);
      tag.setString("author", item.bookAuthor);
      tag.setBoolean("resolved", true);
      NBTTagList pages = new NBTTagList();
      for (String page : item.bookPages)
        pages.add(
            new NBTTagString(IChatBaseComponent.ChatSerializer.a(new ChatComponentText(page))));
      tag.set("pages", pages);
    }
    root.set("tag", tag);
    return root;
  }

  /** Real item construction only after Bukkit and the fixed native item registry initialize. */
  public static org.bukkit.inventory.ItemStack stack(ItemView item) {
    return stack(item, compound(item));
  }

  public static NBTTagCompound compound(io.github.tirededmaxer.zombies.presentation.BookView book) {
    NBTTagCompound root = compound(book.item), tag = root.getCompound("tag");
    tag.setString("zombies.book_nonce", book.nonce.toString());
    NBTTagList pages = new NBTTagList();
    for (String json : book.pages) {
      // Decode and re-encode through the exact native representation before installing it.
      pages.add(
          new NBTTagString(
              IChatBaseComponent.ChatSerializer.a(IChatBaseComponent.ChatSerializer.a(json))));
    }
    tag.set("pages", pages);
    return root;
  }

  public static org.bukkit.inventory.ItemStack stack(
      io.github.tirededmaxer.zombies.presentation.BookView book) {
    return stack(book.item, compound(book));
  }

  private static org.bukkit.inventory.ItemStack stack(ItemView item, NBTTagCompound data) {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("UI item off server owner thread");
    ItemStack nativeItem = ItemStack.createStack(data);
    if (nativeItem == null
        || Item.getId(nativeItem.getItem()) != item.material.legacyId
        || nativeItem.getData() != item.data)
      throw new IllegalStateException("Native UI item registry mismatch " + item.material);
    return CraftItemStack.asCraftMirror(nativeItem);
  }
}

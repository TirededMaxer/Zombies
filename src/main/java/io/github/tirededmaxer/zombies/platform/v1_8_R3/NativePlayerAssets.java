package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.persistence.*;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.zip.GZIPInputStream;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;

/** Fixed 1.8.8 native asset bridge. Only byte-based proof/codec functions may run off-thread. */
public final class NativePlayerAssets {
  private static final List<String> CRITICAL_KEYS =
      Collections.unmodifiableList(
          Arrays.asList(
              "Inventory",
              "SelectedItemSlot",
              "Attributes",
              "HealF",
              "Health",
              "AbsorptionAmount",
              "foodLevel",
              "foodSaturationLevel",
              "foodExhaustionLevel",
              "XpP",
              "XpLevel",
              "XpTotal",
              "ActiveEffects",
              "playerGameType",
              "abilities",
              "Pos",
              "Motion",
              "Rotation",
              "WorldUUIDMost",
              "WorldUUIDLeast",
              "UUIDMost",
              "UUIDLeast",
              "Fire",
              "Air",
              "FallDistance"));

  private static void primary() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Native player assets require main thread");
  }

  public static BinarySnapshot encodeCompound(NBTTagCompound compound) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    NBTCompressedStreamTools.a(compound, (OutputStream) out);
    return new BinarySnapshot(out.toByteArray());
  }

  public static NBTTagCompound decodeCompound(BinarySnapshot bytes) throws IOException {
    try (DataInputStream input =
        new DataInputStream(
            new BufferedInputStream(
                new GZIPInputStream(new ByteArrayInputStream(bytes.bytes()))))) {
      NBTTagCompound result =
          NBTCompressedStreamTools.a(
              (DataInput) input, new NBTReadLimiter(BinarySnapshot.MAX_BYTES));
      if (input.read() != -1) throw new IOException("Trailing native NBT data");
      return result;
    } catch (RuntimeException error) {
      throw new IOException("Invalid native NBT snapshot", error);
    }
  }

  public ItemSnapshot captureItem(org.bukkit.inventory.ItemStack item) throws IOException {
    primary();
    if (item == null || item.getType() == org.bukkit.Material.AIR) return null;
    net.minecraft.server.v1_8_R3.ItemStack nativeItem = CraftItemStack.asNMSCopy(item);
    if (nativeItem == null) throw new IOException("Native item conversion returned null");
    return new ItemSnapshot(
        item.getType().name(),
        item.getTypeId(),
        item.getData().getData() & 255,
        item.getAmount(),
        item.getDurability(),
        encodeCompound(nativeItem.save(new NBTTagCompound())));
  }

  public org.bukkit.inventory.ItemStack restoreItem(ItemSnapshot item) throws IOException {
    primary();
    if (item == null) return null;
    net.minecraft.server.v1_8_R3.ItemStack nativeItem =
        net.minecraft.server.v1_8_R3.ItemStack.createStack(decodeCompound(item.nbt));
    if (nativeItem == null) throw new IOException("Invalid native item");
    org.bukkit.inventory.ItemStack mirror = CraftItemStack.asCraftMirror(nativeItem);
    if (mirror.getTypeId() != item.legacyId
        || !mirror.getType().name().equals(item.materialName)
        || (mirror.getData().getData() & 255) != item.data
        || mirror.getAmount() != item.amount
        || mirror.getDurability() != item.damage)
      throw new IOException("Native item disagrees with original auxiliary fields");
    return mirror;
  }

  public BinarySnapshot captureAttributes(Player player) throws IOException {
    primary();
    return encodeCompound(snapshotAttributes(((CraftPlayer) player).getHandle().getAttributeMap()));
  }

  /** Includes nonpersistent potion/plugin modifiers, retaining their original saved flag. */
  public static NBTTagCompound snapshotAttributes(AttributeMapBase map) {
    List<AttributeInstance> attributes = new ArrayList<>(map.a());
    attributes.sort(Comparator.comparing(a -> a.getAttribute().getName()));
    NBTTagList entries = new NBTTagList();
    for (AttributeInstance attribute : attributes) {
      NBTTagCompound entry = new NBTTagCompound();
      entry.setString("Name", attribute.getAttribute().getName());
      entry.setDouble("Base", attribute.b());
      List<AttributeModifier> modifiers = new ArrayList<>(attribute.c());
      modifiers.sort(Comparator.comparing(m -> m.a().toString()));
      NBTTagList list = new NBTTagList();
      for (AttributeModifier modifier : modifiers) {
        NBTTagCompound m = new NBTTagCompound();
        m.setString("Name", modifier.b());
        m.setDouble("Amount", modifier.d());
        m.setInt("Operation", modifier.c());
        m.setLong("UUIDMost", modifier.a().getMostSignificantBits());
        m.setLong("UUIDLeast", modifier.a().getLeastSignificantBits());
        m.setBoolean("Saved", modifier.e());
        list.add(m);
      }
      entry.set("Modifiers", list);
      entries.add(entry);
    }
    NBTTagCompound root = new NBTTagCompound();
    root.set("Attributes", entries);
    return root;
  }

  public void restoreAttributes(Player player, BinarySnapshot snapshot) throws IOException {
    primary();
    applyAttributes(((CraftPlayer) player).getHandle().getAttributeMap(), decodeCompound(snapshot));
  }

  /** Validate the whole plan before clearing modifiers; unknown attributes cannot be discarded. */
  public static void applyAttributes(AttributeMapBase map, NBTTagCompound snapshot)
      throws IOException {
    attributes(map, snapshot, true);
  }

  public static void validateAttributes(AttributeMapBase map, NBTTagCompound snapshot)
      throws IOException {
    attributes(map, snapshot, false);
  }

  private static void attributes(AttributeMapBase map, NBTTagCompound snapshot, boolean apply)
      throws IOException {
    NBTTagList entries = snapshot.getList("Attributes", 10);
    if (!snapshot.hasKeyOfType("Attributes", 9)) throw new IOException("Missing native attributes");
    if (((NBTTagList) snapshot.get("Attributes")).size() != entries.size())
      throw new IOException("Invalid native attribute list type");
    Map<AttributeInstance, List<AttributeModifier>> plan = new LinkedHashMap<>();
    Map<AttributeInstance, Double> bases = new LinkedHashMap<>();
    Set<String> names = new HashSet<>();
    for (int i = 0; i < entries.size(); i++) {
      NBTTagCompound entry = entries.get(i);
      String name = entry.getString("Name");
      AttributeInstance attribute = map.a(name);
      if (attribute == null
          || !names.add(name)
          || !entry.hasKeyOfType("Name", 8)
          || !entry.hasKeyOfType("Base", 6))
        throw new IOException("Invalid/unavailable native attribute " + name);
      double base = entry.getDouble("Base");
      if (!Double.isFinite(base)) throw new IOException("Nonfinite native base");
      bases.put(attribute, base);
      NBTTagList modifiers = entry.getList("Modifiers", 10);
      if (!entry.hasKeyOfType("Modifiers", 9)
          || ((NBTTagList) entry.get("Modifiers")).size() != modifiers.size())
        throw new IOException("Invalid native modifier list");
      List<AttributeModifier> list = new ArrayList<>();
      Set<UUID> seen = new HashSet<>();
      for (int j = 0; j < modifiers.size(); j++) {
        NBTTagCompound m = modifiers.get(j);
        UUID id = new UUID(m.getLong("UUIDMost"), m.getLong("UUIDLeast"));
        double amount = m.getDouble("Amount");
        int operation = m.getInt("Operation");
        String modifierName = m.getString("Name");
        if (!seen.add(id)
            || !m.hasKeyOfType("UUIDMost", 4)
            || !m.hasKeyOfType("UUIDLeast", 4)
            || !m.hasKeyOfType("Amount", 6)
            || !m.hasKeyOfType("Operation", 3)
            || !m.hasKeyOfType("Name", 8)
            || !Double.isFinite(amount)
            || operation < 0
            || operation > 2
            || modifierName.isEmpty()
            || !m.hasKeyOfType("Saved", 1)
            || m.getByte("Saved") != 0 && m.getByte("Saved") != 1)
          throw new IOException("Invalid native modifier");
        list.add(
            new AttributeModifier(id, modifierName, amount, operation).a(m.getBoolean("Saved")));
      }
      plan.put(attribute, list);
    }
    // Map keys must match the original registered attribute set; never leave mode-only extras
    // behind.
    if (plan.size() != map.a().size())
      throw new IOException("Native attribute set differs from original");
    if (!apply) return;
    for (AttributeInstance attribute : map.a())
      for (AttributeModifier old : new ArrayList<>(attribute.c())) attribute.c(old);
    for (Map.Entry<AttributeInstance, List<AttributeModifier>> entry : plan.entrySet()) {
      entry.getKey().setValue(bases.get(entry.getKey()));
      for (AttributeModifier modifier : entry.getValue()) entry.getKey().b(modifier);
    }
  }

  public double absorption(Player player) {
    primary();
    return ((CraftPlayer) player).getHandle().getAbsorptionHearts();
  }

  public void absorption(Player player, double hp) {
    primary();
    if (!Double.isFinite(hp) || hp < 0 || hp > Float.MAX_VALUE)
      throw new IllegalArgumentException("Invalid absorption");
    ((CraftPlayer) player).getHandle().setAbsorptionHearts((float) hp);
  }

  public Callable<Boolean> saveVerification(Player player) throws IOException {
    primary();
    NBTTagCompound expected = new NBTTagCompound();
    ((CraftPlayer) player).getHandle().e(expected);
    BinarySnapshot proof = encodeCompound(critical(expected));
    IPlayerFileData data = ((CraftServer) Bukkit.getServer()).getHandle().playerFileData;
    if (!(data instanceof WorldNBTStorage))
      throw new IOException("Unknown native playerdata store");
    Path directory = ((WorldNBTStorage) data).getPlayerDir().toPath().toAbsolutePath().normalize();
    Path target = directory.resolve(player.getUniqueId().toString() + ".dat");
    player.saveData(); // no success return; actual file proof below is mandatory
    return () -> verifySavedPlayerData(target, proof);
  }

  public static boolean verifySavedPlayerData(Path target, BinarySnapshot expected)
      throws IOException {
    if (Files.isSymbolicLink(target)
        || Files.isSymbolicLink(target.getParent())
        || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))
      throw new IOException("Invalid native playerdata path");
    long size = Files.size(target);
    if (size <= 0 || size > BinarySnapshot.MAX_BYTES)
      throw new IOException("Invalid playerdata size");
    NBTTagCompound actual = decodeCompound(new BinarySnapshot(Files.readAllBytes(target)));
    if (!critical(actual).equals(decodeCompound(expected))) return false;
    // Native save uses rename without fsync and swallows errors; force the verified actual file.
    try (FileChannel channel = FileChannel.open(target, StandardOpenOption.WRITE)) {
      channel.force(true);
    }
    try (FileChannel directory = FileChannel.open(target.getParent(), StandardOpenOption.READ)) {
      directory.force(true);
    } catch (FileSystemException | UnsupportedOperationException unavailable) {
      /* File fsync remains mandatory. */
    }
    return true;
  }

  public static NBTTagCompound critical(NBTTagCompound full) {
    NBTTagCompound result = new NBTTagCompound();
    for (String key : CRITICAL_KEYS) if (full.hasKey(key)) result.set(key, full.get(key).clone());
    return result;
  }
}

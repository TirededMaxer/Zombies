package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.persistence.BinarySnapshot;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.NativePlayerAssets;
import java.io.*;
import java.nio.file.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.server.v1_8_R3.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Native codecs/attribute maps only; no Bukkit server, MinecraftServer or world is created. */
public class NativeAssetCodecTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();

  @Test
  public void fullNativeCompoundRoundTripRetainsUnknownTagsArraysAndTypes() throws Exception {
    NBTTagCompound item = new NBTTagCompound();
    item.setString("id", "minecraft:diamond_sword");
    item.setByte("Count", (byte) 1);
    item.setShort("Damage", (short) 73);
    NBTTagCompound tag = new NBTTagCompound();
    tag.setString("third_party_tag", "保留");
    tag.setByteArray("blob", new byte[] {0, 1, -1});
    tag.setIntArray("values", new int[] {Integer.MIN_VALUE, 7});
    NBTTagList list = new NBTTagList();
    list.add(new NBTTagDouble(1.5));
    tag.set("custom_list", list);
    item.set("tag", tag);
    BinarySnapshot bytes = NativePlayerAssets.encodeCompound(item);
    NBTTagCompound decoded = NativePlayerAssets.decodeCompound(bytes);
    assertEquals(item, decoded);
    assertTrue(decoded.hasKeyOfType("Damage", 2));
    assertTrue(decoded.getCompound("tag").hasKeyOfType("blob", 7));
    assertArrayEquals(new byte[] {0, 1, -1}, decoded.getCompound("tag").getByteArray("blob"));
  }

  @Test
  public void malformedOrTrailingNBTFailsInsteadOfDiscardingData() throws Exception {
    try {
      NativePlayerAssets.decodeCompound(new BinarySnapshot(new byte[] {10, 3, 2}));
      fail();
    } catch (IOException expected) {
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
      NBTCompressedStreamTools.a(new NBTTagCompound(), (DataOutput) out);
      out.writeByte(123);
    }
    try {
      NativePlayerAssets.decodeCompound(new BinarySnapshot(bytes.toByteArray()));
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void attributeRestoreKeepsTransientFlagsAndClearsUnrelatedGameModifiers()
      throws Exception {
    AttributeMapServer map = new AttributeMapServer();
    AttributeInstance health = map.b(GenericAttributes.maxHealth);
    AttributeInstance speed = map.b(GenericAttributes.MOVEMENT_SPEED);
    health.setValue(20);
    speed.setValue(.1);
    UUID external = UUID.fromString("00000000-0000-0000-0000-000000000001");
    health.b(new AttributeModifier(external, "external-health", 10, 0).a(false));
    assertEquals(30, health.getValue(), 0);
    BinarySnapshot saved =
        NativePlayerAssets.encodeCompound(NativePlayerAssets.snapshotAttributes(map));
    health.setValue(50);
    health.b(new AttributeModifier(UUID.randomUUID(), "game-extra", 40, 0));
    speed.b(new AttributeModifier(UUID.randomUUID(), "game-speed", .2, 2));
    NativePlayerAssets.applyAttributes(map, NativePlayerAssets.decodeCompound(saved));
    assertEquals(30, health.getValue(), 0);
    assertEquals(.1, speed.getValue(), 0);
    assertEquals(1, health.c().size());
    assertFalse(health.a(external).e());
    assertTrue(speed.c().isEmpty());
    assertEquals(
        saved.sha256,
        NativePlayerAssets.encodeCompound(NativePlayerAssets.snapshotAttributes(map)).sha256);
  }

  @Test
  public void unavailableAttributesRejectTheWholePlanBeforeMutatingAnything() throws Exception {
    AttributeMapServer map = new AttributeMapServer();
    AttributeInstance health = map.b(GenericAttributes.maxHealth);
    health.setValue(25);
    NBTTagCompound saved = NativePlayerAssets.snapshotAttributes(map);
    saved.getList("Attributes", 10).get(0).setString("Name", "missing.plugin.attribute");
    try {
      NativePlayerAssets.applyAttributes(map, saved);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(25, health.getValue(), 0);
  }

  @Test
  public void attributePreflightValidatesWithoutMutatingLiveValues() throws Exception {
    AttributeMapServer map = new AttributeMapServer();
    AttributeInstance health = map.b(GenericAttributes.maxHealth);
    health.setValue(25);
    NBTTagCompound saved = NativePlayerAssets.snapshotAttributes(map);
    health.setValue(40);
    NativePlayerAssets.validateAttributes(map, saved);
    assertEquals(40, health.getValue(), 0);
    NativePlayerAssets.applyAttributes(map, saved);
    assertEquals(25, health.getValue(), 0);
  }

  @Test
  public void malformedAttributeListAndSavedFlagCannotUseNativeSilentDefaults() throws Exception {
    AttributeMapServer empty = new AttributeMapServer();
    NBTTagCompound bad = new NBTTagCompound();
    NBTTagList strings = new NBTTagList();
    strings.add(new NBTTagString("wrong-kind"));
    bad.set("Attributes", strings);
    try {
      NativePlayerAssets.validateAttributes(empty, bad);
      fail();
    } catch (IOException expected) {
    }
    AttributeMapServer map = new AttributeMapServer();
    AttributeInstance health = map.b(GenericAttributes.maxHealth);
    health.setValue(30);
    health.b(new AttributeModifier(UUID.randomUUID(), "external", 5, 0));
    bad = NativePlayerAssets.snapshotAttributes(map);
    bad.getList("Attributes", 10).get(0).getList("Modifiers", 10).get(0).setByte("Saved", (byte) 2);
    try {
      NativePlayerAssets.validateAttributes(map, bad);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(35, health.getValue(), 0);
  }

  @Test
  public void savedPlayerdataProofChecksInventoryAndIgnoresUnchangedNoncriticalMetadata()
      throws Exception {
    NBTTagCompound original = new NBTTagCompound();
    NBTTagList inventory = new NBTTagList();
    NBTTagCompound item = new NBTTagCompound();
    item.setByte("Slot", (byte) 35);
    item.setString("id", "minecraft:written_book");
    inventory.add(item);
    original.set("Inventory", inventory);
    original.setInt("SelectedItemSlot", 8);
    original.setString("unrelated-metadata", "before");
    BinarySnapshot proof = NativePlayerAssets.encodeCompound(NativePlayerAssets.critical(original));
    Path file = temporary.newFolder().toPath().resolve("player.dat");
    original.setString("unrelated-metadata", "after");
    Files.write(file, NativePlayerAssets.encodeCompound(original).bytes());
    assertTrue(NativePlayerAssets.verifySavedPlayerData(file, proof));
    original.getList("Inventory", 10).get(0).setString("id", "minecraft:wooden_hoe");
    Files.write(file, NativePlayerAssets.encodeCompound(original).bytes());
    assertFalse(NativePlayerAssets.verifySavedPlayerData(file, proof));
  }

  @Test
  public void savedProofRefusesMissingFilesAndSymlinkTargets() throws Exception {
    Path dir = temporary.newFolder().toPath();
    BinarySnapshot proof = NativePlayerAssets.encodeCompound(new NBTTagCompound());
    try {
      NativePlayerAssets.verifySavedPlayerData(dir.resolve("missing.dat"), proof);
      fail();
    } catch (IOException expected) {
    }
    Path actual = dir.resolve("actual.dat");
    Files.write(actual, proof.bytes());
    Path link = dir.resolve("linked.dat");
    Files.createSymbolicLink(link, actual);
    try {
      NativePlayerAssets.verifySavedPlayerData(link, proof);
      fail();
    } catch (IOException expected) {
    }
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Adopted appearances and native NBT; no entity/world/server construction. */
public class MobAppearanceTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;

  @Test
  public void allEquipmentSlotsColorsAndCanonicalIdsSurviveNativeCodec() throws Exception {
    for (MobAppearance a : P.mobAppearances.values()) {
      assertEquals(a.entity.name(), P.mobContent.visuals.get(a.visualId).entityType);
      for (MobAppearance.Item item : a.equipment.values()) {
        NBTTagCompound root = NativeMobEquipment.compound(item);
        assertEquals(
            root, NativePlayerAssets.decodeCompound(NativePlayerAssets.encodeCompound(root)));
        assertEquals(item.material.nativeId, root.getString("id"));
        assertEquals(1, root.getByte("Count"));
        assertEquals(item.data, root.getShort("Damage"));
        NBTTagCompound tag = root.getCompound("tag");
        assertTrue(tag.hasKeyOfType("AttributeModifiers", 9));
        assertEquals(0, tag.getList("AttributeModifiers", 10).size());
        assertTrue(tag.getBoolean("Unbreakable"));
        assertEquals(63, tag.getInt("HideFlags"));
        if (item.color != null) {
          assertEquals((int) item.color, tag.getCompound("display").getInt("color"));
        }
        if (item.texture != null) {
          assertTrue(tag.hasKeyOfType("SkullOwner", 10));
        }
      }
    }
  }

  @Test
  public void signedSkullsHaveCompleteUuidAndTextureAndNoMutableNativeCache() {
    for (String id : new String[] {"mob_visual_14", "mob_visual_19", "mob_visual_20", "mob_visual_23", "mob_visual_24"}) {
      MobAppearance.Item item = P.mobAppearances.get(id).equipment.get(MobAppearance.Slot.HELMET);
      assertEquals(MobAppearance.Material.SKULL_ITEM, item.material);
      assertEquals(3, item.data);
      if (id.equals("mob_visual_19") || id.equals("mob_visual_24"))
        assertEquals("MHF_Guardian", item.texture.name);
      NBTTagCompound first = NativeMobEquipment.compound(item);
      NBTTagCompound owner = first.getCompound("tag").getCompound("SkullOwner");
      assertEquals(item.texture.uuid.toString(), owner.getString("Id"));
      assertEquals(item.texture.name, owner.getString("Name"));
      NBTTagCompound property = owner.getCompound("Properties").getList("textures", 10).get(0);
      assertEquals(item.texture.value, property.getString("Value"));
      assertEquals(item.texture.signature, property.getString("Signature"));
      property.setString("Value", "corrupt");
      assertEquals(
          item.texture.value,
          NativeMobEquipment.compound(item)
              .getCompound("tag")
              .getCompound("SkullOwner")
              .getCompound("Properties")
              .getList("textures", 10)
              .get(0)
              .getString("Value"));
    }
  }

  @Test
  public void difficultyEquipmentUsesVerifiedRoundsAndKeepsGuardianHead() {
    for (String difficulty : new String[] {"normal", "hard", "rip"}) {
      boolean high = !difficulty.equals("normal");
      assertEquals(MobAppearance.Material.DIAMOND_AXE, appearance("Empowered Zombie", difficulty, 12, 1)
          .equipment.get(MobAppearance.Slot.HAND).material);
      assertEquals(high ? MobAppearance.Material.DIAMOND_SWORD : MobAppearance.Material.DIAMOND_AXE,
          appearance("Empowered Zombie", difficulty, 13, 1).equipment.get(MobAppearance.Slot.HAND).material);
      assertEquals(high ? MobAppearance.Material.DIAMOND_SWORD : MobAppearance.Material.GOLD_SWORD,
          appearance("Magma Zombie", difficulty, 14, 1).equipment.get(MobAppearance.Slot.HAND).material);
      MobAppearance guardian = appearance("Guardian Zombie", difficulty, 25, 1);
      assertEquals(high ? MobAppearance.Material.DIAMOND_CHESTPLATE : MobAppearance.Material.LEATHER_CHESTPLATE,
          guardian.equipment.get(MobAppearance.Slot.CHESTPLATE).material);
      assertEquals("MHF_Guardian", guardian.equipment.get(MobAppearance.Slot.HELMET).texture.name);
      assertEquals(high ? 19 : 8, P.attributes("Guardian Zombie", difficulty, 25, 1).armor, 0);
    }
    assertEquals(MobAppearance.Material.LEATHER_CHESTPLATE,
        appearance("Guardian Zombie", "hard", 22, 1).equipment.get(MobAppearance.Slot.CHESTPLATE).material);
    assertEquals(MobAppearance.Material.DIAMOND_CHESTPLATE,
        appearance("Guardian Zombie", "hard", 22, 2).equipment.get(MobAppearance.Slot.CHESTPLATE).material);
    for (MobAppearance.EntityKind kind : MobAppearance.EntityKind.values())
      if (kind != MobAppearance.EntityKind.WITCH) assertTrue(NativeMobPlatform.hurtSound(kind).startsWith("mob."));
    assertNull(NativeMobPlatform.hurtSound(MobAppearance.EntityKind.WITCH));
    assertEquals("mob.zombie.hurt", NativeMobPlatform.hurtSound(MobAppearance.EntityKind.ZOMBIE));
  }

  private MobAppearance appearance(String mob, String difficulty, int round, int wave) {
    return P.mobAppearances.get(P.mobContent.visual(mob, null, round, wave, false, difficulty).id);
  }

  @Test
  public void missingDuplicateAndMalformedHeadPropertiesFailWithSourcePointer() {
    JsonArray source = P.resource("mob-head-textures").getAsJsonArray();
    JsonArray missing = source.deepCopy();
    missing.remove(0);
    assertReject(missing, "texture_ref");
    JsonArray duplicate = source.deepCopy();
    duplicate.add(source.get(0).deepCopy());
    assertReject(duplicate, "duplicate");
    JsonArray malformed = source.deepCopy();
    malformed.get(0).getAsJsonObject().addProperty("uuid", "bad");
    assertReject(malformed, "uuid");
    JsonArray signature = source.deepCopy();
    signature
        .get(0)
        .getAsJsonObject()
        .getAsJsonObject("textures_property")
        .addProperty("signature", "not base64!");
    assertReject(signature, "base64");
  }

  private void assertReject(JsonArray source, String reason) {
    try {
      MobAppearance.compile(P.mobContent, source);
      fail("invalid appearance must not compile");
    } catch (DefinitionException expected) {
      assertTrue(expected.getMessage(), expected.getMessage().contains(reason));
    }
  }
}

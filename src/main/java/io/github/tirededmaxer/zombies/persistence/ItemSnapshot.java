package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.core.Checks;
import java.util.Objects;

/** Full item NBT authority plus human-readable legacy cross-check fields. */
public final class ItemSnapshot {
  public final String materialName;
  public final int legacyId, data, amount, damage;
  public final BinarySnapshot nbt;

  public ItemSnapshot(
      String material, int id, int data, int amount, int damage, BinarySnapshot nbt) {
    Checks.require(
        material != null && material.matches("[A-Z][A-Z0-9_]{0,63}"), "Invalid material");
    Checks.require(id >= 0 && id <= 4095 && data >= 0 && data <= 255, "Invalid legacy item data");
    Checks.require(amount >= 1 && amount <= 127, "Item count must fit positive native byte");
    Checks.require(
        damage >= Short.MIN_VALUE && damage <= Short.MAX_VALUE, "Invalid item durability");
    materialName = material;
    legacyId = id;
    this.data = data;
    this.amount = amount;
    this.damage = damage;
    this.nbt = Objects.requireNonNull(nbt);
  }

  public JsonObject toJson() {
    JsonObject object = new JsonObject();
    object.addProperty("materialName", materialName);
    object.addProperty("legacyId", legacyId);
    object.addProperty("data", data);
    object.addProperty("amount", amount);
    object.addProperty("damage", damage);
    object.add("nbt", nbt.toJson());
    return object;
  }

  public static ItemSnapshot fromJson(JsonObject object) {
    SnapshotJson.keys(object, "materialName", "legacyId", "data", "amount", "damage", "nbt");
    return new ItemSnapshot(
        SnapshotJson.text(object, "materialName"),
        SnapshotJson.smallInteger(object, "legacyId"),
        SnapshotJson.smallInteger(object, "data"),
        SnapshotJson.smallInteger(object, "amount"),
        SnapshotJson.smallInteger(object, "damage"),
        BinarySnapshot.fromJson(SnapshotJson.object(object, "nbt")));
  }
}

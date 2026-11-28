package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Exact archive identities; proximity annotations alone never authorize removal. */
public final class ArchiveModelContent {
  public enum Kind {
    ARMOR_STAND,
    PAINTING
  }

  public static final class Model {
    public final UUID id;
    public final Kind kind;
    public final String catalogId, name, interaction;
    public final Vec3 feet;
    public final boolean noGravity, invisible, marker, nameVisible, equipmentEmpty, label;
    private final JsonObject source;

    private Model(
        String catalogId, Kind kind, JsonObject nbt, String interaction, Set<String> interactions) {
      this.catalogId = Objects.requireNonNull(catalogId);
      this.kind = kind;
      this.interaction = interaction;
      JsonFields.require(
          nbt.has("UUIDMost") && nbt.has("UUIDLeast"), catalogId, "missing archive UUID");
      id = new UUID(nbt.get("UUIDMost").getAsLong(), nbt.get("UUIDLeast").getAsLong());
      JsonArray p = nbt.getAsJsonArray("Pos");
      JsonFields.require(p != null && p.size() == 3, catalogId, "invalid model position");
      feet = new Vec3(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble());
      String nativeKind = JsonFields.string(nbt, "id", catalogId);
      JsonFields.require(
          nativeKind.equals(kind == Kind.ARMOR_STAND ? "ArmorStand" : "Painting"),
          catalogId,
          "wrong archive type");
      name = nbt.has("CustomName") ? nbt.get("CustomName").getAsString() : "";
      noGravity = flag(nbt, "NoGravity");
      invisible = flag(nbt, "Invisible");
      marker = flag(nbt, "Marker");
      nameVisible = flag(nbt, "CustomNameVisible");
      JsonFields.require(
          interaction == null || interactions.contains(interaction),
          catalogId,
          "unknown archive interaction annotation");
      boolean emptyEquipment = true;
      if (nbt.has("Equipment"))
        for (JsonElement e : nbt.getAsJsonArray("Equipment"))
          if (!e.isJsonObject() || !e.getAsJsonObject().entrySet().isEmpty())
            emptyEquipment = false;
      equipmentEmpty = emptyEquipment;
      label =
          kind == Kind.ARMOR_STAND
              && interaction != null
              && !name.isEmpty()
              && nameVisible
              && noGravity
              && invisible
              && marker
              && !flag(nbt, "ShowArms")
              && emptyEquipment;
      source = nbt.deepCopy();
    }

    public JsonObject nbt() {
      return source.deepCopy();
    }
  }

  public final Map<UUID, Model> models;

  public ArchiveModelContent(JsonObject source, Set<String> interactions) {
    Map<UUID, Model> result = new LinkedHashMap<>();
    Set<String> ids = new HashSet<>();
    for (JsonElement e : source.getAsJsonArray("armor_stands")) {
      JsonObject o = e.getAsJsonObject();
      String interaction =
          o.has("interaction_id") && !o.get("interaction_id").isJsonNull()
              ? o.get("interaction_id").getAsString()
              : null;
      put(
          result,
          ids,
          new Model(
              o.get("id").getAsString(),
              Kind.ARMOR_STAND,
              o.getAsJsonObject("nbt"),
              interaction,
              interactions));
    }
    int index = 0;
    for (JsonElement e : source.getAsJsonArray("paintings"))
      put(
          result,
          ids,
          new Model("painting_" + index++, Kind.PAINTING, e.getAsJsonObject(), null, interactions));
    models = Collections.unmodifiableMap(result);
  }

  private static void put(Map<UUID, Model> result, Set<String> ids, Model model) {
    JsonFields.require(
        ids.add(model.catalogId) && result.put(model.id, model) == null,
        model.catalogId,
        "duplicate archive model identity");
  }

  private static boolean flag(JsonObject o, String key) {
    if (!o.has(key)) return false;
    JsonElement v = o.get(key);
    JsonFields.require(
        v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber(),
        key,
        "expected archive NBT numeric flag");
    int n = v.getAsInt();
    JsonFields.require(
        (n == 0 || n == 1) && v.getAsBigDecimal().compareTo(java.math.BigDecimal.valueOf(n)) == 0,
        key,
        "invalid archive flag");
    return n == 1;
  }
}

package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.GameMap;
import java.util.*;

/** Prison-only team recipes; selected physical part sites belong to its spatial profile. */
public final class PrisonBuildableContent {
  public static final class Part {
    public final String id;
    public final Set<String> regions;

    Part(JsonObject row) {
      id = JsonFields.string(row, "id", "prison/part");
      regions = strings(row, "regions", id);
    }
  }

  public static final class Recipe {
    public final String id;
    public final boolean automatic;
    public final Set<String> parts;

    Recipe(JsonObject row) {
      id = JsonFields.string(row, "id", "prison/recipe");
      automatic = row.get("automatic").getAsBoolean();
      parts = strings(row, "parts", id);
    }
  }

  public final int goldPerPartPerPlayer;
  public final Map<String, Part> parts;
  public final Map<String, Recipe> recipes;

  public PrisonBuildableContent(JsonObject source) {
    JsonFields.require(JsonFields.integer(source, "schemaVersion", "prison/buildables") == 1
        && GameMap.PRISON.profileId.equals(JsonFields.string(source, "profileId", "prison/buildables")),
        "prison/buildables", "Not a Prison buildable definition");
    goldPerPartPerPlayer = JsonFields.integer(source, "goldPerPartPerPlayer", "prison/buildables");
    JsonFields.require(goldPerPartPerPlayer >= 0, "prison/buildables", "Negative part reward");
    Map<String, Part> p = new LinkedHashMap<>();
    for (JsonElement row : JsonFields.array(source, "parts", "prison/buildables")) {
      Part part = new Part(row.getAsJsonObject());
      JsonFields.require(p.put(part.id, part) == null, part.id, "Duplicate buildable part");
    }
    Map<String, Recipe> r = new LinkedHashMap<>();
    Set<String> used = new HashSet<>();
    for (JsonElement row : JsonFields.array(source, "recipes", "prison/buildables")) {
      Recipe recipe = new Recipe(row.getAsJsonObject());
      JsonFields.require(r.put(recipe.id, recipe) == null, recipe.id, "Duplicate recipe");
      for (String part : recipe.parts) {
        JsonFields.require(p.containsKey(part), recipe.id, "Unknown recipe part");
        JsonFields.require(used.add(part), part, "Part assigned to multiple recipes");
      }
    }
    JsonFields.require(!r.isEmpty() && used.equals(p.keySet()), "prison/buildables",
        "Empty recipes or unassigned parts");
    parts = Collections.unmodifiableMap(p);
    recipes = Collections.unmodifiableMap(r);
  }

  private static Set<String> strings(JsonObject row, String key, String path) {
    Set<String> values = new LinkedHashSet<>();
    for (JsonElement value : JsonFields.array(row, key, path)) {
      String id = value.getAsString();
      JsonFields.require(id.matches("[a-z][a-z0-9_]*") && values.add(id), path,
          "Invalid or duplicate " + key);
    }
    JsonFields.require(!values.isEmpty(), path, "Empty " + key);
    return Collections.unmodifiableSet(values);
  }
}

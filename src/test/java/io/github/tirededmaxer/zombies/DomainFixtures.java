package io.github.tirededmaxer.zombies;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.util.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class DomainFixtures {
  public static final ProfileSnapshot PROFILE =
      new DefinitionCompiler(DefinitionSource.classpath(DomainFixtures.class.getClassLoader()))
          .compile();

  public static PlayerSession player(int id, Vec3 feet) { return player(id, feet, PROFILE); }

  public static PlayerSession player(int id, Vec3 feet, ProfileSnapshot profile) {
    PlayerSession p = new PlayerSession(new UUID(0, id), feet, new PlayerRules(profile), 0);
    p.loadout.replaceWeapon(0, new WeaponInstance(new UUID(1, id), profile.weapon("knife"), 0));
    p.loadout.replaceWeapon(1, new WeaponInstance(new UUID(2, id), profile.weapon("pistol"), 0));
    return p;
  }

  public static ProfileSnapshot withDocument(String name, JsonElement document) {
    return withDocuments(Collections.singletonMap(name, document));
  }

  public static ProfileSnapshot withDocuments(Map<String, JsonElement> documents) {
    return withDocuments(documents, manifest -> {});
  }

  public static ProfileSnapshot withDocuments(Map<String, JsonElement> documents,
      java.util.function.Consumer<JsonObject> manifestEdit) {
    Map<String, byte[]> replacements = new HashMap<>();
    documents.forEach((name, document) -> replacements.put(name,
        document.toString().getBytes(StandardCharsets.UTF_8)));
    DefinitionSource original = DefinitionSource.classpath(DomainFixtures.class.getClassLoader());
    return new DefinitionCompiler(path -> {
      for (Map.Entry<String, byte[]> replacement : replacements.entrySet())
        if (path.endsWith("/" + replacement.getKey() + ".json"))
          return new ByteArrayInputStream(replacement.getValue());
      if (path.equals("profile-manifest.json")) {
        JsonObject manifest;
        try (Reader reader = new InputStreamReader(original.open(path), StandardCharsets.UTF_8)) {
          manifest = JsonParser.parseReader(reader).getAsJsonObject();
        }
        manifestEdit.accept(manifest);
        for (JsonElement row : manifest.getAsJsonArray("files"))
          for (Map.Entry<String, byte[]> replacement : replacements.entrySet())
            if (row.getAsJsonObject().get("path").getAsString()
                .endsWith("/" + replacement.getKey() + ".json"))
              row.getAsJsonObject().addProperty("sha256", DefinitionCompiler.sha256(replacement.getValue()));
        return new ByteArrayInputStream(manifest.toString().getBytes(StandardCharsets.UTF_8));
      }
      return original.open(path);
    }).compile();
  }

  public static LifeStateMachine life(PlayerSession... players) {
    LifeStateMachine m = new LifeStateMachine((event, actor, target) -> {});
    for (PlayerSession p : players) m.add(p);
    return m;
  }
}

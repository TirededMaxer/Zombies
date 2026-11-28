package io.github.tirededmaxer.zombies.bootstrap;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.definition.*;
import java.util.*;

public final class RuntimeConfiguration {
  public final int maxConcurrentArenas, logRetentionDays;
  public final boolean diagnosticsEnabled;
  public final String language, templatePath, profileId;
  public final List<Arena> arenas;
  public final ProfileCatalog profiles;
  public final Lobby lobby;
  private final JsonObject source;

  public RuntimeConfiguration(JsonObject config, ProfileSnapshot profile) {
    this(config, ProfileCatalog.single(profile));
  }

  public RuntimeConfiguration(JsonObject config, ProfileCatalog profiles) {
    this.profiles = Objects.requireNonNull(profiles);
    String defaultId = config.has("profileId") && config.get("profileId").isJsonPrimitive()
        ? config.get("profileId").getAsString() : "dead_end_v1";
    // Installed map identities come from the compiled catalog; old packaged schemas list only
    // the original two maps. Keep the rest of their operator-config contract unchanged.
    JsonObject schema=profiles.require(defaultId).profile.document("config.schema");
    com.google.gson.JsonArray installed=schema.getAsJsonObject("properties").getAsJsonObject("arenas")
        .getAsJsonObject("items").getAsJsonObject("properties").getAsJsonObject("profileId").getAsJsonArray("enum");
    for(ProfileCatalog.MapProfile map:profiles.maps())
      if(!installed.contains(new com.google.gson.JsonPrimitive(map.profile.id)))installed.add(map.profile.id);
    new ConfigSchema(schema).requireValid(config);
    source = config.deepCopy();
    language = config.get("languageDefault").getAsString();
    templatePath = config.get("templatePath").getAsString();
    profileId = config.get("profileId").getAsString();
    maxConcurrentArenas = config.get("maxConcurrentArenas").getAsInt();
    logRetentionDays = config.get("logRetentionDays").getAsInt();
    diagnosticsEnabled = config.get("diagnosticsEnabled").getAsBoolean();
    List<Arena> list = new ArrayList<>();
    Set<String> ids = new HashSet<>();
    for (JsonElement e : config.getAsJsonArray("arenas")) {
      JsonObject a = e.getAsJsonObject();
      String id = a.get("id").getAsString();
      if (!ids.add(id)) throw new DefinitionException("config/arenas", "duplicate id " + id);
      String map = a.get("profileId").getAsString();
      ProfileCatalog.MapProfile definition = profiles.require(map);
      list.add(new Arena(id, a.get("enabled").getAsBoolean(), definition.profile,
          map.equals(profileId) ? templatePath : definition.templatePath, definition.templateManifest));
    }
    arenas = Collections.unmodifiableList(list);
    lobby =
        config.get("lobbyLocation").isJsonNull()
            ? null
            : new Lobby(config.getAsJsonObject("lobbyLocation"));
  }

  public Arena arena(String id) {
    for (Arena arena : arenas) if (arena.id.equals(id)) return arena;
    throw new IllegalArgumentException("Unknown arena " + id);
  }

  /** The complete validated configuration must match except for the live diagnostic switch. */
  public boolean sameExceptDiagnostics(RuntimeConfiguration other) {
    JsonObject current = source.deepCopy(), replacement = other.source.deepCopy();
    current.remove("diagnosticsEnabled");
    replacement.remove("diagnosticsEnabled");
    return current.equals(replacement);
  }

  public static final class Arena {
    public final String id;
    public final boolean enabled;
    public final ProfileSnapshot profile;
    public final String templatePath, templateManifest;

    Arena(String id, boolean enabled, ProfileSnapshot profile, String templatePath, String templateManifest) {
      this.id = id;
      this.enabled = enabled;
      this.profile = profile;
      this.templatePath = templatePath;
      this.templateManifest = templateManifest;
    }
  }

  public static final class Lobby {
    public final String world;
    public final Vec3 feet;
    public final float yaw, pitch;

    Lobby(JsonObject o) {
      world = o.get("world").getAsString();
      feet = new Vec3(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble());
      yaw = o.get("yaw").getAsFloat();
      pitch = o.get("pitch").getAsFloat();
    }
  }
}

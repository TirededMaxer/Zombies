package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.world.TemplateManifest;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Packaged map definitions and their matching, manually installed world templates. */
public final class ProfileCatalog {
  public static final class MapProfile {
    public final ProfileSnapshot profile;
    public final String templatePath, templateManifest;
    private final String templateFingerprint;

    public MapProfile(ProfileSnapshot profile, String templatePath, String templateManifest) {
      this(profile, templatePath, templateManifest, "");
    }

    private MapProfile(ProfileSnapshot profile, String templatePath, String templateManifest, String fingerprint) {
      this.profile = Objects.requireNonNull(profile);
      templateFingerprint = fingerprint;
      if (!templatePath.matches("templates/[a-z][a-z0-9_]*")
          || !templateManifest.matches("(?:profiles/[a-z0-9_]+/)?template-manifest\\.json"))
        throw new DefinitionException("catalog", "invalid template resource/path");
      this.templatePath = templatePath;
      this.templateManifest = templateManifest;
    }
  }

  public final String revision;
  private final Map<String, MapProfile> maps;

  public ProfileCatalog(Collection<MapProfile> profiles) {
    Map<String, MapProfile> indexed = new TreeMap<>();
    StringBuilder revisions = new StringBuilder();
    for (MapProfile map : profiles)
      if (indexed.put(map.profile.id, map) != null)
        throw new DefinitionException("catalog", "duplicate map " + map.profile.id);
    if (indexed.isEmpty()) throw new DefinitionException("catalog", "empty map catalog");
    for (MapProfile map : indexed.values())
      revisions.append(map.profile.id).append('=').append(map.profile.revision).append(':')
          .append(map.templatePath).append(':').append(map.templateManifest).append(':')
          .append(map.templateFingerprint).append('\n');
    maps = Collections.unmodifiableMap(indexed);
    revision = DefinitionCompiler.sha256(revisions.toString().getBytes(StandardCharsets.UTF_8));
  }

  public static ProfileCatalog single(ProfileSnapshot profile) {
    return new ProfileCatalog(Collections.singletonList(
        new MapProfile(profile, "templates/dead_end", "template-manifest.json")));
  }

  public static ProfileCatalog compile(DefinitionSource source) throws IOException {
    JsonObject catalog;
    try (Reader reader = new InputStreamReader(source.open("map-catalog.json"), StandardCharsets.UTF_8)) {
      catalog = JsonParser.parseReader(reader).getAsJsonObject();
    }
    if (catalog.get("schemaVersion").getAsInt() != 1)
      throw new DefinitionException("catalog", "unsupported schema");
    List<MapProfile> maps = new ArrayList<>();
    DefinitionCompiler compiler = new DefinitionCompiler(source);
    for (JsonElement item : catalog.getAsJsonArray("maps")) {
      JsonObject map = item.getAsJsonObject();
      String manifest = map.get("manifest").getAsString();
      if (!manifest.matches("(?:profiles/[a-z0-9_]+/)?profile-manifest\\.json"))
        throw new DefinitionException("catalog", "invalid map manifest");
      ProfileSnapshot profile = compiler.compile(manifest);
      if (!profile.id.equals(map.get("id").getAsString()))
        throw new DefinitionException("catalog", "map/profile id mismatch");
      String templatePath = map.get("templateManifest").getAsString();
      if (!templatePath.matches("(?:profiles/[a-z0-9_]+/)?template-manifest\\.json"))
        throw new DefinitionException("catalog", "invalid template manifest");
      TemplateManifest template = new TemplateManifest(source.open(templatePath));
      if (!template.id.equals(profile.id))
        throw new DefinitionException("catalog", "map/template id mismatch");
      maps.add(new MapProfile(profile, map.get("templatePath").getAsString(),
          templatePath, template.fingerprint));
    }
    return new ProfileCatalog(maps);
  }

  public MapProfile require(String id) {
    MapProfile map = maps.get(id);
    if (map == null) throw new DefinitionException("catalog", "map not installed: " + id);
    return map;
  }

  public Collection<MapProfile> maps() {
    return maps.values();
  }
}

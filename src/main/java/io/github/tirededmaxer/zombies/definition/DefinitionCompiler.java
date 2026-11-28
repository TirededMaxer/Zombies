package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.*;

/** Compiles the frozen adopted profile and rejects missing/tampered or inconsistent inputs. */
public final class DefinitionCompiler {
  private static final Pattern TOKEN = Pattern.compile("%([^%]+)%");
  private final DefinitionSource source;

  public DefinitionCompiler(DefinitionSource source) {
    this.source = Objects.requireNonNull(source);
  }

  public ProfileSnapshot compile() {
    return compile("profile-manifest.json");
  }

  public ProfileSnapshot compile(String manifestPath) {
    JsonObject manifest = parse(read(manifestPath), manifestPath).getAsJsonObject();
    JsonObject counts = JsonFields.object(manifest, "expectedCounts", manifestPath);
    JsonFields.require(
        JsonFields.integer(manifest, "schemaVersion", "manifest") == 1,
        "manifest",
        "unsupported schema");
    String id = JsonFields.string(manifest, "profileId", "manifest");
    Map<String, JsonElement> docs = new TreeMap<>();
    StringBuilder fingerprint = new StringBuilder("compiler-schema=2\n").append(id).append('\n').append(counts).append('\n');
    Map<String, String> hashes = new TreeMap<>();
    for (JsonElement element : JsonFields.array(manifest, "files", "manifest")) {
      JsonObject entry = element.getAsJsonObject();
      String path = JsonFields.string(entry, "path", "manifest/files"),
          expected = JsonFields.string(entry, "sha256", path);
      JsonFields.require(
          path.matches("(?:profile|profiles/[a-z0-9_]+)/(data|contracts)/[a-z0-9.-]+\\.json"),
          path,
          "invalid resource path");
      byte[] bytes = read(path);
      String hash = sha256(bytes);
      JsonFields.require(hash.equals(expected), path, "SHA-256 mismatch");
      String name = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
      JsonFields.require(!docs.containsKey(name), path, "duplicate document");
      docs.put(name, parse(bytes, path));
      hashes.put(path, hash);
    }
    JsonFields.require(
        docs.size() == count(counts, "documents"), "manifest", "incomplete map documents");
    for (Map.Entry<String, String> e : hashes.entrySet())
      fingerprint.append(e.getKey()).append('=').append(e.getValue()).append('\n');
    Map<String, WeaponDefinition> weapons = new LinkedHashMap<>();
    int levels = 0;
    for (JsonElement e : obj(docs, "weapon-runtime-adopted").getAsJsonArray("weapons")) {
      WeaponDefinition w =
          new WeaponDefinition(
              e.getAsJsonObject(), "weapon-runtime-adopted/weapons/" + weapons.size());
      JsonFields.require(w.headshotGold == null || id.equals("prison_v1"),w.id,
          "Explicit headshot gold requires the Prison profile");
      JsonFields.require(!w.options().has("headshots_enabled") || id.equals("prison_v1"),w.id,
          "Explicit headshot enablement requires the Prison profile");
      JsonFields.require(w.penetrationTargets != 0 || id.equals("prison_v1"),w.id,
          "Unlimited penetration requires the Prison profile");
      JsonFields.require(!w.options().has("stun_ticks_by_level") || id.equals("prison_v1"),w.id,
          "Baller stun requires the Prison profile");
      JsonFields.require(!w.rocketDamageSplit || id.equals("prison_v1"),w.id,
          "Rocket split requires the Prison profile");
      JsonFields.require(!w.options().has("wall_refill_allowed") || id.equals("prison_v1"),w.id,
          "Wall refill restriction requires the Prison profile");
      JsonFields.require(w.blackHole==null || id.equals("prison_v1"),w.id,
          "Black hole behavior requires the Prison profile");
      JsonFields.require(weapons.put(w.id, w) == null, w.id, "duplicate weapon");
      levels += w.levels.size();
    }
    JsonFields.require(
        weapons.size() == count(counts, "weaponFamilies")
            && levels == count(counts, "weaponLevels"), "weapons", "weapon family/level count");
    Map<String, JsonObject> deltas = new LinkedHashMap<>();
    for (JsonElement e : obj(docs, "mob-attributes-adopted").getAsJsonArray("families")) {
      JsonObject f = e.getAsJsonObject();
      String name = f.get("name").getAsString();
      JsonFields.require(
          deltas.put(name, f) == null, name, "duplicate attributes");
      validateChanges(name, f.getAsJsonArray("changes"));
    }
    Map<String, MobSpawnRule> spawns = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> entry : obj(docs, "mob-combat-adopted")
        .getAsJsonObject("spawn_profiles").entrySet())
      spawns.put(entry.getKey(), new MobSpawnRule(entry.getValue().getAsJsonObject(), "spawn/" + entry.getKey()));
    JsonFields.require(!docs.containsKey("prison-enemies") || id.equals("prison_v1"),id,
        "Prison enemy inputs require the Prison profile");
    PrisonEnemyContent prisonEnemies=docs.containsKey("prison-enemies")
        ?new PrisonEnemyContent(obj(docs,"prison-enemies")):null;
    Map<String, MobDefinition> mobs = new LinkedHashMap<>();
    for (JsonElement e : obj(docs, "mob-combat-adopted").getAsJsonArray("mobs")) {
      JsonObject c = e.getAsJsonObject();
      String name = c.get("name").getAsString();
      JsonFields.require(deltas.containsKey(name), name, "missing attributes");
      JsonObject attributes=deltas.get(name);
      if(prisonEnemies!=null) {
        c=prisonEnemies.combat(name,c);attributes=prisonEnemies.attributes(name,attributes);
      }
      String spawn = JsonFields.string(c, "spawn_profile", name);
      JsonFields.require(spawns.containsKey(spawn), name, "unknown spawn profile");
      JsonFields.require(!c.has("melee_slowness") || id.equals("prison_v1"),name,
          "Melee slowness requires the Prison profile");
      MobDefinition m = new MobDefinition(c, attributes, spawns.get(spawn),
          "mob-combat-adopted/mobs/" + mobs.size());
      JsonFields.require(id.equals("prison_v1") || m.deathBlast==null && !c.has("melee_enabled")
          && m.skill.kind!=MobSkill.Kind.THROWN_ITEM && !m.skill.linearBlast && m.damageSummons==null
          && !(c.has("traits") && c.getAsJsonObject("traits").has("proximity_invisibility_radius")),name,"Prison combat extension in another profile");
      JsonFields.require(mobs.put(name, m) == null, name, "duplicate mob");
    }
    JsonFields.require(mobs.size() == count(counts, "mobFamilies"), "mobs", "mob family count");
    Map<String, JsonObject> variants = new LinkedHashMap<>();
    for (JsonElement e : obj(docs, "mob-visuals-adopted").getAsJsonArray("variants")) {
      JsonObject v = e.getAsJsonObject();
      String key = v.get("id").getAsString();
      JsonFields.require(
          mobs.containsKey(v.get("mob").getAsString()) && variants.put(key, v) == null,
          key,
          "invalid visual reference");
    }
    JsonFields.require(variants.size() == count(counts, "visuals"), "visuals", "appearance count");
    Map<String, List<RoundDefinition>> rounds = new LinkedHashMap<>();
    int waveCount = 0;
    for (String difficulty : Arrays.asList("normal", "hard", "rip")) {
      List<RoundDefinition> rs = new ArrayList<>();
      int total = 0;
      for (JsonElement e : obj(docs, "rounds-designed-" + difficulty).getAsJsonArray("rounds")) {
        RoundDefinition r =
            new RoundDefinition(e.getAsJsonObject(), difficulty + "/rounds/" + rs.size());
        JsonFields.require(r.round == rs.size() + 1, difficulty, "round numbering");
        for (RoundDefinition.Wave w : r.waves) {
          waveCount++;
          JsonFields.require(w.variantQuotas.isEmpty() || id.equals("prison_v1"),difficulty,
              "Mixed per-wave visuals require the Prison profile");
          Set<String> visualFamilies=new HashSet<>(w.variants.keySet());visualFamilies.addAll(w.variantQuotas.keySet());
          JsonFields.require(w.quotas.keySet().equals(visualFamilies), difficulty, "missing per-wave visual");
          for (String mob : w.quotas.keySet()) {
            JsonFields.require(mobs.containsKey(mob), difficulty, "unknown mob " + mob);
            Collection<String> selected=w.variantQuotas.containsKey(mob)?w.variantQuotas.get(mob).keySet()
                :Collections.singleton(w.variants.get(mob));
            for(String visual:selected) {
              JsonObject v = variants.get(visual);
              JsonFields.require(v != null && v.get("mob").getAsString().equals(mob),difficulty,"wrong visual family");
            }
            JsonObject factors =
                obj(docs, "wave-design")
                    .getAsJsonObject("provisional_difficulty_modifiers")
                    .getAsJsonObject(difficulty);
            MobDefinition.Attributes a =
                mobs.get(mob)
                    .attributes(
                        difficulty,
                        r.round,
                        w.index,
                        factors.get("movement").getAsDouble(),
                        factors.get("final_attack_damage").getAsDouble(),
                        false);
            JsonFields.require(
                a.health > 0 && a.movement > 0 && a.armor >= 0,
                difficulty,
                "invalid spawn attributes");
          }
        }
        rs.add(r);
        total += r.scheduledCount;
      }
      int expected = count(JsonFields.object(counts, "scheduledTotals", "counts"), difficulty);
      JsonFields.require(rs.size() == count(counts, "roundsPerDifficulty") && total == expected, difficulty, "round count/quota sum");
      rounds.put(difficulty, Collections.unmodifiableList(rs));
    }
    JsonFields.require(waveCount == count(counts, "waves"), "rounds", "wave count");
    validateTexts(docs);
    validateSpatial(obj(docs, "spatial-adopted"), JsonFields.object(counts, "spatial", "counts"));
    validateFixedRules(docs, weapons, counts);
    return new ProfileSnapshot(
        id,
        sha256(fingerprint.toString().getBytes(StandardCharsets.UTF_8)),
        weapons,
        mobs,
        rounds,
        docs);
  }

  private void validateChanges(String name, JsonArray changes) {
    int previous = -1;
    for (JsonElement e : changes) {
      JsonObject c = e.getAsJsonObject();
      int r = JsonFields.integer(c, "round_as_stated", name),
          w =
              c.get("wave_as_stated").isJsonNull()
                  ? JsonFields.integer(c, "source_default_wave", name)
                  : JsonFields.integer(c, "wave_as_stated", name);
      int position = r * 100 + w;
      JsonFields.require(
          r >= 1 && r <= 30 && w >= 1 && position > previous, name, "attribute delta order");
      previous = position;
    }
  }

  private void validateTexts(Map<String, JsonElement> docs) {
    Map<String, JsonObject> texts = new LinkedHashMap<>();
    for (String name : Arrays.asList("ui-catalog", "engineering-messages"))
      for (JsonElement e : obj(docs, name).getAsJsonArray("entries")) {
        JsonObject t = e.getAsJsonObject();
        String key = t.get("key").getAsString();
        JsonFields.require(texts.put(key, t) == null, key, "duplicate text key");
        JsonFields.require(
            tokens(t.get("en_us").getAsString()).equals(tokens(t.get("zh_cn").getAsString())),
            key,
            "bilingual placeholder mismatch");
      }
    Set<String> availableTokens = new TreeSet<>();
    for (JsonObject t : texts.values())
      availableTokens.addAll(tokens(t.get("en_us").getAsString()));
    Set<String> resolvers = new TreeSet<>();
    for (JsonElement e : obj(docs, "text-resolvers").getAsJsonArray("resolvers"))
      JsonFields.require(
          resolvers.add(e.getAsJsonObject().get("token").getAsString()),
          "text-resolvers",
          "duplicate token");
    JsonFields.require(availableTokens.equals(resolvers), "text-resolvers", "token coverage");
    for (JsonElement e : obj(docs, "event-bindings").getAsJsonArray("bindings")) {
      JsonObject b = e.getAsJsonObject();
      String key = b.get("text_key").getAsString();
      JsonFields.require(texts.containsKey(key), key, "unknown event template");
      Set<String> required = new TreeSet<>();
      for (JsonElement p : b.getAsJsonArray("required_placeholders")) required.add(p.getAsString());
      JsonFields.require(
          required.equals(tokens(texts.get(key).get("en_us").getAsString())),
          key,
          "event token mismatch");
    }
    for (JsonElement e : obj(docs, "reason-codes").getAsJsonArray("codes")) {
      String key = e.getAsJsonObject().get("default_text_key").getAsString();
      JsonFields.require(
          key.equals("none") || texts.containsKey(key), key, "unknown reason template");
    }
    validateUiReferences(obj(docs, "ui-layouts"), texts, "ui-layouts");
    validateUiReferences(obj(docs, "holograms-adopted"), texts, "holograms-adopted");
  }

  private void validateUiReferences(JsonElement node, Map<String, JsonObject> texts, String path) {
    if (node.isJsonObject())
      for (Map.Entry<String, JsonElement> e : node.getAsJsonObject().entrySet()) {
        String k = e.getKey();
        JsonElement v = e.getValue();
        if ((k.endsWith("_key")
            || k.equals("line_keys")
            || k.equals("description_keys")
            || k.equals("name_by_state"))) {
          if (v.isJsonPrimitive())
            JsonFields.require(texts.containsKey(v.getAsString()), path + "/" + k, "unknown text");
          else if (v.isJsonArray())
            for (JsonElement s : v.getAsJsonArray())
              JsonFields.require(
                  texts.containsKey(s.getAsString()), path + "/" + k, "unknown text");
          else if (v.isJsonObject())
            for (Map.Entry<String, JsonElement> s : v.getAsJsonObject().entrySet())
              JsonFields.require(
                  texts.containsKey(s.getValue().getAsString()), path + "/" + k, "unknown text");
        } else validateUiReferences(v, texts, path + "/" + k);
      }
    else if (node.isJsonArray())
      for (JsonElement e : node.getAsJsonArray()) validateUiReferences(e, texts, path);
  }

  private void validateSpatial(JsonObject spatial, JsonObject counts) {
    Set<String> regions = ids(spatial, "regions", count(counts, "regions")),
        doors = ids(spatial, "doors", count(counts, "doors")),
        windows = ids(spatial, "windows", count(counts, "windows"));
    ids(spatial, "chest_sites", count(counts, "chest_sites"));
    ids(spatial, "interactions", count(counts, "interactions"));
    for (JsonElement e : spatial.getAsJsonArray("doors")) {
      JsonObject d = e.getAsJsonObject();
      for (JsonElement region : d.getAsJsonArray("regions"))
        JsonFields.require(regions.contains(region.getAsString()), "door", "unknown region");
      JsonFields.require(
          d.getAsJsonArray("closed_blocks").size() == d.getAsJsonArray("open_blocks").size(),
          "door",
          "block mismatch");
    }
    for (JsonElement e : spatial.getAsJsonArray("windows")) {
      JsonObject w = e.getAsJsonObject();
      JsonFields.require(
          regions.contains(w.get("region_id").getAsString())
              && w.getAsJsonArray("board_blocks").size() > 0,
          "window",
          "invalid geometry");
    }
  }

  private Set<String> ids(JsonObject doc, String key, int expected) {
    Set<String> ids = new LinkedHashSet<>();
    for (JsonElement e : doc.getAsJsonArray(key))
      JsonFields.require(
          ids.add(
              JsonFields.string(
                  e.getAsJsonObject(), key.equals("chest_sites") ? "site_id" : "id", key)),
          key,
          "duplicate id");
    JsonFields.require(ids.size() == expected, key, "unexpected count");
    return ids;
  }

  private void validateFixedRules(
      Map<String, JsonElement> docs, Map<String, WeaponDefinition> weapons, JsonObject counts) {
    JsonObject r = obj(docs, "revive-death").getAsJsonObject("user_fixed");
    JsonFields.require(
        r.get("radius_squared").getAsInt() == 4
            && !r.get("line_of_sight_required").getAsBoolean()
            && r.get("invulnerability_ticks").getAsInt() == 60
            && r.get("fast_revive_always_effective").getAsBoolean(),
        "revive-death",
        "user rules drift");
    JsonObject pool = obj(docs, "chest-migration").getAsJsonObject("prize_pool");
    int skillPrizes = pool.has("skills") ? JsonFields.array(pool,"skills","chest").size() : 0;
    JsonFields.require(pool.getAsJsonArray("weapons").size()+skillPrizes == count(counts, "chestPool"), "chest", "pool size");
    if (docs.containsKey("prison-skills"))
      JsonFields.require(obj(docs,"prison-skills").getAsJsonArray("skills").size()
          ==count(counts,"skillFamilies"),"skills","skill family count");
    for (JsonElement e : pool.getAsJsonArray("weapons")) {
      String w = e.getAsString();
      JsonFields.require(
          weapons.containsKey(w)
              && !w.equals("knife")
              && !w.equals("pistol")
              && pool.getAsJsonObject("weights").get(w).getAsInt() == 1,
          "chest",
          "invalid uniform pool");
    }
    JsonFields.require(
        obj(docs, "effects-adopted").getAsJsonArray("events").size() == count(counts, "effectEvents"),
        "effects",
        "effect event count");
    JsonFields.require(
        obj(docs, "particle-presets").getAsJsonObject("presets").size() == count(counts, "particlePresets"),
        "particles",
        "particle preset count");
  }

  private static int count(JsonObject counts, String key) {
    int value = JsonFields.integer(counts, key, "manifest/expectedCounts");
    JsonFields.require(value > 0, key, "expected count must be positive");
    return value;
  }

  private static Set<String> tokens(String s) {
    Set<String> out = new TreeSet<>();
    Matcher m = TOKEN.matcher(s);
    while (m.find()) out.add(m.group(1));
    return out;
  }

  private static JsonObject obj(Map<String, JsonElement> d, String n) {
    JsonElement e = d.get(n);
    if (e == null || !e.isJsonObject()) throw new DefinitionException(n, "missing object");
    return e.getAsJsonObject();
  }

  private byte[] read(String path) {
    try (InputStream in = source.open(path);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        out.write(buf, 0, n);
        if (out.size() > 32 * 1024 * 1024) throw new IOException("resource exceeds 32 MiB");
      }
      return out.toByteArray();
    } catch (IOException e) {
      throw new DefinitionException(path, "cannot read", e);
    }
  }

  private static JsonElement parse(byte[] bytes, String path) {
    try {
      return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
    } catch (RuntimeException e) {
      throw new DefinitionException(path, "invalid JSON", e);
    }
  }

  public static String sha256(byte[] b) {
    try {
      StringBuilder s = new StringBuilder();
      for (byte v : MessageDigest.getInstance("SHA-256").digest(b))
        s.append(String.format(Locale.ROOT, "%02x", v & 255));
      return s.toString();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}

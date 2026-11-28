package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;

/** Frozen adopted effect registry. Color descriptions never become a server RGB override. */
public final class EffectContent {
  public static String powerupPickup(PowerupContent.Kind kind) {
    return kind == PowerupContent.Kind.MAX_AMMO ? "powerup.pickup"
        : "powerup.pickup." + kind.id;
  }

  public enum Geometry {
    LINE,
    ACTUAL_HIT_RAY,
    ACTUAL_PELLET_LINES,
    PROJECTILE_POSITION,
    POINT,
    HIT_POINT,
    HORIZONTAL_RING,
    DOUBLE_HELIX,
    SEGMENTED_CHAIN
  }

  public static final class Preset {
    public final String id, particle, colorFamily;
    public final Geometry geometry;
    public final Vec3 offset;
    public final double speed, step, radiusStart, radiusEnd, radius, height, turns, jitter;
    public final int count, maxPoints, duration, interval, samples, strandSamples;
    public final boolean conditional;
    private final int[] data;

    private Preset(String id, JsonObject o) {
      this.id = id;
      particle = JsonFields.string(o, "particle_1_8", id);
      geometry = Geometry.valueOf(JsonFields.string(o, "geometry", id).toUpperCase(Locale.ROOT));
      count = positive(o, "count_per_point", id);
      maxPoints = positive(o, "max_points", id);
      JsonFields.require(count <= 160 && maxPoints <= 4096, id, "particle cap outside bounds");
      JsonArray xyz = JsonFields.array(o, "offset", id);
      JsonFields.require(xyz.size() == 3, id, "offset must have three numbers");
      double[] n = new double[3];
      for (int i = 0; i < 3; i++) {
        JsonObject f = new JsonObject();
        f.add("n", xyz.get(i));
        n[i] = JsonFields.number(f, "n", id);
        JsonFields.require(n[i] >= 0, id, "negative random offset");
      }
      offset = new Vec3(n[0], n[1], n[2]);
      speed = JsonFields.number(o, "speed", id);
      JsonFields.require(speed >= 0 && speed <= Float.MAX_VALUE, id, "invalid particle speed");
      JsonArray a = JsonFields.array(o, "packet_data", id);
      data = new int[a.size()];
      for (int i = 0; i < data.length; i++) {
        JsonObject f = new JsonObject();
        f.add("n", a.get(i));
        data[i] = JsonFields.integer(f, "n", id);
      }
      JsonElement d = JsonFields.field(o, "duration_ticks", id);
      conditional = d.isJsonPrimitive() && d.getAsJsonPrimitive().isString();
      if (conditional) {
        JsonFields.require(
            d.getAsString().equals("until impact or projectile removal")
                || d.getAsString().equals("while valid rescue owner"),
            id,
            "unknown conditional lifetime");
        duration = 1;
      } else duration = positive(o, "duration_ticks", id);
      interval = o.has("interval_ticks") ? positive(o, "interval_ticks", id) : 1;
      JsonFields.require(duration <= 1200 && interval <= 1200, id, "unbounded effect clock");
      step = value(o, "step_blocks", 0, id);
      radiusStart = value(o, "radius_start", 0, id);
      radiusEnd = value(o, "radius_end", 0, id);
      radius = value(o, "radius", 0, id);
      height = value(o, "height", 0, id);
      turns = value(o, "turns", 0, id);
      jitter = value(o, "transverse_jitter", 0, id);
      samples = o.has("samples") ? positive(o, "samples", id) : 1;
      strandSamples = o.has("samples_per_strand") ? positive(o, "samples_per_strand", id) : 2;
      JsonFields.require(
          samples <= 4096 && strandSamples <= 2048 && strandSamples >= 2,
          id,
          "invalid geometry samples");
      if (geometry == Geometry.LINE
          || geometry == Geometry.ACTUAL_HIT_RAY
          || geometry == Geometry.ACTUAL_PELLET_LINES
          || geometry == Geometry.SEGMENTED_CHAIN)
        JsonFields.require(step > 0, id, "ray step required");
      JsonObject color = JsonFields.object(o, "color", id);
      colorFamily = JsonFields.string(color, "family_zh", id);
      JsonFields.require(
          JsonFields.string(color, "mode", id).equals("native_1_8_9_texture_and_tint")
              && JsonFields.field(color, "server_rgb_override", id).isJsonNull(),
          id,
          "native palette must not be replaced by RGB");
    }

    public int[] data() {
      return data.clone();
    }

    public int frames() {
      return conditional ? 1 : (duration - 1) / interval + 1;
    }

    public int frameCap(int index) {
      if (index < 0 || index >= frames()) throw new IllegalArgumentException("effect frame index");
      return maxPoints / frames() + (index < maxPoints % frames() ? 1 : 0);
    }
  }

  public static final class Event {
    public final String id, sound;
    public final float volume, pitch;
    public final int delay, repeats, gap, soundPriority;
    public final double soundRadiusSquared;
    public final boolean listenerPosition, arenaAll, buyerOnly, terminal, skipTerminal;
    public final List<String> presets;

    private Event(
        JsonObject o, Set<String> silent, Map<String, Preset> particles, List<String> priorities) {
      id = JsonFields.string(o, "id", "effects/events");
      JsonElement s = JsonFields.field(o, "bukkit_sound_1_8", id);
      String soundName = s.isJsonNull() ? null : JsonFields.string(o, "bukkit_sound_1_8", id);
      double v = JsonFields.number(o, "volume", id), p = JsonFields.number(o, "pitch", id);
      JsonFields.require(v >= 0 && v <= 16 && p > 0 && p <= 255.0 / 63, id, "invalid sound mix");
      volume = (float) v;
      pitch = (float) p;
      sound = silent.contains(id) ? null : soundName;
      delay = JsonFields.integer(o, "delay_ticks", id);
      repeats = positive(o, "repeats", id);
      JsonFields.require(
          delay >= 0 && delay <= 1200 && repeats <= 64, id, "invalid sound schedule");
      gap =
          Math.max(
              2,
              o.has("minimum_interval_per_emitter_ticks")
                  ? positive(o, "minimum_interval_per_emitter_ticks", id)
                  : 2);
      String position = JsonFields.string(o, "position", id);
      JsonFields.require(
          position.equals("event_position") || position.equals("listener"),
          id,
          "unknown sound origin");
      listenerPosition = position.equals("listener");
      String listeners = JsonFields.string(o, "listeners", id);
      arenaAll = listeners.equals("arena_all");
      JsonFields.require(
          arenaAll || listeners.equals("arena_nearby_24") || listeners.equals("arena_nearby_16"),
          id,
          "unknown receiver policy");
      soundRadiusSquared = listeners.equals("arena_nearby_16") ? 256 : 576;
      buyerOnly =
          id.equals("shop.no_money") || id.equals("shop.invalid") || id.equals("shop.cooldown");
      terminal = id.equals("match.win") || id.equals("match.lose");
      skipTerminal =
          o.has("skip_if_match_terminal") && o.get("skip_if_match_terminal").getAsBoolean();
      String group = id.substring(0, id.indexOf('.'));
      if (group.equals("rescue")) group = "player";
      if (group.equals("door")
          || group.equals("power")
          || group.equals("ultimate")
          || group.equals("team_machine")
          || group.equals("powerup")) group = "shop";
      int priority = priorities.indexOf(group);
      JsonFields.require(priority >= 0, id, "unknown sound priority");
      soundPriority = priority;
      LinkedHashSet<String> selected = new LinkedHashSet<>();
      JsonElement direct = JsonFields.field(o, "particle_profile", id);
      if (!direct.isJsonNull()) selected.add(JsonFields.string(o, "particle_profile", id));
      // Mob color bindings list possible variants, rather than particles to stack on every mob.
      if (!id.equals("mob.skill") && !id.equals("mob.split")) {
        for (JsonElement e :
            JsonFields.array(JsonFields.object(o, "color_binding", id), "particle_profiles", id))
          selected.add(e.getAsString());
      }
      for (String preset : selected)
        JsonFields.require(particles.containsKey(preset), id, "unknown particle preset " + preset);
      presets = Collections.unmodifiableList(new ArrayList<>(selected));
    }
  }

  public final Map<String, Preset> presets;
  public final Map<String, Event> events;
  public final Map<String, String> weaponEvents;
  public final Map<String, Map<String, String>> mobBindings;
  public final Map<String, String> interactions;
  public final int particleBudget, packetBudget, soundBudget, ambientInterval, ambientPoints, ambientBudget;
  public final double particleRadiusSquared;

  public EffectContent(
      JsonObject effects, JsonObject particles, Set<String> weapons, Set<String> mobs) {
    Set<String> allowed =
        new LinkedHashSet<>(strings(JsonFields.array(particles, "allowed_types", "particles")));
    Map<String, Preset> p = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> e :
        JsonFields.object(particles, "presets", "particles").entrySet()) {
      Preset preset = new Preset(e.getKey(), e.getValue().getAsJsonObject());
      JsonFields.require(allowed.contains(preset.particle), preset.id, "unapproved particle type");
      p.put(preset.id, preset);
    }
    presets = Collections.unmodifiableMap(p);
    Set<String> silent =
        new HashSet<>(strings(JsonFields.array(effects, "silent_events", "effects")));
    Set<String> requiredSilent =
        new HashSet<>(
            Arrays.asList(
                "weapon.reload_end",
                "weapon.empty",
                "weapon.headshot",
                "rescue.start",
                "rescue.progress",
                "rescue.cancel",
                "rescue.success"));
    JsonFields.require(silent.containsAll(requiredSilent), "effects", "user silence rules missing");
    JsonObject mix = JsonFields.object(effects, "mix_limits", "effects");
    List<String> priority = strings(JsonFields.array(mix, "priority", "effects/mix"));
    Map<String, Event> ev = new LinkedHashMap<>();
    for (JsonElement e : JsonFields.array(effects, "events", "effects")) {
      Event event = new Event(e.getAsJsonObject(), silent, presets, priority);
      JsonFields.require(ev.put(event.id, event) == null, event.id, "duplicate effect event");
    }
    JsonFields.require(ev.keySet().containsAll(silent), "effects", "unknown silence event");
    for (String terminal : Arrays.asList("match.win", "match.lose")) {
      Event e = ev.get(terminal);
      JsonFields.require(
          e != null && "ENDERDRAGON_DEATH".equals(e.sound) && e.arenaAll && e.listenerPosition,
          terminal,
          "terminal dragon sound contract");
    }
    events = Collections.unmodifiableMap(ev);
    Map<String, String> w = bindings(JsonFields.object(effects, "weapon_profiles", "effects"));
    JsonFields.require(w.keySet().equals(weapons), "effects", "weapon coverage mismatch");
    for (String event : w.values())
      JsonFields.require(events.containsKey(event), "effects", "unknown weapon event");
    weaponEvents = Collections.unmodifiableMap(w);
    Map<String, Map<String, String>> mb = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> e :
        JsonFields.object(particles, "mob_event_bindings", "particles").entrySet()) {
      Map<String, String> b = bindings(e.getValue().getAsJsonObject());
      for (String preset : b.values())
        JsonFields.require(
            preset == null || presets.containsKey(preset), e.getKey(), "unknown mob preset");
      mb.put(e.getKey(), Collections.unmodifiableMap(b));
    }
    JsonFields.require(mb.keySet().equals(mobs), "particles", "mob coverage mismatch");
    mobBindings = Collections.unmodifiableMap(mb);
    Map<String, String> i =
        bindings(JsonFields.object(particles, "interaction_bindings", "particles"));
    for (String preset : i.values())
      JsonFields.require(
          preset == null || presets.containsKey(preset), "particles", "unknown interaction preset");
    interactions = Collections.unmodifiableMap(i);
    JsonObject b = JsonFields.object(particles, "budgets", "particles");
    particleBudget = positive(b, "per_listener_particles_per_tick", "particles/budgets");
    packetBudget = positive(b, "per_listener_packets_per_tick", "particles/budgets");
    soundBudget = positive(mix, "per_listener_sounds_per_tick", "effects/mix");
    ambientInterval = positive(b, "ambient_interval_ticks", "particles/budgets");
    ambientBudget = positive(b, "ambient_reserved_particles_per_tick", "particles/budgets");
    JsonFields.require(ambientBudget <= particleBudget, "particles/budgets", "ambient reserve exceeds total budget");
    ambientPoints = positive(b, "ambient_max_points", "particles/budgets");
    double r = JsonFields.number(b, "visible_radius_blocks", "particles/budgets");
    JsonFields.require(
        r > 0
            && r <= 32
            && particleBudget <= 160
            && packetBudget <= 96
            && soundBudget <= 6
            && ambientPoints <= 2,
        "particles/budgets",
        "render budget exceeds contract");
    particleRadiusSquared = r * r;
  }

  private static Map<String, String> bindings(JsonObject o) {
    Map<String, String> result = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> e : o.entrySet())
      result.put(
          e.getKey(),
          e.getValue().isJsonNull() ? null : JsonFields.string(o, e.getKey(), "bindings"));
    return result;
  }

  private static List<String> strings(JsonArray a) {
    List<String> result = new ArrayList<>();
    for (JsonElement e : a) {
      JsonFields.require(
          e.isJsonPrimitive() && e.getAsJsonPrimitive().isString(),
          "effects",
          "string array required");
      result.add(e.getAsString());
    }
    return result;
  }

  private static int positive(JsonObject o, String key, String path) {
    int n = JsonFields.integer(o, key, path);
    JsonFields.require(n > 0, path + "/" + key, "positive value required");
    return n;
  }

  private static double value(JsonObject o, String key, double fallback, String path) {
    double n = o.has(key) ? JsonFields.number(o, key, path) : fallback;
    JsonFields.require(n >= 0 && n <= 4096, path + "/" + key, "invalid geometry scalar");
    return n;
  }

  /** A missing family binding means deliberately no visual, never all possible color variants. */
  public List<Preset> particles(String eventId, String mob) {
    LinkedHashSet<String> result = new LinkedHashSet<>();
    if (eventId.startsWith("mob.")) {
      Map<String, String> family = mobBindings.get(mob);
      if (family == null) throw new IllegalArgumentException("Unknown effect mob " + mob);
      String role = eventId.substring(4);
      if (role.equals("split")) role = "child_spawn";
      if (!Arrays.asList("hit", "death", "ambient", "skill", "child_spawn").contains(role))
        throw new IllegalArgumentException("Unknown mob effect role");
      String preset = family.get(role);
      if (preset != null) result.add(preset);
    } else {
      Event event = events.get(eventId);
      if (event == null) throw new IllegalArgumentException("Unknown effect event " + eventId);
      result.addAll(event.presets);
      String binding =
          eventId.equals("shop.success")
                  || eventId.equals("team_machine.purchase")
                  || eventId.equals("ultimate.purchase")
              ? "purchase_success"
              : eventId.replace('.', '_');
      String preset = interactions.get(binding);
      if (preset != null) result.add(preset);
    }
    List<Preset> selected = new ArrayList<>();
    for (String id : result) selected.add(presets.get(id));
    return Collections.unmodifiableList(selected);
  }
}

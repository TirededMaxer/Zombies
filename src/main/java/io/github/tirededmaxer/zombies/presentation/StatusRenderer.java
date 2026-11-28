package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.economy.PowerupController.Buff;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Frozen native status models. No health/expiry/geometry authority is inferred from their names.
 */
public final class StatusRenderer {
  public static final class Model {
    public final UUID owner;
    public final String role, name;
    public final Vec3 at;
    public final long sourceGeneration;
    public final double fraction;
    public final LegacyPacketFactory.Role type;
    private final String expiredName;

    private Model(
        UUID owner,
        String role,
        String name,
        Vec3 at,
        long generation,
        double fraction,
        LegacyPacketFactory.Role type) {
      this(owner, role, name, at, generation, fraction, type, name);
    }

    private Model(UUID owner, String role, String name, Vec3 at, long generation,
        double fraction, LegacyPacketFactory.Role type, String expiredName) {
      this.owner = owner;
      this.role = role;
      this.name = name;
      this.at = at;
      sourceGeneration = generation;
      this.fraction = fraction;
      this.type = type;
      this.expiredName = expiredName;
    }

    public Model positioned(Vec3 anchor) {
      return new Model(owner, role, name, anchor, sourceGeneration, fraction, type, expiredName);
    }

    public Model cleared() {
      return new Model(owner, role, expiredName, at, sourceGeneration, 1, type, expiredName);
    }

    public LegacyPacketFactory.Metadata metadata() {
      if (type == LegacyPacketFactory.Role.ARMOR_STAND) return LegacyPacketFactory.hologram(name);
      Map<Integer, Object> values = new TreeMap<>();
      values.put(0, (byte) 0x20);
      values.put(2, name);
      values.put(3, (byte) 0);
      values.put(4, (byte) 1);
      values.put(6, (float) (300D * fraction));
      values.put(7, 0);
      values.put(8, (byte) 0);
      values.put(9, (byte) 0);
      for (int i = 17; i <= 19; i++) values.put(i, 0);
      // Vanilla 1.8.9 RenderWither scale = 2 - (Invul - partialTicks) / 440.
      // 881 keeps the shield below 1/440 scale; 1000 still renders a visible shell.
      values.put(20, 881);
      return LegacyPacketFactory.watcher(LegacyPacketFactory.Role.WITHER, values);
    }

    public LegacyViewerResources.LivingView nativeView() {
      return new LegacyViewerResources.LivingView(
          type, at, 0, 0, 0, metadata(), Arrays.asList(null, null, null, null, null), null);
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final TextCatalog texts;

  public StatusRenderer(ProfileSnapshot profile) {
    this.profile = Objects.requireNonNull(profile);
    texts = new TextCatalog(profile);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Status renderer off owner");
  }

  private UUID owner(UUID match, String role) {
    return UUID.nameUUIDFromBytes((match + "/status/" + role).getBytes(StandardCharsets.UTF_8));
  }

  public Model buff(UUID match, String locale, Vec3 viewerFeet, List<Buff> buffs, long now) {
    primary();
    Checks.require(now >= 0, "Negative status time");
    Objects.requireNonNull(viewerFeet);
    List<Buff> active = new ArrayList<>();
    for (Buff buff : buffs) {
      Checks.require(buff.duration > 0 && buff.generation > 0 && buff.end >= 0,
          "Invalid current buff snapshot");
      if (now < buff.end && buff.kind != io.github.tirededmaxer.zombies.definition.PowerupContent.Kind.MAX_AMMO)
        active.add(buff);
    }
    active.sort(Comparator.comparingInt(b -> b.kind.ordinal()));
    if (active.isEmpty()) return null;
    List<String> labels = new ArrayList<>();
    List<String> expiredLabels = new ArrayList<>();
    long generation = 0;
    for (Buff buff : active) {
      long remaining = buff.end - now;
      Checks.require(remaining <= buff.duration, "Buff snapshot time precedes activation");
      Map<String, TextCatalog.Value> context = new HashMap<>();
      context.put("effectName", TextCatalog.Value.styled(
          texts.render("Powerups/" + buff.kind.name() + "/Title", locale, Collections.emptyMap())));
      context.put("time", TextCatalog.Value.plain(HudRenderer.seconds(Math.toIntExact(remaining))));
      labels.add(texts.render("powerup.bossbar", locale, context));
      context.put("time", TextCatalog.Value.plain("0.0"));
      expiredLabels.add(texts.render("powerup.bossbar", locale, context));
      generation = Math.max(generation, buff.generation);
    }
    return new Model(owner(match, "team_buff"), "team_buff",
        String.join(" §7| §r", labels), viewerFeet.add(new Vec3(0, -16, 0)),
        generation, 1, LegacyPacketFactory.Role.WITHER, String.join(" §7| §r", expiredLabels));
  }

  public List<Model> downed(UUID match, String locale, Vec3 viewerFeet,
      io.github.tirededmaxer.zombies.player.PlayerSession player) {
    primary();
    if (player.life() != io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.DOWNED
        || player.downAnchor() == null || viewerFeet.distanceSquared(player.downAnchor()) > 48 * 48)
      return Collections.emptyList();
    Map<String, TextCatalog.Value> values = Collections.singletonMap("time",
        TextCatalog.Value.plain(HudRenderer.seconds(player.bleedRemaining())));
    List<Model> result = new ArrayList<>();
    List<String> keys = Arrays.asList("corpse.decoration", "corpse.prompt", "corpse.decoration", "corpse.timer");
    for (int i = 0; i < keys.size(); i++) {
      result.add(new Model(owner(match, "downed/" + player.id + "/" + i), "downed_hologram",
          texts.render(keys.get(i), locale, values), player.downAnchor().add(new Vec3(0, 2.5 - .28 * i, 0)),
          player.deathGeneration(), 1, LegacyPacketFactory.Role.ARMOR_STAND));
    }
    return result;
  }

  public static String health(double hp) {
    Checks.require(Checks.finite(hp, "Boss display health") >= 0, "Negative boss display health");
    return BigDecimal.valueOf(hp)
        .setScale(1, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }

  public Model boss(UUID match, String locale, Vec3 viewerFeet, Hostile hostile) {
    primary();
    Objects.requireNonNull(viewerFeet);
    Objects.requireNonNull(hostile);
    if (!hostile.alive()
        || !hostile.definition.boss()
        || viewerFeet.distanceSquared(hostile.feet()) > 1024) return null;
    Checks.require(
        profile.mobs.get(hostile.definition.name) == hostile.definition,
        "Foreign status hostile definition");
    Checks.require(
        hostile.id >= 0
            && hostile.attributes.health > 0
            && hostile.hp() <= hostile.attributes.health,
        "Invalid boss status authority");
    // Boss overhead indicator also accompanies the native Wither top bar: 20 red pipes in dark gray brackets.
    double fraction = hostile.hp() / hostile.attributes.health;
    int filled = Math.min(20, Math.max(1, (int) Math.ceil(fraction * 20)));
    StringBuilder bar = new StringBuilder();
    for (int i = 0; i < filled; i++) bar.append('|');
    if (filled < 20) bar.append("§8");
    for (int i = filled; i < 20; i++) bar.append('|');
    Vec3 at = new Vec3(hostile.feet().x, hostile.bounds().max.y + .35, hostile.feet().z);
    return new Model(
        owner(match, "boss/" + hostile.id),
        "boss_health",
        texts.render("boss.health", locale,
            Collections.singletonMap("health_bar", TextCatalog.Value.styled(bar.toString()))),
        at,
        hostile.id,
        hostile.hp() / hostile.attributes.health,
        LegacyPacketFactory.Role.ARMOR_STAND);
  }
}

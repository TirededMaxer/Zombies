package io.github.tirededmaxer.zombies.weapon;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import java.util.function.Predicate;

/** Actual attacks, delayed emissions and simulated rockets owned by one immutable match scope. */
public final class WeaponCombatService {
  public static final class Aim {
    public final Vec3 eye, direction;

    public Aim(Vec3 eye, Vec3 direction) {
      this.eye = Objects.requireNonNull(eye);
      this.direction = direction.normalize();
    }
  }

  public interface Port {
    ReasonCode guard(UUID actor, long connection, boolean formalAttack);

    default boolean meleeSwing(UUID actor) { return true; }

    PlayerSession roster(UUID actor);

    Aim aim(UUID actor);

    Map<Long, Hostile> hostiles();

    Predicate<BlockPos> ignoredBoards(Vec3 origin);

    void cancelConflicts(UUID actor);

    boolean doubleGold();

    boolean instaKill();

    default boolean canDamage(Shot shot, Hostile target) { return true; }

    default double weaknessPenalty(UUID player,long tick) { return 0; }

    /**
     * Business lifecycle: remove lethal entity/reserve children/update statistics synchronously.
     */
    void hit(Shot shot, Hostile target, DamageService.Result result, Vec3 point);

    void periodicHit(
        UUID owner,
        Hostile target,
        DamageService.Result result,
        StatusService.Kind kind,
        long tick);

    /** Queue immutable presentation data; actual packet failure must not throw back into combat. */
    void trace(Shot shot, Vec3 from, Vec3 to, String kind);

    void impulse(Hostile target, Vec3 summedCappedDelta);
  }

  public static final class Result {
    public final ReasonCode reason;
    public final long shotId;
    public final boolean reload;

    Result(ReasonCode reason, long shotId, boolean reload) {
      this.reason = reason;
      this.shotId = shotId;
      this.reload = reload;
    }
  }

  public static final class Shot {
    public final UUID owner, key, match;
    public final long id, parentId, connection;
    public final long lifeGeneration;
    public final Vec3 feet;
    public final WeaponDefinition weapon;
    public final int level;
    public final boolean flame, frozen, golden, megaCritical;
    public final Aim aim;
    private final Set<Long> statuses = new HashSet<>();

    Shot(
        UUID match,
        UUID owner,
        long connection,
        long id,
        long parent,
        WeaponDefinition weapon,
        int level,
        boolean flame,
        boolean frozen,
        boolean golden,
        boolean megaCritical,
        Aim aim,
        Vec3 feet,
        long lifeGeneration) {
      this.match = match;
      this.owner = owner;
      this.connection = connection;
      this.id = id;
      parentId = parent;
      this.weapon = weapon;
      this.level = level;
      this.flame = flame;
      this.frozen = frozen;
      this.golden = golden;
      this.megaCritical = megaCritical;
      this.aim = aim;
      this.feet = feet;
      this.lifeGeneration = lifeGeneration;
      key =
          UUID.nameUUIDFromBytes(
              (match + "/shot/" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
  }

  public enum EffectKind {
    ATTACK,
    RELOAD_START,
    ROCKET_MOVE,
    ROCKET_IMPACT
  }

  public static final class ResolvedPath {
    public final Vec3 start, end;

    private ResolvedPath(Vec3 start, Vec3 end) {
      this.start = start;
      this.end = end;
    }
  }

  /** Immutable presentation record captured after a committed weapon action. */
  public static final class EffectEvent {
    public final UUID match, owner, shotKey;
    public final long sequence, tick, shotId, parentId, connection, lifeGeneration;
    public final String weapon;
    public final int level;
    public final EffectKind kind;
    public final Vec3 anchor, eye, feet;
    public final List<ResolvedPath> paths;
    public final List<Vec3> hits;

    private EffectEvent(
        long sequence,
        long tick,
        Shot shot,
        EffectKind kind,
        Vec3 anchor,
        List<ResolvedPath> paths,
        List<Vec3> hits) {
      this.sequence = sequence;
      this.tick = tick;
      match = shot.match;
      owner = shot.owner;
      shotKey = shot.key;
      shotId = shot.id;
      parentId = shot.parentId;
      connection = shot.connection;
      lifeGeneration = shot.lifeGeneration;
      weapon = shot.weapon.id;
      level = shot.level;
      this.kind = kind;
      this.anchor = anchor;
      eye = shot.aim.eye;
      feet = shot.feet;
      this.paths = Collections.unmodifiableList(new ArrayList<>(paths));
      this.hits = Collections.unmodifiableList(new ArrayList<>(hits));
    }

    /** Reload feedback has its own identity without creating a shot or advancing shot randomness. */
    private EffectEvent(
        long sequence, long tick, UUID match, PlayerSession player,
        long connection, WeaponInstance weapon) {
      this.sequence = sequence;
      this.tick = tick;
      this.match = match;
      owner = player.id;
      shotKey = UUID.nameUUIDFromBytes((match + "/reload/" + sequence)
          .getBytes(java.nio.charset.StandardCharsets.UTF_8));
      shotId = 0;
      parentId = 0;
      this.connection = connection;
      lifeGeneration = player.deathGeneration();
      this.weapon = weapon.definition.id;
      level = weapon.level();
      kind = EffectKind.RELOAD_START;
      feet = player.feet();
      eye = feet.add(new Vec3(0, 1.62, 0));
      anchor = eye;
      paths = Collections.emptyList();
      hits = Collections.emptyList();
    }
  }

  private static final class Capture {
    final List<ResolvedPath> rays = new ArrayList<>(), chains = new ArrayList<>();
    final List<Vec3> hits = new ArrayList<>();
  }

  private static final class Receipt {
    final UUID actor, weapon;
    final long connection;
    final boolean explicitReload;
    final Result result;

    Receipt(UUID actor, UUID weapon, long connection, boolean explicitReload, Result result) {
      this.actor = actor;
      this.weapon = weapon;
      this.connection = connection;
      this.explicitReload = explicitReload;
      this.result = result;
    }
  }

  private static final class Burst {
    final Shot trigger;
    final UUID instance;
    final long generation, due;

    Burst(Shot trigger, WeaponInstance weapon, long due) {
      this.trigger = trigger;
      instance = weapon.id;
      generation = weapon.generation();
      this.due = due;
    }
  }

  private static final class Rocket {
    final Shot shot;
    final long born;
    Vec3 position;
    double traveled;

    Rocket(Shot shot, long born) {
      this.shot = shot;
      this.born = born;
      position = shot.aim.eye;
    }
  }

  private static final class BlackHole {
    final Shot shot;
    final long born;
    Vec3 position;
    double traveled;
    boolean stopped;
    BlackHole(Shot shot,long tick) {this.shot=shot;born=tick;position=shot.aim.eye;}
  }
  public static final class BlackHoleView {
    public final long id,bornTick;
    public final Vec3 position,velocity;
    private BlackHoleView(BlackHole hole) {
      id=hole.shot.id;bornTick=hole.born;position=hole.position;
      velocity=hole.stopped?new Vec3(0,0,0):hole.shot.aim.direction.scale(hole.shot.weapon.blackHole.speed);
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final Port port;
  private final RayQuery rays;
  private final DamageService damage;
  private final StatusService statuses;
  private final DeterministicRandom spread;
  private final Map<UUID, Receipt> receipts = new HashMap<>();
  private final List<Burst> bursts = new ArrayList<>();
  private final List<Rocket> rockets = new ArrayList<>();
  private final List<BlackHole> blackHoles=new ArrayList<>();
  private final Map<UUID, Long> punchReady = new HashMap<>();
  private final Map<Long, Vec3> impulses = new TreeMap<>();
  private final Set<String> fireFamily = new HashSet<>();
  private final List<EffectEvent> effects = new ArrayList<>();
  private final int flameTicks, frozenTicks;
  private final double frozenMovement;
  private long sequence, lastTick = -1;
  private long effectSequence, droppedEffects;
  private boolean closed;

  public WeaponCombatService(
      UUID match,
      ProfileSnapshot profile,
      CollisionWorld world,
      Port port,
      DeterministicRandom spread) {
    this.match = Objects.requireNonNull(match);
    this.port = Objects.requireNonNull(port);
    this.spread = Objects.requireNonNull(spread);
    rays = new RayQuery(world);
    damage = new DamageService(profile);
    statuses =
        new StatusService(
            damage,
            (actor, target, result, kind, tick) ->
                port.periodicHit(actor, target, result, kind, tick));
    JsonObject flame = null, frozen = null;
    for (JsonElement entry : profile.document("perks-player-adopted").getAsJsonArray("perks")) {
      JsonObject perk = entry.getAsJsonObject();
      String id = perk.get("id").getAsString();
      if (id.equals("flame_bullets")) flame = perk.getAsJsonObject("effect");
      if (id.equals("frozen_bullets")) frozen = perk.getAsJsonObject("effect");
    }
    flameTicks = flame==null ? 0 : flame.get("fire_ticks").getAsInt();
    frozenTicks = Objects.requireNonNull(frozen).get("duration_ticks").getAsInt();
    frozenMovement = frozen.get("speed_multiplier").getAsDouble();
    WeaponDefinition soaker=profile.weapons.get("zombie_soaker");
    if(soaker!=null)
      for(JsonElement family:soaker.options().getAsJsonArray("fire_family"))
        fireFamily.add(family.getAsString());
  }

  private void primary() {
    if (Thread.currentThread() != owner)
      throw new IllegalStateException("Weapon combat off owner thread");
  }

  private Result rejected(ReasonCode reason) {
    return new Result(reason, 0, false);
  }

  public Result fire(UUID request, UUID actor, long connection, UUID instance, long tick) {
    primary();
    Checks.nonnegative(tick, "attack tick");
    Objects.requireNonNull(request);
    if (closed) return rejected(ReasonCode.WRONG_STATE);
    ReasonCode guard = port.guard(actor, connection, true);
    if (guard != ReasonCode.OK) return rejected(guard);
    Receipt old = receipts.get(request);
    if (old != null)
      return old.actor.equals(actor)
              && old.weapon.equals(instance)
              && old.connection == connection
              && !old.explicitReload
          ? old.result
          : rejected(ReasonCode.STALE_SESSION);
    PlayerSession player = port.roster(actor);
    if (player == null
        || !player.connected()
        || player.permanentlyLeft()
        || player.life() != PlayerSession.LifeState.ALIVE) return rejected(ReasonCode.NOT_ALIVE);
    WeaponInstance weapon = player.loadout.selectedWeapon();
    if (weapon == null || !weapon.id.equals(instance)) return rejected(ReasonCode.INVALID_ITEM);
    if(weapon.definition.id.equals("black_hole_gun") && weapon.definition.blackHole==null)
      return rejected(ReasonCode.NOT_READY);
    if (weapon.reloadEndTick() >= 0) return rejected(ReasonCode.WRONG_STATE);
    if (!weapon.definition.melee() && tick < weapon.nextAttackTick()) return rejected(ReasonCode.COOLDOWN);
    if (!weapon.definition.melee() && weapon.clip() == 0) {
      if (weapon.reserve() == 0) return rejected(ReasonCode.NO_RESERVE);
      port.cancelConflicts(actor);
      ReasonCode reload = weapon.beginReload(tick);
      Result result = new Result(reload, 0, true);
      if (reload == ReasonCode.OK) {
        recordReload(player, weapon, connection, tick);
        receipts.put(request, new Receipt(actor, instance, connection, false, result));
      }
      return result;
    }
    Aim aim = Objects.requireNonNull(port.aim(actor));
    if (weapon.definition.melee() && !port.meleeSwing(actor)) return rejected(ReasonCode.OCCUPIED);
    port.cancelConflicts(actor);
    ReasonCode fired = weapon.fire(tick, player.loadout.hasPerk("quick_fire"));
    if (fired != ReasonCode.OK) return rejected(fired);
    Shot shot =
        shot(
            actor,
            connection,
            weapon.definition,
            weapon.level(),
            player.loadout.hasPerk("flame_bullets"),
            player.loadout.hasPerk("frozen_bullets"),
            aim,
            0);
    Result result = new Result(ReasonCode.OK, shot.id, false);
    receipts.put(request, new Receipt(actor, instance, connection, false, result));
    if (weapon.definition.id.equals("pistol") && weapon.level() == 1)
      bursts.add(new Burst(shot, weapon, tick + 1));
    emit(shot, tick, weapon);
    reloadWhenEmpty(player, weapon, connection, tick);
    return result;
  }

  /** Last actual emission starts reload immediately; no extra trigger or ammunition is granted. */
  private void reloadWhenEmpty(PlayerSession player, WeaponInstance weapon, long connection, long tick) {
    if (!weapon.definition.melee() && weapon.clip() == 0 && weapon.reserve() > 0
        && weapon.reloadEndTick() < 0 && weapon.beginReload(tick) == ReasonCode.OK)
      recordReload(player, weapon, connection, tick);
  }

  private void recordReload(PlayerSession player, WeaponInstance weapon, long connection, long tick) {
    effectSequence = Math.addExact(effectSequence, 1);
    if (effects.size() >= 4096) {
      droppedEffects = Math.addExact(droppedEffects, 1);
      return;
    }
    effects.add(new EffectEvent(effectSequence, tick, match, player, connection, weapon));
  }

  /** Explicit left-click reload: uses the same binding/receipt authority, never consumes spread. */
  public Result requestReload(UUID request, UUID actor, long connection, UUID instance, long tick) {
    primary();
    Objects.requireNonNull(request);
    Checks.nonnegative(tick, "reload tick");
    if (closed) return rejected(ReasonCode.WRONG_STATE);
    ReasonCode guard = port.guard(actor, connection, false);
    if (guard != ReasonCode.OK) return rejected(guard);
    Receipt old = receipts.get(request);
    if (old != null)
      return old.actor.equals(actor)
              && old.weapon.equals(instance)
              && old.connection == connection
              && old.explicitReload
          ? old.result
          : rejected(ReasonCode.STALE_SESSION);
    PlayerSession player = port.roster(actor);
    if (player == null
        || !player.connected()
        || player.permanentlyLeft()
        || player.life() != PlayerSession.LifeState.ALIVE) return rejected(ReasonCode.NOT_ALIVE);
    WeaponInstance weapon = player.loadout.selectedWeapon();
    if (weapon == null || !weapon.id.equals(instance) || weapon.definition.melee())
      return rejected(ReasonCode.INVALID_ITEM);
    if (weapon.reloadEndTick() >= 0) return rejected(ReasonCode.OCCUPIED);
    if (weapon.clip() == weapon.stats().clipCapacity) return rejected(ReasonCode.FULL_AMMO);
    if (weapon.reserve() == 0) return rejected(ReasonCode.NO_RESERVE);
    port.cancelConflicts(actor);
    ReasonCode reason = weapon.beginReload(tick);
    Result result = new Result(reason, 0, reason == ReasonCode.OK);
    if (reason == ReasonCode.OK) {
      recordReload(player, weapon, connection, tick);
      receipts.put(request, new Receipt(actor, instance, connection, true, result));
    }
    return result;
  }

  private Shot shot(
      UUID actor,
      long connection,
      WeaponDefinition definition,
      int level,
      boolean flame,
      boolean frozen,
      Aim aim,
      long parent) {
    PlayerSession player = Objects.requireNonNull(port.roster(actor), "Missing shot owner");
    return new Shot(
        match,
        actor,
        connection,
        Math.addExact(sequence, 1),
        parent,
        definition,
        level,
        flame,
        frozen,
        player.loadout.hasPerk("golden_bullets"),
        player.loadout.hasPerk("mega_critical_bullets"),
        aim,
        player.feet(),
        player.deathGeneration());
  }

  private void emit(Shot shot, long tick, WeaponInstance current) {
    sequence = shot.id;
    if(shot.weapon.blackHole!=null) {
      blackHoles.add(new BlackHole(shot,tick));
      port.trace(shot,shot.aim.eye,shot.aim.eye,"black_hole_spawn");
      return;
    }
    if (shot.weapon.id.equals("rocket_launcher")) {
      rockets.add(new Rocket(shot, tick));
      recordEffect(
          shot,
          tick,
          EffectKind.ATTACK,
          shot.aim.eye,
          Collections.emptyList(),
          Collections.emptyList());
      port.trace(shot, shot.aim.eye, shot.aim.eye, "rocket_spawn");
      return;
    }
    Capture capture = new Capture();
    try {
      for (int pellet = 0; pellet < shot.weapon.pellets; pellet++) {
        Vec3 direction = scatter(shot.aim.direction, shot.weapon.coneDegrees);
        List<RayQuery.HostileHit> hits =
            rays.hostiles(
                shot.aim.eye,
                direction,
                shot.weapon.range,
                shot.weapon.radius,
                new ArrayList<>(port.hostiles().values()),
                port.ignoredBoards(shot.aim.eye));
        RayQuery.BlockHit wall =
            rays.firstBlock(
                shot.aim.eye, direction, shot.weapon.range, port.ignoredBoards(shot.aim.eye));
        Vec3 end = wall == null ? shot.aim.eye.add(direction.scale(shot.weapon.range)) : wall.point;
        int hitCount = 0;
        for (RayQuery.HostileHit hit : hits) {
          if (shot.weapon.penetrationTargets > 0 && hitCount >= shot.weapon.penetrationTargets) break;
          if (!currentTarget(hit.hostile)) continue;
          hitCount++;
          if (shot.weapon.penetrationTargets == 1) end = hit.point;
          Vec3 chainCenter = hit.hostile.feet();
          DamageService.Result applied =
              hit(shot, hit.hostile, hit.point, pellet, "direct", 1, true, tick);
          if (applied.appliedHp > 0) capture.hits.add(hit.point);
          if (applied.appliedHp > 0 && shot.weapon.id.equals("zombie_zapper"))
            chain(shot, hit.hostile.id, chainCenter, tick, capture);
          if (applied.appliedHp > 0 && shot.weapon.id.equals("the_puncher"))
            punch(shot, current, tick, hit.hostile.id);
        }
        capture.rays.add(new ResolvedPath(shot.aim.eye, end));
        port.trace(shot, shot.aim.eye, end, "beam");
      }
      capture.rays.addAll(capture.chains);
      if (!shot.weapon.melee() || !capture.hits.isEmpty())
        recordEffect(
            shot,
            tick,
            EffectKind.ATTACK,
            shot.weapon.id.equals("the_puncher") ? shot.feet : shot.aim.eye,
            capture.rays,
            capture.hits);
    } finally {
      damage.releaseShot(shot.key);
    }
  }

  private Vec3 scatter(Vec3 direction, double cone) {
    if (cone == 0) return direction;
    double yaw =
        Math.atan2(-direction.x, direction.z)
            + (spread.nextDouble() * 2 - 1) * Math.toRadians(cone);
    double pitch = Math.asin(-direction.y) + (spread.nextDouble() * 2 - 1) * Math.toRadians(cone),
        cp = Math.cos(pitch);
    return new Vec3(-Math.sin(yaw) * cp, -Math.sin(pitch), Math.cos(yaw) * cp).normalize();
  }

  private boolean currentTarget(Hostile hostile) {
    return hostile.alive() && port.hostiles().get(hostile.id) == hostile;
  }

  private DamageService.Result hit(
      Shot shot,
      Hostile target,
      Vec3 point,
      int pellet,
      String part,
      double multiplier,
      boolean canHead,
      long tick) {
    boolean small =
        target.definition.name.equals("Magma Cube")
            || target.definition.name.equals("Silverfish")
            || target.definition.name.equals("Endermite");
    boolean head = canHead && CombatMath.headshot(target.bounds(), point, small);
    double family = 1;
    if (shot.weapon.melee()) multiplier*=Math.max(0,1-port.weaknessPenalty(shot.owner,tick)
        /shot.weapon.level(shot.level).damage);
    if (!port.canDamage(shot, target)) multiplier = 0;
    JsonObject options = shot.weapon.options();
    if (fireFamily.contains(target.definition.name) && options.has("fire_family_multiplier"))
      family = options.get("fire_family_multiplier").getAsDouble();
    DamageService.Result result =
        damage.direct(
            new DamageService.HitKey(shot.key, pellet, target.id, part),
            shot.owner,
            target,
            shot.weapon,
            shot.level,
            head,
            family,
            multiplier,
            port.doubleGold(),
            port.instaKill(),
            shot.golden,
            shot.megaCritical);
    if (result.appliedHp > 0) {
      Objects.requireNonNull(port.roster(shot.owner), "Missing old-match shot owner")
          .wallet
          .credit(result.gold);
      if (currentTarget(target)) {
        status(shot, target, tick);
        if (!shot.weapon.melee() && !target.definition.immune("projectile_knockback"))
          impulse(
              target,
              shot.aim.eye,
              shot.aim.direction,
              shot.weapon.knockbackHorizontal,
              shot.weapon.knockbackVertical);
      }
      port.hit(shot, target, result, point);
    }
    return result;
  }

  private void status(Shot shot, Hostile target, long tick) {
    if (!shot.statuses.add(target.id)) return;
    JsonObject options = shot.weapon.options();
    boolean gun = !shot.weapon.melee();
    if (shot.weapon.id.equals("flamethrower") || gun && shot.flame)
      statuses.apply(
          target,
          StatusService.Kind.FIRE,
          shot.owner,
          tick,
          shot.weapon.id.equals("flamethrower") ? options.get("fire_ticks").getAsInt() : flameTicks,
          20,
          1,
          1);
    if (gun && shot.frozen)
      statuses.apply(
          target, StatusService.Kind.FROZEN, shot.owner, tick, frozenTicks, 0, 0, frozenMovement);
    if (shot.weapon.id.equals("blow_dart")) {
      statuses.apply(
          target,
          StatusService.Kind.POISON,
          shot.owner,
          tick,
          options.get("poison_duration_ticks").getAsInt(),
          options.get("poison_interval_ticks").getAsInt(),
          options.get("poison_hp_per_tick").getAsDouble(),
          1);
      statuses.apply(
          target,
          StatusService.Kind.DART_SLOW,
          shot.owner,
          tick,
          options.get("slow_ticks").getAsInt(),
          0,
          0,
          options.get("slow_multiplier").getAsDouble());
    }
    if (shot.weapon.id.equals("elder_gun") || shot.weapon.id.equals("the_baller"))
      statuses.apply(
          target,
          StatusService.Kind.STUN,
          shot.owner,
          tick,
          shot.weapon.id.equals("the_baller")
              ? options.getAsJsonArray("stun_ticks_by_level").get(shot.level).getAsInt()
              : options.get("stun_ticks").getAsInt(),
          0,
          0,
          1);
  }

  private Vec3 center(Hostile h) {
    return h.bounds().min.add(h.bounds().max).scale(.5);
  }

  private void chain(Shot shot, long primary, Vec3 center, long tick, Capture capture) {
    JsonObject o = shot.weapon.options();
    double radius = o.get("chain_radius").getAsDouble();
    int extraTargets = o.has("chain_extra_targets_by_level")
        ? o.getAsJsonArray("chain_extra_targets_by_level").get(shot.level).getAsInt()
        : o.get("chain_extra_targets").getAsInt();
    List<Hostile> targets = new ArrayList<>(port.hostiles().values());
    targets.removeIf(
        h -> !h.alive() || h.id == primary || h.feet().distanceSquared(center) > radius * radius);
    targets.sort(
        Comparator.comparingDouble((Hostile h) -> h.feet().distanceSquared(center))
            .thenComparingLong(h -> h.id));
    List<Hostile> selected = new ArrayList<>();
    for (Hostile h : targets)
      if (rays.clear(center.add(new Vec3(0, .9, 0)), center(h))) {
        selected.add(h);
        if (selected.size() == extraTargets) break;
      }
    for (Hostile h : selected)
      if (currentTarget(h)) {
        hit(
            shot,
            h,
            center(h),
            0,
            "chain",
            o.get("chain_damage_multiplier").getAsDouble(),
            false,
            tick);
        Vec3 from = center.add(new Vec3(0, .9, 0)), to = center(h);
        capture.chains.add(new ResolvedPath(from, to));
        port.trace(shot, from, to, "chain");
      }
  }

  private void punch(Shot shot, WeaponInstance weapon, long tick, long directTarget) {
    if (weapon == null) return;
    boolean knockback=tick>=punchReady.getOrDefault(weapon.id,0L);
    if(knockback)punchReady.put(weapon.id,tick+shot.weapon.level(shot.level).knockbackSkillTicks);
    Vec3 feet = port.roster(shot.owner).feet();
    JsonObject o = shot.weapon.options();
    List<Hostile> targets = new ArrayList<>(port.hostiles().values());
    targets.removeIf(
        h -> h.id==directTarget || !h.alive()
            || h.feet().distanceSquared(feet) > shot.weapon.range * shot.weapon.range);
    targets.sort(
        Comparator.comparingDouble((Hostile h) -> h.feet().distanceSquared(feet))
            .thenComparingLong(h -> h.id));
    int count =
        Math.min(o.getAsJsonArray("targets_by_level").get(shot.level).getAsInt()-1, targets.size());
    Hostile direct=port.hostiles().get(directTarget);
    if(knockback&&direct!=null&&direct.alive())impulse(direct,feet,shot.aim.direction,
        o.get("skill_horizontal").getAsDouble(),o.get("skill_vertical").getAsDouble(),true);
    for (int i = 0; i < count; i++) {
      Hostile target=targets.get(i);
      hit(shot,target,center(target),0,"punch_area",1,false,tick);
      if(knockback&&target.alive())impulse(target,feet,shot.aim.direction,
          o.get("skill_horizontal").getAsDouble(),o.get("skill_vertical").getAsDouble(),false);
    }
  }

  private void impulse(
      Hostile target, Vec3 origin, Vec3 forward, double horizontal, double vertical) {
    impulse(target, origin, forward, horizontal, vertical, false);
  }

  private void impulse(Hostile target, Vec3 origin, Vec3 forward, double horizontal,
      double vertical, boolean directPuncher) {
    // Puncher can push a directly struck walking boss; adjacent bosses and stationary Wither stay put.
    if (target.definition.spawn.stationary || (target.definition.boss()
        || target.definition.immune("knockback")) && !(directPuncher && target.definition.boss())) return;
    Vec3 delta = target.feet().subtract(origin);
    Vec3 direction = new Vec3(delta.x, 0, delta.z);
    if (direction.lengthSquared() < 1e-12) direction = new Vec3(forward.x, 0, forward.z);
    if (direction.lengthSquared() < 1e-12) direction = new Vec3(0, 0, 1);
    Vec3 addition = direction.normalize().scale(horizontal).add(new Vec3(0, vertical, 0));
    impulses.merge(target.id, addition, Vec3::add);
  }

  public StatusService statuses() {
    return statuses;
  }

  /**
   * A committed arena spell shares HP authority but does not require its buyer still alive/online.
   */
  public DamageService.Result spell(UUID owner, Hostile target) {
    primary();
    Objects.requireNonNull(owner);
    Objects.requireNonNull(target);
    Checks.require(
        !closed && port.hostiles().get(target.id) == target, "Closed/foreign spell target");
    return damage.spell(owner, target);
  }

  public DamageService.Result ability(UUID owner,Hostile target,double raw) {
    primary();Checks.require(!closed&&port.hostiles().get(target.id)==target,"Foreign ability target");
    return damage.ability(owner,target,raw);
  }

  public int damagingProjectiles() {
    primary();
    // A selection/reload/down change may invalidate a burst during P5/P6. It must not block P9.
    bursts.removeIf(burst -> !validBurst(burst));
    return rockets.size() + blackHoles.size() + bursts.size();
  }

  public List<BlackHoleView> blackHoles() {
    primary();List<BlackHoleView> views=new ArrayList<>();for(BlackHole hole:blackHoles)views.add(new BlackHoleView(hole));
    return Collections.unmodifiableList(views);
  }

  private boolean validBurst(Burst burst) {
    Shot shot = burst.trigger;
    if (closed || port.guard(shot.owner, shot.connection, true) != ReasonCode.OK) return false;
    PlayerSession player = port.roster(shot.owner);
    if (player == null || !player.connected() || player.life() != PlayerSession.LifeState.ALIVE)
      return false;
    WeaponInstance selected = player.loadout.selectedWeapon();
    return selected != null
        && selected.id.equals(burst.instance)
        && selected.generation() == burst.generation
        && selected.clip() > 0;
  }

  /** Cancel pending emissions while preserving this instance's combat cooldowns. */
  public void cancelInstance(UUID instance) {
    primary();
    bursts.removeIf(burst -> burst.instance.equals(instance));
  }

  public void tick(long tick, boolean activeRound) {
    primary();
    if (closed) return;
    Checks.require(tick > lastTick, "Weapon tick must increase");
    lastTick = tick;
    punchReady.entrySet().removeIf(entry -> tick >= entry.getValue());
    for (Burst burst : new ArrayList<>(bursts))
      if (tick >= burst.due) {
        bursts.remove(burst);
        Shot old = burst.trigger;
        PlayerSession player = port.roster(old.owner);
        if (!activeRound
            || port.guard(old.owner, old.connection, true) != ReasonCode.OK
            || player == null
            || !player.connected()
            || player.life() != PlayerSession.LifeState.ALIVE) continue;
        WeaponInstance selected = player.loadout.selectedWeapon();
        if (selected == null
            || !selected.id.equals(burst.instance)
            || selected.generation() != burst.generation) continue;
        Aim aim = port.aim(old.owner);
        if (selected.burstEmission(burst.generation)) {
          emit(
              shot(
                  old.owner,
                  old.connection,
                  old.weapon,
                  old.level,
                  old.flame,
                  old.frozen,
                  aim,
                  old.id),
              tick,
              selected);
          reloadWhenEmpty(player, selected, old.connection, tick);
        }
      }
    for (Rocket rocket : new ArrayList<>(rockets)) fly(rocket, tick);
    for(BlackHole hole:new ArrayList<>(blackHoles))blackHole(hole,tick);
    statuses.pulse(tick, port.hostiles());
    for (Map.Entry<Long, Vec3> entry : impulses.entrySet()) {
      Hostile target = port.hostiles().get(entry.getKey());
      if (target == null || !target.alive()) continue;
      Vec3 v = entry.getValue();
      double length = Math.hypot(v.x, v.z), factor = length > 1.5 ? 1.5 / length : 1;
      port.impulse(target, new Vec3(v.x * factor, Math.min(.5, v.y), v.z * factor));
    }
    impulses.clear();
  }

  private void fly(Rocket rocket, long tick) {
    Shot shot = rocket.shot;
    JsonObject o = shot.weapon.options();
    double remaining = shot.weapon.range - rocket.traveled;
    if (tick >= rocket.born + o.get("flight_max_ticks").getAsInt() || remaining <= 0) {
      remove(rocket);
      return;
    }
    double step = Math.min(remaining, o.get("flight_blocks_per_tick").getAsDouble());
    RayQuery.BlockHit wall =
        rays.sweepBlock(
            rocket.position,
            shot.aim.direction,
            step,
            shot.weapon.radius,
            port.ignoredBoards(rocket.position));
    double stop = wall == null ? Double.POSITIVE_INFINITY : wall.distance;
    Hostile direct = null;
    for (Hostile h : new TreeMap<>(port.hostiles()).values())
      if (h.alive()) {
        double t =
            SphereSweep.first(
                rocket.position, shot.aim.direction, step, shot.weapon.radius, h.bounds());
        if (t < stop - 1e-9 || direct != null && Math.abs(t - stop) < 1e-9 && h.id < direct.id) {
          stop = t;
          direct = h;
        }
      }
    if (Double.isFinite(stop) && !(step == remaining && stop >= step - 1e-9)) {
      Vec3 point = rocket.position.add(shot.aim.direction.scale(stop));
      rocket.position = point;
      remove(rocket); // Single explosion even if lifecycle callbacks create children.
      try {
        List<Hostile> targets = new ArrayList<>(port.hostiles().values());
        targets.sort(Comparator.comparingLong(h -> h.id));
        if (direct != null && currentTarget(direct))
          hit(shot, direct, point, 0, "direct",shot.weapon.rocketDirectDamageMultiplier,false, tick);
        double radius = o.get("blast_radius").getAsDouble();
        boolean directBlast=shot.weapon.rocketDirectReceivesBlast;
        double blastMultiplier=shot.weapon.rocketBlastDamageMultiplier;
        Vec3 losOrigin = point.subtract(shot.aim.direction.scale(1e-4));
        for (Hostile h : targets)
          if ((h != direct || directBlast)
              && currentTarget(h)
              && (h==direct || h.feet().distanceSquared(point) < radius * radius
                  && rays.clear(losOrigin, center(h))))
            hit(
                shot,
                h,
                point,
                0,
                "blast",
                blastMultiplier*(h==direct?1:Math.max(0, 1 - Math.sqrt(h.feet().distanceSquared(point)) / radius)),
                false,
                tick);
        recordEffect(
            shot,
            tick,
            EffectKind.ROCKET_IMPACT,
            point,
            Collections.emptyList(),
            Collections.singletonList(point));
        port.trace(shot, point, point, "explosion");
      } finally {
        damage.releaseShot(shot.key);
      }
    } else {
      Vec3 from = rocket.position;
      rocket.position = from.add(shot.aim.direction.scale(step));
      rocket.traveled += step;
      recordEffect(
          shot,
          tick,
          EffectKind.ROCKET_MOVE,
          rocket.position,
          Collections.singletonList(new ResolvedPath(from, rocket.position)),
          Collections.emptyList());
      port.trace(shot, from, rocket.position, "rocket_move");
      if (rocket.traveled >= shot.weapon.range) remove(rocket);
    }
  }

  private void remove(Rocket rocket) {
    rockets.remove(rocket);
    damage.releaseShot(rocket.shot.key);
  }

  /** A coal-block projectile stops at terrain and keeps attracting until its one detonation. */
  private void blackHole(BlackHole hole,long tick) {
    Shot shot=hole.shot;PrisonBlackHoleContent rule=shot.weapon.blackHole;
    if(tick>=hole.born+rule.lifetimeTicks) {
      blackHoles.remove(hole); // Remove before callbacks so spawned children cannot join this blast.
      List<Hostile> targets=new ArrayList<>(port.hostiles().values());targets.sort(Comparator.comparingLong(h->h.id));
      try {
        for(Hostile h:targets)if(currentTarget(h) && center(h).distanceSquared(hole.position)<=rule.blastRadius*rule.blastRadius
            && (!rule.blastLos || rays.clear(hole.position,center(h))))
          hit(shot,h,center(h),0,"black_hole",1,false,tick);
        port.trace(shot,hole.position,hole.position,"black_hole_explode");
      } finally {damage.releaseShot(shot.key);}
      return;
    }
    if(!hole.stopped) {
      Vec3 from=hole.position;double step=Math.min(rule.speed,Math.max(0,shot.weapon.range-hole.traveled));
      RayQuery.BlockHit wall=rays.sweepBlock(from,shot.aim.direction,step,rule.radius,port.ignoredBoards(from));
      double traveled=wall==null?step:wall.distance;hole.position=from.add(shot.aim.direction.scale(traveled));hole.traveled+=traveled;
      hole.stopped=wall!=null || hole.traveled>=shot.weapon.range;
      port.trace(shot,from,hole.position,hole.stopped?"black_hole_stop":"black_hole_move");
    }
    for(Hostile target:new ArrayList<>(port.hostiles().values()))if(currentTarget(target)
        && !target.definition.spawn.stationary && !target.definition.immune("black_hole") && port.canDamage(shot,target)) {
      Vec3 delta=hole.position.subtract(center(target));double distance=Math.sqrt(delta.lengthSquared());
      if(distance>rule.pullRadius || distance<1e-9 || rule.pullLos && !rays.clear(hole.position,center(target)))continue;
      double horizontal=Math.hypot(delta.x,delta.z),factor=horizontal<1e-9?0:Math.min(rule.pullHorizontal,horizontal)/horizontal;
      Vec3 pull=new Vec3(delta.x*factor,Math.copySign(Math.min(rule.pullVertical,Math.abs(delta.y)),delta.y),delta.z*factor);
      // This is attraction, including walking bosses, rather than ordinary knockback immunity.
      impulses.merge(target.id,pull,Vec3::add);
    }
  }

  private void recordEffect(
      Shot shot,
      long tick,
      EffectKind kind,
      Vec3 anchor,
      List<ResolvedPath> paths,
      List<Vec3> hits) {
    effectSequence = Math.addExact(effectSequence, 1);
    if (effects.size() >= 4096) {
      droppedEffects = Math.addExact(droppedEffects, 1);
      return;
    }
    effects.add(new EffectEvent(effectSequence, tick, shot, kind, anchor, paths, hits));
  }

  public List<EffectEvent> effects() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(effects));
  }

  /** Acknowledge only this exact captured prefix, after the presentation consumer accepts it. */
  public void acknowledgeEffects(List<EffectEvent> expected) {
    primary();
    Checks.require(expected.size() <= effects.size(), "Unknown weapon effect prefix");
    for (int i = 0; i < expected.size(); i++)
      Checks.require(expected.get(i) == effects.get(i), "Changed weapon effect prefix");
    effects.subList(0, expected.size()).clear();
  }

  public long droppedEffects() {
    primary();
    return droppedEffects;
  }

  public Map<String, Long> randomDiagnostics() {
    primary();
    return spread.diagnostics();
  }

  public void terminate() {
    primary();
    closed = true;
    clearRound();
    receipts.clear();
  }

  public void clearRound() {
    primary();
    bursts.clear();
    rockets.clear();
    blackHoles.clear();
    impulses.clear();
    punchReady.clear();
    statuses.clear();
    damage.clear();
  }
}

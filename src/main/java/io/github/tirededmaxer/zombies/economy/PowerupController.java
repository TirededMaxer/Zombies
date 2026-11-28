package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.definition.PowerupContent.Kind;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** Map-specific carrier/drop scheduling, deterministic touch and team effects. */
public final class PowerupController {
  public enum State {
    AVAILABLE,
    CLAIMED,
    EXPIRED
  }

  public interface Port {
    /** Floor-safe native placement of a purely virtual item. Never create a vanilla Item entity. */
    Vec3 floorClamp(Vec3 desired);

    /** Actual world/mode/connection eligibility, in addition to the domain's ALIVE/radius guard. */
    boolean canPickup(PlayerSession player);
  }

  public static final class Drop {
    public final UUID match, picker;
    public final long id, created, expiry, finalized;
    public final int round;
    public final Kind kind;
    public final Vec3 position;
    public final State state;
    public final boolean visible;
    public final String closeReason;

    private Drop(PowerupController c, Mutable d) {
      match = c.match;
      id = d.id;
      round = d.round;
      kind = d.kind;
      created = d.created;
      expiry = d.expiry;
      position = d.position;
      state = d.state;
      picker = d.picker;
      finalized = d.finalized;
      visible = d.visible;
      closeReason = d.reason;
    }
  }

  private static final class Mutable {
    final long id, created, expiry;
    final int round;
    final Kind kind;
    final Vec3 position;
    State state = State.AVAILABLE;
    boolean visible = true;
    UUID picker;
    long finalized = -1;
    String reason;

    Mutable(long id, int round, Kind kind, Vec3 position, long created, long expiry) {
      this.id = id;
      this.round = round;
      this.kind = kind;
      this.position = position;
      this.created = created;
      this.expiry = expiry;
    }
  }

  public static final class Event {
    public final UUID match, actor;
    public final long sequence, tick, effectEnd, effectGeneration;
    public final String name;
    public final Kind kind;
    public final Drop drop;

    private Event(
        PowerupController c,
        String name,
        Mutable d,
        Kind kind,
        UUID actor,
        long now,
        long end,
        long generation) {
      match = c.match;
      sequence = c.sequence;
      this.name = name;
      this.kind = kind;
      this.actor = actor;
      tick = now;
      effectEnd = end;
      effectGeneration = generation;
      drop = d == null ? null : new Drop(c, d);
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final Port port;
  private final int offset;
  private final DeterministicRandom carrierRandom;
  private final Map<Kind, Set<Integer>> selectedPatterns = new EnumMap<>(Kind.class);
  private final Map<Kind, Integer> carrierSlots = new EnumMap<>(Kind.class);
  private final Map<Long, List<Kind>> carriers = new HashMap<>();
  private int carrierSpawnCount;
  private final Map<Long, Mutable> history = new TreeMap<>();
  private final Set<Long> spawned = new HashSet<>();
  private final List<Event> events = new ArrayList<>();
  private ArenaEventLoop loop;
  private ArenaCombatServices combat;
  private int round, threshold;
  private boolean eligible, issued, closed;
  private long lastMobSequence,
      nextId,
      sequence,
      instaEnd,
      goldEnd,
      instaGeneration,
      goldGeneration;

  public PowerupController(
      UUID match, ProfileSnapshot profile, LifeStateMachine life, long seed, Port port) {
    this.match = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.life = Objects.requireNonNull(life);
    this.port = Objects.requireNonNull(port);
    offset = DeterministicRandom.stream(seed, "powerup").nextInt(Kind.values().length);
    carrierRandom = DeterministicRandom.stream(seed, "powerup-carriers");
    for (Map.Entry<Kind, List<Set<Integer>>> entry : profile.powerups.patterns.entrySet()) {
      int index = DeterministicRandom.stream(seed, "powerup-pattern/" + entry.getKey().id)
          .nextInt(entry.getValue().size());
      selectedPatterns.put(entry.getKey(), entry.getValue().get(index));
    }
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Powerup off owner thread");
  }

  public void attach(ArenaEventLoop loop, ArenaCombatServices combat) {
    primary();
    Checks.require(
        this.loop == null
            && loop.matchId().equals(match)
            && loop.life() == life
            && loop.profile().revision.equals(profile.revision)
            && combat.boundTo(loop),
        "Foreign/repeated powerup attach");
    this.loop = loop;
    this.combat = combat;
  }

  public boolean boundTo(ArenaEventLoop loop) {
    return this.loop == loop;
  }

  public int spawnedPrimaries() {
    primary();
    return spawned.size();
  }

  public int threshold() {
    primary();
    return threshold;
  }

  public boolean dropIssued() {
    primary();
    return issued;
  }

  public int seededOffset() {
    primary();
    return offset;
  }

  public long instaEnd() {
    primary();
    return instaEnd;
  }

  public long goldEnd() {
    primary();
    return goldEnd;
  }

  public boolean instaKill(long now) {
    primary();
    return !closed && now < instaEnd;
  }

  public boolean doubleGold(long now) {
    primary();
    return !closed && now < goldEnd;
  }

  /** Immutable UI snapshot; no exposure of mutable buff authority. */
  public static final class Buff {
    public final Kind kind;
    public final long end, generation;
    public final int duration;

    private Buff(Kind kind, long end, long generation, int duration) {
      this.kind = kind;
      this.end = end;
      this.generation = generation;
      this.duration = duration;
    }
  }

  public List<Buff> activeBuffs(long now) {
    primary();
    Checks.require(now >= 0, "Negative buff snapshot time");
    List<Buff> result = new ArrayList<>();
    if (!closed) {
      if (now < instaEnd)
        result.add(
            new Buff(
                Kind.INSTA_KILL,
                instaEnd,
                instaGeneration,
                profile.powerups.types.get(Kind.INSTA_KILL).duration));
      if (now < goldEnd)
        result.add(
            new Buff(
                Kind.DOUBLE_GOLD,
                goldEnd,
                goldGeneration,
                profile.powerups.types.get(Kind.DOUBLE_GOLD).duration));
    }
    result.sort(Comparator.comparingLong((Buff b) -> b.end).thenComparing(b -> b.kind.id));
    return Collections.unmodifiableList(result);
  }

  public List<Drop> drops() {
    primary();
    List<Drop> result = new ArrayList<>();
    for (Mutable d : history.values()) result.add(new Drop(this, d));
    return Collections.unmodifiableList(result);
  }

  public List<Event> events() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(events));
  }

  public void acknowledgeThrough(long through) {
    primary();
    Checks.require(through >= 0 && through <= sequence, "Invalid powerup acknowledgement");
    events.removeIf(e -> e.sequence <= through);
  }

  private void emit(
      String name, Mutable drop, Kind kind, UUID actor, long now, long end, long generation) {
    sequence = Math.addExact(sequence, 1);
    events.add(new Event(this, name, drop, kind, actor, now, end, generation));
  }

  public void roundStarted(int round, long now) {
    primary();
    Checks.require(
        loop != null
            && loop.phase() == ArenaEventLoop.Phase.P3
            && loop.flow().round() == round
            && now == loop.clock().simulationTick()
            && !closed,
        "Powerup boundary outside current P3");
    this.round = round;
    spawned.clear();
    issued = false;
    carrierSpawnCount = 0;
    carrierSlots.clear();
    RoundDefinition definition = profile.round(loop.flow().difficulty(), round);
    threshold = (definition.scheduledCount + 1) / 2;
    eligible = profile.powerups.scheduled(profile, loop.flow().difficulty(), round);
    if (profile.powerups.clearsDrops(profile, loop.flow().difficulty(), round)) {
      carriers.clear();
      for (Mutable d : history.values())
        if (d.state == State.AVAILABLE) expire(d, now, "BOSS_BOUNDARY");
    } else if (!selectedPatterns.isEmpty()) {
      int firstWave = definition.waves.get(0).count;
      for (Map.Entry<Kind, Set<Integer>> entry : selectedPatterns.entrySet())
        if (entry.getValue().contains(round))
          carrierSlots.put(entry.getKey(), carrierRandom.nextInt(firstWave) + 1);
      if (carrierRandom.nextDouble() < profile.powerups.randomGoldChance)
        carrierSlots.put(Kind.DOUBLE_GOLD, carrierRandom.nextInt(firstWave) + 1);
    }
  }

  private void consume(List<MobLifecycleService.Event> committed, long now) {
    for (MobLifecycleService.Event e : committed) {
      if (e.sequence <= lastMobSequence) continue;
      Checks.require(e.plan.match.equals(match), "Foreign powerup lifecycle event");
      if (!selectedPatterns.isEmpty()) {
        if (e.plan.round == round && e.kind == MobLifecycleService.EventKind.SPAWNED
            && !e.plan.definition.boss()
            && (e.plan.origin == MobLifecycleService.Origin.ENCOUNTER
                || e.plan.origin == MobLifecycleService.Origin.PRIMARY && e.plan.wave == 1)) {
          carrierSpawnCount++;
          if (carrierSpawnCount == 1 && e.plan.origin == MobLifecycleService.Origin.ENCOUNTER) {
            carriers.put(e.plan.id, new ArrayList<>(carrierSlots.keySet()));
            carrierSlots.clear();
          } else
            for (Map.Entry<Kind, Integer> slot : carrierSlots.entrySet())
              if (slot.getValue() == carrierSpawnCount)
                carriers.computeIfAbsent(e.plan.id, id -> new ArrayList<>()).add(slot.getKey());
        }
        if (e.kind == MobLifecycleService.EventKind.KILLED
            || e.kind == MobLifecycleService.EventKind.REMOVED) {
          List<Kind> carried = carriers.remove(e.plan.id);
          if (carried != null && e.kind == MobLifecycleService.EventKind.KILLED
              && e.removal == MobLifecycleService.Removal.COMBAT)
            for (Kind kind : carried) drop(kind, e, now);
        }
        if (e.plan.round == round && e.plan.origin == MobLifecycleService.Origin.PRIMARY
            && e.kind == MobLifecycleService.EventKind.SPAWNED) spawned.add(e.plan.id);
        lastMobSequence = e.sequence;
        continue;
      }
      if (e.plan.round == round && e.plan.origin == MobLifecycleService.Origin.PRIMARY) {
        if (e.kind == MobLifecycleService.EventKind.SPAWNED) spawned.add(e.plan.id);
        else if (e.kind == MobLifecycleService.EventKind.KILLED
            && eligible
            && !issued
            && e.removal == MobLifecycleService.Removal.COMBAT
            && !e.plan.definition.boss()
            && spawned.size() >= threshold) {
          Kind kind = Kind.values()[(offset + round / 3 - 1) % Kind.values().length];
          drop(kind, e, now);
        }
      }
      lastMobSequence = e.sequence;
    }
  }

  private void drop(Kind kind, MobLifecycleService.Event e, long now) {
    long id = Math.addExact(nextId, 1), expiry = Math.addExact(e.tick, profile.powerups.lifetime);
    Vec3 position = Objects.requireNonNull(port.floorClamp(
        Objects.requireNonNull(e.feet, "Missing committed death position")
            .add(new Vec3(0, profile.powerups.visualHeight, 0))), "No floor-safe powerup position");
    Checks.require(profile.spatial.gameplayBounds.contains(position),
        "Powerup placement outside gameplay bounds");
    Mutable drop = new Mutable(id, round, kind, position, e.tick, expiry);
    history.put(id, drop);
    nextId = id;
    issued = true;
    emit("PowerupDropped", drop, kind, null, now, 0, 0);
  }

  private void expire(Mutable d, long now, String reason) {
    d.state = State.EXPIRED;
    d.visible = false;
    d.reason = reason;
    d.finalized = now;
    emit("DropExpired", d, d.kind, null, now, 0, 0);
  }

  private void expireDrops(long now) {
    for (Mutable d : history.values())
      if (d.state == State.AVAILABLE && now >= d.expiry) expire(d, now, "LIFETIME");
  }

  public void expire(long now) {
    primary();
    Checks.require(
        loop != null
            && loop.phase() == ArenaEventLoop.Phase.P4
            && now == loop.clock().simulationTick(),
        "Powerup expiry outside P4");
    if (closed) return;
    if (instaEnd != 0 && now >= instaEnd) {
      long end = instaEnd;
      instaEnd = 0;
      emit("BuffExpired", null, Kind.INSTA_KILL, null, now, end, instaGeneration);
    }
    if (goldEnd != 0 && now >= goldEnd) {
      long end = goldEnd;
      goldEnd = 0;
      emit("BuffExpired", null, Kind.DOUBLE_GOLD, null, now, end, goldGeneration);
    }
    expireDrops(now);
  }

  /** Deterministic drop-ID/UUID touch order. A new pickup takes effect after this tick's combat. */
  public void tick(long now) {
    primary();
    Checks.require(
        loop != null
            && loop.phase() == ArenaEventLoop.Phase.P8
            && now == loop.clock().simulationTick(),
        "Powerup tick outside P8");
    if (closed) return;
    consume(combat.mobs().events(), now);
    expireDrops(now);
    List<PlayerSession> players = new ArrayList<>(life.players());
    players.sort(Comparator.comparing(p -> p.id.toString()));
    for (Mutable d : history.values()) {
      if (d.state != State.AVAILABLE) continue;
      for (PlayerSession p : players) {
        if (p.connected()
            && !p.permanentlyLeft()
            && p.life() == PlayerSession.LifeState.ALIVE
            && loop.flow().roster().contains(p.id)
            && p.feet().distanceSquared(d.position) <= profile.powerups.pickupRadiusSquared
            && port.canPickup(p)) {
          apply(d, p, now);
          break;
        }
      }
      if (d.state == State.AVAILABLE) {
        long age = now - d.created;
        boolean visible =
            age < profile.powerups.blinkStart
                || (age - profile.powerups.blinkStart) / profile.powerups.blinkInterval % 2 != 0;
        if (visible != d.visible) {
          d.visible = visible;
          emit("PowerupBlinkChanged", d, d.kind, null, now, 0, 0);
        }
      }
    }
  }

  public ReasonCode pickup(UUID actor, long connection, long drop, long now) {
    primary();
    if (loop == null || !loop.currentConnection(actor, connection)) return ReasonCode.STALE_SESSION;
    if (closed
        || loop.phase() != ArenaEventLoop.Phase.P8
        || now != loop.clock().simulationTick()
        || !(loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE
            || loop.flow().state() == MatchStateMachine.State.INTERMISSION))
      return ReasonCode.WRONG_STATE;
    PlayerSession p = life.player(actor);
    if (!loop.flow().roster().contains(actor)
        || !p.connected()
        || p.permanentlyLeft()
        || p.life() != PlayerSession.LifeState.ALIVE) return ReasonCode.NOT_ALIVE;
    Mutable d = history.get(drop);
    if (d == null) return ReasonCode.INVALID_TARGET;
    if (d.state == State.EXPIRED || now >= d.expiry) return ReasonCode.EXPIRED;
    if (d.state == State.CLAIMED)
      return actor.equals(d.picker) ? ReasonCode.OK : ReasonCode.INVALID_TARGET;
    if (p.feet().distanceSquared(d.position) > profile.powerups.pickupRadiusSquared)
      return ReasonCode.TOO_FAR;
    if (!port.canPickup(p)) return ReasonCode.NOT_ACCESSIBLE;
    apply(d, p, now);
    return ReasonCode.OK;
  }

  private void apply(Mutable d, PlayerSession p, long now) {
    LifeStateMachine.Snapshot before = life.snapshot();
    long oldInsta = instaEnd,
        oldGold = goldEnd,
        oldInstaGeneration = instaGeneration,
        oldGoldGeneration = goldGeneration,
        oldSequence = sequence;
    int count = events.size();
    boolean oldVisible = d.visible;
    long end = Math.addExact(now, profile.powerups.types.get(d.kind).duration);
    try {
      if (d.kind == Kind.MAX_AMMO) {
        for (UUID id : loop.flow().roster()) {
          PlayerSession target = life.player(id);
          if (target.connected() && !target.permanentlyLeft()) target.loadout.refill();
        }
      } else if (d.kind == Kind.INSTA_KILL) {
        long generation = Math.addExact(instaGeneration, 1);
        instaEnd = end;
        instaGeneration = generation;
      } else {
        long generation = Math.addExact(goldGeneration, 1);
        goldEnd = end;
        goldGeneration = generation;
      }
      d.state = State.CLAIMED;
      d.visible = false;
      d.picker = p.id;
      d.finalized = now;
      d.reason = "PICKUP";
      emit(
          "PowerupPickedUp",
          d,
          d.kind,
          p.id,
          now,
          d.kind == Kind.MAX_AMMO ? 0 : end,
          d.kind == Kind.INSTA_KILL
              ? instaGeneration
              : d.kind == Kind.DOUBLE_GOLD ? goldGeneration : 0);
    } catch (RuntimeException failure) {
      life.undo(before);
      instaEnd = oldInsta;
      goldEnd = oldGold;
      instaGeneration = oldInstaGeneration;
      goldGeneration = oldGoldGeneration;
      d.state = State.AVAILABLE;
      d.visible = oldVisible;
      d.picker = null;
      d.finalized = -1;
      d.reason = null;
      sequence = oldSequence;
      while (events.size() > count) events.remove(events.size() - 1);
      throw failure;
    }
  }

  public void terminate(long now) {
    primary();
    if (closed) return;
    closed = true;
    carriers.clear();
    carrierSlots.clear();
    for (Mutable d : history.values()) if (d.state == State.AVAILABLE) expire(d, now, "TERMINAL");
    instaEnd = goldEnd = 0;
  }
}

package io.github.tirededmaxer.zombies.player;

import static io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.*;

import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** All rescue/death transitions, independent of Bukkit and corpse rendering. */
public final class LifeStateMachine {
  public interface Events {
    void event(String event, UUID actor, UUID target);

    /** Production consumers dedupe with the arena's match UUID and this stable stream sequence. */
    default void committed(long sequence, String event, UUID actor, UUID target) {
      event(event, actor, target);
    }

    default void committed(LifeEvent event) {
      committed(event.sequence, event.name, event.actor, event.target);
    }

    /** Read-only arena context at commit; zero means an unbound domain-only consumer. */
    default long connection(UUID player) {
      return 0;
    }

    default long simulationTick() {
      return 0;
    }
  }

  public enum ReviveCause {
    NONE,
    RESCUE,
    MACHINE,
    ROUND
  }

  public static final class RevivePlacement {
    public final Vec3 feet;
    public final float yaw, pitch;

    public RevivePlacement(Vec3 feet, float yaw, float pitch) {
      this.feet = Objects.requireNonNull(feet);
      Checks.finite(yaw, "revive yaw");
      Checks.finite(pitch, "revive pitch");
      Checks.require(pitch >= -90 && pitch <= 90, "Invalid revive pitch");
      this.yaw = yaw;
      this.pitch = pitch;
    }
  }

  /** Complete main-thread combat undo; deliberately excludes wallets and external player assets. */
  public static final class Snapshot {
    private final LifeStateMachine owner;
    private final Map<UUID, PlayerBefore> players = new LinkedHashMap<>();
    private final List<LifeEvent> events;
    private final long sequence, processedTick;

    private Snapshot(LifeStateMachine life) {
      owner = life;
      events = new ArrayList<>(life.pendingEvents);
      sequence = life.eventSequence;
      processedTick = life.processedTick;
      for (PlayerSession p : life.players.values()) players.put(p.id, new PlayerBefore(p));
    }
  }

  private static final class PlayerBefore {
    final PlayerSession player;
    final Loadout.Snapshot loadout;
    final PlayerSession.LifeState life;
    final boolean connected, permanentlyLeft, sneaking;
    final Vec3 feet, downAnchor;
    final double hp;
    final long damageReadyTick,
        invulnerableUntil,
        lastPositiveDamageTick,
        nextRegenerationTick,
        downTick,
        deathGeneration;
    final int bleedRemaining, deaths, revives, rescueProgress;
    final boolean adminRegeneration;
    final UUID rescueOwner, rescueTarget;
    final float yaw, pitch, downYaw, downPitch;

    PlayerBefore(PlayerSession p) {
      player = p;
      loadout = p.loadout.snapshot();
      life = p.life;
      connected = p.connected;
      permanentlyLeft = p.permanentlyLeft;
      sneaking = p.sneaking;
      feet = p.feet;
      downAnchor = p.downAnchor;
      hp = p.hp;
      adminRegeneration = p.adminRegeneration;
      damageReadyTick = p.damageReadyTick;
      invulnerableUntil = p.invulnerableUntil;
      lastPositiveDamageTick = p.lastPositiveDamageTick;
      nextRegenerationTick = p.nextRegenerationTick;
      downTick = p.downTick;
      deathGeneration = p.deathGeneration;
      bleedRemaining = p.bleedRemaining;
      deaths = p.deaths;
      revives = p.revives;
      rescueProgress = p.rescueProgress;
      rescueOwner = p.rescueOwner;
      rescueTarget = p.rescueTarget;
      yaw = p.yaw;
      pitch = p.pitch;
      downYaw = p.downYaw;
      downPitch = p.downPitch;
    }

    void undo() {
      PlayerSession p = player;
      p.loadout.undo(loadout);
      p.life = life;
      p.connected = connected;
      p.permanentlyLeft = permanentlyLeft;
      p.sneaking = sneaking;
      p.feet = feet;
      p.downAnchor = downAnchor;
      p.hp = hp;
      p.adminRegeneration = adminRegeneration;
      p.damageReadyTick = damageReadyTick;
      p.invulnerableUntil = invulnerableUntil;
      p.lastPositiveDamageTick = lastPositiveDamageTick;
      p.nextRegenerationTick = nextRegenerationTick;
      p.downTick = downTick;
      p.deathGeneration = deathGeneration;
      p.bleedRemaining = bleedRemaining;
      p.deaths = deaths;
      p.revives = revives;
      p.rescueProgress = rescueProgress;
      p.rescueOwner = rescueOwner;
      p.rescueTarget = rescueTarget;
      p.yaw = yaw;
      p.pitch = pitch;
      p.downYaw = downYaw;
      p.downPitch = downPitch;
    }
  }

  private final Thread owner = Thread.currentThread();

  public Snapshot snapshot() {
    primary();
    return new Snapshot(this);
  }

  public void undo(Snapshot before) {
    primary();
    Checks.require(
        before != null && before.owner == this && before.players.keySet().equals(players.keySet()),
        "Foreign/changed life undo");
    for (Map.Entry<UUID, PlayerBefore> e : before.players.entrySet())
      Checks.require(
          players.get(e.getKey()) == e.getValue().player,
          "Changed player identity during life undo");
    for (PlayerBefore p : before.players.values()) p.undo();
    pendingEvents.clear();
    pendingEvents.addAll(before.events);
    eventSequence = before.sequence;
    processedTick = before.processedTick;
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Life transaction off owner thread");
  }

  private final Map<UUID, PlayerSession> players = new LinkedHashMap<>();
  private final Events events;
  private final List<LifeEvent> pendingEvents = new ArrayList<>();
  private long eventSequence;

  public static final class LifeEvent {
    public final String name;
    public final UUID actor, target;
    public final long sequence,
        tick,
        actorConnection,
        targetConnection,
        actorGeneration,
        targetGeneration;
    public final Vec3 actorFeet, targetFeet;
    public final int bleedRemaining, rescueTicks;
    public final ReviveCause cause;

    LifeEvent(
        String name,
        PlayerSession actor,
        PlayerSession target,
        long sequence,
        long tick,
        long actorConnection,
        long targetConnection,
        ReviveCause cause) {
      this.name = name;
      this.actor = actor.id;
      this.target = target.id;
      this.sequence = sequence;
      this.tick = tick;
      this.actorConnection = actorConnection;
      this.targetConnection = targetConnection;
      actorGeneration = actor.deathGeneration();
      targetGeneration = target.deathGeneration();
      actorFeet = actor.feet();
      targetFeet = target.downAnchor() == null ? target.feet() : target.downAnchor();
      bleedRemaining = target.bleedRemaining();
      rescueTicks =
          actor.loadout.hasPerk("fast_revive")
              ? target.rules.fastRescueTicks
              : target.rules.rescueTicks;
      this.cause = cause;
    }
  }

  private void emit(String name, UUID actor, UUID target) {
    emit(
        name, actor, target, ReviveCause.NONE, events.connection(actor), events.connection(target));
  }

  private void emit(
      String name,
      UUID actor,
      UUID target,
      ReviveCause cause,
      long actorConnection,
      long targetConnection) {
    eventSequence = Math.addExact(eventSequence, 1);
    pendingEvents.add(
        new LifeEvent(
            name,
            player(actor),
            player(target),
            eventSequence,
            events.simulationTick(),
            actorConnection,
            targetConnection,
            cause));
  }

  /** Publish only after domain commits, never inside a payment or multi-target revive. */
  public void publishEvents() {
    primary();
    List<LifeEvent> batch = new ArrayList<>(pendingEvents);
    for (LifeEvent e : batch) {
      events.committed(e);
      Checks.require(
          !pendingEvents.isEmpty() && pendingEvents.get(0) == e,
          "Life consumer changed committed queue");
      pendingEvents.remove(0);
    }
  }

  private long processedTick = -1;

  public LifeStateMachine(Events events) {
    this.events = Objects.requireNonNull(events);
  }

  public void add(PlayerSession p) {
    Checks.require(!players.containsKey(p.id), "duplicate player");
    players.put(p.id, p);
  }

  /** Durable callbacks may finish out of order; formal spawn order remains reserved arrival. */
  public void addOrdered(PlayerSession p, Collection<UUID> arrivalOrder) {
    Checks.require(
        !players.containsKey(p.id)
            && arrivalOrder.contains(p.id)
            && arrivalOrder.containsAll(players.keySet()),
        "Incomplete authoritative arrival order");
    Map<UUID, PlayerSession> ordered = new LinkedHashMap<>();
    for (UUID id : arrivalOrder) {
      if (id.equals(p.id)) ordered.put(id, p);
      else if (players.containsKey(id)) ordered.put(id, players.get(id));
    }
    players.clear();
    players.putAll(ordered);
  }

  public PlayerSession player(UUID id) {
    PlayerSession p = players.get(id);
    if (p == null) throw new IllegalArgumentException("unknown player");
    return p;
  }

  public Collection<PlayerSession> players() {
    return Collections.unmodifiableCollection(players.values());
  }

  public void removeWaiting(UUID id) {
    PlayerSession p = player(id);
    cancelRescue(id, "rescue.cancelled");
    cancelForTarget(p);
    p.loadout.cancelActions();
    players.remove(id);
  }

  /** First round only; no practice gains are allowed to enter the formal player authority. */
  public void initialSpawn(Map<UUID, Vec3> positions, long now) {
    for (PlayerSession p : players.values())
      Checks.require(
          p.connected && positions.get(p.id) != null && p.wallet.balance() == 0,
          "Invalid initial roster or practice gold");
    for (PlayerSession p : players.values()) {
      p.life = ALIVE;
      p.feet = positions.get(p.id);
      p.hp = p.maxHealth();
      p.downAnchor = null;
      p.bleedRemaining = 0;
      p.rescueProgress = 0;
      p.invulnerableUntil = now + p.rules.reviveInvulnerabilityTicks;
      p.damageReadyTick = now;
      p.lastPositiveDamageTick = now;
      p.nextRegenerationTick = now + p.rules.regenIntervalTicks;
      p.sneaking = false;
      emit("player.spawned", p.id, p.id);
    }
  }

  public long aliveCount() {
    return players.values().stream().filter(p -> p.connected && p.life == ALIVE).count();
  }

  public double damage(UUID victim, double raw, double armor, long now) {
    Checks.finite(raw, "damage");
    Checks.finite(armor, "armor");
    Checks.require(raw >= 0 && armor >= 0, "negative combat data");
    PlayerSession p = player(victim);
    if (!p.connected
        || p.life != ALIVE
        || now < p.invulnerableUntil
        || now < p.damageReadyTick
        || raw == 0) return 0;
    double damage = Math.min(p.hp, raw * (1 - Math.min(20, armor) / 25));
    if (damage <= 0) return 0;
    p.hp -= damage;
    p.lastPositiveDamageTick = now;
    p.damageReadyTick = now + p.rules.damageCooldownTicks;
    cancelRescue(p.id, "rescue.cancelled");
    if (p.hp <= 0) down(p, now);
    emit("player.damaged", victim, victim);
    return damage;
  }

  private void down(PlayerSession p, long now) {
    p.life = DOWNED;
    p.hp = 1;
    p.downAnchor = p.feet;
    p.downYaw = p.yaw;
    p.downPitch = p.pitch;
    p.downTick = now;
    p.bleedRemaining = p.rules.bleedTicks;
    p.deathGeneration++;
    p.loadout.cancelActions();
    cancelForTarget(p);
    emit("player.downed", p.id, p.id);
  }

  public ReasonCode attemptRescue(UUID actor, long now) {
    PlayerSession a = player(actor);
    if (!a.connected || a.life != ALIVE) return ReasonCode.NOT_ALIVE;
    if (!a.sneaking || a.lastPositiveDamageTick == now) return ReasonCode.WRONG_STATE;
    if (a.rescueTarget != null) return ReasonCode.OCCUPIED;
    List<PlayerSession> targets = new ArrayList<>();
    for (PlayerSession p : players.values())
      if (p != a
          && p.life == DOWNED
          && p.connected
          && a.feet.distanceSquared(p.downAnchor) <= p.rules.radiusSquared) targets.add(p);
    targets.sort(
        Comparator.comparingDouble((PlayerSession p) -> a.feet.distanceSquared(p.downAnchor))
            .thenComparing(p -> p.id.toString()));
    if (targets.isEmpty()) return ReasonCode.NO_TARGETS;
    PlayerSession target = targets.get(0);
    if (target.rescueOwner != null) return ReasonCode.OCCUPIED;
    target.rescueOwner = a.id;
    target.rescueProgress = 0;
    a.rescueTarget = target.id;
    a.loadout.cancelActions();
    emit("rescue.started", a.id, target.id);
    return ReasonCode.OK;
  }

  public void cancelRescue(UUID actor, String event) {
    PlayerSession a = player(actor);
    if (a.rescueTarget == null) return;
    PlayerSession target = player(a.rescueTarget);
    target.rescueProgress = 0;
    target.rescueOwner = null;
    a.rescueTarget = null;
    emit(event, a.id, target.id);
  }

  private void cancelForTarget(PlayerSession target) {
    if (target.rescueOwner != null) cancelRescue(target.rescueOwner, "rescue.cancelled");
  }

  public boolean toggleAdminRegeneration(UUID id, long now) {
    PlayerSession p = player(id);
    p.adminRegeneration = !p.adminRegeneration;
    p.nextRegenerationTick = now + (p.adminRegeneration ? 1 : p.rules.regenIntervalTicks);
    return p.adminRegeneration;
  }

  /** Direct healing changes HP only; it never revives or resets regeneration/damage timers. */
  public double heal(UUID target,double amount) {
    primary();Checks.require(Double.isFinite(amount) && amount>=0,"Invalid healing amount");
    PlayerSession p=player(target);
    if(!p.connected || p.permanentlyLeft || p.life!=ALIVE)return 0;
    double before=p.hp;
    p.hp=Math.min(p.maxHealth(),p.hp+amount);
    return p.hp-before;
  }

  public void regenerate(long now) {
    for (PlayerSession p : players.values())
      if (p.life == ALIVE && p.connected) {
        long since = now - p.lastPositiveDamageTick;
        if (now >= p.nextRegenerationTick && (p.adminRegeneration || since >= p.rules.regenDelayTicks)) {
          p.hp = Math.min(p.maxHealth(), p.hp + p.rules.regenHp);
          p.nextRegenerationTick = now + (p.adminRegeneration ? 1 : p.rules.regenIntervalTicks);
        }
      }
  }

  public void tick(long now) {
    Checks.require(now > processedTick, "duplicate or backwards life tick");
    processedTick = now;
    List<PlayerSession> ordered = new ArrayList<>(players.values());
    ordered.sort(Comparator.comparing(p -> p.id.toString()));
    for (PlayerSession p : ordered) {
      if (p.life != DOWNED) continue;
      if (p.rescueOwner != null) {
        PlayerSession a = player(p.rescueOwner);
        boolean valid =
            a.connected
                && a.life == ALIVE
                && a.sneaking
                && a.lastPositiveDamageTick != now
                && a.feet.distanceSquared(p.downAnchor) <= p.rules.radiusSquared;
        if (!valid) cancelRescue(a.id, "rescue.cancelled");
        else {
          p.rescueProgress++;
          int need =
              a.loadout.hasPerk("fast_revive") ? p.rules.fastRescueTicks : p.rules.rescueTicks;
          if (p.rescueProgress >= need) {
            a.revives++;
            revive(
                p,
                new RevivePlacement(p.downAnchor, p.downYaw, p.downPitch),
                now,
                ReviveCause.RESCUE);
            emit("rescue.complete", a.id, p.id);
          }
          continue;
        }
      }
      if (p.life == DOWNED && now > p.downTick) {
        p.bleedRemaining--;
        if (p.bleedRemaining == 0) dead(p);
      }
    }
  }

  private void dead(PlayerSession p) {
    if (p.life == DEAD) return;
    cancelRescue(p.id, "rescue.cancelled");
    cancelForTarget(p);
    p.life = DEAD;
    p.hp = 0;
    p.bleedRemaining = 0;
    p.deaths++;
    p.loadout.cancelActions();
    emit("player.dead", p.id, p.id);
  }

  private void revive(PlayerSession p, Vec3 position, long now, ReviveCause cause) {
    revive(p, new RevivePlacement(position, p.yaw, p.pitch), now, cause);
  }

  private void revive(PlayerSession p, RevivePlacement placement, long now, ReviveCause cause) {
    if (cause == ReviveCause.RESCUE) {
      // Success releases the same ownership without producing a false cancellation notice.
      Checks.require(p.rescueOwner != null, "Rescue completion lost its owner");
      PlayerSession rescuer = player(p.rescueOwner);
      Checks.require(p.id.equals(rescuer.rescueTarget), "Rescue completion target changed");
      rescuer.rescueTarget = null;
      p.rescueOwner = null;
      p.rescueProgress = 0;
    } else cancelForTarget(p);
    p.life = ALIVE;
    p.feet = placement.feet;
    p.yaw = placement.yaw;
    p.pitch = placement.pitch;
    p.hp = p.maxHealth();
    p.downAnchor = null;
    p.bleedRemaining = 0;
    p.rescueProgress = 0;
    p.invulnerableUntil = Math.addExact(now, p.rules.reviveInvulnerabilityTicks);
    p.damageReadyTick = now;
    p.lastPositiveDamageTick = now;
    p.loadout.cancelActions();
    p.nextRegenerationTick = now + p.rules.regenIntervalTicks;
    emit("player.revived", p.id, p.id, cause, events.connection(p.id), events.connection(p.id));
  }

  public ReasonCode machineRevive(Map<UUID, Vec3> safeDestinations, long now) {
    Map<UUID, RevivePlacement> placements = new LinkedHashMap<>();
    for (Map.Entry<UUID, Vec3> e : safeDestinations.entrySet()) {
      if (e.getValue() == null) return ReasonCode.NO_SAFE_POSITION;
      PlayerSession p = player(e.getKey());
      placements.put(p.id, new RevivePlacement(e.getValue(), p.yaw, p.pitch));
    }
    return machineRevivePlaced(placements, now);
  }

  public ReasonCode machineRevivePlaced(Map<UUID, RevivePlacement> safeDestinations, long now) {
    primary();
    Checks.nonnegative(now, "machine revive tick");
    if (safeDestinations.isEmpty()) return ReasonCode.NO_TARGETS;
    for (Map.Entry<UUID, RevivePlacement> e : safeDestinations.entrySet()) {
      PlayerSession p = player(e.getKey());
      if (!p.connected || p.life == ALIVE) return ReasonCode.INVALID_TARGET;
      if (e.getValue() == null) return ReasonCode.NO_SAFE_POSITION;
      Math.addExact(
          now,
          p.rules.reviveInvulnerabilityTicks); // Validate all target arithmetic before any life
      // changes.
    }
    List<UUID> ids = new ArrayList<>(safeDestinations.keySet());
    ids.sort(Comparator.comparing(UUID::toString));
    Snapshot before = snapshot();
    try {
      for (UUID id : ids) revive(player(id), safeDestinations.get(id), now, ReviveCause.MACHINE);
    } catch (RuntimeException failure) {
      undo(before);
      throw failure;
    }
    return ReasonCode.OK;
  }

  public void roundBoundary(Map<UUID, Vec3> spawnPositions, long now) {
    for (PlayerSession p : players.values())
      if (p.connected && p.life != ALIVE)
        Checks.require(spawnPositions.get(p.id) != null, "missing respawn point");
    for (PlayerSession p : players.values()) {
      if (p.life == DEAD) {
        p.loadout.clearPerks();
        p.loadout.clearSkill();
      }
      if (p.connected && p.life != ALIVE)
        revive(p, spawnPositions.get(p.id), now, ReviveCause.ROUND);
    }
  }

  public void disconnect(UUID id, boolean permanent) {
    PlayerSession p = player(id);
    if (p.life == ALIVE) {
      // A living quit creates a new body too; do not reuse a revived body's generation/anchor.
      long generation = Math.addExact(p.deathGeneration, 1);
      p.downAnchor = p.feet;
      p.downYaw = p.yaw;
      p.downPitch = p.pitch;
      p.deathGeneration = generation;
    }
    cancelRescue(id, "rescue.cancelled");
    dead(p);
    p.connected = false;
    p.sneaking = false;
    p.permanentlyLeft |= permanent;
    emit("player.disconnected", id, id);
  }

  public ReasonCode reconnect(UUID id) {
    return reconnect(id, events.connection(id));
  }

  public ReasonCode reconnect(UUID id, long connection) {
    primary();
    Checks.nonnegative(connection, "reconnect event connection");
    PlayerSession p = player(id);
    if (p.permanentlyLeft) return ReasonCode.STALE_SESSION;
    p.loadout.clearPerks();
    p.loadout.clearSkill();
    p.connected = true;
    p.sneaking = false;
    Checks.require(p.life == DEAD, "reconnect must be dead");
    emit("player.reconnected", id, id, ReviveCause.NONE, connection, connection);
    return ReasonCode.OK;
  }

  public void terminate() {
    for (PlayerSession p : players.values()) {
      cancelRescue(p.id, "rescue.cancelled");
      p.loadout.cancelActions();
      p.loadout.clearPerks();
      p.life = DEAD;
      p.hp = 0;
      p.bleedRemaining = 0;
      p.sneaking = false;
    }
  }
}

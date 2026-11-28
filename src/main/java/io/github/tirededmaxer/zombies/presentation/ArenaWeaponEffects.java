package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.weapon.WeaponCombatService;
import java.util.*;

/**
 * Consumes the exact combat-owned prefix; rendering never scatters a pellet or selects a target.
 */
public final class ArenaWeaponEffects implements ArenaCombatServices.WeaponEffectPublisher {
  private static final class Source {
    final WeaponCombatService.EffectEvent event;
    final long until;
    final boolean independent;

    Source(WeaponCombatService.EffectEvent event, long until, boolean independent) {
      this.event = event;
      this.until = until;
      this.independent = independent;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop arena;
  private final ArenaCombatServices combat;
  private final ArenaEffectScene scene;
  private final UUID world;
  private final long visualSeed;
  private final Map<EffectRequest, Source> sources = new IdentityHashMap<>();
  private long consumed, droppedStale, projected;
  private boolean busy, closed;

  public ArenaWeaponEffects(
      ArenaEventLoop arena,
      ArenaCombatServices combat,
      ArenaEffectScene scene,
      UUID world,
      long visualSeed) {
    this.arena = Objects.requireNonNull(arena);
    this.combat = Objects.requireNonNull(combat);
    this.scene = Objects.requireNonNull(scene);
    this.world = Objects.requireNonNull(world);
    this.visualSeed = visualSeed;
    Checks.require(combat.boundTo(arena) && scene.boundTo(arena), "Foreign weapon effect services");
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Weapon effects thread/reentrancy");
  }

  @Override
  public boolean boundTo(ArenaCombatServices combat) {
    primary();
    return this.combat == combat && combat.boundTo(arena);
  }

  /** Include this source check in EffectPort.emitterCurrent alongside actual owned-world guards. */
  public boolean owns(EffectRequest request) {
    Checks.require(Thread.currentThread() == owner, "Weapon source off owner");
    Source source = sources.get(request);
    if (closed
        || source == null
        || !request.match.equals(arena.matchId())
        || !request.world.equals(world)
        || arena.clock().simulationTick() > source.until
        || arena.flow().terminal()
        || arena.flow().state() == MatchStateMachine.State.DISPOSING
        || arena.flow().state() == MatchStateMachine.State.DISPOSED) return false;
    if (source.independent) return true; // launched rockets retain their original combat owner
    WeaponCombatService.EffectEvent e = source.event;
    // A committed shot still happened if its shooter was downed later in this same tick.
    if (arena.clock().simulationTick() == e.tick) return true;
    if (!arena.currentConnection(e.owner, e.connection)) return false;
    PlayerSession p = arena.life().player(e.owner);
    return p.connected()
        && !p.permanentlyLeft()
        && p.life() == PlayerSession.LifeState.ALIVE
        && p.deathGeneration() == e.lifeGeneration;
  }

  public long droppedStale() {
    primary();
    return droppedStale;
  }

  public long projected() {
    primary();
    return projected;
  }

  @Override
  public void publish(List<WeaponCombatService.EffectEvent> events, ArenaClock clock) {
    primary();
    Checks.require(
        arena.phase() == ArenaEventLoop.Phase.P10 && clock == arena.clock(),
        "Weapon effects outside owned P10");
    List<WeaponCombatService.EffectEvent> snapshot = new ArrayList<>(events);
    List<WeaponCombatService.EffectEvent> owned = combat.weapons().effects();
    Checks.require(snapshot.size() <= owned.size(), "Foreign weapon effect prefix");
    long previous = 0;
    for (int i = 0; i < snapshot.size(); i++) {
      WeaponCombatService.EffectEvent e = snapshot.get(i);
      Checks.require(
          e == owned.get(i)
              && e.match.equals(arena.matchId())
              && e.sequence > previous
              && e.tick <= clock.simulationTick(),
          "Changed/foreign weapon effects");
      arena.profile().weapon(e.weapon);
      previous = e.sequence;
    }
    busy = true;
    try {
      sources.entrySet().removeIf(e -> clock.simulationTick() > e.getValue().until);
      for (WeaponCombatService.EffectEvent e : snapshot) {
        if (e.sequence <= consumed) continue;
        if (closed
            || e.tick != clock.simulationTick()
            || arena.flow().terminal()
            || arena.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE
            || arena.flow().state() == MatchStateMachine.State.DISPOSING
            || arena.flow().state() == MatchStateMachine.State.DISPOSED) {
          droppedStale++;
          consumed = e.sequence;
          continue;
        }
        List<EffectRequest> requests = requests(e, clock.serviceTick());
        for (EffectRequest r : requests) {
          long lifetime = 1;
          for (EffectContent.Preset p : arena.profile().effects.particles(r.event, null))
            lifetime = Math.max(lifetime, p.duration);
          boolean independent =
              e.weapon.equals("rocket_launcher")
                  && r.projection != EffectRequest.Projection.SOUND_ONLY;
          Source source = new Source(e, Math.addExact(e.tick, lifetime - 1), independent);
          sources.put(r, source);
          if (scene.offer(r)) projected++;
        }
        consumed = e.sequence;
      }
    } finally {
      busy = false;
    }
  }

  private List<EffectRequest> requests(WeaponCombatService.EffectEvent e, long serviceTick) {
    String attack = arena.profile().effects.weaponEvents.get(e.weapon);
    List<EffectRequest.Segment> paths = new ArrayList<>();
    for (WeaponCombatService.ResolvedPath p : e.paths)
      paths.add(new EffectRequest.Segment(p.start, p.end));
    List<EffectRequest> result = new ArrayList<>();
    if (e.kind == WeaponCombatService.EffectKind.RELOAD_START) {
      result.add(request(e, "weapon.reload_start", "reload", e.owner, e.lifeGeneration,
          serviceTick, Collections.emptyList(), EffectRequest.Projection.SOUND_ONLY));
    } else if (e.kind == WeaponCombatService.EffectKind.ROCKET_MOVE) {
      result.add(
          request(
              e,
              attack,
              "trail",
              e.shotKey,
              e.shotId,
              serviceTick,
              paths,
              EffectRequest.Projection.PARTICLES_ONLY));
    } else if (e.kind == WeaponCombatService.EffectKind.ROCKET_IMPACT) {
      result.add(
          request(
              e,
              "weapon.rocket.impact",
              "impact",
              e.shotKey,
              e.shotId,
              serviceTick,
              paths,
              EffectRequest.Projection.ALL));
    } else if (e.weapon.equals("rocket_launcher")) {
      result.add(
          request(
              e,
              attack,
              "launch-sound",
              e.owner,
              e.lifeGeneration,
              serviceTick,
              paths,
              EffectRequest.Projection.SOUND_ONLY));
      result.add(
          request(
              e,
              attack,
              "launch-trail",
              e.shotKey,
              e.shotId,
              serviceTick,
              paths,
              EffectRequest.Projection.PARTICLES_ONLY));
    } else
      result.add(
          request(
              e,
              attack,
              "attack",
              e.owner,
              e.lifeGeneration,
              serviceTick,
              paths,
              EffectRequest.Projection.ALL));
    return result;
  }

  private EffectRequest request(
      WeaponCombatService.EffectEvent e,
      String event,
      String role,
      UUID emitter,
      long generation,
      long service,
      List<EffectRequest.Segment> paths,
      EffectRequest.Projection projection) {
    long seed = DeterministicRandom.stream(visualSeed, "visual/" + e.shotKey).nextLong();
    return new EffectRequest(
        e.match,
        world,
        emitter,
        e.owner,
        event,
        "weapon-effects/" + e.sequence + "/" + role,
        null,
        generation,
        e.tick,
        service,
        seed,
        e.anchor,
        paths,
        e.hits,
        false,
        projection);
  }

  public void close() {
    primary();
    closed = true;
    sources.clear();
  }
}

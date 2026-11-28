package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Real lifecycle/hit/windup effect projection; ambient uses live geometry in this arena's P10. */
public final class ArenaMobEffects implements ArenaCombatServices.MobEffectPublisher {
  private enum Role {
    INSTANT,
    CHILD,
    WINDUP,
    AMBIENT
  }

  private static final class Source {
    final Role role;
    final long id, born, generation, until;

    Source(Role role, long id, long born, long generation, long until) {
      this.role = role;
      this.id = id;
      this.born = born;
      this.generation = generation;
      this.until = until;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop arena;
  private final ArenaCombatServices combat;
  private final ArenaEffectScene scene;
  private final UUID world;
  private final long seed;
  private final Map<EffectRequest, Source> sources = new IdentityHashMap<>();
  private long mobSequence, hitSequence, skillSequence, droppedStale, projected;
  private boolean busy, closed;

  public ArenaMobEffects(
      ArenaEventLoop arena,
      ArenaCombatServices combat,
      ArenaEffectScene scene,
      UUID world,
      long visualSeed) {
    this.arena = Objects.requireNonNull(arena);
    this.combat = Objects.requireNonNull(combat);
    this.scene = Objects.requireNonNull(scene);
    this.world = Objects.requireNonNull(world);
    seed = visualSeed;
    Checks.require(combat.boundTo(arena) && scene.boundTo(arena), "Foreign mob effect services");
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Mob effect thread/reentrancy");
  }

  @Override
  public boolean boundTo(ArenaCombatServices combat) {
    primary();
    return this.combat == combat && combat.boundTo(arena);
  }

  public boolean owns(EffectRequest request) {
    Checks.require(Thread.currentThread() == owner, "Mob effect source off owner");
    Source s = sources.get(request);
    if (closed
        || s == null
        || !request.world.equals(world)
        || !request.match.equals(arena.matchId())
        || arena.clock().simulationTick() > s.until
        || arena.flow().terminal()
        || arena.flow().state() == MatchStateMachine.State.DISPOSING
        || arena.flow().state() == MatchStateMachine.State.DISPOSED) return false;
    if (s.role == Role.INSTANT) return true;
    MobLifecycleService.Entry e = combat.mobs().entry(s.id);
    if (e == null || !e.hostile.alive() || e.removal() != null || e.plan.bornTick != s.born)
      return false;
    if (s.role != Role.WINDUP) return true;
    MobAiService.View view = combat.ai().view(s.id);
    return view != null
        && view.skill == MobAiService.SkillPhase.WINDUP
        && view.skillGeneration == s.generation;
  }

  public long projected() {
    primary();
    return projected;
  }

  public long droppedStale() {
    primary();
    return droppedStale;
  }

  @Override
  public void publish(
      List<MobLifecycleService.Event> mobs,
      List<ArenaCombatServices.HitEvent> hits,
      List<MobAiService.SkillEvent> skills,
      ArenaClock clock) {
    primary();
    Checks.require(
        arena.phase() == ArenaEventLoop.Phase.P10 && clock == arena.clock(),
        "Mob effects outside owned P10");
    combat.requireMobEffectPrefix(mobs, hits, skills);
    // Validate the entire captured batch before issuing even the first cosmetic request.
    long previous = 0;
    for (MobLifecycleService.Event e : mobs) {
      Checks.require(
          e.plan.match.equals(arena.matchId())
              && e.sequence > previous
              && e.tick <= clock.simulationTick(),
          "Foreign/unordered lifecycle effect");
      previous = e.sequence;
      Checks.require(arena.profile().mobs.containsKey(e.plan.mob), "Unknown lifecycle family");
      if (e.plan.origin == MobLifecycleService.Origin.CHILD)
        Checks.require(
            arena.profile().mobs.containsKey(e.plan.parentMob), "Missing child parent family");
    }
    previous = 0;
    for (ArenaCombatServices.HitEvent e : hits) {
      Checks.require(
          e.sequence > previous
              && e.tick <= clock.simulationTick()
              && arena.profile().mobs.containsKey(e.mob),
          "Foreign/unordered hit effect");
      previous = e.sequence;
    }
    previous = 0;
    for (MobAiService.SkillEvent e : skills) {
      Checks.require(
          e.plan.match.equals(arena.matchId())
              && e.sequence > previous
              && e.tick <= clock.simulationTick(),
          "Foreign/unordered skill effect");
      previous = e.sequence;
    }
    busy = true;
    try {
      sources.entrySet().removeIf(e -> clock.simulationTick() > e.getValue().until);
      for (MobLifecycleService.Event e : mobs) {
        if (e.sequence <= mobSequence) continue;
        if (!usable(e.tick, clock)) droppedStale++;
        else if (e.kind == MobLifecycleService.EventKind.KILLED) {
          emit(
              "mob.death",
              e.plan.mob,
              e.plan.id,
              e.plan.bornTick,
              e.sequence,
              "death",
              e.tick,
              e.feet,
              e.killer,
              Role.INSTANT,
              0,
              clock);
        } else if (e.kind == MobLifecycleService.EventKind.SPAWNED
            && e.plan.origin == MobLifecycleService.Origin.CHILD) {
          emit(
              "mob.split",
              e.plan.parentMob,
              e.plan.id,
              e.plan.bornTick,
              e.sequence,
              "child-spawn",
              e.tick,
              e.feet,
              null,
              Role.CHILD,
              0,
              clock,
              e.plan.parent);
        }
        mobSequence = e.sequence;
      }
      for (ArenaCombatServices.HitEvent e : hits) {
        if (e.sequence <= hitSequence) continue;
        if (!usable(e.tick, clock)) droppedStale++;
        // DoT/spell feet are not a ray contact surface: don't invent an impact there.
        else if (e.appliedHp > 0 && !e.periodic && e.damageKind.equals("WEAPON"))
          emit(
              "mob.hit",
              e.mob,
              e.target,
              0,
              e.sequence,
              "hit",
              e.tick,
              e.point,
              e.owner,
              Role.INSTANT,
              0,
              clock);
        hitSequence = e.sequence;
      }
      for (MobAiService.SkillEvent e : skills) {
        if (e.sequence <= skillSequence) continue;
        if (!usable(e.tick, clock)) droppedStale++;
        else if (e.phase == MobAiService.SkillPhase.WINDUP)
          emit(
              "mob.skill",
              e.plan.mob,
              e.plan.id,
              e.plan.bornTick,
              e.sequence,
              "windup",
              e.tick,
              e.feet,
              null,
              Role.WINDUP,
              e.generation,
              clock);
        skillSequence = e.sequence;
      }
      if (usable(clock.simulationTick(), clock))
        for (MobLifecycleService.Entry e : combat.mobs().entries()) {
          if (!e.hostile.alive()
              || e.removal() != null
              || (clock.simulationTick() + e.plan.id)
                      % arena.profile().effects.ambientInterval
                  != 0) continue;
          if (arena.profile().effects.particles("mob.ambient", e.plan.mob).isEmpty()) continue;
          emit(
              "mob.ambient",
              e.plan.mob,
              e.plan.id,
              e.plan.bornTick,
              clock.simulationTick(),
              "ambient",
              clock.simulationTick(),
              new Vec3(e.hostile.feet().x, e.hostile.bounds().max.y + .15, e.hostile.feet().z),
              null,
              Role.AMBIENT,
              0,
              clock);
        }
    } finally {
      busy = false;
    }
  }

  private boolean usable(long tick, ArenaClock clock) {
    return !closed
        && tick == clock.simulationTick()
        && arena.flow().active()
        && arena.flow().state() != MatchStateMachine.State.TECHNICAL_PAUSE;
  }

  private void emit(
      String event,
      String mob,
      long id,
      long born,
      long sequence,
      String stream,
      long tick,
      Vec3 at,
      UUID actor,
      Role role,
      long generation,
      ArenaClock clock) {
    emit(event, mob, id, born, sequence, stream, tick, at, actor, role, generation, clock, id);
  }

  private void emit(
      String event,
      String mob,
      long id,
      long born,
      long sequence,
      String stream,
      long tick,
      Vec3 at,
      UUID actor,
      Role role,
      long generation,
      ArenaClock clock,
      long emitterId) {
    List<EffectContent.Preset> presets = arena.profile().effects.particles(event, mob);
    if (presets.isEmpty() && !event.equals("mob.skill")) return;
    long duration = 1;
    for (EffectContent.Preset p : presets) duration = Math.max(duration, p.duration);
    UUID emitter =
        UUID.nameUUIDFromBytes(
            (arena.matchId() + "/mob/" + emitterId).getBytes(StandardCharsets.UTF_8));
    String cause = "mob-effects/" + stream + "/" + sequence + "/" + id;
    long visual = DeterministicRandom.stream(seed, cause).nextLong();
    EffectRequest request =
        new EffectRequest(
            arena.matchId(),
            world,
            emitter,
            actor,
            event,
            cause,
            mob,
            role == Role.CHILD ? 0 : born,
            tick,
            clock.serviceTick(),
            visual,
            Objects.requireNonNull(at),
            Collections.emptyList(),
            event.equals("mob.hit") ? Collections.singletonList(at) : Collections.emptyList(),
            false);
    sources.put(request, new Source(role, id, born, generation, Math.addExact(tick, duration - 1)));
    if (scene.offer(request)) projected++;
  }

  public void close() {
    primary();
    closed = true;
    sources.clear();
  }
}

package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** A committed event snapshot. Paths and hit positions come from combat, never from rendering. */
public final class EffectRequest {
  public enum Projection {
    ALL,
    SOUND_ONLY,
    PARTICLES_ONLY
  }

  public static final class Segment {
    public final Vec3 start, end;

    public Segment(Vec3 start, Vec3 end) {
      this.start = Objects.requireNonNull(start);
      this.end = Objects.requireNonNull(end);
      Checks.require(start.distanceSquared(end) <= 4096.0 * 4096, "Effect path too long");
    }

    public double length() {
      return Math.sqrt(start.distanceSquared(end));
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Segment
          && start.equals(((Segment) other).start)
          && end.equals(((Segment) other).end);
    }

    @Override
    public int hashCode() {
      return Objects.hash(start, end);
    }
  }

  public final UUID match, world, emitter, actor;
  public final String event, causation, mob;
  public final long generation, simulationTick, serviceTick, visualSeed;
  public final Vec3 anchor;
  public final List<Segment> paths;
  public final List<Vec3> hits;
  public final boolean vanillaSound;
  public final Projection projection;

  public EffectRequest(
      UUID match,
      UUID world,
      UUID emitter,
      UUID actor,
      String event,
      String causation,
      String mob,
      long generation,
      long simulationTick,
      long serviceTick,
      long visualSeed,
      Vec3 anchor,
      List<Segment> paths,
      List<Vec3> hits,
      boolean vanillaSound) {
    this(
        match,
        world,
        emitter,
        actor,
        event,
        causation,
        mob,
        generation,
        simulationTick,
        serviceTick,
        visualSeed,
        anchor,
        paths,
        hits,
        vanillaSound,
        Projection.ALL);
  }

  public EffectRequest(
      UUID match,
      UUID world,
      UUID emitter,
      UUID actor,
      String event,
      String causation,
      String mob,
      long generation,
      long simulationTick,
      long serviceTick,
      long visualSeed,
      Vec3 anchor,
      List<Segment> paths,
      List<Vec3> hits,
      boolean vanillaSound,
      Projection projection) {
    this.match = Objects.requireNonNull(match);
    this.world = Objects.requireNonNull(world);
    this.emitter = Objects.requireNonNull(emitter);
    this.actor = actor;
    Checks.require(
        event != null
            && !event.isEmpty()
            && event.length() <= 128
            && causation != null
            && !causation.isEmpty()
            && causation.length() <= 256,
        "Missing effect identity");
    this.event = event;
    this.causation = causation;
    this.mob = mob;
    this.generation = Checks.nonnegative(generation, "effect generation");
    this.simulationTick = Checks.nonnegative(simulationTick, "effect simulation tick");
    this.serviceTick = Checks.nonnegative(serviceTick, "effect service tick");
    this.visualSeed = visualSeed;
    this.anchor = Objects.requireNonNull(anchor);
    Checks.require(paths.size() <= 256 && hits.size() <= 256, "Too many resolved effect paths");
    List<Segment> p = new ArrayList<>(paths);
    List<Vec3> h = new ArrayList<>(hits);
    for (Segment s : p) Objects.requireNonNull(s);
    for (Vec3 v : h) Objects.requireNonNull(v);
    this.paths = Collections.unmodifiableList(p);
    this.hits = Collections.unmodifiableList(h);
    this.vanillaSound = vanillaSound;
    this.projection = Objects.requireNonNull(projection);
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof EffectRequest)) return false;
    EffectRequest r = (EffectRequest) o;
    return match.equals(r.match)
        && world.equals(r.world)
        && emitter.equals(r.emitter)
        && Objects.equals(actor, r.actor)
        && event.equals(r.event)
        && causation.equals(r.causation)
        && Objects.equals(mob, r.mob)
        && generation == r.generation
        && simulationTick == r.simulationTick
        && serviceTick == r.serviceTick
        && visualSeed == r.visualSeed
        && anchor.equals(r.anchor)
        && paths.equals(r.paths)
        && hits.equals(r.hits)
        && vanillaSound == r.vanillaSound
        && projection == r.projection;
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        match,
        world,
        emitter,
        actor,
        event,
        causation,
        mob,
        generation,
        simulationTick,
        serviceTick,
        visualSeed,
        anchor,
        paths,
        hits,
        vanillaSound,
        projection);
  }
}

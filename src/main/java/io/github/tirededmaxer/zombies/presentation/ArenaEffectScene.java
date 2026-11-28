package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** P10 bounded decorative output. Delayed plans cannot change any gameplay authority. */
public final class ArenaEffectScene {
  public enum Delivery {
    CONFIRMED,
    PENDING,
    DROPPED
  }

  public interface Port {
    boolean current(Frame frame);

    /** Match/world/owner generation; conditional plans additionally require the real live state. */
    boolean emitterCurrent(EffectRequest request);

    Vec3 feet(Frame frame);

    Delivery emit(Emission emission);

    /** Read-only receipt settlement and stale unencoded retirement, never a replay. */
    void settle(long serviceTick);

    void failed(Frame frame, Throwable error);
  }

  public static final class Emission {
    public final Frame frame;
    public final String id;
    public final EffectRequest request;
    public final EffectContent.Event sound;
    public final EffectContent.Preset particle;
    public final boolean listenerSound;
    public final Vec3 position;
    public final int count;
    public final long serviceTick;

    private Emission(
        Frame frame,
        String id,
        EffectRequest request,
        EffectContent.Event sound,
        EffectContent.Preset particle,
        Vec3 position,
        int count,
        long serviceTick) {
      this.frame = frame;
      this.id = id;
      this.request = request;
      this.sound = sound;
      listenerSound = sound != null && atListener(sound, request, frame.viewer);
      this.particle = particle;
      this.position = position;
      this.count = count;
      this.serviceTick = serviceTick;
    }
  }

  public static boolean atListener(EffectContent.Event sound, EffectRequest request, UUID viewer) {
    return sound.listenerPosition
        && (!request.event.startsWith("weapon.") || viewer.equals(request.actor));
  }

  /** Emitted means accepted or pending output, not proof of transport/client display. */
  public static final class Counts {
    public final long requestedParticles, emittedParticles, droppedParticles;
    public final long requestedSounds, emittedSounds, droppedSounds;

    private Counts(long rp, long ep, long rs, long es) {
      requestedParticles = rp;
      emittedParticles = ep;
      droppedParticles = rp - ep;
      requestedSounds = rs;
      emittedSounds = es;
      droppedSounds = rs - es;
    }
  }

  private static final class Counter {
    long rp, ep, rs, es;
  }

  private static final class Key {
    final UUID emitter;
    final String event, cause;
    final long tick, generation;

    Key(EffectRequest r) {
      emitter = r.emitter;
      event = r.event;
      cause = r.causation;
      tick = r.simulationTick;
      generation = r.generation;
    }

    @Override
    public boolean equals(Object o) {
      if (!(o instanceof Key)) return false;
      Key k = (Key) o;
      return emitter.equals(k.emitter)
          && event.equals(k.event)
          && cause.equals(k.cause)
          && tick == k.tick
          && generation == k.generation;
    }

    @Override
    public int hashCode() {
      return Objects.hash(emitter, event, cause, tick, generation);
    }

    String identity() {
      // Length-delimited fields avoid identities colliding through separators in a causation ID.
      return emitter
          + "/"
          + generation
          + "/"
          + tick
          + "/"
          + event.length()
          + ":"
          + event
          + cause.length()
          + ":"
          + cause;
    }
  }

  private static final class Gap {
    final UUID emitter;
    final String event;
    final long generation;

    Gap(EffectRequest r, String event) {
      emitter = r.emitter;
      generation = r.generation;
      this.event = event;
    }

    @Override
    public boolean equals(Object o) {
      if (!(o instanceof Gap)) return false;
      Gap g = (Gap) o;
      return emitter.equals(g.emitter) && generation == g.generation && event.equals(g.event);
    }

    @Override
    public int hashCode() {
      return Objects.hash(emitter, generation, event);
    }
  }

  private static final class Task {
    final EffectRequest request;
    final Key key;
    final EffectContent.Event sound;
    final EffectContent.Preset particle;
    final List<List<Vec3>> frames;
    int index;

    Task(EffectRequest r, EffectContent.Event s, EffectContent.Preset p, List<List<Vec3>> frames) {
      request = r;
      key = new Key(r);
      sound = s;
      particle = p;
      this.frames = frames;
    }

    long due() {
      if (sound != null)
        return Math.addExact(
            sound.terminal ? request.serviceTick : request.simulationTick,
            sound.delay + (long) index * sound.gap);
      return Math.addExact(request.simulationTick, (long) index * particle.interval);
    }

    int size() {
      return sound != null ? sound.repeats : frames.size();
    }
  }

  private static final class Candidate {
    final Task task;
    final int frame;

    Candidate(Task task, int frame) {
      this.task = task;
      this.frame = frame;
    }
  }

  private static final class Viewer {
    final Frame frame;
    final Map<Gap, Long> sounds = new HashMap<>();
    long tick = -1;
    int particles, packets, soundCount;

    Viewer(Frame f) {
      frame = f;
    }

    void reset(long t) {
      if (tick != t) {
        tick = t;
        particles = packets = soundCount = 0;
      }
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop arena;
  private final EffectContent content;
  private final Port port;
  private final Map<Key, EffectRequest> seen = new LinkedHashMap<>();
  private final Map<Key, Counter> counters = new LinkedHashMap<>();
  private final Map<Gap, Long> conditional = new HashMap<>();
  private final List<Task> tasks = new ArrayList<>();
  private final Map<UUID, Viewer> viewers = new LinkedHashMap<>();
  private long published = -1;
  private Key terminal;
  private boolean busy, closed;

  public ArenaEffectScene(ArenaEventLoop arena, Port port) {
    this(arena, arena.profile().effects, port);
  }

  public ArenaEffectScene(ArenaEventLoop arena, EffectContent content, Port port) {
    this.arena = Objects.requireNonNull(arena);
    this.content = Objects.requireNonNull(content);
    this.port = Objects.requireNonNull(port);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Effect scene thread/reentrancy");
  }

  private boolean current(Frame f) {
    if (!f.match.equals(arena.matchId()) || !arena.currentConnection(f.viewer, f.connection))
      return false;
    PlayerSession p = arena.life().player(f.viewer);
    return p.connected() && !p.permanentlyLeft() && port.current(f);
  }

  public Counts counts(EffectRequest r) {
    primary();
    Counter c = counters.get(new Key(r));
    return c == null ? new Counts(0, 0, 0, 0) : new Counts(c.rp, c.ep, c.rs, c.es);
  }

  public int pendingPlans() {
    primary();
    return tasks.size();
  }

  /** Lower-priority native feedback shares the exact already-published viewer budget. */
  public int reserveExternalParticles(Frame frame, int points, int count) {
    primary();
    Checks.require(points >= 0 && count > 0, "Invalid external particle request");
    Viewer viewer = externalViewer(frame);
    if (viewer == null) return 0;
    int selected =
        Math.min(
            points,
            Math.min(
                content.packetBudget - viewer.packets,
                (content.particleBudget - viewer.particles) / count));
    viewer.packets += selected;
    viewer.particles += selected * count;
    return selected;
  }

  public boolean reserveExternalSound(Frame frame) {
    primary();
    Viewer viewer = externalViewer(frame);
    if (viewer == null || viewer.soundCount >= content.soundBudget) return false;
    viewer.soundCount++;
    return true;
  }

  private Viewer externalViewer(Frame frame) {
    Checks.require(arena.phase() == ArenaEventLoop.Phase.P10, "External feedback outside P10");
    if (closed || published != arena.clock().serviceTick() || !current(frame)) return null;
    Viewer viewer = viewers.get(frame.viewer);
    return viewer != null && viewer.frame.equals(frame) ? viewer : null;
  }

  public boolean boundTo(ArenaEventLoop arena) {
    primary();
    return this.arena == arena;
  }

  /** Caller supplies the committed event in its actual simulation/service tick, before P10. */
  public boolean offer(EffectRequest r) {
    primary();
    Objects.requireNonNull(r);
    Checks.require(r.match.equals(arena.matchId()), "Foreign effect match");
    if (seen.size() >= 60000) retireHistory(arena.clock().serviceTick(), true);
    Key key = new Key(r);
    EffectRequest previous = seen.get(key);
    if (previous != null) {
      Checks.require(previous.equals(r), "Effect identity reused");
      return false;
    }
    Checks.require(
        !closed
            && r.simulationTick == arena.clock().simulationTick()
            && r.serviceTick == arena.clock().serviceTick()
            && r.serviceTick > published,
        "Stale effect submission");
    if (!port.emitterCurrent(r)) return false;
    EffectContent.Event event = content.events.get(r.event);
    Checks.require(
        event != null
            || Arrays.asList("mob.hit", "mob.death", "mob.ambient", "mob.child_spawn")
                .contains(r.event),
        "Unknown effect event");
    if (arena.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE) return false;
    if (event != null && event.buyerOnly) {
      Checks.require(
          r.actor != null && arena.flow().roster().contains(r.actor), "Missing effect buyer");
    }
    if (event != null && event.terminal) {
      Checks.require(
          (r.event.equals("match.win") && arena.flow().state() == MatchStateMachine.State.WON)
              || (r.event.equals("match.lose")
                  && arena.flow().state() == MatchStateMachine.State.LOST),
          "Uncommitted terminal effect");
      if (terminal != null) return false;
    }
    List<Task> planned = new ArrayList<>();
    boolean hurtAlreadyPlayed =
        r.vanillaSound && (r.event.equals("player.downed") || r.event.equals("player.fully_dead"));
    if (event != null
        && event.sound != null
        && !hurtAlreadyPlayed
        && r.projection != EffectRequest.Projection.PARTICLES_ONLY)
      planned.add(new Task(r, event, null, Collections.emptyList()));
    List<EffectContent.Preset> resolved = content.particles(r.event, r.mob);
    for (EffectContent.Preset p :
        r.projection == EffectRequest.Projection.SOUND_ONLY
            ? Collections.<EffectContent.Preset>emptyList()
            : resolved) {
      List<List<Vec3>> frames = new ArrayList<>();
      if (r.event.equals("mob.ambient")) {
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i < Math.min(p.maxPoints, content.ambientPoints); i++)
          points.add(r.anchor);
        frames.add(Collections.unmodifiableList(points));
      } else for (int i = 0; i < p.frames(); i++) frames.add(EffectGeometry.sample(p, r, i));
      // Conditional paths are refreshed from actual state by a new committed snapshot per interval.
      Gap gap = new Gap(r, p.id);
      int interval = r.event.equals("mob.ambient") ? content.ambientInterval : p.interval;
      Long last = conditional.get(gap);
      if ((p.conditional || r.event.equals("mob.ambient"))
          && last != null
          && r.simulationTick - last < interval) continue;
      planned.add(new Task(r, null, p, Collections.unmodifiableList(frames)));
    }
    Checks.require(
        seen.size() < 65536 && tasks.size() + planned.size() <= 4096,
        "Effect plan ownership limit");
    // No ownership changes until every geometry plan has validated.
    seen.put(key, r);
    counters.put(key, new Counter());
    if (event != null && event.terminal) terminal = key;
    for (Task t : planned)
      if (t.particle != null && (t.particle.conditional || r.event.equals("mob.ambient")))
        conditional.put(new Gap(r, t.particle.id), r.simulationTick);
    tasks.addAll(planned);
    return true;
  }

  private static int particlePriority(Task t) {
    String event = t.request.event;
    if (event.equals("mob.skill")) return 0;
    if (event.endsWith(".attack")) return 1;
    if (event.equals("weapon.rocket.impact") || event.equals("mob.hit")) return 2;
    if (event.equals("mob.split") || event.equals("mob.child_spawn")) return 3;
    if (event.equals("mob.ambient")) return 5;
    return 4;
  }

  private static int stable(Candidate a, Candidate b, boolean sound) {
    Task x = a.task, y = b.task;
    int p =
        Integer.compare(
            sound ? x.sound.soundPriority : particlePriority(x),
            sound ? y.sound.soundPriority : particlePriority(y));
    if (p == 0) p = Long.compare(x.request.simulationTick, y.request.simulationTick);
    if (p == 0) p = x.request.emitter.compareTo(y.request.emitter);
    if (p == 0)
      p = (sound ? x.sound.id : x.particle.id).compareTo(sound ? y.sound.id : y.particle.id);
    if (p == 0) p = x.request.causation.compareTo(y.request.causation);
    if (p == 0) p = Long.compare(x.request.generation, y.request.generation);
    return p;
  }

  private void retireHistory(long service, boolean pressure) {
    Set<Key> active = new HashSet<>();
    for (Task task : tasks) active.add(task.key);
    for (Iterator<Map.Entry<Key, EffectRequest>> it = seen.entrySet().iterator(); it.hasNext();) {
      Map.Entry<Key, EffectRequest> entry = it.next();
      long age = service - entry.getValue().serviceTick;
      if ((age > 1200 || pressure && age > 0) && !active.contains(entry.getKey())) {
        counters.remove(entry.getKey());
        it.remove();
      }
    }
  }

  public void publish(Collection<Frame> frames) {
    primary();
    Checks.require(arena.phase() == ArenaEventLoop.Phase.P10, "Effect publish outside P10");
    long service = arena.clock().serviceTick(), simulation = arena.clock().simulationTick();
    if (published == service) return;
    List<Frame> snapshots = new ArrayList<>(frames);
    Set<UUID> unique = new HashSet<>();
    for (Frame f : snapshots) Checks.require(unique.add(f.viewer), "Duplicate effect viewer");
    busy = true;
    try {
      port.settle(service);
      published = service;
      // Preserve live delayed plans and a minute of diagnostic history. Finished effects must
      // not accumulate until a long match hits the ownership cap and loses all future visuals.
      if (service % 100 == 0) retireHistory(service, false);
      viewers
          .entrySet()
          .removeIf(e -> !unique.contains(e.getKey()) || !current(e.getValue().frame));
      List<Viewer> audience = new ArrayList<>();
      for (Frame f : snapshots)
        if (current(f)) {
          Viewer v = viewers.get(f.viewer);
          if (v == null || !v.frame.equals(f)) {
            v = new Viewer(f);
            viewers.put(f.viewer, v);
          }
          v.reset(service);
          audience.add(v);
        }
      List<Candidate> sounds = new ArrayList<>(), particles = new ArrayList<>();
      for (Iterator<Task> it = tasks.iterator(); it.hasNext(); ) {
        Task t = it.next();
        boolean terminalSound = t.sound != null && t.sound.terminal;
        boolean ending =
            terminal != null
                || arena.flow().terminal()
                || arena.flow().state() == MatchStateMachine.State.DISPOSING
                || arena.flow().state() == MatchStateMachine.State.DISPOSED;
        if (closed || !port.emitterCurrent(t.request) || (!terminalSound && ending)) {
          it.remove();
          continue;
        }
        if (!terminalSound && arena.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE)
          continue;
        long now = terminalSound ? service : simulation;
        while (t.index < t.size() && t.due() < now) t.index++; // Never burst overdue decoration.
        if (t.index < t.size() && t.due() == now) {
          Candidate c = new Candidate(t, t.index++);
          (t.sound != null ? sounds : particles).add(c);
        }
        if (t.index == t.size()) it.remove();
      }
      sounds.sort((a, b) -> stable(a, b, true));
      particles.sort((a, b) -> stable(a, b, false));
      List<Candidate> ambient = new ArrayList<>();
      for (Candidate c : particles) if (c.task.request.event.equals("mob.ambient")) ambient.add(c);
      if (!ambient.isEmpty())
        Collections.rotate(ambient, -(int) ((simulation / content.ambientInterval) % ambient.size()));
      for (Viewer v : audience) {
        try {
          Vec3 feet = Objects.requireNonNull(port.feet(v.frame));
          for (Candidate c : sounds) sound(v, c, feet, service);
          for (Candidate c : ambient) particles(v, c, feet, service, content.ambientBudget);
          for (Candidate c : particles)
            if (!c.task.request.event.equals("mob.ambient"))
              particles(v, c, feet, service, content.particleBudget);
        } catch (RuntimeException error) {
          port.failed(v.frame, error);
        }
      }
    } finally {
      busy = false;
    }
  }

  private Delivery emit(Viewer v, Task t, int frame, int point, Vec3 at, int count, long service) {
    if (!current(v.frame) || !port.emitterCurrent(t.request)) return Delivery.DROPPED;
    String raw =
        t.key.identity()
            + "/"
            + (t.sound != null ? "sound" : t.particle.id)
            + "/"
            + frame
            + "/"
            + point;
    String id = UUID.nameUUIDFromBytes(raw.getBytes(StandardCharsets.UTF_8)).toString();
    return Objects.requireNonNull(
        port.emit(new Emission(v.frame, id, t.request, t.sound, t.particle, at, count, service)));
  }

  private void sound(Viewer v, Candidate c, Vec3 feet, long service) {
    Task t = c.task;
    EffectContent.Event s = t.sound;
    if (!v.frame.world.equals(t.request.world)
        || (s.buyerOnly && !v.frame.viewer.equals(t.request.actor))
        || (s.skipTerminal && arena.flow().terminal())) return;
    boolean listener = atListener(s, t.request, v.frame.viewer);
    if (!listener && feet.distanceSquared(t.request.anchor) > s.soundRadiusSquared) return;
    Counter count = counters.get(t.key);
    count.rs++;
    Gap key = new Gap(t.request, s.id);
    long now = s.terminal ? service : arena.clock().simulationTick();
    Long last = v.sounds.get(key);
    if (v.soundCount >= content.soundBudget || (last != null && now - last < s.gap)) return;
    v.soundCount++;
    v.sounds.put(key, now);
    if (emit(v, t, c.frame, 0, listener ? feet : t.request.anchor, 0, service)
        != Delivery.DROPPED) count.es++;
  }

  private void particles(Viewer v, Candidate c, Vec3 feet, long service, int particleLimit) {
    Task t = c.task;
    EffectContent.Preset p = t.particle;
    if (!v.frame.world.equals(t.request.world)) return;
    List<Vec3> visible = new ArrayList<>();
    Vec3 eye = feet.add(new Vec3(0, 1.62, 0));
    boolean shooter =
        v.frame.viewer.equals(t.request.actor) && t.request.event.startsWith("weapon.");
    for (Vec3 at : t.frames.get(c.frame)) {
      // Native billboards at the shooter's eye otherwise cover the entire first-person view.
      if (shooter && eye.distanceSquared(at) < 1) continue;
      if (feet.distanceSquared(at) <= content.particleRadiusSquared) visible.add(at);
    }
    Counter count = counters.get(t.key);
    count.rp += (long) visible.size() * p.count;
    int selected =
        Math.min(
            visible.size(),
            Math.min(
                content.packetBudget - v.packets,
                Math.max(0, particleLimit - v.particles) / p.count));
    for (int j = 0; j < selected; j++) {
      int point = (int) EffectGeometry.index(j, selected, visible.size());
      v.packets++;
      v.particles += p.count;
      if (emit(v, t, c.frame, point, visible.get(point), p.count, service) != Delivery.DROPPED)
        count.ep += p.count;
    }
  }

  /** Drop future emission plans. Native pending receipts remain owned by the output adapter. */
  public void close() {
    primary();
    tasks.clear();
    viewers.clear();
    closed = true;
  }
}

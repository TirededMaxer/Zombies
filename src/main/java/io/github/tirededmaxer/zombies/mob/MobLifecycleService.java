package io.github.tirededmaxer.zombies.mob;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.RoundScheduler;
import java.util.*;

/** One match's hostile authority, native registration boundary and bounded child reservations. */
public final class MobLifecycleService {
  public enum Origin {
    PRIMARY,
    CHILD,
    ENCOUNTER
  }

  public enum Removal {
    COMBAT,
    CLEANUP,
    EXPIRY,
    SELF_EXPLOSION,
    SPAWN_ROLLBACK
  }

  public enum ChildReason {
    DEATH,
    PERIODIC,
    ABILITY,
    SPAWN_COMPANION
  }

  public enum EventKind {
    SPAWNED,
    KILLED,
    REMOVED,
    CHILD_SUPPRESSED
  }

  public static final class Plan {
    public final UUID match;
    public final long id, parent, bornTick;
    public final String difficulty, mob;
    public final String parentMob;
    public final int round, wave;
    public final Origin origin;
    public final MobDefinition definition;
    public final MobDefinition.Attributes attributes;
    public final MobContent.Visual visual;
    public final ChildReason childReason;
    public final Vec3 parentAnchor;

    private Plan(
        UUID match,
        long id,
        long parent,
        long tick,
        String difficulty,
        int round,
        int wave,
        Origin origin,
        MobDefinition definition,
        MobDefinition.Attributes attributes,
        MobContent.Visual visual,
        ChildReason childReason,
        Vec3 parentAnchor,
        String parentMob) {
      this.match = match;
      this.id = id;
      this.parent = parent;
      bornTick = tick;
      this.difficulty = difficulty;
      this.round = round;
      this.wave = wave;
      this.origin = origin;
      this.definition = definition;
      this.attributes = attributes;
      this.visual = visual;
      mob = definition.name;
      this.childReason = childReason;
      this.parentAnchor = parentAnchor;
      this.parentMob = parentMob;
    }
  }

  public static final class Location {
    public final Vec3 feet;
    public final String window;
    public final boolean inside;

    public Location(Vec3 feet, String window, boolean inside) {
      this.feet = Objects.requireNonNull(feet);
      this.window = window;
      this.inside = inside;
    }
  }

  public static final class Geometry {
    public final Vec3 feet;
    public final Bounds bounds;

    public Geometry(Vec3 feet, Bounds bounds) {
      this.feet = Objects.requireNonNull(feet);
      this.bounds = Objects.requireNonNull(bounds);
      Checks.require(
          bounds.max.x > bounds.min.x
              && bounds.max.y > bounds.min.y
              && bounds.max.z > bounds.min.z
              && bounds.contains(feet),
          "Invalid native mob geometry");
    }
  }

  public static final class Entry {
    public final Plan plan;
    public final Hostile hostile;
    public final String window;
    private boolean exited;
    private long nextSummon, progressDamageTick;
    private int summonCursor;
    private Removal removal;

    private Entry(Plan plan, Geometry geometry, Location location, MobContent.Children summons) {
      this.plan = plan;
      progressDamageTick = plan.bornTick;
      window = location.window;
      exited = location.inside;
      hostile =
          new Hostile(
              plan.id,
              plan.definition,
              plan.attributes,
              plan.origin == Origin.CHILD,
              geometry.feet,
              geometry.bounds);
      nextSummon =
          summons == null ? Long.MAX_VALUE : Math.addExact(plan.bornTick, summons.intervalTicks);
    }

    public boolean exitedWindow() {
      return exited;
    }

    public long progressDamageTick() {
      return progressDamageTick;
    }

    public Removal removal() {
      return removal;
    }
  }

  public static final class Event {
    public final EventKind kind;
    public final long sequence, tick;
    public final Plan plan;
    public final UUID killer;
    public final Removal removal;
    public final String detail;
    public final Vec3 feet;

    private Event(
        EventKind kind,
        Plan plan,
        UUID killer,
        Removal removal,
        String detail,
        long sequence,
        long tick,
        Vec3 feet) {
      this.sequence = sequence;
      this.tick = tick;
      this.kind = kind;
      this.plan = plan;
      this.killer = killer;
      this.removal = removal;
      this.detail = detail;
      this.feet = feet;
    }
  }

  public interface Port {
    /** Select only currently open/loaded/safe eligible windows or validated boss placement. */
    Location primaryLocation(Plan plan, DeterministicRandom windows);

    Location childLocation(Plan plan, Vec3 preferred);

    /** Two-phase native construction; return only an actually registered entity's geometry. */
    Geometry spawn(Plan plan, Location location) throws Exception;

    default Location encounterLocation(Plan plan, Vec3 preferred) {
      return childLocation(plan, preferred);
    }
    default Location windowEncounterLocation(Plan plan,String window) {
      throw new UnsupportedOperationException("Window encounter placement not installed");
    }

    /** Also valid for partially-created/absent IDs; must verify owned native entity was removed. */
    void remove(long id, Removal reason);

    void cancelActions(long id);

    /** Called only for a committed primary outside terminal teardown. */
    void primaryRemoved(long id);
    /** Synchronous committed-HP effect, once, before native removal/ordinary round clear. */
    default void onCombatDeath(Entry entry,long tick) {}
  }

  private static final class PendingChild {
    final long id, parent, queuedTick;
    final int index, parentWave;
    final String mob, parentMob, window;
    final Vec3 preferred, anchor;
    final ChildReason reason;
    int failures;

    PendingChild(
        long id,
        Entry parent,
        String mob,
        long tick,
        int index,
        ChildReason reason,
        double radius) {
      this.id = id;
      this.index = index;
      parentWave=parent.plan.wave;
      this.parent = parent.plan.id;
      this.mob = mob;
      parentMob = parent.plan.mob;
      window=reason==ChildReason.SPAWN_COMPANION?parent.window:null;
      queuedTick = tick;
      this.reason = reason;
      anchor = parent.hostile.feet();
      double angle = index * Math.PI * (3 - Math.sqrt(5));
      preferred =
          parent
              .hostile
              .feet()
              .add(new Vec3(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
    }
  }

  public static final class PendingView {
    public final long id, parent, queuedTick;
    public final String mob, reason;
    public final int failures;
    public final Vec3 anchor, preferred;

    private PendingView(PendingChild child) {
      id = child.id;
      parent = child.parent;
      queuedTick = child.queuedTick;
      mob = child.mob;
      reason = child.reason.name();
      failures = child.failures;
      anchor = child.anchor;
      preferred = child.preferred;
    }
  }

  public List<PendingView> pendingDiagnostics() {
    primary();
    List<PendingView> values = new ArrayList<>();
    for (PendingChild child : pending.values()) values.add(new PendingView(child));
    return Collections.unmodifiableList(values);
  }

  public Map<String, Long> randomDiagnostics() {
    primary();
    return windows.diagnostics();
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final Port port;
  private final DeterministicRandom windows;
  private final Map<Long, Entry> entries = new TreeMap<>();
  private final Map<Long, Hostile> hostiles = new TreeMap<>();
  private final Map<Long, PendingChild> pending = new TreeMap<>();
  private final Map<RoundScheduler.Token, Long> primaryReservations = new IdentityHashMap<>();
  private final Map<String, Long> encounters = new HashMap<>();
  private final Map<String,String> windowEncounters=new HashMap<>();
  private final Map<UUID,Long> abilitySummons=new HashMap<>();
  private final Map<Long, Removal> removed = new HashMap<>();
  private final Set<Long> orphaned = new TreeSet<>();
  private final Map<UUID, Long> kills = new HashMap<>();
  private final List<Event> events = new ArrayList<>();

  private static final class SpawnRollbackFault extends RoundScheduler.SpawnFault {
    SpawnRollbackFault(Exception cause) {
      super("Native spawn rollback failed", cause);
    }
  }

  private String difficulty;
  private int round, wave, primaryAlive, childAlive;
  private long sequence, eventSequence, eventTick, lastChildrenTick = -1, lastPeriodicTick = -1;
  private boolean closed;

  public MobLifecycleService(
      UUID match, ProfileSnapshot profile, Port port, DeterministicRandom windows) {
    this.match = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.port = Objects.requireNonNull(port);
    this.windows = Objects.requireNonNull(windows);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Mob lifecycle off owner thread");
  }

  public void startRound(String difficulty, int round) {
    primary();
    Checks.require(
        !closed && entries.isEmpty() && pending.isEmpty() && primaryReservations.isEmpty(),
        "New round still owns hostiles");
    profile.round(difficulty, round);
    this.difficulty = difficulty;
    this.round = round;
    wave = 1;
  }

  public void currentWave(int wave) {
    primary();
    Checks.require(
        wave >= 1 && wave <= profile.round(difficulty, round).waves.size(), "Invalid current wave");
    this.wave = wave;
  }

  private void begin(long now) {
    Checks.require(now >= eventTick, "Backwards mob lifecycle time");
    eventTick = now;
  }

  private void event(EventKind kind, Plan plan, UUID killer, Removal reason, String detail) {
    event(kind, plan, killer, reason, detail, null);
  }

  private void event(
      EventKind kind, Plan plan, UUID killer, Removal reason, String detail, Vec3 feet) {
    eventSequence = Math.addExact(eventSequence, 1);
    events.add(new Event(kind, plan, killer, reason, detail, eventSequence, eventTick, feet));
  }

  private long nextId() {
    sequence = Math.addExact(sequence, 1);
    return sequence;
  }

  private Plan plan(
      long id,
      String mob,
      String visual,
      int wave,
      Origin origin,
      long parent,
      long now,
      ChildReason reason,
      Vec3 parentAnchor,
      String parentMob) {
    MobDefinition definition = Objects.requireNonNull(profile.mobs.get(mob), "Unknown mob family");
    boolean early = difficulty.equals("rip") && round == 5;
    MobContent.Visual appearance = profile.mobContent.visual(mob, visual, round, wave, early, difficulty);
    return new Plan(
        match,
        id,
        parent,
        now,
        difficulty,
        round,
        wave,
        origin,
        definition,
        profile.attributes(mob, difficulty, round, wave, parentMob, appearance),
        appearance,
        reason,
        parentAnchor,
        parentMob);
  }

  public Long spawnPrimary(RoundScheduler.Token token, long now) throws Exception {
    primary();
    Checks.require(!closed && token.round == round, "Wrong primary round/lifecycle");
    Checks.nonnegative(now, "spawn tick");
    begin(now);
    if (primaryAlive >= profile.mobContent.primaryCap) return null;
    Long id = primaryReservations.get(token);
    if (id == null) {
      id = nextId();
      primaryReservations.put(token, id);
    }
    Plan plan =
        plan(id, token.mob, token.visual, token.wave, Origin.PRIMARY, 0, now, null, null, null);
    Location location = locate(plan, () -> port.primaryLocation(plan, windows));
    if (location == null) return null;
    register(plan, location);
    primaryReservations.remove(token);
    return plan.id;
  }

  /** Map-triggered enemies block round clear but never consume a recorded wave quota. */
  public Long spawnEncounter(String key, String family, Vec3 preferred, long now) throws Exception {
    primary();
    Checks.require(!windowEncounters.containsKey(key),"Window encounter reused as an interior encounter");
    Checks.require(!closed && round > 0 && !key.isEmpty(), "Invalid encounter spawn");
    begin(now);
    Long id = encounters.get(key);
    if (id != null && (entries.containsKey(id) || removed.containsKey(id))) return id;
    if (childAlive >= profile.mobContent.childCap) return null;
    if (id == null) { id = nextId(); encounters.put(key, id); }
    Plan plan = plan(id, family, null, wave, Origin.ENCOUNTER, 0, now,
        null, Objects.requireNonNull(preferred), null);
    Location location = locate(plan, () -> port.encounterLocation(plan, preferred));
    if (location == null) return null;
    register(plan, location);
    return id;
  }

  /** Timed Prison defence enemies own their explicit exterior window and normal vault lifecycle. */
  public Long spawnWindowEncounter(String key,String family,String window,long now) throws Exception {
    return spawnWindowEncounter(key,family,window,null,now);
  }
  public Long spawnWindowEncounter(String key,String family,String window,String visual,long now) throws Exception {
    primary();Checks.require(profile.id.equals("prison_v1") && !closed && round>0 && !key.isEmpty()
        && profile.spatial.windows.containsKey(window),"Invalid Prison window encounter");begin(now);
    String identity=family+"\n"+window+"\n"+Objects.toString(visual,""),previous=windowEncounters.get(key);
    Checks.require(previous==null?!encounters.containsKey(key):previous.equals(identity),"Window encounter identity changed");
    windowEncounters.put(key,identity);
    Long id=encounters.get(key);if(id!=null && (entries.containsKey(id)||removed.containsKey(id)))return id;
    if(childAlive>=profile.mobContent.childCap)return null;
    if(id==null){id=nextId();encounters.put(key,id);}
    Plan plan=plan(id,family,visual,wave,Origin.ENCOUNTER,0,now,null,profile.spatial.windows.get(window).spawn,null);
    Location location=locate(plan,()->port.windowEncounterLocation(plan,window),window);
    if(location==null)return null;register(plan,location);return id;
  }

  private void validateLocation(Plan plan, Location location) {
    boolean window = plan.origin == Origin.PRIMARY
        && plan.definition.spawn.kind == MobSpawnRule.Kind.WINDOW
        || plan.childReason==ChildReason.SPAWN_COMPANION;
    if (window)
      Checks.require(location.window != null && profile.spatial.windows.containsKey(location.window)
          && !location.inside, "Window spawn must own a real outside window");
    else Checks.require(location.inside && location.window == null,
        "Fixed/site/child spawn must be safely placed inside");
  }

  private void register(Plan plan, Location location) throws Exception {
    Entry entry;
    try {
      Geometry geometry =
          Objects.requireNonNull(port.spawn(plan, location), "Missing spawned native geometry");
      Checks.require(
          !closed && !entries.containsKey(plan.id), "Invalid native registration callback");
      entry =
          new Entry(plan, geometry, location, profile.mobContent.periodicChildren.get(plan.mob));
    } catch (Exception failure) {
      rollback(plan.id, failure);
      throw failure;
    }
    entries.put(plan.id, entry);
    hostiles.put(plan.id, entry.hostile);
    if (plan.origin == Origin.PRIMARY) primaryAlive++;
    else childAlive++;
    event(EventKind.SPAWNED, plan, null, null, null, entry.hostile.feet());
    if (profile.badBlood!=null && plan.mob.equals("Lily") && plan.origin==Origin.PRIMARY)
      for(int i=0;i<profile.badBlood.lilyCompanions.get(plan.difficulty);i++) {
        PendingChild companion=new PendingChild(nextId(),entry,"Ellie",plan.bornTick,i,
            ChildReason.SPAWN_COMPANION,0);
        pending.put(companion.id,companion);
      }
  }

  /**
   * Native dimensions may reserve a handle before a location exists; all preflight paths own undo.
   */
  private Location locate(Plan plan, java.util.function.Supplier<Location> resolver) {
    return locate(plan,resolver,null);
  }
  private Location locate(Plan plan, java.util.function.Supplier<Location> resolver,String expectedWindow) {
    Location location;
    try {
      location = resolver.get();
      if (location != null) {
        if(expectedWindow==null)validateLocation(plan,location);
        else Checks.require(!location.inside && expectedWindow.equals(location.window),"Window encounter placement changed window or bypassed the barrier");
      }
    } catch (RuntimeException failure) {
      rollback(plan.id, failure);
      throw failure;
    }
    if (location == null) rollback(plan.id, new IllegalStateException("No safe mob placement"));
    return location;
  }

  private void rollback(long id, Exception failure) {
    try {
      port.remove(id, Removal.SPAWN_ROLLBACK);
    } catch (RuntimeException rollback) {
      failure.addSuppressed(rollback);
      orphaned.add(id);
      throw new SpawnRollbackFault(failure);
    }
  }

  public Map<Long, Hostile> hostiles() {
    primary();
    return Collections.unmodifiableMap(hostiles);
  }

  public Collection<Entry> entries() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(entries.values()));
  }

  public Entry entry(long id) {
    primary();
    return entries.get(id);
  }

  public int primaryAlive() {
    primary();
    return primaryAlive;
  }

  public int childAlive() {
    primary();
    return childAlive;
  }

  public int queuedChildren() {
    primary();
    return pending.size();
  }

  public int orphanedEntities() {
    primary();
    return orphaned.size();
  }

  public long kills(UUID player) {
    primary();
    return kills.getOrDefault(player, 0L);
  }

  public Removal removedReason(long id) {
    primary();
    return removed.get(id);
  }

  public void exitedWindow(long id) {
    primary();
    Entry entry = Objects.requireNonNull(entries.get(id), "Unknown vault owner");
    Checks.require(entry.removal == null && entry.hostile.alive(), "Dead vault owner");
    entry.exited = true;
  }

  public void progress(long id, long now) {
    primary();
    Entry entry = entries.get(id);
    if (entry != null && entry.removal == null && entry.hostile.alive())
      entry.progressDamageTick = Math.max(entry.progressDamageTick, now);
  }

  public void move(long id, Geometry geometry) {
    primary();
    Entry entry = Objects.requireNonNull(entries.get(id), "Unknown moving hostile");
    Checks.require(entry.removal == null && entry.hostile.alive(), "Dead moving hostile");
    entry.hostile.move(geometry.feet, geometry.bounds);
  }

  /** HP was already committed by DamageService; queue children before removing primary quota. */
  public boolean combatDeath(long id, UUID killer, long now) {
    primary();
    begin(now);
    if (closed || removed.containsKey(id)) return false;
    Entry entry = Objects.requireNonNull(entries.get(id), "Unknown killed hostile");
    Checks.require(!entry.hostile.alive(), "Combat death before lethal HP commit");
    if (entry.removal == null) {
      entry.removal = Removal.COMBAT;
      MobContent.Children children = profile.mobContent.deathChildren.get(entry.plan.mob);
      if (children != null
          && (children.deathTrigger == MobContent.DeathTrigger.COMBAT || entry.exited))
        reserve(entry, children, now, ChildReason.DEATH);
      port.onCombatDeath(entry,now);
    }
    Checks.require(entry.removal == Removal.COMBAT, "Wrong removal lifecycle");
    removeEntry(entry, Removal.COMBAT, killer);
    return true;
  }

  /** Only noncombat runtime removal paths; they never emit KILLED or generate children. */
  public boolean remove(long id, Removal reason, long now) {
    primary();
    begin(now);
    Checks.require(
        reason == Removal.EXPIRY || reason == Removal.SELF_EXPLOSION,
        "Invalid public removal reason");
    if (closed || removed.containsKey(id)) return false;
    Entry entry = Objects.requireNonNull(entries.get(id), "Unknown removal target");
    Checks.require(
        reason != Removal.EXPIRY || entry.plan.origin == Origin.CHILD,
        "Primary quota cannot expire");
    Checks.require(
        reason != Removal.SELF_EXPLOSION || entry.plan.definition.skill.killSelf,
        "Only a defined self-exploding skill can consume this primary quota");
    if (entry.removal == null) entry.removal = reason;
    Checks.require(entry.removal == reason, "Removal reason cannot change");
    removeEntry(entry, reason, null);
    return true;
  }

  private void removeEntry(Entry entry, Removal reason, UUID killer) {
    port.cancelActions(entry.plan.id);
    port.remove(entry.plan.id, reason);
    if (entry.plan.origin == Origin.PRIMARY && !closed) port.primaryRemoved(entry.plan.id);
    entries.remove(entry.plan.id);
    hostiles.remove(entry.plan.id);
    removed.put(entry.plan.id, reason);
    if (entry.plan.origin == Origin.PRIMARY) primaryAlive--;
    else childAlive--;
    if (reason == Removal.COMBAT && killer != null) kills.merge(killer, 1L, Math::addExact);
    event(
        reason == Removal.COMBAT ? EventKind.KILLED : EventKind.REMOVED,
        entry.plan,
        killer,
        reason,
        null,
        entry.hostile.feet());
  }

  private int associated(long parent, MobContent.Children rule) {
    int count = 0;
    for (Entry e : entries.values())
      if (e.plan.parent == parent && rule.families.contains(e.plan.mob)) count++;
    for (PendingChild child : pending.values())
      if (child.parent == parent && rule.families.contains(child.mob)) count++;
    return count;
  }

  private void reserve(Entry parent, MobContent.Children rule, long now, ChildReason reason) {
    int local = associated(parent.plan.id, rule);
    for (int i = 0; i < rule.count; i++) {
      if (childAlive + pending.size() >= profile.mobContent.childCap
          || reason == ChildReason.PERIODIC && local >= rule.parentCap) {
        event(EventKind.CHILD_SUPPRESSED, parent.plan, null, null, "capacity:" + rule.mob);
        continue;
      }
      PendingChild child =
          new PendingChild(
              nextId(), parent, rule.families.get(parent.summonCursor++ % rule.families.size()),
              now, i, reason, profile.mobContent.childOffsetRadius);
      pending.put(child.id, child);
      local++;
    }
  }

  /** P6: fixed spawn-origin schedule, never reset by target changes or a failed safe placement. */
  public void periodic(long now, java.util.function.LongPredicate canAct) {
    Objects.requireNonNull(canAct);
    primary();
    begin(now);
    if (closed) return;
    Checks.require(now > lastPeriodicTick, "Duplicate/backward summon tick");
    lastPeriodicTick = now;
    for (Entry parent : new ArrayList<>(entries.values())) {
      MobContent.Children rule = profile.mobContent.periodicChildren.get(parent.plan.mob);
      if (rule == null
          || parent.removal != null
          || !parent.hostile.alive()
          || now < parent.nextSummon) continue;
      long elapsedIntervals = (now - parent.nextSummon) / rule.intervalTicks + 1;
      parent.nextSummon =
          Math.addExact(
              parent.nextSummon, Math.multiplyExact(elapsedIntervals, (long) rule.intervalTicks));
      if (parent.exited && canAct.test(parent.plan.id))
        reserve(parent, rule, now, ChildReason.PERIODIC);
    }
  }

  /** A completed Prison cast reserves its exact mixed quota once, under the existing child cap. */
  public boolean summonAbility(UUID cast,long parentId,Map<String,Integer> quotas,long now) {
    primary();begin(now);Objects.requireNonNull(cast);Objects.requireNonNull(quotas);
    Checks.require(profile.id.equals("prison_v1"),"Ability summons require Prison");
    if(closed)return false;
    Long previous=abilitySummons.get(cast);if(previous!=null)return previous==parentId;
    Entry parent=entries.get(parentId);
    if(parent==null || parent.removal!=null || !parent.hostile.alive() || !parent.exited)return false;
    List<String> families=new ArrayList<>();
    for(Map.Entry<String,Integer> quota:quotas.entrySet()) {
      Checks.require(profile.mobs.containsKey(quota.getKey()) && quota.getValue()!=null
          && quota.getValue()>0 && quota.getValue()<=profile.mobContent.childCap-families.size(),"Invalid ability summon quota");
      for(int i=0;i<quota.getValue();i++)families.add(quota.getKey());
    }
    Checks.require(!families.isEmpty(),"Empty ability summon quota");
    abilitySummons.put(cast,parentId);reserve(parent,MobContent.abilityChildren(families),now,ChildReason.ABILITY);return true;
  }

  /**
   * P8: each reservation is tried once/tick and expires at queued+20, no extra deadline attempt.
   */
  public void children(long now) {
    primary();
    begin(now);
    if (closed) return;
    Checks.require(now > lastChildrenTick, "Duplicate/backward child tick");
    lastChildrenTick = now;
    for (Entry entry : new ArrayList<>(entries.values()))
      if (entry.plan.origin == Origin.CHILD
          && now >= entry.plan.bornTick + profile.mobContent.childLifetimeTicks)
        remove(entry.plan.id, Removal.EXPIRY, now);
    List<PendingChild> ordered = new ArrayList<>(pending.values());
    ordered.sort(
        Comparator.comparingLong((PendingChild c) -> c.parent)
            .thenComparingInt(c -> c.index)
            .thenComparingLong(c -> c.id));
    for (PendingChild child : ordered) {
      Plan plan =
          plan(
              child.id,
              child.mob,
              null,
              child.reason==ChildReason.SPAWN_COMPANION?child.parentWave:wave,
              Origin.CHILD,
              child.parent,
              now,
              child.reason,
              child.anchor,
              child.parentMob);
      if (now >= child.queuedTick + profile.mobContent.childQueueTicks) {
        pending.remove(child.id);
        event(EventKind.CHILD_SUPPRESSED, plan, null, null, "placement_timeout:" + child.failures);
        continue;
      }
      try {
        Location location = locate(plan, () -> child.reason==ChildReason.SPAWN_COMPANION
            ? new Location(profile.spatial.windows.get(child.window).spawn,child.window,false)
            : port.childLocation(plan, child.preferred));
        if (location == null) continue;
        register(plan, location);
      } catch (SpawnRollbackFault critical) {
        throw critical;
      } catch (Exception failedAttempt) {
        child.failures++;
        continue;
      }
      pending.remove(child.id);
    }
  }

  /** Read-only P8 consumers may observe commits; P10 remains the sole draining publisher. */
  public List<Event> events() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(events));
  }

  public List<Event> drainEvents() {
    primary();
    List<Event> result = new ArrayList<>(events);
    events.clear();
    return Collections.unmodifiableList(result);
  }

  public void terminate(long now) {
    primary();
    closed = true;
    clearRound(now);
  }

  /** Remove current quota/children without closing the arena for an administrator round jump. */
  public void clearRound(long now) {
    primary();
    begin(now);
    pending.clear();
    abilitySummons.clear();
    RuntimeException failure = null;
    Set<Long> unregistered = new TreeSet<>(orphaned);
    unregistered.addAll(primaryReservations.values());
    for (long id : unregistered) {
      try {
        port.cancelActions(id);
        port.remove(id, Removal.SPAWN_ROLLBACK);
        orphaned.remove(id);
        primaryReservations.values().removeIf(value -> value == id);
      } catch (RuntimeException problem) {
        if (failure == null)
          failure = new IllegalStateException("Native hostile teardown incomplete");
        failure.addSuppressed(problem);
      }
    }
    for (Entry entry : new ArrayList<>(entries.values())) {
      entry.removal = Removal.CLEANUP;
      try {
        removeEntry(entry, Removal.CLEANUP, null);
      } catch (RuntimeException problem) {
        if (failure == null)
          failure = new IllegalStateException("Native hostile teardown incomplete");
        failure.addSuppressed(problem);
      }
    }
    if (failure != null) throw failure;
  }
}

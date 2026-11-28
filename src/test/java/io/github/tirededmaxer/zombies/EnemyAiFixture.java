package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;

/** Real AI, HP, window, lifecycle and projectile services; explicit physical test geometry only. */
final class EnemyAiFixture
    implements MobLifecycleService.Port, MobAiService.Port, EnemyCombatService.Port {
  static final ProfileSnapshot P = DomainFixtures.PROFILE;
  final UUID match = new UUID(30, 1);
  final FakeCollisionWorld world = new FakeCollisionWorld();
  final ProfileSnapshot profile;
  final SpatialDefinition.Window window;
  final RegionGraph regions;
  final WindowService windows;
  final List<PlayerSession> players = new ArrayList<>();
  final LifeStateMachine life;
  final MobLifecycleService mobs;
  final StatusService statuses;
  final DeterministicRandom spread = DeterministicRandom.stream(888, "enemy_spread");
  final EnemyCombatService enemy;
  final MobAiService ai;
  final RoundScheduler scheduler;
  final Map<Long, MobLifecycleService.Geometry> nativeGeometry = new TreeMap<>();
  final Map<Long, Double> movements = new TreeMap<>();
  final Map<Long, Vec3> destinations = new TreeMap<>();
  final List<Long> primaryRemovals = new ArrayList<>();
  final List<EnemyCombatService.Shot> frames = new ArrayList<>();
  final List<String> skills = new ArrayList<>();
  final Set<UUID> invalidTargets = new HashSet<>();
  Vec3 spawnFeet;
  boolean active = true, blockLanding, blockRecovery, wet;
  final Set<UUID> outsideHall=new HashSet<>(), outdoorPlayers=new HashSet<>();
  final List<String> abilities=new ArrayList<>();
  final Map<Long,Boolean> invisibleBodies=new HashMap<>();
  int invisibilityChanges;
  public void bodyInvisible(MobLifecycleService.Entry entry,boolean hidden) {
    invisibleBodies.put(entry.plan.id,hidden);invisibilityChanges++;
  }
  double armor, eyeHeight = .9;
  long revision;
  int repairsCancelled, knockbacks, navigations, pins, stops, recoveryCalls, landingCalls;

  EnemyAiFixture(String family, String difficulty, PlayerSession... roster) {
    this(P,family,difficulty,roster);
  }

  EnemyAiFixture(ProfileSnapshot profile, String family, String difficulty, PlayerSession... roster) {
    this(profile,family,difficulty,null,roster);
  }

  EnemyAiFixture(ProfileSnapshot profile, String family, String difficulty,
      DeterministicRandom wardenRandom, PlayerSession... roster) {
    this.profile=profile;
    window=profile.spatial.windows.get("window_01");
    regions=new RegionGraph(profile.spatial,world);
    windows=new WindowService(profile,world,regions);
    statuses=new StatusService(new DamageService(profile));
    int round = firstRound(profile,family, difficulty);
    if (roster.length == 0)
      roster = new PlayerSession[] {DomainFixtures.player(1, new Vec3(0, 64, 10),profile)};
    players.addAll(Arrays.asList(roster));
    life = DomainFixtures.life(roster);
    for (SpatialDefinition.Window w : profile.spatial.windows.values())
      for (LegacyBlockState b : w.boards) world.put(b);
    mobs = new MobLifecycleService(match, profile, this, new DeterministicRandom(99));
    mobs.startRound(difficulty, round);
    scheduler = new RoundScheduler(profile, difficulty, round, new DeterministicRandom(1));
    scheduler.releaseDue(Long.MAX_VALUE);
    enemy = wardenRandom==null?new EnemyCombatService(profile, mobs, life, world, this, spread)
        :new EnemyCombatService(profile, mobs, life, world, this, spread,wardenRandom);
    ai = new MobAiService(profile, life, mobs, statuses, enemy, windows, this);
  }

  EnemyAiFixture(String family) {
    this(family, "normal");
  }

  PlayerSession player() {
    return players.get(0);
  }

  static int firstRound(String family, String difficulty) {
    return firstRound(P,family,difficulty);
  }

  static int firstRound(ProfileSnapshot profile,String family,String difficulty) {
    for (RoundDefinition r : profile.rounds.get(difficulty))
      for (RoundDefinition.Wave wave : r.waves) if (wave.quotas.containsKey(family)) return r.round;
    throw new AssertionError("No scheduled primary: " + family);
  }

  MobLifecycleService.Entry spawn(String family, Vec3 feet, long born, boolean inside)
      throws Exception {
    spawnFeet = feet;
    RoundScheduler.Token token = null;
    for (RoundScheduler.Token t : scheduler.pendingTokens())
      if (t.mob.equals(family)) {
        token = t;
        break;
      }
    assertNotNull("family in actual frozen round", token);
    Long id = mobs.spawnPrimary(token, born);
    assertNotNull(id);
    if (inside && !mobs.entry(id).exitedWindow()) mobs.exitedWindow(id);
    return mobs.entry(id);
  }

  MobLifecycleService.Entry spawn(String family) throws Exception {
    return spawn(family, new Vec3(0, 64, 0), 60, true);
  }

  void kill(MobLifecycleService.Entry e, long now) {
    assertTrue(new DamageService(profile).periodic(player().id, e.hostile, 100000, "test").killed);
    assertTrue(mobs.combatDeath(e.plan.id, player().id, now));
  }

  void frame(long now) {
    statuses.expireNonperiodic(now);
    ai.tick(now);
    enemy.tick(now, active);
  }

  void moveNative(MobLifecycleService.Entry e, Vec3 feet) {
    teleport(e, feet);
  }

  public MobLifecycleService.Location primaryLocation(
      MobLifecycleService.Plan p, DeterministicRandom r) {
    boolean inside = p.definition.spawn.kind != MobSpawnRule.Kind.WINDOW;
    return new MobLifecycleService.Location(
        spawnFeet, inside ? null : window.id, inside);
  }

  public MobLifecycleService.Location childLocation(MobLifecycleService.Plan p, Vec3 preferred) {
    return new MobLifecycleService.Location(preferred, null, true);
  }

  public MobLifecycleService.Location windowEncounterLocation(MobLifecycleService.Plan p,String id) {
    return new MobLifecycleService.Location(profile.spatial.windows.get(id).spawn,id,false);
  }

  public MobLifecycleService.Geometry spawn(
      MobLifecycleService.Plan p, MobLifecycleService.Location at) {
    MobLifecycleService.Geometry g = body(at.feet);
    nativeGeometry.put(p.id, g);
    return g;
  }

  static MobLifecycleService.Geometry body(Vec3 feet) {
    return new MobLifecycleService.Geometry(feet, SafePositionQuery.body(feet, .6, 1.8));
  }

  public void remove(long id, MobLifecycleService.Removal r) {
    nativeGeometry.remove(id);
  }

  public void cancelActions(long id) {
    ai.cancel(id);
    windows.cancelHostile(id);
    statuses.remove(id);
  }

  public void primaryRemoved(long id) {
    primaryRemovals.add(id);
  }
  public void onCombatDeath(MobLifecycleService.Entry entry,long tick){if(enemy!=null)enemy.combatDeath(entry,tick);}

  public MobLifecycleService.Geometry geometry(MobLifecycleService.Entry e) {
    return Objects.requireNonNull(nativeGeometry.get(e.plan.id), "missing physical test handle");
  }

  public Vec3 eye(MobLifecycleService.Entry e) {
    return geometry(e).feet.add(new Vec3(0, eyeHeight, 0));
  }

  public MobAiService.Path path(MobLifecycleService.Entry e) {
    return MobAiService.Path.NONE;
  }

  public void movement(MobLifecycleService.Entry e, double value) {
    movements.put(e.plan.id, value);
  }

  public void navigate(MobLifecycleService.Entry e, Vec3 destination, double speed) {
    navigations++;
    destinations.put(e.plan.id, destination);
    assertEquals(movements.get(e.plan.id), speed, 1e-12);
  }

  public void exitWindow(MobLifecycleService.Entry e, Vec3 destination, double speed) {
    destinations.put(e.plan.id, destination);
    assertEquals(movements.get(e.plan.id), speed, 1e-12);
  }

  public void stop(MobLifecycleService.Entry e) {
    stops++;
  }

  public MobLifecycleService.Geometry teleport(MobLifecycleService.Entry e, Vec3 feet) {
    MobLifecycleService.Geometry g = body(feet);
    nativeGeometry.put(e.plan.id, g);
    return g;
  }

  public MobLifecycleService.Geometry landing(MobLifecycleService.Entry e, Vec3 preferred) {
    landingCalls++;
    return blockLanding ? null : teleport(e, preferred);
  }

  public MobLifecycleService.Geometry recover(MobLifecycleService.Entry e, Vec3 preferred) {
    recoveryCalls++;
    return blockRecovery ? null : teleport(e, preferred);
  }

  public long navigationRevision() {
    return revision;
  }

  public void pin(MobLifecycleService.Entry e) {
    pins++;
  }

  public void skill(
      MobLifecycleService.Entry e, MobAiService.SkillPhase phase, long now, int emitted) {
    skills.add(now + ":" + e.plan.id + ":" + phase + ":" + emitted);
  }

  public boolean activeRound() {
    return active;
  }

  public boolean canTarget(PlayerSession p) {
    return !invalidTargets.contains(p.id);
  }

  public Bounds playerBounds(PlayerSession p) {
    return SafePositionQuery.body(p.feet(), .6, 1.8);
  }

  public Vec3 mobEye(MobLifecycleService.Entry e) {
    return eye(e);
  }

  public double armor(PlayerSession p) {
    return armor;
  }

  public void cancelRepair(UUID id) {
    windows.cancelPlayer(id);
    repairsCancelled++;
  }

  public void knockback(PlayerSession p, Vec3 source, double h, double v) {
    knockbacks++;
  }

  public boolean rainExposed(MobLifecycleService.Entry e) { return wet; }

  public boolean outdoors(PlayerSession p) { return outdoorPlayers.contains(p.id); }

  public boolean inBossHall(PlayerSession p) { return !outsideHall.contains(p.id); }

  public void bossAbility(MobLifecycleService.Entry e,String ability,Vec3 at) { abilities.add(ability); }

  public void projectile(EnemyCombatService.Shot s, Vec3 from, Vec3 to, boolean impact) {
    frames.add(s);
  }
}

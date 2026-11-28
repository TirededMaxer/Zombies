package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobAiService;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.RegionGraph;
import io.github.tirededmaxer.zombies.world.SafePositionQuery;
import io.github.tirededmaxer.zombies.world.WindowService;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/**
 * Actual ten-phase loop, weapon execution, HP/gold and lifecycle; explicit unimplemented native/AI
 * test ports.
 */
public class ArenaCombatIntegrationTest {
  private static final UUID MATCH = new UUID(3, 1);
  private static final Set<MatchStateMachine.State> ACTIVE =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION);

  private final class Fixture implements ArenaEventLoop.Services, ArenaCombatServices.Port {
    final LifeStateMachine life = DomainFixtures.life();
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final WindowService windows =
        new WindowService(
            DomainFixtures.PROFILE, world, new RegionGraph(DomainFixtures.PROFILE.spatial, world));
    final ArenaCombatServices combat =
        new ArenaCombatServices(
            MATCH, DomainFixtures.PROFILE, 123, life, world, windows, this, this);
    final ArenaEventLoop loop =
        new ArenaEventLoop(MATCH, DomainFixtures.PROFILE, 123, life, combat);
    final List<PlayerSession> players = new ArrayList<>();
    final Map<Long, MobLifecycleService.Plan> nativeEntities = new TreeMap<>();
    final Map<Long, MobLifecycleService.Event> events = new TreeMap<>();
    final Map<Long, ArenaCombatServices.HitEvent> hits = new TreeMap<>();
    final Map<Long, EnemyCombatService.DamageEvent> enemyHits = new TreeMap<>();
    boolean realWindow;
    final SpatialDefinition.Window fixtureWindow =
        DomainFixtures.PROFILE.spatial.windows.get("window_01");
    final List<ReasonCode> rejected = new ArrayList<>();
    final List<Throwable> faults = new ArrayList<>();
    boolean ready = true, insta = true, failPublish, failRemove;
    long sequence;
    int cancelledRepair, terminations, nativeMeleeKnockbacks, weaponImpulses;

    Fixture(int n) {
      this(n, false);
    }

    Fixture(int n, boolean realWindow) {
      this.realWindow = realWindow;
      if (realWindow)
        for (SpatialDefinition.Window w : DomainFixtures.PROFILE.spatial.windows.values())
          for (io.github.tirededmaxer.zombies.world.LegacyBlockState b : w.boards) world.put(b);
      combat.attach(loop);
      loop.prepared();
      for (int i = 1; i <= n; i++) {
        PlayerSession p = DomainFixtures.player(i, new Vec3(8.5, 64, 8.5));
        players.add(p);
        assertEquals(ReasonCode.OK, loop.registerReady(p, 1));
      }
      assertEquals(ReasonCode.OK, loop.flow().start(players.get(0).id, loop.clock().serviceTick()));
      for (int i = 0; i < 400; i++) loop.tick();
      assertEquals(MatchStateMachine.State.ROUND_ACTIVE, loop.flow().state());
    }

    PlayerSession player() {
      return players.get(0);
    }

    WeaponInstance gun(String family, int level) {
      WeaponInstance gun =
          new WeaponInstance(UUID.randomUUID(), DomainFixtures.PROFILE.weapon(family), level);
      player().loadout.replaceWeapon(1, gun);
      player().loadout.select(1);
      return gun;
    }

    void to(long tick) {
      while (loop.clock().simulationTick() < tick) loop.tick();
    }

    void enqueue(Runnable intent) {
      assertTrue(
          loop.submit(player().id, ++sequence, 1, "command-" + sequence, ACTIVE, false, intent));
    }

    WeaponCombatService.Result shoot(WeaponInstance gun, UUID request) {
      WeaponCombatService.Result[] result = {null};
      enqueue(() -> result[0] = combat.fire(request, player().id, 1, gun.id));
      loop.tick();
      return result[0];
    }

    public MobLifecycleService.Location primaryLocation(
        MobLifecycleService.Plan plan, DeterministicRandom random) {
      return new MobLifecycleService.Location(
          realWindow ? fixtureWindow.spawn : new Vec3(8.5, 64, 10.5),
          DomainFixtures.PROFILE.spatial.windows.keySet().iterator().next(),
          false);
    }

    public MobLifecycleService.Location childLocation(
        MobLifecycleService.Plan plan, Vec3 preferred) {
      return new MobLifecycleService.Location(preferred, null, true);
    }

    public MobLifecycleService.Geometry spawn(
        MobLifecycleService.Plan plan, MobLifecycleService.Location location) {
      nativeEntities.put(plan.id, plan);
      return new MobLifecycleService.Geometry(
          location.feet, SafePositionQuery.body(location.feet, .6, 1.8));
    }

    public void remove(long id, MobLifecycleService.Removal reason) {
      if (failRemove) throw new IllegalStateException("native cleanup fault");
      nativeEntities.remove(id);
    }

    public void cancelMobActions(long id) {}

    public void cancelRepair(UUID actor) {
      cancelledRepair++;
    }

    public WeaponCombatService.Aim aim(UUID actor) {
      return new WeaponCombatService.Aim(new Vec3(8.5, 65, 8.5), new Vec3(0, 0, 1));
    }

    public ReasonCode actorGuard(UUID actor, boolean attack) {
      return ReasonCode.OK;
    }

    public Predicate<BlockPos> ignoredBoards(Vec3 origin) {
      return p -> false;
    }

    public boolean doubleGold() {
      return false;
    }

    public boolean instaKill() {
      return insta;
    }

    public void meleeKnockback(UUID actor, Hostile target, Vec3 origin, Vec3 forward) {
      nativeMeleeKnockbacks++;
    }

    public void impulse(Hostile target, Vec3 delta) { weaponImpulses++; }

    public void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind) {}

    public void publish(
        List<MobLifecycleService.Event> batch,
        List<ArenaCombatServices.HitEvent> changes,
        List<EnemyCombatService.DamageEvent> damage) {
      for (MobLifecycleService.Event e : batch) events.put(e.sequence, e);
      for (ArenaCombatServices.HitEvent e : changes) hits.put(e.sequence, e);
      for (EnemyCombatService.DamageEvent e : damage) enemyHits.put(e.sequence, e);
      if (failPublish) {
        failPublish = false;
        throw new IllegalStateException("projection failed after delivery");
      }
    }

    public MobLifecycleService.Geometry geometry(MobLifecycleService.Entry e) {
      if (!nativeEntities.containsKey(e.plan.id))
        throw new IllegalStateException("Missing native test handle");
      return new MobLifecycleService.Geometry(e.hostile.feet(), e.hostile.bounds());
    }

    public Vec3 eye(MobLifecycleService.Entry e) {
      return e.hostile.feet().add(new Vec3(0, 1.4, 0));
    }

    public MobAiService.Path path(MobLifecycleService.Entry e) {
      return MobAiService.Path.NONE;
    }

    public void movement(MobLifecycleService.Entry e, double movement) {}

    public void navigate(MobLifecycleService.Entry e, Vec3 target, double movement) {
      if (realWindow && !e.exitedWindow()) combat.mobs().move(e.plan.id,
          new MobLifecycleService.Geometry(target, SafePositionQuery.body(target, .6, 1.8)));
    }

    public void stop(MobLifecycleService.Entry e) {}

    public MobLifecycleService.Geometry teleport(MobLifecycleService.Entry e, Vec3 feet) {
      return new MobLifecycleService.Geometry(feet, SafePositionQuery.body(feet, .6, 1.8));
    }

    public MobLifecycleService.Geometry landing(MobLifecycleService.Entry e, Vec3 preferred) {
      return teleport(e, preferred);
    }

    public MobLifecycleService.Geometry recover(MobLifecycleService.Entry e, Vec3 preferred) {
      return teleport(e, preferred);
    }

    public long navigationRevision() {
      return 0;
    }

    public void pin(MobLifecycleService.Entry e) {}

    public void skill(
        MobLifecycleService.Entry e, MobAiService.SkillPhase phase, long tick, int emitted) {}

    public boolean canTarget(PlayerSession p) {
      return true;
    }

    public Bounds playerBounds(PlayerSession p) {
      return SafePositionQuery.body(p.feet(), .6, 1.8);
    }

    public double armor(PlayerSession p) {
      return 0;
    }

    public void knockback(PlayerSession p, Vec3 from, double horizontal, double vertical) {}

    public void enemyProjectile(EnemyCombatService.Shot shot, Vec3 from, Vec3 to, boolean impact) {}

    public void serviceTick(long tick) {}

    public void capturePlayers() {}

    public boolean resourcesReady() {
      return ready;
    }

    public Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> roster, int round) {
      Map<UUID, Vec3> positions = new HashMap<>();
      for (PlayerSession p : roster)
        positions.put(
            p.id,
            realWindow ? fixtureWindow.landing.add(new Vec3(0, 0, 4)) : new Vec3(8.5, 64, 8.5));
      return positions;
    }

    public void roundStarted(int round, boolean first, long tick) {}

    public void roundCleared(int round, boolean terminal, long tick) {}

    public RoundScheduler.Spawner spawner() {
      throw new AssertionError("legacy independent spawning must not run");
    }

    public void expireNonPeriodic(long tick) {}

    public void combat(long tick, boolean active) {
      assertEquals(ArenaEventLoop.Phase.P6, loop.phase());
    }

    public void repair(long tick) {}

    public void world(long tick, boolean active) {}

    public int childAlive() {
      throw new AssertionError("duplicate child registry");
    }

    public int queuedChildren() {
      throw new AssertionError("duplicate child queue");
    }

    public int damagingProjectiles() {
      return 0;
    } // No enemy projectiles in this explicit test port.

    public boolean migrationComplete() {
      return true;
    }

    public void terminate(MatchStateMachine.State outcome, String reason) {
      terminations++;
    }

    public boolean returnPlayers() {
      return false;
    }

    public boolean disposeWorld() {
      return false;
    }

    public void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock) {}

    public void rejected(UUID actor, ReasonCode reason) {
      rejected.add(reason);
    }

    public void fault(Throwable failure, ArenaEventLoop.Phase phase) {
      faults.add(failure);
    }
  }

  @Test
  public void knifeUsesNativeKnockbackWithoutGunImpulseOrRangedHitFeedback() {
    Fixture f = new Fixture(1);
    f.insta = false;
    f.to(220);
    WeaponInstance knife = f.player().loadout.weapon(0);
    f.player().loadout.select(0);
    double expectedDamage = CombatMath.armor(knife.stats().damage,
        f.combat.mobs().hostiles().values().iterator().next().attributes.armor);
    assertEquals(ReasonCode.OK, f.shoot(knife, UUID.randomUUID()).reason);
    assertEquals(1, f.nativeMeleeKnockbacks);
    assertEquals(0, f.weaponImpulses);
    assertEquals(1, f.hits.size());
    ArenaCombatServices.HitEvent hit = f.hits.values().iterator().next();
    assertFalse(hit.ranged);
    assertEquals(expectedDamage, hit.appliedHp, 0);
  }

  @Test
  public void realWeaponKillsAndSchedulerClearUseTheSameEightFrozenRoundOneEnemies() {
    Fixture f = new Fixture(1);
    WeaponInstance gun = f.gun("pistol", 0);
    for (int i = 0;
        i < 1000 && f.loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE;
        i++) {
      if (!f.combat.mobs().hostiles().isEmpty()
          && f.loop.clock().simulationTick() >= gun.nextAttackTick())
        assertEquals(ReasonCode.OK, f.shoot(gun, UUID.randomUUID()).reason);
      else f.loop.tick();
    }
    assertEquals(MatchStateMachine.State.INTERMISSION, f.loop.flow().state());
    assertEquals(8, f.combat.mobs().kills(f.player().id));
    assertEquals(8, f.hits.size());
    assertEquals(320, f.player().wallet.balance());
    assertEquals(0, f.loop.scheduler().alive());
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(0, f.combat.damagingProjectiles());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void actualDelayedPistolEmissionRunsP6AndCannotDoubleRewardTheSameDeadTarget() {
    Fixture f = new Fixture(1);
    WeaponInstance gun = f.gun("pistol", 1);
    f.to(220);
    assertEquals(4, f.loop.scheduler().alive());
    int before = gun.clip();
    UUID request = UUID.randomUUID();
    WeaponCombatService.Result first = f.shoot(gun, request);
    assertEquals(ReasonCode.OK, first.reason);
    assertEquals(3, f.loop.scheduler().alive());
    assertEquals(1, f.combat.damagingProjectiles());
    f.loop.tick();
    assertEquals(2, f.loop.scheduler().alive());
    assertEquals(before - 2, gun.clip());
    assertEquals(80, f.player().wallet.balance());
    assertEquals(2, f.combat.mobs().kills(f.player().id));
    assertEquals(0, f.combat.damagingProjectiles());
    f.enqueue(
        () -> assertEquals(first.shotId, f.combat.fire(request, f.player().id, 1, gun.id).shotId));
    f.loop.tick();
    assertEquals(before - 2, gun.clip());
    assertEquals(80, f.player().wallet.balance());
  }

  @Test
  public void explicitReloadCompletesP4BeforeSameTickFireAndDoesNotBorrowReserveEarly() {
    Fixture f = new Fixture(1);
    WeaponInstance gun = f.gun("pistol", 0);
    f.to(70);
    f.shoot(gun, UUID.randomUUID());
    int reserve = gun.reserve(), clip = gun.clip();
    f.enqueue(
        () ->
            assertEquals(
                ReasonCode.OK,
                f.combat.reload(UUID.randomUUID(), f.player().id, 1, gun.id).reason));
    f.loop.tick();
    assertEquals(reserve, gun.reserve());
    assertEquals(clip, gun.clip());
    long due = gun.reloadEndTick();
    f.to(due);
    f.enqueue(
        () ->
            assertEquals(
                ReasonCode.OK, f.combat.fire(UUID.randomUUID(), f.player().id, 1, gun.id).reason));
    f.loop.tick();
    assertEquals(gun.stats().clipCapacity - 1, gun.clip());
    assertEquals(reserve - 1, gun.reserve());
    assertEquals(-1, gun.reloadEndTick());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void newConnectionRejectsAlreadyQueuedAttackBeforeAnyAmmoDamageOrGold() {
    Fixture f = new Fixture(2);
    WeaponInstance gun = f.gun("pistol", 0);
    f.to(220);
    int before = gun.clip();
    f.enqueue(() -> f.combat.fire(UUID.randomUUID(), f.player().id, 1, gun.id));
    f.loop.disconnect(f.player().id, false);
    assertEquals(ReasonCode.OK, f.loop.reconnect(f.player().id, 2));
    f.loop.tick();
    assertEquals(before, gun.clip());
    assertEquals(4, f.loop.scheduler().alive());
    assertEquals(0, f.player().wallet.balance());
    assertEquals(0, f.hits.size());
    assertEquals(Collections.singletonList(ReasonCode.STALE_SESSION), f.rejected);
  }

  @Test
  public void launchedRocketSurvivesDisconnectAndCreditsOldRosterOnly() {
    Fixture f = new Fixture(2);
    WeaponInstance gun = f.gun("rocket_launcher", 0);
    f.to(220);
    f.shoot(gun, UUID.randomUUID());
    assertEquals(1, f.combat.damagingProjectiles());
    f.loop.disconnect(f.player().id, false);
    f.loop.tick();
    assertEquals(PlayerSession.LifeState.DEAD, f.player().life());
    assertTrue(f.player().wallet.balance() > 0);
    assertEquals(0, f.players.get(1).wallet.balance());
    assertEquals(4, f.combat.mobs().kills(f.player().id));
    assertEquals(0, f.combat.damagingProjectiles());
    assertEquals(0, f.loop.scheduler().alive());
    assertTrue(f.nativeEntities.isEmpty());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void partialPresentationFailureRetriesCommittedEventsWithoutRepeatingBusiness() {
    Fixture f = new Fixture(1);
    WeaponInstance gun = f.gun("pistol", 0);
    f.to(220);
    f.failPublish = true;
    f.shoot(gun, UUID.randomUUID());
    assertEquals(40, f.player().wallet.balance());
    assertEquals(1, f.hits.size());
    assertEquals(1, f.faults.size());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, f.loop.flow().state());
    f.loop.tick();
    assertEquals(40, f.player().wallet.balance());
    assertEquals(1, f.hits.size());
    assertEquals(1, f.combat.mobs().kills(f.player().id));
    assertEquals(
        1,
        f.events.values().stream()
            .filter(e -> e.kind == MobLifecycleService.EventKind.KILLED)
            .count());
  }

  @Test
  public void terminalCleanupKeepsFailedNativeOwnershipAndRetriesAfterSchedulerIsClosed() {
    Fixture f = new Fixture(1);
    f.to(220);
    assertEquals(4, f.nativeEntities.size());
    f.failRemove = true;
    f.loop.abort();
    f.loop.tick();
    assertEquals(MatchStateMachine.State.ABORTED, f.loop.flow().state());
    assertEquals(0, f.loop.scheduler().alive());
    assertEquals(4, f.combat.mobs().primaryAlive());
    f.failRemove = false;
    f.loop.tick();
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(0, f.combat.mobs().primaryAlive());
    assertEquals(0, f.combat.mobs().kills(f.player().id));
    assertEquals(0, f.combat.damagingProjectiles());
    assertEquals(2, f.terminations);
  }

  @Test
  public void matchAndPhaseOwnershipAreMandatoryEvenForAValidWeapon() {
    Fixture f = new Fixture(1);
    WeaponInstance gun = f.gun("pistol", 0);
    try {
      f.combat.fire(UUID.randomUUID(), f.player().id, 1, gun.id);
      fail("unphased call");
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("P5"));
    }
    try {
      f.combat.attach(f.loop);
      fail("double attach");
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("original"));
    }
    assertEquals(gun.stats().clipCapacity, gun.clip());
  }

  @Test
  public void assembledActualAiCancelsRescueBeforeP7AndWipeCleansBodiesAndEnemyTasks() {
    Fixture f = new Fixture(3, true);
    f.to(430);
    assertTrue(f.faults.toString(), f.faults.isEmpty());
    assertEquals(8, f.combat.mobs().primaryAlive());
    for (MobLifecycleService.Entry e : f.combat.mobs().entries()) assertTrue(e.exitedWindow());
    PlayerSession owner = f.players.get(0), down = f.players.get(1), safe = f.players.get(2);
    owner.move(f.fixtureWindow.landing.add(new Vec3(0, 0, .6)));
    down.move(f.fixtureWindow.landing.add(new Vec3(0, 0, 1)));
    f.enqueue(
        () -> {
          long now = f.loop.clock().simulationTick();
          assertTrue(f.life.damage(down.id, 1000, 0, now) > 0);
          owner.setSneaking(true);
          assertEquals(ReasonCode.OK, f.life.attemptRescue(owner.id, now));
        });
    f.loop.tick();
    assertEquals(1, f.enemyHits.size());
    assertEquals(0, down.rescueProgress());
    assertNull(down.rescueOwner());
    assertEquals(500, down.bleedRemaining());
    assertTrue(owner.hp() < 20);
    f.to(440);
    f.enqueue(
        () -> {
          long now = f.loop.clock().simulationTick();
          assertTrue(f.life.damage(owner.id, 1000, 0, now) > 0);
          assertTrue(f.life.damage(safe.id, 1000, 0, now) > 0);
        });
    f.loop.tick();
    assertEquals(MatchStateMachine.State.LOST, f.loop.flow().state());
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(0, f.combat.enemy().damagingProjectiles());
    assertEquals(0, f.combat.mobs().primaryAlive());
    assertTrue(f.faults.toString(), f.faults.isEmpty());
  }
}

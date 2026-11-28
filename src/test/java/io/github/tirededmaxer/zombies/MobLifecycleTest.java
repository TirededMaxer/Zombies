package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.world.SafePositionQuery;
import java.io.IOException;
import java.util.*;
import org.junit.Test;

/** Real profile/HP/lifecycle methods; explicit native-placement test port, no Minecraft world. */
public class MobLifecycleTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;
  private static final UUID KILLER = new UUID(0, 1);

  private final class Fixture implements MobLifecycleService.Port {
    final MobLifecycleService service =
        new MobLifecycleService(new UUID(1, 1), P, this, new DeterministicRandom(12));
    final RoundScheduler scheduler;
    final List<MobLifecycleService.Plan> attempted = new ArrayList<>();
    final Map<Long, MobLifecycleService.Plan> nativeEntities = new TreeMap<>();
    final Set<Long> primaries = new TreeSet<>(), removeFailures = new HashSet<>();
    final List<MobLifecycleService.Removal> removals = new ArrayList<>();
    int childLocations, childrenAtPrimaryRemoval = -1;
    boolean blocked, failSpawn, failRollback;

    Fixture(int round, String difficulty) {
      scheduler = new RoundScheduler(P, difficulty, round, new DeterministicRandom(19));
      scheduler.releaseDue(Long.MAX_VALUE);
      service.startRound(difficulty, round);
    }

    Fixture(int round) {
      this(round, "normal");
    }

    RoundScheduler.Token token(String family) {
      for (RoundScheduler.Token t : scheduler.pendingTokens()) if (t.mob.equals(family)) return t;
      throw new AssertionError("No family in frozen round: " + family);
    }

    MobLifecycleService.Entry spawn(String family, long tick) throws Exception {
      Long id = service.spawnPrimary(token(family), tick);
      assertNotNull(id);
      primaries.add(id);
      return service.entry(id);
    }

    void kill(MobLifecycleService.Entry entry, long tick) {
      assertTrue(new DamageService(P).periodic(KILLER, entry.hostile, 100000, "test").killed);
      assertTrue(service.combatDeath(entry.plan.id, KILLER, tick));
    }

    public MobLifecycleService.Location primaryLocation(
        MobLifecycleService.Plan plan, DeterministicRandom windows) {
      boolean special = plan.definition.boss() || plan.visual.entityType.equals("BLAZE");
      return new MobLifecycleService.Location(
          new Vec3(8.5, 64, 8.5),
          special ? null : P.spatial.windows.keySet().iterator().next(), special);
    }

    public MobLifecycleService.Location childLocation(
        MobLifecycleService.Plan plan, Vec3 preferred) {
      childLocations++;
      return blocked ? null : new MobLifecycleService.Location(preferred, null, true);
    }

    public MobLifecycleService.Geometry spawn(
        MobLifecycleService.Plan plan, MobLifecycleService.Location location) throws Exception {
      attempted.add(plan);
      nativeEntities.put(plan.id, plan);
      if (failSpawn) throw new IOException("native registration failed after insertion");
      double width = plan.mob.equals("Magma Cube") ? 1.02 : .6;
      return new MobLifecycleService.Geometry(
          location.feet, SafePositionQuery.body(location.feet, width, 1.8));
    }

    public void remove(long id, MobLifecycleService.Removal reason) {
      if (removeFailures.contains(id)
          || failRollback && reason == MobLifecycleService.Removal.SPAWN_ROLLBACK)
        throw new IllegalStateException("native removal refused");
      nativeEntities.remove(id);
      removals.add(reason);
    }

    public void cancelActions(long id) {}

    public void primaryRemoved(long id) {
      assertTrue(primaries.remove(id));
      childrenAtPrimaryRemoval = service.queuedChildren();
    }
  }

  @Test
  public void appearanceCopiesAreIndependentAndEarlyRipBossSelectsItsVariant() {
    MobContent.Visual zombie = P.mobContent.visual("Zombie", null, 16, 1, false);
    assertEquals("mob_visual_08", zombie.id);
    zombie.source().addProperty("id", "changed");
    assertEquals("mob_visual_08", zombie.source().get("id").getAsString());
    assertEquals("mob_visual_22", P.mobContent.visual("Bombie", null, 5, 1, true).id);
  }

  @Test
  public void everyPlannedMobAcrossNinetyRoundsCanResolveHealthAndNativeAppearance() throws Exception {
    for (String difficulty : Arrays.asList("normal", "hard", "rip"))
      for (int round = 1; round <= 30; round++) {
        Fixture f = new Fixture(round, difficulty);
        long tick = 0;
        for (RoundScheduler.Token token : f.scheduler.pendingTokens()) {
          Long id = f.service.spawnPrimary(token, tick++);
          assertNotNull(difficulty + "/" + round + "/" + token.mob, id);
          MobLifecycleService.Entry e = f.service.entry(id);
          assertTrue(Double.isFinite(e.plan.attributes.health) && e.plan.attributes.health > 0);
          assertNotNull(P.mobAppearances.get(e.plan.visual.id));
          assertEquals(token.mob, e.plan.visual.mob);
          assertEquals(P.attributes(token.mob, difficulty, round, token.wave).health, e.hostile.hp(), 0);
        }
        assertEquals(P.round(difficulty, round).scheduledCount, f.service.entries().size());
      }
  }

  @Test
  public void correctedBossSpeciesAndEarlyModelsMatchVerifiedSchedule() throws Exception {
    String[][] cases = {{"hard", "25", "Bombie"}, {"rip", "15", "Bombie,Inferno"},
        {"rip", "25", "Bombie,Bombie,The Broodmother"}};
    for (String[] c : cases) {
      Fixture f = new Fixture(Integer.parseInt(c[1]), c[0]);
      List<String> bosses = new ArrayList<>();
      long tick = 0;
      for (RoundScheduler.Token token : f.scheduler.pendingTokens())
        if (P.mobs.get(token.mob).boss()) {
          MobLifecycleService.Entry e = f.service.entry(f.service.spawnPrimary(token, tick++));
          bosses.add(e.plan.mob);
          assertEquals(c[0].equals("hard") ? 550 : 750, e.hostile.hp(), 0);
          assertEquals(e.plan.mob, P.mobAppearances.get(e.plan.visual.id).family);
        }
      Collections.sort(bosses);
      List<String> expected = new ArrayList<>(Arrays.asList(c[2].split(",")));
      Collections.sort(expected);
      assertEquals(expected, bosses);
    }
  }

  @Test
  public void bombieSummonUsesChildHpInsteadOfThePrimaryWaveHp() throws Exception {
    Fixture f = new Fixture(15, "rip");
    MobLifecycleService.Entry parent = f.spawn("Bombie", 0);
    f.service.periodic(200, id -> true);
    f.service.children(200);
    assertTrue(f.service.childAlive() > 0);
    for (MobLifecycleService.Entry child : f.service.entries())
      if (child.plan.origin == MobLifecycleService.Origin.CHILD) {
        assertEquals(parent.plan.id, child.plan.parent);
        assertEquals("Lil Bombie", child.plan.mob);
        assertEquals(23, child.hostile.hp(), 0);
      }
    assertEquals(29, P.attributes("Lil Bombie", "rip", 15, 3).health, 0);
  }

  @Test
  public void magmaQueuesBeforePrimaryRemovalAndOnlyAfterCompletedVault() throws Exception {
    Fixture f = new Fixture(12);
    MobLifecycleService.Entry outside = f.spawn("Magma Zombie", 0);
    f.kill(outside, 1);
    assertEquals(0, f.service.queuedChildren());
    MobLifecycleService.Entry inside = f.spawn("Magma Zombie", 2);
    f.service.exitedWindow(inside.plan.id);
    f.kill(inside, 3);
    assertEquals(2, f.childrenAtPrimaryRemoval);
    assertEquals(2, f.service.queuedChildren());
    assertFalse(f.service.combatDeath(inside.plan.id, KILLER, 3));
    assertEquals(2, f.service.kills(KILLER));
    f.service.children(3);
    assertEquals(0, f.service.queuedChildren());
    assertEquals(2, f.service.childAlive());
    for (MobLifecycleService.Entry child : f.service.entries()) {
      assertEquals(inside.plan.id, child.plan.parent);
      assertEquals("Magma Cube", child.plan.mob);
      assertEquals(2, child.plan.visual.size);
      assertEquals(3, child.plan.bornTick);
      assertEquals(.25, child.hostile.feet().distanceSquared(inside.hostile.feet()), 1e-9);
    }
  }

  @Test
  public void childDeadlineDropsBlockedReservationsWithoutADeadlineAttempt() throws Exception {
    Fixture f = new Fixture(23);
    f.blocked = true;
    MobLifecycleService.Entry parent = f.spawn("Enderman Zombie", 0);
    f.service.exitedWindow(parent.plan.id);
    f.kill(parent, 10);
    for (int t = 10; t < 30; t++) {
      f.service.children(t);
      assertEquals(2, f.service.queuedChildren());
    }
    assertEquals(40, f.childLocations);
    f.service.children(30);
    assertEquals(40, f.childLocations);
    assertEquals(0, f.service.queuedChildren());
    assertEquals(1, f.service.kills(KILLER));
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(
        2,
        f.service.drainEvents().stream()
            .filter(e -> e.kind == MobLifecycleService.EventKind.CHILD_SUPPRESSED)
            .count());
  }

  @Test
  public void periodicParentLimitIncludesPendingAndRequiresWindowExit() throws Exception {
    Fixture f = new Fixture(21);
    MobLifecycleService.Entry parent = f.spawn("Skelefish", 0);
    f.service.periodic(100, id -> true);
    assertEquals(0, f.service.queuedChildren());
    f.service.exitedWindow(parent.plan.id);
    f.service.periodic(200, id -> true);
    f.service.periodic(300, id -> true);
    f.service.periodic(400, id -> true);
    f.service.periodic(500, id -> true);
    assertEquals(3, f.service.queuedChildren());
    f.service.children(
        500); // Prior reservations have bounded lifetimes and expire, not immortal children.
    assertEquals(0, f.service.queuedChildren());
    assertEquals(0, f.service.childAlive());
    f.service.periodic(600, id -> false);
    assertEquals(0, f.service.queuedChildren());
    f.service.periodic(700, id -> true);
    assertEquals(1, f.service.queuedChildren());
  }

  @Test
  public void bombieSummonCapPersistsAfterParentDeathUntilExpiry() throws Exception {
    Fixture f = new Fixture(10);
    MobLifecycleService.Entry parent = f.spawn("Bombie", 0);
    for (int t : new int[] {200, 400, 600}) {
      f.service.periodic(t, id -> true);
      f.service.children(t);
    }
    assertEquals(4, f.service.childAlive());
    f.kill(parent, 601);
    assertEquals(0, f.service.queuedChildren());
    for (MobLifecycleService.Entry child : f.service.entries())
      assertEquals(parent.plan.id, child.plan.parent);
    f.service.children(800);
    assertEquals(2, f.service.childAlive());
    assertEquals(1, f.service.kills(KILLER));
    assertTrue(f.removals.contains(MobLifecycleService.Removal.EXPIRY));
  }

  @Test
  public void globalChildCapCountsAllSimultaneousReservationsWithoutShrinkingPrimaries()
      throws Exception {
    Fixture f = new Fixture(10);
    List<MobLifecycleService.Entry> parents = new ArrayList<>();
    for (int i = 0; i < 48; i++) parents.add(f.spawn("Bombie", 0));
    f.service.periodic(200, id -> true);
    assertEquals(96, f.service.queuedChildren());
    assertEquals(48, f.service.primaryAlive());
    f.kill(parents.get(0), 201);
    assertEquals(96, f.service.queuedChildren());
    assertEquals(47, f.service.primaryAlive());
    f.service.children(201);
    assertEquals(96, f.service.childAlive());
    assertEquals(0, f.service.queuedChildren());
    f.service.periodic(400, id -> true);
    assertEquals(96, f.service.childAlive());
    assertEquals(0, f.service.queuedChildren());
    assertTrue(
        f.service.drainEvents().stream()
            .anyMatch(e -> e.kind == MobLifecycleService.EventKind.CHILD_SUPPRESSED));
  }

  @Test
  public void failedNativeChildSpawnRollsBackAndRetriesSameLogicalIdAtActualStage()
      throws Exception {
    Fixture f = new Fixture(12);
    MobLifecycleService.Entry parent = f.spawn("Magma Zombie", 0);
    f.service.exitedWindow(parent.plan.id);
    f.kill(parent, 1);
    f.failSpawn = true;
    f.service.children(1);
    assertEquals(2, f.service.queuedChildren());
    assertEquals(0, f.service.childAlive());
    assertTrue(f.nativeEntities.isEmpty());
    List<Long> firstIds = new ArrayList<>();
    for (MobLifecycleService.Plan p : f.attempted)
      if (p.origin == MobLifecycleService.Origin.CHILD) firstIds.add(p.id);
    f.failSpawn = false;
    f.service.currentWave(P.round("normal", 12).waves.size());
    f.service.children(2);
    assertEquals(2, f.service.childAlive());
    for (MobLifecycleService.Entry e : f.service.entries()) {
      assertTrue(firstIds.contains(e.plan.id));
      assertEquals(2, e.plan.bornTick);
      assertEquals(P.round("normal", 12).waves.size(), e.plan.wave);
    }
  }

  @Test
  public void failedPrimaryRegistrationPreservesSchedulerQuotaAndNoGhostNativeEntity() {
    Fixture f = new Fixture(1);
    f.failSpawn = true;
    int planned = f.scheduler.remainingPlanned();
    assertEquals(0, f.scheduler.spawn(0, t -> f.service.spawnPrimary(t, 0)));
    assertEquals(planned, f.scheduler.remainingPlanned());
    assertEquals(0, f.scheduler.alive());
    assertEquals(0, f.service.primaryAlive());
    assertTrue(f.nativeEntities.isEmpty());
    f.failSpawn = false;
    assertEquals(0, f.scheduler.spawn(19, t -> f.service.spawnPrimary(t, 19)));
    assertEquals(1, f.scheduler.spawn(20, t -> f.service.spawnPrimary(t, 20)));
    assertEquals(1, f.scheduler.alive());
    assertEquals(planned - 1, f.scheduler.remainingPlanned());
  }

  @Test
  public void spawnRollbackFailureIsCriticalRatherThanAnIgnoredChildRetry() throws Exception {
    Fixture f = new Fixture(12);
    MobLifecycleService.Entry parent = f.spawn("Magma Zombie", 0);
    f.service.exitedWindow(parent.plan.id);
    f.kill(parent, 1);
    f.failSpawn = true;
    f.failRollback = true;
    try {
      f.service.children(1);
      fail("native ghost cannot be ignored");
    } catch (RuntimeException expected) {
      assertTrue(expected.getMessage().contains("rollback"));
    }
    assertEquals(0, f.service.childAlive());
    assertEquals(2, f.service.queuedChildren());
    assertEquals(1, f.service.orphanedEntities());
    f.failRollback = false;
    f.service.terminate(2);
    assertEquals(0, f.service.orphanedEntities());
    assertTrue(f.nativeEntities.isEmpty());
  }

  @Test
  public void primaryRollbackFaultBypassesRetriesAndKeepsNativeOwnershipForTeardown() {
    Fixture f = new Fixture(1);
    f.failSpawn = true;
    f.failRollback = true;
    int count = f.scheduler.remainingPlanned();
    try {
      f.scheduler.spawn(0, token -> f.service.spawnPrimary(token, 0));
      fail("unremoved native ghost must stop immediately");
    } catch (RoundScheduler.SpawnFault expected) {
      assertTrue(expected.getMessage().contains("rollback"));
    }
    assertEquals(count, f.scheduler.remainingPlanned());
    assertEquals(0, f.scheduler.alive());
    assertEquals(1, f.attempted.size());
    assertEquals(1, f.service.orphanedEntities());
    f.failRollback = false;
    f.service.terminate(1);
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(0, f.service.orphanedEntities());
  }

  @Test
  public void lifecyclePrimaryCapacityIsIndependentFromChildReservations() throws Exception {
    Fixture f = new Fixture(1);
    for (int i = 0; i < 128; i++) f.spawn("Zombie", 0);
    assertNull(f.service.spawnPrimary(f.token("Zombie"), 1));
    assertEquals(128, f.nativeEntities.size());
    assertEquals(128, f.service.primaryAlive());
    assertEquals(0, f.service.childAlive());
    MobLifecycleService.Entry killed = f.service.entries().iterator().next();
    f.kill(killed, 2);
    f.spawn("Zombie", 3);
    assertEquals(128, f.service.primaryAlive());
    assertEquals(1, f.service.kills(KILLER));
  }

  @Test
  public void childAttemptOrderUsesParentThenIndexEvenWhenLaterParentDiesFirst() throws Exception {
    Fixture f = new Fixture(12);
    MobLifecycleService.Entry first = f.spawn("Magma Zombie", 0),
        second = f.spawn("Magma Zombie", 0);
    f.service.exitedWindow(first.plan.id);
    f.service.exitedWindow(second.plan.id);
    f.kill(second, 1);
    f.kill(first, 1);
    f.service.children(1);
    List<Long> order = new ArrayList<>();
    for (MobLifecycleService.Plan p : f.attempted)
      if (p.origin == MobLifecycleService.Origin.CHILD) order.add(p.parent);
    assertEquals(
        Arrays.asList(
            first.plan.id,
            first.plan.id,
            second.plan.id,
            second.plan.id),
        order);
  }

  @Test
  public void delayedPeriodicPollKeepsSpawnOriginScheduleWithoutAccumulatedBatches()
      throws Exception {
    Fixture f = new Fixture(10);
    f.spawn("Bombie", 0);
    f.service.periodic(210, id -> true);
    f.service.children(210);
    assertEquals(2, f.service.childAlive());
    f.service.periodic(399, id -> true);
    assertEquals(0, f.service.queuedChildren());
    f.service.periodic(400, id -> true);
    assertEquals(2, f.service.queuedChildren());
  }

  @Test
  public void terminalTeardownContinuesOthersAndCanRetryWithoutRewardsOrSplitting()
      throws Exception {
    Fixture f = new Fixture(12);
    MobLifecycleService.Entry one = f.spawn("Magma Zombie", 0), two = f.spawn("Zombie", 0);
    f.service.exitedWindow(one.plan.id);
    f.removeFailures.add(one.plan.id);
    try {
      f.service.terminate(1);
      fail("must retain failed native cleanup");
    } catch (IllegalStateException expected) {
      assertEquals(1, expected.getSuppressed().length);
    }
    assertNull(f.service.entry(two.plan.id));
    assertNotNull(f.service.entry(one.plan.id));
    assertEquals(0, f.service.queuedChildren());
    assertEquals(0, f.service.kills(KILLER));
    f.removeFailures.clear();
    f.service.terminate(2);
    f.service.terminate(2);
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(0, f.service.primaryAlive());
    assertFalse(
        f.service.drainEvents().stream()
            .anyMatch(e -> e.kind == MobLifecycleService.EventKind.KILLED));
  }

  @Test
  public void lethalSourceAndEventIdsPersistForChildrenButExpiryHasNoKiller() throws Exception {
    Fixture f = new Fixture(23);
    MobLifecycleService.Entry parent = f.spawn("Enderman Zombie", 0);
    f.service.exitedWindow(parent.plan.id);
    f.kill(parent, 1);
    f.service.children(1);
    MobLifecycleService.Entry child = f.service.entries().iterator().next();
    f.kill(child, 2);
    f.service.children(601);
    assertEquals(2, f.service.kills(KILLER));
    assertEquals(0, f.service.childAlive());
    Set<Long> ids = new HashSet<>();
    for (MobLifecycleService.Event e : f.service.drainEvents()) {
      assertTrue(ids.add(e.sequence));
      if (e.removal == MobLifecycleService.Removal.EXPIRY) assertNull(e.killer);
      if (e.kind == MobLifecycleService.EventKind.KILLED) assertEquals(KILLER, e.killer);
    }
  }
}

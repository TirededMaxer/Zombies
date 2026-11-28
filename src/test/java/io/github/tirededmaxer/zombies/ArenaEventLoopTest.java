package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.util.*;
import org.junit.Test;

public class ArenaEventLoopTest {
  private static final Set<MatchStateMachine.State> ACTIVE =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION);
  private static final Set<MatchStateMachine.State> SAFETY =
      EnumSet.allOf(MatchStateMachine.State.class);

  final class Fixture implements ArenaEventLoop.Services {
    final LifeStateMachine life = DomainFixtures.life();
    final ArenaEventLoop loop;
    final List<PlayerSession> players = new ArrayList<>();
    final List<String> order = new ArrayList<>();
    final List<ReasonCode> rejected = new ArrayList<>();
    final List<Throwable> faults = new ArrayList<>();
    final List<Long> liveIds = new ArrayList<>();
    long sequence, spawned;
    boolean ready = true,
        autoClear,
        migrated = true,
        returned,
        disposed,
        failCleanup,
        failProjection;
    int started, cleared, finalCleared, terminations, cleanupAttempts;
    Runnable combatAction;
    Runnable publishAction;

    Fixture(int n, String difficulty) {
      this(n, difficulty, true);
    }

    Fixture(int n, String difficulty, boolean start) {
      this(n, difficulty, start, new UUID(0, 100));
    }

    Fixture(int n, String difficulty, boolean start, UUID match) {
      this(n, difficulty, start, match, DomainFixtures.PROFILE);
    }

    Fixture(int n, String difficulty, boolean start, UUID match,
        io.github.tirededmaxer.zombies.definition.ProfileSnapshot profile) {
      loop = new ArenaEventLoop(match, profile, 1234, life, this);
      loop.prepared();
      for (int i = 1; i <= n; i++) {
        PlayerSession p = DomainFixtures.player(i, new Vec3(i - 1, 64, 0), profile);
        players.add(p);
        assertEquals(ReasonCode.OK, loop.registerReady(p, 1));
      }
      if (start && loop.flow().state() == MatchStateMachine.State.WAITING) {
        assertEquals(ReasonCode.OK, loop.flow().difficulty(players.get(0).id, difficulty));
        assertEquals(
            ReasonCode.OK, loop.flow().start(players.get(0).id, loop.clock().serviceTick()));
      }
      if (start) {
        for (int i = 0; i < 400; i++) loop.tick();
        assertEquals(MatchStateMachine.State.ROUND_ACTIVE, loop.flow().state());
      }
      order.clear();
    }

    void to(long tick) {
      while (loop.clock().simulationTick() < tick) loop.tick();
    }

    void submit(int player, boolean safety, Runnable action) {
      assertTrue(
          loop.submit(
              players.get(player).id,
              ++sequence,
              1,
              "input-" + sequence,
              safety ? SAFETY : ACTIVE,
              safety,
              action));
    }

    @Override
    public void serviceTick(long s) {
      order.clear();
      order.add("service");
    }

    @Override
    public boolean resourcesReady() {
      return ready;
    }

    Runnable playerCapture;

    @Override
    public void capturePlayers() {
      if (playerCapture != null) playerCapture.run();
    }

    @Override
    public Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> roster, int round) {
      Map<UUID, Vec3> result = new HashMap<>();
      for (PlayerSession p : roster)
        result.put(p.id, new Vec3(p.id.getLeastSignificantBits() - 1, 64, 0));
      return result;
    }

    @Override
    public void roundStarted(int round, boolean first, long now) {
      assertEquals(ArenaEventLoop.Phase.P3, loop.phase());
      started++;
    }

    @Override
    public void roundCleared(int round, boolean terminal, long now) {
      assertEquals(ArenaEventLoop.Phase.P9, loop.phase());
      cleared++;
      if (terminal) finalCleared++;
    }

    @Override
    public RoundScheduler.Spawner spawner() {
      return token -> {
        assertEquals(ArenaEventLoop.Phase.P6, loop.phase());
        liveIds.add(++spawned);
        return spawned;
      };
    }

    @Override
    public void expireNonPeriodic(long now) {
      order.add("expiry");
      assertEquals(ArenaEventLoop.Phase.P4, loop.phase());
    }

    @Override
    public void combat(long now, boolean active) {
      order.add("combat");
      assertEquals(ArenaEventLoop.Phase.P6, loop.phase());
      if (combatAction != null) combatAction.run();
      if (autoClear) {
        for (Long id : liveIds) loop.scheduler().remove(id);
        liveIds.clear();
      }
    }

    @Override
    public void repair(long now) {
      order.add("repair");
      assertEquals(ArenaEventLoop.Phase.P7, loop.phase());
    }

    @Override
    public void world(long now, boolean active) {
      order.add("world");
      assertEquals(ArenaEventLoop.Phase.P8, loop.phase());
    }

    @Override
    public int childAlive() {
      return 0;
    }

    @Override
    public int queuedChildren() {
      return 0;
    }

    @Override
    public int damagingProjectiles() {
      return 0;
    }

    @Override
    public boolean migrationComplete() {
      return migrated;
    }

    @Override
    public void terminate(MatchStateMachine.State state, String reason) {
      cleanupAttempts++;
      if (failCleanup) {
        failCleanup = false;
        throw new IllegalStateException("cleanup fixture failure");
      }
      terminations++;
      liveIds.clear();
    }

    @Override
    public boolean returnPlayers() {
      order.add("return");
      return returned;
    }

    @Override
    public boolean disposeWorld() {
      return disposed;
    }

    @Override
    public void publish(List<MatchStateMachine.Transition> events, ArenaClock clock) {
      order.add("publish");
      if (publishAction != null) publishAction.run();
      if (failProjection) {
        failProjection = false;
        throw new IllegalStateException("packet fixture failure");
      }
    }

    @Override
    public void rejected(UUID id, ReasonCode reason) {
      rejected.add(reason);
    }

    @Override
    public void fault(Throwable error, ArenaEventLoop.Phase phase) {
      faults.add(error);
    }
  }

  @Test
  public void technicalAbortPublishesFeedbackBeforeReturningPlayers() {
    Fixture f=new Fixture(1,"normal");
    f.to(60);
    f.returned=true;
    f.order.clear();
    f.loop.abort();
    f.loop.tick();
    assertFalse(f.order.contains("return"));
    assertTrue(f.order.contains("publish"));
    f.loop.tick();
    assertTrue(f.order.contains("return"));
    assertEquals(MatchStateMachine.State.DISPOSING,f.loop.flow().state());
  }

  @Test
  public void brokenTerminalOutputStillAllowsRestorationOnNextTick() {
    Fixture f=new Fixture(1,"normal");f.to(60);
    f.returned=true;f.failProjection=true;f.loop.abort();f.loop.tick();
    assertFalse(f.order.contains("return"));assertFalse(f.faults.isEmpty());
    f.loop.tick();assertTrue(f.order.contains("return"));
  }

  @Test
  public void adminPauseFreezesSimulationButKeepsInputsAndCommerceClockRunning() {
    Fixture f = new Fixture(1, "normal");
    long tick = f.loop.clock().simulationTick(), round = f.loop.clock().roundTick();
    long commerce = f.loop.commerceTick();
    assertEquals(ReasonCode.OK, f.loop.toggleAdminPause());
    final boolean[] processed = {false};
    f.submit(0, false, () -> processed[0] = true);
    for (int i = 0; i < 100; i++) f.loop.tick();
    assertEquals(tick, f.loop.clock().simulationTick());
    assertEquals(round, f.loop.clock().roundTick());
    assertEquals(commerce + 100, f.loop.commerceTick());
    assertTrue(processed[0]);
    assertEquals(ReasonCode.OK, f.loop.toggleAdminPause());
    f.loop.tick();
    assertEquals(tick + 1, f.loop.clock().simulationTick());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void oneClockOrdersInputsReloadCombatRescueRepairAndPublication() {
    Fixture f = new Fixture(1, "normal");
    f.submit(0, true, () -> f.order.add("safety"));
    f.submit(0, false, () -> f.order.add("input"));
    long before = f.loop.clock().simulationTick();
    f.loop.tick();
    assertEquals(
        Arrays.asList(
            "service", "safety", "expiry", "input", "combat", "repair", "world", "publish"),
        f.order);
    assertEquals(before + 1, f.loop.clock().simulationTick());
    assertEquals(1, f.started);
    assertEquals("knife", f.players.get(0).loadout.weapon(0).definition.id);
    assertEquals("pistol", f.players.get(0).loadout.weapon(1).definition.id);
    assertEquals(0, f.players.get(0).wallet.balance());
  }

  @Test
  public void lastAliveDownedBeforeQueuedMachineWinsAndResultUsesServiceClock() {
    Fixture f = new Fixture(1, "normal");
    f.to(60);
    PlayerSession p = f.players.get(0);
    int[] purchases = {0};
    f.submit(0, true, () -> f.life.damage(p.id, 100, 0, f.loop.clock().simulationTick()));
    f.submit(0, false, () -> purchases[0]++);
    long simulation = f.loop.clock().simulationTick();
    f.loop.tick();
    assertEquals(MatchStateMachine.State.LOST, f.loop.flow().state());
    assertEquals(0, purchases[0]);
    assertEquals(1, f.terminations);
    assertEquals(simulation, f.loop.clock().simulationTick());
    for (int i = 0; i < 399; i++) f.loop.tick();
    assertFalse(f.loop.flow().returnDue(f.loop.clock().serviceTick()));
    f.loop.tick();
    assertTrue(f.loop.flow().returnDue(f.loop.clock().serviceTick()));
    assertEquals(1, f.terminations);
    assertEquals(simulation, f.loop.clock().simulationTick());
  }

  @Test
  public void completedReloadOccursBeforeSameTickFireAndDoesNotDoubleMoveAmmo() {
    Fixture f = new Fixture(1, "normal");
    f.to(60);
    PlayerSession p = f.players.get(0);
    p.loadout.select(1);
    WeaponInstance gun = p.loadout.selectedWeapon();
    assertEquals(ReasonCode.OK, gun.fire(f.loop.clock().simulationTick(), false));
    assertEquals(ReasonCode.OK, gun.beginReload(f.loop.clock().simulationTick()));
    long due = gun.reloadEndTick();
    p.loadout.select(0);
    assertEquals(due, gun.reloadEndTick());
    f.to(due);
    f.submit(
        0,
        false,
        () -> {
          p.loadout.select(1);
          assertEquals(ReasonCode.OK, gun.fire(f.loop.clock().simulationTick(), false));
        });
    f.loop.tick();
    assertEquals(gun.stats().clipCapacity - 1, gun.clip());
    assertEquals(gun.stats().reserveCapacity - 1, gun.reserve());
    f.loop.tick();
    assertEquals(gun.stats().reserveCapacity - 1, gun.reserve());
  }

  @Test
  public void enemyDamageCancelsRescueOnItsCompletionTick() {
    Fixture f = new Fixture(2, "normal");
    f.to(60);
    PlayerSession target = f.players.get(0), owner = f.players.get(1);
    long start = f.loop.clock().simulationTick();
    f.submit(0, false, () -> f.life.damage(target.id, 100, 0, f.loop.clock().simulationTick()));
    f.submit(
        1,
        false,
        () -> {
          owner.setSneaking(true);
          assertEquals(
              ReasonCode.OK, f.life.attemptRescue(owner.id, f.loop.clock().simulationTick()));
        });
    f.combatAction =
        () -> {
          if (f.loop.clock().simulationTick() == start + 29)
            f.life.damage(owner.id, 1, 0, f.loop.clock().simulationTick());
        };
    for (int i = 0; i < 30; i++) f.loop.tick();
    assertEquals(PlayerSession.LifeState.DOWNED, target.life());
    assertEquals(0, target.rescueProgress());
    assertNull(target.rescueOwner());
    assertEquals(499, target.bleedRemaining());
    assertEquals(0, owner.revives());
  }

  @Test
  public void pauseFreezesLifeAndReloadButSafetyDisconnectStillRuns() {
    Fixture f = new Fixture(2, "normal");
    f.to(60);
    PlayerSession p = f.players.get(0);
    p.loadout.select(1);
    WeaponInstance gun = p.loadout.selectedWeapon();
    gun.fire(f.loop.clock().simulationTick(), false);
    gun.beginReload(f.loop.clock().simulationTick());
    long simulation = f.loop.clock().simulationTick(), due = gun.reloadEndTick();
    f.ready = false;
    f.loop.tick();
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, f.loop.flow().state());
    f.submit(1, true, () -> f.loop.disconnect(f.players.get(1).id, false));
    f.loop.tick();
    assertEquals(PlayerSession.LifeState.DEAD, f.players.get(1).life());
    assertFalse(f.players.get(1).connected());
    assertEquals(simulation, f.loop.clock().simulationTick());
    assertEquals(due, gun.reloadEndTick());
    f.ready = true;
    for (int i = 0; i < 19; i++) f.loop.tick();
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, f.loop.flow().state());
    assertEquals(simulation + 1, f.loop.clock().simulationTick());
  }

  @Test
  public void roundBoundaryClearsDeadPerksBeforeSameTickMachineIntent() {
    Fixture f = new Fixture(2, "normal");
    f.to(60);
    PlayerSession dead = f.players.get(1);
    dead.loadout.setPerk(0, "speed");
    f.submit(1, false, () -> f.life.damage(dead.id, 100, 0, f.loop.clock().simulationTick()));
    f.loop.tick();
    for (int i = 0; i < 500; i++) f.loop.tick();
    assertEquals(PlayerSession.LifeState.DEAD, dead.life());
    assertTrue(dead.loadout.hasPerk("speed"));
    f.autoClear = true;
    while (f.loop.flow().state() != MatchStateMachine.State.INTERMISSION) f.loop.tick();
    long clearedAt = f.loop.clock().simulationTick() - 1;
    while (f.loop.clock().simulationTick() < clearedAt + 201) f.loop.tick();
    boolean[] machine = {false};
    f.submit(
        0,
        false,
        () -> {
          machine[0] = true;
          assertEquals(2, f.loop.flow().round());
          assertEquals(PlayerSession.LifeState.ALIVE, dead.life());
          assertFalse(dead.loadout.hasPerk("speed"));
        });
    f.loop.tick();
    assertTrue(machine[0]);
  }

  @Test
  public void allThreeThirtyRoundRunsDispatchExactQuotasAndCountFinalClear() {
    for (String difficulty : Arrays.asList("normal", "hard", "rip")) {
      Fixture f = new Fixture(1, difficulty);
      f.autoClear = true;
      int ticks = 0;
      while (!f.loop.flow().terminal()) {
        f.loop.tick();
        assertTrue("run exceeded max simulation", ++ticks < 144000);
      }
      assertEquals(MatchStateMachine.State.WON, f.loop.flow().state());
      assertEquals(30, f.started);
      assertEquals(30, f.cleared);
      assertEquals(1, f.finalCleared);
      assertEquals(
          difficulty.equals("normal") ? 1288 : difficulty.equals("hard") ? 1469 : 1696, f.spawned);
      assertEquals(1, f.terminations);
      assertTrue(f.faults.isEmpty());
    }
  }

  @Test
  public void cleanupFailureRetriesAndProjectionFailureDoesNotReplayLifeTick() {
    Fixture f = new Fixture(1, "normal");
    long before = f.loop.clock().simulationTick();
    f.failProjection = true;
    f.loop.tick();
    assertEquals(before + 1, f.loop.clock().simulationTick());
    f.loop.tick();
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, f.loop.flow().state());
    f.failCleanup = true;
    f.loop.abort();
    f.loop.tick();
    assertEquals(0, f.terminations);
    f.loop.tick();
    assertEquals(1, f.terminations);
    assertEquals(2, f.cleanupAttempts);
  }

  @Test
  public void staleConnectionAndPausedGameplayCannotExecuteLater() {
    Fixture f = new Fixture(1, "normal");
    int[] calls = {0};
    f.loop.submit(f.players.get(0).id, 1, 99, "stale", ACTIVE, false, () -> calls[0]++);
    f.loop.tick();
    assertEquals(Arrays.asList(ReasonCode.STALE_SESSION), f.rejected);
    assertEquals(0, calls[0]);
    f.ready = false;
    f.submit(0, false, () -> calls[0]++);
    f.loop.tick();
    f.ready = true;
    for (int i = 0; i < 20; i++) f.loop.tick();
    assertEquals(0, calls[0]);
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/**
 * Actual directory/arena/coordinator/store with controlled IO, connections and platform projection.
 */
public class ArenaAdmissionTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();

  @Test
  public void selectedMapNeverAdmitsPlayerIntoAnotherMap() throws Exception {
    Harness h = new Harness();
    ArenaManager.Join unavailable = h.manager.joinMap(player(1), 1, "bad_blood_v1");
    assertEquals(ReasonCode.NOT_READY, unavailable.reason);
    assertFalse(h.manager.member(player(1)).isPresent());
    assertEquals(0, h.captures);
    ArenaManager.Join selected = h.manager.joinMap(player(1), 1, "dead_end_v1");
    assertEquals(ReasonCode.OK, selected.reason);
    assertEquals("dead_end_1", selected.ticket.arena);
  }

  /** Route the two independently compiled map profiles through the actual admission guards. */
  private ProfileSnapshot secondMap() {
    DefinitionSource source = DefinitionSource.classpath(getClass().getClassLoader());
    return new DefinitionCompiler(source).compile("profiles/bad_blood_v1/profile-manifest.json");
  }

  @Test
  public void eachRoomRequiresItsConfiguredProfileAndMatchingKeepsMapsSeparate() throws Exception {
    ProfileSnapshot second = secondMap();
    Harness h = new Harness(2, second);
    ArenaEventLoopTest.Fixture other = new ArenaEventLoopTest().new Fixture(
        0, "normal", false, new UUID(0, 101), second);
    rejected(() -> h.manager.install("bad_blood_1", new UUID(851, 2),
        new ArenaEventLoopTest().new Fixture(0, "normal", false, new UUID(0, 102)).loop));
    h.manager.install("bad_blood_1", new UUID(851, 2), other.loop);
    ArenaManager.Join blood = h.manager.joinMap(player(1), 1, "bad_blood_v1");
    assertEquals(ReasonCode.OK, blood.reason);
    assertEquals("bad_blood_1", blood.ticket.arena);
    ArenaManager.Join deadEnd = h.manager.joinMap(player(2), 1, "dead_end_v1");
    assertEquals(ReasonCode.OK, deadEnd.reason);
    assertEquals("dead_end_1", deadEnd.ticket.arena);
    assertSame(second, other.loop.profile());
    assertSame(DomainFixtures.PROFILE, h.game.loop.profile());
  }

  private static final class Queue implements Executor {
    final Deque<Runnable> jobs = new ArrayDeque<>();

    public void execute(Runnable job) {
      jobs.add(job);
    }
  }

  private static UUID player(int n) {
    return new UUID(0, n);
  }

  private static void rejected(Runnable action) {
    try {
      action.run();
      fail("Expected rejection");
    } catch (IllegalArgumentException expected) {
    }
  }

  private final class Harness implements ArenaManager.Port, RestoreCoordinator.Platform {
    final Queue io = new Queue(), main = new Queue();
    final PlayerAssetGate gate = new PlayerAssetGate();
    final Map<UUID, Long> connections = new HashMap<>();
    final Set<UUID> unavailable = new HashSet<>();
    final Map<UUID, String> assets = new HashMap<>();
    final List<String> failures = new ArrayList<>();
    final PlayerRestoreStore store;
    final RestoreCoordinator coordinator;
    final ArenaManager manager;
    final ArenaEventLoopTest.Fixture game =
        new ArenaEventLoopTest().new Fixture(0, "normal", false);
    boolean nativeReady = true, nativeReleased, rejectProjection, failReturn;
    boolean dropDuringDead, holdReturnReceipt;
    int captures, waiting, dead, applies, returnCalls;
    long tick;

    Harness() throws Exception {
      this(1);
    }

    Harness(int max) throws Exception {
      this(max, null);
    }

    Harness(int max, ProfileSnapshot second) throws Exception {
      store = new PlayerRestoreStore(temp.newFolder().toPath());
      coordinator = new RestoreCoordinator(store, this, io, main);
      JsonObject config =
          new JsonParser()
              .parse(
                  new String(
                      Files.readAllBytes(
                          Paths.get("docs/development/contracts/config.example.json")),
                      java.nio.charset.StandardCharsets.UTF_8))
              .getAsJsonObject();
      config.addProperty("maxConcurrentArenas", max);
      if (max > 1) {
        JsonObject room = new JsonObject();
        room.addProperty("id", second == null ? "dead_end_2" : "bad_blood_1");
        room.addProperty("profileId", second == null ? "dead_end_v1" : second.id);
        room.addProperty("enabled", true);
        config.getAsJsonArray("arenas").add(room);
      }
      ProfileCatalog catalog = second == null ? ProfileCatalog.single(DomainFixtures.PROFILE)
          : new ProfileCatalog(Arrays.asList(
              new ProfileCatalog.MapProfile(DomainFixtures.PROFILE, "templates/dead_end", "template-manifest.json"),
              new ProfileCatalog.MapProfile(second, "templates/bad_blood", "profiles/bad_blood_v1/template-manifest.json")));
      manager =
          new ArenaManager(
              new RuntimeConfiguration(config, catalog),
              this);
      manager.install("dead_end_1", new UUID(851, 1), game.loop);
      for (int n = 1; n <= 8; n++) {
        connections.put(player(n), 1L);
        assets.put(player(n), "external");
      }
    }

    ArenaManager.Ticket join(int n) {
      ArenaManager.Join result = manager.join(player(n), connections.get(player(n)), "dead_end_1");
      assertEquals(ReasonCode.OK, result.reason);
      return result.ticket;
    }

    void drain() {
      for (int i = 0; i < 1000 && (!io.jobs.isEmpty() || !main.jobs.isEmpty()); i++) {
        if (!io.jobs.isEmpty()) io.jobs.removeFirst().run();
        if (!main.jobs.isEmpty()) main.jobs.removeFirst().run();
      }
      assertTrue(io.jobs.isEmpty());
      assertTrue(main.jobs.isEmpty());
    }

    void drainNewestUntilReady(ArenaManager.Ticket ticket) {
      for (int i = 0; i < 1000 && ticket.state() != ArenaManager.Admission.READY; i++) {
        if (!io.jobs.isEmpty()) io.jobs.removeLast().run();
        if (!main.jobs.isEmpty()) main.jobs.removeLast().run();
      }
      assertEquals(ArenaManager.Admission.READY, ticket.state());
    }

    void gameTick() {
      manager.tick(++tick);
    }

    public boolean connected(UUID p, long connection) {
      return Objects.equals(connections.get(p), connection);
    }

    public boolean recoveryReady(UUID p) {
      return !unavailable.contains(p) && !gate.protectedPlayer(p);
    }

    public boolean roomReady(String id, UUID world, ArenaEventLoop loop) {
      return nativeReady;
    }

    public void enter(ArenaManager.Ticket t) {
      coordinator.enter(
          t.player,
          t.connection,
          t.match,
          (outcome, error) -> manager.completed(t, t.connection, outcome, error));
    }

    public PlayerSession stageWaiting(ArenaManager.Ticket t) throws Exception {
      assertTrue(gate.protectedPlayer(t.player));
      waiting++;
      assets.put(t.player, "waiting");
      if (rejectProjection) throw new IllegalStateException("Partial waiting projection failed");
      return DomainFixtures.player((int) t.player.getLeastSignificantBits(), new Vec3(0, 64, 0));
    }

    public void stageDead(ArenaManager.Ticket t, long connection) {
      assertTrue(gate.protectedPlayer(t.player));
      dead++;
      assets.put(t.player, "dead-tools");
    }

    public void returnOriginal(UUID id) {
      returnCalls++;
      if (failReturn) {
        failReturn = false;
        throw new IllegalStateException("Return dispatch failed");
      }
      coordinator.requestReturn(
          id,
          connections.getOrDefault(id, 0L),
          (outcome, error) -> {
            if (!holdReturnReceipt)
              manager.completed(id, connections.getOrDefault(id, 0L), outcome, error);
          });
    }

    public boolean roomReleased(ArenaManager.Room room) {
      return nativeReleased;
    }

    public void failed(String room, Throwable failure) {
      failures.add(room + ":" + failure);
    }

    public void protect(UUID p, boolean locked) {
      gate.protect(p, locked);
    }

    public PlayerSnapshot capture(UUID p, UUID restore) {
      assertTrue(gate.protectedPlayer(p));
      captures++;
      PlayerSnapshot.Builder b = new PlayerSnapshot.Builder();
      b.restoreId = restore;
      b.hp = 20;
      b.maxHp = 20;
      b.food = 20;
      b.walkSpeed = .2;
      b.flySpeed = .1;
      b.gamemode = PlayerSnapshot.GameMode.SURVIVAL;
      b.attributes = new BinarySnapshot(new byte[] {10, 1});
      b.scoreboard = new JsonObject();
      b.location = new PlayerSnapshot.Pose(new UUID(850, 1), "external", new Vec3(0, 64, 0), 0, 0);
      return b.build();
    }

    public void enterArena(UUID p, UUID match) throws Exception {
      manager.stageIngress(p, match, connections.get(p));
    }

    public boolean canResume(UUID p, UUID match) {
      return manager.canResume(p, match);
    }

    public void rebindDead(UUID p, UUID match) throws Exception {
      long generation = connections.get(p);
      manager.stageDead(p, match, generation);
      if (dropDuringDead) {
        dropDuringDead = false;
        assertTrue(manager.disconnected(p, generation));
        connections.remove(p);
      }
    }

    public void applyOriginal(UUID p, PlayerSnapshot original) {
      assertTrue(gate.protectedPlayer(p));
      applies++;
      assets.put(p, "external");
    }

    public Callable<Boolean> saveVerification(UUID p, PlayerSnapshot original) {
      return () -> true;
    }

    public void originalReleased(UUID p, UUID restore) {}

    public void noOriginalRecord(UUID p) {}

    void reconnect(int n, long generation, boolean same) {
      UUID p = player(n);
      connections.put(p, generation);
      coordinator.recover(
          p,
          generation,
          same,
          (outcome, error) -> manager.completed(p, generation, outcome, error));
      drain();
    }

    void start() {
      assertEquals(
          ReasonCode.OK, game.loop.flow().start(player(1), game.loop.clock().serviceTick()));
      for (int i = 0; i < 400; i++) gameTick();
      assertEquals(MatchStateMachine.State.ROUND_ACTIVE, game.loop.flow().state());
    }
  }

  @Test
  public void originalPersistenceReservesAllFourSeatsButDoesNotMakeAnyoneReady() throws Exception {
    Harness h = new Harness();
    List<ArenaManager.Ticket> tickets = new ArrayList<>();
    for (int n = 1; n <= 4; n++) tickets.add(h.join(n));
    assertEquals(4, h.manager.occupied("dead_end_1"));
    assertTrue(h.game.life.players().isEmpty());
    assertEquals(ReasonCode.NOT_READY, h.game.loop.flow().start(player(1), 0));
    assertEquals(ReasonCode.OCCUPIED, h.manager.join(player(5), 1, "dead_end_1").reason);
    assertEquals(ReasonCode.ALREADY_OWNED, h.manager.join(player(1), 1, null).reason);
    assertEquals(0, h.captures);
    assertEquals(MatchStateMachine.State.WAITING, h.game.loop.flow().state());
    h.drain();
    assertEquals(4, h.captures);
    assertEquals(4, h.game.life.players().size());
    assertEquals(MatchStateMachine.State.COUNTDOWN, h.game.loop.flow().state());
    for (ArenaManager.Ticket t : tickets) assertEquals(ArenaManager.Admission.READY, t.state());
  }

  @Test
  public void waitingProjectionIsNotReadinessUntilArenaBoundIsDurable() throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    while (t.state() != ArenaManager.Admission.STAGED) {
      if (!h.io.jobs.isEmpty()) h.io.jobs.removeFirst().run();
      if (!h.main.jobs.isEmpty()) h.main.jobs.removeFirst().run();
    }
    assertEquals("waiting", h.assets.get(t.player));
    assertTrue(h.game.life.players().isEmpty());
    assertEquals(RestoreRecord.Stage.SNAPSHOT_DURABLE, h.store.load(t.player).get().stage);
    assertEquals(ReasonCode.NOT_READY, h.game.loop.flow().start(t.player, 0));
    assertTrue(h.gate.protectedPlayer(t.player));
    h.drain();
    assertEquals(RestoreRecord.Stage.ARENA_BOUND, h.store.load(t.player).get().stage);
    assertFalse(h.gate.protectedPlayer(t.player));
    assertEquals(ArenaManager.Admission.READY, t.state());
  }

  @Test
  public void reversedDurableCallbacksPreserveLeaderAndFormalPlayerArrivalOrder() throws Exception {
    Harness h = new Harness();
    List<ArenaManager.Ticket> tickets = new ArrayList<>();
    for (int n = 1; n <= 4; n++) tickets.add(h.join(n));
    for (int n = 3; n >= 0; n--) h.drainNewestUntilReady(tickets.get(n));
    assertEquals(player(1), h.game.loop.flow().leader());
    List<UUID> order = new ArrayList<>();
    for (PlayerSession p : h.game.life.players()) order.add(p.id);
    assertEquals(Arrays.asList(player(1), player(2), player(3), player(4)), order);
    assertEquals(MatchStateMachine.State.COUNTDOWN, h.game.loop.flow().state());
  }

  @Test
  public void leaveDuringIngressRetainsBindingUntilTheOriginalIsActuallyReleased()
      throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    h.manager.leave(t.player);
    assertEquals(ArenaManager.Admission.RETURNING, t.state());
    assertTrue(h.game.loop.flow().roster().isEmpty());
    assertEquals(1, h.manager.occupied("dead_end_1"));
    assertEquals(ReasonCode.ALREADY_OWNED, h.manager.join(t.player, 1, null).reason);
    h.drain();
    assertFalse(h.manager.member(t.player).isPresent());
    assertEquals(0, h.waiting);
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(t.player).get().stage);
    assertEquals("external", h.assets.get(t.player));
    assertFalse(h.gate.protectedPlayer(t.player));
  }

  @Test
  public void partialWaitingFailureReturnsOriginalAndNeverRegistersAPlayer() throws Exception {
    Harness h = new Harness();
    h.rejectProjection = true;
    ArenaManager.Ticket t = h.join(1);
    h.drain();
    assertEquals(1, h.waiting);
    assertEquals(1, h.applies);
    assertFalse(h.failures.isEmpty());
    assertTrue(h.game.life.players().isEmpty());
    assertTrue(h.game.loop.flow().roster().isEmpty());
    assertFalse(h.manager.member(t.player).isPresent());
    assertEquals("external", h.assets.get(t.player));

  }

  @Test
  public void oldTicketCannotCommitANewAdmissionAfterReconnectRestoresTheOriginal()
      throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket old = h.join(1);
    assertFalse(h.manager.disconnected(old.player, 1));
    h.connections.remove(old.player);
    h.drain();
    assertEquals(ArenaManager.Admission.RETURNING, old.state());
    h.reconnect(1, 2, false);
    assertFalse(h.manager.member(old.player).isPresent());
    ArenaManager.Ticket fresh = h.join(1);
    h.manager.completed(old, 1, RestoreCoordinator.Outcome.ENTERED, null);
    assertEquals(ArenaManager.Admission.RESERVED, fresh.state());
    assertTrue(h.game.life.players().isEmpty());
    h.drain();
    assertEquals(2, h.game.loop.connectionGeneration(old.player));
  }

  @Test
  public void activeReconnectUsesSameOriginalAndCommitsDeadOnlyAfterProjection() throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    h.join(2);
    h.drain();
    h.start();
    PlayerSession p = h.game.life.player(t.player);
    p.loadout.setPerk(0, "quick_fire");
    UUID restore = h.store.load(t.player).get().restoreId;
    assertTrue(h.manager.disconnected(t.player, 1));
    h.connections.remove(t.player);
    h.drain();
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    assertTrue(h.manager.canResume(t.player, t.match));
    assertFalse(h.manager.disconnected(t.player, 99));
    h.reconnect(1, 2, true);
    assertEquals(1, h.dead);
    assertEquals(2, h.captures);
    assertEquals(restore, h.store.load(t.player).get().restoreId);
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    assertTrue(p.connected());
    assertFalse(p.loadout.hasPerk("quick_fire"));
    assertEquals(2, h.game.loop.connectionGeneration(t.player));
    assertEquals(ArenaManager.Admission.READY, t.state());
    assertEquals(ReasonCode.WRONG_STATE, h.manager.join(player(3), 1, "dead_end_1").reason);
    h.manager.leave(t.player);
    assertFalse(h.manager.canResume(t.player, t.match));
    h.drain();
    assertFalse(h.manager.member(t.player).isPresent());
    assertTrue(p.permanentlyLeft());
  }

  @Test
  public void returnDispatchFailureIsRetriedWithoutReleasingAStillOwnedSeat() throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    h.drain();
    h.failReturn = true;
    h.manager.leave(t.player);
    assertTrue(h.manager.member(t.player).isPresent());
    assertEquals(1, h.returnCalls);
    h.gameTick();
    assertEquals(2, h.returnCalls);
    h.drain();
    assertFalse(h.manager.member(t.player).isPresent());
    assertEquals("external", h.assets.get(t.player));
    Harness lostReceipt = new Harness();
    ArenaManager.Ticket returned = lostReceipt.join(1);
    lostReceipt.drain();
    lostReceipt.holdReturnReceipt = true;
    lostReceipt.manager.leave(returned.player);
    lostReceipt.drain();
    assertEquals(RestoreRecord.Stage.RELEASED, lostReceipt.store.load(returned.player).get().stage);
    assertTrue(lostReceipt.manager.member(returned.player).isPresent());
    lostReceipt.connections.remove(returned.player);
    lostReceipt.holdReturnReceipt = false;
    lostReceipt.coordinator.requestReturn(returned.player, 0,
        (outcome, error) -> lostReceipt.manager.completed(returned.player, 0, outcome, error));
    lostReceipt.drain();
    assertFalse(lostReceipt.manager.member(returned.player).isPresent());
    assertEquals("external", lostReceipt.assets.get(returned.player));
    assertTrue(lostReceipt.gate.protectedPlayer(returned.player));
  }

  @Test
  public void repeatedIngressProofCannotTurnAnOfflineMemberIntoAPermanentLeave() throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    h.join(2);
    h.drain();
    h.start();
    assertTrue(h.manager.disconnected(t.player, 1));
    h.connections.remove(t.player);
    h.manager.completed(t, 1, RestoreCoordinator.Outcome.ENTERED, null);
    assertEquals(ArenaManager.Admission.OFFLINE, t.state());
    assertTrue(h.manager.canResume(t.player, t.match));
    assertFalse(h.game.life.player(t.player).permanentlyLeft());
    assertEquals(0, h.returnCalls);
    int capturesBeforeReturn = h.captures;
    h.manager.leave(t.player);
    h.manager.completed(t.player, 0, RestoreCoordinator.Outcome.PENDING_OFFLINE, null);
    assertTrue(h.manager.member(t.player).isPresent());
    h.drain();
    assertFalse(h.manager.member(t.player).isPresent());
    assertTrue(h.gate.protectedPlayer(t.player));
    assertEquals(RestoreRecord.Stage.RESTORE_PENDING, h.store.load(t.player).get().stage);
    assertEquals(0, h.applies);
    h.reconnect(1, 2, true);
    h.drain();
    assertEquals("external", h.assets.get(t.player));
    assertFalse(h.gate.protectedPlayer(t.player));
    assertEquals(capturesBeforeReturn, h.captures);
  }

  @Test
  public void connectionLostDuringDeadProjectionCanRejoinAgainWithoutANewSnapshot()
      throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    h.join(2);
    h.drain();
    h.start();
    assertTrue(h.manager.disconnected(t.player, 1));
    h.connections.remove(t.player);
    h.connections.put(t.player, 2L);
    h.coordinator.recover(
        t.player, 2, true, (outcome, error) -> h.manager.completed(t.player, 2, outcome, error));
    h.io.jobs.removeFirst().run();
    // The stage projection is called and completed synchronously by this main-thread job.
    // Stop between staging and its completion through the explicit test platform hook below.
    h.dropDuringDead = true;
    h.main.jobs.removeFirst().run();
    h.drain();
    assertEquals(ArenaManager.Admission.OFFLINE, t.state());
    assertTrue(h.manager.canResume(t.player, t.match));
    h.reconnect(1, 3, true);
    assertEquals(3, t.activeConnection());
    assertEquals(PlayerSession.LifeState.DEAD, h.game.life.player(t.player).life());
    assertEquals(2, h.captures);
    assertEquals(2, h.dead);
  }

  @Test
  public void managerRejectsIncompleteRoomAndTicksInstalledRoomsInStableOrder() throws Exception {
    Harness h = new Harness(2);
    ArenaEventLoopTest.Fixture second =
        new ArenaEventLoopTest().new Fixture(0, "normal", false, new UUID(852, 2));
    h.nativeReady = false;
    rejected(() -> h.manager.install("dead_end_2", new UUID(852, 3), second.loop));
    h.nativeReady = true;
    h.manager.install("dead_end_2", new UUID(852, 3), second.loop);
    assertEquals(2, h.manager.rooms().size());
    ArenaManager.Join first = h.manager.join(player(1), 1, null);
    ArenaManager.Join other = h.manager.join(player(2), 1, null);
    assertEquals("dead_end_1", first.ticket.arena);
    assertEquals("dead_end_1", other.ticket.arena);
    h.gameTick();
    assertEquals(1, h.game.loop.clock().serviceTick());
    assertEquals(1, second.loop.clock().serviceTick());
    rejected(() -> h.manager.tick(h.tick));
    h.manager.stopIngress();
    assertEquals(ReasonCode.NOT_READY, h.manager.join(player(3), 1, null).reason);
    h.manager.stopMatches();
    h.drain();
    h.gameTick();
    assertTrue(h.game.loop.flow().terminal());
    assertTrue(second.loop.flow().terminal());
  }

  @Test
  public void resultDelayAndConfirmedResourceReleaseRemainSeparateRetirementBarriers()
      throws Exception {
    Harness h = new Harness();
    ArenaManager.Ticket t = h.join(1);
    h.join(2);
    h.drain();
    h.start();
    for (int i = 0; i < 61; i++) h.gameTick();
    for (PlayerSession p : h.game.life.players())
      h.game.life.damage(p.id, 1000, 0, h.game.loop.clock().simulationTick());
    h.gameTick();
    assertEquals(MatchStateMachine.State.LOST, h.game.loop.flow().state());
    assertEquals(0, h.returnCalls);
    assertFalse(h.manager.retire("dead_end_1"));
    rejected(() -> h.manager.returnPlayers(t.match));
    int delay =
        DomainFixtures.PROFILE
            .document("match-flow-adopted")
            .getAsJsonObject("results")
            .get("delay_before_return_ticks")
            .getAsInt();
    for (int i = 0; i < delay; i++) h.gameTick();
    assertEquals(2, h.returnCalls);
    h.drain();
    assertEquals(0, h.manager.occupied("dead_end_1"));
    assertTrue(h.manager.returnPlayers(t.match));
    h.game.returned = true;
    h.game.disposed = true;
    h.gameTick();
    assertEquals(MatchStateMachine.State.DISPOSED, h.game.loop.flow().state());
    assertFalse(h.manager.retire("dead_end_1"));
    h.nativeReleased = true;
    assertTrue(h.manager.retire("dead_end_1"));
    assertTrue(h.manager.rooms().isEmpty());
  }
}

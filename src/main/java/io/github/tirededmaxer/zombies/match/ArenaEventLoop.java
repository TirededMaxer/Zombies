package io.github.tirededmaxer.zombies.match;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Ordered ten-phase engine. Platform/content services provide ports, never their own game clock.
 */
public final class ArenaEventLoop {
  public enum Phase {
    SERVICE,
    P1,
    P2,
    P3,
    P4,
    P5,
    P6,
    P7,
    P8,
    P9,
    P10
  }

  public interface Services {
    void serviceTick(long serviceTick);

    /** P1 after safety controls: actual player pose/action sampling, no gameplay transaction. */
    void capturePlayers();

    boolean resourcesReady();

    Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> players, int round);

    void roundStarted(int round, boolean first, long simulationTick);

    void roundCleared(int round, boolean terminalClear, long simulationTick);

    default void roundSkipped(int nextRound, long simulationTick) {
      throw new UnsupportedOperationException("Round jump not installed");
    }

    RoundScheduler.Spawner spawner();

    void expireNonPeriodic(long simulationTick);

    void combat(long simulationTick, boolean activeRound);

    void repair(long simulationTick);

    void world(long simulationTick, boolean activeRound);

    int childAlive();

    int queuedChildren();

    int damagingProjectiles();

    boolean migrationComplete();

    void terminate(MatchStateMachine.State outcome, String reason);

    boolean returnPlayers();

    boolean disposeWorld();

    void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock);

    void rejected(UUID actor, ReasonCode reason);

    void fault(Throwable failure, Phase phase);
  }

  private final Thread owner = Thread.currentThread();
  private final UUID matchId;
  private final ProfileSnapshot profile;
  private final long masterSeed;
  private final Services services;
  private final LifeStateMachine life;
  private final MatchStateMachine flow;
  private final ArenaClock clock = new ArenaClock();
  private final InputQueue input = new InputQueue();
  private final Map<UUID, Long> connections = new HashMap<>();
  private final Map<UUID, Long> ingress = new LinkedHashMap<>();
  private final Map<String, DeterministicRandom> streams = new TreeMap<>();
  private RoundScheduler scheduler;
  private Phase phase = Phase.SERVICE;
  private boolean terminalPublicationAttempted;
  private boolean terminalHandled, ticking;
  private long pausedAge, nextRecoveryServiceTick, commerceOffset;
  private boolean adminPaused;
  private io.github.tirededmaxer.zombies.world.PrisonEscape prisonEscape;

  public void attachPrisonEscape(io.github.tirededmaxer.zombies.world.PrisonEscape escape) {
    primary();Checks.require(prisonEscape==null && escape.boundTo(matchId,profile,life),"Foreign/repeated escape binding");prisonEscape=escape;
  }
  public boolean escaping() {primary();return prisonEscape!=null && prisonEscape.started();}

  public boolean adminPaused() { return adminPaused; }

  public long commerceTick() { return Math.addExact(clock.simulationTick(), commerceOffset); }

  public ReasonCode toggleAdminPause() {
    primary();
    if (ticking || (flow.state() != MatchStateMachine.State.ROUND_ACTIVE
        && flow.state() != MatchStateMachine.State.INTERMISSION)) return ReasonCode.WRONG_STATE;
    adminPaused = !adminPaused;
    return ReasonCode.OK;
  }
  private MatchStateMachine.State observedState = MatchStateMachine.State.PREPARING;

  public ArenaEventLoop(
      UUID match,
      ProfileSnapshot profile,
      long masterSeed,
      LifeStateMachine life,
      Services services) {
    matchId = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.masterSeed = masterSeed;
    this.life = Objects.requireNonNull(life);
    this.services = Objects.requireNonNull(services);
    flow = new MatchStateMachine(profile);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Arena loop requires owner thread");
  }

  public Phase phase() {
    return phase;
  }

  public ArenaClock clock() {
    return clock;
  }

  public MatchStateMachine flow() {
    return flow;
  }

  public RoundScheduler scheduler() {
    return scheduler;
  }

  public LifeStateMachine life() {
    return life;
  }

  public UUID matchId() {
    return matchId;
  }

  public ProfileSnapshot profile() {
    return profile;
  }

  public Map<String, Map<String, Long>> randomDiagnostics() {
    primary();
    Map<String, Map<String, Long>> values = new TreeMap<>();
    streams.forEach((name, random) -> values.put(name, random.diagnostics()));
    return Collections.unmodifiableMap(values);
  }

  boolean usesServices(Services services) {
    primary();
    return this.services == services;
  }

  /** Binding guard used by domain services as well as the input queue; never global UUID alone. */
  public boolean currentConnection(UUID player, long generation) {
    primary();
    return Objects.equals(connections.get(player), generation);
  }

  /** Current bound connection for synchronous P10 delivery; zero denotes an absent connection. */
  public long connectionGeneration(UUID player) {
    primary();
    Long generation = connections.get(player);
    return generation == null || generation <= 0 ? 0 : generation;
  }

  public void prepared() {
    primary();
    Checks.require(services.resourcesReady(), "World resources not ready");
    flow.prepared(clock.serviceTick());
  }

  /** Reserve arrival order and capacity while the original snapshot is still being persisted. */
  public ReasonCode reserveIngress(UUID player, long connection) {
    primary();
    Checks.require(phase == Phase.SERVICE && connection > 0, "Invalid ingress phase/generation");
    ReasonCode result = flow.join(Objects.requireNonNull(player));
    if (result == ReasonCode.OK) ingress.put(player, connection);
    return result;
  }

  public boolean ingressReserved(UUID player, long connection) {
    primary();
    return Objects.equals(ingress.get(player), connection);
  }

  /** Caller must have completed durable ingress and waiting projection before invoking ready. */
  public ReasonCode registerReady(PlayerSession player, long connection) {
    primary();
    Checks.require(connection > 0, "Invalid connection generation");
    if (ingress.containsKey(player.id)) {
      if (!Objects.equals(ingress.get(player.id), connection)) return ReasonCode.STALE_SESSION;
      if (flow.state() != MatchStateMachine.State.WAITING) return ReasonCode.WRONG_STATE;
    } else {
      ReasonCode result = flow.join(player.id);
      if (result != ReasonCode.OK) return result;
    }
    life.addOrdered(player, flow.roster());
    ingress.remove(player.id);
    connections.put(player.id, connection);
    return flow.ready(player.id, clock.serviceTick());
  }

  public void disconnect(UUID id, boolean permanent) {
    primary();
    if (flow.state() == MatchStateMachine.State.WAITING
        || flow.state() == MatchStateMachine.State.COUNTDOWN) {
      flow.leaveWaiting(id, clock.serviceTick());
      if (ingress.remove(id) == null) life.removeWaiting(id);
      connections.remove(id);
    } else if (flow.active()) life.disconnect(id, permanent);
    // Terminal result and statistics are frozen; only connection tracking changes here.
    if (connections.containsKey(id)) connections.put(id, Long.MIN_VALUE);
  }

  public ReasonCode reconnect(UUID id, long connection) {
    primary();
    Checks.require(connection > 0, "Invalid connection generation");
    if (!flow.active() || !flow.roster().contains(id)) return ReasonCode.WRONG_STATE;
    ReasonCode result = life.reconnect(id, connection);
    if (result == ReasonCode.OK) connections.put(id, connection);
    return result;
  }

  public boolean submit(
      UUID actor,
      long sequence,
      long connection,
      String sourceEventId,
      Set<MatchStateMachine.State> allowed,
      boolean safety,
      Runnable command) {
    primary();
    Checks.require(connection > 0 && sequence >= 0, "Invalid command generation/sequence");
    Set<MatchStateMachine.State> states = Collections.unmodifiableSet(new HashSet<>(allowed));
    return input.offer(
        new InputQueue.Input(
            actor,
            sequence,
            connection,
            sourceEventId,
            () -> {
              if (!Objects.equals(connections.get(actor), connection)) {
                services.rejected(actor, ReasonCode.STALE_SESSION);
                return;
              }
              if (!states.contains(flow.state())) {
                services.rejected(actor, ReasonCode.WRONG_STATE);
                return;
              }
              command.run();
            }),
        safety);
  }

  public void abort() {
    primary();
    flow.abort(clock.serviceTick(), clock.simulationTick());
  }

  public ReasonCode skipToRound(int nextRound) {
    primary();
    if (nextRound < 1 || nextRound > 30) return ReasonCode.CONFIG_ERROR;
    if (escaping() || ticking || (flow.state() != MatchStateMachine.State.ROUND_ACTIVE
        && flow.state() != MatchStateMachine.State.INTERMISSION) || life.aliveCount() == 0)
      return ReasonCode.WRONG_STATE;
    try {
      services.roundSkipped(nextRound, clock.simulationTick());
      input.clear();
      ReasonCode result = flow.skipToRound(nextRound, clock.serviceTick(), clock.simulationTick());
      clock.enterState();
      return result;
    } catch (RuntimeException failure) {
      flow.abort(clock.serviceTick(), clock.simulationTick());
      throw failure;
    }
  }

  public void tick() {
    primary();
    Checks.require(!ticking, "Reentrant arena tick");
    if (flow.state() == MatchStateMachine.State.DISPOSED) return;
    ticking = true;
    try {
      clock.service();
      synchronizeStateAge();
      phase = Phase.SERVICE;
      services.serviceTick(clock.serviceTick());
      phase = Phase.P1;
      for (InputQueue.Input command : input.drainSafety()) command.execute.run();
      services.capturePlayers();
      if (flow.active()
          && flow.state() != MatchStateMachine.State.TECHNICAL_PAUSE
          && !services.resourcesReady()) pause();
      phase = Phase.P2;
      guard();
      if (flow.state() == MatchStateMachine.State.TECHNICAL_PAUSE) {
        if (flow.recoveryExpired(clock.serviceTick()))
          flow.abort(clock.serviceTick(), clock.simulationTick());
        else if (clock.serviceTick() >= nextRecoveryServiceTick) {
          nextRecoveryServiceTick = clock.serviceTick() + 20;
          if (services.resourcesReady()) {
            flow.resume(clock.serviceTick(), clock.simulationTick());
            clock.restoreStateAge(pausedAge);
          }
        }
      }
      boolean running =
          flow.state() != MatchStateMachine.State.TECHNICAL_PAUSE
              && !flow.terminal()
              && flow.state() != MatchStateMachine.State.DISPOSING;
      phase = Phase.P3;
      if (running && !adminPaused && !escaping()) {
        if (flow.state() == MatchStateMachine.State.COUNTDOWN
            && services.resourcesReady()
            && flow.countdown(clock.serviceTick())) startRound(true);
        else if (flow.startPendingRound(clock.serviceTick(), clock.simulationTick()))
          startRound(false);
      }
      phase = Phase.P4;
      if (simulating()) {
        services.expireNonPeriodic(clock.simulationTick());
        for (PlayerSession player : life.players())
          if (player.connected() && player.life() == PlayerSession.LifeState.ALIVE) {
            for (WeaponInstance weapon : player.loadout.weapons())
              if (weapon != null) weapon.finishReload(clock.simulationTick());
          }
        life.regenerate(clock.simulationTick());
      }
      phase = Phase.P5;
      if (flow.state() != MatchStateMachine.State.TECHNICAL_PAUSE)
        for (InputQueue.Input command : input.drainGameplay()) {
          command.execute.run();
          guard();
        }
      else
        input.drainGameplay(); // old gameplay inputs cannot become actions after a technical pause
      phase = Phase.P6;
      if (simulating()) {
        boolean active = flow.state() == MatchStateMachine.State.ROUND_ACTIVE || escaping();
        if (active && !escaping()) {
          scheduler.releaseDue(clock.roundTick());
          scheduler.spawn(clock.simulationTick(), services.spawner());
        }
        services.combat(clock.simulationTick(), active);
      }
      phase = Phase.P7;
      guard();
      if (simulating()) {
        life.tick(clock.simulationTick());
        services.repair(clock.simulationTick());
      }
      phase = Phase.P8;
      if (simulating() || adminPaused && running)
        services.world(
            clock.simulationTick(), flow.state() == MatchStateMachine.State.ROUND_ACTIVE || escaping());
      phase = Phase.P9;
      guard();
      if (simulating()) {
        MatchStateMachine.State before = flow.state();
        if(escaping()) {
          if(prisonEscape.complete())flow.prisonEscapeWon(clock.serviceTick(),clock.simulationTick(),life.aliveCount());
        } else flow.endTick(
            clock.serviceTick(),
            clock.simulationTick(),
            life.aliveCount(),
            scheduler.clear(
                services.childAlive(), services.queuedChildren(), services.damagingProjectiles()),
            services.migrationComplete());
        if (!escaping() && before == MatchStateMachine.State.ROUND_ACTIVE
            && (flow.state() == MatchStateMachine.State.INTERMISSION
                || flow.state() == MatchStateMachine.State.WON)) {
          clock.enterState();
          services.roundCleared(
              flow.round(), flow.state() == MatchStateMachine.State.WON, clock.simulationTick());
        }
      }
    } catch (RuntimeException failure) {
      services.fault(failure, phase);
      flow.abort(clock.serviceTick(), clock.simulationTick());
    } finally {
      try {
        finish();
      } finally {
        ticking = false;
        phase = Phase.SERVICE;
      }
    }
  }

  private boolean simulating() {
    if (adminPaused) return false;
    return flow.state() == MatchStateMachine.State.ROUND_ACTIVE
        || flow.state() == MatchStateMachine.State.INTERMISSION;
  }

  private void guard() {
    flow.terminalGuard(clock.serviceTick(), clock.simulationTick(), life.aliveCount(), false);
  }

  private void pause() {
    pausedAge = clock.stateAge();
    flow.pause(clock.serviceTick(), clock.simulationTick());
    nextRecoveryServiceTick = clock.serviceTick() + 20;
  }

  private void startRound(boolean first) {
    Map<UUID, Vec3> positions = services.safeSpawnPositions(life.players(), flow.round());
    Set<UUID> respawning = new HashSet<>();
    for (PlayerSession player : life.players())
      if (player.connected() && (first || player.life() != PlayerSession.LifeState.ALIVE)) {
        Checks.require(positions.get(player.id) != null, "Missing safe round spawn");
        respawning.add(player.id);
      }
    if (first) {
      for (PlayerSession player : life.players()) {
        player.loadout.resetForMatch();
        player.loadout.replaceWeapon(
            0, new WeaponInstance(initialWeaponId(player.id, 0), profile.weapon("knife"), 0));
        player.loadout.replaceWeapon(
            1, new WeaponInstance(initialWeaponId(player.id, 1), profile.weapon("pistol"), 0));
      }
      life.initialSpawn(positions, clock.simulationTick());
    } else life.roundBoundary(positions, clock.simulationTick());
    int seat = 0;
    for (UUID id : flow.roster()) {
      if (respawning.contains(id)) {
        io.github.tirededmaxer.zombies.definition.SpatialDefinition.Spawn spawn =
            profile.spatial.playerSpawns.get(seat);
        life.player(id).orientation(spawn.yaw, spawn.pitch);
      }
      seat++;
    }
    clock.startRound();
    String name = "wave_order_" + flow.difficulty() + "_" + flow.round();
    DeterministicRandom random = DeterministicRandom.stream(masterSeed, name);
    streams.put(name, random);
    scheduler = new RoundScheduler(profile, flow.difficulty(), flow.round(), random);
    services.roundStarted(flow.round(), first, clock.simulationTick());
  }

  private UUID initialWeaponId(UUID player, int slot) {
    return UUID.nameUUIDFromBytes(
        (matchId + "\n" + player + "\ninitial_weapon\n" + slot).getBytes(StandardCharsets.UTF_8));
  }

  private void finish() {
    phase = Phase.P10;
    if (flow.terminal() && !terminalHandled) {
      life.terminate();
      if (scheduler != null) scheduler.cleanup();
      try {
        services.terminate(flow.state(), flow.terminalReason());
        terminalHandled = true;
      } catch (RuntimeException cleanup) {
        services.fault(cleanup, phase);
      }
    }
    try {
      if (flow.terminal()
          && terminalPublicationAttempted
          && terminalHandled
          && flow.returnDue(clock.serviceTick())
          && services.returnPlayers()) flow.disposing(clock.serviceTick());
      if (flow.state() == MatchStateMachine.State.DISPOSING && services.disposeWorld())
        flow.disposed(clock.serviceTick());
    } catch (RuntimeException recoveryFailure) {
      services.fault(recoveryFailure, phase);
    }
    synchronizeStateAge();
    try {
      life.publishEvents();
      services.publish(flow.drainTransitions(), clock);
    } catch (RuntimeException projectionFailure) {
      services.fault(projectionFailure, phase);
    } finally {
      // A broken output channel must not prevent asset restoration and lobby return.
      if (flow.terminal()) terminalPublicationAttempted = true;
    }
    if (adminPaused && !flow.terminal()) commerceOffset = Math.addExact(commerceOffset, 1);
    clock.finish(
        simulating(),
        flow.state() == MatchStateMachine.State.ROUND_ACTIVE,
        adminPaused || flow.state() == MatchStateMachine.State.TECHNICAL_PAUSE
            || flow.terminal()
            || flow.state() == MatchStateMachine.State.DISPOSING
            || flow.state() == MatchStateMachine.State.DISPOSED);
  }

  private void synchronizeStateAge() {
    MatchStateMachine.State current = flow.state();
    if (current == observedState) return;
    if (current == MatchStateMachine.State.TECHNICAL_PAUSE) {
      // Preserve the interrupted state's age; it has already been saved by pause().
    } else if (observedState == MatchStateMachine.State.TECHNICAL_PAUSE && flow.active()) {
      clock.restoreStateAge(pausedAge);
    } else clock.enterState();
    observedState = current;
  }
}

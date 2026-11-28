package io.github.tirededmaxer.zombies.match;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import java.util.*;

/** Domain match flow. The arena adapter consumes its committed transition events. */
public final class MatchStateMachine {
  public enum State {
    PREPARING,
    WAITING,
    COUNTDOWN,
    ROUND_ACTIVE,
    INTERMISSION,
    TECHNICAL_PAUSE,
    WON,
    LOST,
    ABORTED,
    DISPOSING,
    DISPOSED
  }

  public static final class Transition {
    public final State from, to;
    public final String reason;
    public final int round;

    Transition(State f, State t, String r, int round) {
      from = f;
      to = t;
      reason = r;
      this.round = round;
    }
  }

  private final LinkedHashMap<UUID, Boolean> roster = new LinkedHashMap<>();
  private final Deque<Transition> events = new ArrayDeque<>();
  private final int capacity, minimum, intermissionTicks, maxMatchTicks, resultDelayTicks;
  private final boolean prison;
  private State state = State.PREPARING, pausedState;
  private int round;
  private boolean automatic, pendingRoundStart;
  private String difficulty = "normal", terminalReason;
  private long stateEnteredServiceTick,
      stateEnteredSimulationTick,
      pausedSimulationTick,
      pausedEnteredSimulationTick,
      pausedEnteredServiceTick,
      resultAtServiceTick;

  public MatchStateMachine(ProfileSnapshot p) {
    prison=p.id.equals("prison_v1");
    com.google.gson.JsonObject f = p.document("match-flow-adopted");
    capacity = f.get("capacity").getAsInt();
    minimum = f.get("minimum_players").getAsInt();
    intermissionTicks = f.get("intermission_ticks").getAsInt();
    maxMatchTicks = f.get("max_match_ticks").getAsInt();
    resultDelayTicks = f.getAsJsonObject("results").get("delay_before_return_ticks").getAsInt();
  }

  public State state() {
    return state;
  }

  public int round() {
    return round;
  }

  public String difficulty() {
    return difficulty;
  }

  public String terminalReason() {
    return terminalReason;
  }

  public UUID leader() {
    return roster.isEmpty() ? null : roster.keySet().iterator().next();
  }

  public Set<UUID> roster() {
    return Collections.unmodifiableSet(roster.keySet());
  }

  public int capacity() {
    return capacity;
  }

  public long countdownRemainingTicks(long serviceTick) {
    Checks.require(serviceTick >= 0, "Negative countdown service tick");
    return state == State.COUNTDOWN
        ? Math.max(0, 400 - Math.max(0, serviceTick - stateEnteredServiceTick))
        : 0;
  }

  public long intermissionRemainingTicks(long simulationTick) {
    Checks.require(simulationTick >= 0, "Negative intermission simulation tick");
    return state == State.INTERMISSION
        ? Math.max(0, intermissionTicks - Math.max(0, simulationTick - stateEnteredSimulationTick))
        : 0;
  }

  public void prepared(long serviceTick) {
    Checks.require(state == State.PREPARING, "already prepared");
    transition(State.WAITING, "prepared", serviceTick, 0);
  }

  public ReasonCode join(UUID id) {
    if (state != State.WAITING) return ReasonCode.WRONG_STATE;
    if (roster.containsKey(id)) return ReasonCode.ALREADY_OWNED;
    if (roster.size() == capacity) return ReasonCode.OCCUPIED;
    roster.put(id, false);
    return ReasonCode.OK;
  }

  public ReasonCode ready(UUID id, long serviceTick) {
    if (!roster.containsKey(id)) return ReasonCode.STALE_SESSION;
    if (state != State.WAITING) return ReasonCode.WRONG_STATE;
    roster.put(id, true);
    if (roster.size() == capacity && allReady()) {
      automatic = true;
      transition(State.COUNTDOWN, "auto", serviceTick, 0);
    }
    return ReasonCode.OK;
  }

  public ReasonCode start(UUID actor, long serviceTick) {
    if (state != State.WAITING) return ReasonCode.WRONG_STATE;
    if (!Objects.equals(actor, leader())) return ReasonCode.NOT_LEADER;
    if (roster.size() < minimum || !allReady()) return ReasonCode.NOT_READY;
    automatic = false;
    transition(State.COUNTDOWN, "manual", serviceTick, 0);
    return ReasonCode.OK;
  }

  public ReasonCode difficultyAllowed(UUID actor) {
    if (state != State.WAITING && state != State.COUNTDOWN) return ReasonCode.WRONG_STATE;
    return actor != null && actor.equals(leader()) ? ReasonCode.OK : ReasonCode.NOT_LEADER;
  }

  public ReasonCode difficulty(UUID actor, String value) {
    ReasonCode guard = difficultyAllowed(actor);
    if (guard != ReasonCode.OK) return guard;
    if (!Arrays.asList("normal", "hard", "rip").contains(value)) return ReasonCode.CONFIG_ERROR;
    difficulty = value;
    return ReasonCode.OK;
  }

  public void leaveWaiting(UUID id, long serviceTick) {
    Checks.require(state == State.WAITING || state == State.COUNTDOWN, "roster locked after start");
    roster.remove(id);
    if (state == State.COUNTDOWN && (roster.isEmpty() || automatic && roster.size() < capacity))
      transition(State.WAITING, "countdown.cancelled", serviceTick, 0);
  }

  private boolean allReady() {
    return !roster.isEmpty() && !roster.containsValue(false);
  }

  /** Phase 2/7/9 guard; abort > wipe > timeout always precede a clear or pending respawn. */
  public boolean terminalGuard(
      long serviceTick, long simulationTick, long connectedAlive, boolean technicalFailure) {
    if (!active()) return terminal();
    if (technicalFailure) {
      terminate(State.ABORTED, "TECHNICAL_ERROR", serviceTick, simulationTick);
      return true;
    }
    if (connectedAlive == 0) {
      terminate(State.LOST, "WIPE", serviceTick, simulationTick);
      return true;
    }
    if (simulationTick >= maxMatchTicks) {
      terminate(State.LOST, "TIMEOUT", serviceTick, simulationTick);
      return true;
    }
    return false;
  }

  /** Phase 3, after terminal guard. Caller executes the round-start transaction immediately. */
  public boolean startPendingRound(long serviceTick, long simulationTick) {
    if (!pendingRoundStart) return false;
    Checks.require(state == State.INTERMISSION, "invalid pending start");
    pendingRoundStart = false;
    round++;
    transition(State.ROUND_ACTIVE, "round.started", serviceTick, simulationTick);
    return true;
  }

  public boolean countdown(long serviceTick) {
    if (state != State.COUNTDOWN || serviceTick - stateEnteredServiceTick < 400) return false;
    round = 1;
    transition(State.ROUND_ACTIVE, "match.started", serviceTick, 0);
    return true;
  }

  /** Phase 9: once-only clear, waits for box migration, schedules the NEXT tick's boundary. */
  public void endTick(
      long serviceTick, long simulationTick, long alive, boolean clear, boolean migrationComplete) {
    if (terminalGuard(serviceTick, simulationTick, alive, false)) return;
    if (state == State.ROUND_ACTIVE && clear) {
      if (round == 30) terminate(State.WON, "ROUND30_CLEAR", serviceTick, simulationTick);
      else transition(State.INTERMISSION, "round.cleared", serviceTick, simulationTick);
    } else if (state == State.INTERMISSION
        && simulationTick - stateEnteredSimulationTick >= intermissionTicks - 1L
        && migrationComplete) pendingRoundStart = true;
  }

  public void pause(long serviceTick, long simulationTick) {
    Checks.require(
        state == State.ROUND_ACTIVE || state == State.INTERMISSION, "cannot pause current state");
    pausedState = state;
    pausedSimulationTick = simulationTick;
    pausedEnteredSimulationTick = stateEnteredSimulationTick;
    pausedEnteredServiceTick = stateEnteredServiceTick;
    transition(State.TECHNICAL_PAUSE, "chunk failure", serviceTick, simulationTick);
  }

  public ReasonCode skipToRound(int nextRound, long serviceTick, long simulationTick) {
    if (nextRound < 1 || nextRound > 30) return ReasonCode.CONFIG_ERROR;
    if (state != State.ROUND_ACTIVE && state != State.INTERMISSION) return ReasonCode.WRONG_STATE;
    round = nextRound - 1;
    pendingRoundStart = false;
    transition(State.INTERMISSION, "admin.round_jump", serviceTick, simulationTick);
    return ReasonCode.OK;
  }

  public void resume(long serviceTick, long simulationTick) {
    Checks.require(
        state == State.TECHNICAL_PAUSE && simulationTick == pausedSimulationTick,
        "paused simulation must stay frozen");
    State restore = pausedState;
    pausedState = null;
    State from = state;
    state = restore;
    stateEnteredSimulationTick = pausedEnteredSimulationTick;
    stateEnteredServiceTick = pausedEnteredServiceTick;
    events.add(new Transition(from, restore, "recovered", round));
  }

  public boolean recoveryExpired(long serviceTick) {
    return state == State.TECHNICAL_PAUSE && serviceTick - stateEnteredServiceTick >= 200;
  }

  public void abort(long serviceTick, long simulationTick) {
    if (!terminal() && state != State.DISPOSING && state != State.DISPOSED)
      terminate(State.ABORTED, "TECHNICAL_ERROR", serviceTick, simulationTick);
  }

  /** P9 only, after the same abort/wipe/timeout guard as an ordinary clear. */
  void prisonEscapeWon(long serviceTick,long simulationTick,long alive) {
    Checks.require(prison,"Escape victory outside Prison");
    if(!terminalGuard(serviceTick,simulationTick,alive,false) && active())
      terminate(State.WON,"PRISON_ESCAPE",serviceTick,simulationTick);
  }

  public boolean returnDue(long serviceTick) {
    return state == State.ABORTED
        || (state == State.WON || state == State.LOST)
            && serviceTick - resultAtServiceTick >= resultDelayTicks;
  }

  public void disposing(long serviceTick) {
    Checks.require(terminal(), "no terminal result");
    transition(State.DISPOSING, "return", serviceTick, 0);
  }

  public void disposed(long serviceTick) {
    Checks.require(state == State.DISPOSING, "not disposing");
    transition(State.DISPOSED, "cleanup", serviceTick, 0);
  }

  public boolean active() {
    return state == State.ROUND_ACTIVE
        || state == State.INTERMISSION
        || state == State.TECHNICAL_PAUSE;
  }

  public boolean terminal() {
    return state == State.WON || state == State.LOST || state == State.ABORTED;
  }

  public List<Transition> drainTransitions() {
    List<Transition> list = new ArrayList<>(events);
    events.clear();
    return Collections.unmodifiableList(list);
  }

  private void terminate(State target, String reason, long service, long simulation) {
    if (terminal()) return;
    pendingRoundStart = false;
    terminalReason = reason;
    resultAtServiceTick = service;
    transition(target, reason, service, simulation);
  }

  private void transition(State next, String reason, long service, long simulation) {
    State from = state;
    state = next;
    stateEnteredServiceTick = service;
    stateEnteredSimulationTick = simulation;
    events.add(new Transition(from, next, reason, round));
  }
}

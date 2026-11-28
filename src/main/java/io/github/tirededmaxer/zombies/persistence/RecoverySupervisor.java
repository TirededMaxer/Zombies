package io.github.tirededmaxer.zombies.persistence;

import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** Owner-thread login/return orchestration. Every new connection is protected before any IO. */
public final class RecoverySupervisor<H> {
  public interface Reporter {
    void completed(UUID id, long generation, RestoreCoordinator.Outcome outcome, Throwable error);
  }

  private static final class Attempt {
    final UUID id;
    final long generation;
    boolean sameMatch, waiting;
    long due;

    Attempt(UUID id, long generation, boolean sameMatch, long due) {
      this.id = id;
      this.generation = generation;
      this.sameMatch = sameMatch;
      this.due = due;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ConnectionRegistry<H> connections;
  private final PlayerAssetGate gate;
  private final RestoreCoordinator coordinator;
  private final Reporter reporter;
  private final Map<UUID, Attempt> attempts = new LinkedHashMap<>();
  private long serviceTick, lastTick = -1;
  private boolean closing;

  public RecoverySupervisor(
      ConnectionRegistry<H> connections,
      PlayerAssetGate gate,
      RestoreCoordinator coordinator,
      Reporter reporter) {
    this.connections = Objects.requireNonNull(connections);
    this.gate = Objects.requireNonNull(gate);
    this.coordinator = Objects.requireNonNull(coordinator);
    this.reporter = Objects.requireNonNull(reporter);
  }

  private void primary() {
    if (Thread.currentThread() != owner)
      throw new IllegalStateException("Recovery supervisor off owner thread");
  }

  public ConnectionRegistry.Connection<H> joined(UUID id, H handle) {
    primary();
    if (closing) throw new IllegalStateException("Recovery supervisor closing");
    gate.protect(id, true);
    ConnectionRegistry.Connection<H> connection = connections.attach(id, handle);
    Attempt task = new Attempt(id, connection.generation, true, serviceTick);
    attempts.put(id, task);
    run(task);
    return connection;
  }

  public boolean disconnected(UUID id, H handle, boolean mayRejoin) {
    primary();
    Optional<ConnectionRegistry.Connection<H>> old = connections.get(id);
    if (!old.isPresent() || old.get().handle != handle) return false;
    connections.detach(id, handle);
    attempts.remove(id);
    if (!mayRejoin || closing) requestReturn(id);
    return true;
  }

  public void enter(UUID id, UUID match, RestoreCoordinator.Completion completion) {
    primary();
    Optional<ConnectionRegistry.Connection<H>> current = connections.get(id);
    if (closing || !current.isPresent() || attempts.containsKey(id) || gate.protectedPlayer(id)) {
      completion.complete(RestoreCoordinator.Outcome.BUSY, null);
      return;
    }
    long generation = current.get().generation;
    coordinator.enter(
        id,
        generation,
        match,
        (outcome, error) -> {
          if (connections.matches(id, generation)) {
            if (outcome == RestoreCoordinator.Outcome.FAILED
                || outcome == RestoreCoordinator.Outcome.PENDING_OFFLINE)
              queue(id, generation, false);
            reporter.completed(id, generation, outcome, error);
          }
          completion.complete(outcome, error);
        });
  }

  public void requestReturn(UUID id) {
    primary();
    Optional<ConnectionRegistry.Connection<H>> current = connections.get(id);
    if (!current.isPresent()) {
      gate.protect(id, true);
      coordinator.requestReturn(
          id,
          0,
          (outcome, error) -> {
            if (!connections.get(id).isPresent()) reporter.completed(id, 0, outcome, error);
          });
      return;
    }
    gate.protect(id, true);
    Attempt task = queue(id, current.get().generation, false);
    if (!task.waiting) run(task);
    else coordinator.requestReturn(id, task.generation, (outcome, error) -> {});
  }

  private Attempt queue(UUID id, long generation, boolean sameMatch) {
    Attempt existing = attempts.get(id);
    if (existing != null && existing.generation == generation) {
      existing.sameMatch = sameMatch;
      existing.due = serviceTick;
      return existing;
    }
    Attempt task = new Attempt(id, generation, sameMatch, serviceTick);
    attempts.put(id, task);
    return task;
  }

  private void run(Attempt task) {
    if (task.waiting || !connections.matches(task.id, task.generation)) return;
    task.waiting = true;
    RestoreCoordinator.Completion completed =
        (outcome, error) -> {
          primary();
          if (attempts.get(task.id) != task || !connections.matches(task.id, task.generation))
            return;
          task.waiting = false;
          switch (outcome) {
            case RESTORED:
            case NO_RECORD:
            case REBOUND_DEAD:
              attempts.remove(task.id);
              break;
            default:
              task.due = serviceTick + 20;
              break;
          }
          reporter.completed(task.id, task.generation, outcome, error);
        };
    try {
      if (task.sameMatch && !closing)
        coordinator.recover(task.id, task.generation, true, completed);
      else coordinator.requestReturn(task.id, task.generation, completed);
    } catch (RuntimeException failure) {
      completed.complete(RestoreCoordinator.Outcome.FAILED, failure);
    }
  }

  public void tick(long tick) {
    primary();
    if (tick <= lastTick) throw new IllegalArgumentException("Recovery tick must increase");
    lastTick = tick;
    serviceTick = tick;
    for (Attempt task : new ArrayList<>(attempts.values()))
      if (!task.waiting && tick >= task.due) run(task);
  }

  public boolean ready(UUID id) {
    primary();
    return !closing
        && connections.get(id).isPresent()
        && !attempts.containsKey(id)
        && !gate.protectedPlayer(id)
        && !coordinator.busy(id);
  }

  public int pending() {
    primary();
    return attempts.size();
  }

  public void beginShutdown() {
    primary();
    closing = true;
    coordinator.stopIngress();
    for (ConnectionRegistry.Connection<H> current : connections.all())
      requestReturn(current.player);
    // Offline originals are left durable and revoked to pending where a lease still exists.
    for (UUID id : coordinator.ownedPlayers())
      if (!connections.get(id).isPresent()) requestReturn(id);
  }

  public boolean busy() {
    primary();
    for (UUID id : coordinator.ownedPlayers()) if (coordinator.busy(id)) return true;
    return false;
  }
}

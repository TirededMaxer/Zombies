package io.github.tirededmaxer.zombies.persistence;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;
import java.util.concurrent.*;

/** Main-thread asset gate. File operations and save verification run on one serial IO executor. */
public final class RestoreCoordinator {
  public interface Backend {
    Optional<RestoreRecord> load(UUID player) throws Exception;

    RestoreRecord save(RestoreRecord record) throws Exception;
  }

  public interface Platform {
    boolean connected(UUID player, long connectionGeneration);

    void protect(UUID player, boolean locked);

    PlayerSnapshot capture(UUID player, UUID restoreId) throws Exception;

    void enterArena(UUID player, UUID matchId) throws Exception;

    boolean canResume(UUID player, UUID matchId);

    void rebindDead(UUID player, UUID matchId) throws Exception;

    void applyOriginal(UUID player, PlayerSnapshot original) throws Exception;

    /** Saves on main thread and returns an immutable proof operation with no Bukkit handles. */
    Callable<Boolean> saveVerification(UUID player, PlayerSnapshot original) throws Exception;

    /**
     * Optional pure resource cleanup after the original is durably released, never asset replay.
     */
    default void originalReleased(UUID player, UUID restoreId) {}

    /** Clears only nondurable capture resources after the repository proves there is no record. */
    default void noOriginalRecord(UUID player) {}
  }

  public enum Outcome {
    ENTERED,
    REBOUND_DEAD,
    RESTORED,
    NO_RECORD,
    PENDING_OFFLINE,
    RETURN_PENDING_DURABLE,
    BUSY,
    FAILED
  }

  public interface Completion {
    void complete(Outcome outcome, Throwable error);
  }

  /** Normal asynchronous cleanup has not finished; keep originals protected and retry. */
  public static final class PendingCleanup extends RuntimeException {
    public PendingCleanup(String message) {
      super(message);
    }
  }

  private static final class Lease {
    final UUID player;
    final long connection;
    RestoreRecord record;
    boolean busy, locked, wantsRestore;
    Completion completion;

    Lease(UUID p, long c, Completion completion) {
      player = p;
      connection = c;
      this.completion = completion;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Backend backend;
  private final Platform platform;
  private final Executor io, main;
  private final Map<UUID, Lease> leases = new HashMap<>();
  private boolean accepting = true;

  public RestoreCoordinator(
      Backend backend, Platform platform, Executor serialIo, Executor mainDispatcher) {
    this.backend = Objects.requireNonNull(backend);
    this.platform = Objects.requireNonNull(platform);
    io = Objects.requireNonNull(serialIo);
    main = Objects.requireNonNull(mainDispatcher);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Restore state must run on owner thread");
  }

  public boolean protectedPlayer(UUID player) {
    primary();
    Lease l = leases.get(player);
    return l != null && l.locked;
  }

  public boolean busy(UUID player) {
    primary();
    Lease l = leases.get(player);
    return l != null && l.busy;
  }

  public Set<UUID> ownedPlayers() {
    primary();
    return Collections.unmodifiableSet(new HashSet<>(leases.keySet()));
  }

  private Lease acquire(UUID player, long connection, Completion completion) {
    primary();
    Objects.requireNonNull(completion);
    Lease previous = leases.get(player);
    if (previous != null && previous.busy) {
      completion.complete(Outcome.BUSY, null);
      return null;
    }
    Lease lease = new Lease(player, connection, completion);
    leases.put(player, lease);
    lease.locked = true;
    platform.protect(player, true);
    return lease;
  }

  public void enter(UUID player, long connection, UUID match, Completion completion) {
    primary();
    if (!accepting) {
      completion.complete(Outcome.FAILED, new IllegalStateException("Ingress stopped"));
      return;
    }
    Lease lease = acquire(player, connection, completion);
    if (lease == null) return;
    work(
        lease,
        () -> backend.load(player),
        old -> {
          if (old.isPresent() && old.get().stage != RestoreRecord.Stage.RELEASED) {
            lease.record = old.get();
            restore(lease);
            return;
          }
          if (!online(lease)) {
            finish(lease, Outcome.PENDING_OFFLINE, null, false);
            return;
          }
          try {
            PlayerSnapshot snapshot = platform.capture(player, UUID.randomUUID());
            RestoreRecord initial = PlayerRestoreStore.newIngress(player, match, snapshot, old);
            persist(
                lease,
                initial,
                durable -> {
                  if (lease.wantsRestore || !online(lease)) {
                    restore(lease);
                    return;
                  }
                  try {
                    platform.enterArena(player, match);
                    persist(
                        lease,
                        durable.advance(RestoreRecord.Stage.ARENA_BOUND),
                        bound -> {
                          if (lease.wantsRestore || !online(lease)) restore(lease);
                          else finish(lease, Outcome.ENTERED, null, true);
                        });
                  } catch (Exception error) {
                    failure(lease, error);
                  }
                });
          } catch (Exception error) {
            failure(lease, error);
          }
        });
  }

  /** Always inspect disk first. A released record must never overwrite later legitimate items. */
  public void recover(
      UUID player, long connection, boolean requestedSameMatch, Completion completion) {
    Lease lease = acquire(player, connection, completion);
    if (lease == null) return;
    work(
        lease,
        () -> backend.load(player),
        stored -> {
          lease.record = stored.orElse(null);
          if (!stored.isPresent() || stored.get().stage == RestoreRecord.Stage.RELEASED) {
            if (!stored.isPresent()) platform.noOriginalRecord(player);
            finish(lease, Outcome.NO_RECORD, null, true);
            return;
          }
          lease.record = stored.get();
          if (lease.record.stage == RestoreRecord.Stage.RESTORED_DURABLE) {
            releaseCompleted(lease);
            return;
          }
          if (requestedSameMatch
              && !lease.wantsRestore
              && lease.record.stage == RestoreRecord.Stage.ARENA_BOUND
              && lease.record.rejoinEligible
              && online(lease)
              && platform.canResume(player, lease.record.matchId)) {
            try {
              platform.rebindDead(player, lease.record.matchId);
              finish(lease, Outcome.REBOUND_DEAD, null, true);
            } catch (Exception error) {
              failure(lease, error);
            }
          } else restore(lease);
        });
  }

  /** An in-flight ingress is canceled before binding; an in-flight apply retains its lock. */
  public void requestReturn(UUID player, long connection, Completion completion) {
    primary();
    Lease current = leases.get(player);
    if (current != null && current.busy) {
      current.wantsRestore = true;
      completion.complete(Outcome.BUSY, null);
      return;
    }
    recover(player, connection, false, completion);
  }

  private boolean online(Lease lease) {
    return platform.connected(lease.player, lease.connection);
  }

  private void restore(Lease lease) {
    if (lease.record == null) {
      failure(lease, new IllegalStateException("No durable original"));
      return;
    }
    if (lease.record.stage == RestoreRecord.Stage.RESTORED_DURABLE) {
      releaseCompleted(lease);
      return;
    }
    persist(
        lease,
        lease.record.pending(),
        pending -> {
          if (!online(lease)) {
            finish(
                lease,
                lease.connection == 0 ? Outcome.RETURN_PENDING_DURABLE : Outcome.PENDING_OFFLINE,
                null,
                false);
            return;
          }
          try {
            try {
              platform.applyOriginal(lease.player, pending.original);
            } catch (PendingCleanup pendingCleanup) {
              finish(lease, Outcome.BUSY, null, false);
              return;
            }
            persist(
                lease,
                pending.advance(RestoreRecord.Stage.RESTORE_APPLIED),
                applied -> {
                  if (!online(lease)) {
                    finish(lease, Outcome.PENDING_OFFLINE, null, false);
                    return;
                  }
                  try {
                    Callable<Boolean> verify =
                        platform.saveVerification(lease.player, applied.original);
                    work(
                        lease,
                        verify,
                        success -> {
                          if (!success) {
                            failure(
                                lease, new IllegalStateException("Playerdata verification failed"));
                            return;
                          }
                          if (!online(lease)) {
                            finish(lease, Outcome.PENDING_OFFLINE, null, false);
                            return;
                          }
                          persist(
                              lease,
                              applied.advance(RestoreRecord.Stage.PLAYERDATA_SAVED),
                              saved -> {
                                if (!online(lease)) {
                                  finish(lease, Outcome.PENDING_OFFLINE, null, false);
                                  return;
                                }
                                persist(
                                    lease,
                                    saved.advance(RestoreRecord.Stage.RESTORED_DURABLE),
                                    restored ->
                                        persist(
                                            lease,
                                            restored.advance(RestoreRecord.Stage.RELEASED),
                                            released ->
                                                finish(lease, Outcome.RESTORED, null, true)));
                              });
                        });
                  } catch (Exception error) {
                    failure(lease, error);
                  }
                });
          } catch (Exception error) {
            failure(lease, error);
          }
        });
  }

  /** The completed durable commit is authoritative; never rewind subsequently acquired assets. */
  private void releaseCompleted(Lease lease) {
    persist(
        lease,
        lease.record.advance(RestoreRecord.Stage.RELEASED),
        released -> finish(lease, Outcome.RESTORED, null, true));
  }

  private interface Accept<T> {
    void accept(T result);
  }

  private void persist(Lease lease, RestoreRecord record, Accept<RestoreRecord> completion) {
    work(
        lease,
        () -> backend.save(record),
        stored -> {
          lease.record = stored;
          completion.accept(stored);
        });
  }

  private <T> void work(Lease lease, Callable<T> operation, Accept<T> completion) {
    primary();
    lease.busy = true;
    try {
      io.execute(
          () -> {
            T value = null;
            Throwable error = null;
            try {
              value = operation.call();
            } catch (Exception e) {
              error = e;
            }
            final T result = value;
            final Throwable problem = error;
            main.execute(
                () -> {
                  primary();
                  if (leases.get(lease.player) != lease) return;
                  lease.busy = false;
                  if (problem != null) {
                    failure(lease, problem);
                    return;
                  }
                  try {
                    completion.accept(result);
                  } catch (Exception e) {
                    failure(lease, e);
                  }
                });
          });
    } catch (RejectedExecutionException error) {
      failure(lease, error);
    }
  }

  private void failure(Lease lease, Throwable error) {
    finish(lease, Outcome.FAILED, error, false);
  }

  private void finish(Lease lease, Outcome outcome, Throwable error, boolean unlock) {
    primary();
    lease.busy = false;
    if (lease.record != null && lease.record.stage == RestoreRecord.Stage.RELEASED) {
      try {
        platform.originalReleased(lease.player, lease.record.restoreId);
      } catch (RuntimeException cleanupFailure) {
        if (error == null) error = cleanupFailure;
        else error.addSuppressed(cleanupFailure);
      }
    }
    if (unlock && !online(lease)) {
      // An offline request can confirm a completed durable return without unlocking a connection.
      if (lease.connection == 0 && (outcome == Outcome.RESTORED || outcome == Outcome.NO_RECORD))
        leases.remove(lease.player, lease);
      else outcome = Outcome.PENDING_OFFLINE;
      unlock = false;
    }
    if (unlock) {
      lease.locked = false;
      platform.protect(lease.player, false);
      if (outcome == Outcome.RESTORED || outcome == Outcome.NO_RECORD) leases.remove(lease.player);
    }
    Completion completed = lease.completion;
    lease.completion = (o, e) -> {};
    completed.complete(outcome, error);
  }

  public void stopIngress() {
    primary();
    accepting = false;
  }
}

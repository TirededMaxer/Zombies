package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Real coordinator/repository/supervisor, controlled connection handles and IO scheduling. */
public class RecoveryLifecycleTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();
  private final UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001"),
      match = UUID.randomUUID();

  private PlayerSnapshot original() {
    PlayerSnapshot.Builder b = new PlayerSnapshot.Builder();
    b.restoreId = UUID.randomUUID();
    b.hp = 20;
    b.maxHp = 20;
    b.food = 20;
    b.walkSpeed = .2;
    b.flySpeed = .1;
    b.gamemode = PlayerSnapshot.GameMode.SURVIVAL;
    b.attributes = new BinarySnapshot(new byte[] {10, 1});
    b.scoreboard = new JsonObject();
    b.location = new PlayerSnapshot.Pose(UUID.randomUUID(), "outside", new Vec3(0, 64, 0), 0, 0);
    return b.build();
  }

  private static final class Handle {
    String assets = "external";
  }

  private static final class Queue implements Executor {
    final Deque<Runnable> jobs = new ArrayDeque<>();

    public void execute(Runnable task) {
      jobs.add(task);
    }

    void one() {
      jobs.remove().run();
    }
  }

  private final class Harness {
    final Queue io = new Queue(), main = new Queue();
    final ConnectionRegistry<Handle> connections = new ConnectionRegistry<>();
    final PlayerAssetGate gate = new PlayerAssetGate();
    final PlayerRestoreStore store;
    final RestoreCoordinator coordinator;
    final RecoverySupervisor<Handle> supervisor;
    final List<RestoreCoordinator.Outcome> outcomes = new ArrayList<>();
    boolean verify = true, resume = true, failReads;
    int captures, applies, rebinds, reads, released;
    Handle handle = new Handle();

    Harness() throws Exception {
      store = new PlayerRestoreStore(temp.newFolder().toPath());
      RestoreCoordinator.Platform platform =
          new RestoreCoordinator.Platform() {
            public boolean connected(UUID p, long generation) {
              return connections.matches(p, generation);
            }

            public void protect(UUID p, boolean value) {
              gate.protect(p, value);
            }

            public PlayerSnapshot capture(UUID p, UUID restoreId) {
              captures++;
              JsonObject json = original().toJson();
              json.addProperty("restoreId", restoreId.toString());
              return PlayerSnapshot.fromJson(json);
            }

            public void enterArena(UUID p, UUID m) {
              handle(p).assets = "arena";
            }

            public boolean canResume(UUID p, UUID m) {
              return resume;
            }

            public void rebindDead(UUID p, UUID m) {
              rebinds++;
              handle(p).assets = "dead";
            }

            public void applyOriginal(UUID p, PlayerSnapshot state) {
              assertTrue(gate.protectedPlayer(p));
              applies++;
              handle(p).assets = "external";
            }

            public Callable<Boolean> saveVerification(UUID p, PlayerSnapshot state) {
              return () -> verify;
            }

            public void originalReleased(UUID p, UUID restoreId) {
              released++;
            }
          };
      RestoreCoordinator.Backend backend =
          new RestoreCoordinator.Backend() {
            public Optional<RestoreRecord> load(UUID p) throws Exception {
              reads++;
              if (failReads) throw new IOException("filesystem unavailable");
              return store.load(p);
            }

            public RestoreRecord save(RestoreRecord record) throws Exception {
              return store.save(record);
            }
          };
      coordinator = new RestoreCoordinator(backend, platform, io, main);
      supervisor =
          new RecoverySupervisor<>(
              connections, gate, coordinator, (p, g, outcome, error) -> outcomes.add(outcome));
    }

    Handle handle(UUID p) {
      return connections.get(p).get().handle;
    }

    void pair() {
      io.one();
      main.one();
    }

    void flush() {
      int guard = 0;
      while (!io.jobs.isEmpty() || !main.jobs.isEmpty()) {
        if (++guard > 100) throw new AssertionError("completion cycle");
        if (!io.jobs.isEmpty()) io.one();
        if (!main.jobs.isEmpty()) main.one();
      }
    }

    void join() {
      supervisor.joined(id, handle);
      flush();
    }

    void enter() {
      join();
      supervisor.enter(id, match, (o, e) -> {});
      flush();
    }
  }

  @Test
  public void joinProtectsBeforeReadAndNoRecordDoesNotOverwriteExternalAssets() throws Exception {
    Harness h = new Harness();
    h.supervisor.joined(id, h.handle);
    assertTrue(h.gate.blocked(id));
    assertFalse(h.supervisor.ready(id));
    assertEquals(0, h.reads);
    h.flush();
    assertTrue(h.supervisor.ready(id));
    assertFalse(h.gate.blocked(id));
    assertEquals("external", h.handle.assets);
    assertEquals(0, h.captures);
    assertEquals(0, h.applies);
  }

  @Test
  public void ingressIsReadyOnlyAfterBoundDurableAndLogoutRejoinUsesSameOriginal()
      throws Exception {
    Harness h = new Harness();
    h.enter();
    RestoreRecord before = h.store.load(id).get();
    assertEquals(RestoreRecord.Stage.ARENA_BOUND, before.stage);
    assertEquals("arena", h.handle.assets);
    assertTrue(h.supervisor.disconnected(id, h.handle, true));
    assertEquals(RestoreRecord.Stage.ARENA_BOUND, h.store.load(id).get().stage);
    Handle next = new Handle();
    long oldGeneration = 1;
    h.supervisor.joined(id, next);
    h.flush();
    assertFalse(h.connections.matches(id, oldGeneration));
    assertEquals(1, h.captures);
    assertEquals(1, h.rebinds);
    assertEquals(0, h.applies);
    assertEquals("dead", next.assets);
    assertEquals(before.restoreId, h.store.load(id).get().restoreId);
  }

  @Test
  public void permanentDisconnectRevokesRejoinAndNextJoinRestoresInstead() throws Exception {
    Harness h = new Harness();
    h.enter();
    h.supervisor.disconnected(id, h.handle, false);
    h.flush();
    assertEquals(RestoreRecord.Stage.RESTORE_PENDING, h.store.load(id).get().stage);
    Handle next = new Handle();
    next.assets = "persisted-arena";
    h.supervisor.joined(id, next);
    h.flush();
    assertEquals(0, h.rebinds);
    assertEquals(1, h.applies);
    assertEquals("external", next.assets);
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(id).get().stage);
    assertFalse(h.gate.blocked(id));
  }

  @Test
  public void readFailureKeepsLockAndRetriesAtTwentyServiceTicks() throws Exception {
    Harness h = new Harness();
    h.failReads = true;
    h.supervisor.joined(id, h.handle);
    h.flush();
    assertTrue(h.gate.blocked(id));
    assertEquals(1, h.reads);
    h.failReads = false;
    h.supervisor.tick(19);
    assertTrue(h.io.jobs.isEmpty());
    h.supervisor.tick(20);
    h.flush();
    assertEquals(2, h.reads);
    assertTrue(h.supervisor.ready(id));
  }

  @Test
  public void permanentReturnWhileRejoinReadIsPendingCannotRebindDead() throws Exception {
    Harness h = new Harness();
    h.enter();
    h.supervisor.disconnected(id, h.handle, true);
    Handle next = new Handle();
    h.supervisor.joined(id, next);
    h.supervisor.requestReturn(id);
    h.flush();
    assertEquals(0, h.rebinds);
    assertEquals("external", next.assets);
    // BUSY return acknowledgement schedules the same task; final callback still completes it.
    h.supervisor.tick(20);
    h.flush();
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(id).get().stage);
  }

  @Test
  public void oldProofCompletionCannotUnlockNewConnectionAndNewJoinRecoversAppliedState()
      throws Exception {
    Harness h = new Harness();
    h.enter();
    h.supervisor.requestReturn(id);
    h.pair();
    h.pair();
    h.pair();
    h.io.one(); // file proof done; main acknowledgement still queued
    h.supervisor.disconnected(id, h.handle, false);
    Handle next = new Handle();
    next.assets = "arena-from-old-file";
    h.supervisor.joined(id, next);
    h.main.one();
    assertTrue(h.gate.blocked(id));
    assertEquals("arena-from-old-file", next.assets);
    assertEquals(RestoreRecord.Stage.RESTORE_APPLIED, h.store.load(id).get().stage);
    h.supervisor.tick(20);
    h.flush();
    assertEquals("external", next.assets);
    assertFalse(h.gate.blocked(id));
  }

  @Test
  public void lateReleasedAcknowledgementNeverUnlocksOrReplaysIntoNewGeneration() throws Exception {
    Harness h = new Harness();
    h.enter();
    h.supervisor.requestReturn(id);
    for (int i = 0; i < 6; i++) h.pair();
    h.io.one();
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(id).get().stage);
    h.supervisor.disconnected(id, h.handle, false);
    Handle next = new Handle();
    next.assets = "legitimate-after-release";
    h.supervisor.joined(id, next);
    h.main.one();
    assertTrue(h.gate.blocked(id));
    h.supervisor.tick(20);
    h.flush();
    assertEquals("legitimate-after-release", next.assets);
    assertEquals(1, h.applies);
    assertFalse(h.gate.blocked(id));
  }

  @Test
  public void shutdownForcesReturnAndRejectsNewIngressWithoutLosingOriginal() throws Exception {
    Harness h = new Harness();
    h.enter();
    UUID originalId = h.store.load(id).get().restoreId;
    h.supervisor.beginShutdown();
    h.flush();
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(id).get().stage);
    assertEquals(originalId, h.store.load(id).get().restoreId);
    assertEquals("external", h.handle.assets);
    assertFalse(h.supervisor.busy());
    List<RestoreCoordinator.Outcome> rejected = new ArrayList<>();
    h.supervisor.enter(id, UUID.randomUUID(), (o, e) -> rejected.add(o));
    assertEquals(Arrays.asList(RestoreCoordinator.Outcome.BUSY), rejected);
    assertEquals(1, h.captures);
  }

  @Test
  public void connectionIdentityRejectsOldQuitAndSnapshotsAreDetached() {
    ConnectionRegistry<Handle> registry = new ConnectionRegistry<>();
    Handle old = new Handle(), next = new Handle();
    long first = registry.attach(id, old).generation;
    List<ConnectionRegistry.Connection<Handle>> snapshot = registry.all();
    long second = registry.attach(id, next).generation;
    assertTrue(second > first);
    assertFalse(registry.detach(id, old));
    assertTrue(registry.matches(id, second));
    assertSame(old, snapshot.get(0).handle);
    assertTrue(registry.detach(id, next));
  }

  @Test
  public void dispatcherRunsFollowingCompletionAfterFailureAndDropsClosedWorkerCallbacks()
      throws Exception {
    List<Throwable> failures = new ArrayList<>();
    MainThreadDispatcher dispatcher = new MainThreadDispatcher(failures::add);
    int[] executed = {0};
    dispatcher.execute(
        () -> {
          throw new IllegalStateException("bad projection");
        });
    dispatcher.execute(() -> executed[0]++);
    assertEquals(2, dispatcher.drain(10));
    assertEquals(1, executed[0]);
    assertEquals(1, failures.size());
    ExecutorService worker = Executors.newSingleThreadExecutor();
    try {
      worker.submit(() -> dispatcher.execute(() -> executed[0]++)).get();
      dispatcher.close();
      worker.submit(() -> dispatcher.execute(() -> executed[0]++)).get();
    } finally {
      worker.shutdownNow();
    }
    assertEquals(0, dispatcher.pending());
    assertEquals(0, dispatcher.drain(10));
    assertEquals(1, executed[0]);
  }

  @Test
  public void writerFileLeasePreventsConcurrentPluginInstanceCASAndWrite() throws Exception {
    Path directory = temp.newFolder().toPath();
    PlayerRestoreStore store = new PlayerRestoreStore(directory);
    RestoreRecord record = new RestoreRecord(id, match, original());
    try (FileChannel channel =
            FileChannel.open(
                directory.resolve(id + ".writer.lock"),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE);
        FileLock lock = channel.lock()) {
      try {
        store.save(record);
        fail();
      } catch (IOException expected) {
        assertTrue(expected.getMessage().contains("writer"));
      }
      assertFalse(store.load(id).isPresent());
    }
    RestoreRecord saved = store.save(record);
    assertEquals(1, saved.storageRevision);
    try {
      store.save(record);
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("revision"));
    }
    assertEquals(saved.original.sha256(), store.load(id).get().original.sha256());
  }
}

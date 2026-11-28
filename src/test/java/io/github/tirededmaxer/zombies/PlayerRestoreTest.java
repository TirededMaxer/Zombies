package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.persistence.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class PlayerRestoreTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  private final UUID player = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private final UUID match = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private PlayerSnapshot original(UUID restore) {
    PlayerSnapshot.Builder b = new PlayerSnapshot.Builder();
    b.restoreId = restore;
    b.hp = 18;
    b.maxHp = 30;
    b.food = 17;
    b.saturation = 3;
    b.exp = .75;
    b.level = 25;
    b.totalExp = 1234;
    b.gamemode = PlayerSnapshot.GameMode.CREATIVE;
    b.allowFlight = true;
    b.flying = true;
    b.flySpeed = .2;
    b.walkSpeed = .25;
    b.absorption = 4;
    b.fireTicks = -20;
    b.heldSlot = 8;
    b.location =
        new PlayerSnapshot.Pose(
            UUID.fromString("00000000-0000-0000-0000-000000000003"),
            "external",
            new Vec3(-.2, 64.5, 8),
            361,
            3);
    b.attributes = new BinarySnapshot(new byte[] {10, 1, 2, 3});
    b.scoreboard = new JsonObject();
    b.scoreboard.addProperty("runtimeHandleId", "original-board");
    b.potions.add(new PlayerSnapshot.Potion(21, 600, 1, true, false));
    b.inventory.set(
        8,
        new ItemSnapshot(
            "DIAMOND_SWORD", 276, 0, 1, 73, new BinarySnapshot(new byte[] {10, 9, 8, 7})));
    b.inventory.set(
        35,
        new ItemSnapshot(
            "WRITTEN_BOOK", 387, 0, 1, 0, new BinarySnapshot(new byte[] {10, 3, 2, 1})));
    b.armor.set(
        0, new ItemSnapshot("DIAMOND_BOOTS", 313, 0, 1, 0, new BinarySnapshot(new byte[] {10, 3})));
    return b.build();
  }

  static final class QueueExecutor implements Executor {
    final Deque<Runnable> jobs = new ArrayDeque<>();

    @Override
    public void execute(Runnable r) {
      jobs.add(r);
    }

    void one() {
      jobs.remove().run();
    }
  }

  final class Platform implements RestoreCoordinator.Platform {
    long connection = 1;
    boolean connected = true, protectedNow, verify = true, resume;
    int capture, arena, apply, save, rebind;
    String assets = "original";
    PlayerSnapshot restored;

    @Override
    public boolean connected(UUID p, long gen) {
      return connected && gen == connection;
    }

    @Override
    public void protect(UUID p, boolean lock) {
      protectedNow = lock;
    }

    @Override
    public PlayerSnapshot capture(UUID p, UUID id) {
      assertTrue(protectedNow);
      capture++;
      return original(id);
    }

    @Override
    public void enterArena(UUID p, UUID m) {
      assertTrue(protectedNow);
      arena++;
      assets = "arena";
    }

    @Override
    public boolean canResume(UUID p, UUID m) {
      return resume && match.equals(m);
    }

    @Override
    public void rebindDead(UUID p, UUID m) {
      assertTrue(protectedNow);
      rebind++;
      assets = "dead-tools";
    }

    @Override
    public void applyOriginal(UUID p, PlayerSnapshot o) {
      assertTrue(protectedNow);
      apply++;
      restored = o;
      assets = "original";
    }

    @Override
    public Callable<Boolean> saveVerification(UUID p, PlayerSnapshot o) {
      assertTrue(protectedNow);
      save++;
      return () -> verify;
    }
  }

  final class Harness {
    final PlayerRestoreStore store;
    final QueueExecutor io = new QueueExecutor(), main = new QueueExecutor();
    final Platform platform = new Platform();
    final RestoreCoordinator coordinator;
    final List<RestoreCoordinator.Outcome> outcomes = new ArrayList<>();
    final List<Throwable> errors = new ArrayList<>();
    final RestoreCoordinator.Completion complete =
        (o, e) -> {
          outcomes.add(o);
          if (e != null) errors.add(e);
        };

    Harness() throws IOException {
      this(null);
    }

    Harness(RestoreCoordinator.Backend override) throws IOException {
      store = new PlayerRestoreStore(temporary.newFolder().toPath());
      coordinator = new RestoreCoordinator(override == null ? store : override, platform, io, main);
    }

    void pair() {
      io.one();
      main.one();
    }

    void flush() {
      int n = 0;
      while (!io.jobs.isEmpty() || !main.jobs.isEmpty()) {
        if (!io.jobs.isEmpty()) io.one();
        if (!main.jobs.isEmpty()) main.one();
        assertTrue(++n < 100);
      }
    }

    void enter() {
      coordinator.enter(player, 1, match, complete);
      flush();
    }
  }

  @Test
  public void snapshotRoundTripPreservesSlotsAttributesAndOpaqueBytesWithoutAliases() {
    PlayerSnapshot s = original(UUID.randomUUID());
    JsonObject json = s.toJson();
    PlayerSnapshot copy = PlayerSnapshot.fromJson(json);
    assertEquals(s.sha256(), copy.sha256());
    assertEquals(36, copy.inventory.size());
    assertEquals(4, copy.armor.size());
    assertNull(copy.inventory.get(0));
    assertEquals("WRITTEN_BOOK", copy.inventory.get(35).materialName);
    assertEquals(73, copy.inventory.get(8).damage);
    assertEquals(30, copy.maxHp, 0);
    assertEquals(600, copy.potions.get(0).duration);
    assertEquals(-20, copy.fireTicks);
    assertEquals(1, copy.location.yaw, 0);
    byte[] bytes = copy.attributes.bytes();
    bytes[0] = 99;
    json.getAsJsonArray("inventory").set(35, JsonNull.INSTANCE);
    copy.scoreboard().addProperty("runtimeHandleId", "changed");
    assertEquals(s.sha256(), copy.sha256());
    assertEquals(10, copy.attributes.bytes()[0]);
  }

  @Test
  public void corruptHashFractionalIntegerMissingSlotAndFutureFieldsFailClosed() {
    JsonObject valid = original(UUID.randomUUID()).toJson();
    for (int variant = 0; variant < 5; variant++) {
      JsonObject bad = valid.deepCopy();
      if (variant == 0)
        bad.getAsJsonObject("attributes")
            .addProperty("sha256", String.join("", Collections.nCopies(64, "0")));
      if (variant == 1) bad.addProperty("level", 25.5);
      if (variant == 2) bad.getAsJsonArray("inventory").remove(0);
      if (variant == 3) bad.addProperty("futureAssetField", true);
      if (variant == 4) bad.addProperty("allowFlight", "true");
      try {
        PlayerSnapshot.fromJson(bad);
        fail("accepted corrupted snapshot " + variant);
      } catch (IllegalArgumentException expected) {
      }
    }
  }

  @Test
  public void originalIsDurableBeforeAnyArenaMutationAndBoundBeforeUnlock() throws Exception {
    Harness h = new Harness();
    h.coordinator.enter(player, 1, match, h.complete);
    assertTrue(h.platform.protectedNow);
    assertEquals(0, h.platform.capture);
    assertEquals(0, h.platform.arena);
    h.pair(); // load, then protected capture; write still queued
    assertEquals(1, h.platform.capture);
    assertEquals(0, h.platform.arena);
    assertFalse(h.store.load(player).isPresent());
    h.io.one(); // full snapshot durable, callback not yet delivered
    assertEquals(RestoreRecord.Stage.SNAPSHOT_DURABLE, h.store.load(player).get().stage);
    assertEquals(0, h.platform.arena);
    h.main.one();
    assertEquals(1, h.platform.arena);
    assertTrue(h.platform.protectedNow);
    h.pair();
    assertEquals(RestoreRecord.Stage.ARENA_BOUND, h.store.load(player).get().stage);
    assertFalse(h.platform.protectedNow);
    assertEquals(Arrays.asList(RestoreCoordinator.Outcome.ENTERED), h.outcomes);
  }

  @Test
  public void failedSnapshotWriteCannotChangeOriginalInventoryOrUnlock() throws Exception {
    RestoreCoordinator.Backend failed =
        new RestoreCoordinator.Backend() {
          @Override
          public Optional<RestoreRecord> load(UUID id) {
            return Optional.empty();
          }

          @Override
          public RestoreRecord save(RestoreRecord r) throws IOException {
            throw new IOException("disk-full");
          }
        };
    Harness h = new Harness(failed);
    h.enter();
    assertEquals(0, h.platform.arena);
    assertEquals("original", h.platform.assets);
    assertTrue(h.coordinator.protectedPlayer(player));
    assertEquals(Arrays.asList(RestoreCoordinator.Outcome.FAILED), h.outcomes);
    assertEquals(1, h.errors.size());
  }

  @Test
  public void verifiedPlayerdataPrecedesReleaseAndLaterNewItemsAreNotOverwritten()
      throws Exception {
    Harness h = new Harness();
    h.enter();
    h.coordinator.requestReturn(player, 1, h.complete);
    h.pair();
    h.pair(); // load + pending -> apply original
    assertEquals(1, h.platform.apply);
    assertTrue(h.platform.protectedNow);
    assertEquals(0, h.platform.save);
    h.pair(); // applied durable, save invoked, verify pending
    assertEquals(RestoreRecord.Stage.RESTORE_APPLIED, h.store.load(player).get().stage);
    assertTrue(h.platform.protectedNow);
    assertEquals(1, h.platform.save);
    h.flush();
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
    assertFalse(h.platform.protectedNow);
    h.platform.assets = "new-legitimate-items";
    h.coordinator.recover(player, 1, false, h.complete);
    h.flush();
    assertEquals(1, h.platform.apply);
    assertEquals("new-legitimate-items", h.platform.assets);
    assertEquals(RestoreCoordinator.Outcome.NO_RECORD, h.outcomes.get(h.outcomes.size() - 1));
  }

  @Test
  public void playerdataFailureRetainsProtectionAndRestartReplaysSameOriginal() throws Exception {
    Harness h = new Harness();
    h.enter();
    String hash = h.store.load(player).get().original.sha256();
    h.platform.verify = false;
    h.coordinator.requestReturn(player, 1, h.complete);
    h.flush();
    assertTrue(h.platform.protectedNow);
    assertEquals(RestoreRecord.Stage.RESTORE_APPLIED, h.store.load(player).get().stage);
    h.platform.verify = true;
    RestoreCoordinator restarted = new RestoreCoordinator(h.store, h.platform, h.io, h.main);
    restarted.recover(player, 1, false, h.complete);
    h.flush();
    assertEquals(2, h.platform.apply);
    assertEquals(hash, h.platform.restored.sha256());
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
  }

  @Test
  public void sameMatchReconnectPreservesOriginalAndUsesDeadRebindWithoutCapture()
      throws Exception {
    Harness h = new Harness();
    h.enter();
    RestoreRecord before = h.store.load(player).get();
    h.platform.connection = 2;
    h.platform.resume = true;
    h.coordinator.recover(player, 2, true, h.complete);
    h.flush();
    assertEquals(1, h.platform.rebind);
    assertEquals(0, h.platform.apply);
    assertEquals(1, h.platform.capture);
    assertEquals("dead-tools", h.platform.assets);
    RestoreRecord after = h.store.load(player).get();
    assertEquals(before.restoreId, after.restoreId);
    assertEquals(before.original.sha256(), after.original.sha256());
    assertEquals(RestoreRecord.Stage.ARENA_BOUND, after.stage);
  }

  @Test
  public void disconnectDuringSnapshotAckCannotApplyArenaToNextConnection() throws Exception {
    Harness h = new Harness();
    h.coordinator.enter(player, 1, match, h.complete);
    h.pair();
    h.io.one();
    h.platform.connected = false;
    h.main.one();
    h.flush();
    assertEquals(0, h.platform.arena);
    assertEquals(RestoreRecord.Stage.RESTORE_PENDING, h.store.load(player).get().stage);
    h.platform.connected = true;
    h.platform.connection = 2;
    h.platform.resume = true;
    h.coordinator.recover(player, 2, true, h.complete);
    h.flush();
    assertEquals(0, h.platform.rebind);
    assertEquals(1, h.platform.apply);
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
  }

  @Test
  public void leaveDuringIngressCancelsBindingButKeepsDurableRecovery() throws Exception {
    Harness h = new Harness();
    h.coordinator.enter(player, 1, match, h.complete);
    h.pair();
    h.coordinator.requestReturn(player, 1, h.complete);
    h.flush();
    assertEquals(0, h.platform.arena);
    assertEquals(1, h.platform.apply);
    assertFalse(h.platform.protectedNow);
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
  }

  @Test
  public void repositoryRejectsOriginalReplacementStaleWriterAndNewIngressBeforeRelease()
      throws Exception {
    PlayerRestoreStore store = new PlayerRestoreStore(temporary.newFolder().toPath());
    RestoreRecord initial = new RestoreRecord(player, match, original(UUID.randomUUID()));
    RestoreRecord durable = store.save(initial);
    store.save(durable.advance(RestoreRecord.Stage.ARENA_BOUND));
    try {
      store.save(durable.pending());
      fail();
    } catch (IOException expected) {
    }
    try {
      PlayerRestoreStore.newIngress(player, match, original(UUID.randomUUID()), store.load(player));
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(Arrays.asList(player), store.knownPlayers());
    assertEquals(initial.original.sha256(), store.load(player).get().original.sha256());
  }

  @Test
  public void pendingAndAppliedCrashesRestoreWholeSnapshotAtEveryDurableStage() throws Exception {
    for (RestoreRecord.Stage stage : RestoreRecord.Stage.values()) {
      Harness h = new Harness();
      RestoreRecord r = h.store.save(new RestoreRecord(player, match, original(UUID.randomUUID())));
      while (r.stage != stage)
        r = h.store.save(r.advance(RestoreRecord.Stage.values()[r.stage.ordinal() + 1]));
      h.platform.assets = "arena";
      h.coordinator.recover(player, 1, false, h.complete);
      h.flush();
      if (stage.ordinal() >= RestoreRecord.Stage.RESTORED_DURABLE.ordinal()) {
        assertEquals(0, h.platform.apply);
        assertEquals(0, h.platform.save);
        assertEquals("arena", h.platform.assets);
        assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
      } else {
        assertEquals(1, h.platform.apply);
        assertEquals("original", h.platform.assets);
        assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
      }
    }
  }

  @Test
  public void completedCommitReleaseFailureRetainsLockWithoutReapplyingOldAssets()
      throws Exception {
    Harness h = new Harness();
    RestoreRecord record =
        h.store.save(new RestoreRecord(player, match, original(UUID.randomUUID())));
    while (record.stage != RestoreRecord.Stage.RESTORED_DURABLE)
      record =
          h.store.save(record.advance(RestoreRecord.Stage.values()[record.stage.ordinal() + 1]));
    h.platform.assets = "later-legitimate-items";
    RestoreCoordinator.Backend failing =
        new RestoreCoordinator.Backend() {
          public Optional<RestoreRecord> load(UUID id) throws Exception {
            return h.store.load(id);
          }

          public RestoreRecord save(RestoreRecord candidate) throws Exception {
            throw new IOException("release write failed");
          }
        };
    RestoreCoordinator interrupted = new RestoreCoordinator(failing, h.platform, h.io, h.main);
    interrupted.recover(player, 1, false, h.complete);
    h.flush();
    assertTrue(h.platform.protectedNow);
    assertEquals(0, h.platform.apply);
    assertEquals(0, h.platform.save);
    assertEquals("later-legitimate-items", h.platform.assets);
    assertEquals(RestoreRecord.Stage.RESTORED_DURABLE, h.store.load(player).get().stage);
    h.coordinator.recover(player, 1, false, h.complete);
    h.flush();
    assertFalse(h.platform.protectedNow);
    assertEquals(RestoreRecord.Stage.RELEASED, h.store.load(player).get().stage);
    assertEquals("later-legitimate-items", h.platform.assets);
  }

  @Test
  public void completedDurableCommitCannotReturnToPendingOrReplaceOriginal() throws Exception {
    Harness h = new Harness();
    RestoreRecord record =
        h.store.save(new RestoreRecord(player, match, original(UUID.randomUUID())));
    while (record.stage != RestoreRecord.Stage.RESTORED_DURABLE)
      record =
          h.store.save(record.advance(RestoreRecord.Stage.values()[record.stage.ordinal() + 1]));
    try {
      record.pending();
      fail();
    } catch (IllegalArgumentException expected) {
    }
    try {
      PlayerRestoreStore.newIngress(
          player, match, original(UUID.randomUUID()), h.store.load(player));
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(RestoreRecord.Stage.RESTORED_DURABLE, h.store.load(player).get().stage);
  }
}

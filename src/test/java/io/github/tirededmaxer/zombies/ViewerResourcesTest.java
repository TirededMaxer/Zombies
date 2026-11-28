package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Actual packet writers with an acknowledging fixture, never a Minecraft world or connection. */
public class ViewerResourcesTest {
  private static final class Fixture implements LegacyViewerResources.Port {
    final UUID viewer = UUID.randomUUID(), world = UUID.randomUUID(), actor = UUID.randomUUID();
    final ClientChunkTracker chunks;
    final ClientChunkTracker.Ticket ticket;
    final LegacyViewerResources resources;
    final AtomicInteger ids = new AtomicInteger(50);
    final List<Packet<?>> packets = new ArrayList<>();
    final List<String> receipts = new ArrayList<>(), sequence = new ArrayList<>();
    int calls, denyAt = -1;
    boolean allowed = true, cancelFault;

    Fixture() throws Exception {
      LegacyViewerResources[] holder = new LegacyViewerResources[1];
      chunks =
          new ClientChunkTracker(
              (ticket, batch) -> {
                if (holder[0] != null) holder[0].chunkChanged(ticket, batch);
              });
      ticket = chunks.open(ClientChunkTrackerTest.frame(viewer, world, 1));
      resources =
          new LegacyViewerResources(ticket, chunks, this, "zregistry", ids::getAndIncrement);
      holder[0] = resources;
    }

    void loaded() throws Exception {
      chunks.observed(
          ticket,
          new NativeChunkPackets().snapshot(ClientChunkTrackerTest.single(0, 0, true, 1, 10496)));
    }

    LegacyViewerResources.Key key(long generation, String role) {
      return new LegacyViewerResources.Key(actor, generation, role);
    }

    @Override
    public boolean current(ClientChunkTracker.Ticket ticket) {
      return allowed;
    }

    @Override
    public boolean send(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
      assertSame(this.ticket, ticket);
      if (++calls == denyAt) return false;
      PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
      try {
        packet.b(data);
        byte[] bytes = new byte[data.readableBytes()];
        data.readBytes(bytes);
        packets.add(packet);
        receipts.add(
            packet.getClass().getSimpleName() + ":" + Base64.getEncoder().encodeToString(bytes));
        sequence.add(packet.getClass().getSimpleName());
        return true;
      } catch (Exception e) {
        throw new AssertionError(e);
      } finally {
        data.release();
      }
    }

    @Override
    public void cancelTasks(ClientChunkTracker.Ticket ticket, LegacyViewerResources.Key key) {
      sequence.add("cancel:" + key.role);
      if (cancelFault) throw new IllegalStateException("cancel fault");
    }
  }

  static LegacyViewerResources.LivingView view(String text, double x, String interaction) {
    return new LegacyViewerResources.LivingView(
        LegacyPacketFactory.Role.ARMOR_STAND,
        new Vec3(x, 66, 1.25),
        45,
        0,
        90,
        LegacyPacketFactory.hologram(text),
        Arrays.asList(null, null, null, null, null),
        interaction);
  }

  @Test
  public void unknownChunkAndRejectedFrameAllocateNothingAndScopeOnlyMapsOwnedIds()
      throws Exception {
    Fixture f = new Fixture();
    LegacyViewerResources.Key key = f.key(1, "icon");
    assertFalse(f.resources.living(key, 1, view("§a购买", 1.25, "buy")));
    assertEquals(50, f.ids.get());
    assertEquals(0, f.resources.ownedEntities());
    assertEquals(0, f.calls);
    f.loaded();
    f.allowed = false;
    assertFalse(f.resources.living(key, 1, view("§a购买", 1.25, "buy")));
    assertEquals(50, f.ids.get());
    f.allowed = true;
    assertTrue(f.resources.living(key, 1, view("§a购买", 1.25, "buy")));
    assertEquals(6, f.calls);
    assertEquals("buy", f.resources.interaction(50));
    assertNull(f.resources.interaction(999));
    assertTrue(f.resources.remove(f.key(1, "never-created")));
    assertEquals(6, f.calls);
  }

  @Test
  public void everyBirthPacketRejectionResumesSameIdWithoutDuplicateAcknowledgedSpawn()
      throws Exception {
    Fixture expected = new Fixture();
    expected.loaded();
    assertTrue(expected.resources.living(expected.key(1, "icon"), 1, view("§a名称", 1.25, "buy")));
    for (int at = 1; at <= 6; at++) {
      Fixture f = new Fixture();
      f.loaded();
      f.denyAt = at;
      assertFalse(f.resources.living(f.key(1, "icon"), 1, view("§a名称", 1.25, "buy")));
      assertNull(f.resources.interaction(50));
      assertEquals(51, f.ids.get());
      assertTrue(f.resources.flush());
      assertEquals(expected.receipts, f.receipts);
      assertEquals("buy", f.resources.interaction(50));
      assertEquals(51, f.ids.get());
    }
  }

  @Test
  public void newerPendingViewFinishesOldPlanThenDiffsAndNeverReplaysUnchangedEquipment()
      throws Exception {
    Fixture f = new Fixture();
    f.loaded();
    f.denyAt = 2;
    assertFalse(f.resources.living(f.key(1, "icon"), 1, view("old", 1.25, "old_buy")));
    assertTrue(f.resources.living(f.key(1, "icon"), 2, view("new", 2.25, "new_buy")));
    assertEquals(8, f.packets.size());
    assertTrue(f.packets.get(6) instanceof PacketPlayOutEntityMetadata);
    assertTrue(f.packets.get(7) instanceof PacketPlayOutEntityTeleport);
    assertEquals("new_buy", f.resources.interaction(50));
    assertTrue(f.resources.living(f.key(1, "icon"), 3, view("new", 2.25, "new_buy")));
    assertEquals(8, f.packets.size());
    assertThrows(
        IllegalArgumentException.class,
        () -> f.resources.living(f.key(1, "icon"), 2, view("new", 2.25, "new_buy")));
  }

  @Test
  public void removingPendingSpawnAcknowledgesItBeforeDestroyAndKeepsFailedCleanupOwned()
      throws Exception {
    Fixture f = new Fixture();
    f.loaded();
    f.denyAt = 1;
    LegacyViewerResources.Key key = f.key(1, "icon");
    assertFalse(f.resources.living(key, 1, view("name", 1.25, "buy")));
    f.denyAt = 3; // Only offered spawn receipt then destroy; unoffered equipment is discarded.
    assertFalse(f.resources.remove(key));
    assertNull(f.resources.interaction(50));
    assertEquals(1, f.resources.ownedEntities());
    assertEquals("cancel:icon", f.sequence.get(0));
    assertTrue(f.resources.remove(key));
    assertEquals(0, f.resources.ownedEntities());
    assertEquals(1, Collections.frequency(f.sequence, "cancel:icon"));
    assertEquals(1, Collections.frequency(f.sequence, "PacketPlayOutSpawnEntityLiving"));
    assertTrue(f.packets.get(f.packets.size() - 1) instanceof PacketPlayOutEntityDestroy);
    int calls = f.calls;
    assertTrue(f.resources.remove(key));
    assertEquals(calls, f.calls);
  }

  @Test
  public void chunkUnloadRetiresThenRebuildsWithFreshIdAndGenerationTombstonesRejectOldViews()
      throws Exception {
    Fixture f = new Fixture();
    f.loaded();
    LegacyViewerResources.Key key = f.key(1, "icon");
    assertTrue(f.resources.living(key, 2, view("name", 1.25, "buy")));
    f.chunks.observed(
        f.ticket,
        new NativeChunkPackets().snapshot(ClientChunkTrackerTest.single(0, 0, true, 0, 0)));
    assertNull(f.resources.interaction(50));
    assertTrue(f.resources.flush());
    assertEquals(0, f.resources.ownedEntities());
    f.loaded();
    assertThrows(
        IllegalArgumentException.class,
        () -> f.resources.living(key, 1, view("name", 1.25, "buy")));
    assertTrue(f.resources.living(key, 2, view("name", 1.25, "buy")));
    assertEquals("buy", f.resources.interaction(51));
    assertTrue(f.resources.living(f.key(2, "icon"), 1, view("next", 1.25, "buy")));
    assertNull(f.resources.interaction(51));
    assertEquals("buy", f.resources.interaction(52));
    assertTrue(f.resources.remove(f.key(2, "icon")));
    assertThrows(
        IllegalArgumentException.class,
        () -> f.resources.living(key, 3, view("name", 1.25, "buy")));
  }

  @Test
  public void sidebarAndEntitiesShareCleanupWithoutCrossViewerOrOldWorldWrites() throws Exception {
    Fixture a = new Fixture(), b = new Fixture();
    a.loaded();
    b.loaded();
    assertTrue(a.resources.living(a.key(1, "icon"), 1, view("a", 1.25, "buy_a")));
    assertTrue(b.resources.living(b.key(1, "icon"), 1, view("b", 1.25, "buy_b")));
    assertTrue(a.resources.sidebar(1, "§6标题", Arrays.asList("", "§a金币: 100")));
    assertTrue(a.resources.close());
    assertTrue(a.resources.closed());
    assertFalse(a.chunks.current(a.ticket));
    assertEquals("buy_b", b.resources.interaction(50));
    assertTrue(b.chunks.current(b.ticket));
    assertEquals(0, a.resources.ownedEntities());
    int before = b.calls;
    ClientChunkTracker.Ticket next =
        b.chunks.open(ClientChunkTrackerTest.frame(b.viewer, UUID.randomUUID(), 1));
    assertFalse(b.resources.flush());
    b.resources.abandon(LegacyViewerResources.Departure.WORLD_CHANGE);
    assertEquals(before, b.calls);
    assertTrue(b.resources.closed());
    assertTrue(b.chunks.current(next));
  }

  @Test
  public void worldHandoffRetainsBoardNamesUntilCleanupAndNeverClearsNewDisplaySlot()
      throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.sidebar(1, "old", Arrays.asList("old-row", "")));
    ClientChunkTracker.Ticket target =
        f.chunks.open(ClientChunkTrackerTest.frame(f.viewer, UUID.randomUUID(), 1));
    int before = f.calls;
    f.resources.abandon(LegacyViewerResources.Departure.WORLD_CHANGE);
    assertEquals(before, f.calls);
    assertFalse(f.resources.fullyReleased());
    assertFalse(f.resources.close());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new LegacyViewerResources(
                target, f.chunks, f, "zregistry", new AtomicInteger(200)::getAndIncrement));
    List<Packet<?>> cleanup = new ArrayList<>();
    AtomicInteger calls = new AtomicInteger();
    LegacyViewerResources.Port destination =
        new LegacyViewerResources.Port() {
          public boolean current(ClientChunkTracker.Ticket ticket) {
            return ticket == target;
          }

          public boolean send(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
            assertSame(target, ticket);
            if (calls.incrementAndGet() == 2) return false;
            cleanup.add(packet);
            return true;
          }

          public void cancelTasks(ClientChunkTracker.Ticket ticket, LegacyViewerResources.Key key) {
            fail();
          }
        };
    // A different private board may be installed before old board cleanup completes.
    LegacyViewerResources next =
        new LegacyViewerResources(
            target, f.chunks, destination, "znewboard", new AtomicInteger(200)::getAndIncrement);
    assertFalse(f.resources.finishDetachedSidebar(target, destination));
    assertFalse(f.resources.fullyReleased());
    assertTrue(f.resources.finishDetachedSidebar(target, destination));
    assertTrue(f.resources.fullyReleased());
    assertEquals(5, cleanup.size());
    for (Packet<?> packet : cleanup) {
      assertFalse(packet instanceof PacketPlayOutScoreboardDisplayObjective);
      assertTrue(
          packet instanceof PacketPlayOutScoreboardScore
              || packet instanceof PacketPlayOutScoreboardTeam
              || packet instanceof PacketPlayOutScoreboardObjective);
    }
    assertTrue(next.sidebar(1, "new", Collections.singletonList("new-row")));
    assertTrue(next.close());
    assertTrue(next.fullyReleased());
  }

  @Test
  public void abandonmentInvalidatesScopeEvenWhenTaskCancellationThrows() throws Exception {
    Fixture f = new Fixture();
    f.loaded();
    assertTrue(f.resources.living(f.key(1, "a"), 1, view("a", 1.25, "a")));
    assertTrue(f.resources.living(f.key(1, "b"), 1, view("b", 1.25, "b")));
    f.cancelFault = true;
    int before = f.calls;
    IllegalStateException error = assertThrows(IllegalStateException.class, f.resources::abandon);
    assertEquals(1, error.getSuppressed().length);
    assertTrue(f.resources.closed());
    assertFalse(f.chunks.current(f.ticket));
    assertEquals(before, f.calls);
    assertEquals(0, f.resources.ownedEntities());
  }

  @Test
  public void metadataPacketsHaveIndependentNativeWatchersAndRegistryRejectsReentrantOrWrongThread()
      throws Exception {
    LegacyPacketFactory.Metadata metadata = LegacyPacketFactory.hologram("original");
    PacketPlayOutSpawnEntityLiving first =
        LegacyPacketFactory.living(
            99,
            LegacyPacketFactory.Role.ARMOR_STAND,
            new Vec3(1, 66, 1),
            0,
            0,
            0,
            new Vec3(0, 0, 0),
            metadata);
    java.lang.reflect.Field watcher = first.getClass().getDeclaredField("l");
    watcher.setAccessible(true);
    for (DataWatcher.WatchableObject object : ((DataWatcher) watcher.get(first)).c())
      if (object.b() instanceof String) object.a("corrupted");
    PacketPlayOutSpawnEntityLiving second =
        LegacyPacketFactory.living(
            100,
            LegacyPacketFactory.Role.ARMOR_STAND,
            new Vec3(1, 66, 1),
            0,
            0,
            0,
            new Vec3(0, 0, 0),
            metadata);
    assertEquals("original", ((DataWatcher) watcher.get(second)).getString(2));
    assertEquals("corrupted", ((DataWatcher) watcher.get(first)).getString(2));
    Fixture f = new Fixture();
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                f.resources.close();
              } catch (Throwable e) {
                error.set(e);
              }
            });
    worker.start();
    worker.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    assertFalse(f.resources.closed());
    f.loaded();
    LegacyViewerResources[] holder = new LegacyViewerResources[1];
    ClientChunkTracker tracker = new ClientChunkTracker((t, b) -> {});
    ClientChunkTracker.Ticket ticket =
        tracker.open(ClientChunkTrackerTest.frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    tracker.observed(
        ticket,
        new NativeChunkPackets().snapshot(ClientChunkTrackerTest.single(0, 0, true, 1, 10496)));
    holder[0] =
        new LegacyViewerResources(
            ticket,
            tracker,
            new LegacyViewerResources.Port() {
              public boolean current(ClientChunkTracker.Ticket t) {
                return true;
              }

              public boolean send(ClientChunkTracker.Ticket t, Packet<?> p) {
                assertThrows(IllegalArgumentException.class, () -> holder[0].close());
                return true;
              }

              public void cancelTasks(ClientChunkTracker.Ticket t, LegacyViewerResources.Key k) {}
            },
            "reentrant",
            new AtomicInteger(400)::getAndIncrement);
    assertTrue(
        holder[0].living(
            new LegacyViewerResources.Key(UUID.randomUUID(), 1, "icon"),
            1,
            view("name", 1.25, "buy")));
  }
}

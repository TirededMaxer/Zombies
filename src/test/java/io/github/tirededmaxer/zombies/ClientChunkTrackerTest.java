package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Native readers and independent epoch data only, no native Chunk/World or network connection. */
public class ClientChunkTrackerTest {
  final NativeChunkPackets decoder = new NativeChunkPackets();

  static PacketPlayOutMapChunk single(int x, int z, boolean full, int mask, int payload)
      throws Exception {
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
    try {
      data.writeInt(x);
      data.writeInt(z);
      data.writeBoolean(full);
      data.writeShort(mask);
      data.a(new byte[payload]);
      PacketPlayOutMapChunk packet = new PacketPlayOutMapChunk();
      packet.a(data);
      assertEquals(0, data.readableBytes());
      return packet;
    } finally {
      data.release();
    }
  }

  static PacketPlayOutMapChunkBulk bulk(boolean sky, int[] xs, int[] zs, int[] masks)
      throws Exception {
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
    try {
      data.writeBoolean(sky);
      data.b(xs.length);
      for (int i = 0; i < xs.length; i++) {
        data.writeInt(xs[i]);
        data.writeInt(zs[i]);
        data.writeShort(masks[i]);
      }
      for (int mask : masks)
        data.writeZero(Integer.bitCount(mask & 65535) * (sky ? 12288 : 10240) + 256);
      PacketPlayOutMapChunkBulk packet = new PacketPlayOutMapChunkBulk();
      packet.a(data);
      assertEquals(0, data.readableBytes());
      return packet;
    } finally {
      data.release();
    }
  }

  static LegacyPacketSender.Frame frame(UUID viewer, UUID world, long connection) {
    return new LegacyPacketSender.Frame(
        viewer, world, UUID.fromString("11111111-1111-1111-1111-111111111111"), connection, 4);
  }

  @Test
  public void singleSignedMasksDimensionsPartialAndTwoLegalUnloadBodies() throws Exception {
    for (boolean sky : Arrays.asList(false, true))
      for (boolean full : Arrays.asList(false, true)) {
        for (int mask : new int[] {1, 0x8000, 0xffff}) {
          NativeChunkPackets.Batch batch =
              decoder.snapshot(
                  single(
                      -2,
                      5,
                      full,
                      mask,
                      Integer.bitCount(mask) * (sky ? 12288 : 10240) + (full ? 256 : 0)));
          assertEquals(1, batch.columns.size());
          assertEquals(-2, batch.columns.get(0).x);
          assertEquals(5, batch.columns.get(0).z);
          assertEquals(
              full ? NativeChunkPackets.Kind.FULL : NativeChunkPackets.Kind.PARTIAL,
              batch.columns.get(0).kind);
        }
      }
    for (int length : new int[] {0, 256})
      assertEquals(
          NativeChunkPackets.Kind.UNLOAD,
          decoder.snapshot(single(0, 0, true, 0, length)).columns.get(0).kind);
    assertEquals(
        NativeChunkPackets.Kind.PARTIAL,
        decoder.snapshot(single(0, 0, false, 0, 0)).columns.get(0).kind);
  }

  @Test
  public void bulkZeroSectionIsFullAndSnapshotsAreImmutableAndIndependent() throws Exception {
    for (boolean sky : Arrays.asList(false, true)) {
      PacketPlayOutMapChunkBulk packet =
          bulk(sky, new int[] {-3, 0}, new int[] {4, -1}, new int[] {0, 0x8000});
      NativeChunkPackets.Batch batch = decoder.snapshot(packet);
      assertEquals(2, batch.columns.size());
      assertEquals(NativeChunkPackets.Kind.FULL, batch.columns.get(0).kind);
      assertEquals(-3, batch.columns.get(0).x);
      assertEquals(-1, batch.columns.get(1).z);
      assertThrows(UnsupportedOperationException.class, () -> batch.columns.clear());
      java.lang.reflect.Field xs = PacketPlayOutMapChunkBulk.class.getDeclaredField("a");
      xs.setAccessible(true);
      ((int[]) xs.get(packet))[0] = 999;
      assertEquals(-3, batch.columns.get(0).x);
    }
    assertTrue(decoder.snapshot(bulk(false, new int[0], new int[0], new int[0])).columns.isEmpty());
  }

  @Test
  public void malformedPacketsRejectWholeSnapshotBeforeVisibilityChanges() throws Exception {
    PacketPlayOutMapChunk wrong = single(0, 0, true, 1, 1);
    assertThrows(IllegalArgumentException.class, () -> decoder.snapshot(wrong));
    assertThrows(
        IllegalArgumentException.class, () -> decoder.snapshot(LegacyPacketFactory.chat("x", 0)));
    PacketPlayOutMapChunkBulk packet =
        bulk(false, new int[] {0, 1}, new int[] {0, 1}, new int[] {1, 1});
    java.lang.reflect.Field maps = PacketPlayOutMapChunkBulk.class.getDeclaredField("c");
    maps.setAccessible(true);
    ((PacketPlayOutMapChunk.ChunkMap[]) maps.get(packet))[1].a = new byte[1];
    ClientChunkTracker tracker =
        new ClientChunkTracker((t, b) -> fail("Invalid batch must not publish"));
    ClientChunkTracker.Ticket ticket = tracker.open(frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    assertThrows(
        IllegalArgumentException.class, () -> tracker.observed(ticket, decoder.snapshot(packet)));
    assertEquals(0, tracker.count(ticket));
  }

  @Test
  public void partialCannotInitializeUnloadClearsAndFullResendPublishesAgain() throws Exception {
    List<NativeChunkPackets.Kind> events = new ArrayList<>();
    ClientChunkTracker tracker =
        new ClientChunkTracker((t, b) -> b.forEach(c -> events.add(c.kind)));
    ClientChunkTracker.Ticket ticket = tracker.open(frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    tracker.observed(ticket, decoder.snapshot(single(-1, -2, false, 1, 10240)));
    assertFalse(tracker.known(ticket, -1, -2));
    NativeChunkPackets.Batch full = decoder.snapshot(single(-1, -2, true, 1, 10496));
    assertTrue(tracker.observed(ticket, full));
    assertTrue(tracker.knownAt(ticket, new Vec3(-.1, 0, -16.01)));
    assertFalse(tracker.knownAt(ticket, new Vec3(0, 0, -16.01)));
    tracker.observed(ticket, full);
    assertEquals(1, tracker.count(ticket));
    assertEquals(
        Arrays.asList(
            NativeChunkPackets.Kind.PARTIAL,
            NativeChunkPackets.Kind.FULL,
            NativeChunkPackets.Kind.FULL),
        events);
    tracker.observed(ticket, decoder.snapshot(single(-1, -2, true, 0, 0)));
    assertFalse(tracker.known(ticket, -1, -2));
    tracker.observed(ticket, decoder.snapshot(single(-1, -2, false, 1, 10240)));
    assertFalse(tracker.known(ticket, -1, -2));
  }

  @Test
  public void twoViewersAndWorldABAUseDistinctTicketsAndOldCallbacksCannotReattach()
      throws Exception {
    UUID a = UUID.randomUUID(),
        b = UUID.randomUUID(),
        worldA = UUID.randomUUID(),
        worldB = UUID.randomUUID();
    ClientChunkTracker tracker = new ClientChunkTracker((t, c) -> {});
    NativeChunkPackets.Batch batch = decoder.snapshot(single(0, 0, true, 1, 10496));
    ClientChunkTracker.Ticket firstA = tracker.open(frame(a, worldA, 1));
    ClientChunkTracker.Ticket firstB = tracker.open(frame(b, worldA, 1));
    tracker.observed(firstA, batch);
    assertFalse(tracker.known(firstB, 0, 0));
    ClientChunkTracker.Ticket away = tracker.open(frame(a, worldB, 1));
    assertFalse(tracker.observed(firstA, batch));
    assertFalse(tracker.close(firstA));
    ClientChunkTracker.Ticket back = tracker.open(frame(a, worldA, 1));
    assertEquals(firstA.frame, back.frame);
    assertNotEquals(firstA.epoch, back.epoch);
    assertFalse(tracker.observed(firstA, batch));
    assertFalse(tracker.observed(away, batch));
    assertFalse(tracker.known(back, 0, 0));
    assertTrue(tracker.observed(back, batch));
    assertTrue(tracker.current(firstB));
    ClientChunkTracker.Ticket rejoined = tracker.open(frame(a, worldA, 2));
    assertFalse(tracker.observed(back, batch));
    assertThrows(IllegalArgumentException.class, () -> tracker.open(frame(a, worldA, 1)));
    assertTrue(tracker.current(rejoined));
    assertTrue(tracker.close(rejoined));
    assertFalse(tracker.observed(rejoined, batch));
  }

  @Test
  public void workerSnapshotsDrainInOrderAndOldEpochQueuedWorkIsDiscarded() throws Exception {
    List<Throwable> failures = new ArrayList<>();
    MainThreadDispatcher dispatcher = new MainThreadDispatcher(failures::add);
    ClientChunkTracker tracker = new ClientChunkTracker((t, c) -> {});
    UUID player = UUID.randomUUID(), world = UUID.randomUUID();
    ClientChunkTracker.Ticket ticket = tracker.open(frame(player, world, 1));
    NativeChunkPackets.Batch full = decoder.snapshot(single(3, 4, true, 1, 10496));
    NativeChunkPackets.Batch unload = decoder.snapshot(single(3, 4, true, 0, 0));
    Thread worker =
        new Thread(
            () -> {
              dispatcher.execute(() -> tracker.observed(ticket, full));
              dispatcher.execute(() -> tracker.observed(ticket, unload));
              dispatcher.execute(() -> tracker.observed(ticket, full));
            });
    worker.start();
    worker.join();
    assertEquals(1, dispatcher.drain(1));
    assertTrue(tracker.known(ticket, 3, 4));
    assertEquals(1, dispatcher.drain(1));
    assertFalse(tracker.known(ticket, 3, 4));
    ClientChunkTracker.Ticket next = tracker.open(frame(player, world, 2));
    dispatcher.drain(10);
    assertFalse(tracker.known(next, 3, 4));
    assertTrue(failures.isEmpty());
    dispatcher.close();
    dispatcher.execute(() -> fail());
    assertEquals(0, dispatcher.pending());
  }

  @Test
  public void networkRespawnBarrierRejectsOldChunksAndUnpreparedNativeRespawns() {
    ClientChunkTracker tracker = new ClientChunkTracker((t, c) -> {});
    ClientChunkTracker.Ticket ticket = tracker.open(frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    ClientChunkTracker.DeliveryEpoch epoch = new ClientChunkTracker.DeliveryEpoch(ticket, false);
    assertFalse(epoch.ready());
    assertFalse(epoch.chunkWritten());
    assertTrue(epoch.respawnWritten());
    assertTrue(epoch.respawnWritten());
    assertTrue(epoch.ready());
    assertTrue(epoch.chunkWritten());
    assertFalse(epoch.respawnWritten());
    assertFalse(epoch.chunkWritten());
    assertFalse(epoch.ready());
    ClientChunkTracker.DeliveryEpoch initial = new ClientChunkTracker.DeliveryEpoch(ticket, true);
    assertTrue(initial.chunkWritten());
    initial.abandon();
    assertFalse(initial.respawnWritten());
  }

  @Test
  public void ownerThreadAndOverflowChecksProtectVisibilityState() throws Exception {
    ClientChunkTracker tracker = new ClientChunkTracker((t, c) -> {});
    ClientChunkTracker.Ticket ticket = tracker.open(frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    AtomicReference<Throwable> failure = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                tracker.close(ticket);
              } catch (Throwable error) {
                failure.set(error);
              }
            });
    worker.start();
    worker.join();
    assertTrue(failure.get() instanceof IllegalArgumentException);
    assertTrue(tracker.current(ticket));
    assertThrows(
        IllegalArgumentException.class,
        () -> tracker.knownAt(ticket, new Vec3(Double.MAX_VALUE, 0, 0)));
    java.lang.reflect.Field sequence = ClientChunkTracker.class.getDeclaredField("sequence");
    sequence.setAccessible(true);
    sequence.setLong(tracker, Long.MAX_VALUE);
    assertThrows(ArithmeticException.class, () -> tracker.open(ticket.frame));
    assertTrue(tracker.current(ticket));
  }
}

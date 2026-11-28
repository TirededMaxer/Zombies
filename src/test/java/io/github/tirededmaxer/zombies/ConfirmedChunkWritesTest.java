package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Native packet data, actual embedded Netty promises and the production commit ledger only. */
public class ConfirmedChunkWritesTest {
  static final class Fixture {
    final Thread owner = Thread.currentThread();
    final List<NativeChunkPackets.Kind> changes = new ArrayList<>();
    final List<Throwable> failures = new ArrayList<>();
    final ClientChunkTracker tracker =
        new ClientChunkTracker(
            (t, b) -> {
              assertSame(owner, Thread.currentThread());
              b.forEach(c -> changes.add(c.kind));
            });
    final ClientChunkTracker.Ticket ticket =
        tracker.open(ClientChunkTrackerTest.frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    final ConfirmedChunkWrites writes;
    boolean inWorld = true;

    Fixture(boolean alreadyInWorld) {
      writes =
          new ConfirmedChunkWrites(
              tracker,
              ticket,
              alreadyInWorld,
              () -> {
                assertSame(owner, Thread.currentThread());
                return inWorld;
              },
              failures::add);
    }

    ConfirmedChunkWrites.Sample full() throws Exception {
      return writes.offer(ClientChunkTrackerTest.single(2, -3, true, 1, 10496));
    }

    ConfirmedChunkWrites.Sample unload() throws Exception {
      return writes.offer(ClientChunkTrackerTest.single(2, -3, true, 0, 0));
    }

    ConfirmedChunkWrites.Sample respawn() {
      return writes.offer(
          new PacketPlayOutRespawn(
              0, EnumDifficulty.NORMAL, WorldType.NORMAL, WorldSettings.EnumGamemode.ADVENTURE));
    }

    boolean known() {
      return tracker.known(ticket, 2, -3);
    }
  }

  static void encode(ConfirmedChunkWrites.Sample sample) {
    assertTrue(sample.output(sample.expectedWire()));
    assertTrue(sample.receipt.observed(sample.expectedWire()));
  }

  static void finish(ConfirmedChunkWrites.Sample sample) {
    sample.receipt.post(true);
    sample.receipt.written(true, null);
  }

  static void deliver(ConfirmedChunkWrites.Sample sample) {
    encode(sample);
    finish(sample);
  }

  @Test
  public void postAndPromiseMustBothResolveBeforeOwnerRegistersTheChunk() throws Exception {
    for (boolean postFirst : Arrays.asList(false, true)) {
      Fixture f = new Fixture(true);
      ConfirmedChunkWrites.Sample sample = f.full();
      encode(sample);
      if (postFirst) sample.receipt.post(true);
      else sample.receipt.written(true, null);
      f.writes.tick(1);
      assertFalse(f.known());
      assertEquals(1, f.writes.pending());
      if (postFirst) sample.receipt.written(true, null);
      else sample.receipt.post(true);
      f.writes.tick(2);
      assertTrue(f.known());
      assertEquals(0, f.writes.pending());
    }
  }

  @Test
  public void encoderOrderWinsOverOfferAndPromiseCompletionOrder() throws Exception {
    Fixture f = new Fixture(true);
    ConfirmedChunkWrites.Sample unload = f.unload(), full = f.full();
    encode(full); // Native encoding can happen in a different order to MONITOR admission.
    encode(unload);
    finish(unload);
    f.writes.tick(1);
    assertTrue(f.changes.isEmpty());
    finish(full);
    f.writes.tick(2);
    assertEquals(
        Arrays.asList(NativeChunkPackets.Kind.FULL, NativeChunkPackets.Kind.UNLOAD), f.changes);
    assertFalse(f.known());
  }

  @Test
  public void pendingRespawnBlocksAlreadySuccessfulDestinationChunk() throws Exception {
    Fixture f = new Fixture(false);
    ConfirmedChunkWrites.Sample respawn = f.respawn(), full = f.full();
    encode(respawn);
    deliver(full);
    f.writes.tick(1);
    assertFalse(f.known());
    assertEquals(2, f.writes.pending());
    finish(respawn);
    f.writes.tick(2);
    assertTrue(f.known());
    assertTrue(f.failures.isEmpty());
  }

  @Test
  public void oldQueuedChunksBeforePreparedRespawnAreIgnoredAndDoubleRespawnIsLegal()
      throws Exception {
    Fixture f = new Fixture(false);
    deliver(f.full());
    deliver(f.respawn());
    deliver(f.respawn());
    deliver(f.full());
    f.writes.tick(1);
    assertEquals(Collections.singletonList(NativeChunkPackets.Kind.FULL), f.changes);
    assertTrue(f.known());
    assertTrue(f.failures.isEmpty());
  }

  @Test
  public void emptyBulkDoesNotLockBarrierButLaterUnpreparedRespawnInvalidatesAllKnownChunks()
      throws Exception {
    Fixture f = new Fixture(false);
    deliver(f.respawn());
    deliver(f.writes.offer(ClientChunkTrackerTest.bulk(false, new int[0], new int[0], new int[0])));
    deliver(f.respawn());
    deliver(f.full());
    f.writes.tick(1);
    assertTrue(f.known());
    deliver(f.respawn());
    deliver(f.full());
    f.writes.tick(2);
    assertFalse(f.known());
    assertEquals(1, f.failures.size());
    assertEquals(0, f.writes.pending());
    f.writes.tick(3);
    assertEquals(1, f.failures.size());
    assertNull(f.full());
  }

  @Test
  public void partialCannotInitializeAndFullResendsAndUnloadRemainObservable() throws Exception {
    Fixture f = new Fixture(true);
    deliver(f.writes.offer(ClientChunkTrackerTest.single(2, -3, false, 1, 10240)));
    f.writes.tick(1);
    assertFalse(f.known());
    deliver(f.full());
    deliver(f.full());
    f.writes.tick(2);
    assertTrue(f.known());
    deliver(f.unload());
    f.writes.tick(3);
    assertFalse(f.known());
    assertEquals(
        Arrays.asList(
            NativeChunkPackets.Kind.PARTIAL,
            NativeChunkPackets.Kind.FULL,
            NativeChunkPackets.Kind.FULL,
            NativeChunkPackets.Kind.UNLOAD),
        f.changes);
  }

  @Test
  public void snapshotAndWireAreFrozenAndChangedNativePayloadDoesNotInventVisibility()
      throws Exception {
    Fixture f = new Fixture(true);
    PacketPlayOutMapChunk packet = ClientChunkTrackerTest.single(2, -3, true, 1, 10496);
    ConfirmedChunkWrites.Sample sample = f.writes.offer(packet);
    byte[] copy = sample.expectedWire();
    copy[0] ^= 127;
    assertFalse(Arrays.equals(copy, sample.expectedWire()));
    java.lang.reflect.Field x = PacketPlayOutMapChunk.class.getDeclaredField("a");
    x.setAccessible(true);
    x.setInt(packet, 99);
    assertFalse(sample.output(ProtocolPacketOutput.wire(packet)));
    f.writes.tick(1);
    assertFalse(f.known());
    assertEquals(1, f.failures.size());

    Fixture kept = new Fixture(true);
    sample = kept.writes.offer(packet);
    x.setInt(packet, 100);
    deliver(sample);
    kept.writes.tick(1);
    assertTrue(kept.tracker.known(kept.ticket, 99, -3));
    assertFalse(kept.tracker.known(kept.ticket, 100, -3));
  }

  @Test
  public void definitivePreEncodeCancellationDoesNotInitializeOrPoisonLaterTraffic()
      throws Exception {
    Fixture f = new Fixture(true);
    ConfirmedChunkWrites.Sample canceled = f.full();
    canceled.receipt.discard();
    deliver(f.full());
    f.writes.tick(1);
    assertTrue(f.known());
    assertEquals(0, f.writes.pending());
    assertTrue(f.failures.isEmpty());
  }

  @Test
  public void unknownAdmissionAndUnknownEncodedWriteTimeoutAt600ServiceTicksWithoutResending()
      throws Exception {
    for (boolean encoded : Arrays.asList(false, true)) {
      Fixture f = new Fixture(true);
      f.writes.tick(20);
      ConfirmedChunkWrites.Sample sample = f.full();
      if (encoded) encode(sample);
      sample.receipt.post(true);
      f.writes.tick(619);
      assertTrue(f.failures.isEmpty());
      f.writes.tick(620);
      assertEquals(1, f.failures.size());
      assertEquals(PacketWriteReceipt.State.FAILED, sample.receipt.state());
      assertFalse(f.known());
      finish(sample); // Late evidence cannot reopen the abandoned scope.
      f.writes.tick(621);
      assertFalse(f.known());
    }
  }

  @Test
  public void failedChannelWriteInvalidatesOnceAndDoesNotCallItDiscarded() throws Exception {
    Fixture f = new Fixture(true);
    deliver(f.full());
    f.writes.tick(1);
    ConfirmedChunkWrites.Sample sample = f.unload();
    encode(sample);
    sample.receipt.post(true);
    IOException failure = new IOException("socket failure fixture");
    sample.receipt.written(false, failure);
    f.writes.tick(2);
    assertSame(failure, f.failures.get(0));
    assertFalse(f.known());
    assertEquals(PacketWriteReceipt.State.FAILED, sample.receipt.state());
    f.writes.tick(3);
    assertEquals(1, f.failures.size());
  }

  @Test
  public void oldWorldSameFrameAndDisconnectedObservationCannotReopenReplacementEpoch()
      throws Exception {
    Fixture f = new Fixture(true);
    ConfirmedChunkWrites.Sample sample = f.full();
    encode(sample);
    ClientChunkTracker.Ticket replacement = f.tracker.open(f.ticket.frame);
    finish(sample);
    f.writes.tick(1);
    assertEquals(0, f.tracker.count(replacement));
    assertTrue(f.changes.isEmpty());
    assertTrue(f.failures.isEmpty());
    assertNull(f.full());

    Fixture quit = new Fixture(true);
    sample = quit.full();
    quit.writes.close();
    assertFalse(sample.output(sample.expectedWire()));
    assertEquals(PacketWriteReceipt.State.FAILED, sample.receipt.state());
    assertEquals(0, quit.writes.pending());
  }

  @Test
  public void workerEvidenceHasNoOwnerCallsAndOwnerStillChecksActualDestinationWorld()
      throws Exception {
    Fixture f = new Fixture(true);
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                deliver(f.full());
                assertThrows(IllegalArgumentException.class, () -> f.writes.tick(1));
              } catch (Throwable failure) {
                error.set(failure);
              }
            });
    worker.start();
    worker.join();
    assertNull(error.get());
    assertTrue(f.changes.isEmpty());
    f.inWorld = false;
    f.writes.tick(1);
    assertFalse(f.known());
    assertEquals(1, f.failures.size());
    assertThrows(IllegalArgumentException.class, () -> f.writes.tick(0));
  }

  @Test
  public void backlogAndMalformedNativePacketsRejectBeforeAnyVisibilityChange() throws Exception {
    Fixture f = new Fixture(true);
    assertThrows(
        IllegalArgumentException.class,
        () -> f.writes.offer(ClientChunkTrackerTest.single(2, -3, true, 1, 1)));
    assertEquals(0, f.writes.pending());
    Packet<?> empty = ClientChunkTrackerTest.bulk(false, new int[0], new int[0], new int[0]);
    for (int i = 0; i < 4096; i++) assertNotNull(f.writes.offer(empty));
    assertThrows(IllegalArgumentException.class, () -> f.writes.offer(empty));
    assertEquals(4096, f.writes.pending());
    f.writes.close();
    assertEquals(0, f.writes.pending());
    assertFalse(f.known());
  }

  @Test
  public void actualEmbeddedPromisesCanCompleteInReverseWithoutReversingChunkCommit()
      throws Exception {
    Fixture f = new Fixture(true);
    List<ChannelPromise> promises = new ArrayList<>();
    List<Object> messages = new ArrayList<>();
    ChannelOutboundHandlerAdapter sink =
        new ChannelOutboundHandlerAdapter() {
          @Override
          public void write(ChannelHandlerContext c, Object m, ChannelPromise p) {
            messages.add(m);
            promises.add(p);
          }
        };
    ReceiptWriteObserver observer = new ReceiptWriteObserver();
    EmbeddedChannel channel = new EmbeddedChannel(sink, observer);
    ConfirmedChunkWrites.Sample full = f.full(), unload = f.unload();
    for (ConfirmedChunkWrites.Sample sample : Arrays.asList(full, unload)) {
      assertTrue(sample.output(sample.expectedWire()));
      assertTrue(observer.expect(sample.receipt, false));
      channel.writeAndFlush(Unpooled.wrappedBuffer(sample.expectedWire()));
      sample.receipt.post(true);
    }
    promises.get(1).setSuccess();
    channel.runPendingTasks();
    f.writes.tick(1);
    assertTrue(f.changes.isEmpty());
    promises.get(0).setSuccess();
    channel.runPendingTasks();
    f.writes.tick(2);
    assertEquals(
        Arrays.asList(NativeChunkPackets.Kind.FULL, NativeChunkPackets.Kind.UNLOAD), f.changes);
    assertFalse(f.known());
    messages.forEach(ReferenceCountUtil::release);
    channel.finish();
  }
}

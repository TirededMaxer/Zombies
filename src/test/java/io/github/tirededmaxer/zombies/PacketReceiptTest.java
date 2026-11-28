package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.netty.buffer.*;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Fixed Netty embedded pipeline/native packet data only. No socket, Bukkit or MC instance. */
public class PacketReceiptTest {
  private static final byte[] BYTES = {12, 1, 2, 3};

  private static PacketWriteReceipt receipt() {
    return new PacketWriteReceipt(BYTES, () -> true);
  }

  @Test
  public void postAloneAndWriteAloneCannotAcknowledgeEvenIfCallbacksReorder() {
    for (boolean postFirst : Arrays.asList(false, true)) {
      PacketWriteReceipt r = receipt();
      assertTrue(r.output(BYTES));
      assertTrue(r.observed(BYTES));
      if (postFirst) r.post(true);
      else r.written(true, null);
      assertEquals(PacketWriteReceipt.State.PENDING, r.state());
      if (postFirst) r.written(true, null);
      else r.post(true);
      assertEquals(PacketWriteReceipt.State.DELIVERED, r.state());
      r.fail(new IOException("late"));
      r.discard();
      assertEquals(PacketWriteReceipt.State.DELIVERED, r.state());
    }
    PacketWriteReceipt r = receipt();
    r.post(true);
    assertEquals(PacketWriteReceipt.State.PENDING, r.state());
  }

  @Test
  public void mutatedTruncatedDuplicateOrWrongPostPayloadCannotAdvanceState() {
    for (byte[] bytes : Arrays.asList(new byte[] {12}, new byte[] {13, 1, 2, 3})) {
      PacketWriteReceipt r = receipt();
      assertFalse(r.output(bytes));
      assertEquals(PacketWriteReceipt.State.FAILED, r.state());
    }
    PacketWriteReceipt r = receipt();
    assertTrue(r.output(BYTES));
    assertFalse(r.output(BYTES));
    assertEquals(PacketWriteReceipt.State.FAILED, r.state());
    r = receipt();
    assertTrue(r.output(BYTES));
    assertTrue(r.observed(BYTES));
    r.written(true, null);
    r.post(false);
    assertEquals(PacketWriteReceipt.State.FAILED, r.state());
  }

  @Test
  public void expiredEncodingIsDiscardedButAlreadyEncodedDeliveryRemainsDecidable() {
    AtomicBoolean active = new AtomicBoolean(true);
    PacketWriteReceipt r = new PacketWriteReceipt(BYTES, active::get);
    active.set(false);
    assertFalse(r.output(BYTES));
    assertEquals(PacketWriteReceipt.State.DISCARDED, r.state());
    active.set(true);
    r = new PacketWriteReceipt(BYTES, active::get);
    assertTrue(r.output(BYTES));
    active.set(false);
    assertTrue(r.observed(BYTES));
    r.post(true);
    r.written(true, null);
    assertEquals(PacketWriteReceipt.State.DELIVERED, r.state());
    r = receipt();
    assertTrue(r.output(BYTES));
    r.discard();
    assertEquals(PacketWriteReceipt.State.FAILED, r.state());
  }

  private static final class DelaySink extends ChannelOutboundHandlerAdapter {
    ChannelPromise promise;
    Object bytes;

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
      assertNull(this.promise);
      this.promise = promise;
      bytes = msg;
    }

    void finish(boolean success) {
      ReferenceCountUtil.release(bytes);
      bytes = null;
      if (success) promise.setSuccess();
      else promise.setFailure(new IOException("write failed"));
      promise = null;
    }
  }

  @Test
  public void realNettyPromiseDelayAndFailureAreObservedIncludingOriginalVoidPromise() {
    for (boolean success : Arrays.asList(false, true)) {
      DelaySink sink = new DelaySink();
      ReceiptWriteObserver observer = new ReceiptWriteObserver();
      EmbeddedChannel channel = new EmbeddedChannel(sink, observer);
      PacketWriteReceipt r = receipt();
      assertTrue(r.output(BYTES));
      assertTrue(observer.expect(r));
      channel.writeAndFlush(Unpooled.wrappedBuffer(BYTES.clone()), channel.voidPromise());
      r.post(true);
      assertEquals(PacketWriteReceipt.State.PENDING, r.state());
      sink.finish(success);
      channel.runPendingTasks();
      assertEquals(
          success ? PacketWriteReceipt.State.DELIVERED : PacketWriteReceipt.State.FAILED,
          r.state());
      if (!success) assertThrows(IOException.class, channel::checkException);
      channel.finish();
    }
  }

  @Test
  public void expiredEmptyOutputStopsBeforeNativeCompressionAndNeverCreatesAnEmptyPacketFrame() {
    DelaySink sink = new DelaySink();
    ReceiptWriteObserver observer = new ReceiptWriteObserver();
    EmbeddedChannel channel = new EmbeddedChannel(sink, new PacketCompressor(256), observer);
    PacketWriteReceipt r = new PacketWriteReceipt(BYTES, () -> false);
    assertFalse(r.output(BYTES));
    assertTrue(observer.expect(r));
    ByteBuf empty = Unpooled.buffer(0);
    ChannelFuture future = channel.writeAndFlush(empty);
    assertTrue(future.isSuccess());
    assertNull(sink.promise);
    assertNull(sink.bytes);
    assertEquals(0, empty.refCnt());
    assertEquals(PacketWriteReceipt.State.DISCARDED, r.state());
    channel.finish();
  }

  @Test
  public void encoderObserverRefusesChangedBufferWithoutForwardingOrLeakingIt() {
    DelaySink sink = new DelaySink();
    ReceiptWriteObserver observer = new ReceiptWriteObserver();
    EmbeddedChannel channel = new EmbeddedChannel(sink, observer);
    PacketWriteReceipt r = receipt();
    assertTrue(r.output(BYTES));
    assertTrue(observer.expect(r));
    ByteBuf buffer = Unpooled.wrappedBuffer(new byte[] {99});
    ChannelFuture future = channel.writeAndFlush(buffer);
    assertTrue(future.isDone());
    assertFalse(future.isSuccess());
    assertEquals(0, buffer.refCnt());
    assertNull(sink.promise);
    assertEquals(PacketWriteReceipt.State.FAILED, r.state());
    channel.finish();
  }

  @Test
  public void observerDoesNotChangeForeignBuffersAndRejectsNestedOwnExpectations() {
    ReceiptWriteObserver observer = new ReceiptWriteObserver();
    EmbeddedChannel channel = new EmbeddedChannel(observer);
    ByteBuf buffer = Unpooled.wrappedBuffer(BYTES.clone());
    assertTrue(channel.writeOutbound(buffer));
    assertSame(buffer, channel.readOutbound());
    buffer.release();
    PacketWriteReceipt a = receipt(), b = receipt();
    assertTrue(observer.expect(a));
    assertFalse(observer.expect(b));
    assertEquals(PacketWriteReceipt.State.FAILED, a.state());
    assertEquals(PacketWriteReceipt.State.FAILED, b.state());
    channel.finish();
    PacketWriteReceipt c = receipt();
    assertFalse(observer.expect(c));
    assertEquals(PacketWriteReceipt.State.FAILED, c.state());
  }

  @Test
  public void passiveMismatchPreservesVanillaBufferAndOriginalPromiseWithoutInventingAck() {
    for (boolean discarded : Arrays.asList(false, true)) {
      ReceiptWriteObserver observer = new ReceiptWriteObserver();
      EmbeddedChannel channel = new EmbeddedChannel(observer);
      PacketWriteReceipt r = receipt();
      if (discarded) r.discard();
      else assertTrue(r.output(BYTES));
      assertTrue(observer.expect(r, false));
      ByteBuf actual = Unpooled.wrappedBuffer(new byte[] {99, 98});
      ChannelFuture result = channel.writeAndFlush(actual);
      assertTrue(result.isSuccess());
      assertSame(actual, channel.readOutbound());
      actual.release();
      assertEquals(
          discarded ? PacketWriteReceipt.State.DISCARDED : PacketWriteReceipt.State.FAILED,
          r.state());
      channel.finish();
    }
  }

  @Test
  public void passiveCorrectBufferStillWaitsForActualDownstreamPromise() {
    DelaySink sink = new DelaySink();
    ReceiptWriteObserver observer = new ReceiptWriteObserver();
    EmbeddedChannel channel = new EmbeddedChannel(sink, observer);
    PacketWriteReceipt r = receipt();
    assertTrue(r.output(BYTES));
    assertTrue(observer.expect(r, false));
    ChannelFuture original = channel.writeAndFlush(Unpooled.wrappedBuffer(BYTES.clone()));
    r.post(true);
    assertFalse(original.isDone());
    assertEquals(PacketWriteReceipt.State.PENDING, r.state());
    sink.finish(true);
    channel.runPendingTasks();
    assertTrue(original.isSuccess());
    assertEquals(PacketWriteReceipt.State.DELIVERED, r.state());
    channel.finish();
  }

  @Test
  public void nativeProtocolRegistrySuppliesPacketHeaderRatherThanModernNumericConstants() {
    Packet<?> packet = LegacyPacketFactory.destroy(12, 14);
    byte[] bytes = ProtocolPacketOutput.wire(packet);
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.wrappedBuffer(bytes));
    try {
      assertEquals(
          EnumProtocol.PLAY.a(EnumProtocolDirection.CLIENTBOUND, packet).intValue(), data.e());
      assertEquals(2, data.e());
      assertEquals(12, data.e());
      assertEquals(14, data.e());
      assertEquals(0, data.readableBytes());
    } finally {
      data.release();
    }
  }

  private static final class Fixture implements AcknowledgedPacketOutput.Port {
    final ClientChunkTracker tracker = new ClientChunkTracker((t, b) -> {});
    final ClientChunkTracker.Ticket ticket =
        tracker.open(ClientChunkTrackerTest.frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    final List<PacketWriteReceipt> receipts = new ArrayList<>();
    final List<Packet<?>> submitted = new ArrayList<>();
    final List<Throwable> failures = new ArrayList<>();
    final AcknowledgedPacketOutput output =
        new AcknowledgedPacketOutput(this, 10, (t, e) -> failures.add(e));
    boolean active = true, refuse;
    Runnable onSubmit = () -> {};

    public boolean current(ClientChunkTracker.Ticket t) {
      return t == ticket && active;
    }

    public boolean active(ClientChunkTracker.Ticket t) {
      return t == ticket && active;
    }

    public byte[] encode(Packet<?> p) {
      return ProtocolPacketOutput.wire(p);
    }

    public boolean submit(ClientChunkTracker.Ticket t, Packet<?> p, PacketWriteReceipt r) {
      submitted.add(p);
      receipts.add(r);
      onSubmit.run();
      return !refuse;
    }

    void deliver(int i) {
      PacketWriteReceipt r = receipts.get(i);
      byte[] bytes = encode(submitted.get(i));
      assertTrue(r.output(bytes));
      assertTrue(r.observed(bytes));
      r.post(true);
      r.written(true, null);
    }
  }

  @Test
  public void statePollUsesOneSubmissionUntilActualReceiptAndFreshEquivalentPacketsCoalesce() {
    Fixture f = new Fixture();
    Packet<?> first = LegacyPacketFactory.destroy(100);
    assertFalse(f.output.state(f.ticket, first));
    for (int i = 0; i < 4; i++)
      assertFalse(f.output.state(f.ticket, LegacyPacketFactory.destroy(100)));
    assertEquals(1, f.submitted.size());
    f.deliver(0);
    assertTrue(f.output.state(f.ticket, LegacyPacketFactory.destroy(100)));
    assertEquals(0, f.output.ownedOffers());
    assertFalse(f.output.state(f.ticket, first)); // New logical state offer after acknowledgement.
    assertEquals(2, f.submitted.size());
  }

  @Test
  public void retiringLiveOfferCancelsOnlyUnencodedBytesAndReadOnlyDeliveryNeverResubmits() {
    for (boolean encoded : Arrays.asList(false, true)) {
      Fixture f = new Fixture();
      Packet<?> packet = LegacyPacketFactory.openBook();
      assertFalse(f.output.event(f.ticket, "book", packet));
      PacketWriteReceipt receipt = f.receipts.get(0);
      if (encoded) assertTrue(receipt.output(f.encode(packet)));
      assertEquals(!encoded, f.output.cancelBeforeEncoding(f.ticket, packet));
      for (int i = 0; i < 4; i++)
        assertEquals(
            encoded
                ? LegacyCorpseProjection.Delivery.PENDING
                : LegacyCorpseProjection.Delivery.DISCARDED,
            f.output.delivery(f.ticket, packet));
      assertEquals(1, f.submitted.size());
      if (encoded) {
        assertTrue(receipt.observed(f.encode(packet)));
        receipt.post(true);
        receipt.written(true, null);
        assertEquals(
            LegacyCorpseProjection.Delivery.DELIVERED, f.output.delivery(f.ticket, packet));
      } else assertFalse(receipt.output(f.encode(packet)));
      f.active = false;
      f.output.expire(f.ticket);
      f.output.release(f.ticket, false);
      assertEquals(0, f.output.ownedOffers());
    }
  }

  @Test
  public void nativeBookOpenIsAnIndependentEventAndFixed18HasNoHandPayloadByte() throws Exception {
    Packet<?> packet = LegacyPacketFactory.openBook();
    byte[] first = ProtocolPacketOutput.wire(packet);
    assertArrayEquals(first, ProtocolPacketOutput.wire(packet));
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.wrappedBuffer(first));
    try {
      assertEquals(
          EnumProtocol.PLAY.a(EnumProtocolDirection.CLIENTBOUND, packet).intValue(), data.e());
      assertEquals("MC|BOpen", data.c(20));
      assertEquals(0, data.readableBytes());
    } finally {
      data.release();
    }
    Packet<?> slot = LegacyPacketFactory.bookSlot(null);
    data = new PacketDataSerializer(Unpooled.wrappedBuffer(ProtocolPacketOutput.wire(slot)));
    try {
      data.e();
      assertEquals(0, data.readByte());
      assertEquals(36, data.readShort());
      assertEquals(-1, data.readShort());
      assertEquals(0, data.readableBytes());
    } finally {
      data.release();
    }
    Fixture f = new Fixture();
    assertThrows(IllegalArgumentException.class, () -> f.output.state(f.ticket, packet));
    assertFalse(f.output.event(f.ticket, "book1", packet));
    assertFalse(f.output.event(f.ticket, "book2", LegacyPacketFactory.openBook()));
    f.deliver(0);
    f.deliver(1);
    assertTrue(f.output.event(f.ticket, "book1", packet));
    assertEquals(2, f.submitted.size());
  }

  @Test
  public void equalSoundEventsHaveDistinctIdsAndCompletedEventIdsRemainIdempotent() {
    Fixture f = new Fixture();
    Packet<?> sound =
        LegacyPacketFactory.sound(
            "mob.enderdragon.end", new io.github.tirededmaxer.zombies.core.Vec3(0, 65, 0), 1, 1);
    assertThrows(IllegalArgumentException.class, () -> f.output.state(f.ticket, sound));
    assertFalse(f.output.event(f.ticket, "round1", sound));
    assertFalse(f.output.event(f.ticket, "round2", sound));
    assertEquals(2, f.submitted.size());
    f.deliver(0);
    f.deliver(1);
    assertTrue(f.output.event(f.ticket, "round1", sound));
    assertTrue(f.output.event(f.ticket, "round1", sound));
    assertTrue(f.output.event(f.ticket, "round2", sound));
    assertEquals(2, f.submitted.size());
    assertThrows(
        IllegalArgumentException.class,
        () -> f.output.event(f.ticket, "round1", LegacyPacketFactory.destroy(1)));
  }

  @Test
  public void completedEventHistoryLeavesPollingWhileRetriesAndTimeoutsStayOwned() throws Exception {
    Fixture f = new Fixture();
    for (int i = 0; i < 2000; i++) {
      Packet<?> packet = LegacyPacketFactory.openBook();
      assertFalse(f.output.event(f.ticket, "completed/" + i, packet));
      f.deliver(i);
    }
    assertEquals(2000, pendingOffers(f));
    f.output.tick(1);
    assertEquals(0, pendingOffers(f));
    assertEquals(2000, f.output.ownedOffers());
    assertTrue(f.output.event(f.ticket, "completed/0", LegacyPacketFactory.openBook()));
    assertEquals(2000, f.submitted.size());

    Packet<?> retry = LegacyPacketFactory.openBook();
    assertFalse(f.output.event(f.ticket, "retry", retry));
    assertTrue(f.output.cancelBeforeEncoding(f.ticket, retry));
    f.output.tick(2);
    assertEquals(0, pendingOffers(f));
    assertFalse(f.output.event(f.ticket, "retry", retry));
    assertEquals(1, pendingOffers(f));
    f.output.tick(11);
    assertEquals(1, f.failures.size());
    assertEquals(0, pendingOffers(f));
    f.output.tick(12);
    assertEquals(1, f.failures.size());
    assertThrows(IllegalStateException.class, () -> f.output.delivery(f.ticket, retry));
    assertTrue(f.output.event(f.ticket, "completed/1999", LegacyPacketFactory.openBook()));
    assertEquals(2002, f.submitted.size());
  }

  private static int pendingOffers(Fixture fixture) throws Exception {
    java.lang.reflect.Field scopesField = AcknowledgedPacketOutput.class.getDeclaredField("scopes");
    scopesField.setAccessible(true);
    Object scope = ((Map<?, ?>) scopesField.get(fixture.output)).get(fixture.ticket);
    java.lang.reflect.Field pendingField = scope.getClass().getDeclaredField("pending");
    pendingField.setAccessible(true);
    return ((Set<?>) pendingField.get(scope)).size();
  }

  @Test
  public void definitiveSubmissionRefusalRetriesButCancellationCannotResetTimeoutForever() {
    Fixture f = new Fixture();
    f.refuse = true;
    Packet<?> packet = LegacyPacketFactory.destroy(1);
    assertFalse(f.output.state(f.ticket, packet));
    f.output.tick(9);
    assertFalse(f.output.state(f.ticket, packet));
    assertEquals(2, f.submitted.size());
    f.output.tick(10);
    assertThrows(IllegalStateException.class, () -> f.output.state(f.ticket, packet));
    assertEquals(1, f.failures.size());
    assertEquals(2, f.submitted.size());
    f.output.tick(11);
    assertEquals(1, f.failures.size());
  }

  @Test
  public void pendingTimeoutDoesNotResubmitAndOldUnknownDeliveryCannotBeCalledDiscarded() {
    Fixture f = new Fixture();
    Packet<?> packet = LegacyPacketFactory.destroy(1);
    assertFalse(f.output.state(f.ticket, packet));
    f.output.tick(10);
    assertEquals(1, f.failures.size());
    assertTrue(f.failures.get(0).getMessage().contains("PacketPlayOutEntityDestroy"));
    assertTrue(f.failures.get(0).getMessage().contains("output=false observed=false post=false written=false"));
    assertEquals(1, f.submitted.size());
    f.active = false;
    f.output.expire(f.ticket);
    assertThrows(IllegalStateException.class, () -> f.output.oldDelivery(f.ticket, packet));
    assertThrows(IllegalArgumentException.class, () -> f.output.release(f.ticket, false));
    f.output.release(f.ticket, true);
    assertEquals(0, f.output.ownedOffers());
  }

  @Test
  public void oldWorldReceiptHasThreeActualOutcomesAndCannotSubmitNewOldPayloads() {
    for (boolean encoded : Arrays.asList(false, true)) {
      Fixture f = new Fixture();
      Packet<?> packet = LegacyPacketFactory.destroy(1);
      assertFalse(f.output.state(f.ticket, packet));
      PacketWriteReceipt r = f.receipts.get(0);
      byte[] bytes = f.encode(packet);
      if (encoded) assertTrue(r.output(bytes));
      f.active = false;
      f.output.expire(f.ticket);
      assertEquals(LegacyCorpseProjection.Delivery.PENDING, f.output.oldDelivery(f.ticket, packet));
      if (encoded) {
        assertTrue(r.observed(bytes));
        r.post(true);
        r.written(true, null);
      } else assertFalse(r.output(bytes));
      assertEquals(
          encoded
              ? LegacyCorpseProjection.Delivery.DELIVERED
              : LegacyCorpseProjection.Delivery.DISCARDED,
          f.output.oldDelivery(f.ticket, packet));
      assertFalse(f.output.state(f.ticket, packet));
      assertEquals(1, f.submitted.size());
      f.output.release(f.ticket, false);
      assertEquals(0, f.output.ownedOffers());
    }
  }

  @Test
  public void mutableOfferedNativePacketCannotBeSubmittedAgainUnderAnotherPayload()
      throws Exception {
    Fixture f = new Fixture();
    Packet<?> packet = LegacyPacketFactory.destroy(1);
    assertFalse(f.output.state(f.ticket, packet));
    java.lang.reflect.Field ids = packet.getClass().getDeclaredField("a");
    ids.setAccessible(true);
    ((int[]) ids.get(packet))[0] = 2;
    assertThrows(IllegalStateException.class, () -> f.output.state(f.ticket, packet));
    assertEquals(1, f.submitted.size());
    assertEquals(1, f.failures.size());
  }

  @Test
  public void actualOfferLedgerDrivesSidebarLatestViewAndCarriesPendingOldObjective() {
    Fixture f = new Fixture();
    LegacySidebar board = new LegacySidebar("latest", p -> f.output.state(f.ticket, p));
    assertFalse(board.update(1, "old-title", Collections.singletonList("old-row")));
    assertFalse(board.update(2, "new-title", Collections.singletonList("new-row")));
    assertEquals(1, f.submitted.size());
    f.deliver(0);
    while (!board.flush()) f.deliver(f.receipts.size() - 1);
    assertEquals(5, f.submitted.size()); // Old create, new title, only new team/score, display.
    while (!board.close()) f.deliver(f.receipts.size() - 1);
    assertEquals(0, f.output.ownedOffers());

    Fixture source = new Fixture(), target = new Fixture();
    LegacySidebar pending =
        new LegacySidebar("pending", p -> source.output.state(source.ticket, p));
    assertFalse(pending.update(1, "old", Collections.singletonList("row")));
    PacketWriteReceipt r = source.receipts.get(0);
    byte[] bytes = source.encode(source.submitted.get(0));
    assertTrue(r.output(bytes)); // Encoded before the world transfer; write outcome still pending.
    source.active = false;
    source.output.expire(source.ticket);
    pending.prepareHandoff();
    assertFalse(pending.settlePrevious(p -> source.output.oldDelivery(source.ticket, p)));
    assertTrue(r.observed(bytes));
    r.post(true);
    r.written(true, null);
    assertTrue(pending.settlePrevious(p -> source.output.oldDelivery(source.ticket, p)));
    assertFalse(pending.closeWith(p -> target.output.state(target.ticket, p)));
    target.deliver(0);
    assertTrue(pending.closeWith(p -> target.output.state(target.ticket, p)));
    assertEquals(1, target.submitted.size());
    assertTrue(target.submitted.get(0) instanceof PacketPlayOutScoreboardObjective);
    source.output.release(source.ticket, false);
  }

  @Test
  public void ownerThreadAndSubmissionReentrancyCannotCreateAdditionalOffers() throws Exception {
    Fixture f = new Fixture();
    Packet<?> packet = LegacyPacketFactory.destroy(1);
    f.onSubmit =
        () -> assertThrows(IllegalArgumentException.class, () -> f.output.state(f.ticket, packet));
    assertFalse(f.output.state(f.ticket, packet));
    assertEquals(1, f.submitted.size());
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread thread =
        new Thread(
            () -> {
              try {
                f.output.tick(1);
              } catch (Throwable e) {
                error.set(e);
              }
            });
    thread.start();
    thread.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    assertThrows(IllegalArgumentException.class, () -> f.output.tick(-1));
  }
}

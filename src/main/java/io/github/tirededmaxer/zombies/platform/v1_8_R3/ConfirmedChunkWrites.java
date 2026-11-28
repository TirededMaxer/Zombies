package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.server.v1_8_R3.*;

/** Passive, worker-safe chunk evidence, committed by the owner in actual encoder order. */
public final class ConfirmedChunkWrites implements AutoCloseable {
  public final class Sample {
    public final PacketWriteReceipt receipt;
    private final byte[] wire;
    private final NativeChunkPackets.Batch batch;
    private final boolean respawn;
    private final long offeredAt;
    private boolean encoded;

    private Sample(Packet<?> packet) {
      wire = ProtocolPacketOutput.wire(packet);
      respawn = packet.getClass() == PacketPlayOutRespawn.class;
      batch = respawn ? null : decoder.snapshot(packet);
      offeredAt = serviceTick;
      // A stale observer may still certify old traffic. It must never suppress vanilla traffic.
      receipt = new PacketWriteReceipt(wire, () -> true);
    }

    public boolean output(byte[] bytes) {
      synchronized (lock) {
        if (closed) return false;
        if (!receipt.output(bytes)) return false;
        encoded = true;
        order.addLast(this);
        return true;
      }
    }

    public byte[] expectedWire() {
      return wire.clone();
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Object lock = new Object();
  private final ClientChunkTracker tracker;
  private final ClientChunkTracker.Ticket ticket;
  private final ClientChunkTracker.DeliveryEpoch epoch;
  private final NativeChunkPackets decoder = new NativeChunkPackets();
  private final BooleanSupplier inWorld;
  private final Consumer<Throwable> failed;
  private final Set<Sample> pending = Collections.newSetFromMap(new IdentityHashMap<>());
  private final Deque<Sample> order = new ArrayDeque<>();
  private long serviceTick;
  private boolean closed;

  public ConfirmedChunkWrites(
      ClientChunkTracker tracker,
      ClientChunkTracker.Ticket ticket,
      boolean alreadyInWorld,
      BooleanSupplier inWorld,
      Consumer<Throwable> failed) {
    this.tracker = Objects.requireNonNull(tracker);
    this.ticket = Objects.requireNonNull(ticket);
    this.epoch = new ClientChunkTracker.DeliveryEpoch(ticket, alreadyInWorld);
    this.inWorld = Objects.requireNonNull(inWorld);
    this.failed = Objects.requireNonNull(failed);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Confirmed chunk writes off owner thread");
  }

  /** Snapshot at MONITOR; never reads Bukkit or queues another native packet. */
  public Sample offer(Packet<?> packet) {
    synchronized (lock) {
      if (closed) return null;
      Checks.require(pending.size() < 4096, "Chunk witness backlog exceeded");
      Sample sample = new Sample(Objects.requireNonNull(packet));
      pending.add(sample);
      return sample;
    }
  }

  /** Poll on service time even while the game is paused or waiting for a Respawn barrier. */
  public void tick(long now) {
    primary();
    Throwable fault = null;
    synchronized (lock) {
      Checks.require(now >= serviceTick, "Chunk witness time moved backwards");
      serviceTick = now;
      if (closed) return;
      if (!tracker.current(ticket)) {
        abandon();
        return;
      }
      Iterator<Sample> iterator = pending.iterator();
      while (iterator.hasNext()) {
        Sample sample = iterator.next();
        if (sample.receipt.state() == PacketWriteReceipt.State.PENDING
            && now - sample.offeredAt >= 600)
          sample.receipt.fail(new IllegalStateException("Chunk write evidence timed out"));
        if (sample.receipt.state() == PacketWriteReceipt.State.FAILED) {
          fault = sample.receipt.failure();
          break;
        }
        if (!sample.encoded && sample.receipt.state() == PacketWriteReceipt.State.DISCARDED)
          iterator.remove();
      }
      if (fault == null) {
        try {
          while (!order.isEmpty()) {
            Sample sample = order.peekFirst();
            if (sample.receipt.state() == PacketWriteReceipt.State.PENDING) break;
            Checks.require(
                sample.receipt.state() == PacketWriteReceipt.State.DELIVERED,
                "Encoded chunk outcome is not delivered");
            order.removeFirst();
            pending.remove(sample);
            if (sample.respawn) {
              Checks.require(epoch.respawnWritten(), "Unprepared respawn invalidated chunk epoch");
            } else if (epoch.ready()) {
              Checks.require(inWorld.getAsBoolean(), "Confirmed chunk frame expired");
              // Empty bulk packets carry no column, and must not lock out a second Respawn.
              if (!sample.batch.columns.isEmpty()) {
                Checks.require(epoch.chunkWritten(), "Chunk barrier invalidated");
                tracker.observed(ticket, sample.batch);
              }
            }
            // Queued old-world chunks before the prepared Respawn are ignored, not retransmitted.
          }
        } catch (RuntimeException failure) {
          fault = failure;
        }
      }
      if (fault != null) {
        abandon();
      }
    }
    if (fault != null) {
      try {
        failed.accept(fault);
      } finally {
        tracker.close(ticket);
      }
    }
  }

  private void abandon() {
    closed = true;
    epoch.abandon();
    for (Sample sample : pending)
      sample.receipt.fail(new IllegalStateException("Chunk observation scope released"));
    order.clear();
    pending.clear();
  }

  public int pending() {
    synchronized (lock) {
      return pending.size();
    }
  }

  @Override
  public void close() {
    primary();
    synchronized (lock) {
      abandon();
    }
  }
}

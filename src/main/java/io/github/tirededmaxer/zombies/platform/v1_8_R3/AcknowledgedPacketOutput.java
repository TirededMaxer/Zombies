package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.server.v1_8_R3.*;

/** Owner-thread state/event offers backed by worker-safe encoding and actual write receipts. */
public final class AcknowledgedPacketOutput {
  public interface Port {
    boolean current(ClientChunkTracker.Ticket ticket);

    /** Published immutable scope validity only; never inspect Bukkit from a worker. */
    boolean active(ClientChunkTracker.Ticket ticket);

    byte[] encode(Packet<?> packet);

    /** True means submitted, never delivered. A refused submission must not have been enqueued. */
    boolean submit(ClientChunkTracker.Ticket ticket, Packet<?> packet, PacketWriteReceipt receipt);
  }

  private static final class Payload {
    final Class<?> type;
    final byte[] bytes;

    Payload(Packet<?> packet, byte[] bytes) {
      type = packet.getClass();
      this.bytes = bytes.clone();
    }

    @Override
    public boolean equals(Object value) {
      return value instanceof Payload
          && type == ((Payload) value).type
          && Arrays.equals(bytes, ((Payload) value).bytes);
    }

    @Override
    public int hashCode() {
      return 31 * type.hashCode() + Arrays.hashCode(bytes);
    }
  }

  private static final class Slot {
    final ClientChunkTracker.Ticket ticket;
    final Payload payload;
    final long firstTick;
    Packet<?> packet;
    PacketWriteReceipt receipt;
    boolean reported;

    Slot(ClientChunkTracker.Ticket ticket, Packet<?> packet, Payload payload, long tick) {
      this.ticket = ticket;
      this.packet = packet;
      this.payload = payload;
      firstTick = tick;
    }
  }

  private static final class Scope {
    final Map<Payload, Slot> states = new LinkedHashMap<>();
    final Map<String, Slot> events = new LinkedHashMap<>();
    final IdentityHashMap<Packet<?>, Slot> identities = new IdentityHashMap<>();
    final Set<Slot> pending = Collections.newSetFromMap(new IdentityHashMap<>());
    boolean expired;
  }

  private final Thread owner = Thread.currentThread();
  private final Port port;
  private final long timeout;
  private final BiConsumer<ClientChunkTracker.Ticket, Throwable> failures;
  private final IdentityHashMap<ClientChunkTracker.Ticket, Scope> scopes = new IdentityHashMap<>();
  private long tick;
  private boolean busy;

  public AcknowledgedPacketOutput(
      Port port,
      long timeoutServiceTicks,
      BiConsumer<ClientChunkTracker.Ticket, Throwable> failures) {
    this.port = Objects.requireNonNull(port);
    Checks.require(timeoutServiceTicks > 0, "Invalid packet receipt timeout");
    timeout = timeoutServiceTicks;
    this.failures = Objects.requireNonNull(failures);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Packet output thread/reentrancy");
  }

  /** Stateful projections coalesce equal payloads; event packets require an explicit event ID. */
  public boolean state(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    Objects.requireNonNull(ticket);
    Objects.requireNonNull(packet);
    Checks.require(
        !(packet instanceof PacketPlayOutChat)
            && !(packet instanceof PacketPlayOutTitle)
            && !(packet instanceof PacketPlayOutNamedSoundEffect)
            && !(packet instanceof PacketPlayOutWorldParticles)
            && !(packet instanceof PacketPlayOutCustomPayload),
        "Transient packet requires event identity");
    return offer(ticket, null, packet);
  }

  /** Equal event IDs are idempotent; different IDs play independently even with identical bytes. */
  public boolean event(ClientChunkTracker.Ticket ticket, String eventId, Packet<?> packet) {
    primary();
    Checks.require(eventId != null && !eventId.isEmpty(), "Missing packet event identity");
    Objects.requireNonNull(ticket);
    Objects.requireNonNull(packet);
    return offer(ticket, eventId, packet);
  }

  private boolean offer(ClientChunkTracker.Ticket ticket, String eventId, Packet<?> packet) {
    Scope scope = scopes.get(ticket);
    if ((scope != null && scope.expired) || !port.current(ticket)) return false;
    busy = true;
    try {
      if (scope == null) {
        scope = new Scope();
        scopes.put(ticket, scope);
      }
      Payload payload = new Payload(packet, port.encode(packet));
      Slot owned = scope.identities.get(packet);
      if (owned != null && !owned.payload.equals(payload)) {
        owned.receipt.fail(new IllegalStateException("Offered native packet mutated"));
        inspect(owned);
        throw new IllegalStateException("Offered native packet mutated");
      }
      Slot slot = eventId == null ? scope.states.get(payload) : scope.events.get(eventId);
      if (slot != null)
        Checks.require(slot.payload.equals(payload), "Packet event identity reused");
      else {
        slot = new Slot(ticket, packet, payload, tick);
        if (eventId == null) scope.states.put(payload, slot);
        else scope.events.put(eventId, slot);
      }
      if (slot.receipt == null || slot.receipt.state() == PacketWriteReceipt.State.DISCARDED) {
        if (tick - slot.firstTick >= timeout) {
          if (slot.receipt == null)
            slot.receipt = new PacketWriteReceipt(payload.bytes, () -> false);
          slot.receipt = failedReceipt(slot, "Packet submission/cancellation timeout");
        } else {
          // Retrying a definitive discard is safe; unknown pending writes are never resubmitted.
          scope.identities.remove(slot.packet);
          slot.packet = packet;
          slot.receipt = new PacketWriteReceipt(slot.payload.bytes, () -> port.active(ticket));
          scope.pending.add(slot);
          scope.identities.put(packet, slot);
          try {
            if (!port.submit(ticket, packet, slot.receipt)) slot.receipt.discard();
          } catch (RuntimeException failure) {
            slot.receipt.fail(failure);
          }
        }
      }
      inspect(slot);
      if (slot.receipt.state() == PacketWriteReceipt.State.FAILED)
        throw new IllegalStateException("Unconfirmed packet delivery", slot.receipt.failure());
      if (slot.receipt.state() != PacketWriteReceipt.State.DELIVERED) return false;
      if (eventId == null) {
        scope.states.remove(payload);
        scope.identities.remove(slot.packet);
        scope.pending.remove(slot);
      }
      return true;
    } finally {
      busy = false;
    }
  }

  private PacketWriteReceipt failedReceipt(Slot slot, String reason) {
    PacketWriteReceipt receipt = new PacketWriteReceipt(slot.payload.bytes, () -> false);
    receipt.fail(new IllegalStateException(reason));
    return receipt;
  }

  private void inspect(Slot slot) {
    if (slot.receipt.state() == PacketWriteReceipt.State.PENDING
        && tick - slot.firstTick >= timeout)
      slot.receipt.fail(new IllegalStateException(
          "Packet write evidence timeout: " + slot.payload.type.getSimpleName()
              + " viewer=" + slot.ticket.frame.viewer + " " + slot.receipt.progress()));
    if (slot.receipt.state() == PacketWriteReceipt.State.FAILED && !slot.reported) {
      slot.reported = true;
      failures.accept(slot.ticket, slot.receipt.failure());
    }
  }

  public void tick(long serviceTick) {
    primary();
    Checks.require(serviceTick >= tick, "Old packet service tick");
    tick = serviceTick;
    busy = true;
    try {
      for (Scope scope : scopes.values()) {
        // Completed events retain their identities for idempotency, but need no polling.
        for (Iterator<Slot> it = scope.pending.iterator(); it.hasNext();) {
          Slot slot = it.next();
          inspect(slot);
          if (slot.receipt.state() != PacketWriteReceipt.State.PENDING) it.remove();
        }
      }
    } finally {
      busy = false;
    }
  }

  /** Platform must publish inactive before expiring: late encoding cannot enter a new world. */
  public void expire(ClientChunkTracker.Ticket ticket) {
    primary();
    Scope scope = scopes.get(ticket);
    if (scope != null) scope.expired = true;
  }

  public LegacyCorpseProjection.Delivery oldDelivery(
      ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    Scope scope = scopes.get(ticket);
    Slot slot = scope == null ? null : scope.identities.get(packet);
    Checks.require(slot != null && scope.expired, "Unknown/unexpired packet receipt");
    return delivery(ticket, packet);
  }

  /** Read only: never submits another attempt after a definitive refusal. */
  public LegacyCorpseProjection.Delivery delivery(
      ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    Scope scope = scopes.get(ticket);
    Slot slot = scope == null ? null : scope.identities.get(packet);
    Checks.require(slot != null, "Unknown packet receipt");
    busy = true;
    try {
      inspect(slot);
      switch (slot.receipt.state()) {
        case DELIVERED:
          return LegacyCorpseProjection.Delivery.DELIVERED;
        case DISCARDED:
          return LegacyCorpseProjection.Delivery.DISCARDED;
        case FAILED:
          throw new IllegalStateException("Unknown old packet delivery", slot.receipt.failure());
        default:
          return LegacyCorpseProjection.Delivery.PENDING;
      }
    } finally {
      busy = false;
    }
  }

  public void release(ClientChunkTracker.Ticket ticket, boolean disconnected) {
    primary();
    Scope scope = scopes.get(ticket);
    if (scope == null) return;
    Checks.require(scope.expired || disconnected, "Live packet scope release");
    if (!disconnected) {
      for (Slot slot : scope.states.values())
        Checks.require(
            slot.receipt.state() == PacketWriteReceipt.State.DELIVERED
                || slot.receipt.state() == PacketWriteReceipt.State.DISCARDED,
            "Packet scope still uncertain");
      for (Slot slot : scope.events.values())
        Checks.require(
            slot.receipt.state() == PacketWriteReceipt.State.DELIVERED
                || slot.receipt.state() == PacketWriteReceipt.State.DISCARDED,
            "Packet event still uncertain");
    }
    scopes.remove(ticket);
  }

  public boolean cancelBeforeEncoding(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    Scope scope = scopes.get(ticket);
    Slot slot = scope == null ? null : scope.identities.get(packet);
    Checks.require(slot != null, "Unknown packet cancellation");
    return slot.receipt.cancelBeforeEncoding();
  }

  /** Unoffered or released scopes own nothing; offered packets need a conclusive receipt. */
  public boolean retireEvent(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    Scope scope = scopes.get(ticket);
    Slot slot = scope == null ? null : scope.identities.get(packet);
    if (slot == null) return true;
    slot.receipt.cancelBeforeEncoding();
    inspect(slot);
    PacketWriteReceipt.State state = slot.receipt.state();
    if (state == PacketWriteReceipt.State.FAILED)
      throw new IllegalStateException("Unknown retired packet delivery", slot.receipt.failure());
    return state == PacketWriteReceipt.State.DELIVERED
        || state == PacketWriteReceipt.State.DISCARDED;
  }

  public int ownedOffers() {
    primary();
    int result = 0;
    for (Scope scope : scopes.values()) result += scope.states.size() + scope.events.size();
    return result;
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Per-viewer world epoch. Known requires the confirmed write bridge, not client rendering ACK. */
public final class ClientChunkTracker {
  public static final class Ticket {
    public final LegacyPacketSender.Frame frame;
    public final long epoch;

    private Ticket(LegacyPacketSender.Frame frame, long epoch) {
      this.frame = frame;
      this.epoch = epoch;
    }
  }

  /** Network-thread barrier prepared by owner before teleport; no Bukkit/world calls. */
  public static final class DeliveryEpoch {
    public final Ticket ticket;
    private boolean ready, wroteChunk, invalid;

    public DeliveryEpoch(Ticket ticket, boolean alreadyInWorld) {
      this.ticket = Objects.requireNonNull(ticket);
      ready = alreadyInWorld;
    }

    public synchronized boolean ready() {
      return ready && !invalid;
    }

    public synchronized boolean respawnWritten() {
      // Same-dimension world transfer may send two Respawn packets before any chunk.
      if (invalid || wroteChunk) {
        invalid = true;
        ready = false;
        return false;
      }
      ready = true;
      return true;
    }

    public synchronized boolean chunkWritten() {
      if (!ready || invalid) return false;
      wroteChunk = true;
      return true;
    }

    public synchronized void abandon() {
      invalid = true;
      ready = false;
    }
  }

  private static final class Viewer {
    final Ticket ticket;
    final Set<Long> known = new HashSet<>();
    Object resourceOwner;

    Viewer(Ticket ticket) {
      this.ticket = ticket;
    }
  }

  private static final class Namespaces {
    final long connection;
    final Map<String, Object> owners = new HashMap<>();

    Namespaces(long connection) {
      this.connection = connection;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Map<UUID, Viewer> viewers = new LinkedHashMap<>();
  private final Map<UUID, Namespaces> namespaces = new HashMap<>();
  private final BiConsumer<Ticket, List<NativeChunkPackets.Column>> changed;
  private long sequence;

  public ClientChunkTracker(BiConsumer<Ticket, List<NativeChunkPackets.Column>> changed) {
    this.changed = Objects.requireNonNull(changed);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Chunk tracker off owner thread");
  }

  private static long key(int x, int z) {
    return ((long) x << 32) | (z & 0xffffffffL);
  }

  /** New ticket even for A -> B -> A with otherwise equal Frame values. */
  public Ticket open(LegacyPacketSender.Frame frame) {
    primary();
    Objects.requireNonNull(frame);
    Viewer old = viewers.get(frame.viewer);
    Namespaces bank = namespaces.get(frame.viewer);
    Checks.require(
        (old == null || frame.connection >= old.ticket.frame.connection)
            && (bank == null || frame.connection >= bank.connection),
        "Old connection cannot replace viewer epoch");
    Ticket ticket = new Ticket(frame, Math.addExact(sequence, 1));
    sequence = ticket.epoch;
    viewers.put(frame.viewer, new Viewer(ticket));
    if (bank == null || bank.connection != frame.connection)
      namespaces.put(frame.viewer, new Namespaces(frame.connection));
    return ticket;
  }

  public void reserveNamespace(Ticket ticket, String name, Object owner) {
    primary();
    Objects.requireNonNull(name);
    Objects.requireNonNull(owner);
    Checks.require(current(ticket), "Expired namespace scope");
    Viewer viewer = viewers.get(ticket.frame.viewer);
    Checks.require(
        viewer.resourceOwner == null || viewer.resourceOwner == owner,
        "Viewer resource owner already registered");
    Namespaces bank = namespaces.get(ticket.frame.viewer);
    Object occupied = bank.owners.get(name);
    Checks.require(occupied == null || occupied == owner, "Private sidebar namespace still owned");
    bank.owners.put(name, owner);
    viewer.resourceOwner = owner;
  }

  public boolean releaseNamespace(Ticket ticket, String name, Object owner) {
    primary();
    Namespaces bank = namespaces.get(ticket.frame.viewer);
    if (bank == null
        || bank.connection != ticket.frame.connection
        || bank.owners.get(name) != owner) return false;
    bank.owners.remove(name);
    Viewer viewer = viewers.get(ticket.frame.viewer);
    if (viewer != null
        && viewer.ticket == ticket
        && viewer.resourceOwner == owner
        && bank.owners.values().stream().noneMatch(held -> held == owner))
      viewer.resourceOwner = null;
    return true;
  }

  public boolean current(Ticket ticket) {
    primary();
    Objects.requireNonNull(ticket);
    Viewer viewer = viewers.get(ticket.frame.viewer);
    return viewer != null && viewer.ticket == ticket;
  }

  public boolean observed(Ticket ticket, NativeChunkPackets.Batch batch) {
    primary();
    Objects.requireNonNull(batch);
    if (!current(ticket)) return false;
    Viewer viewer = viewers.get(ticket.frame.viewer);
    for (NativeChunkPackets.Column column : batch.columns) {
      if (column.kind == NativeChunkPackets.Kind.FULL) viewer.known.add(key(column.x, column.z));
      else if (column.kind == NativeChunkPackets.Kind.UNLOAD)
        viewer.known.remove(key(column.x, column.z));
    }
    // Full resend still invalidates virtual beds even if the column was already known.
    changed.accept(ticket, batch.columns);
    return true;
  }

  public boolean known(Ticket ticket, int x, int z) {
    primary();
    return current(ticket) && viewers.get(ticket.frame.viewer).known.contains(key(x, z));
  }

  public boolean knownAt(Ticket ticket, Vec3 position) {
    primary();
    Objects.requireNonNull(position);
    double x = Math.floor(position.x / 16), z = Math.floor(position.z / 16);
    Checks.require(
        x >= Integer.MIN_VALUE
            && x <= Integer.MAX_VALUE
            && z >= Integer.MIN_VALUE
            && z <= Integer.MAX_VALUE,
        "Chunk coordinate overflow");
    return known(ticket, (int) x, (int) z);
  }

  public boolean close(Ticket ticket) {
    primary();
    if (!current(ticket)) return false;
    viewers.remove(ticket.frame.viewer);
    Namespaces bank = namespaces.get(ticket.frame.viewer);
    if (bank != null && bank.owners.isEmpty()) namespaces.remove(ticket.frame.viewer);
    return true;
  }

  public int count(Ticket ticket) {
    primary();
    return current(ticket) ? viewers.get(ticket.frame.viewer).known.size() : 0;
  }
}

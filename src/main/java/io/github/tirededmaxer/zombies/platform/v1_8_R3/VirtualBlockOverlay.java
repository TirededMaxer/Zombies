package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;

/** One ticket's cosmetic bed references. Port exposes reads and sends, never a world write. */
public final class VirtualBlockOverlay {
  public interface Port {
    boolean current(ClientChunkTracker.Ticket ticket);

    boolean known(ClientChunkTracker.Ticket ticket, BlockPos position);

    /** Tile entities and non-owned/unloaded geometry must be rejected. */
    boolean permitted(ClientChunkTracker.Ticket ticket, BlockPos position);

    LegacyBlockState live(ClientChunkTracker.Ticket ticket, BlockPos position);

    boolean send(ClientChunkTracker.Ticket ticket, LegacyBlockState state);
  }

  private static final class Cell {
    final BlockPos position;
    final Map<Long, LegacyBlockState> refs = new LinkedHashMap<>();
    LegacyBlockState sent, pending;
    long epoch, offeredEpoch;
    boolean everOffered;

    Cell(BlockPos position) {
      this.position = position;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ClientChunkTracker.Ticket ticket;
  private final Port port;
  private final Map<BlockPos, Cell> cells = new TreeMap<>();
  private final Map<Long, List<LegacyBlockState>> owners = new LinkedHashMap<>();
  private final Map<Long, List<LegacyBlockState>> releasing = new LinkedHashMap<>();
  private boolean closed, closing, busy;

  public VirtualBlockOverlay(ClientChunkTracker.Ticket ticket, Port port) {
    this.ticket = Objects.requireNonNull(ticket);
    this.port = Objects.requireNonNull(port);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Virtual blocks thread/reentrancy");
  }

  /**
   * Whole pair preflight; incompatible occupied state returns false so renderer can select another
   * pair.
   */
  public boolean acquire(long id, List<LegacyBlockState> requested) {
    primary();
    Checks.require(id >= 0 && requested != null && requested.size() == 2, "Invalid bed lease");
    List<LegacyBlockState> copy = Collections.unmodifiableList(new ArrayList<>(requested));
    Set<BlockPos> unique = new HashSet<>();
    for (LegacyBlockState block : copy) {
      Objects.requireNonNull(block);
      Checks.require(
          block.id == 26
              && unique.add(block.position)
              && ((block.data >= 0 && block.data <= 3) || (block.data >= 12 && block.data <= 15)),
          "Invalid virtual bed state");
      Checks.require(
          block.position.y >= 0
              && block.position.y <= 255
              && block.position.x >= -33554432
              && block.position.x <= 33554431
              && block.position.z >= -33554432
              && block.position.z <= 33554431,
          "Bed block range");
    }
    int facing = copy.get(0).data;
    Checks.require(facing <= 3 && copy.get(1).data == (facing | 12), "Invalid bed parts");
    int[] dx = {0, -1, 0, 1}, dz = {1, 0, -1, 0};
    BlockPos foot = copy.get(0).position;
    Checks.require(
        copy.get(1)
            .position
            .equals(
                new BlockPos(
                    Math.addExact(foot.x, dx[facing]), foot.y, Math.addExact(foot.z, dz[facing]))),
        "Detached bed head");
    Checks.require(!releasing.containsKey(id), "Bed owner is retiring");
    busy = true;
    try {
      return acquireChecked(id, copy);
    } finally {
      busy = false;
    }
  }

  private boolean acquireChecked(long id, List<LegacyBlockState> copy) {
    if (closed || closing || !port.current(ticket)) return false;
    List<LegacyBlockState> previous = owners.get(id);
    if (previous != null) Checks.require(previous.equals(copy), "Bed lease identity reused");
    for (LegacyBlockState block : copy) {
      if (!port.known(ticket, block.position) || !port.permitted(ticket, block.position))
        return false;
      Cell cell = cells.get(block.position);
      if (cell != null
          && !cell.refs.isEmpty()
          && !cell.refs.values().iterator().next().equals(block)) return false;
    }
    owners.put(id, copy);
    for (LegacyBlockState block : copy) {
      Cell cell = cells.computeIfAbsent(block.position, Cell::new);
      cell.refs.put(id, block);
    }
    reconcile();
    return readyChecked(id); // An unrelated unloaded bed must not block this known pair.
  }

  public boolean release(long id) {
    primary();
    List<LegacyBlockState> old = owners.remove(id);
    if (old != null) {
      releasing.put(id, old);
      for (LegacyBlockState block : old) cells.get(block.position).refs.remove(id);
    } else if (!releasing.containsKey(id)) return true;
    flush();
    return !releasing.containsKey(id);
  }

  private boolean flush(Cell cell) {
    if (!port.known(ticket, cell.position)) return false;
    if (cell.pending != null) {
      if (!port.send(ticket, cell.pending)) return false;
      cell.sent = cell.offeredEpoch == cell.epoch ? cell.pending : null;
      cell.pending = null;
    }
    if (cell.refs.isEmpty() && !cell.everOffered) {
      cells.remove(cell.position);
      return true;
    }
    LegacyBlockState desired;
    if (cell.refs.isEmpty()) {
      desired = Objects.requireNonNull(port.live(ticket, cell.position));
      Checks.require(desired.position.equals(cell.position), "Live restore position mismatch");
    } else {
      Checks.require(port.permitted(ticket, cell.position), "Virtual bed substrate became unsafe");
      desired = cell.refs.values().iterator().next();
    }
    if (!desired.equals(cell.sent)) {
      cell.pending = desired;
      cell.offeredEpoch = cell.epoch;
      cell.everOffered = true;
      if (!port.send(ticket, cell.pending)) return false;
      cell.sent = cell.pending;
      cell.pending = null;
    }
    if (cell.refs.isEmpty()) cells.remove(cell.position);
    return true;
  }

  public boolean flush() {
    primary();
    busy = true;
    try {
      return reconcile();
    } finally {
      busy = false;
    }
  }

  private boolean reconcile() {
    if (closed) return true;
    if (!port.current(ticket)) return false;
    boolean done = true;
    for (Cell cell : new ArrayList<>(cells.values())) if (!flush(cell)) done = false;
    releasing
        .entrySet()
        .removeIf(
            entry ->
                entry.getValue().stream()
                    .allMatch(
                        block -> {
                          Cell cell = cells.get(block.position);
                          return cell == null || !cell.refs.isEmpty();
                        }));
    if (closing && cells.isEmpty()) closed = true;
    return done;
  }

  /**
   * Full terrain or a real BLOCK_CHANGE overwrites the projection; stale acknowledgements can't
   * certify it.
   */
  public void terrainChanged(ClientChunkTracker.Ticket source, Collection<BlockPos> positions) {
    primary();
    if (closed || source != ticket) return;
    for (BlockPos position : positions) {
      Cell cell = cells.get(position);
      if (cell != null) {
        cell.epoch = Math.addExact(cell.epoch, 1);
        cell.sent = null;
      }
    }
  }

  public void chunkChanged(
      ClientChunkTracker.Ticket source, List<NativeChunkPackets.Column> batch) {
    primary();
    if (closed || source != ticket) return;
    for (Cell cell : cells.values())
      for (NativeChunkPackets.Column column : batch)
        if (Math.floorDiv(cell.position.x, 16) == column.x
            && Math.floorDiv(cell.position.z, 16) == column.z) {
          cell.epoch = Math.addExact(cell.epoch, 1);
          cell.sent = null;
        }
  }

  public boolean ready(long id) {
    primary();
    return readyChecked(id);
  }

  private boolean readyChecked(long id) {
    List<LegacyBlockState> refs = owners.get(id);
    if (closed || refs == null || !port.current(ticket)) return false;
    for (LegacyBlockState block : refs) {
      Cell cell = cells.get(block.position);
      if (cell.pending != null || !block.equals(cell.sent) || !port.known(ticket, block.position))
        return false;
    }
    return true;
  }

  public boolean close() {
    primary();
    closing = true;
    releasing.putAll(owners);
    owners.clear();
    for (Cell cell : cells.values()) cell.refs.clear();
    return flush();
  }

  public void abandon() {
    primary();
    owners.clear();
    releasing.clear();
    cells.clear();
    closed = closing = true;
  }

  public int cells() {
    primary();
    return cells.size();
  }

  public boolean closed() {
    primary();
    return closed;
  }

  public ClientChunkTracker.Ticket scope() {
    primary();
    return ticket;
  }

  /** Read-only candidate check before an entity ID or Tab entry is created. */
  public boolean canAcquire(List<LegacyBlockState> blocks) {
    primary();
    if (closed || closing || blocks == null || blocks.size() != 2) return false;
    busy = true;
    try {
      if (!port.current(ticket)) return false;
      for (LegacyBlockState block : blocks) {
        if (!port.known(ticket, block.position) || !port.permitted(ticket, block.position))
          return false;
        Cell cell = cells.get(block.position);
        if (cell != null
            && !cell.refs.isEmpty()
            && !cell.refs.values().iterator().next().equals(block)) return false;
      }
      return true;
    } finally {
      busy = false;
    }
  }

  public String terrainRevision(long id) {
    primary();
    List<LegacyBlockState> pair = owners.get(id);
    if (pair == null) return null;
    return cells.get(pair.get(0).position).epoch + ":" + cells.get(pair.get(1).position).epoch;
  }
}

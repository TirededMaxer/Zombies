package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;
import java.util.function.Predicate;

/** Each physical connection has its own purchase price and open state. */
public final class DoorService {
  public static final class OpenEvent {
    public final UUID receipt;
    public final UUID actor;
    public final long connection, tick;
    public final String destinationRegion;
    public final String clickedDoor, unlockedRegion;
    public final Set<String> removedDoors;

    OpenEvent(
        UUID receipt,
        UUID a,
        long connection,
        long tick,
        String d,
        String destination,
        String r,
        Set<String> removed) {
      this.receipt = receipt;
      this.connection = connection;
      this.tick = tick;
      destinationRegion = destination;
      actor = a;
      clickedDoor = d;
      unlockedRegion = r;
      removedDoors = Collections.unmodifiableSet(new TreeSet<>(removed));
    }
  }

  private final SpatialDefinition spatial;
  private final CollisionWorld world;
  private final RegionGraph graph;
  private final TransactionService transactions;
  private final Predicate<String> keyAvailable;
  private final Set<String> removed = new TreeSet<>();
  private final List<OpenEvent> events = new ArrayList<>();

  public DoorService(
      SpatialDefinition spatial,
      CollisionWorld world,
      RegionGraph graph,
      TransactionService transactions) {
    this(spatial, world, graph, transactions, key -> false);
  }

  public DoorService(
      SpatialDefinition spatial,
      CollisionWorld world,
      RegionGraph graph,
      TransactionService transactions,
      Predicate<String> keyAvailable) {
    this.spatial = spatial;
    this.world = world;
    this.graph = graph;
    this.transactions = transactions;
    this.keyAvailable = Objects.requireNonNull(keyAvailable);
  }

  public boolean boundTo(SpatialDefinition spatial, RegionGraph regions) {
    return this.spatial == spatial && graph == regions;
  }

  public boolean physicallyOpen(String door) {
    return removed.contains(door);
  }

  /** Called while preparing a private world clone, before accepting players. */
  public void installBarriers() {
    for (SpatialDefinition.Door door : spatial.doors.values())
      for (LegacyBlockState state : door.closed) {
        Checks.require(world.chunkLoaded(Math.floorDiv(state.position.x, 16),
            Math.floorDiv(state.position.z, 16)), "Unloaded door during scene preparation");
        world.writeBlock(state);
      }
  }

  /** Scripted map unlock, with the same physical door and navigation state as a purchase. */
  public void unlockAutomatically(String region) {
    Checks.require(spatial.regions.containsKey(region), "Unknown automatic region");
    Set<String> changing = new TreeSet<>();
    Map<BlockPos, LegacyBlockState> undo = new LinkedHashMap<>();
    for (SpatialDefinition.Door door : spatial.doors.values())
      if (door.regions.contains(region) && !removed.contains(door.id)) {
        changing.add(door.id);
        for (LegacyBlockState expected : door.closed) {
          BlockPos p = expected.position;
          Checks.require(world.chunkLoaded(Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16)),
              "Unloaded automatic door");
          LegacyBlockState current = world.readBlock(p);
          Checks.require(current.equals(expected), "Changed automatic door geometry");
          undo.put(p, current);
        }
      }
    try {
      for (String id : changing)
        for (LegacyBlockState block : spatial.doors.get(id).opened) world.writeBlock(block);
    } catch (RuntimeException failure) {
      for (LegacyBlockState block : undo.values())
        try { world.writeBlock(block); } catch (RuntimeException rollback) { failure.addSuppressed(rollback); }
      throw failure;
    }
    graph.unlock(region);
    removed.addAll(changing);
    for (String id : changing) graph.openedDoor(id);
  }

  public List<OpenEvent> drainEvents() {
    List<OpenEvent> e = new ArrayList<>(events);
    events.clear();
    return Collections.unmodifiableList(e);
  }

  public TransactionService.Receipt open(
      UUID transaction, PlayerSession actor, String doorId, boolean actionsAllowed) {
    return open(transaction, actor, doorId, actionsAllowed, 0, 0);
  }

  public TransactionService.Receipt open(
      UUID transaction,
      PlayerSession actor,
      String doorId,
      boolean actionsAllowed,
      long connection,
      long tick) {
    Checks.nonnegative(connection, "door connection");
    Checks.nonnegative(tick, "door tick");
    SpatialDefinition.Door door = spatial.doors.get(doorId);
    long price = door == null ? 0 : door.price;
    return transactions.execute(
        transaction,
        actor.id + "/door/" + doorId,
        actor.wallet,
        price,
        new TransactionService.Mutation() {
          final Map<BlockPos, LegacyBlockState> undo = new LinkedHashMap<>();
          final Set<String> changing = new TreeSet<>();
          Set<String> oldRegions, oldRemoved;
          long oldRevision;
          String target, destination;

          public ReasonCode validate() {
            if (!actionsAllowed) return ReasonCode.WRONG_STATE;
            if (!actor.connected() || actor.life() != PlayerSession.LifeState.ALIVE)
              return ReasonCode.NOT_ALIVE;
            if (door == null) return ReasonCode.INVALID_TARGET;
            if (!door.purchasable) return ReasonCode.NOT_READY;
            if (removed.contains(doorId)) return ReasonCode.ALREADY_OWNED;
            if (door.requiredKey != null && !keyAvailable.test(door.requiredKey))
              return ReasonCode.NOT_READY;
            boolean prison = spatial.doors.values().stream().anyMatch(d -> d.requiredKey != null);
            Vec3 eye = actor.feet().add(new Vec3(0, 1.62, 0));
            double reach = prison ? 4.5 : 3;
            boolean nearby = prison ? door.closed.stream().anyMatch(block ->
                new Bounds(new Vec3(block.position.x, block.position.y, block.position.z),
                    new Vec3(block.position.x + 1, block.position.y + 1, block.position.z + 1))
                    .distanceSquared(eye) <= reach * reach)
                : actor.feet().distanceSquared(door.anchor) <= 9;
            if (!nearby) return ReasonCode.TOO_FAR;
            String from = graph.regionAt(actor.feet());
            if (prison && (from == null || !door.regions.contains(from))) {
              double nearest = Double.POSITIVE_INFINITY;
              for (String region : door.regions) {
                if (!graph.isOpen(region)) continue;
                for (BlockPos cell : spatial.regions.get(region).floorCells) {
                  Vec3 point = cell.center();
                  double side = door.normalAxis == 0 ? actor.feet().x - door.anchor.x : actor.feet().z - door.anchor.z;
                  double cellSide = door.normalAxis == 0 ? point.x - door.anchor.x : point.z - door.anchor.z;
                  double distance = point.distanceSquared(actor.feet());
                  if (side * cellSide > 0 && distance < nearest && distance <= 36) {
                    nearest = distance;
                    from = region;
                  }
                }
              }
            }
            if (from == null || !door.regions.contains(from) || !graph.isOpen(from))
              return ReasonCode.NOT_ACCESSIBLE;
            if (door.oneWayFrom != null && !door.oneWayFrom.equals(from))
              return ReasonCode.NOT_ACCESSIBLE;
            String other =
                door.regions.get(0).equals(from) ? door.regions.get(1) : door.regions.get(0);
            destination = other;
            target = graph.isOpen(other) ? null : other;
            oldRegions = graph.opened();
            oldRevision = graph.revision();
            oldRemoved = new TreeSet<>(removed);
            changing.add(doorId);
            for (String id : changing)
              for (LegacyBlockState expected : spatial.doors.get(id).closed) {
                BlockPos p = expected.position;
                if (!world.chunkLoaded(Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16)))
                  return ReasonCode.NOT_READY;
                LegacyBlockState current = world.readBlock(p);
                if (!current.equals(expected)) return ReasonCode.CONFIG_ERROR;
                undo.put(p, current);
              }
            return ReasonCode.OK;
          }

          public void commit() {
            for (String id : changing)
              for (LegacyBlockState state : spatial.doors.get(id).opened) world.writeBlock(state);
            if (target != null) graph.unlock(target);
            removed.addAll(changing);
            for (String id : changing) graph.openedDoor(id);
            events.add(
                new OpenEvent(
                    transaction,
                    actor.id,
                    connection,
                    tick,
                    doorId,
                    destination,
                    target,
                    changing));
          }

          public void rollback() {
            List<LegacyBlockState> blocks = new ArrayList<>(undo.values());
            Collections.reverse(blocks);
            RuntimeException fault = null;
            for (LegacyBlockState b : blocks)
              try {
                world.writeBlock(b);
              } catch (RuntimeException e) {
                if (fault == null) fault = e;
                else fault.addSuppressed(e);
              }
            graph.restoreDoors(oldRemoved);
            graph.restore(oldRegions, oldRevision);
            removed.clear();
            removed.addAll(oldRemoved);
            if (fault != null) throw fault;
          }
        });
  }
}

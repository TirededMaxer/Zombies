package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/**
 * Region identity uses real support faces near floor proxies, including multiple vertical tiers.
 */
public final class RegionGraph {
  private final SpatialDefinition spatial;
  private final CollisionWorld world;
  private final Map<Long, List<Cell>> byColumn = new HashMap<>();
  private final List<Cell> cells = new ArrayList<>();
  private final Set<String> opened = new TreeSet<>();
  private long revision;
  private final Set<String> openDoors = new TreeSet<>();

  public void openedDoor(String id) {
    Checks.require(spatial.doors.containsKey(id), "unknown door");
    if (openDoors.add(id)) revision++;
  }

  public void restoreDoors(Set<String> ids) { openDoors.clear(); openDoors.addAll(ids); }

  public SpatialDefinition.Door nextDoor(String from, String to) {
    if (from == null || to == null || from.equals(to)) return null;
    Map<String, SpatialDefinition.Door> first = new HashMap<>();
    Set<String> visited = new HashSet<>();
    ArrayDeque<String> queue = new ArrayDeque<>();
    queue.add(from); visited.add(from);
    while (!queue.isEmpty()) {
      String region = queue.remove();
      for (String id : openDoors) {
        SpatialDefinition.Door door = spatial.doors.get(id);
        if (!door.regions.contains(region)) continue;
        if (door.oneWayFrom != null && !door.oneWayFrom.equals(region)) continue;
        String other = door.regions.get(door.regions.get(0).equals(region) ? 1 : 0);
        if (!visited.add(other)) continue;
        first.put(other, region.equals(from) ? door : first.get(region));
        if (other.equals(to)) return first.get(other);
        queue.add(other);
      }
    }
    return null;
  }

  private static final class Cell {
    final String region;
    final BlockPos proxy;

    Cell(String r, BlockPos p) {
      region = r;
      proxy = p;
    }
  }

  public RegionGraph(SpatialDefinition spatial, CollisionWorld world) {
    this.spatial = spatial;
    this.world = world;
    for (SpatialDefinition.Region r : spatial.regions.values()) {
      if (r.initiallyOpen) opened.add(r.id);
      for (BlockPos p : r.floorCells) {
        Cell c = new Cell(r.id, p);
        cells.add(c);
        byColumn.computeIfAbsent(column(p.x, p.z), k -> new ArrayList<>()).add(c);
      }
    }
  }

  private static long column(int x, int z) {
    return ((long) x << 32) | (z & 0xffffffffL);
  }

  public Set<String> opened() {
    return Collections.unmodifiableSet(new TreeSet<>(opened));
  }

  public boolean isOpen(String region) {
    return region != null && opened.contains(region);
  }

  public long revision() {
    return revision;
  }

  public void unlock(String region) {
    Checks.require(spatial.regions.containsKey(region), "unknown region");
    if (opened.add(region)) revision++;
  }

  public void restore(Set<String> snapshot, long revision) {
    Checks.require(spatial.regions.keySet().containsAll(snapshot), "unknown rollback region");
    opened.clear();
    opened.addAll(snapshot);
    this.revision = revision;
  }

  public String regionAt(Vec3 feet) {
    if (!spatial.gameplayBounds.contains(feet)) return null;
    List<Cell> exact =
        byColumn.getOrDefault(
            column((int) Math.floor(feet.x), (int) Math.floor(feet.z)), Collections.emptyList());
    Candidate best = null;
    for (Cell c : exact)
      for (double y : surfaces(c.proxy, feet.x, feet.z)) {
        if (feet.y >= y - .000000001 && feet.y < y + 2.9) {
          Candidate candidate = new Candidate(c.region, new Vec3(feet.x, y, feet.z), feet);
          if (candidate.betterThan(best)) best = candidate;
        }
      }
    if (best != null) return best.region;
    RayQuery rays = new RayQuery(world);
    for (Cell c : cells) {
      if (Math.abs(c.proxy.x + .5 - feet.x) > 3
          || Math.abs(c.proxy.z + .5 - feet.z) > 3
          || Math.abs(c.proxy.y - feet.y) > 5) continue;
      for (double y : surfaces(c.proxy, c.proxy.x + .5, c.proxy.z + .5)) {
        Vec3 point = new Vec3(c.proxy.x + .5, y, c.proxy.z + .5);
        if (point.distanceSquared(feet) > 9) continue;
        Candidate candidate = new Candidate(c.region, point, feet);
        if (candidate.betterThan(best)
            && rays.clear(feet.add(new Vec3(0, .1, 0)), point.add(new Vec3(0, .1, 0))))
          best = candidate;
      }
    }
    return best == null ? null : best.region;
  }

  /** A launched player keeps the region of the floor directly below its airborne body. */
  public String regionBelow(Vec3 feet, double maximumHeight) {
    String exact=regionAt(feet);
    if (exact!=null || !spatial.gameplayBounds.contains(feet)) return exact;
    String region=null;
    double highest=Double.NEGATIVE_INFINITY;
    for (Cell c : byColumn.getOrDefault(column((int)Math.floor(feet.x),(int)Math.floor(feet.z)),
        Collections.emptyList()))
      for (double y : surfaces(c.proxy,feet.x,feet.z))
        if (y<=feet.y+1e-9 && feet.y-y<=maximumHeight && y>highest) {
          highest=y; region=c.region;
        }
    return region;
  }

  private static final class Candidate {
    final String region;
    final Vec3 point;
    final double distance;

    Candidate(String r, Vec3 p, Vec3 q) {
      region = r;
      point = p;
      distance = p.distanceSquared(q);
    }

    boolean betterThan(Candidate c) {
      return c == null
          || Double.compare(distance, c.distance) < 0
          || Double.compare(distance, c.distance) == 0 && region.compareTo(c.region) < 0;
    }
  }

  /** Collision heights, not legacy material guesses, define the usable surface. */
  public List<Double> surfaces(BlockPos proxy, double x, double z) {
    if (!world.chunkLoaded(Math.floorDiv(proxy.x, 16), Math.floorDiv(proxy.z, 16)))
      return Collections.emptyList();
    TreeSet<Double> heights = new TreeSet<>();
    for (int y = proxy.y - 3; y <= proxy.y + 2; y++)
      for (Bounds b : world.blockBoxes(new BlockPos(proxy.x, y, proxy.z)))
        if (x >= b.min.x && x <= b.max.x && z >= b.min.z && z <= b.max.z) heights.add(b.max.y);
    return new ArrayList<>(heights);
  }
}

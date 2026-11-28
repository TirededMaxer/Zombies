package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;

/** Fixed board states, single owners and one committed reward for each restored board. */
public final class WindowService {
  public static final class CancelEvent {
    public final long sequence, tick, connection;
    public final UUID player;
    public final String window;

    CancelEvent(long sequence, long tick, long connection, UUID player, String window) {
      this.sequence = sequence;
      this.tick = tick;
      this.connection = connection;
      this.player = player;
      this.window = window;
    }
  }

  public static final class BreakEvent {
    public final long sequence, tick, mob;
    public final String window;
    public final BlockPos board;
    public final LegacyBlockState original;

    BreakEvent(long sequence, long tick, long mob, String window, LegacyBlockState original) {
      this.sequence = sequence;
      this.tick = tick;
      this.mob = mob;
      this.window = window;
      this.original = original;
      this.board = original.position;
    }
  }

  public static final class RepairEvent {
    public final long sequence, tick, connection;
    public final BlockPos board;
    public final UUID player;
    public final String window;
    public final int gold;
    public final boolean fullWindow;

    RepairEvent(
        long sequence,
        long tick,
        long connection,
        BlockPos board,
        UUID p,
        String w,
        int g,
        boolean f) {
      this.sequence = sequence;
      this.tick = tick;
      this.connection = connection;
      this.board = board;
      player = p;
      window = w;
      gold = g;
      fullWindow = f;
    }
  }

  private static final class State {
    final SpatialDefinition.Window definition;
    final boolean[] present;
    Long breaker;
    UUID repairer;
    int breakProgress, repairProgress;
    BlockPos breakBoard, repairBoard;
    boolean widen;

    State(SpatialDefinition.Window d) {
      definition = d;
      present = new boolean[d.boards.size()];
      Arrays.fill(present, true);
    }
  }

  private final CollisionWorld world;
  private final RegionGraph regions;
  private final Map<String, State> windows = new TreeMap<>();
  private final Map<UUID, Integer> earnedBase = new HashMap<>();
  private final List<RepairEvent> events = new ArrayList<>();
  private final List<BreakEvent> broken = new ArrayList<>();
  private final List<CancelEvent> cancelled = new ArrayList<>();
  private io.github.tirededmaxer.zombies.match.ArenaEventLoop loop;
  private long eventSequence;
  private final int breakTicks, repairTicks, goldPerBoard;
  private final double breakRadiusSquared, repairRadiusSquared, blockRepairRadiusSquared;
  private long lastBreakTick = -1, lastRepairTick = -1;

  public WindowService(ProfileSnapshot p, CollisionWorld world, RegionGraph regions) {
    this.world = world;
    this.regions = regions;
    for (SpatialDefinition.Window d : p.spatial.windows.values()) windows.put(d.id, new State(d));
    com.google.gson.JsonObject w = p.document("windows-adopted"),
        r = p.document("economy-adopted").getAsJsonObject("repair");
    breakTicks = w.get("break_ticks_per_board").getAsInt();
    repairTicks = w.get("repair_ticks_per_board").getAsInt();
    breakRadiusSquared = w.get("break_radius_squared").getAsDouble();
    repairRadiusSquared = Math.pow(w.get("repair_radius_blocks").getAsDouble(), 2);
    blockRepairRadiusSquared = Math.pow(w.get("enemies_block_repair_radius").getAsDouble(), 2);
    goldPerBoard = r.get("gold_per_board").getAsInt();
  }

  public boolean allMissing(String id) {
    State s = state(id);
    for (boolean p : s.present) if (p) return false;
    return true;
  }

  private static double width(Hostile h) { return h.bounds().max.x - h.bounds().min.x; }
  private static double height(Hostile h) { return h.bounds().max.y - h.bounds().min.y; }

  /** Keep unused upper boards. Adults clear the lower row and the upper route column. */
  private List<Integer> openingBoards(State s, double width, double height) {
    int bottom = s.definition.boards.stream().mapToInt(b -> b.position.y).min().getAsInt();
    Vec3 middle = s.definition.breakAnchor;
    int xSpan = s.definition.boards.stream().mapToInt(b -> b.position.x).max().getAsInt()
        - s.definition.boards.stream().mapToInt(b -> b.position.x).min().getAsInt();
    boolean alongX = xSpan > 0;
    double center = alongX ? middle.x : middle.z;
    List<Integer> result = new ArrayList<>();
    for (int i = 0; i < s.present.length; i++) {
      BlockPos b = s.definition.boards.get(i).position;
      double coordinate = (alongX ? b.x : b.z) + .5;
      boolean routeColumn = Math.abs(coordinate - center) < (width + 1) / 2 - 1e-7;
      if (b.y == bottom && (height > 1 || routeColumn)
          || height > 1 && routeColumn && b.y <= bottom + Math.ceil(height) - 1)
        result.add(i);
    }
    result.sort(Comparator.comparingInt((Integer i) -> s.definition.boards.get(i).position.y)
        .thenComparingDouble(i -> s.definition.boards.get(i).position.center().distanceSquared(middle)));
    return result;
  }

  public boolean openingReady(String id, double width, double height) {
    State s = state(id);
    for (int i : openingBoards(s, width, height)) if (s.present[i]) return false;
    return true;
  }

  /** Real block shapes remain obstacles throughout a jump, including the window sill. */
  public boolean clearTraversal(Vec3 from, Vec3 to, double width, double height) {
    int steps = Math.max(1, (int) Math.ceil(Math.sqrt(from.distanceSquared(to)) / .05));
    for (int i = 0; i <= steps; i++) {
      double u = i / (double) steps;
      if (!StandingSpace.clearBody(world, from.scale(1 - u).add(to.scale(u)), width, height))
        return false;
    }
    return true;
  }

  public List<Vec3> vaultRoute(String id, double width, double height) {
    State s = state(id);
    if (!openingReady(id, width, height) && height>.5) return Collections.emptyList();
    SpatialDefinition.Window w = s.definition;
    int xSpan = w.boards.stream().mapToInt(b -> b.position.x).max().getAsInt()
        - w.boards.stream().mapToInt(b -> b.position.x).min().getAsInt();
    Vec3 outside = xSpan > 0
        ? new Vec3(w.breakAnchor.x, w.approach.y, w.approach.z)
        : new Vec3(w.approach.x, w.approach.y, w.breakAnchor.z);
    Vec3 inside = xSpan > 0
        ? new Vec3(w.breakAnchor.x, w.landing.y, w.landing.z)
        : new Vec3(w.landing.x, w.landing.y, w.breakAnchor.z);
    // Rise outside, cross above the sill, then drop on the inside. A direct parabola to the
    // much lower interior floor descends into the sill before the mob's rear has cleared it.
    for (double arc = height<=.5?0:w.arcHeight; arc <= 2.5; arc += .0625) {
      List<Vec3> route = new ArrayList<>();
      Vec3 previous = w.approach;
      route.add(previous);
      boolean clear = true;
      for (int step = 1; step <= w.vaultTicks; step++) {
        double u = step / (double) w.vaultTicks;
        double crossingY = Math.max(w.approach.y, w.landing.y) + arc;
        Vec3 point;
        if (step == 1) point = outside;
        else if (u <= .25)
          point = new Vec3(outside.x,
              w.approach.y + (crossingY - w.approach.y) * (u - 1D / w.vaultTicks)
                  / (.25 - 1D / w.vaultTicks), outside.z);
        else if (u <= .75) {
          double horizontal = (u - .25) / .5;
          Vec3 aligned = outside.scale(1 - horizontal).add(inside.scale(horizontal));
          point = new Vec3(aligned.x, crossingY, aligned.z);
        } else {
          double descent = (u - .75) / .25;
          Vec3 aligned = inside.scale(1 - descent).add(w.landing.scale(descent));
          point = new Vec3(aligned.x, crossingY + (w.landing.y - crossingY) * descent, aligned.z);
        }
        if (!clearTraversal(previous, point, width, height)) { clear = false; break; }
        route.add(point);
        previous = point;
      }
      if (clear) return Collections.unmodifiableList(route);
    }
    return Collections.emptyList();
  }

  public void attach(io.github.tirededmaxer.zombies.match.ArenaEventLoop loop) {
    Checks.require(this.loop == null, "Window context already bound");
    for (State state : windows.values())
      Checks.require(
          loop.profile().spatial.windows.get(state.definition.id) == state.definition,
          "Foreign window arena");
    this.loop = Objects.requireNonNull(loop);
  }

  public int missing(String id) {
    int n = 0;
    for (boolean b : state(id).present) if (!b) n++;
    return n;
  }

  public Long breakOwner(String id) {
    return state(id).breaker;
  }

  public UUID repairOwner(String id) {
    return state(id).repairer;
  }

  public int repairProgress(String id) {
    return state(id).repairProgress;
  }

  public int earnedBase(UUID player) {
    return earnedBase.getOrDefault(player, 0);
  }

  public ReasonCode claimBreak(String id, long hostileId, Vec3 eye) {
    return claimBreak(id, hostileId, eye, false);
  }

  /** A body stuck in the nominal aperture may remove the remaining boards as well. */
  public ReasonCode continueBreak(String id, long hostileId, Vec3 eye) {
    return claimBreak(id, hostileId, eye, true);
  }

  private ReasonCode claimBreak(String id, long hostileId, Vec3 eye, boolean widen) {
    State s = state(id);
    if (allMissing(id)) return ReasonCode.NO_MISSING_BOARD;
    if (!regions.isOpen(s.definition.region)) return ReasonCode.NOT_ACCESSIBLE;
    if (eye.distanceSquared(s.definition.breakAnchor) >= breakRadiusSquared)
      return ReasonCode.TOO_FAR;
    if (s.breaker != null) {
      if (s.breaker != hostileId) return ReasonCode.OCCUPIED;
      s.widen |= widen;
      return ReasonCode.OK;
    }
    for (State other : windows.values())
      if (other.breaker != null && other.breaker == hostileId) return ReasonCode.OCCUPIED;
    s.breaker = hostileId;
    s.breakProgress = 0;
    s.breakBoard = null;
    s.widen = widen;
    return ReasonCode.OK;
  }

  public ReasonCode claimRepair(String id, PlayerSession p, Collection<Hostile> enemies) {
    State s = state(id);
    ReasonCode guard = repairGuard(s, p, enemies);
    if (guard != ReasonCode.OK) return guard;
    if (s.repairer != null) return s.repairer.equals(p.id) ? ReasonCode.OK : ReasonCode.OCCUPIED;
    for (State other : windows.values())
      if (p.id.equals(other.repairer)) return ReasonCode.OCCUPIED;
    s.repairer = p.id;
    s.repairProgress = 0;
    s.repairBoard = null;
    return ReasonCode.OK;
  }

  public void cancelPlayer(UUID player) {
    for (State s : windows.values()) if (player.equals(s.repairer)) cancelRepair(s);
  }

  public void cancelHostile(long hostile) {
    for (State s : windows.values()) if (s.breaker != null && s.breaker == hostile) cancelBreak(s);
  }

  private void cancelRepair(State s) {
    releaseRepair(s, true);
  }

  private void releaseRepair(State s, boolean notice) {
    if (notice && s.repairer != null) {
      eventSequence = Math.addExact(eventSequence, 1);
      cancelled.add(
          new CancelEvent(
              eventSequence,
              loop == null ? Math.max(0, lastRepairTick) : loop.clock().simulationTick(),
              loop == null ? 0 : Math.max(0, loop.connectionGeneration(s.repairer)),
              s.repairer,
              s.definition.id));
    }
    s.repairer = null;
    s.repairProgress = 0;
    s.repairBoard = null;
  }

  private void cancelBreak(State s) {
    s.breaker = null;
    s.breakProgress = 0;
    s.breakBoard = null;
    s.widen = false;
  }

  private ReasonCode repairGuard(State s, PlayerSession p, Collection<Hostile> enemies) {
    if (!p.connected() || p.life() != PlayerSession.LifeState.ALIVE) return ReasonCode.NOT_ALIVE;
    if (!p.sneaking()) return ReasonCode.WRONG_STATE;
    if (!regions.isOpen(s.definition.region)) return ReasonCode.NOT_ACCESSIBLE;
    if (p.feet().distanceSquared(s.definition.landing) > repairRadiusSquared)
      return ReasonCode.TOO_FAR;
    int board = first(s, false);
    if (board < 0) return ReasonCode.NO_MISSING_BOARD;
    Vec3 center = s.definition.boards.get(board).position.center();
    for (Hostile h : enemies)
      if (h.alive() && h.bounds().distanceSquared(center) <= blockRepairRadiusSquared)
        return ReasonCode.REPAIR_BLOCKED;
    return ReasonCode.OK;
  }

  /** P6/P8 hook: all due breaks run before any repair validates its board/enemy sphere. */
  public void tick(
      long now,
      Map<Long, Hostile> hostiles,
      Map<Long, Vec3> eyes,
      Map<UUID, PlayerSession> players,
      boolean doubleGold) {
    breaks(now, hostiles, eyes, id -> true);
    repairs(now, hostiles, players, doubleGold);
  }

  /** P6 only; stun invalidates a breaker before this frame counts any progress. */
  public void breaks(
      long now,
      Map<Long, Hostile> hostiles,
      Map<Long, Vec3> eyes,
      java.util.function.LongPredicate canAct) {
    Objects.requireNonNull(canAct);
    Checks.require(now > lastBreakTick, "duplicate/backward break tick");
    lastBreakTick = now;
    for (State s : windows.values())
      if (s.breaker != null) {
        Hostile h = hostiles.get(s.breaker);
        if (h == null
            || !canAct.test(h.id)
            || !h.alive()
            || eyes.get(h.id) == null
            || eyes.get(h.id).distanceSquared(s.definition.breakAnchor) >= breakRadiusSquared) {
          cancelBreak(s);
          continue;
        }
        int index = -1;
        for (int candidate : openingBoards(s, width(h), height(h)))
          if (s.present[candidate]) { index = candidate; break; }
        if (index < 0 && s.widen) {
          for (int candidate = 0; candidate < s.present.length; candidate++)
            if (s.present[candidate]) { index = candidate; break; }
        }
        if (index < 0) {
          cancelBreak(s);
          continue;
        }
        BlockPos board = s.definition.boards.get(index).position;
        if (!board.equals(s.breakBoard)) {
          s.breakBoard = board;
          s.breakProgress = 0;
        }
        if (++s.breakProgress >= breakTicks) {
          LegacyBlockState original = s.definition.boards.get(index);
          writeOne(original, original.air());
          s.present[index] = false;
          s.breakProgress = 0;
          s.breakBoard = null;
          eventSequence = Math.addExact(eventSequence, 1);
          broken.add(
              new BreakEvent(eventSequence, now, s.breaker, s.definition.id, original));
          if (s.widen ? allMissing(s.definition.id)
              : openingReady(s.definition.id, width(h), height(h))) cancelBreak(s);
        }
      }
  }

  /** P7 after damage and rescue: no extra break progress is advanced by this call. */
  public void repairs(
      long now, Map<Long, Hostile> hostiles, Map<UUID, PlayerSession> players, boolean doubleGold) {
    Checks.require(now > lastRepairTick, "duplicate/backward repair tick");
    lastRepairTick = now;
    for (State s : windows.values())
      if (s.repairer != null) {
        PlayerSession p = players.get(s.repairer);
        if (p == null
            || p.lastPositiveDamageTick() == now
            || repairGuard(s, p, hostiles.values()) != ReasonCode.OK) {
          cancelRepair(s);
          continue;
        }
        int index = first(s, false);
        BlockPos board = s.definition.boards.get(index).position;
        if (!board.equals(s.repairBoard)) {
          s.repairBoard = board;
          s.repairProgress = 0;
        }
        if (++s.repairProgress >= repairTicks) {
          LegacyBlockState original = s.definition.boards.get(index);
          requireState(original.air());
          int base = goldPerBoard,
              gold = base * (doubleGold ? 2 : 1);
          if (p.wallet.balance() > Long.MAX_VALUE - gold)
            throw new IllegalStateException("wallet overflow");
          writeOne(original.air(), original);
          s.present[index] = true;
          p.wallet.credit(gold);
          earnedBase.merge(p.id, base, Integer::sum);
          s.repairProgress = 0;
          s.repairBoard = null;
          boolean full = first(s, false) < 0;
          eventSequence = Math.addExact(eventSequence, 1);
          events.add(
              new RepairEvent(
                  eventSequence,
                  now,
                  loop == null ? 0 : Math.max(0, loop.connectionGeneration(p.id)),
                  original.position,
                  p.id,
                  s.definition.id,
                  gold,
                  full));
          if (full) releaseRepair(s, false);
        }
      }
  }

  private void writeOne(LegacyBlockState before, LegacyBlockState after) {
    requireState(before);
    try {
      world.writeBlock(after);
    } catch (RuntimeException e) {
      try {
        world.writeBlock(before);
      } catch (RuntimeException rollback) {
        e.addSuppressed(rollback);
      }
      throw e;
    }
  }

  private void requireState(LegacyBlockState expected) {
    BlockPos p = expected.position;
    if (!world.chunkLoaded(Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16))
        || !expected.equals(world.readBlock(p)))
      throw new IllegalStateException("window block/chunk changed unexpectedly " + p);
  }

  private int first(State s, boolean present) {
    for (int i = 0; i < s.present.length; i++) if (s.present[i] == present) return i;
    return -1;
  }

  private State state(String id) {
    State s = windows.get(id);
    if (s == null) throw new IllegalArgumentException("unknown window " + id);
    return s;
  }

  public void nextRound() {
    earnedBase.clear();
  }

  public void clearOwners() {
    for (State s : windows.values()) {
      cancelBreak(s);
      cancelRepair(s);
    }
  }

  public List<RepairEvent> drainEvents() {
    List<RepairEvent> list = new ArrayList<>(events);
    events.clear();
    return Collections.unmodifiableList(list);
  }

  public List<BreakEvent> drainBreakEvents() {
    List<BreakEvent> list = new ArrayList<>(broken);
    broken.clear();
    return Collections.unmodifiableList(list);
  }

  public List<CancelEvent> drainCancelEvents() {
    List<CancelEvent> list = new ArrayList<>(cancelled);
    cancelled.clear();
    return Collections.unmodifiableList(list);
  }
}

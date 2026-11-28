package io.github.tirededmaxer.zombies.match;

import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.persistence.RestoreCoordinator;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;

/** Owner-thread room directory and durable admission authority. Factory supplies complete rooms. */
public final class ArenaManager {
  public enum Admission {
    RESERVED,
    STAGED,
    READY,
    OFFLINE,
    REBIND_STAGED,
    RETURNING
  }

  public interface Port {
    boolean connected(UUID player, long connection);

    boolean recoveryReady(UUID player);

    /**
     * Actual prepared world and all required services, listeners and native ports are installed.
     */
    boolean roomReady(String arena, UUID world, ArenaEventLoop loop);

    void enter(Ticket ticket);

    PlayerSession stageWaiting(Ticket ticket) throws Exception;

    void stageDead(Ticket ticket, long connection) throws Exception;

    void returnOriginal(UUID player);

    /** Resource release must already have been confirmed before retiring the directory entry. */
    boolean roomReleased(Room room);

    void failed(String arena, Throwable failure);
  }

  public static final class Room {
    public final String id;
    public final UUID match, world;
    public final long generation;
    public final ArenaEventLoop loop;

    private Room(String id, UUID world, long generation, ArenaEventLoop loop) {
      this.id = id;
      this.world = world;
      this.generation = generation;
      this.loop = loop;
      match = loop.matchId();
    }
  }

  public static final class Ticket {
    public final UUID player, match;
    public final String arena;
    public final long roomGeneration, arrival, connection;
    private final Room room;
    private Admission state = Admission.RESERVED;
    private PlayerSession session;
    private long activeConnection, rebindConnection;
    private boolean returnRequested, entered, enteredProof;
    private long readyWaitStarted = -1;

    private Ticket(UUID player, long connection, long arrival, Room room) {
      this.player = player;
      this.connection = connection;
      activeConnection = connection;
      this.arrival = arrival;
      this.room = room;
      arena = room.id;
      match = room.match;
      roomGeneration = room.generation;
    }

    public Admission state() {
      return state;
    }

    public long activeConnection() {
      return activeConnection;
    }
  }

  public static final class Join {
    public final ReasonCode reason;
    public final Ticket ticket;

    private Join(ReasonCode reason, Ticket ticket) {
      this.reason = reason;
      this.ticket = ticket;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final RuntimeConfiguration config;
  private final Port port;
  private final SortedMap<String, Room> rooms = new TreeMap<>();
  private final Map<UUID, Ticket> members = new LinkedHashMap<>();
  private final Set<String> enabled = new TreeSet<>();
  private long generation, arrival, lastTick = -1;
  private boolean accepting = true, ticking;

  public ArenaManager(RuntimeConfiguration config, Port port) {
    this.config = Objects.requireNonNull(config);
    this.port = Objects.requireNonNull(port);
    for (RuntimeConfiguration.Arena a : config.arenas) if (a.enabled) enabled.add(a.id);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Arena directory off owner thread");
  }

  private boolean current(Ticket t) {
    return t != null && members.get(t.player) == t && rooms.get(t.arena) == t.room;
  }

  public Collection<Room> rooms() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(rooms.values()));
  }

  public Optional<Ticket> member(UUID player) {
    primary();
    return Optional.ofNullable(members.get(player));
  }

  public int occupied(String arena) {
    primary();
    int n = 0;
    for (Ticket t : members.values()) if (t.arena.equals(arena)) n++;
    return n;
  }

  /** Called only after actual world preparation and complete service graph installation. */
  public Room install(String id, UUID world, ArenaEventLoop loop) {
    primary();
    Checks.require(accepting && !ticking, "Cannot install while closing/ticking");
    Checks.require(enabled.contains(id) && !rooms.containsKey(id), "Disabled/occupied arena id");
    Checks.require(rooms.size() < config.maxConcurrentArenas, "Arena concurrency limit");
    Checks.require(
        loop.profile() == config.arena(id).profile
            && loop.phase() == ArenaEventLoop.Phase.SERVICE
            && loop.flow().state() == MatchStateMachine.State.WAITING
            && loop.flow().roster().isEmpty()
            && loop.life().players().isEmpty(),
        "Room must be a fresh prepared owned loop");
    Objects.requireNonNull(world);
    for (Room r : rooms.values())
      Checks.require(
          !r.world.equals(world) && !r.match.equals(loop.matchId()), "Duplicate match/world");
    Checks.require(port.roomReady(id, world, loop), "Incomplete native room services");
    Room room = new Room(id, world, Math.addExact(generation, 1), loop);
    generation = room.generation;
    rooms.put(id, room);
    return room;
  }

  public Join join(UUID player, long connection, String requestedArena) {
    return join(player, connection, requestedArena, null);
  }

  public Join joinMap(UUID player, long connection, String profileId) {
    return join(player, connection, null, Objects.requireNonNull(profileId));
  }

  private Join join(UUID player, long connection, String requestedArena, String profileId) {
    primary();
    Objects.requireNonNull(player);
    Checks.require(connection > 0, "Invalid connection");
    if (!accepting) return new Join(ReasonCode.NOT_READY, null);
    if (members.containsKey(player)) return new Join(ReasonCode.ALREADY_OWNED, null);
    if (!port.connected(player, connection)) return new Join(ReasonCode.STALE_SESSION, null);
    if (!port.recoveryReady(player)) return new Join(ReasonCode.NOT_READY, null);
    Room selected = requestedArena == null ? null : rooms.get(requestedArena);
    if (requestedArena == null) {
      for (Room r : rooms.values())
        if ((profileId == null || r.loop.profile().id.equals(profileId))
            && joinable(r) && port.roomReady(r.id, r.world, r.loop)
            && (selected == null || occupied(r.id) > occupied(selected.id)))
          selected = r;
    }
    if (selected == null) return new Join(ReasonCode.NOT_READY, null);
    if (!joinable(selected))
      return new Join(
          occupied(selected.id) >= capacity(selected) ? ReasonCode.OCCUPIED : ReasonCode.WRONG_STATE, null);
    if (!port.roomReady(selected.id, selected.world, selected.loop))
      return new Join(ReasonCode.NOT_READY, null);
    ReasonCode reason = selected.loop.reserveIngress(player, connection);
    if (reason != ReasonCode.OK) return new Join(reason, null);
    Ticket ticket = new Ticket(player, connection, Math.addExact(arrival, 1), selected);
    arrival = ticket.arrival;
    members.put(player, ticket);
    try {
      port.enter(ticket);
    } catch (RuntimeException failure) {
      fail(ticket, failure);
      return new Join(ReasonCode.IO_FAILURE, ticket);
    }
    return new Join(ReasonCode.OK, ticket);
  }

  private int capacity(Room room) {
    return room.loop.profile().document("match-flow-adopted").get("capacity").getAsInt();
  }

  private boolean joinable(Room r) {
    return r.loop.flow().state() == MatchStateMachine.State.WAITING && occupied(r.id) < capacity(r);
  }

  /** RestoreCoordinator calls this only after the external original snapshot is durable. */
  public void stageIngress(UUID player, UUID match, long connection) throws Exception {
    primary();
    Ticket t = members.get(player);
    Checks.require(
        current(t)
            && accepting
            && t.match.equals(match)
            && t.connection == connection
            && t.state == Admission.RESERVED
            && port.connected(player, connection)
            && t.room.loop.ingressReserved(player, connection)
            && t.room.loop.flow().state() == MatchStateMachine.State.WAITING
            && port.roomReady(t.arena, t.room.world, t.room.loop),
        "Stale admission projection");
    PlayerSession session = Objects.requireNonNull(port.stageWaiting(t));
    Checks.require(
        session.id.equals(player) && session.connected() && !session.permanentlyLeft(),
        "Invalid staged player authority");
    t.session = session;
    t.state = Admission.STAGED;
  }

  /** A durable ARENA_BOUND proof is the only route from staged waiting projection to readiness. */
  public void completed(
      Ticket ticket, long connection, RestoreCoordinator.Outcome outcome, Throwable error) {
    primary();
    if (current(ticket)) completed(ticket.player, connection, outcome, error);
  }

  public void completed(
      UUID player, long connection, RestoreCoordinator.Outcome outcome, Throwable error) {
    primary();
    Ticket t = members.get(player);
    if (!current(t)) return;
    if (t.state == Admission.RETURNING
        && outcome == RestoreCoordinator.Outcome.RETURN_PENDING_DURABLE
        && error == null
        && connection == 0
        && !port.connected(player, t.activeConnection)) {
      // The original remains protected in storage; only the old room's seat is released.
      members.remove(player);
      return;
    }
    if (outcome == RestoreCoordinator.Outcome.RESTORED
        || outcome == RestoreCoordinator.Outcome.NO_RECORD) {
      if (outcome == RestoreCoordinator.Outcome.RESTORED
          && t.state == Admission.OFFLINE
          && port.connected(player, connection)) {
        if (t.room.loop.flow().roster().contains(player)) t.room.loop.disconnect(player, true);
        members.remove(player);
        return;
      }
      if (t.state == Admission.RETURNING
          && error == null
          && (connection == t.activeConnection
              || port.connected(player, connection)
              || connection == 0 && !port.connected(player, t.activeConnection))) {
        members.remove(player);
        return;
      }
      return;
    }
    if (t.state == Admission.RETURNING) {
      if (outcome == RestoreCoordinator.Outcome.BUSY
          || outcome == RestoreCoordinator.Outcome.FAILED) {
        t.returnRequested = false;
        if (error != null) port.failed(t.arena, error);
      }
      return;
    }
    if (connection <= 0 || connection != t.activeConnection && connection != t.rebindConnection)
      return;
    if (outcome == RestoreCoordinator.Outcome.PENDING_OFFLINE && t.state == Admission.OFFLINE)
      return;
    if (error != null
        || outcome == RestoreCoordinator.Outcome.FAILED
        || outcome == RestoreCoordinator.Outcome.BUSY
        || outcome == RestoreCoordinator.Outcome.PENDING_OFFLINE) {
      fail(t, error);
      return;
    }
    if (outcome == RestoreCoordinator.Outcome.ENTERED) {
      if (t.entered) return;
      if (!accepting || t.state != Admission.STAGED || !port.connected(player, connection)) {
        fail(t, null);
        return;
      }
      t.enteredProof = true;
      if (!port.roomReady(t.arena, t.room.world, t.room.loop)) {
        long now = t.room.loop.clock().serviceTick();
        if (t.readyWaitStarted < 0) t.readyWaitStarted = now;
        if (now - t.readyWaitStarted >= 600)
          fail(t, new IllegalStateException("Native room readiness did not settle after ingress"));
        return;
      }
      ReasonCode result = t.room.loop.registerReady(t.session, connection);
      if (result != ReasonCode.OK) {
        fail(t, new IllegalStateException("Ready commit: " + result));
        return;
      }
      t.entered = true;
      t.state = Admission.READY;
    } else if (outcome == RestoreCoordinator.Outcome.REBOUND_DEAD) {
      if (t.state == Admission.READY && t.activeConnection == connection) return;
      if (!accepting
          || t.state != Admission.REBIND_STAGED
          || !port.connected(player, connection)
          || !t.room.loop.flow().active()) {
        fail(t, null);
        return;
      }
      ReasonCode result = t.room.loop.reconnect(player, connection);
      if (result != ReasonCode.OK) {
        fail(t, new IllegalStateException("Dead rebind: " + result));
        return;
      }
      t.activeConnection = connection;
      t.rebindConnection = 0;
      t.state = Admission.READY;
    }
  }

  public boolean canResume(UUID player, UUID match) {
    primary();
    Ticket t = members.get(player);
    return accepting
        && current(t)
        && t.match.equals(match)
        && t.state == Admission.OFFLINE
        && t.room.loop.flow().active()
        && t.session != null
        && !t.session.permanentlyLeft();
  }

  public void stageDead(UUID player, UUID match, long connection) throws Exception {
    primary();
    Checks.require(
        canResume(player, match) && port.connected(player, connection), "Invalid rejoin");
    Ticket t = members.get(player);
    t.rebindConnection = connection;
    port.stageDead(t, connection);
    t.state = Admission.REBIND_STAGED;
  }

  public boolean disconnected(UUID player, long connection) {
    primary();
    Ticket t = members.get(player);
    if (!current(t) || t.activeConnection != connection && t.rebindConnection != connection)
      return false;
    if (t.state == Admission.RETURNING) return false;
    if ((t.state == Admission.READY || t.state == Admission.REBIND_STAGED)
        && t.room.loop.flow().active()) {
      if (t.state == Admission.READY) t.room.loop.disconnect(player, false);
      else {
        t.activeConnection = connection;
        t.rebindConnection = 0;
      }
      t.state = Admission.OFFLINE;
      return true;
    }
    leave(player);
    return false;
  }

  public void leave(UUID player) {
    primary();
    Ticket t = members.get(player);
    if (!current(t)) return;
    if (t.state != Admission.RETURNING) {
      if (t.room.loop.flow().roster().contains(player)) t.room.loop.disconnect(player, true);
      t.state = Admission.RETURNING;
    }
    requestReturn(t);
  }

  private void requestReturn(Ticket t) {
    if (t.returnRequested) return;
    t.returnRequested = true;
    try {
      port.returnOriginal(t.player);
    } catch (RuntimeException error) {
      t.returnRequested = false;
      port.failed(t.arena, error);
    }
  }

  private void fail(Ticket t, Throwable failure) {
    if (failure != null) port.failed(t.arena, failure);
    leave(t.player);
  }

  public void stopIngress() {
    primary();
    accepting = false;
  }

  /** Actual terminal Services.returnPlayers must use this confirmed asset-release boundary. */
  public boolean returnPlayers(UUID match) {
    primary();
    Room room = null;
    for (Room r : rooms.values()) if (r.match.equals(match)) room = r;
    Checks.require(
        room != null && room.loop.flow().returnDue(room.loop.clock().serviceTick()),
        "Original return before result delay");
    for (Ticket t : new ArrayList<>(members.values())) if (t.room == room) leave(t.player);
    return occupied(room.id) == 0;
  }

  public void stopMatches() {
    primary();
    Checks.require(!ticking, "Match shutdown during directory tick");
    accepting = false;
    for (Room r : rooms.values()) {
      if (!r.loop.flow().terminal()
          && r.loop.flow().state() != MatchStateMachine.State.DISPOSING
          && r.loop.flow().state() != MatchStateMachine.State.DISPOSED) r.loop.abort();
      // Shutdown may cancel the repeating task next: run terminal cleanup before asset return.
      try {
        r.loop.tick();
      } catch (RuntimeException error) {
        port.failed(r.id, error);
      }
    }
    for (UUID player : new ArrayList<>(members.keySet())) leave(player);
  }

  public void tick(long serviceTick) {
    primary();
    Checks.require(!ticking && serviceTick > lastTick, "Repeated/reentrant room tick");
    lastTick = serviceTick;
    ticking = true;
    try {
      for (Room r : new ArrayList<>(rooms.values())) {
        try {
          r.loop.tick();
        } catch (RuntimeException error) {
          port.failed(r.id, error);
        }
        if (r.loop.flow().returnDue(r.loop.clock().serviceTick())
            || r.loop.flow().state() == MatchStateMachine.State.DISPOSING
            || r.loop.flow().state() == MatchStateMachine.State.DISPOSED)
          for (Ticket t : new ArrayList<>(members.values())) if (t.room == r) leave(t.player);
      }
      for (Ticket t : new ArrayList<>(members.values())) {
        if (t.state == Admission.STAGED && t.enteredProof)
          completed(t.player, t.activeConnection, RestoreCoordinator.Outcome.ENTERED, null);
        if (t.state == Admission.RETURNING) requestReturn(t);
      }
    } finally {
      ticking = false;
    }
  }

  public boolean retire(String arena) {
    primary();
    Room room = rooms.get(arena);
    if (room == null) return true;
    if (occupied(arena) != 0
        || room.loop.flow().state() != MatchStateMachine.State.DISPOSED
        || !port.roomReleased(room)) return false;
    rooms.remove(arena);
    return true;
  }
}

package io.github.tirededmaxer.zombies.player;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;

/**
 * Actual P1 pose authority and P3/P10 native life projection with confirmed relocation barriers.
 */
public final class ArenaPlayerBridge {
  public static final class Size {
    public final double width, height;

    public Size(double width, double height) {
      this.width = Checks.finite(width, "player width");
      this.height = Checks.finite(height, "player height");
      Checks.require(
          width > 0 && height > 0 && width <= 32 && height <= 32,
          "Invalid native player dimensions");
    }
  }

  public static final class Sample {
    public final UUID world;
    public final Vec3 feet;
    public final float yaw, pitch;
    public final boolean sneaking;

    public Sample(UUID world, Vec3 feet, float yaw, float pitch, boolean sneaking) {
      this.world = Objects.requireNonNull(world);
      this.feet = Objects.requireNonNull(feet);
      this.yaw = (float) Checks.finite(yaw, "sample yaw");
      this.pitch = (float) Checks.finite(pitch, "sample pitch");
      Checks.require(pitch >= -90 && pitch <= 90, "Invalid sample pitch");
      this.sneaking = sneaking;
    }
  }

  public static final class Projection {
    public final UUID player, match, world;
    public final long connection, deathGeneration;
    public final PlayerSession.LifeState life;
    public final Vec3 feet;
    public final float yaw, pitch, walkSpeed;
    public final double hp, maxHp;
    public final boolean initial, waiting, teleport, freeze, flying;
    public final int fireTicks, ammoLevel;
    public final float ammoFraction;

    private Projection(
        ArenaPlayerBridge bridge,
        PlayerSession p,
        long connection,
        boolean initial,
        boolean waiting,
        boolean teleport,
        boolean freeze,
        int fireTicks) {
      this(bridge, p, connection, initial, waiting, teleport, freeze, fireTicks, null);
    }

    private Projection(
        ArenaPlayerBridge bridge,
        PlayerSession p,
        long connection,
        boolean initial,
        boolean waiting,
        boolean teleport,
        boolean freeze,
        int fireTicks,
        Vec3 target) {
      player = p.id;
      match = bridge.loop.matchId();
      world = bridge.world;
      this.connection = connection;
      deathGeneration = p.deathGeneration();
      life = p.life();
      feet =
          target != null
              ? target
              : life == PlayerSession.LifeState.DOWNED
                  ? Objects.requireNonNull(p.downAnchor())
                  : p.feet();
      yaw = p.yaw();
      pitch = p.pitch();
      maxHp = p.maxHealth();
      hp = life == PlayerSession.LifeState.ALIVE ? Math.min(maxHp, Math.max(1, p.hp()))
          : life == PlayerSession.LifeState.DEAD ? maxHp : 1;
      walkSpeed = (float) p.walkSpeed();
      this.initial = initial;
      this.waiting = waiting;
      this.teleport = teleport;
      this.freeze = freeze;
      flying = life == PlayerSession.LifeState.DEAD;
      io.github.tirededmaxer.zombies.weapon.WeaponInstance weapon = p.loadout.selectedWeapon();
      boolean armed = !waiting && life == PlayerSession.LifeState.ALIVE
          && weapon != null && !weapon.definition.melee();
      ammoLevel = armed ? Math.addExact(weapon.clip(), weapon.reserve()) : 0;
      ammoFraction = armed
          ? (float) Math.max(0, Math.min(1, ammoLevel / (double) weapon.stats().totalCapacity)) : 0;
      this.fireTicks =
          life == PlayerSession.LifeState.ALIVE && !waiting ? Math.max(0, fireTicks) : 0;
    }
  }

  public interface Port {
    boolean connected(UUID player, long connection);

    Size body(UUID player, long connection);

    Sample sample(UUID player, long connection);

    /**
     * Same-frame synchronous native pose/properties confirmation; throw retains projection debt.
     */
    void apply(Projection projection) throws Exception;

    LegacyPacketSender.Frame frame(UUID player, long connection);

    String locale(UUID player);

    void inventory(UiRenderer.Inventory inventory) throws Exception;

    /** Remaining actual EnemyCombatService fire duration, never vanilla environmental ignition. */
    int fireTicks(UUID player, long simulationTick);

    void failed(UUID player, Throwable failure);
  }

  private static final class State {
    Projection confirmed;
    Vec3 safeFeet;
    Vec3 hallFeet;
    boolean relocation, debt;
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop loop;
  private final UUID world;
  private final RegionGraph regions;
  private final CollisionWorld collision;
  private final SafePositionQuery safe;
  private final Port port;
  private final UiRenderer renderer;
  private final Map<UUID, State> states = new HashMap<>();
  private boolean synchronizedPlayers = true;
  private java.util.function.BooleanSupplier hallLocked=() -> false;
  private java.util.function.Consumer<UUID> escapeNotice=id -> {};

  public void hallTrap(java.util.function.BooleanSupplier locked,
      java.util.function.Consumer<UUID> notice) {
    primary();
    hallLocked=Objects.requireNonNull(locked);
    escapeNotice=Objects.requireNonNull(notice);
  }

  public ArenaPlayerBridge(
      ArenaEventLoop loop, UUID world, RegionGraph regions, CollisionWorld collision, Port port) {
    this.loop = Objects.requireNonNull(loop);
    this.world = Objects.requireNonNull(world);
    this.regions = Objects.requireNonNull(regions);
    this.collision = Objects.requireNonNull(collision);
    this.port = Objects.requireNonNull(port);
    safe = new SafePositionQuery(loop.profile().spatial, regions, collision);
    renderer = new UiRenderer(loop.profile());
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Player bridge off owner");
  }

  public boolean boundTo(ArenaEventLoop arena, UUID world) {
    primary();
    return loop == arena && this.world.equals(world);
  }

  public boolean synchronizedPlayers() {
    primary();
    return synchronizedPlayers;
  }

  /** A local position correction blocks this connection's actions until P10 confirms its pose. */
  public boolean poseCurrent(UUID player, long connection) {
    primary();
    State state = states.get(player);
    if (state == null || connection <= 0) return false;
    for (PlayerSession p : loop.life().players())
      if (p.id.equals(player))
        return p.connected()
            && !p.permanentlyLeft()
            && loop.currentConnection(player, connection)
            && !changed(p, state, connection);
    return false;
  }

  private boolean waiting() {
    return loop.flow().state() == MatchStateMachine.State.WAITING
        || loop.flow().state() == MatchStateMachine.State.COUNTDOWN;
  }

  private boolean freeze(PlayerSession p) {
    return p.life() == PlayerSession.LifeState.DOWNED
        || p.life() == PlayerSession.LifeState.ALIVE
            && (loop.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE
                || loop.flow().terminal());
  }

  private void connection(UUID p, long generation) {
    Checks.require(
        generation > 0 && port.connected(p, generation), "Stale native player connection");
  }

  private boolean changed(PlayerSession p, State s, long connection) {
    return s.confirmed == null
        || s.confirmed.connection != connection
        || s.confirmed.life != p.life()
        || s.confirmed.deathGeneration != p.deathGeneration()
        || s.relocation
        || s.debt;
  }

  public PlayerSession stageWaiting(ArenaManager.Ticket ticket) throws Exception {
    primary();
    Checks.require(
        loop.phase() == ArenaEventLoop.Phase.SERVICE
            && ticket.match.equals(loop.matchId())
            && ticket.state() == ArenaManager.Admission.RESERVED
            && loop.ingressReserved(ticket.player, ticket.connection)
            && waiting(),
        "Invalid waiting projection ticket");
    connection(ticket.player, ticket.connection);
    Size body = port.body(ticket.player, ticket.connection);
    SpatialDefinition.Spawn spawn = loop.profile().spatial.playerSpawns.get(0);
    Vec3 feet =
        safe.find(spawn.feet, body.width, body.height, regions.opened(), Collections.emptyList(), 0)
            .orElseThrow(() -> new IllegalStateException("No actual waiting standing position"));
    PlayerSession p =
        new PlayerSession(
            ticket.player, feet, new PlayerRules(loop.profile()), loop.clock().simulationTick());
    p.orientation(spawn.yaw, spawn.pitch);
    State s = new State();
    states.put(p.id, s);
    s.relocation = true;
    project(p, ticket.connection, s, true);
    return p;
  }

  public void stageDead(UUID player, long connection) throws Exception {
    primary();
    Checks.require(
        loop.phase() == ArenaEventLoop.Phase.SERVICE
            && loop.flow().active()
            && loop.flow().roster().contains(player),
        "Dead rebind outside active member");
    PlayerSession p = loop.life().player(player);
    Checks.require(
        p.life() == PlayerSession.LifeState.DEAD && !p.permanentlyLeft(),
        "Rejoin must remain dead");
    connection(player, connection);
    State s = states.computeIfAbsent(player, key -> new State());
    Size size = port.body(player, connection);
    Vec3 feet =
        safe.find(p.feet(), size.width, size.height, regions.opened(), Collections.emptyList(), 0)
            .orElseGet(
                () ->
                    safe.find(
                            loop.profile().spatial.playerSpawns.get(0).feet,
                            size.width,
                            size.height,
                            regions.opened(),
                            Collections.emptyList(),
                            0)
                        .orElseThrow(() -> new IllegalStateException("No safe dead rebind")));
    // Offline life authority remains unchanged until durable recovery commits reconnect.
    Projection projection = new Projection(this, p, connection, true, false, true, false, 0, feet);
    s.debt = true;
    port.apply(projection);
    inventory(p, connection, false);
    s.confirmed = projection;
    s.safeFeet = feet;
    s.relocation = false;
    s.debt = false;
  }

  private void inventory(PlayerSession p, long connection, boolean waiting) throws Exception {
    LegacyPacketSender.Frame frame = Objects.requireNonNull(port.frame(p.id, connection));
    Checks.require(
        frame.viewer.equals(p.id)
            && frame.match.equals(loop.matchId())
            && frame.world.equals(world)
            && frame.connection == connection,
        "Foreign player inventory frame");
    UiContent.InventoryState kind =
        waiting
            ? UiContent.InventoryState.WAITING
            : p.life() == PlayerSession.LifeState.DEAD
                ? UiContent.InventoryState.DEAD_SPECTATOR
                : UiContent.InventoryState.valueOf(p.life().name());
    port.inventory(renderer.inventory(frame, port.locale(p.id), kind, p,
        loop.clock().simulationTick()));
  }

  public void bindPrisonBuildables(io.github.tirededmaxer.zombies.economy.PrisonBuildables progress) {
    renderer.bindPrisonBuildables(progress);
  }

  private void project(PlayerSession p, long connection, State s, boolean initial)
      throws Exception {
    connection(p.id, connection);
    Projection projection =
        new Projection(
            this,
            p,
            connection,
            initial,
            waiting(),
            changed(p, s, connection),
            freeze(p),
            port.fireTicks(p.id, loop.clock().simulationTick()));
    s.debt = true;
    port.apply(projection);
    inventory(p, connection, projection.waiting);
    Size size = port.body(p.id, connection);
    if (StandingSpace.safe(collision, p.feet(), size.width, size.height)) s.safeFeet = p.feet();
    s.confirmed = projection;
    s.relocation = false;
    s.debt = false;
  }

  /** P1 is after all ordered safety controls and before damage/round/gameplay boundaries. */
  public void capture() {
    primary();
    Checks.require(loop.phase() == ArenaEventLoop.Phase.P1, "Player sample outside P1");
    synchronizedPlayers = true;
    for (PlayerSession p : loop.life().players()) {
      long connection = loop.connectionGeneration(p.id);
      if (!p.connected() || p.permanentlyLeft() || connection <= 0
          || !port.connected(p.id, connection)) continue;
      State s = states.computeIfAbsent(p.id, id -> new State());
      try {
        connection(p.id, connection);
        Sample sample = Objects.requireNonNull(port.sample(p.id, connection));
        Checks.require(sample.world.equals(world), "Managed player escaped owned world");
        p.orientation(sample.yaw, sample.pitch);
        if (changed(p, s, connection)) {
          synchronizedPlayers = false;
          continue;
        }
        if (freeze(p)) {
          Vec3 anchor = p.life() == PlayerSession.LifeState.DOWNED ? p.downAnchor() : p.feet();
          if (sample.feet.distanceSquared(anchor) > 1e-12) s.relocation = true;
          p.setSneaking(p.life() == PlayerSession.LifeState.ALIVE && sample.sneaking);
          continue;
        }
        Size body = port.body(p.id, connection);
        String sampledRegion=loop.profile().badBlood==null ? regions.regionAt(sample.feet)
            : regions.regionBelow(sample.feet,8);
        if (!hallLocked.getAsBoolean()) s.hallFeet=null;
        else if (p.life()==PlayerSession.LifeState.ALIVE) {
          String hall=loop.profile().badBlood.hallRegion;
          if (hall.equals(sampledRegion)) {
            if (StandingSpace.safe(collision,sample.feet,body.width,body.height))
              s.hallFeet=sample.feet;
            else if (s.hallFeet==null)
              s.hallFeet=safe.find(sample.feet,body.width,body.height,
                  Collections.singleton(hall),Collections.emptyList(),0).orElse(null);
          } else if (s.hallFeet!=null) {
            p.move(s.hallFeet);
            p.setSneaking(false);
            loop.life().cancelRescue(p.id,"rescue.cancelled");
            s.relocation=true;
            escapeNotice.accept(p.id);
            continue;
          }
        }
        if (!loop.profile().spatial.gameplayBounds.contains(sample.feet)
            // Prison's floor samples describe spawn/navigation surfaces, including stacked rooms.
            // Native collision owns ordinary movement through its jumps, drops and opened gates.
            || p.life() == PlayerSession.LifeState.ALIVE && loop.profile().prisonParts == null
                && (!regions.isOpen(sampledRegion)
                    || !StandingSpace.clearBodyInOwnedWater(collision, sample.feet, body.width, body.height,
                        loop.profile().prisonBoiler==null?Collections.emptySet():loop.profile().prisonBoiler.floodCells))) {
          Vec3 preferred = s.safeFeet == null ? p.feet() : s.safeFeet;
          Vec3 destination =
              safe.find(
                      preferred,
                      body.width,
                      body.height,
                      regions.opened(),
                      Collections.emptyList(),
                      0)
                  .orElseThrow(
                      () -> new IllegalStateException("No safe owned-region player recovery"));
          if (p.life() == PlayerSession.LifeState.ALIVE) p.move(destination);
          else p.spectatorPosition(destination, sample.yaw, sample.pitch);
          p.setSneaking(false);
          loop.life().cancelRescue(p.id, "rescue.cancelled");
          s.relocation = true;
          // The safe domain pose is already selected. Only this player's input is blocked;
          // a failed P10 native write still leaves debt and pauses the arena on the next P1.
          continue;
        }
        if (p.life() == PlayerSession.LifeState.ALIVE) p.move(sample.feet);
        else if (p.life() == PlayerSession.LifeState.DEAD)
          p.spectatorPosition(sample.feet, sample.yaw, sample.pitch);
        p.setSneaking(p.life() == PlayerSession.LifeState.ALIVE && sample.sneaking);
        if (StandingSpace.safe(collision, sample.feet, body.width, body.height))
          s.safeFeet = sample.feet;
      } catch (RuntimeException failure) {
        synchronizedPlayers = false;
        s.debt = true;
        port.failed(p.id, failure);
      }
    }
  }

  public Map<UUID, Vec3> spawnPositions(Collection<PlayerSession> players) {
    primary();
    Map<UUID, Vec3> positions = new LinkedHashMap<>();
    int index = 0;
    for (PlayerSession p : players) {
      Checks.require(
          index < loop.profile().spatial.playerSpawns.size(), "Player capacity exceeded");
      SpatialDefinition.Spawn spawn = loop.profile().spatial.playerSpawns.get(index++);
      if (!p.connected() || p.permanentlyLeft()) continue;
      Size body = port.body(p.id, loop.connectionGeneration(p.id));
      Vec3 feet =
          safe.find(
                  spawn.feet,
                  body.width,
                  body.height,
                  regions.opened(),
                  positions.values(),
                  body.width * Math.sqrt(2))
              .orElseThrow(() -> new IllegalStateException("No actual formal player spawn"));
      positions.put(p.id, feet);
    }
    return Collections.unmodifiableMap(positions);
  }

  public void roundStarted(boolean first) throws Exception {
    primary();
    Checks.require(loop.phase() == ArenaEventLoop.Phase.P3, "Player round projection outside P3");
    synchronizedPlayers = false;
    int index = 0;
    for (PlayerSession p : loop.life().players()) {
      SpatialDefinition.Spawn spawn = loop.profile().spatial.playerSpawns.get(index++);
      if (!p.connected() || p.permanentlyLeft()) continue;
      State s = states.computeIfAbsent(p.id, id -> new State());
      if (first) {
        p.orientation(spawn.yaw, spawn.pitch);
        s.relocation = true;
      }
    }
    Exception failure = null;
    for (PlayerSession p : loop.life().players()) {
      long connection = loop.connectionGeneration(p.id);
      if (!p.connected() || p.permanentlyLeft() || connection <= 0
          || !port.connected(p.id, connection)) continue;
      try {
        project(p, connection, states.get(p.id), false);
      } catch (Exception error) {
        if (failure == null) failure = error;
        else failure.addSuppressed(error);
      }
    }
    if (failure != null) throw failure;
    synchronizedPlayers = true;
  }

  public void publish() throws Exception {
    primary();
    Checks.require(
        loop.phase() == ArenaEventLoop.Phase.P10, "Native player projection outside P10");
    synchronizedPlayers = false;
    Exception failure = null;
    for (PlayerSession p : loop.life().players()) {
      long connection = loop.connectionGeneration(p.id);
      if (p.connected() && !p.permanentlyLeft() && connection > 0
          && port.connected(p.id, connection)) {
        try {
          project(p, connection, states.computeIfAbsent(p.id, id -> new State()), false);
        } catch (Exception error) {
          if (failure == null) failure = error;
          else failure.addSuppressed(error);
        }
      }
    }
    if (failure != null) throw failure;
    synchronizedPlayers = true;
  }

  public Optional<Projection> frozen(UUID player, long connection) {
    primary();
    for (PlayerSession p : loop.life().players())
      if (p.id.equals(player)
          && p.connected()
          && !p.permanentlyLeft()
          && loop.currentConnection(player, connection)
          && freeze(p))
        return Optional.of(new Projection(this, p, connection, false, waiting(), true, true, 0));
    return Optional.empty();
  }

  public void released(UUID player) {
    primary();
    states.remove(player);
  }
}

package io.github.tirededmaxer.zombies.match;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.RegionGraph;
import java.util.*;

/** Economy layer of the required service graph; final world/UI/input services remain mandatory. */
public final class ArenaEconomyServices implements ArenaEventLoop.Services {
  public interface Publisher {
    /** Dedupe by match, stream and sequence. Failure keeps the entire batch for retry. */
    void publishEconomy(
        List<ShopService.Event> shops,
        List<TeamMachineService.Event> machine,
        List<ChestController.Event> chest,
        List<PowerupController.Event> powerups);
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final LifeStateMachine life;
  private final RegionGraph regions;
  private final ArenaEventLoop.Services remaining;
  private final Publisher publisher;
  private final ShopService shops;
  private final TeamMachineService machine;
  private final ChestController chest;
  private final PowerupController powerups;
  private ArenaEventLoop loop;

  public ArenaEconomyServices(
      UUID match,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      CollisionWorld world,
      TransactionService transactions,
      long seed,
      ShopService.Port shopPort,
      TeamMachineService.Port machinePort,
      ChestController.Port chestPort,
      PowerupController.Port powerupPort,
      Publisher publisher,
      ArenaEventLoop.Services remaining) {
    this(match,profile,life,regions,world,transactions,seed,shopPort,machinePort,chestPort,powerupPort,publisher,remaining,recipe->false);
  }

  public ArenaEconomyServices(
      UUID match,ProfileSnapshot profile,LifeStateMachine life,RegionGraph regions,CollisionWorld world,
      TransactionService transactions,long seed,ShopService.Port shopPort,TeamMachineService.Port machinePort,
      ChestController.Port chestPort,PowerupController.Port powerupPort,Publisher publisher,
      ArenaEventLoop.Services remaining,java.util.function.Predicate<String> buildableUnlocked) {
    this.match = Objects.requireNonNull(match);
    this.life = Objects.requireNonNull(life);
    this.regions = Objects.requireNonNull(regions);
    this.remaining = Objects.requireNonNull(remaining);
    this.publisher = Objects.requireNonNull(publisher);
    shops = new ShopService(match, profile, life, regions, transactions, shopPort,buildableUnlocked);
    machine =
        new TeamMachineService(
            match, profile, life, regions, world, shops, transactions, machinePort);
    chest = new ChestController(match, profile, life, regions, transactions, seed, chestPort);
    powerups = new PowerupController(match, profile, life, seed, powerupPort);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Economy assembly off owner thread");
  }

  public void attach(ArenaEventLoop loop, ArenaCombatServices combat) {
    primary();
    Checks.require(
        this.loop == null
            && loop.matchId().equals(match)
            && loop.life() == life
            && combat.boundTo(loop)
            && combat.usesRemaining(this),
        "Economy requires its actual combat/arena service graph");
    shops.attach(loop);
    machine.attach(loop, combat);
    chest.attach(loop);
    powerups.attach(loop, combat);
    combat.bindPowerups(powerups);
    this.loop = loop;
  }

  private ArenaEventLoop arena() {
    primary();
    return Objects.requireNonNull(loop, "Economy graph not attached");
  }

  public boolean boundTo(ArenaEventLoop arena) {
    primary();
    return loop == arena;
  }

  public RegionGraph regions() {
    primary();
    return regions;
  }

  public ShopService shops() {
    primary();
    return shops;
  }

  public TeamMachineService machine() {
    primary();
    return machine;
  }

  public TransactionService.Receipt shop(ShopService.Request request) {
    return shops.execute(request, arena().clock().simulationTick());
  }

  public TransactionService.Receipt team(TeamMachineService.Request request) {
    return machine.execute(request, arena().clock().simulationTick());
  }

  public ChestController chest() {
    primary();
    return chest;
  }

  public PowerupController powerups() {
    primary();
    return powerups;
  }

  public TransactionService.Receipt chest(ChestController.Request request) {
    return chest.execute(request, arena().commerceTick());
  }

  public void serviceTick(long tick) {
    remaining.serviceTick(tick);
  }

  public boolean resourcesReady() {
    return remaining.resourcesReady();
  }

  @Override
  public void capturePlayers() {
    remaining.capturePlayers();
  }

  public Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> players, int round) {
    return remaining.safeSpawnPositions(players, round);
  }

  public void roundStarted(int round, boolean first, long tick) {
    powerups.roundStarted(round, tick);
    remaining.roundStarted(round, first, tick);
  }

  public void roundCleared(int round, boolean terminal, long tick) {
    chest.roundCleared(round, terminal, arena().commerceTick());
    remaining.roundCleared(round, terminal, tick);
  }

  @Override
  public void roundSkipped(int nextRound, long tick) {
    chest.adminRoundSkipped(nextRound, arena().commerceTick());
    remaining.roundSkipped(nextRound, tick);
  }

  public RoundScheduler.Spawner spawner() {
    throw new IllegalStateException("Mob spawning belongs to the bound combat assembly");
  }

  public void expireNonPeriodic(long tick) {
    powerups.expire(tick);
    remaining.expireNonPeriodic(tick);
  }

  public void combat(long tick, boolean active) {
    machine.tick(tick);
    remaining.combat(tick, active);
  }

  public void repair(long tick) {
    remaining.repair(tick);
  }

  public void world(long tick, boolean active) {
    chest.tick(arena().commerceTick());
    if (!arena().adminPaused()) powerups.tick(tick);
    remaining.world(tick, active);
  }

  public int childAlive() {
    return remaining.childAlive();
  }

  public int queuedChildren() {
    return remaining.queuedChildren();
  }

  public int damagingProjectiles() {
    return remaining.damagingProjectiles();
  }

  public boolean migrationComplete() {
    return chest.migrationComplete() && remaining.migrationComplete();
  }

  public void terminate(MatchStateMachine.State state, String reason) {
    shops.terminate();
    machine.terminate();
    chest.terminate(arena().commerceTick());
    powerups.terminate(arena().clock().simulationTick());
    remaining.terminate(state, reason);
  }

  public boolean returnPlayers() {
    return remaining.returnPlayers();
  }

  public boolean disposeWorld() {
    // Retain the graph for journal/presentation retry; a disposed loop will no longer run P10.
    return shops.events().isEmpty()
        && machine.events().isEmpty()
        && chest.events().isEmpty()
        && powerups.events().isEmpty()
        && remaining.disposeWorld();
  }

  public void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock) {
    List<ShopService.Event> s = shops.events();
    List<TeamMachineService.Event> t = machine.events();
    List<ChestController.Event> c = chest.events();
    List<PowerupController.Event> p = powerups.events();
    RuntimeException failure = null;
    try {
      chest.publishNotices();
    } catch (RuntimeException error) {
      failure = error;
    }
    if (!s.isEmpty() || !t.isEmpty() || !c.isEmpty() || !p.isEmpty()) {
      try {
        publisher.publishEconomy(s, t, c, p);
        if (!s.isEmpty()) shops.acknowledgeThrough(s.get(s.size() - 1).sequence);
        if (!t.isEmpty()) machine.acknowledgeThrough(t.get(t.size() - 1).sequence);
        if (!c.isEmpty()) chest.acknowledgeThrough(c.get(c.size() - 1).sequence);
        if (!p.isEmpty()) powerups.acknowledgeThrough(p.get(p.size() - 1).sequence);
      } catch (RuntimeException error) {
        if (failure == null) failure = error;
        else failure.addSuppressed(error);
      }
    }
    try {
      remaining.publish(transitions, clock);
    } catch (RuntimeException error) {
      if (failure == null) failure = error;
      else failure.addSuppressed(error);
    }
    if (failure != null) throw failure;
  }

  public void rejected(UUID actor, ReasonCode reason) {
    remaining.rejected(actor, reason);
  }

  public void fault(Throwable failure, ArenaEventLoop.Phase phase) {
    remaining.fault(failure, phase);
  }
}

package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/** Actual loop/combat/economy graph and map definitions; explicit native/navigation test ports. */
public class TeamMachineIntegrationTest {
  private static final UUID MATCH = new UUID(22, 1);
  private static final Set<MatchStateMachine.State> ACTIVE =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION);

  @Test
  public void administratorRoundJumpClearsQuotaAndRestartsAtEighteenAfterTenSeconds() {
    Fixture f = new Fixture(2);
    while (f.loop.clock().roundTick() < 205) f.loop.tick();
    assertFalse(f.nativeEntities.isEmpty());
    long gold = f.buyer().wallet.balance();
    WeaponInstance pistol = f.buyer().loadout.weapons().get(1);
    assertEquals(ReasonCode.OK, f.loop.skipToRound(18));
    assertEquals(MatchStateMachine.State.INTERMISSION, f.loop.flow().state());
    assertEquals(17, f.loop.flow().round());
    assertTrue(f.nativeEntities.isEmpty());
    assertEquals(0, f.combat.childAlive());
    assertEquals(0, f.combat.queuedChildren());
    assertEquals(200, f.loop.flow().intermissionRemainingTicks(f.loop.clock().simulationTick()));
    for (int i = 0; i < 200; i++) f.loop.tick();
    assertEquals(MatchStateMachine.State.INTERMISSION, f.loop.flow().state());
    f.loop.tick();
    assertEquals(18, f.loop.flow().round());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, f.loop.flow().state());
    assertSame(pistol, f.buyer().loadout.weapons().get(1));
    assertEquals(gold, f.buyer().wallet.balance());
    assertTrue(f.nativeEntities.isEmpty());
    assertTrue(f.faults.toString(), f.faults.isEmpty());
  }

  final class Fixture
      implements ArenaEventLoop.Services,
          ArenaCombatServices.Port,
          TeamMachineService.Port,
          ChestController.Port,
          PowerupController.Port,
          ArenaEconomyServices.Publisher {
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final ProfileSnapshot profile;
    final RegionGraph regions;
    final WindowService windows;
    final LifeStateMachine life = DomainFixtures.life();
    final TransactionService transactions = new TransactionService();
    final ArenaEconomyServices economy;
    final ArenaCombatServices combat;
    final ArenaEventLoop loop;
    final List<PlayerSession> players = new ArrayList<>();
    final Set<Long> nativeEntities = new TreeSet<>();
    final Map<Long, TeamMachineService.Event> teamEvents = new TreeMap<>();
    final Map<Long, ShopService.Event> shopEvents = new TreeMap<>();
    final Map<Long, ChestController.Event> chestEvents = new TreeMap<>();
    final Map<Long, PowerupController.Event> powerupEvents = new TreeMap<>();
    boolean pickupsAllowed = true;
    boolean enemyTargets, childSpawnFails;
    int nativeMeleeKnockbacks, weaponImpulses;
    Long windowWalker;
    WeaponCombatService.Aim attackAim;
    java.util.function.UnaryOperator<Vec3> floorClamp = desired -> desired;
    Runnable combatAction, worldAction;
    final Map<UUID, Long> expiryNotices = new LinkedHashMap<>();
    final Set<String> invalidSites = new HashSet<>();
    boolean refuseNotice, repeatChestClear;
    final Map<Long, ArenaCombatServices.HitEvent> hitEvents = new TreeMap<>();
    final List<Throwable> faults = new ArrayList<>();
    final Map<UUID, TeamMachineService.Size> bodies = new HashMap<>();
    ReasonCode nativeGuard = ReasonCode.OK;
    boolean ready = true, failPublish, returned, dispose;
    int autoUntilRound;
    long input;
    final Vec3 stand;

    Fixture(int n) {
      this(n, 71);
    }

    Fixture(int n, long seed) { this(n, seed, PROFILE); }

    Fixture(int n, long seed, ProfileSnapshot profile) { this(n, seed, profile, "normal"); }

    Fixture(int n, long seed, ProfileSnapshot profile, String difficulty) {
      this(n,seed,profile,difficulty,recipe->false);
    }

    Fixture(int n,long seed,ProfileSnapshot profile,String difficulty,Predicate<String> buildables) {
      this.profile = profile;
      regions = new RegionGraph(profile.spatial, world);
      windows = new WindowService(profile, world, regions);
      stand = profile.spatial.interactions.get("team_machine").stand;
      economy =
          new ArenaEconomyServices(
              MATCH,
              profile,
              life,
              regions,
              world,
              transactions,
              seed,
              (buyer, product, request) -> this.nativeGuard,
              this,
              this,
              this,
              this,
              this,buildables);
      combat = new ArenaCombatServices(MATCH, profile, seed, life, world, windows, this, economy);
      loop = new ArenaEventLoop(MATCH, profile, seed, life, combat);
      for (SpatialDefinition.Region r : profile.spatial.regions.values()) {
        regions.unlock(r.id);
        for (BlockPos p : r.floorCells) world.floor(p);
      }
      for (SpatialDefinition.Window w : profile.spatial.windows.values())
        for (LegacyBlockState b : w.boards) world.put(b);
      for (SpatialDefinition.ChestSite c : profile.spatial.chestSites.values())
        for (LegacyBlockState b : c.blocks) world.put(b);
      // Explicit carpet-height support matching the recorded machine stand, not a production
      // fallback.
      BlockPos support =
          new BlockPos(
              (int) Math.floor(stand.x), (int) Math.floor(stand.y), (int) Math.floor(stand.z));
      world.shape(
          support,
          new Bounds(
              new Vec3(support.x, support.y, support.z),
              new Vec3(support.x + 1, stand.y, support.z + 1)));
      combat.attach(loop);
      economy.attach(loop, combat);
      loop.prepared();
      for (int i = 1; i <= n; i++) {
        PlayerSession p = DomainFixtures.player(i, stand, profile);
        players.add(p);
        assertEquals(ReasonCode.OK, loop.registerReady(p, 1));
      }
      if (loop.flow().state() == MatchStateMachine.State.WAITING)
        assertEquals(ReasonCode.OK, loop.flow().difficulty(players.get(0).id, difficulty));
      if (loop.flow().state() == MatchStateMachine.State.WAITING)
        assertEquals(
            ReasonCode.OK, loop.flow().start(players.get(0).id, loop.clock().serviceTick()));
      for (int i = 0; i < 400; i++) loop.tick();
      assertEquals(MatchStateMachine.State.ROUND_ACTIVE, loop.flow().state());
      for (PlayerSession p : players) p.wallet.credit(30000);
      power();
      atMachine();
    }

    PlayerSession buyer() {
      return players.get(0);
    }

    void atMachine() {
      buyer().move(stand);
      assertEquals(profile.spatial.interactions.get("team_machine").region, regions.regionAt(buyer().feet()));
    }

    void submit(PlayerSession actor, Runnable action) {
      assertTrue(
          loop.submit(actor.id, ++input, 1, "machine-input-" + input, ACTIVE, false, action));
    }

    void power() {
      buyer().move(profile.spatial.interactions.get("power_switch").stand);
      submit(
          buyer(),
          () ->
              assertEquals(
                  ReasonCode.OK,
                  economy.shop(
                          new ShopService.Request(
                              UUID.randomUUID(),
                              MATCH,
                              buyer().id,
                              1,
                              ShopService.Action.POWER_ON,
                              "power_switch",
                              null))
                      .reason));
      loop.tick();
    }

    void to(long tick) {
      while (loop.clock().simulationTick() < tick) {
        assertTrue(
            "Cannot advance simulation from " + loop.flow().state(),
            loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE
                || loop.flow().state() == MatchStateMachine.State.INTERMISSION);
        loop.tick();
        assertTrue(faults.toString(), faults.isEmpty());
      }
    }

    void ticks(int count) {
      for (int i = 0; i < count; i++) {
        loop.tick();
        assertTrue(faults.toString(), faults.isEmpty());
      }
    }

    TeamMachineService.Request request(PlayerSession p, TeamMachineService.Action action) {
      return new TeamMachineService.Request(
          UUID.randomUUID(),
          MATCH,
          p.id,
          1,
          action,
          "fixture-menu",
          economy.machine().wrathPurchases());
    }

    TransactionService.Receipt run(TeamMachineService.Request request) {
      TransactionService.Receipt[] result = {null};
      submit(buyer(), () -> result[0] = economy.team(request));
      loop.tick();
      assertNotNull(result[0]);
      return result[0];
    }

    TransactionService.Receipt buy(TeamMachineService.Action action) {
      return run(request(buyer(), action));
    }

    void down(PlayerSession p) {
      p.move(stand);
      assertTrue(life.damage(p.id, 100, 0, loop.clock().simulationTick()) > 0);
      assertEquals(PlayerSession.LifeState.DOWNED, p.life());
    }

    public ReasonCode guard(
        PlayerSession buyer, TeamMachineContent content, TeamMachineService.Request request) {
      return nativeGuard;
    }

    public TeamMachineService.Size standingBody(PlayerSession p) {
      return bodies.getOrDefault(p.id, new TeamMachineService.Size(.6, 1.8));
    }

    public ReasonCode guard(
        PlayerSession actor, SpatialDefinition.ChestSite site, ChestController.Request request) {
      return nativeGuard;
    }

    public boolean validSite(SpatialDefinition.ChestSite site) {
      if (invalidSites.contains(site.id)) return false;
      for (LegacyBlockState b : site.blocks) {
        if (!world.chunkLoaded(Math.floorDiv(b.position.x, 16), Math.floorDiv(b.position.z, 16)))
          return false;
        LegacyBlockState actual = world.readBlock(b.position);
        if (actual.id != b.id || actual.data != b.data) return false;
      }
      return true;
    }

    public boolean expired(ChestController.Notice notice, long connection) {
      assertEquals(ArenaEventLoop.Phase.P10, loop.phase());
      assertTrue(loop.currentConnection(notice.actor, connection));
      if (refuseNotice) return false;
      expiryNotices.put(notice.receipt, connection);
      return true;
    }

    public Vec3 floorClamp(Vec3 desired) {
      return floorClamp.apply(desired);
    }

    public boolean canPickup(PlayerSession player) {
      return pickupsAllowed;
    }

    public void publishEconomy(
        List<ShopService.Event> shops,
        List<TeamMachineService.Event> team,
        List<ChestController.Event> chest,
        List<PowerupController.Event> powerups) {
      for (ShopService.Event e : shops) shopEvents.put(e.sequence, e);
      for (TeamMachineService.Event e : team) teamEvents.put(e.sequence, e);
      for (ChestController.Event e : chest) chestEvents.put(e.sequence, e);
      for (PowerupController.Event e : powerups) powerupEvents.put(e.sequence, e);
      if (failPublish) {
        failPublish = false;
        throw new IllegalStateException("team consumer failed after applying");
      }
    }

    public MobLifecycleService.Location primaryLocation(
        MobLifecycleService.Plan p, DeterministicRandom random) {
      boolean inside = p.definition.spawn.kind != MobSpawnRule.Kind.WINDOW;
      return new MobLifecycleService.Location(
          stand.add(new Vec3(0, 0, 2)),
          inside ? null : "window_01",
          inside);
    }

    public MobLifecycleService.Location childLocation(MobLifecycleService.Plan p, Vec3 preferred) {
      return new MobLifecycleService.Location(preferred, null, true);
    }
    public MobLifecycleService.Location windowEncounterLocation(MobLifecycleService.Plan p,String id) {
      SpatialDefinition.Window window=profile.spatial.windows.get(id);
      return childSpawnFails?null:new MobLifecycleService.Location(window.spawn,id,false);
    }

    public MobLifecycleService.Geometry spawn(
        MobLifecycleService.Plan p, MobLifecycleService.Location at) {
      if (childSpawnFails && p.origin == MobLifecycleService.Origin.CHILD)
        throw new IllegalStateException("Rejected child test spawn");
      nativeEntities.add(p.id);
      return new MobLifecycleService.Geometry(at.feet, SafePositionQuery.body(at.feet, .6, 1.8));
    }

    public void remove(long id, MobLifecycleService.Removal reason) {
      nativeEntities.remove(id);
    }

    public void cancelMobActions(long id) {}

    public void cancelRepair(UUID player) {}

    public WeaponCombatService.Aim aim(UUID player) {
      if (attackAim != null) return attackAim;
      return new WeaponCombatService.Aim(stand.add(new Vec3(0, 1.6, 0)), new Vec3(0, 0, 1));
    }

    public ReasonCode actorGuard(UUID actor, boolean attack) {
      return ReasonCode.OK;
    }

    public Predicate<BlockPos> ignoredBoards(Vec3 origin) {
      return p -> false;
    }

    public boolean doubleGold() {
      return false;
    }

    public boolean instaKill() {
      return false;
    }

    public void meleeKnockback(UUID actor, Hostile target, Vec3 origin, Vec3 forward) {
      nativeMeleeKnockbacks++;
    }

    public void impulse(Hostile h, Vec3 impulse) { weaponImpulses++; }

    public void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind) {}

    public void publish(
        List<MobLifecycleService.Event> mobs,
        List<ArenaCombatServices.HitEvent> hits,
        List<EnemyCombatService.DamageEvent> enemies) {
      for (ArenaCombatServices.HitEvent e : hits) hitEvents.put(e.sequence, e);
    }

    public boolean canTarget(PlayerSession p) {
      return enemyTargets;
    } // Isolate transaction/spell tests from native movement/attacks.

    public Bounds playerBounds(PlayerSession p) {
      return SafePositionQuery.body(p.feet(), .6, 1.8);
    }

    public double armor(PlayerSession p) {
      return p.loadout.armorPoints();
    }

    public void knockback(PlayerSession p, Vec3 origin, double horizontal, double vertical) {}

    public void enemyProjectile(EnemyCombatService.Shot shot, Vec3 from, Vec3 to, boolean impact) {}

    public MobLifecycleService.Geometry geometry(MobLifecycleService.Entry e) {
      if (!nativeEntities.contains(e.plan.id))
        throw new IllegalStateException("missing test native handle");
      return new MobLifecycleService.Geometry(e.hostile.feet(), e.hostile.bounds());
    }

    public Vec3 eye(MobLifecycleService.Entry e) {
      return e.hostile.feet().add(new Vec3(0, 1.4, 0));
    }

    public MobAiService.Path path(MobLifecycleService.Entry e) {
      return MobAiService.Path.NONE;
    }

    public void movement(MobLifecycleService.Entry e, double movement) {}

    public void navigate(MobLifecycleService.Entry e, Vec3 target, double movement) {
      if (Objects.equals(windowWalker, e.plan.id) && !e.exitedWindow())
        combat.mobs().move(e.plan.id,
            new MobLifecycleService.Geometry(target, SafePositionQuery.body(target, .6, 1.8)));
    }

    public void stop(MobLifecycleService.Entry e) {}

    public MobLifecycleService.Geometry teleport(MobLifecycleService.Entry e, Vec3 feet) {
      return new MobLifecycleService.Geometry(feet, SafePositionQuery.body(feet, .6, 1.8));
    }

    public MobLifecycleService.Geometry landing(MobLifecycleService.Entry e, Vec3 preferred) {
      return teleport(e, preferred);
    }

    public MobLifecycleService.Geometry recover(MobLifecycleService.Entry e, Vec3 preferred) {
      return teleport(e, preferred);
    }

    public long navigationRevision() {
      return regions.revision();
    }

    public void pin(MobLifecycleService.Entry e) {}

    public void skill(
        MobLifecycleService.Entry e, MobAiService.SkillPhase phase, long tick, int emitted) {}

    public void serviceTick(long tick) {}

    Runnable playerCapture;
    java.util.function.BooleanSupplier playerReady = () -> true;

    public void capturePlayers() {
      if (playerCapture != null) playerCapture.run();
    }

    public boolean resourcesReady() {
      return ready && playerReady.getAsBoolean();
    }

    public Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> roster, int round) {
      Map<UUID, Vec3> points = new HashMap<>();
      for (PlayerSession p : roster) points.put(p.id, stand);
      return points;
    }

    public void roundStarted(int round, boolean first, long tick) {}

    @Override
    public void roundSkipped(int nextRound, long tick) {}

    public void roundCleared(int round, boolean terminal, long tick) {
      if (repeatChestClear) economy.chest().roundCleared(round, terminal, tick);
    }

    public RoundScheduler.Spawner spawner() {
      throw new AssertionError("duplicate spawn path");
    }

    public void expireNonPeriodic(long tick) {}

    public void combat(long tick, boolean active) {
      if (active && loop.flow().round() < autoUntilRound)
        for (Long id : new ArrayList<>(combat.mobs().hostiles().keySet()))
          combat.spell(buyer().id, id);
      if (combatAction != null) combatAction.run();
    }

    public void repair(long tick) {}

    public void world(long tick, boolean active) {
      if (worldAction != null) worldAction.run();
    }

    public int childAlive() {
      throw new AssertionError("duplicate child registry");
    }

    public int queuedChildren() {
      throw new AssertionError("duplicate child reservations");
    }

    public int damagingProjectiles() {
      return 0;
    }

    public boolean migrationComplete() {
      return true;
    }

    public void terminate(MatchStateMachine.State state, String reason) {}

    public boolean returnPlayers() {
      return returned;
    }

    public boolean disposeWorld() {
      return dispose;
    }

    Runnable statusPublish;

    public void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock) {
      if (statusPublish != null) statusPublish.run();
    }

    public void rejected(UUID actor, ReasonCode reason) {
      throw new AssertionError(reason);
    }

    public void fault(Throwable failure, ArenaEventLoop.Phase phase) {
      faults.add(failure);
    }

    void reachRound(int round, long roundTick) {
      autoUntilRound = round;
      for (int i = 0;
          i < 60000
              && (loop.flow().round() != round
                  || loop.flow().state() != MatchStateMachine.State.ROUND_ACTIVE);
          i++) loop.tick();
      assertEquals(round, loop.flow().round());
      assertEquals(MatchStateMachine.State.ROUND_ACTIVE, loop.flow().state());
      while (loop.clock().roundTick() < roundTick) {
        assertEquals(
            "Target round ended before requested tick " + roundTick,
            MatchStateMachine.State.ROUND_ACTIVE,
            loop.flow().state());
        assertEquals(round, loop.flow().round());
        loop.tick();
        assertTrue(faults.toString(), faults.isEmpty());
      }
      assertTrue(faults.toString(), faults.isEmpty());
    }
  }

  @Test
  public void ammoIncludesAliveDownedDeadAndExcludesOfflineWithoutTouchingTools() {
    Fixture f = new Fixture(4);
    f.to(100);
    PlayerSession dead = f.players.get(1), down = f.players.get(2), off = f.players.get(3);
    dead.loadout.setPerk(0, "extra_health");
    f.down(dead);
    f.to(601);
    assertEquals(PlayerSession.LifeState.DEAD, dead.life());
    f.down(down);
    f.loop.disconnect(off.id, false);
    for (PlayerSession p : f.players) p.loadout.weapon(1).restoreAmmo(1, 1);
    long balance = f.buyer().wallet.balance();
    assertTrue(f.buy(TeamMachineService.Action.AMMO).accepted());
    for (PlayerSession p : Arrays.asList(f.buyer(), dead, down))
      assertTrue(p.loadout.weapon(1).full());
    assertEquals(1, off.loadout.weapon(1).clip());
    assertEquals(PlayerSession.LifeState.DEAD, dead.life());
    assertEquals(PlayerSession.LifeState.DOWNED, down.life());
    assertTrue(dead.loadout.hasPerk("extra_health"));
    assertEquals(balance - 1000, f.buyer().wallet.balance());
    assertEquals(3, f.teamEvents.get(1L).players.size());
  }

  @Test
  public void emptyEffectAndSharedCooldownAreArenaWideAndAdvanceOnlyOnSuccess() {
    Fixture f = new Fixture(2);
    assertEquals(ReasonCode.NO_TARGETS, f.buy(TeamMachineService.Action.AMMO).reason);
    assertEquals(0, f.economy.machine().readyTick());
    f.players.get(1).loadout.weapon(1).restoreAmmo(1, 1);
    TeamMachineService.Request first = f.request(f.buyer(), TeamMachineService.Action.AMMO);
    long tick = f.loop.clock().simulationTick();
    TransactionService.Receipt receipt = f.run(first);
    assertEquals(tick + 20, f.economy.machine().readyTick());
    assertSame(receipt, f.run(first));
    TransactionService.Receipt[] second = {null};
    PlayerSession another = f.players.get(1);
    f.submit(
        another,
        () -> second[0] = f.economy.team(f.request(another, TeamMachineService.Action.REVIVE)));
    f.loop.tick();
    assertEquals(ReasonCode.COOLDOWN, second[0].reason);
    assertEquals(30000, another.wallet.balance());
    f.to(tick + 20);
    assertEquals(ReasonCode.NO_TARGETS, f.buy(TeamMachineService.Action.REVIVE).reason);
    assertEquals(tick + 20, f.economy.machine().readyTick());
  }

  @Test
  public void machineRevivesBothLifeStatesFullHealthSameSafePoseAndPreservesPerks() {
    Fixture f = new Fixture(3);
    f.to(100);
    PlayerSession dead = f.players.get(1), down = f.players.get(2);
    dead.loadout.setPerk(0, "extra_health");
    dead.loadout.setPerk(1, "extra_weapon");
    WeaponInstance third = new WeaponInstance(UUID.randomUUID(), PROFILE.weapon("rifle"), 1);
    dead.loadout.replaceWeapon(3, third);
    third.restoreAmmo(2, 3);
    f.down(dead);
    f.to(601);
    f.down(down);
    down.loadout.setPerk(0, "speed");
    f.buyer().orientation(73, -12);
    int deaths = dead.deaths(), revives = f.buyer().revives();
    long tick = f.loop.clock().simulationTick();
    assertTrue(f.buy(TeamMachineService.Action.REVIVE).accepted());
    for (PlayerSession p : Arrays.asList(dead, down)) {
      assertEquals(PlayerSession.LifeState.ALIVE, p.life());
      assertEquals(f.stand, p.feet());
      assertEquals(73, p.yaw(), 0);
      assertEquals(-12, p.pitch(), 0);
      assertEquals(tick + 60, p.invulnerableUntil());
      assertEquals(p.maxHealth(), p.hp(), 0);
    }
    assertEquals(30, dead.hp(), 0);
    assertSame(third, dead.loadout.weapon(3));
    assertEquals(2, third.clip());
    assertEquals(3, third.reserve());
    assertEquals(deaths, dead.deaths());
    assertEquals(revives, f.buyer().revives());
    assertEquals(.24, down.walkSpeed(), 1e-9);
  }

  @Test
  public void unsafeSecondTargetRejectsEntireReviveBeforePayment() {
    Fixture f = new Fixture(3);
    f.to(100);
    f.down(f.players.get(1));
    f.down(f.players.get(2));
    BlockPos center =
        new BlockPos(
            (int) Math.floor(f.stand.x), (int) Math.floor(f.stand.y), (int) Math.floor(f.stand.z));
    for (int x = -3; x <= 3; x++)
      for (int z = -3; z <= 3; z++)
        if (x != 0 || z != 0)
          for (int y = -2; y <= 4; y++)
            f.world.put(new LegacyBlockState(center.offset(x, y, z), 1, 0));
    f.bodies.put(f.players.get(2).id, new TeamMachineService.Size(1.2, 1.8));
    long balance = f.buyer().wallet.balance();
    assertEquals(ReasonCode.NO_SAFE_POSITION, f.buy(TeamMachineService.Action.REVIVE).reason);
    assertEquals(balance, f.buyer().wallet.balance());
    assertEquals(0, f.economy.machine().readyTick());
    assertTrue(f.teamEvents.isEmpty());
    for (PlayerSession p : f.players.subList(1, 3))
      assertEquals(PlayerSession.LifeState.DOWNED, p.life());
  }

  @Test
  public void actualMidCommitFailureRestoresEveryLoadoutAndWallet() throws Exception {
    Fixture f = new Fixture(2);
    WeaponInstance a = f.buyer().loadout.weapon(1), b = f.players.get(1).loadout.weapon(1);
    a.restoreAmmo(1, 2);
    b.restoreAmmo(2, 3);
    long aGeneration = a.generation();
    Field generation = WeaponInstance.class.getDeclaredField("generation");
    generation.setAccessible(true);
    generation.setLong(b, Long.MAX_VALUE);
    long balance = f.buyer().wallet.balance();
    assertEquals(ReasonCode.TECHNICAL_ERROR, f.buy(TeamMachineService.Action.AMMO).reason);
    assertEquals(balance, f.buyer().wallet.balance());
    assertEquals(1, a.clip());
    assertEquals(2, a.reserve());
    assertEquals(aGeneration, a.generation());
    assertEquals(2, b.clip());
    assertEquals(3, b.reserve());
    assertEquals(Long.MAX_VALUE, b.generation());
    assertEquals(0, f.economy.machine().readyTick());
    assertTrue(f.teamEvents.isEmpty());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void wrathUsesCapturedSphereExclusiveDelayNoLosNoHitGoldAndNeverSpillsIntoNewWave() {
    Fixture f = new Fixture(1);
    f.to(220);
    List<Hostile> mobs = new ArrayList<>(f.combat.mobs().hostiles().values());
    assertEquals(4, mobs.size());
    Vec3 origin = f.buyer().feet();
    Vec3[] points = {
      origin.add(new Vec3(15, 0, 0)),
      origin.add(new Vec3(0, 15, 0)),
      origin.add(new Vec3(15.0001, 0, 0)),
      origin.add(new Vec3(0, 0, 2))
    };
    for (int i = 0; i < 4; i++)
      f.combat
          .mobs()
          .move(
              mobs.get(i).id,
              new MobLifecycleService.Geometry(
                  points[i], SafePositionQuery.body(points[i], .6, 1.8)));
    f.world.put(
        new LegacyBlockState(
            new BlockPos(
                (int) Math.floor(origin.x),
                (int) Math.floor(origin.y) + 1,
                (int) Math.floor(origin.z) + 1),
            1,
            0));
    long balance = f.buyer().wallet.balance(), tick = f.loop.clock().simulationTick();
    assertEquals(3000, f.buy(TeamMachineService.Action.WRATH).chargedGold);
    f.buyer().move(origin.add(new Vec3(20, 0, 0)));
    f.to(tick + 40);
    assertEquals(4, f.combat.mobs().primaryAlive());
    f.loop.tick();
    assertEquals(1, f.combat.mobs().primaryAlive());
    assertEquals(3, f.teamEvents.get(2L).killed.size());
    assertEquals(balance - 3000, f.buyer().wallet.balance());
    assertTrue(f.economy.machine().pendingWraths().isEmpty());
    for (ArenaCombatServices.HitEvent hit : f.hitEvents.values()) {
      assertEquals(0, hit.gold);
      assertEquals("SPELL", hit.damageKind);
    }
    f.to(425);
    assertEquals(5, f.combat.mobs().primaryAlive());
  }

  @Test
  public void staleWrathQuoteAndEmptyTargetsNeverEscalatePriceOrCreateTask() {
    Fixture f = new Fixture(1);
    assertEquals(ReasonCode.NO_TARGETS, f.buy(TeamMachineService.Action.WRATH).reason);
    f.to(205);
    assertTrue(f.buy(TeamMachineService.Action.WRATH).accepted());
    assertEquals(4000, f.economy.machine().wrathPrice());
    f.to(f.economy.machine().readyTick());
    TeamMachineService.Request stale =
        new TeamMachineService.Request(
            UUID.randomUUID(),
            MATCH,
            f.buyer().id,
            1,
            TeamMachineService.Action.WRATH,
            "old-menu",
            0);
    long balance = f.buyer().wallet.balance();
    assertEquals(ReasonCode.STALE_VIEW, f.run(stale).reason);
    assertEquals(balance, f.buyer().wallet.balance());
    assertEquals(1, f.economy.machine().wrathPurchases());
    assertEquals(1, f.economy.machine().pendingWraths().size());
  }

  @Test
  public void committedWrathSurvivesBuyerDisconnectAndCancellationDoesNotRefund() {
    Fixture f = new Fixture(2);
    f.to(205);
    TeamMachineService.Request r = f.request(f.buyer(), TeamMachineService.Action.WRATH);
    TransactionService.Receipt receipt = f.run(r);
    long due = f.economy.machine().pendingWraths().get(0).due;
    f.loop.disconnect(f.buyer().id, false);
    f.to(due);
    f.loop.tick();
    assertEquals(0, f.combat.mobs().primaryAlive());
    assertEquals(4, f.combat.mobs().kills(r.actor));
    assertEquals(26000, f.buyer().wallet.balance());
    assertEquals(4, f.teamEvents.get(2L).killed.size());
    Fixture abort = new Fixture(1);
    abort.to(205);
    assertTrue(abort.buy(TeamMachineService.Action.WRATH).accepted());
    long balance = abort.buyer().wallet.balance();
    abort.loop.abort();
    abort.loop.tick();
    assertTrue(abort.economy.machine().pendingWraths().isEmpty());
    assertEquals(balance, abort.buyer().wallet.balance());
  }

  @Test
  public void bossIsLethalAndMagmaSplitUsesSameLifecycleAfterWrath() {
    Fixture boss = new Fixture(1);
    boss.reachRound(10, 955);
    long bossId =
        boss.combat.mobs().entries().stream()
            .filter(e -> e.plan.definition.boss())
            .findFirst()
            .get()
            .plan
            .id;
    assertTrue(boss.buy(TeamMachineService.Action.WRATH).accepted());
    long due = boss.economy.machine().pendingWraths().get(0).due;
    boss.to(due);
    boss.loop.tick();
    assertEquals(MobLifecycleService.Removal.COMBAT, boss.combat.mobs().removedReason(bossId));
    assertTrue(boss.teamEvents.get(2L).killed.contains(bossId));
    Fixture magma = new Fixture(1);
    magma.reachRound(12, 285);
    long parents = 0;
    for (MobLifecycleService.Entry e : magma.combat.mobs().entries())
      if (e.plan.mob.equals("Magma Zombie")) {
        magma.combat.mobs().exitedWindow(e.plan.id);
        parents++;
      }
    assertEquals(3, parents);
    Set<Long> primaries = new TreeSet<>(magma.combat.mobs().hostiles().keySet());
    assertEquals(15, primaries.size()); // Adopted normal R12 wave 1 includes three Magma parents.
    assertTrue(magma.buy(TeamMachineService.Action.WRATH).accepted());
    due = magma.economy.machine().pendingWraths().get(0).due;
    magma.to(due);
    magma.loop.tick();
    assertEquals(6, magma.combat.mobs().childAlive());
    assertEquals(0, magma.combat.mobs().primaryAlive());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, magma.loop.flow().state());
    assertEquals(primaries, new TreeSet<>(magma.teamEvents.get(2L).killed));
  }

  @Test
  public void publicationFailureRetriesEventsWithoutRechargingAndBlocksDisposal() {
    Fixture f = new Fixture(1);
    f.buyer().loadout.weapon(1).restoreAmmo(1, 1);
    f.failPublish = true;
    assertTrue(f.buy(TeamMachineService.Action.AMMO).accepted());
    assertEquals(28000, f.buyer().wallet.balance());
    assertEquals(1, f.faults.size());
    assertEquals(1, f.economy.machine().events().size());
    f.dispose = true;
    assertFalse(f.economy.disposeWorld());
    f.loop.tick();
    assertTrue(f.economy.machine().events().isEmpty());
    assertEquals(1, f.teamEvents.size());
    assertEquals(28000, f.buyer().wallet.balance());
    assertTrue(f.economy.disposeWorld());
  }
}

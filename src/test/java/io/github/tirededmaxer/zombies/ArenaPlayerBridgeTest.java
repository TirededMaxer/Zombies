package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.persistence.RestoreCoordinator;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;

/**
 * Real P1/P10, life/combat and player inventory projection with explicit native body/pose ports.
 */
public class ArenaPlayerBridgeTest {
  @Test public void prisonMovementUsesNativeCollisionForLiquidsInsideMapBounds() {
    Fixture x=new Fixture(PrisonProfileCompileTest.compile());PlayerSession p=x.buyer();
    Vec3 wet=new Vec3(80.5,60,-11.5);BlockPos cell=BlockPos.floor(wet);
    assertTrue(x.f.loop.profile().prisonBoiler.floodCells.contains(cell));
    x.f.world.put(new LegacyBlockState(cell,9,0));x.f.world.shapes.put(cell,Collections.emptyList());x.f.world.hazards.add(cell);
    assertFalse(StandingSpace.safe(x.f.world,wet,.6,1.8));
    x.move(p,wet,0,0,false);x.f.loop.tick();assertEquals(wet,p.feet());assertTrue(x.sampleFailures.toString(),x.sampleFailures.isEmpty());
    x.f.world.put(new LegacyBlockState(cell,10,0));
    x.move(p,wet,0,0,false);x.f.loop.tick();assertEquals(wet,p.feet());
    Vec3 foreign=new Vec3(71.5,62,.5);BlockPos outside=BlockPos.floor(foreign);assertFalse(x.f.loop.profile().prisonBoiler.floodCells.contains(outside));
    x.f.world.put(new LegacyBlockState(outside,9,0));x.f.world.shapes.put(outside,Collections.emptyList());x.f.world.hazards.add(outside);
    x.move(p,foreign,0,0,false);x.f.loop.tick();assertEquals(foreign,p.feet());
    Vec3 outOfBounds = x.f.loop.profile().spatial.gameplayBounds.max.add(new Vec3(1, 0, 0));
    x.move(p,outOfBounds,0,0,false);x.f.loop.tick();assertNotEquals(outOfBounds,p.feet());
  }
  @Test public void witherHallTrapReturnsEntrantsAllowsOutsidePlayersAndClearsAfterDeath() {
    Fixture x = new Fixture(BadBloodCombatTest.P);
    PlayerSession p = x.buyer(), other = x.f.players.get(1);
    Vec3 hall = x.f.stand;
    BlockPos cell = BadBloodCombatTest.P.spatial.regions.get("courtyard").floorCells.iterator().next();
    Vec3 outside = new Vec3(cell.x+.5,cell.y,cell.z+.5);
    boolean[] locked = {true};
    List<UUID> notices = new ArrayList<>();
    x.bridge.hallTrap(() -> locked[0], notices::add);
    x.move(other,outside,0,0,false);
    x.move(p,hall,0,0,false); x.f.loop.tick();
    assertEquals(outside,other.feet());
    x.move(p,hall.add(new Vec3(0,6,0)),0,0,false); x.f.loop.tick();
    assertEquals(hall.add(new Vec3(0,6,0)),p.feet());
    assertTrue(notices.isEmpty());
    x.move(p,outside,40,0,true); x.f.loop.tick();
    assertEquals(hall,p.feet());
    assertEquals(Collections.singletonList(p.id),notices);
    assertTrue(x.latest(p.id).teleport);
    assertEquals(hall,x.poses.get(p.id).feet);
    locked[0] = false;
    x.move(p,outside,40,0,false); x.f.loop.tick();
    assertEquals(outside,p.feet());
    assertEquals(1,notices.size());
    assertTrue(x.sampleFailures.toString(),x.sampleFailures.isEmpty());
    assertTrue(x.f.faults.toString(),x.f.faults.isEmpty());
  }

  @Test
  public void xpShowsTotalAmmunitionFractionAndNumberDuringReloadAndWeaponSwitch() {
    Fixture x = new Fixture();
    PlayerSession player = x.buyer();
    player.loadout.select(1);
    WeaponInstance gun = player.loadout.selectedWeapon();
    gun.restoreAmmo(3, 57);
    assertEquals(ReasonCode.OK, gun.beginReload(x.f.loop.clock().simulationTick()));
    x.f.loop.tick();
    assertEquals(60, x.latest(player.id).ammoLevel);
    assertEquals(60F / gun.stats().totalCapacity, x.latest(player.id).ammoFraction, 1e-6);
    player.loadout.select(0);
    x.f.loop.tick();
    assertEquals(0, x.latest(player.id).ammoLevel);
    assertEquals(0, x.latest(player.id).ammoFraction, 0);
    assertTrue(gun.reloadEndTick() > x.f.loop.clock().simulationTick());
  }
  private static final UUID WORLD = new UUID(861, 1);

  private static final class Fixture implements ArenaPlayerBridge.Port {
    final TeamMachineIntegrationTest.Fixture f;
    final Map<UUID, ArenaPlayerBridge.Sample> poses = new HashMap<>();
    final Map<UUID, Long> connections = new HashMap<>();
    final Map<UUID, UiRenderer.Inventory> inventories = new HashMap<>();
    final List<ArenaPlayerBridge.Projection> applied = new ArrayList<>();
    final List<Throwable> sampleFailures = new ArrayList<>();
    final ArenaPlayerBridge bridge;
    UUID failPlayer;
    int fire;
    boolean sampleFails;

    Fixture() { this(DomainFixtures.PROFILE); }

    Fixture(ProfileSnapshot profile) {
      f = new TeamMachineIntegrationTest().new Fixture(2, 71, profile);
      bridge = new ArenaPlayerBridge(f.loop, WORLD, f.regions, f.world, this);
      for (PlayerSession p : f.players) {
        connections.put(p.id, 1L);
        move(p, p.feet(), 0, 0, false);
      }
      f.statusPublish =
          () -> {
            try {
              bridge.publish();
            } catch (Exception e) {
              throw new IllegalStateException(e);
            }
          };
      f.loop.tick();
      f.playerCapture = bridge::capture;
      f.playerReady = bridge::synchronizedPlayers;
      applied.clear();
    }

    PlayerSession buyer() {
      return f.buyer();
    }

    void move(PlayerSession p, Vec3 feet, float yaw, float pitch, boolean sneak) {
      poses.put(p.id, new ArenaPlayerBridge.Sample(WORLD, feet, yaw, pitch, sneak));
    }

    void down(PlayerSession p) {
      f.to(70);
      f.combatAction =
          () -> {
            f.combatAction = null;
            assertTrue(f.life.damage(p.id, 1000, 0, f.loop.clock().simulationTick()) > 0);
          };
      f.loop.tick();
      assertEquals(PlayerSession.LifeState.DOWNED, p.life());
    }

    ArenaPlayerBridge.Projection latest(UUID id) {
      for (int i = applied.size() - 1; i >= 0; i--)
        if (applied.get(i).player.equals(id)) return applied.get(i);
      throw new AssertionError("Missing native plan");
    }

    public boolean connected(UUID id, long generation) {
      return Objects.equals(connections.get(id), generation);
    }

    public ArenaPlayerBridge.Size body(UUID p, long generation) {
      return new ArenaPlayerBridge.Size(.6, 1.8);
    }

    public ArenaPlayerBridge.Sample sample(UUID p, long generation) {
      assertEquals(ArenaEventLoop.Phase.P1, f.loop.phase());
      if (sampleFails) throw new IllegalStateException("Native sample unavailable");
      return poses.get(p);
    }

    public void apply(ArenaPlayerBridge.Projection p) {
      assertTrue(
          f.loop.phase() == ArenaEventLoop.Phase.P10
              || f.loop.phase() == ArenaEventLoop.Phase.SERVICE);
      if (p.player.equals(failPlayer)) {
        failPlayer = null;
        throw new IllegalStateException("Native teleport failed");
      }
      applied.add(p);
      ArenaPlayerBridge.Sample old = poses.get(p.player);
      if (p.teleport)
        poses.put(
            p.player,
            new ArenaPlayerBridge.Sample(
                WORLD,
                p.feet,
                p.yaw,
                p.pitch,
                old != null && old.sneaking && p.life == PlayerSession.LifeState.ALIVE));
    }

    public Frame frame(UUID p, long generation) {
      return new Frame(p, WORLD, f.loop.matchId(), generation, 1);
    }

    public String locale(UUID p) {
      return "zh_cn";
    }

    public void inventory(UiRenderer.Inventory p) {
      inventories.put(p.frame.viewer, p);
    }

    public int fireTicks(UUID p, long tick) {
      return fire;
    }

    public void failed(UUID p, Throwable error) {
      sampleFailures.add(error);
    }
  }

  private static final class Waiting implements ArenaPlayerBridge.Port, ArenaManager.Port {
    final ArenaEventLoopTest.Fixture game =
        new ArenaEventLoopTest().new Fixture(0, "normal", false);
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final RegionGraph regions = new RegionGraph(DomainFixtures.PROFILE.spatial, world);
    final ArenaPlayerBridge bridge = new ArenaPlayerBridge(game.loop, WORLD, regions, world, this);
    final ArenaManager manager;
    final Map<UUID, ArenaPlayerBridge.Projection> applied = new HashMap<>();
    final Map<UUID, UiRenderer.Inventory> inventories = new HashMap<>();

    Waiting() throws Exception {
      for (SpatialDefinition.Region r : DomainFixtures.PROFILE.spatial.regions.values())
        for (BlockPos cell : r.floorCells) world.floor(cell);
      JsonObject config =
          new JsonParser()
              .parse(
                  new String(
                      Files.readAllBytes(
                          Paths.get("docs/development/contracts/config.example.json")),
                      java.nio.charset.StandardCharsets.UTF_8))
              .getAsJsonObject();
      manager =
          new ArenaManager(
              new RuntimeConfiguration(config, DomainFixtures.PROFILE),
              this);
      manager.install("dead_end_1", WORLD, game.loop);
    }

    ArenaManager.Ticket stage(int id) throws Exception {
      ArenaManager.Join result = manager.join(new UUID(0, id), 1, "dead_end_1");
      assertEquals(ReasonCode.OK, result.reason);
      manager.stageIngress(result.ticket.player, result.ticket.match, 1);
      return result.ticket;
    }

    public boolean connected(UUID p, long connection) {
      return connection == 1;
    }

    public ArenaPlayerBridge.Size body(UUID p, long c) {
      return new ArenaPlayerBridge.Size(.6, 1.8);
    }

    public ArenaPlayerBridge.Sample sample(UUID p, long c) {
      throw new AssertionError("Waiting staging is not P1");
    }

    public void apply(ArenaPlayerBridge.Projection projection) {
      assertTrue(projection.initial);
      applied.put(projection.player, projection);
    }

    public Frame frame(UUID p, long c) {
      return new Frame(p, WORLD, game.loop.matchId(), c, 1);
    }

    public String locale(UUID p) {
      return "en_us";
    }

    public void inventory(UiRenderer.Inventory inventory) {
      inventories.put(inventory.frame.viewer, inventory);
    }

    public int fireTicks(UUID p, long tick) {
      return 0;
    }

    public void failed(UUID player, Throwable error) {
      throw new AssertionError(error);
    }

    public boolean recoveryReady(UUID p) {
      return true;
    }

    public boolean roomReady(String id, UUID world, ArenaEventLoop loop) {
      return true;
    }

    public void enter(
        ArenaManager.Ticket
            t) {} // Explicit no-IO fixture; durable boundary is covered in ArenaAdmissionTest.

    public PlayerSession stageWaiting(ArenaManager.Ticket t) throws Exception {
      return bridge.stageWaiting(t);
    }

    public void stageDead(ArenaManager.Ticket t, long connection) {
      throw new AssertionError();
    }

    public void returnOriginal(UUID p) {
      throw new AssertionError();
    }

    public boolean roomReleased(ArenaManager.Room room) {
      return false;
    }

    public void failed(String arena, Throwable error) {
      throw new AssertionError(error);
    }
  }

  @Test
  public void stagedWaitingUsesActualSupportAndWaitingInventoryBeforeLifeReadiness()
      throws Exception {
    Waiting x = new Waiting();
    ArenaManager.Ticket t = x.stage(1);
    ArenaPlayerBridge.Projection p = x.applied.get(t.player);
    assertTrue(p.waiting);
    assertTrue(p.teleport);
    assertEquals(20, p.hp, 0);
    assertFalse(p.flying);
    assertTrue(StandingSpace.safe(x.world, p.feet, .6, 1.8));
    assertEquals("alley", x.regions.regionAt(p.feet));
    assertEquals(UiContent.InventoryState.WAITING, x.inventories.get(t.player).state);
    assertTrue(x.game.life.players().isEmpty());
    assertEquals(ArenaManager.Admission.STAGED, t.state());
    x.manager.completed(t, 1, RestoreCoordinator.Outcome.ENTERED, null);
    assertEquals(p.feet, x.game.life.player(t.player).feet());
    assertEquals(ArenaManager.Admission.READY, t.state());
  }

  @Test
  public void offlineOriginalSeatDoesNotShiftOtherPlayersFormalSpawnSlots() throws Exception {
    Waiting x = new Waiting();
    ArenaManager.Ticket first = x.stage(1), second = x.stage(2);
    x.manager.completed(first, 1, RestoreCoordinator.Outcome.ENTERED, null);
    x.manager.completed(second, 1, RestoreCoordinator.Outcome.ENTERED, null);
    PlayerSession p = x.game.life.player(first.player);
    x.game.life.disconnect(p.id, false);
    Map<UUID, Vec3> positions = x.bridge.spawnPositions(x.game.life.players());
    assertFalse(positions.containsKey(first.player));
    assertEquals(
        DomainFixtures.PROFILE.spatial.playerSpawns.get(1).feet, positions.get(second.player));
  }

  @Test
  public void actualP1SamplePrecedesP6AndNativeHealthIsNeverCombatAuthority() {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    Vec3 feet = p.feet().add(new Vec3(.1, 0, 0));
    x.move(p, feet, 35, 12, true);
    x.f.combatAction =
        () -> {
          assertEquals(feet, p.feet());
          assertEquals(35, p.yaw(), 0);
          assertTrue(p.sneaking());
        };
    x.f.loop.tick();
    assertEquals(feet, p.feet());
    assertEquals(20, x.latest(p.id).hp, 0);
    assertFalse(x.latest(p.id).flying);
    assertEquals(.2, x.latest(p.id).walkSpeed, .00001);
    assertTrue(x.bridge.synchronizedPlayers());
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void downedPlayerKeepsFixedFeetAndCorpseYawWhileCameraMayTurnAndInventoryIsEmpty() {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    p.orientation(27, 0);
    WeaponInstance gun = p.loadout.weapon(1);
    int clip = gun.clip();
    p.loadout.setPerk(0, "speed");
    x.down(p);
    Vec3 anchor = p.downAnchor();
    float corpseYaw = p.downYaw();
    x.move(p, anchor.add(new Vec3(4, 2, 0)), 91, -12, true);
    x.f.loop.tick();
    assertEquals(anchor, p.feet());
    assertEquals(anchor, x.latest(p.id).feet);
    assertTrue(x.latest(p.id).teleport);
    assertEquals(corpseYaw, p.downYaw(), 0);
    assertEquals(91, p.yaw(), 0);
    assertEquals(91, x.latest(p.id).yaw, 0);
    assertEquals(-12, x.latest(p.id).pitch, 0);
    assertTrue(x.latest(p.id).freeze);
    assertEquals(1, x.latest(p.id).hp, 0);
    assertFalse(p.sneaking());
    assertEquals(0, x.latest(p.id).ammoLevel);
    assertEquals(0, x.latest(p.id).ammoFraction, 0);
    assertEquals(clip, gun.clip());
    assertTrue(p.loadout.hasPerk("speed"));
    UiRenderer.Inventory inv = x.inventories.get(p.id);
    assertEquals(UiContent.InventoryState.DOWNED, inv.state);
    assertTrue(inv.contents.stream().allMatch(Objects::isNull));
    assertTrue(inv.armor.stream().allMatch(Objects::isNull));
  }

  @Test
  public void failedReviveProjectionCannotReplaceItsNewFeetWithTheOldNativeSample() {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    x.down(p);
    Vec3 target = p.feet().add(new Vec3(.1, 0, 0));
    assertEquals(
        ReasonCode.OK,
        x.f.life.machineRevive(
            Collections.singletonMap(p.id, target), x.f.loop.clock().simulationTick()));
    x.failPlayer = p.id;
    x.f.loop.tick();
    assertEquals(target, p.feet());
    assertFalse(x.bridge.synchronizedPlayers());
    x.move(p, target.add(new Vec3(4, 0, 0)), 0, 0, false);
    x.f.loop.tick();
    assertEquals(target, p.feet());
    assertEquals(target, x.latest(p.id).feet);
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, x.f.loop.flow().state());
    assertTrue(x.bridge.synchronizedPlayers());
    assertEquals(PlayerSession.LifeState.ALIVE, p.life());
    assertEquals(1, x.f.faults.size());
  }

  @Test
  public void oneFailedNativeProjectionDoesNotStarveTheOtherPlayer() {
    Fixture x = new Fixture();
    PlayerSession one = x.buyer(), two = x.f.players.get(1);
    x.applied.clear();
    x.failPlayer = one.id;
    x.f.loop.tick();
    assertTrue(x.applied.stream().anyMatch(p -> p.player.equals(two.id)));
    assertFalse(x.bridge.synchronizedPlayers());
    assertEquals(1, x.f.faults.size());
  }

  @Test
  public void extraHealthSpeedAndFireReadCurrentEffectiveLifeWithoutChangingOwnedSkills() {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    p.loadout.setPerk(0, "extra_health");
    p.applyPerkHealthChange(20);
    p.loadout.setPerk(1, "speed");
    x.fire = 35;
    x.f.loop.tick();
    assertEquals(30, x.latest(p.id).maxHp, 0);
    assertEquals(30, x.latest(p.id).hp, 0);
    assertEquals(.24, x.latest(p.id).walkSpeed, .00001);
    assertEquals(35, x.latest(p.id).fireTicks);
    x.down(p);
    assertEquals(0, x.latest(p.id).fireTicks);
    assertTrue(p.loadout.hasPerk("extra_health"));
    assertEquals(
        ReasonCode.OK,
        x.f.life.machineRevive(
            Collections.singletonMap(p.id, p.downAnchor()), x.f.loop.clock().simulationTick()));
    x.f.loop.tick();
    assertEquals(30, x.latest(p.id).hp, 0);
    assertEquals(.24, x.latest(p.id).walkSpeed, .00001);
  }

  @Test
  public void deadSpectatorMovesWithoutRevivalOrMovingTheCorpseAndHasGhostTools() {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    x.down(p);
    for (int i = 0; i < p.rules.bleedTicks; i++) x.f.loop.tick();
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    Vec3 corpse = p.downAnchor();
    Vec3 camera = p.feet().add(new Vec3(0, 3, 0));
    x.move(p, camera, 140, 0, false);
    x.f.loop.tick();
    assertEquals(camera, p.feet());
    assertEquals(corpse, p.downAnchor());
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    assertTrue(x.latest(p.id).flying);
    assertEquals(20, x.latest(p.id).hp, 0);
    assertEquals(UiContent.InventoryState.DEAD_SPECTATOR, x.inventories.get(p.id).state);
    assertTrue(x.inventories.get(p.id).contents.stream().anyMatch(Objects::nonNull));
  }

  @Test
  public void technicalPauseFreezesFeetWithoutCancellingHeldSneakOrAdvancingBleed() {
    Fixture x = new Fixture();
    PlayerSession rescuer = x.buyer(), down = x.f.players.get(1);
    x.down(down);
    x.move(rescuer, rescuer.feet(), 0, 0, true);
    x.f.loop.tick();
    assertEquals(
        ReasonCode.OK, x.f.life.attemptRescue(rescuer.id, x.f.loop.clock().simulationTick()));
    int bleed = down.bleedRemaining();
    int progress = down.rescueProgress();
    Vec3 feet = rescuer.feet();
    x.f.ready = false;
    x.move(rescuer, feet.add(new Vec3(.5, 0, 0)), 0, 0, true);
    for (int i = 0; i < 4; i++) x.f.loop.tick();
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, x.f.loop.flow().state());
    // The first P1 precedes pause detection, so the last accepted physical foot frame is retained.
    assertTrue(rescuer.sneaking());
    assertEquals(progress, down.rescueProgress());
    assertEquals(bleed, down.bleedRemaining());
    assertEquals(rescuer.id, down.rescueOwner());
    assertTrue(x.latest(rescuer.id).freeze);
  }

  @Test
  public void missingNativeSamplePausesAndCannotExecuteAQueuedShotAsNormalGameplay() {
    Fixture x = new Fixture();
    x.sampleFails = true;
    WeaponInstance gun = x.buyer().loadout.weapon(1);
    int clip = gun.clip();
    x.f.submit(x.buyer(), () -> x.f.combat.fire(UUID.randomUUID(), x.buyer().id, 1, gun.id));
    x.f.loop.tick();
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, x.f.loop.flow().state());
    assertEquals(clip, gun.clip());
    assertEquals(2, x.sampleFailures.size());
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void outsideMapRecoveryUsesActualLastSafePointAndCannotResampleTheEscapedFeet() {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    Vec3 safe = p.feet();
    Vec3 unmapped =
        new Vec3(safe.x, x.f.loop.profile().spatial.gameplayBounds.max.y - 1, safe.z);
    assertTrue(x.f.loop.profile().spatial.gameplayBounds.contains(unmapped));
    assertNull(x.f.regions.regionAt(unmapped));
    x.move(p, unmapped, 0, 0, false);
    x.f.loop.tick();
    assertEquals(safe, p.feet());
    assertTrue(x.latest(p.id).teleport);
    assertTrue(x.sampleFailures.isEmpty());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, x.f.loop.flow().state());
    PlayerSession other = x.f.players.get(1);
    assertEquals(ReasonCode.OK, other.loadout.select(1));
    WeaponInstance otherGun = other.loadout.weapon(1);
    int otherClip = otherGun.clip();
    x.f.submit(
        other,
        () -> {
          assertFalse(x.bridge.poseCurrent(p.id, 1));
          assertTrue(x.bridge.poseCurrent(other.id, 1));
          x.f.combat.fire(UUID.randomUUID(), other.id, 1, otherGun.id);
        });
    x.move(p, new Vec3(100000, -20, 100000), 0, 0, false);
    x.f.loop.tick();
    assertEquals(safe, p.feet());
    assertEquals(safe, x.latest(p.id).feet);
    assertTrue(x.latest(p.id).teleport);
    assertTrue(x.bridge.synchronizedPlayers());
    assertTrue(x.bridge.poseCurrent(p.id, 1));
    assertEquals(otherClip - 1, otherGun.clip());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, x.f.loop.flow().state());
    // Transport can be revoked one tick before its normal quit updates life authority.
    ArenaPlayerBridge.Projection previous = x.latest(p.id);
    x.connections.remove(p.id);
    while (x.f.loop.clock().simulationTick() < otherGun.nextAttackTick()) x.f.loop.tick();
    x.f.submit(other, () -> x.f.combat.fire(UUID.randomUUID(), other.id, 1, otherGun.id));
    x.f.loop.tick();
    assertSame(previous, x.latest(p.id));
    assertEquals(otherClip - 2, otherGun.clip());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, x.f.loop.flow().state());
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void deadRebindProjectsSafelyBeforeReconnectAndNeverCreatesAnAlivePlayer()
      throws Exception {
    Fixture x = new Fixture();
    PlayerSession p = x.buyer();
    x.down(p);
    while (p.life() == PlayerSession.LifeState.DOWNED) x.f.loop.tick();
    Vec3 corpse = p.downAnchor();
    x.f.loop.disconnect(p.id, false);
    x.connections.put(p.id, 2L);
    int deaths = p.deaths();
    x.bridge.stageDead(p.id, 2);
    assertFalse(p.connected());
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    assertEquals(2, x.latest(p.id).connection);
    assertTrue(x.latest(p.id).initial);
    assertTrue(x.latest(p.id).flying);
    assertEquals(ReasonCode.OK, x.f.loop.reconnect(p.id, 2));
    x.f.loop.tick();
    assertTrue(p.connected());
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    assertEquals(deaths, p.deaths());
    assertEquals(corpse, p.downAnchor());
    assertEquals(UiContent.InventoryState.DEAD_SPECTATOR, x.inventories.get(p.id).state);
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

/** Actual placement/lifecycle and adopted coordinates; explicit test body dimensions and shapes. */
public class MobSpawnPlacementTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;
  private static final UUID MATCH = new UUID(60, 1);

  // Reuse known geometry solely to exercise selection through the real compiler and
  // placement service; this fixture does not represent a reconstructed Prison map.
  private static ProfileSnapshot prisonPolicyFixture() {
    DefinitionSource source = DefinitionSource.classpath(MobSpawnPlacementTest.class.getClassLoader());
    return new DefinitionCompiler(path -> {
      if (!path.equals("profile-manifest.json")) return source.open(path);
      JsonObject manifest;
      try (Reader reader = new InputStreamReader(source.open(path), StandardCharsets.UTF_8)) {
        manifest = JsonParser.parseReader(reader).getAsJsonObject();
      }
      manifest.addProperty("profileId", GameMap.PRISON.profileId);
      return new ByteArrayInputStream(manifest.toString().getBytes(StandardCharsets.UTF_8));
    }).compile();
  }

  private static final class Fixture implements MobLifecycleService.Port {
    final ProfileSnapshot profile;
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final RegionGraph regions;
    final LifeStateMachine life = DomainFixtures.life();
    final DeterministicRandom random = new DeterministicRandom(20);
    final Map<Long, MobLifecycleService.Plan> temporary = new TreeMap<>(),
        nativeBodies = new TreeMap<>();
    final List<MobLifecycleService.Plan> attempts = new ArrayList<>();
    final MobSpawnPlacement placement;
    final MobLifecycleService mobs;
    final RoundScheduler scheduler;
    MobSpawnPlacement.Size size = new MobSpawnPlacement.Size(.6, 1.8);
    boolean failDimensions, failRegistration, failRollback;
    int rollbacks;

    Fixture(int round) { this(round, P); }

    Fixture(int round, ProfileSnapshot profile) {
      this.profile = profile;
      regions = new RegionGraph(profile.spatial, world);
      placement =
          new MobSpawnPlacement(
              MATCH,
              profile,
              regions,
              world,
              life,
              p -> {
                temporary.put(p.id, p);
                if (failDimensions)
                  throw new IllegalStateException("dimensions failed after native reservation");
                return size;
              });
      mobs = new MobLifecycleService(MATCH, profile, this, random);
      mobs.startRound("normal", round);
      scheduler = new RoundScheduler(profile, "normal", round, new DeterministicRandom(100));
      scheduler.releaseDue(Long.MAX_VALUE);
    }

    RoundScheduler.Token token(String mob) {
      for (RoundScheduler.Token t : scheduler.pendingTokens()) if (t.mob.equals(mob)) return t;
      throw new AssertionError(mob);
    }

    void support(Vec3 point) {
      int x = (int) Math.floor(point.x),
          z = (int) Math.floor(point.z),
          y = (int) Math.floor(point.y - 1e-8);
      double top = point.y;
      for (int dx = -1; dx <= 1; dx++)
        for (int dz = -1; dz <= 1; dz++)
          world.shape(
              new BlockPos(x + dx, y, z + dz),
              new Bounds(new Vec3(x + dx, y, z + dz), new Vec3(x + dx + 1, top, z + dz + 1)));
    }

    void openWindow(String id) {
      SpatialDefinition.Window w = profile.spatial.windows.get(id);
      support(w.spawn);
      support(w.landing);
      if (life.players().isEmpty()) life.add(DomainFixtures.player(900, w.landing, profile));
    }

    MobLifecycleService.Entry spawn(String family, long now) throws Exception {
      Long id = mobs.spawnPrimary(token(family), now);
      return id == null ? null : mobs.entry(id);
    }

    public MobLifecycleService.Location primaryLocation(
        MobLifecycleService.Plan p, DeterministicRandom r) {
      attempts.add(p);
      return placement.primary(p, r);
    }

    public MobLifecycleService.Location childLocation(MobLifecycleService.Plan p, Vec3 preferred) {
      attempts.add(p);
      return placement.child(p, preferred);
    }
    public MobLifecycleService.Location windowEncounterLocation(MobLifecycleService.Plan p,String window) {
      attempts.add(p);return placement.windowEncounter(p,window);
    }

    public MobLifecycleService.Geometry spawn(
        MobLifecycleService.Plan p, MobLifecycleService.Location l) {
      assertSame(p, temporary.get(p.id));
      nativeBodies.put(p.id, p);
      if (failRegistration) throw new IllegalStateException("inserted but failed");
      temporary.remove(p.id);
      return new MobLifecycleService.Geometry(
          l.feet, SafePositionQuery.body(l.feet, size.width, size.height));
    }

    public void remove(long id, MobLifecycleService.Removal r) {
      if (r == MobLifecycleService.Removal.SPAWN_ROLLBACK) {
        rollbacks++;
        if (failRollback) throw new IllegalStateException("unremoved preflight body");
      }
      nativeBodies.remove(id);
      temporary.remove(id);
      if (r != MobLifecycleService.Removal.SPAWN_ROLLBACK) placement.release(id);
    }

    public void cancelActions(long id) {
      placement.release(id);
    }

    public void primaryRemoved(long id) {}
  }

  @Test
  public void prisonWindowEncounterUsesItsAssignedWindowAndActualBodyWithoutOrdinaryQuotaOrRandom() throws Exception {
    Fixture f=new Fixture(1,prisonPolicyFixture());SpatialDefinition.Window w=f.profile.spatial.windows.values().stream()
        .filter(window->window.region.equals("hotel")).findFirst().get();f.openWindow(w.id);
    assertNull(f.mobs.spawnWindowEncounter("escape","Zombie",w.id,0));assertTrue(f.temporary.isEmpty());
    long id=f.attempts.get(0).id;f.regions.unlock(w.region);
    BlockPos obstruction=BlockPos.floor(w.spawn);f.world.shape(obstruction,
        new Bounds(new Vec3(w.spawn.x+.32,w.spawn.y,w.spawn.z-.6),new Vec3(w.spawn.x+.5,w.spawn.y+2,w.spawn.z+.6)));
    f.size=new MobSpawnPlacement.Size(.8,1.8);assertNull(f.mobs.spawnWindowEncounter("escape","Zombie",w.id,1));
    f.size=new MobSpawnPlacement.Size(.3,.975);Long spawned=f.mobs.spawnWindowEncounter("escape","Zombie",w.id,2);
    assertNotNull(spawned);assertEquals(id,spawned.longValue());assertEquals(w.id,f.mobs.entry(id).window);assertFalse(f.mobs.entry(id).exitedWindow());
    assertEquals(0,f.mobs.primaryAlive());assertEquals(1,f.mobs.childAlive());assertEquals(0,f.random.drawCount());
    assertEquals(8,f.scheduler.remainingPlanned());f.mobs.terminate(3);assertTrue(f.nativeBodies.isEmpty());assertTrue(f.temporary.isEmpty());
  }

  @Test
  public void onlyLivingConnectedPlayersEnableWindowsWithinFortyBlocks() throws Exception {
    Fixture f = new Fixture(1);
    f.openWindow("window_01");
    PlayerSession player=f.life.player(new UUID(0,900));
    Vec3 spawn=P.spatial.windows.get("window_01").spawn;
    player.move(spawn.add(new Vec3(40.01,0,0)));
    assertNull(f.spawn("Zombie",0));
    assertEquals(0,f.random.drawCount());
    player.move(spawn.add(new Vec3(40,0,0)));
    assertNotNull(f.spawn("Zombie",1));
  }

  @Test
  public void prisonOccupiedSectionActivatesDistantWindowsWithoutChangingOldMaps() throws Exception {
    ProfileSnapshot prison = prisonPolicyFixture();
    Fixture f = new Fixture(1, prison);
    f.openWindow("window_01");
    Vec3 far = new Vec3(12.5, 69, 42.5);
    f.support(far);
    f.life.player(new UUID(0,900)).move(far);
    assertEquals("alley", f.regions.regionAt(far));
    assertTrue(far.distanceSquared(prison.spatial.windows.get("window_01").spawn) > 40 * 40);
    assertNotNull(f.spawn("Zombie", 0));

    for (ProfileSnapshot old : Arrays.asList(P,
        new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader()))
            .compile("profiles/bad_blood_v1/profile-manifest.json"))) {
      Fixture previous = new Fixture(1, old);
      String window = old.spatial.windows.keySet().iterator().next();
      previous.openWindow(window);
      previous.life.player(new UUID(0,900)).move(
          old.spatial.windows.get(window).spawn.add(new Vec3(40.01,0,0)));
      assertNull(previous.spawn("Zombie",0));
    }
  }

  @Test
  public void prisonOpenButUnoccupiedSectionDoesNotSpawnEvenWhenNearby() throws Exception {
    Fixture f = new Fixture(1, prisonPolicyFixture());
    SpatialDefinition.Window hotel = f.profile.spatial.windows.values().stream()
        .filter(w -> w.region.equals("hotel")).findFirst().get();
    f.openWindow(hotel.id);
    f.regions.unlock("hotel");
    Vec3 alley = new Vec3(20.5,69,30.5);
    f.support(alley);
    f.life.player(new UUID(0,900)).move(alley);
    assertEquals("alley", f.regions.regionAt(alley));
    assertTrue(alley.distanceSquared(hotel.spawn) < 40 * 40);
    assertNull(f.spawn("Zombie",0));
    f.life.player(new UUID(0,900)).move(hotel.landing);
    assertNotNull(f.spawn("Zombie",1));
  }

  @Test
  public void prisonAirbornePlayerKeepsFloorSectionAndDisconnectedPlayerCannotActivateIt()
      throws Exception {
    Fixture f = new Fixture(1, prisonPolicyFixture());
    f.openWindow("window_01");
    Vec3 floor = new Vec3(12.5,69,42.5);
    f.support(floor);
    PlayerSession player = f.life.player(new UUID(0,900));
    player.move(floor.add(new Vec3(0,5,0)));
    assertNull(f.regions.regionAt(player.feet()));
    assertEquals("alley",f.regions.regionBelow(player.feet(),32));
    assertNotNull(f.spawn("Zombie",0));
    f.life.disconnect(player.id, false);
    assertNull(f.spawn("Zombie",1));
  }

  @Test
  public void noSafeWindowPreservesQuotaIdentityAndRollsBackPreflightWithoutDrawing()
      throws Exception {
    Fixture f = new Fixture(1);
    assertNull(f.spawn("Zombie", 0));
    assertEquals(0, f.random.drawCount());
    assertTrue(f.temporary.isEmpty());
    long id = f.attempts.get(0).id;
    assertEquals(0, f.mobs.primaryAlive());
    assertEquals(8, f.scheduler.remainingPlanned());
    f.openWindow("window_01");
    MobLifecycleService.Entry e = f.spawn("Zombie", 20);
    assertEquals(id, e.plan.id);
    assertEquals(20, e.plan.bornTick);
    assertEquals(1, f.random.drawCount());
    assertEquals("window_01", e.window);
  }

  @Test
  public void failedRegistrationKeepsPreferenceAndSuccessUsesActualRetryBirthTick()
      throws Exception {
    Fixture f = new Fixture(1);
    f.openWindow("window_01");
    f.openWindow("window_02");
    f.failRegistration = true;
    try {
      f.spawn("Zombie", 0);
      fail();
    } catch (IllegalStateException expected) {
    }
    long id = f.attempts.get(0).id;
    long draws = f.random.drawCount();
    assertTrue(f.nativeBodies.isEmpty());
    assertEquals(1, f.placement.preferences());
    f.failRegistration = false;
    MobLifecycleService.Entry e = f.spawn("Zombie", 20);
    assertEquals(id, e.plan.id);
    assertEquals(20, e.plan.bornTick);
    assertEquals(draws, f.random.drawCount());
    f.mobs.terminate(21);
    assertEquals(0, f.placement.preferences());
    assertTrue(f.nativeBodies.isEmpty());
  }

  @Test
  public void unsafeOrLockedWindowCannotEnterCandidatesAndLiveInvalidationDoesNotReroll()
      throws Exception {
    Fixture f = new Fixture(1);
    f.openWindow("window_01");
    f.openWindow("window_02");
    f.openWindow("window_05");
    f.failRegistration = true;
    try {
      f.spawn("Zombie", 0);
      fail();
    } catch (IllegalStateException expected) {
    }
    long draws = f.random.drawCount();
    MobLifecycleService.Plan plan = f.attempts.get(0);
    MobLifecycleService.Location first = f.placement.primary(plan, f.random);
    assertTrue(f.regions.isOpen(P.spatial.windows.get(first.window).region));
    f.world.hazards.add(
        new BlockPos(
            (int) Math.floor(first.feet.x),
            (int) Math.floor(first.feet.y - 1e-8),
            (int) Math.floor(first.feet.z)));
    f.failRegistration = false;
    MobLifecycleService.Entry e = f.spawn("Zombie", 20);
    assertNotNull(e);
    assertNotEquals(first.window, e.window);
    assertEquals(draws, f.random.drawCount());
    assertNotEquals("window_05", e.window);
  }

  @Test
  public void actualBodyWidthRejectsNarrowSpawnAndOpenInteriorIsRequired() throws Exception {
    Fixture f = new Fixture(1);
    SpatialDefinition.Window w = P.spatial.windows.get("window_01");
    f.openWindow(w.id);
    f.world.shape(
        new BlockPos((int) Math.floor(w.spawn.x), (int) w.spawn.y, (int) Math.floor(w.spawn.z)),
        new Bounds(
            new Vec3(w.spawn.x + .32, w.spawn.y, w.spawn.z - .6),
            new Vec3(w.spawn.x + .5, w.spawn.y + 2, w.spawn.z + .6)));
    f.size = new MobSpawnPlacement.Size(.8, 1.8);
    assertNull(f.spawn("Zombie", 0));
    f.size = new MobSpawnPlacement.Size(.3, .975);
    assertNotNull(f.spawn("Zombie", 20));
    Fixture g = new Fixture(1);
    g.support(w.spawn);
    assertNull(g.spawn("Zombie", 0));
    assertTrue(g.temporary.isEmpty());
  }

  @Test
  public void blazesUseEveryFreeFixedAnchorBeforeNearbyOverflowAndRespectLockedAreas()
      throws Exception {
    Fixture f = new Fixture(15);
    f.regions.unlock("power_station");
    Set<Vec3> anchors = new HashSet<>();
    for (com.google.gson.JsonElement element :
        P.document("mob-combat-adopted").getAsJsonArray("blaze_spawn")) {
      com.google.gson.JsonArray xyz = element.getAsJsonObject().getAsJsonArray("ground_anchor");
      Vec3 at = new Vec3(xyz.get(0).getAsDouble(), xyz.get(1).getAsDouble(), xyz.get(2).getAsDouble());
      anchors.add(at);
      f.support(at);
    }
    Set<Vec3> actual = new HashSet<>();
    for (int i = 0; i < anchors.size(); i++) {
      MobLifecycleService.Entry e = f.spawn("Blaze", i);
      assertNotNull(e);
      assertNull(e.window);
      assertTrue(e.exitedWindow());
      assertTrue(actual.add(e.hostile.feet()));
    }
    assertEquals(anchors, actual);

    Fixture locked = new Fixture(15);
    for (Vec3 anchor : anchors) locked.support(anchor);
    for (int i = 0; i < 2; i++) {
      MobLifecycleService.Entry e = locked.spawn("Blaze", i);
      assertNotNull(e);
      assertEquals("alley", locked.regions.regionAt(e.hostile.feet()));
      assertTrue(anchors.contains(e.hostile.feet()));
    }
  }

  private ProfileSnapshot changedSpawn(String family, String rule) {
    com.google.gson.JsonObject combat = P.document("mob-combat-adopted");
    for (com.google.gson.JsonElement row : combat.getAsJsonArray("mobs"))
      if (row.getAsJsonObject().get("name").getAsString().equals(family))
        row.getAsJsonObject().addProperty("spawn_profile", rule);
    return DomainFixtures.withDocument("mob-combat-adopted", combat);
  }

  @Test
  public void bossStatusDoesNotBypassItsConfiguredWindowEntry() throws Exception {
    Fixture f = new Fixture(10, changedSpawn("Bombie", "window"));
    f.openWindow("window_01");
    MobLifecycleService.Entry e = f.spawn("Bombie", 0);
    assertNotNull(e);
    assertTrue(e.plan.definition.boss());
    assertEquals("window_01", e.window);
    assertFalse(e.exitedWindow());
  }

  @Test
  public void nonBossCanUseAnExplicitInteriorSpawnWithoutPretendingToOwnAWindow() throws Exception {
    Fixture f = new Fixture(1, changedSpawn("Zombie", "dead_end_boss"));
    f.support(new Vec3(36.5, 69.0625, 15.5));
    MobLifecycleService.Entry e = f.spawn("Zombie", 0);
    assertNotNull(e);
    assertFalse(e.plan.definition.boss());
    assertNull(e.window);
    assertTrue(e.exitedWindow());
  }

  @Test
  public void bossUsesConfiguredAlleyPointAndThreeDimensionalAliveAvoidance() throws Exception {
    Fixture f = new Fixture(10);
    Vec3 point = new Vec3(36.5, 69.0625, 15.5);
    f.support(point);
    PlayerSession close = DomainFixtures.player(1, point);
    f.life.add(close);
    assertNull(f.spawn("Bombie", 0));
    close.move(point.add(new Vec3(0, 3, 0)));
    MobLifecycleService.Entry e = f.spawn("Bombie", 20);
    assertNotNull(e);
    assertNull(e.window);
    assertTrue(e.exitedWindow());
    assertEquals(point, e.hostile.feet());
    assertEquals(0, f.random.drawCount());
  }

  @Test
  public void preflightThrowAndFatalRollbackRetainResponsibilityForTerminalRetry()
      throws Exception {
    Fixture f = new Fixture(1);
    f.failDimensions = true;
    try {
      f.spawn("Zombie", 0);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertTrue(f.temporary.isEmpty());
    f.failRollback = true;
    try {
      f.spawn("Zombie", 20);
      fail();
    } catch (RoundScheduler.SpawnFault expected) {
    }
    assertEquals(1, f.mobs.orphanedEntities());
    assertEquals(1, f.temporary.size());
    f.failRollback = false;
    f.mobs.terminate(20);
    assertEquals(0, f.mobs.orphanedEntities());
    assertTrue(f.temporary.isEmpty());
    assertEquals(0, f.placement.preferences());
  }

  @Test
  public void childReservationUsesSourceRegionAndActualWaveAndDoesNotConsumeWindowRandom()
      throws Exception {
    Fixture f = new Fixture(12);
    f.openWindow("window_01");
    MobLifecycleService.Entry parent = f.spawn("Magma Zombie", 0);
    SpatialDefinition.Window w = P.spatial.windows.get(parent.window);
    f.mobs.move(
        parent.plan.id,
        new MobLifecycleService.Geometry(w.landing, SafePositionQuery.body(w.landing, .6, 1.8)));
    f.mobs.exitedWindow(parent.plan.id);
    assertTrue(
        new DamageService(P).periodic(new UUID(0, 1), parent.hostile, 100000, "test").killed);
    f.mobs.combatDeath(parent.plan.id, new UUID(0, 1), 1);
    long draws = f.random.drawCount();
    f.mobs.children(1);
    assertEquals(2, f.mobs.childAlive());
    assertEquals(draws, f.random.drawCount());
    for (MobLifecycleService.Entry e : f.mobs.entries()) {
      assertEquals(w.landing, e.plan.parentAnchor);
      assertEquals("alley", f.regions.regionAt(e.hostile.feet()));
      assertTrue(e.exitedWindow());
    }
  }

  @Test
  public void serviceCannotUseForeignMatchOrContinueAfterTeardown() throws Exception {
    Fixture f = new Fixture(1);
    f.openWindow("window_01");
    MobLifecycleService.Entry e = f.spawn("Zombie", 0);
    MobSpawnPlacement alien =
        new MobSpawnPlacement(new UUID(9, 9), P, f.regions, f.world, f.life, p -> f.size);
    try {
      alien.primary(e.plan, f.random);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    f.placement.terminate();
    assertEquals(0, f.placement.preferences());
    try {
      f.placement.primary(e.plan, f.random);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void unloadedChunkRetainsSpawnAndNoBodyOutlivesRejectedPreflight() throws Exception {
    Fixture f = new Fixture(1);
    f.openWindow("window_01");
    SpatialDefinition.Window w = P.spatial.windows.get("window_01");
    int x = Math.floorDiv((int) Math.floor(w.spawn.x), 16),
        z = Math.floorDiv((int) Math.floor(w.spawn.z), 16);
    long key = ((long) x << 32) | (z & 0xffffffffL);
    f.world.unloaded.add(key);
    assertNull(f.spawn("Zombie", 0));
    assertEquals(0, f.random.drawCount());
    assertTrue(f.temporary.isEmpty());
    f.world.unloaded.remove(key);
    assertNotNull(f.spawn("Zombie", 20));
  }

  @Test
  public void postInsertionTimerOverflowRollsBackNativeEntityAndKeepsUnregisteredOwner()
      throws Exception {
    Fixture f = new Fixture(21);
    f.openWindow("window_01");
    long now = Long.MAX_VALUE - 50;
    try {
      f.spawn("Skelefish", now);
      fail("next summon overflow must undo registered body");
    } catch (ArithmeticException expected) {
    }
    assertTrue(f.nativeBodies.isEmpty());
    assertTrue(f.temporary.isEmpty());
    assertEquals(0, f.mobs.primaryAlive());
    assertEquals(1, f.placement.preferences());
    f.mobs.terminate(now);
    assertEquals(0, f.placement.preferences());
  }

  @Test
  public void childCannotUseAdjacentRoomEvenIfThatRoomWasUnlocked() throws Exception {
    Fixture f = new Fixture(12);
    f.openWindow("window_01");
    MobLifecycleService.Entry parent = f.spawn("Magma Zombie", 0);
    BlockPos alley = null, hotel = null;
    for (BlockPos a : P.spatial.regions.get("alley").floorCells) {
      for (BlockPos h : P.spatial.regions.get("hotel").floorCells)
        if (a.y == h.y && Math.abs(a.x - h.x) + Math.abs(a.z - h.z) == 2) {
          alley = a;
          hotel = h;
          break;
        }
      if (alley != null) break;
    }
    assertNotNull("adopted adjacent floor proxies", alley);
    assertNotNull(hotel);
    Vec3 anchor = new Vec3(alley.x + .5, alley.y, alley.z + .5),
        across = new Vec3(hotel.x + .5, hotel.y, hotel.z + .5);
    f.support(anchor);
    f.support(across);
    f.regions.unlock("hotel");
    assertEquals("alley", f.regions.regionAt(anchor));
    assertEquals("hotel", f.regions.regionAt(across));
    f.mobs.move(
        parent.plan.id,
        new MobLifecycleService.Geometry(anchor, SafePositionQuery.body(anchor, .6, 1.8)));
    f.mobs.exitedWindow(parent.plan.id);
    assertTrue(
        new DamageService(P).periodic(new UUID(0, 1), parent.hostile, 100000, "test").killed);
    f.mobs.combatDeath(parent.plan.id, new UUID(0, 1), 1);
    f.mobs.children(1);
    MobLifecycleService.Plan child = null;
    for (MobLifecycleService.Plan p : f.attempts)
      if (p.origin == MobLifecycleService.Origin.CHILD) {
        child = p;
        break;
      }
    assertNotNull(child);
    MobLifecycleService.Location placed = f.placement.child(child, across);
    assertNotNull(placed);
    assertEquals("alley", f.regions.regionAt(placed.feet));
    assertNotEquals(across, placed.feet);
  }
}

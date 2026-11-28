package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TeamMachineService;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

public class WeaponEffectCaptureTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;
  private static final UUID MATCH = new UUID(811, 1), WORLD = new UUID(811, 2);
  private static final Vec3 FEET = new Vec3(8.5, 64, 8.5), EYE = FEET.add(new Vec3(0, 1, 0));

  private static void rejected(Runnable action) {
    try {
      action.run();
      fail("Expected rejection");
    } catch (IllegalArgumentException | UnsupportedOperationException expected) {
    }
  }

  private static final class Combat implements WeaponCombatService.Port {
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final PlayerSession player = DomainFixtures.player(1, FEET);
    final Map<Long, Hostile> mobs = new LinkedHashMap<>();
    final DeterministicRandom random = new DeterministicRandom(71);
    final WeaponCombatService weapons = new WeaponCombatService(MATCH, P, world, this, random);
    final List<Vec3[]> rays = new ArrayList<>(), chains = new ArrayList<>();
    final List<String> traces = new ArrayList<>();
    WeaponInstance gun;

    Combat(String weapon, int level) {
      gun = new WeaponInstance(new UUID(812, 1), P.weapon(weapon), level);
      player.loadout.replaceWeapon(gun.definition.melee() ? 0 : 1, gun);
      player.loadout.select(gun.definition.melee() ? 0 : 1);
    }

    Hostile mob(long id, Vec3 feet) {
      MobDefinition d = P.mobs.get("Zombie");
      Hostile h =
          new Hostile(
              id,
              d,
              d.attributes(30, 1, 1000, 1, 1, false),
              false,
              feet,
              new Bounds(feet.add(new Vec3(-.3, 0, -.3)), feet.add(new Vec3(.3, 1.8, .3))));
      mobs.put(id, h);
      return h;
    }

    WeaponCombatService.Result fire(long tick) {
      return fire(new UUID(812, tick + 1), tick);
    }

    WeaponCombatService.Result fire(UUID request, long tick) {
      return weapons.fire(request, player.id, 1, gun.id, tick);
    }

    public ReasonCode guard(UUID actor, long connection, boolean attack) {
      return ReasonCode.OK;
    }

    public PlayerSession roster(UUID actor) {
      return actor.equals(player.id) ? player : null;
    }

    public WeaponCombatService.Aim aim(UUID actor) {
      return new WeaponCombatService.Aim(EYE, new Vec3(0, 0, 1));
    }

    public Map<Long, Hostile> hostiles() {
      return mobs;
    }

    public Predicate<BlockPos> ignoredBoards(Vec3 origin) {
      return b -> false;
    }

    public void cancelConflicts(UUID actor) {}

    public boolean doubleGold() {
      return false;
    }

    public boolean instaKill() {
      return false;
    }

    public void hit(WeaponCombatService.Shot s, Hostile h, DamageService.Result r, Vec3 p) {
      if (r.killed) mobs.remove(h.id);
    }

    public void periodicHit(
        UUID actor, Hostile h, DamageService.Result r, StatusService.Kind kind, long tick) {}

    public void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind) {
      traces.add(kind);
      if (kind.equals("beam")) rays.add(new Vec3[] {from, to});
      if (kind.equals("chain")) chains.add(new Vec3[] {from, to});
    }

    public void impulse(Hostile h, Vec3 impulse) {}
  }

  private static final class Fixture implements ArenaEffectScene.Port {
    final TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(2);
    final ArenaEffectScene scene = new ArenaEffectScene(f.loop, this);
    final ArenaWeaponEffects bridge = new ArenaWeaponEffects(f.loop, f.combat, scene, WORLD, 919);
    final List<Frame> frames =
        Arrays.asList(
            new Frame(f.players.get(0).id, WORLD, f.loop.matchId(), 1, 1),
            new Frame(f.players.get(1).id, WORLD, f.loop.matchId(), 1, 1));
    final List<WeaponCombatService.EffectEvent> captured = new ArrayList<>();
    final List<ArenaEffectScene.Emission> output = new ArrayList<>();
    final List<Throwable> failures = new ArrayList<>();
    final List<EffectRequest> sourceChecks = new ArrayList<>();
    boolean failPublisher;
    Runnable afterPublish;

    Fixture() {
      f.combat.attachWeaponEffects(
          new ArenaCombatServices.WeaponEffectPublisher() {
            public boolean boundTo(ArenaCombatServices c) {
              return c == f.combat && bridge.boundTo(c);
            }

            public void publish(List<WeaponCombatService.EffectEvent> events, ArenaClock clock) {
              captured.addAll(events);
              if (failPublisher) {
                failPublisher = false;
                throw new IllegalStateException("effect consumer failed");
              }
              bridge.publish(events, clock);
            }
          });
      f.statusPublish =
          () -> {
            scene.publish(frames);
            if (afterPublish != null) afterPublish.run();
          };
    }

    WeaponInstance gun(PlayerSession p, String id, int level) {
      WeaponInstance w = new WeaponInstance(UUID.randomUUID(), P.weapon(id), level);
      p.loadout.replaceWeapon(w.definition.melee() ? 0 : 1, w);
      p.loadout.select(w.definition.melee() ? 0 : 1);
      return w;
    }

    WeaponInstance gun(String id, int level) {
      return gun(f.buyer(), id, level);
    }

    WeaponCombatService.Result fire(WeaponInstance gun) {
      WeaponCombatService.Result[] r = {null};
      f.submit(f.buyer(), () -> r[0] = f.combat.fire(UUID.randomUUID(), f.buyer().id, 1, gun.id));
      f.loop.tick();
      assertNotNull(r[0]);
      return r[0];
    }

    public boolean current(Frame f) {
      return true;
    }

    public boolean emitterCurrent(EffectRequest r) {
      return bridge.owns(r);
    }

    public Vec3 feet(Frame frame) {
      return f.stand;
    }

    public ArenaEffectScene.Delivery emit(ArenaEffectScene.Emission e) {
      assertEquals(ArenaEventLoop.Phase.P10, f.loop.phase());
      output.add(e);
      sourceChecks.add(e.request);
      return ArenaEffectScene.Delivery.CONFIRMED;
    }

    public void settle(long tick) {}

    public void failed(Frame frame, Throwable error) {
      failures.add(error);
    }

    long sounds() {
      return output.stream().filter(e -> e.sound != null).count();
    }

    long particles() {
      return output.stream().filter(e -> e.particle != null).count();
    }
  }

  @Test
  public void allThirtyWeaponLevelsCaptureOneResolvedTriggerWithExactShotMetadata() {
    int tested = 0;
    for (WeaponDefinition w : P.weapons.values())
      for (int level = 0; level < w.levels.size(); level++) {
        Combat c = new Combat(w.id, level);
        c.mob(1, FEET.add(new Vec3(0, 0, 2)));
        assertEquals(ReasonCode.OK, c.fire(0).reason);
        List<WeaponCombatService.EffectEvent> e = c.weapons.effects();
        assertEquals(w.id, 1, e.size());
        assertEquals(MATCH, e.get(0).match);
        assertEquals(w.id, e.get(0).weapon);
        assertEquals(level, e.get(0).level);
        assertEquals(1, e.get(0).shotId);
        assertEquals(0, e.get(0).parentId);
        assertEquals(1, e.get(0).connection);
        assertEquals(EYE, e.get(0).eye);
        assertEquals(FEET, e.get(0).feet);
        tested++;
      }
    assertEquals(30, tested);
  }

  @Test
  public void shotgunCapturesExactlyEightActualPelletsWithoutASecondSpreadDraw() {
    Combat c = new Combat("shotgun", 0);
    c.mob(1, FEET.add(new Vec3(0, 0, 2)));
    c.fire(0);
    assertEquals(16, c.random.drawCount());
    WeaponCombatService.EffectEvent e = c.weapons.effects().get(0);
    assertEquals(8, e.paths.size());
    assertEquals(8, c.rays.size());
    for (int i = 0; i < 8; i++) {
      assertEquals(c.rays.get(i)[0], e.paths.get(i).start);
      assertEquals(c.rays.get(i)[1], e.paths.get(i).end);
    }
    assertTrue(e.paths.stream().anyMatch(p -> p.end.x != EYE.x));
    rejected(() -> e.paths.clear());
    rejected(() -> e.hits.clear());
    assertEquals(16, c.random.drawCount());
  }

  @Test
  public void repeatedPaidTriggerAndReloadCannotDuplicateItsEffectOrConsumeAmmoAgain() {
    Combat c = new Combat("pistol", 0);
    UUID id = new UUID(813, 1);
    WeaponCombatService.Result first = c.fire(id, 0);
    int clip = c.gun.clip();
    assertEquals(first.shotId, c.fire(id, 0).shotId);
    assertEquals(clip, c.gun.clip());
    assertEquals(1, c.weapons.effects().size());
    UUID reload = new UUID(813, 2);
    assertEquals(ReasonCode.OK, c.weapons.requestReload(reload, c.player.id, 1, c.gun.id, 1).reason);
    assertEquals(2, c.weapons.effects().size());
    assertEquals(WeaponCombatService.EffectKind.RELOAD_START, c.weapons.effects().get(1).kind);
    c.weapons.requestReload(reload, c.player.id, 1, c.gun.id, 1);
    assertEquals(ReasonCode.OCCUPIED,
        c.weapons.requestReload(new UUID(813, 3), c.player.id, 1, c.gun.id, 1).reason);
    assertEquals(2, c.weapons.effects().size());
  }

  @Test
  public void meleeMissHasNoEffectAndSuccessfulKnifeKeepsActualHitSurface() {
    Combat miss = new Combat("knife", 0);
    assertEquals(ReasonCode.OK, miss.fire(0).reason);
    assertTrue(miss.weapons.effects().isEmpty());
    Combat hit = new Combat("knife", 0);
    Hostile h = hit.mob(1, FEET.add(new Vec3(0, 0, 2)));
    double hp = h.hp();
    hit.fire(0);
    assertTrue(h.hp() < hp);
    WeaponCombatService.EffectEvent e = hit.weapons.effects().get(0);
    assertEquals(1, e.hits.size());
    assertEquals(e.paths.get(0).end, e.hits.get(0));
    assertNotEquals(h.feet(), e.hits.get(0));
  }

  @Test
  public void zapperCapturesOnlyItsFiveChosenBranchesAfterTheRealPrimaryRay() {
    Combat c = new Combat("zombie_zapper", 0);
    c.mob(1, FEET.add(new Vec3(0, 0, 3)));
    for (int i = 0; i < 6; i++) c.mob(2 + i, FEET.add(new Vec3(1 + i * .3, 0, 3)));
    c.fire(0);
    WeaponCombatService.EffectEvent e = c.weapons.effects().get(0);
    assertEquals(5, c.chains.size());
    assertEquals(6, e.paths.size());
    assertEquals(c.rays.get(0)[1], e.paths.get(0).end);
    for (int i = 0; i < 5; i++) {
      assertEquals(c.chains.get(i)[0], e.paths.get(i + 1).start);
      assertEquals(c.chains.get(i)[1], e.paths.get(i + 1).end);
    }
    assertEquals(0, c.random.drawCount());
  }

  @Test
  public void rocketRecordsActualPositionsAndOneCollisionImpactWithoutRangeExpiryExplosion() {
    Combat c = new Combat("rocket_launcher", 0);
    c.world.put(new LegacyBlockState(new BlockPos(8, 65, 11), 1, 0));
    c.fire(0);
    for (int i = 0; i < 6; i++) c.weapons.tick(i, true);
    List<WeaponCombatService.EffectEvent> e = c.weapons.effects();
    assertEquals(
        1, e.stream().filter(q -> q.kind == WeaponCombatService.EffectKind.ROCKET_IMPACT).count());
    WeaponCombatService.EffectEvent impact =
        e.stream()
            .filter(q -> q.kind == WeaponCombatService.EffectKind.ROCKET_IMPACT)
            .findFirst()
            .get();
    assertTrue(impact.anchor.z < 11);
    assertEquals(Collections.singletonList(impact.anchor), impact.hits);
    for (WeaponCombatService.EffectEvent move : e)
      if (move.kind == WeaponCombatService.EffectKind.ROCKET_MOVE)
        assertEquals(move.anchor, move.paths.get(0).end);
    Combat range = new Combat("rocket_launcher", 0);
    range.fire(0);
    for (int i = 0; i < 50; i++) range.weapons.tick(i, true);
    assertTrue(
        range.weapons.effects().stream()
            .noneMatch(q -> q.kind == WeaponCombatService.EffectKind.ROCKET_IMPACT));
    assertEquals(0, range.weapons.damagingProjectiles());
  }

  @Test
  public void exactImmutablePrefixCannotBeAcknowledgedByAReorderedOrForeignCopy() {
    Combat c = new Combat("pistol", 0);
    c.fire(0);
    c.gun.refill();
    c.fire(100);
    List<WeaponCombatService.EffectEvent> e = c.weapons.effects();
    rejected(() -> c.weapons.acknowledgeEffects(Collections.singletonList(e.get(1))));
    Combat foreign = new Combat("pistol", 0);
    foreign.fire(0);
    rejected(() -> c.weapons.acknowledgeEffects(foreign.weapons.effects()));
    assertEquals(2, c.weapons.effects().size());
    c.weapons.acknowledgeEffects(Collections.singletonList(e.get(0)));
    assertSame(e.get(1), c.weapons.effects().get(0));
    c.weapons.acknowledgeEffects(c.weapons.effects());
    assertTrue(c.weapons.effects().isEmpty());
    assertEquals(2, e.size());
    rejected(() -> e.clear());
  }

  @Test
  public void decorationBackpressureIsBoundedAndNeverPreventsCommittedDamage() {
    Combat c = new Combat("pistol", 0);
    Hostile h = c.mob(1, FEET.add(new Vec3(0, 0, 2)));
    for (int i = 0; i < 4097; i++) {
      c.gun.refill();
      assertEquals(ReasonCode.OK, c.fire(i * 100L).reason);
    }
    assertEquals(4096, c.weapons.effects().size());
    assertEquals(1, c.weapons.droppedEffects());
    assertTrue(h.hp() < h.attributes.health);
    assertTrue(c.player.wallet.balance() > 0);
  }

  @Test
  public void terminationRetainsCapturedPrefixButStopsFutureRocketAndBurstRecords() {
    Combat c = new Combat("rocket_launcher", 0);
    c.fire(0);
    List<WeaponCombatService.EffectEvent> e = c.weapons.effects();
    c.weapons.terminate();
    c.weapons.tick(1, true);
    assertEquals(1, c.weapons.effects().size());
    c.weapons.acknowledgeEffects(e);
    assertTrue(c.weapons.effects().isEmpty());
  }

  @Test
  public void reloadStartUsesOwnedSoundOnlyAndDoesNotCreateAShotOrSpendAmmo() {
    Fixture x = new Fixture();
    WeaponInstance w = x.gun("rifle", 1);
    w.restoreAmmo(4, 20);
    UUID request = UUID.randomUUID();
    x.f.submit(x.f.buyer(), () -> {
      assertEquals(ReasonCode.OK, x.f.combat.reload(request, x.f.buyer().id, 1, w.id).reason);
      assertEquals(ReasonCode.OK, x.f.combat.reload(request, x.f.buyer().id, 1, w.id).reason);
    });
    x.f.loop.tick();
    assertEquals(1, x.captured.size());
    assertEquals(0, x.captured.get(0).shotId);
    assertEquals(WeaponCombatService.EffectKind.RELOAD_START, x.captured.get(0).kind);
    assertEquals(2, x.sounds());
    assertEquals(0, x.particles());
    assertEquals(4, w.clip());
    assertEquals(20, w.reserve());
    assertTrue(x.f.hitEvents.isEmpty());
    for (ArenaEffectScene.Emission e : x.output) {
      assertEquals("weapon.reload_start", e.request.event);
      assertEquals("HORSE_GALLOP", e.sound.sound);
      assertEquals(e.frame.viewer.equals(x.f.buyer().id), e.listenerSound);
    }
    x.f.loop.tick();
    assertEquals(2, x.sounds());
    assertTrue(x.failures.isEmpty());
  }

  @Test
  public void actualP5ShotFlowsThroughCommittedPrefixAndP10SceneWithoutRenderingASecondHit() {
    Fixture x = new Fixture();
    WeaponInstance w = x.gun("shotgun", 0);
    assertTrue(x.f.combat.weaponEffectsInstalled());
    assertEquals(ReasonCode.OK, x.fire(w).reason);
    assertEquals(1, x.captured.size());
    assertEquals(8, x.captured.get(0).paths.size());
    assertEquals(2, x.sounds()); // once per current viewer, not per pellet
    assertTrue(x.particles() > 0);
    Vec3 eye = x.f.stand.add(new Vec3(0, 1.62, 0));
    assertTrue(
        x.output.stream()
            .filter(e -> e.particle != null && e.frame.viewer.equals(x.f.buyer().id))
            .allMatch(e -> eye.distanceSquared(e.position) >= 1));
    assertTrue(
        x.output.stream()
            .anyMatch(
                e ->
                    e.particle != null
                        && !e.frame.viewer.equals(x.f.buyer().id)
                        && eye.distanceSquared(e.position) < 1));
    assertTrue(x.f.combat.weapons().effects().isEmpty());
    assertEquals(1, x.bridge.projected());
    assertTrue(x.failures.isEmpty());
    long wallet = x.f.buyer().wallet.balance();
    int clip = w.clip();
    long hitEvents = x.f.hitEvents.size();
    x.f.loop.tick();
    assertEquals(wallet, x.f.buyer().wallet.balance());
    assertEquals(clip, w.clip());
    assertEquals(hitEvents, x.f.hitEvents.size());
    assertEquals(2, x.sounds());
  }

  @Test
  public void actualUltimatePistolSecondEmissionHasNewCapturedShotButNoOverlappingSound() {
    Fixture x = new Fixture();
    WeaponInstance w = x.gun("pistol", 1);
    int clip = w.clip();
    x.fire(w);
    assertEquals(2, x.sounds());
    x.f.loop.tick();
    assertEquals(2, x.captured.size());
    assertEquals(x.captured.get(0).shotId, x.captured.get(1).parentId);
    assertNotEquals(x.captured.get(0).shotId, x.captured.get(1).shotId);
    assertEquals(clip - 2, w.clip());
    assertEquals(2, x.sounds());
    assertEquals(2, x.bridge.projected());
  }

  @Test
  public void launchedRocketEffectsContinueAfterOwnerIsDownedAndStopAtItsActualImpact() {
    Fixture x = new Fixture();
    x.f.to(70);
    WeaponInstance w = x.gun("rocket_launcher", 0);
    Vec3 eye = x.f.stand.add(new Vec3(0, 1.6, 0));
    x.f.world.put(
        new LegacyBlockState(
            new BlockPos(
                (int) Math.floor(eye.x), (int) Math.floor(eye.y), (int) Math.floor(eye.z + 6)),
            1,
            0));
    // Isolate the wall collision from existing spawn bodies; use the actual owned registry.
    for (Hostile h : x.f.combat.mobs().hostiles().values())
      h.move(
          h.feet().add(new Vec3(8, 0, 0)),
          new Bounds(h.bounds().min.add(new Vec3(8, 0, 0)), h.bounds().max.add(new Vec3(8, 0, 0))));
    assertEquals(ReasonCode.OK, x.fire(w).reason);
    x.f.life.damage(x.f.buyer().id, 1000, 0, x.f.loop.clock().simulationTick());
    assertEquals(PlayerSession.LifeState.DOWNED, x.f.buyer().life());
    for (int i = 0; i < 8; i++) x.f.loop.tick();
    assertTrue(
        x.captured.stream().anyMatch(e -> e.kind == WeaponCombatService.EffectKind.ROCKET_IMPACT));
    assertEquals(
        2,
        x.output.stream()
            .filter(e -> e.sound != null && e.sound.id.equals("weapon.rocket.impact"))
            .count());
    assertTrue(
        x.output.stream()
            .anyMatch(
                e ->
                    e.particle != null
                        && e.particle.id.equals("rocket_trail")
                        && e.request.simulationTick > 70));
    assertEquals(0, x.f.combat.weapons().damagingProjectiles());
    assertTrue(x.failures.isEmpty());
  }

  @Test
  public void eachConcurrentRocketHasItsOwnConditionalTrailBudgetKey() {
    Fixture x = new Fixture();
    WeaponInstance a = x.gun(x.f.players.get(0), "rocket_launcher", 0),
        b = x.gun(x.f.players.get(1), "rocket_launcher", 0);
    x.f.submit(
        x.f.players.get(0),
        () ->
            assertEquals(
                ReasonCode.OK,
                x.f.combat.fire(UUID.randomUUID(), x.f.players.get(0).id, 1, a.id).reason));
    x.f.submit(
        x.f.players.get(1),
        () ->
            assertEquals(
                ReasonCode.OK,
                x.f.combat.fire(UUID.randomUUID(), x.f.players.get(1).id, 1, b.id).reason));
    x.f.loop.tick();
    Set<UUID> emitters = new HashSet<>();
    for (ArenaEffectScene.Emission e : x.output)
      if (e.particle != null && e.particle.id.equals("rocket_trail"))
        emitters.add(e.request.emitter);
    assertEquals(2, emitters.size());
    assertEquals(4, x.sounds());
  }

  @Test
  public void failedEffectConsumerRetainsPrefixThenDropsStaleDecorationWithoutRefiring() {
    Fixture x = new Fixture();
    x.failPublisher = true;
    WeaponInstance w = x.gun("pistol", 0);
    x.fire(w);
    assertEquals(1, x.f.combat.weapons().effects().size());
    assertEquals(1, x.f.faults.size());
    long wallet = x.f.buyer().wallet.balance();
    int clip = w.clip();
    int hits = x.f.hitEvents.size();
    x.f.loop.tick();
    assertTrue(x.f.combat.weapons().effects().isEmpty());
    assertEquals(1, x.bridge.droppedStale());
    assertEquals(0, x.sounds());
    assertEquals(wallet, x.f.buyer().wallet.balance());
    assertEquals(clip, w.clip());
    assertEquals(hits, x.f.hitEvents.size());
  }

  @Test
  public void journalFailureDoesNotStarveTheSameTickWeaponSceneAndPaymentIsNotRepeated() {
    Fixture x = new Fixture();
    WeaponInstance w = x.gun("pistol", 0);
    x.f.failPublish = true;
    x.f.submit(
        x.f.buyer(),
        () -> {
          assertEquals(
              ReasonCode.OK, x.f.combat.fire(UUID.randomUUID(), x.f.buyer().id, 1, w.id).reason);
          assertEquals(
              ReasonCode.OK,
              x.f.economy.team(x.f.request(x.f.buyer(), TeamMachineService.Action.AMMO)).reason);
        });
    x.f.loop.tick();
    assertEquals(1, x.f.faults.size());
    assertEquals(2, x.sounds());
    assertFalse(x.f.economy.machine().events().isEmpty());
    long wallet = x.f.buyer().wallet.balance();
    x.f.loop.tick();
    assertEquals(wallet, x.f.buyer().wallet.balance());
    assertTrue(x.f.economy.machine().events().isEmpty());
    assertEquals(2, x.sounds());
    assertTrue(x.f.combat.weapons().effects().isEmpty());
  }

  @Test
  public void sourceOwnershipRejectsLookalikesAndCrossArenaOrDuplicateBindings() {
    Fixture x = new Fixture();
    x.fire(x.gun("pistol", 0));
    EffectRequest r = x.sourceChecks.get(0);
    EffectRequest copy =
        new EffectRequest(
            r.match,
            r.world,
            r.emitter,
            r.actor,
            r.event,
            r.causation,
            r.mob,
            r.generation,
            r.simulationTick,
            r.serviceTick,
            r.visualSeed,
            r.anchor,
            r.paths,
            r.hits,
            r.vanillaSound,
            r.projection);
    assertFalse(x.bridge.owns(copy));
    rejected(() -> x.f.combat.attachWeaponEffects(x.bridge));
    Fixture y = new Fixture();
    rejected(() -> new ArenaWeaponEffects(x.f.loop, y.f.combat, x.scene, WORLD, 1));
    rejected(() -> x.bridge.publish(Collections.emptyList(), x.f.loop.clock()));
  }
}

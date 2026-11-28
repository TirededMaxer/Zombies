package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.WeaponCombatService;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.util.*;
import org.junit.Test;

/** Actual arena phases and committed mob events with an explicit physical/output test port. */
public class MobEffectSceneTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;
  private static final UUID WORLD = new UUID(822, 1);

  private static void rejected(Runnable action) {
    try {
      action.run();
      fail("Expected rejection");
    } catch (IllegalArgumentException | UnsupportedOperationException expected) {
    }
  }

  private static final class Fixture implements ArenaEffectScene.Port {
    final TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(2);
    final ArenaEffectScene scene = new ArenaEffectScene(f.loop, this);
    final ArenaMobEffects bridge = new ArenaMobEffects(f.loop, f.combat, scene, WORLD, 37);
    final List<Frame> frames =
        Arrays.asList(
            new Frame(f.players.get(0).id, WORLD, f.loop.matchId(), 1, 1),
            new Frame(f.players.get(1).id, WORLD, f.loop.matchId(), 1, 1));
    final List<MobLifecycleService.Event> captured = new ArrayList<>();
    final List<ArenaCombatServices.HitEvent> hits = new ArrayList<>();
    final List<MobAiService.SkillEvent> skills = new ArrayList<>();
    final List<ArenaEffectScene.Emission> output = new ArrayList<>();
    final List<Throwable> failures = new ArrayList<>();
    boolean failConsumer;
    Runnable afterPublish;

    Fixture() {
      f.combat.attachMobEffects(
          new ArenaCombatServices.MobEffectPublisher() {
            public boolean boundTo(ArenaCombatServices c) {
              return c == f.combat && bridge.boundTo(c);
            }

            public void publish(
                List<MobLifecycleService.Event> m,
                List<ArenaCombatServices.HitEvent> h,
                List<MobAiService.SkillEvent> s,
                ArenaClock clock) {
              captured.addAll(m);
              hits.addAll(h);
              skills.addAll(s);
              if (failConsumer) {
                failConsumer = false;
                throw new IllegalStateException("Effect consumer failed");
              }
              bridge.publish(m, h, s, clock);
            }
          });
      f.statusPublish =
          () -> {
            scene.publish(frames);
            if (afterPublish != null) afterPublish.run();
          };
    }

    MobLifecycleService.Entry family(String family) {
      int round = EnemyAiFixture.firstRound(family, "normal");
      RoundDefinition r = P.round("normal", round);
      long first =
          r.waves.stream().filter(w -> w.quotas.containsKey(family)).findFirst().get().tick;
      f.reachRound(round, first + 32);
      for (int i = 0; i < 1000 && f.combat.mobs().entries().stream()
          .noneMatch(q -> q.plan.mob.equals(family) && q.hostile.alive()); i++) f.loop.tick();
      MobLifecycleService.Entry e =
          f.combat.mobs().entries().stream()
              .filter(q -> q.plan.mob.equals(family) && q.hostile.alive())
              .findFirst()
              .get();
      if (!e.exitedWindow()) f.combat.mobs().exitedWindow(e.plan.id);
      output.clear();
      captured.clear();
      hits.clear();
      skills.clear();
      return e;
    }

    void kill(MobLifecycleService.Entry e) {
      f.combatAction =
          () -> {
            f.combatAction = null;
            f.combat.spell(f.buyer().id, e.plan.id);
          };
      f.loop.tick();
    }

    long particles(String id) {
      return output.stream().filter(e -> e.particle != null && e.particle.id.equals(id)).count();
    }

    long sounds(String id) {
      return output.stream().filter(e -> e.sound != null && e.sound.id.equals(id)).count();
    }

    public boolean current(Frame f) {
      return true;
    }

    public boolean emitterCurrent(EffectRequest r) {
      return bridge.owns(r);
    }

    public Vec3 feet(Frame viewer) {
      return f.stand;
    }

    public ArenaEffectScene.Delivery emit(ArenaEffectScene.Emission e) {
      assertEquals(ArenaEventLoop.Phase.P10, f.loop.phase());
      output.add(e);
      return ArenaEffectScene.Delivery.CONFIRMED;
    }

    public void settle(long tick) {}

    public void failed(Frame viewer, Throwable error) {
      failures.add(error);
    }
  }

  @Test
  public void actualP5WeaponHitKeepsItsSurfaceAndFamilyWithoutInventingSpellImpacts() {
    Fixture x = new Fixture();
    x.family("Zombie");
    for (MobLifecycleService.Entry e : x.f.combat.mobs().entries())
      if (!e.exitedWindow()) x.f.combat.mobs().exitedWindow(e.plan.id);
    MobLifecycleService.Entry aimTarget = x.f.combat.mobs().entries().iterator().next();
    // Start adjacent to the actual body, clear of this machine fixture's map support shapes.
    x.f.attackAim =
        new WeaponCombatService.Aim(
            aimTarget.hostile.feet().add(new Vec3(0, .9, -.8)), new Vec3(0, 0, 1));
    WeaponInstance gun = new WeaponInstance(new UUID(822, 2), P.weapon("pistol"), 0);
    x.f.buyer().loadout.replaceWeapon(1, gun);
    x.f.buyer().loadout.select(1);
    x.f.submit(
        x.f.buyer(),
        () ->
            assertEquals(
                ReasonCode.OK,
                x.f.combat.fire(new UUID(822, 3), x.f.buyer().id, 1, gun.id).reason));
    x.f.loop.tick();
    assertFalse(x.hits.isEmpty());
    ArenaCombatServices.HitEvent hit = x.hits.get(0);
    assertEquals("Zombie", hit.mob);
    assertEquals("WEAPON", hit.damageKind);
    assertTrue(hit.appliedHp > 0);
    assertTrue(
        x.output.stream()
            .anyMatch(
                e ->
                    e.request.event.equals("mob.hit")
                        && e.request.anchor.equals(hit.point)
                        && e.request.mob.equals(hit.mob)));
    long count = x.output.stream().filter(e -> e.request.event.equals("mob.hit")).count();
    MobLifecycleService.Entry target =
        x.f.combat.mobs().entries().stream().filter(e -> e.hostile.alive()).findFirst().get();
    x.kill(target);
    assertEquals(count, x.output.stream().filter(e -> e.request.event.equals("mob.hit")).count());
    assertTrue(x.output.stream().anyMatch(e -> e.request.event.equals("mob.death")));
    assertTrue(x.failures.isEmpty());
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void splitUsesFrozenParentFamilyAndOnlySuccessfulChildFeetWithOneParentSound() {
    for (String family : Arrays.asList("Magma Zombie", "Enderman Zombie")) {
      Fixture x = new Fixture();
      MobLifecycleService.Entry parent = x.family(family);
      x.kill(parent);
      assertNull(x.f.combat.mobs().entry(parent.plan.id));
      List<MobLifecycleService.Event> children = new ArrayList<>();
      for (MobLifecycleService.Event e : x.captured)
        if (e.kind == MobLifecycleService.EventKind.SPAWNED && e.plan.parent == parent.plan.id)
          children.add(e);
      assertFalse(family, children.isEmpty());
      String preset = P.effects.particles("mob.split", family).get(0).id;
      assertTrue(family, x.particles(preset) > 0);
      for (MobLifecycleService.Event child : children) {
        assertEquals(family, child.plan.parentMob);
        assertTrue(
            x.output.stream()
                .anyMatch(
                    e ->
                        e.request.event.equals("mob.split")
                            && e.request.mob.equals(family)
                            && e.request.anchor.equals(child.feet)));
      }
      assertEquals(family, 2, x.sounds("mob.split"));
      assertTrue(x.failures.isEmpty());
      assertTrue(x.f.faults.isEmpty());
    }
  }

  @Test
  public void failedChildRegistrationNeverProducesSplitParticlesOrSound() {
    Fixture x = new Fixture();
    MobLifecycleService.Entry parent = x.family("Magma Zombie");
    x.f.childSpawnFails = true;
    x.kill(parent);
    for (int i = 0; i < 22; i++) x.f.loop.tick();
    assertTrue(
        x.captured.stream()
            .anyMatch(e -> e.kind == MobLifecycleService.EventKind.CHILD_SUPPRESSED));
    assertFalse(
        x.captured.stream()
            .anyMatch(
                e ->
                    e.kind == MobLifecycleService.EventKind.SPAWNED
                        && e.plan.parent == parent.plan.id));
    assertEquals(0, x.particles("magma_split"));
    assertEquals(0, x.sounds("mob.split"));
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void periodicSummonUsesActualSkelefishChildrenAndDoesNotRequireParentDeath() {
    Fixture x = new Fixture();
    MobLifecycleService.Entry parent = x.family("Skelefish");
    x.f.enemyTargets = true;
    int interval = P.mobContent.periodicChildren.get("Skelefish").intervalTicks;
    for (int i = 0; i <= interval; i++) x.f.loop.tick();
    List<MobLifecycleService.Event> children = new ArrayList<>();
    for (MobLifecycleService.Event e : x.captured)
      if (e.kind == MobLifecycleService.EventKind.SPAWNED && e.plan.parent == parent.plan.id)
        children.add(e);
    assertFalse(children.isEmpty());
    assertTrue(parent.hostile.alive());
    assertTrue(x.particles("silverfish_spawn") > 0);
    for (MobLifecycleService.Event child : children) {
      assertEquals("Skelefish", child.plan.parentMob);
      assertEquals(MobLifecycleService.ChildReason.PERIODIC, child.plan.childReason);
      assertTrue(
          x.output.stream()
              .anyMatch(
                  e -> e.request.event.equals("mob.split") && e.request.anchor.equals(child.feet)));
    }
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void windupSourceStopsOnActualCancellationAndAlreadyCapturedFramesAreAcknowledged() {
    Fixture x = new Fixture();
    MobLifecycleService.Entry blaze = x.family("Blaze");
    x.f.combat.mobs().exitedWindow(blaze.plan.id);
    x.f.combat.ai().cancel(blaze.plan.id);
    x.f.enemyTargets = true;
    x.f.loop.tick();
    assertEquals(MobAiService.SkillPhase.WINDUP, x.f.combat.ai().view(blaze.plan.id).skill);
    assertTrue(x.particles("fire_charge") > 0);
    UUID selectedEmitter = UUID.nameUUIDFromBytes((x.f.loop.matchId() + "/mob/" + blaze.plan.id)
        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    assertEquals(2, x.output.stream().filter(e -> e.sound != null
        && e.request.event.equals("mob.skill") && e.request.emitter.equals(selectedEmitter)).count());
    EffectRequest request =
        x.output.stream()
            .filter(e -> e.request.event.equals("mob.skill") && e.request.emitter.equals(selectedEmitter))
            .findFirst()
            .get()
            .request;
    assertTrue(x.bridge.owns(request));
    x.f.enemyTargets = false;
    x.f.loop.tick();
    assertEquals(MobAiService.SkillPhase.COOLDOWN, x.f.combat.ai().view(blaze.plan.id).skill);
    assertFalse(x.bridge.owns(request));
    long before = x.output.stream().filter(e -> e.request == request).count();
    for (int i = 0; i < 12; i++) x.f.loop.tick();
    assertEquals(before, x.output.stream().filter(e -> e.request == request).count());
    assertTrue(x.f.combat.ai().skillEvents().isEmpty());
    assertTrue(x.skills.stream().anyMatch(e -> e.phase == MobAiService.SkillPhase.COOLDOWN));
    assertTrue(x.failures.isEmpty());
  }

  @Test
  public void failedEffectConsumerRetainsItsOwnPrefixAfterJournalHasConsumedTheKill() {
    Fixture x = new Fixture();
    MobLifecycleService.Entry target = x.family("Zombie");
    double hp = target.hostile.hp();
    x.failConsumer = true;
    x.kill(target);
    assertNull(x.f.combat.mobs().entry(target.plan.id));
    assertTrue(hp > 0);
    assertEquals(1, x.f.faults.size());
    assertFalse(x.f.hitEvents.isEmpty());
    assertTrue(x.output.isEmpty());
    long gold = x.f.buyer().wallet.balance();
    int size = x.captured.size();
    x.f.loop.tick();
    assertTrue(x.captured.size() > size);
    assertTrue(x.bridge.droppedStale() > 0);
    assertEquals(gold, x.f.buyer().wallet.balance());
    assertTrue(x.output.isEmpty());
    int repeated = x.captured.size();
    x.f.loop.tick();
    assertEquals(repeated, x.captured.size());
  }

  @Test
  public void ambientUsesCurrentLiveFeetAndStopsAfterRemoval() {
    Fixture x = new Fixture();
    MobLifecycleService.Entry fire = x.family("Fire Zombie");
    for (int i = 0; i < P.effects.ambientInterval; i++) x.f.loop.tick();
    assertTrue(
        x.output.stream()
            .anyMatch(
                e ->
                    e.request.event.equals("mob.ambient")
                        && e.request.mob.equals("Fire Zombie")
                        && e.position.equals(e.request.anchor) && e.position.y >= fire.hostile.bounds().max.y));
    x.kill(fire);
    x.output.clear();
    for (int i = 0; i < P.effects.ambientInterval * 2; i++) x.f.loop.tick();
    UUID emitter =
        UUID.nameUUIDFromBytes(
            (x.f.loop.matchId() + "/mob/" + fire.plan.id)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    assertFalse(
        x.output.stream()
            .anyMatch(
                e -> e.request.event.equals("mob.ambient") && e.request.emitter.equals(emitter)));
  }

  @Test
  public void skillFramesAreImmutableExactPrefixAndNewCastHasNewGeneration() throws Exception {
    EnemyAiFixture f = new EnemyAiFixture("Blaze");
    MobLifecycleService.Entry e = f.spawn("Blaze");
    f.ai.tick(60);
    f.ai.tick(61);
    List<MobAiService.SkillEvent> initial = f.ai.skillEvents();
    assertEquals(1, initial.size());
    assertEquals(1, initial.get(0).generation);
    assertEquals(e.hostile.feet(), initial.get(0).feet);
    rejected(() -> initial.clear());
    f.invalidTargets.add(f.player().id);
    f.ai.tick(62);
    assertEquals(MobAiService.SkillPhase.WINDUP, initial.get(0).phase);
    assertEquals(MobAiService.SkillPhase.COOLDOWN, f.ai.skillEvents().get(1).phase);
    rejected(() -> f.ai.acknowledgeSkills(Collections.singletonList(f.ai.skillEvents().get(1))));
    EnemyAiFixture foreign = new EnemyAiFixture("Blaze");
    foreign.spawn("Blaze");
    foreign.ai.tick(61);
    rejected(() -> f.ai.acknowledgeSkills(foreign.ai.skillEvents()));
    f.ai.acknowledgeSkills(initial);
    assertEquals(1, f.ai.skillEvents().size());
    f.invalidTargets.clear();
    f.ai.tick(142);
    assertEquals(2, f.ai.skillEvents().get(1).generation);
    List<MobAiService.SkillEvent> retained = f.ai.skillEvents();
    f.ai.terminate();
    assertEquals(retained, f.ai.skillEvents());
    f.ai.acknowledgeSkills(retained);
    assertTrue(f.ai.skillEvents().isEmpty());
  }

  @Test
  public void foreignBatchAndOutsidePhaseAreRejectedBeforePresentation() throws Exception {
    Fixture x = new Fixture();
    EnemyAiFixture foreign = new EnemyAiFixture("Blaze");
    foreign.spawn("Blaze");
    List<MobLifecycleService.Event> events = foreign.mobs.drainEvents();
    rejected(
        () ->
            x.bridge.publish(
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                x.f.loop.clock()));
    x.afterPublish =
        () ->
            rejected(
                () ->
                    x.bridge.publish(
                        events,
                        Collections.emptyList(),
                        Collections.emptyList(),
                        x.f.loop.clock()));
    x.f.loop.tick();
    assertTrue(x.output.isEmpty());
    assertEquals(0, x.bridge.projected());
    rejected(() -> x.f.combat.attachMobEffects(x.bridge));
    Fixture other = new Fixture();
    rejected(() -> new ArenaMobEffects(x.f.loop, other.f.combat, x.scene, WORLD, 1));
    assertTrue(x.f.faults.isEmpty());
  }
}

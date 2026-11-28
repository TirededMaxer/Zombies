package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import io.netty.buffer.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Actual P10 arena clock with explicit transport/state ports; native packet data only. */
public class EffectSceneTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;
  private static final UUID WORLD = new UUID(808, 1), EMITTER = new UUID(808, 2);
  private static final Vec3 ANCHOR = new Vec3(0, 64, 0);

  private static EffectContent content(JsonObject e, JsonObject p) {
    return new EffectContent(e, p, P.weapons.keySet(), P.mobs.keySet());
  }

  private static EffectRequest request(
      String event, String mob, List<EffectRequest.Segment> paths) {
    return new EffectRequest(
        new UUID(809, 1),
        WORLD,
        EMITTER,
        null,
        event,
        "shot-1",
        mob,
        1,
        0,
        0,
        9876,
        ANCHOR,
        paths,
        Collections.singletonList(new Vec3(3, 65, 0)),
        false);
  }

  @Test public void approvedPowerupSoundsReachBothViewersAndKeepExistingMaxAmmoMix() {
    ProfileSnapshot badBlood = new DefinitionCompiler(DefinitionSource.classpath(
        getClass().getClassLoader())).compile("profiles/bad_blood_v1/profile-manifest.json");
    for(ProfileSnapshot profile:Arrays.asList(P,badBlood)) {
      for(PowerupContent.Kind kind:PowerupContent.Kind.values()) {
        Fixture x=new Fixture(2,profile.effects);
        x.tick(()->x.scene.offer(x.next(EffectContent.powerupPickup(kind),null)));
        List<ArenaEffectScene.Emission> sounds=x.emissions.stream()
            .filter(e->e.sound!=null).collect(java.util.stream.Collectors.toList());
        assertEquals(2,sounds.size());
        for(ArenaEffectScene.Emission e:sounds) {
          assertTrue(e.listenerSound);
          assertEquals(kind==PowerupContent.Kind.MAX_AMMO?"ORB_PICKUP"
              :kind==PowerupContent.Kind.INSTA_KILL?"HORSE_ZOMBIE_DEATH":"HORSE_ARMOR",e.sound.sound);
          assertEquals(kind==PowerupContent.Kind.MAX_AMMO?1.3F:.5F,e.sound.pitch,0);
          assertEquals(.45F,e.sound.volume,0);
        }
      }
    }
  }

  private static void rejected(Runnable r) {
    try {
      r.run();
      fail("Expected rejection");
    } catch (IllegalArgumentException
        | DefinitionException
        | UnsupportedOperationException expected) {
    }
  }

  private static final class Fixture implements ArenaEffectScene.Port {
    final TeamMachineIntegrationTest.Fixture f;
    final ArenaEffectScene scene;
    final List<LegacyPacketSender.Frame> frames = new ArrayList<>();
    final Map<UUID, Vec3> feet = new HashMap<>();
    final List<ArenaEffectScene.Emission> emissions = new ArrayList<>();
    final List<Throwable> faults = new ArrayList<>();
    final Set<UUID> excluded = new HashSet<>();
    boolean emitter = true;
    ArenaEffectScene.Delivery delivery = ArenaEffectScene.Delivery.CONFIRMED;
    Runnable offer, duringEmit;
    int serial;

    Fixture(int players) {
      this(players, P.effects);
    }

    Fixture(int players, EffectContent content) {
      f = new TeamMachineIntegrationTest().new Fixture(players);
      for (PlayerSession p : f.players) {
        frames.add(new LegacyPacketSender.Frame(p.id, WORLD, f.loop.matchId(), 1, 1));
        feet.put(p.id, ANCHOR);
      }
      scene = new ArenaEffectScene(f.loop, content, this);
      f.statusPublish =
          () -> {
            if (offer != null) {
              Runnable task = offer;
              offer = null;
              task.run();
            }
            scene.publish(frames);
          };
    }

    EffectRequest make(String event, String mob, EffectRequest.Projection projection) {
      return new EffectRequest(
          f.loop.matchId(),
          WORLD,
          EMITTER,
          f.buyer().id,
          event,
          "commit-" + (++serial),
          mob,
          1,
          f.loop.clock().simulationTick(),
          f.loop.clock().serviceTick(),
          99,
          ANCHOR,
          Collections.singletonList(new EffectRequest.Segment(ANCHOR, new Vec3(8, 64, 0))),
          Collections.singletonList(new Vec3(8, 64, 0)),
          false,
          projection);
    }

    EffectRequest next(String event, String mob) {
      return make(event, mob, EffectRequest.Projection.ALL);
    }

    void tick(Runnable task) {
      offer = task;
      f.loop.tick();
      assertTrue(f.faults.toString(), f.faults.isEmpty());
    }

    public boolean current(LegacyPacketSender.Frame frame) {
      return !excluded.contains(frame.viewer);
    }

    public boolean emitterCurrent(EffectRequest r) {
      return emitter && r.world.equals(WORLD);
    }

    public Vec3 feet(LegacyPacketSender.Frame frame) {
      return feet.get(frame.viewer);
    }

    public ArenaEffectScene.Delivery emit(ArenaEffectScene.Emission e) {
      assertEquals(ArenaEventLoop.Phase.P10, f.loop.phase());
      emissions.add(e);
      if (duringEmit != null) duringEmit.run();
      return delivery;
    }

    public void settle(long tick) {}

    public void failed(LegacyPacketSender.Frame f, Throwable e) {
      faults.add(e);
    }

    long sounds() {
      return emissions.stream().filter(e -> e.sound != null).count();
    }

    long particles() {
      return emissions.stream().filter(e -> e.particle != null).mapToLong(e -> e.count).sum();
    }
  }

  @Test
  public void effectDefinitionsDoNotRetainMutableInputs() {
    JsonObject particles = P.document("particle-presets");
    EffectContent copied = content(P.document("effects-adopted"), particles);
    particles.getAsJsonObject("presets").getAsJsonObject("fire").addProperty("max_points", 999);
    assertEquals(28, copied.presets.get("fire").maxPoints);
    rejected(() -> copied.presets.clear());
    rejected(() -> copied.mobBindings.get("Fire Zombie").clear());
  }

  @Test
  public void silenceWinsEvenOverAccidentalGenericSoundBindings() {
    JsonObject effects = P.document("effects-adopted");
    for (JsonElement v : effects.getAsJsonArray("events")) {
      JsonObject o = v.getAsJsonObject();
      if (o.get("id").getAsString().startsWith("rescue.")
          || o.get("id").getAsString().equals("weapon.headshot"))
        o.addProperty("bukkit_sound_1_8", "FIRE");
    }
    EffectContent c = content(effects, P.document("particle-presets"));
    Fixture x = new Fixture(1, c);
    x.tick(
        () -> {
          for (String id :
              Arrays.asList(
                  "rescue.start",
                  "rescue.progress",
                  "rescue.cancel",
                  "rescue.success",
                  "weapon.reload_end",
                  "weapon.empty",
                  "weapon.headshot")) assertTrue(x.scene.offer(x.next(id, null)));
        });
    assertEquals(0, x.sounds());
    assertTrue(x.particles() > 0);
    assertTrue(
        x.emissions.stream()
            .allMatch(
                e ->
                    e.particle.id.equals("interaction")
                        || e.particle.id.equals("rescue_progress")));
  }

  @Test
  public void malformedDefinitionsAndUncommittedPathsAreRejectedBeforeOwnership() {
    JsonObject particles = P.document("particle-presets");
    particles.getAsJsonObject("presets").getAsJsonObject("bullet").addProperty("max_points", 1.5);
    rejected(() -> content(P.document("effects-adopted"), particles));
    JsonObject rgb = P.document("particle-presets");
    rgb.getAsJsonObject("presets")
        .getAsJsonObject("bullet")
        .getAsJsonObject("color")
        .addProperty("server_rgb_override", 255);
    rejected(() -> content(P.document("effects-adopted"), rgb));
    JsonObject duplicate = P.document("effects-adopted");
    duplicate.getAsJsonArray("events").add(duplicate.getAsJsonArray("events").get(0).deepCopy());
    rejected(() -> content(duplicate, P.document("particle-presets")));
    Fixture x = new Fixture(1);
    x.tick(
        () -> {
          EffectRequest r = x.next("weapon.pistol.attack", null);
          EffectRequest missing =
              new EffectRequest(
                  r.match,
                  r.world,
                  r.emitter,
                  r.actor,
                  r.event,
                  r.causation,
                  null,
                  1,
                  r.simulationTick,
                  r.serviceTick,
                  0,
                  r.anchor,
                  Collections.emptyList(),
                  r.hits,
                  false);
          rejected(() -> x.scene.offer(missing));
          assertEquals(0, x.scene.pendingPlans());
          assertTrue(x.scene.offer(r));
        });
  }

  @Test
  public void everyPresetUsesItsTotalEventCapAndFiniteActualPositions() {
    List<EffectRequest.Segment> paths = new ArrayList<>();
    for (int i = 0; i < 8; i++)
      paths.add(new EffectRequest.Segment(ANCHOR, new Vec3(20, 64 + i * .1, 0)));
    EffectRequest r = request("weapon.shotgun.attack", null, paths);
    for (EffectContent.Preset p : P.effects.presets.values()) {
      int count = 0;
      for (int frame = 0; frame < p.frames(); frame++) {
        List<Vec3> points = EffectGeometry.sample(p, r, frame);
        count += points.size();
        assertTrue(points.size() <= p.frameCap(frame));
        for (Vec3 v : points) assertTrue(Double.isFinite(v.x + v.y + v.z));
      }
      assertTrue(p.id, count <= p.maxPoints);
    }
  }

  @Test
  public void pelletLargestRemainderPreservesTheEightResolvedRays() {
    List<EffectRequest.Segment> paths = new ArrayList<>();
    for (int i = 0; i < 8; i++)
      paths.add(new EffectRequest.Segment(new Vec3(0, 64, i), new Vec3(8, 64, i)));
    int[] a = EffectGeometry.allocate(paths, 36, 1);
    assertArrayEquals(new int[] {5, 5, 5, 5, 4, 4, 4, 4}, a);
    List<Vec3> v =
        EffectGeometry.sample(
            P.effects.presets.get("shotgun"), request("weapon.shotgun.attack", null, paths), 0);
    assertEquals(36, v.size());
    int cursor = 0;
    for (int i = 0; i < 8; i++) {
      assertEquals(paths.get(i).start, v.get(cursor));
      assertEquals(paths.get(i).end, v.get(cursor + a[i] - 1));
      cursor += a[i];
    }
    List<EffectRequest.Segment> zeros =
        Arrays.asList(
            new EffectRequest.Segment(ANCHOR, ANCHOR),
            new EffectRequest.Segment(ANCHOR, new Vec3(10, 64, 0)));
    assertArrayEquals(new int[] {1, 4}, EffectGeometry.allocate(zeros, 5, 1));
  }

  @Test
  public void nonAlignedRaysAndVerticalChainRetainEndpointsAndIndependentJitter() {
    EffectContent.Preset p = P.effects.presets.get("bullet");
    EffectRequest r =
        request(
            "weapon.pistol.attack",
            null,
            Collections.singletonList(new EffectRequest.Segment(ANCHOR, new Vec3(1.1, 64, 0))));
    List<Vec3> v = EffectGeometry.sample(p, r, 0);
    assertEquals(
        Arrays.asList(ANCHOR, new Vec3(.5, 64, 0), new Vec3(1, 64, 0), new Vec3(1.1, 64, 0)), v);
    assertEquals(0, EffectGeometry.index(0, 1, 999));
    EffectRequest vertical =
        request(
            "weapon.zombie_zapper.attack",
            null,
            Collections.singletonList(new EffectRequest.Segment(ANCHOR, new Vec3(0, 80, 0))));
    List<Vec3> first = EffectGeometry.sample(P.effects.presets.get("zapper"), vertical, 0);
    assertEquals(first, EffectGeometry.sample(P.effects.presets.get("zapper"), vertical, 0));
    assertEquals(ANCHOR, first.get(0));
    assertEquals(new Vec3(0, 80, 0), first.get(first.size() - 1));
    assertTrue(first.stream().skip(1).limit(first.size() - 2).anyMatch(a -> a.x != 0 || a.z != 0));
    assertTrue(first.stream().allMatch(a -> Math.abs(a.x) <= .08 && Math.abs(a.z) <= .08));
  }

  @Test
  public void ringHelixAndHitPointsUseDeclaredAnchorRatherThanMobFeetOrNewTargets() {
    EffectRequest r = request("mob.split", "Enderman Zombie", Collections.emptyList());
    EffectContent.Preset ring = P.effects.presets.get("fire_charge");
    List<Vec3> a = EffectGeometry.sample(ring, r, 0), b = EffectGeometry.sample(ring, r, 4);
    assertEquals(.3, a.get(0).x, 1e-12);
    assertEquals(64.12, a.get(0).y, 1e-12);
    assertEquals(1.1, b.get(0).x, 1e-12);
    List<Vec3> h = EffectGeometry.sample(P.effects.presets.get("ender_split"), r, 0);
    assertEquals(20, h.size());
    assertEquals(.4, h.get(0).x, 1e-12);
    assertEquals(-.4, h.get(10).x, 1e-12);
    assertEquals(65.2, h.get(9).y, 1e-12);
    assertEquals(
        Collections.nCopies(3, r.hits.get(0)),
        EffectGeometry.sample(P.effects.presets.get("knife"), r, 0));
  }

  @Test
  public void familySpecificBindingsDoNotStackEveryCandidateColor() {
    assertEquals("fire_charge", P.effects.particles("mob.skill", "Inferno").get(0).id);
    assertEquals("guardian_charge", P.effects.particles("mob.skill", "Guardian Zombie").get(0).id);
    assertTrue(P.effects.particles("mob.skill", "Zombie").isEmpty());
    assertEquals("ender_split", P.effects.particles("mob.split", "Enderman Zombie").get(0).id);
    assertEquals(1, P.effects.particles("shop.success", null).size());
    Fixture x = new Fixture(1);
    x.tick(
        () -> {
          x.scene.offer(x.next("mob.skill", "Guardian Zombie"));
        });
    assertTrue(
        x.emissions.stream()
            .filter(e -> e.particle != null)
            .allMatch(e -> e.particle.id.equals("guardian_charge")));
    x.emitter = false;
    for (int i = 0; i < 20; i++) x.f.loop.tick();
    assertEquals(0, x.scene.pendingPlans());
  }

  @Test
  public void budgetsPrioritizeTelegraphsAndCountEveryParticleInEachPacket() {
    JsonObject p = P.document("particle-presets");
    p.getAsJsonObject("presets").getAsJsonObject("bullet").addProperty("count_per_point", 3);
    Fixture x = new Fixture(1, content(P.document("effects-adopted"), p));
    List<EffectRequest> requests = new ArrayList<>();
    x.tick(
        () -> {
          for (int i = 0; i < 10; i++) {
            EffectRequest r = x.next("weapon.pistol.attack", null);
            requests.add(r);
            x.scene.offer(r);
          }
          x.scene.offer(x.next("mob.skill", "Guardian Zombie"));
        });
    assertTrue(x.particles() <= 160);
    assertTrue(x.emissions.stream().filter(e -> e.particle != null).count() <= 96);
    assertEquals(
        "guardian_charge",
        x.emissions.stream().filter(e -> e.particle != null).findFirst().get().particle.id);
    assertEquals(2, x.sounds()); // one pistol sound plus the actual guardian skill sound
    long dropped = 0;
    for (EffectRequest r : requests) dropped += x.scene.counts(r).droppedParticles;
    assertTrue(dropped > 0);
    Fixture many = new Fixture(1);
    many.tick(
        () -> {
          for (String e :
              Arrays.asList(
                  "window.break",
                  "chest.open",
                  "shop.success",
                  "door.open",
                  "power.on",
                  "team_machine.purchase",
                  "ultimate.purchase",
                  "powerup.pickup")) many.scene.offer(many.next(e, null));
        });
    assertEquals(6, many.sounds());
  }

  @Test
  public void privateErrorsAndGlobalSoundsExcludeOtherWorldsAndDepartures() {
    Fixture x = new Fixture(3);
    x.frames.set(
        2,
        new LegacyPacketSender.Frame(
            x.f.players.get(2).id, new UUID(808, 99), x.f.loop.matchId(), 1, 1));
    x.tick(
        () -> {
          x.scene.offer(x.next("shop.no_money", null));
          x.scene.offer(x.next("chest.open", null));
        });
    assertEquals(1, x.emissions.stream().filter(e -> e.sound.id.equals("shop.no_money")).count());
    assertEquals(2, x.emissions.stream().filter(e -> e.sound.id.equals("chest.open")).count());
    x.feet.put(x.f.players.get(1).id, new Vec3(0, 88.01, 0));
    x.emissions.clear();
    x.tick(() -> x.scene.offer(x.next("chest.close", null)));
    assertEquals(1, x.sounds());
    x.excluded.add(x.f.buyer().id);
    x.emissions.clear();
    x.tick(() -> x.scene.offer(x.next("chest.award", null)));
    assertEquals(1, x.sounds());
  }

  @Test
  public void worldSoundsStaySpatialWhileOnlyTheShooterGetsListenerGunfire() throws Exception {
    Fixture x = new Fixture(2);
    UUID shooter = x.f.buyer().id;
    x.tick(() -> x.scene.offer(x.next("window.break", null)));
    assertEquals(2, x.sounds());
    for (ArenaEffectScene.Emission e : x.emissions) if (e.sound != null) {
      assertFalse(e.listenerSound);
      assertEquals(ANCHOR, e.position);
      ByteBuf b = Unpooled.buffer();
      try {
        LegacyEffectPort.packet(e).b(new PacketDataSerializer(b));
        PacketDataSerializer reader = new PacketDataSerializer(b);
        reader.c(256); reader.readInt();
        assertEquals(LegacyPacketFactory.soundCoordinate(ANCHOR.y), reader.readInt());
      } finally { b.release(); }
    }
    x.emissions.clear();
    x.tick(() -> x.scene.offer(x.next("weapon.pistol.attack", null)));
    assertEquals(2, x.sounds());
    for (ArenaEffectScene.Emission e : x.emissions) if (e.sound != null)
      assertEquals(e.frame.viewer.equals(shooter), e.listenerSound);
    UUID teammate = x.f.players.stream().filter(p -> !p.id.equals(shooter)).findFirst().get().id;
    x.feet.put(teammate, ANCHOR.add(new Vec3(100, 0, 0)));
    x.tick(() -> {}); // Respect the emitter's existing two-tick audio interval.
    x.emissions.clear();
    x.tick(() -> x.scene.offer(x.next("weapon.pistol.attack", null)));
    assertEquals(1, x.sounds());
    x.emissions.clear();
    x.tick(() -> x.scene.offer(x.next("round.start", null)));
    assertEquals(2, x.sounds());
    assertTrue(x.emissions.stream().filter(e -> e.sound != null).allMatch(e -> e.listenerSound));
  }

  @Test
  public void overheadIdentifiersSurviveHeavyGunfireWithinTheSharedParticleBudget() {
    Fixture x = new Fixture(1);
    x.tick(() -> {
      for (int i = 0; i < 20; i++) x.scene.offer(x.next("weapon.sniper.attack", null));
      x.scene.offer(x.next("mob.ambient", "Empowered Zombie"));
    });
    assertTrue(x.emissions.stream().anyMatch(e -> e.particle != null
        && e.particle.id.equals("head_angry")));
    assertTrue(x.particles() <= P.effects.particleBudget);
  }

  @Test
  public void completedEffectHistoryIsRetiredDuringLongMatches() {
    Fixture x = new Fixture(1);
    AtomicReference<EffectRequest> first = new AtomicReference<>(), latest = new AtomicReference<>();
    x.tick(() -> {
      first.set(x.next("mob.ambient", "Fire Zombie"));
      x.scene.offer(first.get());
    });
    assertTrue(x.scene.counts(first.get()).emittedParticles > 0);
    for (int i = 0; i < 1300; i++) x.tick(() -> {
      latest.set(x.next("mob.ambient", "Fire Zombie"));
      x.scene.offer(latest.get());
    });
    assertEquals(0, x.scene.counts(first.get()).requestedParticles);
    assertTrue(x.scene.counts(latest.get()).requestedParticles > 0);
  }

  @Test
  public void identitiesAndVisualRandomnessAreIndependentOfObserversAndGameRandomStreams()
      throws Exception {
    Fixture x = new Fixture(1);
    java.lang.reflect.Field spread =
        io.github.tirededmaxer.zombies.weapon.WeaponCombatService.class.getDeclaredField("spread");
    spread.setAccessible(true);
    DeterministicRandom random = (DeterministicRandom) spread.get(x.f.combat.weapons());
    long before = random.drawCount();
    AtomicReference<EffectRequest> request = new AtomicReference<>();
    x.tick(
        () -> {
          EffectRequest r = x.next("weapon.zombie_zapper.attack", null);
          request.set(r);
          assertTrue(x.scene.offer(r));
          assertFalse(x.scene.offer(r));
          EffectRequest changed =
              new EffectRequest(
                  r.match,
                  r.world,
                  r.emitter,
                  r.actor,
                  r.event,
                  r.causation,
                  null,
                  r.generation,
                  r.simulationTick,
                  r.serviceTick,
                  123,
                  r.anchor,
                  r.paths,
                  r.hits,
                  false);
          rejected(() -> x.scene.offer(changed));
        });
    assertEquals(before, random.drawCount());
    int count = x.emissions.size();
    x.f.loop.tick();
    assertEquals(1, x.sounds());
    assertTrue(x.emissions.size() > count);
    assertFalse(x.scene.offer(request.get()));
    x.tick(
        () ->
            rejected(
                () ->
                    x.scene.offer(
                        new EffectRequest(
                            x.f.loop.matchId(),
                            WORLD,
                            EMITTER,
                            null,
                            "weapon.pistol.attack",
                            "old-clock",
                            null,
                            1,
                            0,
                            0,
                            1,
                            ANCHOR,
                            request.get().paths,
                            request.get().hits,
                            false))));
  }

  @Test
  public void conditionalProjectileAndRescueUseFreshSnapshotsAtTheirRealIntervals() {
    Fixture x = new Fixture(1);
    x.tick(
        () -> {
          x.scene.offer(
              x.make(
                  "weapon.rocket_launcher.attack", null, EffectRequest.Projection.PARTICLES_ONLY));
          x.scene.offer(x.next("rescue.progress", null));
        });
    assertEquals(0, x.sounds());
    long first = x.particles();
    x.emissions.clear();
    x.tick(
        () -> {
          x.scene.offer(
              x.make(
                  "weapon.rocket_launcher.attack", null, EffectRequest.Projection.PARTICLES_ONLY));
          x.scene.offer(x.next("rescue.progress", null));
        });
    assertEquals(0, x.particles());
    x.tick(
        () ->
            x.scene.offer(
                x.make(
                    "weapon.rocket_launcher.attack",
                    null,
                    EffectRequest.Projection.PARTICLES_ONLY)));
    assertEquals(2, x.particles());
    assertEquals(10, first);
    Fixture ambient = new Fixture(1);
    ambient.tick(() -> ambient.scene.offer(ambient.next("mob.ambient", "Fire Zombie")));
    assertEquals(P.effects.presets.get("head_flame").count, ambient.particles());
    assertTrue(ambient.emissions.stream().allMatch(e -> e.position.equals(new Vec3(0, 64, 0))));
    assertEquals(0, ambient.scene.pendingPlans());
  }

  @Test
  public void vanillaHurtDedupAndDestinationMigrationNeverAddAnExtraSound() {
    Fixture x = new Fixture(1);
    x.tick(
        () -> {
          EffectRequest r = x.next("player.fully_dead", null);
          x.scene.offer(
              new EffectRequest(
                  r.match,
                  r.world,
                  r.emitter,
                  r.actor,
                  r.event,
                  r.causation,
                  null,
                  1,
                  r.simulationTick,
                  r.serviceTick,
                  0,
                  r.anchor,
                  r.paths,
                  r.hits,
                  true));
          x.scene.offer(x.make("chest.migrate", null, EffectRequest.Projection.SOUND_ONLY));
          x.scene.offer(x.make("chest.migrate", null, EffectRequest.Projection.PARTICLES_ONLY));
        });
    assertEquals(0, x.sounds());
    assertTrue(x.particles() > 0);
  }

  @Test
  public void delayedSoundUsesSimulationAndTerminalRepeatsUseUnfrozenServiceClock() {
    JsonObject e = P.document("effects-adopted");
    for (JsonElement element : e.getAsJsonArray("events")) {
      JsonObject o = element.getAsJsonObject();
      String id = o.get("id").getAsString();
      if (id.equals("chest.open")) o.addProperty("delay_ticks", 2);
      if (id.equals("match.lose")) o.addProperty("repeats", 3);
    }
    Fixture x = new Fixture(1, content(e, P.document("particle-presets")));
    x.tick(() -> x.scene.offer(x.next("chest.open", null)));
    assertEquals(0, x.sounds());
    x.f.loop.tick();
    assertEquals(0, x.sounds());
    x.f.loop.tick();
    assertEquals(1, x.sounds());
    x.emissions.clear();
    x.f.to(70);
    x.f.life.damage(x.f.buyer().id, 1000, 0, x.f.loop.clock().simulationTick());
    x.tick(
        () -> {
          assertEquals(MatchStateMachine.State.LOST, x.f.loop.flow().state());
          assertTrue(x.scene.offer(x.next("match.lose", null)));
          assertFalse(x.scene.offer(x.next("match.lose", null)));
          x.scene.offer(x.next("round.clear", null));
        });
    long simulation = x.f.loop.clock().simulationTick();
    for (int i = 0; i < 5; i++) x.f.loop.tick();
    assertEquals(simulation, x.f.loop.clock().simulationTick());
    assertEquals(3, x.sounds());
    assertTrue(
        x.emissions.stream()
            .allMatch(v -> v.sound.id.equals("match.lose") && v.position.equals(ANCHOR)));
  }

  @Test
  public void noReplayOfPendingOutputsAndCloseStopsFuturePlans() {
    Fixture x = new Fixture(1);
    x.delivery = ArenaEffectScene.Delivery.PENDING;
    AtomicReference<EffectRequest> r = new AtomicReference<>();
    x.tick(
        () -> {
          r.set(x.next("weapon.pistol.attack", null));
          x.scene.offer(r.get());
        });
    int first = x.emissions.size();
    for (int i = 0; i < 5; i++) x.f.loop.tick();
    assertEquals(first, x.emissions.size());
    assertEquals(1, x.scene.counts(r.get()).emittedSounds);
    x.tick(() -> x.scene.offer(x.next("chest.migrate", null)));
    assertTrue(x.scene.pendingPlans() > 0);
    x.scene.close();
    int closing = x.emissions.size();
    for (int i = 0; i < 10; i++) x.f.loop.tick();
    assertEquals(closing, x.emissions.size());
    assertEquals(0, x.scene.pendingPlans());
  }

  @Test
  public void technicalPauseFreezesDelayedSoundsAndParticlePlansUntilActualResume() {
    JsonObject e = P.document("effects-adopted");
    for (JsonElement element : e.getAsJsonArray("events")) {
      JsonObject o = element.getAsJsonObject();
      if (o.get("id").getAsString().equals("chest.open")) o.addProperty("delay_ticks", 2);
    }
    Fixture x = new Fixture(1, content(e, P.document("particle-presets")));
    x.tick(
        () -> {
          x.scene.offer(x.next("chest.open", null));
          x.scene.offer(x.make("chest.migrate", null, EffectRequest.Projection.PARTICLES_ONLY));
        });
    int initial = x.emissions.size();
    x.f.ready = false;
    for (int i = 0; i < 40; i++) x.f.loop.tick();
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, x.f.loop.flow().state());
    assertEquals(initial, x.emissions.size());
    assertEquals(0, x.sounds());
    x.tick(() -> assertFalse(x.scene.offer(x.next("rescue.progress", null))));
    assertEquals(initial, x.emissions.size());
    x.f.ready = true;
    for (int i = 0; i < 25; i++) x.f.loop.tick();
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, x.f.loop.flow().state());
    assertEquals(1, x.sounds());
    assertTrue(x.emissions.size() > initial);
  }

  @Test
  public void nativePacketEncodingPreservesRegistryPitchCountAndNativeParticleId()
      throws Exception {
    Fixture x = new Fixture(1);
    x.tick(
        () -> {
          x.scene.offer(x.next("weapon.pistol.attack", null));
        });
    for (ArenaEffectScene.Emission e : x.emissions) {
      Packet<?> p = LegacyEffectPort.packet(e);
      ByteBuf b = Unpooled.buffer();
      try {
        p.b(new PacketDataSerializer(b));
        PacketDataSerializer reader = new PacketDataSerializer(b);
        if (e.sound != null) {
          assertEquals("mob.irongolem.hit", reader.c(256));
          assertEquals(LegacyPacketFactory.soundCoordinate(e.position.x), reader.readInt());
          assertEquals(LegacyPacketFactory.soundCoordinate(e.position.y + 1_000_000), reader.readInt());
          assertEquals(LegacyPacketFactory.soundCoordinate(e.position.z), reader.readInt());
          assertEquals(.6, 1D - 1_000_000D / (16D * reader.readFloat()), .000001);
          assertEquals((int) (1.2f * 63), reader.readUnsignedByte());
        } else {
          assertEquals(EnumParticle.CRIT.c(), reader.readInt());
          assertFalse(reader.readBoolean());
          assertEquals((float) e.position.x, reader.readFloat(), 0);
          assertEquals((float) e.position.y, reader.readFloat(), 0);
          assertEquals((float) e.position.z, reader.readFloat(), 0);
          assertEquals(0, reader.readFloat(), 0);
          assertEquals(0, reader.readFloat(), 0);
          assertEquals(0, reader.readFloat(), 0);
          assertEquals(0, reader.readFloat(), 0);
          assertEquals(e.count, reader.readInt());
        }
        assertEquals(0, reader.readableBytes());
      } finally {
        b.release();
      }
    }
  }

  @Test
  public void allAdoptedNativeSoundAndParticlePacketsEncodeWithoutAWorld() throws Exception {
    assertEquals("ENDERDRAGON_GROWL", P.effects.events.get("player.downed").sound);
    assertEquals(.5F, P.effects.events.get("player.downed").pitch, 0);
    assertTrue(P.effects.events.get("player.downed").arenaAll);
    assertTrue(P.effects.events.get("player.downed").listenerPosition);
    assertEquals("ZOMBIE_WOODBREAK", P.effects.events.get("window.break").sound);
    assertFalse(P.effects.events.get("window.break").listenerPosition);
    assertEquals("ENDERDRAGON_GROWL", P.effects.events.get("team_machine.wrath").sound);
    assertEquals("WITHER_SPAWN", P.effects.events.get("round.start").sound);
    assertEquals("FIREWORK_TWINKLE", P.effects.events.get("shop.perk_purchase").sound);
    assertEquals(1.1F, P.effects.events.get("shop.perk_purchase").pitch, 0);
    assertEquals("FIZZ", P.effects.events.get("weapon.zombie_zapper.attack").sound);
    assertEquals("HORSE_GALLOP", P.effects.events.get("weapon.reload_start").sound);
    assertEquals(.5F, P.effects.events.get("weapon.reload_start").pitch, 0);
    assertEquals("FIREWORK_LARGE_BLAST", P.effects.events.get("weapon.rifle.attack").sound);
    assertEquals(2F, P.effects.events.get("weapon.rifle.attack").pitch, 0);
    assertEquals("ORB_PICKUP", P.effects.events.get("shop.success").sound);
    assertEquals("VILLAGER_ANGRY", P.effects.particles("mob.ambient", "Empowered Zombie").get(0).particle);
    ByteBuf hurtBuffer = Unpooled.buffer();
    try {
      LegacyEffectPort.playerHurt(new Vec3(1, 67, 2)).b(new PacketDataSerializer(hurtBuffer));
      PacketDataSerializer hurt = new PacketDataSerializer(hurtBuffer);
      assertEquals("game.neutral.hurt", hurt.c(256));
      assertEquals(8, hurt.readInt());
      assertEquals(536, hurt.readInt());
      assertEquals(16, hurt.readInt());
      assertEquals(.9F, hurt.readFloat(), 0);
    } finally { hurtBuffer.release(); }
    ByteBuf mobHurtBuffer = Unpooled.buffer();
    try {
      PacketPlayOutEntityStatus status = LegacyPacketFactory.hurtStatus(1234);
      status.b(new PacketDataSerializer(mobHurtBuffer));
      assertEquals(1234, mobHurtBuffer.readInt());
      assertEquals(2, mobHurtBuffer.readByte());
      assertEquals(0, mobHurtBuffer.readableBytes());
    } finally { mobHurtBuffer.release(); }
    LegacyEffectPort.validate(P.effects);
    for (EffectContent.Event e : P.effects.events.values())
      if (e.sound != null) {
        ByteBuf b = Unpooled.buffer();
        try {
          LegacyEffectPort.sound(e, new Vec3(-.2, 64, 1.25)).b(new PacketDataSerializer(b));
          PacketDataSerializer r = new PacketDataSerializer(b);
          assertFalse(r.c(256).isEmpty());
          assertEquals(-1, r.readInt());
          assertEquals(e.listenerPosition ? 8_000_512 : 512, r.readInt());
          assertEquals(10, r.readInt());
          float volume = r.readFloat();
          if (e.listenerPosition)
            assertEquals(Math.min(e.volume, 1), 1D - 1_000_000D / (16D * volume), .001);
          else assertEquals(e.volume, volume, 0);
          assertEquals((int) (e.pitch * 63), r.readUnsignedByte());
          assertEquals(0, r.readableBytes());
        } finally {
          b.release();
        }
      }
    for (EffectContent.Preset p : P.effects.presets.values()) {
      ByteBuf b = Unpooled.buffer();
      try {
        LegacyEffectPort.particles(p, ANCHOR, p.count).b(new PacketDataSerializer(b));
        PacketDataSerializer r = new PacketDataSerializer(b);
        assertEquals(EnumParticle.valueOf(p.particle).c(), r.readInt());
        assertFalse(r.readBoolean());
        assertEquals((float) ANCHOR.x, r.readFloat(), 0);
        assertEquals((float) ANCHOR.y, r.readFloat(), 0);
        assertEquals((float) ANCHOR.z, r.readFloat(), 0);
        assertEquals((float) p.offset.x, r.readFloat(), 0);
        assertEquals((float) p.offset.y, r.readFloat(), 0);
        assertEquals((float) p.offset.z, r.readFloat(), 0);
        assertEquals((float) p.speed, r.readFloat(), 0);
        assertEquals(p.count, r.readInt());
        for (int data : p.data()) assertEquals(data, r.e());
        assertEquals(0, r.readableBytes());
      } finally {
        b.release();
      }
    }
  }

  @Test
  public void reverseOfferOrderHasIdenticalBudgetSelectionAndThinnedEndpoints() {
    Fixture a = new Fixture(1), b = new Fixture(1);
    List<EffectRequest> requests = new ArrayList<>();
    a.tick(
        () -> {
          for (int i = 0; i < 15; i++)
            requests.add(a.next(i % 2 == 0 ? "weapon.sniper.attack" : "weapon.rifle.attack", null));
          for (EffectRequest r : requests) a.scene.offer(r);
        });
    b.tick(
        () -> {
          List<EffectRequest> reverse = new ArrayList<>(requests);
          Collections.reverse(reverse);
          for (EffectRequest r : reverse) b.scene.offer(r);
        });
    assertEquals(a.emissions.size(), b.emissions.size());
    for (int i = 0; i < a.emissions.size(); i++) {
      assertEquals(a.emissions.get(i).id, b.emissions.get(i).id);
      assertEquals(a.emissions.get(i).position, b.emissions.get(i).position);
    }
    assertEquals(96, a.emissions.stream().filter(e -> e.particle != null).count());
    List<ArenaEffectScene.Emission> partial = new ArrayList<>();
    EffectRequest last = a.emissions.get(a.emissions.size() - 1).request;
    for (ArenaEffectScene.Emission e : a.emissions)
      if (e.particle != null && e.request == last) partial.add(e);
    assertEquals(last.paths.get(0).start, partial.get(0).position);
    assertEquals(last.paths.get(0).end, partial.get(partial.size() - 1).position);
  }

  @Test
  public void phaseThreadAndReentrancyAreGuardedAndFailuresArePerViewer() throws Exception {
    Fixture x = new Fixture(2);
    rejected(() -> x.scene.publish(x.frames));
    AtomicReference<Throwable> failure = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                x.scene.close();
              } catch (Throwable e) {
                failure.set(e);
              }
            });
    worker.start();
    worker.join();
    assertTrue(failure.get() instanceof IllegalArgumentException);
    x.duringEmit =
        () -> {
          rejected(() -> x.scene.close());
        };
    x.tick(() -> x.scene.offer(x.next("chest.open", null)));
    assertEquals(2, x.sounds());
    assertTrue(x.faults.isEmpty());
    x.duringEmit =
        () -> {
          if (x.emissions.get(x.emissions.size() - 1).frame.viewer.equals(x.f.buyer().id))
            throw new IllegalStateException("injected viewer failure");
        };
    x.tick(() -> x.scene.offer(x.next("chest.close", null)));
    assertEquals(1, x.faults.size());
    assertEquals(x.f.players.get(1).id, x.emissions.get(x.emissions.size() - 1).frame.viewer);
  }
}

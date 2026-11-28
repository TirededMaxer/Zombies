package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import java.util.*;
import org.junit.Test;

public class CombatAndSchedulerTest {
  private Hostile hostile(long id, String mob, int round) {
    return new Hostile(
        id,
        PROFILE.mobs.get(mob),
        PROFILE.attributes(mob, "normal", round, 1),
        false,
        new Vec3(0, 0, 0),
        new Bounds(new Vec3(-.3, 0, -.3), new Vec3(.3, 1.8, .3)));
  }

  @Test
  public void rifleArmorHeadshotAndGoldMatchFinalStepRounding() {
    DamageService d = new DamageService(PROFILE);
    WeaponDefinition rifle = PROFILE.weapon("rifle");
    Hostile normal = hostile(1, "Zombie", 1), head = hostile(2, "Zombie", 1);
    UUID owner = UUID.randomUUID();
    DamageService.Result a =
        d.direct(
            new DamageService.HitKey(UUID.randomUUID(), 0, 1, "direct"),
            owner,
            normal,
            rifle,
            0,
            false,
            1,
            1,
            false,
            false);
    assertEquals(5.04, a.appliedHp, 1e-12);
    assertEquals(7, a.gold);
    assertFalse(a.critical);
    DamageService.Result b =
        d.direct(
            new DamageService.HitKey(UUID.randomUUID(), 0, 2, "direct"),
            owner,
            head,
            rifle,
            0,
            true,
            1,
            1,
            true,
            false);
    assertEquals(9, b.appliedHp, 1e-12);
    assertEquals(21, b.gold);
    assertTrue(b.critical);
  }

  @Test
  public void instaKillPaysRemainingNormalHitsWithCriticalAndDoubleGold() {
    for (boolean head : new boolean[] {false, true}) {
      for (boolean doubled : new boolean[] {false, true}) {
        DamageService instant = new DamageService(PROFILE), normal = new DamageService(PROFILE);
        Hostile a = hostile(70, "Zombie", 1), b = hostile(71, "Zombie", 1);
        UUID owner = UUID.randomUUID();
        long expected = 0;
        while (b.alive()) expected += normal.direct(new DamageService.HitKey(UUID.randomUUID(), 0, 71, "direct"),
            owner, b, PROFILE.weapon("pistol"), 0, head, 1, 1, doubled, false).gold;
        DamageService.HitKey key = new DamageService.HitKey(UUID.randomUUID(), 0, 70, "direct");
        DamageService.Result paid = instant.direct(key, owner, a, PROFILE.weapon("pistol"), 0,
            head, 1, 1, doubled, true);
        assertTrue(paid.killed);
        assertEquals(expected, paid.gold);
        assertEquals(0, instant.direct(key, owner, a, PROFILE.weapon("pistol"), 0,
            head, 1, 1, doubled, true).gold);
      }
    }
  }

  @Test
  public void deathAndDuplicateHitsCannotProduceAdditionalGold() {
    DamageService d = new DamageService(PROFILE);
    Hostile h = hostile(1, "Zombie", 1);
    UUID owner = UUID.randomUUID(), shot = UUID.randomUUID();
    DamageService.HitKey key = new DamageService.HitKey(shot, 0, 1, "direct");
    DamageService.Result a =
        d.direct(key, owner, h, PROFILE.weapon("shotgun"), 0, false, 1, 1, false, true);
    assertTrue(a.killed);
    assertEquals(48, a.gold);
    assertTrue(
        d.direct(key, owner, h, PROFILE.weapon("shotgun"), 0, false, 1, 1, false, true).duplicate);
    assertEquals(
        0,
        d.direct(
                new DamageService.HitKey(shot, 1, 1, "direct"),
                owner,
                h,
                PROFILE.weapon("shotgun"),
                0,
                false,
                1,
                1,
                false,
                true)
            .gold);
  }

  @Test
  public void namedMinibossCanResistInstantKillWithoutBecomingABoss() {
    com.google.gson.JsonObject combat = PROFILE.document("mob-combat-adopted");
    for (com.google.gson.JsonElement row : combat.getAsJsonArray("mobs"))
      if (row.getAsJsonObject().get("name").getAsString().equals("Zombie"))
        row.getAsJsonObject().getAsJsonObject("immune").addProperty("instant_kill", true);
    ProfileSnapshot profile = DomainFixtures.withDocument("mob-combat-adopted", combat);
    Hostile target = new Hostile(72, profile.mobs.get("Zombie"), profile.attributes("Zombie", "normal", 1, 1),
        false, new Vec3(0, 0, 0), new Bounds(new Vec3(-.3, 0, -.3), new Vec3(.3, 1.8, .3)));
    assertFalse(target.definition.boss());
    DamageService.Result hit = new DamageService(profile).direct(
        new DamageService.HitKey(UUID.randomUUID(), 0, 72, "direct"), UUID.randomUUID(), target,
        profile.weapon("pistol"), 0, false, 1, 1, false, true);
    assertFalse(hit.killed);
    assertEquals(5.04, hit.appliedHp, 1e-12);
    assertEquals(10, hit.gold);
  }

  @Test
  public void bossRejectsInstaKillButAllowsNonimmuneFireAndNoDotGold() {
    DamageService d = new DamageService(PROFILE);
    Hostile h = hostile(1, "Bombie", 10);
    double before = h.hp();
    DamageService.Result r =
        d.direct(
            new DamageService.HitKey(UUID.randomUUID(), 0, 1, "direct"),
            UUID.randomUUID(),
            h,
            PROFILE.weapon("pistol"),
            0,
            false,
            1,
            1,
            false,
            true);
    assertFalse(r.killed);
    assertTrue(h.hp() > 0);
    StatusService s = new StatusService(d);
    assertTrue(s.apply(h, StatusService.Kind.FIRE, UUID.randomUUID(), 0, 40, 20, 1, 1));
    assertFalse(s.apply(h, StatusService.Kind.POISON, UUID.randomUUID(), 0, 60, 20, 1, 1));
    assertEquals(0, d.periodic(UUID.randomUUID(), h, 1, "fire").gold);
    assertTrue(before > h.hp());
  }

  @Test
  public void finalDotPulseIsNotLostAndRefreshPreservesNextPulse() {
    DamageService d = new DamageService(PROFILE);
    StatusService s = new StatusService(d);
    Hostile h = hostile(1, "Zombie", 1);
    UUID first = UUID.randomUUID(), second = UUID.randomUUID();
    s.apply(h, StatusService.Kind.FIRE, first, 0, 40, 20, 1, 1);
    s.apply(h, StatusService.Kind.FIRE, second, 19, 40, 20, 1, 1);
    assertEquals(20, s.status(1, StatusService.Kind.FIRE).nextPulse);
    assertEquals(second, s.status(1, StatusService.Kind.FIRE).owner);
    Map<Long, Hostile> hs = Collections.singletonMap(1L, h);
    s.expireNonperiodic(20);
    s.pulse(20, hs);
    assertEquals(19, h.hp(), 0);
    s.pulse(40, hs);
    assertEquals(18, h.hp(), 0);
    s.pulse(59, hs);
    assertEquals(18, h.hp(), 0);
    assertNull(s.status(1, StatusService.Kind.FIRE));
    Hostile k = hostile(2, "Zombie", 1);
    s.apply(k, StatusService.Kind.POISON, first, 0, 60, 20, 1, 1);
    Map<Long, Hostile> ks = Collections.singletonMap(2L, k);
    s.pulse(20, ks);
    s.pulse(40, ks);
    s.expireNonperiodic(60);
    s.pulse(60, ks);
    assertEquals(17, k.hp(), 0);
    assertNull(s.status(2, StatusService.Kind.POISON));
  }

  @Test
  public void raySlabsHandleNegativeCoordinatesParallelAxesAndInclusiveHeadBoundary() {
    Bounds b = new Bounds(new Vec3(-2, 0, -1), new Vec3(-1, 2, 1));
    assertEquals(1, b.ray(new Vec3(-3, 1, 0), new Vec3(1, 0, 0), 10), 0);
    assertEquals(Double.POSITIVE_INFINITY, b.ray(new Vec3(-3, 3, 0), new Vec3(1, 0, 0), 10), 0);
    assertEquals(0, b.ray(new Vec3(-1.5, 1, 0), new Vec3(0, 0, 1), 10), 0);
    assertTrue(CombatMath.headshot(b, new Vec3(-1.5, 1.4, 0), false));
    assertFalse(CombatMath.headshot(b, new Vec3(-1.5, 1.3999, 0), false));
    assertFalse(CombatMath.headshot(b, new Vec3(-1.5, 1.9, 0), true));
  }

  @Test
  public void allNinetyRoundsKeepWaveTimesAndQuotasWithSpacedIndividualSpawns() {
    long nextId = 0;
    for (String difficulty : new String[] {"normal", "hard", "rip"})
      for (int round = 1; round <= 30; round++) {
        RoundScheduler s =
            new RoundScheduler(PROFILE, difficulty, round, new DeterministicRandom(123));
        Map<String, Integer> observed = new TreeMap<>();
        long[] id = {nextId};
        for (int t = 0; t <= 5000; t++) {
          s.releaseDue(t);
          int spawned =
              s.spawn(
                  t,
                  token -> {
                    observed.merge(token.mob, 1, Integer::sum);
                    return ++id[0];
                  });
          assertTrue(spawned <= 1);
          for (long dead = nextId + 1; dead <= id[0]; dead++) s.remove(dead);
          nextId = id[0];
          if (s.clear(0, 0, 0)) break;
        }
        assertTrue(s.clear(0, 0, 0));
        Map<String, Integer> expected = new TreeMap<>();
        for (RoundDefinition.Wave w : PROFILE.round(difficulty, round).waves)
          for (Map.Entry<String, Integer> q : w.quotas.entrySet())
            expected.merge(q.getKey(), q.getValue(), Integer::sum);
        assertEquals(expected, observed);
        assertFalse(s.clear(1, 0, 0));
        assertFalse(s.clear(0, 1, 0));
        assertFalse(s.clear(0, 0, 1));
      }
  }

  @Test
  public void dueWavePollingIsIdempotentAndFailedSpawnPreservesExactToken() {
    RoundScheduler s = new RoundScheduler(PROFILE, "normal", 1, new DeterministicRandom(1));
    s.releaseDue(199);
    assertEquals(0, s.pending());
    s.releaseDue(200);
    s.releaseDue(200);
    assertEquals(4, s.pending());
    RoundScheduler.Token token = s.pendingTokens().get(0);
    assertEquals(0, s.spawn(200, t -> null));
    assertSame(token, s.pendingTokens().get(0));
    assertEquals(
        0,
        s.spawn(
            219,
            t -> {
              throw new AssertionError("retry before20ticks");
            }));
    for (int tick = 220; tick <= 235; tick += 5) {
      assertEquals(1, s.spawn(tick, t -> (long) (s.alive() + 1)));
      assertEquals(0, s.spawn(tick + 1, t -> { throw new AssertionError("spawn before interval"); }));
    }
    assertEquals(4, s.remainingPlanned());
  }

  @Test
  public void persistentSpawnExceptionsAbortWithoutLosingQuota() {
    RoundScheduler s = new RoundScheduler(PROFILE, "normal", 1, new DeterministicRandom(1));
    s.releaseDue(200);
    for (int t = 200; t < 380; t += 20)
      assertEquals(
          0,
          s.spawn(
              t,
              token -> {
                throw new IllegalStateException("adapter");
              }));
    try {
      s.spawn(
          380,
          token -> {
            throw new IllegalStateException("adapter");
          });
      fail();
    } catch (RoundScheduler.SpawnFault e) {
      assertEquals(4, s.pending());
      assertEquals(0, s.alive());
    }
  }

  @Test
  public void randomStreamsAreIndependentAndUseFixedSplitMixSequence() {
    DeterministicRandom r = new DeterministicRandom(0);
    assertEquals(0xe220a8397b1dcdafL, r.nextLong());
    assertEquals(1, r.drawCount());
    DeterministicRandom a = DeterministicRandom.stream(123, "spawn"),
        b = DeterministicRandom.stream(123, "spawn"),
        visual = DeterministicRandom.stream(123, "visual");
    for (int i = 0; i < 100; i++) visual.nextLong();
    assertEquals(a.nextLong(), b.nextLong());
    for (int i = 0; i < 1000; i++) {
      int n = a.nextInt(8);
      assertTrue(n >= 0 && n < 8);
    }
  }
}

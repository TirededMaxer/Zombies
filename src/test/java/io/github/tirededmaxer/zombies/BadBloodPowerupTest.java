package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.definition.PowerupContent.Kind;
import io.github.tirededmaxer.zombies.economy.PowerupController;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import java.util.*;
import org.junit.Test;

/** Exercise actual committed spawns/deaths and round boundaries with the Bad Blood profile. */
public class BadBloodPowerupTest {
  private static final ProfileSnapshot P = BadBloodCombatTest.P;

  private Set<Kind> firstWaveDrops(TeamMachineIntegrationTest.Fixture f, int round) {
    f.pickupsAllowed = false;
    assertEquals(io.github.tirededmaxer.zombies.core.ReasonCode.OK, f.loop.skipToRound(round));
    f.reachRound(round, P.round("normal",round).waves.get(0).tick);
    int firstWave = P.round("normal",round).waves.get(0).count;
    for (int i=0; i<1000 && f.economy.powerups().spawnedPrimaries()<firstWave; i++) {
      f.loop.tick();
      assertTrue(f.faults.toString(), f.faults.isEmpty());
    }
    assertEquals("first wave spawned", firstWave, f.economy.powerups().spawnedPrimaries());
    f.combatAction = () -> {
      f.combatAction = null;
      for (MobLifecycleService.Entry e : new ArrayList<>(f.combat.mobs().entries()))
        if (e.plan.origin == MobLifecycleService.Origin.PRIMARY && e.plan.wave == 1)
          assertTrue(f.combat.spell(f.buyer().id, e.plan.id));
    };
    f.loop.tick();
    Set<Kind> kinds = EnumSet.noneOf(Kind.class);
    for (PowerupController.Drop d : f.economy.powerups().drops())
      if (d.round == round && d.kind != Kind.DOUBLE_GOLD) {
        assertTrue("one item per scheduled kind", kinds.add(d.kind));
        assertEquals(PowerupController.State.AVAILABLE, d.state);
      }
    assertTrue(f.faults.toString(), f.faults.isEmpty());
    return kinds;
  }

  @Test public void bothSequencesDropOnFirstWaveAndRepeatAtFiveOrSix() {
    Set<Set<Kind>> observed = new HashSet<>();
    for (long seed = 0; seed < 8; seed++) {
      TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1, seed, P);
      Set<Kind> r2 = firstWaveDrops(f, 2);
      Set<Kind> r3 = firstWaveDrops(f, 3);
      Set<Kind> union = EnumSet.noneOf(Kind.class); union.addAll(r2); union.addAll(r3);
      assertEquals("seed="+seed+" r2="+r2+" r3="+r3, EnumSet.of(Kind.MAX_AMMO, Kind.INSTA_KILL), union);
      assertTrue(Collections.disjoint(r2, r3));
      assertEquals(r2, firstWaveDrops(f, 5));
      assertEquals(r3, firstWaveDrops(f, 6));
      observed.add(r2);
    }
    assertTrue("ammo and instant-kill sequences vary independently", observed.size() >= 3);
  }

  @Test public void tenRoundBoundaryRemovesUnclaimedDropsEvenWhenBossTagDiffers() {
    TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(1, 0, P);
    firstWaveDrops(f, 2); firstWaveDrops(f, 3);
    assertFalse(f.economy.powerups().drops().isEmpty());
    f.loop.skipToRound(10); f.reachRound(10, 1);
    for (PowerupController.Drop d : f.economy.powerups().drops())
      assertEquals(PowerupController.State.EXPIRED, d.state);
    for (String mode : Arrays.asList("normal", "hard", "rip")) {
      assertFalse(P.powerups.clearsDrops(P, mode, 5));
      for (int round : new int[] {10, 15, 20, 25, 30})
        assertTrue(P.powerups.clearsDrops(P, mode, round));
    }
  }
}

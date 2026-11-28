package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.definition.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class DefinitionCompilerTest {
  private final DefinitionSource source = DefinitionSource.classpath(getClass().getClassLoader());

  @Test
  public void revisionIsStableAndSnapshotCannotBeMutated() {
    ProfileSnapshot a = new DefinitionCompiler(source).compile(),
        b = new DefinitionCompiler(source).compile();
    assertEquals(a.revision, b.revision);
    a.document("economy-adopted").addProperty("start_gold", 999);
    assertEquals(0, a.document("economy-adopted").get("start_gold").getAsInt());
    try {
      a.weapons.clear();
      fail();
    } catch (UnsupportedOperationException expected) {
    }
  }

  @Test
  public void difficultyAppliesMovementAndDamageOnceAlongsideAbsoluteHealth() {
    ProfileSnapshot profile = new DefinitionCompiler(source).compile();
    for (String mob : profile.mobs.keySet()) {
      MobDefinition.Attributes normal = profile.attributes(mob, "normal", 30, 1);
      MobDefinition.Attributes hard = profile.attributes(mob, "hard", 30, 1);
      MobDefinition.Attributes rip = profile.attributes(mob, "rip", 30, 1);
      assertEquals(mob, normal.movement * 1.1, hard.movement, 1e-12);
      assertEquals(mob, normal.movement * 1.2, rip.movement, 1e-12);
      assertEquals(mob, normal.meleeDamage * 1.15, hard.meleeDamage, 1e-12);
      assertEquals(mob, normal.meleeDamage * 1.3, rip.meleeDamage, 1e-12);
    }
    assertEquals(1, profile.damageFactor("normal"), 0);
    assertEquals(1.15, profile.damageFactor("hard"), 0);
    assertEquals(1.3, profile.damageFactor("rip"), 0);
  }

  @Test
  public void wikiHealthBoundariesBossesAndSummonedChildrenUseAbsoluteHp() {
    ProfileSnapshot p = new DefinitionCompiler(source).compile();
    for (int round : new int[] {1, 10, 11, 20, 21, 30}) {
      assertEquals(20, p.attributes("Zombie", "normal", round, 1).health, 0);
      assertEquals(round <= 10 ? 25 : round <= 20 ? 28 : 30,
          p.attributes("Zombie", "hard", round, 1).health, 0);
      assertEquals(round <= 10 ? 30 : round <= 20 ? 35 : 40,
          p.attributes("Zombie", "rip", round, 1).health, 0);
    }
    String[] names = {"Bombie", "Inferno", "The Broodmother"};
    int[] first = {5, 15, 25};
    double[] normal = {240, 330, 520};
    for (int i = 0; i < names.length; i++) {
      assertEquals(normal[i], p.attributes(names[i], "normal", 30, 1).health, 0);
      assertEquals(550, p.attributes(names[i], "hard", 30, 1).health, 0);
      assertEquals(750, p.attributes(names[i], "rip", first[i], 1).health, 0);
    }
    assertEquals(29, p.attributes("Lil Bombie", "rip", 15, 2).health, 0);
    assertEquals(23, p.attributes("Lil Bombie", "rip", 15, 2, true).health, 0);
    assertEquals(36, p.attributes("Lil Bombie", "rip", 25, 2).health, 0);
    assertEquals(28, p.attributes("Lil Bombie", "rip", 25, 2, true).health, 0);
  }

  @Test
  public void tamperedResourceIsRejectedBeforeUse() {
    DefinitionSource corrupt =
        path -> {
          if (path.endsWith("economy-adopted.json"))
            return new ByteArrayInputStream("{}".getBytes(StandardCharsets.UTF_8));
          return source.open(path);
        };
    try {
      new DefinitionCompiler(corrupt).compile();
      fail();
    } catch (DefinitionException e) {
      assertTrue(e.getMessage().contains("SHA-256 mismatch"));
    }
  }

  @Test
  public void missingResourceIsRejected() {
    DefinitionSource missing =
        path -> {
          if (path.endsWith("revive-death.json")) throw new FileNotFoundException(path);
          return source.open(path);
        };
    try {
      new DefinitionCompiler(missing).compile();
      fail();
    } catch (DefinitionException e) {
      assertTrue(e.getMessage().contains("revive-death"));
    }
  }
}

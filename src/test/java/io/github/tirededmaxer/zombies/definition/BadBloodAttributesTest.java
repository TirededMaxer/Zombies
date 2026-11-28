package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.junit.Test;

/** Uses the acquired Bad Blood table; no copied Dead End HP/speed expectations. */
public class BadBloodAttributesTest {
  private JsonObject data() throws Exception {
    return JsonParser.parseString(new String(Files.readAllBytes(Paths.get(
        "docs/implementation-kit/bad-blood/data/mob-attributes-adopted.json")), StandardCharsets.UTF_8)).getAsJsonObject();
  }

  private MobDefinition definition(JsonObject family, boolean boss) {
    JsonObject combat = JsonParser.parseString("{\"melee_base_hp\":3,\"attack_ticks\":10,\"first_attack_delay_ticks\":10,\"size\":null,\"skill\":null,\"immune\":{},\"player_knockback\":[0.25,0.2]}").getAsJsonObject();
    combat.addProperty("name", family.get("name").getAsString());
    combat.addProperty("boss", boss);
    return new MobDefinition(combat, family, new MobSpawnRule(
        JsonParser.parseString("{\"kind\":\"WINDOW\"}").getAsJsonObject(), "window"), "bad-blood");
  }

  @Test
  public void allRecordedDifficultyStagesHaveTheirOwnHpArmorAndMovementWithoutDoubleScaling() throws Exception {
    JsonArray families = data().getAsJsonArray("families");
    assertEquals(24, families.size());
    int checked = 0;
    for (JsonElement entry : families) {
      JsonObject family = entry.getAsJsonObject();
      MobDefinition mob = definition(family, false);
      for (String difficulty : new String[]{"normal", "hard", "rip"})
        for (JsonElement item : family.getAsJsonObject("health_by_difficulty").getAsJsonArray(difficulty)) {
          JsonObject stage = item.getAsJsonObject();
          int round = stage.get("round").getAsInt(), wave = stage.get("wave").getAsInt();
          MobDefinition.Attributes stats = mob.attributes(difficulty, round, wave, 1, 1, false);
          assertEquals(mob.name, stage.get("hp").getAsDouble(), stats.health, 0);
          assertEquals(mob.name, stage.get("armor_points").getAsDouble(), stats.armor, 0);
          assertEquals(mob.name, stage.get("movement_attribute").getAsDouble(), stats.movement, 0);
          assertEquals(mob.name, stage.get("follow_range").getAsDouble(), stats.followRange, 0);
          MobDefinition.Attributes scaled = mob.attributes(difficulty, round, wave, 1.1, 1, false);
          assertEquals(stats.movement * 1.1, scaled.movement, 1e-12);
          checked++;
        }
    }
    // 154 recorded stages plus explicit early Slime Zombie death-child baselines in Normal/Hard.
    assertEquals(156, checked);
  }

  @Test
  public void kingSlimeCanBeABossAndStillEnterThroughWindows() throws Exception {
    for (JsonElement entry : data().getAsJsonArray("families")) {
      JsonObject family = entry.getAsJsonObject();
      if (!family.get("name").getAsString().equals("King Slime")) continue;
      MobDefinition king = definition(family, true);
      assertTrue(king.boss());
      assertEquals(MobSpawnRule.Kind.WINDOW, king.spawn.kind);
      assertEquals(400, king.attributes("normal", 10, 3, 1, 1, false).health, 0);
      assertEquals(405, king.attributes("hard", 10, 3, 1, 1, false).health, 0);
      assertEquals(408, king.attributes("rip", 15, 1, 1, 1, false).health, 0);
      return;
    }
    fail("King Slime missing");
  }
}

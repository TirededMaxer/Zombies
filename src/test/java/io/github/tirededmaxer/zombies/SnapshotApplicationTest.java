package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.definition.DefinitionCompiler;
import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.PlayerAssetGate;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;

/** Asset invariants only; no Bukkit server or connected Player is created. */
public class SnapshotApplicationTest {
  private PlayerSnapshot fixture() {
    PlayerSnapshot.Builder b = new PlayerSnapshot.Builder();
    b.restoreId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    b.hp = 18;
    b.maxHp = 30;
    b.food = 17;
    b.saturation = 4.5;
    b.exhaustion = 3.75;
    b.exp = .75;
    b.level = 9;
    b.totalExp = 317;
    b.healthScale = 40;
    b.healthScaled = false;
    b.remainingAir = -20;
    b.maximumAir = 500;
    b.noDamageTicks = 4;
    b.maximumNoDamageTicks = 30;
    b.lastDamage = 2.5;
    b.invulnerableTicks = -12345;
    b.gamemode = PlayerSnapshot.GameMode.SURVIVAL;
    b.walkSpeed = .2;
    b.flySpeed = .1;
    b.fireTicks = -20;
    b.attributes = new BinarySnapshot(new byte[] {10, 1, 2});
    b.scoreboard = new JsonObject();
    b.location =
        new PlayerSnapshot.Pose(
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            "outside",
            new Vec3(-.5, 64, 8.5),
            75,
            12);
    b.velocity = new Vec3(.2, -.07, -.3);
    b.inventory.set(
        35,
        new ItemSnapshot("WRITTEN_BOOK", 387, 0, 1, 0, new BinarySnapshot(new byte[] {10, 3, 4})));
    b.potions.add(new PlayerSnapshot.Potion(21, 1200, 1, false, false));
    b.potions.add(new PlayerSnapshot.Potion(1, 600, 0, true, true));
    return b.build();
  }

  private JsonObject legacy(PlayerSnapshot state) {
    JsonObject json = state.toJson();
    for (String key :
        Arrays.asList(
            "schemaVersion",
            "exhaustion",
            "healthScale",
            "healthScaled",
            "remainingAir",
            "maximumAir",
            "noDamageTicks",
            "maximumNoDamageTicks",
            "lastDamage",
            "invulnerableTicks",
            "velocity")) json.remove(key);
    return json;
  }

  @Test
  public void extendedSnapshotPreservesSignedNativeValuesAndIndependentHungerScale()
      throws Exception {
    PlayerSnapshot original = fixture(), copy = PlayerSnapshot.fromJson(original.toJson());
    assertEquals(2, copy.schemaVersion);
    assertEquals(original.sha256(), copy.sha256());
    assertEquals(-12345, copy.invulnerableTicks);
    assertEquals(-20, copy.remainingAir);
    assertEquals(3.75, copy.exhaustion, 0);
    assertFalse(copy.healthScaled);
    assertEquals(40, copy.healthScale, 0);
    assertEquals(4, copy.noDamageTicks);
    assertEquals(30, copy.maximumNoDamageTicks);
    assertEquals(2.5, copy.lastDamage, 0);
    assertEquals(original.velocity, copy.velocity);
    OriginalStateComparison.verify(original, copy, copy.location);
  }

  @Test
  public void oldOriginalJSONAndHashRemainExactAndCannotBeGuessedIntoCompleteRecovery()
      throws Exception {
    JsonObject old = legacy(fixture());
    String hash = DefinitionCompiler.sha256(CanonicalJson.bytes(old));
    PlayerSnapshot read = PlayerSnapshot.fromJson(old);
    assertEquals(1, read.schemaVersion);
    assertEquals(old, read.toJson());
    assertEquals(hash, read.sha256());
    try {
      OriginalStateComparison.verify(read, fixture(), fixture().location);
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("Legacy"));
    }
  }

  @Test
  public void futureMissingOrMistypedFieldsCannotAcquireDefaults() {
    JsonObject json = fixture().toJson();
    json.addProperty("schemaVersion", 3);
    invalid(json);
    json = fixture().toJson();
    json.remove("exhaustion");
    invalid(json);
    json = fixture().toJson();
    json.addProperty("healthScaled", 1);
    invalid(json);
    json = fixture().toJson();
    json.addProperty("noDamageTicks", 1.5);
    invalid(json);
    json = fixture().toJson();
    json.addProperty("lastDamage", -1);
    invalid(json);
    json = fixture().toJson();
    json.addProperty("maximumAir", -1);
    invalid(json);
  }

  @Test
  public void everyExtendedFieldIsVerifiedBeforeSavedFileProof() throws Exception {
    PlayerSnapshot original = fixture();
    for (String key :
        Arrays.asList(
            "exhaustion",
            "healthScale",
            "healthScaled",
            "remainingAir",
            "maximumAir",
            "noDamageTicks",
            "maximumNoDamageTicks",
            "lastDamage",
            "invulnerableTicks")) {
      JsonObject json = original.toJson();
      if (key.equals("healthScaled")) json.addProperty(key, true);
      else json.addProperty(key, json.get(key).getAsDouble() + 1);
      try {
        OriginalStateComparison.verify(original, PlayerSnapshot.fromJson(json), original.location);
        fail(key);
      } catch (IOException expected) {
        assertTrue(expected.getMessage().contains("/" + key));
      }
    }
  }

  @Test
  public void wrongInventoryCannotPassBySimplySavingItsCurrentState() throws Exception {
    PlayerSnapshot original = fixture();
    JsonObject json = original.toJson();
    json.getAsJsonArray("inventory").set(35, JsonNull.INSTANCE);
    try {
      OriginalStateComparison.verify(original, PlayerSnapshot.fromJson(json), original.location);
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("/inventory"));
    }
  }

  @Test
  public void validatedFallbackAndChangedSharedBoardAreSeparateFromAssetEquality()
      throws Exception {
    PlayerSnapshot original = fixture();
    JsonObject json = original.toJson();
    json.getAsJsonObject("location").addProperty("x", 8.5);
    json.getAsJsonObject("scoreboard").addProperty("changed-external-board", true);
    JsonArray effects = json.getAsJsonArray("potions");
    JsonElement first = effects.get(0);
    effects.set(0, effects.get(1));
    effects.set(1, first);
    PlayerSnapshot actual = PlayerSnapshot.fromJson(json);
    OriginalStateComparison.verify(original, actual, actual.location);
    try {
      OriginalStateComparison.verify(original, actual, original.location);
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("/location"));
    }
  }

  @Test
  public void gateScopesOnlyOneUUIDAndNestedExceptionalApplyCannotLeakPermission()
      throws Exception {
    PlayerAssetGate gate = new PlayerAssetGate();
    UUID a = UUID.randomUUID(), b = UUID.randomUUID();
    gate.protect(a, true);
    gate.protect(b, true);
    try {
      gate.mutate(
          a,
          () -> {
            assertFalse(gate.blocked(a));
            assertTrue(gate.blocked(b));
            gate.mutate(
                a,
                () -> {
                  assertFalse(gate.blocked(a));
                  return null;
                });
            assertFalse(gate.blocked(a));
            throw new IOException("injected apply failure");
          });
      fail();
    } catch (IOException expected) {
    }
    assertTrue(gate.blocked(a));
    assertTrue(gate.blocked(b));
    gate.protect(a, false);
    assertFalse(gate.blocked(a));
    assertTrue(gate.blocked(b));
  }

  @Test
  public void gateRequiresProtectionAndCannotReleaseDuringApply() throws Exception {
    PlayerAssetGate gate = new PlayerAssetGate();
    UUID id = UUID.randomUUID();
    try {
      gate.mutate(id, () -> null);
      fail();
    } catch (IllegalStateException expected) {
    }
    gate.protect(id, true);
    try {
      gate.mutate(
          id,
          () -> {
            gate.protect(id, false);
            return null;
          });
      fail();
    } catch (IllegalStateException expected) {
    }
    assertTrue(gate.blocked(id));
  }

  @Test
  public void gateRejectsWorkerAccessAndReturnsDetachedPlayerSets() throws Exception {
    PlayerAssetGate gate = new PlayerAssetGate();
    UUID id = UUID.randomUUID();
    gate.protect(id, true);
    Set<UUID> copy = gate.players();
    gate.protect(id, false);
    assertTrue(copy.contains(id));
    ExecutorService worker = Executors.newSingleThreadExecutor();
    try {
      worker.submit(() -> gate.protect(id, true)).get();
      fail();
    } catch (ExecutionException expected) {
      assertTrue(expected.getCause() instanceof IllegalStateException);
    } finally {
      worker.shutdownNow();
    }
  }

  private void invalid(JsonObject json) {
    try {
      PlayerSnapshot.fromJson(json);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }
}

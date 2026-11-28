package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;

/**
 * Verifies intended original assets against live captured state, before actual playerdata saving.
 */
public final class OriginalStateComparison {
  private OriginalStateComparison() {}

  public static void verify(
      PlayerSnapshot original, PlayerSnapshot actual, PlayerSnapshot.Pose destination)
      throws IOException {
    if (original.schemaVersion != 2 || actual.schemaVersion != 2)
      throw new IOException(
          "Legacy original lacks required external fields; manual recovery required");
    JsonObject expected = comparable(original), live = comparable(actual);
    for (Map.Entry<String, JsonElement> field : expected.entrySet())
      if (!field.getValue().equals(live.get(field.getKey())))
        throw new IOException("Original state verification mismatch at /" + field.getKey());
    PlayerSnapshot.Pose pose = actual.location;
    if (!pose.worldId.equals(destination.worldId)
        || pose.feet.distanceSquared(destination.feet) > 1e-12
        || Math.abs(pose.yaw - destination.yaw) > .0001
        || Math.abs(pose.pitch - destination.pitch) > .0001)
      throw new IOException("Original state verification mismatch at /location");
  }

  private static JsonObject comparable(PlayerSnapshot state) {
    JsonObject result = state.toJson();
    // Shared scoreboard may have legitimate external changes. Owned presentation is separately
    // released by the platform. Location may use a verified safe fallback.
    result.remove("scoreboard");
    result.remove("hiddenByPlugin");
    result.remove("location");
    JsonArray ordered = new JsonArray();
    List<PlayerSnapshot.Potion> effects = new ArrayList<>(state.potions);
    effects.sort(Comparator.comparingInt(p -> p.typeId));
    for (PlayerSnapshot.Potion effect : effects) ordered.add(effect.toJson());
    result.add("potions", ordered);
    return result;
  }
}

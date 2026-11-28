package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import java.math.BigDecimal;
import java.util.*;

/** Strict persisted asset parsing. A corrupt value must never silently become an empty slot. */
final class SnapshotJson {
  private SnapshotJson() {}

  static JsonElement field(JsonObject object, String key) {
    JsonElement value = object.get(key);
    if (value == null) throw new IllegalArgumentException("Missing snapshot field " + key);
    return value;
  }

  static String text(JsonObject object, String key) {
    JsonElement value = field(object, key);
    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
      throw new IllegalArgumentException("Expected snapshot string " + key);
    return value.getAsString();
  }

  static long integer(JsonObject object, String key) {
    JsonElement value = field(object, key);
    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
      throw new IllegalArgumentException("Expected snapshot integer " + key);
    try {
      return new BigDecimal(value.getAsString()).longValueExact();
    } catch (ArithmeticException | NumberFormatException error) {
      throw new IllegalArgumentException("Expected exact snapshot integer " + key, error);
    }
  }

  static int smallInteger(JsonObject object, String key) {
    try {
      return Math.toIntExact(integer(object, key));
    } catch (ArithmeticException error) {
      throw new IllegalArgumentException("Snapshot integer out of range " + key, error);
    }
  }

  static double number(JsonObject object, String key) {
    JsonElement value = field(object, key);
    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
      throw new IllegalArgumentException("Expected snapshot number " + key);
    double result = value.getAsDouble();
    if (!Double.isFinite(result)) throw new IllegalArgumentException("Nonfinite snapshot " + key);
    return result;
  }

  static boolean bool(JsonObject object, String key) {
    JsonElement value = field(object, key);
    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())
      throw new IllegalArgumentException("Expected snapshot boolean " + key);
    return value.getAsBoolean();
  }

  static UUID uuid(JsonObject object, String key) {
    String value = text(object, key);
    UUID id = UUID.fromString(value);
    if (!id.toString().equals(value))
      throw new IllegalArgumentException("Noncanonical UUID " + key);
    return id;
  }

  static JsonObject object(JsonObject object, String key) {
    JsonElement value = field(object, key);
    if (!value.isJsonObject()) throw new IllegalArgumentException("Expected object " + key);
    return value.getAsJsonObject();
  }

  static JsonArray array(JsonObject object, String key) {
    JsonElement value = field(object, key);
    if (!value.isJsonArray()) throw new IllegalArgumentException("Expected array " + key);
    return value.getAsJsonArray();
  }

  static void keys(JsonObject object, String... allowed) {
    Set<String> expected = new HashSet<>(Arrays.asList(allowed));
    if (!object.keySet().equals(expected))
      throw new IllegalArgumentException(
          "Snapshot fields differ: expected " + expected + ", got " + object.keySet());
  }
}

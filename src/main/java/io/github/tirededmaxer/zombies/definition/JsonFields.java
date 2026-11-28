package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.math.BigDecimal;

/** Strict numeric parsing: Gson's getAsInt would silently truncate fractional input. */
final class JsonFields {
  private JsonFields() {}

  static JsonElement field(JsonObject o, String key, String path) {
    JsonElement e = o.get(key);
    if (e == null) throw new DefinitionException(path + "/" + key, "missing field");
    return e;
  }

  static String string(JsonObject o, String key, String path) {
    JsonElement e = field(o, key, path);
    if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString())
      throw new DefinitionException(path + "/" + key, "expected string");
    return e.getAsString();
  }

  static double number(JsonObject o, String key, String path) {
    JsonElement e = field(o, key, path);
    if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
      throw new DefinitionException(path + "/" + key, "expected number");
    double v = e.getAsDouble();
    if (!Double.isFinite(v)) throw new DefinitionException(path + "/" + key, "not finite");
    return v;
  }

  static int integer(JsonObject o, String key, String path) {
    JsonElement e = field(o, key, path);
    try {
      if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
        throw new ArithmeticException();
      return new BigDecimal(e.getAsString()).intValueExact();
    } catch (ArithmeticException ex) {
      throw new DefinitionException(path + "/" + key, "expected exact integer");
    }
  }

  static int nullableInt(JsonObject o, String key, String path, int missing) {
    return field(o, key, path).isJsonNull() ? missing : integer(o, key, path);
  }

  static JsonArray array(JsonObject o, String key, String path) {
    JsonElement e = field(o, key, path);
    if (!e.isJsonArray()) throw new DefinitionException(path + "/" + key, "expected array");
    return e.getAsJsonArray();
  }

  static JsonObject object(JsonObject o, String key, String path) {
    JsonElement e = field(o, key, path);
    if (!e.isJsonObject()) throw new DefinitionException(path + "/" + key, "expected object");
    return e.getAsJsonObject();
  }

  static void require(boolean condition, String path, String message) {
    if (!condition) throw new DefinitionException(path, message);
  }
}

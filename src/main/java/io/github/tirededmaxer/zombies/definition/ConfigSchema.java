package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.math.BigDecimal;
import java.util.*;

/** Implements exactly the keyword subset used by the shipped, frozen schema. */
public final class ConfigSchema {
  private final JsonObject schema;

  public ConfigSchema(JsonObject schema) {
    this.schema = schema.deepCopy();
  }

  public List<String> errors(JsonElement value) {
    List<String> out = new ArrayList<>();
    validate(value, schema, "config", out);
    return Collections.unmodifiableList(out);
  }

  public void requireValid(JsonElement value) {
    List<String> e = errors(value);
    if (!e.isEmpty()) throw new DefinitionException("config", String.join("; ", e));
  }

  private void validate(JsonElement value, JsonObject s, String path, List<String> out) {
    if (s.has("oneOf")) {
      int matches = 0;
      for (JsonElement option : s.getAsJsonArray("oneOf")) {
        List<String> branch = new ArrayList<>();
        validate(value, option.getAsJsonObject(), path, branch);
        if (branch.isEmpty()) matches++;
      }
      if (matches != 1) out.add(path + ": expected exactly one allowed shape");
      return;
    }
    if (s.has("const") && !s.get("const").equals(value)) out.add(path + ": constant mismatch");
    if (s.has("enum")) {
      boolean found = false;
      for (JsonElement item : s.getAsJsonArray("enum")) if (item.equals(value)) found = true;
      if (!found) out.add(path + ": unsupported value");
    }
    if (s.has("type") && !isType(value, s.get("type").getAsString())) {
      out.add(path + ": expected " + s.get("type").getAsString());
      return;
    }
    if (value.isJsonObject()) {
      JsonObject o = value.getAsJsonObject(),
          properties = s.has("properties") ? s.getAsJsonObject("properties") : new JsonObject();
      if (s.has("required"))
        for (JsonElement key : s.getAsJsonArray("required"))
          if (!o.has(key.getAsString())) out.add(path + "/" + key.getAsString() + ": required");
      for (Map.Entry<String, JsonElement> e : o.entrySet()) {
        if (properties.has(e.getKey()))
          validate(
              e.getValue(), properties.getAsJsonObject(e.getKey()), path + "/" + e.getKey(), out);
        else if (s.has("additionalProperties") && !s.get("additionalProperties").getAsBoolean())
          out.add(path + "/" + e.getKey() + ": unknown field");
      }
    }
    if (value.isJsonArray()) {
      JsonArray a = value.getAsJsonArray();
      if (s.has("minItems") && a.size() < s.get("minItems").getAsInt()
          || s.has("maxItems") && a.size() > s.get("maxItems").getAsInt())
        out.add(path + ": array length");
      if (s.has("items"))
        for (int i = 0; i < a.size(); i++)
          validate(a.get(i), s.getAsJsonObject("items"), path + "/" + i, out);
    }
    if (value.isJsonPrimitive()) {
      JsonPrimitive p = value.getAsJsonPrimitive();
      if (p.isString()) {
        String text = p.getAsString();
        if (s.has("minLength") && text.length() < s.get("minLength").getAsInt())
          out.add(path + ": string too short");
        if (s.has("pattern")
            && !java.util.regex.Pattern.compile(s.get("pattern").getAsString())
                .matcher(text)
                .find()) out.add(path + ": pattern mismatch");
      }
      if (p.isNumber()) {
        double n = p.getAsDouble();
        if (!Double.isFinite(n)
            || s.has("minimum") && n < s.get("minimum").getAsDouble()
            || s.has("maximum") && n > s.get("maximum").getAsDouble()
            || s.has("exclusiveMaximum") && n >= s.get("exclusiveMaximum").getAsDouble())
          out.add(path + ": number out of range");
      }
    }
  }

  private boolean isType(JsonElement v, String type) {
    switch (type) {
      case "null":
        return v.isJsonNull();
      case "object":
        return v.isJsonObject();
      case "array":
        return v.isJsonArray();
      case "string":
        return v.isJsonPrimitive() && v.getAsJsonPrimitive().isString();
      case "boolean":
        return v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean();
      case "number":
        return v.isJsonPrimitive()
            && v.getAsJsonPrimitive().isNumber()
            && Double.isFinite(v.getAsDouble());
      case "integer":
        try {
          return v.isJsonPrimitive()
              && v.getAsJsonPrimitive().isNumber()
              && new BigDecimal(v.getAsString()).stripTrailingZeros().scale() <= 0;
        } catch (NumberFormatException e) {
          return false;
        }
      default:
        throw new DefinitionException("schema", "unsupported type " + type);
    }
  }
}

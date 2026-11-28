package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Stable sorted-key UTF-8 form; finite numbers have one representation. */
public final class CanonicalJson {
  private static final Gson STRINGS = new GsonBuilder().disableHtmlEscaping().create();

  private CanonicalJson() {}

  public static byte[] bytes(JsonElement value) {
    return text(value).getBytes(StandardCharsets.UTF_8);
  }

  public static String text(JsonElement value) {
    StringBuilder out = new StringBuilder();
    append(value, out);
    return out.toString();
  }

  private static void append(JsonElement e, StringBuilder out) {
    if (e == null || e.isJsonNull()) {
      out.append("null");
      return;
    }
    if (e.isJsonArray()) {
      out.append('[');
      boolean first = true;
      for (JsonElement child : e.getAsJsonArray()) {
        if (!first) out.append(',');
        append(child, out);
        first = false;
      }
      out.append(']');
      return;
    }
    if (e.isJsonObject()) {
      out.append('{');
      TreeMap<String, JsonElement> sorted = new TreeMap<>();
      for (Map.Entry<String, JsonElement> child : e.getAsJsonObject().entrySet())
        sorted.put(child.getKey(), child.getValue());
      boolean first = true;
      for (Map.Entry<String, JsonElement> child : sorted.entrySet()) {
        if (!first) out.append(',');
        out.append(STRINGS.toJson(child.getKey())).append(':');
        append(child.getValue(), out);
        first = false;
      }
      out.append('}');
      return;
    }
    JsonPrimitive p = e.getAsJsonPrimitive();
    if (p.isString()) out.append(STRINGS.toJson(p.getAsString()));
    else if (p.isBoolean()) out.append(p.getAsBoolean());
    else {
      try {
        BigDecimal n = new BigDecimal(p.getAsString());
        out.append(n.signum() == 0 ? "0" : n.stripTrailingZeros().toPlainString());
      } catch (NumberFormatException error) {
        throw new IllegalArgumentException("Nonfinite JSON number", error);
      }
    }
  }
}

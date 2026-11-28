package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;

/** Exact legacy team split. Never truncates text, a format token or a UTF16 surrogate pair. */
public final class SidebarLine {
  public final String prefix, suffix;

  private SidebarLine(String prefix, String suffix) {
    this.prefix = prefix;
    this.suffix = suffix;
  }

  public static SidebarLine split(String legacy) {
    Objects.requireNonNull(legacy);
    List<Integer> ends = new ArrayList<>();
    ends.add(0);
    for (int i = 0; i < legacy.length(); ) {
      char c = legacy.charAt(i++);
      if (c == '§') {
        Checks.require(
            i < legacy.length()
                && "0123456789abcdefklmnor".indexOf(Character.toLowerCase(legacy.charAt(i))) >= 0,
            "Invalid sidebar format token");
        i++;
      } else if (Character.isHighSurrogate(c)) {
        Checks.require(
            i < legacy.length() && Character.isLowSurrogate(legacy.charAt(i)),
            "Unpaired sidebar surrogate");
        i++;
      } else {
        Checks.require(
            !Character.isLowSurrogate(c) && c != '\n' && c != '\r', "Invalid sidebar character");
      }
      ends.add(i);
    }
    // Try whole tokens from the longest prefix. Entry itself ends with reset, so explicitly
    // restore the prefix style before suffix text. Its extra tokens count toward the wire limit.
    for (int i = ends.size() - 1; i >= 0; i--) {
      int cut = ends.get(i);
      if (cut > 16) continue;
      String prefix = legacy.substring(0, cut);
      String tail = legacy.substring(cut);
      boolean resets =
          tail.length() >= 2
              && tail.charAt(0) == '§'
              && "0123456789abcdefr".indexOf(Character.toLowerCase(tail.charAt(1))) >= 0;
      String suffix = tail.isEmpty() ? "" : (resets ? "" : styles(prefix)) + tail;
      if (suffix.length() <= 16) return new SidebarLine(prefix, suffix);
    }
    throw new IllegalArgumentException(
        "Sidebar line exceeds legacy team budget; resolve names first");
  }

  private static String styles(String prefix) {
    char color = 'r';
    SortedSet<Character> decorations = new TreeSet<>();
    for (int i = 0; i + 1 < prefix.length(); i++) {
      if (prefix.charAt(i) != '§') continue;
      char code = Character.toLowerCase(prefix.charAt(++i));
      if ("0123456789abcdefr".indexOf(code) >= 0) {
        color = code;
        decorations.clear();
      } else decorations.add(code);
    }
    StringBuilder result = new StringBuilder();
    if (color != 'r') result.append('§').append(color);
    for (char code : decorations) result.append('§').append(code);
    return result.toString();
  }

  @Override
  public boolean equals(Object other) {
    if (!(other instanceof SidebarLine)) return false;
    SidebarLine line = (SidebarLine) other;
    return prefix.equals(line.prefix) && suffix.equals(line.suffix);
  }

  @Override
  public int hashCode() {
    return Objects.hash(prefix, suffix);
  }
}

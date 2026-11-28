package io.github.tirededmaxer.zombies.presentation;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import java.util.*;

/** Two-page vanilla book components, with explicit legacy colors and an owner-scoped hide token. */
public final class BookView {
  public final LegacyPacketSender.Frame frame;
  public final UUID nonce;
  public final ItemView item;
  public final List<String> pages;

  public BookView(
      ProfileSnapshot profile, LegacyPacketSender.Frame frame, String locale, UUID nonce) {
    this.frame = Objects.requireNonNull(frame);
    this.nonce = Objects.requireNonNull(nonce);
    item = new UiRenderer(profile).book(frame, locale);
    TextCatalog texts = new TextCatalog(profile);
    List<String> pages = new ArrayList<>();
    for (int index = 0; index < item.bookPages.size(); index++) {
      JsonObject page = new JsonObject();
      page.addProperty("text", "");
      page.addProperty("color", "black");
      JsonArray children = new JsonArray();
      children.add(
          legacy(
              texts.render(
                      index == 0 ? "book.heading" : "book.controls", locale, Collections.emptyMap())
                  + "\n\n"));
      children.add(legacy(item.bookPages.get(index) + "\n\n"));
      if (index == 0) {
        children.add(
            button(
                texts.render("book.hide", locale, Collections.emptyMap()),
                "run_command",
                "/zombies book hide " + nonce,
                null));
        children.add(legacy("  "));
        children.add(
            button(
                texts.render("book.controls_button", locale, Collections.emptyMap()),
                "change_page",
                "2",
                texts.render("book.controls_hover", locale, Collections.emptyMap())));
      } else
        children.add(
            button(
                texts.render("book.back", locale, Collections.emptyMap()),
                "change_page",
                "1",
                texts.render("book.back_hover", locale, Collections.emptyMap())));
      page.add("extra", children);
      pages.add(page.toString());
    }
    this.pages = Collections.unmodifiableList(pages);
  }

  private static JsonObject button(String label, String action, String value, String hover) {
    JsonObject component = legacy(label), click = new JsonObject();
    click.addProperty("action", action);
    click.addProperty("value", value);
    component.add("clickEvent", click);
    if (hover != null) {
      JsonObject event = new JsonObject();
      event.addProperty("action", "show_text");
      event.add("value", legacy(hover));
      component.add("hoverEvent", event);
    }
    return component;
  }

  private static final String[] COLORS = {
    "black",
    "dark_blue",
    "dark_green",
    "dark_aqua",
    "dark_red",
    "dark_purple",
    "gold",
    "gray",
    "dark_gray",
    "blue",
    "green",
    "aqua",
    "red",
    "light_purple",
    "yellow",
    "white"
  };

  private static JsonObject legacy(String text) {
    JsonObject root = new JsonObject();
    root.addProperty("text", "");
    JsonArray extra = new JsonArray();
    String color = "black";
    boolean[] formats = new boolean[5];
    StringBuilder word = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\u00a7' && i + 1 < text.length()) {
        char code = Character.toLowerCase(text.charAt(i + 1));
        int colorIndex = "0123456789abcdef".indexOf(code);
        int format = "klmno".indexOf(code);
        if (colorIndex >= 0 || format >= 0 || code == 'r') {
          append(extra, word, color, formats);
          if (colorIndex >= 0 || code == 'r') {
            color = code == 'r' ? "black" : COLORS[colorIndex];
            Arrays.fill(formats, false);
          } else formats[format] = true;
          i++;
          continue;
        }
      }
      word.append(c);
    }
    append(extra, word, color, formats);
    root.add("extra", extra);
    return root;
  }

  private static void append(JsonArray extra, StringBuilder word, String color, boolean[] formats) {
    if (word.length() == 0) return;
    JsonObject part = new JsonObject();
    part.addProperty("text", word.toString());
    part.addProperty("color", color);
    String[] names = {"obfuscated", "bold", "strikethrough", "underlined", "italic"};
    for (int i = 0; i < names.length; i++) part.addProperty(names[i], formats[i]);
    extra.add(part);
    word.setLength(0);
  }
}

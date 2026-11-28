package io.github.tirededmaxer.zombies.presentation;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.util.*;
import java.util.regex.*;

/** Token insertion is separate from style parsing, so input names cannot inject color. */
public final class TextCatalog {
  public static final class Value {
    final String text;
    final boolean styled;

    private Value(String text, boolean styled) {
      this.text = Objects.requireNonNull(text);
      this.styled = styled;
    }

    public static Value plain(String s) {
      return new Value(s, false);
    }

    public static Value styled(String s) {
      return new Value(s, true);
    }
  }

  private final Map<String, Map<String, String>> templates = new HashMap<>();
  private final Set<String> styledTokens = new HashSet<>(), controlTokens = new HashSet<>();
  private static final Pattern TOKEN = Pattern.compile("%([^%]+)%");

  public TextCatalog(ProfileSnapshot p) {
    for (String doc : Arrays.asList("ui-catalog", "engineering-messages"))
      for (JsonElement e : p.document(doc).getAsJsonArray("entries")) {
        JsonObject t = e.getAsJsonObject();
        Map<String, String> loc = new HashMap<>();
        loc.put("en_us", t.get("en_us").getAsString());
        loc.put("zh_cn", t.get("zh_cn").getAsString());
        templates.put(t.get("key").getAsString(), Collections.unmodifiableMap(loc));
      }
    for (JsonElement e : p.document("text-resolvers").getAsJsonArray("resolvers")) {
      JsonObject r = e.getAsJsonObject();
      String type = r.get("type").getAsString();
      if (type.equals("trusted_style")) controlTokens.add(r.get("token").getAsString());
      if (type.equals("trusted_style")
          || type.equals("styled_player")
          || type.equals("localized_name")) styledTokens.add(r.get("token").getAsString());
    }
    if(p.prisonCrafting!=null)addPrison(p.prisonCrafting);
    if(p.prisonWarden!=null)addEntries(p.prisonWarden.feedbackEntries());
    if(p.id.equals("prison_v1"))addEntries(io.github.tirededmaxer.zombies.world.PrisonBoiler.feedbackEntries());
    if(p.id.equals("prison_v1"))addEntries(io.github.tirededmaxer.zombies.world.PrisonEscape.feedbackEntries());
    if(p.weapons.values().stream().anyMatch(w->!w.wallRefillAllowed)) {
      JsonObject row=new JsonObject();row.addProperty("key","prison.weapon.wall_refill_blocked");
      row.addProperty("en_us","&cYou cannot refill this weapon's ammo!");
      row.addProperty("zh_cn","&c这把武器无法在墙购点补充弹药！");
      JsonArray rows=new JsonArray();rows.add(row);addEntries(rows);
    }
  }

  /** The same scoped templates can be verified before the complete Prison profile is assembled. */
  public TextCatalog(PrisonCraftingContent prison) {addPrison(prison);}

  private void addPrison(PrisonCraftingContent prison) {
    addEntries(prison.feedbackEntries());
    styledTokens.add("displayName");styledTokens.add("buildableName");
  }

  private void addEntries(JsonArray entries) {
    for(JsonElement e:entries) {
      JsonObject row=e.getAsJsonObject();String key=row.get("key").getAsString();
      if(templates.containsKey(key))throw new DefinitionException(key,"duplicate Prison feedback key");
      Map<String,String> locales=new HashMap<>();
      for(String locale:Arrays.asList("en_us","zh_cn"))locales.put(locale,row.get(locale).getAsString());
      templates.put(key,Collections.unmodifiableMap(locales));
    }
  }

  public String template(String key, String locale) {
    Map<String, String> t = templates.get(key);
    if (t == null) throw new DefinitionException(key, "unknown text");
    String s = t.get(locale);
    if (s == null) throw new DefinitionException(locale, "unsupported locale");
    return s;
  }

  /** Shared by committed boss/attacker messages and profile content coverage checks. */
  public static String mobNameKey(String family) {
    return family.equals("Bombie")?"BombieName":family.equals("Inferno")?"InfernoName"
        :family.equals("The Broodmother")?"TheBroodmotherName"
        :"mob.name."+family.toLowerCase(Locale.ROOT).replace(' ','_');
  }

  public String render(String key, String locale, Map<String, Value> values) {
    String template = template(key, locale);
    Matcher matcher = TOKEN.matcher(template);
    StringBuilder out = new StringBuilder();
    int last = 0;
    String styles = "\u00a7f";
    while (matcher.find()) {
      String before = legacy(template.substring(last, matcher.start()));
      out.append(before);
      styles = activeStyles(styles + before);
      String token = matcher.group(1);
      Value value = values.get(token);
      if (value == null) throw new DefinitionException(key, "missing context %" + token + "%");
      if (value.styled && !styledTokens.contains(token))
        throw new DefinitionException(key, "style forbidden in %" + token + "%");
      String rendered = value.styled ? legacy(value.text) : plain(value.text);
      out.append(rendered);
      if (value.styled) {
        if (controlTokens.contains(token)) styles = activeStyles(styles + rendered);
        else out.append(styles);
      }
      last = matcher.end();
    }
    out.append(legacy(template.substring(last)));
    return out.toString();
  }

  private static String plain(String s) {
    return s.replaceAll("(?i)\u00a7[0-9a-fk-or]", "")
        .replace("\u00a7", "")
        .replace('\r', ' ')
        .replace('\n', ' ');
  }

  public static String legacy(String s) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if ((c == '&' || c == '\u00a7')
          && i + 1 < s.length()
          && "0123456789abcdefklmnor".indexOf(Character.toLowerCase(s.charAt(i + 1))) >= 0) {
        out.append('\u00a7').append(Character.toLowerCase(s.charAt(++i)));
      } else out.append(c);
    }
    return out.toString();
  }

  private static String activeStyles(String s) {
    String color = "\u00a7f";
    LinkedHashSet<Character> formats = new LinkedHashSet<>();
    for (int i = 0; i + 1 < s.length(); i++)
      if (s.charAt(i) == '\u00a7') {
        char c = s.charAt(++i);
        if ("0123456789abcdefr".indexOf(c) >= 0) {
          color = "\u00a7" + (c == 'r' ? 'f' : c);
          formats.clear();
        } else if ("klmno".indexOf(c) >= 0) formats.add(c);
      }
    StringBuilder out = new StringBuilder(color);
    for (char c : formats) out.append('\u00a7').append(c);
    return out.toString();
  }

  public Set<String> keys() {
    return Collections.unmodifiableSet(templates.keySet());
  }
}

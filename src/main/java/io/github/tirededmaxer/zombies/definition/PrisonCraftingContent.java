package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Unreleased Prison recipe-menu layout; recipe authority remains in PrisonBuildables. */
public final class PrisonCraftingContent {
  public static final class Button {
    public final String recipe;
    public final int slot;
    public final UiContent.Material material;
    private Button(JsonObject row) {
      recipe=JsonFields.string(row,"id","crafting/button");
      slot=JsonFields.integer(row,"slot",recipe);
      try {material=UiContent.Material.valueOf(JsonFields.string(row,"material",recipe));}
      catch(IllegalArgumentException e) {throw new DefinitionException(recipe,"Invalid crafting icon",e);}
      JsonFields.require(material!=UiContent.Material.AIR,recipe,"Empty crafting icon");
    }
  }
  public final int size, closeSlot;
  public final List<Button> buttons;
  private final JsonObject title,names,text,feedback,descriptions;

  public PrisonCraftingContent(JsonObject source,PrisonBuildableContent recipes) {
    JsonFields.require(JsonFields.integer(source,"schemaVersion","crafting")==1
        && JsonFields.string(source,"profileId","crafting").equals("prison_v1"),
        "crafting","Not a Prison crafting layout");
    size=JsonFields.integer(source,"size","crafting");closeSlot=JsonFields.integer(source,"close_slot","crafting");
    JsonFields.require(size>=9 && size<=54 && size%9==0 && closeSlot>=0 && closeSlot<size,"crafting","Invalid crafting menu size");
    title=JsonFields.object(source,"title","crafting").deepCopy();
    names=JsonFields.object(source,"names","crafting").deepCopy();
    descriptions=JsonFields.object(source,"descriptions","crafting").deepCopy();
    text=JsonFields.object(source,"text","crafting").deepCopy();localized(title,"crafting/title");
    for(String key:Arrays.asList("parts","ready","missing","crafted","close"))
      localized(JsonFields.object(text,key,"crafting/text"),key);
    Set<Integer> slots=new HashSet<>();slots.add(closeSlot);Set<String> declared=new HashSet<>();
    List<Button> list=new ArrayList<>();
    for(JsonElement row:JsonFields.array(source,"recipes","crafting")) {
      Button b=new Button(row.getAsJsonObject());PrisonBuildableContent.Recipe recipe=recipes.recipes.get(b.recipe);
      JsonFields.require(recipe!=null && !recipe.automatic && declared.add(b.recipe),b.recipe,"Invalid or repeated manual recipe");
      JsonFields.require(b.slot>=0 && b.slot<size && slots.add(b.slot),b.recipe,"Overlapping crafting menu slot");
      localized(JsonFields.object(names,recipe.id,"crafting/names"),recipe.id);
      localized(JsonFields.object(descriptions,recipe.id,"crafting/descriptions"),recipe.id);
      for(String part:recipe.parts)localized(JsonFields.object(names,part,"crafting/names"),part);
      list.add(b);
    }
    for(PrisonBuildableContent.Recipe r:recipes.recipes.values())
      JsonFields.require(r.automatic || declared.contains(r.id),r.id,"Missing manual recipe button");
    buttons=Collections.unmodifiableList(list);
    feedback=JsonFields.object(source,"feedback","crafting").deepCopy();
    JsonObject colors=JsonFields.object(feedback,"colors","crafting/feedback");
    for(PrisonBuildableContent.Recipe r:recipes.recipes.values()) {
      localized(JsonFields.object(names,r.id,"crafting/names"),r.id);
      JsonFields.require(JsonFields.string(colors,r.id,"crafting/feedback").matches("&[0-9a-f]"),r.id,"Invalid buildable color");
    }
    for(String part:recipes.parts.keySet())localized(JsonFields.object(names,part,"crafting/names"),part);
    Map<String,Set<String>> required=new LinkedHashMap<>();
    required.put("prison.part_collected",new HashSet<>(Arrays.asList("displayName","partName","collected","required")));
    for(String key:Arrays.asList("parts_complete","buildable_collected","buildable_crafted"))
      required.put("prison."+key,new HashSet<>(Arrays.asList("displayName","buildableName")));
    Set<String> found=new HashSet<>();
    for(JsonElement entry:JsonFields.array(feedback,"entries","crafting/feedback")) {
      JsonObject row=entry.getAsJsonObject();String key=JsonFields.string(row,"key","crafting/feedback");
      JsonFields.require(required.containsKey(key) && found.add(key),key,"Unknown/duplicate feedback key");
      for(String locale:Arrays.asList("en_us","zh_cn")) {
        java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("%([^%]+)%").matcher(JsonFields.string(row,locale,key));
        Set<String> tokens=new HashSet<>();while(matcher.find())tokens.add(matcher.group(1));
        JsonFields.require(tokens.equals(required.get(key)),key,"Feedback placeholder mismatch");
      }
    }
    JsonFields.require(found.equals(required.keySet()),"crafting/feedback","Missing feedback templates");
  }
  private static void localized(JsonObject row,String path) {
    for(String locale:Arrays.asList("en_US","zh_CN"))JsonFields.string(row,locale,path);
  }
  private String locale(String locale) {return locale!=null && locale.toLowerCase(Locale.ROOT).startsWith("zh")?"zh_CN":"en_US";}
  public String title(String locale) {return title.get(locale(locale)).getAsString();}
  public String name(String id,String locale) {return names.getAsJsonObject(id).get(locale(locale)).getAsString();}
  public String text(String id,String locale) {return text.getAsJsonObject(id).get(locale(locale)).getAsString();}
  public String description(String id,String locale) {return descriptions.getAsJsonObject(id).get(locale(locale)).getAsString();}
  public String buildableName(String id,String locale) {return feedback.getAsJsonObject("colors").get(id).getAsString()+name(id,locale);}
  public JsonArray feedbackEntries() {return feedback.getAsJsonArray("entries").deepCopy();}
}

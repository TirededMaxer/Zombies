package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.PrisonBuildables;
import java.util.*;

/** Projects committed pickup counts, never the team's later live count or another transaction. */
public final class PrisonBuildableFeedback {
  public static final class Message {
    public final String key;
    public final Map<String,TextCatalog.Value> context;
    private Message(String key,Map<String,TextCatalog.Value> context) {
      this.key=key;this.context=Collections.unmodifiableMap(context);
    }
  }
  public static Message message(PrisonBuildables.Event event,PrisonBuildableContent rules,
      PrisonCraftingContent ui,String locale,TextCatalog.Value actor) {
    PrisonBuildableContent.Recipe recipe=rules.recipes.get(event.recipe);
    Map<String,TextCatalog.Value> values=new HashMap<>();values.put("displayName",actor);
    values.put("buildableName",TextCatalog.Value.styled(ui.buildableName(recipe.id,locale)));
    if(event.kind.equals("recipe_unlocked"))
      return new Message(recipe.automatic?"prison.buildable_collected":"prison.buildable_crafted",values);
    if(!event.kind.equals("part_collected"))throw new IllegalArgumentException("Unknown buildable event");
    if(event.collected==event.required) {
      // The automatic completion event owns this one announcement, including the green pass.
      if(recipe.automatic)return null;
      return new Message("prison.parts_complete",values);
    }
    values.put("partName",TextCatalog.Value.plain(ui.name(event.item,locale)));
    values.put("collected",TextCatalog.Value.plain(Integer.toString(event.collected)));
    values.put("required",TextCatalog.Value.plain(Integer.toString(event.required)));
    return new Message("prison.part_collected",values);
  }
  private PrisonBuildableFeedback() {}
}

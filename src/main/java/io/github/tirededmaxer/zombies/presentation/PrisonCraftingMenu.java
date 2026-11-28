package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.PrisonBuildables;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Live team parts/recipe projection, bound to the table that opened this menu. */
public final class PrisonCraftingMenu {
  private final PrisonCraftingContent ui;
  private final PrisonBuildableContent content;
  private final PrisonBuildables progress;
  public PrisonCraftingMenu(PrisonCraftingContent ui,PrisonBuildableContent content,PrisonBuildables progress) {
    this.ui=Objects.requireNonNull(ui);this.content=Objects.requireNonNull(content);this.progress=Objects.requireNonNull(progress);
  }
  public UiRenderer.Menu render(LegacyPacketSender.Frame frame,String locale,UUID nonce,long revision,String table) {
    Checks.require(frame.match.equals(progress.matchId()),"Foreign crafting menu frame");
    Checks.require(table!=null && !table.isEmpty() && revision>=0,"Invalid crafting menu context");
    ItemView[] items=new ItemView[ui.size];Map<Integer,UiRenderer.Action> actions=new TreeMap<>();
    for(PrisonCraftingContent.Button button:ui.buttons) {
      PrisonBuildableContent.Recipe recipe=content.recipes.get(button.recipe);boolean ready=true;
      List<String> lore=new ArrayList<>();
      for(String line:ui.description(recipe.id,locale).split("\n"))lore.add("\u00a77"+line);
      lore.add("");lore.add("\u00a77"+ui.text("parts",locale));
      for(String part:recipe.parts) {
        boolean collected=progress.collected(part);ready &= collected;
        lore.add((collected?"\u00a7a[+] ":"\u00a7c[-] ")+ui.name(part,locale));
      }
      boolean crafted=progress.unlocked(recipe.id);lore.add("");
      lore.add((crafted?"\u00a7a":ready?"\u00a7e":"\u00a7c")+ui.text(crafted?"crafted":ready?"ready":"missing",locale));
      items[button.slot]=item(frame,nonce,button.slot,button.material,(crafted?"\u00a7a":"\u00a7e")+ui.name(recipe.id,locale),lore);
      actions.put(button.slot,new UiRenderer.Action("craft/"+recipe.id,null,0,0,-1));
    }
    items[ui.closeSlot]=item(frame,nonce,ui.closeSlot,UiContent.Material.BARRIER,"\u00a7c"+ui.text("close",locale),Collections.emptyList());
    actions.put(ui.closeSlot,new UiRenderer.Action("close",null,0,0,-1));
    return new UiRenderer.Menu(frame,UiContent.MenuType.CRAFTING,nonce,revision,ui.title(locale),items,actions,table);
  }
  private ItemView item(LegacyPacketSender.Frame frame,UUID nonce,int slot,UiContent.Material material,String name,List<String> lore) {
    UUID id=UUID.nameUUIDFromBytes((frame.match+"/crafting/"+nonce+"/"+slot).getBytes(StandardCharsets.UTF_8));
    return new ItemView(material,0,1,name,lore,Collections.emptyMap(),new ItemView.Identity(frame,ItemView.Kind.MENU,id),
        null,0,null,null,null,Collections.emptyList());
  }
}

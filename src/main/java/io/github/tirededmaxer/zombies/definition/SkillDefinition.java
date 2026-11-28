package io.github.tirededmaxer.zombies.definition;

import com.google.gson.JsonObject;

/** A Prison active skill, deliberately separate from a weapon or passive perk. */
public final class SkillDefinition {
  public final String id;
  public final int cooldownTicks;
  public final boolean chestReward;
  public final UiContent.Material cooldownMaterial;
  public final int cooldownData;
  private final JsonObject item;

  SkillDefinition(JsonObject source) {
    String path="prison/skills";
    id=JsonFields.string(source,"id",path);
    JsonFields.require(id.equals("heal") || id.equals("lightning_rod")
        || id.equals("deployable_turret"),path,"Unknown Prison skill");
    cooldownTicks=JsonFields.integer(source,"cooldown_ticks",path);
    chestReward=source.get("chest_reward").getAsBoolean();
    item=JsonFields.object(source,"item",path).deepCopy();
    try {
      cooldownMaterial=UiContent.Material.valueOf(JsonFields.string(source,"cooldown_material",path));
    }catch (IllegalArgumentException error){throw new DefinitionException(path,"Invalid cooldown item",error);}
    cooldownData=JsonFields.integer(source,"cooldown_data",path);
    JsonFields.require(cooldownTicks>0 && cooldownData>=0 && cooldownData<=32767
        && cooldownMaterial!=UiContent.Material.AIR,path,"Invalid skill cooldown");
  }

  public JsonObject item(){return item.deepCopy();}
}

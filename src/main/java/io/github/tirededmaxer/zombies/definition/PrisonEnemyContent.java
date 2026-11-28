package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Absolute Prison HP and explicit behavior inputs layered over independent native mob definitions. */
public final class PrisonEnemyContent {
  private final Map<String,JsonObject> families;
  public PrisonEnemyContent(JsonObject source) {
    JsonFields.require(JsonFields.integer(source,"schemaVersion","prison/enemies")==1
        && JsonFields.string(source,"profileId","prison/enemies").equals("prison_v1"),
        "prison/enemies","Not a Prison enemy definition");
    Map<String,JsonObject> result=new LinkedHashMap<>();
    for(JsonElement e:JsonFields.array(source,"families","prison/enemies")) {
      JsonObject row=e.getAsJsonObject();String name=JsonFields.string(row,"name","prison/enemies");
      JsonFields.require(!name.isEmpty() && result.put(name,row.deepCopy())==null,name,"Duplicate/empty enemy family");
      JsonObject health=JsonFields.object(row,"health_by_difficulty",name);
      for(String mode:Arrays.asList("normal","hard","rip")) {
        int previous=0;JsonArray stages=JsonFields.array(health,mode,name);
        JsonFields.require(stages.size()>0,name,"Missing difficulty HP");
        for(JsonElement stage:stages) {
          JsonObject s=stage.getAsJsonObject();int round=JsonFields.integer(s,"round",name),wave=JsonFields.integer(s,"wave",name);
          JsonFields.require(round>=1 && round<=30 && wave>=1 && wave<=5 && round*100+wave>previous
              && JsonFields.number(s,"hp",name)>0,name,"Invalid health stage");previous=round*100+wave;
        }
      }
      JsonFields.object(row,"child_attribute_deltas",name);
      JsonObject overrides=JsonFields.object(row,"combat_overrides",name);
      for(String key:overrides.keySet())JsonFields.require(Arrays.asList("traits","melee_slowness","skill","melee_enabled","on_death_explosion").contains(key),name,"Unsupported enemy override");
    }
    JsonFields.require(!result.isEmpty(),"prison/enemies","No enemy families");
    for(Map.Entry<String,JsonObject> family:result.entrySet())if(family.getValue().has("death_offspring_quotas")) {
      JsonObject quotas=JsonFields.object(family.getValue(),"death_offspring_quotas",family.getKey());int total=0;
      for(String child:quotas.keySet()) {
        int count=JsonFields.integer(quotas,child,family.getKey());
        JsonFields.require(result.containsKey(child) && count>0 && count<=96-total,family.getKey(),"Invalid death offspring quota/family");total+=count;
      }
      JsonFields.require(total>0,family.getKey(),"Empty death offspring quotas");
    }
    families=Collections.unmodifiableMap(result);
  }
  public Set<String> names() {return families.keySet();}
  public JsonObject attributes(String name,JsonObject original) {
    JsonObject result=original.deepCopy(),row=families.get(name);if(row==null)return result;
    result.add("health_by_difficulty",row.get("health_by_difficulty").deepCopy());
    result.add("child_attribute_deltas",row.get("child_attribute_deltas").deepCopy());return result;
  }
  public JsonObject combat(String name,JsonObject original) {
    JsonObject result=original.deepCopy(),row=families.get(name);if(row==null)return result;
    for(Map.Entry<String,JsonElement> e:row.getAsJsonObject("combat_overrides").entrySet()) {
      if(e.getKey().equals("traits")) {
        JsonObject traits=result.has("traits")?result.getAsJsonObject("traits"):new JsonObject();
        for(Map.Entry<String,JsonElement> t:e.getValue().getAsJsonObject().entrySet())traits.add(t.getKey(),t.getValue().deepCopy());
        result.add("traits",traits);
      } else result.add(e.getKey(),e.getValue().deepCopy());
    }
    if(row.has("death_offspring_quotas")) {
      JsonObject skill=result.has("skill") && !result.get("skill").isJsonNull()
          ?JsonFields.object(result,"skill",name):new JsonObject();
      if(!skill.has("kind"))skill.addProperty("kind","melee_only");
      JsonFields.require(!skill.has("on_death"),name,"Duplicate source death offspring configuration");
      JsonObject death=new JsonObject();death.add("mob_quotas",row.get("death_offspring_quotas").deepCopy());
      skill.add("on_death",death);result.add("skill",skill);
    }
    return result;
  }
}

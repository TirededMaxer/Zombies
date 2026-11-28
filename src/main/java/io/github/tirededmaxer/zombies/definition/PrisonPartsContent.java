package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;

/** Physical part models and alternative sites; production compilation requires complete coverage. */
public final class PrisonPartsContent {
  public enum Input { ATTACK, RIGHT_CLICK, BOTH }
  public static final class Site {
    public final String id,region;
    public final Vec3 origin,stand,selectionOffset;
    public final float yaw;
    private Site(JsonObject row) {
      id=JsonFields.string(row,"id","part/site");region=JsonFields.string(row,"region_id",id);
      origin=point(row,"origin",id);stand=point(row,"stand",id);
      selectionOffset=row.has("selection_offset")?point(row,"selection_offset",id):null;
      yaw=(float)JsonFields.number(row,"yaw",id);
      JsonFields.require(Float.isFinite(yaw),id,"Invalid part yaw");
    }
  }
  public static final class Model {
    public final String part,name,texture;
    public final UiContent.Material material;
    public final int data;
    public final List<Site> sites;
    private Model(JsonObject row,PrisonBuildableContent rules) {
      part=JsonFields.string(row,"id","part/model");name=JsonFields.string(row,"display_name",part);
      JsonFields.require(rules.parts.containsKey(part),part,"Unknown buildable part model");
      try {material=UiContent.Material.valueOf(JsonFields.string(row,"material",part));}
      catch(IllegalArgumentException bad) {throw new DefinitionException(part,"Unknown part material",bad);}
      data=JsonFields.integer(row,"data",part);
      JsonFields.require(material!=UiContent.Material.AIR && data>=0 && data<=32767,part,"Invalid part item");
      texture=row.has("texture")?JsonFields.string(row,"texture",part):null;
      JsonFields.require(texture==null || material==UiContent.Material.SKULL_ITEM && data==3 && !texture.isEmpty(),part,"Texture requires a custom head");
      List<Site> list=new ArrayList<>();Set<String> ids=new HashSet<>();
      for(JsonElement e:JsonFields.array(row,"sites",part)) {
        Site site=new Site(e.getAsJsonObject());
        JsonFields.require(ids.add(site.id) && rules.parts.get(part).regions.contains(site.region),part,"Duplicate or misplaced part site");
        list.add(site);
      }
      JsonFields.require(!list.isEmpty(),part,"No physical part sites");sites=Collections.unmodifiableList(list);
    }
  }
  public final Map<String,Model> models;
  public final double pickupReach;
  public final Input input;
  public PrisonPartsContent(JsonObject source,PrisonBuildableContent rules) {
    JsonFields.require(JsonFields.integer(source,"schemaVersion","prison/parts")==1
        && JsonFields.string(source,"profileId","prison/parts").equals("prison_v1"),"prison/parts","Not Prison part sites");
    pickupReach=JsonFields.number(source,"pickup_reach","prison/parts");
    JsonFields.require(pickupReach>0 && pickupReach<=4.5,"prison/parts","Invalid part pickup reach");
    try {input=Input.valueOf(JsonFields.string(source,"pickup_input","prison/parts"));}
    catch(IllegalArgumentException bad) {throw new DefinitionException("prison/parts","Invalid pickup input",bad);}
    Map<String,Model> list=new TreeMap<>();
    for(JsonElement e:JsonFields.array(source,"parts","prison/parts")) {
      Model model=new Model(e.getAsJsonObject(),rules);
      JsonFields.require(list.put(model.part,model)==null,model.part,"Repeated physical part model");
    }
    JsonFields.require(!list.isEmpty(),"prison/parts","No physical parts");models=Collections.unmodifiableMap(list);
  }
  public void requireComplete(PrisonBuildableContent rules) {
    JsonFields.require(models.keySet().equals(rules.parts.keySet()),"prison/parts","Incomplete physical part coverage");
  }
  private static Vec3 point(JsonObject row,String key,String path) {
    JsonArray a=JsonFields.array(row,key,path);JsonFields.require(a.size()==3,path,"Expected three site coordinates");
    double[] p=new double[3];
    for(int i=0;i<3;i++) {
      JsonObject o=new JsonObject();o.add("value",a.get(i));p[i]=JsonFields.number(o,"value",path);
    }
    return new Vec3(p[0],p[1],p[2]);
  }
}

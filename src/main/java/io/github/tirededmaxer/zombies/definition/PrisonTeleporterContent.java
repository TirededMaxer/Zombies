package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Retained pad geometry and explicitly adopted transport timing/bounds. */
public final class PrisonTeleporterContent {
  public static final class Pad {
    public final String id,region;
    public final Vec3 landing,selection;
    public final Set<BlockPos> blocks;
    public final Set<UUID> models;
    private Pad(JsonObject o) {
      id=JsonFields.string(o,"id","teleporter");region=JsonFields.string(o,"region_id",id);
      landing=point(o.get("landing"));selection=point(o.get("selection"));
      Set<BlockPos> b=new HashSet<>();for(JsonElement e:JsonFields.array(o,"click_blocks",id)) {
        Vec3 p=point(e);BlockPos at=BlockPos.floor(p);
        JsonFields.require(p.equals(new Vec3(at.x,at.y,at.z)) && b.add(at),id,"Invalid/duplicate pad block");
      }
      JsonFields.require(b.size()==9 && b.contains(BlockPos.floor(selection)),id,"Expected3x3 pad");blocks=Collections.unmodifiableSet(b);
      Set<UUID> m=new HashSet<>();for(JsonElement e:JsonFields.array(o,"model_uuids",id))
        JsonFields.require(m.add(UUID.fromString(e.getAsString())),id,"Duplicate model UUID");
      JsonFields.require(m.size()==12,id,"Expected twelve retained pad models");models=Collections.unmodifiableSet(m);
    }
  }
  public final Map<String,Pad> pads;
  public final int chargeTicks;
  public final double halfWidth,heightTolerance,reach;
  public PrisonTeleporterContent(JsonObject o) {
    String path="prison/teleporters";
    JsonFields.require(JsonFields.integer(o,"schemaVersion",path)==1 && JsonFields.string(o,"profileId",path).equals("prison_v1"),path,"Wrong teleporter profile");
    chargeTicks=JsonFields.integer(o,"charge_ticks",path);halfWidth=JsonFields.number(o,"passenger_half_width",path);
    heightTolerance=JsonFields.number(o,"passenger_height_tolerance",path);reach=JsonFields.number(o,"interaction_reach",path);
    JsonFields.require(chargeTicks>0 && halfWidth>0 && halfWidth<=1.5 && heightTolerance>=0 && heightTolerance<=.5 && reach>0 && reach<=4.5,path,"Invalid adopted teleporter bounds/timing");
    Map<String,Pad> p=new LinkedHashMap<>();Set<UUID> models=new HashSet<>();Set<BlockPos> blocks=new HashSet<>();
    for(JsonElement e:JsonFields.array(o,"pads",path)) {
      Pad pad=new Pad(e.getAsJsonObject());JsonFields.require(p.put(pad.id,pad)==null,path,"Duplicate pad");
      for(UUID id:pad.models)JsonFields.require(models.add(id),path,"Model shared by pads");
      for(BlockPos b:pad.blocks)JsonFields.require(blocks.add(b),path,"Overlapping pad blocks");
    }
    JsonFields.require(p.size()==6,path,"Expected six pads");pads=Collections.unmodifiableMap(p);
  }
  private static Vec3 point(JsonElement e) {
    JsonFields.require(e!=null && e.isJsonArray() && e.getAsJsonArray().size()==3,"teleporter","Expected3coordinates");
    JsonObject o=new JsonObject();double[] a=new double[3];for(int i=0;i<3;i++){o.add("v",e.getAsJsonArray().get(i));a[i]=JsonFields.number(o,"v","teleporter");}return new Vec3(a[0],a[1],a[2]);
  }
}

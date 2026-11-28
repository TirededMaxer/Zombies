package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.BlockPos;
import java.util.*;

/** Physical crafting-table locations belonging only to the downloaded Prison world. */
public final class PrisonWorkbenchContent {
  public static final class Table {
    public final String id, region;
    public final BlockPos position;
    private Table(JsonObject row) {
      id=JsonFields.string(row,"id","prison/workbench");
      region=JsonFields.string(row,"region_id",id);
      JsonArray at=JsonFields.array(row,"position",id);
      JsonFields.require(at.size()==3,id,"Expected three block coordinates");
      int[] p=new int[3];
      for(int i=0;i<3;i++) {
        JsonElement value=at.get(i);
        JsonFields.require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
            && Double.isFinite(value.getAsDouble()) && value.getAsDouble()==value.getAsInt(),
            id,"Integral table coordinate required");
        p[i]=value.getAsInt();
      }
      position=new BlockPos(p[0],p[1],p[2]);
    }
  }
  public final double interactionReach;
  public final Map<String,Table> tables;

  public PrisonWorkbenchContent(JsonObject source) {
    JsonFields.require(JsonFields.integer(source,"schemaVersion","prison/workbenches")==1
        && JsonFields.string(source,"profileId","prison/workbenches").equals("prison_v1"),
        "prison/workbenches","Not a Prison workbench definition");
    interactionReach=source.get("interaction_reach").getAsDouble();
    JsonFields.require(Double.isFinite(interactionReach) && interactionReach>0 && interactionReach<=4.5,
        "prison/workbenches","Invalid table interaction reach");
    Map<String,Table> result=new LinkedHashMap<>();Set<BlockPos> positions=new HashSet<>();
    for(JsonElement e:JsonFields.array(source,"tables","prison/workbenches")) {
      Table table=new Table(e.getAsJsonObject());
      JsonFields.require(result.put(table.id,table)==null && positions.add(table.position),table.id,
          "Duplicate workbench identity or position");
    }
    JsonFields.require(!result.isEmpty(),"prison/workbenches","No crafting tables");
    tables=Collections.unmodifiableMap(result);
  }
}

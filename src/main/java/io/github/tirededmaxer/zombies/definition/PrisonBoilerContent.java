package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Explicit boiler binding. Research files with unknown positions cannot activate a match. */
public final class PrisonBoilerContent {
  public final String region;
  public final BlockPos button;
  public final int buttonData,drainTicks;
  public final double electricalDamage;
  public final int electricalGrace,electricalPeriod,electricalWarningPeriod;
  public final double reach;
  public final Vec3 selection,stand;
  public final List<Vec3> blazeSites;
  public final Set<BlockPos> floodCells;
  public PrisonBoilerContent(JsonObject source) {
    String path="prison/boiler";
    JsonFields.require(JsonFields.integer(source,"schemaVersion",path)==1
        && JsonFields.string(source,"profileId",path).equals("prison_v1"),path,"Not a Prison boiler definition");
    region=JsonFields.string(source,"region_id",path);
    drainTicks=JsonFields.integer(source,"drain_ticks",path);
    reach=JsonFields.number(source,"interaction_reach",path);
    JsonFields.require(drainTicks>0 && reach>0 && reach<=4.5,path,"Invalid boiler timing/reach");
    // Older isolated fixture documents remain valid; complete candidates explicitly bind this section.
    JsonObject electricity=source.has("electrocution")?source.getAsJsonObject("electrocution"):null;
    electricalDamage=electricity==null?0:JsonFields.number(electricity,"damage",path);
    electricalGrace=electricity==null?0:JsonFields.integer(electricity,"entry_grace_ticks",path);
    electricalPeriod=electricity==null?0:JsonFields.integer(electricity,"damage_period_ticks",path);
    electricalWarningPeriod=electricity==null?0:JsonFields.integer(electricity,"warning_period_ticks",path);
    JsonFields.require(electricity==null || electricalDamage>0&&electricalGrace>=0&&electricalPeriod>0&&electricalWarningPeriod>0,path,"Invalid electrical working rules");
    button=block(source.get("button"),path);
    buttonData=JsonFields.integer(source,"button_data",path);
    JsonFields.require(buttonData>=1 && buttonData<=4,path,"Expected a wall stone-button orientation");
    selection=point(source.get("selection"),path);stand=point(source.get("stand"),path);
    JsonFields.require(BlockPos.floor(selection).equals(button),path,"Selection outside button block");
    List<Vec3> sites=new ArrayList<>();
    for(JsonElement e:JsonFields.array(source,"blaze_sites",path))sites.add(point(e,path));
    JsonFields.require(sites.size()==9 && new HashSet<>(sites).size()==9,path,"Expected nine distinct Blaze sites");
    blazeSites=Collections.unmodifiableList(sites);
    Set<BlockPos> cells=new TreeSet<>();
    for(JsonElement e:JsonFields.array(source,"flood_cells",path))
      JsonFields.require(cells.add(block(e,path)),path,"Duplicate flood cell");
    JsonFields.require(!cells.isEmpty(),path,"Missing flood cells");floodCells=Collections.unmodifiableSet(cells);
  }
  private static Vec3 point(JsonElement e,String path) {
    JsonFields.require(e!=null && e.isJsonArray() && e.getAsJsonArray().size()==3,path,"Expected three coordinates");
    JsonObject row=new JsonObject();double[] values=new double[3];
    for(int i=0;i<3;i++) {row.add("value",e.getAsJsonArray().get(i));values[i]=JsonFields.number(row,"value",path);}
    return new Vec3(values[0],values[1],values[2]);
  }
  private static BlockPos block(JsonElement e,String path) {
    Vec3 p=point(e,path);BlockPos b=BlockPos.floor(p);
    JsonFields.require(p.x==b.x && p.y==b.y && p.z==b.z && b.y>=0 && b.y<=255,path,"Expected integral block coordinates");
    return b;
  }
}

package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.core.BlockPos;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;

/** Explicit escape encounter groups and bindings; room geometry is never borrowed from another map. */
public final class PrisonEscapeContent {
  public final String region;
  public final int durationTicks,waveInterval,waveCount,wardenTick;
  public final Map<String,Integer> prices;
  public final List<String> windows;
  public final List<List<String>> groups;
  public final Vec3 wardenSite;
  public final Vec3 stand,selection;
  public final double reach;
  public final Map<BlockPos,LegacyBlockState> terminal;
  public final Set<BlockPos> sealCells;
  public final Map<String,String> visuals;
  public PrisonEscapeContent(JsonObject o) {
    String path="prison/escape";
    JsonFields.require(JsonFields.integer(o,"schemaVersion",path)==1 && JsonFields.string(o,"profileId",path).equals("prison_v1"),path,"Not a Prison escape definition");
    region=JsonFields.string(o,"region_id",path);
    durationTicks=JsonFields.integer(o,"duration_ticks",path);waveInterval=JsonFields.integer(o,"wave_interval_ticks",path);
    waveCount=JsonFields.integer(o,"wave_count",path);wardenTick=JsonFields.integer(o,"warden_tick",path);
    JsonFields.require(durationTicks>0 && waveInterval>0 && waveCount>0 && waveCount<=256
        && (long)(waveCount-1)*waveInterval<durationTicks && wardenTick>0 && wardenTick<durationTicks,path,"Invalid escape schedule");
    Map<String,Integer> costs=new LinkedHashMap<>();JsonObject raw=JsonFields.object(o,"prices",path);
    for(String mode:Arrays.asList("normal","hard","rip")) {int price=JsonFields.integer(raw,mode,path);JsonFields.require(price>0,path,"Invalid helicopter price");costs.put(mode,price);}
    prices=Collections.unmodifiableMap(costs);
    List<String> ids=new ArrayList<>();for(JsonElement e:JsonFields.array(o,"windows",path)) {JsonFields.require(e.isJsonPrimitive() && e.getAsJsonPrimitive().isString(),path,"Expected window ID");ids.add(e.getAsString());}
    JsonFields.require(ids.size()==4 && new HashSet<>(ids).size()==4,path,"Escape requires four distinct windows");windows=Collections.unmodifiableList(ids);
    List<List<String>> mixes=new ArrayList<>();
    for(JsonElement e:JsonFields.array(o,"groups",path)) {
      JsonObject counts=e.getAsJsonObject();List<String> group=new ArrayList<>();
      for(String mob:counts.keySet()) {int n=JsonFields.integer(counts,mob,path);JsonFields.require(n>0 && n<=5-group.size(),path,"Invalid escape group quota");for(int i=0;i<n;i++)group.add(mob);}
      JsonFields.require(group.size()==5,path,"Each escape window gets five enemies");mixes.add(Collections.unmodifiableList(group));
    }
    JsonFields.require(!mixes.isEmpty(),path,"Missing escape enemy groups");groups=Collections.unmodifiableList(mixes);
    Map<String,String> appearances=new LinkedHashMap<>();
    if(o.has("equipment_variants"))for(Map.Entry<String,JsonElement> entry:JsonFields.object(o,"equipment_variants",path).entrySet()) {
      JsonFields.require(mixes.stream().anyMatch(group->group.contains(entry.getKey())),path,"Escape appearance outside enemy groups");
      String visual=JsonFields.string(o.getAsJsonObject("equipment_variants"),entry.getKey(),path);
      JsonFields.require(!visual.isEmpty(),path,"Empty escape appearance ID");appearances.put(entry.getKey(),visual);
    }visuals=Collections.unmodifiableMap(appearances);
    JsonArray at=JsonFields.array(o,"warden_site",path);JsonFields.require(at.size()==3,path,"Expected Warden coordinates");
    JsonObject point=new JsonObject();double[] xyz=new double[3];for(int i=0;i<3;i++){point.add("v",at.get(i));xyz[i]=JsonFields.number(point,"v",path);}wardenSite=new Vec3(xyz[0],xyz[1],xyz[2]);
    stand=point(o.get("stand"),path);selection=point(o.get("selection"),path);
    reach=JsonFields.number(o,"interaction_reach",path);JsonFields.require(reach>0 && reach<=4.5,path,"Invalid helicopter reach");
    Map<BlockPos,LegacyBlockState> blocks=new LinkedHashMap<>();
    for(JsonElement e:JsonFields.array(o,"terminal_blocks",path)) {
      JsonObject b=e.getAsJsonObject();BlockPos p=block(b.get("position"),path);
      int id=JsonFields.integer(b,"id",path),data=JsonFields.integer(b,"data",path);
      JsonFields.require(id>0 && id<=197 && data>=0 && data<=15,path,"Invalid helicopter block");
      JsonFields.require(blocks.put(p,new LegacyBlockState(p,id,data))==null,path,"Duplicate helicopter block");
    }
    JsonFields.require(!blocks.isEmpty() && blocks.containsKey(BlockPos.floor(selection)),path,"Missing helicopter selection block");terminal=Collections.unmodifiableMap(blocks);
    Set<BlockPos> cells=new TreeSet<>();for(JsonElement e:JsonFields.array(o,"seal_cells",path))
      JsonFields.require(cells.add(block(e,path)),path,"Duplicate escape seal cell");
    JsonFields.require(!cells.isEmpty() && Collections.disjoint(cells,blocks.keySet()),path,"Missing/conflicting escape seal");sealCells=Collections.unmodifiableSet(cells);
  }
  private static Vec3 point(JsonElement e,String path) {
    JsonFields.require(e!=null && e.isJsonArray() && e.getAsJsonArray().size()==3,path,"Expected xyz");
    JsonObject row=new JsonObject();double[] v=new double[3];for(int i=0;i<3;i++){row.add("v",e.getAsJsonArray().get(i));v[i]=JsonFields.number(row,"v",path);}return new Vec3(v[0],v[1],v[2]);
  }
  private static BlockPos block(JsonElement e,String path) {
    Vec3 v=point(e,path);BlockPos p=BlockPos.floor(v);JsonFields.require(v.x==p.x && v.y==p.y && v.z==p.z && p.y>=0 && p.y<=255,path,"Expected integral block coordinates");return p;
  }
}

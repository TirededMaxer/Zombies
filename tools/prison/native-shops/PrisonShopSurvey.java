import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** Native floor/ray access only. No actual purchase, player input or source-label certification. */
public final class PrisonShopSurvey extends JavaPlugin {
  private BukkitCollisionWorld world;
  private RegionGraph regions;
  private RayQuery rays;
  private final Map<BlockPos,LegacyBlockState> original=new TreeMap<>();
  private static Vec3 vec(JsonArray a){return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());}
  private JsonObject read(String name)throws Exception{try(Reader r=Files.newBufferedReader(Paths.get(name),StandardCharsets.UTF_8)){return JsonParser.parseReader(r).getAsJsonObject();}}
  private int visible(SpatialDefinition.Interaction at,Vec3 feet) {
    int count=0;Vec3 eye=feet.add(new Vec3(0,1.62,0));
    for(BlockPos block:at.clickBlocks){Vec3 delta=block.center().subtract(eye);RayQuery.BlockHit hit=rays.firstBlock(eye,delta,Math.min(4.5,Math.sqrt(delta.lengthSquared())+.1),b->false);if(hit!=null&&at.clickBlocks.contains(hit.block))count++;}
    return count;
  }
  public void onEnable(){JsonObject report=new JsonObject();JsonArray cases=new JsonArray();try {
    org.bukkit.World actual=Bukkit.getWorlds().get(0);actual.setAutoSave(false);
    actual.setGameRuleValue("doMobSpawning","false");actual.setGameRuleValue("randomTickSpeed","0");
    for(int x=-2;x<=17;x++)for(int z=-6;z<=12;z++)actual.loadChunk(x,z,false);
    world=new BukkitCollisionWorld(actual);rays=new RayQuery(world);
    java.lang.reflect.Constructor<SpatialDefinition> ctor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);ctor.setAccessible(true);
    SpatialDefinition spatial=ctor.newInstance(read("spatial-candidate.json"));regions=new RegionGraph(spatial,world);
    for(LegacyBlockState block:spatial.sceneBlocks) {
      LegacyBlockState before=world.readBlock(block.position);if(before.id!=0)throw new IllegalStateException("Scene would overwrite source building");
      original.put(block.position,before);world.writeBlock(block);
    }
    JsonArray chestCases=new JsonArray();int chestPassed=0;
    for(SpatialDefinition.ChestSite site:spatial.chestSites.values()) {
      boolean safe=StandingSpace.safe(world,site.stand,.6,1.8),pair=true;
      Set<BlockPos> cells=new HashSet<>();for(LegacyBlockState block:site.blocks) {
        cells.add(block.position);org.bukkit.block.BlockState state=actual.getBlockAt(block.position.x,block.position.y,block.position.z).getState();
        pair&=state instanceof org.bukkit.block.Chest && ((org.bukkit.block.Chest)state).getInventory().getSize()==54;
      }
      Vec3 eye=site.stand.add(new Vec3(0,1.62,0));int visible=0;
      for(BlockPos cell:cells){RayQuery.BlockHit hit=rays.firstBlock(eye,cell.center().subtract(eye),4.5,b->false);if(hit!=null&&cells.contains(hit.block))visible++;}
      boolean region=site.region.equals(regions.regionAt(site.stand)),reach=site.stand.distanceSquared(site.center)<=9;
      boolean ok=safe&&pair&&region&&reach&&visible>0;
      JsonObject row=new JsonObject();row.addProperty("id",site.id);row.addProperty("standing_safe",safe);row.addProperty("native_double_inventory",pair);row.addProperty("region_matches",region);row.addProperty("within_radius",reach);row.addProperty("visible_half_rays",visible);row.addProperty("passed",ok);chestCases.add(row);if(ok)chestPassed++;
    }
    JsonArray floors;try(Reader r=Files.newBufferedReader(Paths.get("region-floor-samples.json"),StandardCharsets.UTF_8)){floors=JsonParser.parseReader(r).getAsJsonArray();}
    int passed=0;
    for(SpatialDefinition.Interaction at:spatial.interactions.values()) {
      JsonObject row=new JsonObject();row.addProperty("id",at.id);boolean safe=StandingSpace.safe(world,at.stand,.6,1.8);
      boolean region=at.region.equals(regions.regionAt(at.stand));boolean reach=at.stand.distanceSquared(at.block.center())<=9;int visible=visible(at,at.stand);
      boolean ok=safe&&region&&reach&&visible>0;row.addProperty("standing_safe",safe);row.addProperty("region_matches",region);row.addProperty("within_three_block_radius",reach);row.addProperty("visible_click_rays",visible);row.addProperty("passed",ok);
      if(ok)passed++;
      else {
        Vec3 best=null;double distance=Double.POSITIVE_INFINITY;
        for(JsonElement e:floors){JsonObject f=e.getAsJsonObject();if(!at.region.equals(f.get("region_id").getAsString()))continue;
          Vec3 p=vec(f.getAsJsonArray("feet"));double d=p.distanceSquared(at.stand);
          if(d<distance&&p.distanceSquared(at.block.center())<=9&&StandingSpace.safe(world,p,.6,1.8)&&visible(at,p)>0){distance=d;best=p;}}
        if(best!=null){JsonArray p=new JsonArray();p.add(best.x);p.add(best.y);p.add(best.z);row.add("suggested_stand",p);}
      }
      cases.add(row);
    }
    report.addProperty("status",passed==spatial.interactions.size()&&chestPassed==spatial.chestSites.size()?"passed":"candidate_access_failures");report.addProperty("total",spatial.interactions.size());report.addProperty("passed",passed);
    report.addProperty("chest_candidates",spatial.chestSites.size());report.addProperty("chest_candidates_passed",chestPassed);report.add("chest_cases",chestCases);report.addProperty("scene_blocks",spatial.sceneBlocks.size());
    report.addProperty("native_purchase_validated",false);report.addProperty("client_input_validated",false);report.add("cases",cases);
  }catch(Throwable failure){failure.printStackTrace();report.addProperty("status","failed");report.addProperty("error",failure.toString());}
    try {for(LegacyBlockState block:original.values())world.writeBlock(block);boolean restored=true;for(LegacyBlockState block:original.values())restored&=block.equals(world.readBlock(block.position));report.addProperty("all_scene_substrates_restored",restored);save(report);}catch(Exception failure){failure.printStackTrace();}
    Bukkit.getScheduler().runTaskLater(this,Bukkit::shutdown,1);
  }
  private void save(JsonObject report)throws Exception{Files.write(Paths.get("native-shop-result.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report).getBytes(StandardCharsets.UTF_8));}
}

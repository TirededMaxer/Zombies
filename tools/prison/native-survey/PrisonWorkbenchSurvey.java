import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Exercises production workbench guards against the downloaded world's native collision. */
final class PrisonWorkbenchSurvey {
  private static JsonObject read(String file) throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get(file),StandardCharsets.UTF_8)) {
      return new JsonParser().parse(r).getAsJsonObject();
    }
  }
  private static Vec3 point(JsonArray row) {
    return new Vec3(row.get(0).getAsDouble(),row.get(1).getAsDouble(),row.get(2).getAsDouble());
  }
  private static boolean enclosed(BukkitCollisionWorld world,BlockPos block) {
    for(int axis=0;axis<3;axis++) for(int sign:new int[]{-1,1}) {
      int[] step={0,0,0};step[axis]=sign;
      BlockPos neighbor=block.offset(step[0],step[1],step[2]);boolean covered=false;
      for(Bounds box:world.blockBoxes(neighbor)) {
        boolean face=true;
        for(int a=0;a<2;a++) for(int b=0;b<2;b++) {
          double[] p={block.x,block.y,block.z};
          p[axis]+=sign>0?1.000001:-.000001;
          p[(axis+1)%3]+=a;p[(axis+2)%3]+=b;
          if(!box.contains(new Vec3(p[0],p[1],p[2])))face=false;
        }
        if(face) {covered=true;break;}
      }
      if(!covered) return false;
    }
    return true;
  }
  static void run(JavaPlugin plugin,BukkitCollisionWorld world) throws Exception {
    java.lang.reflect.Constructor<SpatialDefinition> constructor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);
    constructor.setAccessible(true);SpatialDefinition spatial=constructor.newInstance(read("spatial-candidate.json"));
    RegionGraph graph=new RegionGraph(spatial,world);
    PrisonWorkbenchContent content=new PrisonWorkbenchContent(read("prison-workbenches.json"));
    PrisonWorkbenchAccess access=new PrisonWorkbenchAccess(content,world,graph);
    JsonArray observations=new JsonArray();int reached=0;
    for(JsonElement e:read("workbench-survey-candidates.json").getAsJsonArray("tables")) {
      JsonObject candidate=e.getAsJsonObject();String id=candidate.get("id").getAsString();
      PrisonWorkbenchContent.Table table=content.tables.get(id);
      for(String region:spatial.regions.keySet())graph.unlock(region);
      JsonObject row=new JsonObject();row.addProperty("id",id);row.addProperty("region_id",table.region);
      JsonArray rejected=new JsonArray();Vec3 selected=null;
      for(JsonElement stand:candidate.getAsJsonArray("stand_candidates")) {
        Vec3 at=point(stand.getAsJsonArray());ReasonCode reason=access.guard(at,id);
        if(reason==ReasonCode.OK) {selected=at;row.add("stand",stand);break;}
        JsonObject failure=new JsonObject();failure.add("stand",stand);failure.addProperty("reason",reason.name());rejected.add(failure);
      }
      row.addProperty("reachable",selected!=null);
      row.addProperty("fully_enclosed_by_native_neighbor_boxes",enclosed(world,table.position));
      row.add("rejected_candidates",rejected);
      if(selected!=null) {
        reached++;Set<String> before=new TreeSet<>(graph.opened());
        before.remove(table.region);graph.restore(before,graph.revision()+1);
        row.addProperty("closed_region_guard",access.guard(selected,id).name());graph.unlock(table.region);
        LegacyBlockState original=world.readBlock(table.position);
        try {
          world.writeBlock(new LegacyBlockState(table.position,1,0));
          row.addProperty("replaced_table_guard",access.guard(selected,id).name());
        } finally {world.writeBlock(original);}
        row.addProperty("restored_guard",access.guard(selected,id).name());
      }
      observations.add(row);
    }
    JsonObject result=new JsonObject();result.addProperty("status","native_workbench_observations_completed");
    result.addProperty("tables",content.tables.size());result.addProperty("reachable_tables",reached);
    result.addProperty("crafting_transactions_validated",false);result.addProperty("full_gameplay_validated",false);
    result.add("observations",observations);
    try(Writer out=Files.newBufferedWriter(Paths.get("native-workbench-result.json"),StandardCharsets.UTF_8)) {
      new GsonBuilder().setPrettyPrinting().create().toJson(result,out);
    }
    plugin.getLogger().info("WORKBENCH SURVEY COMPLETE reached="+reached+"/"+content.tables.size());
    org.bukkit.Bukkit.shutdown();
  }
}

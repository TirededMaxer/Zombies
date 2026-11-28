import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.scheduler.BukkitRunnable;

/** Actual production zombie/controller, native physics, no client or mid-route teleport. */
final class PrisonWindowMotionSurvey implements AutoCloseable {
  private final JavaPlugin plugin;
  private final BukkitCollisionWorld collision;
  private final SpatialDefinition spatial;
  private final RegionGraph graph;
  private final WorldServer world;
  private final PrisonMotionBodies bodies;
  private final List<JsonObject> cases=new ArrayList<>();
  private final JsonArray observations=new JsonArray();
  private EntityInsentient entity;
  private SpatialDefinition.Window currentWindow;

  @SuppressWarnings("unchecked")
  PrisonWindowMotionSurvey(JavaPlugin plugin,BukkitCollisionWorld collision) throws Exception {
    this.plugin=plugin;this.collision=collision;
    world=((CraftWorld)collision.bukkitWorld()).getHandle();
    collision.bukkitWorld().setTime(18000);world.spigotConfig.monsterActivationRange=0;
    world.spigotConfig.animalActivationRange=0;
    java.lang.reflect.Constructor<SpatialDefinition> spatialConstructor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);
    spatialConstructor.setAccessible(true);spatial=spatialConstructor.newInstance(read("spatial-candidate.json"));
    graph=new RegionGraph(spatial,collision);
    bodies = new PrisonMotionBodies();
    JsonArray routes = new JsonArray();
    if (Files.exists(Paths.get("window-motion-cases.json"))) {
      routes = read("window-motion-cases.json").getAsJsonArray("routes");
      if (routes.size() == 0) throw new IllegalArgumentException("Empty window routes");
    } else {
      for (SpatialDefinition.Window window : spatial.windows.values()) {
        JsonObject route = new JsonObject();
        route.addProperty("source_window", window.id);
        route.addProperty("window", window.id);
        routes.add(route);
      }
    }
    for (JsonElement element : routes) {
      JsonObject route = element.getAsJsonObject();
      String source = route.get("source_window").getAsString();
      String outlet = route.get("window").getAsString();
      if (!spatial.windows.containsKey(source) || !spatial.windows.containsKey(outlet))
        throw new IllegalArgumentException("Unknown window route");
      for (JsonObject body : bodies.cases) {
        JsonObject row = new JsonParser().parse(body.toString()).getAsJsonObject();
        row.addProperty("source_window", source);
        row.addProperty("window", outlet);
        cases.add(row);
      }
    }
  }

  private JsonObject read(String path) throws IOException {
    try(Reader in=Files.newBufferedReader(Paths.get(path),StandardCharsets.UTF_8)) {
      return new JsonParser().parse(in).getAsJsonObject();
    }
  }

  private Vec3 point(JsonArray row) {return new Vec3(row.get(0).getAsDouble(),row.get(1).getAsDouble(),row.get(2).getAsDouble());}
  private JsonArray vector(Vec3 p) {
    JsonArray a=new JsonArray();a.add(new JsonPrimitive(p.x));a.add(new JsonPrimitive(p.y));a.add(new JsonPrimitive(p.z));return a;
  }

  void start() {
    new BukkitRunnable() {
      int index,elapsed;JsonArray trace;Vec3 destination;boolean crossing;
      public void run() {
        try {
          if(index>=cases.size()) {cancel();finish();return;}
          JsonObject test=cases.get(index);
          if(entity==null) {
            currentWindow=spatial.windows.get(test.get("window").getAsString());
            for(LegacyBlockState b:currentWindow.boards)if(!collision.readBlock(b.position).equals(b))
              throw new IllegalStateException("Changed board before motion test "+currentWindow.id);
            for(LegacyBlockState b:currentWindow.boards)
              collision.writeBlock(new LegacyBlockState(b.position,0,0));
            entity=bodies.create(world,test);
            entity.goalSelector=new PathfinderGoalSelector(world.methodProfiler);
            entity.targetSelector=new PathfinderGoalSelector(world.methodProfiler);
            entity.persistent=true;entity.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(.25);
            entity.getAttributeInstance(GenericAttributes.FOLLOW_RANGE).setValue(64);
            destination=currentWindow.landing;crossing=false;
            SpatialDefinition.Window source = spatial.windows.get(test.get("source_window").getAsString());
            Vec3 from=source.spawn;entity.setPositionRotation(from.x,from.y,from.z,source.yaw,source.pitch);entity.onGround=true;
            if(!world.addEntity(entity,CreatureSpawnEvent.SpawnReason.CUSTOM))
              throw new IllegalStateException("Native registration rejected");
            elapsed=0;trace=new JsonArray();
          }
          Vec3 feet=new Vec3(entity.locX,entity.locY,entity.locZ);
          if(elapsed%5==0)trace.add(vector(feet));
          boolean reached=crossing && Math.pow(feet.x-destination.x,2)+Math.pow(feet.z-destination.z,2)<=.64
              && Math.abs(feet.y-destination.y)<=.6
              && currentWindow.region.equals(graph.regionAt(feet))
              && StandingSpace.safe(collision,feet,entity.width,entity.length);
          if(reached || entity.dead || elapsed>=300) {
            JsonObject result=new JsonParser().parse(test.toString()).getAsJsonObject();
            result.addProperty("reached_with_native_motion",reached);result.addProperty("ticks",elapsed);
            result.addProperty("native_width",entity.width);result.addProperty("native_height",entity.length);
            result.add("landing",vector(destination));result.addProperty("reached_approach",crossing);
            result.add("final_feet",vector(feet));result.addProperty("final_region",graph.regionAt(feet));result.add("trace",trace);
            observations.add(result);plugin.getLogger().info("WINDOW MOTION "+(index+1)+"/"+cases.size()+" "+currentWindow.id+" reached="+reached+" ticks="+elapsed);
            restore();index++;return;
          }
          Vec3 approach=currentWindow.approach;
          if(!crossing && Math.pow(feet.x-approach.x,2)+Math.pow(feet.z-approach.z,2)<=1
              && Math.abs(feet.y-approach.y)<=.6) crossing=true;
          if(crossing) NativeMobPlatform.steerWindowExit(entity,destination);
          else if(elapsed%10==0) {
            PathEntity path=entity.getNavigation().a(approach.x,Math.ceil(approach.y),approach.z);
            if(path!=null)entity.getNavigation().a(path,1);
          }
          elapsed++;
        } catch(Throwable failure) {
          cancel();failure.printStackTrace();
          try {Files.write(Paths.get("native-survey-failed.txt"),Collections.singleton(failure.toString()),StandardCharsets.UTF_8);}catch(IOException ignored){}
          close();org.bukkit.Bukkit.shutdown();
        }
      }
    }.runTaskTimer(plugin,1,1);
  }

  private void restore() {
    if(entity!=null) {entity.getBukkitEntity().remove();entity=null;}
    if(currentWindow!=null) {
      for(LegacyBlockState b:currentWindow.boards)collision.writeBlock(b);
      for(LegacyBlockState b:currentWindow.boards)if(!collision.readBlock(b.position).equals(b))
        throw new IllegalStateException("Window restoration failed "+currentWindow.id);
      currentWindow=null;
    }
  }

  private void finish() throws IOException {
    JsonObject report=new JsonObject();report.addProperty("status","native_window_motion_observations_completed");
    report.addProperty("cases",observations.size());report.addProperty("teleports_after_spawn",0);
    report.addProperty("controller","Production NativeMobPlatform body subclasses, native tick movement, probe speed .25; body fixtures recorded per case");
    report.addProperty("boards_removed_before_motion",true);report.addProperty("breaking_and_repairs_validated",false);
    report.addProperty("full_gameplay_validated",false);report.add("observations",observations);
    try(Writer out=Files.newBufferedWriter(Paths.get("native-window-motion-result.json"),StandardCharsets.UTF_8)) {
      new GsonBuilder().setPrettyPrinting().create().toJson(report,out);
    }
    close();plugin.getLogger().info("WINDOW MOTION COMPLETE cases="+observations.size());org.bukkit.Bukkit.shutdown();
  }

  public void close() {restore();bodies.close();}
}

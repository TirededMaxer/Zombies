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
final class PrisonGateMotionSurvey implements AutoCloseable {
  private final JavaPlugin plugin;
  private final BukkitCollisionWorld collision;
  private final SpatialDefinition spatial;
  private final RegionGraph graph;
  private final WorldServer world;
  private final PrisonMotionBodies bodies;
  private final List<JsonObject> cases=new ArrayList<>();
  private final JsonArray observations=new JsonArray();
  private EntityInsentient entity;
  private SpatialDefinition.Door currentDoor;

  @SuppressWarnings("unchecked")
  PrisonGateMotionSurvey(JavaPlugin plugin,BukkitCollisionWorld collision) throws Exception {
    this.plugin=plugin;this.collision=collision;
    world=((CraftWorld)collision.bukkitWorld()).getHandle();
    collision.bukkitWorld().setTime(18000);world.spigotConfig.monsterActivationRange=0;
    world.spigotConfig.animalActivationRange=0;
    java.lang.reflect.Constructor<SpatialDefinition> spatialConstructor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);
    spatialConstructor.setAccessible(true);spatial=spatialConstructor.newInstance(read("spatial-candidate.json"));
    graph=new RegionGraph(spatial,collision);
    bodies = new PrisonMotionBodies();
    for(JsonElement gate:read("gate-motion-cases.json").getAsJsonArray("doors")) {
      JsonObject d=gate.getAsJsonObject();
      for(JsonElement query:d.getAsJsonArray("native_zombie_path_queries")) {
        JsonObject row=query.getAsJsonObject();
        if(!row.get("declared_direction_allowed").getAsBoolean())continue;
        for (JsonObject body : bodies.cases) {
          JsonObject copy = new JsonParser().parse(row.toString()).getAsJsonObject();
          copy.add("door", d.get("id"));
          copy.add("entity_type_1_8", body.get("entity_type_1_8"));
          copy.add("baby", body.get("baby"));
          cases.add(copy);
        }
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
      int index,elapsed;JsonArray trace;Vec3 destination;
      public void run() {
        try {
          if(index>=cases.size()) {cancel();finish();return;}
          JsonObject test=cases.get(index);
          if(entity==null) {
            currentDoor=spatial.doors.get(test.get("door").getAsString());
            for(LegacyBlockState b:currentDoor.closed)if(!collision.readBlock(b.position).equals(b))
              throw new IllegalStateException("Changed gate before motion test "+currentDoor.id);
            for(LegacyBlockState b:currentDoor.opened)collision.writeBlock(b);
            entity=bodies.create(world,test);
            entity.goalSelector=new PathfinderGoalSelector(world.methodProfiler);
            entity.targetSelector=new PathfinderGoalSelector(world.methodProfiler);
            entity.persistent=true;entity.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(.25);
            entity.getAttributeInstance(GenericAttributes.FOLLOW_RANGE).setValue(64);
            destination=DoorNavigation.target(currentDoor,test.get("to_region").getAsString(),
                new SafePositionQuery(spatial,graph,collision),entity.width,entity.length);
            if(destination==null)destination=point(test.getAsJsonArray("to"));
            Vec3 from=point(test.getAsJsonArray("from"));entity.setPosition(from.x,from.y,from.z);entity.onGround=true;
            if(!world.addEntity(entity,CreatureSpawnEvent.SpawnReason.CUSTOM))
              throw new IllegalStateException("Native registration rejected");
            elapsed=0;trace=new JsonArray();
          }
          Vec3 feet=new Vec3(entity.locX,entity.locY,entity.locZ);
          if(elapsed%5==0)trace.add(vector(feet));
          boolean reached=feet.distanceSquared(destination)<=1.44
              && test.get("to_region").getAsString().equals(graph.regionAt(feet))
              && StandingSpace.safe(collision,feet,entity.width,entity.length);
          if(reached || entity.dead || elapsed>=200) {
            JsonObject result=new JsonParser().parse(test.toString()).getAsJsonObject();
            result.addProperty("reached_with_native_motion",reached);result.addProperty("ticks",elapsed);
            result.addProperty("native_width",entity.width);result.addProperty("native_height",entity.length);
            result.add("effective_navigation_target",vector(destination));
            result.add("final_feet",vector(feet));result.addProperty("final_region",graph.regionAt(feet));result.add("trace",trace);
            observations.add(result);plugin.getLogger().info("GATE MOTION "+(index+1)+"/"+cases.size()+" "+currentDoor.id+" "+test.get("from_region")+" reached="+reached+" ticks="+elapsed);
            restore();index++;return;
          }
          if(elapsed%10==0) {
            if(!NativeMobPlatform.navigateDoorDrop(entity,currentDoor,test.get("to_region").getAsString(),
                collision,new SafePositionQuery(spatial,graph,collision))) {
              PathEntity path=entity.getNavigation().a(destination.x,Math.ceil(destination.y),destination.z);
              if(path!=null)entity.getNavigation().a(path,1);
            }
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
    if(currentDoor!=null) {
      for(LegacyBlockState b:currentDoor.closed)collision.writeBlock(b);
      for(LegacyBlockState b:currentDoor.closed)if(!collision.readBlock(b.position).equals(b))
        throw new IllegalStateException("Gate restoration failed "+currentDoor.id);
      currentDoor=null;
    }
  }

  private void finish() throws IOException {
    JsonObject report=new JsonObject();report.addProperty("status","native_gate_motion_observations_completed");
    report.addProperty("cases",observations.size());report.addProperty("teleports_after_spawn",0);
    report.addProperty("controller","Production NativeMobPlatform body subclasses, native tick movement, probe speed .25; body fixtures recorded per case");
    report.addProperty("full_gameplay_validated",false);report.add("observations",observations);
    try(Writer out=Files.newBufferedWriter(Paths.get("native-gate-motion-result.json"),StandardCharsets.UTF_8)) {
      new GsonBuilder().setPrettyPrinting().create().toJson(report,out);
    }
    close();plugin.getLogger().info("GATE MOTION COMPLETE cases="+observations.size());org.bukkit.Bukkit.shutdown();
  }

  public void close() {restore();bodies.close();}
}

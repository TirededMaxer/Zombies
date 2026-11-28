import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;

/** Disposable map-only survey. Never installed in the production server. */
public final class PrisonMapSurvey extends JavaPlugin {
  private World world;
  private BufferedWriter floors, blocks;
  private int floorCount, tallCount, blockCount;
  private long started;
  private PrisonGateMotionSurvey motion;
  private PrisonWindowMotionSurvey windowMotion;

  public void onEnable() {
    try {
      world = Bukkit.getWorlds().get(0);
      world.setAutoSave(false);
      world.setGameRuleValue("doMobSpawning", "false");
      world.setGameRuleValue("doDaylightCycle", "false");
      world.setGameRuleValue("doFireTick", "false");
      world.setGameRuleValue("randomTickSpeed", "0");
      world.setGameRuleValue("mobGriefing", "false");
      world.setTime(6000);
      for (int x=-2;x<=11;x++) for (int z=-5;z<=9;z++)
        if (!world.loadChunk(x,z,false)) throw new IllegalStateException("Missing saved chunk "+x+","+z);
      final BukkitCollisionWorld nativeWorld = new BukkitCollisionWorld(world);
      if (Files.exists(Paths.get("window-repair.enabled"))) {
        PrisonWindowRepairSurvey.start(this, nativeWorld); return;
      }
      if (Files.exists(Paths.get("prison-parts-fixture.json"))) {
        PrisonPartsSurvey.run(this,nativeWorld);return;
      }
      if (Files.exists(Paths.get("prison-workbenches.json"))) {
        PrisonWorkbenchSurvey.run(this,nativeWorld);return;
      }
      if (Files.exists(Paths.get("window-motion.enabled"))) {
        windowMotion=new PrisonWindowMotionSurvey(this,nativeWorld);windowMotion.start();return;
      }
      if (Files.exists(Paths.get("gate-motion-cases.json"))) {
        motion=new PrisonGateMotionSurvey(this,nativeWorld);motion.start();return;
      }
      if (Files.exists(Paths.get("spatial-candidate.json"))) {
        scanScene(nativeWorld);
        return;
      }
      if (Files.exists(Paths.get("window-candidates.json"))) {
        scanWindows(nativeWorld);
        return;
      }
      // One x-column per tick keeps the server watchdog responsive. Each column
      // gets its own exact native shape cache; no guessed full-cube fallback.
      floors = Files.newBufferedWriter(Paths.get("native-floor.csv"),StandardCharsets.UTF_8);
      blocks = Files.newBufferedWriter(Paths.get("native-blocks.csv"),StandardCharsets.UTF_8);
      floors.write("x,y,z,tall_safe\n"); blocks.write("x,y,z,id,data\n");
      started=System.currentTimeMillis();
      new BukkitRunnable() {
        int x=-13;
        public void run() {
          try {
            CollisionWorld column = cached(nativeWorld);
            for (int z=-54;z<=130;z++) {
              Set<Double> tops=new TreeSet<>();
              for (int y=58;y<=109;y++) {
                LegacyBlockState state=nativeWorld.readBlock(new BlockPos(x,y,z));
                if (state.id==0) continue;
                blocks.write(x+","+y+","+z+","+state.id+","+state.data+"\n"); blockCount++;
                for (Bounds box:column.blockBoxes(state.position))
                  if (box.max.y>=59 && box.max.y<=108) tops.add(box.max.y);
              }
              for (double y:tops) {
                Vec3 feet=new Vec3(x+.5,y,z+.5);
                if (!StandingSpace.safe(column,feet,.6,1.8)) continue;
                boolean tall=StandingSpace.safe(column,feet,.7,2.4);
                floors.write(x+","+y+","+z+","+tall+"\n"); floorCount++;
                if (tall) tallCount++;
              }
            }
            if ((x+13)%30==0) getLogger().info("SURVEY x="+x+" floors="+floorCount);
            if (++x>167) {
              floors.close(); blocks.close(); cancel();
              int armor=0;
              for (org.bukkit.entity.Entity entity:world.getEntities())
                if (entity instanceof org.bukkit.entity.ArmorStand) armor++;
              String report="{\"status\":\"native_map_survey_passed\",\"server\":\""+Bukkit.getVersion()+
                  "\",\"player_width\":0.6,\"player_height\":1.8,\"tall_width\":0.7,\"tall_height\":2.4,"+
                  "\"floors\":"+floorCount+",\"tall_floors\":"+tallCount+",\"nonair_blocks_y58_plus\":"+
                  blockCount+",\"loaded_armor_stands\":"+armor+",\"elapsed_ms\":"+
                  (System.currentTimeMillis()-started)+",\"client_launched\":false,\"gameplay_validated\":false}";
              Files.write(Paths.get("native-survey-result.json"),Collections.singleton(report),StandardCharsets.UTF_8);
              getLogger().info("SURVEY COMPLETE "+report);
              Bukkit.shutdown();
            }
          } catch (Throwable failure) { cancel(); fail(failure); }
        }
      }.runTaskTimer(this,1,1);
    } catch (Throwable failure) { fail(failure); }
  }

  private CollisionWorld cached(final BukkitCollisionWorld delegate) {
    final Map<BlockPos,List<Bounds>> shapes=new HashMap<>();
    final Map<BlockPos,Boolean> hazards=new HashMap<>();
    return new CollisionWorld() {
      public boolean chunkLoaded(int x,int z) { return delegate.chunkLoaded(x,z); }
      public List<Bounds> blockBoxes(BlockPos p) {
        List<Bounds> found=shapes.get(p);
        if (found==null) { found=delegate.blockBoxes(p);shapes.put(p,found); }
        return found;
      }
      public boolean hazardous(BlockPos p) {
        Boolean found=hazards.get(p);
        if (found==null) { found=delegate.hazardous(p);hazards.put(p,found); }
        return found;
      }
      public LegacyBlockState readBlock(BlockPos p) { return delegate.readBlock(p); }
      public void writeBlock(LegacyBlockState state) { throw new UnsupportedOperationException("read-only survey"); }
    };
  }

  private List<Vec3> floorsNear(CollisionWorld collision,double x,double z,int bottom) {
    Set<Double> tops=new TreeSet<>();
    for(int bx=(int)Math.floor(x-.35);bx<=(int)Math.floor(x+.35);bx++)
      for(int bz=(int)Math.floor(z-.35);bz<=(int)Math.floor(z+.35);bz++)
        for(int y=bottom-5;y<bottom;y++)
          for(Bounds b:collision.blockBoxes(new BlockPos(bx,y,bz)))
            if(b.max.y>=bottom-4 && b.max.y<=bottom-.5)tops.add(b.max.y);
    List<Vec3> result=new ArrayList<>();
    for(double y:tops) {
      Vec3 feet=new Vec3(x,y,z);
      if(StandingSpace.safe(collision,feet,.6,1.8))result.add(feet);
    }
    return result;
  }

  private JsonArray vec(Vec3 p) {
    JsonArray a=new JsonArray();a.add(new JsonPrimitive(p.x));a.add(new JsonPrimitive(p.y));a.add(new JsonPrimitive(p.z));return a;
  }

  private boolean clearCrossing(CollisionWorld collision,Vec3 a,Vec3 b,double y,double width,double height) {
    for(int step=0;step<=60;step++) {
      double u=step/60d;
      if(!StandingSpace.clearBody(collision,new Vec3(a.x*(1-u)+b.x*u,y,a.z*(1-u)+b.z*u),width,height))return false;
    }
    return true;
  }

  private void scanWindows(final BukkitCollisionWorld nativeWorld) throws Exception {
    final JsonArray windows;
    try(Reader in=Files.newBufferedReader(Paths.get("window-candidates.json"),StandardCharsets.UTF_8)) {
      windows=new JsonParser().parse(in).getAsJsonObject().getAsJsonArray("windows");
    }
    final JsonArray results=new JsonArray();
    new BukkitRunnable() {
      int index;
      public void run() {
        try {
          JsonObject window=windows.get(index).getAsJsonObject();
          List<LegacyBlockState> originals=new ArrayList<>();
          for(JsonElement entry:window.getAsJsonArray("board_blocks")) {
            JsonObject b=entry.getAsJsonObject();JsonArray p=b.getAsJsonArray("position");
            LegacyBlockState original=nativeWorld.readBlock(new BlockPos(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt()));
            if(original.id!=b.get("id").getAsInt() || original.data!=b.get("data").getAsInt())
              throw new IllegalStateException("Window input mismatch: "+window.get("id"));
            originals.add(original);
          }
          JsonObject output=new JsonObject();output.add("id",window.get("id"));
          JsonArray pairs=new JsonArray();
          try {
            for(LegacyBlockState b:originals)nativeWorld.writeBlock(new LegacyBlockState(b.position,0,0));
            CollisionWorld collision=cached(nativeWorld);
            JsonArray center=window.getAsJsonArray("center");
            int axis=window.get("normal_axis").getAsInt();int bottom=window.getAsJsonArray("lo").get(1).getAsInt();
            double x=center.get(0).getAsDouble(),z=center.get(2).getAsDouble();
            // Centered crossings use exact multipart native collision on both sides.
            for(double distance:new double[]{1.5,2.5}) {
              double ax=x-(axis==0?distance:0),az=z-(axis==2?distance:0);
              double bx=x+(axis==0?distance:0),bz=z+(axis==2?distance:0);
              for(Vec3 a:floorsNear(collision,ax,az,bottom))for(Vec3 b:floorsNear(collision,bx,bz,bottom)) {
                double y=Math.max(bottom-.5,Math.max(a.y,b.y));
                JsonObject pair=new JsonObject();pair.add("negative_side",vec(a));pair.add("positive_side",vec(b));
                pair.addProperty("crossing_y",y);
                pair.addProperty("player_crossing_clear",clearCrossing(collision,a,b,y,.6,1.8));
                pair.addProperty("adult_crossing_clear",clearCrossing(collision,a,b,y,.6,1.95));
                pair.addProperty("tall_crossing_clear",clearCrossing(collision,a,b,y,.7,2.4));
                for(double[] body:new double[][]{{.6,1.8},{.6,1.95},{.7,2.4}}) {
                  double half=.5+body[0]/2+.001;
                  Vec3 throatA=new Vec3(x-(axis==0?half:0),y,z-(axis==2?half:0));
                  Vec3 throatB=new Vec3(x+(axis==0?half:0),y,z+(axis==2?half:0));
                  String kind=body[1]==1.8?"player":body[1]==1.95?"adult":"tall";
                  pair.addProperty(kind+"_throat_clear",clearCrossing(collision,throatA,throatB,y,body[0],body[1]));
                }
                pair.addProperty("negative_tall_safe",StandingSpace.safe(collision,a,.7,2.4));
                pair.addProperty("positive_tall_safe",StandingSpace.safe(collision,b,.7,2.4));
                pairs.add(pair);
              }
            }
          } finally {
            for(LegacyBlockState b:originals)nativeWorld.writeBlock(b);
            for(LegacyBlockState b:originals)if(!nativeWorld.readBlock(b.position).equals(b))
              throw new IllegalStateException("Window restoration mismatch: "+b.position);
          }
          output.add("supported_side_pairs",pairs);output.addProperty("original_boards_restored",true);results.add(output);
          if(++index>=windows.size()) {
            cancel();JsonObject report=new JsonObject();report.addProperty("status","native_window_geometry_survey_passed");
            report.addProperty("window_count",results.size());report.addProperty("physics_movement_tested",false);
            report.add("windows",results);
            try(Writer out=Files.newBufferedWriter(Paths.get("native-window-result.json"),StandardCharsets.UTF_8)) {
              new GsonBuilder().setPrettyPrinting().create().toJson(report,out);
            }
            getLogger().info("WINDOW SURVEY COMPLETE windows="+results.size());Bukkit.shutdown();
          }
        } catch(Throwable failure) { cancel();fail(failure); }
      }
    }.runTaskTimer(this,1,1);
  }

  private JsonObject jsonFile(String filename) throws IOException {
    try(Reader reader=Files.newBufferedReader(Paths.get(filename),StandardCharsets.UTF_8)) {
      return new JsonParser().parse(reader).getAsJsonObject();
    }
  }

  private Vec3 point(JsonArray row) {
    return new Vec3(row.get(0).getAsDouble(),row.get(1).getAsDouble(),row.get(2).getAsDouble());
  }

  private void scanScene(final BukkitCollisionWorld nativeWorld) throws Exception {
    final JsonObject source=jsonFile("spatial-candidate.json");
    java.lang.reflect.Constructor<SpatialDefinition> constructor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);
    constructor.setAccessible(true);
    final SpatialDefinition spatial=constructor.newInstance(source);
    final RegionGraph graph=new RegionGraph(spatial,nativeWorld);
    final JsonArray samples;
    try(Reader reader=Files.newBufferedReader(Paths.get("region-floor-samples.json"),StandardCharsets.UTF_8)) {
      samples=new JsonParser().parse(reader).getAsJsonArray();
    }
    final JsonArray failures=new JsonArray();
    final JsonArray windowResults=new JsonArray();
    final JsonArray doorResults=new JsonArray();
    new BukkitRunnable() {
      int index;
      public void run() {
        try {
          CollisionWorld collision=cached(nativeWorld);
          int stop=Math.min(index+256,samples.size());
          for(;index<stop;index++) {
            JsonObject row=samples.get(index).getAsJsonObject();Vec3 at=point(row.getAsJsonArray("feet"));
            String actual=graph.regionAt(at),expected=row.get("region_id").getAsString();
            if(!expected.equals(actual) || !StandingSpace.safe(collision,at,.6,1.8)) {
              JsonObject failure=new JsonObject();failure.addProperty("expected",expected);
              failure.addProperty("actual",actual);failure.add("feet",vec(at));failures.add(failure);
            }
          }
          if(index<samples.size())return;
          cancel();
          for(SpatialDefinition.Window w:spatial.windows.values()) {
            JsonObject row=new JsonObject();row.addProperty("id",w.id);
            row.addProperty("spawn_safe",StandingSpace.safe(nativeWorld,w.spawn,.6,1.95));
            row.addProperty("approach_safe",StandingSpace.safe(nativeWorld,w.approach,.6,1.95));
            row.addProperty("landing_safe",StandingSpace.safe(nativeWorld,w.landing,.6,1.95));
            row.addProperty("landing_region",graph.regionAt(w.landing));row.addProperty("expected_region",w.region);
            windowResults.add(row);
          }
          for(SpatialDefinition.Door d:spatial.doors.values()) {
            for(LegacyBlockState block:d.closed)if(!nativeWorld.readBlock(block.position).equals(block))
              throw new IllegalStateException("Door closed-state mismatch "+d.id+" "+block.position);
            int minY=d.closed.stream().mapToInt(b->b.position.y).min().getAsInt();
            JsonObject row=new JsonObject();row.addProperty("id",d.id);
            JsonArray centers=new JsonArray();
            JsonArray paths=new JsonArray();
            try {
              for(LegacyBlockState block:d.opened)nativeWorld.writeBlock(block);
              for(Vec3 at:floorsNear(nativeWorld,d.anchor.x,d.anchor.z,minY+1)) {
                JsonObject observation=new JsonObject();observation.add("feet",vec(at));
                observation.addProperty("adult_safe",StandingSpace.safe(nativeWorld,at,.6,1.95));
                observation.addProperty("tall_safe",StandingSpace.safe(nativeWorld,at,.7,2.4));
                observation.addProperty("region",graph.regionAt(at));centers.add(observation);
              }
              List<Vec3> endpoints=new ArrayList<>();
              for(String region:d.regions) {
                Vec3 best=null;double distance=Double.MAX_VALUE;
                for(JsonElement e:samples) {
                  JsonObject sample=e.getAsJsonObject();
                  if(!sample.get("region_id").getAsString().equals(region))continue;
                  Vec3 at=point(sample.getAsJsonArray("feet"));double candidate=at.distanceSquared(d.anchor);
                  if(candidate<distance && StandingSpace.safe(nativeWorld,at,.6,1.95)) {best=at;distance=candidate;}
                }
                if(best==null)throw new IllegalStateException("No native door endpoint "+d.id+" "+region);
                endpoints.add(best);
              }
              for(int direction=0;direction<2;direction++) {
                Vec3 from=endpoints.get(direction),to=endpoints.get(1-direction);
                net.minecraft.server.v1_8_R3.EntityZombie zombie=new net.minecraft.server.v1_8_R3.EntityZombie(
                    ((org.bukkit.craftbukkit.v1_8_R3.CraftWorld)world).getHandle());
                zombie.setPosition(from.x,from.y,from.z);zombie.onGround=true;
                zombie.getAttributeInstance(net.minecraft.server.v1_8_R3.GenericAttributes.FOLLOW_RANGE).setValue(64);
                net.minecraft.server.v1_8_R3.PathEntity path=zombie.getNavigation().a(to.x,to.y,to.z);
                JsonObject observation=new JsonObject();observation.addProperty("from_region",d.regions.get(direction));
                observation.addProperty("to_region",d.regions.get(1-direction));observation.add("from",vec(from));observation.add("to",vec(to));
                observation.addProperty("declared_direction_allowed",d.oneWayFrom==null||d.oneWayFrom.equals(d.regions.get(direction)));
                observation.addProperty("path_nodes",path==null?0:path.d());
                if(path!=null && path.d()>0) {
                  net.minecraft.server.v1_8_R3.Vec3D end=path.a(zombie,path.d()-1);
                  Vec3 last=new Vec3(end.a,end.b,end.c);observation.add("end",vec(last));
                  observation.addProperty("reaches_target",last.distanceSquared(to)<=2.25);
                } else observation.addProperty("reaches_target",false);
                paths.add(observation);
              }
            } finally {
              for(LegacyBlockState block:d.closed)nativeWorld.writeBlock(block);
              for(LegacyBlockState block:d.closed)if(!nativeWorld.readBlock(block.position).equals(block))
                throw new IllegalStateException("Door restoration mismatch "+d.id);
            }
            row.add("open_center_surfaces",centers);row.add("native_zombie_path_queries",paths);
            row.addProperty("all_closed_blocks_restored",true);doorResults.add(row);
          }
          JsonArray padResults=new JsonArray();
          for(JsonElement e:jsonFile("map-teleporter-survey.json").getAsJsonArray("pads")) {
            JsonObject pad=e.getAsJsonObject();Vec3 feet=point(pad.getAsJsonArray("center_landing"));
            JsonObject row=new JsonObject();row.add("id",pad.get("id"));row.addProperty("safe",StandingSpace.safe(nativeWorld,feet,.6,1.8));
            row.addProperty("expected_region",pad.get("region_id").getAsString());row.addProperty("actual_region",graph.regionAt(feet));padResults.add(row);
          }
          JsonArray interactionResults=new JsonArray();
          net.minecraft.server.v1_8_R3.WorldServer handle=((org.bukkit.craftbukkit.v1_8_R3.CraftWorld)world).getHandle();
          for(SpatialDefinition.Interaction at:spatial.interactions.values()) {
            JsonObject row=new JsonObject();row.addProperty("id",at.id);
            row.addProperty("stand_safe",StandingSpace.safe(nativeWorld,at.stand,.6,1.8));
            row.addProperty("expected_region",at.region);row.addProperty("actual_region",graph.regionAt(at.stand));
            JsonArray rays=new JsonArray();
            for(BlockPos click:new TreeSet<BlockPos>(at.clickBlocks)) {
              Vec3 target=click.center();Vec3 eye=at.stand.add(new Vec3(0,1.62,0));
              Vec3 delta=target.subtract(eye);Vec3 end=eye.add(delta.scale(4.5/Math.sqrt(delta.distanceSquared(new Vec3(0,0,0)))));
              net.minecraft.server.v1_8_R3.MovingObjectPosition hit=handle.rayTrace(
                  new net.minecraft.server.v1_8_R3.Vec3D(at.stand.x,at.stand.y+1.62,at.stand.z),
                  new net.minecraft.server.v1_8_R3.Vec3D(end.x,end.y,end.z),false,false,false);
              JsonObject ray=new JsonObject();ray.add("aimed_block",vec(target));
              if(hit!=null && hit.a()!=null) {
                net.minecraft.server.v1_8_R3.BlockPosition b=hit.a();
                BlockPos selected=new BlockPos(b.getX(),b.getY(),b.getZ());
                ray.add("selected_block",vec(selected.center()));
                ray.addProperty("selected_machine",at.clickBlocks.contains(selected));
              } else ray.addProperty("selected_machine",false);
              rays.add(ray);
            }
            row.add("native_selection_rays",rays);interactionResults.add(row);
          }
          JsonObject result=new JsonObject();result.addProperty("status","native_spatial_observations_completed");
          result.addProperty("region_floor_samples",samples.size());result.add("region_failures",failures);
          result.add("interactions",interactionResults);result.add("windows",windowResults);result.add("doors",doorResults);result.add("teleporters",padResults);
          result.addProperty("full_gameplay_validated",false);
          try(Writer out=Files.newBufferedWriter(Paths.get("native-scene-result.json"),StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(result,out);
          }
          getLogger().info("SCENE SURVEY COMPLETE samples="+samples.size()+" regionFailures="+failures.size());Bukkit.shutdown();
        } catch(Throwable failure) { cancel();fail(failure); }
      }
    }.runTaskTimer(this,1,1);
  }

  private void fail(Throwable failure) {
    failure.printStackTrace();
    try { Files.write(Paths.get("native-survey-failed.txt"),Collections.singleton(failure.toString()),StandardCharsets.UTF_8); }
    catch (IOException ignored) {}
    Bukkit.shutdown();
  }

  public void onDisable() {if(motion!=null)motion.close();if(windowMotion!=null)windowMotion.close();}
}

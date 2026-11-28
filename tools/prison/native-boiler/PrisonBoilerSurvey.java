import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Narrow native switch/candidate geometry proof. No client or complete arena is claimed. */
public final class PrisonBoilerSurvey extends JavaPlugin implements Listener {
  private World world;
  private BukkitCollisionWorld collision;
  private PrisonFlood flood;
  private PrisonBoilerContent content;
  private final Properties result=new Properties();
  private final Map<BlockPos,LegacyBlockState> original=new TreeMap<>();
  private JsonObject read(String path) throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get(path),StandardCharsets.UTF_8)) {return JsonParser.parseReader(r).getAsJsonObject();}
  }
  @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
  public void flow(BlockFromToEvent event) {if(event.getBlock().getWorld()==world)event.setCancelled(true);}
  public void onEnable() {
    try {
      world=Bukkit.getWorlds().get(0);world.setAutoSave(false);world.setGameRuleValue("doMobSpawning","false");
      world.setGameRuleValue("doFireTick","false");world.setGameRuleValue("randomTickSpeed","0");
      // RegionGraph scans adjacent support faces; all saved chunks are explicitly loaded first.
      for(int x=-2;x<=17;x++)for(int z=-6;z<=12;z++)world.loadChunk(x,z,false);
      collision=new BukkitCollisionWorld(world);content=new PrisonBoilerContent(read("boiler-candidate.json"));
      java.lang.reflect.Constructor<SpatialDefinition> ctor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);ctor.setAccessible(true);
      RegionGraph regions=new RegionGraph(ctor.newInstance(read("spatial-candidate.json")),collision);
      PrisonBoilerAccess access=new PrisonBoilerAccess(content,collision,regions);
      require(access.guard(content.stand)==ReasonCode.NOT_ACCESSIBLE,"Closed boiler room accepted");
      regions.unlock(content.region);
      ReasonCode allowed=access.guard(content.stand);require(allowed==ReasonCode.OK,"Candidate button inaccessible: "+allowed);
      result.setProperty("closed_room_rejected","true");result.setProperty("eye_reach_and_native_ray_passed","true");
      require(content.region.equals(regions.regionAt(content.stand)),"Wrong candidate approach region");
      for(Vec3 at:content.blazeSites)require(content.region.equals(regions.regionAt(at)) && StandingSpace.safe(collision,at,.6,1.8),"Unsafe Blaze site "+at);
      result.setProperty("native_safe_blaze_sites",Integer.toString(content.blazeSites.size()));
      LegacyBlockState button=collision.readBlock(content.button);
      try {
        collision.writeBlock(new LegacyBlockState(content.button,77,content.buttonData|8));
        require(access.guard(content.stand)==ReasonCode.OK,"Pressed button refused");
        collision.writeBlock(new LegacyBlockState(content.button,1,0));
        require(access.guard(content.stand)==ReasonCode.INVALID_TARGET,"Replaced button accepted");
      }finally {collision.writeBlock(button);}
      result.setProperty("pressed_button_and_replacement_guard_passed","true");
      BlockPos obstruction=new BlockPos(68,64,9);LegacyBlockState before=collision.readBlock(obstruction);
      try {
        collision.writeBlock(new LegacyBlockState(obstruction,1,0));
        require(access.guard(content.stand)==ReasonCode.NOT_ACCESSIBLE,"Through-wall click accepted");
      }finally {collision.writeBlock(before);}
      result.setProperty("intervening_native_block_rejected","true");
      for(BlockPos p:content.floodCells) {
        require("the_deep".equals(regions.regionAt(p.center())),"Water outside Deep");
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++) {
          BlockPos at=p.offset(x,y,z);original.put(at,collision.readBlock(at));
        }
      }
      original.put(content.button,button);original.put(obstruction,before);
      flood=new PrisonFlood(collision,content.floodCells);Bukkit.getPluginManager().registerEvents(this,this);flood.install();
      Bukkit.getScheduler().runTaskLater(this,this::finish,content.drainTicks);
    }catch(Throwable failure) {failed(failure);}
  }
  private void finish() {
    try {
      for(BlockPos p:flood.cells())require(collision.readBlock(p).equals(new LegacyBlockState(p,9,0)),"Unstable water");
      flood.drain();for(Map.Entry<BlockPos,LegacyBlockState> row:original.entrySet())require(collision.readBlock(row.getKey()).equals(row.getValue()),"Changed native building");
      result.setProperty("candidate_flood_cells",Integer.toString(flood.cells().size()));result.setProperty("native_stable_ticks",Integer.toString(content.drainTicks));
      result.setProperty("all_original_states_restored","true");result.setProperty("status","native_boiler_candidate_access_passed");
      result.setProperty("native_complete_arena_or_player_validated","false");result.setProperty("original_switch_and_spawn_sites_certified","false");
      try(Writer out=Files.newBufferedWriter(Paths.get("native-boiler-result.properties"),StandardCharsets.UTF_8)) {result.store(out,"Native candidate boiler access only");}
      getLogger().info("BOILER SURVEY COMPLETE candidate button and nine safe sites; original coordinates unconfirmed");Bukkit.shutdown();
    }catch(Throwable failure) {failed(failure);}
  }
  private static void require(boolean value,String message) {if(!value)throw new IllegalStateException(message);}
  private void failed(Throwable failure) {
    try {Files.write(Paths.get("native-boiler-failed.txt"),failure.toString().getBytes(StandardCharsets.UTF_8));}catch(IOException ignored) {}
    failure.printStackTrace();Bukkit.shutdown();
  }
}

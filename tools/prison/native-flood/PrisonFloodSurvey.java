import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Disposable water mutation/flow-policy probe; no complete arena or electrical damage is installed. */
public final class PrisonFloodSurvey extends JavaPlugin implements Listener {
  private World world;
  private BukkitCollisionWorld collision;
  private PrisonFlood flood;
  private final Map<BlockPos,LegacyBlockState> original=new TreeMap<>();
  private final Properties report=new Properties();
  private int flows;
  @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
  public void flow(BlockFromToEvent event) {
    // Explicit mirror of WorldProtectionListener's managed-world fluid cancellation.
    if(event.getBlock().getWorld()==world) {event.setCancelled(true);flows++;}
  }
  public void onEnable() {
    try {
      world=Bukkit.getWorlds().get(0);world.setAutoSave(false);world.setGameRuleValue("doMobSpawning","false");
      world.setGameRuleValue("doFireTick","false");world.setGameRuleValue("randomTickSpeed","0");
      List<BlockPos> cells=new ArrayList<>();for(String line:Files.readAllLines(Paths.get("flood-cells.csv"),StandardCharsets.UTF_8)) {
        String[] p=line.split(",");cells.add(new BlockPos(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2])));
      }
      for(BlockPos p:cells)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
        if(!world.loadChunk(Math.floorDiv(p.x,16)+x,Math.floorDiv(p.z,16)+z,false))throw new IllegalStateException("Missing saved neighbor chunk");
      collision=new BukkitCollisionWorld(world);flood=new PrisonFlood(collision,cells);
      for(BlockPos p:cells)for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++) {
        BlockPos at=p.offset(x,y,z);original.put(at,collision.readBlock(at));
      }
      Bukkit.getPluginManager().registerEvents(this,this);flood.install();
      report.setProperty("candidate_cells",Integer.toString(cells.size()));report.setProperty("all_initial_cells_air","true");
      report.setProperty("native_hazard_projection",Boolean.toString(cells.stream().allMatch(collision::hazardous)));
      Bukkit.getScheduler().runTaskLater(this,()->finish(),300);
    }catch(Throwable failure) {failed(failure);}
  }
  private void finish() {
    try {
      boolean wet=true,neighbors=true;
      for(Map.Entry<BlockPos,LegacyBlockState> row:original.entrySet()) {
        if(flood.cells().contains(row.getKey()))wet&=collision.readBlock(row.getKey()).equals(new LegacyBlockState(row.getKey(),9,0));
        else neighbors&=collision.readBlock(row.getKey()).equals(row.getValue());
      }
      report.setProperty("stable_native_ticks","300");report.setProperty("all_cells_stable",Boolean.toString(wet));report.setProperty("outside_cells_unchanged",Boolean.toString(neighbors));
      report.setProperty("flow_events_blocked",Integer.toString(flows));report.setProperty("flow_guard_scope","explicit_mirror_of_managed_world_policy");
      flood.drain();boolean restored=true;
      for(Map.Entry<BlockPos,LegacyBlockState> row:original.entrySet())restored&=collision.readBlock(row.getKey()).equals(row.getValue());
      report.setProperty("original_states_restored",Boolean.toString(restored));report.setProperty("native_player_or_damage_validated","false");
      report.setProperty("original_flood_shape_certified","false");
      if(!wet || !neighbors || !restored)throw new IllegalStateException("Native flood conservation failed");
      report.setProperty("status","native_flood_candidate_mutation_passed");
      try(Writer out=Files.newBufferedWriter(Paths.get("native-flood-result.properties"),StandardCharsets.UTF_8)) {report.store(out,"Disposable Prison flood survey");}
      getLogger().info("FLOOD SURVEY COMPLETE cells="+flood.cells().size()+" blocked_flows="+flows);Bukkit.shutdown();
    }catch(Throwable failure) {failed(failure);}
  }
  private void failed(Throwable failure) {
    try {Files.write(Paths.get("native-flood-failed.txt"),failure.toString().getBytes(StandardCharsets.UTF_8));}catch(IOException ignored) {}
    failure.printStackTrace();Bukkit.shutdown();
  }
}

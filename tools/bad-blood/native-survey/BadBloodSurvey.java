import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import net.minecraft.server.v1_8_R3.EntityWither;
import net.minecraft.server.v1_8_R3.GenericAttributes;

/** Run only in the disposable loopback survey world. Never installed in the main server. */
public class BadBloodSurvey extends JavaPlugin {
  private ProfileSnapshot profile;
  private BukkitCollisionWorld collision;
  private org.bukkit.World world;
  private EntityWither wither;
  private NativeMobTypeAliases aliases;
  public static final class StillWither extends EntityWither {
    public StillWither(net.minecraft.server.v1_8_R3.World w) { super(w); }
    public void t_() {}
  }
  public void onEnable() {
    profile=new DefinitionCompiler(DefinitionSource.classpath(getClassLoader()))
        .compile("profiles/bad_blood_v1/profile-manifest.json");
    world=Bukkit.getWorlds().get(0);
    for(int x=-5;x<=3;x++) for(int z=-5;z<=4;z++) world.loadChunk(x,z,false);
    collision=new BukkitCollisionWorld(world);
    for(LegacyBlockState b:profile.spatial.sceneBlocks)collision.writeBlock(b);
    aliases=new NativeMobTypeAliases(Collections.singletonMap(StillWither.class,EntityWither.class));
    getLogger().info("Disposable native survey ready");
  }
  public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
    try {
      if(command.getName().equals("bbscan")) scan();
      else if(command.getName().equals("bbnativewither")) {
        if(wither!=null)world.getEntities().stream().filter(e -> e.getEntityId()==wither.getId()).forEach(org.bukkit.entity.Entity::remove);
        wither=new StillWither(((CraftWorld)world).getHandle());
        wither.getAttributeInstance(GenericAttributes.maxHealth).setValue(300);
        wither.setHealth(args.length>0?Float.parseFloat(args[0]):300);
        MobSpawnRule.Site site=profile.mobs.get("Wither").spawn.sites.get(0);
        wither.setPositionRotation(site.feet.x,site.feet.y,site.feet.z,site.yaw,site.pitch);
        boolean added=((CraftWorld)world).getHandle().addEntity(wither,org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        if(!added || !wither.valid)throw new IllegalStateException("Native Wither registration rejected");
      }
      sender.sendMessage("Survey complete");
    } catch(Exception e) { e.printStackTrace();sender.sendMessage(e.toString()); }
    return true;
  }
  public void onDisable() { if(wither!=null)wither.getBukkitEntity().remove();if(aliases!=null)aliases.close(); }
  private void scan() throws Exception {
    RegionGraph regions=new RegionGraph(profile.spatial,collision);
    for(String id:profile.spatial.regions.keySet())regions.unlock(id);
    SafePositionQuery safe=new SafePositionQuery(profile.spatial,regions,collision);
    List<String> lines=new ArrayList<>();
    lines.add("window,region,spawnSafe,approachClear,landingSafe,landingRegion,spawn,approach,landing");
    for(SpatialDefinition.Window w:profile.spatial.windows.values())
      lines.add(w.id+","+w.region+","+StandingSpace.safe(collision,w.spawn,.6,1.8)+","+
          StandingSpace.clearBody(collision,w.approach,.6,1.8)+","+StandingSpace.safe(collision,w.landing,.6,1.8)+","+
          regions.regionAt(w.landing)+",\""+w.spawn+"\",\""+w.approach+"\",\""+w.landing+"\"");
    Files.write(Paths.get("native-windows.csv"),lines,StandardCharsets.UTF_8);
    lines=new ArrayList<>();
    lines.add("id,declaredRegion,actualRegion,standingSafe,resolved");
    for(SpatialDefinition.Interaction i:profile.spatial.interactions.values())
      lines.add(i.id+","+i.region+","+regions.regionAt(i.stand)+","+StandingSpace.safe(collision,i.stand,.6,1.8)+",\""+
          safe.find(i.stand,.6,1.8,Collections.singleton(i.region),Collections.emptyList(),0).orElse(null)+"\"");
    Files.write(Paths.get("native-interactions.csv"),lines,StandardCharsets.UTF_8);
    lines=new ArrayList<>();
    lines.add("x,y,z");
    // The native shape's top face includes carpets, slabs, stairs and beds.
    for(int x=-58;x<=29;x++)for(int z=-54;z<=48;z++)for(int y=65;y<=78;y++) {
      Set<Double> heights=new TreeSet<>();
      for(Bounds b:collision.blockBoxes(new BlockPos(x,y,z)))if(b.max.y>=66 && b.max.y<=79) heights.add(b.max.y);
      for(double height:heights) {
        Vec3 feet=new Vec3(x+.5,height,z+.5);
        if(StandingSpace.safe(collision,feet,.6,1.8))lines.add(x+","+height+","+z);
      }
    }
    Files.write(Paths.get("native-floor.csv"),lines,StandardCharsets.UTF_8);
  }
}

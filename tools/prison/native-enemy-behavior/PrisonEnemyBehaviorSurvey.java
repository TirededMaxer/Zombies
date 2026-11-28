import io.github.tirededmaxer.zombies.definition.MobAppearance;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Native body flag/effect/head persistence only, not a player/client or complete enemy arena. */
public final class PrisonEnemyBehaviorSurvey extends JavaPlugin {
  private EntitySkeleton skeleton;
  private final Properties result=new Properties();
  private int ticks;
  private void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
  public void onEnable() {
    try {
      org.bukkit.World world=Bukkit.getWorlds().get(0);world.setAutoSave(false);world.setTime(18000);
      world.setGameRuleValue("doDaylightCycle","false");world.setGameRuleValue("doMobSpawning","false");
      world.loadChunk(4,0,false);WorldServer nativeWorld=((CraftWorld)world).getHandle();
      JsonObject source;
      try(Reader r=Files.newBufferedReader(Paths.get("mob-visuals-candidate.json"),StandardCharsets.UTF_8)) {
        source=JsonParser.parseReader(r).getAsJsonObject();
      }
      JsonObject model=null;for(JsonElement row:source.getAsJsonArray("variants"))if(row.getAsJsonObject().get("id").getAsString().equals("prison_shady_skeleton_base"))model=row.getAsJsonObject();
      require(model!=null && model.getAsJsonObject("equipment").size()==0,"Missing actual unarmored Shady model");
      java.lang.reflect.Constructor<MobAppearance.Item> ctor=MobAppearance.Item.class.getDeclaredConstructor(JsonObject.class,String.class,Map.class);ctor.setAccessible(true);
      MobAppearance.Item head=ctor.newInstance(model.getAsJsonObject("head"),"native-shady-head",Collections.emptyMap());
      skeleton=new EntitySkeleton(nativeWorld);skeleton.setPosition(64.5,71,.5);skeleton.persistent=true;
      skeleton.setEquipment(4,NativeMobEquipment.stack(head));
      require(nativeWorld.addEntity(skeleton,CreatureSpawnEvent.SpawnReason.CUSTOM),"Native skeleton spawn cancelled");
      NativeMobPlatform.setBodyInvisible(skeleton,true);
      new BukkitRunnable(){public void run(){try {
        ticks++;boolean expected=ticks<=20 || ticks>40;
        require(!skeleton.dead,"Native skeleton removed");
        require(skeleton.isInvisible()==expected,"Body flag changed at native tick"+ticks);
        require(skeleton.hasEffect(MobEffectList.INVISIBILITY)==expected,"Potion state changed at native tick"+ticks);
        ItemStack actual=skeleton.getEquipment(4);require(actual!=null && Item.getId(actual.getItem())==397 && actual.getData()==0,"Visible helmet payload lost");
        if(ticks==20)NativeMobPlatform.setBodyInvisible(skeleton,false);
        if(ticks==40)NativeMobPlatform.setBodyInvisible(skeleton,true);
        if(ticks==60){cancel();finish();}
      }catch(Throwable failure){cancel();failed(failure);}}}.runTaskTimer(this,1,1);
    }catch(Throwable failure){failed(failure);}
  }
  private void finish() throws Exception {
    result.setProperty("status","passed");result.setProperty("native_ticks",Integer.toString(ticks));
    result.setProperty("hide_reveal_hide_effect_and_flag_persisted","true");result.setProperty("candidate_head_id_data_preserved","397:0");
    result.setProperty("native_complete_arena_validated","false");result.setProperty("client_render_validated","false");
    cleanup();save();Bukkit.shutdown();
  }
  private void cleanup(){if(skeleton!=null){skeleton.getBukkitEntity().remove();require(skeleton.dead,"Skeleton cleanup failed");}result.setProperty("spawned_entity_removed","true");}
  private void save() throws Exception {try(OutputStream out=Files.newOutputStream(Paths.get("enemy-behavior-result.properties"))){result.store(out,"Prison native body visibility candidate");}}
  private void failed(Throwable failure){failure.printStackTrace();try{cleanup();result.setProperty("status","failed");result.setProperty("error",failure.toString());save();}catch(Throwable ignored){ignored.printStackTrace();}Bukkit.shutdown();}
}

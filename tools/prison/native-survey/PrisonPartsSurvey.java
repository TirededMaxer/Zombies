import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.bukkit.entity.ArmorStand;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftEntity;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.*;
import org.bukkit.event.entity.CreatureSpawnEvent;
import net.minecraft.server.v1_8_R3.NBTTagCompound;

/** Provisional placements: native models and actual collection transactions. */
final class PrisonPartsSurvey {
  /** Mirrors the managed-world spawn boundary; no full arena/profile is installed by this probe. */
  private static final class SpawnGuard implements Listener {
    final org.bukkit.World world;boolean allowed;int blocked,permitted;
    SpawnGuard(org.bukkit.World world) {this.world=world;}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void creature(CreatureSpawnEvent event) {
      if(event.getLocation().getWorld()!=world || !(event.getEntity() instanceof ArmorStand))return;
      if(!allowed) {blocked++;event.setCancelled(true);} else permitted++;
    }
    ArmorStand spawn(org.bukkit.Location at) {
      boolean previous=allowed;allowed=true;
      try {return (ArmorStand)world.spawnEntity(at,org.bukkit.entity.EntityType.ARMOR_STAND);}
      finally {allowed=previous;}
    }
  }
  private static JsonObject read(String file) throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get(file),StandardCharsets.UTF_8)) {return new JsonParser().parse(r).getAsJsonObject();}
  }
  static void run(JavaPlugin plugin,BukkitCollisionWorld world) throws Exception {
    java.lang.reflect.Constructor<SpatialDefinition> ctor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);
    ctor.setAccessible(true);SpatialDefinition spatial=ctor.newInstance(read("spatial-candidate.json"));
    RegionGraph graph=new RegionGraph(spatial,world);
    PrisonBuildableContent rules=new PrisonBuildableContent(read("prison-buildables.json"));
    PrisonPartsContent parts=new PrisonPartsContent(read("prison-parts-fixture.json"),rules);
    PrisonWorkbenchAccess tables=new PrisonWorkbenchAccess(new PrisonWorkbenchContent(read("prison-workbenches.json")),world,graph);
    // The old profile supplies PlayerRules only; its coordinates/weapons/waves are not used as Prison facts.
    ProfileSnapshot processProfile=new DefinitionCompiler(path->Files.newInputStream(Paths.get("process-fixture-profile").resolve(path))).compile();
    PlayerRules playerRules=new PlayerRules(processProfile);
    PlayerSession actor=new PlayerSession(new UUID(10,1),parts.models.get("green_key_pass").sites.get(0).stand,playerRules,0);
    PlayerSession teammate=new PlayerSession(new UUID(10,2),actor.feet(),playerRules,0);
    LifeStateMachine life=new LifeStateMachine((name,a,b)->{});life.add(actor);life.add(teammate);
    int originalModels=world.bukkitWorld().getEntitiesByClass(ArmorStand.class).size();
    UUID match=new UUID(20,1);JsonObject report=new JsonObject();BukkitPrisonParts scene=null;
    SpawnGuard spawnGuard=new SpawnGuard(world.bukkitWorld());org.bukkit.Bukkit.getPluginManager().registerEvents(spawnGuard,plugin);
    try {
      BukkitPrisonParts rejected=new BukkitPrisonParts(match,parts,rules,life,new TransactionService(),world,graph,tables,
          at->(ArmorStand)world.bukkitWorld().spawnEntity(at,org.bukkit.entity.EntityType.ARMOR_STAND),13);
      try {rejected.start();throw new IllegalStateException("Unscoped part unexpectedly registered");}
      catch(IllegalArgumentException expected) {
        report.addProperty("unscoped_spawn_rejected",expected.getMessage().contains("Native part registration rejected"));
      } finally {rejected.close();}
      report.addProperty("no_model_after_rejected_spawn",world.bukkitWorld().getEntitiesByClass(ArmorStand.class).size()==originalModels);
      scene=new BukkitPrisonParts(match,parts,rules,life,new TransactionService(),world,graph,tables,spawnGuard::spawn,13);
      PrisonBuildables progress=scene.progress();
      report.addProperty("before_start_guard",progress.collect(UUID.randomUUID(),actor,"green_key_pass",true).reason.name());
      scene.start();report.addProperty("models_after_start",scene.liveModels());JsonArray models=new JsonArray();
      for(String id:parts.models.keySet()) {
        ArmorStand stand=scene.model(id);NBTTagCompound tag=new NBTTagCompound();((CraftEntity)stand).getHandle().e(tag);
        JsonObject row=new JsonObject();row.addProperty("part",id);row.addProperty("native_entity_id",stand.getEntityId());
        row.addProperty("mapped_part",scene.part(stand.getEntityId()));row.addProperty("native_item_id",stand.getItemInHand().getTypeId());
        row.addProperty("invisible",!stand.isVisible());row.addProperty("small",stand.isSmall());row.addProperty("no_gravity",!stand.hasGravity());
        row.addProperty("invulnerable",tag.getBoolean("Invulnerable"));row.addProperty("disabled_slots",tag.getInt("DisabledSlots"));models.add(row);
      }
      report.add("native_models",models);
      actor.move(new Vec3(76.5,71,.5));report.addProperty("far_guard",progress.collect(UUID.randomUUID(),actor,"green_key_pass",true).reason.name());
      actor.move(scene.selected("green_key_pass").stand);
      BlockPos obstacle=new BlockPos(55,72,-6);LegacyBlockState original=world.readBlock(obstacle);
      try {
        world.writeBlock(new LegacyBlockState(obstacle,1,0));
        report.addProperty("blocked_guard",progress.collect(UUID.randomUUID(),actor,"green_key_pass",true).reason.name());
      } finally {world.writeBlock(original);}
      int oldGreen=scene.model("green_key_pass").getEntityId();UUID receipt=UUID.randomUUID();
      TransactionService.Receipt green=progress.collect(receipt,actor,"green_key_pass",true);
      report.addProperty("green_receipt",green.reason.name());report.addProperty("green_unlocked",progress.unlocked("green_key_pass"));
      report.addProperty("same_receipt_reused",green==progress.collect(receipt,actor,"green_key_pass",true));
      report.addProperty("removed_id_retired",scene.part(oldGreen)==null);report.addProperty("models_after_green",scene.liveModels());
      actor.move(scene.selected("faded_yellow_key_pass").stand);
      report.addProperty("closed_region_guard",progress.collect(UUID.randomUUID(),actor,"faded_yellow_key_pass",true).reason.name());
      graph.unlock("corridors");final BukkitPrisonParts current=scene;
      PrisonBuildables failing=new PrisonBuildables(match,rules,life,new TransactionService(),new PrisonBuildables.Port() {
        public ReasonCode collect(PlayerSession p,PrisonBuildableContent.Part part) {return current.collect(p,part);}
        public ReasonCode craft(PlayerSession p,PrisonBuildableContent.Recipe recipe) {return current.craft(p,recipe);}
        public void removePart(String id) {current.removePart(id);throw new IllegalStateException("Injected fault after native removal");}
        public void restorePart(String id) {current.restorePart(id);}
      },tables);
      int oldWhite=scene.model("faded_yellow_key_pass").getEntityId();
      report.addProperty("partial_remove_rollback",failing.collect(UUID.randomUUID(),actor,"faded_yellow_key_pass",true).reason.name());
      report.addProperty("wallet_after_rollback",actor.wallet.balance());
      report.addProperty("restored_native_model",scene.model("faded_yellow_key_pass")!=null && scene.part(oldWhite)==null);
      report.addProperty("models_after_rollback",scene.liveModels());
      report.addProperty("white_receipt",progress.collect(UUID.randomUUID(),actor,"faded_yellow_key_pass",true).reason.name());
      report.addProperty("actor_gold",actor.wallet.balance());report.addProperty("teammate_gold",teammate.wallet.balance());
      report.addProperty("models_after_both",scene.liveModels());
      JsonArray sites=new JsonArray();
      JsonObject candidateDefinition=read("prison-parts-candidate.json");
      JsonObject invalid=read("prison-part-site-candidates.json").getAsJsonArray("sites").get(0).getAsJsonObject().deepCopy();
      JsonArray invalidOffset=new JsonArray();invalidOffset.add(1);invalidOffset.add(.2);invalidOffset.add(0);invalid.add("selection_offset",invalidOffset);
      JsonObject invalidDefinition=candidateDefinition.deepCopy();
      for(JsonElement model:invalidDefinition.getAsJsonArray("parts"))
        for(JsonElement point:model.getAsJsonObject().getAsJsonArray("sites"))
          if(point.getAsJsonObject().get("id").getAsString().equals(invalid.get("id").getAsString()))
            point.getAsJsonObject().add("selection_offset",invalidOffset);
      BukkitPrisonParts badPoint=new BukkitPrisonParts(UUID.randomUUID(),singleSite(invalidDefinition,invalid,rules),rules,life,new TransactionService(),world,graph,tables,spawnGuard::spawn,13);
      try {badPoint.start();throw new IllegalStateException("Selection outside body unexpectedly accepted");}
      catch(IllegalArgumentException expected) {report.addProperty("outside_body_selection_rejected",expected.getMessage().contains("selection outside native body"));}
      finally {badPoint.close();}
      report.addProperty("no_model_after_invalid_selection",world.bukkitWorld().getEntitiesByClass(ArmorStand.class).size()==originalModels+1);
      for(JsonElement element:read("prison-part-site-candidates.json").getAsJsonArray("sites")) {
        JsonObject site=element.getAsJsonObject();String id=site.get("part_id").getAsString();
        JsonObject row=new JsonObject();row.addProperty("site",site.get("id").getAsString());
        row.addProperty("support_matches",matches(world,site.getAsJsonObject("support_block")));
        boolean neighbors=true;for(JsonElement block:site.getAsJsonArray("neighbor_landmarks"))
          neighbors &= matches(world,block.getAsJsonObject());
        row.addProperty("neighbor_landmarks_match",neighbors);
        RegionGraph siteGraph=new RegionGraph(spatial,world);
        PrisonPartsContent one=singleSite(candidateDefinition,site,rules);
        BukkitPrisonParts sample=new BukkitPrisonParts(UUID.randomUUID(),one,rules,life,new TransactionService(),world,siteGraph,tables,spawnGuard::spawn,13);
        try {
          sample.start();actor.move(sample.selected(id).stand);
          ArmorStand display=sample.model(id);net.minecraft.server.v1_8_R3.Entity nativeEntity=((CraftEntity)display).getHandle();
          row.addProperty("native_item_id",display.getItemInHand().getTypeId());
          row.addProperty("native_item_data",display.getItemInHand().getDurability());
          NBTTagCompound itemTag=org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack.asNMSCopy(display.getItemInHand()).getTag();
          if(itemTag!=null && itemTag.hasKey("SkullOwner"))
            row.addProperty("native_texture",itemTag.getCompound("SkullOwner").getCompound("Properties")
                .getList("textures",10).get(0).getString("Value"));
          row.addProperty("whole_native_body_clear",StandingSpace.clearBody(world,sample.selected(id).origin,nativeEntity.width,nativeEntity.length));
          net.minecraft.server.v1_8_R3.AxisAlignedBB box=nativeEntity.getBoundingBox();
          Vec3 eye=actor.feet().add(new Vec3(0,1.62,0));
          Vec3 selection=sample.selected(id).selectionOffset==null
              ?new Vec3((box.a+box.d)/2,(box.b+box.e)/2,(box.c+box.f)/2)
              :sample.selected(id).origin.add(sample.selected(id).selectionOffset);
          Vec3 sight=selection.subtract(eye);
          io.github.tirededmaxer.zombies.combat.RayQuery.BlockHit obstruction=
              new io.github.tirededmaxer.zombies.combat.RayQuery(world).firstBlock(eye,sight,Math.sqrt(sight.lengthSquared()),p->false);
          if(obstruction!=null) {
            JsonObject hit=new JsonObject();
            hit.addProperty("x",obstruction.block.x);hit.addProperty("y",obstruction.block.y);hit.addProperty("z",obstruction.block.z);
            hit.addProperty("block_id",world.readBlock(obstruction.block).id);
            hit.addProperty("distance",obstruction.distance);
            hit.addProperty("min_y",obstruction.shape.min.y);hit.addProperty("max_y",obstruction.shape.max.y);
            row.add("selection_obstruction",hit);
          }
          row.addProperty("native_center_ray_clear",new io.github.tirededmaxer.zombies.combat.RayQuery(world).clear(eye,new Vec3((box.a+box.d)/2,(box.b+box.e)/2,(box.c+box.f)/2)));
          row.addProperty("initially_open",siteGraph.isOpen(sample.selected(id).region));
          row.addProperty("closed_region_guard",sample.collect(actor,rules.parts.get(id)).name());
          siteGraph.unlock(sample.selected(id).region);
          row.addProperty("open_region_guard",sample.collect(actor,rules.parts.get(id)).name());
          row.addProperty("still_uncollected",!sample.progress().collected(id));
        } finally {sample.close();}
        sites.add(row);
      }
      report.add("source_indicated_sites",sites);
      PrisonPartsContent complete=new PrisonPartsContent(candidateDefinition,rules);complete.requireComplete(rules);
      RegionGraph allRegions=new RegionGraph(spatial,world);
      for(String region:spatial.regions.keySet())allRegions.unlock(region);
      PrisonWorkbenchAccess allTables=new PrisonWorkbenchAccess(new PrisonWorkbenchContent(read("prison-workbenches.json")),world,allRegions);
      BukkitPrisonParts bulk=new BukkitPrisonParts(UUID.randomUUID(),complete,rules,life,new TransactionService(),world,allRegions,allTables,spawnGuard::spawn,13);
      long beforeBulk=actor.wallet.balance(),beforeTeam=teammate.wallet.balance();
      JsonArray collections=new JsonArray(),crafts=new JsonArray();
      try {
        bulk.start();report.addProperty("bulk_models_at_start",bulk.liveModels());
        for(String part:complete.models.keySet()) {
          actor.move(bulk.selected(part).stand);
          JsonObject row=new JsonObject();row.addProperty("part",part);
          row.addProperty("result",bulk.progress().collect(UUID.randomUUID(),actor,part,true).reason.name());
          row.addProperty("collected",bulk.progress().collected(part));collections.add(row);
        }
        report.addProperty("bulk_models_after_collection",bulk.liveModels());
        report.addProperty("bulk_baller_unlocked_before_crafting",bulk.progress().unlocked("the_baller"));
        report.addProperty("bulk_baller_craft_rejected",bulk.progress().craft(UUID.randomUUID(),actor,"the_baller","workbench_01",true).reason.name());
        actor.move(new Vec3(17.5,73,34.5));
        for(PrisonBuildableContent.Recipe recipe:rules.recipes.values()) {
          if(recipe.automatic)continue;
          JsonObject row=new JsonObject();row.addProperty("recipe",recipe.id);
          row.addProperty("result",bulk.progress().craft(UUID.randomUUID(),actor,recipe.id,"workbench_01",true).reason.name());
          row.addProperty("unlocked",bulk.progress().unlocked(recipe.id));
          row.addProperty("repeat",bulk.progress().craft(UUID.randomUUID(),actor,recipe.id,"workbench_01",true).reason.name());crafts.add(row);
        }
        boolean allUnlocked=true;for(String recipe:rules.recipes.keySet())allUnlocked &= bulk.progress().unlocked(recipe);
        report.addProperty("bulk_all_recipes_unlocked",allUnlocked);
        report.addProperty("bulk_actor_gold_delta",actor.wallet.balance()-beforeBulk);
        report.addProperty("bulk_teammate_gold_delta",teammate.wallet.balance()-beforeTeam);
        report.add("bulk_collections",collections);report.add("bulk_crafts",crafts);
      } finally {bulk.close();}
      report.addProperty("bulk_models_after_close",bulk.liveModels());
      scene.close();
      report.addProperty("closed_guard",progress.collect(UUID.randomUUID(),actor,"green_key_pass",true).reason.name());
      report.addProperty("original_native_models",originalModels);
      report.addProperty("native_models_immediately_after_close",world.bukkitWorld().getEntitiesByClass(ArmorStand.class).size());
      report.addProperty("owned_models_after_close",scene.liveModels());
      report.addProperty("unscoped_spawn_events_blocked",spawnGuard.blocked);
      report.addProperty("scoped_spawn_events_permitted",spawnGuard.permitted);
      report.addProperty("spawn_permission_released",!spawnGuard.allowed);
      report.addProperty("status","native_part_fixture_observations_completed");report.addProperty("original_sites_or_visuals_verified",false);
      report.addProperty("client_or_protocol_interaction_validated",false);report.addProperty("full_profile_or_gameplay_validated",false);
    } finally {if(scene!=null)scene.close();}
    // Check both immediate world removal and the subsequent normal server ticks.
    org.bukkit.Bukkit.getScheduler().runTaskLater(plugin,()->{
      try {
        int remaining=world.bukkitWorld().getEntitiesByClass(ArmorStand.class).size();
        report.addProperty("native_models_after_cleanup_ticks",remaining);
        report.addProperty("native_model_count_restored",remaining==originalModels);
        try(Writer out=Files.newBufferedWriter(Paths.get("native-parts-result.json"),StandardCharsets.UTF_8)) {
          new GsonBuilder().setPrettyPrinting().create().toJson(report,out);
        }
        plugin.getLogger().info("PARTS SURVEY COMPLETE");
      } catch(Exception error) {throw new RuntimeException(error);}
      finally {org.bukkit.Bukkit.shutdown();}
    },2L);
  }
  private static boolean matches(BukkitCollisionWorld world,JsonObject row) {
    JsonArray p=row.getAsJsonArray("position");
    LegacyBlockState block=world.readBlock(new BlockPos(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt()));
    return block.id==row.get("id").getAsInt() && block.data==row.get("data").getAsInt();
  }
  private static PrisonPartsContent singleSite(JsonObject candidate,JsonObject site,PrisonBuildableContent rules) {
    JsonObject data=candidate.deepCopy();
    for(JsonElement element:candidate.getAsJsonArray("parts")) {
      JsonObject model=element.getAsJsonObject();
      if(!model.get("id").getAsString().equals(site.get("part_id").getAsString()))continue;
      for(JsonElement point:model.getAsJsonArray("sites")) {
        if(!point.getAsJsonObject().get("id").getAsString().equals(site.get("id").getAsString()))continue;
        model=model.deepCopy();JsonArray points=new JsonArray();points.add(point.deepCopy());model.add("sites",points);
        JsonArray models=new JsonArray();models.add(model);data.add("parts",models);return new PrisonPartsContent(data,rules);
      }
    }
    throw new IllegalArgumentException("Missing canonical part site: "+site.get("id"));
  }
}

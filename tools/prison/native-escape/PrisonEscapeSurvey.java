import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeMobEquipment;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Native candidate access and seal proof. No gameplay player or original-coordinate claim. */
public final class PrisonEscapeSurvey extends JavaPlugin {
  private BukkitCollisionWorld collision;
  private PrisonEscapeSeal seal;
  private final Map<BlockPos,LegacyBlockState> original=new TreeMap<>();
  private final Properties result=new Properties();
  private JsonObject read(String path) throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get(path),StandardCharsets.UTF_8)){return JsonParser.parseReader(r).getAsJsonObject();}
  }
  public void onEnable() {
    try {
      World world=Bukkit.getWorlds().get(0);world.setAutoSave(false);world.setGameRuleValue("doMobSpawning","false");
      world.setGameRuleValue("doFireTick","false");world.setGameRuleValue("randomTickSpeed","0");
      for(int x=-2;x<=17;x++)for(int z=-6;z<=12;z++)world.loadChunk(x,z,false);
      collision=new BukkitCollisionWorld(world);PrisonEscapeContent content=new PrisonEscapeContent(read("escape-candidate.json"));
      equipment();
      java.lang.reflect.Constructor<SpatialDefinition> ctor=SpatialDefinition.class.getDeclaredConstructor(JsonObject.class);ctor.setAccessible(true);
      SpatialDefinition spatial=ctor.newInstance(read("spatial-candidate.json"));RegionGraph regions=new RegionGraph(spatial,collision);
      PrisonEscapeAccess access=new PrisonEscapeAccess(content,collision,regions);
      require(access.guard(content.stand)==ReasonCode.NOT_ACCESSIBLE,"Closed room accepted");regions.unlock(content.region);
      require(access.guard(content.stand)==ReasonCode.OK,"Native terminal inaccessible: "+access.guard(content.stand));
      require(access.inRoom(content.stand.add(new Vec3(0,2,0))),"Airborne room member not recognized");
      require(!access.inRoom(new Vec3(64.5,78,76.5)),"Office corridor counted as escape room");
      result.setProperty("native_eye_reach_and_room_guard_passed","true");
      for(LegacyBlockState b:content.terminal.values()){remember(b.position);require(collision.readBlock(b.position).equals(b),"Missing terminal");}
      BlockPos obstruction=new BlockPos(64,79,94);remember(obstruction);
      try {collision.writeBlock(new LegacyBlockState(obstruction,1,0));require(access.guard(content.stand)==ReasonCode.NOT_ACCESSIBLE,"Through-wall terminal accepted");}
      finally{collision.writeBlock(original.get(obstruction));}
      result.setProperty("intervening_native_block_rejected","true");
      require(content.region.equals(regions.regionAt(content.wardenSite)) && StandingSpace.safe(collision,content.wardenSite,.6,1.8),"Unsafe Warden site");
      for(String id:content.windows) {
        SpatialDefinition.Window w=spatial.windows.get(id);require(w.region.equals(content.region),"Wrong escape window");
        require(StandingSpace.safe(collision,w.spawn,.6,1.8),"Unsafe native window spawn: "+id);
        require(StandingSpace.safe(collision,w.landing,.6,1.8),"Unsafe native window landing: "+id);
      }
      result.setProperty("native_safe_windows",Integer.toString(content.windows.size()));result.setProperty("native_warden_site_safe","true");
      SpatialDefinition.Door door=spatial.doors.get("door_offices_head_managers_office");
      for(LegacyBlockState b:door.closed){remember(b.position);require(collision.readBlock(b.position).equals(b),"Changed closed doorway");}
      seal=new PrisonEscapeSeal(collision,content.sealCells);
      try {seal.seal();throw new IllegalStateException("Closed source blocks overwritten");}catch(IllegalArgumentException expected) {}
      for(LegacyBlockState b:door.opened)collision.writeBlock(b);
      seal.seal();for(BlockPos at:content.sealCells)require(collision.readBlock(at).equals(new LegacyBlockState(at,101,0)),"Seal missing");
      // Neighboring full-height bars form a physical collision across the doorway, not merely a label.
      Vec3 passage=new Vec3(64.5,78,79.5);require(!StandingSpace.safe(collision,passage,.6,1.8),"Iron bars have no native collision");
      result.setProperty("native_seal_cells",Integer.toString(content.sealCells.size()));
      Bukkit.getScheduler().runTaskLater(this,()->finish(door,content,passage),20);
    }catch(Throwable failure){failed(failure);}
  }
  private void remember(BlockPos at){original.putIfAbsent(at,collision.readBlock(at));}
  private void equipment() throws Exception {
    java.lang.reflect.Constructor<MobAppearance.Texture> textureCtor=MobAppearance.Texture.class.getDeclaredConstructor(JsonObject.class,String.class);textureCtor.setAccessible(true);
    java.lang.reflect.Constructor<MobAppearance.Item> itemCtor=MobAppearance.Item.class.getDeclaredConstructor(JsonObject.class,String.class,Map.class);itemCtor.setAccessible(true);
    Map<String,MobAppearance.Texture> textures=new HashMap<>();
    try(Reader reader=Files.newBufferedReader(Paths.get("mob-head-textures-candidate.json"),StandardCharsets.UTF_8)) {
      for(JsonElement row:JsonParser.parseReader(reader).getAsJsonArray()) {
        MobAppearance.Texture texture=textureCtor.newInstance(row.getAsJsonObject(),"native-probe/texture");textures.put(texture.name,texture);
      }
    }
    Set<String> materials=new TreeSet<>();int count=0;JsonArray models=read("mob-visuals-candidate.json").getAsJsonArray("variants");
    for(JsonElement element:models) {
      JsonObject model=element.getAsJsonObject();List<JsonObject> items=new ArrayList<>();
      for(Map.Entry<String,JsonElement> slot:model.getAsJsonObject("equipment").entrySet())items.add(slot.getValue().getAsJsonObject());
      JsonElement hand=model.get("main_hand"),head=model.get("head");
      if(hand!=null && !hand.isJsonNull()) {
        JsonObject item;if(hand.isJsonObject())item=hand.getAsJsonObject();else{item=new JsonObject();item.addProperty("material",hand.getAsString());}items.add(item);
      }
      if(head!=null && !head.isJsonNull())items.add(head.getAsJsonObject());
      for(JsonObject row:items) {
        MobAppearance.Item item=itemCtor.newInstance(row,"native-probe/equipment",textures);
        net.minecraft.server.v1_8_R3.ItemStack stack=NativeMobEquipment.stack(item);
        require(net.minecraft.server.v1_8_R3.Item.getId(stack.getItem())==item.material.legacyId && stack.getData()==item.data,"Native equipment ID/data changed");
        net.minecraft.server.v1_8_R3.NBTTagCompound saved=new net.minecraft.server.v1_8_R3.NBTTagCompound();stack.save(saved);
        if(item.color!=null)require(saved.getCompound("tag").getCompound("display").getInt("color")==item.color,"Native leather dye changed");
        if(item.texture!=null)require(saved.getCompound("tag").getCompound("SkullOwner").getCompound("Properties").getList("textures",10).get(0).getString("Value").equals(item.texture.value),"Held skull texture changed");
        count++;materials.add(item.material.name());
      }
    }
    result.setProperty("native_equipment_model_states",Integer.toString(models.size()));result.setProperty("native_equipment_items",Integer.toString(count));
    result.setProperty("native_equipment_materials",Integer.toString(materials.size()));result.setProperty("native_equipment_registry_and_nbt_passed","true");
  }
  private void finish(SpatialDefinition.Door door,PrisonEscapeContent content,Vec3 passage) {
    try {
      for(BlockPos at:content.sealCells)require(collision.readBlock(at).equals(new LegacyBlockState(at,101,0)),"Unstable iron bars");
      seal.unseal();require(StandingSpace.safe(collision,passage,.6,1.8),"Open passage was not restored");
      for(LegacyBlockState b:door.closed)collision.writeBlock(b);
      for(Map.Entry<BlockPos,LegacyBlockState> row:original.entrySet())require(collision.readBlock(row.getKey()).equals(row.getValue()),"Native building changed");
      result.setProperty("all_original_states_restored","true");result.setProperty("native_stable_ticks","20");
      result.setProperty("status","native_escape_candidate_access_and_seal_passed");
      result.setProperty("native_complete_arena_or_player_validated","false");result.setProperty("original_terminal_seal_and_warden_site_certified","false");
      try(Writer out=Files.newBufferedWriter(Paths.get("native-escape-result.properties"),StandardCharsets.UTF_8)){result.store(out,"Native escape candidate geometry only");}
      getLogger().info("ESCAPE SURVEY COMPLETE candidate terminal/four windows/12 iron bars restored");Bukkit.shutdown();
    }catch(Throwable failure){failed(failure);}
  }
  private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
  private void failed(Throwable failure) {
    if(seal!=null)try{seal.unseal();}catch(Throwable undo){failure.addSuppressed(undo);}
    for(LegacyBlockState b:original.values())try{collision.writeBlock(b);}catch(Throwable undo){failure.addSuppressed(undo);}
    try{Files.write(Paths.get("native-escape-failed.txt"),failure.toString().getBytes(StandardCharsets.UTF_8));}catch(IOException ignored){}
    failure.printStackTrace();Bukkit.shutdown();
  }
}

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.inventory.InventoryType;
import net.minecraft.server.v1_8_R3.EntityInsentient;
import net.minecraft.server.v1_8_R3.GenericAttributes;

/** Real client progression; only funding, safe source relocations and admin regeneration are fixtures. */
public final class PrisonProgressionProbe {
  private static final class Action {
    final String kind,id,from;
    Action(String kind,String id,String from){this.kind=kind;this.id=id;this.from=from;}
  }
  private final BukkitArenaGraph graph;private final ProfileSnapshot profile;private final JsonObject result;
  private final BukkitPrisonParts parts;private final PrisonBuildables progress;private final PlayerSession actor,other;
  private final List<Action> actions=new ArrayList<>();private final JsonArray observations=new JsonArray();
  private final JsonObject approaches;private final Map<String,Vec3> benchStands=new HashMap<>();
  private final Set<String> bought=new TreeSet<>();private int actionIndex,stage,elapsed,stageStarted,planStep;
  private Action action;private Vec3 stand;private BlockPos block;private int nativePartId;private ArmorStand partModel;
  private long beforeA,beforeB,boilerStarted=-1;private int completedParts,completedDoors,completedCrafts;
  private int weaponLevelBefore;
  private PrisonWorkbenchContent.Table table;private ShopContent.Product product;
  public PrisonProgressionProbe(BukkitArenaGraph graph,JsonObject result)throws Exception {
    this.graph=graph;this.profile=graph.loop().profile();this.result=result;
    parts=(BukkitPrisonParts)field(graph,"prisonParts");progress=parts.progress();
    actor=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());other=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());
    require(graph.regions().opened().size()==1&&graph.regions().isOpen("cell_block"),"Progression requires original closed rooms");
    require(progress.collectedParts().isEmpty()&&!graph.economy().shops().powerOn(),"Progression starts with no keys/power");
    require(parts.liveModels()==19,"Expected nineteen actual native parts");
    for(PlayerSession p:Arrays.asList(actor,other)){require(p.wallet.balance()<=100000,"Unexpected funds");p.wallet.credit(100000-p.wallet.balance());graph.life().toggleAdminRegeneration(p.id,graph.loop().clock().simulationTick());}
    approaches=JsonParser.parseString(new String(Files.readAllBytes(Paths.get("progression-approaches.json")),StandardCharsets.UTF_8)).getAsJsonObject();
    for(JsonElement e:approaches.getAsJsonArray("benches")){JsonObject o=e.getAsJsonObject();benchStands.put(o.get("id").getAsString(),point(o.get("stand")));}
    buildActions();result.add("native_progression_steps",observations);
    result.addProperty("progression_fixture","Original closed-room state. Funds100000 each, built-in admin regeneration, owned native relocation only to currently open safe source/survey stands, frozen foe movement. No keys/parts/recipes/doors/power/skills are directly granted. All pickups, gates, craft-menu clicks and purchases arrive from actual47 protocol clients.");
  }
  private static Object field(Object o,String name)throws Exception {Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
  private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
  private static Vec3 point(JsonElement e){JsonArray a=e.getAsJsonArray();return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());}
  private void add(String kind,String id){actions.add(new Action(kind,id,null));}
  private void door(String id,String from){actions.add(new Action("door",id,from));}
  private void buildActions() {
    add("part","green_key_pass");door("door_cell_block_corridors","cell_block");add("part","faded_yellow_key_pass");
    door("door_corridors_visitors_room","corridors");add("part","yellow_ink");door("door_corridors_cafeteria","corridors");add("part","sharpened_tool");door("door_cafeteria_kitchen","cafeteria");add("craft","yellow_key_pass");door("door_shower_room_cell_block","cell_block");
    door("door_corridors_library","corridors");add("part","key_pass_blueprint");door("door_monitor_room_corridors","corridors");add("part","old_key_pass_printer");
    door("door_medical_bay_corridors","corridors");add("part","red_ink");door("door_medical_yard_north","medical_bay");door("door_medical_courts","medical_bay");add("part","broken_key_pass");add("craft","red_key_pass");
    door("door_guards_quarters_yard","yard");door("door_guards_gunroom_guards_quarters","guards_quarters");door("door_guards_gunroom_boiler_room","guards_gunroom");add("part","turret_zombie_sensor");add("boiler","boiler");
    door("door_boiler_room_the_deep","boiler_room");add("shop","power_switch");door("door_offices_the_courts","the_courts");
    add("part","black_key_pass_fragment");add("part","prison_grade_key_pass_glue");add("part","nfc_chip");add("craft","black_key_pass");door("door_offices_head_managers_office","offices");
    door("door_basement_corridor_corridors","corridors");door("door_stockage_basement_corridor","basement_corridor");door("door_yard_isolation","yard");add("part","turret_head");
    door("door_alley_courts","the_courts");add("part","turret_base");add("part","turret_muzzle");add("craft","deployable_turret");add("shop","skill_deployable_turret");
    for(String id:Arrays.asList("orange_basketball","striped_basketball","basketball_flavored_basketball","basketball"))add("part",id);
    door("door_yard_cafeteria","cafeteria");door("door_medical_yard_south","medical_bay");door("door_yard_courts","yard");door("door_the_deep_basement_corridor","basement_corridor");
    add("shop","weapon_the_baller");
    String last="the_baller";
    List<ShopContent.Product> weapons=new ArrayList<>();for(ShopContent.Product p:profile.shops.products.values())if(p.kind==ShopContent.Kind.WEAPON&&!p.item.equals("the_baller")&&!p.item.equals("black_hole_gun"))weapons.add(p);
    weapons.sort(Comparator.comparing(p->p.id));
    for(ShopContent.Product p:weapons){if(p.item.equals(last))add("shop","weapon_rifle");add("shop",p.id);last=p.item;}
    List<ShopContent.Product> armor=new ArrayList<>();for(ShopContent.Product p:profile.shops.products.values())if(p.kind==ShopContent.Kind.ARMOR)armor.add(p);
    armor.sort(Comparator.comparingInt((ShopContent.Product p)->p.armor.ordinal()).thenComparing(p->p.id));for(ShopContent.Product p:armor)add("shop",p.id);
    for(ShopContent.Product p:profile.shops.products.values())if(p.kind==ShopContent.Kind.PERK)add("shop",p.id);
    for(ShopContent.Product p:profile.shops.products.values())if(p.kind==ShopContent.Kind.UPGRADE)add("shop",p.id);
  }
  public boolean step()throws Exception {
    elapsed++;require(actor.connected()&&other.connected()&&actor.life()==PlayerSession.LifeState.ALIVE&&other.life()==PlayerSession.LifeState.ALIVE,"Progression testers lost their live sessions");
    for(MobLifecycleService.Entry e:graph.combat().mobs().entries()){EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(0);}
    if(actionIndex>=actions.size()) {
      require(progress.collectedParts().size()==19&&parts.liveModels()==0,"Part collection incomplete");
      for(String recipe:profile.prisonBuildables.recipes.keySet())require(progress.unlocked(recipe),"Recipe not actually acquired: "+recipe);
      require(graph.economy().shops().powerOn()&&graph.prisonBoiler().powerAvailable(),"Power not acquired through boiler");
      result.addProperty("native_parts_collected",completedParts);result.addProperty("native_part_team_gold_per_player",1900);
      result.addProperty("native_manual_recipes_crafted",completedCrafts);result.addProperty("native_keyed_and_paid_doors",completedDoors);
      result.addProperty("native_progression_shop_ids",String.join(",",bought));result.addProperty("native_progression_shop_count",bought.size());
      result.addProperty("native_acquisition_progression_validated",true);return true;
    }
    action=actions.get(actionIndex);result.addProperty("native_progression_current",actionIndex+"/"+action.kind+"/"+action.id+"/"+stage);
    try {advance();}catch(Exception error){throw new IllegalStateException("Progression "+actionIndex+" "+action.kind+"/"+action.id+" stage="+stage+" feet="+actor.feet()+" wallet="+actor.wallet.balance(),error);}
    require(elapsed-stageStarted<1200,"Progression action timed out: "+action.kind+"/"+action.id+" stage="+stage);return false;
  }
  private Player nativeActor(){return Bukkit.getPlayer(actor.id);}
  private void advance()throws Exception {
    if(stage==0){prepare();stage=1;stageStarted=elapsed;return;}
    if(stage==1) {
      if(elapsed-stageStarted<10)return;
      require(actor.feet().distanceSquared(stand)<1e-8,"Owned source pose not settled");
      JsonObject plan=basePlan(action.kind+"/"+action.id);int held=1;
      if(action.kind.equals("part")){plan.addProperty("kind","entity");plan.addProperty("entity_id",nativePartId);plan.addProperty("packets",2);}
      else {plan.addProperty("kind","block");plan.add("block",coords(block));plan.addProperty("face",1);plan.addProperty("packets",1);}
      if(action.kind.equals("shop")&&product.kind==ShopContent.Kind.PERK&&actor.loadout.freePerkSlot()<0)held=6;
      plan.addProperty("held_slot",held);write(plan);stage=2;stageStarted=elapsed;return;
    }
    if(action.kind.equals("part")) {
      if(!progress.collected(action.id))return;
      require(partModel.isDead()&&graph.prisonPart(nativePartId)==null,"Collected native part remains interactable");
      require(actor.wallet.balance()==beforeA+100&&other.wallet.balance()==beforeB+100,"Part team reward/deduplication mismatch");completedParts++;complete();
    } else if(action.kind.equals("door")) {
      if(!graph.doors().physicallyOpen(action.id))return;SpatialDefinition.Door d=profile.spatial.doors.get(action.id);
      require(actor.wallet.balance()==beforeA-d.price&&other.wallet.balance()==beforeB,"Paid door debit mismatch");
      for(String region:d.regions)require(graph.regions().isOpen(region),"Paid door did not unlock region");
      for(LegacyBlockState b:d.opened)require(graph.world().collision().readBlock(b.position).equals(b),"Paid door physical blocks differ");completedDoors++;complete();
    } else if(action.kind.equals("craft")) {
      if(stage==2) {
        if(nativeActor().getOpenInventory().getType()==InventoryType.CRAFTING)return;
        JsonObject plan=basePlan("craft/"+action.id);plan.addProperty("kind","menu");plan.addProperty("menu_title",profile.prisonCrafting.title("en_us"));
        int slot=-1;for(PrisonCraftingContent.Button b:profile.prisonCrafting.buttons)if(b.recipe.equals(action.id))slot=b.slot;require(slot>=0,"Recipe has no native button");plan.addProperty("slot",slot);write(plan);stage=3;return;
      }
      if(stage==3) {
        if(!progress.unlocked(action.id))return;require(actor.wallet.balance()==beforeA&&other.wallet.balance()==beforeB,"Crafting unexpectedly charged Gold");
        JsonObject plan=basePlan("close/"+action.id);plan.addProperty("kind","close");write(plan);stage=4;return;
      }
      if(nativeActor().getOpenInventory().getType()!=InventoryType.CRAFTING)return;completedCrafts++;complete();
    } else if(action.kind.equals("boiler")) {
      if(stage==2) {
        if(graph.prisonBoiler().state()==PrisonBoiler.State.COLD)return;
        boilerStarted=graph.loop().clock().simulationTick();require(graph.prisonBoiler().state()==PrisonBoiler.State.DRAINING,"Boiler skipped drain phase");stage=3;return;
      }
      if(!graph.prisonBoiler().powerAvailable())return;
      long duration=graph.loop().clock().simulationTick()-boilerStarted;require(duration>=299&&duration<=301,"Actual boiler drain duration changed");
      long blazes=graph.combat().mobs().entries().stream().filter(e->e.plan.mob.equals("Blaze")).count();require(blazes==9,"Actual boiler did not spawn nine Blaze");
      for(BlockPos cell:profile.prisonBoiler.floodCells)require(graph.world().collision().readBlock(cell).id==0,"Actual boiler did not drain flood");
      require(actor.wallet.balance()==beforeA,"Boiler activation charged Gold");result.addProperty("native_boiler_drain_ticks",duration);result.addProperty("native_boiler_blazes",blazes);complete();
    } else if(action.kind.equals("shop")) {
      long expected=product.kind==ShopContent.Kind.PERK?profile.shops.perkPrice(product.item,1):product.price;
      if(actor.wallet.balance()==beforeA)return;
      require(actor.wallet.balance()==beforeA-expected&&other.wallet.balance()==beforeB,"Native shop debit mismatch: "+action.id);
      switch(product.kind) {
        case POWER:require(graph.economy().shops().powerOn(),"Power purchase did not commit");break;
        case WEAPON:require((profile.weapon(product.item).melee()?actor.loadout.weapon(0):actor.loadout.selectedWeapon())!=null
            &&(profile.weapon(product.item).melee()?actor.loadout.weapon(0):actor.loadout.selectedWeapon()).definition.id.equals(product.item),"Weapon purchase did not commit correct melee/gun slot");break;
        case SKILL:require(actor.loadout.skill()!=null&&actor.loadout.skill().definition.id.equals(product.item),"Skill purchase did not commit fifth slot");break;
        case ARMOR:for(ShopContent.ArmorSlot slot:product.armorPart.slots)require(actor.loadout.armor(slot)==product.armor,"Armor pair/slot not installed");break;
        case PERK:require(actor.loadout.hasPerk(product.item),"Perk purchase/replacement not committed");break;
        case UPGRADE:require(actor.loadout.weapon(1).level()==weaponLevelBefore+1,"Native Ultimate did not upgrade selected gun");break;
        default:throw new IllegalStateException("Unexpected progression product");
      }
      bought.add(product.id);complete();
    }
  }
  private void prepare()throws Exception {
    beforeA=actor.wallet.balance();beforeB=other.wallet.balance();product=null;
    if(action.kind.equals("part")) {
      PrisonPartsContent.Site site=parts.selected(action.id);stand=site.stand;require(graph.regions().isOpen(site.region),"Part region still locked: "+site.region);
      partModel=parts.model(action.id);require(partModel!=null&&partModel.isValid(),"Part model missing");nativePartId=partModel.getEntityId();
    } else if(action.kind.equals("door")) {
      require(graph.regions().isOpen(action.from),"Source side still locked");SpatialDefinition.Door door=profile.spatial.doors.get(action.id);
      require(door.requiredKey==null||progress.unlocked(door.requiredKey),"Door key was not actually acquired");
      stand=point(approaches.getAsJsonObject("doors").getAsJsonObject(action.id).get(action.from));block=door.closed.get(0).position;
    } else if(action.kind.equals("craft")) {
      table=null;for(PrisonWorkbenchContent.Table t:profile.prisonWorkbenches.tables.values())if(graph.regions().isOpen(t.region)&&benchStands.containsKey(t.id)){table=t;break;}
      require(table!=null,"No genuinely open native crafting table");stand=benchStands.get(table.id);block=table.position;
    } else if(action.kind.equals("boiler")){stand=profile.prisonBoiler.stand;block=profile.prisonBoiler.button;}
    else {
      product=profile.shops.products.get(action.id);require(product!=null,"Unknown shop");SpatialDefinition.Interaction at=profile.spatial.interactions.get(action.id);stand=at.stand;block=at.clickBlocks.iterator().next();
      if(product.kind==ShopContent.Kind.UPGRADE)weaponLevelBefore=actor.loadout.weapon(1).level();
      require(graph.regions().isOpen(product.region),"Shop region is still locked");
    }
    require(graph.regions().isOpen(graph.regions().regionAt(stand))&&StandingSpace.safe(graph.world().collision(),stand,.6,1.8),"Unsafe/closed source stand");
    graph.players().transportGroup(Collections.singletonList(actor),stand);
  }
  private void complete()throws Exception {
    JsonObject o=new JsonObject();o.addProperty("kind",action.kind);o.addProperty("id",action.id);o.addProperty("balance_before",beforeA);o.addProperty("balance_after",actor.wallet.balance());o.addProperty("other_balance_before",beforeB);o.addProperty("other_balance_after",other.wallet.balance());o.add("stand",coords(stand));observations.add(o);
    result.addProperty("native_progression_completed",++actionIndex);stage=0;stageStarted=elapsed;
    writeJson("progression-observation.json",result);
  }
  private JsonObject basePlan(String tag){JsonObject o=new JsonObject();o.addProperty("step",++planStep);o.addProperty("tag",tag);o.add("source",coords(stand));return o;}
  private static JsonArray coords(Vec3 p){JsonArray a=new JsonArray();a.add(p.x);a.add(p.y);a.add(p.z);return a;}
  private static JsonArray coords(BlockPos p){return coords(new Vec3(p.x,p.y,p.z));}
  private void write(JsonObject plan)throws Exception{writeJson("progression-client-plan.json",plan);}
  private static void writeJson(String name,JsonElement o)throws Exception {
    Path p=Paths.get(name),temporary=Paths.get(name+".next");Files.write(temporary,o.toString().getBytes(StandardCharsets.UTF_8));Files.move(temporary,p,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
  }
}

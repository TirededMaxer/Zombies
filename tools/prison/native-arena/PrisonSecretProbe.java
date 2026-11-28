import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.weapon.PrisonTurrets;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.server.v1_8_R3.EntityInsentient;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import org.bukkit.Bukkit;

/** Acquired turret, ordinary1200tick cooldowns, six paid pads, secret wall and real BHG wall input. */
public final class PrisonSecretProbe {
  private final BukkitArenaGraph graph;private final ProfileSnapshot profile;private final JsonObject result;
  private final PlayerSession actor,other;private final List<PrisonTeleporterContent.Pad> pads;
  private final JsonArray deployments=new JsonArray();private final long initialBalance,otherBalance;
  private int stage,index,elapsed,started,planStep=2000;private long lastDeploy=-1200,beforePurchase,shotAt;
  private Vec3 stand;private PrisonTurrets.Turret deployed;
  public PrisonSecretProbe(BukkitArenaGraph graph,JsonObject result){
    this.graph=graph;this.profile=graph.loop().profile();this.result=result;
    actor=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());other=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());
    require(actor.loadout.skill()!=null&&actor.loadout.skill().definition.id.equals("deployable_turret"),"Turret must be actually crafted and purchased");
    require(!graph.regions().isOpen("secret_room"),"Secret must start locked");
    pads=new ArrayList<>(profile.prisonTeleporters.pads.values());initialBalance=actor.wallet.balance();otherBalance=other.wallet.balance();
    result.add("native_acquired_turret_deployments",deployments);
    result.addProperty("acquired_secret_fixture","Continues real79step acquisition with the actually crafted/purchased turret. No skill grants, cooldown resets, direct quest progress, secret door unlock or BHG grants. Ordinary1200tick owner cooldowns,400tick lifetime and60tick pad charges run. Funds/admin regeneration/frozen foe movement and owned relocation to open native-safe source stands remain fixtures; no full walking/combat/renderer claim.");
  }
  private static void require(boolean b,String m){if(!b)throw new IllegalStateException(m);}
  private long now(){return graph.loop().clock().simulationTick();}
  public boolean step()throws Exception{
    elapsed++;require(actor.connected()&&other.connected()&&actor.life()==PlayerSession.LifeState.ALIVE,"Secret tester lost");
    for(MobLifecycleService.Entry e:graph.combat().mobs().entries()){EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(0);}
    result.addProperty("native_acquired_secret_current",stage+"/pad"+index+"/cooldown"+graph.prisonSkills().turrets().cooldownRemaining(actor.id,now()));
    require(elapsed-started<1500,"Acquired secret stage timed out "+stage+" pad"+index);
    if(stage==0){
      if(graph.prisonSkills().turrets().cooldownRemaining(actor.id,now())>0)return false;
      stand=index<6?pads.get(index).landing:new Vec3(99.5,64,-19.5);move();stage=1;started=elapsed;save();return false;
    }
    if(stage==1&&elapsed-started>=10){
      JsonObject p=new JsonObject();p.addProperty("step",2000+index);p.addProperty("skill","deployable_turret");p.addProperty("instance",actor.loadout.skill().id.toString());p.addProperty("yaw",0);p.addProperty("pitch",0);json("skill-client-plan.json",p);stage=2;return false;
    }
    if(stage==2){
      deployed=null;for(PrisonTurrets.Turret t:graph.prisonSkills().turrets().active())if(t.owner.equals(actor.id)&&t.placement.equals(stand))deployed=t;
      if(deployed==null)return false;
      require(deployed.deployedAt-lastDeploy>=1200,"Owner cooldown bypassed");lastDeploy=deployed.deployedAt;
      require(deployed.expiresAt-deployed.deployedAt==400,"Turret lifetime changed");
      JsonObject o=new JsonObject();o.addProperty("pad",index<6?pads.get(index).id:"secret_wall");o.addProperty("tick",lastDeploy);o.addProperty("quantum",deployed.quantum());deployments.add(o);
      if(index==6){stage=4;return false;}
      int entity=-1;for(org.bukkit.entity.Entity e:graph.world().world().getEntities())if(pads.get(index).id.equals(graph.prisonTeleporterEntity(e.getEntityId()))){entity=e.getEntityId();break;}
      require(entity>=0,"Source teleporter model absent");JsonObject p=plan("secret/charge/"+index);p.addProperty("kind","entity");p.addProperty("entity_id",entity);p.addProperty("held_slot",4);p.addProperty("packets",2);json("progression-client-plan.json",p);stage=3;return false;
    }
    if(stage==3){
      if(graph.prisonSkills().progress().visited(actor.id)<index+1)return false;
      require(graph.prisonSkills().progress().quantum(actor.id)==(index==5),"Quantum threshold mismatch");
      require(actor.wallet.balance()==initialBalance-(index+1)*250&&other.wallet.balance()==otherBalance,"Acquired six-pad charges mismatch");
      index++;stage=0;started=elapsed;save();return false;
    }
    if(stage==4){
      if(!graph.prisonSkills().progress().secretOpen())return false;
      require(deployed.quantum()&&graph.regions().isOpen("secret_room")&&graph.doors().physicallyOpen("door_stockage_secret"),"Acquired quantum secret state mismatch");
      int opened=0;for(io.github.tirededmaxer.zombies.world.LegacyBlockState b:profile.spatial.doors.get("door_stockage_secret").opened){require(graph.world().collision().readBlock(b.position).equals(b),"Secret native blocks remain closed");opened++;}
      require(opened==12,"Secret wall size changed");result.addProperty("native_acquired_secret_wall_blocks",opened);result.addProperty("native_acquired_turret_owner_cooldown_ticks",1200);result.addProperty("native_acquired_six_pad_debit",1500);
      SpatialDefinition.Interaction at=profile.spatial.interactions.get("weapon_black_hole_gun");stand=at.stand;move();beforePurchase=actor.wallet.balance();stage=5;started=elapsed;save();return false;
    }
    if(stage==5&&elapsed-started>=10){block("secret/bhg_purchase");stage=6;return false;}
    if(stage==6){
      if(actor.wallet.balance()==beforePurchase)return false;
      ShopContent.Product p=profile.shops.products.get("weapon_black_hole_gun");require(actor.wallet.balance()==beforePurchase-p.price,"BHG purchase price mismatch");
      require(actor.loadout.weapon(1).definition.id.equals("black_hole_gun")&&actor.loadout.weapon(1).clip()==1&&actor.loadout.weapon(1).reserve()==7,"Actual BHG not equipped with1loaded/7reserve(total8)");
      result.addProperty("native_acquired_bhg_price",p.price);JsonObject plan=plan("secret/bhg_fire");plan.addProperty("kind","air");plan.addProperty("packets",1);json("progression-client-plan.json",plan);stage=7;started=elapsed;return false;
    }
    if(stage==7){
      if(graph.combat().weapons().blackHoles().isEmpty())return false;
      require(actor.loadout.weapon(1).clip()==0&&actor.loadout.weapon(1).reserve()==7,"Native BHG shot ammo mismatch");shotAt=graph.combat().weapons().blackHoles().get(0).bornTick;beforePurchase=actor.wallet.balance();block("secret/bhg_refill_denied");stage=8;started=elapsed;return false;
    }
    if(stage==8){
      if(elapsed-started<30)return false;
      require(actor.wallet.balance()==beforePurchase&&actor.loadout.weapon(1).clip()+actor.loadout.weapon(1).reserve()==7,"BHG wall refill must reject without debit");
      if(!graph.combat().weapons().blackHoles().isEmpty())return false;
      require(now()-shotAt>=139&&now()-shotAt<=141,"BHG native lifetime changed");
      result.addProperty("native_acquired_bhg_shot_and_wall_refill_rejection",true);result.addProperty("native_acquired_bhg_lifetime_ticks",now()-shotAt);result.addProperty("native_acquired_secret_progression_validated",true);save();return true;
    }
    return false;
  }
  private void move(){require(graph.regions().isOpen(graph.regions().regionAt(stand))&&io.github.tirededmaxer.zombies.world.StandingSpace.safe(graph.world().collision(),stand,.6,1.8),"Unsafe secret source stand");graph.players().transportGroup(Collections.singletonList(actor),stand);}
  private JsonObject plan(String tag){JsonObject p=new JsonObject();p.addProperty("step",++planStep);p.addProperty("tag",tag);p.addProperty("held_slot",1);JsonArray a=new JsonArray();a.add(stand.x);a.add(stand.y);a.add(stand.z);p.add("source",a);return p;}
  private void block(String tag)throws Exception{SpatialDefinition.Interaction at=profile.spatial.interactions.get("weapon_black_hole_gun");BlockPos b=at.clickBlocks.iterator().next();JsonObject p=plan(tag);p.addProperty("kind","block");p.addProperty("packets",1);p.addProperty("face",1);JsonArray a=new JsonArray();a.add(b.x);a.add(b.y);a.add(b.z);p.add("block",a);json("progression-client-plan.json",p);}
  private void save()throws Exception{json("acquired-secret-observation.json",result);}
  private static void json(String name,JsonObject p)throws Exception{Path f=Paths.get(name),t=Paths.get(name+".next");Files.write(t,p.toString().getBytes(StandardCharsets.UTF_8));Files.move(t,f,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}

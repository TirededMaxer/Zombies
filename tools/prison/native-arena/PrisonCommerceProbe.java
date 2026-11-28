import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.match.ArenaEconomyServices;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import net.minecraft.server.v1_8_R3.EntityInsentient;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import org.bukkit.Bukkit;
import org.bukkit.event.inventory.InventoryType;

/** Continues the real acquisition run with native chest prize and team-menu inputs. */
public final class PrisonCommerceProbe {
  private final BukkitArenaGraph graph;private final ProfileSnapshot profile;private final JsonObject result;
  private final PlayerSession actor,other;private final ChestController chest;private final TeamMachineService machine;
  private final JsonArray rolls=new JsonArray();private final Set<String> prizes=new TreeSet<>();
  private final Map<UUID,TeamMachineService.Event> wrathPaid=new HashMap<>(),wrathResolved=new HashMap<>();private UUID wrathReceipt;
  private int stage,elapsed,started,step=1000,rollCount,teamIndex;private long balance,otherBalance,spellTarget,castTick;
  private Vec3 stand;private ChestController.Transaction transaction;private UUID replaced;
  private final String[] teamActions={"ammo_supply","full_revive","dragons_wrath","dragons_wrath"};
  public PrisonCommerceProbe(BukkitArenaGraph graph,JsonObject result)throws Exception{
    this.graph=graph;this.profile=graph.loop().profile();this.result=result;
    actor=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());other=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());
    chest=graph.economy().chest();machine=graph.economy().machine();result.add("native_chest_rolls",rolls);
    // Observe committed P10 events while preserving the production publisher and its acknowledgments.
    Field publisher=ArenaEconomyServices.class.getDeclaredField("publisher");publisher.setAccessible(true);
    final ArenaEconomyServices.Publisher original=(ArenaEconomyServices.Publisher)publisher.get(graph.economy());
    publisher.set(graph.economy(),new ArenaEconomyServices.Publisher(){
      public void publishEconomy(List<ShopService.Event> shops,List<TeamMachineService.Event> events,List<ChestController.Event> chests,List<PowerupController.Event> powerups){
        original.publishEconomy(shops,events,chests,powerups);
        for(TeamMachineService.Event e:events){if(e.kind.equals("WrathPurchased"))wrathPaid.put(e.receipt,e);else if(e.kind.equals("WrathResolved"))wrathResolved.put(e.receipt,e);}
      }
    });
    result.addProperty("commerce_fixture","Continues the actual79step closed-room acquisition. No chest result is forced. Source-site safe relocation and frozen foes continue. For Ammo Supply both actual weapons are depleted through their authority; for Full Revive the teammate is injured through LifeStateMachine; for each Wrath a real native Tank is spawned at the buyer. Purchases/claims are actual client block/entity/menu packets. No full match or renderer certified.");
  }
  private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
  private static Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
  private long now(){return graph.loop().clock().simulationTick();}
  public boolean step()throws Exception{
    elapsed++;require(actor.connected()&&other.connected()&&actor.life()==PlayerSession.LifeState.ALIVE,"Commerce player lost");
    for(MobLifecycleService.Entry e:graph.combat().mobs().entries()){EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(0);}
    result.addProperty("native_commerce_current",stage+"/roll"+rollCount+"/team"+teamIndex);
    require(elapsed-started<1400,"Commerce action timed out stage="+stage+" balance="+actor.wallet.balance()+" chest="+chest.stage());
    if(stage==0){
      require(chest.stage()==ChestController.Stage.IDLE,"Initial native chest is busy");
      stand=chest.site().stand;move();balance=actor.wallet.balance();otherBalance=other.wallet.balance();stage=1;started=elapsed;return false;
    }
    if(stage==1&&elapsed-started>=10){block("chest/open",chest.site().block);stage=2;return false;}
    if(stage==2){
      if(chest.stage()!=ChestController.Stage.CLAIMABLE)return false;
      transaction=chest.transaction();require(transaction!=null&&transaction.actor.equals(actor.id),"Native chest owner mismatch");
      require(transaction.award-transaction.started==80&&transaction.deadline-transaction.award==200,"Chest animation/claim clocks changed");
      require(actor.wallet.balance()==balance-profile.chest.price&&other.wallet.balance()==otherBalance,"Chest debit mismatch");
      int entity=claimEntity();if(entity<0)return false;
      replaced=profile.chest.skillPrizes.contains(transaction.prize)?actor.loadout.skill().id:actor.loadout.weapon(1).id;
      entity("chest/claim",entity);stage=3;return false;
    }
    if(stage==3){
      ChestController.Transaction current=chest.transaction();
      // A duplicate skill is a valid rejected claim and expires by the ordinary timer.
      if(current!=null&&current.stage==ChestController.TransactionStage.CLAIMABLE)return false;
      ChestController.Transaction closed=null;for(ChestController.Transaction t:chest.transactions())if(t.receipt.equals(transaction.receipt))closed=t;
      require(closed!=null,"Native chest lost transaction");
      boolean claimed=closed.stage==ChestController.TransactionStage.CLAIMED;
      require(claimed||closed.stage==ChestController.TransactionStage.EXPIRED,"Native chest not finalized");
      if(claimed){
        if(profile.chest.skillPrizes.contains(transaction.prize))require(actor.loadout.skill()!=null&&actor.loadout.skill().definition.id.equals(transaction.prize)&&!actor.loadout.skill().id.equals(replaced),"Native skill prize not installed");
        else {int slot=profile.weapon(transaction.prize).melee()?0:1;require(actor.loadout.weapon(slot)!=null&&actor.loadout.weapon(slot).definition.id.equals(transaction.prize)&&actor.loadout.weapon(slot).level()==0,"Native weapon prize not installed at base level in slot"+slot);}
        prizes.add(transaction.prize);
      }
      require(actor.wallet.balance()==balance-profile.chest.price&&other.wallet.balance()==otherBalance,"Claim charged extra Gold");
      JsonObject o=new JsonObject();o.addProperty("prize",transaction.prize);o.addProperty("claimed",claimed);o.addProperty("price",profile.chest.price);o.addProperty("award_ticks",transaction.award-transaction.started);o.addProperty("claim_ticks",transaction.deadline-transaction.award);rolls.add(o);rollCount++;
      boolean gun=false;for(String id:prizes)if(!profile.chest.skillPrizes.contains(id)&&!profile.weapon(id).melee())gun=true;
      if(gun&&prizes.containsAll(profile.chest.skillPrizes)){result.addProperty("native_chest_weapon_and_two_skills_claimed",true);stage=10;started=elapsed;}
      else {require(rollCount<36,"Random pool did not expose both skills and a gun within36paid rolls");stage=0;started=elapsed;}
      save();return false;
    }
    if(stage==10){
      if(teamIndex>=teamActions.length){result.addProperty("native_team_menu_commerce_validated",true);return true;}
      if(graph.loop().commerceTick()<machine.readyTick())return false;
      stand=profile.spatial.interactions.get(profile.teamMachine.id).stand;move();balance=actor.wallet.balance();otherBalance=other.wallet.balance();
      if(teamIndex==0){require(actor.loadout.weapon(1).fire(now(),false)==ReasonCode.OK,"Cannot deplete actor ammo");require(other.loadout.weapon(1).fire(now(),false)==ReasonCode.OK,"Cannot deplete teammate ammo");}
      else if(teamIndex==1){graph.life().damage(other.id,1000,0,now());require(other.life()==PlayerSession.LifeState.DOWNED,"Cannot prepare native downed teammate");}
      else {Long id=graph.combat().mobs().spawnEncounter("commerce/wrath/"+teamIndex,"Tank Zombie",stand,now());require(id!=null,"No native Wrath target");spellTarget=id;}
      stage=11;started=elapsed;return false;
    }
    // A newly downed player can pause the graph while corpse/player projection settles.
    // Gameplay queued before recovery is deliberately discarded by ArenaEventLoop.
    if(stage==11&&elapsed-started>=50&&graph.loop().flow().state()==io.github.tirededmaxer.zombies.match.MatchStateMachine.State.ROUND_ACTIVE){block("team/open/"+teamIndex,profile.spatial.interactions.get(profile.teamMachine.id).clickBlocks.iterator().next());stage=12;return false;}
    if(stage==12){
      if(Bukkit.getPlayer(actor.id).getOpenInventory().getType()==InventoryType.CRAFTING)return false;
      int slot=teamIndex==0?11:teamIndex==1?13:15;JsonObject p=plan("team/"+teamActions[teamIndex]);p.addProperty("kind","menu");p.addProperty("menu_title","");p.addProperty("slot",slot);write(p);stage=13;return false;
    }
    if(stage==13){
      long price=teamIndex==0?profile.teamMachine.ammoPrice:teamIndex==1?profile.teamMachine.revivePrice:profile.teamMachine.wrathPrice(teamIndex-2);
      if(actor.wallet.balance()==balance)return false;
      require(actor.wallet.balance()==balance-price&&other.wallet.balance()==otherBalance,"Team menu debit mismatch");
      if(teamIndex==0){require(actor.loadout.weapon(1).full()&&other.loadout.weapon(1).full(),"Team ammo did not fill both actual loadouts");result.addProperty("native_team_ammo_players",2);}
      else if(teamIndex==1){require(other.life()==PlayerSession.LifeState.ALIVE&&other.feet().distanceSquared(stand)<1e-8,"Native team revive did not restore teammate at buyer");result.addProperty("native_team_revived_players",1);}
      else {require(machine.pendingWraths().size()==1,"Native Wrath not scheduled");TeamMachineService.Wrath task=machine.pendingWraths().get(0);wrathReceipt=task.request.id;castTick=task.due-profile.teamMachine.wrathDelayTicks;require(task.due-castTick==40,"Wrath delay changed");stage=14;return false;}
      close();stage=15;return false;
    }
    if(stage==14){
      if(!wrathResolved.containsKey(wrathReceipt))return false;
      long observed=now()-castTick;
      TeamMachineService.Event paid=wrathPaid.get(wrathReceipt),resolved=wrathResolved.get(wrathReceipt);
      require(paid!=null&&resolved.tick-paid.tick==40&&resolved.killed.contains(spellTarget),"Committed native Wrath event delay/target mismatch");
      require(observed>=40,"Wrath observed before its committed deadline");
      require(graph.combat().mobs().entry(spellTarget)==null&&graph.nativeMobs().entity(spellTarget)==null,"Wrath failed to remove real Tank");
      result.addProperty("native_team_wrath_casts",teamIndex-1);result.addProperty("native_team_wrath_delay_ticks",40);result.addProperty("native_team_wrath_observed_delay_ticks",observed);close();stage=15;return false;
    }
    if(stage==15){if(Bukkit.getPlayer(actor.id).getOpenInventory().getType()!=InventoryType.CRAFTING)return false;teamIndex++;stage=10;started=elapsed;save();}
    return false;
  }
  private void move(){require(graph.regions().isOpen(graph.regions().regionAt(stand))&&io.github.tirededmaxer.zombies.world.StandingSpace.safe(graph.world().collision(),stand,.6,1.8),"Unsafe commerce stand");graph.players().transportGroup(Collections.singletonList(actor),stand);}
  private int claimEntity()throws Exception{
    LegacyPacketSender.Frame f=graph.displays().frame(Bukkit.getPlayer(actor.id));LegacyViewerResources resources=graph.displays().resources(f);if(resources==null)return -1;
    for(Object e:((Map<?,?>)field(resources,"entities")).values()){int id=(Integer)field(e,"id");if((chest.site().id+"#claim").equals(graph.displays().interaction(f,id)))return id;}return -1;
  }
  private JsonObject plan(String tag){JsonObject p=new JsonObject();p.addProperty("step",++step);p.addProperty("tag",tag);JsonArray at=new JsonArray();at.add(stand.x);at.add(stand.y);at.add(stand.z);p.add("source",at);p.addProperty("held_slot",1);return p;}
  private void block(String tag,BlockPos b)throws Exception{JsonObject p=plan(tag);p.addProperty("kind","block");JsonArray a=new JsonArray();a.add(b.x);a.add(b.y);a.add(b.z);p.add("block",a);p.addProperty("face",1);p.addProperty("packets",1);write(p);}
  private void entity(String tag,int id)throws Exception{JsonObject p=plan(tag);p.addProperty("kind","entity");p.addProperty("entity_id",id);p.addProperty("packets",2);write(p);}
  private void close()throws Exception{JsonObject p=plan("team/close");p.addProperty("kind","close");write(p);}
  private static void write(JsonObject p)throws Exception{json("progression-client-plan.json",p);}
  private void save()throws Exception{json("commerce-observation.json",result);}
  private static void json(String name,JsonObject p)throws Exception{Path f=Paths.get(name),t=Paths.get(name+".next");Files.write(t,p.toString().getBytes(StandardCharsets.UTF_8));Files.move(t,f,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import net.minecraft.server.v1_8_R3.EntityInsentient;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import org.bukkit.Bukkit;

/** Thirty unskipped rounds with actual client gunfire, native foes and paid wall ammo. */
public final class PrisonSurvivalGameProbe {
  private final BukkitArenaGraph graph;private final JsonObject result;private final ProfileSnapshot profile;
  private final PlayerSession actor,other;private final List<PlayerSession> players;private final SafePositionQuery safe;
  private final Map<Long,MobLifecycleService.Plan> primaries=new TreeMap<>();private final Set<Long> kills=new HashSet<>();
  private final Map<UUID,Long> lastTarget=new HashMap<>();private final Map<UUID,Restock> restocks=new HashMap<>();
  private final JsonArray samples=new JsonArray(),relocations=new JsonArray(),purchases=new JsonArray(),cancelled=new JsonArray(),powerups=new JsonArray();
  private final ShopContent.Product wall;private final SpatialDefinition.Interaction at;private SkillInstance deadSkill;
  private int elapsed,planStep=5000,lastRound;private boolean downed,fullyDead,roundCleanup;private long heldSince=-1;
  private long maxAmmoTick=-1;
  private long lastPrimaryKill,lastProgressSearch;
  private final Set<UUID> seenRefills=new HashSet<>();
  private static final class Restock {long before,startedTick;int started,stage,step;Vec3 previous;UUID weapon;ShopService.Event receipt;}
  public PrisonSurvivalGameProbe(BukkitArenaGraph graph,JsonObject result)throws Exception{
    this.graph=graph;this.result=result;profile=graph.loop().profile();actor=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());other=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());players=Arrays.asList(actor,other);
    safe=new SafePositionQuery(profile.spatial,graph.regions(),graph.world().collision());wall=profile.shops.products.get("weapon_rail_gun");at=profile.spatial.interactions.get(wall.id);
    graph.records().adminIntervention();
    lastPrimaryKill=lastProgressSearch=now();
    for(PlayerSession p:players){p.loadout.replaceWeapon(1,new WeaponInstance(UUID.randomUUID(),profile.weapon("rail_gun"),3));equipment(p);lastTarget.put(p.id,now());}
    deadSkill=new SkillInstance(UUID.randomUUID(),profile.skills.get("deployable_turret"));other.loadout.replaceSkill(deadSkill);
    for(MobLifecycleService.Entry e:graph.combat().mobs().entries()){capture(e.plan);EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(e.plan.attributes.movement);}
    graph.players().transportGroup(players,profile.spatial.interactions.get(profile.teamMachine.id).stand);
    BukkitCombatPort port=(BukkitCombatPort)field(graph,"combatPort");Field output=BukkitCombatPort.class.getDeclaredField("output");output.setAccessible(true);final BukkitCombatPort.Output original=(BukkitCombatPort.Output)output.get(port);
    output.set(port,new BukkitCombatPort.Output(){public void publish(List<MobLifecycleService.Event> mobs,List<ArenaCombatServices.HitEvent> hits,List<EnemyCombatService.DamageEvent> damage,List<BukkitCombatPort.Trace> traces){
      original.publish(mobs,hits,damage,traces);for(MobLifecycleService.Event e:mobs){if(e.kind==MobLifecycleService.EventKind.SPAWNED)capture(e.plan);if(e.kind==MobLifecycleService.EventKind.KILLED&&e.plan.origin==MobLifecycleService.Origin.PRIMARY){kills.add(e.plan.id);lastPrimaryKill=now();}}
    }});
    Field publisher=ArenaEconomyServices.class.getDeclaredField("publisher");publisher.setAccessible(true);
    final ArenaEconomyServices.Publisher economyOriginal=(ArenaEconomyServices.Publisher)publisher.get(graph.economy());
    publisher.set(graph.economy(),new ArenaEconomyServices.Publisher(){
      public void publishEconomy(List<ShopService.Event> shops,List<TeamMachineService.Event> team,List<ChestController.Event> chests,List<PowerupController.Event> drops){
        economyOriginal.publishEconomy(shops,team,chests,drops);
        for(ShopService.Event e:shops)if(e.product.equals(wall.id)&&e.kind.equals("AmmoRefilled")&&seenRefills.add(e.receipt)){
          Restock r=restocks.get(e.actor);if(r!=null&&e.weapon.equals(r.weapon))r.receipt=e;
          PlayerSession player=graph.life().player(e.actor);JsonObject row=new JsonObject();row.addProperty("player",name(player));row.addProperty("step",r==null?0:r.step);row.addProperty("requested_restock",r!=null);row.addProperty("tick",e.tick);row.addProperty("price",e.charged);row.addProperty("receipt",e.receipt.toString());row.addProperty("weapon",e.weapon.toString());row.addProperty("item",e.item);row.addProperty("level",e.weaponLevel);row.addProperty("wallet_before_input",r==null?-1:r.before);row.addProperty("wallet_after_event",player.wallet.balance());purchases.add(row);
        }
        for(PowerupController.Event e:drops)if(e.name.equals("PowerupPickedUp")){
          JsonObject row=new JsonObject();row.addProperty("tick",e.tick);row.addProperty("kind",e.kind.name());powerups.add(row);
          if(e.kind==PowerupContent.Kind.MAX_AMMO)maxAmmoTick=e.tick;
        }
      }
    });
    result.add("native_survival_samples",samples);result.add("native_survival_search_relocations",relocations);result.add("native_survival_paid_ammo",purchases);
    result.add("native_survival_cancelled_restock",cancelled);result.add("native_survival_powerup_pickups",powerups);
    result.addProperty("survival_fixture","Continues actual79step closed-room acquisition. Two actual47clients receive Rail GunIII/diamond/EH7/Quick Fire/Mega Critical as explicit gear fixtures; prior funding/admin regeneration continue. Enemy movement is restored and combat/spawn clocks run normally. No direct kills, foe HP edits, ammo grants, scheduler skips or timer acceleration. Bots aim/fire real packets and buy actual wall ammo. Source-safe target-assisted player relocations help headless bots find unseen foes; no walking-route or original balance acceptance. In round2 teammate injury/paused bot fire exercises actual500tick bleedout and next-round DEAD skill cleanup. Native P10 output is observed after its original publisher succeeds.");
  }
  private static Object field(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
  private static void require(boolean ok,String m){if(!ok)throw new IllegalStateException(m);}
  private long now(){return graph.loop().clock().simulationTick();}
  private void capture(MobLifecycleService.Plan p){if(p.origin==MobLifecycleService.Origin.PRIMARY)primaries.put(p.id,p);}
  private void equipment(PlayerSession p){p.loadout.armor(true,ShopContent.ArmorQuality.DIAMOND);p.loadout.armor(false,ShopContent.ArmorQuality.DIAMOND);double old=p.maxHealth();p.loadout.setPerk(0,"extra_health",7);p.loadout.setPerk(1,"quick_fire");p.loadout.setPerk(2,"mega_critical_bullets");p.applyPerkHealthChange(old);}
  public boolean step()throws Exception{
    elapsed++;require(elapsed<90000,"Native survival observer exceeded75minutes");
    MatchStateMachine.State state=graph.loop().flow().state();int round=graph.loop().flow().round();
    require(state!=MatchStateMachine.State.LOST&&state!=MatchStateMachine.State.ABORTED,"Native survival ended "+state+" "+graph.loop().flow().terminalReason());
    if(state==MatchStateMachine.State.WON){
      require(round==30&&graph.loop().flow().terminalReason().equals("ROUND30_CLEAR")&&roundCleanup,"Native survival victory/skill milestone missing");
      int expected=profile.rounds.get(graph.loop().flow().difficulty()).stream().mapToInt(r->r.scheduledCount).sum();require(primaries.size()==expected&&kills.size()==expected,"Actual native primary quotas/deaths incomplete: "+primaries.size()+"/"+kills.size()+" expected"+expected);
      JsonArray counts=new JsonArray();for(RoundDefinition definition:profile.rounds.get(graph.loop().flow().difficulty()))for(RoundDefinition.Wave wave:definition.waves){int actual=(int)primaries.values().stream().filter(p->p.round==definition.round&&p.wave==wave.index).count();require(actual==wave.count,"Native per-wave quota mismatch");JsonObject row=new JsonObject();row.addProperty("round",definition.round);row.addProperty("wave",wave.index);row.addProperty("actual",actual);counts.add(row);}
      result.add("native_survival_wave_counts",counts);result.addProperty("native_survival_primaries",primaries.size());result.addProperty("native_survival_primary_kills",kills.size());
      Optional<JsonObject> record=graph.records().resultView();if(!record.isPresent())return false;result.add("native_survival_match_record",record.get());result.addProperty("native_survival_game_validated",true);stopBots();save();return true;
    }
    require(actor.connected()&&other.connected(),"Native survival client disconnected");
    if(round==2&&!downed&&restocks.isEmpty()&&other.life()==PlayerSession.LifeState.ALIVE){if(graph.life().damage(other.id,1000,0,now())>0){require(other.life()==PlayerSession.LifeState.DOWNED,"Round2 injury fixture failed");downed=true;heldSince=now();}}
    if(downed&&!fullyDead&&other.life()==PlayerSession.LifeState.DEAD){require(other.loadout.skill()==deadSkill,"Skill cleared before same-round death retention");fullyDead=true;result.addProperty("native_survival_bleedout_ticks",now()-heldSince);}
    if(fullyDead&&!roundCleanup&&round>=3&&other.life()==PlayerSession.LifeState.ALIVE){require(other.loadout.skill()==null,"Fully DEAD skill survived next native round");roundCleanup=true;equipment(other);result.addProperty("native_round_skill_cleanup_validated",true);}
    boolean hold=downed&&!fullyDead;
    if(elapsed%4==0)for(PlayerSession p:players){
      if(p.life()!=PlayerSession.LifeState.ALIVE||hold||state==MatchStateMachine.State.TECHNICAL_PAUSE){aim(p,null);continue;}
      if(restock(p)){aim(p,null);continue;}
      Hostile target=target(p);if(target!=null)lastTarget.put(p.id,now());
      if(p==actor&&(target==null&&now()-lastTarget.get(p.id)>=200||now()-lastPrimaryKill>=200&&now()-lastProgressSearch>=200)){search(p);lastTarget.put(p.id,now());lastProgressSearch=now();target=target(p);}
      aim(p,target);
    }
    if(round!=lastRound||elapsed%200==0){JsonObject sample=new JsonObject();sample.addProperty("tick",now());sample.addProperty("round",round);sample.addProperty("state",state.name());sample.addProperty("primaries",primaries.size());sample.addProperty("primary_kills",kills.size());sample.addProperty("planned",graph.loop().scheduler().remainingPlanned());sample.addProperty("alive",graph.combat().mobs().entries().size());for(PlayerSession p:players){sample.addProperty(name(p)+"_hp",p.hp());sample.addProperty(name(p)+"_life",p.life().name());sample.addProperty(name(p)+"_ammo",p.loadout.weapon(1).clip()+p.loadout.weapon(1).reserve());}samples.add(sample);lastRound=round;save();}
    return false;
  }
  private Hostile target(PlayerSession p){List<Hostile> list=new ArrayList<>(graph.combat().mobs().hostiles().values());list.removeIf(h->!h.alive()||h.feet().distanceSquared(p.feet())>64*64);list.sort(Comparator.comparingDouble(h->h.feet().distanceSquared(p.feet())));for(Hostile h:list)if(new RayQuery(graph.world().collision()).clear(p.feet().add(new Vec3(0,1.62,0)),head(h)))return h;return null;}
  private static Vec3 head(Hostile h){Bounds b=h.bounds();return new Vec3((b.min.x+b.max.x)/2,b.min.y+(b.max.y-b.min.y)*.9,(b.min.z+b.max.z)/2);}
  private void search(PlayerSession p){List<Hostile> list=new ArrayList<>(graph.combat().mobs().hostiles().values());list.removeIf(h->!h.alive());list.sort(Comparator.comparingDouble(h->h.feet().distanceSquared(p.feet())));for(Hostile h:list)for(double dx:new double[]{-4,4,0})for(double dz:new double[]{-4,4,0}){Optional<Vec3> point=safe.find(h.feet().add(new Vec3(dx,0,dz)),.6,1.8,graph.regions().opened(),Collections.emptyList(),0);if(point.isPresent()&&new RayQuery(graph.world().collision()).clear(point.get().add(new Vec3(0,1.62,0)),head(h))){graph.players().transportGroup(Collections.singletonList(p),point.get());JsonObject row=new JsonObject();row.addProperty("tick",now());row.addProperty("target",h.id);row.add("feet",coords(point.get()));relocations.add(row);return;}}}
  private boolean restock(PlayerSession p)throws Exception{
    Restock r=restocks.get(p.id);WeaponInstance weapon=p.loadout.weapon(1);
    if(r==null){if(weapon.clip()+weapon.reserve()>0)return false;r=new Restock();r.before=p.wallet.balance();r.previous=p.feet();r.started=elapsed;r.startedTick=now();r.weapon=weapon.id;restocks.put(p.id,r);graph.players().transportGroup(Collections.singletonList(p),at.stand);return true;}
    require(elapsed-r.started<400,"Native paid ammo timed out "+name(p));
    graph.players().transportGroup(Collections.singletonList(p),at.stand);
    if(weapon.clip()+weapon.reserve()>0){
      if(r.receipt!=null)require(r.receipt.charged==wall.refillPrice&&r.receipt.weaponLevel==3&&r.receipt.item.equals("rail_gun"),"Committed native ammo debit/tier mismatch");
      if(r.receipt==null){
        if(maxAmmoTick<r.startedTick)return true;
        JsonObject row=new JsonObject();row.addProperty("player",name(p));row.addProperty("step",r.step);row.addProperty("tick",now());row.addProperty("max_ammo_tick",maxAmmoTick);cancelled.add(row);
      }
      require(weapon.id.equals(r.weapon)&&weapon.definition.id.equals("rail_gun")&&weapon.level()==3,"Native refill replaced weapon/tier");
      if(r.step>0){JsonObject stop=new JsonObject();stop.addProperty("step",r.step);stop.addProperty("kind","block");stop.addProperty("enabled",false);stop.add("source",coords(at.stand));json("input-"+name(p)+"-plan.json",stop);}
      restocks.remove(p.id);if(StandingSpace.safe(graph.world().collision(),r.previous,.6,1.8))graph.players().transportGroup(Collections.singletonList(p),r.previous);return false;
    }
    if(r.stage==0){if(elapsed-r.started<40)return true;r.before=p.wallet.balance();JsonObject plan=new JsonObject();r.step=++planStep;plan.addProperty("step",r.step);plan.addProperty("tag","survival/ammo");plan.addProperty("kind","block");plan.addProperty("held_slot",1);plan.addProperty("packets",1);plan.addProperty("face",1);plan.add("source",coords(at.stand));plan.add("block",coords(at.clickBlocks.iterator().next()));json("input-"+name(p)+"-plan.json",plan);r.stage=1;}
    return true;
  }
  private void aim(PlayerSession p,Hostile h)throws Exception{JsonObject plan=new JsonObject();plan.addProperty("enabled",h!=null);plan.addProperty("weapon","rail_gun");plan.addProperty("interval_seconds",.12);plan.addProperty("held_slot",1);if(h!=null)plan.add("target",coords(head(h)));json("combat-"+name(p)+"-plan.json",plan);}
  private void stopBots()throws Exception{for(PlayerSession p:players)aim(p,null);}
  private static String name(PlayerSession p){return Bukkit.getPlayer(p.id).getName();}
  private static JsonArray coords(Vec3 p){JsonArray a=new JsonArray();a.add(p.x);a.add(p.y);a.add(p.z);return a;}
  private static JsonArray coords(BlockPos p){return coords(new Vec3(p.x,p.y,p.z));}
  private void save()throws Exception{result.addProperty("native_survival_current",graph.loop().flow().difficulty()+"/round"+graph.loop().flow().round()+"/primaries"+primaries.size()+"/kills"+kills.size());json("survival-game-observation.json",result);}
  private static void json(String name,JsonObject p)throws Exception{Path f=Paths.get(name),t=Paths.get(name+".next");Files.write(t,p.toString().getBytes(StandardCharsets.UTF_8));Files.move(t,f,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}

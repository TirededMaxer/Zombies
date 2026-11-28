import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.match.MatchStateMachine;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import net.minecraft.server.v1_8_R3.EntityInsentient;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import org.bukkit.Bukkit;

/** Real terminal input, two real shooting clients and the unaccelerated native escape timer. */
public final class PrisonEscapeGameProbe {
  private final BukkitArenaGraph graph;private final JsonObject result;private final ProfileSnapshot profile;
  private final PlayerSession actor,other;private final PrisonEscape escape;private final PrisonEscapeContent rule;
  private final Map<Long,String> encountered=new TreeMap<>();private final Set<Long> wardens=new HashSet<>();
  private final long balance;private int stage,elapsed,started;private long start=-1,frozenRoundTick;private int initialRound,ordinaryPlanned;
  private boolean downedFixture,winningRosterObserved;private final JsonArray samples=new JsonArray();
  public PrisonEscapeGameProbe(BukkitArenaGraph graph,JsonObject result)throws Exception{
    this.graph=graph;this.result=result;profile=graph.loop().profile();escape=graph.prisonEscape();rule=profile.prisonEscape;
    actor=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());other=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());
    JsonObject locales=new JsonObject();for(PlayerSession p:Arrays.asList(actor,other))locales.addProperty(Bukkit.getPlayer(p.id).getName(),graph.displays().locale(graph.displays().frame(p.id,graph.loop().connectionGeneration(p.id))));result.add("native_escape_game_locales",locales);
    require(graph.regions().isOpen(rule.region)&&graph.economy().shops().powerOn(),"Escape requires real prior acquisition/power");
    graph.records().adminIntervention();
    for(PlayerSession p:Arrays.asList(actor,other)){
      p.loadout.replaceWeapon(1,new WeaponInstance(UUID.randomUUID(),profile.weapon("zombie_zapper"),1));
      p.loadout.armor(true,ShopContent.ArmorQuality.DIAMOND);p.loadout.armor(false,ShopContent.ArmorQuality.DIAMOND);
      double old=p.maxHealth();p.loadout.setPerk(0,"extra_health",7);p.loadout.setPerk(1,"quick_fire");p.loadout.setPerk(2,"fast_revive");p.applyPerkHealthChange(old);
    }
    // Acquisition froze movement. Restore the original native attribute; combat now runs normally.
    for(MobLifecycleService.Entry e:graph.combat().mobs().entries()){EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(e.plan.attributes.movement);}
    graph.players().transportGroup(Arrays.asList(actor,other),rule.stand);balance=actor.wallet.balance();
    result.addProperty("escape_game_fixture","Continues real closed-room79step acquisition. Funds/admin regeneration/safe source relocations were acquisition fixtures. Escape equips both players with base-identity Ultimate Zombie Zapper, diamond armor, Extra Health7/Quick Fire/Fast Revive as explicit loadout fixtures. Original native foe movement is restored; no enemy freeze, direct damage/kill, spawn quotas, timer or ammo mutations during battle. Clients aim and fire actual held NBT packets. At elapsed2300ticks the teammate is directly injured to verify a DOWNED participant remains included in victory. Not original-server balance or rendered-client acceptance.");
    result.add("native_escape_game_samples",samples);
  }
  private static void require(boolean b,String m){if(!b)throw new IllegalStateException(m);}
  private long now(){return graph.loop().clock().simulationTick();}
  private static long start(PrisonEscape e)throws Exception{Field f=PrisonEscape.class.getDeclaredField("start");f.setAccessible(true);return f.getLong(e);}
  private void collectEncounters()throws Exception{
    Object mobs=graph.combat().mobs();Field a=mobs.getClass().getDeclaredField("encounters"),b=mobs.getClass().getDeclaredField("removed");a.setAccessible(true);b.setAccessible(true);
    Map<String,Long> keys=(Map<String,Long>)a.get(mobs);Map<Long,?> removed=(Map<Long,?>)b.get(mobs);
    for(Map.Entry<String,Long> e:keys.entrySet())if(e.getKey().startsWith("prison/escape/")&&(graph.combat().mobs().entry(e.getValue())!=null||removed.containsKey(e.getValue()))){encountered.put(e.getValue(),e.getKey());if(e.getKey().endsWith("/warden"))wardens.add(e.getValue());}
  }
  public boolean step()throws Exception{
    elapsed++;require(actor.connected()&&other.connected(),"Escape game client disconnected");require(elapsed<3600,"Native escape game timed out stage"+stage);
    MatchStateMachine.State state=graph.loop().flow().state();
    require(state!=MatchStateMachine.State.LOST&&state!=MatchStateMachine.State.ABORTED,"Native escape ended "+state+" "+graph.loop().flow().terminalReason());
    collectEncounters();
    result.addProperty("native_escape_game_current",stage+"/elapsed"+(start<0?0:now()-start)+"/encounters"+encountered.size()+"/pending"+escape.pending());
    if(stage==0&&elapsed>=20){
      JsonObject p=new JsonObject();p.addProperty("step",4000);p.addProperty("tag","escape/terminal");p.addProperty("kind","block");p.addProperty("held_slot",1);p.addProperty("packets",1);p.addProperty("face",1);p.add("source",coords(rule.stand));p.add("block",coords(BlockPos.floor(rule.selection)));json("progression-client-plan.json",p);stage=1;return false;
    }
    if(stage==1){
      if(escape.state()==PrisonEscape.State.READY)return false;
      start=start(escape);require(actor.wallet.balance()==balance-rule.prices.get(graph.loop().flow().difficulty()),"Actual helicopter debit mismatch");
      for(BlockPos p:rule.sealCells)require(graph.world().collision().readBlock(p).id==101,"Native helicopter seal absent");
      initialRound=graph.loop().flow().round();frozenRoundTick=graph.loop().clock().roundTick();ordinaryPlanned=graph.loop().scheduler().remainingPlanned();
      result.addProperty("native_escape_purchase_price",rule.prices.get(graph.loop().flow().difficulty()));result.addProperty("native_escape_seal_blocks",rule.sealCells.size());stage=2;return false;
    }
    if(stage==2){
      if(state!=MatchStateMachine.State.WON&&elapsed%4==0)for(PlayerSession p:Arrays.asList(actor,other))aim(p);
      require(graph.loop().flow().round()==initialRound&&(state==MatchStateMachine.State.WON||graph.loop().scheduler().remainingPlanned()==ordinaryPlanned),"Ordinary waves advanced during helicopter escape");
      long age=now()-start;
      if(state!=MatchStateMachine.State.WON&&age>=2300&&!downedFixture){double applied=graph.life().damage(other.id,1000,0,now());if(applied>0){require(other.life()==PlayerSession.LifeState.DOWNED,"Failed downed escape setup");downedFixture=true;}}
      if(state!=MatchStateMachine.State.WON&&age>=2300)winningRosterObserved=actor.life()==PlayerSession.LifeState.ALIVE&&other.life()==PlayerSession.LifeState.DOWNED;
      if(elapsed%100==0){JsonObject o=new JsonObject();o.addProperty("age",age);o.addProperty("waves",escape.waves());o.addProperty("encounters",encountered.size());o.addProperty("pending",escape.pending());o.addProperty("actor_hp",actor.hp());o.addProperty("other_hp",other.hp());o.addProperty("ammo_a",actor.loadout.weapon(1).clip()+actor.loadout.weapon(1).reserve());o.addProperty("ammo_b",other.loadout.weapon(1).clip()+other.loadout.weapon(1).reserve());samples.add(o);json("escape-game-observation.json",result);}
      if(state!=MatchStateMachine.State.WON)return false;
      require(graph.loop().flow().terminalReason().equals("PRISON_ESCAPE"),"Native victory was not helicopter escape");
      require(age>=2400&&age<=2402&&escape.waves()==8&&encountered.size()>=161&&wardens.size()==1,"Native escape waves/Warden/timer incomplete: age="+age+" count="+encountered.size()+" warden="+wardens.size());
      // Normal terminal cleanup deliberately projects every participant DEAD; retain the last live roster observation.
      require(downedFixture&&winningRosterObserved,"Downed participant not retained before escape victory");
      result.addProperty("native_escape_game_observed_ticks",age);result.addProperty("native_escape_game_encounters",encountered.size());result.addProperty("native_escape_game_wardens",wardens.size());result.addProperty("native_escape_game_waves",escape.waves());result.addProperty("native_escape_downed_teammate_won",true);
      JsonArray keys=new JsonArray();for(String key:encountered.values())keys.add(key);result.add("native_escape_encounter_keys",keys);
      JsonObject disabled=new JsonObject();disabled.addProperty("enabled",false);json("combat-client-plan.json",disabled);stage=3;
    }
    if(stage==3){
      Optional<JsonObject> record=graph.records().resultView();if(!record.isPresent())return false;
      result.add("native_escape_match_record",record.get());result.addProperty("native_escape_game_validated",true);json("escape-game-observation.json",result);return true;
    }
    return false;
  }
  private void aim(PlayerSession p)throws Exception{
    JsonObject plan=new JsonObject();plan.addProperty("enabled",p.life()==PlayerSession.LifeState.ALIVE);plan.addProperty("weapon","zombie_zapper");plan.addProperty("interval_seconds",.12);plan.addProperty("held_slot",1);
    if(p.life()==PlayerSession.LifeState.ALIVE){
      List<Hostile> targets=new ArrayList<>(graph.combat().mobs().hostiles().values());targets.removeIf(h->!h.alive()||h.feet().distanceSquared(p.feet())>48*48);
      targets.sort(Comparator.comparingInt((Hostile h)->h.definition.boss()?1:0).thenComparingDouble(h->h.feet().distanceSquared(p.feet())));
      Vec3 eye=p.feet().add(new Vec3(0,1.62,0));Vec3 target=null;
      for(Hostile h:targets){Bounds b=h.bounds();Vec3 at=new Vec3((b.min.x+b.max.x)/2,b.min.y+(b.max.y-b.min.y)*.85,(b.min.z+b.max.z)/2);if(new RayQuery(graph.world().collision()).clear(eye,at)){target=at;break;}}
      if(target==null)plan.addProperty("enabled",false);else plan.add("target",coords(target));
    }
    json("combat-"+Bukkit.getPlayer(p.id).getName()+"-plan.json",plan);
  }
  private static JsonArray coords(Vec3 p){JsonArray a=new JsonArray();a.add(p.x);a.add(p.y);a.add(p.z);return a;}
  private static JsonArray coords(BlockPos p){return coords(new Vec3(p.x,p.y,p.z));}
  private static void json(String name,JsonObject p)throws Exception{Path f=Paths.get(name),t=Paths.get(name+".next");Files.write(t,p.toString().getBytes(StandardCharsets.UTF_8));Files.move(t,f,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}

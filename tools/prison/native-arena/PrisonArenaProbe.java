import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import io.github.tirededmaxer.zombies.world.PrisonTeleporterAccess;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.player.SkillInstance;
import io.github.tirededmaxer.zombies.weapon.PrisonTurrets;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Full production graph/managed-world ownership and adopted bodies; no player game is simulated. */
public final class PrisonArenaProbe extends JavaPlugin {
  private final JsonObject result=new JsonObject();
  private final List<MobLifecycleService.Entry> spawned=new ArrayList<>();
  private BukkitArenaGraph graph;private BukkitArenaFactory factory;private int elapsed,phase,stable;
  private final boolean playerTransport=Files.exists(Paths.get("player-transport.flag"));
  private final List<PlayerSession> passengers=new ArrayList<>();private long chargedAt=-1;private int setupTick;
  private final Vec3 sourcePad=new Vec3(51.5,72,9.5);
  private final boolean electrical=Files.exists(Paths.get("electrocution.flag"));
  private long hazardTick;private final Map<UUID,Double> hazardHp=new HashMap<>();
  private final Vec3 wetFeet=new Vec3(80.5,60,-11.5);
  private final boolean skillProbe=Files.exists(Paths.get("skills.flag"));
  private final boolean progressionProbe=Files.exists(Paths.get("progression.flag"));
  private PrisonProgressionProbe acquisition;
  private final boolean commerceProbe=Files.exists(Paths.get("commerce.flag"));
  private PrisonCommerceProbe commerce;
  private final boolean acquiredSecretProbe=Files.exists(Paths.get("acquired-secret.flag"));
  private PrisonSecretProbe acquiredSecret;
  private final boolean lifecycleProbe=Files.exists(Paths.get("lifecycle.flag"));
  private PrisonLifecycleProbe lifecycle;
  private final boolean escapeGameProbe=Files.exists(Paths.get("escape-game.flag"));
  private PrisonEscapeGameProbe escapeGame;
  private final boolean survivalGameProbe=Files.exists(Paths.get("survival-game.flag"));
  private PrisonSurvivalGameProbe survivalGame;
  private PlayerSession skillA,skillB;private final Vec3 skillStand=new Vec3(64.5,71,.5);
  private long skillTarget,skillGold;private double targetInitialHp,targetArmor;
  private long healingNextA,healingNextB;
  private PrisonTurrets.Turret firstTurret;private org.bukkit.entity.ArmorStand firstModel;
  private int questIndex;private long questGold;private List<PrisonTeleporterContent.Pad> questPads;
  private void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
  private static Object field(Object o,String name)throws Exception {Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
  public void onEnable(){new BukkitRunnable(){public void run(){try{step();}catch(Throwable failure){cancel();failed(failure);}}}.runTaskTimer(this,1,1);}
  private void step()throws Exception {
    if(++elapsed>(survivalGameProbe?90000:acquiredSecretProbe?18000:progressionProbe?9000:1800))throw new IllegalStateException("Native arena probe timed out in phase"+phase);
    if(skillProbe&&phase>=20&&graph!=null)for(MobLifecycleService.Entry e:graph.combat().mobs().entries()) {
      EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(0);
    }
    if(phase==0) {
      Object plugin=Bukkit.getPluginManager().getPlugin("Zombies");require(plugin!=null,"Missing production plugin");
      Object runtime=field(plugin,"runtime");if(runtime==null)return;
      factory=(BukkitArenaFactory)field(runtime,"factory");if(factory==null)return;
      Optional<BukkitArenaGraph> candidate=factory.graph("prison_1");if(!candidate.isPresent()||!candidate.get().ready())return;
      graph=candidate.get();ProfileSnapshot profile=graph.loop().profile();require(profile.id.equals("prison_v1"),"Wrong graph profile");
      require(graph.loop().flow().state()==MatchStateMachine.State.WAITING,"Graph not prepared/waiting");
      result.addProperty("graph_ready",true);result.addProperty("profile_revision",profile.revision);result.addProperty("managed_world",graph.world().world().getName());
      Set<UUID> actual=new HashSet<>();for(org.bukkit.entity.Entity entity:graph.world().world().getEntities())actual.add(entity.getUniqueId());
      int source=0;try(Reader r=Files.newBufferedReader(Paths.get("expected-source-entities.json"),StandardCharsets.UTF_8)) {
        for(JsonElement e:JsonParser.parseReader(r).getAsJsonArray()){require(actual.contains(UUID.fromString(e.getAsString())),"Source model missing: "+e.getAsString());source++;}
      }require(source==96,"Source model count changed");result.addProperty("source_model_uuids_retained",source);
      int chests=0;for(SpatialDefinition.ChestSite site:profile.spatial.chestSites.values())for(LegacyBlockState block:site.blocks){require(block.equals(graph.world().collision().readBlock(block.position)),"Graph scene overlay missing");chests++;}
      require(chests==12,"Wrong chest scene count");result.addProperty("actual_graph_chest_blocks",chests);
      require(graph.prisonTeleporters()!=null,"Native teleporters not attached");
      Set<String> opened=new HashSet<>(graph.regions().opened());long revision=graph.regions().revision();
      for(String region:profile.spatial.regions.keySet())graph.regions().unlock(region);
      PrisonTeleporterAccess pads=new PrisonTeleporterAccess(profile.prisonTeleporters,graph.world().collision(),graph.regions());
      int padCount=0,modelCount=0,blocks=0;
      for(PrisonTeleporterContent.Pad pad:profile.prisonTeleporters.pads.values()) {
        require(pads.usable(pad.id)&&pads.standingOn(pad.landing,pad.id),"Unsafe pad landing: "+pad.id);
        require(pads.guard(pad.landing,pad.id)==ReasonCode.OK,"Invisible/unreachable pad center: "+pad.id);
        require(!pads.standingOn(pad.landing.add(new Vec3(1.51,0,0)),pad.id),"Passenger bound leaked");padCount++;
        for(BlockPos block:pad.blocks){require(pad.id.equals(graph.prisonTeleporterAt(block)),"Pad block input missing");blocks++;}
        for(org.bukkit.entity.Entity e:graph.world().world().getEntities())if(pad.models.contains(e.getUniqueId())) {
          require(pad.id.equals(graph.prisonTeleporterEntity(e.getEntityId())),"Retained model input missing");modelCount++;
        }
      }
      require(pads.destinations().size()==6&&modelCount==72,"Incomplete native pad destinations/models");
      graph.regions().restore(opened,revision);
      result.addProperty("native_teleporter_centers",padCount);result.addProperty("native_teleporter_input_models",modelCount);result.addProperty("native_teleporter_input_blocks",blocks);
      graph.combat().mobs().startRound("normal",30);
      long now=graph.loop().clock().simulationTick();int i=0;
      for(String family:profile.mobs.keySet()) {
        Vec3 preferred=new Vec3(64.5+(i++%5)*1.2,71,.5);
        Long id=graph.combat().mobs().spawnEncounter("native-family/"+family,family,preferred,now);require(id!=null,"No safe native spawn for"+family);
        spawned.add(graph.combat().mobs().entry(id));
      }require(spawned.size()==35,"Wrong native family count");checkBodies();phase=1;return;
    }
    if(phase==1) {
      if(++stable<20)return;
      checkBodies();result.addProperty("native_body_stable_ticks",stable);result.addProperty("native_family_bodies",spawned.size());
      graph.combat().mobs().clearRound(graph.loop().clock().simulationTick());
      require(graph.combat().mobs().entries().isEmpty(),"Logical mob cleanup incomplete");
      for(MobLifecycleService.Entry e:spawned)require(graph.nativeMobs().entity(e.plan.id)==null,"Native body cleanup incomplete");
      result.addProperty("native_encounter_cleanup",true);
      if(playerTransport){phase=10;return;}factory.stopRoom("prison_1");phase=2;return;
    }
    if(phase==2) {
      if(factory.graph("prison_1").isPresent())return;
      result.addProperty("graph_retired",true);result.addProperty("status","passed");
      result.addProperty("native_player_game_validated",false);result.addProperty("client_render_validated",false);save();phase=3;Bukkit.shutdown();
    }
    if(phase==10) {
      org.bukkit.entity.Player a=Bukkit.getPlayerExact("PrisonProbeA"),b=Bukkit.getPlayerExact("PrisonProbeB");
      if(a==null||b==null)return;
      if(elapsed%20==0)for(org.bukkit.entity.Player p:Arrays.asList(a,b))
        if(!graph.loop().flow().roster().contains(p.getUniqueId())) {
          // Explicit admin-only room entrance; the public Prison selector stays unreleased.
          if(!p.hasPermission("zombies.admin"))p.addAttachment(this,"zombies.admin",true);
          Bukkit.dispatchCommand(p,"zombies join prison_1");
        }
      if(graph.life().players().size()!=2 || graph.loop().flow().roster().size()!=2)return;
      if(graph.loop().flow().state()!=MatchStateMachine.State.WAITING)return;
      if(Files.exists(Paths.get("difficulty.txt"))){String difficulty=new String(Files.readAllBytes(Paths.get("difficulty.txt")),StandardCharsets.UTF_8).trim();require(graph.loop().flow().difficulty(graph.loop().flow().leader(),difficulty)==ReasonCode.OK,"Native test difficulty selection rejected");result.addProperty("native_test_difficulty",difficulty);}
      Bukkit.dispatchCommand(Bukkit.getPlayer(graph.loop().flow().leader()),"zombies start");phase=11;return;
    }
    if(phase==11) {
      if(graph.loop().flow().state()!=MatchStateMachine.State.ROUND_ACTIVE)return;
      if(lifecycleProbe){lifecycle=new PrisonLifecycleProbe(graph,result);phase=45;return;}
      if(progressionProbe){acquisition=new PrisonProgressionProbe(graph,result);phase=40;return;}
      for(String region:graph.loop().profile().spatial.regions.keySet())if(!skillProbe||!region.equals("secret_room"))graph.regions().unlock(region);
      // Test setup only: bypass map unlocking/payment progression to isolate the physical input/transport.
      Field power=graph.economy().shops().getClass().getDeclaredField("powerOn");power.setAccessible(true);power.setBoolean(graph.economy().shops(),true);
      for(PlayerSession p:graph.life().players()) {
        require(p.life()==PlayerSession.LifeState.ALIVE&&p.wallet.balance()<=1000,"Invalid setup passenger");
        p.wallet.credit(1000-p.wallet.balance());passengers.add(p);
      }
      require(passengers.size()==2,"Missing live admitted passengers");graph.players().transportGroup(passengers,sourcePad);setupTick=elapsed;phase=12;return;
    }
    if(phase==12) {
      if(elapsed-setupTick<5)return;
      int entity=-1;
      for(org.bukkit.entity.Entity e:graph.world().world().getEntities())if("teleporter_shower_room".equals(graph.prisonTeleporterEntity(e.getEntityId()))){entity=e.getEntityId();break;}
      require(entity>=0,"Missing physical click model");
      JsonObject plan=new JsonObject();plan.addProperty("entity_id",entity);JsonArray at=new JsonArray();at.add(sourcePad.x);at.add(sourcePad.y);at.add(sourcePad.z);plan.add("source",at);
      Files.write(Paths.get("transport-client-plan.json"),plan.toString().getBytes(StandardCharsets.UTF_8));phase=13;return;
    }
    if(phase==13) {
      long now=graph.loop().clock().simulationTick();
      if(chargedAt<0) {
        if(graph.prisonTeleporters().chargingPads()==0)return;
        chargedAt=now;result.addProperty("transport_charge_observed_at",now);
        for(PlayerSession p:passengers)require(p.feet().equals(sourcePad),"Transport departed before charge");return;
      }
      if(graph.prisonTeleporters().chargingPads()!=0)return;
      require(now-chargedAt>=59 && now-chargedAt<=61,"Adopted charge delay changed");
      Vec3 destination=passengers.get(0).feet();require(!destination.equals(sourcePad),"No transport occurred");
      boolean known=false;for(PrisonTeleporterContent.Pad p:graph.loop().profile().prisonTeleporters.pads.values())if(p.landing.equals(destination))known=true;
      require(known,"Transport outside destination pad");
      long total=0;int charged=0;
      for(PlayerSession p:passengers) {
        require(p.feet().equals(destination),"Group split destinations");org.bukkit.entity.Player nativePlayer=Bukkit.getPlayer(p.id);
        require(nativePlayer!=null&&nativePlayer.getWorld()==graph.world().world(),"Passenger left owned world");
        org.bukkit.Location loc=nativePlayer.getLocation();require(new Vec3(loc.getX(),loc.getY(),loc.getZ()).equals(destination),"Native/logical destination mismatch");
        require(p.wallet.balance()==750||p.wallet.balance()==1000,"Unexpected teleporter debit");total+=p.wallet.balance();if(p.wallet.balance()==750)charged++;
      }
      require(total==1750&&charged==1,"Duplicate gesture charged twice or group members charged");
      result.addProperty("native_player_admission_count",2);result.addProperty("native_group_transported",2);result.addProperty("native_use_entity_input",true);
      result.addProperty("teleporter_total_debit",250);result.addProperty("adopted_charge_ticks_observed",now-chargedAt);
      verifyNativeRollback(destination);
      result.addProperty("native_player_transport_validated",true);result.addProperty("setup_fixture","Server-dispatched join/start; region unlock, power and wallets injected; source relocation through owned native transport. Right-click arrives from two real offline47 protocol connections; no renderer or whole match.");
      if(electrical) {
        require(graph.world().collision().readBlock(BlockPos.floor(wetFeet)).id==9,"Missing active native flood");
        for(PlayerSession p:passengers)hazardHp.put(p.id,p.hp());
        graph.players().transportGroup(passengers,wetFeet);hazardTick=now;phase=14;return;
      }
      if(skillProbe){
        skillA=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());skillB=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());
        graph.players().transportGroup(passengers,skillStand);setupTick=elapsed;phase=19;return;
      }
      factory.stopRoom("prison_1");phase=2;
    }
    if(phase==14) {
      long now=graph.loop().clock().simulationTick();if(now-hazardTick<25)return;
      for(PlayerSession p:passengers) {
        require(p.feet().equals(wetFeet),"Player authority rejected declared flooded water");
        require(Math.abs(p.hp()-(hazardHp.get(p.id)-4))<1e-9,"Wrong adopted native electrical damage");
      }
      graph.players().transportGroup(Collections.singletonList(passengers.get(1)),sourcePad);
      phase=16;return;
    }
    if(phase==16) {
      if(passengers.get(0).life()!=PlayerSession.LifeState.DOWNED)return;
      require(passengers.get(1).life()==PlayerSession.LifeState.ALIVE,"Dry teammate was harmed by electrical water");
      require(passengers.get(0).downAnchor().equals(wetFeet),"Electrical down anchor moved");
      result.addProperty("native_continuous_electrocution_down",true);
      Object boiler=field(graph,"prisonBoiler");boiler.getClass().getMethod("drain").invoke(boiler);
      require(graph.world().collision().readBlock(BlockPos.floor(wetFeet)).id==0,"Flood drain not applied");
      graph.players().transportGroup(Collections.singletonList(passengers.get(1)),wetFeet);
      for(PlayerSession p:passengers)hazardHp.put(p.id,p.hp());hazardTick=graph.loop().clock().simulationTick();phase=15;return;
    }
    if(phase==15) {
      long now=graph.loop().clock().simulationTick();if(now-hazardTick<25)return;
      for(PlayerSession p:passengers)require(p.hp()>=hazardHp.get(p.id),"Electrical damage continued after drain");
      result.addProperty("native_owned_flood_body_contact",2);result.addProperty("native_electrical_damage_per_player",4);
      result.addProperty("native_electrocution_stopped_after_drain",true);
      result.addProperty("electrocution_setup_fixture","Two admitted live players moved into configured native source water; adopted4HP after20tick grace, direct native drain then25ticks without further damage. No original damage/cadence or switch activation certified.");
      factory.stopRoom("prison_1");phase=2;
    }
    if(phase==19) {
      if(elapsed-setupTick<10)return;
      for(PlayerSession p:passengers)require(p.feet().distanceSquared(skillStand)<1e-8,"Skill setup pose not settled: "+p.id+"/"+p.feet());
      phase=20;
    }
    if(phase==20) {
      long now=graph.loop().clock().simulationTick();
      for(PlayerSession p:passengers){graph.life().heal(p.id,10000);Field ready=PlayerSession.class.getDeclaredField("damageReadyTick");ready.setAccessible(true);ready.setLong(p,0);}
      require(graph.life().damage(skillA.id,19,0,now)==19&&graph.life().damage(skillB.id,15,0,now)==15,"Skill HP setup failed");
      healingNextA=(Long)field(skillA,"nextRegenerationTick");healingNextB=(Long)field(skillB,"nextRegenerationTick");
      grantSkill("heal",1);phase=21;return;
    }
    if(phase==21) {
      long now=graph.loop().clock().simulationTick();if(skillA.loadout.skill().remaining(now)==0)return;
      long regenA=now<healingNextA?0:1+(now-healingNextA)/skillA.rules.regenIntervalTicks;
      long regenB=now<healingNextB?0:1+(now-healingNextB)/skillB.rules.regenIntervalTicks;
      require(skillA.hp()==Math.min(skillA.maxHealth(),17+regenA*skillA.rules.regenHp)&&skillB.hp()==Math.min(skillB.maxHealth(),13+regenB*skillB.rules.regenHp),"Native Heal HP mismatch: "+skillA.hp()+"/"+skillB.hp()+" at "+skillA.feet()+"/"+skillB.feet());
      require(skillA.loadout.skill().remaining(now)>=590,"Native Heal cooldown mismatch");result.addProperty("native_heal_self_hp",skillA.hp());result.addProperty("native_heal_teammate_hp",skillB.hp());
      result.addProperty("native_heal_self_skill_amount",16);result.addProperty("native_heal_teammate_skill_amount",8);result.addProperty("native_heal_independent_regen_count_a",regenA);result.addProperty("native_heal_independent_regen_count_b",regenB);
      Long id=graph.combat().mobs().spawnEncounter("skills/native-tank","Tank Zombie",new Vec3(64.5,71,4.5),now);require(id!=null,"No native skill target");skillTarget=id;
      MobLifecycleService.Entry target=graph.combat().mobs().entry(id);targetInitialHp=target.hostile.hp();targetArmor=target.plan.attributes.armor;skillGold=skillA.wallet.balance();
      grantSkill("lightning_rod",2);phase=22;return;
    }
    if(phase==22) {
      long now=graph.loop().clock().simulationTick();if(skillA.loadout.skill().remaining(now)==0)return;
      MobLifecycleService.Entry target=graph.combat().mobs().entry(skillTarget);require(target!=null,"Lightning target unexpectedly killed");
      double expected=io.github.tirededmaxer.zombies.combat.CombatMath.armor(80,targetArmor);
      require(Math.abs(target.hostile.hp()-(targetInitialHp-expected))<1e-8,"Native Lightning damage/armor mismatch");
      require(skillA.wallet.balance()==skillGold+50,"Lightning fixed Gold/duplicate mismatch");
      result.addProperty("native_lightning_damage",expected);result.addProperty("native_lightning_flat_gold",50);
      grantSkill("deployable_turret",3);phase=23;return;
    }
    if(phase==23) {
      Collection<PrisonTurrets.Turret> active=graph.prisonSkills().turrets().active();if(active.isEmpty())return;require(active.size()==1,"Duplicate skill created multiple turrets");
      firstTurret=active.iterator().next();firstModel=graph.prisonSkills().model(firstTurret.id);
      require(firstModel!=null&&firstModel.isValid()&&!firstModel.isDead()&&!firstModel.hasGravity(),"Native turret model missing");
      require(firstModel.getHelmet()!=null&&firstModel.getHelmet().getTypeId()==397&&firstModel.getHelmet().getDurability()==3,"Native turret head identity mismatch");
      require(skillA.loadout.skill().remaining(graph.loop().clock().simulationTick())>=1190,"Turret item cooldown not retained");phase=24;return;
    }
    if(phase==24) {
      if(graph.combat().mobs().entry(skillTarget)!=null)return;
      require(graph.nativeMobs().entity(skillTarget)==null,"Turret kill left native body");result.addProperty("native_turret_killed_armored_target",true);phase=25;return;
    }
    if(phase==25) {
      long now=graph.loop().clock().simulationTick();
      if(now<firstTurret.expiresAt){require(!firstModel.isDead(),"Turret expired before400ticks");return;}
      require(graph.prisonSkills().turrets().active().isEmpty()&&firstModel.isDead(),"Turret not removed at400ticks");result.addProperty("native_turret_lifetime_ticks",firstTurret.expiresAt-firstTurret.deployedAt);
      skillA.wallet.credit(5000);questGold=skillA.wallet.balance();questPads=new ArrayList<>(graph.loop().profile().prisonTeleporters.pads.values());questIndex=0;setupQuestPad();phase=30;return;
    }
    if(phase==30) {
      PrisonTeleporterContent.Pad pad=questPads.get(questIndex);boolean placed=false;
      for(PrisonTurrets.Turret turret:graph.prisonSkills().turrets().active())if(turret.owner.equals(skillA.id)&&turret.placement.equals(pad.landing))placed=true;
      if(!placed)return;int entity=-1;for(org.bukkit.entity.Entity e:graph.world().world().getEntities())if(pad.id.equals(graph.prisonTeleporterEntity(e.getEntityId()))){entity=e.getEntityId();break;}
      require(entity>=0,"Quest source model missing");JsonObject plan=new JsonObject();plan.addProperty("step",100+questIndex);plan.addProperty("entity_id",entity);
      JsonArray at=new JsonArray();at.add(pad.landing.x);at.add(pad.landing.y);at.add(pad.landing.z);plan.add("source",at);
      writePlan("teleporter-client-plan.json",plan);phase=31;return;
    }
    if(phase==31) {
      if(graph.prisonSkills().progress().visited(skillA.id)<questIndex+1)return;
      require(graph.prisonSkills().progress().quantum(skillA.id)==(questIndex==5),"Quantum unlocked before six pads");
      if(++questIndex<6){setupQuestPad();phase=30;return;}
      require(skillA.wallet.balance()==questGold-1500,"Six-pad teleport fees changed");result.addProperty("native_six_pad_turret_progress",6);result.addProperty("native_quest_teleport_debit",1500);
      graph.players().transportGroup(Collections.singletonList(skillA),new Vec3(99.5,64,-19.5));resetTurretCooldown();grantSkill("deployable_turret",99);phase=32;return;
    }
    if(phase==32) {
      if(!graph.prisonSkills().progress().secretOpen())return;
      require(graph.regions().isOpen("secret_room")&&graph.doors().physicallyOpen("door_stockage_secret"),"Secret room not physically/logically opened");
      int blocks=0;for(LegacyBlockState block:graph.loop().profile().spatial.doors.get("door_stockage_secret").opened){require(graph.world().collision().readBlock(block.position).equals(block),"Secret wall block not opened");blocks++;}
      require(blocks==12,"Secret wall block count changed");
      for(PrisonTurrets.Turret turret:graph.prisonSkills().turrets().active())if(turret.owner.equals(skillA.id))require(turret.quantum(),"Native Quantum tier did not propagate");
      result.addProperty("native_secret_wall_blocks_opened",blocks);result.addProperty("native_quantum_owner_tier",true);result.addProperty("native_three_skill_inputs_validated",true);
      result.addProperty("skills_setup_fixture","Two actual admitted clients; server grants skill instances and injures HP, freezes all foe movement to isolate skill damage; six-pad test resets turret owner cooldown between deployments and relocates buyer to each source pad. All skill/teleporter right-clicks are real duplicate protocol packets; actual400tick initial lifetime and60tick charges run normally. Secret room stays locked until its native wall mutation. No original radius/falloff/tier scope or full progression game certified.");
      factory.stopRoom("prison_1");phase=2;
    }
    if(phase==40&&acquisition.step()){
      if(survivalGameProbe){survivalGame=new PrisonSurvivalGameProbe(graph,result);phase=47;return;}
      if(escapeGameProbe){escapeGame=new PrisonEscapeGameProbe(graph,result);phase=46;return;}
      if(acquiredSecretProbe){acquiredSecret=new PrisonSecretProbe(graph,result);phase=42;return;}
      if(commerceProbe){commerce=new PrisonCommerceProbe(graph,result);phase=41;return;}
      factory.stopRoom("prison_1");phase=2;
    }
    if(phase==41&&commerce.step()){factory.stopRoom("prison_1");phase=2;}
    if(phase==42&&acquiredSecret.step()){
      if(commerceProbe){commerce=new PrisonCommerceProbe(graph,result);phase=41;return;}
      factory.stopRoom("prison_1");phase=2;
    }
    if(phase==45&&lifecycle.step()){factory.stopRoom("prison_1");phase=2;}
    if(phase==46&&escapeGame.step()){factory.stopRoom("prison_1");phase=2;}
    if(phase==47&&survivalGame.step()){factory.stopRoom("prison_1");phase=2;}
  }
  private void grantSkill(String skill,int step)throws Exception {
    SkillInstance owned=new SkillInstance(UUID.randomUUID(),graph.loop().profile().skills.get(skill));skillA.loadout.replaceSkill(owned);
    JsonObject plan=new JsonObject();plan.addProperty("step",step);plan.addProperty("skill",skill);plan.addProperty("yaw",0);plan.addProperty("pitch",0);
    plan.addProperty("instance",owned.id.toString());writePlan("skill-client-plan.json",plan);
  }
  private void writePlan(String name,JsonObject plan)throws Exception {
    java.nio.file.Path target=Paths.get(name),temporary=Paths.get(name+".next");Files.write(temporary,plan.toString().getBytes(StandardCharsets.UTF_8));
    Files.move(temporary,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
  }
  private void resetTurretCooldown()throws Exception {((Map<?,?>)field(graph.prisonSkills().turrets(),"readyAt")).clear();}
  private void setupQuestPad()throws Exception {
    graph.players().transportGroup(Collections.singletonList(skillA),questPads.get(questIndex).landing);resetTurretCooldown();grantSkill("deployable_turret",10+questIndex);
  }
  private void verifyNativeRollback(Vec3 original) {
    final UUID rejected=passengers.get(1).id;final int[] cancellations={0};
    org.bukkit.event.Listener listener=new org.bukkit.event.Listener(){};
    Bukkit.getPluginManager().registerEvent(org.bukkit.event.player.PlayerTeleportEvent.class,listener,
        org.bukkit.event.EventPriority.HIGHEST,(l,event)->{
          org.bukkit.event.player.PlayerTeleportEvent e=(org.bukkit.event.player.PlayerTeleportEvent)event;
          if(e.getPlayer().getUniqueId().equals(rejected)&&cancellations[0]==0){e.setCancelled(true);cancellations[0]++;}
        },this);
    boolean failed=false;
    try {graph.players().transportGroup(passengers,sourcePad);}
    catch(RuntimeException expected){failed=true;require(expected.getSuppressed().length==0,"Native rollback itself failed");}
    finally {org.bukkit.event.HandlerList.unregisterAll(listener);}
    require(failed&&cancellations[0]==1,"Native cancellation was not exercised");
    for(PlayerSession p:passengers) {
      require(p.feet().equals(original),"Failed transport changed logical group position");
      org.bukkit.Location at=Bukkit.getPlayer(p.id).getLocation();require(new Vec3(at.getX(),at.getY(),at.getZ()).equals(original),"Native group rollback split group");
    }
    result.addProperty("native_second_passenger_rejection_rollback",true);
  }
  private void checkBodies() {
    ProfileSnapshot profile=graph.loop().profile();
    for(MobLifecycleService.Entry entry:spawned) {
      EntityInsentient entity=graph.nativeMobs().entity(entry.plan.id);require(entity!=null&&!entity.dead,"Native body disappeared: "+entry.plan.mob);
      MobAppearance model=profile.mobAppearances.get(entry.plan.visual.id);
      require(entity.getBukkitEntity().getType().name().equals(model.entity.name()),"Wrong native body type: "+entry.plan.mob);
      if(entity instanceof EntityZombie)require(((EntityZombie)entity).isBaby()==model.baby,"Wrong native baby flag");
      require(Math.abs(entity.br()-entry.plan.attributes.armor)<1e-9,"Native/adopted armor disagree: "+entry.plan.mob);
      require(Math.abs(entity.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).getValue()-(entry.plan.definition.spawn.stationary?0:entry.plan.attributes.movement))<1e-8,"Movement modifiers leaked: "+entry.plan.mob);
      require(entity.getAttributeInstance(GenericAttributes.ATTACK_DAMAGE)==null||entity.getAttributeInstance(GenericAttributes.ATTACK_DAMAGE).getValue()==0,"Native attack not disabled");
      require(entry.hostile.hp()==entry.plan.attributes.health,"Initial custom HP changed outside combat");
      for(MobAppearance.Slot slot:MobAppearance.Slot.values()) {
        MobAppearance.Item expected=model.equipment.get(slot);ItemStack actual=entity.getEquipment(slot.nativeIndex);
        require(expected==null?actual==null:actual!=null&&Item.getId(actual.getItem())==expected.material.legacyId&&actual.getData()==expected.data,"Native equipment mismatch: "+entry.plan.mob+"/"+slot);
      }
      require(entity.width>0&&entity.length>0,"Invalid native dimensions");
    }
  }
  private void save()throws Exception{Files.write(Paths.get("native-arena-result.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result).getBytes(StandardCharsets.UTF_8));}
  private void failed(Throwable failure){failure.printStackTrace();result.addProperty("status","failed");result.addProperty("phase",phase);result.addProperty("error",failure.toString());try{if(graph!=null)graph.combat().mobs().clearRound(graph.loop().clock().simulationTick());if(factory!=null)factory.stopRoom("prison_1");save();}catch(Throwable cleanup){cleanup.printStackTrace();}Bukkit.shutdown();}
}

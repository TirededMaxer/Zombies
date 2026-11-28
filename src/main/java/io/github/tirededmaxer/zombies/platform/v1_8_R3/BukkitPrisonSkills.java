package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.Function;
import java.nio.charset.StandardCharsets;
import org.bukkit.*;
import org.bukkit.entity.ArmorStand;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftEntity;
import net.minecraft.server.v1_8_R3.NBTTagCompound;

/** Actual selected skill input, P6 damage, owned turret bodies and source-linked secret progress. */
public final class BukkitPrisonSkills implements AutoCloseable {
  private final BukkitArenaGraph graph;private final ProfileSnapshot profile;private final PrisonSkillRuntimeContent rule;
  private final Function<PlayerSession,ReasonCode> nativeGuard;private final Function<UUID,WeaponCombatService.Aim> aim;
  private final Function<Location,ArmorStand> spawner;
  private final PrisonHeal heal;private final PrisonLightning lightning;private final PrisonTurrets turrets;private final PrisonTurretProgress quest;
  private final Map<UUID,ArmorStand> models=new LinkedHashMap<>();private final Set<UUID> accepted=new HashSet<>();
  private static final class Effect {
    final UUID id;final String kind;final Vec3 from,to;
    Effect(UUID id,String kind,Vec3 from,Vec3 to){this.id=id;this.kind=kind;this.from=from;this.to=to;}
  }
  private final Deque<Effect> effects=new ArrayDeque<>();private final Deque<PrisonTurretProgress.Event> notices=new ArrayDeque<>();
  private boolean closed;
  public BukkitPrisonSkills(BukkitArenaGraph graph,TransactionService ledger,Function<PlayerSession,ReasonCode> guard,
      Function<UUID,WeaponCombatService.Aim> aim,Function<Location,ArmorStand> spawner) {
    this.graph=graph;this.profile=graph.loop().profile();rule=Objects.requireNonNull(profile.prisonSkillRuntime);
    this.nativeGuard=guard;this.aim=aim;this.spawner=spawner;
    heal=new PrisonHeal(graph.loop().matchId(),profile,graph.life(),ledger,new PrisonHeal.Port(){
      public ReasonCode guard(PlayerSession p,long connection){return current(p,connection);}
      public boolean inHealingRange(PlayerSession a,PlayerSession b){return a.feet().distanceSquared(b.feet())<=rule.healRadius*rule.healRadius;}
    });
    lightning=new PrisonLightning(graph.loop().matchId(),profile,graph.life(),ledger,new PrisonLightning.Port(){
      public ReasonCode guard(PlayerSession p,long connection){return current(p,connection);}
      public Hostile target(PlayerSession p){WeaponCombatService.Aim a=aim.apply(p.id);List<RayQuery.HostileHit> hits=rays().hostiles(a.eye,a.direction,rule.aimRange,0,hostiles(),b->false);return hits.isEmpty()?null:hits.get(0).hostile;}
      public Collection<Hostile> hostiles(){return graph.combat().mobs().hostiles().values();}
      public boolean visible(Vec3 at,Hostile enemy){return rays().clear(at.add(new Vec3(0,1,0)),center(enemy));}
      public boolean doubleGold(){return graph.economy().powerups().doubleGold(graph.loop().clock().simulationTick());}
      public void damage(UUID cast,UUID owner,long target,double hp,long tick){graph.combat().prisonAbility(owner,target,hp,"LIGHTNING");}
      public void effect(UUID cast,Vec3 at){effects.add(new Effect(cast,"lightning",at,at));}
    });
    quest=new PrisonTurretProgress(profile.prisonTeleporters.pads.keySet(),new PrisonTurretProgress.Port(){
      public boolean onPad(Vec3 placement,String id){return new PrisonTeleporterAccess(profile.prisonTeleporters,graph.world().collision(),graph.regions()).standingOn(placement,id);}
      public boolean nearSecretWall(Vec3 placement){
        if(!graph.regions().isOpen("stockage")||!"stockage".equals(graph.regions().regionAt(placement)))return false;
        SpatialDefinition.Door wall=profile.spatial.doors.get("door_stockage_secret");
        for(LegacyBlockState block:wall.closed)if(block.position.center().distanceSquared(placement.add(new Vec3(0,1,0)))<=9)return true;
        return false;
      }
      public void openSecretWall(){graph.doors().unlockAutomatically("secret_room");}
    });
    turrets=new PrisonTurrets(graph.loop().matchId(),profile.prisonTurret,graph.life(),ledger,new PrisonTurrets.Port(){
      public ReasonCode guard(PlayerSession p,Vec3 at){
        ReasonCode r=current(p,graph.loop().connectionGeneration(p.id));if(r!=ReasonCode.OK)return r;
        SkillInstance skill=p.loadout.skill();if(p.loadout.selectedSlot()!=4||skill==null||!skill.definition.id.equals("deployable_turret"))return ReasonCode.INVALID_ITEM;
        if(!at.equals(p.feet())||!graph.regions().isOpen(graph.regions().regionAt(at)))return ReasonCode.NOT_ACCESSIBLE;
        return StandingSpace.safe(graph.world().collision(),at,.6,1.975)?ReasonCode.OK:ReasonCode.NO_SAFE_POSITION;
      }
      public boolean quantum(UUID owner){return quest.quantum(owner);}
      public Collection<Hostile> hostiles(){return graph.combat().mobs().hostiles().values();}
      public boolean visible(PrisonTurrets.Turret t,Hostile h){return rays().clear(t.placement.add(new Vec3(0,1.6,0)),center(h));}
      public void spawn(PrisonTurrets.Turret t){spawnModel(t);}
      public void fire(PrisonTurrets.Turret t,Hostile target,double hp,long tick){
        graph.combat().prisonAbility(t.owner,target.id,hp,"TURRET");
        UUID id=UUID.nameUUIDFromBytes((t.id+"/"+tick).getBytes(StandardCharsets.UTF_8));effects.add(new Effect(id,"turret",t.placement.add(new Vec3(0,1.6,0)),center(target)));
      }
      public void remove(PrisonTurrets.Turret t){removeModel(t.id);}
    });
  }
  private static void primary(){Checks.require(Bukkit.isPrimaryThread(),"Prison skills off server thread");}
  private RayQuery rays(){return new RayQuery(graph.world().collision());}
  private static Vec3 center(Hostile h){Bounds b=h.bounds();return b.min.add(b.max).scale(.5);}
  private ReasonCode current(PlayerSession actor,long connection){
    primary();if(closed)return ReasonCode.WRONG_STATE;
    if(!graph.loop().currentConnection(actor.id,connection))return ReasonCode.STALE_SESSION;
    return nativeGuard.apply(actor);
  }
  public ReasonCode use(LegacyPacketSender.Frame frame,UUID request,UUID instance) {
    primary();if(closed||!graph.displays().current(frame))return ReasonCode.STALE_SESSION;
    io.github.tirededmaxer.zombies.match.MatchStateMachine.State state=graph.loop().flow().state();
    if(state!=io.github.tirededmaxer.zombies.match.MatchStateMachine.State.ROUND_ACTIVE&&state!=io.github.tirededmaxer.zombies.match.MatchStateMachine.State.INTERMISSION)return ReasonCode.WRONG_STATE;
    Checks.require(graph.loop().phase()==io.github.tirededmaxer.zombies.match.ArenaEventLoop.Phase.P5,"Skill outside P5");
    PlayerSession actor=graph.life().player(frame.viewer);ReasonCode guarded=current(actor,frame.connection);if(guarded!=ReasonCode.OK)return guarded;
    SkillInstance skill=actor.loadout.skill();if(actor.loadout.selectedSlot()!=4||skill==null||!skill.id.equals(instance))return ReasonCode.INVALID_ITEM;
    long tick=graph.loop().clock().simulationTick();TransactionService.Receipt result;
    switch(skill.definition.id) {
      case "heal":result=heal.use(request,actor,frame.connection,instance,tick,true);break;
      case "lightning_rod":result=lightning.use(request,actor,frame.connection,instance,tick,true);break;
      case "deployable_turret":result=turrets.deploy(request,actor,actor.feet(),tick,true);break;
      default:return ReasonCode.INVALID_ITEM;
    }
    if(result.accepted()&&accepted.add(request)) {
      if(skill.definition.id.equals("heal"))effects.add(new Effect(request,"heal",actor.feet(),actor.feet()));
      else if(skill.definition.id.equals("deployable_turret"))skill.retainCooldown(tick+profile.prisonTurret.cooldownTicks);
      graph.life().cancelRescue(actor.id,"rescue.cancelled");
    }
    return result.reason;
  }
  public void charged(String pad,long tick){primary();if(!closed)quest.charged(pad,turrets.active(),tick);}
  public PrisonTurrets turrets(){return turrets;}
  public PrisonTurretProgress progress(){return quest;}
  public ArmorStand model(UUID id){return models.get(id);}
  public void combat(long tick,boolean active) {
    primary();if(closed)return;
    if(active){lightning.resolve(tick);turrets.tick(tick);}
    // Lifetime/cooldown and tier state continue across ordinary intermissions too.
    else turrets.tick(tick);
    for(PrisonTurrets.Turret t:turrets.active()) {
      quest.deployed(t);ArmorStand stand=models.get(t.id);Checks.require(stand!=null&&!stand.isDead(),"Turret model disappeared");
      stand.setCustomName("");
      Hostile target=graph.combat().mobs().hostiles().get(t.target());
      if(target!=null) {
        Vec3 d=center(target).subtract(t.placement.add(new Vec3(0,1.6,0)));Location at=stand.getLocation();
        at.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));Checks.require(stand.teleport(at),"Turret facing refused");
        stand.setHeadPose(new org.bukkit.util.EulerAngle(-Math.atan2(d.y,Math.hypot(d.x,d.z)),0,0));
      }
    }
    for(PlayerSession p:graph.life().players()) {
      SkillInstance s=p.loadout.skill();if(s!=null&&s.definition.id.equals("deployable_turret"))s.retainCooldown(tick+turrets.cooldownRemaining(p.id,tick));
    }
  }
  private void spawnModel(PrisonTurrets.Turret turret) {
    ArmorStand stand=spawner.apply(new Location(graph.world().world(),turret.placement.x,turret.placement.y,turret.placement.z));models.put(turret.id,stand);
    try {
      Checks.require(stand!=null&&!stand.isDead()&&stand.isValid(),"Native turret registration rejected");
      stand.setGravity(false);stand.setVisible(true);stand.setArms(false);stand.setBasePlate(false);stand.setMarker(false);stand.setRemoveWhenFarAway(false);
      stand.setCustomNameVisible(false);stand.setCustomName("");
      LegacyPacketSender.Frame f=new LegacyPacketSender.Frame(turret.owner,graph.world().world().getUID(),turret.match,1,1);
      ItemView.Skin skin=new ItemView.Skin(turret.id,"turret",Collections.singletonList(new ItemView.Skin.Texture(rule.turretTexture,null)));
      ItemView item=new ItemView(UiContent.Material.SKULL_ITEM,3,1,"",Collections.emptyList(),Collections.emptyMap(),new ItemView.Identity(f,ItemView.Kind.HEAD,turret.id),null,0,skin,null,null,Collections.emptyList());
      stand.setHelmet(NativeUiItems.stack(item));net.minecraft.server.v1_8_R3.Entity entity=((CraftEntity)stand).getHandle();
      NBTTagCompound nbt=new NBTTagCompound();entity.e(nbt);nbt.setBoolean("Invulnerable",true);nbt.setBoolean("Silent",true);nbt.setInt("DisabledSlots",0x1F1F1F);entity.f(nbt);
    }catch(RuntimeException failure){removeModel(turret.id);throw failure;}
  }
  private void removeModel(UUID id){ArmorStand stand=models.get(id);if(stand==null)return;stand.remove();Checks.require(stand.isDead()||!stand.isValid(),"Turret native removal failed");models.remove(id);}
  public void publish(BukkitArenaGraph.Presentation output) {
    primary();while(!effects.isEmpty()){Effect e=effects.peek();output.prisonSkillEffect(e.id,e.kind,e.from,e.to);effects.remove();}
    notices.addAll(quest.drainEvents());while(!notices.isEmpty()) {
      PrisonTurretProgress.Event e=notices.peek();
      for(PlayerSession p:graph.life().players())if(e.kind.equals("secret")||p.id.equals(e.owner)) {
        LegacyPacketSender.Frame f=graph.displays().frame(p.id,graph.loop().connectionGeneration(p.id));
        if(f!=null&&graph.displays().current(f))graph.displays().hud().chat(f,"turret/"+e.owner+"/"+e.kind+"/"+e.count,"prison.turret."+e.kind,
            Collections.singletonMap("count",TextCatalog.Value.plain(Integer.toString(e.count))));
      }
      notices.remove();
    }
  }
  public void close(){primary();if(closed)return;heal.terminate();lightning.terminate();turrets.terminate();quest.terminate();effects.clear();notices.clear();accepted.clear();closed=true;}
}

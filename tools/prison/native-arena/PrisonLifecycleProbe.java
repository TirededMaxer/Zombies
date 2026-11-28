import io.github.tirededmaxer.zombies.core.*;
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
import org.bukkit.entity.ArmorStand;

/** Real socket quit/relogin and owned deployment lifetime; skill grants are explicit fixtures. */
public final class PrisonLifecycleProbe {
  private final BukkitArenaGraph graph;private final JsonObject result;private final PlayerSession actor,other;
  private final long connection;private int stage,elapsed,started;private PrisonTurrets.Turret turret;private ArmorStand model;
  private SkillInstance replacement;
  public PrisonLifecycleProbe(BukkitArenaGraph graph,JsonObject result)throws Exception{
    this.graph=graph;this.result=result;actor=graph.life().player(Bukkit.getPlayerExact("PrisonProbeA").getUniqueId());other=graph.life().player(Bukkit.getPlayerExact("PrisonProbeB").getUniqueId());
    connection=graph.loop().connectionGeneration(actor.id);
    for(PlayerSession p:Arrays.asList(actor,other))graph.life().toggleAdminRegeneration(p.id,now());
    actor.loadout.replaceSkill(new SkillInstance(UUID.randomUUID(),graph.loop().profile().skills.get("deployable_turret")));
    result.addProperty("lifecycle_fixture","Two actually admitted47clients start round1. Skill instance grants/replacement, admin regeneration and frozen foes isolate lifecycle; no acquired-skill/full-game/renderer claim. Both deployment attempts are actual duplicate air-use packets. The actor socket closes and reconnects with a fresh login; production durable recovery performs dead rebind, without direct LifeStateMachine.disconnect/reconnect calls. Deployed turret lifetime and owner cooldown are not reset.");
  }
  private long now(){return graph.loop().clock().simulationTick();}
  private static void require(boolean b,String m){if(!b)throw new IllegalStateException(m);}
  public boolean step()throws Exception{
    elapsed++;require(other.connected()&&other.life()==PlayerSession.LifeState.ALIVE,"Surviving teammate lost");
    require(elapsed<1600,"Native lifecycle timed out stage="+stage);
    for(MobLifecycleService.Entry e:graph.combat().mobs().entries()){EntityInsentient body=graph.nativeMobs().entity(e.plan.id);if(body!=null)body.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED).setValue(0);}
    result.addProperty("native_lifecycle_current",stage);if(elapsed%20==0)json("lifecycle-observation.json",result);
    if(stage==0&&elapsed>=20){skill(3000);stage=1;return false;}
    if(stage==1){
      for(PrisonTurrets.Turret t:graph.prisonSkills().turrets().active())if(t.owner.equals(actor.id))turret=t;
      if(turret==null)return false;model=graph.prisonSkills().model(turret.id);require(model!=null&&model.isValid(),"Deployed lifecycle model absent");
      replacement=new SkillInstance(UUID.randomUUID(),graph.loop().profile().skills.get("deployable_turret"));actor.loadout.replaceSkill(replacement);stage=2;started=elapsed;return false;
    }
    if(stage==2&&elapsed-started>=20){require(replacement.remaining(now())>0,"Replacement lost owner cooldown");skill(3001);stage=3;started=elapsed;return false;}
    if(stage==3){
      Path ack=Paths.get("lifecycle-skill-ack.json");if(!Files.exists(ack)||JsonParser.parseString(new String(Files.readAllBytes(ack),StandardCharsets.UTF_8)).getAsJsonObject().get("step").getAsInt()!=3001||elapsed-started<30)return false;
      require(graph.prisonSkills().turrets().active().size()==1&&model.isValid(),"Replacement bypassed native owner cooldown");
      result.addProperty("native_replacement_turret_cooldown_retained",true);command("disconnect");stage=4;return false;
    }
    if(stage==4){
      if(actor.connected())return false;
      require(actor.life()==PlayerSession.LifeState.DEAD&&actor.loadout.skill()==replacement,"Actual disconnect did not retain stopped skill until rebind");
      require(now()<turret.expiresAt&&model.isValid(),"Owned turret disappeared on disconnect");result.addProperty("native_disconnected_owner_turret_continues",true);command("reconnect");stage=5;return false;
    }
    if(stage==5){
      if(!actor.connected()||Bukkit.getPlayer(actor.id)==null)return false;
      long next=graph.loop().connectionGeneration(actor.id);if(next<=connection)return false;
      LegacyPacketSender.Frame frame=graph.displays().frame(actor.id,next);if(frame==null||!graph.displays().current(frame))return false;
      require(actor.life()==PlayerSession.LifeState.DEAD&&actor.loadout.skill()==null,"Native rebind must stay DEAD and clear skill");
      require(graph.prisonSkills().turrets().cooldownRemaining(actor.id,now())>0,"Rejoin reset owner turret cooldown");
      result.addProperty("native_reconnect_cleared_skill_stayed_dead",true);result.addProperty("native_reconnect_old_generation",connection);result.addProperty("native_reconnect_new_generation",next);stage=6;return false;
    }
    if(stage==6){
      if(now()<turret.expiresAt){require(model.isValid(),"Native owner turret expired early");return false;}
      if(model.isValid())return false;
      require(graph.prisonSkills().turrets().active().isEmpty(),"Native turret remains after lifetime");
      result.addProperty("native_disconnected_turret_lifetime_ticks",turret.expiresAt-turret.deployedAt);result.addProperty("native_skill_lifecycle_validated",true);return true;
    }
    return false;
  }
  private void skill(int step)throws Exception{JsonObject p=new JsonObject();p.addProperty("step",step);p.addProperty("skill","deployable_turret");p.addProperty("instance",actor.loadout.skill().id.toString());p.addProperty("yaw",0);p.addProperty("pitch",0);json("skill-client-plan.json",p);}
  private void command(String action)throws Exception{JsonObject p=new JsonObject();p.addProperty("target","PrisonProbeA");p.addProperty("action",action);json("lifecycle-client-plan.json",p);}
  private static void json(String name,JsonObject p)throws Exception{Path f=Paths.get(name),t=Paths.get(name+".next");Files.write(t,p.toString().getBytes(StandardCharsets.UTF_8));Files.move(t,f,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}

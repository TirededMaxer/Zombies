package io.github.tirededmaxer.zombies.weapon;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.combat.Hostile;
import java.util.*;

/** Validated P5 cast commits once; immutable cast resolves in the arena combat phase. */
public final class PrisonLightning {
  public interface Port {
    ReasonCode guard(PlayerSession actor,long connection);
    Hostile target(PlayerSession actor);
    Collection<Hostile> hostiles();
    boolean visible(Vec3 center,Hostile target);
    boolean doubleGold();
    void damage(UUID cast,UUID owner,long target,double damage,long tick);
    void effect(UUID cast,Vec3 center);
  }
  private static final class Cast {
    final UUID id,owner;final Vec3 center;final Map<Long,Double> damage;
    Cast(UUID id,UUID owner,Vec3 center,Map<Long,Double> damage){this.id=id;this.owner=owner;this.center=center;this.damage=damage;}
  }
  private final Thread thread=Thread.currentThread();
  private final UUID match;private final ProfileSnapshot profile;private final LifeStateMachine life;private final TransactionService ledger;private final Port port;
  private final Map<UUID,Cast> pending=new LinkedHashMap<>();private boolean closed;
  public PrisonLightning(UUID match,ProfileSnapshot profile,LifeStateMachine life,TransactionService ledger,Port port) {
    this.match=match;this.profile=profile;this.life=life;this.ledger=ledger;this.port=port;
    Checks.require(profile.id.equals("prison_v1")&&profile.prisonSkillRuntime!=null&&profile.skills.containsKey("lightning_rod"),"Missing Prison lightning rules");
  }
  private void primary(){Checks.require(Thread.currentThread()==thread,"Lightning off owner thread");}
  public TransactionService.Receipt use(UUID request,PlayerSession actor,long connection,UUID instance,long tick,boolean allowed) {
    primary();Checks.require(tick>=0,"Invalid lightning tick");
    return ledger.execute(request,match+"/lightning/"+actor.id+"/"+connection+"/"+instance,actor.wallet,0,new TransactionService.Mutation(){
      SkillInstance skill;SkillInstance.Snapshot before;Cast cast;
      public ReasonCode validate() {
        if(closed||!allowed)return ReasonCode.WRONG_STATE;
        if(!life.players().contains(actor))return ReasonCode.STALE_SESSION;
        if(!actor.connected()||actor.permanentlyLeft()||actor.life()!=PlayerSession.LifeState.ALIVE)return ReasonCode.NOT_ALIVE;
        ReasonCode guard=port.guard(actor,connection);if(guard!=ReasonCode.OK)return guard;
        skill=actor.loadout.skill();if(actor.loadout.selectedSlot()!=4||skill==null||!skill.id.equals(instance)||skill.definition!=profile.skills.get("lightning_rod"))return ReasonCode.INVALID_ITEM;
        if(skill.remaining(tick)>0)return ReasonCode.COOLDOWN;
        Hostile primary=port.target(actor);if(primary==null||!primary.alive())return ReasonCode.NO_TARGETS;
        Vec3 center=primary.feet();Map<Long,Double> hits=new LinkedHashMap<>();PrisonSkillRuntimeContent r=profile.prisonSkillRuntime;
        for(Hostile enemy:port.hostiles()) {
          double distance=Math.sqrt(center.distanceSquared(enemy.feet()));
          if(enemy.alive()&&(enemy==primary||distance<=r.lightningRadius&&port.visible(center,enemy)))
            hits.put(enemy.id,enemy==primary?r.maxDamage:r.maxDamage-(r.maxDamage-r.edgeDamage)*distance/r.lightningRadius);
        }
        if(!hits.containsKey(primary.id))return ReasonCode.INVALID_TARGET;
        cast=new Cast(request,actor.id,center,hits);return ReasonCode.OK;
      }
      public void commit(){before=skill.snapshot();Checks.require(skill.use(tick)==ReasonCode.OK,"Lightning cooldown changed");pending.put(request,cast);actor.wallet.credit(profile.prisonSkillRuntime.lightningGold*(port.doubleGold()?2L:1L));}
      public void rollback(){pending.remove(request);if(before!=null)skill.undo(before);}
    });
  }
  public void resolve(long tick) {
    primary();if(closed)return;
    for(Cast cast:new ArrayList<>(pending.values())) {
      pending.remove(cast.id);
      for(Map.Entry<Long,Double> hit:cast.damage.entrySet())port.damage(cast.id,cast.owner,hit.getKey(),hit.getValue(),tick);
      port.effect(cast.id,cast.center);
    }
  }
  public void terminate(){primary();closed=true;pending.clear();}
}

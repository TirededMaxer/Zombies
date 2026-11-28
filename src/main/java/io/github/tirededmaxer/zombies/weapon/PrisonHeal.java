package io.github.tirededmaxer.zombies.weapon;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** Heal Skill HP/cooldown transaction. The adapter must supply measured proximity rules. */
public final class PrisonHeal {
  public interface Port {
    /** Actual connection, input phase, pose and arena guards. */
    ReasonCode guard(PlayerSession actor,long connection);
    /** Source radius/occlusion is unresolved; no arbitrary default is provided. */
    boolean inHealingRange(PlayerSession actor,PlayerSession teammate);
  }

  private final Thread thread=Thread.currentThread();
  private final UUID match;
  private final LifeStateMachine life;
  private final TransactionService transactions;
  private final Port port;
  private final io.github.tirededmaxer.zombies.definition.SkillDefinition definition;
  private boolean closed;

  public PrisonHeal(UUID match,ProfileSnapshot profile,LifeStateMachine life,
      TransactionService transactions,Port port) {
    Checks.require(profile.id.equals("prison_v1") && profile.skills.containsKey("heal"),
        "Heal requires the Prison skill profile");
    this.match=Objects.requireNonNull(match);this.life=Objects.requireNonNull(life);
    this.transactions=Objects.requireNonNull(transactions);this.port=Objects.requireNonNull(port);
    definition=profile.skills.get("heal");
  }

  private void primary(){Checks.require(Thread.currentThread()==thread,"Heal off owner thread");}

  public TransactionService.Receipt use(UUID request,PlayerSession actor,long connection,
      UUID instance,long tick,boolean allowed) {
    primary();Checks.require(tick>=0,"Invalid heal tick");Objects.requireNonNull(instance);
    return transactions.execute(request,match+"/heal/"+actor.id+"/"+connection+"/"+instance,
        actor.wallet,0,new TransactionService.Mutation() {
      SkillInstance skill;
      LifeStateMachine.Snapshot before;
      SkillInstance.Snapshot cooldown;
      public ReasonCode validate(){
        if(closed || !allowed)return ReasonCode.WRONG_STATE;
        if(!life.players().contains(actor))return ReasonCode.STALE_SESSION;
        if(!actor.connected() || actor.permanentlyLeft()
            || actor.life()!=PlayerSession.LifeState.ALIVE)return ReasonCode.NOT_ALIVE;
        ReasonCode guarded=port.guard(actor,connection);
        if(guarded!=ReasonCode.OK)return guarded;
        skill=actor.loadout.skill();
        if(actor.loadout.selectedSlot()!=4 || skill==null || !skill.id.equals(instance)
            || skill.definition!=definition)return ReasonCode.INVALID_ITEM;
        return skill.remaining(tick)>0?ReasonCode.COOLDOWN:ReasonCode.OK;
      }
      public void commit(){
        before=life.snapshot();cooldown=skill.snapshot();
        Checks.require(skill.use(tick)==ReasonCode.OK,"Heal cooldown changed during commit");
        life.heal(actor.id,16);
        for(PlayerSession teammate:life.players())
          if(teammate!=actor && teammate.connected() && !teammate.permanentlyLeft()
              && teammate.life()==PlayerSession.LifeState.ALIVE
              && port.inHealingRange(actor,teammate))life.heal(teammate.id,8);
      }
      public void rollback(){
        if(before!=null)life.undo(before);
        if(cooldown!=null)skill.undo(cooldown);
      }
    });
  }

  public void terminate(){primary();closed=true;}
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.PrisonHeal;
import java.util.*;
import org.junit.Test;

/** Actual HP/cooldown transactions, with an explicit artificial proximity predicate. */
public class PrisonHealTest {
  static class Fixture implements PrisonHeal.Port {
    final ProfileSnapshot profile=PrisonSkillPrizeTest.profile();
    final PlayerSession a=DomainFixtures.player(1,new Vec3(0,70,0),profile);
    final PlayerSession b=DomainFixtures.player(2,new Vec3(1,70,0),profile);
    final LifeStateMachine life=DomainFixtures.life(a,b);
    final SkillInstance skill=new SkillInstance(UUID.randomUUID(),profile.skills.get("heal"));
    final PrisonHeal heal=new PrisonHeal(new UUID(9,1),profile,life,new TransactionService(),this);
    boolean nearby=true,failRange;
    ReasonCode guard=ReasonCode.OK;
    Fixture() throws Exception {a.loadout.replaceSkill(skill);a.loadout.select(4);}
    public ReasonCode guard(PlayerSession p,long connection){return connection==1?guard:ReasonCode.STALE_SESSION;}
    public boolean inHealingRange(PlayerSession a,PlayerSession b){
      if(failRange)throw new IllegalStateException("geometry lookup failed");
      return nearby;
    }
    TransactionService.Receipt use(long tick){return use(UUID.randomUUID(),tick);}
    TransactionService.Receipt use(UUID request,long tick){return heal.use(request,a,1,skill.id,tick,true);}
    void hurt(){life.damage(a.id,19,0,1000);life.damage(b.id,15,0,1000);}
  }

  @Test public void restoresSourceAmountsAndPreservesDamageTimers() throws Exception {
    Fixture f=new Fixture();f.hurt();assertTrue(f.use(1000).accepted());
    assertEquals(17,f.a.hp(),0);assertEquals(13,f.b.hp(),0);
    assertEquals(1000,f.a.lastPositiveDamageTick());assertEquals(1000,f.b.lastPositiveDamageTick());
    assertEquals(600,f.skill.remaining(1000));assertEquals(0,f.a.wallet.balance());
  }

  @Test public void capsAtActualMaximumAndDoesNotHealAnOutOfRangeTeammate() throws Exception {
    Fixture f=new Fixture();f.life.damage(f.a.id,2,0,1000);f.life.damage(f.b.id,15,0,1000);
    f.nearby=false;assertTrue(f.use(1000).accepted());
    assertEquals(f.a.maxHealth(),f.a.hp(),0);assertEquals(5,f.b.hp(),0);
  }

  @Test public void replayAndCooldownCannotHealAgain() throws Exception {
    Fixture f=new Fixture();f.hurt();UUID request=UUID.randomUUID();
    assertTrue(f.use(request,1000).accepted());assertTrue(f.use(request,1000).accepted());
    assertEquals(17,f.a.hp(),0);assertEquals(13,f.b.hp(),0);
    assertEquals(ReasonCode.COOLDOWN,f.use(1599).reason);
    assertTrue(f.use(1600).accepted());assertEquals(20,f.a.hp(),0);assertEquals(20,f.b.hp(),0);
  }

  @Test public void staleConnectionsInstancesSlotsAndWrongPhaseDoNotConsumeCooldown() throws Exception {
    Fixture f=new Fixture();f.hurt();
    assertEquals(ReasonCode.STALE_SESSION,
        f.heal.use(UUID.randomUUID(),f.a,2,f.skill.id,1000,true).reason);
    assertEquals(ReasonCode.INVALID_ITEM,
        f.heal.use(UUID.randomUUID(),f.a,1,UUID.randomUUID(),1000,true).reason);
    f.a.loadout.select(1);assertEquals(ReasonCode.INVALID_ITEM,f.use(1000).reason);
    f.a.loadout.select(4);
    assertEquals(ReasonCode.WRONG_STATE,
        f.heal.use(UUID.randomUUID(),f.a,1,f.skill.id,1000,false).reason);
    assertEquals(0,f.skill.remaining(1000));assertEquals(1,f.a.hp(),0);
  }

  @Test public void downedOrDisconnectedTeammatesAreNotRevived() throws Exception {
    Fixture f=new Fixture();f.hurt();f.life.damage(f.b.id,1000,0,2000);
    assertEquals(PlayerSession.LifeState.DOWNED,f.b.life());assertTrue(f.use(2000).accepted());
    assertEquals(PlayerSession.LifeState.DOWNED,f.b.life());assertEquals(1,f.b.hp(),0);
    Fixture disconnected=new Fixture();disconnected.hurt();disconnected.life.disconnect(disconnected.b.id,false);
    double afterDisconnect=disconnected.b.hp();
    assertTrue(disconnected.use(1000).accepted());assertEquals(afterDisconnect,disconnected.b.hp(),0);
  }

  @Test public void partialFailureRestoresAllHealthAndCooldownAndAllowsNewInput() throws Exception {
    Fixture f=new Fixture();f.hurt();f.failRange=true;
    assertEquals(ReasonCode.TECHNICAL_ERROR,f.use(1000).reason);
    assertEquals(1,f.a.hp(),0);assertEquals(5,f.b.hp(),0);assertEquals(0,f.skill.remaining(1000));
    f.failRange=false;assertTrue(f.use(1000).accepted());assertEquals(17,f.a.hp(),0);
  }

  @Test public void terminalAndDownedOwnerCannotUseHeal() throws Exception {
    Fixture f=new Fixture();f.heal.terminate();assertEquals(ReasonCode.WRONG_STATE,f.use(1000).reason);
    Fixture downed=new Fixture();downed.life.damage(downed.a.id,1000,0,1000);
    assertEquals(ReasonCode.NOT_ALIVE,downed.use(1000).reason);
  }

  @Test public void legacyProfileCannotEnablePrisonHealAndInvalidAmountsDoNotChangeHealth() {
    LifeStateMachine life=DomainFixtures.life(DomainFixtures.player(1,new Vec3(0,0,0)));
    for(double amount:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY}){
      try{life.heal(new UUID(0,1),amount);fail();}catch(IllegalArgumentException expected){}
    }
    try{new PrisonHeal(UUID.randomUUID(),DomainFixtures.PROFILE,life,new TransactionService(),
        new PrisonHeal.Port(){public ReasonCode guard(PlayerSession p,long c){return ReasonCode.OK;}
          public boolean inHealingRange(PlayerSession a,PlayerSession b){return true;}});fail();
    }catch(IllegalArgumentException expected){}
  }

  @Test public void directHealingRespectsSevenTierMaximumRatherThanVanillaTwentyHp() {
    ProfileSnapshot p=PrisonPerkTiersTest.profile();
    PlayerSession actor=DomainFixtures.player(1,new Vec3(0,70,0),p);
    actor.loadout.setPerk(0,"extra_health",7);
    LifeStateMachine life=DomainFixtures.life(actor);
    assertEquals(48,actor.maxHealth(),0);
    assertEquals(28,life.heal(actor.id,100),0);assertEquals(48,actor.hp(),0);
    life.damage(actor.id,20,0,1000);
    assertEquals(16,life.heal(actor.id,16),0);assertEquals(44,actor.hp(),0);
  }
}

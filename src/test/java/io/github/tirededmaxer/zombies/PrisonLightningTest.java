package io.github.tirededmaxer.zombies;
import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.util.*;
import org.junit.Test;

public class PrisonLightningTest {
  static class Fixture implements PrisonLightning.Port {
    final ProfileSnapshot p=PrisonProfileCompileTest.compile();
    final PlayerSession actor=DomainFixtures.player(1,new Vec3(0,70,0),p);
    final LifeStateMachine life=DomainFixtures.life(actor);final SkillInstance skill=new SkillInstance(UUID.randomUUID(),p.skills.get("lightning_rod"));
    final Map<Long,Hostile> enemies=new LinkedHashMap<>();final Map<Long,Double> hits=new LinkedHashMap<>();final Set<Long> blocked=new HashSet<>();
    final PrisonLightning service=new PrisonLightning(new UUID(32,1),p,life,new TransactionService(),this);
    Hostile target;boolean doubleGold;int effects;
    Fixture(){actor.loadout.replaceSkill(skill);actor.loadout.select(4);target=mob(1,0);}
    Hostile mob(long id,double x){Vec3 at=new Vec3(x,70,5);MobDefinition d=p.mobs.get("Prisoner Zombie");Hostile h=new Hostile(id,d,d.attributes(1,1,100,1,1,false),false,at,new Bounds(at.add(new Vec3(-.3,0,-.3)),at.add(new Vec3(.3,1.8,.3))));enemies.put(id,h);return h;}
    public ReasonCode guard(PlayerSession p,long connection){return connection==1?ReasonCode.OK:ReasonCode.STALE_SESSION;}
    public Hostile target(PlayerSession p){return target;}
    public Collection<Hostile> hostiles(){return enemies.values();}
    public boolean visible(Vec3 c,Hostile h){return !blocked.contains(h.id);}
    public boolean doubleGold(){return doubleGold;}
    public void damage(UUID cast,UUID owner,long target,double hp,long tick){assertEquals(actor.id,owner);assertNull(hits.put(target,hp));}
    public void effect(UUID cast,Vec3 center){effects++;}
    TransactionService.Receipt use(UUID id,long tick){return service.use(id,actor,1,skill.id,tick,true);}
  }
  @Test public void oneCastHasOneRewardAndOneDeferredDamagePlanWithChosenFalloffAndVisibility() {
    Fixture f=new Fixture();f.mob(2,4);f.mob(3,8);f.mob(4,8.01);f.mob(5,2);f.blocked.add(5L);
    UUID id=UUID.randomUUID();assertTrue(f.use(id,100).accepted());assertTrue(f.use(id,100).accepted());
    assertEquals(50,f.actor.wallet.balance());assertEquals(400,f.skill.remaining(100));assertTrue(f.hits.isEmpty());
    f.service.resolve(100);assertEquals(3,f.hits.size());assertEquals(80,f.hits.get(1L),0);assertEquals(50,f.hits.get(2L),0);assertEquals(20,f.hits.get(3L),0);
    f.service.resolve(101);assertEquals(1,f.effects);assertEquals(3,f.hits.size());
  }
  @Test public void missesStaleIdentityAndCooldownDoNotQueueOrRewardAnExtraCast() {
    Fixture f=new Fixture();f.target=null;assertEquals(ReasonCode.NO_TARGETS,f.use(UUID.randomUUID(),100).reason);
    assertEquals(0,f.skill.remaining(100));assertEquals(0,f.actor.wallet.balance());f.target=f.enemies.get(1L);
    assertEquals(ReasonCode.STALE_SESSION,f.service.use(UUID.randomUUID(),f.actor,2,f.skill.id,100,true).reason);
    assertEquals(ReasonCode.INVALID_ITEM,f.service.use(UUID.randomUUID(),f.actor,1,UUID.randomUUID(),100,true).reason);
    assertTrue(f.use(UUID.randomUUID(),100).accepted());assertEquals(ReasonCode.COOLDOWN,f.use(UUID.randomUUID(),499).reason);
    assertEquals(50,f.actor.wallet.balance());
  }
  @Test public void doubleGoldIsOneSharedMultiplierAndCommittedCastSurvivesOwnerDisconnect() {
    Fixture f=new Fixture();f.doubleGold=true;f.mob(2,1);assertTrue(f.use(UUID.randomUUID(),100).accepted());assertEquals(100,f.actor.wallet.balance());
    f.life.disconnect(f.actor.id,false);f.service.resolve(100);assertEquals(2,f.hits.size());assertEquals(1,f.effects);
  }
  @Test public void terminalCleanupDiscardsUnresolvedDamageWithoutReopeningSkillCooldown() {
    Fixture f=new Fixture();assertTrue(f.use(UUID.randomUUID(),100).accepted());f.service.terminate();f.service.resolve(100);
    assertTrue(f.hits.isEmpty());assertEquals(0,f.effects);assertEquals(400,f.skill.remaining(100));
    assertEquals(ReasonCode.WRONG_STATE,f.use(UUID.randomUUID(),500).reason);
  }
}

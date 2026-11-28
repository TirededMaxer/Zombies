package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.PrisonElectrocution;
import java.util.*;
import org.junit.Test;

public class PrisonElectrocutionTest {
  static class Fixture {
    final PlayerSession a=DomainFixtures.player(1,new Vec3(1,70,1)),b=DomainFixtures.player(2,new Vec3(2,70,1));
    final LifeStateMachine life=DomainFixtures.life(a,b);
    final Set<UUID> wet=new HashSet<>();
    final PrisonElectrocution service=new PrisonElectrocution(life,p->wet.contains(p.id),4,20,20,40);
    Fixture(){wet.add(a.id);}
  }
  @Test public void continuousExposureHonorsEntryGraceDamagePeriodAndWarningPeriod() {
    Fixture f=new Fixture();double hp=f.a.hp();f.service.tick(100);assertEquals(1,f.service.drainEvents().size());
    f.service.tick(119);assertEquals(hp,f.a.hp(),0);assertTrue(f.service.drainEvents().isEmpty());
    f.service.tick(120);assertEquals(hp-4,f.a.hp(),0);f.service.tick(120);assertEquals(hp-4,f.a.hp(),0);
    f.service.tick(139);assertEquals(hp-4,f.a.hp(),0);f.service.tick(140);assertEquals(hp-8,f.a.hp(),0);
    assertEquals(1,f.service.drainEvents().size());assertEquals(f.b.maxHealth(),f.b.hp(),0);
  }
  @Test public void leavingAndDrainResetExposureInsteadOfBankingDamage() {
    Fixture f=new Fixture();double hp=f.a.hp();f.service.tick(100);f.wet.clear();f.service.tick(119);f.wet.add(f.a.id);
    f.service.tick(120);f.service.tick(139);assertEquals(hp,f.a.hp(),0);f.service.tick(140);assertEquals(hp-4,f.a.hp(),0);
    f.wet.clear();f.service.tick(160);f.service.tick(200);assertEquals(hp-4,f.a.hp(),0);
  }
  @Test public void normalHurtCooldownAndReviveImmunityRemainAuthoritative() {
    Fixture f=new Fixture();double hp=f.a.hp();f.service.tick(100);f.life.damage(f.a.id,1,0,119);f.service.tick(120);
    assertEquals(hp-1,f.a.hp(),0);f.service.tick(140);assertEquals(hp-5,f.a.hp(),0);
    f.life.damage(f.a.id,10000,0,160);assertEquals(PlayerSession.LifeState.DOWNED,f.a.life());f.service.tick(160);
    f.life.machineRevive(Collections.singletonMap(f.a.id,f.a.downAnchor()),161);double revived=f.a.hp();
    f.service.tick(161);f.service.tick(181);assertEquals(revived,f.a.hp(),0);
  }
  @Test public void prolongedWaterDownsPlayerWhileDisconnectedAndClosedServicesStopDamage() {
    Fixture f=new Fixture();for(long tick=100;tick<=200;tick++)f.service.tick(tick);
    assertEquals(PlayerSession.LifeState.DOWNED,f.a.life());assertEquals(1,f.a.hp(),0);
    List<PrisonElectrocution.Event> events=f.service.drainEvents();assertEquals(1,events.stream().filter(e->e.downed).count());
    assertEquals(f.a.deathGeneration(),events.stream().filter(e->e.downed).findFirst().get().generation);
    f.service.terminate();f.service.tick(201);assertTrue(f.service.drainEvents().isEmpty());
    Fixture disconnected=new Fixture();disconnected.service.tick(100);disconnected.life.disconnect(disconnected.a.id,false);
    disconnected.service.tick(120);assertTrue(disconnected.service.drainEvents().size()<=1);
  }
}

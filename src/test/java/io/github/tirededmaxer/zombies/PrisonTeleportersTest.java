package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.PrisonTeleporters;
import java.util.*;
import org.junit.Test;

/** Source-backed group semantics; artificial pads and delay are fixtures, not Prison geometry. */
public class PrisonTeleportersTest {
  static class Fixture implements PrisonTeleporters.Port {
    final PlayerSession a=DomainFixtures.player(1,new Vec3(0,70,0));
    final PlayerSession b=DomainFixtures.player(2,new Vec3(1,70,0));
    final LifeStateMachine life=DomainFixtures.life(a,b);
    final Map<UUID,String> pads=new HashMap<>();
    final List<String> targets=new ArrayList<>(Arrays.asList("a","b","c"));
    final List<List<UUID>> groups=new ArrayList<>();
    final List<String> arrivals=new ArrayList<>();
    int completed;
    boolean powered=true;
    ReasonCode guard=ReasonCode.OK;
    final PrisonTeleporters service=new PrisonTeleporters(new UUID(7,1),life,
        new TransactionService(),this,new Random(1),40);
    Fixture(){a.wallet.credit(1000);b.wallet.credit(1000);pads.put(a.id,"a");pads.put(b.id,"a");}
    public boolean powered(){return powered;}
    public ReasonCode guard(PlayerSession actor,String source){return guard;}
    public boolean standingOn(PlayerSession actor,String source){return source.equals(pads.get(actor.id));}
    public Collection<String> destinations(String source){return targets;}
    public void charged(String source,long tick){completed++;}
    public void transport(String source,String destination,List<PlayerSession> passengers){
      List<UUID> ids=new ArrayList<>();
      for(PlayerSession p:passengers){ids.add(p.id);pads.put(p.id,destination);}
      groups.add(ids);arrivals.add(destination);
    }
    TransactionService.Receipt activate(PlayerSession actor,String source,long tick){
      return service.activate(UUID.randomUUID(),actor,source,tick,true);
    }
  }

  @Test public void completedPoweredChargeNotifiesTurretProgressEvenWithNoPassengers() {
    Fixture f=new Fixture();assertTrue(f.activate(f.a,"a",0).accepted());f.pads.clear();f.service.tick(40);
    assertEquals(1,f.completed);assertTrue(f.groups.isEmpty());
    Fixture off=new Fixture();assertTrue(off.activate(off.a,"a",0).accepted());off.powered=false;off.service.tick(40);assertEquals(0,off.completed);
    Fixture failed=new Fixture(){@Override public void transport(String a,String b,List<PlayerSession> group){throw new IllegalStateException("native rollback");}};
    assertTrue(failed.activate(failed.a,"a",0).accepted());assertThrows(IllegalStateException.class,()->failed.service.tick(40));assertEquals(0,failed.completed);
  }

  @Test public void chargesPayerOnceAndTransportsGroupToOneOtherPadAfterDelay(){
    Fixture f=new Fixture();UUID input=UUID.randomUUID();
    assertTrue(f.service.activate(input,f.a,"a",0,true).accepted());
    assertTrue(f.service.activate(input,f.a,"a",0,true).accepted());
    assertEquals(750,f.a.wallet.balance());assertEquals(1000,f.b.wallet.balance());
    f.service.tick(39);assertTrue(f.groups.isEmpty());f.service.tick(40);
    assertEquals(Arrays.asList(f.a.id,f.b.id),f.groups.get(0));
    assertNotEquals("a",f.arrivals.get(0));assertEquals(0,f.service.chargingPads());
    f.service.tick(40);assertEquals(1,f.groups.size());
  }

  @Test public void powerDistancePhaseAndGoldFailuresDoNotCreateCharges(){
    Fixture f=new Fixture();f.powered=false;
    assertEquals(ReasonCode.POWER_OFF,f.activate(f.a,"a",0).reason);
    f.powered=true;f.guard=ReasonCode.TOO_FAR;
    assertEquals(ReasonCode.TOO_FAR,f.activate(f.a,"a",0).reason);
    assertEquals(1000,f.a.wallet.balance());f.guard=ReasonCode.OK;
    assertEquals(ReasonCode.WRONG_STATE,
        f.service.activate(UUID.randomUUID(),f.a,"a",0,false).reason);
    PlayerSession poor=DomainFixtures.player(3,new Vec3(0,70,0));f.life.add(poor);
    assertEquals(ReasonCode.INSUFFICIENT_GOLD,f.activate(poor,"a",0).reason);
    assertEquals(0,f.service.chargingPads());
  }

  @Test public void aChargingPadCannotChargeAnotherPayer(){
    Fixture f=new Fixture();assertTrue(f.activate(f.a,"a",0).accepted());
    assertEquals(ReasonCode.OCCUPIED,f.activate(f.b,"a",0).reason);
    assertEquals(1000,f.b.wallet.balance());
  }

  @Test public void samplesPassengersAtDepartureRatherThanAtPurchase(){
    Fixture f=new Fixture();assertTrue(f.activate(f.a,"a",0).accepted());
    f.pads.remove(f.a.id); // Buyer stepped off; teammate stays on the pad.
    f.service.tick(40);assertEquals(Collections.singletonList(f.b.id),f.groups.get(0));
  }

  @Test public void unsafeDestinationIsRejectedAndEmptyChargeExpires(){
    Fixture f=new Fixture();f.targets.clear();f.targets.add("a");
    assertEquals(ReasonCode.NO_SAFE_POSITION,f.activate(f.a,"a",0).reason);
    assertEquals(1000,f.a.wallet.balance());f.targets.add("b");
    assertTrue(f.activate(f.a,"a",0).accepted());f.pads.clear();f.service.tick(40);
    assertTrue(f.groups.isEmpty());assertEquals(0,f.service.chargingPads());
  }

  @Test public void simultaneousDeparturesDoNotChainArrivals(){
    Fixture f=new Fixture();f.targets.clear();f.targets.addAll(Arrays.asList("a","b"));
    f.pads.put(f.b.id,"b");
    assertTrue(f.activate(f.a,"a",0).accepted());assertTrue(f.activate(f.b,"b",0).accepted());
    f.service.tick(40);
    assertEquals(Arrays.asList(Collections.singletonList(f.a.id),Collections.singletonList(f.b.id)),f.groups);
    assertEquals(Arrays.asList("b","a"),f.arrivals);
  }

  @Test public void terminalCleanupPreventsDelayedTransport(){
    Fixture f=new Fixture();assertTrue(f.activate(f.a,"a",0).accepted());
    f.service.terminate();f.service.tick(40);
    assertEquals(0,f.service.chargingPads());assertTrue(f.groups.isEmpty());
    assertEquals(ReasonCode.WRONG_STATE,f.activate(f.b,"a",40).reason);
  }

  @Test public void downedAndDisconnectedPlayersAreExcludedAtDeparture(){
    Fixture f=new Fixture();assertTrue(f.activate(f.a,"a",0).accepted());
    f.life.disconnect(f.a.id,false);
    f.life.damage(f.b.id,1000,0,1000);
    assertEquals(PlayerSession.LifeState.DOWNED,f.b.life());
    f.service.tick(1000);assertTrue(f.groups.isEmpty());
    assertEquals(ReasonCode.NOT_ALIVE,f.activate(f.b,"a",1000).reason);
  }

  @Test public void lossOfSafeLandingDuringChargeDoesNotTransportIntoUnsafeArea(){
    Fixture f=new Fixture();assertTrue(f.activate(f.a,"a",0).accepted());
    f.targets.clear();f.service.tick(40);
    assertTrue(f.groups.isEmpty());assertEquals(0,f.service.chargingPads());
  }
}

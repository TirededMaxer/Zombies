package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.match.MatchStateMachine;
import io.github.tirededmaxer.zombies.presentation.TextCatalog;
import com.google.gson.*;
import java.util.*;
import org.junit.Test;

/** Actual source40 HP Blazes and lifecycle; sites/short clock are explicit process fixtures. */
public class PrisonBoilerTest {
  static ProfileSnapshot profile() throws Exception {
    JsonObject attributes=DomainFixtures.PROFILE.document("mob-attributes-adopted");
    for(JsonElement e:attributes.getAsJsonArray("families"))if(e.getAsJsonObject().get("name").getAsString().equals("Blaze"))
      e.getAsJsonObject().getAsJsonArray("changes").get(0).getAsJsonObject().addProperty("available_from_round",1);
    JsonObject visuals=DomainFixtures.PROFILE.document("mob-visuals-adopted");
    for(JsonElement e:visuals.getAsJsonArray("variants"))if(e.getAsJsonObject().get("mob").getAsString().equals("Blaze"))
      e.getAsJsonObject().addProperty("from_round",1);
    Map<String,JsonElement> docs=new HashMap<>();docs.put("mob-attributes-adopted",attributes);
    docs.put("mob-visuals-adopted",visuals);
    docs.put("prison-enemies",io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.source());
    return DomainFixtures.withDocuments(docs,m->{m.addProperty("profileId","prison_v1");JsonObject file=new JsonObject();
      file.addProperty("path","profiles/prison_v1/data/prison-enemies.json");m.getAsJsonArray("files").add(file);
      JsonObject counts=m.getAsJsonObject("expectedCounts");counts.addProperty("documents",counts.get("documents").getAsInt()+1);});
  }
  static class Fixture implements PrisonBoiler.Port {
    final ProfileSnapshot profile;
    final EnemyAiFixture arena;
    final PrisonBoiler boiler;
    final List<String> attempts=new ArrayList<>();
    ReasonCode guard=ReasonCode.OK;
    boolean capacity=true,placement=true,failDrain;
    int drains;
    Fixture() throws Exception {this("normal",1);}
    Fixture(String difficulty,int round) throws Exception {
      profile=profile();arena=new EnemyAiFixture(profile,"Zombie",difficulty);
      if(round!=1)arena.mobs.startRound(difficulty,round);
      List<Vec3> sites=new ArrayList<>();for(int i=0;i<9;i++)sites.add(new Vec3(i,64,0));
      boiler=new PrisonBoiler(arena.match,profile,arena.life,new TransactionService(),this,3,sites);
    }
    public ReasonCode guard(io.github.tirededmaxer.zombies.player.PlayerSession p){return guard;}
    public boolean spawnCapacityAvailable(){return capacity;}
    public Long spawn(String key,Vec3 at,long tick) throws Exception {attempts.add(key);return placement?arena.mobs.spawnEncounter(key,"Blaze",at,tick):null;}
    public void drain(){if(failDrain)throw new IllegalStateException("atomic drain failed");drains++;}
    TransactionService.Receipt start(UUID id){return boiler.activate(id,arena.player(),60,true);}
  }
  @Test public void oneFreeActivationQueuesNineBlazesAndOnlyDrainingCompletionAllowsPower() throws Exception {
    Fixture f=new Fixture();UUID id=new UUID(101,1);long gold=f.arena.player().wallet.balance();TransactionService.Receipt first=f.start(id);
    assertEquals(ReasonCode.OK,first.reason);assertEquals(0,first.chargedGold);assertEquals(gold,f.arena.player().wallet.balance());
    assertEquals(9,f.boiler.pending());assertFalse(f.boiler.powerAvailable());assertSame(first,f.start(id));
    assertEquals(ReasonCode.ALREADY_OWNED,f.start(new UUID(101,2)).reason);f.boiler.tick(60,true);
    assertEquals(9,f.arena.mobs.childAlive());assertEquals(0,f.arena.mobs.primaryAlive());assertEquals(0,f.boiler.pending());
    for(MobLifecycleService.Entry e:f.arena.mobs.entries()) {assertEquals("Blaze",e.plan.mob);assertEquals(40,e.hostile.hp(),0);assertEquals(MobLifecycleService.Origin.ENCOUNTER,e.plan.origin);}
    f.boiler.tick(62,true);assertFalse(f.boiler.powerAvailable());f.boiler.tick(63,true);assertTrue(f.boiler.powerAvailable());
    f.boiler.tick(63,true);f.boiler.tick(100,true);assertEquals(1,f.drains);assertEquals(9,new HashSet<>(f.attempts).size());assertEquals(2,f.boiler.drainEvents().size());
  }
  @Test public void pauseAtDrainDeadlineDoesNotConsumeTheResumedSimulationTick() throws Exception {
    Fixture f=new Fixture();f.start(new UUID(108,1));f.boiler.tick(60,true);
    f.boiler.tick(63,false);assertFalse(f.boiler.powerAvailable());assertEquals(0,f.drains);
    f.boiler.tick(63,true);assertTrue(f.boiler.powerAvailable());assertEquals(1,f.drains);
  }
  @Test public void boilerBlazesFreezeActualDifficultyAndRoundHealthAtTheirEncounterSpawn() throws Exception {
    String[] modes={"normal","hard","rip"};int[] rounds={1,11,21};double[][] expected={{40,40,40},{45,48,50},{50,53,55}};
    for(int mode=0;mode<3;mode++)for(int stage=0;stage<3;stage++) {
      Fixture f=new Fixture(modes[mode],rounds[stage]);f.start(new UUID(107,mode*3+stage));f.boiler.tick(60,true);
      assertEquals(9,f.arena.mobs.childAlive());for(MobLifecycleService.Entry e:f.arena.mobs.entries())
        assertEquals(modes[mode]+" r"+rounds[stage],expected[mode][stage],e.hostile.hp(),0);
    }
  }
  @Test public void capacityAndPlacementWaitsRetainNineReservationsWithoutDuplicateEncounters() throws Exception {
    Fixture f=new Fixture();f.capacity=false;f.start(new UUID(102,1));f.boiler.tick(60,true);assertEquals(9,f.boiler.pending());assertTrue(f.attempts.isEmpty());
    f.capacity=true;f.placement=false;f.boiler.tick(61,true);assertEquals(9,f.boiler.pending());
    f.placement=true;f.boiler.tick(62,true);assertEquals(0,f.boiler.pending());assertEquals(9,f.arena.mobs.childAlive());
    assertEquals(f.attempts.get(0),f.attempts.get(1));f.boiler.tick(63,true);assertEquals(9,f.arena.mobs.childAlive());
  }
  @Test public void failedDrainNeverPermitsPowerAndCanRetryWithoutRecreatingEnemies() throws Exception {
    Fixture f=new Fixture();f.start(new UUID(103,1));f.boiler.tick(60,true);f.failDrain=true;
    try {f.boiler.tick(63,true);fail();}catch(IllegalStateException expected) {}
    assertFalse(f.boiler.powerAvailable());assertEquals(PrisonBoiler.State.DRAINING,f.boiler.state());assertEquals(9,f.arena.mobs.childAlive());
    f.failDrain=false;f.boiler.tick(64,true);assertTrue(f.boiler.powerAvailable());assertEquals(1,f.drains);assertEquals(9,f.attempts.size());
  }
  @Test public void invalidGuardAndTerminationCannotStartOrLeaveQueuedSpawns() throws Exception {
    Fixture f=new Fixture();f.guard=ReasonCode.NOT_ACCESSIBLE;assertEquals(ReasonCode.NOT_ACCESSIBLE,f.start(new UUID(104,1)).reason);
    assertEquals(PrisonBoiler.State.COLD,f.boiler.state());assertEquals(0,f.boiler.pending());f.guard=ReasonCode.OK;
    f.start(new UUID(104,2));f.boiler.tick(60,false);assertEquals(9,f.boiler.pending());assertEquals(0,f.arena.mobs.childAlive());
    f.boiler.terminate();f.boiler.tick(100,true);assertEquals(0,f.boiler.pending());assertEquals(0,f.arena.mobs.childAlive());assertFalse(f.boiler.powerAvailable());
  }
  @Test public void actualArenaWorldPhaseTracksPendingBoilerEnemiesAndTerminatesThem() throws Exception {
    ProfileSnapshot p=profile();
    TeamMachineIntegrationTest.Fixture f=new TeamMachineIntegrationTest().new Fixture(1,71,p);
    boolean[] capacity={false};int[] drained={0};List<Vec3> sites=new ArrayList<>();for(int i=0;i<9;i++)sites.add(f.stand);
    PrisonBoiler boiler=new PrisonBoiler(f.loop.matchId(),p,f.life,f.transactions,new PrisonBoiler.Port() {
      public ReasonCode guard(io.github.tirededmaxer.zombies.player.PlayerSession actor){return ReasonCode.OK;}
      public boolean spawnCapacityAvailable(){return capacity[0];}
      public Long spawn(String key,Vec3 at,long tick) throws Exception {return f.combat.mobs().spawnEncounter(key,"Blaze",at,tick);}
      public void drain(){drained[0]++;}
    },300,sites);
    f.combat.attachPrisonBoiler(boiler);f.submit(f.buyer(),()->assertTrue(boiler.activate(new UUID(105,1),f.buyer(),f.loop.clock().simulationTick(),true).accepted()));
    f.loop.tick();assertEquals(9,f.combat.queuedChildren());assertEquals(0,f.combat.childAlive());
    capacity[0]=true;f.loop.tick();assertEquals(0,f.combat.queuedChildren());assertEquals(9,f.combat.childAlive());
    f.ticks(298);assertEquals(0,drained[0]);assertFalse(boiler.powerAvailable());
    f.loop.tick();assertEquals(1,drained[0]);assertTrue(boiler.powerAvailable());
    f.combat.terminate(MatchStateMachine.State.ABORTED,"fixture");assertFalse(boiler.powerAvailable());
    assertEquals(0,f.combat.queuedChildren());assertEquals(0,f.combat.childAlive());assertTrue(f.faults.toString(),f.faults.isEmpty());
  }
  @Test public void actualPowerShopCannotChargeOrActivateUntilBoilerDrains() throws Exception {
    ProfileSnapshot p=profile();ShopServiceTest.Fixture f=new ShopServiceTest.Fixture(1,p);
    List<Vec3> sites=new ArrayList<>();for(int i=0;i<9;i++)sites.add(f.p.feet());
    PrisonBoiler boiler=new PrisonBoiler(f.arena.loop.matchId(),p,f.arena.life,f.transactions,new PrisonBoiler.Port() {
      public ReasonCode guard(io.github.tirededmaxer.zombies.player.PlayerSession actor){return ReasonCode.OK;}
      public boolean spawnCapacityAvailable(){return false;}
      public Long spawn(String key,Vec3 at,long tick){throw new AssertionError();}
      public void drain(){}
    },3,sites);
    f.shops.bindPrisonBoiler(boiler);long gold=f.p.wallet.balance();
    assertEquals(ReasonCode.WATER_ELECTRIFIED,f.buy(ShopService.Action.POWER_ON,"power_switch").reason);
    assertEquals(gold,f.p.wallet.balance());assertFalse(f.shops.powerOn());assertTrue(f.shops.events().isEmpty());
    assertTrue(boiler.activate(new UUID(106,1),f.p,f.arena.loop.clock().simulationTick(),true).accepted());
    assertEquals(ReasonCode.WATER_ELECTRIFIED,f.buy(ShopService.Action.POWER_ON,"power_switch").reason);
    f.arena.loop.tick();f.arena.loop.tick();boiler.tick(f.arena.loop.clock().simulationTick(),true);
    assertTrue(f.buy(ShopService.Action.POWER_ON,"power_switch").accepted());assertEquals(gold-1000,f.p.wallet.balance());assertTrue(f.shops.powerOn());
    assertEquals(ReasonCode.ALREADY_OWNED,f.buy(ShopService.Action.POWER_ON,"power_switch").reason);assertEquals(1,f.shops.events().size());
    TextCatalog texts=new TextCatalog(p);assertTrue(texts.render("prison.power.electrified","en_us",Collections.emptyMap()).contains("You can't activate the power!"));
    assertFalse(new TextCatalog(DomainFixtures.PROFILE).keys().contains("prison.power.electrified"));
  }
}

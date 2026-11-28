package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.DamageService;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Source Normal120s/8waves/4windows/5enemies/60sWarden/prices; room, appearance and seal are process fixtures. */
public class PrisonEscapeTest {
  static ProfileSnapshot profile() throws Exception {
    return PrisonEnemyCombatTest.profile(1,null,"Warden","Prisoner Zombie","Baby Prisoner Pigman","Bomb","Human Zombie","Inferno Pigman","Scuba Zombie","Knight Drowned");
  }
  static JsonObject configuration(ProfileSnapshot p) {
    JsonObject o=new JsonObject();o.addProperty("schemaVersion",1);o.addProperty("profileId","prison_v1");o.addProperty("region_id","alley");
    o.addProperty("duration_ticks",2400);o.addProperty("wave_interval_ticks",300);o.addProperty("wave_count",8);o.addProperty("warden_tick",1200);
    JsonObject prices=new JsonObject();prices.addProperty("normal",3250);prices.addProperty("hard",5000);prices.addProperty("rip",7500);o.add("prices",prices);
    JsonObject appearances=new JsonObject();appearances.addProperty("Prisoner Zombie","process_fixture_prisoner_zombie");o.add("equipment_variants",appearances);
    JsonArray windows=new JsonArray();for(String id:Arrays.asList("window_01","window_02","window_03","window_04"))windows.add(id);o.add("windows",windows);
    JsonArray groups=new JsonArray();for(List<String> mix:Arrays.asList(Arrays.asList("Human Zombie","Inferno Pigman"),Arrays.asList("Scuba Zombie","Knight Drowned"))) {
      JsonObject group=new JsonObject();for(String common:Arrays.asList("Prisoner Zombie","Baby Prisoner Pigman","Bomb"))group.addProperty(common,1);
      for(String mob:mix)group.addProperty(mob,1);groups.add(group);
    }o.add("groups",groups);
    Vec3 site=p.spatial.interactions.get("team_machine").stand;JsonArray xyz=new JsonArray();xyz.add(site.x);xyz.add(site.y);xyz.add(site.z);o.add("warden_site",xyz);
    o.add("stand",xyz.deepCopy());o.add("selection",xyz.deepCopy());o.addProperty("interaction_reach",4.5);
    BlockPos at=BlockPos.floor(site);JsonObject block=new JsonObject();JsonArray pos=new JsonArray();pos.add(at.x);pos.add(at.y);pos.add(at.z);
    block.add("position",pos);block.addProperty("id",5);block.addProperty("data",0);JsonArray terminal=new JsonArray();terminal.add(block);o.add("terminal_blocks",terminal);
    JsonArray seal=new JsonArray();JsonArray cell=new JsonArray();cell.add(at.x+2);cell.add(at.y);cell.add(at.z);seal.add(cell);o.add("seal_cells",seal);return o;
  }
  static class Fixture implements PrisonEscape.Port {
    final ProfileSnapshot p=profile();
    final TeamMachineIntegrationTest.Fixture arena;
    final PrisonEscapeContent content;
    final DeterministicRandom random=new DeterministicRandom(45);
    final PrisonEscape escape;
    final Set<UUID> outside=new HashSet<>();
    final Set<String> spawned=new HashSet<>();
    final List<String> attempts=new ArrayList<>();
    int seals,unseals;
    boolean powered=true,capacity=true,placed=true,failSeal;
    ReasonCode guard=ReasonCode.OK;
    Fixture() throws Exception {this("normal",1);}
    Fixture(String mode,int players) throws Exception {
      arena=new TeamMachineIntegrationTest().new Fixture(players,71,p,mode);content=new PrisonEscapeContent(configuration(p));
      escape=new PrisonEscape(arena.loop.matchId(),p,content,arena.life,arena.transactions,this,random);arena.combat.attachPrisonEscape(escape);
    }
    public ReasonCode guard(PlayerSession actor){return guard;}
    public boolean powered(){return powered;}
    public boolean inRoom(PlayerSession actor){return !outside.contains(actor.id);}
    public void seal(){seals++;if(failSeal)throw new IllegalStateException("partial seal fixture");}
    public void unseal(){unseals++;}
    public boolean spawnCapacityAvailable(){return capacity && arena.combat.mobs().childAlive()<p.mobContent.childCap;}
    public Long spawn(String key,String family,String window,String visual,Vec3 site,long tick) throws Exception {
      attempts.add(key);if(!placed)return null;
      Long id=window==null?arena.combat.mobs().spawnEncounter(key,family,site,tick):arena.combat.mobs().spawnWindowEncounter(key,family,window,visual,tick);
      if(id!=null)spawned.add(key);return id;
    }
    TransactionService.Receipt start(UUID receipt){return escape.activate(receipt,arena.buyer(),arena.loop.flow().difficulty(),arena.loop.clock().simulationTick(),true);}
    void queuedStart(){arena.submit(arena.buyer(),()->assertTrue(start(new UUID(301,1)).accepted()));arena.loop.tick();}
    void killAll(long tick) {
      for(MobLifecycleService.Entry e:new ArrayList<>(arena.combat.mobs().entries())) {
        assertTrue(new DamageService(p).periodic(arena.buyer().id,e.hostile,100000,"fixture").killed);
        assertTrue(arena.combat.mobs().combatDeath(e.plan.id,arena.buyer().id,tick));
      }
    }
  }
  @Test public void sourceDifficultyPricesArePaidOnceAndDeadTeammatesDoNotPreventStarting() throws Exception {
    String[] modes={"normal","hard","rip"};int[] prices={3250,5000,7500};
    for(int i=0;i<3;i++) {
      Fixture f=new Fixture(modes[i],2);long gold=f.arena.buyer().wallet.balance();UUID receipt=new UUID(302,i);
      PlayerSession other=f.arena.players.get(1);f.arena.life.disconnect(other.id,false);assertEquals(ReasonCode.OK,f.arena.life.reconnect(other.id));f.outside.add(other.id);
      TransactionService.Receipt result=f.start(receipt);assertTrue(result.accepted());assertEquals(prices[i],result.chargedGold);
      assertEquals(gold-prices[i],f.arena.buyer().wallet.balance());assertSame(result,f.start(receipt));assertEquals(1,f.seals);
      assertEquals(ReasonCode.ALREADY_OWNED,f.start(new UUID(302,i+10)).reason);
    }
  }
  @Test public void powerLivingRoomAndNativeActorGuardsRunBeforePaymentAndSealFailureRefunds() throws Exception {
    Fixture f=new Fixture("normal",2);for(int i=0;i<60;i++)f.arena.loop.tick();long gold=f.arena.buyer().wallet.balance();f.powered=false;
    assertEquals(ReasonCode.POWER_OFF,f.start(new UUID(303,1)).reason);f.powered=true;f.outside.add(f.arena.players.get(1).id);
    assertEquals(ReasonCode.NOT_ACCESSIBLE,f.start(new UUID(303,2)).reason);
    f.arena.life.damage(f.arena.players.get(1).id,100000,0,f.arena.loop.clock().simulationTick());
    assertEquals(PlayerSession.LifeState.DOWNED,f.arena.players.get(1).life());assertEquals(ReasonCode.NOT_ACCESSIBLE,f.start(new UUID(303,5)).reason);
    f.outside.clear();f.guard=ReasonCode.STALE_SESSION;
    assertEquals(ReasonCode.STALE_SESSION,f.start(new UUID(303,3)).reason);assertEquals(0,f.seals);f.guard=ReasonCode.OK;f.failSeal=true;
    assertEquals(ReasonCode.TECHNICAL_ERROR,f.start(new UUID(303,4)).reason);assertEquals(gold,f.arena.buyer().wallet.balance());assertEquals(1,f.unseals);
    assertEquals(PrisonEscape.State.READY,f.escape.state());assertEquals(0,f.random.drawCount());
  }
  @Test public void eightSourceWavesSpawnFiveAtEachWindowAndOneWardenAtSixtySeconds() throws Exception {
    Fixture f=new Fixture();long start=f.arena.loop.clock().simulationTick();assertTrue(f.start(new UUID(304,1)).accepted());
    for(int wave=0;wave<8;wave++) {
      long tick=start+wave*300;f.escape.tick(tick,true);assertEquals(wave+1,f.escape.waves());
      int expected=wave==4?21:20;assertEquals(expected,f.arena.combat.mobs().childAlive());
      Map<String,Integer> windows=new HashMap<>();int bosses=0;
      for(MobLifecycleService.Entry e:f.arena.combat.mobs().entries()) {
        assertEquals(MobLifecycleService.Origin.ENCOUNTER,e.plan.origin);
        if(e.plan.mob.equals("Warden")){bosses++;assertEquals(2000,e.hostile.hp(),0);assertNull(e.window);}
        else {assertFalse(e.exitedWindow());windows.merge(e.window,1,Integer::sum);}
        if(e.plan.mob.equals("Prisoner Zombie"))assertEquals(f.content.visuals.get(e.plan.mob),e.plan.visual.id);
      }
      assertEquals(wave==4?1:0,bosses);assertEquals(4,windows.size());for(int count:windows.values())assertEquals(5,count);
      f.killAll(tick);
    }
    assertEquals(161,f.spawned.size());assertEquals(32,f.random.drawCount());f.escape.tick(start+2399,true);assertFalse(f.escape.complete());
    f.escape.tick(start+2400,true);assertTrue(f.escape.complete());assertEquals(0,f.escape.pending());
  }
  @Test public void pauseAtVictoryDeadlineResumesThatSameSimulationTick() throws Exception {
    Fixture f=new Fixture();long start=f.arena.loop.clock().simulationTick();f.start(new UUID(306,1));
    f.escape.tick(start+2400,false);assertFalse(f.escape.complete());
    f.escape.tick(start+2400,true);assertTrue(f.escape.complete());
  }
  @Test public void committedCountdownPublishesOnceAndUsesSourceSingularAtOneSecond() throws Exception {
    Fixture f=new Fixture();long start=f.arena.loop.clock().simulationTick();UUID receipt=new UUID(307,1);f.start(receipt);f.start(receipt);
    List<PrisonEscape.Event> events=f.escape.drainEvents();assertEquals(1,events.size());assertEquals(120,events.get(0).seconds);
    for(int seconds=10;seconds>=1;seconds--) {
      long tick=start+2400-seconds*20;f.escape.tick(tick,false);assertTrue(f.escape.drainEvents().isEmpty());
      f.escape.tick(tick,true);f.escape.tick(tick,true);events=f.escape.drainEvents();assertEquals(1,events.size());assertEquals(seconds,events.get(0).seconds);
    }
    io.github.tirededmaxer.zombies.presentation.TextCatalog texts=new io.github.tirededmaxer.zombies.presentation.TextCatalog(f.p);
    assertTrue(texts.render("prison.escape.second","en_us",Collections.singletonMap("seconds",io.github.tirededmaxer.zombies.presentation.TextCatalog.Value.plain("1"))).endsWith("1 more second!"));
    f.escape.terminate();assertTrue(f.escape.drainEvents().isEmpty());
  }
  @Test public void capacityAndPlacementRetriesNeverRerollWindowGroupsOrDuplicateKeys() throws Exception {
    Fixture f=new Fixture();long tick=f.arena.loop.clock().simulationTick();f.capacity=false;assertTrue(f.start(new UUID(305,1)).accepted());
    f.escape.tick(tick,true);assertEquals(20,f.escape.pending());assertEquals(4,f.random.drawCount());f.capacity=true;f.placed=false;
    f.escape.tick(tick+1,true);String first=f.attempts.get(0);f.placed=true;f.escape.tick(tick+2,true);
    assertEquals(first,f.attempts.get(1));assertEquals(20,f.spawned.size());assertEquals(4,f.random.drawCount());assertEquals(0,f.escape.pending());
    f.escape.terminate();f.escape.tick(tick+300,true);assertEquals(20,f.spawned.size());assertFalse(f.escape.started());
  }
  @Test public void actualLoopFreezesNormalWavesPausesAndWinsAtTheTimerWithLivingEnemies() throws Exception {
    Fixture f=new Fixture();for(int i=0;i<250 && f.arena.combat.mobs().primaryAlive()==0;i++)f.arena.loop.tick();
    assertTrue(f.arena.combat.mobs().primaryAlive()>0);int dispatched=f.arena.loop.scheduler().dispatched();
    Set<Long> existing=new HashSet<>();for(MobLifecycleService.Entry e:f.arena.combat.mobs().entries())existing.add(e.plan.id);
    int round=f.arena.loop.flow().round();f.queuedStart();for(long id:existing)assertNotNull(f.arena.combat.mobs().entry(id));
    long remaining=f.escape.remainingTicks(f.arena.loop.clock().simulationTick());
    assertTrue(f.arena.loop.escaping());assertEquals(ReasonCode.WRONG_STATE,f.arena.loop.skipToRound(2));
    assertEquals(ReasonCode.OK,f.arena.loop.toggleAdminPause());for(int i=0;i<25;i++)f.arena.loop.tick();
    assertEquals(remaining,f.escape.remainingTicks(f.arena.loop.clock().simulationTick()));assertEquals(ReasonCode.OK,f.arena.loop.toggleAdminPause());
    while(f.escape.remainingTicks(f.arena.loop.clock().simulationTick())>0)f.arena.loop.tick();
    assertTrue(f.arena.combat.childAlive()>0);assertEquals(dispatched,f.arena.loop.scheduler().dispatched());assertEquals(round,f.arena.loop.flow().round());
    f.arena.loop.tick();assertEquals(MatchStateMachine.State.WON,f.arena.loop.flow().state());assertEquals("PRISON_ESCAPE",f.arena.loop.flow().terminalReason());
    assertEquals(0,f.arena.combat.childAlive());assertTrue(f.arena.nativeEntities.isEmpty());assertTrue(f.arena.faults.toString(),f.arena.faults.isEmpty());
  }
  @Test public void wipeOnTheCompletionTickTakesPrecedenceOverEscapeVictory() throws Exception {
    Fixture f=new Fixture();f.queuedStart();f.arena.worldAction=()->{
      if(f.escape.remainingTicks(f.arena.loop.clock().simulationTick())==0)f.arena.life.damage(f.arena.buyer().id,100000,0,f.arena.loop.clock().simulationTick());
    };
    while(!f.arena.loop.flow().terminal())f.arena.loop.tick();
    assertEquals(MatchStateMachine.State.LOST,f.arena.loop.flow().state());assertEquals("WIPE",f.arena.loop.flow().terminalReason());assertTrue(f.arena.nativeEntities.isEmpty());
  }
  @Test public void intermissionEscapeDoesNotRespawnDeadPlayersOrStartTheNextRound() throws Exception {
    Fixture f=new Fixture("normal",2);assertEquals(ReasonCode.OK,f.arena.loop.skipToRound(2));f.arena.life.disconnect(f.arena.players.get(1).id,false);
    f.queuedStart();for(int i=0;i<300;i++)f.arena.loop.tick();
    assertEquals(1,f.arena.loop.flow().round());assertEquals(PlayerSession.LifeState.DEAD,f.arena.players.get(1).life());
    assertTrue(f.arena.loop.escaping());assertTrue(f.arena.faults.toString(),f.arena.faults.isEmpty());f.arena.loop.abort();f.arena.loop.tick();assertTrue(f.arena.nativeEntities.isEmpty());
  }
  @Test public void explicitWindowEncounterRejectsCrossWindowReuseAndKeepsTheOriginalBarrierLifecycle() throws Exception {
    Fixture f=new Fixture();MobLifecycleService mobs=f.arena.combat.mobs();long tick=f.arena.loop.clock().simulationTick();
    Long id=mobs.spawnWindowEncounter("explicit","Prisoner Zombie","window_01",tick);assertNotNull(id);assertFalse(mobs.entry(id).exitedWindow());
    assertEquals("window_01",mobs.entry(id).window);assertEquals(id,mobs.spawnWindowEncounter("explicit","Prisoner Zombie","window_01",tick));
    try {mobs.spawnWindowEncounter("explicit","Prisoner Zombie","window_02",tick);fail();}catch(IllegalArgumentException expected) {}
    assertEquals(1,mobs.childAlive());assertEquals(0,mobs.primaryAlive());
  }
  @Test public void windowEncounterFreezesAnExplicitVisualAndRejectsChangedReuse() throws Exception {
    Fixture f=new Fixture();MobLifecycleService mobs=f.arena.combat.mobs();mobs.startRound("normal",6);
    Long id=mobs.spawnWindowEncounter("visual","Zombie","window_01","mob_visual_04",60);assertNotNull(id);
    assertEquals("mob_visual_04",mobs.entry(id).plan.visual.id);
    assertEquals(id,mobs.spawnWindowEncounter("visual","Zombie","window_01","mob_visual_04",61));
    try{mobs.spawnWindowEncounter("visual","Zombie","window_01","mob_visual_01",61);fail();}catch(IllegalArgumentException expected){}
    assertEquals(1,mobs.childAlive());mobs.terminate(62);assertTrue(f.arena.nativeEntities.isEmpty());
  }
  @Test public void escapingDuringIntermissionStillAllowsActualEnemyDamage() throws Exception {
    Fixture f=new Fixture();assertEquals(ReasonCode.OK,f.arena.loop.skipToRound(2));f.arena.to(61);f.queuedStart();
    assertEquals(MatchStateMachine.State.INTERMISSION,f.arena.loop.flow().state());assertTrue(f.arena.loop.escaping());
    f.arena.enemyTargets=true;long tick=f.arena.loop.clock().simulationTick();
    Long id=f.arena.combat.mobs().spawnEncounter("intermission-attacker","Scuba Zombie",f.arena.buyer().feet().add(new Vec3(0,0,.6)),tick);
    assertTrue(f.arena.combat.enemy().melee(f.arena.combat.mobs().entry(id),f.arena.buyer(),tick)>0);
    f.arena.loop.abort();f.arena.loop.tick();assertTrue(f.arena.nativeEntities.isEmpty());
  }
}

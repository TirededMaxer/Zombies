package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import java.util.*;
import org.junit.Test;

public class BadBloodEventsTest {
  @Test public void fullChildCapacityWaitsWithoutStartingPlacementFailureTimer() {
    boolean[] capacity={false};int[] spawned={0};
    BadBloodEvents events=new BadBloodEvents(P.badBlood,new BadBloodEvents.Port(){
      public void rain(){}
      public void openHall(String region){}
      public boolean spawnCapacityAvailable(){return capacity[0];}
      public Long spawn(String key,BadBloodContent.Spawn at,long tick){spawned[0]++;return 1L;}
    });
    Set<String> open=new HashSet<>(Arrays.asList("courtyard","crypts"));
    for(int tick=0;tick<1000;tick++)events.tick(open,false,true,tick);
    assertTrue(events.pending()>0);assertEquals(0,spawned[0]);
    capacity[0]=true;events.tick(open,false,true,1000);
    assertEquals(1,spawned[0]);
  }
  private static final ProfileSnapshot P = new DefinitionCompiler(
      DefinitionSource.classpath(BadBloodEventsTest.class.getClassLoader()))
      .compile("profiles/bad_blood_v1/profile-manifest.json");
  @Test public void encountersAreOncePerMatchPowerGatedAndHeldDuringIntermission() {
    List<String> spawns=new ArrayList<>(); int[] effects={0,0}; boolean[] blocked={true};
    BadBloodEvents e=new BadBloodEvents(P.badBlood,new BadBloodEvents.Port() {
      public void rain(){effects[0]++;}
      public void openHall(String region){assertEquals("great_hall",region);effects[1]++;}
      public Long spawn(String key,BadBloodContent.Spawn s,long tick){
        if(blocked[0])return null;spawns.add(key+"/"+s.mob);return (long)spawns.size();
      }
    });
    Set<String> open=new HashSet<>(Arrays.asList("courtyard","mansion","crypts","library","dungeon","balcony","graveyard"));
    e.tick(open,false,false,0);
    assertEquals(14,e.pending());assertEquals(1,effects[0]);assertTrue(spawns.isEmpty());
    e.tick(open,false,true,1);assertEquals(14,e.pending());
    blocked[0]=false;
    for(int i=2;i<20;i++)e.tick(open,false,true,i);
    assertEquals(14,spawns.size());assertEquals(0,e.pending());
    e.tick(open,true,true,20);assertEquals(15,spawns.size());
    assertEquals(15,new HashSet<>(spawns).size());
    assertEquals(0,effects[1]);
    e.beforeSpawn("Zombie",20);e.beforeSpawn("Wither",19);assertEquals(0,effects[1]);
    e.beforeSpawn("Wither",20);e.beforeSpawn("Wither",20);assertEquals(1,effects[1]);
    e.terminate();e.tick(open,true,true,21);assertEquals(15,spawns.size());assertEquals(0,e.pending());
  }
  @Test public void automaticHallUnlockOpensBothConnectionsAndIsIdempotent() {
    FakeCollisionWorld w=new FakeCollisionWorld();RegionGraph r=new RegionGraph(P.spatial,w);
    DoorService d=new DoorService(P.spatial,w,r,new TransactionService());d.installBarriers();
    d.unlockAutomatically("great_hall");long revision=r.revision();
    assertTrue(r.isOpen("great_hall"));assertFalse(r.isOpen("balcony"));
    for(SpatialDefinition.Door door:P.spatial.doors.values())if(door.regions.contains("great_hall")) {
      assertTrue(d.physicallyOpen(door.id));
      for(LegacyBlockState b:door.opened)assertEquals(b,w.readBlock(b.position));
    }
    d.unlockAutomatically("great_hall");assertEquals(revision,r.revision());
  }
  @Test public void encounterMobsHaveIndependentQuotaAndDoNotExpireAsChildren() throws Exception {
    int[] removals={0};
    MobLifecycleService m=new MobLifecycleService(UUID.randomUUID(),P,new MobLifecycleService.Port(){
      public MobLifecycleService.Location primaryLocation(MobLifecycleService.Plan p,DeterministicRandom r){throw new AssertionError();}
      public MobLifecycleService.Location childLocation(MobLifecycleService.Plan p,Vec3 at){return new MobLifecycleService.Location(at,null,true);}
      public MobLifecycleService.Geometry spawn(MobLifecycleService.Plan p,MobLifecycleService.Location l){return new MobLifecycleService.Geometry(l.feet,SafePositionQuery.body(l.feet,.6,1.8));}
      public void remove(long id,MobLifecycleService.Removal why){removals[0]++;}
      public void cancelActions(long id){}
      public void primaryRemoved(long id){throw new AssertionError("Encounter consumed wave quota");}
    },new DeterministicRandom(1));
    m.startRound("normal",1);
    BadBloodContent.Spawn spawn=P.badBlood.encounters.get(0).spawns.get(0);
    long id=m.spawnEncounter("crypt/0",spawn.mob,spawn.feet,1);
    assertEquals(id,(long)m.spawnEncounter("crypt/0",spawn.mob,spawn.feet,2));
    assertEquals(0,m.primaryAlive());assertEquals(1,m.childAlive());
    m.children(1000);assertNotNull(m.entry(id));
    new DamageService(P).periodic(new UUID(0,1),m.entry(id).hostile,1000,"test");
    m.combatDeath(id,new UUID(0,1),1001);
    assertEquals(0,m.childAlive());assertEquals(1,removals[0]);
    assertEquals(id,(long)m.spawnEncounter("crypt/0",spawn.mob,spawn.feet,1002));
    assertEquals(0,m.childAlive());
  }
}

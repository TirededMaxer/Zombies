package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.RoundScheduler;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.world.SafePositionQuery;
import java.util.*;
import org.junit.Test;

/** Old mob families are explicit pipeline fixtures for Prison's 3+3, then 3+3 death chain. */
public class PrisonDeathOffspringTest {
  static JsonObject combat() {
    JsonObject data=DomainFixtures.PROFILE.document("mob-combat-adopted");
    // Fixture roles: Zombie=boss, Pig Zombie=minion, Lil Bombie=follower, Wolf=guard.
    rule(data,"Zombie","Pig Zombie","Zombie Wolf");
    rule(data,"Pig Zombie","Lil Bombie","Zombie Wolf");
    return data;
  }
  static JsonObject rule(JsonObject data,String parent,String child,String guard) {
    for(JsonElement row:data.getAsJsonArray("mobs")) {
      JsonObject mob=row.getAsJsonObject();
      if(!mob.get("name").getAsString().equals(parent))continue;
      JsonObject skill=new JsonObject();skill.addProperty("kind","melee_only");
      JsonObject death=new JsonObject(),quotas=new JsonObject();
      quotas.addProperty(child,3);quotas.addProperty(guard,3);
      death.add("mob_quotas",quotas);skill.add("on_death",death);mob.add("skill",skill);
      return death;
    }
    throw new AssertionError(parent);
  }
  static ProfileSnapshot profile(JsonObject data,String id) {
    return DomainFixtures.withDocuments(Collections.singletonMap("mob-combat-adopted",data),
        m->m.addProperty("profileId",id));
  }
  static class Fixture implements MobLifecycleService.Port {
    final ProfileSnapshot p=profile(combat(),"prison_v1");
    final MobLifecycleService mobs=new MobLifecycleService(UUID.randomUUID(),p,this,new DeterministicRandom(1));
    final Set<Long> nativeIds=new HashSet<>();
    final UUID owner=UUID.randomUUID();
    int removedPrimary;
    boolean block;
    Fixture(){mobs.startRound("normal",10);}
    MobLifecycleService.Entry spawn() throws Exception {
      RoundScheduler schedule=new RoundScheduler(p,"normal",10,new DeterministicRandom(2));
      schedule.releaseDue(Long.MAX_VALUE);
      RoundScheduler.Token token=schedule.pendingTokens().stream().filter(t->t.mob.equals("Zombie")).findFirst().get();
      return mobs.entry(mobs.spawnPrimary(token,0));
    }
    void kill(MobLifecycleService.Entry entry,long tick) {
      assertTrue(new DamageService(p).periodic(owner,entry.hostile,10000,"test").killed);
      assertTrue(mobs.combatDeath(entry.plan.id,owner,tick));
    }
    public MobLifecycleService.Location primaryLocation(MobLifecycleService.Plan plan,DeterministicRandom random){
      return new MobLifecycleService.Location(new Vec3(8.5,64,8.5),p.spatial.windows.keySet().iterator().next(),false);
    }
    public MobLifecycleService.Location childLocation(MobLifecycleService.Plan plan,Vec3 preferred){
      return block?null:new MobLifecycleService.Location(preferred,null,true);
    }
    public MobLifecycleService.Geometry spawn(MobLifecycleService.Plan plan,MobLifecycleService.Location at){
      nativeIds.add(plan.id);return new MobLifecycleService.Geometry(at.feet,SafePositionQuery.body(at.feet,.6,1.8));
    }
    public void remove(long id,MobLifecycleService.Removal reason){nativeIds.remove(id);}
    public void cancelActions(long id){}
    public void primaryRemoved(long id){removedPrimary++;}
    long count(String mob){return mobs.entries().stream().filter(e->e.plan.mob.equals(mob)).count();}
  }

  @Test public void realLifecycleProducesBothDeathGenerationsAndCountsOnlyTheRootAsPrimary() throws Exception {
    Fixture f=new Fixture();MobLifecycleService.Entry root=f.spawn();f.kill(root,1);
    assertEquals(0,f.mobs.primaryAlive());assertEquals(6,f.mobs.queuedChildren());
    assertEquals(1,f.removedPrimary);assertFalse(f.mobs.combatDeath(root.plan.id,f.owner,1));
    f.mobs.children(1);assertEquals(3,f.count("Pig Zombie"));assertEquals(3,f.count("Zombie Wolf"));
    List<MobLifecycleService.Entry> children=new ArrayList<>(f.mobs.entries());
    for(MobLifecycleService.Entry child:children)if(child.plan.mob.equals("Pig Zombie"))f.kill(child,2);
    assertEquals(18,f.mobs.queuedChildren());f.mobs.children(2);
    assertEquals(9,f.count("Lil Bombie"));assertEquals(12,f.count("Zombie Wolf"));
    assertEquals(0,f.count("Pig Zombie"));assertEquals(21,f.mobs.childAlive());
    assertEquals(1,f.removedPrimary);assertEquals(4,f.mobs.kills(f.owner));
  }

  @Test public void blockedPlacementRetriesWithoutDuplicatingEitherFamilyAndTerminationClearsBoth() throws Exception {
    Fixture f=new Fixture();f.kill(f.spawn(),1);f.block=true;f.mobs.children(1);
    assertEquals(6,f.mobs.queuedChildren());assertEquals(0,f.mobs.childAlive());
    f.block=false;f.mobs.children(2);assertEquals(6,f.mobs.childAlive());assertEquals(6,f.nativeIds.size());
    f.mobs.terminate(3);assertTrue(f.nativeIds.isEmpty());assertEquals(0,f.mobs.queuedChildren());
  }

  @Test public void legacyMapsRejectMixedDeathDefinitions() {
    for(String id:Arrays.asList("dead_end_v1","bad_blood_v1"))
      try{profile(combat(),id);fail();}
      catch(DefinitionException expected){assertTrue(expected.getMessage().contains("requires the Prison"));}
    assertNull(DomainFixtures.PROFILE.mobContent.deathChildren.get("Zombie"));
  }

  @Test public void invalidOrAmbiguousQuotasDoNotCompile() {
    for(JsonElement count:Arrays.asList(new JsonPrimitive(0),new JsonPrimitive(-1),
        new JsonPrimitive(1.5),new JsonPrimitive(97),new JsonPrimitive("3"))){
      JsonObject data=combat();JsonObject death=rule(data,"Zombie","Pig Zombie","Zombie Wolf");
      death.getAsJsonObject("mob_quotas").add("Pig Zombie",count);
      try{profile(data,"prison_v1");fail();}catch(DefinitionException expected){}
    }
    JsonObject data=combat();JsonObject death=rule(data,"Zombie","Pig Zombie","Zombie Wolf");
    death.addProperty("mob","Pig Zombie");
    try{profile(data,"prison_v1");fail();}catch(DefinitionException expected){assertTrue(expected.getMessage().contains("conflict"));}
    data=combat();death=rule(data,"Zombie","Pig Zombie","Zombie Wolf");
    death.add("mob_quotas",new JsonObject());
    try{profile(data,"prison_v1");fail();}catch(DefinitionException expected){}
    data=combat();death=rule(data,"Zombie","Pig Zombie","Zombie Wolf");
    death.getAsJsonObject("mob_quotas").addProperty("Unknown Prison Mob",1);
    try{profile(data,"prison_v1");fail();}catch(DefinitionException expected){assertTrue(expected.getMessage().contains("unknown child"));}
  }
}

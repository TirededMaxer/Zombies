package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.DamageService;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.core.Vec3;
import java.util.*;
import org.junit.Test;

/** Actual Prison names, source quotas and HP; native geometry/visuals remain explicit process fixtures. */
public class PrisonSourceDeathChainTest {
  static final String ROOT="Angry Prisoner Zombie",MINION=ROOT+" Minion",FOLLOWER=ROOT+" Follower",GUARD="Guard Zombie";
  static ProfileSnapshot profile() throws Exception {return PrisonEnemyCombatTest.profile(1,null,ROOT,MINION,FOLLOWER,GUARD);}
  static long count(MobLifecycleService mobs,String family) {return mobs.entries().stream().filter(e->e.plan.mob.equals(family)).count();}
  static void kill(EnemyAiFixture f,MobLifecycleService.Entry e,long tick) {
    assertTrue(new DamageService(f.profile).periodic(f.player().id,e.hostile,10000,"fixture").killed);
    assertTrue(f.mobs.combatDeath(e.plan.id,f.player().id,tick));
  }
  @Test public void sourceNamedBossAndThreeMinionsProduceTheExactTwoGenerationChainInAllModes() throws Exception {
    String[] modes={"normal","hard","rip"};double[][] hp={{300,200,50,27},{550,205,55,32},{750,210,60,37}};
    ProfileSnapshot p=profile();
    for(int i=0;i<modes.length;i++) {
      EnemyAiFixture f=new EnemyAiFixture(p,"Zombie",modes[i]);f.mobs.startRound(modes[i],10);
      MobLifecycleService.Entry root=f.mobs.entry(f.mobs.spawnEncounter("source-boss",ROOT,new Vec3(0,64,0),0));
      assertTrue(root.plan.definition.boss());assertEquals(hp[i][0],root.hostile.hp(),0);kill(f,root,1);
      assertEquals(6,f.mobs.queuedChildren());f.mobs.children(1);
      assertEquals(3,count(f.mobs,MINION));assertEquals(3,count(f.mobs,GUARD));
      for(MobLifecycleService.Entry e:new ArrayList<>(f.mobs.entries()))if(e.plan.mob.equals(MINION)) {
        assertEquals(hp[i][1],e.hostile.hp(),0);kill(f,e,2);
      }
      assertEquals(18,f.mobs.queuedChildren());f.mobs.children(2);
      assertEquals(9,count(f.mobs,FOLLOWER));assertEquals(12,count(f.mobs,GUARD));assertEquals(21,f.mobs.childAlive());
      for(MobLifecycleService.Entry e:f.mobs.entries())assertEquals(e.plan.mob.equals(FOLLOWER)?hp[i][2]:hp[i][3],e.hostile.hp(),0);
      assertEquals(4,f.mobs.kills(f.player().id));assertFalse(f.mobs.combatDeath(root.plan.id,f.player().id,2));
      f.mobs.terminate(3);assertEquals(0,f.mobs.childAlive());assertEquals(0,f.mobs.queuedChildren());
    }
  }
  @Test public void pendingDescendantsRetainTheirSourceFamiliesAndCannotSplitAgainOnTechnicalCleanup() throws Exception {
    ProfileSnapshot p=profile();EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");f.mobs.startRound("normal",10);
    MobLifecycleService.Entry root=f.mobs.entry(f.mobs.spawnEncounter("cleanup",ROOT,new Vec3(0,64,0),0));
    kill(f,root,1);assertEquals(6,f.mobs.queuedChildren());f.mobs.terminate(2);
    assertEquals(0,f.mobs.queuedChildren());assertEquals(0,f.mobs.childAlive());assertEquals(1,f.mobs.kills(f.player().id));
    assertNull(p.mobContent.deathChildren.get(FOLLOWER));assertNull(p.mobContent.deathChildren.get(GUARD));
  }
  @Test public void sourceQuotasRejectMissingFamiliesFractionalCountsAndDuplicateCombatRules() throws Exception {
    for(JsonElement count:Arrays.asList(new JsonPrimitive(0),new JsonPrimitive(1.5),new JsonPrimitive(97),new JsonPrimitive("3"))) {
      JsonObject input=io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.source();
      for(JsonElement e:input.getAsJsonArray("families"))if(e.getAsJsonObject().get("name").getAsString().equals(ROOT))
        e.getAsJsonObject().getAsJsonObject("death_offspring_quotas").add(MINION,count);
      try {new PrisonEnemyContent(input);fail();}catch(DefinitionException expected) {}
    }
    JsonObject input=io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.source();
    for(JsonElement e:input.getAsJsonArray("families"))if(e.getAsJsonObject().get("name").getAsString().equals(ROOT))
      e.getAsJsonObject().getAsJsonObject("death_offspring_quotas").addProperty("Unknown",1);
    try {new PrisonEnemyContent(input);fail();}catch(DefinitionException expected) {}
    PrisonEnemyContent source=new PrisonEnemyContent(io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.source());
    JsonObject original=DomainFixtures.PROFILE.mobs.get("Zombie").combat(),skill=new JsonObject();skill.addProperty("kind","melee_only");skill.add("on_death",new JsonObject());original.add("skill",skill);
    try {source.combat(ROOT,original);fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Duplicate"));}
  }
}

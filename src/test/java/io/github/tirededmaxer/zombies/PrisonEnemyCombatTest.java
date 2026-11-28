package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import org.junit.Test;

/** Independent Prison attributes/combat; old map geometry/models are explicit process fixtures. */
public class PrisonEnemyCombatTest {
  static ProfileSnapshot profile(double probability) throws Exception {return profile(probability,null);}
  static ProfileSnapshot profile(double probability,JsonObject warden,String... extraFamilies) throws Exception {
    JsonObject inputs=io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.source();
    for(JsonElement e:inputs.getAsJsonArray("families"))if(e.getAsJsonObject().get("name").getAsString().equals("Frost Zombie"))
      e.getAsJsonObject().getAsJsonObject("combat_overrides").getAsJsonObject("melee_slowness").addProperty("probability",probability);
    JsonObject combat=DomainFixtures.PROFILE.document("mob-combat-adopted"),attributes=DomainFixtures.PROFILE.document("mob-attributes-adopted"),visuals=DomainFixtures.PROFILE.document("mob-visuals-adopted");
    combat.add("ranged",io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.runtime("mob-combat-adopted").get("ranged"));
    JsonObject particles=DomainFixtures.PROFILE.document("particle-presets");
    List<String> names=new ArrayList<>(Arrays.asList("Frost Zombie","Nurse Zombie"));names.addAll(Arrays.asList(extraFamilies));
    for(String name:names) {
      particles.getAsJsonObject("mob_event_bindings").add(name,particles.getAsJsonObject("mob_event_bindings").get("Zombie").deepCopy());
      JsonObject mob=io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.row("mob-combat-adopted","mobs",name);
      // This combat harness deliberately supplies its own geometry; source sites are tested separately.
      mob.addProperty("spawn_profile","window");combat.getAsJsonArray("mobs").add(mob);
      JsonObject attr=io.github.tirededmaxer.zombies.definition.PrisonEnemyContentTest.row("mob-attributes-adopted","families",name);attributes.getAsJsonArray("families").add(attr);
      JsonObject visual=visuals.getAsJsonArray("variants").get(0).getAsJsonObject().deepCopy();visual.addProperty("mob",name);visual.addProperty("id","process_fixture_"+name.replace(' ','_').toLowerCase());visuals.getAsJsonArray("variants").add(visual);
    }
    Map<String,JsonElement> docs=new HashMap<>();docs.put("mob-combat-adopted",combat);docs.put("mob-attributes-adopted",attributes);docs.put("mob-visuals-adopted",visuals);docs.put("prison-enemies",inputs);docs.put("particle-presets",particles);
    if(warden!=null)docs.put("prison-warden",warden);
    return DomainFixtures.withDocuments(docs,manifest->{
      manifest.addProperty("profileId","prison_v1");JsonObject entry=new JsonObject();entry.addProperty("path","profiles/prison_v1/data/prison-enemies.json");manifest.getAsJsonArray("files").add(entry);
      if(warden!=null) {JsonObject w=new JsonObject();w.addProperty("path","profiles/prison_v1/data/prison-warden.json");manifest.getAsJsonArray("files").add(w);}
      JsonObject counts=manifest.getAsJsonObject("expectedCounts");counts.addProperty("documents",counts.get("documents").getAsInt()+(warden==null?1:2));counts.addProperty("mobFamilies",counts.get("mobFamilies").getAsInt()+names.size());counts.addProperty("visuals",counts.get("visuals").getAsInt()+names.size());
    });
  }
  static MobLifecycleService.Entry frost(EnemyAiFixture f) throws Exception {
    return f.mobs.entry(f.mobs.spawnEncounter("frost","Frost Zombie",new Vec3(0,64,0),0));
  }
  @Test public void successfulFrostHitAppliesFiveSecondSlownessThreeAndRefreshes() throws Exception {
    ProfileSnapshot p=profile(1);EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");f.player().move(new Vec3(0,64,.5));
    MobLifecycleService.Entry frost=frost(f);
    assertTrue(f.enemy.melee(frost,f.player(),60)>0);assertEquals(100,f.enemy.debuffTicks(f.player().id,"slowness",60));assertEquals(2,f.enemy.slownessAmplifier(f.player().id,60));
    assertEquals(0,f.enemy.melee(frost,f.player(),61),0);assertEquals(99,f.enemy.debuffTicks(f.player().id,"slowness",61));
    assertTrue(f.enemy.melee(frost,f.player(),70)>0);assertEquals(100,f.enemy.debuffTicks(f.player().id,"slowness",70));
    assertEquals(0,f.spread.drawCount());assertEquals(1,f.enemy.debuffTicks(f.player().id,"slowness",169));assertEquals(0,f.enemy.debuffTicks(f.player().id,"slowness",170));
  }
  @Test public void wallImmunityZeroProbabilityAndDownStateCannotApplyOrRetainSlow() throws Exception {
    ProfileSnapshot p=profile(0);EnemyAiFixture zero=new EnemyAiFixture(p,"Zombie","normal");zero.player().move(new Vec3(0,64,.5));
    assertTrue(zero.enemy.melee(frost(zero),zero.player(),60)>0);assertEquals(0,zero.enemy.debuffTicks(zero.player().id,"slowness",0));assertEquals(0,zero.spread.drawCount());
    p=profile(1);EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");MobLifecycleService.Entry frost=frost(f);f.player().move(new Vec3(0,64,.5));
    f.world.shape(new BlockPos(0,64,0),new Bounds(new Vec3(-1,64,.2),new Vec3(1,66,.3)));
    assertEquals(0,f.enemy.melee(frost,f.player(),60),0);assertEquals(0,f.enemy.debuffTicks(f.player().id,"slowness",60));f.world.blocks.clear();
    f.life.damage(f.player().id,1000,0,60);f.life.machineRevive(Collections.singletonMap(f.player().id,f.player().downAnchor()),61);
    assertEquals(0,f.enemy.melee(frost,f.player(),62),0);assertEquals(0,f.enemy.debuffTicks(f.player().id,"slowness",3));
    assertTrue(f.enemy.melee(frost,f.player(),121)>0);assertTrue(f.enemy.debuffTicks(f.player().id,"slowness",121)>0);
    f.life.damage(f.player().id,1000,0,132);assertEquals(0,f.enemy.debuffTicks(f.player().id,"slowness",132));
    f.life.machineRevive(Collections.singletonMap(f.player().id,f.player().downAnchor()),133);assertEquals(0,f.enemy.debuffTicks(f.player().id,"slowness",193));
  }
  @Test public void partialChanceIsDeterministicAndCleanupRemovesOutstandingSlowness() throws Exception {
    ProfileSnapshot p=profile(.5);EnemyAiFixture one=new EnemyAiFixture(p,"Zombie","normal"),two=new EnemyAiFixture(p,"Zombie","normal");
    one.player().move(new Vec3(0,64,.5));two.player().move(new Vec3(0,64,.5));MobLifecycleService.Entry a=frost(one),b=frost(two);
    one.enemy.melee(a,one.player(),60);two.enemy.melee(b,two.player(),60);assertEquals(1,one.spread.drawCount());
    assertEquals(one.enemy.debuffTicks(one.player().id,"slowness",60),two.enemy.debuffTicks(two.player().id,"slowness",60));
    one.enemy.clearRound();assertEquals(0,one.enemy.debuffTicks(one.player().id,"slowness",0));
  }
  @Test public void nurseSelfHealUsesAbsoluteHpAndDoesNotHealOtherEnemiesOrExceedCap() throws Exception {
    ProfileSnapshot p=profile(1);EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");
    MobLifecycleService.Entry nurse=f.mobs.entry(f.mobs.spawnEncounter("nurse","Nurse Zombie",new Vec3(0,64,0),0));
    MobLifecycleService.Entry other=f.mobs.entry(f.mobs.spawnEncounter("other","Frost Zombie",new Vec3(1,64,0),0));
    DamageService damage=new DamageService(p);damage.periodic(f.player().id,nurse.hostile,5,"test");damage.periodic(f.player().id,other.hostile,5,"test");
    double before=nurse.hostile.hp(),otherBefore=other.hostile.hp();
    f.frame(119);assertEquals(before,nurse.hostile.hp(),0);f.frame(120);assertEquals(before+2,nurse.hostile.hp(),0);assertEquals(otherBefore,other.hostile.hp(),0);
    f.frame(240);f.frame(360);assertEquals(20,nurse.hostile.hp(),0);
  }
}

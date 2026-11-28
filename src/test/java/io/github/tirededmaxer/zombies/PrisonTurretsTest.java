package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.PrisonTurrets;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

/** Turret scheduling/transactions only. Native placement, skill UI and damage policy are separate. */
public class PrisonTurretsTest {
  static JsonObject resource() throws Exception {
    try (Reader r=new InputStreamReader(PrisonTurretsTest.class.getResourceAsStream(
        "/profiles/prison_v1/data/prison-turret.json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }

  static class Fixture implements PrisonTurrets.Port {
    final PlayerSession a=DomainFixtures.player(1,new Vec3(0,70,0));
    final PlayerSession b=DomainFixtures.player(2,new Vec3(1,70,0));
    final LifeStateMachine life=DomainFixtures.life(a,b);
    final TransactionService transactions=new TransactionService();
    final PrisonTurretContent content;
    final PrisonTurrets turrets;
    final Map<Long,Hostile> mobs=new LinkedHashMap<>();
    final Set<UUID> models=new HashSet<>(),quantum=new HashSet<>();
    final Set<Long> blocked=new HashSet<>();
    final List<Long> ticks=new ArrayList<>(),targets=new ArrayList<>();
    final List<Double> damages=new ArrayList<>();
    ReasonCode guard=ReasonCode.OK;
    boolean failSpawn,failRemove;

    Fixture() throws Exception {
      content=new PrisonTurretContent(resource());
      turrets=new PrisonTurrets(new UUID(10,1),content,life,transactions,this);
    }
    public ReasonCode guard(PlayerSession p,Vec3 at){return guard;}
    public boolean quantum(UUID p){return quantum.contains(p);}
    public Collection<Hostile> hostiles(){return mobs.values();}
    public boolean visible(PrisonTurrets.Turret t,Hostile h){return !blocked.contains(h.id);}
    public void spawn(PrisonTurrets.Turret t){
      models.add(t.id);
      if(failSpawn)throw new IllegalStateException("partial native turret creation");
    }
    public void remove(PrisonTurrets.Turret t){
      if(failRemove)throw new IllegalStateException("native turret removal failed");
      models.remove(t.id);
    }
    public void fire(PrisonTurrets.Turret t,Hostile target,double damage,long tick){
      ticks.add(tick);targets.add(target.id);damages.add(damage);
    }
    Hostile mob(long id,Vec3 at){
      MobDefinition def=DomainFixtures.PROFILE.mobs.get("Zombie");
      Hostile h=new Hostile(id,def,def.attributes(1,1,100,1,1,false),false,at,
          new Bounds(at.add(new Vec3(-.3,0,-.3)),at.add(new Vec3(.3,1.8,.3))));
      mobs.put(id,h);return h;
    }
    TransactionService.Receipt deploy(PlayerSession p,long tick){
      return turrets.deploy(UUID.randomUUID(),p,p.feet(),tick,true);
    }
  }

  @Test public void shippedParametersRetainThePostPatchRatesAndPrisonOnlyIdentity() throws Exception {
    PrisonTurretContent c=new PrisonTurretContent(resource());
    assertEquals(5,c.damageHp,0);assertEquals(5,c.shotsPerSecond);
    assertEquals(6,c.quantumShotsPerSecond);assertEquals(25,c.rangeSquared,0);
    assertEquals(400,c.activeTicks);assertEquals(1200,c.cooldownTicks);
    assertEquals(1450,c.price);assertEquals("deployable_turret",c.requiredBuildable);
    JsonObject invalid=resource();invalid.addProperty("profileId","bad_blood_v1");
    try{new PrisonTurretContent(invalid);fail();}
    catch(DefinitionException expected){assertTrue(expected.getMessage().contains("Not a Prison"));}
    JsonObject data=resource();
    try {
      DomainFixtures.withDocuments(Collections.singletonMap("prison-turret",data),manifest->{
        JsonObject file=new JsonObject();
        file.addProperty("path","profiles/prison_v1/data/prison-turret.json");
        manifest.getAsJsonArray("files").add(file);
        manifest.getAsJsonObject("expectedCounts").addProperty("documents",33);
      });
      fail();
    }catch(DefinitionException expected){
      assertTrue(expected.getMessage().contains("Prison turret in another map profile"));
    }
    assertNull(DomainFixtures.PROFILE.prisonTurret);
  }

  @Test public void normalAndQuantumDeliverExactlyFiveAndSixShotsPerSecond() throws Exception {
    for(boolean quantum:Arrays.asList(false,true)){
      Fixture f=new Fixture();
      if(quantum)f.quantum.add(f.a.id);
      f.mob(1,new Vec3(0,70,3));
      assertTrue(f.deploy(f.a,0).accepted());
      for(int tick=0;tick<400;tick++)f.turrets.tick(tick);
      assertEquals(quantum?120:100,f.ticks.size());
      for(int second=0;second<20;second++){
        final int start=second*20;
        assertEquals(quantum?6:5,f.ticks.stream().filter(t->t>=start && t<start+20).count());
      }
      assertTrue(f.damages.stream().allMatch(d->d==5));
      f.turrets.tick(400);
      assertTrue(f.turrets.active().isEmpty());assertTrue(f.models.isEmpty());
      assertEquals(800,f.turrets.cooldownRemaining(f.a.id,400));
    }
  }

  @Test public void compiledPrisonContentRequiresRecipeAndRealReferencedRegions() throws Exception {
    JsonObject buildables=PrisonWallShopTest.buildablesOnTestGeometry();
    Map<String,JsonElement> documents=new HashMap<>();
    documents.put("prison-buildables",buildables);
    documents.put("prison-turret",resource());
    java.util.function.Consumer<JsonObject> manifestEdit=manifest->{
      manifest.addProperty("profileId","prison_v1");
      for(String name:documents.keySet()) {
        JsonObject file=new JsonObject();
        file.addProperty("path","profiles/prison_v1/data/"+name+".json");
        manifest.getAsJsonArray("files").add(file);
      }
      manifest.getAsJsonObject("expectedCounts").addProperty("documents",34);
    };
    ProfileSnapshot p=DomainFixtures.withDocuments(documents,manifestEdit);
    assertNotNull(p.prisonTurret);assertNotNull(p.prisonBuildables);
    buildables.getAsJsonArray("parts").get(0).getAsJsonObject()
        .getAsJsonArray("regions").set(0,new JsonPrimitive("not_a_real_region"));
    try{DomainFixtures.withDocuments(documents,manifestEdit);fail();}
    catch(DefinitionException expected){
      assertTrue(expected.getMessage().contains("Prison part references an unknown map region"));
    }
    buildables.getAsJsonArray("parts").get(0).getAsJsonObject()
        .getAsJsonArray("regions").set(0,new JsonPrimitive("hotel"));
    documents.get("prison-turret").getAsJsonObject().addProperty("required_buildable","unknown_recipe");
    try{DomainFixtures.withDocuments(documents,manifestEdit);fail();}
    catch(DefinitionException expected){
      assertTrue(expected.getMessage().contains("Prison turret requires its buildable recipe"));
    }
  }

  @Test public void rangeExitAndBlockedSightReleaseTheTargetAndReacquire() throws Exception {
    Fixture f=new Fixture();
    Hostile near=f.mob(1,new Vec3(0,70,2));
    Hostile farther=f.mob(2,new Vec3(0,70,4));
    f.mob(3,new Vec3(0,70,6));
    assertTrue(f.deploy(f.a,0).accepted());
    f.turrets.tick(0);assertEquals(Long.valueOf(1),f.targets.get(0));
    near.move(new Vec3(0,70,6),near.bounds());
    f.turrets.tick(1);assertEquals(2,f.turrets.active().iterator().next().target());
    f.turrets.tick(4);assertEquals(Long.valueOf(2),f.targets.get(1));
    f.blocked.add(2L);f.turrets.tick(5);
    assertEquals(-1,f.turrets.active().iterator().next().target());
    f.turrets.tick(8);assertEquals(2,f.targets.size());
    f.blocked.clear();f.turrets.tick(12);
    assertEquals(Long.valueOf(farther.id),f.targets.get(2));
  }

  @Test public void deadTargetsCannotRetainTheLock() throws Exception {
    Fixture f=new Fixture();Hostile first=f.mob(1,new Vec3(0,70,2));
    f.mob(2,new Vec3(0,70,3));assertTrue(f.deploy(f.a,0).accepted());
    f.turrets.tick(0);
    new DamageService(DomainFixtures.PROFILE).spell(f.a.id,first);
    f.turrets.tick(4);assertEquals(Long.valueOf(2),f.targets.get(1));
  }

  @Test public void repeatedInputsAndInvalidPlacementDoNotCreateExtraModelsOrCooldowns() throws Exception {
    Fixture f=new Fixture();
    f.guard=ReasonCode.NO_SAFE_POSITION;
    assertEquals(ReasonCode.NO_SAFE_POSITION,f.deploy(f.a,0).reason);
    assertTrue(f.models.isEmpty());assertEquals(0,f.turrets.cooldownRemaining(f.a.id,0));
    f.guard=ReasonCode.OK;UUID receipt=UUID.randomUUID();
    TransactionService.Receipt first=f.turrets.deploy(receipt,f.a,f.a.feet(),0,true);
    assertTrue(first.accepted());
    assertSame(first,f.turrets.deploy(receipt,f.a,new Vec3(0,70,0),0,true));
    assertEquals(1,f.models.size());
    assertEquals(ReasonCode.COOLDOWN,f.deploy(f.a,1).reason);
    assertTrue(f.deploy(f.b,1).accepted());assertEquals(2,f.models.size());
    f.life.damage(f.b.id,100,0,60);
    assertEquals(ReasonCode.NOT_ALIVE,f.deploy(f.b,2).reason);
    assertEquals(ReasonCode.STALE_SESSION,f.deploy(DomainFixtures.player(99,f.a.feet()),2).reason);
    assertEquals(ReasonCode.WRONG_STATE,
        f.turrets.deploy(UUID.randomUUID(),f.a,f.a.feet(),2,false).reason);
    assertEquals(0,f.a.wallet.balance());
  }

  @Test public void cooldownExpiresAtSixtySecondsAndLaterTicksDoNotBacklogFire() throws Exception {
    Fixture f=new Fixture();f.mob(1,new Vec3(0,70,2));
    assertTrue(f.deploy(f.a,0).accepted());
    f.turrets.tick(0);f.turrets.tick(0);assertEquals(1,f.ticks.size());
    f.turrets.tick(200);assertEquals(2,f.ticks.size());
    f.turrets.tick(400);
    assertEquals(ReasonCode.COOLDOWN,f.deploy(f.a,1199).reason);
    assertTrue(f.deploy(f.a,1200).accepted());
    assertEquals(1,f.turrets.active().size());
  }

  @Test public void liveQuantumUpgradeDoesNotCreateAFreeShot() throws Exception {
    Fixture f=new Fixture();f.mob(1,new Vec3(0,70,2));
    assertTrue(f.deploy(f.a,0).accepted());f.turrets.tick(0);
    f.quantum.add(f.a.id);f.turrets.tick(1);
    assertTrue(f.turrets.active().iterator().next().quantum());
    assertEquals(Collections.singletonList(0L),f.ticks);
    for(long tick=2;tick<=21;tick++)f.turrets.tick(tick);
    assertEquals(Arrays.asList(0L,5L,8L,11L,15L,18L,21L),f.ticks);
  }

  @Test public void partialSpawnRollsBackModelAndCooldownAndRollbackFailureIsReported() throws Exception {
    Fixture f=new Fixture();f.failSpawn=true;
    assertEquals(ReasonCode.TECHNICAL_ERROR,f.deploy(f.a,0).reason);
    assertTrue(f.models.isEmpty());assertTrue(f.turrets.active().isEmpty());
    assertEquals(0,f.turrets.cooldownRemaining(f.a.id,0));
    f.failRemove=true;
    try{f.deploy(f.a,0);fail();}
    catch(TransactionService.TransactionFault expected){
      assertEquals("partial native turret creation",expected.getCause().getMessage());
      assertEquals(1,expected.getCause().getSuppressed().length);
    }
  }

  @Test public void terminationCleansAllTurretsAndFreshMatchHasNoCooldown() throws Exception {
    Fixture f=new Fixture();assertTrue(f.deploy(f.a,0).accepted());assertTrue(f.deploy(f.b,0).accepted());
    f.turrets.terminate();f.turrets.terminate();
    assertTrue(f.models.isEmpty());assertTrue(f.turrets.active().isEmpty());
    assertEquals(ReasonCode.WRONG_STATE,f.deploy(f.a,1).reason);
    Fixture fresh=new Fixture();assertTrue(fresh.deploy(fresh.a,0).accepted());
  }
}

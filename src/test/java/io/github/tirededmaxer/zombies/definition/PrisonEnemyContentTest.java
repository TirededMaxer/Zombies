package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.DomainFixtures;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Actual independent Prison enemy inputs; native world and whole-profile acceptance are separate. */
public class PrisonEnemyContentTest {
  public static JsonObject source() throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/prison-enemies.json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }
  static MobDefinition mob(PrisonEnemyContent data,String name) {
    try {
      JsonObject combat=row("mob-combat-adopted","mobs",name),attributes=row("mob-attributes-adopted","families",name);
      JsonObject spawns=runtime("mob-combat-adopted").getAsJsonObject("spawn_profiles");
      return new MobDefinition(data.combat(name,combat),data.attributes(name,attributes),
          new MobSpawnRule(spawns.getAsJsonObject(combat.get("spawn_profile").getAsString()),name),name);
    }catch(IOException bad){throw new UncheckedIOException(bad);}
  }
  public static JsonObject runtime(String name) throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/"+name+".json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }
  public static JsonObject row(String file,String array,String name) throws IOException {
    for(JsonElement e:runtime(file).getAsJsonArray(array))if(e.getAsJsonObject().get("name").getAsString().equals(name))return e.getAsJsonObject();
    throw new IllegalArgumentException("Unknown independent Prison family: "+name);
  }
  @Test public void allThirtyFiveSourceFamiliesCoverTheNormalWaveNamesAndAbsoluteDifficultyHp() throws Exception {
    PrisonEnemyContent data=new PrisonEnemyContent(source());assertEquals(35,data.names().size());
    JsonObject normal;
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/rounds-designed-normal.json"),StandardCharsets.UTF_8)) {
      normal=JsonParser.parseReader(r).getAsJsonObject();
    }
    for(JsonElement round:normal.getAsJsonArray("rounds"))for(JsonElement wave:round.getAsJsonObject().getAsJsonArray("waves"))
      assertTrue(data.names().containsAll(wave.getAsJsonObject().getAsJsonObject("mob_quotas").keySet()));
    for(String name:data.names())for(String mode:Arrays.asList("normal","hard","rip")) {
      MobDefinition m=mob(data,name);
      assertTrue(m.attributes(mode,1,1,1.25,2,false).health>0);
    }
    MobDefinition warden=mob(data,"Warden");
    assertEquals(2000,warden.attributes("normal",30,1,2,3,false).health,0);
    assertEquals(550,warden.attributes("hard",30,1,2,3,false).health,0);
    assertEquals(750,warden.attributes("rip",30,1,2,3,false).health,0);
  }
  @Test public void prisonerAndBlazeFootnotesApplyAtTheirOwnRoundBoundaries() throws Exception {
    PrisonEnemyContent data=new PrisonEnemyContent(source());MobDefinition prisoner=mob(data,"Prisoner Zombie");
    assertEquals(25,prisoner.attributes("hard",10,1,1,1,false).health,0);
    assertEquals(28,prisoner.attributes("hard",11,1,1,1,false).health,0);
    assertEquals(28,prisoner.attributes("hard",21,5,1,1,false).health,0);
    assertEquals(30,prisoner.attributes("hard",22,1,1,1,false).health,0);
    MobDefinition blaze=mob(data,"Blaze");
    assertEquals(45,blaze.attributes("hard",10,1,1,1,false).health,0);
    assertEquals(48,blaze.attributes("hard",11,1,1,1,false).health,0);
    assertEquals(50,blaze.attributes("hard",21,1,1,1,false).health,0);
    assertEquals(55,blaze.attributes("rip",21,1,1,1,false).health,0);
  }
  @Test public void wardenGuardHpIsAChildOverrideRatherThanGlobalGuardProgression() throws Exception {
    MobDefinition guard=mob(new PrisonEnemyContent(source()),"Guard Zombie");
    MobDefinition.Attributes base=guard.attributes("rip",30,1,1,1,false);
    assertEquals(42,base.health,0);
    assertEquals(47,guard.childAttributes(base,"Warden","rip",30,1,1).health,0);
    assertEquals(42,guard.childAttributes(base,"Angry Prisoner Zombie","rip",30,1,1).health,0);
    assertEquals(42,guard.childAttributes(base,"Warden","rip",29,1,1).health,0);
  }
  @Test public void malformedHealthAndOldMapInjectionAreRejected() throws Exception {
    JsonObject bad=source();bad.getAsJsonArray("families").get(0).getAsJsonObject().getAsJsonObject("health_by_difficulty")
        .getAsJsonArray("normal").get(0).getAsJsonObject().addProperty("hp",-1);
    try {new PrisonEnemyContent(bad);fail();}catch(DefinitionException expected) {}
    JsonObject data=source();
    for(String map:Arrays.asList("dead_end_v1","bad_blood_v1")) {
      try {DomainFixtures.withDocuments(Collections.singletonMap("prison-enemies",data),manifest->{
        manifest.addProperty("profileId",map);JsonObject entry=new JsonObject();entry.addProperty("path","profiles/prison_v1/data/prison-enemies.json");
        manifest.getAsJsonArray("files").add(entry);JsonObject counts=manifest.getAsJsonObject("expectedCounts");counts.addProperty("documents",counts.get("documents").getAsInt()+1);
      });fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Prison enemy inputs require"));}
    }
  }
  @Test public void independentSpawnPoliciesStayInsideMeasuredPrisonRegionsAndRetainDistinctCombatRoles() throws Exception {
    PrisonEnemyContent data=new PrisonEnemyContent(source());JsonObject spatial=runtime("spatial-survey");
    Map<String,Set<String>> floors=new HashMap<>();
    for(JsonElement r:spatial.getAsJsonArray("regions")) {
      JsonObject region=r.getAsJsonObject();Set<String> points=new HashSet<>();
      for(JsonElement p:region.getAsJsonArray("floor_cells")) {JsonArray at=p.getAsJsonArray();points.add(at.get(0).getAsInt()+":"+at.get(1).getAsInt()+":"+at.get(2).getAsInt());}
      floors.put(region.get("id").getAsString(),points);
    }
    for(String name:data.names()) {
      MobDefinition m=mob(data,name);
      for(MobSpawnRule.Site s:m.spawn.sites)assertTrue(name+":"+s.feet,floors.get(s.region).contains(
          (int)Math.floor(s.feet.x)+":"+(int)Math.floor(s.feet.y)+":"+(int)Math.floor(s.feet.z)));
      for(String mode:Arrays.asList("normal","hard","rip"))for(int r=1;r<=30;r++) {
        MobDefinition.Attributes a=m.attributes(mode,r,1,1,1,false);
        assertTrue(name,a.health>0 && a.movement>0 && a.followRange==40 && a.armor>=0 && a.armor<=20);
      }
    }
    assertEquals(20,mob(data,"Celled Prisoner Zombie").spawn.sites.size());
    assertEquals(MobSpawnRule.Kind.SITES,mob(data,"Guard Zombie").spawn.kind);
    assertEquals(7,mob(data,"Guard Zombie").spawn.sites.size());
    assertEquals(MobSpawnRule.Kind.WINDOW,mob(data,"Warden").spawn.kind);
    assertTrue(mob(data,"Blaze").spawn.stationary);assertEquals(9,mob(data,"Blaze").spawn.sites.size());
    assertFalse(mob(data,"Bomb").meleeEnabled);assertTrue(mob(data,"Prisoner Pigman").immune("fire"));
    assertFalse(mob(data,"Prisoner Zombie").immune("fire"));
    assertTrue(mob(data,"Baby Prisoner Pigman").attributes("normal",1,1,1,1,false).movement
        >mob(data,"Prisoner Pigman").attributes("normal",1,1,1,1,false).movement);
    assertTrue(mob(data,"Celled Prisoner Pigman Follower").attributes("normal",1,1,1,1,false).movement
        <mob(data,"Celled Prisoner Zombie").attributes("normal",1,1,1,1,false).movement);
    assertTrue(mob(data,"Scuba Zombie").attackTicks<mob(data,"Prisoner Zombie").attackTicks);
    MobDefinition tank=mob(data,"Tank Zombie");
    assertTrue(tank.attributes("normal",11,1,1,1,false).movement>tank.attributes("normal",10,1,1,1,false).movement);
    assertTrue(tank.immune("projectile_knockback"));assertFalse(tank.immune("knockback"));
    assertEquals(3,mob(data,"Blaze").skill.count);assertEquals(MobSkill.Kind.FIREBALL_BURST,mob(data,"Blaze").skill.kind);
    assertEquals(3,mob(data,"Human Zombie").skill.count);
  }
}

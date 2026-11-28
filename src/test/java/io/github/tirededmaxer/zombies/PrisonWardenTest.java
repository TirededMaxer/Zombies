package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Explicit synthetic clock/ballistic parameters exercise real Warden routing, not original-server tuning. */
public class PrisonWardenTest {
  static JsonObject fixture() {
    return JsonParser.parseString("{\"schemaVersion\":1,\"profileId\":\"prison_v1\","
        +"\"first_ticks\":{\"normal\":2,\"hard\":2,\"rip\":1},\"cooldown_ticks\":{\"normal\":5,\"hard\":4,\"rip\":3},"
        +"\"windup_ticks\":{\"summon\":3,\"fireball\":1,\"lightning\":4},\"summon_warning_interval_ticks\":1,\"lightning_warning_interval_ticks\":1,"
        +"\"fireball\":{\"count\":3,\"interval_ticks\":2,\"lifetime_ticks\":12,\"speed\":0.5,\"gravity\":0,\"damage_hp\":2,\"blast_radius\":1,\"fire_ticks\":0},"
        +"\"lightning\":{\"radius\":3,\"damage_hp\":4,\"line_of_sight\":true,\"bypass_armor\":false},"
        +"\"warning_sound\":\"note.pling\",\"warning_volume\":0.8,\"warning_pitch\":1,\"summon_quotas\":{\"Guard Zombie\":6,\"Drowned Wolf\":6}}").getAsJsonObject();
  }
  static long seedFor(PrisonWardenAbilities.Ability ability) {
    for(long seed=0;seed<1000;seed++)if(new DeterministicRandom(seed).nextInt(3)==ability.ordinal())return seed;
    throw new AssertionError();
  }
  static class Port implements PrisonWardenAbilities.Port {
    final Map<Long,PrisonWardenAbilities.Boss> bosses=new LinkedHashMap<>();
    final Map<Long,Vec3> feet=new HashMap<>();
    final Set<Long> blocked=new HashSet<>();
    final List<String> warnings=new ArrayList<>(),events=new ArrayList<>();
    final List<Vec3> strikes=new ArrayList<>();
    final Set<UUID> casts=new HashSet<>();
    void add(long id,String mode) {bosses.put(id,new PrisonWardenAbilities.Boss(new UUID(90,1),id,0,mode));feet.put(id,new Vec3(id,64,0));}
    public Collection<PrisonWardenAbilities.Boss> bosses() {return new ArrayList<>(bosses.values());}
    public boolean canAct(PrisonWardenAbilities.Boss b) {return !blocked.contains(b.id);}
    public Vec3 feet(PrisonWardenAbilities.Boss b) {return feet.get(b.id);}
    public void warning(PrisonWardenAbilities.Boss b,PrisonWardenAbilities.Ability a,Vec3 at,int pulse,long tick) {warnings.add(b.id+"/"+a+"/"+pulse+"@"+tick);}
    public void summon(PrisonWardenAbilities.Boss b,UUID cast,Map<String,Integer> quotas,long tick) {
      assertEquals(Integer.valueOf(6),quotas.get("Guard Zombie"));assertEquals(Integer.valueOf(6),quotas.get("Drowned Wolf"));assertTrue(casts.add(cast));events.add(b.id+"/summon@"+tick);
    }
    public void lightning(PrisonWardenAbilities.Boss b,Vec3 at,long tick) {strikes.add(at);events.add(b.id+"/lightning@"+tick);}
    public void fireball(PrisonWardenAbilities.Boss b,long tick) {events.add(b.id+"/fireball@"+tick);}
  }
  static void advance(PrisonWardenAbilities s,int from,int to) {for(int i=from;i<=to;i++)s.tick(i,true);}

  @Test public void firstCastIsSixPlusSixWithFourWarningsAndNoRandomDraw() {
    Port p=new Port();p.add(1,"normal");DeterministicRandom random=new DeterministicRandom(3);
    PrisonWardenAbilities s=new PrisonWardenAbilities(new PrisonWardenContent(fixture()),random,p);
    advance(s,0,4);assertTrue(p.events.isEmpty());assertEquals(3,p.warnings.size());s.tick(5,true);
    assertEquals(Arrays.asList("1/summon@5"),p.events);assertEquals(4,p.warnings.size());assertEquals(0,random.drawCount());
    s.tick(5,true);assertEquals(1,p.events.size());
  }
  @Test public void laterFireballPatternEmitsFiniteSpacedShotsThenWaits() {
    Port p=new Port();p.add(1,"normal");
    PrisonWardenAbilities s=new PrisonWardenAbilities(new PrisonWardenContent(fixture()),new DeterministicRandom(seedFor(PrisonWardenAbilities.Ability.FIREBALL)),p);
    advance(s,0,19);
    assertEquals(Arrays.asList("1/summon@5","1/fireball@11","1/fireball@13","1/fireball@15"),p.events);
    assertEquals(1,s.randomDiagnostics().get("drawCount").longValue());
  }
  @Test public void lightningWarnsBeforeDamageAndKeepsItsCastAnchorWhenBossMoves() {
    Port p=new Port();p.add(1,"normal");Vec3 initial=p.feet.get(1L);
    PrisonWardenAbilities s=new PrisonWardenAbilities(new PrisonWardenContent(fixture()),new DeterministicRandom(seedFor(PrisonWardenAbilities.Ability.LIGHTNING)),p);
    advance(s,0,10);p.feet.put(1L,new Vec3(50,64,0));advance(s,11,13);assertTrue(p.strikes.isEmpty());s.tick(14,true);
    assertEquals(Arrays.asList(initial),p.strikes);assertEquals("1/lightning@14",p.events.get(1));
  }
  @Test public void ripWardensHaveSeparateCastIdsAndRemovingOneDoesNotRemoveTheOther() {
    Port p=new Port();p.add(1,"rip");p.add(2,"rip");
    PrisonWardenAbilities s=new PrisonWardenAbilities(new PrisonWardenContent(fixture()),new DeterministicRandom(3),p);
    advance(s,0,4);assertEquals(2,p.events.size());assertEquals(2,p.casts.size());assertEquals(8,p.warnings.size());
    p.bosses.remove(1L);s.tick(5,true);assertEquals(1,s.trackedBosses());assertTrue(p.events.stream().noneMatch(e->e.equals("1/summon@5")));
  }
  @Test public void interruptionRetriesTheForcedFirstPatternAndCleanupCancelsAllFutureCasts() {
    Port p=new Port();p.add(1,"normal");DeterministicRandom random=new DeterministicRandom(5);
    PrisonWardenAbilities s=new PrisonWardenAbilities(new PrisonWardenContent(fixture()),random,p);
    advance(s,0,2);p.blocked.add(1L);s.tick(3,true);p.blocked.clear();advance(s,4,11);
    assertEquals(Arrays.asList("1/summon@11"),p.events);assertEquals(0,random.drawCount());
    s.clear();p.bosses.clear();advance(s,12,30);assertEquals(1,p.events.size());assertEquals(0,s.trackedBosses());
    s.terminate();p.add(2,"rip");s.tick(31,true);assertEquals(1,p.events.size());
  }
  @Test public void unresolvedResearchParametersAndForeignProfileCannotEnableAbilities() throws Exception {
    JsonObject research;
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/prison-warden-research.json"),StandardCharsets.UTF_8)) {research=JsonParser.parseReader(r).getAsJsonObject();}
    try {new PrisonWardenContent(research);fail();}catch(DefinitionException expected) {}
    JsonObject bad=fixture();bad.getAsJsonObject("summon_quotas").addProperty("Guard Zombie",5);
    try {new PrisonWardenContent(bad);fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("six"));}
    for(String map:Arrays.asList("dead_end_v1","bad_blood_v1")) {
      try {DomainFixtures.withDocuments(Collections.singletonMap("prison-warden",fixture()),m->{
        m.addProperty("profileId",map);JsonObject entry=new JsonObject();entry.addProperty("path","profiles/prison_v1/data/prison-warden.json");m.getAsJsonArray("files").add(entry);
        JsonObject c=m.getAsJsonObject("expectedCounts");c.addProperty("documents",c.get("documents").getAsInt()+1);
      });fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Warden abilities require the Prison"));}
    }
  }
}

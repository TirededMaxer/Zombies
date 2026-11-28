package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.core.DeterministicRandom;
import io.github.tirededmaxer.zombies.match.RoundScheduler;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
import org.junit.Test;

/** Source R6 wave2 count5(subset3); old Zombie bodies/IDs are explicit compiler/spawn fixtures. */
public class PrisonMixedWaveTest {
  static JsonObject sourceMob() throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/research/prison/extracted/normal-wave-candidates.json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("rounds").get(5).getAsJsonObject()
          .getAsJsonArray("waves").get(1).getAsJsonObject().getAsJsonArray("mobs").get(0).getAsJsonObject();
    }
  }
  static ProfileSnapshot profile(String id,Consumer<JsonObject> edit) throws Exception {
    return profile(id,edit,null);
  }
  static ProfileSnapshot profile(String id,Consumer<JsonObject> edit,JsonObject visuals) throws Exception {
    JsonObject source=sourceMob(),rounds=DomainFixtures.PROFILE.document("rounds-designed-normal");
    JsonObject round=rounds.getAsJsonArray("rounds").get(5).getAsJsonObject(),wave=round.getAsJsonArray("waves").get(1).getAsJsonObject();
    assertEquals(5,source.get("count").getAsInt());assertEquals(3,source.get("subset_as_stated").getAsInt());
    int before=wave.getAsJsonObject("mob_quotas").get("Zombie").getAsInt(),count=source.get("count").getAsInt();
    wave.getAsJsonObject("mob_quotas").addProperty("Zombie",count);wave.addProperty("scheduled_count",wave.get("scheduled_count").getAsInt()+count-before);
    round.addProperty("scheduled_count_sum",round.get("scheduled_count_sum").getAsInt()+count-before);
    wave.getAsJsonObject("equipment_variants").remove("Zombie");
    JsonObject mixed=new JsonObject(),group=new JsonObject();group.addProperty("mob_visual_01",3);group.addProperty("mob_visual_04",2);mixed.add("Zombie",group);
    wave.add("equipment_variant_quotas",mixed);edit.accept(wave);
    Map<String,JsonElement> documents=new HashMap<>();documents.put("rounds-designed-normal",rounds);
    if(visuals!=null)documents.put("mob-visuals-adopted",visuals);
    return DomainFixtures.withDocuments(documents,m->{
      m.addProperty("profileId",id);JsonObject totals=m.getAsJsonObject("expectedCounts").getAsJsonObject("scheduledTotals");
      totals.addProperty("normal",totals.get("normal").getAsInt()+count-before);
    });
  }
  @Test public void selectedBootsChangeActualBodyDamageWhileOldMapNumericArmorIsPreserved() throws Exception {
    JsonObject visuals=DomainFixtures.PROFILE.document("mob-visuals-adopted");
    for(JsonElement row:visuals.getAsJsonArray("variants")) {
      JsonObject v=row.getAsJsonObject();String id=v.get("id").getAsString();
      if(!id.equals("mob_visual_01") && !id.equals("mob_visual_04"))continue;
      v.addProperty("armor_from_equipment",true);JsonObject armor=new JsonObject();
      for(String slot:Arrays.asList("CHESTPLATE","LEGGINGS","BOOTS")) {
        JsonObject item=new JsonObject();item.addProperty("material",slot.equals("BOOTS")
            ?(id.equals("mob_visual_01")?"CHAINMAIL_BOOTS":"DIAMOND_BOOTS"):"LEATHER_"+slot);
        armor.add(slot,item);
      }v.add("equipment",armor);v.add("head",JsonNull.INSTANCE);
    }
    ProfileSnapshot p=profile("prison_v1",w->{},visuals);EnemyAiFixture f=new EnemyAiFixture(p,"Zombie","normal");f.mobs.startRound("normal",6);f.spawnFeet=new io.github.tirededmaxer.zombies.core.Vec3(0,64,0);
    RoundScheduler schedule=new RoundScheduler(p,"normal",6,new DeterministicRandom(19));schedule.releaseDue(Long.MAX_VALUE);
    for(RoundScheduler.Token t:schedule.pendingTokens())if(t.wave==2 && t.mob.equals("Zombie")) {
      MobLifecycleService.Entry e=f.mobs.entry(f.mobs.spawnPrimary(t,400));double armor=t.visual.equals("mob_visual_01")?8:10;
      assertEquals(armor,e.plan.attributes.armor,0);assertSame(e.plan.attributes,e.hostile.attributes);
      assertEquals(p.attributes("Zombie","normal",6,2).health,e.plan.attributes.health,0);
      io.github.tirededmaxer.zombies.combat.DamageService damage=new io.github.tirededmaxer.zombies.combat.DamageService(p);
      io.github.tirededmaxer.zombies.combat.DamageService.Result result=damage.direct(
          new io.github.tirededmaxer.zombies.combat.DamageService.HitKey(UUID.randomUUID(),0,e.plan.id,"body"),
          f.player().id,e.hostile,p.weapon("pistol"),0,false,1,1,false,false);
      assertEquals(p.weapon("pistol").level(0).damage*(1-armor*.04),result.appliedHp,1e-9);
    }
    for(String map:Arrays.asList("dead_end_v1","bad_blood_v1"))
      try{profile(map,w->{w.remove("equipment_variant_quotas");w.getAsJsonObject("equipment_variants").addProperty("Zombie","mob_visual_04");},visuals);fail();}
      catch(DefinitionException expected){assertTrue(expected.getMessage().contains("Equipment armor policy"));}
    assertEquals(4,DomainFixtures.PROFILE.attributes("Zombie","normal",1,1).armor,0);
  }
  @Test public void sourceSubsetCreatesFiveTokensWithThreeAndTwoFrozenAppearances() throws Exception {
    ProfileSnapshot p=profile("prison_v1",w->{});RoundScheduler schedule=new RoundScheduler(p,"normal",6,new DeterministicRandom(19));schedule.releaseDue(Long.MAX_VALUE);
    List<RoundScheduler.Token> split=new ArrayList<>();for(RoundScheduler.Token t:schedule.pendingTokens())if(t.wave==2 && t.mob.equals("Zombie"))split.add(t);
    assertEquals(5,split.size());assertEquals(3,split.stream().filter(t->t.visual.equals("mob_visual_01")).count());assertEquals(2,split.stream().filter(t->t.visual.equals("mob_visual_04")).count());
    EnemyAiFixture arena=new EnemyAiFixture(p,"Zombie","normal");arena.mobs.startRound("normal",6);arena.spawnFeet=new io.github.tirededmaxer.zombies.core.Vec3(0,64,0);
    for(RoundScheduler.Token t:split) {
      MobLifecycleService.Entry entry=arena.mobs.entry(arena.mobs.spawnPrimary(t,400));
      assertEquals(t.visual,entry.plan.visual.id);assertSame(p.mobContent.visuals.get(t.visual),entry.plan.visual);
    }
    assertEquals(5,arena.mobs.primaryAlive());assertEquals(0,arena.mobs.childAlive());
    RoundScheduler repeat=new RoundScheduler(p,"normal",6,new DeterministicRandom(19));repeat.releaseDue(Long.MAX_VALUE);
    for(int i=0;i<schedule.pending();i++)assertEquals(schedule.pendingTokens().get(i).visual,repeat.pendingTokens().get(i).visual);
  }
  @Test public void missingExcessFractionalOrUnknownAppearanceQuotasCannotCompile() throws Exception {
    for(JsonElement count:Arrays.asList(new JsonPrimitive(1),new JsonPrimitive(3),new JsonPrimitive(0),new JsonPrimitive(1.5),new JsonPrimitive("2")))
      try {profile("prison_v1",w->w.getAsJsonObject("equipment_variant_quotas").getAsJsonObject("Zombie").add("mob_visual_04",count));fail();}catch(DefinitionException expected) {}
    try {profile("prison_v1",w->{JsonObject group=w.getAsJsonObject("equipment_variant_quotas").getAsJsonObject("Zombie");group.remove("mob_visual_04");group.addProperty("unknown",2);});fail();}
      catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("wrong visual family"));}
    try {profile("prison_v1",w->{JsonObject group=w.getAsJsonObject("equipment_variant_quotas").getAsJsonObject("Zombie");group.remove("mob_visual_04");group.addProperty("mob_visual_09",2);});fail();}
      catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("wrong visual family"));}
  }
  @Test public void aFamilyCannotHaveBothSingleAndMixedAssignmentsOrLeakIntoOtherMaps() throws Exception {
    try {profile("prison_v1",w->w.getAsJsonObject("equipment_variants").addProperty("Zombie","mob_visual_04"));fail();}
      catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("also assigned"));}
    for(String id:Arrays.asList("dead_end_v1","bad_blood_v1"))
      try {profile(id,w->{});fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("require the Prison"));}
    assertTrue(DomainFixtures.PROFILE.round("normal",6).waves.get(1).variantQuotas.isEmpty());
  }
}

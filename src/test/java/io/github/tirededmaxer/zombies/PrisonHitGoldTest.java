package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.util.*;
import org.junit.Test;

/** Old geometry/pistol are process fixtures. This does not adopt Rail Gun ballistics or values. */
public class PrisonHitGoldTest {
  private JsonObject weapons(String id,JsonElement value) {
    JsonObject source=DomainFixtures.PROFILE.document("weapon-runtime-adopted");
    for(JsonElement row:source.getAsJsonArray("weapons"))
      if(row.getAsJsonObject().get("weapon_id").getAsString().equals(id))
        row.getAsJsonObject().add("headshot_gold",value);
    return source;
  }
  private ProfileSnapshot profile() {
    JsonObject economy=DomainFixtures.PROFILE.document("economy-adopted");
    economy.getAsJsonObject("hit_gold_all_levels").addProperty("pistol",5);
    Map<String,JsonElement> docs=new HashMap<>();
    docs.put("economy-adopted",economy);docs.put("weapon-runtime-adopted",weapons("pistol",new JsonPrimitive(10)));
    return DomainFixtures.withDocuments(docs,m->m.addProperty("profileId","prison_v1"));
  }
  private Hostile target(ProfileSnapshot p) {
    return new Hostile(1,p.mobs.get("Zombie"),p.attributes("Zombie","normal",1,1),false,
        new Vec3(0,0,0),new Bounds(new Vec3(-.3,0,-.3),new Vec3(.3,1.8,.3)));
  }
  private DamageService.Result hit(DamageService service,ProfileSnapshot p,Hostile h,
      DamageService.HitKey key,boolean head,boolean doubled,boolean instant,double multiplier) {
    return service.direct(key,new UUID(2,1),h,p.weapon("pistol"),0,head,multiplier,1,doubled,instant);
  }
  private DamageService.HitKey key(){return new DamageService.HitKey(UUID.randomUUID(),0,1,"direct");}

  @Test public void explicitCriticalRewardIsIndependentOfBodyAndDoubleGold(){
    ProfileSnapshot p=profile();
    for(boolean head:new boolean[]{false,true})for(boolean doubled:new boolean[]{false,true}){
      DamageService.Result r=hit(new DamageService(p),p,target(p),key(),head,doubled,false,1);
      assertEquals((head?10:5)*(doubled?2:1),r.gold);assertEquals(head,r.critical);
    }
    assertEquals(10,DomainFixtures.PROFILE.document("economy-adopted")
        .getAsJsonObject("hit_gold_all_levels").get("pistol").getAsInt());
    assertNull(DomainFixtures.PROFILE.weapon("pistol").headshotGold);
  }

  @Test public void duplicatesDeadTargetsAndZeroDamageDoNotReward(){
    ProfileSnapshot p=profile();DamageService s=new DamageService(p);Hostile h=target(p);
    DamageService.HitKey key=key();
    assertEquals(0,hit(s,p,h,key,true,true,false,0).gold);
    assertTrue(hit(s,p,h,key,true,true,false,1).duplicate);
    assertEquals(0,hit(s,p,h,key,true,true,false,1).gold);
    assertTrue(hit(s,p,h,key(),true,true,true,1).killed);
    assertEquals(0,hit(s,p,h,key(),true,true,false,1).gold);
  }

  @Test public void instantKillUsesExplicitRewardForEveryRemainingHit(){
    ProfileSnapshot p=profile();
    for(boolean doubled:new boolean[]{false,true}){
      DamageService normal=new DamageService(p);Hostile h=target(p);long expected=0;
      while(h.alive())expected+=hit(normal,p,h,key(),true,doubled,false,1).gold;
      assertEquals(expected,hit(new DamageService(p),p,target(p),key(),true,doubled,true,1).gold);
    }
  }

  @Test public void oldMapsRejectExplicitRewardOverrides(){
    JsonObject data=weapons("pistol",new JsonPrimitive(10));
    for(String map:Arrays.asList("dead_end_v1","bad_blood_v1")){
      try{
        DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted",data),
            m->m.addProperty("profileId",map));fail();
      }catch(DefinitionException expected){assertTrue(expected.getMessage().contains("requires the Prison"));}
    }
  }

  @Test public void malformedNegativeFractionalAndMeleeRewardsAreRejected(){
    for(JsonElement value:Arrays.asList(new JsonPrimitive(-1),new JsonPrimitive(1.5),
        new JsonPrimitive("10"),JsonNull.INSTANCE)){
      try{
        DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted",weapons("pistol",value)),
            m->m.addProperty("profileId","prison_v1"));fail();
      }catch(DefinitionException expected){}
    }
    try{
      DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted",weapons("knife",new JsonPrimitive(10))),
          m->m.addProperty("profileId","prison_v1"));fail();
    }catch(DefinitionException expected){assertTrue(expected.getMessage().contains("melee"));}
  }

  @Test public void goldenBonusStacksWithExplicitHeadshotGoldBeforeDoubleGold(){
    ProfileSnapshot p=profile();
    for(boolean doubled:new boolean[]{false,true}){
      DamageService.Result r=new DamageService(p).direct(key(),new UUID(2,1),target(p),
          p.weapon("pistol"),0,true,1,1,doubled,false,true);
      assertEquals(doubled?26:13,r.gold);
    }
  }

  @Test public void goldenBonusFollowsTheExistingInstantKillCompensationUnit(){
    ProfileSnapshot p=profile();
    for(boolean doubled:new boolean[]{false,true}){
      DamageService normal=new DamageService(p);Hostile h=target(p);long expected=0;
      while(h.alive())expected+=normal.direct(key(),new UUID(2,1),h,p.weapon("pistol"),
          0,true,1,1,doubled,false,true).gold;
      assertEquals(expected,new DamageService(p).direct(key(),new UUID(2,1),target(p),
          p.weapon("pistol"),0,true,1,1,doubled,true,true).gold);
    }
  }

  @Test public void aConsumedHeadshotShieldPreventsTheGoldenBonusOnThatHit(){
    JsonObject combat=DomainFixtures.PROFILE.document("mob-combat-adopted");
    for(JsonElement row:combat.getAsJsonArray("mobs"))
      if(row.getAsJsonObject().get("name").getAsString().equals("Zombie"))
        row.getAsJsonObject().addProperty("headshot_shield",true);
    ProfileSnapshot p=DomainFixtures.withDocuments(Collections.singletonMap("mob-combat-adopted",combat),
        m->m.addProperty("profileId","prison_v1"));
    DamageService s=new DamageService(p);Hostile h=target(p);
    DamageService.Result shield=s.direct(key(),new UUID(2,1),h,p.weapon("pistol"),
        0,true,1,1,false,false,true);
    assertFalse(shield.critical);assertEquals(10,shield.gold);
    DamageService.Result critical=s.direct(key(),new UUID(2,1),h,p.weapon("pistol"),
        0,true,1,1,false,false,true);
    assertTrue(critical.critical);assertEquals(18,critical.gold);
  }
}

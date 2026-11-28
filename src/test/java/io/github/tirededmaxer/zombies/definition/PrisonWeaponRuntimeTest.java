package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/** Real Prison weapon rows/combat; roster and old mobs are explicit process fixtures, not a complete map. */
public class PrisonWeaponRuntimeTest {
  @Test public void megaCriticalAddsTwoHpOnlyOnActualPositiveHeadHitsAndDoesNotMultiplyTheBase() throws Exception {
    Arena a=new Arena();WeaponInstance pistol=a.equip("pistol",0);Hostile target=a.mob(1,"Zombie",11);a.aimHeight=65.6;
    a.player.loadout.setPerk(0,"mega_critical_bullets");a.player.loadout.setPerk(1,"golden_bullets");
    double hp=target.hp();UUID input=UUID.randomUUID();assertEquals(ReasonCode.OK,a.fire(input,pistol,0).reason);
    assertEquals(pistol.stats().damage*pistol.definition.headshotMultiplier+2,hp-target.hp(),1e-9);
    assertEquals(18,a.player.wallet.balance());double after=target.hp();a.fire(input,pistol,0);assertEquals(after,target.hp(),0);
    a.aimHeight=65;hp=target.hp();a.fire(UUID.randomUUID(),pistol,10);
    assertEquals(CombatMath.armor(pistol.stats().damage,target.attributes.armor),hp-target.hp(),1e-9);
    a.damageAllowed=false;hp=target.hp();a.aimHeight=65.6;a.fire(UUID.randomUUID(),pistol,20);assertEquals(hp,target.hp(),0);
  }
  static JsonObject source() throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/weapon-runtime-adopted.json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }
  static JsonObject row(String id) throws IOException {
    for(JsonElement e:source().getAsJsonArray("weapons"))
      if(e.getAsJsonObject().get("weapon_id").getAsString().equals(id))return e.getAsJsonObject();
    throw new IllegalArgumentException(id);
  }
  static WeaponDefinition weapon(String id) throws IOException {return new WeaponDefinition(row(id),id);}
  static class Arena implements WeaponCombatService.Port {
    final ProfileSnapshot profile;
    final FakeCollisionWorld world=new FakeCollisionWorld();
    final PlayerSession player;
    final Map<Long,Hostile> mobs=new LinkedHashMap<>();
    final WeaponCombatService combat;
    final Map<Long,Vec3> impulses=new HashMap<>();
    final List<String> traces=new ArrayList<>();
    boolean damageAllowed=true;
    double aimHeight=65;
    int hits;
    Arena() throws Exception {
      JsonObject economy=DomainFixtures.PROFILE.document("economy-adopted");
      for(Map.Entry<String,JsonElement> reward:source().getAsJsonObject("hit_gold_all_levels").entrySet())
        economy.getAsJsonObject("hit_gold_all_levels").add(reward.getKey(),reward.getValue());
      profile=DomainFixtures.withDocuments(Collections.singletonMap("economy-adopted",economy),m->m.addProperty("profileId","prison_v1"));
      player=DomainFixtures.player(190,new Vec3(8.5,64,8.5),profile);
      combat=new WeaponCombatService(UUID.randomUUID(),profile,world,this,new DeterministicRandom(7));
    }
    WeaponInstance equip(String id,int level) throws Exception {
      WeaponInstance w=new WeaponInstance(UUID.randomUUID(),weapon(id),level);
      int slot=w.definition.melee()?0:1;player.loadout.replaceWeapon(slot,w);player.loadout.select(slot);return w;
    }
    Hostile mob(long id,String kind,double z) {
      MobDefinition def=profile.mobs.get(kind);
      Vec3 feet=new Vec3(8.5,64,z);
      Hostile h=new Hostile(id,def,def.attributes(30,1,100,1,1,false),false,feet,
          new Bounds(new Vec3(8.2,64,z-.3),new Vec3(8.8,65.8,z+.3)));
      mobs.put(id,h);return h;
    }
    WeaponCombatService.Result fire(UUID input,WeaponInstance w,long tick) {return combat.fire(input,player.id,1,w.id,tick);}
    public ReasonCode guard(UUID actor,long connection,boolean attack) {return ReasonCode.OK;}
    public PlayerSession roster(UUID actor) {return player.id.equals(actor)?player:null;}
    public WeaponCombatService.Aim aim(UUID actor) {return new WeaponCombatService.Aim(new Vec3(8.5,aimHeight,8.5),new Vec3(0,0,1));}
    public Map<Long,Hostile> hostiles() {return mobs;}
    public Predicate<BlockPos> ignoredBoards(Vec3 origin) {return b->false;}
    public void cancelConflicts(UUID actor) {}
    public boolean doubleGold() {return false;}
    public boolean instaKill() {return false;}
    public boolean canDamage(WeaponCombatService.Shot shot,Hostile target) {return damageAllowed;}
    public void hit(WeaponCombatService.Shot shot,Hostile target,DamageService.Result result,Vec3 at) {
      hits++;if(!target.alive()) {mobs.remove(target.id);combat.statuses().remove(target.id);}
    }
    public void periodicHit(UUID owner,Hostile target,DamageService.Result result,StatusService.Kind kind,long tick) {}
    public void trace(WeaponCombatService.Shot shot,Vec3 from,Vec3 to,String kind) {traces.add(kind);}
    public void impulse(Hostile target,Vec3 delta) {impulses.put(target.id,delta);}
  }

  @Test public void independentDataCoversFifteenWeaponsAndAllThirtyNineLevels() throws Exception {
    JsonObject data=source();Set<String> ids=new HashSet<>();int levels=0;
    for(JsonElement e:data.getAsJsonArray("weapons")) {
      WeaponDefinition w=new WeaponDefinition(e.getAsJsonObject(),"prison");assertTrue(ids.add(w.id));levels+=w.levels.size();
      assertTrue(data.getAsJsonObject("hit_gold_all_levels").has(w.id));
      for(int i=0;i<w.levels.size();i++) {
        WeaponInstance instance=new WeaponInstance(UUID.randomUUID(),w,i);
        if(!w.melee())assertEquals(w.level(i).totalCapacity,instance.clip()+instance.reserve());
      }
    }
    assertEquals(15,ids.size());assertEquals(39,levels);assertEquals(4,weapon("nail_gun").levels.size());
    assertEquals(3,weapon("nail_gun").pellets);assertEquals(10,weapon("rail_gun").pellets);
    assertEquals(0,weapon("rail_gun").penetrationTargets);assertEquals(5,weapon("gold_digger").level(5).fireTicks);
    assertFalse(ids.contains("elder_gun"));assertFalse(ids.contains("zombie_soaker"));
    assertFalse(data.get("released").getAsBoolean());assertTrue(row("black_hole_gun").get("runtime_integrated").getAsBoolean());
    assertTrue(row("black_hole_gun").get("parameter_configuration_complete").getAsBoolean());assertNotNull(weapon("black_hole_gun").blackHole);
  }

  @Test public void ballerStunsOnlyTheStruckTargetForItsOwnUpgradeDuration() throws Exception {
    for(int level=0;level<=1;level++) {
      Arena a=new Arena();WeaponInstance baller=a.equip("the_baller",level);
      Hostile direct=a.mob(1,"Zombie",11),behind=a.mob(2,"Zombie",11.8);double hp=direct.hp(),other=behind.hp();
      UUID input=UUID.randomUUID();assertEquals(ReasonCode.OK,a.fire(input,baller,0).reason);
      assertEquals(CombatMath.armor(4,direct.attributes.armor),hp-direct.hp(),1e-9);
      assertEquals(other,behind.hp(),0);assertEquals(10,a.player.wallet.balance());
      assertTrue(a.combat.statuses().stunned(1));assertFalse(a.combat.statuses().stunned(2));
      assertEquals(level==0?20:30,a.combat.statuses().status(1,StatusService.Kind.STUN).endTick);
      a.fire(input,baller,0);assertEquals(1,a.hits);assertEquals(10,a.player.wallet.balance());
      a.combat.statuses().expireNonperiodic(level==0?19:29);assertTrue(a.combat.statuses().stunned(1));
      a.combat.statuses().expireNonperiodic(level==0?20:30);assertFalse(a.combat.statuses().stunned(1));
    }
  }

  @Test public void refreshExtendsStunWithoutCreatingPeriodicDamage() throws Exception {
    Arena a=new Arena();WeaponInstance w=a.equip("the_baller",0);Hostile h=a.mob(1,"Zombie",11);
    a.fire(UUID.randomUUID(),w,0);a.fire(UUID.randomUUID(),w,10);
    assertEquals(30,a.combat.statuses().status(1,StatusService.Kind.STUN).endTick);
    double hp=h.hp();a.combat.tick(29,true);assertEquals(hp,h.hp(),0);assertEquals(20,a.player.wallet.balance());
    a.combat.clearRound();assertFalse(a.combat.statuses().stunned(1));
  }

  @Test public void bossesWallAndRejectedDamageCannotAcquireBallerStun() throws Exception {
    Arena boss=new Arena();WeaponInstance w=boss.equip("the_baller",1);boss.mob(1,"Bombie",11);
    assertEquals(ReasonCode.OK,boss.fire(UUID.randomUUID(),w,0).reason);assertEquals(1,boss.hits);
    assertFalse(boss.combat.statuses().stunned(1));
    Arena blocked=new Arena();w=blocked.equip("the_baller",0);Hostile h=blocked.mob(1,"Zombie",11);double hp=h.hp();
    blocked.world.put(new io.github.tirededmaxer.zombies.world.LegacyBlockState(new BlockPos(8,65,10),1,0));
    blocked.fire(UUID.randomUUID(),w,0);assertEquals(hp,h.hp(),0);assertFalse(blocked.combat.statuses().stunned(1));
    blocked.world.blocks.clear();blocked.damageAllowed=false;blocked.fire(UUID.randomUUID(),w,10);
    assertEquals(hp,h.hp(),0);assertFalse(blocked.combat.statuses().stunned(1));assertEquals(0,blocked.player.wallet.balance());
  }

  @Test public void actualRailRowsEmitTenPiercingHitsForOneAmmunitionAndRespectWalls() throws Exception {
    for(int level:new int[]{0,3}) {
      Arena a=new Arena();WeaponInstance gun=a.equip("rail_gun",level);
      Hostile near=a.mob(1,"Zombie",11),far=a.mob(2,"Zombie",16),behind=a.mob(3,"Zombie",22);
      double hp=near.hp(),farHp=far.hp(),blockedHp=behind.hp();
      a.world.put(new io.github.tirededmaxer.zombies.world.LegacyBlockState(new BlockPos(8,65,19),1,0));
      int ammo=gun.clip()+gun.reserve();a.fire(UUID.randomUUID(),gun,0);
      assertEquals(20,a.hits);assertEquals(100,a.player.wallet.balance());
      double expected=CombatMath.armor(10*gun.stats().damage,near.attributes.armor);
      assertEquals(expected,hp-near.hp(),1e-8);assertEquals(expected,farHp-far.hp(),1e-8);
      assertEquals(blockedHp,behind.hp(),0);assertEquals(ammo-1,gun.clip()+gun.reserve());
      if(level==0)assertEquals(100,gun.reloadEndTick());else assertEquals(-1,gun.reloadEndTick());
    }
  }

  @Test public void actualRailHeadshotsUseTenGoldPerPelletInsteadOfGlobalRounding() throws Exception {
    Arena a=new Arena();a.aimHeight=65.6;WeaponInstance gun=a.equip("rail_gun",0);a.mob(1,"Zombie",11);
    a.fire(UUID.randomUUID(),gun,0);assertEquals(10,a.hits);assertEquals(100,a.player.wallet.balance());
    assertEquals(Integer.valueOf(10),gun.definition.headshotGold);
    // The neighboring legacy weapon and its previously frozen combat data are untouched.
    assertNull(DomainFixtures.PROFILE.weapon("pistol").headshotGold);
  }

  @Test public void sourceIndicatedNewMaterialsSerializeAsNativeGoldAxeAndFlint() throws Exception {
    for(String id:Arrays.asList("the_baller","black_hole_gun")) {
      UiContent.Material material=UiContent.Material.valueOf(row(id).get("material").getAsString());
      io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame frame=
          new io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1,1);
      io.github.tirededmaxer.zombies.presentation.ItemView item=new io.github.tirededmaxer.zombies.presentation.ItemView(
          material,0,1,id,Collections.emptyList(),Collections.emptyMap(),
          new io.github.tirededmaxer.zombies.presentation.ItemView.Identity(frame,
              io.github.tirededmaxer.zombies.presentation.ItemView.Kind.WEAPON,UUID.randomUUID()),
          id,0,null,null,null,Collections.emptyList());
      net.minecraft.server.v1_8_R3.NBTTagCompound nbt=io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeUiItems.compound(item);
      assertEquals(id.equals("the_baller")?"minecraft:golden_axe":"minecraft:flint",nbt.getString("id"));
      assertEquals(id,nbt.getCompound("tag").getString("zombies.weapon"));
      assertTrue(nbt.getCompound("tag").getBoolean("Unbreakable"));
    }
    assertTrue(row("double_barrel_shotgun").get("material").isJsonNull());
  }

  @Test public void prisonRocketSplitsDirectAndBlastButRewardsOnlyDirect() throws Exception {
    for(int level=0;level<=1;level++) {
      Arena a=new Arena();WeaponInstance rocket=a.equip("rocket_launcher",level);
      Hostile direct=a.mob(1,"Zombie",11),nearby=a.mob(2,"Zombie",12.5);
      double hp=direct.hp(),nearHp=nearby.hp();int ammunition=rocket.clip()+rocket.reserve();
      a.fire(UUID.randomUUID(),rocket,0);assertEquals(hp,direct.hp(),0);
      for(int tick=1;tick<=5;tick++)a.combat.tick(tick,true);
      assertEquals(CombatMath.armor(rocket.stats().damage,direct.attributes.armor),hp-direct.hp(),1e-8);
      assertTrue(nearby.hp()<nearHp);
      assertTrue(nearHp-nearby.hp()<rocket.stats().damage*.5);
      assertEquals(3,a.hits);assertEquals(30,a.player.wallet.balance());
      assertEquals(ammunition-1,rocket.clip()+rocket.reserve());assertEquals(0,a.combat.damagingProjectiles());
      for(int tick=6;tick<=10;tick++)a.combat.tick(tick,true);
      assertEquals(30,a.player.wallet.balance());assertEquals(3,a.hits);
    }
  }

  @Test public void prisonRocketOptionsCannotModifyOldProfiles() throws Exception {
    JsonObject weapons=DomainFixtures.PROFILE.document("weapon-runtime-adopted");
    JsonObject rocket=row("rocket_launcher");
    for(JsonElement e:weapons.getAsJsonArray("weapons"))
      if(e.getAsJsonObject().get("weapon_id").getAsString().equals("rocket_launcher"))
        for(String key:Arrays.asList("rocket_direct_damage_multiplier","rocket_blast_damage_multiplier","rocket_direct_receives_blast","rocket_blast_rewards"))
          e.getAsJsonObject().add(key,rocket.get(key));
    for(String id:Arrays.asList("dead_end_v1","bad_blood_v1")) {
      try {DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted",weapons),m->m.addProperty("profileId",id));fail();}
      catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Rocket split requires the Prison"));}
    }
    WeaponDefinition legacy=DomainFixtures.PROFILE.weapon("rocket_launcher");
    assertFalse(legacy.rocketDamageSplit);assertFalse(legacy.rocketDirectReceivesBlast);assertTrue(legacy.rocketBlastRewards);
  }

  @Test public void normalRoundInputsRetainThirtyRoundsWithoutTurningSummonsIntoPrimaryQuota() throws Exception {
    JsonObject data;
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/rounds-designed-normal.json"),StandardCharsets.UTF_8)) {
      data=JsonParser.parseReader(r).getAsJsonObject();
    }
    int number=0,total=0,waves=0;
    for(JsonElement e:data.getAsJsonArray("rounds")) {
      RoundDefinition round=new RoundDefinition(e.getAsJsonObject(),"prison/normal");
      assertEquals(++number,round.round);total+=round.scheduledCount;waves+=round.waves.size();
      if(round.round==30) {
        assertEquals(1,round.scheduledCount);assertEquals(Integer.valueOf(1),round.waves.get(0).quotas.get("Warden"));
      }
      if(round.round==6)assertEquals(Integer.valueOf(5),round.waves.get(1).quotas.get("Prisoner Zombie"));
    }
    assertEquals(30,number);assertEquals(1220,total);assertEquals(91,waves);
    assertEquals(8,data.getAsJsonArray("source_equipment_subsets_bound").size());
    assertEquals(4,data.getAsJsonArray("source_equipment_subsets_unresolved").size());
    assertFalse(data.get("released").getAsBoolean());assertFalse(data.get("runtime_integrated").getAsBoolean());
  }

  @Test public void malformedBallerStatusDefinitionCannotCompile() throws Exception {
    for(JsonElement value:Arrays.asList(new JsonPrimitive(0),new JsonPrimitive(-1),new JsonPrimitive(1.5),new JsonPrimitive("20"))) {
      JsonObject bad=row("the_baller");bad.getAsJsonArray("stun_ticks_by_level").set(0,value);
      try {new WeaponDefinition(bad,"baller");fail();}catch(DefinitionException expected) {}
    }
    JsonObject wrong=row("the_baller");wrong.addProperty("weapon_id","knife");
    try {new WeaponDefinition(wrong,"baller");fail();}catch(DefinitionException expected) {}
  }
}

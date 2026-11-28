package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/** Real weapon/damage/status/ray logic and frozen profile, explicit test geometry/roster ports. */
public class WeaponCombatTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;

  private final class Arena implements WeaponCombatService.Port {
    final FakeCollisionWorld world = new FakeCollisionWorld();
    final ProfileSnapshot profile;
    final PlayerSession player;
    final Map<Long, Hostile> mobs = new LinkedHashMap<>();
    final Map<Long, Vec3> impulses = new HashMap<>();
    final List<WeaponCombatService.Shot> emitted = new ArrayList<>();
    final List<String> kinds = new ArrayList<>();
    final DeterministicRandom random = new DeterministicRandom(123);
    final WeaponCombatService service;
    Arena(){this(P);}
    Arena(ProfileSnapshot profile) {
      this.profile=profile;
      player=DomainFixtures.player(1,new Vec3(8.5,64,8.5),profile);
      service=new WeaponCombatService(UUID.randomUUID(),profile,world,this,random);
    }
    WeaponCombatService.Aim aim =
        new WeaponCombatService.Aim(new Vec3(8.5, 65, 8.5), new Vec3(0, 0, 1));
    ReasonCode permission = ReasonCode.OK;
    boolean doubleGold, insta, canDamage = true;
    int cancelled, hits, kills, periodic;
    long connection = 1;

    public ReasonCode guard(UUID actor, long connection, boolean attack) {
      return connection == this.connection ? permission : ReasonCode.STALE_SESSION;
    }

    public PlayerSession roster(UUID actor) {
      return actor.equals(player.id) ? player : null;
    }

    public WeaponCombatService.Aim aim(UUID actor) {
      return aim;
    }

    public Map<Long, Hostile> hostiles() {
      return mobs;
    }

    public Predicate<BlockPos> ignoredBoards(Vec3 origin) {
      return b -> false;
    }

    public void cancelConflicts(UUID actor) {
      cancelled++;
    }

    public boolean doubleGold() {
      return doubleGold;
    }

    public boolean instaKill() {
      return insta;
    }

    public boolean canDamage(WeaponCombatService.Shot shot, Hostile target) { return canDamage; }

    public void hit(
        WeaponCombatService.Shot shot, Hostile target, DamageService.Result result, Vec3 point) {
      hits++;
      if (result.killed) {
        kills++;
        mobs.remove(target.id);
        service.statuses().remove(target.id);
      }
    }

    public void periodicHit(
        UUID owner,
        Hostile target,
        DamageService.Result result,
        StatusService.Kind kind,
        long tick) {
      periodic++;
      if (result.killed) {
        kills++;
        mobs.remove(target.id);
        service.statuses().remove(target.id);
      }
    }

    public void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind) {
      emitted.add(shot);
      kinds.add(kind);
    }

    public void impulse(Hostile target, Vec3 delta) {
      impulses.put(target.id, delta);
    }

    WeaponInstance gun(String id, int level) {
      WeaponInstance gun = new WeaponInstance(UUID.randomUUID(), profile.weapon(id), level);
      int slot = gun.definition.melee() ? 0 : 1;
      player.loadout.replaceWeapon(slot, gun);
      player.loadout.select(slot);
      return gun;
    }

    Hostile mob(long id, String name, Vec3 feet, double width) {
      MobDefinition def = profile.mobs.get(name);
      Hostile h =
          new Hostile(
              id,
              def,
              def.attributes(30, 1, 100, 1, 1, false),
              false,
              feet,
              new Bounds(
                  new Vec3(feet.x - width / 2, feet.y, feet.z - width / 2),
                  new Vec3(feet.x + width / 2, feet.y + 1.8, feet.z + width / 2)));
      mobs.put(id, h);
      return h;
    }

    WeaponCombatService.Result fire(WeaponInstance gun, long tick) {
      return service.fire(UUID.randomUUID(), player.id, 1, gun.id, tick);
    }
  }

  @Test public void blockedWitherHitConsumesAmmoButCannotDamageRewardOrApplyStatus() {
    Arena a = new Arena(BadBloodCombatTest.P);
    WeaponInstance gun = a.gun("elder_gun", 0);
    Hostile wither = a.mob(1,"Wither",new Vec3(8.5,64,11.5),.9);
    double hp = wither.hp(); long gold = a.player.wallet.balance(); int ammo = gun.clip();
    a.canDamage = false; a.insta = a.doubleGold = true;
    assertEquals(ReasonCode.OK,a.fire(gun,0).reason);
    assertEquals(ammo-1,gun.clip()); assertEquals(hp,wither.hp(),0);
    assertEquals(gold,a.player.wallet.balance()); assertEquals(0,a.kills);
    assertFalse(a.service.statuses().stunned(1));
    a.canDamage = true;
    assertEquals(ReasonCode.OK,a.fire(gun,100).reason);
    assertTrue(wither.hp()<hp); assertTrue(a.player.wallet.balance()>gold);
  }

  @Test
  public void shotGuardAndReceiptDoNotConsumeAmmoRandomOrCancelConflictsTwice() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("shotgun", 0);
    a.permission = ReasonCode.WRONG_STATE;
    assertEquals(ReasonCode.WRONG_STATE, a.fire(gun, 0).reason);
    assertEquals(5, gun.clip());
    assertEquals(0, a.random.drawCount());
    assertEquals(0, a.cancelled);
    a.permission = ReasonCode.OK;
    UUID request = UUID.randomUUID();
    WeaponCombatService.Result result = a.service.fire(request, a.player.id, 1, gun.id, 0);
    assertSame(result, a.service.fire(request, a.player.id, 1, gun.id, 0));
    assertEquals(4, gun.clip());
    assertEquals(16, a.random.drawCount());
    assertEquals(1, a.cancelled);
    assertEquals(ReasonCode.COOLDOWN, a.fire(gun, 1).reason);
    assertEquals(16, a.random.drawCount());
  }

  @Test
  public void rifleHitsAndHeadshotsApplyActualArmorAndLiveTeamGold() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("rifle", 0);
    Hostile target = a.mob(1, "Zombie", new Vec3(8.5, 64, 12.5), .6);
    double before = target.hp();
    a.fire(gun, 0);
    assertEquals(CombatMath.armor(6, target.attributes.armor), before - target.hp(), 1e-9);
    assertEquals(7, a.player.wallet.balance());
    a.aim = new WeaponCombatService.Aim(new Vec3(8.5, 65.6, 8.5), new Vec3(0, 0, 1));
    a.doubleGold = true;
    before = target.hp();
    a.fire(gun, 4);
    assertEquals(9, before - target.hp(), 1e-9);
    assertEquals(28, a.player.wallet.balance());
  }

  @Test
  public void everyFrozenWeaponLevelCanExecuteThroughActualAttackService() {
    for (WeaponDefinition definition : P.weapons.values())
      for (WeaponDefinition.Level level : definition.levels) {
        Arena a = new Arena();
        WeaponInstance gun = a.gun(definition.id, level.index);
        a.mob(1, "Zombie", new Vec3(8.5, 64, 10.5), 1.5);
        int before = gun.clip();
        assertEquals(definition.id, ReasonCode.OK, a.fire(gun, 0).reason);
        assertEquals(definition.melee() ? 0 : before - 1, gun.clip());
        a.service.tick(0, true);
        a.service.tick(1, true);
        assertTrue(definition.id + " level " + level.index, a.hits > 0);
        a.service.terminate();
        assertEquals(0, a.service.damagingProjectiles());
      }
  }

  @Test
  public void eightPelletsStackDamageAndInstaKillRetainsAllNormalHitRewards() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("shotgun", 0);
    Hostile target = a.mob(1, "Zombie", new Vec3(8.5, 64, 10.5), 2);
    double before = target.hp();
    a.fire(gun, 0);
    assertEquals(8, a.hits);
    assertEquals(64, a.player.wallet.balance());
    assertEquals(8 * CombatMath.armor(4.5, target.attributes.armor), before - target.hp(), 1e-9);
    Arena lethal = new Arena();
    gun = lethal.gun("shotgun", 0);
    lethal.mob(1, "Zombie", new Vec3(8.5, 64, 10.5), 2);
    lethal.insta = true;
    lethal.fire(gun, 0);
    assertEquals(1, lethal.hits);
    assertEquals(1, lethal.kills);
    assertEquals(8896, lethal.player.wallet.balance()); // 1112 ordinary 4.5-HP hits at 8 gold.
  }

  @Test
  public void penetratingRayStopsAtFiveAndWallWinsAtSameDistance() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("sniper", 0);
    for (int i = 1; i <= 6; i++) a.mob(i, "Zombie", new Vec3(8.5, 64, 9.5 + 2 * i), .6);
    double sixth = a.mobs.get(6L).hp();
    a.fire(gun, 0);
    assertEquals(5, a.hits);
    assertEquals(sixth, a.mobs.get(6L).hp(), 0);
    Arena wall = new Arena();
    gun = wall.gun("rifle", 0);
    Hostile target = wall.mob(1, "Zombie", new Vec3(8.5, 64, 12.5), .6);
    double hitZ = target.bounds().min.z - .05;
    wall.world.shape(
        new BlockPos(8, 65, 12), new Bounds(new Vec3(8, 64, hitZ), new Vec3(9, 67, 13)));
    wall.fire(gun, 0);
    assertEquals(0, wall.hits);
  }

  @Test
  public void pistolSecondEmissionReadsCurrentAimAndSwitchCancelsWithoutAmmo() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("pistol", 1);
    a.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    Hostile side = a.mob(2, "Zombie", new Vec3(11.5, 64, 8.5), .6);
    double before = side.hp();
    a.fire(gun, 0);
    a.aim = new WeaponCombatService.Aim(new Vec3(8.5, 65, 8.5), new Vec3(1, 0, 0));
    a.service.tick(1, true);
    assertTrue(side.hp() < before);
    assertEquals(12, gun.clip());
    assertEquals(2, a.hits);
    Arena switched = new Arena();
    gun = switched.gun("pistol", 1);
    switched.fire(gun, 0);
    switched.player.loadout.select(0);
    switched.service.tick(1, true);
    assertEquals(13, gun.clip());
    assertEquals(0, switched.service.damagingProjectiles());
  }

  @Test
  public void rocketRetainsLaunchLevelAndRosterAfterDownAndUsesLiveBuffAtImpact() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("rocket_launcher", 0);
    Hostile target = a.mob(1, "Zombie", new Vec3(8.5, 64, 12.5), .6);
    double before = target.hp();
    a.fire(gun, 0);
    gun.upgrade();
    DomainFixtures.life(a.player).damage(a.player.id, 10000, 0, 100);
    a.doubleGold = true;
    for (int tick = 0; tick < 5; tick++) a.service.tick(tick, true);
    assertEquals(CombatMath.armor(13, target.attributes.armor), before - target.hp(), 1e-9);
    assertEquals(1, a.hits);
    assertEquals(0, a.service.damagingProjectiles());
    assertTrue(a.player.wallet.balance() > 0);
    assertEquals(1, Collections.frequency(a.kinds, "explosion"));
  }

  @Test
  public void rocketDoesNotStackBlastOnDirectTargetAndDoesNotExplodeAtRangeExpiry() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("rocket_launcher", 0);
    Hostile direct = a.mob(1, "Zombie", new Vec3(8.5, 64, 12.5), .6);
    Hostile splash = a.mob(2, "Zombie", new Vec3(9.5, 64, 12.5), .6);
    double d = direct.hp(), s = splash.hp();
    a.fire(gun, 0);
    for (int tick = 0; tick < 5; tick++) a.service.tick(tick, true);
    assertEquals(CombatMath.armor(13, direct.attributes.armor), d - direct.hp(), 1e-9);
    assertTrue(splash.hp() < s);
    assertEquals(2, a.hits);
    Arena empty = new Arena();
    gun = empty.gun("rocket_launcher", 0);
    empty.fire(gun, 0);
    for (int tick = 0; tick < 40; tick++) empty.service.tick(tick, true);
    assertEquals(0, empty.service.damagingProjectiles());
    assertFalse(empty.kinds.contains("explosion"));
  }

  @Test
  public void zapperUsesFiveNonrecursiveVisibleSecondaryTargetsAndNoSecondaryHeadshots() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("zombie_zapper", 0);
    a.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    for (int i = 0; i < 6; i++) a.mob(2 + i, "Zombie", new Vec3(9.5 + i * .3, 64, 11.5), .2);
    double sixth = a.mobs.get(7L).hp();
    a.fire(gun, 0);
    assertEquals(6, a.hits);
    assertEquals(5, Collections.frequency(a.kinds, "chain"));
    assertEquals(sixth, a.mobs.get(7L).hp(), 0);
  }

  @Test
  public void firePoisonSlowAndBossImmuneEffectsUseStatusLifecycleAndNoDotGold() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("blow_dart", 0);
    a.player.loadout.setPerk(0, "flame_bullets");
    a.player.loadout.setPerk(1, "frozen_bullets");
    Hostile target = a.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    a.fire(gun, 0);
    long gold = a.player.wallet.balance();
    double hp = target.hp();
    a.service.tick(20, true);
    assertEquals(hp - 2, target.hp(), 1e-9);
    assertEquals(gold, a.player.wallet.balance());
    assertEquals(.75, a.service.statuses().movementMultiplier(1), 0);
    assertNotNull(a.service.statuses().status(1, StatusService.Kind.DART_SLOW));
    Arena boss = new Arena();
    gun = boss.gun("elder_gun", 0);
    boss.mob(1, "Bombie", new Vec3(8.5, 64, 11.5), .6);
    boss.fire(gun, 0);
    assertFalse(boss.service.statuses().stunned(1));
  }

  @Test
  public void puncherSkillCapsImpulseAndBossUsesSelectionPositionWithoutImpulse() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("the_puncher", 0);
    a.mob(1, "Zombie", new Vec3(8.5, 64, 10.5), .6);
    a.mob(2, "Bombie", new Vec3(9.5, 64, 8.5), .6);
    a.mob(3, "Zombie", new Vec3(7.5, 64, 8.5), .6);
    a.mob(4, "Zombie", new Vec3(8.5, 64, 11.4), .6);
    a.fire(gun, 0);
    a.service.tick(0, true);
    assertTrue(a.impulses.containsKey(1L));
    assertFalse(a.impulses.containsKey(2L));
    assertTrue(a.impulses.containsKey(3L));
    assertFalse(a.impulses.containsKey(4L));
    Vec3 v = a.impulses.get(1L);
    // Puncher uses its area skill without an additional vanilla melee impulse.
    assertEquals(1.4, Math.hypot(v.x, v.z), 1e-9);
    assertEquals(.45, v.y, 1e-9);

    a.gun("rifle", 0);
    a.service.cancelInstance(gun.id);
    a.player.loadout.select(0);
    a.impulses.clear();
    assertEquals(ReasonCode.OK, a.fire(gun, 10).reason);
    a.service.tick(10, true);
    assertFalse(a.impulses.containsKey(3L));
    a.impulses.clear();
    assertEquals(ReasonCode.OK, a.fire(gun, 100).reason);
    a.service.tick(100, true);
    assertTrue(a.impulses.containsKey(3L));
  }

  @Test public void knifeUltimateAddsTheAdoptedUndeadDamageInBothMaps() {
    for(ProfileSnapshot profile:new ProfileSnapshot[]{P,BadBloodCombatTest.P})
      for(int level=0;level<=1;level++)
        for(String family:new String[]{"Zombie","Zombie Wolf"}) {
          Arena a=new Arena(profile);WeaponInstance knife=a.gun("knife",level);
          Hostile target=a.mob(1,family,new Vec3(8.5,64,10.5),.6);
          double before=target.hp();
          assertEquals(ReasonCode.OK,a.fire(knife,0).reason);
          double damage=level==1&&family.equals("Zombie")?9:6;
          assertEquals(profile.id+"/"+family+"/"+level,
              CombatMath.armor(damage,target.attributes.armor),before-target.hp(),1e-9);
        }
  }

  @Test public void puncherDamagesThreeOrFiveTargetsEvenDuringKnockbackCooldown() {
    for(ProfileSnapshot profile:new ProfileSnapshot[]{P,BadBloodCombatTest.P})
      for(int level=0;level<=1;level++) {
      Arena a=new Arena(profile);WeaponInstance axe=a.gun("the_puncher",level);
      List<Hostile> targets=new ArrayList<>();
      targets.add(a.mob(1,"Zombie",new Vec3(8.5,64,10.5),.6));
      for(int i=2;i<=6;i++)targets.add(a.mob(i,"Zombie",new Vec3(8.5+(i-2)*.1,64,9),.2));
      a.fire(axe,0);a.service.tick(0,true);
      int affected=0;for(Hostile h:targets)if(h.hp()<h.attributes.health){
        affected++;
        assertEquals(CombatMath.armor(6,h.attributes.armor),h.attributes.health-h.hp(),1e-9);
      }
      assertEquals(level==0?3:5,affected);
      double[] before=new double[targets.size()];
      for(int i=0;i<before.length;i++)before[i]=targets.get(i).hp();
      a.impulses.clear();
      a.fire(axe,10);a.service.tick(10,true);
      affected=0;for(int i=0;i<before.length;i++)if(targets.get(i).hp()<before[i])affected++;
      assertEquals(level==0?3:5,affected);
      assertTrue(a.impulses.isEmpty());
    }
  }

  @Test public void puncherDirectBossKnockbackWorksInBothMapsWhileAdjacentBossesStayPut() {
    for (ProfileSnapshot profile : new ProfileSnapshot[] {P,BadBloodCombatTest.P}) {
      Arena a = new Arena(profile);
      WeaponInstance weapon = a.gun("the_puncher",0);
      String boss = profile.id.equals("bad_blood_v1") ? "Herobrine" : "Bombie";
      a.mob(1,boss,new Vec3(8.5,64,10.5),.6);
      a.mob(2,boss,new Vec3(9.5,64,8.5),.6);
      a.mob(3,"Zombie",new Vec3(7.5,64,8.5),.6);
      assertEquals(ReasonCode.OK,a.fire(weapon,0).reason); a.service.tick(0,true);
      assertTrue(profile.id,a.impulses.containsKey(1L));
      assertFalse(profile.id,a.impulses.containsKey(2L));
      assertTrue(profile.id,a.impulses.containsKey(3L));
    }
    Arena a = new Arena(BadBloodCombatTest.P); WeaponInstance weapon = a.gun("the_puncher",0);
    a.mob(1,"Wither",new Vec3(8.5,64,10.5),.9);
    a.fire(weapon,0);a.service.tick(0,true);assertFalse(a.impulses.containsKey(1L));
  }

  @Test public void prisonTankRejectsGunImpulseWithoutDisablingTheNativeMeleeKnockbackPath() throws Exception {
    ProfileSnapshot p=PrisonEnemyCombatTest.profile(1,null,"Tank Zombie");
    for(String family:Arrays.asList("Tank Zombie","Zombie")) {
      Arena a=new Arena(p);WeaponInstance pistol=a.gun("pistol",0);Hostile target=a.mob(1,family,new Vec3(8.5,64,10.5),.6);
      double hp=target.hp();a.fire(pistol,0);a.service.tick(0,true);assertTrue(target.hp()<hp);
      assertEquals(family.equals("Zombie"),a.impulses.containsKey(1L));
      assertFalse(target.definition.immune("knockback"));assertFalse(target.definition.boss());
    }
  }

  @Test
  public void sphereSweepRejectsExpandedBoxCornerFalsePositiveAndFindsTrueGrazingContact() {
    Bounds box = new Bounds(new Vec3(0, 0, 0), new Vec3(1, 1, 1));
    assertTrue(Double.isFinite(box.expand(.1).ray(new Vec3(-1, 1.09, 1.09), new Vec3(1, 0, 0), 3)));
    assertTrue(
        Double.isInfinite(
            SphereSweep.first(new Vec3(-1, 1.09, 1.09), new Vec3(1, 0, 0), 3, .1, box)));
    assertEquals(1, SphereSweep.first(new Vec3(-1, 1.1, .5), new Vec3(1, 0, 0), 3, .1, box), 1e-8);
  }

  @Test
  public void terminateCancelsAllDamageAndEmptyTriggerReloadDoesNotCreateShotOrScatter() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("pistol", 1);
    gun.restoreAmmo(0, 10);
    WeaponCombatService.Result result = a.fire(gun, 0);
    assertTrue(result.reload);
    assertEquals(0, result.shotId);
    assertEquals(0, a.random.drawCount());
    assertEquals(10, gun.reserve());
    assertEquals(1, a.service.effects().size());
    assertEquals(WeaponCombatService.EffectKind.RELOAD_START, a.service.effects().get(0).kind);
    Arena last = new Arena();
    WeaponInstance single = last.gun("pistol", 0);
    single.restoreAmmo(1, 3);
    last.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    UUID request = UUID.randomUUID();
    WeaponCombatService.Result shot = last.service.fire(request, last.player.id, 1, single.id, 0);
    assertEquals(ReasonCode.OK, shot.reason);
    assertTrue(shot.shotId > 0);
    assertEquals(1, last.hits);
    assertEquals(0, single.clip());
    assertEquals(3, single.reserve());
    assertEquals(30, single.reloadEndTick());
    long reloadGeneration = single.generation(), draws = last.random.drawCount();
    assertSame(shot, last.service.fire(request, last.player.id, 1, single.id, 1));
    assertEquals(1, last.hits);
    assertEquals(draws, last.random.drawCount());
    assertEquals(reloadGeneration, single.generation());
    assertFalse(single.finishReload(29));
    assertTrue(single.finishReload(30));
    assertEquals(3, single.clip());
    assertEquals(0, single.reserve());
    Arena lastBurst = new Arena();
    WeaponInstance paired = lastBurst.gun("pistol", 1);
    paired.restoreAmmo(2, 4);
    lastBurst.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    lastBurst.fire(paired, 0);
    assertEquals(-1, paired.reloadEndTick());
    lastBurst.service.tick(1, true);
    assertEquals(2, lastBurst.hits);
    assertEquals(0, paired.clip());
    assertEquals(4, paired.reserve());
    assertEquals(21, paired.reloadEndTick());
    assertEquals(1, lastBurst.service.effects().stream()
        .filter(e -> e.kind == WeaponCombatService.EffectKind.RELOAD_START).count());
    paired.restoreAmmo(1, 0);
    lastBurst.fire(paired, 20);
    assertEquals(0, paired.clip());
    assertEquals(-1, paired.reloadEndTick());
    Arena rocket = new Arena();
    gun = rocket.gun("rocket_launcher", 0);
    rocket.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    rocket.fire(gun, 0);
    rocket.service.terminate();
    rocket.service.tick(1, true);
    assertEquals(0, rocket.hits);
    assertEquals(0, rocket.service.damagingProjectiles());
  }

  @Test
  public void explicitReloadRejectsBeforeCancellingAndCachesOneUnchangedCommit() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("rifle", 0);
    assertEquals(
        ReasonCode.FULL_AMMO,
        a.service.requestReload(UUID.randomUUID(), a.player.id, 1, gun.id, 0).reason);
    assertEquals(0, a.cancelled);
    gun.restoreAmmo(3, 10);
    a.permission = ReasonCode.WRONG_STATE;
    assertEquals(
        ReasonCode.WRONG_STATE,
        a.service.requestReload(UUID.randomUUID(), a.player.id, 1, gun.id, 0).reason);
    assertEquals(0, a.cancelled);
    a.permission = ReasonCode.OK;
    UUID request = UUID.randomUUID();
    WeaponCombatService.Result result = a.service.requestReload(request, a.player.id, 1, gun.id, 0);
    assertEquals(ReasonCode.OK, result.reason);
    assertTrue(result.reload);
    long generation = gun.generation();
    assertSame(result, a.service.requestReload(request, a.player.id, 1, gun.id, 1));
    assertEquals(generation, gun.generation());
    assertEquals(1, a.cancelled);
    assertEquals(3, gun.clip());
    assertEquals(10, gun.reserve());
    assertEquals(0, a.random.drawCount());
  }

  @Test
  public void requestReceiptsCannotCrossConnectionOrTerminalBoundaries() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("rifle", 0);
    UUID request = UUID.randomUUID();
    a.service.fire(request, a.player.id, 1, gun.id, 0);
    int clip = gun.clip();
    a.connection = 2;
    assertEquals(
        ReasonCode.STALE_SESSION, a.service.fire(request, a.player.id, 1, gun.id, 1).reason);
    assertEquals(
        ReasonCode.STALE_SESSION, a.service.fire(request, a.player.id, 2, gun.id, 1).reason);
    assertEquals(clip, gun.clip());
    assertEquals(1, a.cancelled);
    a.service.terminate();
    assertEquals(ReasonCode.WRONG_STATE, a.service.fire(request, a.player.id, 2, gun.id, 2).reason);
  }

  @Test
  public void reloadCannotReuseFireIdentityAndInvalidatesPendingSecondEmission() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("pistol", 1);
    UUID request = UUID.randomUUID();
    a.service.fire(request, a.player.id, 1, gun.id, 0);
    int clip = gun.clip();
    assertEquals(
        ReasonCode.STALE_SESSION,
        a.service.requestReload(request, a.player.id, 1, gun.id, 0).reason);
    assertEquals(1, a.cancelled);
    assertEquals(
        ReasonCode.OK,
        a.service.requestReload(UUID.randomUUID(), a.player.id, 1, gun.id, 0).reason);
    a.service.tick(1, true);
    assertEquals(clip, gun.clip());
    assertEquals(0, a.service.damagingProjectiles());
  }

  @Test
  public void periodicLethalCallbackMayRemoveBothStatusAndHostileMapsSafely() {
    Arena a = new Arena();
    Hostile target = a.mob(1, "Zombie", new Vec3(8.5, 64, 11.5), .6);
    new DamageService(P).periodic(a.player.id, target, target.hp() - 1.5, "test");
    a.service.statuses().apply(target, StatusService.Kind.FIRE, a.player.id, 0, 40, 20, 1, 1);
    a.service.statuses().apply(target, StatusService.Kind.POISON, a.player.id, 0, 60, 20, 1, 1);
    a.service.tick(20, true);
    assertFalse(target.alive());
    assertEquals(1, a.kills);
    assertEquals(2, a.periodic);
    assertTrue(a.mobs.isEmpty());
    assertEquals(0, a.player.wallet.balance());
    assertNull(a.service.statuses().status(1, StatusService.Kind.FIRE));
    a.service.tick(40, true);
    assertEquals(1, a.kills);
  }

  @Test
  public void cancelledBurstCannotDelayClearUntilTheNextTick() {
    Arena a = new Arena();
    WeaponInstance gun = a.gun("pistol", 1);
    a.fire(gun, 0);
    assertEquals(1, a.service.damagingProjectiles());
    gun.cancelActions();
    assertEquals(0, a.service.damagingProjectiles());
    a.service.tick(1, true);
    assertEquals(gun.stats().clipCapacity - 1, gun.clip());
  }

  @Test
  public void deletingInstanceCancelsOnlyUnlaunchedWorkAndPreservesIndependentRocket() {
    Arena a = new Arena();
    WeaponInstance rocket = a.gun("rocket_launcher", 0);
    a.fire(rocket, 0);
    a.service.cancelInstance(rocket.id);
    assertEquals(1, a.service.damagingProjectiles());
    WeaponInstance pistol = a.gun("pistol", 1);
    a.fire(pistol, 0);
    assertEquals(2, a.service.damagingProjectiles());
    a.service.cancelInstance(pistol.id);
    assertEquals(1, a.service.damagingProjectiles());
    a.service.tick(1, true);
    assertEquals(pistol.stats().clipCapacity - 1, pistol.clip());
  }

  @Test public void badBloodWithoutFlameBulletsConstructsAndResolvesNormalWeaponHits() {
    ProfileSnapshot bb=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader()))
        .compile("profiles/bad_blood_v1/profile-manifest.json");
    Arena a=new Arena(bb);WeaponInstance pistol=a.gun("pistol",0);
    a.mob(1,"Zombie",new Vec3(8.5,64,12.5),.6);
    assertEquals(ReasonCode.OK,a.fire(pistol,60).reason);
    assertTrue(a.hits>0);
  }

  @Test public void prisonGoldenBulletsCreditsActualCriticalHitsAndDoublesTheBonus() {
    // Explicit old-geometry/rifle process fixture; no Prison weapon ballistics are inferred.
    ProfileSnapshot prison=DomainFixtures.withDocuments(Collections.emptyMap(),
        m->m.addProperty("profileId","prison_v1"));
    Arena a=new Arena(prison);WeaponInstance rifle=a.gun("rifle",0);
    a.player.loadout.setPerk(0,"golden_bullets");
    a.aim=new WeaponCombatService.Aim(new Vec3(8.5,65.6,8.5),new Vec3(0,0,1));
    a.mob(1,"Zombie",new Vec3(8.5,64,12.5),.6);
    UUID input=UUID.randomUUID();
    assertEquals(ReasonCode.OK,a.service.fire(input,a.player.id,1,rifle.id,0).reason);
    assertEquals(13,a.player.wallet.balance());
    assertEquals(ReasonCode.OK,a.service.fire(input,a.player.id,1,rifle.id,0).reason);
    assertEquals(13,a.player.wallet.balance());
    a.doubleGold=true;assertEquals(ReasonCode.OK,a.fire(rifle,4).reason);
    assertEquals(40,a.player.wallet.balance());
    a.aim=new WeaponCombatService.Aim(new Vec3(8.5,65,8.5),new Vec3(0,0,1));
    assertEquals(ReasonCode.OK,a.fire(rifle,8).reason);assertEquals(54,a.player.wallet.balance());
    a.canDamage=false;assertEquals(ReasonCode.OK,a.fire(rifle,12).reason);
    assertEquals(54,a.player.wallet.balance());
  }

  @Test public void oldMapCannotGainGoldenBulletsRewardFromAnInjectedPerkName() {
    Arena a=new Arena();WeaponInstance rifle=a.gun("rifle",0);
    a.player.loadout.setPerk(0,"golden_bullets");
    a.aim=new WeaponCombatService.Aim(new Vec3(8.5,65.6,8.5),new Vec3(0,0,1));
    a.mob(1,"Zombie",new Vec3(8.5,64,12.5),.6);a.doubleGold=true;
    assertEquals(ReasonCode.OK,a.fire(rifle,0).reason);assertEquals(21,a.player.wallet.balance());
  }

  @Test public void oldMapsCannotGainMegaCriticalDamageFromAnInjectedPerkName() {
    for(ProfileSnapshot p:new ProfileSnapshot[]{P,BadBloodCombatTest.P}) {
      Arena a=new Arena(p);WeaponInstance rifle=a.gun("rifle",0);a.player.loadout.setPerk(0,"mega_critical_bullets");
      a.aim=new WeaponCombatService.Aim(new Vec3(8.5,65.6,8.5),new Vec3(0,0,1));
      Hostile target=a.mob(1,"Zombie",new Vec3(8.5,64,12.5),.6);double hp=target.hp();
      assertEquals(ReasonCode.OK,a.fire(rifle,0).reason);assertEquals(rifle.stats().damage*rifle.definition.headshotMultiplier,hp-target.hp(),1e-9);
    }
  }

  @Test public void profileWithoutZombieSoakerCanInitializeAndFire() throws Exception {
    com.google.gson.JsonObject manifest;
    try(java.io.Reader r=new java.io.InputStreamReader(getClass().getResourceAsStream(
        "/profile-manifest.json"),java.nio.charset.StandardCharsets.UTF_8)){
      manifest=com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
    }
    Map<String,com.google.gson.JsonElement> documents=new HashMap<>();
    for(com.google.gson.JsonElement row:manifest.getAsJsonArray("files")){
      String path=row.getAsJsonObject().get("path").getAsString();
      try(java.io.Reader r=new java.io.InputStreamReader(getClass().getResourceAsStream("/"+path),
          java.nio.charset.StandardCharsets.UTF_8)){
        com.google.gson.JsonElement data=com.google.gson.JsonParser.parseReader(r);
        // Rename one family consistently across all contracts to test actual absence.
        documents.put(path.substring(path.lastIndexOf('/')+1,path.length()-5),
            com.google.gson.JsonParser.parseString(data.toString().replace("zombie_soaker","prison_test_weapon")));
      }
    }
    ProfileSnapshot profile=DomainFixtures.withDocuments(documents,
        m->m.addProperty("profileId","prison_v1"));
    assertFalse(profile.weapons.containsKey("zombie_soaker"));
    Arena a=new Arena(profile);WeaponInstance pistol=a.gun("pistol",0);
    a.mob(1,"Zombie",new Vec3(8.5,64,12.5),.6);
    assertEquals(ReasonCode.OK,a.fire(pistol,0).reason);assertEquals(1,a.hits);
  }

  private ProfileSnapshot prisonPenetrationFixture() {
    com.google.gson.JsonObject weapons=P.document("weapon-runtime-adopted"),economy=P.document("economy-adopted");
    for(com.google.gson.JsonElement row:weapons.getAsJsonArray("weapons")){
      com.google.gson.JsonObject w=row.getAsJsonObject();
      if(!w.get("weapon_id").getAsString().equals("rifle"))continue;
      // Process fixture: retain old rifle damage/range, test Prison ten-pellet routing/rewards.
      w.addProperty("penetration_targets",0);w.addProperty("pellets",10);
      w.addProperty("cone_degrees",0);w.addProperty("headshot_gold",10);
    }
    economy.getAsJsonObject("hit_gold_all_levels").addProperty("rifle",5);
    Map<String,com.google.gson.JsonElement> docs=new HashMap<>();
    docs.put("weapon-runtime-adopted",weapons);docs.put("economy-adopted",economy);
    return DomainFixtures.withDocuments(docs,m->m.addProperty("profileId","prison_v1"));
  }

  @Test public void prisonUnlimitedPenetrationHitsEachTargetOncePerPelletUsingOneAmmo() {
    Arena a=new Arena(prisonPenetrationFixture());WeaponInstance rifle=a.gun("rifle",0);
    List<Hostile> targets=new ArrayList<>();
    for(int i=0;i<8;i++)targets.add(a.mob(i+1,"Zombie",new Vec3(8.5,64,10.5+i),.6));
    double hp=targets.get(0).hp();int ammo=rifle.clip();
    assertEquals(ReasonCode.OK,a.fire(rifle,0).reason);
    assertEquals(ammo-1,rifle.clip());assertEquals(80,a.hits);assertEquals(400,a.player.wallet.balance());
    for(Hostile target:targets)
      assertEquals(10*CombatMath.armor(rifle.stats().damage,target.attributes.armor),hp-target.hp(),1e-8);
  }

  @Test public void unlimitedEnemyPenetrationStillStopsAtWorldGeometry() {
    Arena a=new Arena(prisonPenetrationFixture());WeaponInstance rifle=a.gun("rifle",0);
    List<Hostile> targets=new ArrayList<>();
    for(int i=0;i<8;i++)targets.add(a.mob(i+1,"Zombie",new Vec3(8.5,64,10.5+i),.6));
    double hp=targets.get(0).hp();
    BlockPos block=new BlockPos(8,65,14);
    a.world.put(new io.github.tirededmaxer.zombies.world.LegacyBlockState(block,1,0));
    assertEquals(ReasonCode.OK,a.fire(rifle,0).reason);
    assertEquals(40,a.hits);assertEquals(200,a.player.wallet.balance());
    for(int i=4;i<8;i++)assertEquals(hp,targets.get(i).hp(),0);
  }

  @Test public void tenPelletPenetratingCriticalsKeepExplicitAndGoldenRewardsPerHit() {
    Arena a=new Arena(prisonPenetrationFixture());WeaponInstance rifle=a.gun("rifle",0);
    a.player.loadout.setPerk(0,"golden_bullets");a.doubleGold=true;
    a.aim=new WeaponCombatService.Aim(new Vec3(8.5,65.6,8.5),new Vec3(0,0,1));
    for(int i=0;i<8;i++)a.mob(i+1,"Zombie",new Vec3(8.5,64,10.5+i),.6);
    assertEquals(ReasonCode.OK,a.fire(rifle,0).reason);
    assertEquals(80,a.hits);assertEquals(2080,a.player.wallet.balance());
  }

  @Test public void unlimitedPenetrationCannotBeEnabledOnLegacyMapsOrMelee() {
    com.google.gson.JsonObject weapons=P.document("weapon-runtime-adopted");
    for(com.google.gson.JsonElement row:weapons.getAsJsonArray("weapons"))
      if(row.getAsJsonObject().get("weapon_id").getAsString().equals("rifle"))
        row.getAsJsonObject().addProperty("penetration_targets",0);
    for(String id:Arrays.asList("dead_end_v1","bad_blood_v1"))
      try{DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted",weapons),
          m->m.addProperty("profileId",id));fail();}
      catch(DefinitionException expected){assertTrue(expected.getMessage().contains("Unlimited penetration"));}
    for(com.google.gson.JsonElement row:weapons.getAsJsonArray("weapons"))
      if(row.getAsJsonObject().get("weapon_id").getAsString().equals("knife"))
        row.getAsJsonObject().addProperty("penetration_targets",0);
    try{DomainFixtures.withDocuments(Collections.singletonMap("weapon-runtime-adopted",weapons),
        m->m.addProperty("profileId","prison_v1"));fail();}
    catch(DefinitionException expected){assertTrue(expected.getMessage().contains("melee"));}
  }
}

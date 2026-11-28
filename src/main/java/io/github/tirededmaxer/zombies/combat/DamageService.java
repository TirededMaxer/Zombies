package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.util.*;

/** One authority for hostile HP, hit idempotency and positive-damage rewards. */
public final class DamageService {
  public static final class Result {
    public final double appliedHp;
    public final long gold;
    public final boolean killed, duplicate, critical, ranged;

    Result(double a, long g, boolean k, boolean dup) {
      this(a, g, k, dup, false);
    }

    Result(double a, long g, boolean k, boolean dup, boolean critical) {
      this(a, g, k, dup, critical, false);
    }

    Result(double a, long g, boolean k, boolean dup, boolean critical, boolean ranged) {
      appliedHp = a;
      gold = g;
      killed = k;
      duplicate = dup;
      this.critical = critical;
      this.ranged = ranged;
    }
  }

  public static final class HitKey {
    public final UUID shot;
    public final int pellet;
    public final long target;
    public final String part;

    public HitKey(UUID s, int p, long t, String part) {
      shot = s;
      pellet = p;
      target = t;
      this.part = part;
    }

    @Override
    public boolean equals(Object o) {
      if (!(o instanceof HitKey)) return false;
      HitKey k = (HitKey) o;
      return shot.equals(k.shot) && pellet == k.pellet && target == k.target && part.equals(k.part);
    }

    @Override
    public int hashCode() {
      return Objects.hash(shot, pellet, target, part);
    }
  }

  private final Map<String, Integer> rewards = new HashMap<>();
  private final Map<UUID, Set<HitKey>> hits = new HashMap<>();
  private final Set<String> undead = new HashSet<>();
  private final boolean prison;

  public DamageService(ProfileSnapshot p) {
    prison = p.id.equals("prison_v1");
    for (MobAppearance appearance : p.mobAppearances.values())
      if (appearance.entity == MobAppearance.EntityKind.ZOMBIE
          || appearance.entity == MobAppearance.EntityKind.PIG_ZOMBIE
          || appearance.entity == MobAppearance.EntityKind.SKELETON
          || appearance.entity == MobAppearance.EntityKind.WITHER_SKELETON
          || appearance.entity == MobAppearance.EntityKind.WITHER) undead.add(appearance.family);
    for (Map.Entry<String, com.google.gson.JsonElement> e :
        p.document("economy-adopted").getAsJsonObject("hit_gold_all_levels").entrySet())
      rewards.put(e.getKey(), e.getValue().getAsInt());
  }

  public Result direct(
      HitKey key,
      UUID owner,
      Hostile target,
      WeaponDefinition weapon,
      int level,
      boolean headshot,
      double familyMultiplier,
      double partMultiplier,
      boolean doubleGold,
      boolean instaKill) {
    return direct(key,owner,target,weapon,level,headshot,familyMultiplier,partMultiplier,
        doubleGold,instaKill,false);
  }

  public Result direct(
      HitKey key,UUID owner,Hostile target,WeaponDefinition weapon,int level,boolean headshot,
      double familyMultiplier,double partMultiplier,boolean doubleGold,boolean instaKill,
      boolean goldenBullets) {
    return direct(key,owner,target,weapon,level,headshot,familyMultiplier,partMultiplier,
        doubleGold,instaKill,goldenBullets,false);
  }

  public Result direct(
      HitKey key,UUID owner,Hostile target,WeaponDefinition weapon,int level,boolean headshot,
      double familyMultiplier,double partMultiplier,boolean doubleGold,boolean instaKill,
      boolean goldenBullets,boolean megaCritical) {
    Checks.require(key.target == target.id, "target key mismatch");
    Checks.require(familyMultiplier >= 0 && partMultiplier >= 0, "negative damage multiplier");
    if (!hits.computeIfAbsent(key.shot, s -> new HashSet<>()).add(key))
      return new Result(0, 0, false, true);
    if (!target.alive()) return new Result(0, 0, false, false);
    boolean head = headshot && !weapon.melee() && weapon.headshotsEnabled;
    double damage = weapon.level(level).damage;
    if (weapon.id.equals("knife") && level == 1 && undead.contains(target.definition.name))
      damage += weapon.options().get("undead_bonus_at_level1").getAsDouble();
    if (head && damage > 0 && familyMultiplier > 0 && partMultiplier > 0
        && target.consumeHeadshotShield()) head = false;
    damage *= familyMultiplier * partMultiplier * (head ? weapon.headshotMultiplier : 1);
    if(prison && megaCritical && head && damage>0)damage+=2;
    if (!(head && weapon.headshotBypass))
      damage = CombatMath.armor(damage, target.attributes.armor);
    long rewardHits = 1;
    if (damage > 0 && instaKill && !target.definition.boss()
        && !target.definition.immune("instant_kill")) {
      rewardHits = Math.max(1, (long) Math.ceil(target.hp() / damage));
      damage = target.hp();
    }
    double applied = target.apply(damage, owner);
    long gold=0;
    boolean rewardedPart=!key.part.equals("blast") || weapon.rocketBlastRewards;
    if(applied>0 && rewardedPart && !target.definition.name.equals("Magma Cube")) {
      long perHit=head && weapon.headshotGold!=null
          ? Math.multiplyExact(weapon.headshotGold.longValue(),doubleGold?2L:1L)
          : CombatMath.gold(rewards.get(weapon.id),head,doubleGold);
      if(prison && goldenBullets && head)perHit=Math.addExact(perHit,doubleGold?6L:3L);
      gold=Math.multiplyExact(perHit,rewardHits);
    }
    return new Result(applied, gold, applied > 0 && !target.alive(), false, applied > 0 && head, !weapon.melee());
  }

  public Result periodic(UUID owner, Hostile target, double damage, String element) {
    if (!target.alive() || target.definition.immune(element)) return new Result(0, 0, false, false);
    double applied = target.apply(Checks.finite(damage, "periodic damage"), owner);
    return new Result(applied, 0, applied > 0 && !target.alive(), false);
  }

  public Result spell(UUID owner, Hostile target) {
    double applied = target.apply(target.hp(), owner);
    return new Result(applied, 0, applied > 0 && !target.alive(), false);
  }

  /** Adopted Prison skill/turret rule: ordinary armor, no weapon-hit reward or head bonus. */
  public Result ability(UUID owner,Hostile target,double raw) {
    Checks.require(prison&&raw>=0,"Invalid/foreign Prison ability");Checks.finite(raw,"ability damage");
    double applied=target.apply(CombatMath.armor(raw,target.attributes.armor),owner);
    return new Result(applied,0,applied>0&&!target.alive(),false);
  }

  /** Retain dedupe until all pellets/projectiles/bursts for the shot have expired. */
  public void releaseShot(UUID shot) {
    hits.remove(shot);
  }

  public void clear() {
    hits.clear();
  }

}

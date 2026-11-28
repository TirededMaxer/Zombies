package io.github.tirededmaxer.zombies.weapon;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.WeaponDefinition;
import java.util.UUID;

/** Authority for ammunition/cooldowns. Rendered ItemStack amounts are never read back. */
public final class WeaponInstance {
  /** Exact precommit undo, including action generation and cooldown; not an ammunition refill. */
  public static final class Snapshot {
    private final WeaponInstance owner;
    private final int level, clip, reserve;
    private final long nextAttackTick, reloadEndTick, generation;

    private Snapshot(WeaponInstance weapon) {
      owner = weapon;
      level = weapon.level;
      clip = weapon.clip;
      reserve = weapon.reserve;
      nextAttackTick = weapon.nextAttackTick;
      reloadEndTick = weapon.reloadEndTick;
      generation = weapon.generation;
    }
  }

  public Snapshot snapshot() {
    return new Snapshot(this);
  }

  public void undo(Snapshot before) {
    Checks.require(before != null && before.owner == this, "Foreign weapon undo");
    level = before.level;
    clip = before.clip;
    reserve = before.reserve;
    nextAttackTick = before.nextAttackTick;
    reloadEndTick = before.reloadEndTick;
    generation = before.generation;
  }

  public final UUID id;
  public final WeaponDefinition definition;
  private int level, clip, reserve;
  private long nextAttackTick, reloadEndTick = -1, generation;

  public WeaponInstance(UUID id, WeaponDefinition definition, int level) {
    this.id = id;
    this.definition = definition;
    this.level = level;
    refill();
  }

  public int level() {
    return level;
  }

  public int clip() {
    return clip;
  }

  public int reserve() {
    return reserve;
  }

  public long nextAttackTick() {
    return nextAttackTick;
  }

  public long reloadEndTick() {
    return reloadEndTick;
  }

  public long generation() {
    return generation;
  }

  public WeaponDefinition.Level stats() {
    return definition.level(level);
  }

  public ReasonCode fire(long now, boolean quickFire) {
    Checks.nonnegative(now, "tick");
    if (reloadEndTick >= 0) return ReasonCode.WRONG_STATE;
    if (!definition.melee() && now < nextAttackTick) return ReasonCode.COOLDOWN;
    if (definition.melee()) return ReasonCode.OK;
    if (!definition.melee() && clip == 0) return ReasonCode.NO_RESERVE;
    long next =
        Math.addExact(
            now,
            quickFire ? Math.max(1, (int) Math.ceil(stats().fireTicks * .75)) : stats().fireTicks);
    if (!definition.melee()) clip--;
    nextAttackTick = next;
    return ReasonCode.OK;
  }

  /** Second Pistol Ultimate emission uses its already-authorized trigger, not another cooldown. */
  public boolean burstEmission(long expectedGeneration) {
    if (expectedGeneration != generation || definition.melee() || clip == 0) return false;
    clip--;
    return true;
  }

  public ReasonCode beginReload(long now) {
    Checks.nonnegative(now, "tick");
    if (definition.melee()) return ReasonCode.INVALID_ITEM;
    if (reloadEndTick >= 0) return ReasonCode.OCCUPIED;
    if (clip == stats().clipCapacity) return ReasonCode.FULL_AMMO;
    if (reserve == 0) return ReasonCode.NO_RESERVE;
    long nextGeneration = Math.addExact(generation, 1);
    long due = Math.addExact(now, stats().reloadTicks);
    generation = nextGeneration;
    reloadEndTick = due;
    return ReasonCode.OK;
  }

  public boolean finishReload(long now) {
    if (reloadEndTick < 0 || now < reloadEndTick) return false;
    int moved = Math.min(stats().clipCapacity - clip, reserve);
    clip += moved;
    reserve -= moved;
    reloadEndTick = -1;
    return true;
  }

  public void cancelActions() {
    long nextGeneration = Math.addExact(generation, 1);
    reloadEndTick = -1;
    generation = nextGeneration;
  }

  public boolean full() {
    return definition.melee() || clip == stats().clipCapacity && reserve == stats().reserveCapacity;
  }

  public void refill() {
    cancelActions();
    clip = definition.melee() ? 0 : stats().clipCapacity;
    reserve = definition.melee() ? 0 : stats().reserveCapacity;
  }

  public ReasonCode upgrade() {
    if (level + 1 >= definition.levels.size()) return ReasonCode.MAX_LEVEL;
    level++;
    refill();
    return ReasonCode.OK;
  }

  public void restoreAmmo(int clip, int reserve) {
    Checks.require(
        clip >= 0
            && reserve >= 0
            && (definition.melee()
                ? clip == 0 && reserve == 0
                : clip <= stats().clipCapacity && reserve <= stats().reserveCapacity),
        "invalid ammo snapshot");
    cancelActions();
    this.clip = clip;
    this.reserve = reserve;
  }
}

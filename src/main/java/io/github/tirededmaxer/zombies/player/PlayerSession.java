package io.github.tirededmaxer.zombies.player;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.Wallet;
import java.util.*;

/** Main-thread mutable player authority. Life fields are written only by LifeStateMachine. */
public final class PlayerSession {
  public enum LifeState {
    ALIVE,
    DOWNED,
    DEAD
  }

  public final UUID id;
  public final Loadout loadout = new Loadout();
  public final Wallet wallet = new Wallet(0);
  public final PlayerRules rules;
  LifeState life = LifeState.ALIVE;
  boolean connected = true, permanentlyLeft, sneaking, adminRegeneration;
  Vec3 feet, downAnchor;
  float yaw, pitch, downYaw, downPitch;
  double hp;
  long damageReadyTick, invulnerableUntil, lastPositiveDamageTick, nextRegenerationTick,
      downTick = -1, deathGeneration;
  int bleedRemaining, deaths, revives, rescueProgress;
  UUID rescueOwner, rescueTarget;

  public PlayerSession(UUID id, Vec3 feet, PlayerRules rules, long now) {
    this.id = Objects.requireNonNull(id);
    this.feet = Objects.requireNonNull(feet);
    this.rules = rules;
    hp = maxHealth();
    lastPositiveDamageTick = now;
    nextRegenerationTick = now + rules.regenIntervalTicks;
    invulnerableUntil = now + rules.reviveInvulnerabilityTicks;
  }

  public LifeState life() {
    return life;
  }

  public boolean connected() {
    return connected;
  }

  public boolean permanentlyLeft() {
    return permanentlyLeft;
  }

  public Vec3 feet() {
    return feet;
  }

  public Vec3 downAnchor() {
    return downAnchor;
  }

  public float yaw() {
    return yaw;
  }

  public float pitch() {
    return pitch;
  }

  public float downYaw() {
    return downYaw;
  }

  public float downPitch() {
    return downPitch;
  }

  /** P1/platform frame update; a downed player's camera does not rotate the frozen corpse. */
  public void orientation(float yaw, float pitch) {
    Checks.finite(yaw, "yaw");
    Checks.finite(pitch, "pitch");
    Checks.require(pitch >= -90 && pitch <= 90, "Invalid player pitch");
    if (connected && !permanentlyLeft) {
      this.yaw = yaw;
      this.pitch = pitch;
    }
  }

  public double hp() {
    return hp;
  }

  public int regenerationAmplifier() {
    return adminRegeneration ? 254 : rules.regenerationAmplifier;
  }

  public double maxHealth() {
    return rules.baseHealth
        + (life != LifeState.DEAD ? rules.extraHealth
            * Math.min(rules.extraHealthMaxLevel, loadout.perkLevel("extra_health")) : 0);
  }

  public double walkSpeed() {
    return rules.walkSpeed * (life == LifeState.ALIVE && loadout.hasPerk("speed") ? 1.2 : 1);
  }

  public int bleedRemaining() {
    return bleedRemaining;
  }

  public int rescueProgress() {
    return rescueProgress;
  }

  public UUID rescueOwner() {
    return rescueOwner;
  }

  public UUID rescueTarget() {
    return rescueTarget;
  }

  public int deaths() {
    return deaths;
  }

  public int revives() {
    return revives;
  }

  public long lastPositiveDamageTick() {
    return lastPositiveDamageTick;
  }

  public long invulnerableUntil() {
    return invulnerableUntil;
  }

  public long deathGeneration() {
    return deathGeneration;
  }

  public void move(Vec3 feet) {
    if (life == LifeState.ALIVE && connected) this.feet = Objects.requireNonNull(feet);
  }

  /** Confirmed spectator teleport only; never moves the frozen down anchor or revives a player. */
  public void spectatorPosition(Vec3 feet, float yaw, float pitch) {
    Checks.require(
        life == LifeState.DEAD && connected && !permanentlyLeft, "Not an active dead spectator");
    orientation(yaw, pitch);
    this.feet = Objects.requireNonNull(feet);
  }

  public void setSneaking(boolean sneaking) {
    this.sneaking = sneaking;
  }

  public boolean sneaking() {
    return sneaking;
  }

  /** Perk purchase happens in an atomic economy mutation, before this health adjustment. */
  public void applyPerkHealthChange(double oldMax) {
    double max = maxHealth();
    if (life == LifeState.ALIVE) hp = Math.min(max, Math.max(1, hp + Math.max(0, max - oldMax)));
  }

  /** Only precommit perk mutation undo; this is not a healing or revival entry point. */
  public void undoPerkHealth(double oldHp, LifeState expectedLife) {
    Checks.require(
        life == expectedLife && oldHp >= 0 && oldHp <= maxHealth(), "Invalid perk HP undo");
    hp = oldHp;
  }
}

package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.util.UUID;

/** One spawn snapshot: later rounds never modify a surviving monster's attributes. */
public final class Hostile {
  public final long id;
  public final MobDefinition definition;
  public final MobDefinition.Attributes attributes;
  public final boolean child;
  private double hp;
  private Vec3 feet;
  private Bounds bounds;
  private UUID killer;
  private boolean headshotShield;
  private boolean wet;

  public Hostile(
      long id,
      MobDefinition definition,
      MobDefinition.Attributes attributes,
      boolean child,
      Vec3 feet,
      Bounds bounds) {
    this.id = id;
    this.definition = definition;
    this.attributes = attributes;
    this.child = child;
    this.feet = feet;
    this.bounds = bounds;
    hp = attributes.health;
    headshotShield = definition.headshotShield;
  }

  public double hp() {
    return hp;
  }

  public boolean alive() {
    return hp > 0;
  }

  public Vec3 feet() {
    return feet;
  }

  public Bounds bounds() {
    return bounds;
  }

  public UUID killer() {
    return killer;
  }

  public boolean headshotShield() { return headshotShield; }
  public boolean wet() { return wet; }
  public void wet(boolean value) { wet = value; }

  public double heal(double amount) {
    Checks.require(amount >= 0 && Double.isFinite(amount), "Invalid hostile healing");
    if (!alive()) return 0;
    double restored = Math.min(amount, attributes.health - hp);
    hp += restored;
    return restored;
  }

  boolean consumeHeadshotShield() {
    if (!headshotShield) return false;
    headshotShield = false;
    return true;
  }

  public void move(Vec3 feet, Bounds bounds) {
    this.feet = feet;
    this.bounds = bounds;
  }

  double apply(double damage, UUID source) {
    if (!alive() || damage <= 0) return 0;
    double applied = Math.min(hp, Checks.finite(damage, "damage"));
    hp -= applied;
    if (hp == 0) killer = source;
    return applied;
  }
}

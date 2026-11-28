package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;

public final class StatusService {
  public enum Kind {
    FIRE,
    POISON,
    FROZEN,
    DART_SLOW,
    STUN
  }

  public static final class Status {
    public final Kind kind;
    public UUID owner;
    public long endTick, nextPulse;
    public final int interval;
    public final double hp, movement;

    Status(Kind k, UUID owner, long now, int duration, int interval, double hp, double movement) {
      kind = k;
      this.owner = owner;
      endTick = now + duration;
      nextPulse = interval > 0 ? now + interval : Long.MAX_VALUE;
      this.interval = interval;
      this.hp = hp;
      this.movement = movement;
    }
  }

  private final Map<Long, EnumMap<Kind, Status>> active = new TreeMap<>();
  private final DamageService damage;

  public interface Observer {
    void applied(UUID owner, Hostile target, DamageService.Result result, Kind kind, long tick);
  }

  private final Observer observer;

  public StatusService(DamageService damage) {
    this(damage, (owner, target, result, kind, tick) -> {});
  }

  public StatusService(DamageService damage, Observer observer) {
    this.damage = damage;
    this.observer = Objects.requireNonNull(observer);
  }

  public boolean apply(
      Hostile target,
      Kind kind,
      UUID owner,
      long now,
      int duration,
      int interval,
      double hp,
      double movement) {
    Checks.require(
        duration > 0 && interval >= 0 && hp >= 0 && movement > 0 && movement <= 1,
        "invalid status");
    if (!target.alive()
        || target.definition.boss() && kind != Kind.FIRE
        || target.definition.immune(kind.name().toLowerCase(java.util.Locale.ROOT))
        || target.definition.name.equals("Enderman Zombie")
            && (kind == Kind.FROZEN || kind == Kind.DART_SLOW)
        || kind == Kind.FROZEN && target.definition.name.equals("Blaze")) return false;
    EnumMap<Kind, Status> list = active.computeIfAbsent(target.id, id -> new EnumMap<>(Kind.class));
    Status s = list.get(kind);
    if (s == null) list.put(kind, new Status(kind, owner, now, duration, interval, hp, movement));
    else {
      Checks.require(
          s.interval == interval && s.hp == hp && s.movement == movement,
          "inconsistent status definition");
      s.endTick = Math.max(s.endTick, now + duration);
      s.owner = owner;
    }
    return true;
  }

  /** P4 expires nonperiodic statuses; P6 must still emit a periodic final pulse. */
  public void expireNonperiodic(long now) {
    for (EnumMap<Kind, Status> m : active.values())
      m.values().removeIf(s -> s.interval == 0 && now >= s.endTick);
    active.values().removeIf(Map::isEmpty);
  }

  public void pulse(long now, Map<Long, Hostile> targets) {
    for (long id : new ArrayList<>(active.keySet())) {
      EnumMap<Kind, Status> list = active.get(id);
      Hostile target = targets.get(id);
      if (list == null) continue;
      if (target == null || !target.alive()) {
        active.remove(id);
        continue;
      }
      for (Kind kind : Kind.values()) {
        Status status = list.get(kind);
        if (status == null || status.interval == 0) continue;
        while (status.nextPulse <= now && status.nextPulse <= status.endTick && target.alive()) {
          status.nextPulse += status.interval;
          DamageService.Result result =
              damage.periodic(
                  status.owner, target, status.hp, kind.name().toLowerCase(Locale.ROOT));
          if (result.appliedHp > 0) observer.applied(status.owner, target, result, kind, now);
        }
        if (now >= status.endTick || !target.alive()) list.remove(kind, status);
      }
      if (!target.alive()) active.remove(id);
      else if (list.isEmpty() && active.get(id) == list) active.remove(id);
    }
  }

  public double movementMultiplier(long id) {
    EnumMap<Kind, Status> m = active.get(id);
    if (m == null) return 1;
    double v = 1;
    for (Status s : m.values()) v = Math.min(v, s.movement);
    return v;
  }

  public boolean stunned(long id) {
    return active.containsKey(id) && active.get(id).containsKey(Kind.STUN);
  }

  public Status status(long id, Kind kind) {
    EnumMap<Kind, Status> m = active.get(id);
    if (m == null || !m.containsKey(kind)) return null;
    Status s = m.get(kind);
    Status copy = new Status(s.kind, s.owner, 0, 1, s.interval, s.hp, s.movement);
    copy.endTick = s.endTick;
    copy.nextPulse = s.nextPulse;
    return copy;
  }

  public void remove(long id) {
    active.remove(id);
  }

  public void clear() {
    active.clear();
  }
}

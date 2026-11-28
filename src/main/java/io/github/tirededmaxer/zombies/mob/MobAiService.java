package io.github.tirededmaxer.zombies.mob;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.WindowService;
import java.util.*;

/**
 * Every live hostile's ordered control frame. Navigation uses mandatory actual platform geometry.
 */
public final class MobAiService {
  public enum Phase {
    APPROACH,
    BREAK,
    VAULT,
    VAULT_PENDING,
    INSIDE
  }

  public enum SkillPhase {
    READY,
    WINDUP,
    EMITTING,
    COOLDOWN
  }

  public enum Path {
    ACTIVE,
    FINISHED,
    NONE,
    OFF_PATH
  }

  public static final class SkillEvent {
    public final MobLifecycleService.Plan plan;
    public final long sequence, tick, generation;
    public final SkillPhase phase;
    public final Vec3 feet;
    public final int emitted;

    private SkillEvent(
        MobLifecycleService.Entry e, State s, long sequence, long tick, SkillPhase phase) {
      plan = e.plan;
      this.sequence = sequence;
      this.tick = tick;
      generation = s.skillGeneration;
      this.phase = phase;
      feet = e.hostile.feet();
      emitted = s.emitted;
    }
  }

  public interface Port {
    /** Missing/wrong-world native handles must fail, not report a fictitious combat death. */
    MobLifecycleService.Geometry geometry(MobLifecycleService.Entry entry);

    Vec3 eye(MobLifecycleService.Entry entry);

    Path path(MobLifecycleService.Entry entry);

    void movement(MobLifecycleService.Entry entry, double movementAttribute);

    void navigate(MobLifecycleService.Entry entry, Vec3 target, double movementAttribute);

    /** Walk/jump through the window before starting player-target navigation. */
    default void exitWindow(MobLifecycleService.Entry entry, Vec3 target, double movementAttribute) {
      navigate(entry, target, movementAttribute);
    }

    void stop(MobLifecycleService.Entry entry);

    MobLifecycleService.Geometry teleport(MobLifecycleService.Entry entry, Vec3 feet);

    /** Real collision/support + opened-region validation; null retains the pending vault. */
    MobLifecycleService.Geometry landing(MobLifecycleService.Entry entry, Vec3 preferred);

    MobLifecycleService.Geometry recover(MobLifecycleService.Entry entry, Vec3 preferred);

    long navigationRevision();

    /** Technical pause pins physics without advancing any domain timer. */
    void pin(MobLifecycleService.Entry entry);

    /** Queue windup/cancel/emission visuals from this actual skill state. */
    void skill(MobLifecycleService.Entry entry, SkillPhase phase, long tick, int emitted);

    default boolean rainExposed(MobLifecycleService.Entry entry) { return false; }

    default void face(MobLifecycleService.Entry entry, Vec3 target) {}
    default void finishVault(MobLifecycleService.Entry entry) { stop(entry); }
    default void bodyInvisible(MobLifecycleService.Entry entry,boolean invisible) {}
  }

  public static final class View {
    public final Phase phase;
    public final SkillPhase skill;
    public final UUID target, skillTarget;
    public final int emitted, vaultStep, recoveries;
    public final long meleeReady, skillDue, skillReady, stuckSince;
    public final long skillGeneration;

    View(State s) {
      phase = s.phase;
      skill = s.skill;
      target = s.target;
      skillTarget = s.skillTarget;
      emitted = s.emitted;
      vaultStep = s.vaultStep;
      recoveries = s.recoveries;
      meleeReady = s.meleeReady;
      skillDue = s.skillDue;
      skillReady = s.skillReady;
      skillGeneration = s.skillGeneration;
      stuckSince = s.stuckSince;
    }
  }

  private static final class State {
    Phase phase;
    SkillPhase skill = SkillPhase.READY;
    UUID target, skillTarget;
    int emitted, vaultStep, recoveries;
    long meleeReady,
        skillDue,
        skillReady,
        nextTarget,
        nextPath,
        nextVaultRetry,
        stuckSince,
        progressDamage,
        revision = -1,
        recoveryDue = -1;
    long nextMiteTeleport;
    long nextHeal;
    long nextHaste;
    double haste=1;
    int damageSummonStep=1;
    Boolean invisible;
    double teleportBelow;
    long skillGeneration;
    Vec3 progressFeet;
    Vec3 pathTarget;
    List<Vec3> vaultRoute;
    Vec3 exitProgressFeet;
    long exitBlockedSince;
    int wideningMissing = -1;
    double movement = Double.NaN;

    State(MobLifecycleService.Entry e) {
      phase = e.exitedWindow() ? Phase.INSIDE : Phase.APPROACH;
      meleeReady = Math.addExact(e.plan.bornTick, e.plan.definition.firstAttackDelay);
      nextTarget = e.plan.bornTick;
      nextPath = e.plan.bornTick;
      nextMiteTeleport = e.plan.bornTick + 40;
      nextHeal = e.plan.bornTick + e.plan.definition.healTicks;
      nextHaste=e.plan.bornTick+e.plan.definition.distantHasteTicks;
      teleportBelow = e.plan.attributes.health * (1 - e.plan.definition.teleportDamageFraction);
      stuckSince = e.plan.bornTick;
      progressFeet = e.hostile.feet();
      progressDamage = e.progressDamageTick();
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final MobLifecycleService mobs;
  private final StatusService statuses;
  private final EnemyCombatService enemy;
  private final WindowService windows;
  private final Port port;
  private final Map<Long, State> states = new TreeMap<>();
  private final List<SkillEvent> skillEvents = new ArrayList<>();
  private long skillSequence, droppedSkillEvents;
  private final int targetTicks, pathTicks, offPathTicks;
  // D52 explicit engineering constants; source's natural-language stuck description is not parsed.
  private static final int STUCK_TICKS = 600, REPATH_GRACE = 20;
  private long lastTick = -1;
  private boolean closed;

  public MobAiService(
      ProfileSnapshot profile,
      LifeStateMachine life,
      MobLifecycleService mobs,
      StatusService statuses,
      EnemyCombatService enemy,
      WindowService windows,
      Port port) {
    this.profile = Objects.requireNonNull(profile);
    this.life = Objects.requireNonNull(life);
    this.mobs = Objects.requireNonNull(mobs);
    this.statuses = Objects.requireNonNull(statuses);
    this.enemy = Objects.requireNonNull(enemy);
    this.windows = Objects.requireNonNull(windows);
    this.port = Objects.requireNonNull(port);
    com.google.gson.JsonObject rules = profile.document("ai-combat-adopted");
    targetTicks = rules.getAsJsonObject("target_selection").get("retarget_ticks").getAsInt();
    pathTicks = rules.getAsJsonObject("pathfinding").get("recalculate_interval_ticks").getAsInt();
    offPathTicks = rules.getAsJsonObject("pathfinding").get("off_path_interval_ticks").getAsInt();
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Mob AI off owner thread");
  }

  public View view(long id) {
    primary();
    State s = states.get(id);
    return s == null ? null : new View(s);
  }

  private PlayerSession player(UUID id) {
    if (id == null) return null;
    for (PlayerSession p : life.players()) if (p.id.equals(id)) return p;
    return null;
  }

  private PlayerSession nearest(MobLifecycleService.Entry e) {
    PlayerSession chosen = null;
    double distance = Double.POSITIVE_INFINITY;
    // Linked roster order precedes UUID; a later equally-distant member never displaces earlier.
    for (PlayerSession p : life.players())
      if (enemy.mobTarget(e,p)) {
        double d = e.hostile.feet().distanceSquared(p.feet());
        if (d < distance) {
          chosen = p;
          distance = d;
        }
      }
    return chosen;
  }

  public void tick(long now) {
    primary();
    if (closed) return;
    Checks.require(now > lastTick, "Duplicate/backward AI tick");
    lastTick = now;
    states.keySet().removeIf(id -> mobs.entry(id) == null);
    Map<Long, Vec3> eyes = new TreeMap<>();
    for (MobLifecycleService.Entry e : new ArrayList<>(mobs.entries())) {
      if (mobs.entry(e.plan.id) != e || e.removal() != null || !e.hostile.alive()) continue;
      mobs.move(e.plan.id, Objects.requireNonNull(port.geometry(e), "Missing native mob geometry"));
      State s = states.computeIfAbsent(e.plan.id, id -> new State(e));
      boolean stationary = e.plan.definition.spawn.stationary;
      MobDefinition definition = e.plan.definition;
      if(definition.proximityInvisibilityRadius>0) {
        boolean hidden=profile.mobAppearances.get(e.plan.visual.id).invisible;
        for(PlayerSession player:life.players())if(enemy.mobTarget(e,player)
            && player.feet().distanceSquared(e.hostile.feet())<=definition.proximityInvisibilityRadius*definition.proximityInvisibilityRadius) {
          hidden=true;break;
        }
        if(s.invisible==null || s.invisible.booleanValue()!=hidden) {
          port.bodyInvisible(e,hidden);s.invisible=hidden;
        }
      }
      e.hostile.wet(!e.plan.difficulty.equals("normal")
          && definition.rainMovement > 1 && port.rainExposed(e));
      double movement = stationary ? 0 : e.plan.attributes.movement * statuses.movementMultiplier(e.plan.id);
      movement *= Math.min(definition.ageMovementCap,
          1 + definition.ageMovementGain * (now - e.plan.bornTick) / 20.0);
      if(definition.distantHasteGain>0 && now>=s.nextHaste) {
        PlayerSession far=player(s.target);
        if(enemy.target(far) && far.feet().distanceSquared(e.hostile.feet())>=64)
          s.haste=Math.min(definition.distantHasteCap,s.haste+definition.distantHasteGain);
        s.nextHaste=now+definition.distantHasteTicks;
      }
      movement*=s.haste;
      if (e.hostile.wet()) movement *= definition.rainMovement;
      if (e.plan.mob.equals("Enderman Zombie") && e.progressDamageTick() > e.plan.bornTick
          && now < e.progressDamageTick() + 60) movement *= 1.35;
      if (Double.compare(s.movement, movement) != 0) {
        s.movement = movement;
        port.movement(e, movement);
      }
      PlayerSession target = player(s.target);
      if (!enemy.mobTarget(e,target) || now >= s.nextTarget) {
        PlayerSession nearest = nearest(e);
        // Avoid alternating between near-equal teammates on every retarget interval.
        if (!enemy.mobTarget(e,target) || nearest == null
            || nearest.feet().distanceSquared(e.hostile.feet())
                < target.feet().distanceSquared(e.hostile.feet()) * .75)
          target = nearest;
        s.target = target == null ? null : target.id;
        s.nextTarget = now + targetTicks;
      }
      boolean waiting = false;
      if (statuses.stunned(e.plan.id)) {
        windows.cancelHostile(e.plan.id);
        port.stop(e);
        if (s.phase == Phase.VAULT || s.phase == Phase.VAULT_PENDING) port.pin(e);
        cancelSkill(e, s, now);
        if (s.phase == Phase.BREAK) s.phase = Phase.APPROACH;
      } else {
        if (s.phase != Phase.INSIDE) waiting = window(e, s, now);
        if (s.phase == Phase.INSIDE) {
        if(definition.damageSummons!=null) {
          MobDefinition.DamageSummons summons=definition.damageSummons;
          double threshold;
          while((threshold=1-summons.fraction*s.damageSummonStep)>1e-9
              && e.hostile.hp()<=e.plan.attributes.health*threshold) {
            UUID cast=UUID.nameUUIDFromBytes((e.plan.match+"/damage-summon/"+e.plan.id+"/"+s.damageSummonStep)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if(!mobs.summonAbility(cast,e.plan.id,summons.quotas,now))break;
            s.damageSummonStep++;
          }
        }
        if (definition.healHp > 0 && now >= s.nextHeal) {
          e.hostile.heal(definition.healHp);
          s.nextHeal = now + definition.healTicks;
        }
        if (target != null && definition.teleportDamageFraction > 0
            && s.teleportBelow > 0 && e.hostile.hp() <= s.teleportBelow) {
          MobLifecycleService.Geometry chosen = null;
          double nearest = Double.POSITIVE_INFINITY;
          for (MobSpawnRule.Site site : definition.teleportSites.sites) {
            MobLifecycleService.Geometry candidate = port.landing(e, site.feet);
            if (candidate == null) continue;
            double distance = candidate.feet.distanceSquared(target.feet());
            if (distance < nearest) { chosen = candidate; nearest = distance; }
          }
          if (chosen != null) {
            mobs.move(e.plan.id, port.teleport(e, chosen.feet));
            if (definition.repeatTeleport)
              do { s.teleportBelow -= e.plan.attributes.health * definition.teleportDamageFraction; }
              while (s.teleportBelow > 0 && e.hostile.hp() <= s.teleportBelow);
            else s.teleportBelow = 0;
            s.nextPath = now;
            s.pathTarget = null;
            s.stuckSince = now;
            s.progressFeet = chosen.feet;
            port.skill(e, SkillPhase.COOLDOWN, now, 0);
          }
        }
        if (e.plan.mob.equals("Endermite") && target != null && now >= s.nextMiteTeleport
            && e.hostile.feet().distanceSquared(target.feet()) > 64) {
          s.nextMiteTeleport = now + 40;
          MobLifecycleService.Geometry at = port.recover(e, target.feet().add(new Vec3(.8, 0, 0)));
          if (at != null) {
            mobs.move(e.plan.id, at);
            s.nextPath = now;
            s.progressFeet = at.feet;
            s.stuckSince = now;
            port.skill(e, SkillPhase.COOLDOWN, now, 0);
          }
        }
        boolean busy = skill(e, s, target, now);
        waiting = busy && (s.skill == SkillPhase.WINDUP || s.skill == SkillPhase.EMITTING);
        if (stationary) {
          if (target!=null) port.face(e,target.feet().add(new Vec3(0,1.62,0)));
          port.pin(e);
          waiting = true;
        }
        if (!busy && target != null) {
          Bounds pb = enemy.playerBounds(target);
          double width = e.hostile.bounds().max.x - e.hostile.bounds().min.x;
          boolean inMelee = definition.meleeEnabled && CombatMath.meleeReach(width, pb.max.x - pb.min.x,
              e.hostile.feet(), target.feet()) && enemy.meleeVisible(e, target);
          if (inMelee) port.stop(e);
          else if (!stationary) {
            Vec3 destination = target.feet();
            if (e.plan.definition.skill.kind == MobSkill.Kind.ARROW
                || e.plan.definition.skill.kind == MobSkill.Kind.POTION
                || e.plan.definition.skill.kind == MobSkill.Kind.THROWN_ITEM) {
              Vec3 away = e.hostile.feet().subtract(target.feet());
              away = new Vec3(away.x, 0, away.z);
              if (away.lengthSquared() < 36 && away.lengthSquared() > 1e-6)
                destination = target.feet().add(away.normalize().scale(6));
              else if (away.lengthSquared() <= 100 && enemy.skillTarget(e, target))
                destination = e.hostile.feet();
            }
            path(e, s, destination, now);
          }
          if (now >= s.meleeReady) {
            // Only successful reach/LOS authorizes an attack cooldown; immunity still consumes it.
            if (inMelee) {
              s.meleeReady = now + e.plan.definition.attackTicks;
              enemy.melee(e, target, now);
              // A legal melee attempt is active combat, including an immune target.
              s.stuckSince = now;
              s.recoveryDue = -1;
            }
          }
        } else if (!busy) port.stop(e);
        }
      }
      if (mobs.entry(e.plan.id) != e) continue;
      stuck(e, s, now, waiting);
      if (mobs.entry(e.plan.id) == e) eyes.put(e.plan.id, port.eye(e));
    }
    windows.breaks(now, mobs.hostiles(), eyes, id -> !statuses.stunned(id));
  }

  private void path(MobLifecycleService.Entry e, State s, Vec3 destination, long now) {
    Path path = Objects.requireNonNull(port.path(e));
    long revision = port.navigationRevision();
    boolean targetMoved = s.pathTarget == null || s.pathTarget.distanceSquared(destination) >= 4;
    boolean interrupted = path != Path.ACTIVE;
    if (s.revision != revision || now >= s.nextPath && (targetMoved || interrupted)) {
      port.navigate(e, destination, s.movement);
      s.pathTarget = destination;
      s.revision = revision;
      s.nextPath = now + (path == Path.OFF_PATH ? offPathTicks : pathTicks);
    }
  }

  private boolean window(MobLifecycleService.Entry e, State s, long now) {
    SpatialDefinition.Window w =
        Objects.requireNonNull(profile.spatial.windows.get(e.window), "Missing spawn window");
    double width = e.hostile.bounds().max.x - e.hostile.bounds().min.x;
    double height = e.hostile.bounds().max.y - e.hostile.bounds().min.y;
    // An aperture opened by another mob does not make the deep tunnel a straight corridor.
    // Finish its native route to this window's outside mouth before steering across the sill.
    if (s.phase != Phase.VAULT) {
      Vec3 approach = e.hostile.feet().subtract(w.approach);
      // Native grid paths can finish about0.85 blocks from a fractional approach coordinate.
      if (approach.x * approach.x + approach.z * approach.z > 1
          || Math.abs(approach.y) > .6) {
        windows.cancelHostile(e.plan.id);
        s.phase = Phase.APPROACH;
        path(e, s, w.approach, now);
        return false;
      }
    }
    boolean throughGap=e.plan.mob.equals("Ellie") && height<=.5;
    if(throughGap && s.vaultRoute==null) {
      List<Vec3> route=windows.vaultRoute(w.id,width,height);
      if(!route.isEmpty()){s.vaultRoute=route;s.vaultStep=0;s.phase=Phase.VAULT;}
    }
    if(throughGap && s.vaultRoute!=null && s.vaultStep<s.vaultRoute.size()-1) {
      mobs.move(e.plan.id,port.teleport(e,s.vaultRoute.get(++s.vaultStep)));
      return true;
    }
    if (s.phase == Phase.VAULT || windows.openingReady(w.id, width, height)) {
      Vec3 delta = e.hostile.feet().subtract(w.landing);
      if (delta.x * delta.x + delta.z * delta.z <= .64
          && Math.abs(delta.y) <= .6) {
        windows.cancelHostile(e.plan.id);
        mobs.exitedWindow(e.plan.id);
        port.finishVault(e);
        s.phase = Phase.INSIDE;
        s.pathTarget = null;
        s.nextPath = now;
        return true;
      }
      s.phase = Phase.VAULT;
      int missing = windows.missing(w.id);
      if (s.wideningMissing >= 0) {
        if (missing <= s.wideningMissing && !windows.allMissing(w.id)) {
          ReasonCode claim = windows.continueBreak(w.id, e.plan.id, port.eye(e));
          if (claim == ReasonCode.OK) {
            port.stop(e);
            return true;
          }
        } else {
          windows.cancelHostile(e.plan.id);
          s.wideningMissing = -1;
          s.exitProgressFeet = e.hostile.feet();
          s.exitBlockedSince = now;
        }
      }
      Vec3 feet = e.hostile.feet();
      Vec3 progress = s.exitProgressFeet == null ? null : feet.subtract(s.exitProgressFeet);
      if (progress == null || progress.x * progress.x + progress.z * progress.z >= .0625) {
        s.exitProgressFeet = feet;
        s.exitBlockedSince = now;
      } else if (now - s.exitBlockedSince >= 20 && !windows.allMissing(w.id)) {
        ReasonCode claim = windows.continueBreak(w.id, e.plan.id, port.eye(e));
        if (claim == ReasonCode.OK) {
          s.wideningMissing = missing;
          port.stop(e);
          return true;
        }
      }
      if (s.wideningMissing < 0) windows.cancelHostile(e.plan.id);
      port.exitWindow(e, w.landing, s.movement);
      return false;
    }
    ReasonCode claim = windows.claimBreak(w.id, e.plan.id, port.eye(e));
    if (claim == ReasonCode.OK) {
      s.phase = Phase.BREAK;
      port.stop(e);
      return true;
    } else {
      s.phase = Phase.APPROACH;
      path(e, s, w.approach, now);
    }
    return false;
  }

  private boolean skill(MobLifecycleService.Entry e, State s, PlayerSession target, long now) {
    MobSkill skill = e.plan.definition.skill;
    boolean damageTriggered = skill.triggerOnDamage && e.hostile.hp() < e.plan.attributes.health;
    if (!skill.active()) return false;
    if (s.skill == SkillPhase.COOLDOWN && now >= s.skillReady) s.skill = SkillPhase.READY;
    if (s.skill == SkillPhase.READY) {
      if (now <= e.plan.bornTick || !damageTriggered && !enemy.skillTarget(e, target)) return false;
      s.skill = SkillPhase.WINDUP;
      s.skillGeneration = Math.addExact(s.skillGeneration, 1);
      s.skillTarget = target == null ? null : target.id;
      s.emitted = 0;
      s.skillDue = Math.addExact(now, skill.windupTicks);
      port.stop(e);
      skillEvent(e, s, s.skill, now);
      return true;
    }
    if (s.skill == SkillPhase.COOLDOWN) return false;
    port.stop(e);
    PlayerSession locked = player(s.skillTarget);
    if (!damageTriggered && !enemy.skillTarget(e, locked)) {
      cancelSkill(e, s, now);
      return true;
    }
    if (now < s.skillDue) return true;
    s.skill = SkillPhase.EMITTING;
    boolean emitted =
        skill.explosion() ? enemy.explosion(e, locked, now) : enemy.launch(e, locked, now);
    if (!emitted) {
      cancelSkill(e, s, now);
      return true;
    }
    s.emitted++;
    skillEvent(e, s, SkillPhase.EMITTING, now);
    if (skill.explosion() || s.emitted >= skill.count) {
      s.skill = SkillPhase.COOLDOWN;
      s.skillReady = Math.addExact(now, skill.cooldownTicks);
      s.skillTarget = null;
    } else s.skillDue = Math.addExact(now, skill.intervalTicks);
    return true;
  }

  private void cancelSkill(MobLifecycleService.Entry e, State s, long now) {
    if (s.skill != SkillPhase.WINDUP && s.skill != SkillPhase.EMITTING) return;
    s.skill = SkillPhase.COOLDOWN;
    s.skillReady = Math.addExact(now, e.plan.definition.skill.cooldownTicks);
    s.skillTarget = null;
    skillEvent(e, s, s.skill, now);
  }

  private void stuck(MobLifecycleService.Entry e, State s, long now, boolean normalWait) {
    Vec3 feet = e.hostile.feet();
    double dx = feet.x - s.progressFeet.x, dz = feet.z - s.progressFeet.z;
    double distance = dx * dx + dz * dz;
    double progressReach = .25;
    if (e.plan.definition.spawn.stationary) {
      double dy = feet.y - s.progressFeet.y;
      distance += dy * dy;
    } else {
      // Local bouncing at a blocked stair does not advance the ground route.
      Bounds body = e.hostile.bounds();
      progressReach = Math.max(progressReach, 2 * (body.max.x - body.min.x));
    }
    if (distance >= progressReach * progressReach
        || e.progressDamageTick() > s.progressDamage) {
      s.progressFeet = e.hostile.feet();
      s.progressDamage = e.progressDamageTick();
      s.stuckSince = now;
      s.recoveryDue = -1;
      return;
    }
    if (normalWait) s.stuckSince++;
    if (s.recoveryDue >= 0) {
      if (now < s.recoveryDue) return;
      Vec3 preferred =
          e.exitedWindow() || e.window == null
              ? e.hostile.feet()
              : profile.spatial.windows.get(e.window).spawn;
      MobLifecycleService.Geometry recovered = port.recover(e, preferred);
      Checks.require(recovered != null, "No safe stuck-mob recovery");
      windows.cancelHostile(e.plan.id);
      cancelSkill(e, s, now);
      mobs.move(e.plan.id, recovered);
      s.phase = e.exitedWindow() ? Phase.INSIDE : Phase.APPROACH;
      s.progressFeet = recovered.feet;
      s.stuckSince = now;
      s.recoveryDue = -1;
      s.nextPath = now;
      return;
    }
    if (now - s.stuckSince < STUCK_TICKS) return;
    s.recoveries++;
    windows.cancelHostile(e.plan.id);
    cancelSkill(e, s, now);
    PlayerSession target = player(s.target);
    Vec3 destination =
        s.phase != Phase.INSIDE
            ? profile.spatial.windows.get(e.window).approach
            : target == null ? e.hostile.feet() : target.feet();
    port.navigate(e, destination, s.movement);
    s.nextPath = now + pathTicks;
    s.recoveryDue = now + REPATH_GRACE;
  }

  public void cancel(long id) {
    primary();
    State removed = states.remove(id);
    windows.cancelHostile(id);
    MobLifecycleService.Entry e = mobs.entry(id);
    if (removed != null && e != null) port.stop(e);
  }

  public void suspend() {
    primary();
    for (MobLifecycleService.Entry e : mobs.entries()) {
      port.stop(e);
      port.pin(e);
    }
  }

  public void terminate() {
    primary();
    closed = true;
    states.clear();
    windows.clearOwners();
  }

  private void skillEvent(MobLifecycleService.Entry e, State s, SkillPhase phase, long tick) {
    skillSequence = Math.addExact(skillSequence, 1);
    if (skillEvents.size() < 4096)
      skillEvents.add(new SkillEvent(e, s, skillSequence, tick, phase));
    else droppedSkillEvents = Math.addExact(droppedSkillEvents, 1);
    port.skill(e, phase, tick, s.emitted);
  }

  public List<SkillEvent> skillEvents() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(skillEvents));
  }

  public void acknowledgeSkills(List<SkillEvent> expected) {
    primary();
    Checks.require(expected.size() <= skillEvents.size(), "Unknown skill prefix");
    for (int i = 0; i < expected.size(); i++)
      Checks.require(expected.get(i) == skillEvents.get(i), "Changed skill prefix");
    skillEvents.subList(0, expected.size()).clear();
  }

  public long droppedSkillEvents() {
    primary();
    return droppedSkillEvents;
  }
}

package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** The sole monster-to-player pipeline: custom HP, finite simulated enemy shots and combat fire. */
public final class EnemyCombatService {
  public enum Kind {
    MELEE,
    PROJECTILE,
    BLAST,
    FIRE,
    POISON,
    MAGIC
  }

  public interface Port {
    boolean activeRound();

    boolean canTarget(PlayerSession player);

    Bounds playerBounds(PlayerSession player);

    Vec3 mobEye(MobLifecycleService.Entry source);

    double armor(PlayerSession player);

    void cancelRepair(UUID player);

    void knockback(PlayerSession player, Vec3 from, double horizontal, double vertical);

    /** Queue presentation only, never launch a vanilla damaging entity. */
    void projectile(Shot shot, Vec3 from, Vec3 to, boolean impact);

    default void beam(MobLifecycleService.Entry source, Vec3 from, Vec3 to) {}

    default boolean inBossHall(PlayerSession player) { return false; }
    default boolean outdoors(PlayerSession player) { return false; }

    default void bossAbility(MobLifecycleService.Entry source, String ability, Vec3 at) {}
  }

  public static final class DamageEvent {
    public final long sequence, tick, source;
    public final long deathGeneration;
    public final String family;
    public final Vec3 feet;
    public final UUID player;
    public final Kind kind;
    public final double rawHp, appliedHp, remainingHp;
    public final PlayerSession.LifeState life;

    DamageEvent(
        long sequence,
        long tick,
        long source,
        String family,
        PlayerSession player,
        Kind kind,
        double raw,
        double applied) {
      this.sequence = sequence;
      this.tick = tick;
      this.source = source;
      this.family = Objects.requireNonNull(family);
      deathGeneration = player.deathGeneration();
      feet = player.feet();
      this.player = player.id;
      this.kind = kind;
      rawHp = raw;
      appliedHp = applied;
      remainingHp = player.hp();
      life = player.life();
    }
  }

  public static final class Shot {
    public final long id, bornTick, source;
    public final UUID match;
    public final String family;
    public final double damage, blastRadius, gravity;
    public final int fireTicks,lifetimeTicks;
    public final int potion;
    public final MobSkill.Kind kind;
    public final MobAppearance.Material item;
    public final boolean linearBlast;
    private Vec3 position, velocity;

    Shot(
        long id,
        MobLifecycleService.Entry source,
        long tick,
        Vec3 position,
        Vec3 velocity,
        double damage, int potion) {
      this.id = id;
      bornTick = tick;
      this.source = source.plan.id;
      match = source.plan.match;
      family = source.plan.mob;
      this.position = position;
      this.velocity = velocity;
      this.damage = damage;
      this.potion=potion;
      MobSkill skill = source.plan.definition.skill;
      kind=skill.kind;item=skill.projectileItem;linearBlast=skill.linearBlast;
      blastRadius = skill.blastRadius;
      gravity = skill.gravity;
      fireTicks = skill.fireTicks;
      lifetimeTicks=0;
    }

    Shot(long id,MobLifecycleService.Entry source,long tick,Vec3 position,Vec3 velocity,
        PrisonWardenContent rule,double factor) {
      this.id=id;bornTick=tick;this.source=source.plan.id;match=source.plan.match;family=source.plan.mob;
      this.position=position;this.velocity=velocity;damage=rule.fireballDamage*factor;potion=0;
      kind=MobSkill.Kind.FIREBALL_BURST;item=null;linearBlast=false;
      blastRadius=rule.fireballRadius;gravity=rule.fireballGravity;fireTicks=rule.fireTicks;lifetimeTicks=rule.fireballLifetime;
    }

    /** Read-only frame copy; presentation and diagnostics never retain the live flight object. */
    private Shot(Shot shot) {
      id = shot.id;
      bornTick = shot.bornTick;
      source = shot.source;
      match = shot.match;
      family = shot.family;
      damage = shot.damage;
      blastRadius = shot.blastRadius;
      gravity = shot.gravity;
      fireTicks = shot.fireTicks;
      lifetimeTicks=shot.lifetimeTicks;
      potion=shot.potion;
      kind=shot.kind;item=shot.item;linearBlast=shot.linearBlast;
      position = shot.position;
      velocity = shot.velocity;
    }

    public Vec3 position() {
      return position;
    }

    public Vec3 velocity() {
      return velocity;
    }
  }

  public static final class Fire {
    public final String family;
    public final long source, generation, reviveEpoch;
    public final long endTick, nextPulse;

    Fire(Burning f) {
      source = f.source;
      family = f.family;
      generation = f.generation;
      reviveEpoch = f.reviveEpoch;
      endTick = f.end;
      nextPulse = f.next;
    }
  }

  public static final class FirePatch {
    public final BlockPos block;
    public final long source, expires;
    public final Vec3 position;
    public final boolean blockVisual;
    FirePatch(BlockPos block, Vec3 feet, boolean blockVisual, long source, long expires) {
      this.block = block;
      position = new Vec3(block.x + .5, feet.y + .08, block.z + .5);
      this.blockVisual = blockVisual;
      this.source = source;
      this.expires = expires;
    }
  }

  private static final class Burning {
    String family;
    long source, end, next;
    final long generation, reviveEpoch;

    Burning(long source, String family, PlayerSession player, long now, int duration) {
      this.source = source;
      this.family = Objects.requireNonNull(family);
      generation = player.deathGeneration();
      reviveEpoch = player.invulnerableUntil();
      end = Math.addExact(now, duration);
      next = Math.addExact(now, 20);
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final MobLifecycleService mobs;
  private final LifeStateMachine life;
  private final Port port;
  private final RayQuery rays;
  private final CollisionWorld world;
  private final DeterministicRandom spread;
  private final PrisonWardenAbilities wardens;
  private final int projectileLifetime;
  private final Map<Long, Shot> shots = new TreeMap<>();
  private final Map<BlockPos, FirePatch> firePatches = new TreeMap<>();
  private final Map<Long, BlockPos> trailLast = new TreeMap<>();
  private final Map<UUID, Burning> burning = new TreeMap<>(Comparator.comparing(UUID::toString));
  private final Map<UUID, Burning> poison = new HashMap<>(), weakness = new HashMap<>();
  private static final class Slowed {
    final long generation,reviveEpoch;
    final int amplifier;
    long end;
    Slowed(PlayerSession player,int amplifier,long end) {
      generation=player.deathGeneration();reviveEpoch=player.invulnerableUntil();
      this.amplifier=amplifier;this.end=end;
    }
  }
  private final Map<UUID,Slowed> slowed=new HashMap<>();
  private static final class WitherState {
    long due;
    int next;
    String casting;
    UUID target;
    WitherState(long due) { this.due=due; }
  }
  private final Map<Long, WitherState> withers = new TreeMap<>();
  private final Map<Long,Integer> heroThresholds = new TreeMap<>();
  public static final class CocoaMine {
    public final long id,created,expires;
    public final Vec3 feet;
    private final MobLifecycleService.Entry source;
    CocoaMine(long id,MobLifecycleService.Entry source,long now,int lifetime) {
      this.id=id;this.source=source;created=now;expires=now+lifetime;feet=source.hostile.feet();
    }
  }
  private final Map<BlockPos,CocoaMine> cocoa=new TreeMap<>();
  private final Map<Long,Long> clarenceDue=new TreeMap<>();
  private long cocoaSequence;
  private final List<DamageEvent> events = new ArrayList<>();
  private long sequence, eventSequence, lastTick = -1;
  private boolean closed;

  public EnemyCombatService(
      ProfileSnapshot profile,
      MobLifecycleService mobs,
      LifeStateMachine life,
      CollisionWorld world,
      Port port,
      DeterministicRandom spread) {
    this(profile,mobs,life,world,port,spread,DeterministicRandom.stream(spread.state(),"warden_patterns"));
  }

  public EnemyCombatService(ProfileSnapshot profile,MobLifecycleService mobs,LifeStateMachine life,
      CollisionWorld world,Port port,DeterministicRandom spread,DeterministicRandom wardenRandom) {
    this.profile = Objects.requireNonNull(profile);
    this.mobs = Objects.requireNonNull(mobs);
    this.life = Objects.requireNonNull(life);
    this.port = Objects.requireNonNull(port);
    this.spread = Objects.requireNonNull(spread);
    this.world = Objects.requireNonNull(world);
    rays = new RayQuery(world);
    projectileLifetime =
        profile
            .document("mob-combat-adopted")
            .getAsJsonObject("ranged")
            .get("projectile_lifetime_ticks")
            .getAsInt();
    wardens=profile.prisonWarden==null?null:new PrisonWardenAbilities(profile.prisonWarden,wardenRandom,new WardenPort());
  }

  private MobLifecycleService.Entry warden(PrisonWardenAbilities.Boss boss) {
    MobLifecycleService.Entry e=mobs.entry(boss.id);
    return e!=null && e.plan.match.equals(boss.match) && e.plan.bornTick==boss.born
        && e.plan.mob.equals("Warden")?e:null;
  }

  private final class WardenPort implements PrisonWardenAbilities.Port {
    public Collection<PrisonWardenAbilities.Boss> bosses() {
      List<PrisonWardenAbilities.Boss> result=new ArrayList<>();
      for(MobLifecycleService.Entry e:mobs.entries())if(e.plan.mob.equals("Warden") && e.removal()==null && e.hostile.alive())
        result.add(new PrisonWardenAbilities.Boss(e.plan.match,e.plan.id,e.plan.bornTick,e.plan.difficulty));
      return result;
    }
    public boolean canAct(PrisonWardenAbilities.Boss boss) {
      MobLifecycleService.Entry e=warden(boss);
      return source(e) && e.exitedWindow() && life.players().stream().anyMatch(EnemyCombatService.this::target);
    }
    public Vec3 feet(PrisonWardenAbilities.Boss boss) {return warden(boss).hostile.feet();}
    public void warning(PrisonWardenAbilities.Boss boss,PrisonWardenAbilities.Ability ability,Vec3 anchor,int pulse,long tick) {
      MobLifecycleService.Entry e=warden(boss);
      if(source(e))port.bossAbility(e,"warden/"+(pulse==0?"windup/":"warning/")+ability.name().toLowerCase(Locale.ROOT),anchor);
    }
    public void summon(PrisonWardenAbilities.Boss boss,UUID cast,Map<String,Integer> quotas,long tick) {
      MobLifecycleService.Entry e=warden(boss);
      if(source(e) && mobs.summonAbility(cast,boss.id,quotas,tick))port.bossAbility(e,"warden/summon",e.hostile.feet());
    }
    public void lightning(PrisonWardenAbilities.Boss boss,Vec3 anchor,long tick) {
      MobLifecycleService.Entry e=warden(boss);if(!source(e))return;
      PrisonWardenContent rule=profile.prisonWarden;
      for(PlayerSession player:new ArrayList<>(life.players()))if(target(player)
          && player.feet().distanceSquared(anchor)<=rule.lightningRadius*rule.lightningRadius
          && (!rule.lightningLos || rays.clear(anchor.add(new Vec3(0,.9,0)),center(port.playerBounds(player)))))
        hurt(boss.id,e.plan.mob,player,rule.lightningDamage*profile.damageFactor(boss.difficulty),
            rule.lightningBypassesArmor?Kind.MAGIC:Kind.BLAST,anchor,0,0,tick);
      port.bossAbility(e,"warden/lightning",anchor);
    }
    public void fireball(PrisonWardenAbilities.Boss boss,long tick) {
      MobLifecycleService.Entry e=warden(boss);if(!source(e))return;
      List<PlayerSession> targets=new ArrayList<>();for(PlayerSession p:life.players())if(target(p))targets.add(p);
      targets.sort(Comparator.comparingDouble((PlayerSession p)->p.feet().distanceSquared(e.hostile.feet())).thenComparing(p->p.id.toString()));
      if(targets.isEmpty())return;
      Vec3 origin=port.mobEye(e),direction=center(port.playerBounds(targets.get(0))).subtract(origin);
      if(direction.lengthSquared()<1e-12)direction=new Vec3(0,0,1);
      PrisonWardenContent rule=profile.prisonWarden;
      Shot shot=new Shot(++sequence,e,tick,origin,direction.normalize().scale(rule.fireballSpeed),rule,profile.damageFactor(boss.difficulty));
      shots.put(shot.id,shot);port.projectile(new Shot(shot),origin,origin,false);
    }
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Enemy combat off owner thread");
  }

  public boolean target(PlayerSession player) {
    primary();
    return player != null
        && life.players().contains(player)
        && player.connected()
        && !player.permanentlyLeft()
        && player.life() == PlayerSession.LifeState.ALIVE
        && port.canTarget(player);
  }

  private boolean source(MobLifecycleService.Entry e) {
    return !closed
        && port.activeRound()
        && e != null
        && mobs.entry(e.plan.id) == e
        && e.removal() == null
        && e.hostile.alive();
  }

  public boolean skillTarget(MobLifecycleService.Entry e, PlayerSession player) {
    primary();
    return source(e)
        && target(player)
        && (!e.plan.mob.equals("Wither") || profile.badBlood == null || port.inBossHall(player))
        && e.hostile.feet().distanceSquared(player.feet())
            <= e.plan.definition.skill.range * e.plan.definition.skill.range
        && rays.clear(port.mobEye(e), center(port.playerBounds(player)));
  }

  public boolean mobTarget(MobLifecycleService.Entry e,PlayerSession player) {
    return target(player) && (profile.badBlood==null || !e.plan.mob.equals("Wither") || port.inBossHall(player));
  }

  private static Vec3 center(Bounds bounds) {
    return bounds.min.add(bounds.max).scale(.5);
  }

  public Bounds playerBounds(PlayerSession player) {
    primary();
    return port.playerBounds(player);
  }

  public boolean meleeVisible(MobLifecycleService.Entry source, PlayerSession player) {
    primary();
    return target(player) && rays.clear(port.mobEye(source), center(port.playerBounds(player)));
  }

  public double melee(MobLifecycleService.Entry e, PlayerSession player, long now) {
    primary();
    Checks.nonnegative(now, "enemy attack tick");
    if (!source(e) || !e.plan.definition.meleeEnabled || !target(player)) return 0;
    Bounds box = port.playerBounds(player);
    double width = e.hostile.bounds().max.x - e.hostile.bounds().min.x;
    if (!CombatMath.meleeReach(width, box.max.x - box.min.x, e.hostile.feet(), player.feet())
        || !rays.clear(port.mobEye(e), center(box))) return 0;
    double applied =
        hurt(
            e.plan.id,
            e.plan.mob,
            player,
            e.plan.attributes.meleeDamage * (e.hostile.wet() ? e.plan.definition.rainDamage : 1),
            Kind.MELEE,
            e.hostile.feet(),
            e.plan.definition.knockbackHorizontal,
            e.plan.definition.knockbackVertical,
            now);
    if (applied > 0 && (e.plan.definition.skill.kind == MobSkill.Kind.MELEE_IGNITE
        || e.plan.mob.equals("Inferno")))
      ignite(e.plan.id, e.plan.mob, player, e.plan.definition.skill.fireTicks, now);
    MobDefinition.MeleeSlowness slow=e.plan.definition.meleeSlowness;
    if(applied>0 && target(player) && slow!=null && slow.probability>0
        && (slow.probability==1 || spread.nextDouble()<slow.probability)) {
      long end=Math.addExact(now,slow.duration);Slowed previous=slowed.get(player.id);
      if(debuffTicks(player.id,"slowness",now)>0 && previous.amplifier==slow.amplifier)
        previous.end=Math.max(previous.end,end);
      else if(debuffTicks(player.id,"slowness",now)==0 || previous.amplifier<slow.amplifier)
        slowed.put(player.id,new Slowed(player,slow.amplifier,end));
    }
    return applied;
  }

  public boolean launch(MobLifecycleService.Entry e, PlayerSession player, long now) {
    primary();
    Checks.nonnegative(now, "launch tick");
    if (!skillTarget(e, player)) return false;
    MobSkill skill = e.plan.definition.skill;
    if (skill.kind == MobSkill.Kind.HITSCAN) {
      if (skill.allTargets) {
        for (PlayerSession candidate : new ArrayList<>(life.players()))
          if (skillTarget(e, candidate)) fireBeam(e, candidate, now);
      } else fireBeam(e, player, now);
      return true;
    }
    if (!skill.projectile()) return false;
    Vec3 origin = port.mobEye(e), delta = center(port.playerBounds(player)).subtract(origin);
    if (delta.lengthSquared() < 1e-12) delta = new Vec3(0, 0, 1);
    Vec3 direction = delta.normalize();
    int potion=0;
    if (skill.kind==MobSkill.Kind.POTION) {
      potion=player.hp()>=8 && debuffTicks(player.id,"poison",now)==0 ? 32660
          : origin.distanceSquared(player.feet())<=9 && debuffTicks(player.id,"weakness",now)==0
              && spread.nextDouble()<.25 ? 32696 : 32732;
    }
    if (skill.kind==MobSkill.Kind.POTION || skill.kind==MobSkill.Kind.THROWN_ITEM && skill.gravity>0) {
      double horizontal=Math.hypot(delta.x,delta.z);
      double square=skill.speed*skill.speed;
      double discriminant=square*square-skill.gravity*(skill.gravity*horizontal*horizontal+2*delta.y*square);
      double angle=horizontal<1e-6?Math.PI/2 : discriminant>0
          ? Math.atan((square-Math.sqrt(discriminant))/(skill.gravity*horizontal)) : Math.PI/4;
      direction=new Vec3(delta.x/Math.max(horizontal,1e-6)*Math.cos(angle),Math.sin(angle),
          delta.z/Math.max(horizontal,1e-6)*Math.cos(angle));
    }
    if (skill.spreadDegrees > 0) {
      double yaw = Math.atan2(-direction.x, direction.z), pitch = Math.asin(-direction.y);
      yaw += Math.toRadians((spread.nextDouble() * 2 - 1) * skill.spreadDegrees);
      pitch += Math.toRadians((spread.nextDouble() * 2 - 1) * skill.spreadDegrees);
      direction =
          new Vec3(
              -Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }
    sequence = Math.addExact(sequence, 1);
    Shot shot =
        new Shot(
            sequence,
            e,
            now,
            origin,
            direction.scale(skill.speed),
            skill.damage * profile.damageFactor(e.plan.difficulty),potion);
    Math.addExact(now, projectileLifetime); // Prevalidate absolute expiry before inserting.
    shots.put(shot.id, shot);
    port.projectile(new Shot(shot), origin, origin, false);
    return true;
  }

  private void fireBeam(MobLifecycleService.Entry e, PlayerSession selected, long now) {
    MobSkill skill = e.plan.definition.skill;
    Vec3 from = port.mobEye(e), to = center(port.playerBounds(selected));
    Vec3 delta = to.subtract(from);
    Vec3 direction = delta.lengthSquared() < 1e-12 ? new Vec3(0, 0, 1) : delta.normalize();
    RayQuery.BlockHit wall = rays.firstBlock(from, direction, skill.range, b -> false);
    double stop = wall == null ? skill.range : wall.distance;
    PlayerSession hit = null;
    for (PlayerSession candidate : life.players()) if (target(candidate)
        && (!skill.allTargets || candidate == selected)) {
      double distance = port.playerBounds(candidate).ray(from, direction, skill.range);
      if (Double.isFinite(distance) && distance < stop - 1e-9) {
        stop = distance;
        hit = candidate;
      }
    }
    Vec3 contact = from.add(direction.scale(stop));
    if (hit != null) hurt(e.plan.id, e.plan.mob, hit,
        skill.damage * profile.damageFactor(e.plan.difficulty), Kind.PROJECTILE,
        contact, .25, .2, now);
    port.beam(e, from, contact);
  }

  public boolean nearbyTarget(MobLifecycleService.Entry e, double range) {
    primary();
    for (PlayerSession p : life.players())
      if (target(p) && e.hostile.feet().distanceSquared(p.feet()) <= range * range) return true;
    return false;
  }

  public boolean explosion(MobLifecycleService.Entry e, PlayerSession selected, long now) {
    primary();
    if (!source(e) || !e.plan.definition.skill.explosion()) return false;
    MobSkill skill = e.plan.definition.skill;
    boolean damageTriggered = skill.triggerOnDamage && e.hostile.hp() < e.plan.attributes.health;
    if (!damageTriggered && !skillTarget(e, selected)) return false;
    Vec3 center = e.hostile.feet(), los = port.mobEye(e);
    blast(
        e.plan.id,
        e.plan.mob,
        center,
        los,
        skill.blastRadius,
        skill.damage * profile.damageFactor(e.plan.difficulty),
        skill.fireTicks,
        null,
        now);
    if (skill.killSelf) mobs.remove(e.plan.id, MobLifecycleService.Removal.SELF_EXPLOSION, now);
    return true;
  }

  private void blast(
      long source,
      String family,
      Vec3 origin,
      Vec3 los,
      double radius,
      double damage,
      int fireTicks,
      UUID alreadyHit,
      long now) {
    blast(source,family,origin,los,radius,damage,fireTicks,alreadyHit,now,false);
  }
  private void blast(long source,String family,Vec3 origin,Vec3 los,double radius,double damage,int fireTicks,
      UUID alreadyHit,long now,boolean linear) {
    for (PlayerSession p : new ArrayList<>(life.players()))
      if (target(p)
          && !p.id.equals(alreadyHit)
          && (linear?port.playerBounds(p).distanceSquared(origin):p.feet().distanceSquared(origin)) <= radius * radius
          && rays.clear(los, center(port.playerBounds(p)))) {
        double factor=linear?Math.max(0,1-Math.sqrt(port.playerBounds(p).distanceSquared(origin))/radius):1;
        double applied = hurt(source, family, p, damage*factor, Kind.BLAST, origin, .25, .2, now);
        if (applied > 0) ignite(source, family, p, fireTicks, now);
      }
  }

  /** The lifecycle calls this once while the lethal HP commit is still owned. */
  public void combatDeath(MobLifecycleService.Entry e,long now) {
    primary();MobDefinition.DeathBlast rule=e.plan.definition.deathBlast;
    if(closed || !port.activeRound() || rule==null)return;
    Checks.require(mobs.entry(e.plan.id)==e && e.removal()==MobLifecycleService.Removal.COMBAT && !e.hostile.alive(),"Uncommitted death explosion");
    Vec3 at=e.hostile.feet();blast(e.plan.id,e.plan.mob,at,at.add(new Vec3(0,.9,0)),rule.radius,
        rule.damage*profile.damageFactor(e.plan.difficulty),0,null,now,rule.linear);
    port.bossAbility(e,"prison/death_explosion",at);
  }

  private double hurt(
      long source,
      String family,
      PlayerSession player,
      double raw,
      Kind kind,
      Vec3 origin,
      double horizontal,
      double vertical,
      long now) {
    if (closed || !target(player)) return 0;
    boolean magic=kind==Kind.FIRE || kind==Kind.POISON || kind==Kind.MAGIC;
    double applied = life.damage(player.id, raw, magic ? 0 : port.armor(player), now);
    if (applied > 0) {
      port.cancelRepair(player.id);
      mobs.progress(source, now);
      eventSequence = Math.addExact(eventSequence, 1);
      events.add(new DamageEvent(eventSequence, now, source, family, player, kind, raw, applied));
      if (player.life() == PlayerSession.LifeState.ALIVE && !magic)
        port.knockback(player, origin, horizontal, vertical);
      if (player.life() != PlayerSession.LifeState.ALIVE) burning.remove(player.id);
    }
    return applied;
  }

  private void ignite(long source, String family, PlayerSession player, int duration, long now) {
    if (duration <= 0 || !target(player) || now < player.invulnerableUntil()) return;
    Burning old = burning.get(player.id);
    if (old == null
        || old.generation != player.deathGeneration()
        || old.reviveEpoch != player.invulnerableUntil())
      burning.put(player.id, new Burning(source, family, player, now, duration));
    else {
      old.source = source;
      old.family = family;
      old.end = Math.max(old.end, Math.addExact(now, duration));
    }
  }

  public Fire fire(UUID player) {
    primary();
    Burning f = burning.get(player);
    return f == null ? null : new Fire(f);
  }

  public int damagingProjectiles() {
    primary();
    return shots.size()+cocoa.size();
  }

  public List<CocoaMine> cocoaMines() { return Collections.unmodifiableList(new ArrayList<>(cocoa.values())); }

  public int debuffTicks(UUID id,String kind,long now) {
    primary();
    if(kind.equals("slowness")) {
      Slowed slow=slowed.get(id);PlayerSession player=life.player(id);
      return slow!=null && target(player) && slow.generation==player.deathGeneration()
          && slow.reviveEpoch==player.invulnerableUntil()?(int)Math.max(0,slow.end-now):0;
    }
    Burning b=(kind.equals("poison")?poison:weakness).get(id);
    PlayerSession p=life.player(id);
    return b!=null && target(p) && b.generation==p.deathGeneration()
        && b.reviveEpoch==p.invulnerableUntil() ? (int)Math.max(0,b.end-now) : 0;
  }

  public int slownessAmplifier(UUID id,long now) {
    primary();return debuffTicks(id,"slowness",now)>0?slowed.get(id).amplifier:0;
  }

  public double weaknessPenalty(UUID id,long now) {
    return debuffTicks(id,"weakness",now)>0?.5:0;
  }

  public Map<String, Long> randomDiagnostics() {
    primary();
    return spread.diagnostics();
  }

  public List<Shot> projectiles() {
    primary();
    List<Shot> copies = new ArrayList<>();
    for (Shot shot : shots.values()) copies.add(new Shot(shot));
    return Collections.unmodifiableList(copies);
  }

  public void tick(long now, boolean activeRound) {
    primary();
    if (closed) return;
    Checks.require(now > lastTick, "Duplicate/backward enemy combat tick");
    lastTick = now;
    firePatches.values().removeIf(p -> now >= p.expires);
    trailLast.keySet().removeIf(id -> mobs.entry(id) == null);
    withers.keySet().removeIf(id -> mobs.entry(id) == null);
    if (activeRound && profile.badBlood != null) witherAbilities(now);
    if(wardens!=null)wardens.tick(now,activeRound);
    if (activeRound && profile.badBlood != null) heroLightning(now);
    cocoa.values().removeIf(m -> now>=m.expires);
    if (activeRound && profile.badBlood != null) specialEnemies(now);
    if (activeRound) {
      for (MobLifecycleService.Entry e : mobs.entries()) if (e.plan.mob.equals("Inferno")) {
        BlockPos block = BlockPos.floor(e.hostile.feet().add(new Vec3(0, .01, 0)));
        BlockPos previous = trailLast.put(e.plan.id, block);
        if (!block.equals(previous)
            && world.blockBoxes(block).stream().allMatch(b -> b.max.y <= e.hostile.feet().y + .001)
            && (!world.blockBoxes(block).isEmpty()
                || !world.blockBoxes(block.offset(0, -1, 0)).isEmpty()))
          firePatches.put(block, new FirePatch(block, e.hostile.feet(),
              world.blockBoxes(block).isEmpty(), e.plan.id, now + 100));
      }
      for (PlayerSession p : life.players()) if (target(p)) {
        Bounds body = port.playerBounds(p);
        for (FirePatch patch : firePatches.values()) {
          Bounds flame = new Bounds(new Vec3(patch.block.x, patch.block.y, patch.block.z),
              new Vec3(patch.block.x + 1, patch.block.y + 1, patch.block.z + 1));
          if (body.min.x < flame.max.x && body.max.x > flame.min.x
              && body.min.y < flame.max.y && body.max.y > flame.min.y
              && body.min.z < flame.max.z && body.max.z > flame.min.z) {
            ignite(patch.source, "Inferno", p, 40, now);
            break;
          }
        }
      }
    }
    if (activeRound) for (Shot shot : new ArrayList<>(shots.values())) fly(shot, now);
    else Checks.require(shots.isEmpty(), "Intermission still owns damaging enemy projectiles");
    for (UUID id : new ArrayList<>(burning.keySet())) {
      Burning fire = burning.get(id);
      PlayerSession player = null;
      for (PlayerSession p : life.players()) if (p.id.equals(id)) player = p;
      if (!target(player)
          || player.deathGeneration() != fire.generation
          || player.invulnerableUntil() != fire.reviveEpoch) {
        burning.remove(id);
        continue;
      }
      while (fire.next <= now && fire.next <= fire.end && target(player)) {
        fire.next = Math.addExact(fire.next, 20);
        hurt(fire.source, fire.family, player, 1, Kind.FIRE, player.feet(), 0, 0, now);
      }
      if (now >= fire.end || !target(player)) burning.remove(id);
    }
    for(UUID id:new ArrayList<>(poison.keySet())) {
      Burning b=poison.get(id);PlayerSession p=life.player(id);
      if(debuffTicks(id,"poison",now)==0){poison.remove(id);continue;}
      while(b.next<=now && b.next<=b.end && target(p)) {
        b.next+=25;
        hurt(b.source,b.family,p,Math.min(1,Math.max(0,p.hp()-1)),Kind.POISON,p.feet(),0,0,now);
      }
    }
    weakness.keySet().removeIf(id -> debuffTicks(id,"weakness",now)==0);
    slowed.keySet().removeIf(id -> debuffTicks(id,"slowness",now)==0);
  }

  public boolean livingWither() {
    primary();
    if (closed || profile.badBlood == null) return false;
    for (MobLifecycleService.Entry e : mobs.entries())
      if (e.plan.mob.equals("Wither") && e.hostile.alive()) return true;
    return false;
  }

  private void heroLightning(long now) {
    heroThresholds.keySet().removeIf(id -> mobs.entry(id)==null);
    for(MobLifecycleService.Entry e:mobs.entries()) if(e.plan.mob.equals("Herobrine") && source(e)) {
      int step=heroThresholds.getOrDefault(e.plan.id,0);
      while(step<2 && e.hostile.hp()/e.plan.attributes.health<=(step==0?.5:.25)) {
        step++;
        for(PlayerSession p:new ArrayList<>(life.players())) if(target(p)) {
          hurt(e.plan.id,e.plan.mob,p,profile.badBlood.heroLightning.get(e.plan.difficulty),
              Kind.BLAST,p.feet(),0,0,now);
          port.bossAbility(e,"lightning",p.feet());
        }
      }
      heroThresholds.put(e.plan.id,step);
    }
  }

  private void specialEnemies(long now) {
    BadBloodContent rule=profile.badBlood;
    clarenceDue.keySet().removeIf(id -> mobs.entry(id)==null);
    for(MobLifecycleService.Entry e:mobs.entries()) {
      if(e.plan.mob.equals("Ellie") && e.exitedWindow()) {
        BlockPos block=BlockPos.floor(e.hostile.feet());
        BlockPos previous=trailLast.put(e.plan.id,block);
        if(!block.equals(previous))cocoa.put(block,new CocoaMine(++cocoaSequence,e,now,rule.cocoaLifetime));
      }
      if(e.plan.mob.equals("Clarence") && source(e)
          && now>=clarenceDue.getOrDefault(e.plan.id,e.plan.bornTick+rule.clarenceInterval)) {
        clarenceDue.put(e.plan.id,now+rule.clarenceInterval);
        for(PlayerSession p:new ArrayList<>(life.players()))if(target(p) && port.outdoors(p)) {
          hurt(e.plan.id,e.plan.mob,p,rule.clarenceDamage,Kind.MAGIC,p.feet(),0,0,now);
          port.bossAbility(e,"lightning",p.feet());
        }
      }
    }
    for(CocoaMine mine:new ArrayList<>(cocoa.values()))if(now>=mine.created+rule.cocoaArming) {
      boolean triggered=false;
      for(PlayerSession p:life.players())if(target(p)
          && p.feet().distanceSquared(mine.feet)<=rule.cocoaRadius*rule.cocoaRadius) { triggered=true;break; }
      if(triggered) {
        cocoa.remove(BlockPos.floor(mine.feet));
        blast(mine.source.plan.id,"Ellie",mine.feet,mine.feet.add(new Vec3(0,.3,0)),
            rule.cocoaRadius,rule.cocoaDamage*profile.damageFactor(mine.source.plan.difficulty),0,null,now);
        port.bossAbility(mine.source,"cocoa",mine.feet);
      }
    }
  }

  private void witherAbilities(long now) {
    BadBloodContent.Wither rule=profile.badBlood.wither;
    String[] cycle={"lightning","earthquake","inferno"};
    for (MobLifecycleService.Entry e : mobs.entries()) if (e.plan.mob.equals("Wither") && source(e)) {
      WitherState state=withers.computeIfAbsent(e.plan.id,
          id -> new WitherState(e.plan.bornTick+rule.firstTicks));
      if (now<state.due) continue;
      List<PlayerSession> candidates=new ArrayList<>();
      for (PlayerSession p : life.players()) if (target(p) && port.inBossHall(p)) candidates.add(p);
      candidates.sort(Comparator.comparing(p -> p.id.toString()));
      if (state.casting==null) {
        if (candidates.isEmpty()) continue;
        PlayerSession selected=candidates.get(spread.nextInt(candidates.size()));
        state.target=selected.id;
        state.casting=cycle[state.next++%cycle.length];
        state.due=now+rule.windupTicks;
        port.bossAbility(e,"windup/"+state.casting,selected.feet());
        continue;
      }
      String ability=state.casting;
      state.casting=null;
      state.due=now+rule.cooldownTicks;
      PlayerSession selected=null;
      for (PlayerSession p : candidates) if (p.id.equals(state.target)) selected=p;
      double factor=profile.damageFactor(e.plan.difficulty);
      if (ability.equals("inferno")) {
        for (PlayerSession p : new ArrayList<>(life.players())) if (target(p)) {
          double applied=hurt(e.plan.id,e.plan.mob,p,rule.infernoHp*factor,Kind.FIRE,
              e.hostile.feet(),0,0,now);
          if (applied>0) ignite(e.plan.id,e.plan.mob,p,rule.infernoTicks,now);
          port.bossAbility(e,ability,p.feet());
        }
      } else if (selected!=null) {
        if (ability.equals("lightning"))
          hurt(e.plan.id,e.plan.mob,selected,rule.lightningHp*factor,Kind.BLAST,
              selected.feet(),0,0,now);
        else if (now>=selected.invulnerableUntil()) {
          life.cancelRescue(selected.id,"rescue.cancelled");
          port.cancelRepair(selected.id);
          port.knockback(selected,selected.feet(),0,
              rule.quakeMin+spread.nextDouble()*(rule.quakeMax-rule.quakeMin));
        }
        port.bossAbility(e,ability,selected.feet());
      }
    }
  }

  private void fly(Shot shot, long now) {
    if (now >= shot.bornTick + (shot.lifetimeTicks>0?shot.lifetimeTicks:projectileLifetime)) {
      shots.remove(shot.id);
      return;
    }
    double length = Math.sqrt(shot.velocity.lengthSquared());
    if (length < 1e-12) {
      shot.velocity = shot.velocity.add(new Vec3(0, -shot.gravity, 0));
      return;
    }
    Vec3 direction = shot.velocity.scale(1 / length);
    RayQuery.BlockHit wall = rays.sweepBlock(shot.position, direction, length, .15, p -> false);
    double stop = wall == null ? Double.POSITIVE_INFINITY : wall.distance;
    PlayerSession hit = null;
    List<PlayerSession> candidates = new ArrayList<>(life.players());
    candidates.sort(Comparator.comparing(p -> p.id.toString()));
    for (PlayerSession p : candidates)
      if (target(p)) {
        double distance =
            SphereSweep.first(shot.position, direction, length, .15, port.playerBounds(p));
        if (distance < stop - 1e-9) {
          stop = distance;
          hit = p;
        }
      }
    if (Double.isFinite(stop)) {
      Vec3 point = shot.position.add(direction.scale(stop));
      shot.position = point;
      shots.remove(shot.id); // Never collide or award damage twice after any callback.
      if (shot.potion!=0) {
        for(PlayerSession p:new ArrayList<>(life.players())) if(target(p)
            && p.feet().distanceSquared(point)<16
            && rays.clear(point.subtract(direction.scale(1e-4)),center(port.playerBounds(p)))) {
          if(shot.potion==32732)hurt(shot.source,shot.family,p,shot.damage,Kind.MAGIC,point,0,0,now);
          else if(now>=p.invulnerableUntil()) {
            Burning b=new Burning(shot.source,shot.family,p,now,shot.potion==32660?200:300);
            if(shot.potion==32660){b.next=now+25;poison.put(p.id,b);}else weakness.put(p.id,b);
          }
        }
      } else if (hit != null && !(shot.kind==MobSkill.Kind.THROWN_ITEM && shot.blastRadius>0)) {
        double applied =
            hurt(shot.source, shot.family, hit, shot.damage, Kind.PROJECTILE, point, .25, .2, now);
        if (applied > 0) ignite(shot.source, shot.family, hit, shot.fireTicks, now);
      }
      if (shot.potion==0 && shot.blastRadius > 0)
        blast(
            shot.source,
            shot.family,
            point,
            point.subtract(direction.scale(1e-4)),
            shot.blastRadius,
            shot.damage,
            shot.fireTicks,
            hit == null || shot.kind==MobSkill.Kind.THROWN_ITEM ? null : hit.id,
            now,shot.linearBlast);
      port.projectile(new Shot(shot), point, point, true);
    } else {
      Vec3 from = shot.position;
      shot.position = from.add(shot.velocity);
      shot.velocity = shot.velocity.add(new Vec3(0, -shot.gravity, 0));
      port.projectile(new Shot(shot), from, shot.position, false);
    }
  }

  public List<DamageEvent> drainEvents() {
    primary();
    List<DamageEvent> result = new ArrayList<>(events);
    events.clear();
    return Collections.unmodifiableList(result);
  }

  public void terminate() {
    primary();
    closed = true;
    clearRound();
  }

  public void clearRound() {
    primary();
    shots.clear();
    burning.clear();
    poison.clear();weakness.clear();slowed.clear();
    firePatches.clear();
    trailLast.clear();
    withers.clear();
    if(wardens!=null)wardens.clear();
    heroThresholds.clear();
    cocoa.clear();clarenceDue.clear();
  }

  public List<FirePatch> firePatches() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(firePatches.values()));
  }
}

package io.github.tirededmaxer.zombies.match;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.PowerupController;
import io.github.tirededmaxer.zombies.mob.MobAiService;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponCombatService;
import io.github.tirededmaxer.zombies.world.WindowService;
import io.github.tirededmaxer.zombies.world.BadBloodEvents;
import io.github.tirededmaxer.zombies.world.PrisonBoiler;
import io.github.tirededmaxer.zombies.world.PrisonEscape;
import java.util.*;
import java.util.function.Predicate;

/**
 * Real domain assembly for the arena's weapon/lifecycle phases. Remaining services and native ports
 * are mandatory, not successful placeholders; this alone never opens a playable room.
 */
public final class ArenaCombatServices implements ArenaEventLoop.Services {
  public interface WeaponEffectPublisher {
    boolean boundTo(ArenaCombatServices combat);

    void publish(List<WeaponCombatService.EffectEvent> events, ArenaClock clock);
  }

  public interface MobEffectPublisher {
    boolean boundTo(ArenaCombatServices combat);

    void publish(
        List<MobLifecycleService.Event> mobs,
        List<HitEvent> hits,
        List<MobAiService.SkillEvent> skills,
        ArenaClock clock);
  }

  public interface Port extends MobAiService.Port {
    MobLifecycleService.Location primaryLocation(
        MobLifecycleService.Plan plan, DeterministicRandom windows);

    MobLifecycleService.Location childLocation(MobLifecycleService.Plan plan, Vec3 preferred);

    default MobLifecycleService.Location encounterLocation(MobLifecycleService.Plan plan, Vec3 preferred) {
      return childLocation(plan, preferred);
    }
    default MobLifecycleService.Location windowEncounterLocation(MobLifecycleService.Plan plan,String window) {
      throw new UnsupportedOperationException("Window encounter placement not installed");
    }

    MobLifecycleService.Geometry spawn(
        MobLifecycleService.Plan plan, MobLifecycleService.Location at) throws Exception;

    void remove(long id, MobLifecycleService.Removal reason);

    void cancelMobActions(long id);

    void cancelRepair(UUID actor);

    WeaponCombatService.Aim aim(UUID actor);

    ReasonCode actorGuard(UUID actor, boolean attack);

    default boolean meleeSwing(UUID actor) { return true; }

    Predicate<BlockPos> ignoredBoards(Vec3 origin);

    boolean doubleGold();

    boolean instaKill();

    default boolean canDamage(WeaponCombatService.Shot shot, Hostile target) { return true; }

    void impulse(Hostile target, Vec3 cappedDelta);

    void meleeKnockback(UUID actor, Hostile target, Vec3 origin, Vec3 forward);

    void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind);

    /** Consumers dedupe by match+sequence; throw leaves these records queued for retry. */
    void publish(
        List<MobLifecycleService.Event> mobs,
        List<HitEvent> hits,
        List<EnemyCombatService.DamageEvent> damage);

    boolean canTarget(PlayerSession player);

    Bounds playerBounds(PlayerSession player);

    double armor(PlayerSession player);

    void knockback(PlayerSession player, Vec3 origin, double horizontal, double vertical);

    void enemyProjectile(EnemyCombatService.Shot shot, Vec3 from, Vec3 to, boolean impact);

    default void enemyBeam(MobLifecycleService.Entry source, Vec3 from, Vec3 to) {}

    default boolean inBossHall(PlayerSession player) { return false; }
    default boolean outdoors(PlayerSession player) { return false; }

    default void bossAbility(MobLifecycleService.Entry source, String ability, Vec3 at) {}
  }

  public static final class HitEvent {
    public final long sequence, tick, target;
    public final long connection;
    public final UUID owner;
    public final double appliedHp, remainingHp;
    public final long gold;
    public final boolean killed, periodic, critical, ranged;
    public final String damageKind;
    public final String mob;
    public final Vec3 point;

    HitEvent(
        long sequence,
        long tick,
        long connection,
        UUID owner,
        Hostile target,
        DamageService.Result result,
        Vec3 point,
        boolean periodic,
        String damageKind) {
      this.sequence = sequence;
      this.tick = tick;
      this.connection = connection;
      this.owner = owner;
      this.target = target.id;
      mob = target.definition.name;
      appliedHp = result.appliedHp;
      remainingHp = target.hp();
      gold = result.gold;
      critical = result.critical;
      ranged = result.ranged;
      killed = result.killed;
      this.point = point;
      this.periodic = periodic;
      this.damageKind = damageKind;
    }
  }

  private final UUID match;
  private final LifeStateMachine life;
  private final ArenaEventLoop.Services remaining;
  private final Port port;
  private final MobLifecycleService mobs;
  private final WeaponCombatService weapons;
  private final EnemyCombatService enemy;
  private final MobAiService ai;
  private final WindowService windows;
  private final List<EnemyCombatService.DamageEvent> pendingDamageEvents = new ArrayList<>();
  private final List<MobLifecycleService.Event> pendingMobEvents = new ArrayList<>();
  private final List<HitEvent> pendingHitEvents = new ArrayList<>();
  private ArenaEventLoop loop;
  private PowerupController powerups;
  private WeaponEffectPublisher weaponEffects;
  private MobEffectPublisher mobEffects;
  private BadBloodEvents mapEvents;
  private PrisonBoiler prisonBoiler;
  private PrisonEscape prisonEscape;
  private final List<MobLifecycleService.Event> pendingMobVisuals = new ArrayList<>();
  private final List<HitEvent> pendingHitVisuals = new ArrayList<>();
  private long droppedMobVisuals;
  private long hitSequence;

  public ArenaCombatServices(
      UUID match,
      ProfileSnapshot profile,
      long seed,
      LifeStateMachine life,
      CollisionWorld world,
      WindowService windows,
      Port port,
      ArenaEventLoop.Services remaining) {
    this.match = Objects.requireNonNull(match);
    this.life = Objects.requireNonNull(life);
    this.port = Objects.requireNonNull(port);
    this.remaining = Objects.requireNonNull(remaining);
    this.windows = Objects.requireNonNull(windows);
    mobs =
        new MobLifecycleService(
            match,
            profile,
            new MobLifecycleService.Port() {
              @Override
              public MobLifecycleService.Location primaryLocation(
                  MobLifecycleService.Plan p, DeterministicRandom random) {
                if (mapEvents != null) mapEvents.beforeSpawn(p.mob, p.round);
                return port.primaryLocation(p, random);
              }

              @Override
              public MobLifecycleService.Location childLocation(
                  MobLifecycleService.Plan p, Vec3 preferred) {
                return port.childLocation(p, preferred);
              }

              @Override
              public MobLifecycleService.Location encounterLocation(MobLifecycleService.Plan p, Vec3 preferred) {
                return port.encounterLocation(p, preferred);
              }
              @Override
              public MobLifecycleService.Location windowEncounterLocation(MobLifecycleService.Plan p,String window) {
                return port.windowEncounterLocation(p,window);
              }

              @Override
              public MobLifecycleService.Geometry spawn(
                  MobLifecycleService.Plan p, MobLifecycleService.Location at) throws Exception {
                return port.spawn(p, at);
              }

              @Override
              public void remove(long id, MobLifecycleService.Removal reason) {
                port.remove(id, reason);
              }

              @Override
              public void cancelActions(long id) {
                port.cancelMobActions(id);
                if (ai != null) ai.cancel(id);
                windows.cancelHostile(id);
                if (weapons != null) weapons.statuses().remove(id);
              }

              @Override
              public void primaryRemoved(long id) {
                arena().scheduler().remove(id);
              }
              @Override
              public void onCombatDeath(MobLifecycleService.Entry entry,long tick) {
                if(enemy!=null)enemy.combatDeath(entry,tick);
              }
            },
            DeterministicRandom.stream(seed, "spawn_window"));
    weapons =
        new WeaponCombatService(
            match,
            profile,
            world,
            new WeaponCombatService.Port() {
              @Override
              public ReasonCode guard(UUID actor, long connection, boolean attack) {
                ArenaEventLoop arena = arena();
                if (!arena.currentConnection(actor, connection)) return ReasonCode.STALE_SESSION;
                MatchStateMachine.State state = arena.flow().state();
                if (state != MatchStateMachine.State.ROUND_ACTIVE
                    && state != MatchStateMachine.State.INTERMISSION)
                  return ReasonCode.WRONG_STATE;
                PlayerSession p = roster(actor);
                if (p == null
                    || !p.connected()
                    || p.permanentlyLeft()
                    || p.life() != PlayerSession.LifeState.ALIVE) return ReasonCode.NOT_ALIVE;
                return port.actorGuard(actor, attack);
              }

              @Override
              public PlayerSession roster(UUID actor) {
                for (PlayerSession p : life.players()) if (p.id.equals(actor)) return p;
                return null;
              }

              @Override
              public WeaponCombatService.Aim aim(UUID actor) {
                return port.aim(actor);
              }

              @Override
              public boolean meleeSwing(UUID actor) { return port.meleeSwing(actor); }

              @Override
              public Map<Long, Hostile> hostiles() {
                return mobs.hostiles();
              }

              @Override
              public Predicate<BlockPos> ignoredBoards(Vec3 origin) {
                return port.ignoredBoards(origin);
              }

              @Override
              public void cancelConflicts(UUID actor) {
                life.cancelRescue(actor, "rescue.cancelled");
                windows.cancelPlayer(actor);
                port.cancelRepair(actor);
              }

              @Override
              public boolean doubleGold() {
                return ArenaCombatServices.this.doubleGold();
              }

              @Override
              public boolean instaKill() {
                return ArenaCombatServices.this.instaKill();
              }

              @Override
              public boolean canDamage(WeaponCombatService.Shot shot, Hostile target) {
                return port.canDamage(shot, target);
              }

              public double weaknessPenalty(UUID player,long tick) {
                return enemy.weaknessPenalty(player,tick);
              }

              @Override
              public void hit(
                  WeaponCombatService.Shot shot,
                  Hostile target,
                  DamageService.Result result,
                  Vec3 point) {
                if (shot.weapon.melee() && !shot.weapon.id.equals("the_puncher")
                    && result.appliedHp > 0)
                  port.meleeKnockback(shot.owner, target, shot.feet, shot.aim.direction);
                committed(
                    shot.owner, target, result, point, false, arena().clock().simulationTick());
              }

              @Override
              public void periodicHit(
                  UUID actor,
                  Hostile target,
                  DamageService.Result result,
                  StatusService.Kind kind,
                  long tick) {
                committed(actor, target, result, target.feet(), true, tick);
              }

              @Override
              public void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind) {
                port.trace(shot, from, to, kind);
              }

              @Override
              public void impulse(Hostile h, Vec3 delta) {
                port.impulse(h, delta);
              }
            },
            DeterministicRandom.stream(seed, "combat_spread"));
    enemy =
        new EnemyCombatService(
            profile,
            mobs,
            life,
            world,
            new EnemyCombatService.Port() {
              public boolean activeRound() {
                MatchStateMachine.State state=arena().flow().state();
                return state==MatchStateMachine.State.ROUND_ACTIVE
                    || state==MatchStateMachine.State.INTERMISSION && arena().escaping();
              }

              public boolean canTarget(PlayerSession player) {
                return port.canTarget(player);
              }

              public Bounds playerBounds(PlayerSession player) {
                return port.playerBounds(player);
              }

              public Vec3 mobEye(MobLifecycleService.Entry source) {
                return port.eye(source);
              }

              public double armor(PlayerSession player) {
                return port.armor(player);
              }

              public void cancelRepair(UUID player) {
                windows.cancelPlayer(player);
                port.cancelRepair(player);
              }

              public void knockback(
                  PlayerSession player, Vec3 from, double horizontal, double vertical) {
                port.knockback(player, from, horizontal, vertical);
              }

              public void projectile(
                  EnemyCombatService.Shot shot, Vec3 from, Vec3 to, boolean impact) {
                port.enemyProjectile(shot, from, to, impact);
              }

              public void beam(MobLifecycleService.Entry source, Vec3 from, Vec3 to) {
                port.enemyBeam(source, from, to);
              }

              public boolean inBossHall(PlayerSession player) { return port.inBossHall(player); }
              public boolean outdoors(PlayerSession player) { return port.outdoors(player); }

              public void bossAbility(MobLifecycleService.Entry source, String ability, Vec3 at) {
                port.bossAbility(source, ability, at);
              }
            },
            DeterministicRandom.stream(seed, "enemy_spread"),
            DeterministicRandom.stream(seed, "warden_patterns"));
    ai = new MobAiService(profile, life, mobs, weapons.statuses(), enemy, windows, port);
  }

  public void attach(ArenaEventLoop loop) {
    Checks.require(
        this.loop == null
            && loop.matchId().equals(match)
            && loop.life() == life
            && loop.usesServices(this),
        "Combat assembly requires its original arena/life");
    this.loop = loop;
  }

  private ArenaEventLoop arena() {
    return Objects.requireNonNull(loop, "Combat assembly not attached");
  }

  public MobLifecycleService mobs() {
    return mobs;
  }

  public boolean boundTo(ArenaEventLoop loop) {
    return this.loop == loop;
  }

  /** Full economy graph owns buffs. Isolated combat graphs retain their mandatory Effects port. */
  public void bindPowerups(PowerupController controller) {
    Checks.require(
        powerups == null && controller.boundTo(arena()), "Foreign/repeated combat buffs");
    powerups = controller;
  }

  private boolean doubleGold() {
    return powerups == null
        ? port.doubleGold()
        : powerups.doubleGold(arena().clock().simulationTick());
  }

  private boolean instaKill() {
    return powerups == null
        ? port.instaKill()
        : powerups.instaKill(arena().clock().simulationTick());
  }

  public boolean usesRemaining(ArenaEventLoop.Services services) {
    return remaining == services;
  }

  public EnemyCombatService enemy() {
    return enemy;
  }

  public MobAiService ai() {
    return ai;
  }

  public WindowService windows() {
    return windows;
  }

  public void attachMapEvents(BadBloodEvents events) {
    Checks.require(mapEvents == null && arena().profile().badBlood != null,
        "Foreign/duplicate map event binding");
    mapEvents = Objects.requireNonNull(events);
  }

  public void attachPrisonBoiler(PrisonBoiler boiler) {
    Checks.require(prisonBoiler==null && arena().profile().id.equals("prison_v1")
        && boiler.boundTo(match,arena().profile(),life),"Foreign/duplicate Prison boiler binding");
    prisonBoiler=boiler;
  }

  public void attachPrisonEscape(PrisonEscape escape) {
    Checks.require(prisonEscape==null && escape.boundTo(match,arena().profile(),life),"Foreign/duplicate Prison escape binding");
    arena().attachPrisonEscape(escape);prisonEscape=escape;
  }

  public WeaponCombatService weapons() {
    return weapons;
  }

  /** Install the real committed-effect consumer before exposing a room as READY. */
  public void attachWeaponEffects(WeaponEffectPublisher publisher) {
    Checks.require(
        arena().phase() == ArenaEventLoop.Phase.SERVICE
            && weaponEffects == null
            && publisher != null
            && publisher.boundTo(this),
        "Foreign/duplicate weapon effect binding");
    weaponEffects = publisher;
  }

  public boolean weaponEffectsInstalled() {
    return weaponEffects != null;
  }

  public void attachMobEffects(MobEffectPublisher publisher) {
    Checks.require(
        arena().phase() == ArenaEventLoop.Phase.SERVICE
            && mobEffects == null
            && publisher != null
            && publisher.boundTo(this),
        "Foreign/duplicate mob effect binding");
    mobEffects = publisher;
    for (MobLifecycleService.Event e : pendingMobEvents) queueMobVisual(e);
    for (HitEvent e : pendingHitEvents) queueHitVisual(e);
  }

  public boolean mobEffectsInstalled() {
    return mobEffects != null;
  }

  /** Reject foreign or reconstructed presentation records before any packet is offered. */
  public void requireMobEffectPrefix(
      List<MobLifecycleService.Event> mobs,
      List<HitEvent> hits,
      List<MobAiService.SkillEvent> skills) {
    Checks.require(arena().phase() == ArenaEventLoop.Phase.P10, "Mob effects outside P10");
    requirePrefix(mobs, pendingMobVisuals);
    requirePrefix(hits, pendingHitVisuals);
    requirePrefix(skills, ai.skillEvents());
  }

  private static <T> void requirePrefix(List<T> expected, List<T> actual) {
    Checks.require(expected.size() <= actual.size(), "Unknown mob effect prefix");
    for (int i = 0; i < expected.size(); i++)
      Checks.require(expected.get(i) == actual.get(i), "Changed mob effect prefix");
  }

  public long droppedMobVisuals() {
    return droppedMobVisuals;
  }

  private void queueMobVisual(MobLifecycleService.Event e) {
    if (pendingMobVisuals.size() < 4096) pendingMobVisuals.add(e);
    else droppedMobVisuals = Math.addExact(droppedMobVisuals, 1);
  }

  private void queueHitVisual(HitEvent e) {
    if (pendingHitVisuals.size() < 4096) pendingHitVisuals.add(e);
    else droppedMobVisuals = Math.addExact(droppedMobVisuals, 1);
  }

  private void committed(
      UUID owner,
      Hostile target,
      DamageService.Result result,
      Vec3 point,
      boolean periodic,
      long tick) {
    committed(owner, target, result, point, periodic, tick, periodic ? "PERIODIC" : "WEAPON");
  }

  private void committed(
      UUID owner,
      Hostile target,
      DamageService.Result result,
      Vec3 point,
      boolean periodic,
      long tick,
      String damageKind) {
    if (result.appliedHp > 0) mobs.progress(target.id, tick);
    if (result.killed) mobs.combatDeath(target.id, owner, tick);
    hitSequence = Math.addExact(hitSequence, 1);
    HitEvent event =
        new HitEvent(
            hitSequence,
            tick,
            arena().connectionGeneration(owner),
            owner,
            target,
            result,
            point,
            periodic,
            damageKind);
    pendingHitEvents.add(event);
    if (mobEffects != null) queueHitVisual(event);
  }

  /** Typed P5 entry; callers queue intents, they cannot call this from a packet thread. */
  public WeaponCombatService.Result fire(UUID request, UUID actor, long connection, UUID instance) {
    Checks.require(arena().phase() == ArenaEventLoop.Phase.P5, "Attack outside P5");
    return weapons.fire(request, actor, connection, instance, arena().clock().simulationTick());
  }

  public WeaponCombatService.Result reload(
      UUID request, UUID actor, long connection, UUID instance) {
    Checks.require(arena().phase() == ArenaEventLoop.Phase.P5, "Reload outside P5");
    return weapons.requestReload(
        request, actor, connection, instance, arena().clock().simulationTick());
  }

  /** P6 lethal spell through the same HP, death/child reservation, quota and event pipeline. */
  public boolean spell(UUID owner, long target) {
    Checks.require(
        arena().phase() == ArenaEventLoop.Phase.P6
            && arena().flow().state() == MatchStateMachine.State.ROUND_ACTIVE,
        "Spell outside active P6");
    Hostile hostile = mobs.hostiles().get(target);
    if (hostile == null || !hostile.alive()) return false;
    DamageService.Result result = weapons.spell(owner, hostile);
    committed(
        owner, hostile, result, hostile.feet(), false, arena().clock().simulationTick(), "SPELL");
    return result.killed;
  }

  /** Source skill/turret adapters share the authoritative HP/death/quota/event pipeline. */
  public double prisonAbility(UUID owner,long target,double raw,String kind) {
    Checks.require(arena().profile().id.equals("prison_v1")&&arena().phase()==ArenaEventLoop.Phase.P6
        && (arena().flow().state()==MatchStateMachine.State.ROUND_ACTIVE||arena().escaping())
        && (kind.equals("TURRET")||kind.equals("LIGHTNING")),"Prison ability outside active P6");
    Hostile hostile=mobs.hostiles().get(target);if(hostile==null||!hostile.alive())return 0;
    DamageService.Result result=weapons.ability(owner,hostile,raw);
    committed(owner,hostile,result,hostile.feet(),false,arena().clock().simulationTick(),kind);return result.appliedHp;
  }

  @Override
  public void serviceTick(long tick) {
    remaining.serviceTick(tick);
    if (arena().adminPaused() || arena().flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE) ai.suspend();
  }

  @Override
  public boolean resourcesReady() {
    return remaining.resourcesReady();
  }

  @Override
  public void capturePlayers() {
    remaining.capturePlayers();
  }

  @Override
  public Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> players, int round) {
    return remaining.safeSpawnPositions(players, round);
  }

  @Override
  public void roundStarted(int round, boolean first, long tick) {
    mobs.startRound(arena().flow().difficulty(), round);
    windows.nextRound();
    remaining.roundStarted(round, first, tick);
  }

  @Override
  public void roundCleared(int round, boolean terminal, long tick) {
    remaining.roundCleared(round, terminal, tick);
  }

  @Override
  public void roundSkipped(int nextRound, long tick) {
    weapons.clearRound();
    enemy.clearRound();
    mobs.clearRound(tick);
    windows.clearOwners();
    remaining.roundSkipped(nextRound, tick);
  }

  @Override
  public RoundScheduler.Spawner spawner() {
    return token -> mobs.spawnPrimary(token, arena().clock().simulationTick());
  }

  @Override
  public void expireNonPeriodic(long tick) {
    weapons.statuses().expireNonperiodic(tick);
    remaining.expireNonPeriodic(tick);
  }

  @Override
  public void combat(long tick, boolean active) {
    if (active) {
      mobs.currentWave(Math.max(1, arena().scheduler().dispatched()));
      ai.tick(tick);
      remaining.combat(tick, true);
      mobs.periodic(tick, id -> {
        MobLifecycleService.Entry e = mobs.entry(id);
        return !weapons.statuses().stunned(id)
            && (e.plan.definition.skill.kind != MobSkill.Kind.ARROW || enemy.nearbyTarget(e, 4));
      });
    } else remaining.combat(tick, false);
    enemy.tick(tick, active);
    weapons.tick(tick, active);
  }

  @Override
  public void repair(long tick) {
    Map<UUID, PlayerSession> roster = new LinkedHashMap<>();
    for (PlayerSession p : life.players()) roster.put(p.id, p);
    windows.repairs(tick, mobs.hostiles(), roster, doubleGold());
    remaining.repair(tick);
  }

  @Override
  public void world(long tick, boolean active) {
    if(prisonBoiler!=null)prisonBoiler.tick(tick,!arena().adminPaused());
    if(prisonEscape!=null)prisonEscape.tick(tick,!arena().adminPaused());
    if (!arena().adminPaused()) mobs.children(tick);
    remaining.world(tick, active);
  }

  @Override
  public int childAlive() {
    return mobs.childAlive();
  }

  @Override
  public int queuedChildren() {
    return Math.addExact(Math.addExact(mobs.queuedChildren(), mapEvents == null ? 0 : mapEvents.pending()),
        Math.addExact(prisonBoiler==null?0:prisonBoiler.pending(),prisonEscape==null?0:prisonEscape.pending()));
  }

  @Override
  public int damagingProjectiles() {
    return Math.addExact(
        Math.addExact(weapons.damagingProjectiles(), enemy.damagingProjectiles()),
        remaining.damagingProjectiles());
  }

  @Override
  public boolean migrationComplete() {
    return remaining.migrationComplete();
  }

  @Override
  public void terminate(MatchStateMachine.State state, String reason) {
    if(prisonEscape!=null)prisonEscape.terminate();
    if(prisonBoiler!=null)prisonBoiler.terminate();
    weapons.terminate();
    enemy.terminate();
    ai.terminate();
    RuntimeException failure = null;
    try {
      mobs.terminate(arena().clock().simulationTick());
    } catch (RuntimeException ex) {
      failure = ex;
    }
    try {
      remaining.terminate(state, reason);
    } catch (RuntimeException ex) {
      if (failure == null) failure = ex;
      else failure.addSuppressed(ex);
    }
    if (failure != null) throw failure;
  }

  @Override
  public boolean returnPlayers() {
    return remaining.returnPlayers();
  }

  @Override
  public boolean disposeWorld() {
    if (weaponEffects != null && !weapons.effects().isEmpty()) return false;
    if (mobEffects != null
        && (!pendingMobVisuals.isEmpty()
            || !pendingHitVisuals.isEmpty()
            || !ai.skillEvents().isEmpty())) return false;
    return remaining.disposeWorld();
  }

  @Override
  public void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock) {
    if (arena().adminPaused() || arena().flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE) ai.suspend();
    List<MobLifecycleService.Event> fresh = mobs.drainEvents();
    pendingMobEvents.addAll(fresh);
    if (mobEffects != null) for (MobLifecycleService.Event e : fresh) queueMobVisual(e);
    pendingDamageEvents.addAll(enemy.drainEvents());
    RuntimeException failure = null;
    if (weaponEffects != null) {
      List<WeaponCombatService.EffectEvent> snapshot = weapons.effects();
      try {
        weaponEffects.publish(snapshot, clock);
        weapons.acknowledgeEffects(snapshot);
      } catch (RuntimeException error) {
        failure = error;
      }
    }
    if (mobEffects != null) {
      List<MobAiService.SkillEvent> skills = ai.skillEvents();
      try {
        mobEffects.publish(
            Collections.unmodifiableList(new ArrayList<>(pendingMobVisuals)),
            Collections.unmodifiableList(new ArrayList<>(pendingHitVisuals)),
            skills,
            clock);
        pendingMobVisuals.clear();
        pendingHitVisuals.clear();
        ai.acknowledgeSkills(skills);
      } catch (RuntimeException error) {
        if (failure == null) failure = error;
        else failure.addSuppressed(error);
      }
    }
    try {
      port.publish(
          Collections.unmodifiableList(new ArrayList<>(pendingMobEvents)),
          Collections.unmodifiableList(new ArrayList<>(pendingHitEvents)),
          Collections.unmodifiableList(new ArrayList<>(pendingDamageEvents)));
      pendingMobEvents.clear();
      pendingHitEvents.clear();
      pendingDamageEvents.clear();
    } catch (RuntimeException error) {
      if (failure == null) failure = error;
      else failure.addSuppressed(error);
    }
    try {
      remaining.publish(transitions, clock);
    } catch (RuntimeException error) {
      if (failure == null) failure = error;
      else failure.addSuppressed(error);
    }
    if (failure != null) throw failure;
  }

  @Override
  public void rejected(UUID actor, ReasonCode reason) {
    remaining.rejected(actor, reason);
  }

  @Override
  public void fault(Throwable failure, ArenaEventLoop.Phase phase) {
    remaining.fault(failure, phase);
  }
}

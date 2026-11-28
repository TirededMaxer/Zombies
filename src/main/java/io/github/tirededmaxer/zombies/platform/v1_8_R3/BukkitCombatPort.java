package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.Predicate;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/** Fixed native combat port; all mechanics still resolve through the actual arena services. */
public final class BukkitCombatPort implements ArenaCombatServices.Port, AutoCloseable {
  public static final class Trace {
    public final long sequence, tick, source;
    public final UUID match, actor;
    public final String kind, family;
    public final Vec3 from, to;

    private Trace(
        long sequence,
        long tick,
        long source,
        UUID match,
        UUID actor,
        String kind,
        String family,
        Vec3 from,
        Vec3 to) {
      this.sequence = sequence;
      this.tick = tick;
      this.source = source;
      this.match = match;
      this.actor = actor;
      this.kind = kind;
      this.family = family;
      this.from = from;
      this.to = to;
    }
  }

  public interface Output {
    /** Durable consumers use match/stream/sequence; throw preserves every exact pending prefix. */
    void publish(
        List<MobLifecycleService.Event> mobs,
        List<ArenaCombatServices.HitEvent> hits,
        List<EnemyCombatService.DamageEvent> damage,
        List<Trace> traces);
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitRecoveryManager recovery;
  private final BukkitWorldLifecycle.Instance instance;
  private final NativeMobPlatform nativeMobs;
  private final MobSpawnPlacement placement;
  private BukkitArenaPlayers players;
  private final BukkitUiProjection ui;
  private final WindowBulletPolicy boards;
  private final LifeStateMachine life;
  private final ProfileSnapshot profile;
  private final RegionGraph regions;
  private final Output output;
  private final List<Trace> traces = new ArrayList<>();
  private static final class Swing {
    int progress = -1;
    boolean used;
    void sample(net.minecraft.server.v1_8_R3.EntityPlayer player) {
      if (!player.ar || player.as < progress) used = false;
      progress = player.as;
    }
  }
  private final Map<UUID, Swing> swings = new HashMap<>();
  private final Map<UUID, Long> witherBlockedUntil = new HashMap<>();
  private ArenaEventLoop loop;
  private ArenaCombatServices combat;
  private ArenaEconomyServices economy;
  private long sequence, dropped;
  private boolean closed;

  public BukkitCombatPort(
      BukkitRecoveryManager recovery,
      BukkitWorldLifecycle.Instance instance,
      NativeMobPlatform nativeMobs,
      BukkitUiProjection ui,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      Output output) {
    primary();
    this.recovery = Objects.requireNonNull(recovery);
    this.instance = Objects.requireNonNull(instance);
    this.nativeMobs = Objects.requireNonNull(nativeMobs);
    this.ui = Objects.requireNonNull(ui);
    this.profile = Objects.requireNonNull(profile);
    this.regions = Objects.requireNonNull(regions);
    this.life = Objects.requireNonNull(life);
    this.output = Objects.requireNonNull(output);
    Checks.require(
        instance.stage() == BukkitWorldLifecycle.Stage.READY
            && instance.matchId.equals(nativeMobs.matchId()),
        "Combat port requires actual owned native READY world");
    placement =
        new MobSpawnPlacement(
            instance.matchId, profile, regions, instance.collision(), life, nativeMobs::dimensions);
    boards = new WindowBulletPolicy(profile.spatial, regions, instance.collision());
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Native combat off owner");
  }

  public void attach(
      ArenaEventLoop loop,
      ArenaCombatServices combat,
      ArenaEconomyServices economy,
      BukkitArenaPlayers players) {
    primary();
    Checks.require(
        this.loop == null
            && loop.phase() == ArenaEventLoop.Phase.SERVICE
            && loop.profile() == profile
            && loop.life() == life
            && loop.matchId().equals(instance.matchId)
            && combat.boundTo(loop)
            && economy.boundTo(loop)
            && combat.usesRemaining(economy)
            && players.boundTo(loop, instance.world().getUID()),
        "Foreign/repeated native combat graph");
    this.loop = loop;
    this.combat = combat;
    this.economy = economy;
    this.players = players;
  }

  private void bound() {
    primary();
    Checks.require(!closed && loop != null, "Native combat not attached/closed");
  }

  private Player player(PlayerSession actor) {
    bound();
    if (actor == null
        || !life.players().contains(actor)
        || !actor.connected()
        || actor.permanentlyLeft()
        || actor.life() != PlayerSession.LifeState.ALIVE) return null;
    Player p = recovery.online(actor.id);
    long generation = loop.connectionGeneration(actor.id);
    if (!(p instanceof CraftPlayer)
        || generation <= 0
        || recovery.connectionGeneration(p) != generation
        || p.getWorld() != instance.world()
        || instance.stage() != BukkitWorldLifecycle.Stage.READY
        || p.getGameMode() != GameMode.ADVENTURE
        || p.getAllowFlight()
        || p.isFlying()
        || recovery.assetGate().blocked(actor.id)) return null;
    LegacyPacketSender.Frame frame = players.frame(actor.id, generation);
    return frame != null && players.owns(p, frame) ? p : null;
  }

  private PlayerSession actor(UUID id) {
    for (PlayerSession p : life.players()) if (p.id.equals(id)) return p;
    return null;
  }

  @Override
  public ReasonCode actorGuard(UUID id, boolean attack) {
    PlayerSession actor = actor(id);
    Player p = player(actor);
    if (p == null) return ReasonCode.STALE_SESSION;
    if (!players.poseCurrent(players.frame(id, loop.connectionGeneration(id))))
      return ReasonCode.WRONG_STATE;
    if (p.getOpenInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING)
      return ReasonCode.WRONG_STATE;
    int slot = p.getInventory().getHeldItemSlot();
    WeaponInstance weapon = actor.loadout.selectedWeapon();
    if (weapon == null || slot != actor.loadout.selectedSlot()) return ReasonCode.INVALID_ITEM;
    Optional<ItemView> displayed = ui.item(players.frame(id, loop.connectionGeneration(id)), slot);
    if (!displayed.isPresent()) return ReasonCode.INVALID_ITEM;
    ItemView item = displayed.get();
    return item.identity.kind == ItemView.Kind.WEAPON
            && item.identity.owner.equals(id)
            && item.identity.match.equals(instance.matchId)
            && item.identity.instance.equals(weapon.id)
            && weapon.definition.id.equals(item.weapon)
        ? ReasonCode.OK
        : ReasonCode.INVALID_ITEM;
  }

  @Override
  public WeaponCombatService.Aim aim(UUID id) {
    Player p = player(actor(id));
    Checks.require(p != null, "Missing current native weapon eyes");
    Location eye = p.getEyeLocation();
    org.bukkit.util.Vector direction = eye.getDirection();
    return new WeaponCombatService.Aim(
        new Vec3(eye.getX(), eye.getY(), eye.getZ()),
        new Vec3(direction.getX(), direction.getY(), direction.getZ()));
  }

  public void captureSwings() {
    bound();
    for (PlayerSession actor : life.players()) {
      Player p = player(actor);
      if (p == null) swings.remove(actor.id);
      else swings.computeIfAbsent(actor.id, id -> new Swing()).sample(((CraftPlayer) p).getHandle());
    }
  }

  @Override
  public boolean meleeSwing(UUID actor) {
    Player p = player(actor(actor));
    if (p == null) return false;
    net.minecraft.server.v1_8_R3.EntityPlayer nativePlayer = ((CraftPlayer) p).getHandle();
    Swing swing = swings.computeIfAbsent(actor, id -> new Swing());
    swing.sample(nativePlayer);
    if (swing.used) return false;
    if (!nativePlayer.ar) nativePlayer.bw();
    swing.used = true;
    swing.progress = nativePlayer.as;
    return true;
  }

  @Override
  public boolean canTarget(PlayerSession p) {
    return player(p) != null;
  }

  @Override
  public Bounds playerBounds(PlayerSession p) {
    Player actual = player(p);
    Checks.require(actual != null, "Missing native player body");
    if (!players.poseCurrent(players.frame(p.id, loop.connectionGeneration(p.id)))) {
      ArenaPlayerBridge.Size body = players.body(p.id, loop.connectionGeneration(p.id));
      return SafePositionQuery.body(p.feet(), body.width, body.height);
    }
    net.minecraft.server.v1_8_R3.AxisAlignedBB b =
        ((CraftPlayer) actual).getHandle().getBoundingBox();
    return new Bounds(new Vec3(b.a, b.b, b.c), new Vec3(b.d, b.e, b.f));
  }

  @Override
  public double armor(PlayerSession p) {
    Checks.require(player(p) != null, "Missing current armor authority");
    return p.loadout.armorPoints();
  }

  @Override
  public void knockback(PlayerSession p, Vec3 origin, double horizontal, double vertical) {
    Player actual = player(p);
    Checks.require(actual != null, "Missing current knockback target");
    Vec3 away = p.feet().subtract(origin);
    double length = Math.sqrt(away.x * away.x + away.z * away.z);
    org.bukkit.util.Vector before = actual.getVelocity();
    actual.setVelocity(
        new org.bukkit.util.Vector(
            before.getX() + (length == 0 ? 0 : away.x / length * horizontal),
            before.getY() + vertical,
            before.getZ() + (length == 0 ? 0 : away.z / length * horizontal)));
  }

  @Override
  public Predicate<BlockPos> ignoredBoards(Vec3 origin) {
    bound();
    return boards.from(origin);
  }

  @Override
  public boolean doubleGold() {
    bound();
    return economy.powerups().doubleGold(loop.clock().simulationTick());
  }

  @Override
  public boolean instaKill() {
    bound();
    return economy.powerups().instaKill(loop.clock().simulationTick());
  }

  @Override
  public boolean canDamage(WeaponCombatService.Shot shot, Hostile target) {
    if (profile.badBlood == null || !target.definition.name.equals("Wither")) return true;
    if (profile.badBlood.hallRegion.equals(regions.regionBelow(shot.feet,8))) return true;
    long tick = loop.clock().simulationTick();
    if (tick >= witherBlockedUntil.getOrDefault(shot.owner, 0L)) {
      witherBlockedUntil.put(shot.owner, tick + 20);
      trace(target.id, shot.owner, "enemy/wither/blocked", "Wither", shot.feet, target.feet());
    }
    return false;
  }

  @Override
  public MobLifecycleService.Location primaryLocation(
      MobLifecycleService.Plan plan, DeterministicRandom random) {
    bound();
    return placement.primary(plan, random);
  }

  @Override
  public MobLifecycleService.Location childLocation(MobLifecycleService.Plan plan, Vec3 preferred) {
    bound();
    return placement.child(plan, preferred);
  }

  @Override
  public MobLifecycleService.Location encounterLocation(MobLifecycleService.Plan plan, Vec3 preferred) {
    bound();
    return placement.encounter(plan, preferred);
  }

  @Override public MobLifecycleService.Location windowEncounterLocation(MobLifecycleService.Plan plan,String window) {
    bound();return placement.windowEncounter(plan,window);
  }

  @Override
  public MobLifecycleService.Geometry spawn(
      MobLifecycleService.Plan plan, MobLifecycleService.Location at) {
    bound();
    return nativeMobs.spawn(plan, at);
  }

  @Override
  public void remove(long id, MobLifecycleService.Removal reason) {
    bound();
    nativeMobs.remove(id, reason);
    if (reason != MobLifecycleService.Removal.SPAWN_ROLLBACK) placement.release(id);
  }

  @Override
  public void cancelMobActions(long id) {
    bound();
    placement.release(id);
    MobLifecycleService.Entry e = combat.mobs().entry(id);
    if (e != null) nativeMobs.stop(e);
  }

  @Override
  public void cancelRepair(UUID actor) {
    bound();
    PlayerSession p = actor(actor);
    Checks.require(p != null, "Foreign repair actor");
    trace(0, actor, "repair/cancelled", "", p.feet(), p.feet());
  }

  @Override
  public void impulse(Hostile hostile, Vec3 delta) {
    bound();
    Checks.require(
        combat.mobs().hostiles().get(hostile.id) == hostile && hostile.alive(),
        "Foreign/dead impulse target");
    nativeMobs.impulse(hostile, delta);
  }

  @Override
  public void meleeKnockback(UUID actor, Hostile hostile, Vec3 origin, Vec3 forward) {
    bound();
    Player attacker = player(actor(actor));
    Checks.require(attacker != null && combat.mobs().hostiles().get(hostile.id) == hostile,
        "Foreign melee target");
    nativeMobs.meleeKnockback(hostile, ((CraftPlayer) attacker).getHandle(), origin, forward);
  }

  /** A left-click with a gun, tool or empty hand only pushes the contacted hostile. */
  public void meleeContact(UUID actor, int entityId) {
    bound();
    PlayerSession session = actor(actor);
    Player attacker = player(session);
    if (attacker == null || loop.adminPaused()
        || attacker.getOpenInventory().getType()
            != org.bukkit.event.inventory.InventoryType.CRAFTING) return;
    WeaponCombatService.Aim aim = aim(actor);
    List<RayQuery.HostileHit> hits = new RayQuery(instance.collision()).hostiles(
        aim.eye, aim.direction, 3, 0, new ArrayList<>(combat.mobs().hostiles().values()),
        ignoredBoards(aim.eye));
    if (hits.isEmpty()) return;
    Hostile target = hits.get(0).hostile;
    net.minecraft.server.v1_8_R3.Entity entity = nativeMobs.entity(target.id);
    if (entity == null || entity.getId() != entityId || !meleeSwing(actor)) return;
    meleeKnockback(actor, target, session.feet(), aim.direction);
  }

  private void trace(long source, UUID actor, String kind, String family, Vec3 from, Vec3 to) {
    // Cosmetic diagnostics are bounded and never call an IO/display consumer back into damage.
    if (traces.size() >= 4096) {
      dropped++;
      return;
    }
    traces.add(
        new Trace(
            ++sequence,
            loop.clock().simulationTick(),
            source,
            instance.matchId,
            actor,
            kind,
            family,
            from,
            to));
  }

  @Override
  public void trace(WeaponCombatService.Shot shot, Vec3 from, Vec3 to, String kind) {
    bound();
    Checks.require(shot.match.equals(instance.matchId), "Foreign resolved shot trace");
    trace(shot.id, shot.owner, "weapon/" + kind, shot.weapon.id, from, to);
  }

  @Override
  public void enemyProjectile(EnemyCombatService.Shot shot, Vec3 from, Vec3 to, boolean impact) {
    bound();
    Checks.require(shot.match.equals(instance.matchId), "Foreign enemy projectile frame");
    String kind=impact?"enemy/impact":"enemy/move";
    if(shot.kind==MobSkill.Kind.THROWN_ITEM)kind=impact && shot.blastRadius>0?"enemy/prison/bomb_explosion":"enemy/prison/item_"+(impact?"impact":"move");
    else if(loop.profile().id.equals("prison_v1") && shot.kind==MobSkill.Kind.ARROW)kind="enemy/prison/arrow_"+(impact?"impact":"move");
    trace(shot.id, null, kind, shot.family, from, to);
  }

  public void enemyBeam(MobLifecycleService.Entry source, Vec3 from, Vec3 to) {
    bound();
    trace(source.plan.id, null, "enemy/beam", source.plan.mob, from, to);
  }

  public boolean inBossHall(PlayerSession player) {
    return profile.badBlood != null && profile.badBlood.hallRegion.equals(regions.regionBelow(player.feet(),8));
  }

  public boolean outdoors(PlayerSession p) {
    bound();
    return instance.world().getHighestBlockYAt((int)Math.floor(p.feet().x),
        (int)Math.floor(p.feet().z))<=p.feet().y+1.62;
  }

  public void bossAbility(MobLifecycleService.Entry source, String ability, Vec3 at) {
    bound();
    trace(source.plan.id,null,ability.startsWith("warden/") || ability.startsWith("prison/")?"enemy/"+ability:"enemy/wither/"+ability,
        source.plan.mob,source.hostile.feet(),at);
  }

  @Override
  public void publish(
      List<MobLifecycleService.Event> mobs,
      List<ArenaCombatServices.HitEvent> hits,
      List<EnemyCombatService.DamageEvent> damage) {
    bound();
    Checks.require(loop.phase() == ArenaEventLoop.Phase.P10, "Native combat output outside P10");
    List<Trace> captured = Collections.unmodifiableList(new ArrayList<>(traces));
    output.publish(mobs, hits, damage, captured);
    traces.subList(0, captured.size()).clear();
  }

  public long droppedTraces() {
    primary();
    return dropped;
  }

  @Override
  public MobLifecycleService.Geometry geometry(MobLifecycleService.Entry e) {
    bound();
    return nativeMobs.geometry(e);
  }

  @Override
  public boolean rainExposed(MobLifecycleService.Entry e) { bound(); return nativeMobs.rainExposed(e); }

  public void face(MobLifecycleService.Entry e, Vec3 target) { bound(); nativeMobs.face(e,target); }
  public void finishVault(MobLifecycleService.Entry e) { bound(); nativeMobs.finishVault(e); }
  public void bodyInvisible(MobLifecycleService.Entry e,boolean hidden) { bound(); nativeMobs.bodyInvisible(e,hidden); }

  @Override
  public Vec3 eye(MobLifecycleService.Entry e) {
    bound();
    return nativeMobs.eye(e);
  }

  @Override
  public MobAiService.Path path(MobLifecycleService.Entry e) {
    bound();
    return nativeMobs.path(e);
  }

  @Override
  public void movement(MobLifecycleService.Entry e, double value) {
    bound();
    nativeMobs.movement(e, value);
  }

  @Override
  public void navigate(MobLifecycleService.Entry e, Vec3 point, double value) {
    bound();
    nativeMobs.navigate(e, point, value);
  }

  @Override
  public void exitWindow(MobLifecycleService.Entry e, Vec3 point, double value) {
    bound();
    nativeMobs.exitWindow(e, point, value);
  }

  @Override
  public void stop(MobLifecycleService.Entry e) {
    bound();
    nativeMobs.stop(e);
  }

  @Override
  public MobLifecycleService.Geometry teleport(MobLifecycleService.Entry e, Vec3 feet) {
    bound();
    return nativeMobs.teleport(e, feet);
  }

  @Override
  public MobLifecycleService.Geometry landing(MobLifecycleService.Entry e, Vec3 preferred) {
    bound();
    return nativeMobs.landing(e, preferred);
  }

  @Override
  public MobLifecycleService.Geometry recover(MobLifecycleService.Entry e, Vec3 preferred) {
    bound();
    return nativeMobs.recover(e, preferred);
  }

  @Override
  public long navigationRevision() {
    bound();
    return nativeMobs.navigationRevision();
  }

  @Override
  public void pin(MobLifecycleService.Entry e) {
    bound();
    nativeMobs.pin(e);
  }

  @Override
  public void skill(
      MobLifecycleService.Entry e, MobAiService.SkillPhase phase, long tick, int emitted) {
    bound();
    nativeMobs.skill(e, phase, tick, emitted);
    trace(e.plan.id, null, "skill/" + phase, e.plan.mob, e.hostile.feet(), e.hostile.feet());
  }

  @Override
  public void close() {
    primary();
    Checks.require(
        combat != null && combat.mobs().entries().isEmpty() && traces.isEmpty(),
        "Combat resources/output still owned");
    placement.terminate();
    nativeMobs.close();
    witherBlockedUntil.clear();
    closed = true;
  }
}

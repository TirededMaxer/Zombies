package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftEntity;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** Native entity factory and navigation for the fixed v1_8_R3 server adapter. */
public final class NativeMobPlatform implements MobAiService.Port, Listener, AutoCloseable {
  public static final class NavigationView {
    public final MobAiService.Path state;
    public final int index, length;
    public final Vec3 next, end, movementTarget;
    public final boolean onGround, movementPending, defaultActivationState;
    public final double followRange;

    private NavigationView(EntityInsentient n) {
      state = path(n);
      PathEntity route = n.getNavigation().j();
      index = route == null ? 0 : route.e();
      length = route == null ? 0 : route.d();
      next = route == null || route.b() ? null : point(route.a(n));
      end = length == 0 ? null : point(route.a(n, length - 1));
      ControllerMove movement = n.getControllerMove();
      movementTarget = new Vec3(movement.d(), movement.e(), movement.f());
      movementPending = movement.a();
      onGround = n.onGround;
      defaultActivationState = n.defaultActivationState;
      followRange = n.getAttributeInstance(GenericAttributes.FOLLOW_RANGE).getValue();
    }

    private static Vec3 point(Vec3D p) {
      return new Vec3(p.a, p.b, p.c);
    }
  }

  public static final class SkillFrame {
    public final MobLifecycleService.Plan plan;
    public final Vec3 feet;
    public final MobAiService.SkillPhase phase;
    public final long tick;
    public final int emitted;

    SkillFrame(MobLifecycleService.Entry e, MobAiService.SkillPhase phase, long tick, int emitted) {
      plan = e.plan;
      feet = e.hostile.feet();
      this.phase = phase;
      this.tick = tick;
      this.emitted = emitted;
    }
  }

  private static final class Control {
    final NavigationLeg navigationLeg = new NavigationLeg();
    boolean pause, vault, angry, baby, wet;
    int impulseTicks;
    long lastMeleeHurtTick = Long.MIN_VALUE;
  }

  private interface Controlled {
    Control control();
  }

  private final BukkitWorldLifecycle worlds;
  private final BukkitWorldLifecycle.Instance instance;
  private final WorldServer nativeWorld;
  private final RegionGraph regions;
  private final SafePositionQuery safe;
  private final ProfileSnapshot profile;
  private final Consumer<SkillFrame> visuals;
  private final NativeMobTypeAliases aliases;
  private final Plugin plugin;
  private final Map<Long, EntityInsentient> byLogical = new TreeMap<>();
  private final Map<Integer, EntityInsentient> byNative = new HashMap<>();
  private final Map<Long, String> preparedVisuals = new HashMap<>();
  private final Map<Integer, BukkitTask> dying = new HashMap<>();
  private boolean closed;

  /** Read-only native feedback lookup; the combat service remains the health authority. */
  public EntityInsentient entity(long logical) {
    if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Native mob lookup off main");
    return closed ? null : byLogical.get(logical);
  }

  public NativeMobPlatform(
      Plugin plugin,
      BukkitWorldLifecycle worlds,
      BukkitWorldLifecycle.Instance instance,
      ProfileSnapshot profile,
      RegionGraph regions,
      Consumer<SkillFrame> visuals) {
    primary();
    this.worlds = Objects.requireNonNull(worlds);
    this.instance = Objects.requireNonNull(instance);
    if (instance.stage() != BukkitWorldLifecycle.Stage.READY
        || !(instance.world() instanceof CraftWorld))
      throw new IllegalArgumentException("Native mob factory requires a READY fixed-version world");
    nativeWorld = ((CraftWorld) instance.world()).getHandle();
    // Arena AI owns every hostile tick, including targets beyond Spigot's default32-block range.
    // These in-memory settings belong only to this disposable match world.
    nativeWorld.spigotConfig.monsterActivationRange = 0;
    nativeWorld.spigotConfig.animalActivationRange = 0;
    this.profile = Objects.requireNonNull(profile);
    this.plugin = Objects.requireNonNull(plugin);
    this.regions = Objects.requireNonNull(regions);
    this.visuals = Objects.requireNonNull(visuals);
    safe = new SafePositionQuery(profile.spatial, regions, instance.collision());
    Map<
            Class<? extends net.minecraft.server.v1_8_R3.Entity>,
            Class<? extends net.minecraft.server.v1_8_R3.Entity>>
        types = new LinkedHashMap<>();
    types.put(Zombie.class, EntityZombie.class);
    types.put(Pig.class, EntityPigZombie.class);
    types.put(Wolf.class, EntityWolf.class);
    types.put(Magma.class, EntityMagmaCube.class);
    if (uses(MobAppearance.EntityKind.SLIME)) types.put(Slime.class, EntitySlime.class);
    if (uses(MobAppearance.EntityKind.WITCH)) types.put(Witch.class, EntityWitch.class);
    if (uses(MobAppearance.EntityKind.CREEPER)) types.put(Creeper.class, EntityCreeper.class);
    if (uses(MobAppearance.EntityKind.CAVE_SPIDER)) types.put(Spider.class, EntityCaveSpider.class);
    if (uses(MobAppearance.EntityKind.WITHER)) types.put(Wither.class, EntityWither.class);
    types.put(Blaze.class, EntityBlaze.class);
    types.put(Skeleton.class, EntitySkeleton.class);
    types.put(Fish.class, EntitySilverfish.class);
    types.put(Mite.class, EntityEndermite.class);
    aliases = new NativeMobTypeAliases(types);
    try {
      Bukkit.getPluginManager().registerEvents(this, plugin);
    } catch (RuntimeException failed) {
      aliases.close();
      throw failed;
    }
  }

  private boolean uses(MobAppearance.EntityKind kind) {
    for (MobAppearance appearance : profile.mobAppearances.values()) if (appearance.entity == kind) return true;
    return false;
  }

  private static void primary() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Native mob operation off main thread");
  }

  private static Control control(EntityInsentient e) {
    return ((Controlled) e).control();
  }

  private EntityInsentient live(MobLifecycleService.Entry e) {
    primary();
    EntityInsentient entity = byLogical.get(e.plan.id);
    if (closed
        || instance.stage() != BukkitWorldLifecycle.Stage.READY
        || instance.world() == null
        || !e.plan.match.equals(instance.matchId)
        || entity == null
        || entity.world != nativeWorld
        || entity.dead
        || !entity.valid
        || !nativeWorld.entityList.contains(entity)
        || byNative.get(entity.getId()) != entity)
      throw new IllegalStateException("Native mob handle/ownership lost: " + e.plan.id);
    return entity;
  }

  private EntityInsentient prepare(MobLifecycleService.Plan plan) {
    primary();
    if (closed
        || instance.stage() != BukkitWorldLifecycle.Stage.READY
        || !plan.match.equals(instance.matchId))
      throw new IllegalStateException("Invalid native mob reservation");
    EntityInsentient entity = byLogical.get(plan.id);
    if (entity != null) {
      if (entity.valid || nativeWorld.entityList.contains(entity))
        throw new IllegalStateException("Already registered native mob");
      if (!plan.visual.id.equals(preparedVisuals.get(plan.id))) {
        remove(plan.id, MobLifecycleService.Removal.SPAWN_ROLLBACK);
        entity = null;
      }
    }
    MobAppearance appearance = Objects.requireNonNull(profile.mobAppearances.get(plan.visual.id));
    if (entity == null) {
      entity = create(appearance.entity);
      byLogical.put(plan.id, entity);
      byNative.put(entity.getId(), entity);
      preparedVisuals.put(plan.id, plan.visual.id);
    }
    if (entity instanceof EntityAgeable) ((EntityAgeable) entity).setAgeRaw(appearance.baby ? -24000 : 0);
    if (entity instanceof EntityZombie) ((EntityZombie) entity).setBaby(appearance.baby);
    if (entity instanceof EntitySlime) ((EntitySlime) entity).setSize(appearance.size);
    if (entity instanceof EntitySkeleton) ((EntitySkeleton) entity).setSkeletonType(appearance.entity == MobAppearance.EntityKind.WITHER_SKELETON ? 1 : 0);
    return entity;
  }

  /** Preflight measures an owned unregistered native entity, never a guessed family box. */
  public MobSpawnPlacement.Size dimensions(MobLifecycleService.Plan plan) {
    EntityInsentient entity = prepare(plan);
    return new MobSpawnPlacement.Size(entity.width, entity.length);
  }

  public UUID matchId() {
    primary();
    return instance.matchId;
  }

  public MobLifecycleService.Geometry spawn(
      MobLifecycleService.Plan plan, MobLifecycleService.Location at) {
    final EntityInsentient entity = prepare(plan);
    MobAppearance appearance = Objects.requireNonNull(profile.mobAppearances.get(plan.visual.id));
    if (entity instanceof EntityZombie) {
      ((EntityZombie) entity).setBaby(appearance.baby);
      ((EntityZombie) entity).setVillager(false);
    }
    if (entity instanceof EntitySlime) ((EntitySlime) entity).setSize(appearance.size);
    if (entity instanceof EntitySkeleton) ((EntitySkeleton) entity).setSkeletonType(appearance.entity == MobAppearance.EntityKind.WITHER_SKELETON ? 1 : 0);
    setBodyInvisible(entity,appearance.invisible);
    if (entity instanceof EntityCreeper) ((EntityCreeper) entity).setPowered(appearance.charged);
    control(entity).angry = appearance.angry;
    control(entity).baby = appearance.baby;
    if (entity instanceof EntityWolf) {
      ((EntityWolf) entity).setAngry(appearance.angry);
      ((EntityWolf) entity).setSitting(false);
    }
    entity.persistent = true;
    entity.canPickUpLoot = false;
    entity.k(false);
    entity.setCustomName("");
    entity.setCustomNameVisible(false);
    for (MobAppearance.Slot slot : MobAppearance.Slot.values()) {
      MobAppearance.Item item = appearance.equipment.get(slot);
      entity.setEquipment(slot.nativeIndex, item == null ? null : NativeMobEquipment.stack(item));
      entity.dropChances[slot.nativeIndex] = 0;
    }
    // Skeleton equipment setters can add combat goals. Replace selectors only after all equipment.
    entity.goalSelector = new PathfinderGoalSelector(nativeWorld.methodProfiler);
    entity.targetSelector = new PathfinderGoalSelector(nativeWorld.methodProfiler);
    entity.setGoalTarget(null);
    entity.getNavigation().n();
    double nativeMaximum=appearance.entity==MobAppearance.EntityKind.WITHER ? 300 : 20;
    absolute(entity, GenericAttributes.maxHealth, nativeMaximum);
    boolean stationary = plan.definition.spawn.stationary;
    absolute(entity, GenericAttributes.MOVEMENT_SPEED, stationary ? 0 : plan.attributes.movement);
    if (entity.getAttributeInstance(GenericAttributes.ATTACK_DAMAGE) != null)
      absolute(entity, GenericAttributes.ATTACK_DAMAGE, 0);
    entity.setHealth((float)nativeMaximum);
    entity.fireTicks = -1;
    float yaw = 0, pitch = 0;
    if (at.window != null) {
      SpatialDefinition.Window window =
          Objects.requireNonNull(profile.spatial.windows.get(at.window));
      yaw = window.yaw;
      pitch = window.pitch;
    } else if (plan.definition.spawn.kind == MobSpawnRule.Kind.FIXED) {
      MobSpawnRule.Site site = plan.definition.spawn.sites.get(0);
      yaw = site.yaw;
      pitch = site.pitch;
    }
    entity.setPositionRotation(at.feet.x, at.feet.y, at.feet.z, yaw, pitch);
    entity.f(yaw);
    entity.g(yaw);
    control(entity).pause = stationary;
    if (!(plan.definition.spawn.airborne
        ? StandingSpace.clearBody(instance.collision(), at.feet, entity.width, entity.length)
        : StandingSpace.safe(instance.collision(), at.feet, entity.width, entity.length)))
      throw new IllegalStateException("Selected native mob spawn lacks real standing space");
    if (!worlds.allowSpawn(
        instance.world(),
        () -> nativeWorld.addEntity(entity, CreatureSpawnEvent.SpawnReason.CUSTOM)))
      throw new IllegalStateException("Native mob registration rejected");
    if (entity.dead
        || entity.world != nativeWorld
        || !entity.valid
        || !nativeWorld.entityList.contains(entity))
      throw new IllegalStateException("Native mob registration incomplete");
    MobLifecycleService.Geometry actual = geometry(entity);
    if (actual.feet.distanceSquared(at.feet) > 1e-12
        || !(plan.definition.spawn.airborne
            ? StandingSpace.clearBody(instance.collision(), actual.feet, entity.width, entity.length)
            : StandingSpace.safe(instance.collision(), actual.feet, entity.width, entity.length)))
      throw new IllegalStateException("Native spawn hooks altered validated placement");
    return actual;
  }

  private static void absolute(EntityInsentient entity, IAttribute key, double value) {
    AttributeInstance attr =
        Objects.requireNonNull(entity.getAttributeInstance(key), "Missing native attribute");
    for (AttributeModifier modifier : new ArrayList<>(attr.c())) attr.c(modifier);
    attr.setValue(value);
    if (Math.abs(attr.getValue() - value) > 1e-9)
      throw new IllegalStateException("Native attribute clamped unexpectedly");
  }

  private static MobLifecycleService.Geometry geometry(EntityInsentient e) {
    AxisAlignedBB b = e.getBoundingBox();
    return new MobLifecycleService.Geometry(
        new Vec3(e.locX, e.locY, e.locZ),
        new Bounds(new Vec3(b.a, b.b, b.c), new Vec3(b.d, b.e, b.f)));
  }

  public MobLifecycleService.Geometry geometry(MobLifecycleService.Entry e) {
    EntityInsentient n = live(e);
    control(n).pause = false;
    // 1.8's Wither renderer divides its boss bar by 300, independently of max-health attributes.
    double maximum=n instanceof EntityWither ? 300 : 20;
    n.setHealth(n instanceof EntityWitch ? 20
        : (float) Math.max(.01, maximum * e.hostile.hp() / e.plan.attributes.health));
    if (e.plan.definition.headshotShield && !e.hostile.headshotShield()
        && n.getEquipment(4) != null) n.setEquipment(4, null);
    if (control(n).wet!=e.hostile.wet()) {
      control(n).wet=e.hostile.wet();
      MobAppearance appearance=profile.mobAppearances.get(e.plan.visual.id);
      for (MobAppearance.Slot slot:MobAppearance.Slot.values()) {
        MobAppearance.Item item=appearance.equipment.get(slot);
        if (item==null || !item.material.name().startsWith("LEATHER_")) continue;
        ItemStack stack=NativeMobEquipment.stack(item);
        if (e.hostile.wet()) {
          int color=item.color==null?0xa06540:item.color;
          int red=(int)(((color>>16)&255)*.45),green=(int)(((color>>8)&255)*.45),blue=(int)((color&255)*.45);
          NBTTagCompound tag=stack.getTag();
          NBTTagCompound display=tag.hasKey("display")?tag.getCompound("display"):new NBTTagCompound();
          display.setInt("color",(red<<16)|(green<<8)|blue);tag.set("display",display);stack.setTag(tag);
        }
        n.setEquipment(slot.nativeIndex,stack);
      }
    }
    return geometry(n);
  }

  public Vec3 eye(MobLifecycleService.Entry e) {
    EntityInsentient n = live(e);
    return new Vec3(n.locX, n.locY + n.getHeadHeight(), n.locZ);
  }

  public void face(MobLifecycleService.Entry e, Vec3 target) {
    EntityInsentient n=live(e);
    Vec3 delta=target.subtract(eye(e));
    float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
    float pitch=(float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z)));
    n.setPositionRotation(n.locX,n.locY,n.locZ,yaw,pitch);
    n.f(yaw);n.g(yaw);
  }

  /** Native potion refresh must preserve the flag on later ticks; equipment remains visible. */
  public static void setBodyInvisible(EntityLiving entity,boolean hidden) {
    if(hidden)entity.addEffect(new MobEffect(MobEffectList.INVISIBILITY.id,Integer.MAX_VALUE,0,true,false));
    else entity.removeEffect(MobEffectList.INVISIBILITY.id);
    entity.setInvisible(hidden);
  }

  @Override public void bodyInvisible(MobLifecycleService.Entry e,boolean hidden) {
    setBodyInvisible(live(e),hidden);
  }

  @Override
  public boolean rainExposed(MobLifecycleService.Entry e) {
    EntityInsentient n = live(e);
    org.bukkit.World world = instance.world();
    return world.hasStorm() && world.getHighestBlockYAt((int) Math.floor(n.locX),
        (int) Math.floor(n.locZ)) <= Math.floor(n.locY + n.length);
  }

  public MobAiService.Path path(MobLifecycleService.Entry e) {
    return path(live(e));
  }

  /** Snapshot the native route at diagnose time, including a partial route's actual endpoint. */
  public NavigationView navigationView(MobLifecycleService.Entry e) {
    return new NavigationView(live(e));
  }

  private static MobAiService.Path path(EntityInsentient n) {
    if (n.getNavigation() instanceof SurfaceNavigation
        && ((SurfaceNavigation)n.getNavigation()).dropTarget != null) return MobAiService.Path.ACTIVE;
    PathEntity path = n.getNavigation().j();
    if (path == null) return MobAiService.Path.NONE;
    if (path.b()) return MobAiService.Path.FINISHED;
    Vec3D point = path.a(n);
    // Vanilla can skip many clear grid cells at once. Distance to the future endpoint
    // measures remaining travel, not deviation; compare with the active segment instead.
    return control(n).navigationLeg.offPath(path, path.e(),
        new Vec3(n.locX, n.locY, n.locZ), new Vec3(point.a, point.b, point.c))
        ? MobAiService.Path.OFF_PATH
        : MobAiService.Path.ACTIVE;
  }

  public void movement(MobLifecycleService.Entry e, double value) {
    absolute(live(e), GenericAttributes.MOVEMENT_SPEED, Checks.finite(value, "movement"));
  }

  public void navigate(MobLifecycleService.Entry e, Vec3 destination, double value) {
    EntityInsentient n = live(e);
    if (control(n).impulseTicks > 0) return;
    control(n).vault = false;
    movement(e, value);
    String from = regions.regionAt(e.hostile.feet()), to = regions.regionAt(destination);
    if (e.exitedWindow() && from != null && to != null && !from.equals(to)) {
      SpatialDefinition.Door next = regions.nextDoor(from, to);
      if (next != null) {
        String across = next.regions.get(next.regions.get(0).equals(from) ? 1 : 0);
        Vec3 crossing = DoorNavigation.target(next,across,safe,n.width,n.length);
        if (crossing != null) {
          if (navigateDoorDrop(n,next,across,instance.collision(),safe)) return;
          // Native path endpoints use integer air cells; flooring a half-slab/carpet support
          // targets its solid block and truncates the route before the first stair.
          destination = new Vec3(crossing.x, Math.ceil(crossing.y), crossing.z);
        }
      }
    }
    // Native paths have a length budget of twice FOLLOW_RANGE. The apartment-to-hotel staircase
    // detour takes about80nodes even when the player is directly below the mob.
    absolute(
        n,
        GenericAttributes.FOLLOW_RANGE,
        Math.max(64, Math.ceil(Math.sqrt(e.hostile.feet().distanceSquared(destination))) + 16));
    // Native controller multiplies navigation scale by MOVEMENT_SPEED; use scale1 exactly once.
    PathEntity route = n.getNavigation().a(destination.x, destination.y, destination.z);
    if (route == null) stop(e);
    else n.getNavigation().a(route, 1);
  }

  /** Measured one-way landings need a horizontal exit beyond vanilla's maximum path drop. */
  public static boolean navigateDoorDrop(EntityInsentient entity, SpatialDefinition.Door door,
      String across, io.github.tirededmaxer.zombies.platform.CollisionWorld collision,
      SafePositionQuery safe) {
    if (!(entity.getNavigation() instanceof SurfaceNavigation) || door.oneWayFrom == null
        || door.oneWayFrom.equals(across) || !door.navigationTargets.containsKey(across)) return false;
    Vec3 target=DoorNavigation.target(door,across,safe,entity.width,entity.length);
    Vec3 feet=new Vec3(entity.locX,entity.locY,entity.locZ);
    if (target == null || feet.y-target.y <= 1.25
        || Math.abs(feet.x-door.anchor.x)>6 || Math.abs(feet.z-door.anchor.z)>6
        || !dropClear(collision,feet,target,entity.width,entity.length)) return false;
    SurfaceNavigation navigation=(SurfaceNavigation)entity.getNavigation();
    navigation.n();navigation.dropTarget=target;navigation.dropCollision=collision;
    return true;
  }

  private static boolean dropClear(io.github.tirededmaxer.zombies.platform.CollisionWorld collision,
      Vec3 feet,Vec3 target,double width,double height) {
    Vec3 exit=new Vec3(target.x,feet.y,target.z);
    for (Vec3[] leg:new Vec3[][]{{feet,exit},{exit,target}}) {
      int steps=Math.max(1,(int)Math.ceil(Math.sqrt(leg[0].distanceSquared(leg[1]))/.2));
      for(int i=0;i<=steps;i++) {
        double f=(double)i/steps;
        Vec3 point=new Vec3(leg[0].x+(leg[1].x-leg[0].x)*f,
            leg[0].y+(leg[1].y-leg[0].y)*f,leg[0].z+(leg[1].z-leg[0].z)*f);
        if(!StandingSpace.clearBody(collision,point,width,height)) return false;
      }
    }
    return true;
  }

  public void stop(MobLifecycleService.Entry e) {
    EntityInsentient n = live(e);
    n.getNavigation().n();
    n.setGoalTarget(null);
    n.getControllerMove().a(n.locX, n.locY, n.locZ, 0);
    if (control(n).impulseTicks == 0) n.motX = n.motZ = 0;
  }

  @Override
  public void exitWindow(MobLifecycleService.Entry e, Vec3 destination, double movement) {
    EntityInsentient n = live(e);
    Control c = control(n);
    c.pause = false;
    c.vault = false;
    steerWindowExit(n,destination);
  }

  /** Shared native crossing operation; the survey exercises this exact production controller. */
  public static void steerWindowExit(EntityInsentient n,Vec3 destination) {
    n.getNavigation().n();
    n.setGoalTarget(null);
    // Keep the target level with the mob: a higher target makes ControllerMove request a jump
    // even over a half slab. Native collision/step height owns the vertical movement instead.
    n.getControllerMove().a(destination.x,n.locY,destination.z,1D);
  }

  public MobLifecycleService.Geometry teleport(MobLifecycleService.Entry e, Vec3 feet) {
    EntityInsentient n = live(e);
    Checks.require(StandingSpace.clearBody(instance.collision(), feet, n.width, n.length),
        "Vault pose penetrates a native block");
    stop(e);
    control(n).vault = true;
    place(n, feet);
    return geometry(n);
  }

  public void finishVault(MobLifecycleService.Entry e) {
    EntityInsentient n=live(e);control(n).vault=false;stop(e);
  }

  private static void place(EntityInsentient n, Vec3 feet) {
    n.motX = n.motY = n.motZ = 0;
    n.fallDistance = 0;
    n.setPositionRotation(feet.x, feet.y, feet.z, n.yaw, n.pitch);
    n.velocityChanged = true;
  }

  public MobLifecycleService.Geometry landing(MobLifecycleService.Entry e, Vec3 preferred) {
    EntityInsentient n = live(e);
    // Bosses such as Herobrine spawn directly, so their teleport sites have no window.
    String region = e.window == null ? regions.regionAt(preferred)
        : profile.spatial.windows.get(e.window).region;
    if (region == null || !regions.isOpen(region)) return null;
    Optional<Vec3> found =
        safe.find(
            preferred,
            n.width,
            n.length,
            Collections.singleton(region),
            Collections.emptyList(),
            0);
    if (!found.isPresent()) return null;
    stop(e);
    place(n, found.get());
    control(n).vault = false;
    control(n).pause = false;
    return geometry(n);
  }

  public MobLifecycleService.Geometry recover(MobLifecycleService.Entry e, Vec3 preferred) {
    EntityInsentient n = live(e);
    Vec3 point;
    if (!e.exitedWindow()) {
      if (!StandingSpace.safe(instance.collision(), preferred, n.width, n.length)) return null;
      point = preferred;
    } else {
      String region = regions.regionAt(e.hostile.feet());
      Set<String> allowed=region!=null&&regions.isOpen(region)
          ? Collections.singleton(region) : regions.opened();
      Optional<Vec3> found =
          safe.findOnRegionFloor(
              preferred,
              n.width,
              n.length,
              allowed,
              Collections.singletonList(e.hostile.feet()),
              Math.max(.5, n.width));
      if (!found.isPresent()) return null;
      point = found.get();
    }
    stop(e);
    place(n, point);
    control(n).vault = false;
    control(n).pause = false;
    return geometry(n);
  }

  public long navigationRevision() {
    primary();
    return regions.revision();
  }

  public void pin(MobLifecycleService.Entry e) {
    EntityInsentient n = live(e);
    stop(e);
    control(n).pause = true;
    n.motX = n.motY = n.motZ = 0;
    n.fallDistance = 0;
  }

  public void skill(
      MobLifecycleService.Entry e, MobAiService.SkillPhase phase, long tick, int emitted) {
    primary();
    visuals.accept(new SkillFrame(e, phase, tick, emitted));
  }

  public void impulse(Hostile h, Vec3 delta) {
    primary();
    EntityInsentient n = byLogical.get(h.id);
    if (n == null || n.dead) throw new IllegalStateException("Missing impulse handle");
    n.motX += delta.x;
    n.motY += delta.y;
    n.motZ += delta.z;
    control(n).impulseTicks = 4;
    n.velocityChanged = true;
  }

  /** The native 1.8 damage knockback, without invoking a second health/damage event. */
  public void meleeKnockback(Hostile hostile, EntityHuman attacker, Vec3 origin, Vec3 forward) {
    primary();
    EntityInsentient target = byLogical.get(hostile.id);
    if (target == null || target.dead) throw new IllegalStateException("Missing melee handle");
    // Native damage is cancelled, so neither the native damage method nor its hurt sound runs.
    // Emit the species' spatial voice directly, also for zero-damage hand/gun contact.
    Control feedback = control(target);
    long now = nativeWorld.getTime();
    if (hostile.alive() && feedback.lastMeleeHurtTick != now) {
      feedback.lastMeleeHurtTick = now;
      MobAppearance appearance = profile.mobAppearances.get(preparedVisuals.get(hostile.id));
      float volume = appearance.entity == MobAppearance.EntityKind.MAGMA_CUBE ? .8F : 1F;
      String sound = hurtSound(appearance.entity);
      if (sound != null) nativeWorld.makeSound(target, sound, volume, appearance.baby ? 1.5F : 1F);
    }
    if (hostile.definition.boss() || hostile.definition.immune("knockback")
        || control(target).pause || control(target).vault) return;
    double dx = origin.x - target.locX, dz = origin.z - target.locZ;
    if (dx * dx + dz * dz < 1e-8) {
      dx = -forward.x;
      dz = -forward.z;
      if (dx * dx + dz * dz < 1e-8) dz = -1;
    }
    target.a(attacker, 0F, dx, dz);
    int bonus = EnchantmentManager.a(attacker) + (attacker.isSprinting() ? 1 : 0);
    if (bonus > 0) {
      float yaw = attacker.yaw * (float) Math.PI / 180F;
      target.g(-MathHelper.sin(yaw) * bonus * .5F, .1D,
          MathHelper.cos(yaw) * bonus * .5F);
      attacker.motX *= .6D;
      attacker.motZ *= .6D;
      attacker.setSprinting(false);
    }
    // Do not let the plugin's stop-at-melee-range branch truncate the native hop.
    control(target).impulseTicks = Math.max(control(target).impulseTicks, 10);
    target.velocityChanged = true;
  }

  public static String hurtSound(MobAppearance.EntityKind entity) {
    switch (entity) {
      case ZOMBIE: return "mob.zombie.hurt";
      case PIG_ZOMBIE: return "mob.zombiepig.zpighurt";
      case WOLF: return "mob.wolf.hurt";
      case MAGMA_CUBE:
      case SLIME: return "mob.slime.big";
      case WITCH: return null; // EntityWitch.bo() is silent in v1_8_R3.
      case CREEPER: return "mob.creeper.say";
      case CAVE_SPIDER: return "mob.spider.say";
      case WITHER: return "mob.wither.hurt";
      case BLAZE: return "mob.blaze.hit";
      case SKELETON:
      case WITHER_SKELETON: return "mob.skeleton.hurt";
      case SILVERFISH:
      case ENDERMITE: return "mob.silverfish.hit";
      default: throw new IllegalArgumentException("Unsupported mob hurt sound");
    }
  }

  public void remove(long id, MobLifecycleService.Removal reason) {
    primary();
    EntityInsentient n = byLogical.get(id);
    if (n == null) return;
    if (n.world != nativeWorld || byNative.get(n.getId()) != n)
      throw new IllegalStateException("Native removal ownership conflict");
    if (reason == MobLifecycleService.Removal.COMBAT && n.valid
        && nativeWorld.entityList.contains(n)) {
      // Logical death/quotas commit now; the harmless native body keeps its20tick death animation.
      n.getNavigation().n();
      n.setGoalTarget(null);
      n.getControllerMove().a(n.locX, n.locY, n.locZ, 0);
      control(n).pause = false;
      control(n).vault = false;
      if (control(n).impulseTicks == 0) n.motX = n.motZ = 0;
      n.setHealth(0);
      nativeWorld.broadcastEntityEffect(n, (byte) 3);
      BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
        nativeWorld.removeEntity(n);
        byNative.remove(n.getId(), n);
        dying.remove(n.getId());
      }, 20);
      dying.put(n.getId(), task);
      byLogical.remove(id);
      preparedVisuals.remove(id);
      return;
    }
    if (n.valid || nativeWorld.entityList.contains(n)) nativeWorld.removeEntity(n);
    else n.dead = true; // preflight handle was never inserted; do not broadcast a fake removal
    if (n.valid || nativeWorld.entityList.contains(n))
      throw new IllegalStateException("Native removal incomplete");
    byLogical.remove(id);
    byNative.remove(n.getId());
    preparedVisuals.remove(id);
  }

  private boolean owns(org.bukkit.entity.Entity entity) {
    if (!(entity instanceof CraftEntity)) return false;
    net.minecraft.server.v1_8_R3.Entity n = ((CraftEntity) entity).getHandle();
    return byNative.get(n.getId()) == n;
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void preventNativeDamage(EntityDamageEvent event) {
    if (owns(event.getEntity())
        || event instanceof EntityDamageByEntityEvent
            && owns(((EntityDamageByEntityEvent) event).getDamager())) event.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void enforceNativeDamageCancellation(EntityDamageEvent event) {
    preventNativeDamage(event);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void preventNativeDrops(EntityDeathEvent event) {
    if (owns(event.getEntity())) {
      event.getDrops().clear();
      event.setDroppedExp(0);
    }
  }

  public void close() {
    primary();
    closed = true;
    RuntimeException error = null;
    for (long id : new ArrayList<>(byLogical.keySet()))
      try {
        remove(id, MobLifecycleService.Removal.CLEANUP);
      } catch (RuntimeException ex) {
        if (error == null) error = ex;
        else error.addSuppressed(ex);
      }
    for (Map.Entry<Integer, BukkitTask> corpse : new ArrayList<>(dying.entrySet())) {
      corpse.getValue().cancel();
      EntityInsentient n = byNative.remove(corpse.getKey());
      if (n != null) nativeWorld.removeEntity(n);
    }
    dying.clear();
    HandlerList.unregisterAll(this);
    aliases.close();
    if (error != null) throw error;
  }

  private EntityInsentient create(MobAppearance.EntityKind kind) {
    switch (kind) {
      case ZOMBIE:
        return new Zombie(nativeWorld);
      case PIG_ZOMBIE:
        return new Pig(nativeWorld);
      case WOLF:
        return new Wolf(nativeWorld);
      case MAGMA_CUBE:
        return new Magma(nativeWorld);
      case SLIME:
        return new Slime(nativeWorld);
      case WITCH:
        return new Witch(nativeWorld);
      case CREEPER:
        return new Creeper(nativeWorld);
      case CAVE_SPIDER:
        return new Spider(nativeWorld);
      case WITHER:
        return new Wither(nativeWorld);
      case BLAZE:
        return new Blaze(nativeWorld);
      case SKELETON:
      case WITHER_SKELETON:
        return new Skeleton(nativeWorld, profile.badBlood != null);
      case SILVERFISH:
        return new Fish(nativeWorld);
      case ENDERMITE:
        return new Mite(nativeWorld);
      default:
        throw new IllegalArgumentException("Unsupported native mob");
    }
  }

  private static boolean frozen(Control c) {
    if (c.pause || c.vault) return true;
    if (c.impulseTicks > 0) c.impulseTicks--;
    return false;
  }

  private static final class ClearanceNavigation extends SurfaceNavigation {
    ClearanceNavigation(EntityInsentient entity, net.minecraft.server.v1_8_R3.World world) {
      super(entity, world);
    }

    @Override protected Pathfinder a() {
      a = new ClearancePathfinder();
      a.a(true);
      return new Pathfinder(a);
    }
  }

  /** Add flat passages whose partial-block shapes clear the actual body. */
  private static final class ClearancePathfinder extends PathfinderNormal {
    @Override public int a(PathPoint[] neighbors, net.minecraft.server.v1_8_R3.Entity entity,
        PathPoint from, PathPoint target, float range) {
      int count = super.a(neighbors, entity, from, target, range);
      if (entity.length <= 2 || entity.width >= 1) return count;
      for (int[] step : new int[][] {{1,0},{-1,0},{0,1},{0,-1}}) {
        int x = from.a + step[0], z = from.c + step[1];
        PathPoint next = a(x, from.b, z);
        if (next.i || next.a(target) >= range) continue;
        boolean present = false;
        for (int i=0;i<count;i++) if (neighbors[i].equals(next)) { present=true;break; }
        if (present || !flatClear(entity,from.a+.5,from.b,from.c+.5,x+.5,z+.5)) continue;
        neighbors[count++] = next;
      }
      return count;
    }

    private boolean flatClear(net.minecraft.server.v1_8_R3.Entity entity,
        double x, double y, double z, double endX, double endZ) {
      double half=entity.width/2D;
      for (int i=0;i<=4;i++) {
        double px=x+(endX-x)*i/4, pz=z+(endZ-z)*i/4;
        AxisAlignedBB body=new AxisAlignedBB(px-half,y+.001,pz-half,
            px+half,y+entity.length-.001,pz+half);
        if (!entity.world.getCubes(entity,body).isEmpty()) return false;
        boolean supported=false;
        for (AxisAlignedBB floor:entity.world.getCubes(entity,
            new AxisAlignedBB(px-half,y-.01,pz-half,px+half,y+.001,pz+half)))
          if (Math.abs(floor.e-y)<.001) { supported=true;break; }
        if (!supported) return false;
      }
      return true;
    }
  }

  private static class SurfaceNavigation extends Navigation {
    private Vec3 dropTarget;
    private io.github.tirededmaxer.zombies.platform.CollisionWorld dropCollision;

    @Override public void n() {
      dropTarget=null;dropCollision=null;super.n();
    }

    @Override public void k() {
      if(dropTarget==null) {super.k();return;}
      Vec3 feet=new Vec3(b.locX,b.locY,b.locZ);
      if(feet.y-dropTarget.y<=.25 || !dropClear(dropCollision,feet,dropTarget,b.width,b.length)) {
        n();return;
      }
      // ControllerMove owns horizontal acceleration; native collisions/gravity own the drop.
      b.getControllerMove().a(dropTarget.x,b.locY,dropTarget.z,1);
    }
    SurfaceNavigation(EntityInsentient entity, net.minecraft.server.v1_8_R3.World world) {
      super(entity, world);
    }

    @Override
    protected void l() {
      // Native integer nodes above carpet are almost one block above the actual feet. Using
      // that integer Y to decide arrival leaves small mobs permanently aiming at a reached node.
      // Resolve the true support face below each node without replacing native movement/collision.
      double reach = b.width * b.width;
      while (!d.b()) {
        Vec3D point = d.a(b);
        double half = b.width / 2;
        AxisAlignedBB probe =
            new AxisAlignedBB(
                point.a - half,
                point.b - 1.001,
                point.c - half,
                point.a + half,
                point.b + .000000001,
                point.c + half);
        double support = point.b - 1;
        for (AxisAlignedBB collision : c.getCubes(b, probe))
          if (collision.e <= point.b + .000000001) support = Math.max(support, collision.e);
        double dx = b.locX - point.a, dy = b.locY - support, dz = b.locZ - point.c;
        double horizontal = dx * dx + dz * dz, nodeY = b.locY - point.b;
        // At a slab edge the start node's center can have lower support than the mob's
        // actual feet. Preserve native arrival there so each repath does not walk it back down.
        if (horizontal + dy * dy >= reach && horizontal + nodeY * nodeY >= reach) break;
        d.a();
      }
      // Retain vanilla's same-level, body-clear shortcutting. Omitting it makes mobs steer
      // around every grid-node center even across an unobstructed room.
      if (!d.b()) {
        Vec3D here = c();
        int end = d.d();
        for (int i = d.e(); i < d.d(); i++)
          if (d.a(i).b != (int) here.b) { end = i; break; }
        int width = MathHelper.f(b.width), height = (int) b.length + 1;
        for (int i = end - 1; i > d.e(); i--)
          if (a(here, d.a(b, i), width, height, width)
              && (b.length >= 1 || d.c().b != (int) here.b
                  || smallBodyShortcutClear(d.a(b, i)))) { d.c(i); break; }
      }
      a(new Vec3D(b.locX, b.locY, b.locZ));
    }

    private boolean smallBodyShortcutClear(Vec3D end) {
      // On the final level section, vanilla's whole-block shortcut can pass through
      // low trim for baby mobs. Check that flat route with the actual body; stair
      // approaches keep vanilla's stepping strategy instead of a constant-Y sweep.
      double dx = end.a - b.locX, dz = end.c - b.locZ, half = b.width / 2;
      int steps = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dz * dz) / .2));
      for (int i = 1; i <= steps; i++) {
        double x = b.locX + dx * i / steps, z = b.locZ + dz * i / steps;
        for (AxisAlignedBB obstacle : c.getCubes(b,
            new AxisAlignedBB(x - half, b.locY + .001, z - half,
                x + half, b.locY + b.length - .001, z + half)))
          if (obstacle.e > b.locY + b.S + .001) return false;
      }
      return true;
    }
  }

  private static final class Zombie extends EntityZombie implements Controlled {
    private final Control c = new Control();

    Zombie(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }
  }

  private static final class Pig extends EntityPigZombie implements Controlled {
    private final Control c = new Control();

    Pig(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }
  }

  private static final class Wolf extends EntityWolf implements Controlled {
    private final Control c = new Control();

    Wolf(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) {
        super.t_();
        setAngry(c.angry);
        if (c.baby) setAgeRaw(-24000);
      }
    }
  }

  private static final class Magma extends EntityMagmaCube implements Controlled {
    private final Control c = new Control();

    Magma(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
      moveController = new ControllerMove(this);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }

    public void die() {
      dead = true;
    }
  }

  private static final class Slime extends EntitySlime implements Controlled {
    private final Control c = new Control();

    Slime(net.minecraft.server.v1_8_R3.World world) {
      super(world);
      navigation = new SurfaceNavigation(this, world);
      moveController = new ControllerMove(this);
    }

    public Control control() { return c; }

    public void t_() { if (!frozen(c)) super.t_(); }

    public void die() { dead = true; }
  }

  private static final class Witch extends EntityWitch implements Controlled {
    private final Control c = new Control();

    Witch(net.minecraft.server.v1_8_R3.World world) {
      super(world);
      navigation = new SurfaceNavigation(this, world);
    }

    public Control control() { return c; }

    public void t_() { if (!frozen(c)) super.t_(); }
  }

  private static final class Creeper extends EntityCreeper implements Controlled {
    private final Control c = new Control();

    Creeper(net.minecraft.server.v1_8_R3.World world) {
      super(world);
      navigation = new SurfaceNavigation(this, world);
    }

    public Control control() { return c; }

    public void t_() { if (!frozen(c)) super.t_(); }
  }

  private static final class Spider extends EntityCaveSpider implements Controlled {
    private final Control c = new Control();

    Spider(net.minecraft.server.v1_8_R3.World world) {
      super(world);
      navigation = new SurfaceNavigation(this, world);
    }

    public Control control() { return c; }

    public void t_() { if (!frozen(c)) super.t_(); }
  }

  private static final class Wither extends EntityWither implements Controlled {
    private final Control c = new Control();

    Wither(net.minecraft.server.v1_8_R3.World world) {
      super(world);
      navigation = new SurfaceNavigation(this, world);
    }

    public Control control() { return c; }

    public void t_() { if (!frozen(c)) super.t_(); }

    public void die() { dead = true; }
  }

  private static final class Blaze extends EntityBlaze implements Controlled {
    private final Control c = new Control();

    Blaze(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }
  }

  private static final class Skeleton extends EntitySkeleton implements Controlled {
    private final Control c = new Control();

    private final boolean sourceDimensions;

    Skeleton(net.minecraft.server.v1_8_R3.World w, boolean sourceDimensions) {
      super(w);
      this.sourceDimensions = sourceDimensions;
      navigation = sourceDimensions ? new ClearanceNavigation(this, w) : new SurfaceNavigation(this, w);
    }

    @Override public void setSkeletonType(int type) {
      super.setSkeletonType(type);
      // Bad Blood's source world is 1.12.2: its wither skeleton is .7 x 2.4,
      // rather than 1.8's .72 x 2.535 which cannot fit the 2.5-block crypt arch.
      if (sourceDimensions && type == 1) setSize(.7F, 2.4F);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }
  }

  private static final class Fish extends EntitySilverfish implements Controlled {
    private final Control c = new Control();

    Fish(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }
  }

  private static final class Mite extends EntityEndermite implements Controlled {
    private final Control c = new Control();

    Mite(net.minecraft.server.v1_8_R3.World w) {
      super(w);
      navigation = new SurfaceNavigation(this, w);
    }

    public Control control() {
      return c;
    }

    public void t_() {
      if (!frozen(c)) super.t_();
    }
  }
}

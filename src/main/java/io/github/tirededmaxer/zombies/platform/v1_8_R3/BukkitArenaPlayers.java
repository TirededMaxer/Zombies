package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.match.ArenaEventLoop;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.Plugin;

/**
 * Actual player properties, guarded teleport, native body sampling and owned-mode event isolation.
 */
public final class BukkitArenaPlayers
    implements ArenaPlayerBridge.Port,
        BukkitSpectatorMenuPort.NativeOperations,
        Listener,
        AutoCloseable {
  public interface Bindings {
    LegacyPacketSender.Frame frame(UUID player, long connection);

    String locale(UUID player);

    int fireTicks(UUID player, long simulationTick);

    default int debuffTicks(UUID player,String kind,long tick) { return 0; }
    default int debuffAmplifier(UUID player,String kind,long tick) { return 0; }

    void failed(UUID player, Throwable failure);
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitRecoveryManager recovery;
  private final BukkitWorldLifecycle.Instance instance;
  private final ArenaEventLoop loop;
  private final BukkitUiProjection ui;
  private final Bindings bindings;
  private final float defaultFlySpeed;
  private final Map<UUID, Long> projected = new HashMap<>();
  private final Map<UUID, PlayerSession.LifeState> nativeLife = new HashMap<>();
  /** Viewer-only seats are never added to the server world/tracker. */
  private static final class DownCamera {
    final long connection, deathGeneration;
    final EntityArmorStand entity;
    boolean spawned, attached;
    DownCamera(long connection, long deathGeneration, EntityArmorStand entity) {
      this.connection = connection;
      this.deathGeneration = deathGeneration;
      this.entity = entity;
    }
  }
  private final Map<UUID, DownCamera> cameras = new HashMap<>();
  private final Map<UUID, Integer> mutations = new HashMap<>();
  private ArenaPlayerBridge bridge;
  private boolean closed;

  public BukkitArenaPlayers(
      Plugin plugin,
      BukkitRecoveryManager recovery,
      BukkitWorldLifecycle.Instance instance,
      ArenaEventLoop loop,
      BukkitUiProjection ui,
      Bindings bindings) {
    primary();
    this.recovery = Objects.requireNonNull(recovery);
    this.instance = Objects.requireNonNull(instance);
    this.loop = Objects.requireNonNull(loop);
    this.ui = Objects.requireNonNull(ui);
    this.bindings = Objects.requireNonNull(bindings);
    defaultFlySpeed =
        (float)
            loop
                .profile()
                .ui
                .menus
                .get(UiContent.MenuType.SPECTATOR_SETTINGS)
                .buttons
                .values()
                .stream()
                .filter(b -> b.speed == 1)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing default spectator speed"))
                .flySpeed;
    Checks.require(
        instance.matchId.equals(loop.matchId())
            && instance.stage() == BukkitWorldLifecycle.Stage.READY,
        "Player port requires owned READY world");
    Bukkit.getPluginManager().registerEvents(this, Objects.requireNonNull(plugin));
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Bukkit player port off owner");
  }

  public void attach(ArenaPlayerBridge bridge) {
    primary();
    Checks.require(
        this.bridge == null && bridge.boundTo(loop, instance.world().getUID()),
        "Foreign/repeated player bridge");
    this.bridge = bridge;
  }

  public boolean boundTo(ArenaEventLoop loop, UUID world) {
    primary();
    return !closed
        && this.loop == loop
        && instance.world() != null
        && instance.world().getUID().equals(world)
        && bridge != null
        && bridge.boundTo(loop, world);
  }

  private Player live(UUID id, long connection) {
    primary();
    Player p = recovery.online(id);
    Checks.require(
        !closed
            && instance.stage() == BukkitWorldLifecycle.Stage.READY
            && instance.world() != null
            && p instanceof CraftPlayer
            && recovery.connectionGeneration(p) == connection,
        "Native arena player unavailable");
    return p;
  }

  public boolean connected(UUID id, long connection) {
    primary();
    Player p = recovery.online(id);
    return !closed && p != null && recovery.connectionGeneration(p) == connection
        && bindings.frame(id, connection) != null;
  }

  public ArenaPlayerBridge.Size body(UUID id, long connection) {
    EntityPlayer p = ((CraftPlayer) live(id, connection)).getHandle();
    return new ArenaPlayerBridge.Size(p.width, p.length);
  }

  public ArenaPlayerBridge.Sample sample(UUID id, long connection) {
    Player p = live(id, connection);
    Location at = p.getLocation();
    return new ArenaPlayerBridge.Sample(
        p.getWorld().getUID(),
        new Vec3(at.getX(), at.getY(), at.getZ()),
        at.getYaw(),
        at.getPitch(),
        p.isSneaking());
  }

  private boolean managed(Player p) {
    return !closed
        && projected.containsKey(p.getUniqueId())
        && recovery.connectionGeneration(p) == projected.get(p.getUniqueId());
  }

  public boolean owns(Player player, LegacyPacketSender.Frame frame) {
    primary();
    return managed(player)
        && player.getUniqueId().equals(frame.viewer)
        && frame.match.equals(loop.matchId())
        && frame.world.equals(instance.world().getUID())
        && player.getWorld() == instance.world()
        && frame.connection == projected.get(frame.viewer)
        && frame.equals(bindings.frame(frame.viewer, frame.connection));
  }

  public long ownedConnection(UUID player) {
    primary();
    return projected.getOrDefault(player, 0L);
  }

  public boolean poseCurrent(LegacyPacketSender.Frame frame) {
    primary();
    return !closed && bridge != null && bridge.poseCurrent(frame.viewer, frame.connection);
  }

  private boolean mutating(Player p) {
    return mutations.containsKey(p.getUniqueId());
  }

  private void mutate(Player p, Runnable operation) {
    UUID id = p.getUniqueId();
    mutations.put(id, mutations.getOrDefault(id, 0) + 1);
    try {
      operation.run();
    } finally {
      int n = mutations.get(id) - 1;
      if (n == 0) mutations.remove(id);
      else mutations.put(id, n);
    }
  }

  private static void attribute(EntityPlayer p, IAttribute key, double value) {
    AttributeInstance attr = Objects.requireNonNull(p.getAttributeInstance(key));
    for (AttributeModifier modifier : new ArrayList<>(attr.c())) attr.c(modifier);
    attr.setValue(value);
    Checks.require(Math.abs(attr.getValue() - value) < 1e-9, "Native player attribute mismatch");
  }

  private static final UUID SPRINT_SPEED = UUID.fromString("662A6B8D-DA3E-4C1C-8813-96EA6097278D");
  private static final UUID POTION_SPEED = UUID.fromString("91AEAA56-376B-4498-935B-2F7F68070635");
  private static final UUID POTION_SLOW = UUID.fromString("7107DE5E-7CE8-4030-940E-514C1F160890");

  static void movement(AttributeInstance speed, double base, boolean perk, boolean sprinting) {
    movement(speed,base,perk,sprinting,-1);
  }

  static void movement(AttributeInstance speed,double base,boolean perk,boolean sprinting,int slowAmplifier) {
    Checks.require(slowAmplifier>=-1 && slowAmplifier<=255,"Invalid slowness amplifier");
    double slowAmount=(double)-.15F*(slowAmplifier+1);
    for (AttributeModifier modifier : new ArrayList<>(speed.c())) {
      boolean sprint = sprinting && modifier.a().equals(SPRINT_SPEED)
          && modifier.c() == 2 && modifier.d() == (double) .3F;
      boolean potion = perk && modifier.a().equals(POTION_SPEED)
          && modifier.c() == 2 && modifier.d() == .2D;
      boolean slow=slowAmplifier>=0 && modifier.a().equals(POTION_SLOW)
          && modifier.c()==2 && modifier.d()==slowAmount;
      if (!sprint && !potion && !slow) speed.c(modifier);
    }
    if (Double.compare(speed.b(), base) != 0) speed.setValue(base);
    if (sprinting && speed.a(SPRINT_SPEED) == null)
      speed.b(new AttributeModifier(SPRINT_SPEED, "Sprinting speed boost", (double) .3F, 2).a(false));
    if (perk && speed.a(POTION_SPEED) == null)
      speed.b(new AttributeModifier(POTION_SPEED, "Speed I", .2D, 2));
    if(slowAmplifier>=0 && speed.a(POTION_SLOW)==null)
      speed.b(new AttributeModifier(POTION_SLOW,"Slowness",slowAmount,2));
  }

  static void ammo(Player player, int rounds, float fraction) {
    if (player.getTotalExperience() != 0) player.setTotalExperience(0);
    // CraftPlayer marks experience dirty even when the assigned value is unchanged.
    if (player.getLevel() != rounds) player.setLevel(rounds);
    if (Float.compare(player.getExp(), fraction) != 0) player.setExp(fraction);
  }

  @Override
  public void apply(ArenaPlayerBridge.Projection target) {
    primary();
    Checks.require(
        bridge != null
            && target.match.equals(loop.matchId())
            && target.world.equals(instance.world().getUID()),
        "Foreign native player projection");
    Player p = live(target.player, target.connection);
    boolean newSpectator =
        target.flying
            && (target.initial || nativeLife.get(target.player) != PlayerSession.LifeState.DEAD);
    if (target.initial) {
      Checks.require(
          recovery.assetGate().protectedPlayer(target.player)
              && !recovery.assetGate().blocked(target.player),
          "Admission projection requires original mutation scope");
    } else
      Checks.require(
          managed(p) && p.getWorld() == instance.world(), "Unbound native player projection");
    projected.put(target.player, target.connection);
    // Detach before the life-transition teleport so the client accepts its restored feet.
    if (target.life != PlayerSession.LifeState.DOWNED || target.waiting) resetCamera(p);
    mutate(
        p,
        () -> {
          Location current = p.getLocation();
          boolean pinDisplaced =
              target.freeze
                  && p.getWorld() == instance.world()
                  && new Vec3(current.getX(), current.getY(), current.getZ())
                          .distanceSquared(target.feet)
                      > 1e-12;
          if (target.teleport || pinDisplaced) {
            Checks.require(
                instance
                    .world()
                    .isChunkLoaded(
                        Math.floorDiv((int) Math.floor(target.feet.x), 16),
                        Math.floorDiv((int) Math.floor(target.feet.z), 16)),
                "Target player chunk not loaded");
            Location destination =
                new Location(
                    instance.world(),
                    target.feet.x,
                    target.feet.y,
                    target.feet.z,
                    target.yaw,
                    target.pitch);
            Checks.require(
                p.teleport(destination, PlayerTeleportEvent.TeleportCause.PLUGIN),
                "Arena player teleport refused");
            Location actual = p.getLocation();
            Checks.require(
                live(target.player, target.connection) == p
                    && p.getWorld() == instance.world()
                    && actual.distanceSquared(destination) <= 1e-12
                    && Float.compare(actual.getYaw(), target.yaw) == 0
                    && Float.compare(actual.getPitch(), target.pitch) == 0,
                "Arena player teleport altered by platform");
            p.setVelocity(new org.bukkit.util.Vector());
            p.setFallDistance(0);
          }
          if (p.getGameMode() != GameMode.ADVENTURE) p.setGameMode(GameMode.ADVENTURE);
          syncDefaultEffects(p, target);
          EntityPlayer nativePlayer = ((CraftPlayer) p).getHandle();
          attribute(nativePlayer, GenericAttributes.maxHealth, target.maxHp);
          // Speed I owns the1.2 multiplier; keep the ability speed at its unmodified base.
          boolean speedPerk = !target.waiting && target.life == PlayerSession.LifeState.ALIVE
              && loop.life().player(target.player).loadout.hasPerk("speed");
          movement(nativePlayer.getAttributeInstance(GenericAttributes.MOVEMENT_SPEED),
              speedPerk ? target.walkSpeed / 2.4D : target.walkSpeed / 2D,
              speedPerk, p.isSprinting() && !target.freeze && !target.flying,
              !target.waiting && target.life!=PlayerSession.LifeState.DEAD
                  && bindings.debuffTicks(target.player,"slowness",loop.clock().simulationTick())>0
                  ?bindings.debuffAmplifier(target.player,"slowness",loop.clock().simulationTick()):-1);
          p.setHealthScaled(false);
          health(p,target.hp);
          nativePlayer.setAbsorptionHearts(0);
          float abilitySpeed = speedPerk ? (float) (target.walkSpeed / 1.2D) : target.walkSpeed;
          if (Float.compare(p.getWalkSpeed(), abilitySpeed) != 0) p.setWalkSpeed(abilitySpeed);
          if (p.getAllowFlight() != target.flying) p.setAllowFlight(target.flying);
          if (p.isFlying() != target.flying) p.setFlying(target.flying);
          if ((!target.flying || newSpectator)
              && Float.compare(p.getFlySpeed(), defaultFlySpeed) != 0)
            p.setFlySpeed(defaultFlySpeed);
          p.setFoodLevel(20);
          p.setSaturation(20);
          p.setExhaustion(0);
          ammo(p, target.ammoLevel, target.ammoFraction);
          p.setMaximumAir(300);
          p.setRemainingAir(300);
          p.setFireTicks(target.fireTicks);
          if (target.freeze || target.flying) {
            p.setSprinting(false);
            p.setFallDistance(0);
            if (target.freeze) {
              if (target.life == PlayerSession.LifeState.DOWNED) p.setSneaking(false);
              p.setVelocity(new org.bukkit.util.Vector());
            }
          }
          Checks.require(
              p.getGameMode() == GameMode.ADVENTURE
                  && p.getAllowFlight() == target.flying
                  && p.isFlying() == target.flying
                  && Math.abs(p.getMaxHealth() - target.maxHp) < 1e-6
                  && nativePlayer.getAbsorptionHearts() == 0
                  && Float.compare(p.getWalkSpeed(), abilitySpeed) == 0,
              "Native life projection rejected");
        });
    projectCamera(p, target);
    nativeLife.put(target.player, target.life);
  }

  /** EntityLiving stores health as a float; verify that exact representation, not double epsilon. */
  static void health(Player player,double requested) {
    player.setHealth(requested);
    Checks.require(Double.compare(player.getHealth(),(double)(float)requested)==0,
        "Native player health projection rejected");
  }

  private void syncDefaultEffects(Player p, ArenaPlayerBridge.Projection target) {
    boolean active = !target.waiting && target.life != PlayerSession.LifeState.DEAD;
    PlayerRules rules = active ? loop.life().player(target.player).rules : null;
    int regeneration = active ? loop.life().player(target.player).regenerationAmplifier() : 0;
    int poisonTicks=active?bindings.debuffTicks(target.player,"poison",loop.clock().simulationTick()):0;
    int weaknessTicks=active?bindings.debuffTicks(target.player,"weakness",loop.clock().simulationTick()):0;
    int slowTicks=active?bindings.debuffTicks(target.player,"slowness",loop.clock().simulationTick()):0;
    int slowAmplifier=slowTicks>0?bindings.debuffAmplifier(target.player,"slowness",loop.clock().simulationTick()):0;
    for (org.bukkit.potion.PotionEffect effect : new ArrayList<>(p.getActivePotionEffects())) {
      boolean keep = active && (effect.getType().equals(org.bukkit.potion.PotionEffectType.SPEED)
          && loop.life().player(target.player).loadout.hasPerk("speed") && effect.getAmplifier() == 0
          || effect.getType().equals(org.bukkit.potion.PotionEffectType.SLOW_DIGGING)
          && effect.getAmplifier() == rules.miningFatigueAmplifier
          || effect.getType().equals(org.bukkit.potion.PotionEffectType.REGENERATION)
          && effect.getAmplifier() == regeneration
          || effect.getType().equals(org.bukkit.potion.PotionEffectType.POISON) && poisonTicks>0
          || effect.getType().equals(org.bukkit.potion.PotionEffectType.WEAKNESS) && weaknessTicks>0
          || effect.getType().equals(org.bukkit.potion.PotionEffectType.SLOW) && slowTicks>0 && effect.getAmplifier()==slowAmplifier);
      if (!keep) p.removePotionEffect(effect.getType());
    }
    if (active) {
      if(poisonTicks>0)p.addPotionEffect(new org.bukkit.potion.PotionEffect(
          org.bukkit.potion.PotionEffectType.POISON,poisonTicks,0,false,true),true);
      if(weaknessTicks>0)p.addPotionEffect(new org.bukkit.potion.PotionEffect(
          org.bukkit.potion.PotionEffectType.WEAKNESS,weaknessTicks,0,false,true),true);
      if(slowTicks>0)p.addPotionEffect(new org.bukkit.potion.PotionEffect(
          org.bukkit.potion.PotionEffectType.SLOW,slowTicks,slowAmplifier,false,true),true);
      if (loop.life().player(target.player).loadout.hasPerk("speed")
          && !p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED))
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED,
            Integer.MAX_VALUE, 0, false, false));
      if (!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SLOW_DIGGING))
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOW_DIGGING,
            Integer.MAX_VALUE, rules.miningFatigueAmplifier, false, false));
      if (!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION))
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION,
            Integer.MAX_VALUE, regeneration, false, false));
    }
  }

  private void resetCamera(Player p) {
    DownCamera camera = cameras.get(p.getUniqueId());
    if (camera == null) return;
    if (recovery.connectionGeneration(p) != camera.connection) {
      cameras.remove(p.getUniqueId());
      return;
    }
    EntityPlayer viewer = ((CraftPlayer) p).getHandle();
    viewer.playerConnection.sendPacket(new PacketPlayOutAttachEntity(0, viewer, null));
    // Restore the real player's view before destroying the seat, including room return.
    viewer.playerConnection.sendPacket(new PacketPlayOutCamera(viewer));
    viewer.playerConnection.sendPacket(new PacketPlayOutEntityDestroy(camera.entity.getId()));
    cameras.remove(p.getUniqueId());
  }

  private void projectCamera(Player p, ArenaPlayerBridge.Projection target) {
    DownCamera camera = cameras.get(target.player);
    if (target.life != PlayerSession.LifeState.DOWNED || target.waiting) {
      resetCamera(p);
      return;
    }
    if (camera != null && (camera.connection != target.connection
        || camera.deathGeneration != target.deathGeneration)) {
      resetCamera(p);
      camera = null;
    }
    EntityPlayer viewer = ((CraftPlayer) p).getHandle();
    if (camera == null) {
      // Fixed external viewpoint, behind the original death direction. Only head look rotates.
      PlayerSession session = loop.life().player(target.player);
      double angle = Math.toRadians(session.downYaw());
      Vec3 focus = target.feet.add(new Vec3(0, .55, 0));
      Vec3 eye = target.feet.add(new Vec3(Math.sin(angle) * 3, 2, -Math.cos(angle) * 3));
      MovingObjectPosition hit = viewer.world.rayTrace(
          new Vec3D(focus.x, focus.y, focus.z), new Vec3D(eye.x, eye.y, eye.z), false, true, false);
      if (hit != null && hit.pos != null) {
        Vec3 point = new Vec3(hit.pos.a, hit.pos.b, hit.pos.c);
        Vec3 ray = eye.subtract(focus);
        double length = Math.sqrt(ray.distanceSquared(new Vec3(0, 0, 0)));
        eye = point.subtract(ray.scale(.2 / length));
      }
      EntityArmorStand entity = new EntityArmorStand(viewer.world);
      entity.setInvisible(true);
      entity.setSmall(true);
      entity.setGravity(false);
      entity.n(true); // Marker: no collision/body is shown to this viewer.
      // Marker mounted offset is zero; player riding offset (-.35) plus eye height (1.62)
      // places the passenger eye 1.27 above the seat. Keep vehicle rotation fixed.
      entity.setPositionRotation(eye.x, eye.y - 1.27, eye.z, 0, 0);
      camera = new DownCamera(target.connection, target.deathGeneration, entity);
      // Record before send so a partial write is retired on retry/return.
      cameras.put(target.player, camera);
    }
    EntityArmorStand entity = camera.entity;
    if (!camera.spawned) {
      viewer.playerConnection.sendPacket(new PacketPlayOutSpawnEntityLiving(entity));
      camera.spawned = true;
    }
    if (!camera.attached) {
      // A foreign Camera entity stops 1.8.9 PlayerSP from sending look packets. Riding
      // a client-only stationary seat retains ordinary mouse look on the real player.
      // The server player is never mounted and remains at the authoritative downAnchor.
      viewer.playerConnection.sendPacket(new PacketPlayOutCamera(viewer));
      viewer.playerConnection.sendPacket(new PacketPlayOutAttachEntity(0, viewer, entity));
      camera.attached = true;
    }
  }

  @Override
  public LegacyPacketSender.Frame frame(UUID player, long connection) {
    primary();
    return bindings.frame(player, connection);
  }

  @Override
  public String locale(UUID player) {
    primary();
    return bindings.locale(player);
  }

  @Override
  public void inventory(UiRenderer.Inventory inventory) {
    primary();
    Player p = live(inventory.frame.viewer, inventory.frame.connection);
    Checks.require(
        managed(p) && p.getWorld() == instance.world(), "Stale player inventory projection");
    Checks.require(ui.inventory(inventory), "Native inventory projection unavailable");
  }

  @Override
  public int fireTicks(UUID player, long simulationTick) {
    primary();
    return bindings.fireTicks(player, simulationTick);
  }

  @Override
  public void failed(UUID player, Throwable failure) {
    bindings.failed(player, failure);
  }

  public void released(UUID player, long connection) {
    primary();
    if (Objects.equals(projected.get(player), connection)) {
      Player current = recovery.online(player);
      if (current instanceof CraftPlayer && recovery.connectionGeneration(current) == connection)
        resetCamera(current);
      else cameras.remove(player);
      projected.remove(player);
      nativeLife.remove(player);
      bridge.released(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void disconnected(PlayerQuitEvent event) {
    UUID id = event.getPlayer().getUniqueId();
    Player current = Bukkit.getPlayer(id);
    Long connection = projected.get(id);
    if (connection != null && (current == null || current == event.getPlayer()))
      released(id, connection);
  }

  public boolean released() {
    primary();
    return projected.isEmpty() && nativeLife.isEmpty() && cameras.isEmpty();
  }

  @Override
  public boolean teleport(Player p, Location target) {
    primary();
    Checks.require(
        managed(p)
            && nativeLife.get(p.getUniqueId()) == PlayerSession.LifeState.DEAD
            && p.getGameMode() == GameMode.ADVENTURE
            && p.getAllowFlight()
            && p.getWorld() == instance.world()
            && target.getWorld() == instance.world(),
        "Unmanaged spectator teleport");
    final boolean[] moved = {false};
    mutate(p, () -> moved[0] = p.teleport(target, PlayerTeleportEvent.TeleportCause.PLUGIN));
    return moved[0];
  }

  /** Same-world living group transport; native rejection restores every attempted move. */
  public void transportGroup(List<PlayerSession> passengers,Vec3 destination) {
    primary();
    Checks.require(!passengers.isEmpty(),"Empty transport group");
    Map<PlayerSession,Player> group=new LinkedHashMap<>();Map<Player,Location> before=new LinkedHashMap<>();
    Map<Player,org.bukkit.util.Vector> velocity=new HashMap<>();Map<Player,Float> fall=new HashMap<>();
    for(PlayerSession actor:passengers) {
      Player p=live(actor.id,loop.connectionGeneration(actor.id));
      Checks.require(loop.life().player(actor.id)==actor && actor.connected() && !actor.permanentlyLeft()
          && actor.life()==PlayerSession.LifeState.ALIVE && nativeLife.get(actor.id)==PlayerSession.LifeState.ALIVE
          && managed(p) && p.getWorld()==instance.world() && p.getGameMode()==GameMode.ADVENTURE
          && !p.isFlying() && !p.getAllowFlight() && !group.containsKey(actor),"Invalid native passenger");
      group.put(actor,p);before.put(p,p.getLocation().clone());velocity.put(p,p.getVelocity().clone());fall.put(p,p.getFallDistance());
    }
    List<Player> attempted=new ArrayList<>();
    try {
      for(Map.Entry<PlayerSession,Player> e:group.entrySet()) {
        Player p=e.getValue();Location old=before.get(p);
        Location to=new Location(instance.world(),destination.x,destination.y,destination.z,old.getYaw(),old.getPitch());
        attempted.add(p);mutate(p,()->{
          Checks.require(p.teleport(to,PlayerTeleportEvent.TeleportCause.PLUGIN),"Group teleport refused");
          Checks.require(live(e.getKey().id,loop.connectionGeneration(e.getKey().id))==p
              && p.getWorld()==instance.world() && p.getLocation().distanceSquared(to)<=1e-12,"Group teleport altered");
          p.setVelocity(new org.bukkit.util.Vector());p.setFallDistance(0);
        });
      }
    } catch(RuntimeException failure) {
      Collections.reverse(attempted);
      for(Player p:attempted)try {mutate(p,()->{
        Location old=before.get(p);Checks.require(p.teleport(old,PlayerTeleportEvent.TeleportCause.PLUGIN)
            && p.getWorld()==old.getWorld() && p.getLocation().distanceSquared(old)<=1e-12,"Group rollback refused");
        p.setVelocity(velocity.get(p));p.setFallDistance(fall.get(p));
      });}catch(RuntimeException rollback){failure.addSuppressed(rollback);}
      throw failure;
    }
    // Logical positions change only once all native moves have succeeded.
    for(PlayerSession actor:group.keySet()) {
      actor.move(destination);actor.setSneaking(false);loop.life().cancelRescue(actor.id,"rescue.cancelled");
    }
  }

  @Override
  public void flySpeed(Player p, float speed) {
    primary();
    Checks.require(
        managed(p)
            && nativeLife.get(p.getUniqueId()) == PlayerSession.LifeState.DEAD
            && p.getGameMode() == GameMode.ADVENTURE
            && p.getAllowFlight(),
        "Unmanaged spectator speed");
    mutate(p, () -> p.setFlySpeed(speed));
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void damage(EntityDamageEvent e) {
    if (e.getEntity() instanceof Player && managed((Player) e.getEntity())) e.setCancelled(true);
    if (e instanceof EntityDamageByEntityEvent
        && ((EntityDamageByEntityEvent) e).getDamager() instanceof Player
        && managed((Player) ((EntityDamageByEntityEvent) e).getDamager())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void heal(EntityRegainHealthEvent e) {
    if (e.getEntity() instanceof Player && managed((Player) e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void food(FoodLevelChangeEvent e) {
    if (e.getEntity() instanceof Player && managed((Player) e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void move(PlayerMoveEvent e) {
    Player p = e.getPlayer();
    if (!managed(p) || mutating(p) || bridge == null) return;
    long connection = projected.get(p.getUniqueId());
    Optional<ArenaPlayerBridge.Projection> fixed = bridge.frozen(p.getUniqueId(), connection);
    if (fixed.isPresent()) {
      ArenaPlayerBridge.Projection pose = fixed.get();
      Location wanted = e.getTo();
      if (wanted != null)
        e.setTo(
            new Location(
                instance.world(),
                pose.feet.x,
                pose.feet.y,
                pose.feet.z,
                wanted.getYaw(),
                wanted.getPitch()));
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void teleport(PlayerTeleportEvent e) {
    if (managed(e.getPlayer()) && !mutating(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void mode(PlayerGameModeChangeEvent e) {
    if (managed(e.getPlayer()) && !mutating(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void flight(PlayerToggleFlightEvent e) {
    if (managed(e.getPlayer()) && !mutating(e.getPlayer())) e.setCancelled(true);
  }

  @Override
  public void close() {
    primary();
    Checks.require(released(), "Player bindings still own native projections");
    closed = true;
    HandlerList.unregisterAll(this);
  }
}

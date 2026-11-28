package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.ProtocolLibrary;
import io.github.tirededmaxer.zombies.combat.EnemyCombatService;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.persistence.MatchRecordStore;
import io.github.tirededmaxer.zombies.persistence.RestoreCoordinator;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** One actual native arena graph; no room is ready without its complete presentation owner. */
public final class BukkitArenaGraph implements AutoCloseable {
  public interface Presentation extends BukkitCombatPort.Output {
    /** Installs menu actions and committed business-event consumers against this exact graph. */
    void attach(BukkitArenaGraph graph);

    void serviceTick(long tick);

    boolean resourcesReady();

    void roundStarted(int round, boolean first, long tick);

    void terminate(MatchStateMachine.State outcome, String reason);

    boolean returnPlayers();

    boolean disposeWorld();

    void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock);

    void flushFeedback();

    void rejected(UUID actor, ReasonCode reason);

    void fault(Throwable failure, ArenaEventLoop.Phase phase);

    void nativeSkill(NativeMobPlatform.SkillFrame frame);
    default void prisonSkillEffect(UUID id,String kind,Vec3 from,Vec3 to) {}

    void practice(LegacyPacketSender.Frame frame, boolean fire);

    void windowBroken(WindowService.BreakEvent event);

    void leave(UUID player, boolean playAgain);

    void releasePlayer(Player player);

    String locale(UUID player);

    int fireTicks(UUID player, long simulationTick);

    void failed(UUID player, Throwable error);

    void failed(LegacyPacketSender.Frame frame, Throwable error);

    /** Business/menu ownership release; the graph separately checks its native displays. */
    boolean released();

    void close();
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitRecoveryManager recovery;
  private final BukkitWorldLifecycle.Instance instance;
  private final Presentation presentation;
  private final RegionGraph regions;
  private final TransactionService ledger;
  private final DoorService doors;
  private final LifeStateMachine life;
  private final BukkitUiProjection ui;
  private final NativeMobPlatform nativeMobs;
  private final BukkitCombatPort combatPort;
  private final BukkitEconomyPort economyPort;
  private final ArenaCombatServices combat;
  private final ArenaEconomyServices economy;
  private final ArenaEventLoop loop;
  private final BadBloodEvents badBlood;
  private final BukkitArenaPlayers players;
  private final ArenaPlayerBridge bridge;
  private final ArenaEffectScene effects;
  private final ArenaWeaponEffects weaponEffects;
  private final ArenaMobEffects mobEffects;
  private final BukkitArenaInput input;
  private final BukkitArenaDisplays displays;
  private final BukkitArenaMenus menus;
  private PrisonBuildables prisonBuildables;
  private BukkitPrisonParts prisonParts;
  private BukkitPrisonBoiler prisonBoiler;
  private BukkitPrisonEscape prisonEscape;
  private BukkitPrisonTeleporters prisonTeleporters;
  private BukkitPrisonSkills prisonSkills;
  private final BukkitArenaMessages messages;
  private final BukkitArenaRecords records;
  private long inputSequence;
  private boolean installed, closed;
  private final java.util.logging.Logger logger;
  private String unavailable = "";

  public BukkitArenaGraph(
      JavaPlugin plugin,
      BukkitRecoveryManager recovery,
      BukkitWorldLifecycle worlds,
      BukkitWorldLifecycle.Instance instance,
      ProfileSnapshot profile,
      long seed,
      MatchRecordStore storage,
      Presentation presentation) {
    primary();
    this.logger = plugin.getLogger();
    this.recovery = Objects.requireNonNull(recovery);
    this.instance = Objects.requireNonNull(instance);
    this.presentation = Objects.requireNonNull(presentation);
    Checks.require(
        instance.stage() == BukkitWorldLifecycle.Stage.READY, "Graph requires actual READY world");
    // Native economy guards snapshot interaction substrates during construction. Apply
    // the map scene first, so moved buttons are captured instead of the template's decor.
    if (profile.badBlood != null || profile.id.equals("prison_v1"))
      for (LegacyBlockState block : profile.spatial.sceneBlocks) instance.collision().writeBlock(block);
    regions = new RegionGraph(profile.spatial, instance.collision());
    ledger = new TransactionService();
    doors = new DoorService(profile.spatial, instance.collision(), regions, ledger,
        key->prisonBuildables!=null && prisonBuildables.unlocked(key));
    life = new LifeStateMachine(new LifeEvents());
    ui = new BukkitUiProjection(plugin, new UiBindings());
    NativeMobPlatform createdMobs = null;
    BukkitArenaPlayers createdPlayers = null;
    BukkitArenaInput createdInput = null;
    BukkitArenaDisplays createdDisplays = null;
    BukkitArenaMenus createdMenus = null;
    BukkitArenaMessages createdMessages = null;
    BukkitArenaRecords createdRecords = null;
    try {
      createdMobs =
          new NativeMobPlatform(
              plugin, worlds, instance, profile, regions, presentation::nativeSkill);
      nativeMobs = createdMobs;
      combatPort =
          new BukkitCombatPort(
              recovery, instance, nativeMobs, ui, profile, life, regions, new CombatOutput());
      economyPort = new BukkitEconomyPort(recovery, instance, profile, life, regions, ui);
      economy =
          new ArenaEconomyServices(
              instance.matchId,
              profile,
              life,
              regions,
              instance.collision(),
              ledger,
              seed,
              economyPort,
              economyPort,
              economyPort,
              economyPort,
              new BusinessPublisher(),
              new Services(),key->prisonBuildables!=null&&prisonBuildables.unlocked(key));
      combat =
          new ArenaCombatServices(
              instance.matchId,
              profile,
              seed,
              life,
              instance.collision(),
              new WindowService(profile, instance.collision(), regions),
              combatPort,
              economy);
      loop = new ArenaEventLoop(instance.matchId, profile, seed, life, combat);
      combat.attach(loop);
      combat.windows().attach(loop);
      economy.attach(loop, combat);
      if (profile.badBlood != null) {
        doors.installBarriers();
        badBlood = new BadBloodEvents(profile.badBlood, new BadBloodEvents.Port() {
          public boolean spawnCapacityAvailable() {
            return combat.mobs().childAlive()<profile.mobContent.childCap;
          }
          public void rain() {
            instance.world().setStorm(true);
            instance.world().setWeatherDuration(Integer.MAX_VALUE);
          }
          public void openHall(String region) { doors.unlockAutomatically(region); }
          public Long spawn(String key, BadBloodContent.Spawn spawn, long tick) throws Exception {
            return combat.mobs().spawnEncounter(key, spawn.mob, spawn.feet, tick);
          }
        });
        combat.attachMapEvents(badBlood);
      } else badBlood = null;
      createdPlayers =
          new BukkitArenaPlayers(plugin, recovery, instance, loop, ui, new PlayerBindings());
      players = createdPlayers;
      bridge =
          new ArenaPlayerBridge(
              loop, instance.world().getUID(), regions, instance.collision(), players);
      players.attach(bridge);
      combatPort.attach(loop, combat, economy, players);
      economyPort.attach(loop, economy, combat, players);
      effects = new ArenaEffectScene(loop, new EffectPort());
      weaponEffects =
          new ArenaWeaponEffects(loop, combat, effects, instance.world().getUID(), seed);
      mobEffects = new ArenaMobEffects(loop, combat, effects, instance.world().getUID(), seed);
      combat.attachWeaponEffects(weaponEffects);
      combat.attachMobEffects(mobEffects);
      createdInput = new BukkitArenaInput(plugin, recovery, this, presentation);
      input = createdInput;
      createdDisplays =
          new BukkitArenaDisplays(
              plugin,
              ProtocolLibrary.getProtocolManager(),
              recovery,
              this,
              new BukkitArenaDisplays.Bindings() {
                private com.google.gson.JsonObject stats;
                private long nextStats;

                public com.google.gson.JsonObject leaderboardStatistics() {
                  if (!storage.ready()) return null;
                  long now = loop.clock().serviceTick();
                  if (stats == null || now >= nextStats) {
                    stats = storage.statistics();
                    nextStats = now + 100;
                  }
                  return stats;
                }

                public String locale(UUID player) {
                  return presentation.locale(player);
                }

                public void failed(LegacyPacketSender.Frame frame, Throwable error) {
                  presentation.failed(frame, error);
                }

                public void rejected(UUID player, ReasonCode reason) {
                  presentation.rejected(player, reason);
                }
              });
      displays = createdDisplays;
      createdMenus = new BukkitArenaMenus(this, presentation);
      menus = createdMenus;
      if(profile.prisonParts!=null) {
        prisonParts=new BukkitPrisonParts(instance.matchId,profile.prisonParts,profile.prisonBuildables,
            life,ledger,instance.collision(),regions,new PrisonWorkbenchAccess(profile.prisonWorkbenches,
                instance.collision(),regions),
            at->worlds.allowSpawn(instance.world(),()->(org.bukkit.entity.ArmorStand)instance.world().spawnEntity(
                at,org.bukkit.entity.EntityType.ARMOR_STAND)),seed);
        bindPrisonBuildables(prisonParts.progress());
      }
      createdMessages = new BukkitArenaMessages(this, plugin.getLogger());
      messages = createdMessages;
      if(profile.prisonBoiler!=null) {
        prisonBoiler=new BukkitPrisonBoiler(instance.matchId,profile,life,ledger,instance.collision(),regions,
            combat,economyPort::guardPrisonBoiler);
        combat.attachPrisonBoiler(prisonBoiler.progress());
        economy.shops().bindPrisonBoiler(prisonBoiler.progress());
      }
      if(profile.prisonEscape!=null) {
        prisonEscape=new BukkitPrisonEscape(instance.matchId,profile,life,ledger,instance.collision(),regions,
            combat,economyPort::guardPrisonBoiler,()->economy.shops().powerOn(),seed);
        combat.attachPrisonEscape(prisonEscape.progress());
      }
      if(profile.prisonTeleporters!=null)
        prisonTeleporters=new BukkitPrisonTeleporters(instance.matchId,profile,life,ledger,instance,regions,
            players,economyPort::guardPrisonBoiler,()->economy.shops().powerOn(),seed);
      if(profile.prisonSkillRuntime!=null) {
        prisonSkills=new BukkitPrisonSkills(this,ledger,economyPort::guardPrisonBoiler,combatPort::aim,
            at->worlds.allowSpawn(instance.world(),()->(org.bukkit.entity.ArmorStand)instance.world().spawnEntity(at,org.bukkit.entity.EntityType.ARMOR_STAND)));
        prisonTeleporters.onCharged(prisonSkills::charged);
      }
      if (profile.badBlood != null)
        bridge.hallTrap(() -> combat.enemy().livingWither(),messages::witherEscape);
      createdRecords = new BukkitArenaRecords(this, storage, seed);
      records = createdRecords;
      presentation.attach(this);
      installed = true;
    } catch (RuntimeException failure) {
      if(prisonSkills!=null)try {prisonSkills.close();}catch(RuntimeException cleanup) {failure.addSuppressed(cleanup);}
      if(prisonTeleporters!=null)try {prisonTeleporters.close();}catch(RuntimeException cleanup) {failure.addSuppressed(cleanup);}
      if(prisonEscape!=null)try {prisonEscape.close();}catch(RuntimeException cleanup) {failure.addSuppressed(cleanup);}
      if(prisonBoiler!=null)try {prisonBoiler.close();}catch(RuntimeException cleanup) {failure.addSuppressed(cleanup);}
      if(prisonParts!=null)try {prisonParts.close();}catch(RuntimeException cleanup) {failure.addSuppressed(cleanup);}
      // No admission can occur during construction. Retain every cleanup error on the fault.
      if (createdRecords != null)
        try {
          createdRecords.abandonConstruction(failure);
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      if (createdInput != null)
        try {
          createdInput.close();
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      try {
        presentation.close();
      } catch (RuntimeException e) {
        failure.addSuppressed(e);
      }
      if (createdMenus != null)
        try {
          createdMenus.close();
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      if (createdMessages != null)
        try {
          createdMessages.close();
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      if (createdDisplays != null)
        try {
          createdDisplays.close();
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      if (createdPlayers != null)
        try {
          createdPlayers.close();
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      if (createdMobs != null)
        try {
          createdMobs.close();
        } catch (RuntimeException e) {
          failure.addSuppressed(e);
        }
      try {
        ui.close();
      } catch (RuntimeException e) {
        failure.addSuppressed(e);
      }
      throw failure;
    }
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena graph off owner");
  }

  public ArenaEventLoop loop() {
    return loop;
  }

  public BukkitWorldLifecycle.Instance world() {
    return instance;
  }

  public RegionGraph regions() {
    return regions;
  }

  public DoorService doors() {
    return doors;
  }

  public LifeStateMachine life() {
    return life;
  }

  public ArenaCombatServices combat() {
    return combat;
  }

  public ArenaEconomyServices economy() {
    return economy;
  }

  public BukkitUiProjection ui() {
    return ui;
  }

  public BukkitArenaPlayers players() {
    return players;
  }

  public NativeMobPlatform nativeMobs() {
    return nativeMobs;
  }

  public void meleeContact(UUID actor, int entityId) {
    combatPort.meleeContact(actor, entityId);
  }

  public ArenaPlayerBridge bridge() {
    return bridge;
  }

  public ArenaEffectScene effects() {
    return effects;
  }

  /** Same source proof for scene planning and the final native packet submission. */
  public boolean effectSourceCurrent(EffectRequest request) {
    primary();
    if (instance.world() == null
        || !request.match.equals(instance.matchId)
        || !request.world.equals(instance.world().getUID())) return false;
    if (request.event.startsWith("weapon."))
      return weaponEffects != null && weaponEffects.owns(request);
    if (request.event.startsWith("mob.")) return mobEffects != null && mobEffects.owns(request);
    return messages != null && messages.owns(request);
  }

  public BukkitArenaInput input() {
    return input;
  }

  public BukkitArenaDisplays displays() {
    return displays;
  }

  public String prisonPart(int nativeId) {primary();return prisonParts==null?null:prisonParts.part(nativeId);}
  public Integer targetedPrisonPart(org.bukkit.entity.Player player) {
    primary();if(prisonParts==null)return null;
    org.bukkit.Location eye=player.getEyeLocation();org.bukkit.util.Vector d=eye.getDirection();
    return prisonParts.targeted(new Vec3(eye.getX(),eye.getY(),eye.getZ()),new Vec3(d.getX(),d.getY(),d.getZ()));
  }
  public boolean hasPrisonKey(String key) {primary();return prisonBuildables!=null && prisonBuildables.unlocked(key);}
  public List<HologramRenderer.Model> prisonPartLabels(org.bukkit.entity.Player player) {
    primary();return prisonParts==null?Collections.emptyList():prisonParts.labels(targetedPrisonPart(player),
        id -> "§7"+loop.profile().prisonCrafting.name(id,presentation.locale(player.getUniqueId())));
  }
  public BukkitPrisonSkills prisonSkills(){primary();return prisonSkills;}
  public ReasonCode usePrisonSkill(LegacyPacketSender.Frame frame,UUID request,UUID instance){
    primary();return prisonSkills==null?ReasonCode.INVALID_ITEM:prisonSkills.use(frame,request,instance);
  }
  public String prisonTeleporterAt(BlockPos at){primary();return prisonTeleporters==null?null:prisonTeleporters.target(at);}
  public String prisonTeleporterEntity(int entity){primary();return prisonTeleporters==null?null:prisonTeleporters.target(entity);}
  public PrisonTeleporters prisonTeleporters(){primary();return prisonTeleporters==null?null:prisonTeleporters.progress();}
  public void activatePrisonTeleporter(LegacyPacketSender.Frame frame,String pad,UUID receipt) {
    primary();if(prisonTeleporters==null || !displays.current(frame))return;
    PlayerSession actor=life.player(frame.viewer);if(actor==null)return;
    MatchStateMachine.State state=loop.flow().state();
    TransactionService.Receipt result=prisonTeleporters.progress().activate(receipt,actor,pad,loop.clock().simulationTick(),
        state==MatchStateMachine.State.ROUND_ACTIVE || state==MatchStateMachine.State.INTERMISSION);
    if(result.accepted())life.cancelRescue(actor.id,"rescue.cancelled");
    messages.purchaseRejected(frame,result.reason,null,false);
  }
  public boolean prisonBoilerAt(BlockPos at) {primary();return prisonBoiler!=null && prisonBoiler.target(at);}
  public boolean prisonEscapeAt(BlockPos at) {primary();return prisonEscape!=null && prisonEscape.target(at);}
  public PrisonEscape prisonEscape() {primary();return prisonEscape==null?null:prisonEscape.progress();}
  public void activatePrisonEscape(LegacyPacketSender.Frame frame,UUID receipt) {
    primary();if(prisonEscape==null || !displays.current(frame))return;
    PlayerSession actor=life.player(frame.viewer);if(actor==null)return;
    MatchStateMachine.State state=loop.flow().state();
    TransactionService.Receipt result=prisonEscape.progress().activate(receipt,actor,loop.flow().difficulty(),loop.clock().simulationTick(),
        state==MatchStateMachine.State.ROUND_ACTIVE || state==MatchStateMachine.State.INTERMISSION);
    if(result.accepted())life.cancelRescue(actor.id,"rescue.cancelled");
    messages.prisonRejected(frame,result.reason,"escape");
  }
  public PrisonBoiler prisonBoiler() {primary();return prisonBoiler==null?null:prisonBoiler.progress();}
  public void activatePrisonBoiler(LegacyPacketSender.Frame frame,UUID receipt) {
    primary();if(prisonBoiler==null || !displays.current(frame))return;
    PlayerSession actor=life.player(frame.viewer);if(actor==null)return;
    MatchStateMachine.State state=loop.flow().state();
    TransactionService.Receipt result=prisonBoiler.progress().activate(receipt,actor,loop.clock().simulationTick(),
        state==MatchStateMachine.State.ROUND_ACTIVE || state==MatchStateMachine.State.INTERMISSION);
    if(result.accepted())life.cancelRescue(actor.id,"rescue.cancelled");
    messages.prisonRejected(frame,result.reason,"boiler");
  }
  public boolean prisonPartInput(boolean attack) {primary();return prisonParts!=null && prisonParts.accepts(attack);}
  public void collectPrisonPart(LegacyPacketSender.Frame frame,int entityId,UUID receipt) {
    primary();if(prisonParts==null || !displays.current(frame))return;
    String id=prisonParts.part(entityId);if(id==null)return;
    PlayerSession actor=life.player(frame.viewer);org.bukkit.entity.Player viewer=displays.viewer(frame);
    if(actor==null || viewer==null || viewer.getGameMode()!=org.bukkit.GameMode.ADVENTURE
        || viewer.isFlying() || viewer.getAllowFlight())return;
    MatchStateMachine.State state=loop.flow().state();
    TransactionService.Receipt result=prisonBuildables.collect(receipt,actor,id,
        state==MatchStateMachine.State.ROUND_ACTIVE || state==MatchStateMachine.State.INTERMISSION);
    messages.purchaseRejected(frame,result.reason,null,false);
  }

  /** Called once by Prison's physical-part assembly after its model/input sites are ready. */
  public void bindPrisonBuildables(PrisonBuildables progress) {
    primary();
    Checks.require(prisonBuildables==null && loop.profile().id.equals("prison_v1")
        && progress.matchId().equals(instance.matchId),"Invalid Prison progression binding");
    menus.attachPrisonCrafting(progress,new PrisonWorkbenchAccess(loop.profile().prisonWorkbenches,
        instance.collision(),regions));
    prisonBuildables=progress;
    bridge.bindPrisonBuildables(progress);
  }

  public BukkitArenaMenus menus() {
    return menus;
  }

  public BukkitArenaMessages messages() {
    return messages;
  }

  public void windowBroken(WindowService.BreakEvent event) {
    presentation.windowBroken(event);
  }

  public BukkitArenaRecords records() {
    return records;
  }

  public boolean released() {
    primary();
    return presentation.released()
        && players.released()
        && messages.released()
        && menus.released()
        && displays.released()
        && records.released();
  }

  public String cleanupState() {
    primary();
    return "flow=" + loop.flow().state()
        + " world=" + instance.stage()
        + " presentation=" + presentation.released()
        + " messages=" + messages.released()
        + " menus=" + menus.released()
        + " displays=" + displays.released()
        + " players=" + players.released()
        + " records=" + records.released();
  }

  public long nextInputSequence() {
    primary();
    inputSequence = Math.addExact(inputSequence, 1);
    return inputSequence;
  }

  public boolean ready() {
    primary();
    return readinessFailure().isEmpty();
  }

  public String readinessFailure() {
    primary();
    if (!installed || closed) return "graph";
    if (instance.stage() != BukkitWorldLifecycle.Stage.READY) return "world:" + instance.stage();
    if (!combat.weaponEffectsInstalled() || !combat.mobEffectsInstalled()) return "combat-effects";
    if (!bridge.synchronizedPlayers()) return "player-projection";
    if (!displays.ready()) return "viewer-channel";
    if (!records.ready()) return "records:pending=" + records.pending();
    if (!presentation.resourcesReady()) return "presentation";
    return "";
  }

  public PlayerSession stageWaiting(Player player, ArenaManager.Ticket ticket) throws Exception {
    primary();
    Checks.require(
        ready()
            && player.getUniqueId().equals(ticket.player)
            && recovery.connectionGeneration(player) == ticket.connection
            && ticket.match.equals(loop.matchId()),
        "Foreign native ingress");
    displays.prepare(player, ticket.connection);
    return bridge.stageWaiting(ticket);
  }

  public void stageDead(Player player, ArenaManager.Ticket ticket) throws Exception {
    primary();
    long connection = recovery.connectionGeneration(player);
    Checks.require(
        installed
            && !closed
            && ticket.match.equals(loop.matchId())
            && player.getUniqueId().equals(ticket.player)
            && connection > 0,
        "Foreign native rebind");
    displays.prepare(player, connection);
    bridge.stageDead(ticket.player, connection);
  }

  /** Release native displays before the recovery service restores the original player assets. */
  public void releasePlayer(Player player) {
    primary();
    menus.release(player);
    if (!displays.release(player))
      throw new RestoreCoordinator.PendingCleanup("Native display return still pending");
    presentation.releasePlayer(player);
    long connection = players.ownedConnection(player.getUniqueId());
    if (connection == 0) return;
    players.released(player.getUniqueId(), connection);
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    Checks.require(
        loop.flow().state() == MatchStateMachine.State.DISPOSED && released(),
        "Native arena still owns resources");
    input.close();
    if(prisonSkills!=null)prisonSkills.close();
    if(prisonTeleporters!=null)prisonTeleporters.close();
    if(prisonEscape!=null)prisonEscape.close();
    if(prisonBoiler!=null)prisonBoiler.close();
    if(prisonParts!=null)prisonParts.close();
    if(prisonBuildables!=null)prisonBuildables.terminate();
    weaponEffects.close();
    mobEffects.close();
    effects.close();
    combatPort.close();
    economyPort.close();
    players.close();
    presentation.close();
    messages.close();
    menus.close();
    displays.close();
    records.close();
    ui.close();
    installed = false;
    closed = true;
  }

  private final class EffectPort implements ArenaEffectScene.Port {
    public boolean current(LegacyPacketSender.Frame frame) {
      return displays.current(frame);
    }

    public boolean emitterCurrent(EffectRequest request) {
      return effectSourceCurrent(request);
    }

    public Vec3 feet(LegacyPacketSender.Frame frame) {
      return displays.feet(frame);
    }

    public ArenaEffectScene.Delivery emit(ArenaEffectScene.Emission emission) {
      return displays.effects().emit(emission);
    }

    public void settle(long tick) {
      displays.effects().settle(tick);
    }

    public void failed(LegacyPacketSender.Frame frame, Throwable error) {
      presentation.failed(frame, error);
    }
  }

  private final class BusinessPublisher implements ArenaEconomyServices.Publisher {
    public void publishEconomy(
        List<ShopService.Event> shops,
        List<TeamMachineService.Event> machine,
        List<ChestController.Event> chest,
        List<PowerupController.Event> powerups) {
      records.economy(shops, machine, chest, powerups);
      messages.economy(shops, machine, chest, powerups);
    }
  }

  private final class LifeEvents implements LifeStateMachine.Events {
    public void event(String event, UUID actor, UUID target) {
      throw new IllegalStateException("Production life events require frozen metadata");
    }

    public long connection(UUID player) {
      return loop == null ? 0 : Math.max(0, loop.connectionGeneration(player));
    }

    public long simulationTick() {
      return loop == null ? 0 : loop.clock().simulationTick();
    }

    public void committed(LifeStateMachine.LifeEvent event) {
      records.life(event);
      messages.life(event);
    }
  }

  private final class CombatOutput implements BukkitCombatPort.Output {
    public void publish(
        List<MobLifecycleService.Event> mobs,
        List<ArenaCombatServices.HitEvent> hits,
        List<EnemyCombatService.DamageEvent> damage,
        List<BukkitCombatPort.Trace> traces) {
      records.combat(mobs, hits, damage);
      messages.combat(mobs, hits, damage);
      presentation.publish(mobs, hits, damage, traces);
    }
  }

  private final class PlayerBindings implements BukkitArenaPlayers.Bindings {
    public LegacyPacketSender.Frame frame(UUID player, long connection) {
      return displays == null ? null : displays.frame(player, connection);
    }

    public String locale(UUID player) {
      return presentation.locale(player);
    }

    public int fireTicks(UUID player, long tick) {
      return presentation.fireTicks(player, tick);
    }

    public int debuffTicks(UUID player,String kind,long tick) {
      return combat.enemy().debuffTicks(player,kind,tick);
    }
    public int debuffAmplifier(UUID player,String kind,long tick) {
      return kind.equals("slowness")?combat.enemy().slownessAmplifier(player,tick):0;
    }

    public void failed(UUID player, Throwable error) {
      presentation.failed(player, error);
    }
  }

  private final class UiBindings implements BukkitUiProjection.Bindings {
    public Player viewer(LegacyPacketSender.Frame frame) {
      return displays == null ? null : displays.viewer(frame);
    }

    public boolean current(Player player, LegacyPacketSender.Frame frame) {
      return displays != null && displays.nativeCurrent(player, frame);
    }

    public boolean managed(Player player) {
      return displays != null && displays.managed(player);
    }

    public boolean menuAllowed(Player player, UiRenderer.Menu menu) {
      return current(player, menu.frame) && menus != null && menus.allowed(player, menu);
    }

    public void submit(UiMenuSessions.Intent intent) {
      menus.submit(intent);
    }

    public long nextInputSequence() {
      return BukkitArenaGraph.this.nextInputSequence();
    }

    public void expired(UiRenderer.Menu menu) {
      menus.expired(menu);
    }

    public void failed(LegacyPacketSender.Frame frame, Throwable error) {
      presentation.failed(frame, error);
    }
  }

  private final class Services implements ArenaEventLoop.Services {
    public void serviceTick(long tick) {
      displays.serviceTick(tick);
      messages.serviceTick();
      presentation.serviceTick(tick);
    }

    public void capturePlayers() {
      bridge.capture();
      input.capture();
      combatPort.captureSwings();
    }

    public boolean resourcesReady() {
      String failure = readinessFailure();
      if (loop.flow().active() && !failure.equals(unavailable)) {
        logger.warning("match=" + loop.matchId() + " round=" + loop.flow().round()
            + " simulationTick=" + loop.clock().simulationTick()
            + " resources=" + (failure.isEmpty() ? "recovered" : failure));
      }
      unavailable = failure;
      return failure.isEmpty();
    }

    public Map<UUID, Vec3> safeSpawnPositions(Collection<PlayerSession> players, int round) {
      return bridge.spawnPositions(players);
    }

    public void roundStarted(int round, boolean first, long tick) {
      if(first && prisonBoiler!=null)prisonBoiler.start();
      if(first && prisonParts!=null)prisonParts.start();
      try {
        bridge.roundStarted(first);
      } catch (Exception failure) {
        throw new IllegalStateException("Native round player projection failed", failure);
      }
      records.roundStarted(round, first, tick);
      messages.roundStarted(round, tick);
      presentation.roundStarted(round, first, tick);
    }

    public void roundCleared(int round, boolean terminal, long tick) {
      records.roundCleared(round, terminal, tick);
      messages.roundCleared(round, terminal, tick);
    }

    public void roundSkipped(int nextRound, long tick) {
      records.adminIntervention();
      messages.resetRoundMarkers();
    }

    public RoundScheduler.Spawner spawner() {
      throw new IllegalStateException("Native spawning belongs to combat");
    }

    public void expireNonPeriodic(long tick) {} // Combat/economy own all timed gameplay effects.

    public void combat(long tick, boolean active) {if(prisonSkills!=null)prisonSkills.combat(tick,active);}

    public void repair(long tick) {}

    public void world(long tick, boolean active) {
      if(prisonBoiler!=null && !loop.adminPaused())prisonBoiler.tickHazard(tick);
      if(prisonTeleporters!=null)prisonTeleporters.progress().tick(tick);
      if (badBlood != null) badBlood.tick(regions.opened(), economy.shops().powerOn(), active, tick);
    }

    public int childAlive() {
      return combat.childAlive();
    }

    public int queuedChildren() {
      return combat.queuedChildren();
    }

    public int damagingProjectiles() {
      return 0; // All damaging projectiles belong to ArenaCombatServices.
    }

    public boolean migrationComplete() {
      return true; // ArenaEconomyServices adds its authoritative chest migration condition.
    }

    public void terminate(MatchStateMachine.State outcome, String reason) {
      if(prisonSkills!=null)prisonSkills.close();
    if(prisonTeleporters!=null)prisonTeleporters.close();
    if(prisonEscape!=null)prisonEscape.close();
      if(prisonBoiler!=null)prisonBoiler.close();
      if(prisonParts!=null)prisonParts.close();
    if(prisonBuildables!=null)prisonBuildables.terminate();
      logger.log(outcome == MatchStateMachine.State.ABORTED
              ? java.util.logging.Level.WARNING : java.util.logging.Level.INFO,
          "match=" + loop.matchId() + " profile=" + loop.profile().id
              + " round=" + loop.flow().round() + " simulationTick=" + loop.clock().simulationTick()
              + " outcome=" + outcome + " reason=" + reason + " resources=" + unavailable);
      if (badBlood != null) badBlood.terminate();
      records.terminate(outcome, reason);
      presentation.terminate(outcome, reason);
    }

    public boolean returnPlayers() {
      return presentation.returnPlayers();
    }

    public boolean disposeWorld() {
      // Native entities/type aliases can release before a slow final-result acknowledgement.
      // close retains failed removals and refuses to release aliases while a native body remains.
      nativeMobs.close();
      return presentation.disposeWorld();
    }

    public void publish(List<MatchStateMachine.Transition> transitions, ArenaClock clock) {
      RuntimeException failure = null;
      boolean appearanceCaptured = false;
      // Capture corpse appearance and own output before replacing native ghost inventories.
      try {
        displays.captureBodies();
        appearanceCaptured = true;
      } catch (RuntimeException e) {
        failure = e;
      }
      try {
        messages.transitions(transitions);
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        if(prisonSkills!=null)prisonSkills.publish(presentation);
        messages.buildables(prisonBuildables);
        messages.boiler(prisonBoiler());
        messages.electrocution(prisonBoiler==null?null:prisonBoiler.electricity());
        messages.escape(prisonEscape());
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        messages.world(records);
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        messages.publish();
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        records.publish(transitions, clock);
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        presentation.publish(transitions, clock);
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        menus.publish();
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        displays.publish();
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        if (appearanceCaptured) bridge.publish();
      } catch (Exception e) {
        RuntimeException error =
            e instanceof RuntimeException
                ? (RuntimeException) e
                : new IllegalStateException("Player projection failed", e);
        if (failure == null) failure = error;
        else failure.addSuppressed(error);
      }
      try {
        List<LegacyPacketSender.Frame> frames = new ArrayList<>();
        for (PlayerSession player : life.players()) {
          long connection = loop.connectionGeneration(player.id);
          if (player.connected() && !player.permanentlyLeft() && connection > 0) {
            LegacyPacketSender.Frame frame = displays.frame(player.id, connection);
            if (frame != null) frames.add(frame);
          }
        }
        effects.publish(frames);
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        presentation.flushFeedback();
      } catch (RuntimeException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      if (failure != null) throw failure;
    }

    public void rejected(UUID actor, ReasonCode reason) {
      presentation.rejected(actor, reason);
    }

    public void fault(Throwable failure, ArenaEventLoop.Phase phase) {
      presentation.fault(failure, phase);
    }
  }
}

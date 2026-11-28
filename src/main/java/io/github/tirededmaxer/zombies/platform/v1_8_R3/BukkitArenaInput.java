package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.*;
import org.bukkit.plugin.Plugin;

/** Cancel vanilla actions and queue only server-identified operations into the actual arena. */
public final class BukkitArenaInput implements Listener, AutoCloseable {
  private static final Set<MatchStateMachine.State> PLAY =
      EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION);
  private static final Set<MatchStateMachine.State> WAIT =
      EnumSet.of(MatchStateMachine.State.WAITING, MatchStateMachine.State.COUNTDOWN);
  private static final Set<MatchStateMachine.State> ALL =
      EnumSet.allOf(MatchStateMachine.State.class);
  private final Thread owner = Thread.currentThread();
  private final BukkitRecoveryManager recovery;
  private final BukkitArenaGraph graph;
  private final BukkitArenaGraph.Presentation presentation;
  private final Map<UUID, Boolean> rescueNear = new HashMap<>();
  private final Map<UUID, Long> attemptRevision = new HashMap<>();
  private final Set<UUID> cancellingGesture = new HashSet<>();
  private final Map<UUID, Long> blockActivations = new HashMap<>();
  private boolean closed;

  public BukkitArenaInput(
      Plugin plugin,
      BukkitRecoveryManager recovery,
      BukkitArenaGraph graph,
      BukkitArenaGraph.Presentation presentation) {
    this.recovery = Objects.requireNonNull(recovery);
    this.graph = Objects.requireNonNull(graph);
    this.presentation = Objects.requireNonNull(presentation);
    Bukkit.getPluginManager().registerEvents(this, Objects.requireNonNull(plugin));
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena input off owner");
  }

  private LegacyPacketSender.Frame owned(Player p) {
    primary();
    long connection = recovery.connectionGeneration(p);
    if (closed || connection <= 0 || graph.players().ownedConnection(p.getUniqueId()) != connection)
      return null;
    LegacyPacketSender.Frame f = graph.players().frame(p.getUniqueId(), connection);
    return f != null && graph.players().owns(p, f) ? f : null;
  }

  private boolean queue(
      LegacyPacketSender.Frame f,
      String source,
      Set<MatchStateMachine.State> allowed,
      boolean safety,
      Runnable action) {
    if (!graph.loop().currentConnection(f.viewer, f.connection)) return false;
    return graph
        .loop()
        .submit(
            f.viewer,
            graph.nextInputSequence(),
            f.connection,
            source,
            allowed,
            safety,
            () -> {
              if (!safety && !graph.players().poseCurrent(f)) {
                result(f, ReasonCode.WRONG_STATE);
                return;
              }
              action.run();
            });
  }

  private String gesture(LegacyPacketSender.Frame f, String action) {
    return "native/" + f.connection + "/" + action + "/" + graph.loop().clock().serviceTick();
  }

  private PlayerSession actor(LegacyPacketSender.Frame f) {
    for (PlayerSession p : graph.life().players()) if (p.id.equals(f.viewer)) return p;
    return null;
  }

  private void result(LegacyPacketSender.Frame f, ReasonCode reason) {
    graph.messages().rejected(f, reason, null, false);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void interact(PlayerInteractEvent event) {
    // Bukkit classifies block/air clicks. Right-click activation also emits arm swings.
    Player p = event.getPlayer();
    LegacyPacketSender.Frame f = owned(p);
    if (f == null) return;
    event.setCancelled(true);
    if (event.getAction() == Action.PHYSICAL) return;
    boolean right =
        event.getAction() == Action.RIGHT_CLICK_AIR
            || event.getAction() == Action.RIGHT_CLICK_BLOCK;
    if (collectTargetedPart(p,f,!right)) return;
    if (right && useRightTool(p, f)) return;
    if (right && event.getClickedBlock() != null) {
      org.bukkit.block.BlockState state = event.getClickedBlock().getState();
      Material type = state.getType();
      boolean opens = state.getData() instanceof org.bukkit.material.Openable
          && type != Material.IRON_DOOR_BLOCK && type != Material.IRON_TRAPDOOR;
      boolean activates = state instanceof org.bukkit.inventory.InventoryHolder || opens
          || type == Material.ENDER_CHEST || type == Material.WORKBENCH || type == Material.LEVER
          || type == Material.STONE_BUTTON || type == Material.WOOD_BUTTON || type == Material.BED_BLOCK
          || type == Material.ENCHANTMENT_TABLE || type == Material.ANVIL || type == Material.BEACON
          || type == Material.CAKE_BLOCK || type == Material.DRAGON_EGG || type == Material.NOTE_BLOCK
          || state instanceof org.bukkit.block.Jukebox && ((org.bukkit.block.Jukebox) state).isPlaying();
      if (activates && !p.isSneaking())
        blockActivations.put(f.viewer, graph.loop().clock().serviceTick());
      BlockPos at =
          new BlockPos(
              event.getClickedBlock().getX(),
              event.getClickedBlock().getY(),
              event.getClickedBlock().getZ());
      String target = blockTarget(at);
      if (target != null) {
        interact(f, target);
        return;
      }
    }
    useItem(p, f, right);
  }

  /** Adventure clients swing at solid blocks without sending a block-dig packet. */
  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void animation(PlayerAnimationEvent event) {
    LegacyPacketSender.Frame frame = owned(event.getPlayer());
    if (frame == null) return;
    Long activation = blockActivations.remove(frame.viewer);
    if (activation != null && graph.loop().clock().serviceTick() - activation <= 1) return;
    Optional<ItemView> item = graph.ui().item(frame, event.getPlayer().getInventory().getHeldItemSlot());
    if (item.isPresent() && item.get().identity.kind == ItemView.Kind.WEAPON
        && !graph.loop().profile().weapon(item.get().weapon).melee())
      useItem(event.getPlayer(), frame, false);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void attack(EntityDamageByEntityEvent event) {
    if (!(event.getDamager() instanceof Player)) return;
    Player p = (Player) event.getDamager();
    LegacyPacketSender.Frame f = owned(p);
    if (f == null) return;
    event.setCancelled(true);
    useItem(p, f, false);
    meleeContact(p, f, event.getEntity().getEntityId());
  }

  public void virtualInteraction(Player p, int entityId, boolean attack) {
    LegacyPacketSender.Frame f = owned(p);
    if (f == null) return;
    if (collectTargetedPart(p,f,attack)) return;
    String pad=graph.prisonTeleporterEntity(entityId);
    if(pad!=null && !attack){if(!useRightTool(p,f))interact(f,"prison/teleporter/"+pad);return;}
    if(graph.prisonPart(entityId)!=null) {
      if(graph.prisonPartInput(attack)) {
        UUID receipt=UUID.randomUUID();
        queue(f,gesture(f,"prison/part/"+entityId),PLAY,false,()->graph.collectPrisonPart(f,entityId,receipt));
      }
      return;
    }
    String target = graph.displays().interaction(f, entityId);
    if (graph.displays().leaderboardClick(f, target)) return;
    if (attack) {
      useItem(p, f, false);
      meleeContact(p, f, entityId);
      return;
    }
    if (useRightTool(p, f)) return;
    if ("practice.dummy".equals(target)) useItem(p, f, true);
    else if (target != null) {
      ShopContent.Product product = graph.loop().profile().shops.products.get(target);
      if (product == null || product.kind != ShopContent.Kind.PERK) interact(f, target);
    } else {
      Optional<ItemView> held=graph.ui().item(f,p.getInventory().getHeldItemSlot());
      if(held.isPresent()&&held.get().identity.kind==ItemView.Kind.SKILL)useItem(p,f,true);
    }
  }

  private boolean collectTargetedPart(Player player,LegacyPacketSender.Frame frame,boolean attack) {
    if(!graph.prisonPartInput(attack))return false;
    Integer entity=graph.targetedPrisonPart(player);if(entity==null)return false;
    UUID receipt=UUID.randomUUID();
    queue(frame,gesture(frame,"prison/part/"+entity),PLAY,false,
        ()->graph.collectPrisonPart(frame,entity,receipt));
    return true;
  }

  private void meleeContact(Player p, LegacyPacketSender.Frame f, int entityId) {
    Optional<ItemView> held = graph.ui().item(f, p.getInventory().getHeldItemSlot());
    if (held.isPresent() && held.get().identity.kind == ItemView.Kind.WEAPON
        && graph.loop().profile().weapon(held.get().weapon).melee()) return;
    queue(f, gesture(f, "melee/contact"), PLAY, false,
        () -> graph.meleeContact(f.viewer, entityId));
  }

  private String blockTarget(BlockPos at) {
    String pad=graph.prisonTeleporterAt(at);if(pad!=null)return "prison/teleporter/"+pad;
    if(graph.prisonEscapeAt(at))return "prison/escape";
    if(graph.prisonBoilerAt(at))return "prison/boiler";
    SpatialDefinition s = graph.loop().profile().spatial;
    for (SpatialDefinition.Interaction i : s.interactions.values())
      if (i.clickBlocks.contains(at)) return i.id;
    String workbench=graph.menus().workbenchAt(at);
    if(workbench!=null)return "workbench/"+workbench;
    for (SpatialDefinition.ChestSite site : s.chestSites.values())
      for (LegacyBlockState state : site.blocks) if (state.position.equals(at)) return site.id;
    for (SpatialDefinition.Door d : s.doors.values())
      if (d.purchasable)
        for (LegacyBlockState state : d.closed) if (state.position.equals(at)) return d.id;
    return null;
  }

  private void interact(LegacyPacketSender.Frame f, String target) {
    PlayerSession p = actor(f);
    if (p == null || p.life() != PlayerSession.LifeState.ALIVE) {
      result(f, ReasonCode.NOT_ALIVE);
      return;
    }
    boolean claimPrize = target.endsWith("#claim");
    String targetId = claimPrize ? target.substring(0, target.length() - 6) : target;
    UUID request = UUID.randomUUID();
    long revision = graph.regions().revision();
    SpatialDefinition s = graph.loop().profile().spatial;
    if(target.startsWith("prison/teleporter/")) {
      queue(f,gesture(f,target),PLAY,false,()->graph.activatePrisonTeleporter(f,target.substring(18),request));
    } else if(target.equals("prison/escape")) {
      queue(f,gesture(f,"prison/escape"),PLAY,false,()->graph.activatePrisonEscape(f,request));
    } else if(target.equals("prison/boiler")) {
      queue(f,gesture(f,"prison/boiler"),PLAY,false,()->graph.activatePrisonBoiler(f,request));
    } else if(target.startsWith("workbench/")) {
      queue(f,gesture(f,"crafting/"+target),PLAY,false,()->
          graph.messages().rejected(f,graph.menus().openCrafting(f,target.substring(10)),null,false));
    } else if (s.doors.containsKey(target)) {
      queue(
          f,
          gesture(f, "door/" + target),
          PLAY,
          false,
          () -> {
            if (!graph.displays().current(f)) {
              result(f, ReasonCode.STALE_SESSION);
              return;
            }
            Player nativePlayer = recovery.online(f.viewer);
            if (nativePlayer == null
                || nativePlayer.getGameMode() != GameMode.ADVENTURE
                || nativePlayer.isFlying()
                || nativePlayer.getAllowFlight()) {
              result(f, ReasonCode.NOT_ACCESSIBLE);
              return;
            }
            TransactionService.Receipt receipt =
                graph
                    .doors()
                    .open(
                        request,
                        p,
                        target,
                        PLAY.contains(graph.loop().flow().state()),
                        f.connection,
                        graph.loop().clock().simulationTick());
            if (receipt.accepted()) graph.life().cancelRescue(p.id, "rescue.cancelled");
            graph.messages().doorRejected(f,receipt.reason,s.doors.get(target));
          });
    } else if (target.equals(graph.loop().profile().teamMachine.id)) {
      queue(
          f,
          gesture(f, "team"),
          PLAY,
          false,
          () ->
              graph
                  .messages()
                  .rejected(f, graph.menus().open(f, UiContent.MenuType.TEAM), null, true));
    } else if (s.chestSites.containsKey(targetId)) {
      ChestController chest = graph.economy().chest();
      ChestController.Action action =
          claimPrize ? ChestController.Action.CLAIM : ChestController.Action.OPEN;
      UUID transaction =
          action == ChestController.Action.CLAIM && chest.transaction() != null
              ? chest.transaction().receipt
              : null;
      long generation = chest.generation();
      if (action == ChestController.Action.CLAIM && transaction == null) return;
      queue(
          f,
          gesture(f, "chest/" + target),
          PLAY,
          false,
          () ->
              graph.messages().chestRejected(
                  f,
                  graph
                      .economy()
                      .chest(
                          new ChestController.Request(
                              request,
                              f.match,
                              f.viewer,
                              f.connection,
                              targetId,
                              generation,
                              action,
                              transaction))
                      .reason, action == ChestController.Action.OPEN, targetId));
    } else {
      ShopContent.Product product = graph.loop().profile().shops.products.get(target);
      if (product == null) return;
      ShopService.Action action;
      switch (product.kind) {
        case SKILL:
          action=ShopService.Action.BUY_SKILL;
          break;
        case WEAPON:
          action = ShopService.Action.BUY_WEAPON;
          break;
        case ARMOR:
          action = ShopService.Action.BUY_ARMOR;
          break;
        case PERK:
          action = ShopService.Action.BUY_PERK;
          break;
        case POWER:
          action = ShopService.Action.POWER_ON;
          break;
        case UPGRADE:
          action = ShopService.Action.UPGRADE;
          break;
        default:
          throw new IllegalArgumentException("Unknown native product");
      }
      Player viewer = recovery.online(f.viewer);
      Optional<ItemView> hand =
          viewer == null
              ? Optional.empty()
              : graph.ui().item(f, viewer.getInventory().getHeldItemSlot());
      UUID weapon =
          hand.isPresent() && hand.get().identity.kind == ItemView.Kind.WEAPON
              ? hand.get().identity.instance
              : null;
      queue(
          f,
          gesture(f, "shop/" + target),
          PLAY,
          false,
          () ->
              graph
                  .messages()
                  .rejected(
                      f,
                      graph
                          .economy()
                          .shop(
                              new ShopService.Request(
                                  request,
                                  f.match,
                                  f.viewer,
                                  f.connection,
                                  action,
                                  target,
                                  weapon,
                                  null,
                                  revision))
                          .reason,
                      product,
                      false));
    }
  }

  private boolean useRightTool(Player p, LegacyPacketSender.Frame f) {
    Optional<ItemView> held = graph.ui().item(f, p.getInventory().getHeldItemSlot());
    if (!held.isPresent() || held.get().identity.kind != ItemView.Kind.TOOL) return false;
    useItem(p, f, true);
    return true;
  }

  private void useItem(Player p, LegacyPacketSender.Frame f, boolean right) {
    int slot = p.getInventory().getHeldItemSlot();
    Optional<ItemView> shown = graph.ui().item(f, slot);
    if (!shown.isPresent()) return;
    ItemView item = shown.get();
    if (item.identity.kind == ItemView.Kind.WEAPON) {
      WeaponDefinition weapon = graph.loop().profile().weapon(item.weapon);
      if (graph.loop().adminPaused() && (right || weapon.melee())) return;
      if (weapon.melee() && right) return;
      boolean reload = !weapon.melee() && !right;
      UUID request = UUID.randomUUID();
      queue(
          f,
          gesture(f, right ? "right" : "left"),
          PLAY,
          false,
          () -> {
            WeaponCombatService.Result r =
                reload
                    ? graph.combat().reload(request, f.viewer, f.connection, item.identity.instance)
                    : graph.combat().fire(request, f.viewer, f.connection, item.identity.instance);
            if (r.reason == ReasonCode.COOLDOWN) return;
            PlayerSession session = actor(f);
            WeaponInstance current = session == null ? null : session.loadout.selectedWeapon();
            if (current != null && current.id.equals(item.identity.instance)
                && current.definition.melee() && r.reason == ReasonCode.OCCUPIED) return;
            if (current != null && current.id.equals(item.identity.instance)
                && current.reloadEndTick() >= 0
                && (r.reason == ReasonCode.WRONG_STATE || r.reason == ReasonCode.OCCUPIED)) return;
            result(f, r.reason);
          });
    } else if(right && item.identity.kind==ItemView.Kind.SKILL) {
      UUID request=UUID.randomUUID();
      queue(f,gesture(f,"skill/right"),PLAY,false,()->result(f,graph.usePrisonSkill(f,request,item.identity.instance)));
    } else if (right && item.identity.kind == ItemView.Kind.BOOK) {
      queue(
          f,
          gesture(f, "book"),
          WAIT,
          false,
          () -> result(f, graph.displays().books().open(f, presentation.locale(f.viewer))));
    } else if (item.identity.kind == ItemView.Kind.PRACTICE) {
      queue(
          f,
          gesture(f, right ? "practice/fire" : "practice/reload"),
          WAIT,
          false,
          () -> presentation.practice(f, right));
    } else if (right && item.identity.kind == ItemView.Kind.TOOL) {
      PlayerSession player = actor(f);
      if (player == null) return;
      UiContent.InventoryState state =
          player.life() == PlayerSession.LifeState.DEAD
              ? UiContent.InventoryState.DEAD_SPECTATOR
              : UiContent.InventoryState.WAITING;
      String role = graph.loop().profile().ui.inventory(state).get(slot);
      String tool = role.contains(":") ? role.substring(role.indexOf(':') + 1) : "";
      if (tool.equals("return_lobby") || tool.equals("play_again")) {
        presentation.leave(f.viewer, tool.equals("play_again"));
        return;
      }
      queue(
          f,
          gesture(f, "tool/" + tool),
          tool.equals("difficulty") ? WAIT : ALL,
          false,
          () -> {
            if (!graph.displays().current(f)) return;
            if (tool.equals("difficulty"))
              result(f, graph.menus().open(f, UiContent.MenuType.DIFFICULTY));
            else if (player.life() == PlayerSession.LifeState.DEAD) {
              if (tool.equals("teleporter"))
                result(f, graph.menus().open(f, UiContent.MenuType.TELEPORT));
              else if (tool.equals("spectator_settings"))
                result(f, graph.menus().open(f, UiContent.MenuType.SPECTATOR_SETTINGS));
            }
          });
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void held(PlayerItemHeldEvent event) {
    LegacyPacketSender.Frame f = owned(event.getPlayer());
    if (f == null) return;
    PlayerSession p = actor(f);
    if (p == null || p.life() == PlayerSession.LifeState.DOWNED) {
      event.setCancelled(true);
      return;
    }
    if (!PLAY.contains(graph.loop().flow().state()) || p.life() != PlayerSession.LifeState.ALIVE)
      return;
    int slot = event.getNewSlot();
    queue(
        f,
        "native/slot/" + graph.nextInputSequence(),
        PLAY,
        false,
        () -> {
          WeaponInstance old = p.loadout.selectedWeapon();
          ReasonCode reason = p.loadout.select(slot);
          if (reason == ReasonCode.OK && old != null && p.loadout.selectedWeapon() != old)
            graph.combat().weapons().cancelInstance(old.id);
          result(f, reason);
        });
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void sneak(PlayerToggleSneakEvent event) {
    LegacyPacketSender.Frame f = owned(event.getPlayer());
    if (f == null || !PLAY.contains(graph.loop().flow().state())) return;
    if (!event.isSneaking()) {
      rescueNear.put(f.viewer, false);
      cancelGesture(f, "sneak", true);
      return;
    }
    Location at = event.getPlayer().getLocation();
    Vec3 feet = new Vec3(at.getX(), at.getY(), at.getZ());
    rescueNear.put(f.viewer, nearRescue(feet));
    queueAttempt(f, "sneak", feet);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void move(PlayerMoveEvent event) {
    if (event instanceof PlayerTeleportEvent
        || event.getTo() == null
        || !event.getPlayer().isSneaking()) return;
    LegacyPacketSender.Frame f = owned(event.getPlayer());
    if (f == null || !PLAY.contains(graph.loop().flow().state())) return;
    Location at = event.getTo();
    Vec3 feet = new Vec3(at.getX(), at.getY(), at.getZ());
    PlayerSession rescuer = actor(f);
    if (rescuer != null && rescuer.rescueTarget() != null) {
      PlayerSession target = graph.life().player(rescuer.rescueTarget());
      if (target.life() == PlayerSession.LifeState.DOWNED
          && feet.distanceSquared(target.downAnchor()) > target.rules.radiusSquared) {
        rescueNear.put(f.viewer, false);
        cancelGesture(f, "range", false);
      }
    }
    boolean near = nearRescue(feet);
    boolean before = rescueNear.getOrDefault(f.viewer, false);
    rescueNear.put(f.viewer, near);
    if (near && !before) queueAttempt(f, "enter", feet);
  }

  private boolean nearRescue(Vec3 feet) {
    return nearestRescue(feet) != null;
  }

  private PlayerSession nearestRescue(Vec3 feet) {
    PlayerSession chosen = null;
    double distance = Double.POSITIVE_INFINITY;
    for (PlayerSession target : graph.life().players())
      if (target.connected() && target.life() == PlayerSession.LifeState.DOWNED) {
        double candidate = feet.distanceSquared(target.downAnchor());
        if (candidate <= target.rules.radiusSquared
            && (candidate < distance
                || candidate == distance
                    && chosen != null
                    && target.id.toString().compareTo(chosen.id.toString()) < 0)) {
          chosen = target;
          distance = candidate;
        }
      }
    return chosen;
  }

  private void queueAttempt(LegacyPacketSender.Frame f, String source, Vec3 feet) {
    PlayerSession target = nearestRescue(feet);
    // A Shift edge while another owner is still rescuing cannot become a later takeover.
    if (target != null && target.rescueOwner() != null
        && !target.rescueOwner().equals(f.viewer)
        && !cancellingGesture.contains(target.rescueOwner())) return;
    long revision = attemptRevision.getOrDefault(f.viewer, 0L);
    queue(
        f,
        gesture(f, "attempt/" + source + "/" + revision),
        PLAY,
        false,
        () -> {
          if (revision != attemptRevision.getOrDefault(f.viewer, 0L)) return;
          PlayerSession p = actor(f);
          if (p == null || !p.sneaking() || p.life() != PlayerSession.LifeState.ALIVE) return;
          ReasonCode rescue =
              graph.life().attemptRescue(p.id, graph.loop().clock().simulationTick());
          if (rescue == ReasonCode.OK || rescue == ReasonCode.OCCUPIED) return;
          repair(p);
        });
  }

  private void cancelGesture(LegacyPacketSender.Frame f, String source, boolean repair) {
    // Preserve release/exit edges even if the player presses Shift or returns before P1 sampling.
    attemptRevision.merge(f.viewer, 1L, Math::addExact);
    cancellingGesture.add(f.viewer);
    queue(
        f,
        gesture(f, "cancel/" + source),
        ALL,
        true,
        () -> {
          cancellingGesture.remove(f.viewer);
          PlayerSession p = actor(f);
          if (p == null) return;
          graph.life().cancelRescue(p.id, "rescue.cancelled");
          if (repair) graph.combat().windows().cancelPlayer(p.id);
        });
  }

  private void repair(PlayerSession p) {
    if (!p.sneaking() || p.rescueTarget() != null || p.life() != PlayerSession.LifeState.ALIVE)
      return;
    List<SpatialDefinition.Window> windows =
        new ArrayList<>(graph.loop().profile().spatial.windows.values());
    windows.sort(
        Comparator.comparingDouble(
                (SpatialDefinition.Window w) -> p.feet().distanceSquared(w.landing))
            .thenComparing(w -> w.id));
    for (SpatialDefinition.Window window : windows)
      if (graph
                  .combat()
                  .windows()
                  .claimRepair(window.id, p, graph.combat().mobs().hostiles().values())
              == ReasonCode.OK) return;
  }

  /** P1 uses the captured native pose. Walking into a repair radius needs no second Shift press. */
  public void capture() {
    primary();
    if (closed || !PLAY.contains(graph.loop().flow().state())) return;
    for (PlayerSession p : graph.life().players()) {
      if (!p.connected()
          || p.permanentlyLeft()
          || !p.sneaking()
          || p.life() != PlayerSession.LifeState.ALIVE) continue;
      if (!nearRescue(p.feet())) rescueNear.put(p.id, false);
      LegacyPacketSender.Frame f =
          graph.players().frame(p.id, graph.loop().connectionGeneration(p.id));
      if (f != null) queue(f, gesture(f, "repair"), PLAY, false, () -> repair(p));
    }
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    HandlerList.unregisterAll(this);
    rescueNear.clear();
    attemptRevision.clear();
    cancellingGesture.clear();
    blockActivations.clear();
    closed = true;
  }
}

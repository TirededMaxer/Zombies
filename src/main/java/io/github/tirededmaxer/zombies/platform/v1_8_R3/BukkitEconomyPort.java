package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;

/** Actual map/player/holder guards. Payment, prices and effects belong to domain services. */
public final class BukkitEconomyPort
    implements ShopService.Port,
        TeamMachineService.Port,
        ChestController.Port,
        PowerupController.Port,
        AutoCloseable {
  private final Thread owner = Thread.currentThread();
  private final BukkitRecoveryManager recovery;
  private final BukkitWorldLifecycle.Instance instance;
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final RegionGraph regions;
  private final BukkitUiProjection ui;
  private final UiRenderer renderer;
  private final TextCatalog texts;
  private final EconomyWorldAccess access;
  private final Set<UUID> deliveredNotices = new HashSet<>();
  private ArenaEventLoop loop;
  private ArenaEconomyServices economy;
  private BukkitArenaPlayers players;
  private boolean closed;

  public BukkitEconomyPort(
      BukkitRecoveryManager recovery,
      BukkitWorldLifecycle.Instance instance,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      BukkitUiProjection ui) {
    primary();
    this.recovery = Objects.requireNonNull(recovery);
    this.instance = Objects.requireNonNull(instance);
    this.profile = Objects.requireNonNull(profile);
    this.life = Objects.requireNonNull(life);
    this.regions = Objects.requireNonNull(regions);
    this.ui = Objects.requireNonNull(ui);
    Checks.require(
        instance.stage() == BukkitWorldLifecycle.Stage.READY, "Economy requires owned READY world");
    renderer = new UiRenderer(profile);
    texts = new TextCatalog(profile);
    access = new EconomyWorldAccess(profile, regions, instance.collision());
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Native economy off owner");
  }

  /** Construct ports first, then bind exactly the final combat/economy/player graph once. */
  public void attach(
      ArenaEventLoop loop,
      ArenaEconomyServices economy,
      ArenaCombatServices combat,
      BukkitArenaPlayers players) {
    primary();
    Checks.require(
        !closed
            && this.loop == null
            && loop.phase() == ArenaEventLoop.Phase.SERVICE
            && loop.profile() == profile
            && loop.life() == life
            && loop.matchId().equals(instance.matchId)
            && economy.boundTo(loop)
            && economy.regions() == regions
            && combat.boundTo(loop)
            && combat.usesRemaining(economy)
            && players.boundTo(loop, instance.world().getUID()),
        "Foreign/repeated native economy graph");
    this.loop = loop;
    this.economy = economy;
    this.players = players;
  }

  private void bound() {
    primary();
    Checks.require(!closed && loop != null, "Native economy not attached/closed");
  }

  private Player player(PlayerSession actor, boolean alive) {
    bound();
    if (actor == null
        || !life.players().contains(actor)
        || !loop.flow().roster().contains(actor.id)
        || !actor.connected()
        || actor.permanentlyLeft()
        || alive && actor.life() != PlayerSession.LifeState.ALIVE) return null;
    Player p = recovery.online(actor.id);
    long connection = loop.connectionGeneration(actor.id);
    if (!(p instanceof CraftPlayer)
        || connection <= 0
        || recovery.connectionGeneration(p) != connection
        || instance.stage() != BukkitWorldLifecycle.Stage.READY
        || p.getWorld() != instance.world()
        || p.getGameMode() != GameMode.ADVENTURE
        || recovery.assetGate().blocked(actor.id)
        || alive && (p.getAllowFlight() || p.isFlying())) return null;
    LegacyPacketSender.Frame frame = players.frame(actor.id, connection);
    return frame != null && players.owns(p, frame) && (!alive || players.poseCurrent(frame))
        ? p
        : null;
  }

  private ReasonCode binding(PlayerSession actor, UUID match, UUID id, long connection) {
    return actor != null
            && actor.id.equals(id)
            && instance.matchId.equals(match)
            && loop.currentConnection(id, connection)
            && player(actor, true) != null
        ? ReasonCode.OK
        : ReasonCode.STALE_SESSION;
  }

  private ReasonCode selected(PlayerSession actor, Player p) {
    int slot = p.getInventory().getHeldItemSlot();
    if (slot != actor.loadout.selectedSlot()) return ReasonCode.INVALID_ITEM;
    LegacyPacketSender.Frame frame = players.frame(actor.id, loop.connectionGeneration(actor.id));
    if (!ui.slotCurrent(frame, slot)) return ReasonCode.INVALID_ITEM;
    ItemView expected =
        renderer
            .inventory(frame, players.locale(actor.id), UiContent.InventoryState.ALIVE, actor)
            .contents
            .get(slot);
    return ItemView.sameIdentity(expected, ui.item(frame, slot).orElse(null))
        ? ReasonCode.OK
        : ReasonCode.INVALID_ITEM;
  }

  @Override
  public ReasonCode guard(
      PlayerSession actor, ShopContent.Product product, ShopService.Request request) {
    bound();
    ReasonCode binding = binding(actor, request.match, request.actor, request.connection);
    if (binding != ReasonCode.OK) return binding;
    if (profile.shops.products.get(product.id) != product || !product.id.equals(request.target))
      return ReasonCode.INVALID_TARGET;
    if (!access.interaction(product.id)) return ReasonCode.NOT_READY;
    // Adopted shops are map interactions; no shop purchase GUI exists in this profile.
    if (request.menuNonce != null
        || request.objectRevision >= 0 && request.objectRevision != regions.revision())
      return ReasonCode.STALE_VIEW;
    Player p = player(actor, true);
    if (p.getOpenInventory().getType() != InventoryType.CRAFTING) return ReasonCode.WRONG_STATE;
    return selected(actor, p);
  }

  private static UUID nonce(String value) {
    try {
      UUID id = UUID.fromString(value);
      return id.toString().equals(value) ? id : null;
    } catch (IllegalArgumentException | NullPointerException failure) {
      return null;
    }
  }

  /** The queued boiler action uses the same live pose, inventory and connection checks as shops. */
  public ReasonCode guardPrisonBoiler(PlayerSession actor) {
    bound();Player p=player(actor,true);
    if(p==null)return ReasonCode.STALE_SESSION;
    if(p.getOpenInventory().getType()!=InventoryType.CRAFTING)return ReasonCode.WRONG_STATE;
    return selected(actor,p);
  }

  private ReasonCode machine(
      PlayerSession buyer,
      TeamMachineContent machine,
      TeamMachineService.Request request,
      boolean executable) {
    bound();
    ReasonCode binding = binding(buyer, request.match, request.actor, request.connection);
    if (binding != ReasonCode.OK) return binding;
    if (machine != profile.teamMachine) return ReasonCode.INVALID_TARGET;
    if (!access.interaction(machine.id)) return ReasonCode.NOT_READY;
    UUID nonce = nonce(request.menuNonce);
    if (nonce == null) return ReasonCode.STALE_VIEW;
    // Opening quote checks native eligibility but cannot require the not-yet-opened inventory.
    if (!executable) return ReasonCode.OK;
    LegacyPacketSender.Frame frame = players.frame(buyer.id, request.connection);
    Optional<UiRenderer.Menu> menu = ui.openMenu(frame);
    if (!menu.isPresent()
        || menu.get().type != UiContent.MenuType.TEAM
        || !menu.get().nonce.equals(nonce)) return ReasonCode.STALE_VIEW;
    String action =
        request.action == TeamMachineService.Action.AMMO
            ? "ammo_supply"
            : request.action == TeamMachineService.Action.REVIVE ? "full_revive" : "dragons_wrath";
    return menu.get().actions.values().stream().anyMatch(a -> a.id.equals(action))
        ? ReasonCode.OK
        : ReasonCode.STALE_VIEW;
  }

  @Override
  public ReasonCode guard(
      PlayerSession buyer, TeamMachineContent machine, TeamMachineService.Request request) {
    return machine(buyer, machine, request, true);
  }

  @Override
  public ReasonCode quoteGuard(
      PlayerSession buyer, TeamMachineContent machine, TeamMachineService.Request request) {
    return machine(buyer, machine, request, false);
  }

  @Override
  public TeamMachineService.Size standingBody(PlayerSession target) {
    bound();
    Player p = player(target, false);
    Checks.require(p != null, "No current native machine revive body");
    ArenaPlayerBridge.Size body = players.body(target.id, loop.connectionGeneration(target.id));
    return new TeamMachineService.Size(body.width, body.height);
  }

  @Override
  public ReasonCode guard(
      PlayerSession actor, SpatialDefinition.ChestSite site, ChestController.Request request) {
    bound();
    ReasonCode binding = binding(actor, request.match, request.actor, request.connection);
    if (binding != ReasonCode.OK) return binding;
    if (site != economy.chest().site()
        || !site.id.equals(request.site)
        || request.generation != economy.chest().generation()) return ReasonCode.STALE_VIEW;
    if (!access.chest(site)) return ReasonCode.NOT_READY;
    Player p = player(actor, true);
    if (p.getOpenInventory().getType() != InventoryType.CRAFTING) return ReasonCode.WRONG_STATE;
    return selected(actor, p);
  }

  @Override
  public boolean validSite(SpatialDefinition.ChestSite site) {
    bound();
    return instance.stage() == BukkitWorldLifecycle.Stage.READY && access.chest(site);
  }

  @Override
  public boolean expired(ChestController.Notice notice, long connection) {
    bound();
    Checks.require(
        loop.phase() == ArenaEventLoop.Phase.P10 && notice.match.equals(instance.matchId),
        "Foreign/out-of-phase chest notice");
    if (deliveredNotices.contains(notice.receipt)) return true;
    PlayerSession actor = null;
    for (PlayerSession member : life.players()) if (member.id.equals(notice.actor)) actor = member;
    Player p = player(actor, false);
    if (p == null || !loop.currentConnection(notice.actor, connection)) return false;
    String locale = players.locale(notice.actor);
    String weapon =
        texts.render(profile.ui.prize(notice.weapon, 0).nameKey, locale, Collections.emptyMap());
    String message =
        texts.render(
            notice.textKey,
            locale,
            Collections.singletonMap("weaponName", TextCatalog.Value.styled(weapon)));
    p.sendMessage(message);
    deliveredNotices.add(notice.receipt);
    return true;
  }

  @Override
  public Vec3 floorClamp(Vec3 desired) {
    bound();
    Checks.require(instance.stage() == BukkitWorldLifecycle.Stage.READY, "Powerup world not READY");
    return access.powerup(desired);
  }

  @Override
  public boolean canPickup(PlayerSession actor) {
    return player(actor, true) != null;
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    if (loop != null)
      Checks.require(
          loop.flow().state() == MatchStateMachine.State.DISPOSED
              && economy.shops().events().isEmpty()
              && economy.machine().events().isEmpty()
              && economy.chest().events().isEmpty()
              && economy.powerups().events().isEmpty(),
          "Economy/output still owned");
    deliveredNotices.clear();
    closed = true;
  }
}

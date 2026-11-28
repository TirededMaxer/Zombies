package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;

/** One arena's atomic multi-player machine and paid, round-bound delayed Wrath activations. */
public final class TeamMachineService {
  public enum Action {
    AMMO,
    REVIVE,
    WRATH
  }

  public static final class Size {
    public final double width, height;

    public Size(double width, double height) {
      this.width = Checks.finite(width, "player standing width");
      this.height = Checks.finite(height, "player standing height");
      Checks.require(
          width > 0 && height > 0 && width <= 32 && height <= 32, "Invalid native standing body");
    }
  }

  public interface Port {
    ReasonCode guard(PlayerSession buyer, TeamMachineContent machine, Request request);

    /** Read-only opening quotes cannot require a holder that has not been opened yet. */
    default ReasonCode quoteGuard(
        PlayerSession buyer, TeamMachineContent machine, Request request) {
      return guard(buyer, machine, request);
    }

    /** Actual standing dimensions, including for a downed/dead player's required upright pose. */
    Size standingBody(PlayerSession target);
  }

  public static final class Request {
    public final UUID id, match, actor;
    public final long connection, quotedWrathPurchases;
    public final Action action;
    public final String menuNonce;

    public Request(
        UUID id,
        UUID match,
        UUID actor,
        long connection,
        Action action,
        String menuNonce,
        long quotedWrathPurchases) {
      this.id = Objects.requireNonNull(id);
      this.match = Objects.requireNonNull(match);
      this.actor = Objects.requireNonNull(actor);
      this.action = Objects.requireNonNull(action);
      this.menuNonce = Objects.requireNonNull(menuNonce);
      Checks.require(
          connection > 0 && quotedWrathPurchases >= -1, "Invalid machine request binding");
      this.connection = connection;
      this.quotedWrathPurchases = quotedWrathPurchases;
    }

    String fingerprint() {
      return "team/"
          + match
          + "/"
          + actor
          + "/"
          + connection
          + "/"
          + action
          + "/"
          + menuNonce
          + "/"
          + quotedWrathPurchases;
    }
  }

  public static final class Event {
    public final UUID match, receipt, actor;
    public final long sequence, tick, connection, charged;
    public final int round;
    public final String kind;
    public final Action action;
    public final LifeStateMachine.RevivePlacement anchor;
    public final List<UUID> players;
    public final List<Long> killed;

    Event(
        UUID match,
        long sequence,
        long tick,
        Request r,
        int round,
        String kind,
        long charged,
        LifeStateMachine.RevivePlacement anchor,
        Collection<UUID> players,
        Collection<Long> killed) {
      this.match = match;
      this.sequence = sequence;
      this.tick = tick;
      receipt = r.id;
      actor = r.actor;
      connection = r.connection;
      action = r.action;
      this.round = round;
      this.kind = kind;
      this.charged = charged;
      this.anchor = anchor;
      this.players = Collections.unmodifiableList(new ArrayList<>(players));
      this.killed = Collections.unmodifiableList(new ArrayList<>(killed));
    }
  }

  public static final class Wrath {
    public final Request request;
    public final int round;
    public final long due, order;
    public final LifeStateMachine.RevivePlacement anchor;

    private Wrath(
        Request request, int round, long due, long order, LifeStateMachine.RevivePlacement anchor) {
      this.request = request;
      this.round = round;
      this.due = due;
      this.order = order;
      this.anchor = anchor;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final RegionGraph regions;
  private final SafePositionQuery safe;
  private final ShopService shops;
  private final TransactionService transactions;
  private final Port port;
  private final Map<UUID, Wrath> wraths = new LinkedHashMap<>();
  private final Set<UUID> committed = new HashSet<>();
  private final List<Event> events = new ArrayList<>();
  private ArenaEventLoop loop;
  private ArenaCombatServices combat;
  private long readyTick, purchases, sequence;
  private boolean closed;

  public TeamMachineService(
      UUID match,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      CollisionWorld world,
      ShopService shops,
      TransactionService transactions,
      Port port) {
    this.match = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.life = Objects.requireNonNull(life);
    this.regions = Objects.requireNonNull(regions);
    this.shops = Objects.requireNonNull(shops);
    this.transactions = Objects.requireNonNull(transactions);
    this.port = Objects.requireNonNull(port);
    Checks.require(
        shops.belongsTo(match, profile, life, regions, transactions),
        "Machine must share arena shop, life, region and ledger");
    safe = new SafePositionQuery(profile.spatial, regions, Objects.requireNonNull(world));
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Machine off owner thread");
  }

  public void attach(ArenaEventLoop loop, ArenaCombatServices combat) {
    primary();
    Checks.require(
        this.loop == null
            && loop.matchId().equals(match)
            && loop.life() == life
            && loop.profile().revision.equals(profile.revision)
            && shops.boundTo(loop)
            && combat.boundTo(loop),
        "Foreign/repeated machine attach");
    this.loop = loop;
    this.combat = combat;
  }

  public long readyTick() {
    primary();
    return readyTick;
  }

  public boolean boundTo(ArenaEventLoop expected) {
    primary();
    return loop == expected;
  }

  public long wrathPurchases() {
    primary();
    return purchases;
  }

  public long wrathPrice() {
    primary();
    return profile.teamMachine.wrathPrice(purchases);
  }

  public List<Wrath> pendingWraths() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(wraths.values()));
  }

  public List<Event> events() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(events));
  }

  public void acknowledgeThrough(long through) {
    primary();
    Checks.require(through >= 0 && through <= sequence, "Invalid machine event acknowledgement");
    events.removeIf(e -> e.sequence <= through);
  }

  public void terminate() {
    primary();
    closed = true;
    wraths.clear();
  } // Paid actions are never retrospectively refunded.

  public TransactionService.Receipt execute(Request request, long now) {
    primary();
    Objects.requireNonNull(request);
    Checks.nonnegative(now, "machine tick");
    PlayerSession buyer = buyer(request.actor);
    ReasonCode eligible = eligibility(request, buyer, now, true);
    if (eligible != ReasonCode.OK) return rejected(request, buyer, eligible);
    Plan plan = new Plan(request, buyer, now);
    TransactionService.Receipt receipt =
        transactions.execute(request.id, request.fingerprint(), buyer.wallet, plan.price, plan);
    if (receipt.accepted() && committed.add(request.id)) {
      life.cancelRescue(buyer.id, "rescue.cancelled");
      emit(
          now,
          request,
          loop.flow().round(),
          plan.eventKind,
          receipt.chargedGold,
          plan.anchor,
          plan.targetIds,
          Collections.emptyList());
    }
    return receipt;
  }

  public static final class Quote {
    public final long price, purchases, readyTick;
    public final ReasonCode reason;

    private Quote(long price, long purchases, long readyTick, ReasonCode reason) {
      this.price = price;
      this.purchases = purchases;
      this.readyTick = readyTick;
      this.reason = reason;
    }
  }

  private PlayerSession buyer(UUID id) {
    for (PlayerSession player : life.players()) if (player.id.equals(id)) return player;
    return null;
  }

  private ReasonCode eligibility(
      Request request, PlayerSession buyer, long now, boolean executable) {
    if (buyer == null
        || !request.match.equals(match)
        || loop == null
        || !loop.currentConnection(request.actor, request.connection))
      return ReasonCode.STALE_SESSION;
    if (closed
        || executable && loop.phase() != ArenaEventLoop.Phase.P5
        || now != loop.clock().simulationTick()
        || !(loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE
            || loop.flow().state() == MatchStateMachine.State.INTERMISSION))
      return ReasonCode.WRONG_STATE;
    if (!buyer.connected()
        || buyer.permanentlyLeft()
        || buyer.life() != PlayerSession.LifeState.ALIVE) return ReasonCode.NOT_ALIVE;
    ReasonCode guard =
        Objects.requireNonNull(
            executable
                ? port.guard(buyer, profile.teamMachine, request)
                : port.quoteGuard(buyer, profile.teamMachine, request));
    if (guard != ReasonCode.OK) return guard;
    if (!regions.isOpen(profile.teamMachine.region)
        || !profile.teamMachine.region.equals(regions.regionAt(buyer.feet())))
      return ReasonCode.NOT_ACCESSIBLE;
    if (buyer.feet().distanceSquared(profile.teamMachine.center) > 9) return ReasonCode.TOO_FAR;
    return ReasonCode.OK;
  }

  /** Same live guards and effect validation as a purchase, with no payment, commit or receipt. */
  public Quote quote(Request request, long now) {
    primary();
    Objects.requireNonNull(request);
    Checks.nonnegative(now, "machine quote tick");
    PlayerSession buyer = buyer(request.actor);
    long price =
        request.action == Action.AMMO
            ? profile.teamMachine.ammoPrice
            : request.action == Action.REVIVE ? profile.teamMachine.revivePrice : wrathPrice();
    ReasonCode reason = eligibility(request, buyer, now, false);
    if (reason == ReasonCode.OK) {
      reason = new Plan(request, buyer, now).validate();
      if (reason == ReasonCode.OK && buyer.wallet.balance() < price)
        reason = ReasonCode.INSUFFICIENT_GOLD;
    }
    return new Quote(price, purchases, readyTick, reason);
  }

  private TransactionService.Receipt rejected(Request r, PlayerSession buyer, ReasonCode reason) {
    return new TransactionService.Receipt(
        r.id,
        r.fingerprint(),
        reason,
        0,
        buyer == null ? 0 : buyer.wallet.balance(),
        transactions.revision());
  }

  private void emit(
      long now,
      Request request,
      int round,
      String kind,
      long price,
      LifeStateMachine.RevivePlacement anchor,
      Collection<UUID> players,
      Collection<Long> killed) {
    sequence = Math.addExact(sequence, 1);
    events.add(
        new Event(match, sequence, now, request, round, kind, price, anchor, players, killed));
  }

  private final class Plan implements TransactionService.Mutation {
    final Request request;
    final PlayerSession buyer;
    final long now, price;
    final LifeStateMachine.RevivePlacement anchor;
    final List<UUID> targetIds = new ArrayList<>();
    final Map<UUID, LifeStateMachine.RevivePlacement> destinations = new LinkedHashMap<>();
    final Map<UUID, Wrath> oldWraths = new LinkedHashMap<>(wraths);
    final long oldReady = readyTick, oldPurchases = purchases;
    LifeStateMachine.Snapshot before;
    long nextReady, due, nextPurchase;
    String eventKind;

    Plan(Request request, PlayerSession buyer, long now) {
      this.request = request;
      this.buyer = buyer;
      this.now = now;
      anchor = new LifeStateMachine.RevivePlacement(buyer.feet(), buyer.yaw(), buyer.pitch());
      price =
          request.action == Action.AMMO
              ? profile.teamMachine.ammoPrice
              : request.action == Action.REVIVE
                  ? profile.teamMachine.revivePrice
                  : profile.teamMachine.wrathPrice(purchases);
    }

    public ReasonCode validate() {
      if (!shops.powerOn()) return ReasonCode.POWER_OFF;
      if (loop.commerceTick() < readyTick) return ReasonCode.COOLDOWN;
      if (request.action == Action.WRATH) {
        boolean any = false;
        for (Hostile h : combat.mobs().hostiles().values())
          if (h.alive()) {
            any = true;
            break;
          }
        if (!any) return ReasonCode.NO_TARGETS;
        if (request.quotedWrathPurchases != purchases) return ReasonCode.STALE_VIEW;
        due = Math.addExact(now, profile.teamMachine.wrathDelayTicks);
        nextPurchase = Math.addExact(purchases, 1);
        eventKind = "WrathPurchased";
      } else {
        boolean ammoEffect = false;
        for (UUID id : loop.flow().roster()) {
          PlayerSession p = life.player(id);
          if (!p.connected() || p.permanentlyLeft()) continue;
          if (request.action == Action.AMMO) {
            targetIds.add(id);
            if (!p.loadout.ammoFull()) ammoEffect = true;
          } else if (p.life() != PlayerSession.LifeState.ALIVE) targetIds.add(id);
        }
        if (targetIds.isEmpty() || request.action == Action.AMMO && !ammoEffect)
          return ReasonCode.NO_TARGETS;
        if (request.action == Action.REVIVE) {
          for (UUID id : targetIds) {
            PlayerSession target = life.player(id);
            Size size = Objects.requireNonNull(port.standingBody(target));
            Optional<Vec3> point =
                safe.find(
                    anchor.feet,
                    size.width,
                    size.height,
                    regions.opened(),
                    Collections.emptyList(),
                    0);
            if (!point.isPresent()) return ReasonCode.NO_SAFE_POSITION;
            destinations.put(
                id, new LifeStateMachine.RevivePlacement(point.get(), anchor.yaw, anchor.pitch));
            Math.addExact(now, target.rules.reviveInvulnerabilityTicks);
          }
          eventKind = "TeamRevivePurchased";
        } else eventKind = "TeamAmmoPurchased";
      }
      nextReady = Math.addExact(loop.commerceTick(), profile.teamMachine.cooldownTicks);
      before = life.snapshot();
      return ReasonCode.OK;
    }

    public void commit() {
      if (request.action == Action.AMMO) for (UUID id : targetIds) life.player(id).loadout.refill();
      else if (request.action == Action.REVIVE)
        Checks.require(
            life.machineRevivePlaced(destinations, now) == ReasonCode.OK,
            "Validated team revival changed");
      else {
        purchases = nextPurchase;
        Checks.require(
            wraths.put(
                    request.id, new Wrath(request, loop.flow().round(), due, nextPurchase, anchor))
                == null,
            "Duplicate Wrath task");
      }
      readyTick = nextReady;
    }

    public void rollback() {
      life.undo(Objects.requireNonNull(before));
      readyTick = oldReady;
      purchases = oldPurchases;
      wraths.clear();
      wraths.putAll(oldWraths);
    }
  }

  /**
   * P6 after AI, before periodic summons: static spells do not masquerade as flying projectiles.
   */
  public void tick(long now) {
    primary();
    Checks.require(
        loop != null
            && loop.phase() == ArenaEventLoop.Phase.P6
            && now == loop.clock().simulationTick(),
        "Machine spell outside current P6");
    if (closed) return;
    List<Wrath> due = new ArrayList<>();
    for (Wrath task : wraths.values()) if (task.due <= now) due.add(task);
    due.sort(Comparator.comparingLong((Wrath w) -> w.due).thenComparingLong(w -> w.order));
    for (Wrath task : due) {
      List<Long> killed = new ArrayList<>();
      if (task.round == loop.flow().round()
          && loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE) {
        List<Long> targets = new ArrayList<>();
        for (Hostile h : combat.mobs().hostiles().values())
          if (h.alive()
              && h.feet().distanceSquared(task.anchor.feet)
                  <= profile.teamMachine.wrathRadiusSquared) targets.add(h.id);
        Collections.sort(targets);
        for (Long id : targets) if (combat.spell(task.request.actor, id)) killed.add(id);
      }
      wraths.remove(task.request.id);
      emit(
          now,
          task.request,
          task.round,
          "WrathResolved",
          0,
          task.anchor,
          Collections.emptyList(),
          killed);
    }
  }
}

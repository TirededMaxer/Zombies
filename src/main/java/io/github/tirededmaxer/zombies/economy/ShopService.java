package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.*;
import io.github.tirededmaxer.zombies.world.RegionGraph;
import io.github.tirededmaxer.zombies.world.PrisonBoiler;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

/** Single-arena map shops. Mutations are authoritative; display consumes committed events only. */
public final class ShopService {
  public enum Action {
    BUY_WEAPON,
    BUY_SKILL,
    REFILL,
    BUY_ARMOR,
    BUY_PERK,
    POWER_ON,
    UPGRADE
  }

  public interface Port {
    /**
     * Real mode/world/chunk/interaction/nonce guards; never a fake production geometry fallback.
     */
    ReasonCode guard(PlayerSession actor, ShopContent.Product product, Request request);
  }

  public static final class Request {
    public final UUID id, match, actor, weapon;
    public final long connection;
    public final Action action;
    public final String target;
    public final String menuNonce;
    public final long objectRevision;

    public Request(
        UUID id,
        UUID match,
        UUID actor,
        long connection,
        Action action,
        String target,
        UUID weapon) {
      this(id, match, actor, connection, action, target, weapon, null, -1);
    }

    public Request(
        UUID id,
        UUID match,
        UUID actor,
        long connection,
        Action action,
        String target,
        UUID weapon,
        String menuNonce,
        long objectRevision) {
      this.id = Objects.requireNonNull(id);
      this.match = Objects.requireNonNull(match);
      this.actor = Objects.requireNonNull(actor);
      this.action = Objects.requireNonNull(action);
      this.target = Objects.requireNonNull(target);
      this.weapon = weapon;
      this.menuNonce = menuNonce;
      Checks.require(objectRevision >= -1, "Invalid object revision");
      this.objectRevision = objectRevision;
      this.connection = Checks.nonnegative(connection, "connection");
    }

    String fingerprint() {
      return "shop/"
          + match
          + "/"
          + actor
          + "/"
          + connection
          + "/"
          + action
          + "/"
          + target
          + "/"
          + weapon
          + "/"
          + menuNonce
          + "/"
          + objectRevision;
    }
  }

  public static final class Event {
    public final UUID match, receipt, actor, weapon;
    public final long sequence, tick, charged, connection;
    public final int weaponLevel, perkLevel;
    public final String kind, product, item, replacedPerk;

    Event(
        UUID match,
        long sequence,
        long tick,
        Request request,
        long charged,
        String kind,
        ShopContent.Product product,
        WeaponInstance weapon,
        String replacedPerk, int perkLevel) {
      this.match = match;
      this.sequence = sequence;
      this.tick = tick;
      receipt = request.id;
      actor = request.actor;
      connection = request.connection;
      this.charged = charged;
      this.kind = kind;
      this.product = product.id;
      item = weapon == null ? product.item : weapon.definition.id;
      this.weapon = weapon == null ? null : weapon.id;
      weaponLevel = weapon == null ? -1 : weapon.level();
      this.replacedPerk = replacedPerk;
      this.perkLevel = perkLevel;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final RegionGraph regions;
  private final TransactionService transactions;
  private final Port port;
  private final Predicate<String> buildableUnlocked;
  private final Set<UUID> committed = new HashSet<>();
  private final List<Event> events = new ArrayList<>();
  private ArenaEventLoop loop;
  private boolean powerOn, closed;
  private PrisonBoiler prisonBoiler;
  private long sequence;

  public ShopService(
      UUID match,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      TransactionService transactions,
      Port port) {
    this(match, profile, life, regions, transactions, port, recipe -> false);
  }

  public ShopService(
      UUID match,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      TransactionService transactions,
      Port port,
      Predicate<String> buildableUnlocked) {
    this.match = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.life = Objects.requireNonNull(life);
    this.regions = Objects.requireNonNull(regions);
    this.transactions = Objects.requireNonNull(transactions);
    this.port = Objects.requireNonNull(port);
    this.buildableUnlocked = Objects.requireNonNull(buildableUnlocked);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Shop off owner thread");
  }

  public void attach(ArenaEventLoop loop) {
    primary();
    Checks.require(
        this.loop == null
            && loop.matchId().equals(match)
            && loop.life() == life
            && loop.profile().revision.equals(profile.revision),
        "Foreign/repeated shop attach");
    this.loop = loop;
  }

  public boolean powerOn() {
    primary();
    return powerOn;
  }
  public void bindPrisonBoiler(PrisonBoiler boiler) {
    primary();Checks.require(prisonBoiler==null && profile.id.equals("prison_v1")
        && boiler.boundTo(match,profile,life),"Foreign/duplicate shop boiler binding");prisonBoiler=boiler;
  }

  boolean belongsTo(
      UUID match,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      TransactionService transactions) {
    primary();
    return this.match.equals(match)
        && this.profile.revision.equals(profile.revision)
        && this.life == life
        && this.regions == regions
        && this.transactions == transactions;
  }

  boolean boundTo(ArenaEventLoop loop) {
    primary();
    return this.loop == loop;
  }

  public List<Event> events() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(events));
  }

  public void acknowledgeThrough(long through) {
    primary();
    Checks.require(through >= 0 && through <= sequence, "Invalid shop acknowledgement");
    events.removeIf(e -> e.sequence <= through);
  }

  public void terminate() {
    primary();
    closed = true;
  } // Committed events remain available for final journal/UI retry.

  public TransactionService.Receipt execute(Request request, long now) {
    primary();
    Objects.requireNonNull(request);
    Checks.nonnegative(now, "shop tick");
    PlayerSession actor = null;
    for (PlayerSession p : life.players())
      if (p.id.equals(request.actor)) {
        actor = p;
        break;
      }
    if (actor == null) return rejected(request, null, ReasonCode.STALE_SESSION);
    if (!request.match.equals(match)
        || loop == null
        || !loop.currentConnection(actor.id, request.connection))
      return rejected(request, actor, ReasonCode.STALE_SESSION);
    if (closed
        || loop.phase() != ArenaEventLoop.Phase.P5
        || now != loop.clock().simulationTick()
        || !(loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE
            || loop.flow().state() == MatchStateMachine.State.INTERMISSION))
      return rejected(request, actor, ReasonCode.WRONG_STATE);
    if (!actor.connected()
        || actor.permanentlyLeft()
        || actor.life() != PlayerSession.LifeState.ALIVE)
      return rejected(request, actor, ReasonCode.NOT_ALIVE);
    ShopContent.Product product = profile.shops.products.get(request.target);
    if (product == null || !compatible(request.action, product.kind))
      return rejected(request, actor, ReasonCode.INVALID_TARGET);
    ReasonCode nativeGuard = Objects.requireNonNull(port.guard(actor, product, request));
    if (nativeGuard != ReasonCode.OK) return rejected(request, actor, nativeGuard);
    if (!regions.isOpen(product.region) || profile.prisonParts == null && !product.region.equals(regions.regionAt(actor.feet())))
      return rejected(request, actor, ReasonCode.NOT_ACCESSIBLE);
    if (actor.feet().distanceSquared(product.center) > 9)
      return rejected(request, actor, ReasonCode.TOO_FAR);
    Plan plan = new Plan(request, actor, product);
    TransactionService.Receipt result =
        transactions.execute(request.id, request.fingerprint(), actor.wallet, plan.price, plan);
    if (result.accepted() && committed.add(request.id)) {
      life.cancelRescue(actor.id, "rescue.cancelled");
      sequence = Math.addExact(sequence, 1);
      events.add(
          new Event(
              match,
              sequence,
              now,
              request,
              result.chargedGold,
              plan.eventKind,
              product,
              plan.weapon,
              plan.oldPerk, plan.perkLevel));
    }
    return result;
  }

  private TransactionService.Receipt rejected(Request r, PlayerSession actor, ReasonCode reason) {
    return new TransactionService.Receipt(
        r.id,
        r.fingerprint(),
        reason,
        0,
        actor == null ? 0 : actor.wallet.balance(),
        transactions.revision());
  }

  private static boolean compatible(Action a, ShopContent.Kind k) {
    switch (a) {
      case BUY_WEAPON:
      case REFILL:
        return k == ShopContent.Kind.WEAPON;
      case BUY_SKILL:
        return k==ShopContent.Kind.SKILL;
      case BUY_ARMOR:
        return k == ShopContent.Kind.ARMOR;
      case BUY_PERK:
        return k == ShopContent.Kind.PERK;
      case POWER_ON:
        return k == ShopContent.Kind.POWER;
      case UPGRADE:
        return k == ShopContent.Kind.UPGRADE;
      default:
        throw new AssertionError(a);
    }
  }

  private final class Plan implements TransactionService.Mutation {
    final Request request;
    final PlayerSession actor;
    final ShopContent.Product product;
    final Loadout.Snapshot before;
    final double hp, oldMax;
    final PlayerSession.LifeState oldLife;
    final boolean oldPower;
    final int price;
    int slot = -1, perkLevel;
    WeaponInstance weapon;
    String eventKind, oldPerk;

    Plan(Request request, PlayerSession actor, ShopContent.Product product) {
      this.request = request;
      this.actor = actor;
      this.product = product;
      before = actor.loadout.snapshot();
      hp = actor.hp();
      oldMax = actor.maxHealth();
      oldLife = actor.life();
      oldPower = powerOn;
      if (product.kind == ShopContent.Kind.WEAPON)
        for (WeaponInstance w : actor.loadout.weapons())
          if (w.definition.id.equals(product.item)) {
            weapon = w;
            break;
          }
      price =
          product.kind == ShopContent.Kind.WEAPON && weapon != null
              ? product.refillPrice
              : product.kind == ShopContent.Kind.PERK
                  ? profile.shops.perkPrice(product.item, Math.min(
                      profile.shops.perkMaxLevels.get(product.item),
                      actor.loadout.perkLevel(product.item) + 1))
              : product.price;
    }

    public ReasonCode validate() {
      if (product.requiresPower && !powerOn) return ReasonCode.POWER_OFF;
      if (product.requiredBuildable != null && !buildableUnlocked.test(product.requiredBuildable))
        return ReasonCode.NOT_READY;
      switch (request.action) {
        case BUY_SKILL:
          SkillInstance owned=actor.loadout.skill();
          if(owned!=null && owned.definition.id.equals(product.item))return ReasonCode.ALREADY_OWNED;
          slot=4;eventKind="SkillPurchased";return ReasonCode.OK;
        case BUY_WEAPON:
        case REFILL:
          if (weapon != null) {
            if (weapon.definition.melee()) return ReasonCode.ALREADY_OWNED;
            if (!weapon.definition.wallRefillAllowed) return ReasonCode.WALL_REFILL_BLOCKED;
            if (weapon.full()) return ReasonCode.FULL_AMMO;
            eventKind = "AmmoRefilled";
            return ReasonCode.OK;
          }
          if (request.action == Action.REFILL) return ReasonCode.INVALID_ITEM;
          if (profile.weapon(product.item).melee()) {
            slot = 0;
            eventKind = "WeaponPurchased";
            return ReasonCode.OK;
          }
          int selected = actor.loadout.selectedSlot();
          if (actor.loadout.unlockedGunSlot(selected)) slot = selected;
          else
            for (int i = 1; i <= 3; i++)
              if (actor.loadout.unlockedGunSlot(i) && actor.loadout.weapon(i) == null) {
                slot = i;
                break;
              }
          if (slot < 0) return ReasonCode.NEED_WEAPON_SLOT;
          eventKind = "WeaponPurchased";
          return ReasonCode.OK;
        case BUY_PERK:
          int currentLevel = actor.loadout.perkLevel(product.item);
          if (currentLevel >= profile.shops.perkMaxLevels.get(product.item)) return ReasonCode.ALREADY_OWNED;
          perkLevel = currentLevel + 1;
          slot = currentLevel > 0 ? actor.loadout.perks().indexOf(product.item)
              : actor.loadout.freePerkSlot();
          if (slot < 0) {
            int chosen = actor.loadout.selectedSlot();
            if (chosen < 6 || chosen > 8) return ReasonCode.NEED_PERK_SLOT;
            slot = chosen - 6;
          }
          oldPerk = currentLevel == 0 ? actor.loadout.perks().get(slot) : null;
          eventKind = "PerkPurchased";
          return ReasonCode.OK;
        case BUY_ARMOR:
          ReasonCode armor = actor.loadout.armorPurchaseStatus(product.armorPart, product.armor);
          if (armor != ReasonCode.OK) return armor;
          eventKind = "ArmorPurchased";
          return ReasonCode.OK;
        case POWER_ON:
          if(prisonBoiler!=null && !prisonBoiler.powerAvailable())return ReasonCode.WATER_ELECTRIFIED;
          if (powerOn) return ReasonCode.ALREADY_OWNED;
          eventKind = "PowerActivated";
          return ReasonCode.OK;
        case UPGRADE:
          weapon = actor.loadout.selectedWeapon();
          if (weapon == null || request.weapon == null || !weapon.id.equals(request.weapon))
            return ReasonCode.INVALID_ITEM;
          if (weapon.definition.levels.size() < 2) return ReasonCode.INVALID_ITEM;
          if (weapon.level() + 1 >= weapon.definition.levels.size()) return ReasonCode.MAX_LEVEL;
          eventKind = "WeaponUpgraded";
          return ReasonCode.OK;
        default:
          throw new AssertionError(request.action);
      }
    }

    public void commit() {
      switch (request.action) {
        case BUY_SKILL:
          UUID skillId=UUID.nameUUIDFromBytes((match+"/skill-shop/"+request.id).getBytes(StandardCharsets.UTF_8));
          actor.loadout.replaceSkill(new SkillInstance(skillId,profile.skills.get(product.item)));
          break;
        case BUY_WEAPON:
        case REFILL:
          if (weapon != null) weapon.refill();
          else {
            UUID id =
                UUID.nameUUIDFromBytes(
                    ("shop-weapon/" + request.fingerprint() + "/" + request.id)
                        .getBytes(StandardCharsets.UTF_8));
            weapon = new WeaponInstance(id, profile.weapon(product.item), 0);
            actor.loadout.replaceWeapon(slot, weapon);
          }
          break;
        case BUY_PERK:
          actor.loadout.setPerk(slot, product.item, perkLevel);
          actor.applyPerkHealthChange(oldMax);
          break;
        case BUY_ARMOR:
          actor.loadout.armor(product.armorPart, product.armor);
          break;
        case POWER_ON:
          powerOn = true;
          break;
        case UPGRADE:
          Checks.require(weapon.upgrade() == ReasonCode.OK, "Validated upgrade changed");
          break;
        default:
          throw new AssertionError(request.action);
      }
    }

    public void rollback() {
      actor.loadout.undo(before);
      actor.undoPerkHealth(hp, oldLife);
      powerOn = oldPower;
    }
  }
}

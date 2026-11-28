package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.RegionGraph;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One paid transaction per active chest; all side effects leave through committed P10 events. */
public final class ChestController {
  public enum Stage {
    IDLE,
    ROLLING,
    CLAIMABLE,
    MIGRATING
  }

  public enum TransactionStage {
    ROLLING,
    CLAIMABLE,
    CLAIMED,
    EXPIRED,
    ABORTED
  }

  public enum MessageState {
    NONE,
    QUEUED,
    DELIVERED,
    DISCARDED
  }

  public enum Action {
    OPEN,
    CLAIM
  }

  public interface Port {
    ReasonCode guard(PlayerSession actor, SpatialDefinition.ChestSite site, Request request);

    /** Read-only native chunk/block/model eligibility; exceptions are technical faults. */
    boolean validSite(SpatialDefinition.ChestSite site);

    /** Synchronous same-match private chat, deduped by notice.receipt. False retains for retry. */
    boolean expired(Notice notice, long connection);
  }

  public static final class Request {
    public final UUID id, match, actor, transaction;
    public final long connection, generation;
    public final String site;
    public final Action action;

    public Request(
        UUID id,
        UUID match,
        UUID actor,
        long connection,
        String site,
        long generation,
        Action action,
        UUID transaction) {
      this.id = Objects.requireNonNull(id);
      this.match = Objects.requireNonNull(match);
      this.actor = Objects.requireNonNull(actor);
      this.site = Objects.requireNonNull(site);
      this.action = Objects.requireNonNull(action);
      Checks.require(
          connection > 0
              && generation >= 0
              && (action == Action.OPEN ? transaction == null : transaction != null),
          "Invalid chest interaction binding");
      this.connection = connection;
      this.generation = generation;
      this.transaction = transaction;
    }

    String fingerprint() {
      return "chest/"
          + match
          + "/"
          + actor
          + "/"
          + connection
          + "/"
          + site
          + "/"
          + generation
          + "/"
          + action
          + "/"
          + transaction;
    }
  }

  /**
   * Immutable diagnostic record. Renderer uses stage/displayWeapon, never the hidden roll result.
   */
  public static final class Transaction {
    public final UUID receipt, actor;
    public final String site, prize;
    public final int round;
    public final long started, award, deadline, seedDraw, finalized;
    public final long connection;
    public final TransactionStage stage;
    public final MessageState message;

    private Transaction(Roll r) {
      this(r, true);
    }

    private Transaction(Roll r, boolean reveal) {
      connection = r.request.connection;
      receipt = r.request.id;
      actor = r.request.actor;
      site = r.request.site;
      prize = reveal ? r.prize : null;
      round = r.round;
      started = r.started;
      award = r.award;
      deadline = r.deadline;
      seedDraw = r.seedDraw;
      finalized = r.finalized;
      stage = r.stage;
      message = r.message;
    }
  }

  public static final class Notice {
    public final UUID match, actor, receipt;
    public final String weapon;
    public final long tick;
    public final String textKey = "chest.expired";

    private Notice(UUID match, Roll r, long tick) {
      this.match = match;
      actor = r.request.actor;
      receipt = r.request.id;
      weapon = r.prize;
      this.tick = tick;
    }
  }

  public static final class Claim {
    public final UUID weapon;
    public final UUID skillInstance;
    public final String skill;
    public final int slot, level;
    public final boolean duplicate;

    private Claim(WeaponInstance instance, int slot, boolean duplicate) {
      weapon = instance.id;
      skillInstance = null;
      skill = null;
      level = instance.level();
      this.slot = slot;
      this.duplicate = duplicate;
    }

    private Claim(SkillInstance instance) {
      weapon=null;skillInstance=instance.id;skill=instance.definition.id;
      slot=4;level=0;duplicate=false;
    }
  }

  public static final class Event {
    public final UUID match;
    public final long sequence, tick, revision, generation, charged;
    public final String kind, site, target, displayWeapon;
    public final Transaction transaction;
    public final Claim claim;

    private Event(
        ChestController c,
        long now,
        String kind,
        Roll roll,
        String display,
        long charged,
        Claim claim) {
      match = c.match;
      sequence = c.sequence;
      tick = now;
      revision = c.revision;
      generation = c.generation;
      this.kind = kind;
      site = c.site.id;
      target = c.destination == null ? null : c.destination.id;
      displayWeapon = display;
      this.charged = charged;
      transaction =
          roll == null ? null : new Transaction(roll, roll.stage != TransactionStage.ROLLING);
      this.claim = claim;
    }
  }

  private static final class Roll {
    final Request request;
    final String prize;
    final int round;
    final long started, award, deadline, seedDraw;
    TransactionStage stage = TransactionStage.ROLLING;
    MessageState message = MessageState.NONE;
    long finalized = -1;
    int frame;
    String displayWeapon;

    Roll(
        Request request,
        String prize,
        int round,
        long started,
        long award,
        long deadline,
        long seedDraw) {
      this.request = request;
      this.prize = prize;
      this.round = round;
      this.started = started;
      this.award = award;
      this.deadline = deadline;
      this.seedDraw = seedDraw;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final RegionGraph regions;
  private final TransactionService ledger;
  private final Port port;
  private final DeterministicRandom prizes, moves, visual;
  private final Map<UUID, Roll> rolls = new LinkedHashMap<>();
  private final Map<UUID, TransactionService.Receipt> inputs = new HashMap<>();
  private final Map<UUID, Long> attemptReady = new HashMap<>();
  private final Map<UUID, Notice> notices = new LinkedHashMap<>();
  private final Set<Integer> cleared = new HashSet<>();
  private final List<Event> events = new ArrayList<>();
  private ArenaEventLoop loop;
  private SpatialDefinition.ChestSite site, destination;
  private Roll current;
  private Stage stage = Stage.IDLE;
  private long revision, generation, sequence, migrationEnd;
  private int pendingRound;
  private boolean closed;

  public ChestController(
      UUID match,
      ProfileSnapshot profile,
      LifeStateMachine life,
      RegionGraph regions,
      TransactionService ledger,
      long seed,
      Port port) {
    this.match = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.life = Objects.requireNonNull(life);
    this.regions = Objects.requireNonNull(regions);
    this.ledger = Objects.requireNonNull(ledger);
    this.port = Objects.requireNonNull(port);
    List<String> starts = profile.chest.initialSites;
    site = profile.chest.sites.get(starts.get(starts.size() == 1 ? 0
        : DeterministicRandom.stream(seed, "chestInitial").nextInt(starts.size())));
    prizes = DeterministicRandom.stream(seed, "chestPrize");
    moves = DeterministicRandom.stream(seed, "chestMove");
    visual = DeterministicRandom.stream(seed, "visual/chest");
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Chest off owner thread");
  }

  public void attach(ArenaEventLoop loop) {
    primary();
    Checks.require(
        this.loop == null
            && loop.matchId().equals(match)
            && loop.life() == life
            && loop.profile().revision.equals(profile.revision),
        "Foreign/repeated chest attach");
    this.loop = loop;
  }

  public Stage stage() {
    primary();
    return stage;
  }

  public SpatialDefinition.ChestSite site() {
    primary();
    return site;
  }

  public String migrationTarget() {
    primary();
    return destination == null ? null : destination.id;
  }

  public long generation() {
    primary();
    return generation;
  }

  public long revision() {
    primary();
    return revision;
  }

  public long prizeDraws() {
    primary();
    return prizes.drawCount();
  }

  public long migrationDraws() {
    primary();
    return moves.drawCount();
  }

  public long visualDraws() {
    primary();
    return visual.drawCount();
  }

  public long migrationEnd() {
    primary();
    return migrationEnd;
  }

  public Map<String, Map<String, Long>> randomDiagnostics() {
    primary();
    Map<String, Map<String, Long>> values = new TreeMap<>();
    values.put("chestPrize", prizes.diagnostics());
    values.put("chestMove", moves.diagnostics());
    values.put("visual/chest", visual.diagnostics());
    return Collections.unmodifiableMap(values);
  }

  /** Cosmetic state only: a pending prize never leaks before its committed award. */
  public static final class RenderView {
    public final Stage stage;
    public final String site, displayWeapon;
    public final UUID actor;
    public final long generation, deadline;

    private RenderView(ChestController c) {
      stage = c.stage;
      site = c.site.id;
      generation = c.generation;
      actor = c.current == null ? null : c.current.request.actor;
      deadline = c.current == null ? 0 : c.current.deadline;
      displayWeapon =
          c.current == null
              ? null
              : stage == Stage.CLAIMABLE
                  ? c.current.prize
                  : stage == Stage.ROLLING ? c.current.displayWeapon : null;
    }
  }

  public RenderView renderView() {
    primary();
    return new RenderView(this);
  }

  public Transaction transaction() {
    primary();
    return current == null ? null : new Transaction(current);
  }

  public List<Transaction> transactions() {
    primary();
    List<Transaction> result = new ArrayList<>();
    for (Roll roll : rolls.values()) result.add(new Transaction(roll));
    return Collections.unmodifiableList(result);
  }

  public List<Event> events() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(events));
  }

  public List<Notice> notices() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(notices.values()));
  }

  public boolean migrationComplete() {
    primary();
    return pendingRound == 0 && stage != Stage.MIGRATING;
  }

  public void acknowledgeThrough(long through) {
    primary();
    Checks.require(through >= 0 && through <= sequence, "Invalid chest acknowledgement");
    events.removeIf(e -> e.sequence <= through);
  }

  private void emit(long now, String kind, Roll roll, String display, long charged) {
    emit(now, kind, roll, display, charged, null);
  }

  private void emit(long now, String kind, Roll roll, String display, long charged, Claim claim) {
    sequence = Math.addExact(sequence, 1);
    events.add(new Event(this, now, kind, roll, display, charged, claim));
  }

  private void transition(Stage next) {
    revision = Math.addExact(revision, 1);
    stage = next;
  }

  private TransactionService.Receipt reject(Request r, PlayerSession p, ReasonCode reason) {
    return new TransactionService.Receipt(
        r.id, r.fingerprint(), reason, 0, p == null ? 0 : p.wallet.balance(), ledger.revision());
  }

  /** Current P5 only. Settle award/expiry before evaluating a same-tick claim. */
  public TransactionService.Receipt execute(Request r, long now) {
    primary();
    Objects.requireNonNull(r);
    Checks.nonnegative(now, "chest tick");
    PlayerSession actor = null;
    for (PlayerSession p : life.players())
      if (p.id.equals(r.actor)) {
        actor = p;
        break;
      }
    if (actor == null
        || loop == null
        || !match.equals(r.match)
        || !loop.currentConnection(r.actor, r.connection)
        || !loop.flow().roster().contains(r.actor))
      return reject(r, actor, ReasonCode.STALE_SESSION);
    if (closed
        || loop.phase() != ArenaEventLoop.Phase.P5
        || now != loop.commerceTick()
        || !(loop.flow().state() == MatchStateMachine.State.ROUND_ACTIVE
            || loop.flow().state() == MatchStateMachine.State.INTERMISSION))
      return reject(r, actor, ReasonCode.WRONG_STATE);
    settle(now);
    if (!actor.connected()
        || actor.permanentlyLeft()
        || actor.life() != PlayerSession.LifeState.ALIVE)
      return reject(r, actor, ReasonCode.NOT_ALIVE);
    if (!r.site.equals(site.id) || r.generation != generation)
      return reject(r, actor, ReasonCode.STALE_VIEW);
    ReasonCode nativeGuard = Objects.requireNonNull(port.guard(actor, site, r));
    if (nativeGuard != ReasonCode.OK) return reject(r, actor, nativeGuard);
    if (!regions.isOpen(site.region) || !site.region.equals(regions.regionAt(actor.feet())))
      return reject(r, actor, ReasonCode.NOT_ACCESSIBLE);
    if (actor.feet().distanceSquared(site.center) > 9) return reject(r, actor, ReasonCode.TOO_FAR);
    if (!port.validSite(site)) return reject(r, actor, ReasonCode.NOT_READY);
    TransactionService.Receipt old = inputs.get(r.id);
    if (old != null)
      return old.fingerprint.equals(r.fingerprint())
          ? old
          : reject(r, actor, ReasonCode.STALE_SESSION);
    if (now < attemptReady.getOrDefault(actor.id, 0L)) return reject(r, actor, ReasonCode.COOLDOWN);
    attemptReady.put(actor.id, Math.addExact(now, 4));
    Mutation plan = new Mutation(r, actor, now);
    TransactionService.Receipt result =
        ledger.execute(
            r.id,
            r.fingerprint(),
            actor.wallet,
            r.action == Action.OPEN ? profile.chest.price : 0,
            plan);
    inputs.put(r.id, result);
    return result;
  }

  private final class Mutation implements TransactionService.Mutation {
    final Request r;
    final PlayerSession actor;
    final long now;
    long award, deadline;
    int slot;
    WeaponInstance existing;
    Before before;

    Mutation(Request r, PlayerSession actor, long now) {
      this.r = r;
      this.actor = actor;
      this.now = now;
    }

    public ReasonCode validate() {
      if (r.action == Action.OPEN) {
        if (stage != Stage.IDLE || pendingRound != 0) return ReasonCode.OCCUPIED;
        award = Math.addExact(now, profile.chest.awardTicks);
        deadline = Math.addExact(award, profile.chest.claimTicks);
      } else {
        Roll wanted = rolls.get(r.transaction);
        if (wanted != null && !wanted.request.actor.equals(actor.id)) return ReasonCode.NOT_OWNER;
        if (wanted != null && wanted.stage == TransactionStage.EXPIRED) return ReasonCode.EXPIRED;
        if (current == null || current != wanted) return ReasonCode.INVALID_TARGET;
        if (stage != Stage.CLAIMABLE) return ReasonCode.WRONG_STATE;
        if (now >= current.deadline) return ReasonCode.EXPIRED;
        if (profile.chest.skillPrizes.contains(current.prize)) {
          SkillInstance owned=actor.loadout.skill();
          if(owned!=null && owned.definition.id.equals(current.prize))return ReasonCode.ALREADY_OWNED;
          before=new Before();
          return ReasonCode.OK;
        }
        WeaponDefinition definition = profile.weapon(current.prize);
        slot = -1;
        for (int i = 0; i < 4; i++) {
          WeaponInstance weapon = actor.loadout.weapon(i);
          if (weapon != null && weapon.definition.id.equals(current.prize)) {
            existing = weapon;
            slot = i;
            break;
          }
        }
        if (existing == null) {
          if (definition.melee()) slot = 0;
          else {
            int selected = actor.loadout.selectedSlot();
            if (actor.loadout.unlockedGunSlot(selected)) slot = selected;
            else
              for (int i = 1; i <= 3; i++)
                if (actor.loadout.unlockedGunSlot(i) && actor.loadout.weapon(i) == null) {
                  slot = i;
                  break;
                }
          }
          if (slot < 0) return ReasonCode.NEED_WEAPON_SLOT;
        }
      }
      before = new Before();
      return ReasonCode.OK;
    }

    public void commit() {
      life.cancelRescue(actor.id, "rescue.cancelled");
      if (r.action == Action.OPEN) {
        String prize = profile.chest.pool.get(prizes.nextInt(profile.chest.pool.size()));
        Roll roll =
            new Roll(r, prize, loop.flow().round(), now, award, deadline, prizes.drawCount());
        Checks.require(rolls.put(r.id, roll) == null, "Duplicate chest roll");
        current = roll;
        transition(Stage.ROLLING);
        emit(now, "ChestOpened", roll, null, profile.chest.price);
      } else {
        Roll roll = current;
        UUID instance = UUID.nameUUIDFromBytes(
            ("zombies/chest/"+match+"/"+roll.request.id+"/"+roll.prize).getBytes(StandardCharsets.UTF_8));
        boolean skill=profile.chest.skillPrizes.contains(roll.prize);
        if (skill)actor.loadout.replaceSkill(new SkillInstance(instance,profile.skills.get(roll.prize)));
        else if (existing != null) existing.refill();
        else {
          actor.loadout.replaceWeapon(
              slot,
              new WeaponInstance(instance, profile.weapon(roll.prize), profile.chest.awardLevel));
        }
        roll.stage = TransactionStage.CLAIMED;
        roll.finalized = now;
        current = null;
        transition(Stage.IDLE);
        emit(
            now,
            "ChestClaimed",
            roll,
            null,
            0,
            skill ? new Claim(actor.loadout.skill())
                : new Claim(actor.loadout.weapon(slot), slot, existing != null));
      }
    }

    public void rollback() {
      Objects.requireNonNull(before).undo();
    }
  }

  private final class Before {
    final LifeStateMachine.Snapshot players = life.snapshot();
    final DeterministicRandom.Snapshot random = prizes.snapshot();
    final Stage savedStage = stage;
    final Roll active = current;
    final TransactionStage rollStage = current == null ? null : current.stage;
    final long rollFinalized = current == null ? -1 : current.finalized;
    final long savedRevision = revision, savedSequence = sequence;
    final int eventCount = events.size();
    final Map<UUID, Roll> history = new LinkedHashMap<>(rolls);

    void undo() {
      life.undo(players);
      prizes.undo(random);
      stage = savedStage;
      current = active;
      if (active != null) {
        active.stage = rollStage;
        active.finalized = rollFinalized;
      }
      rolls.clear();
      rolls.putAll(history);
      revision = savedRevision;
      sequence = savedSequence;
      while (events.size() > eventCount) events.remove(events.size() - 1);
    }
  }

  private void settle(long now) {
    if (current == null) return;
    if (now >= current.deadline) {
      Roll expired = current;
      expired.stage = TransactionStage.EXPIRED;
      expired.finalized = now;
      expired.message = MessageState.QUEUED;
      notices.put(expired.request.id, new Notice(match, expired, now));
      current = null;
      transition(Stage.IDLE);
      emit(now, "ChestExpired", expired, null, 0);
    } else if (current.stage == TransactionStage.ROLLING && now >= current.award) {
      current.stage = TransactionStage.CLAIMABLE;
      transition(Stage.CLAIMABLE);
      emit(now, "ChestAwarded", current, current.prize, 0);
    }
  }

  /** P8 animation and migration; only visual stream can change the temporary display. */
  public void tick(long now) {
    primary();
    Checks.require(
        loop != null
            && loop.phase() == ArenaEventLoop.Phase.P8
            && now == loop.commerceTick(),
        "Chest outside current P8");
    if (closed) return;
    settle(now);
    if (stage == Stage.ROLLING) {
      while (current.frame < profile.chest.animationTicks.size()
          && now - current.started >= profile.chest.animationTicks.get(current.frame)) {
        String display = profile.chest.pool.get(visual.nextInt(profile.chest.pool.size()));
        current.frame++;
        current.displayWeapon = display;
        emit(now, "ChestRollFrame", current, display, 0);
      }
    }
    if (stage == Stage.IDLE && pendingRound != 0) beginMigration(now);
    else if (stage == Stage.MIGRATING && now >= migrationEnd) {
      Checks.require(port.validSite(destination), "Selected chest destination became invalid");
      long nextGeneration = Math.addExact(generation, 1);
      site = destination;
      destination = null;
      generation = nextGeneration;
      pendingRound = 0;
      transition(Stage.IDLE);
      emit(now, "ChestMigrationCompleted", null, null, 0);
    }
  }

  /** Exact P9 clear callback. Repeated callbacks for a round never draw another destination. */
  public void roundCleared(int round, boolean terminal, long now) {
    primary();
    Checks.require(
        loop != null
            && loop.phase() == ArenaEventLoop.Phase.P9
            && now == loop.commerceTick()
            && round == loop.flow().round(),
        "Foreign chest clear");
    if (closed || terminal || !cleared.add(round)) return;
    Checks.require(pendingRound == 0, "Overlapping chest migration requests");
    pendingRound = round;
    revision = Math.addExact(revision, 1);
    emit(now, "ChestMigrationRequested", null, null, 0);
  }

  public void adminRoundSkipped(int nextRound, long now) {
    primary();
    Checks.require(loop != null && now == loop.commerceTick() && !closed,
        "Foreign administrator chest request");
    cleared.removeIf(round -> round >= nextRound);
    if (pendingRound == 0 && stage != Stage.MIGRATING) {
      pendingRound = Math.max(1, loop.flow().round());
      revision = Math.addExact(revision, 1);
      emit(now, "ChestMigrationRequested", null, null, 0);
    }
  }

  private void beginMigration(long now) {
    SortedMap<String, List<SpatialDefinition.ChestSite>> candidates = new TreeMap<>();
    for (SpatialDefinition.ChestSite candidate : profile.chest.sites.values())
      if (!candidate.region.equals(site.region)
          && regions.isOpen(candidate.region)
          && port.validSite(candidate))
        candidates.computeIfAbsent(candidate.region, ignored -> new ArrayList<>()).add(candidate);
    if (candidates.isEmpty()) {
      pendingRound = 0;
      revision = Math.addExact(revision, 1);
      emit(now, "ChestMigrationStayed", null, null, 0);
      return;
    }
    long end = Math.addExact(now, profile.chest.migrationTicks);
    List<String> eligible = new ArrayList<>(candidates.keySet());
    List<SpatialDefinition.ChestSite> inRegion =
        candidates.get(eligible.get(moves.nextInt(eligible.size())));
    inRegion.sort(Comparator.comparing(c -> c.id));
    destination = inRegion.get(moves.nextInt(inRegion.size()));
    migrationEnd = end;
    transition(Stage.MIGRATING);
    emit(now, "ChestMigrationStarted", null, null, 0);
  }

  /**
   * P10 only. Offline notices survive until same-match rejoin; teardown explicitly discards them.
   */
  public void publishNotices() {
    primary();
    Checks.require(
        loop != null && loop.phase() == ArenaEventLoop.Phase.P10, "Chest notices outside P10");
    List<Notice> batch = new ArrayList<>(notices.values());
    batch.sort(Comparator.comparing(n -> n.receipt.toString()));
    for (Notice notice : batch) {
      PlayerSession p = life.player(notice.actor);
      long connection = loop.connectionGeneration(p.id);
      if (p.connected()
          && !p.permanentlyLeft()
          && connection > 0
          && port.expired(notice, connection)) {
        notices.remove(notice.receipt);
        rolls.get(notice.receipt).message = MessageState.DELIVERED;
      }
    }
  }

  public void terminate(long now) {
    primary();
    if (closed) return;
    closed = true;
    Roll aborted = current;
    if (aborted != null) {
      aborted.stage = TransactionStage.ABORTED;
      aborted.finalized = now;
    }
    for (Notice notice : notices.values())
      rolls.get(notice.receipt).message = MessageState.DISCARDED;
    notices.clear();
    current = null;
    pendingRound = 0;
    destination = null;
    transition(Stage.IDLE);
    emit(now, "ChestAborted", aborted, null, 0);
  }
}

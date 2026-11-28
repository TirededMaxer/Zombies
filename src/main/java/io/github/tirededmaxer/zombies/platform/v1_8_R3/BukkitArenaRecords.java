package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.EnemyCombatService;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ShopContent;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.persistence.MatchRecordStore;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import io.github.tirededmaxer.zombies.world.*;
import java.time.Instant;
import java.util.*;
import org.bukkit.Bukkit;

/** Actual committed arena-event consumer. No domain action is rerun to write a record. */
public final class BukkitArenaRecords implements AutoCloseable {
  private static final class Personal {
    String name;
    long rounds, doors, boards, ticks;
    final Set<Integer> cleared = new HashSet<>();
  }

  private static final class RoundRecord {
    final String stream, type;
    final int round;
    final long tick;
    final JsonObject payload;

    RoundRecord(String stream, String type, int round, long tick, JsonObject payload) {
      this.stream = stream;
      this.type = type;
      this.round = round;
      this.tick = tick;
      this.payload = payload;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitArenaGraph graph;
  private final MatchRecordStore.Match store;
  private final long seed;
  private final UUID worldId;
  private final Map<String, Long> through = new HashMap<>();
  private final Map<UUID, Personal> roster = new LinkedHashMap<>();
  private final Set<UUID> timed = new HashSet<>();
  private final Set<UUID> openedDoors = new HashSet<>();
  private final Deque<MatchStateMachine.Transition> transitions = new ArrayDeque<>();
  private final Deque<RoundRecord> rounds = new ArrayDeque<>();
  private final Set<String> blocked = new HashSet<>();
  private long lastTimeTick, nextSnapshot = 200, flowSequence;
  private String startedUtc, endedUtc, reason;
  private MatchStateMachine.State outcome;
  private JsonObject frozenResult;
  private boolean terminalRecorded, closed, adminModified;

  public void adminIntervention() {
    primary();
    adminModified = true;
  }

  public BukkitArenaRecords(BukkitArenaGraph graph, MatchRecordStore storage, long seed) {
    this.graph = Objects.requireNonNull(graph);
    this.seed = seed;
    worldId = graph.world().world().getUID();
    JsonObject header =
        object(
            "profileId",
            graph.loop().profile().id,
            "profileRevision",
            graph.loop().profile().revision,
            "seed",
            seed,
            "worldUuid",
            worldId.toString(),
            "preparedUtc",
            Instant.now().toString());
    store = storage.begin(graph.loop().matchId(), header);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread() && !closed,
        "Arena records off owner/closed");
  }

  public boolean ready() {
    primary();
    return store.ready() && blocked.isEmpty();
  }

  public boolean released() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena records off owner");
    return closed || frozenResult != null && store.durable();
  }

  public Optional<JsonObject> resultView() {
    primary();
    return frozenResult == null ? Optional.empty() : Optional.of(frozenResult.deepCopy());
  }

  public int pending() {
    primary();
    return store.pending();
  }

  public JsonObject diagnosticView() {
    primary();
    return snapshot(graph.loop().clock(), true);
  }

  private void event(String stream, long sequence, long tick, String type, JsonObject payload) {
    primary();
    if (frozenResult != null || sequence <= through.getOrDefault(stream, 0L)) return;
    store.event(stream + "/" + sequence, type, tick, payload);
    through.put(stream, sequence);
  }

  private Personal personal(UUID id) {
    return roster.computeIfAbsent(id, ignored -> new Personal());
  }

  private void captureRoster() {
    for (PlayerSession p : graph.life().players()) {
      Personal values = personal(p.id);
      org.bukkit.entity.Player player = Bukkit.getPlayer(p.id);
      if (player != null && graph.loop().connectionGeneration(p.id) > 0)
        values.name = player.getName();
      if (values.name == null) values.name = p.id.toString();
    }
  }

  public void roundStarted(int round, boolean first, long tick) {
    primary();
    if (startedUtc == null) {
      startedUtc = Instant.now().toString();
      lastTimeTick = tick;
      captureRoster();
    }
    rounds.add(
        new RoundRecord(
            "round_start",
            "ROUND_STARTED",
            round,
            tick,
            object(
                "round", round, "first", first, "difficulty", graph.loop().flow().difficulty())));
  }

  public void roundCleared(int round, boolean terminal, long tick) {
    primary();
    JsonArray members = new JsonArray();
    for (PlayerSession p : graph.life().players()) {
      if (!p.connected() || p.permanentlyLeft()) continue;
      Personal v = personal(p.id);
      if (v.cleared.add(round)) v.rounds++;
      members.add(p.id.toString());
    }
    JsonObject payload = object("round", round, "terminal", terminal);
    payload.add("connectedRoster", members);
    rounds.add(new RoundRecord("round_clear", "ROUND_CLEARED", round, tick, payload));
  }

  public void life(LifeStateMachine.LifeEvent e) {
    primary();
    blocked.add("life");
    event(
        "life",
        e.sequence,
        e.tick,
        "PLAYER_" + e.name.toUpperCase(Locale.ROOT),
        object(
            "actor",
            e.actor,
            "target",
            e.target,
            "cause",
            e.cause.name(),
            "actorConnection",
            e.actorConnection,
            "targetConnection",
            e.targetConnection,
            "actorGeneration",
            e.actorGeneration,
            "targetGeneration",
            e.targetGeneration,
            "bleedRemaining",
            e.bleedRemaining,
            "rescueTicks",
            e.rescueTicks));
    blocked.remove("life");
  }

  public void combat(
      List<MobLifecycleService.Event> mobs,
      List<ArenaCombatServices.HitEvent> hits,
      List<EnemyCombatService.DamageEvent> damage) {
    primary();
    blocked.add("combat");
    for (MobLifecycleService.Event e : mobs)
      event(
          "mobs",
          e.sequence,
          e.tick,
          "MOB_" + e.kind.name(),
          object(
              "id",
              e.plan.id,
              "family",
              e.plan.mob,
              "visual",
              e.plan.visual.id,
              "origin",
              e.plan.origin.name(),
              "parent",
              e.plan.parent,
              "round",
              e.plan.round,
              "wave",
              e.plan.wave,
              "killer",
              e.killer,
              "removal",
              e.removal == null ? null : e.removal.name(),
              "detail",
              e.detail));
    for (ArenaCombatServices.HitEvent e : hits)
      event(
          "hits",
          e.sequence,
          e.tick,
          "WEAPON_HIT",
          object(
              "actor",
              e.owner,
              "connection",
              e.connection,
              "mob",
              e.target,
              "family",
              e.mob,
              "appliedHp",
              e.appliedHp,
              "remainingHp",
              e.remainingHp,
              "gold",
              e.gold,
              "killed",
              e.killed,
              "periodic",
              e.periodic,
              "damageKind",
              e.damageKind));
    for (EnemyCombatService.DamageEvent e : damage)
      event(
          "damage",
          e.sequence,
          e.tick,
          "ENEMY_DAMAGE",
          object(
              "source",
              e.source,
              "family",
              e.family,
              "target",
              e.player,
              "appliedHp",
              e.appliedHp,
              "rawHp",
              e.rawHp,
              "life",
              e.life.name(),
              "deathGeneration",
              e.deathGeneration));
    blocked.remove("combat");
  }

  public void economy(
      List<ShopService.Event> shops,
      List<TeamMachineService.Event> machine,
      List<ChestController.Event> chest,
      List<PowerupController.Event> powerups) {
    primary();
    blocked.add("economy");
    for (ShopService.Event e : shops)
      event(
          "shops",
          e.sequence,
          e.tick,
          "SHOP_" + e.kind,
          object(
              "receipt",
              e.receipt,
              "actor",
              e.actor,
              "connection",
              e.connection,
              "charged",
              e.charged,
              "product",
              e.product,
              "item",
              e.item,
              "weapon",
              e.weapon,
              "weaponLevel",
              e.weaponLevel,
              "replacedPerk",
              e.replacedPerk,
              "perkLevel",
              e.perkLevel));
    for (TeamMachineService.Event e : machine) {
      JsonObject value =
          object(
              "receipt",
              e.receipt,
              "actor",
              e.actor,
              "connection",
              e.connection,
              "charged",
              e.charged,
              "action",
              e.action.name(),
              "round",
              e.round);
      value.add("players", array(e.players));
      value.add("killed", array(e.killed));
      event("machine", e.sequence, e.tick, "TEAM_" + e.kind, value);
    }
    for (ChestController.Event e : chest) {
      if (e.kind.equals("ChestRollFrame")) continue;
      JsonObject value =
          object(
              "site",
              e.site,
              "target",
              e.target,
              "generation",
              e.generation,
              "charged",
              e.charged,
              "displayWeapon",
              e.displayWeapon);
      if (e.transaction != null)
        value.add(
            "transaction",
            object(
                "receipt",
                e.transaction.receipt,
                "actor",
                e.transaction.actor,
                "connection",
                e.transaction.connection,
                "prize",
                e.transaction.prize,
                "prizeKind",
                e.transaction.prize==null?null:
                    graph.loop().profile().chest.skillPrizes.contains(e.transaction.prize)?"SKILL":"WEAPON",
                "stage",
                e.transaction.stage.name(),
                "award",
                e.transaction.award,
                "deadline",
                e.transaction.deadline));
      if(e.claim!=null) value.add("claim",object("weapon",e.claim.weapon,
          "skill",e.claim.skill,"skillInstance",e.claim.skillInstance,"slot",e.claim.slot,
          "level",e.claim.level,"duplicate",e.claim.duplicate));
      event("chest", e.sequence, e.tick, "CHEST_" + e.kind, value);
    }
    for (PowerupController.Event e : powerups)
      event(
          "powerups",
          e.sequence,
          e.tick,
          "POWERUP_" + e.name,
          object(
              "actor",
              e.actor,
              "kind",
              e.kind == null ? null : e.kind.name(),
              "drop",
              e.drop == null ? null : e.drop.id,
              "effectEnd",
              e.effectEnd,
              "effectGeneration",
              e.effectGeneration));
    blocked.remove("economy");
  }

  public void publishWorld(
      List<DoorService.OpenEvent> doors,
      List<WindowService.BreakEvent> breaks,
      List<WindowService.RepairEvent> repairs,
      List<WindowService.CancelEvent> cancellations) {
    primary();
    blocked.add("world");
    for (DoorService.OpenEvent e : doors) {
      if (openedDoors.contains(e.receipt) || frozenResult != null) continue;
      store.event(
          "door/" + e.receipt,
          "DOOR_OPENED",
          e.tick,
          object(
              "receipt",
              e.receipt,
              "actor",
              e.actor,
              "connection",
              e.connection,
              "door",
              e.clickedDoor,
              "destination",
              e.destinationRegion,
              "unlockedRegion",
              e.unlockedRegion));
      openedDoors.add(e.receipt);
      if (e.unlockedRegion != null
          && graph.loop().profile().spatial.doors.get(e.clickedDoor).price > 0)
        personal(e.actor).doors++;
    }
    for (WindowService.BreakEvent e : breaks)
      event(
          "window_break",
          e.sequence,
          e.tick,
          "WINDOW_BROKEN",
          object("window", e.window, "mob", e.mob, "board", block(e.board)));
    for (WindowService.RepairEvent e : repairs) {
      long previous = through.getOrDefault("window_repair", 0L);
      event(
          "window_repair",
          e.sequence,
          e.tick,
          "WINDOW_REPAIRED",
          object(
              "window",
              e.window,
              "player",
              e.player,
              "connection",
              e.connection,
              "gold",
              e.gold,
              "full",
              e.fullWindow,
              "board",
              block(e.board)));
      if (frozenResult == null && e.sequence > previous) personal(e.player).boards++;
    }
    for (WindowService.CancelEvent e : cancellations)
      event(
          "window_cancel",
          e.sequence,
          e.tick,
          "WINDOW_REPAIR_CANCELLED",
          object("window", e.window, "player", e.player, "connection", e.connection));
    blocked.remove("world");
  }

  public void terminate(MatchStateMachine.State outcome, String reason) {
    primary();
    if (this.outcome != null) {
      Checks.require(
          this.outcome == outcome && this.reason.equals(reason), "Changed terminal result");
      return;
    }
    this.outcome = outcome;
    this.reason = reason;
    endedUtc = Instant.now().toString();
  }

  /** P10 after all committed life/combat/economy/world prefixes have reached this consumer. */
  public void publish(List<MatchStateMachine.Transition> changes, ArenaClock clock) {
    primary();
    transitions.addAll(changes);
    if (frozenResult != null) {
      transitions.clear();
      return;
    }
    captureRoster();
    while (!rounds.isEmpty()) {
      RoundRecord e = rounds.peekFirst();
      event(e.stream, e.round, e.tick, e.type, e.payload);
      rounds.removeFirst();
    }
    while (!transitions.isEmpty()) {
      MatchStateMachine.Transition e = transitions.peekFirst();
      event(
          "flow",
          flowSequence + 1,
          clock.simulationTick(),
          "MATCH_TRANSITION",
          object("from", e.from.name(), "to", e.to.name(), "reason", e.reason, "round", e.round));
      flowSequence++;
      transitions.removeFirst();
    }
    if (startedUtc != null) {
      long elapsed = clock.simulationTick() - lastTimeTick;
      Checks.require(elapsed >= 0, "Match time reversed");
      for (UUID id : timed) personal(id).ticks = Math.addExact(personal(id).ticks, elapsed);
      lastTimeTick = clock.simulationTick();
      timed.clear();
      for (PlayerSession p : graph.life().players())
        if (p.connected() && !p.permanentlyLeft()) timed.add(p.id);
    }
    if (!blocked.isEmpty()) return;
    if (outcome != null) {
      if (!terminalRecorded) {
        store.event(
            "terminal",
            "MATCH_TERMINAL",
            clock.simulationTick(),
            object("outcome", outcome.name(), "reason", reason));
        terminalRecorded = true;
      }
      JsonObject result = result(clock);
      store.result(result);
      frozenResult = result;
    } else if (startedUtc != null && clock.simulationTick() >= nextSnapshot) {
      store.snapshot(snapshot(clock, false));
      nextSnapshot = clock.simulationTick() + 200;
    }
  }

  private JsonObject result(ArenaClock clock) {
    JsonObject value =
        object(
            "schemaVersion",
            1,
            "matchId",
            graph.loop().matchId(),
            "profileId",
            graph.loop().profile().id,
            "profileRevision",
            graph.loop().profile().revision,
            "difficulty",
            graph.loop().flow().difficulty(),
            "seed",
            seed,
            "startUtc",
            startedUtc,
            "endUtc",
            endedUtc,
            "durationTicks",
            clock.simulationTick(),
            "terminalReason",
            reason,
            "outcome",
            outcome.name(),
            "ranked",
            startedUtc != null && outcome != MatchStateMachine.State.ABORTED && !adminModified);
    JsonArray members = new JsonArray();
    for (PlayerSession p : graph.life().players()) {
      Personal v = personal(p.id);
      members.add(
          object(
              "uuid",
              p.id,
              "name",
              v.name,
              "zombiesKilled",
              graph.combat().mobs().kills(p.id),
              "roundsSurvived",
              v.rounds,
              "doorsOpened",
              v.doors,
              "windowsRepaired",
              v.boards,
              "teammatesRevived",
              p.revives(),
              "deaths",
              p.deaths(),
              "timeSurvivedTicks",
              v.ticks));
    }
    value.add("roster", members);
    return value;
  }

  private JsonObject snapshot(ArenaClock clock, boolean nativeNavigation) {
    JsonObject value =
        object(
            "schemaVersion",
            1,
            "matchId",
            graph.loop().matchId(),
            "profileRevision",
            graph.loop().profile().revision,
            "state",
            graph.loop().flow().state().name(),
            "simulationTick",
            clock.simulationTick(),
            "roundTick",
            clock.roundTick(),
            "round",
            graph.loop().flow().round(),
            "difficulty",
            graph.loop().flow().difficulty(),
            "primaryAlive",
            graph.combat().mobs().primaryAlive(),
            "childAlive",
            graph.combat().mobs().childAlive());
    value.add("openRegions", array(graph.regions().opened()));
    value.addProperty("serviceTick", clock.serviceTick());
    value.addProperty("worldUuid", worldId.toString());
    value.addProperty("profileId", graph.loop().profile().id);
    value.addProperty("lastAppliedSequence", store.appliedSequence());
    value.addProperty("lastAcknowledgedSequence", store.acknowledgedSequence());
    value.addProperty("seed", seed);
    value.addProperty("pendingRecords", store.pending());
    value.addProperty("pendingEffectPlans", graph.effects().pendingPlans());
    value.add(
        "effectBudgetPerListener",
        object(
            "particles",
            graph.loop().profile().effects.particleBudget,
            "packets",
            graph.loop().profile().effects.packetBudget,
            "sounds",
            graph.loop().profile().effects.soundBudget));
    value.add("acceptedSequences", new Gson().toJsonTree(new TreeMap<>(through)));
    value.add("blockedStreams", array(new TreeSet<>(blocked)));
    Map<String, Map<String, Long>> random = new TreeMap<>(graph.loop().randomDiagnostics());
    random.put("spawn_window", graph.combat().mobs().randomDiagnostics());
    random.put("combat_spread", graph.combat().weapons().randomDiagnostics());
    random.put("enemy_spread", graph.combat().enemy().randomDiagnostics());
    random.putAll(graph.economy().chest().randomDiagnostics());
    value.add("randomStreams", new Gson().toJsonTree(random));
    RoundScheduler scheduler = graph.loop().scheduler();
    JsonArray queue = new JsonArray();
    if (scheduler != null) {
      for (RoundScheduler.Token token : scheduler.pendingTokens())
        queue.add(
            object(
                "mob",
                token.mob,
                "visual",
                token.visual,
                "round",
                token.round,
                "wave",
                token.wave,
                "plannedAt",
                token.plannedAt,
                "retryAt",
                token.retryAt(),
                "exceptions",
                token.exceptions()));
      value.addProperty("dispatchedWaves", scheduler.dispatched());
      value.addProperty("remainingPlanned", scheduler.remainingPlanned());
    }
    value.add("primaryQueue", queue);
    JsonArray children = new JsonArray();
    for (MobLifecycleService.PendingView child : graph.combat().mobs().pendingDiagnostics()) {
      JsonObject pending =
          object(
              "id",
              child.id,
              "parent",
              child.parent,
              "mob",
              child.mob,
              "queuedTick",
              child.queuedTick,
              "reason",
              child.reason,
              "failures",
              child.failures);
      pending.add("anchor", coordinates(child.anchor));
      pending.add("preferred", coordinates(child.preferred));
      children.add(pending);
    }
    value.add("childQueue", children);
    value.addProperty("orphanedEntities", graph.combat().mobs().orphanedEntities());
    JsonArray enemies = new JsonArray();
    for (MobLifecycleService.Entry entry : graph.combat().mobs().entries()) {
      JsonObject enemy =
          object(
              "id",
              entry.plan.id,
              "parent",
              entry.plan.parent,
              "mob",
              entry.plan.mob,
              "origin",
              entry.plan.origin,
              "bornTick",
              entry.plan.bornTick,
              "hp",
              entry.hostile.hp(),
              "window",
              entry.window,
              "exitedWindow",
              entry.exitedWindow());
      enemy.add("feet", coordinates(entry.hostile.feet()));
      enemy.add("ai", new Gson().toJsonTree(graph.combat().ai().view(entry.plan.id)));
      if (nativeNavigation)
        enemy.add("navigation", new Gson().toJsonTree(graph.nativeMobs().navigationView(entry)));
      enemies.add(enemy);
    }
    value.add("enemies", enemies);
    ChestController chest = graph.economy().chest();
    JsonObject box =
        object(
            "stage",
            chest.stage(),
            "site",
            chest.site().id,
            "generation",
            chest.generation(),
            "revision",
            chest.revision(),
            "migrationTarget",
            chest.migrationTarget(),
            "migrationEnd",
            chest.migrationEnd());
    ChestController.Transaction tx = chest.transaction();
    if (tx != null)
      box.add(
          "transaction",
          object(
              "receipt",
              tx.receipt,
              "actor",
              tx.actor,
              "connection",
              tx.connection,
              "stage",
              tx.stage,
              "started",
              tx.started,
              "award",
              tx.award,
              "deadline",
              tx.deadline,
              "finalized",
              tx.finalized,
              "prize",
              tx.prize,
              "seedDraw",
              tx.seedDraw));
    value.add("chest", box);
    value.addProperty("powerOn", graph.economy().shops().powerOn());
    value.addProperty("powerupSeededOffset", graph.economy().powerups().seededOffset());
    value.addProperty("instaKillEnd", graph.economy().powerups().instaEnd());
    value.addProperty("doubleGoldEnd", graph.economy().powerups().goldEnd());
    value.addProperty("weaponProjectiles", graph.combat().weapons().damagingProjectiles());
    value.addProperty("enemyProjectiles", graph.combat().enemy().damagingProjectiles());
    JsonArray members = new JsonArray();
    for (PlayerSession p : graph.life().players()) {
      JsonObject member =
          object(
              "uuid",
              p.id,
              "connected",
              p.connected(),
              "life",
              p.life().name(),
              "hp",
              p.hp(),
              "gold",
              p.wallet.balance(),
              "deathGeneration",
              p.deathGeneration());
      member.addProperty("connectionGeneration", graph.loop().connectionGeneration(p.id));
      member.addProperty("permanentlyLeft", p.permanentlyLeft());
      member.addProperty("maxHealth", p.maxHealth());
      member.addProperty("walkSpeed", p.walkSpeed());
      member.addProperty("yaw", p.yaw());
      member.addProperty("pitch", p.pitch());
      member.addProperty("invulnerableUntil", p.invulnerableUntil());
      member.addProperty("bleedRemaining", p.bleedRemaining());
      member.addProperty("rescueProgress", p.rescueProgress());
      member.addProperty(
          "rescueOwner", p.rescueOwner() == null ? null : p.rescueOwner().toString());
      member.addProperty(
          "rescueTarget", p.rescueTarget() == null ? null : p.rescueTarget().toString());
      member.add("feet", coordinates(p.feet()));
      member.add("downAnchor", coordinates(p.downAnchor()));
      member.addProperty("selectedSlot", p.loadout.selectedSlot());
      member.addProperty(
          "upperArmor", p.loadout.armor(true) == null ? null : p.loadout.armor(true).name());
      member.addProperty(
          "lowerArmor", p.loadout.armor(false) == null ? null : p.loadout.armor(false).name());
      JsonObject armorSlots = new JsonObject();
      for (ShopContent.ArmorSlot slot : ShopContent.ArmorSlot.values()) {
        ShopContent.ArmorQuality quality = p.loadout.armor(slot);
        armorSlots.addProperty(slot.name(), quality == null ? null : quality.name());
      }
      member.add("armorSlots", armorSlots);
      member.add("perks", array(p.loadout.perks()));
      JsonObject levels = new JsonObject();
      for (String perk : p.loadout.perks()) if (perk != null) levels.addProperty(perk, p.loadout.perkLevel(perk));
      member.add("perkLevels", levels);
      JsonArray weapons = new JsonArray();
      for (int slot = 0; slot <= 3; slot++) {
        WeaponInstance w = p.loadout.weapon(slot);
        if (w == null) continue;
        JsonObject weapon =
            object(
                "instance",
                w.id,
                "weapon",
                w.definition.id,
                "level",
                w.level(),
                "clip",
                w.clip(),
                "reserve",
                w.reserve(),
                "generation",
                w.generation());
        weapon.addProperty("slot", slot);
        weapon.addProperty("nextAttackTick", w.nextAttackTick());
        weapon.addProperty("reloadEndTick", w.reloadEndTick());
        weapons.add(weapon);
      }
      member.add("weapons", weapons);
      io.github.tirededmaxer.zombies.player.SkillInstance skill = p.loadout.skill();
      member.add("skill", skill == null ? JsonNull.INSTANCE : object(
          "instance", skill.id, "skill", skill.definition.id, "slot", 4,
          "cooldownRemaining", skill.remaining(graph.loop().clock().simulationTick())));
      members.add(member);
    }
    value.add("players", members);
    return value;
  }

  private static JsonElement coordinates(Vec3 point) {
    if (point == null) return JsonNull.INSTANCE;
    JsonArray value = new JsonArray();
    value.add(point.x);
    value.add(point.y);
    value.add(point.z);
    return value;
  }

  public void abandonConstruction(Throwable failure) {
    primary();
    terminate(MatchStateMachine.State.ABORTED, "CONSTRUCTION_FAILED");
    publish(Collections.emptyList(), graph.loop().clock());
    store.releaseAfterWrite();
  }

  @Override
  public void close() {
    if (closed) return;
    primary();
    Checks.require(released(), "Result persistence still pending");
    store.release();
    roster.clear();
    timed.clear();
    through.clear();
    openedDoors.clear();
    closed = true;
  }

  private static String block(BlockPos p) {
    return p.x + "," + p.y + "," + p.z;
  }

  private static JsonArray array(Collection<?> values) {
    JsonArray result = new JsonArray();
    for (Object value : values) {
      if (value == null) result.add(JsonNull.INSTANCE);
      else if (value instanceof Number) result.add((Number) value);
      else result.add(String.valueOf(value));
    }
    return result;
  }

  private static JsonObject object(Object... fields) {
    JsonObject value = new JsonObject();
    for (int i = 0; i < fields.length; i += 2) {
      String key = (String) fields[i];
      Object field = fields[i + 1];
      if (field == null) value.add(key, JsonNull.INSTANCE);
      else if (field instanceof Boolean) value.addProperty(key, (Boolean) field);
      else if (field instanceof Number) value.addProperty(key, (Number) field);
      else value.addProperty(key, field.toString());
    }
    return value;
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.combat.EnemyCombatService;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.player.LifeStateMachine;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.DoorService;
import io.github.tirededmaxer.zombies.world.PrisonBoiler;
import io.github.tirededmaxer.zombies.world.PrisonElectrocution;
import io.github.tirededmaxer.zombies.world.PrisonEscape;
import io.github.tirededmaxer.zombies.world.WindowService;
import java.util.*;
import java.util.function.Function;

/** Committed business text and effects. Delivery never repeats payment, a roll or combat. */
public final class BukkitArenaMessages implements AutoCloseable {
  private static final class Rejection {
    final LegacyPacketSender.Frame frame;
    final String id, key;
    final ShopContent.Product product;
    final long expires;
    final boolean purchase;

    Rejection(
        LegacyPacketSender.Frame frame,
        String id,
        String key,
        ShopContent.Product product,
        long expires,
        boolean purchase) {
      this.frame = frame;
      this.id = id;
      this.key = key;
      this.product = product;
      this.expires = expires;
      this.purchase = purchase;
    }
  }

  private static final class Source {
    final long until;
    final boolean service;
    final LifeStateMachine.LifeEvent rescue;

    Source(long until, boolean service) {
      this(until, service, null);
    }

    Source(long until, boolean service, LifeStateMachine.LifeEvent rescue) {
      this.until = until;
      this.service = service;
      this.rescue = rescue;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitArenaGraph graph;
  private final TextCatalog texts;
  private final Map<String, List<LegacyPacketSender.Frame>> audiences = new HashMap<>();
  private final Set<String> delivered = new HashSet<>();
  private final Map<EffectRequest, Source> sources = new IdentityHashMap<>();
  private final Deque<Runnable> flow = new ArrayDeque<>();
  private final Deque<Rejection> rejections = new ArrayDeque<>();
  private final Map<String, Long> rejectionCooldowns = new HashMap<>();
  private final Map<ReasonCode, String> rejectionKeys = new EnumMap<>(ReasonCode.class);
  private long rejectionSequence;
  private final Deque<LifeStateMachine.LifeEvent> life = new ArrayDeque<>();
  private final Map<UUID, EnemyCombatService.DamageEvent> downSources = new HashMap<>();
  private final Map<UUID,Long> electricalDownSources=new HashMap<>();
  private final Map<UUID, LifeStateMachine.LifeEvent> rescuing = new HashMap<>();
  private final java.util.logging.Logger logger;
  private final List<DoorService.OpenEvent> pendingDoors = new ArrayList<>();
  private final Deque<PrisonBuildables.Event> pendingBuildables=new ArrayDeque<>();
  private final Deque<PrisonBoiler.Event> pendingBoiler=new ArrayDeque<>();
  private final Deque<PrisonElectrocution.Event> pendingElectrocution=new ArrayDeque<>();
  private final Deque<PrisonEscape.Event> pendingEscape=new ArrayDeque<>();
  private final List<WindowService.BreakEvent> pendingBreaks = new ArrayList<>();
  private final List<WindowService.RepairEvent> pendingRepairs = new ArrayList<>();
  private final List<WindowService.CancelEvent> pendingCancellations = new ArrayList<>();
  private final Set<UUID> openedDoors = new HashSet<>();
  private long breakThrough, repairThrough, cancelThrough;
  private long shopsThrough, teamsThrough, chestsThrough, powerupsThrough, flowSequence;
  private long lifeCaptured, mobThrough, hitThrough;
  private int startedRound, clearedRound;
  private int intermissionSecond = -1;
  private boolean closed;

  public BukkitArenaMessages(BukkitArenaGraph graph, java.util.logging.Logger logger) {
    this.graph = Objects.requireNonNull(graph);
    this.logger = Objects.requireNonNull(logger);
    texts = new TextCatalog(graph.loop().profile());
    for (com.google.gson.JsonElement item :
        graph.loop().profile().document("reason-codes").getAsJsonArray("codes")) {
      com.google.gson.JsonObject row = item.getAsJsonObject();
      rejectionKeys.put(
          ReasonCode.valueOf(row.get("code").getAsString()),
          row.get("default_text_key").getAsString());
    }
    if(texts.keys().contains("prison.weapon.wall_refill_blocked"))
      rejectionKeys.put(ReasonCode.WALL_REFILL_BLOCKED,"prison.weapon.wall_refill_blocked");
    if(texts.keys().contains("prison.power.electrified"))
      rejectionKeys.put(ReasonCode.WATER_ELECTRIFIED,"prison.power.electrified");
  }

  /** Capture only feedback identity; never retry the rejected gameplay action to display it. */
  public void rejected(
      LegacyPacketSender.Frame frame,
      ReasonCode reason,
      ShopContent.Product product,
      boolean teamMachine) {
    rejected(frame, reason, product, teamMachine, product != null);
  }

  public void purchaseRejected(
      LegacyPacketSender.Frame frame, ReasonCode reason,
      ShopContent.Product product, boolean teamMachine) {
    rejected(frame, reason, product, teamMachine, true);
  }

  public void doorRejected(LegacyPacketSender.Frame frame,ReasonCode reason,SpatialDefinition.Door door) {
    String key=reason==ReasonCode.NOT_READY && door.requiredKey!=null && !graph.hasPrisonKey(door.requiredKey)
        ? "prison.door.requires."+door.requiredKey
        :reason==ReasonCode.ALREADY_OWNED?"door.opened"
        :reason==ReasonCode.NOT_ACCESSIBLE?"door.side":null;
    rejected(frame,reason,null,false,true,key);
  }

  public void rejected(
      LegacyPacketSender.Frame frame, ReasonCode reason,
      ShopContent.Product product, boolean teamMachine, boolean purchase) {
    rejected(frame, reason, product, teamMachine, purchase, null);
  }

  public void prisonRejected(LegacyPacketSender.Frame frame,ReasonCode reason,String action) {
    String key=null;
    if (reason==ReasonCode.ALREADY_OWNED) key=action.equals("boiler") && graph.prisonBoiler().powerAvailable()
        ?"prison.boiler.done":"prison."+action+".busy";
    else if (reason==ReasonCode.NOT_ACCESSIBLE && action.equals("escape")) key="prison.escape.team";
    else if (reason==ReasonCode.POWER_OFF) key="prison.escape.power";
    else if (reason==ReasonCode.NOT_ACCESSIBLE || reason==ReasonCode.NO_SAFE_POSITION)
      key="interaction.blocked";
    rejected(frame,reason,null,false,true,key);
  }

  public void teamRejected(LegacyPacketSender.Frame frame,ReasonCode reason,String action) {
    String key=reason==ReasonCode.NO_TARGETS?"team."+action+".none"
        :reason==ReasonCode.COOLDOWN?"team.cooldown"
        :reason==ReasonCode.NO_SAFE_POSITION && action.equals("full_revive")?"team.revive.space":null;
    rejected(frame,reason,null,true,true,key);
  }

  public void chestRejected(LegacyPacketSender.Frame frame, ReasonCode reason, boolean purchase) {
    chestRejected(frame, reason, purchase, null);
  }

  public void chestRejected(
      LegacyPacketSender.Frame frame, ReasonCode reason, boolean purchase, String requestedSite) {
    boolean inactive = purchase && reason == ReasonCode.STALE_VIEW && requestedSite != null
        && !requestedSite.equals(graph.economy().chest().site().id);
    rejected(frame, reason, null, false, purchase,
        inactive ? "WeaponsChest/NotActive"
            : reason == ReasonCode.STALE_VIEW ? "WeaponsChest/Moved"
            : reason == ReasonCode.ALREADY_OWNED ? "chest.skill_owned"
            : reason == ReasonCode.WRONG_STATE && !purchase ? "chest.wait" : null);
  }

  private void rejected(
      LegacyPacketSender.Frame frame, ReasonCode reason,
      ShopContent.Product product, boolean teamMachine, boolean purchase, String override) {
    primary();
    if (reason == ReasonCode.OK
        || reason == ReasonCode.DEFERRED
        || !graph.displays().current(frame)) return;
    if (product != null)
      Checks.require(
          graph.loop().profile().shops.products.get(product.id) == product,
          "Foreign rejection product");
    String key = override != null ? override : rejectionKeys.get(reason);
    if (key == null || key.equals("none")) return;
    if (reason == ReasonCode.NOT_READY && product != null) {
      key=product.requiredBuildable != null && !graph.hasPrisonKey(product.requiredBuildable)
          ?product.requiredBuildable.equals("the_baller")?"prison.baller.requires":"prison.turret.requires"
          :"shop.unavailable";
    } else if (reason == ReasonCode.ALREADY_OWNED && override == null) {
      if (product == null) key = "interaction.owned";
      else
        switch (product.kind) {
          case PERK:
            key = "Shop/Perks/AlreadyPurchased";
            break;
          case ARMOR:
            key = "Shop/Armor/AlreadyWearing";
            break;
          case POWER:
            key = "PowerSwitch/AlreadyActivated";
            break;
          case SKILL:
            key = "shop.skill_owned";
            break;
          case WEAPON:
            key = "shop.weapon_owned";
            break;
          default:
            key = "interaction.owned";
        }
    } else if (reason == ReasonCode.POWER_OFF) {
      if (teamMachine) key = "TeamMachine/RequiresPower";
      else if (product != null) key = "shop.power";
    } else if (reason == ReasonCode.EXPIRED) {
      // The actual expiration event owns its one private prize-removal message.
      key = "detail.stale_view";
    }
    if (product != null) {
      if (reason==ReasonCode.NOT_ACCESSIBLE) key="shop.access";
      else if (reason==ReasonCode.INVALID_ITEM && product.kind==ShopContent.Kind.UPGRADE)
        key="shop.upgrade_invalid";
      else if (reason==ReasonCode.MAX_LEVEL) key="shop.upgrade_max";
    }
    long now = graph.loop().clock().serviceTick();
    String identity =
        frame.viewer
            + "/"
            + frame.connection
            + "/"
            + reason
            + "/"
            + purchase + "/"
            + (product == null ? (teamMachine ? "team" : "general") : product.id);
    if (now < rejectionCooldowns.getOrDefault(identity, 0L) || rejections.size() >= 256) return;
    rejectionCooldowns.put(identity, now + 20);
    rejections.add(
        new Rejection(frame, "rejection/" + (++rejectionSequence), key, product, now + 40, purchase));
  }

  private TextCatalog.Value perk(String id, LegacyPacketSender.Frame frame) {
    int level = 1;
    for (PlayerSession player : graph.life().players())
      if (player.id.equals(frame.viewer)) level = Math.max(1, player.loadout.perkLevel(id));
    return perk(id, frame, level);
  }

  private TextCatalog.Value perk(String id, LegacyPacketSender.Frame frame, int level) {
    StringBuilder pascal = new StringBuilder();
    for (String word : id.split("_"))
      pascal.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
    return TextCatalog.Value.styled(texts.render("legacy/Perks/" + pascal + "/DisplayName",
        graph.displays().locale(frame), Collections.emptyMap()) + UiRenderer.perkTierSuffix(level,
            graph.loop().profile().shops.perkMaxLevels.get(id)));
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && !closed, "Business messages off owner/closed");
  }

  private void publication() {
    primary();
    Checks.require(graph.loop().phase() == ArenaEventLoop.Phase.P10, "Business output outside P10");
    graph.displays().preparePublish();
  }

  private Map<String, TextCatalog.Value> context() {
    Map<String, TextCatalog.Value> values = new HashMap<>();
    values.put("prefix", TextCatalog.Value.styled(""));
    return values;
  }

  private TextCatalog.Value number(long n) {
    return TextCatalog.Value.plain(Long.toString(n));
  }

  private TextCatalog.Value localized(String key, LegacyPacketSender.Frame frame) {
    return TextCatalog.Value.styled(
        texts.render(key, graph.displays().locale(frame), Collections.emptyMap()));
  }

  private TextCatalog.Value weapon(String id, int level, LegacyPacketSender.Frame frame) {
    return localized(graph.loop().profile().ui.prize(id, level).nameKey, frame);
  }

  private List<LegacyPacketSender.Frame> audience(String id) {
    return audiences.computeIfAbsent(
        id,
        key -> {
          List<LegacyPacketSender.Frame> result = new ArrayList<>();
          for (PlayerSession player : graph.life().players()) {
            LegacyPacketSender.Frame frame =
                graph.displays().frame(player.id, graph.loop().connectionGeneration(player.id));
            if (frame != null && graph.displays().current(frame)) result.add(frame);
          }
          return result;
        });
  }

  private void text(
      String id,
      UUID actor,
      long connection,
      String key,
      String subtitle,
      ArenaHudScene.Priority priority,
      Function<LegacyPacketSender.Frame, Map<String, TextCatalog.Value>> values) {
    publication();
    for (LegacyPacketSender.Frame frame : audience(id)) {
      if (actor != null && (!frame.viewer.equals(actor) || frame.connection != connection))
        continue;
      String delivery = id + "/" + frame.viewer + "/" + frame.connection;
      if (delivered.contains(delivery) || !graph.displays().current(frame)) continue;
      if (priority == null && key.equals("OpenDoor"))
        graph.displays().hud().doorOpened(frame, id, flowSequence, values.apply(frame));
      else if (priority == null) graph.displays().hud().chat(frame, id, key, values.apply(frame));
      else
        graph
            .displays()
            .hud()
            .title(frame, id, priority, flowSequence, key, subtitle, values.apply(frame));
      delivered.add(delivery);
    }
  }

  private void finished(String prefix) {
    audiences.keySet().removeIf(key -> key.equals(prefix) || key.startsWith(prefix + "/"));
    delivered.removeIf(key -> key.startsWith(prefix + "/"));
  }

  private Vec3 arenaAnchor() {
    for (PlayerSession player : graph.life().players())
      if (player.connected()) return player.feet();
    return graph.loop().profile().spatial.playerSpawns.get(0).feet;
  }

  public void witherEscape(UUID player) {
    primary();
    long connection=graph.loop().connectionGeneration(player);
    String id="wither/escape/"+(++flowSequence);
    flow.add(() -> {
      text(id,player,connection,"bad_blood.wither.escape",null,null,
          frame -> Collections.emptyMap());
      finished(id);
    });
  }

  private void effect(String id, String event, UUID actor, Vec3 at, long committedTick) {
    effect(id, event, actor, at, committedTick, null);
  }

  private void effect(
      String id,
      String event,
      UUID actor,
      Vec3 at,
      long committedTick,
      LifeStateMachine.LifeEvent rescue) {
    publication();
    ArenaClock clock = graph.loop().clock();
    if (committedTick != clock.simulationTick())
      return; // Never replay stale audio on a retried prefix.
    EffectContent content = graph.loop().profile().effects;
    EffectContent.Event definition =
        Objects.requireNonNull(content.events.get(event), "Unknown business effect");
    MatchStateMachine.State state = graph.loop().flow().state();
    if (definition.terminal
        && !(event.equals("match.win") && state == MatchStateMachine.State.WON
            || event.equals("match.lose") && state == MatchStateMachine.State.LOST)) return;
    if (definition.skipTerminal && graph.loop().flow().terminal()) return;
    if (definition.buyerOnly && (actor == null || !graph.loop().flow().roster().contains(actor)))
      return;
    long lifetime =
        Math.addExact(
            definition.delay, Math.addExact((long) definition.gap * (definition.repeats - 1), 1));
    for (EffectContent.Preset preset : content.particles(event, null))
      lifetime = Math.max(lifetime, preset.duration);
    UUID emitter =
        UUID.nameUUIDFromBytes(
            (graph.loop().matchId() + "/business/" + id)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    EffectRequest request =
        new EffectRequest(
            graph.loop().matchId(),
            graph.world().world().getUID(),
            emitter,
            actor,
            event,
            "business/" + id,
            null,
            graph.world().generation,
            committedTick,
            clock.serviceTick(),
            emitter.getLeastSignificantBits(),
            at,
            Collections.emptyList(),
            Collections.emptyList(),
            false);
    Source source =
        new Source(
            Math.addExact(definition.terminal ? clock.serviceTick() : committedTick, lifetime - 1),
            definition.terminal,
            rescue);
    sources.put(request, source);
    if (!graph.effects().offer(request)) sources.remove(request);
  }

  public boolean owns(EffectRequest request) {
    primary();
    Source source = sources.get(request);
    return source != null
        && (source.rescue == null || validRescue(source.rescue))
        && (source.service
                ? graph.loop().clock().serviceTick()
                : graph.loop().clock().simulationTick())
            <= source.until;
  }

  public void serviceTick() {
    primary();
    sources
        .entrySet()
        .removeIf(
            entry ->
                (entry.getValue().service
                        ? graph.loop().clock().serviceTick()
                        : graph.loop().clock().simulationTick())
                    > entry.getValue().until);
  }

  public void roundStarted(int round, long tick) {
    primary();
    if (round == startedRound) return;
    startedRound = round;
    intermissionSecond = -1;
    String id = "flow/" + Math.addExact(flowSequence, 1);
    flowSequence++;
    flow.add(
        () -> {
          text(
              id + "/title",
              null,
              0,
              "Round",
              null,
              ArenaHudScene.Priority.ROUND,
              frame -> Collections.singletonMap("round", number(round)));
          effect(id, "round.start", null, arenaAnchor(), tick);
          finished(id);
        });
  }

  public void resetRoundMarkers() {
    primary();
    startedRound = clearedRound = -1;
    intermissionSecond = -1;
  }

  public void roundCleared(int round, boolean terminal, long tick) {
    primary();
    if (round == clearedRound) return;
    clearedRound = round;
    intermissionSecond = -1;
    if (terminal) return;
    String id = "flow/" + Math.addExact(flowSequence, 1);
    flowSequence++;
    flow.add(
        () -> {
          text(
              id + "/clear",
              null,
              0,
              "round.cleared",
              null,
              null,
              frame -> Collections.singletonMap("round", number(round)));
          effect(id, "round.clear", null, arenaAnchor(), tick);
          finished(id);
        });
  }

  public void transitions(List<MatchStateMachine.Transition> transitions) {
    publication();
    for (MatchStateMachine.Transition transition : transitions) {
      String id = "flow/" + Math.addExact(flowSequence, 1);
      flowSequence++;
      long tick = graph.loop().clock().simulationTick();
      flow.add(
          () -> {
            switch (transition.to) {
              case COUNTDOWN:
                text(
                    id + "/countdown",
                    null,
                    0,
                    "GameStartCountdown",
                    null,
                    null,
                    frame -> {
                      Map<String, TextCatalog.Value> values = context();
                      values.put("time", number(20));
                      return values;
                    });
                break;
              case WAITING:
                if (transition.from == MatchStateMachine.State.COUNTDOWN)
                  text(
                      id + "/cancel",
                      null,
                      0,
                      "match.countdown_cancelled",
                      null,
                      null,
                      frame -> context());
                break;
              case WON:
              case LOST:
                boolean won = transition.to == MatchStateMachine.State.WON;
                text(
                    id + "/terminal",
                    null,
                    0,
                    won ? "TitleWin" : "TitleLoose",
                    won ? "SubTitleWin" : "SubTitleLoose",
                    ArenaHudScene.Priority.TERMINAL,
                    frame -> Collections.singletonMap("round", number(transition.round)));
                if (transition.reason.equals("TIMEOUT"))
                  text(
                      id + "/timeout", null, 0, "match.time_limit", null, null, frame -> context());
                effect(id, won ? "match.win" : "match.lose", null, arenaAnchor(), tick);
                break;
              case ABORTED:
                text(
                    id + "/aborted",
                    null,
                    0,
                    "match.technical_abort",
                    null,
                    null,
                    frame -> context());
                break;
              default:
                break;
            }
            finished(id);
          });
    }
  }

  public void publish() {
    publication();
    while (!life.isEmpty()) {
      LifeStateMachine.LifeEvent event = life.peek();
      if (!lifeMessage(event)) break;
      life.remove();
    }
    for (Iterator<LifeStateMachine.LifeEvent> it = rescuing.values().iterator(); it.hasNext(); ) {
      LifeStateMachine.LifeEvent event = it.next();
      if (!validRescue(event)) it.remove();
      else
        effect(
            "life/" + event.sequence + "/progress/" + graph.loop().clock().simulationTick(),
            "rescue.progress",
            event.actor,
            event.targetFeet,
            graph.loop().clock().simulationTick(),
            event);
    }
    while (!flow.isEmpty()) {
      flow.peek().run();
      flow.remove();
    }
    long remaining = graph.loop().flow()
        .intermissionRemainingTicks(graph.loop().clock().simulationTick());
    int second = (int) ((remaining + 19) / 20);
    if (second > 0 && second != intermissionSecond) {
      String id = "flow/countdown/" + (++flowSequence);
      text(id, null, 0, "round.next", null, null,
          frame -> Collections.singletonMap("time", number(second)));
      finished(id);
      intermissionSecond = second;
    }
    long now = graph.loop().clock().serviceTick();
    rejectionCooldowns.entrySet().removeIf(e -> now >= e.getValue());
    while (!rejections.isEmpty()) {
      Rejection rejection = rejections.peek();
      if (graph.displays().current(rejection.frame) && now < rejection.expires) {
        Map<String, TextCatalog.Value> values = context();
        if (rejection.product != null && rejection.product.kind == ShopContent.Kind.PERK)
          values.put("perkName", perk(rejection.product.item, rejection.frame));
        if (rejection.key.equals("WeaponsChest/NotActive") || rejection.key.equals("shop.power")) {
          String regionId=graph.economy().chest().site().region;
          if (rejection.key.equals("shop.power"))
            for (ShopContent.Product product:graph.loop().profile().shops.products.values())
              if (product.kind==ShopContent.Kind.POWER) regionId=product.region;
          SpatialDefinition.Region region=graph.loop().profile().spatial.regions.get(regionId);
          values.put("area",TextCatalog.Value.plain(
              graph.displays().locale(rejection.frame).equals("zh_cn") ? region.zhName : region.enName));
        }
        graph.displays().hud().chat(rejection.frame, rejection.id, rejection.key, values);
        org.bukkit.entity.Player listener = graph.displays().viewer(rejection.frame);
        if (listener != null && rejection.purchase) {
          org.bukkit.Location eye = listener.getEyeLocation();
          ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) listener).getHandle()
              .playerConnection.sendPacket(LegacyPacketFactory.listenerSound(
                  org.bukkit.craftbukkit.v1_8_R3.CraftSound.getSound(org.bukkit.Sound.ENDERMAN_TELEPORT),
                  new io.github.tirededmaxer.zombies.core.Vec3(eye.getX(), eye.getY(), eye.getZ()), .6F, 1F));
        }
      }
      rejections.remove();
    }
  }

  public void life(LifeStateMachine.LifeEvent event) {
    publication();
    if (event.sequence <= lifeCaptured) return;
    String id = "life/" + event.sequence;
    List<LegacyPacketSender.Frame> audience = audience(id + "/title");
    for (LegacyPacketSender.Frame frame :
        Arrays.asList(
            graph.displays().frame(event.actor, event.actorConnection),
            graph.displays().frame(event.target, event.targetConnection)))
      if (frame != null && graph.displays().pending(frame) && !audience.contains(frame))
        audience.add(frame);
    for (String suffix : Arrays.asList("broadcast", "cancel", "rejoin"))
      audiences.put(id + "/" + suffix, audience);
    life.add(event);
    lifeCaptured = event.sequence;
  }

  private boolean validRescue(LifeStateMachine.LifeEvent event) {
    if (!graph.loop().currentConnection(event.actor, event.actorConnection)
        || !graph.loop().currentConnection(event.target, event.targetConnection)) return false;
    PlayerSession actor = graph.life().player(event.actor),
        target = graph.life().player(event.target);
    return actor.connected()
        && target.connected()
        && !actor.permanentlyLeft()
        && !target.permanentlyLeft()
        && actor.life() == PlayerSession.LifeState.ALIVE
        && target.life() == PlayerSession.LifeState.DOWNED
        && actor.deathGeneration() == event.actorGeneration
        && target.deathGeneration() == event.targetGeneration
        && event.actor.equals(target.rescueOwner())
        && event.target.equals(actor.rescueTarget());
  }

  private TextCatalog.Value mobName(String family, LegacyPacketSender.Frame frame) {
    Checks.require(
        graph.loop().profile().mobs.containsKey(family), "Unknown committed attacker family");
    return localized(TextCatalog.mobNameKey(family), frame);
  }

  private boolean targetState(LifeStateMachine.LifeEvent event, PlayerSession.LifeState state) {
    if (!graph.loop().currentConnection(event.target, event.targetConnection)) return false;
    PlayerSession player = graph.life().player(event.target);
    return player.connected()
        && !player.permanentlyLeft()
        && player.life() == state
        && player.deathGeneration() == event.targetGeneration;
  }

  private boolean pending(UUID player, long connection) {
    LegacyPacketSender.Frame frame = graph.displays().frame(player, connection);
    return frame != null && graph.displays().pending(frame);
  }

  private Map<String, TextCatalog.Value> downContext(LifeStateMachine.LifeEvent event,
      LegacyPacketSender.Frame frame) {
    Map<String, TextCatalog.Value> values = context();
    values.put("displayName", graph.displays().name(event.target));
    String id = graph.regions().regionAt(event.targetFeet);
    SpatialDefinition.Region region = id == null ? null : graph.loop().profile().spatial.regions.get(id);
    values.put("area", TextCatalog.Value.plain(region == null ? "—"
        : graph.displays().locale(frame).equals("zh_cn") ? region.zhName : region.enName));
    return values;
  }

  private boolean lifeMessage(LifeStateMachine.LifeEvent event) {
    if (pending(event.actor, event.actorConnection)
        || pending(event.target, event.targetConnection)) return false;
    String id = "life/" + event.sequence;
    switch (event.name) {
      case "player.downed":
        text(id + "/subtitle", null, 0, "blank", "downed.subtitle",
            ArenaHudScene.Priority.DOWNED, frame -> downContext(event, frame));
        if (targetState(event, PlayerSession.LifeState.DOWNED))
          text(id + "/title", event.target, event.targetConnection,
              "KnockedDownTitle", "downed.subtitle", ArenaHudScene.Priority.DOWNED,
              frame -> downContext(event, frame));
        EnemyCombatService.DamageEvent damage = downSources.get(event.target);
        if (damage != null && damage.deathGeneration == event.targetGeneration) {
          text(
              id + "/broadcast",
              null,
              0,
              "Revive",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = downContext(event, frame);
                values.put("name", mobName(damage.family, frame));
                values.put("time", TextCatalog.Value.plain(Long.toString((event.bleedRemaining + 19L) / 20L)));
                return values;
              });
          downSources.remove(event.target, damage);
        } else if(Objects.equals(electricalDownSources.get(event.target),event.targetGeneration)) {
          text(id+"/broadcast",null,0,"Revive",null,null,frame->{
            Map<String,TextCatalog.Value> values=downContext(event,frame);
            values.put("name",localized("prison.electricity.cause",frame));
            values.put("time",TextCatalog.Value.plain(Long.toString((event.bleedRemaining+19L)/20L)));return values;
          });
          electricalDownSources.remove(event.target);
        } else
          logger.warning(
              "match="
                  + graph.loop().matchId()
                  + " stream=life sequence="
                  + event.sequence
                  + " target="
                  + event.target
                  + " reason=missing_committed_attacker; broadcast suppressed");
        effect(id, "player.downed", event.target, event.targetFeet, event.tick);
        break;
      case "rescue.started":
        if (validRescue(event)) {
          rescuing.put(event.target, event);
          text(
              id + "/title",
              event.target,
              event.targetConnection,
              "ReviveTitle",
              null,
              ArenaHudScene.Priority.REVIVE,
              frame -> context());
          effect(id, "rescue.start", event.actor, event.targetFeet, event.tick, event);
        }
        break;
      case "rescue.cancelled":
        LifeStateMachine.LifeEvent current = rescuing.get(event.target);
        if (current != null
            && current.actor.equals(event.actor)
            && current.actorConnection == event.actorConnection) rescuing.remove(event.target);
        for (LegacyPacketSender.Frame frame : audience(id + "/cancel"))
          if (frame.viewer.equals(event.actor)
              && frame.connection == event.actorConnection
              && graph.displays().current(frame)) {
            String delivery = id + "/cancel/" + frame.viewer + "/" + frame.connection;
            if (!delivered.contains(delivery)) {
              graph.displays().hud().actionbarNotice(frame, id, "revive.cancelled", context(), 20);
              delivered.add(delivery);
            }
          }
        break;
      case "rescue.complete":
        rescuing.remove(event.target);
        text(
            id + "/title",
            event.target,
            event.targetConnection,
            "detail.revived",
            null,
            ArenaHudScene.Priority.REVIVE,
            frame -> context());
        text(
            id + "/broadcast",
            null,
            0,
            "Revived",
            null,
            null,
            frame -> {
              Map<String, TextCatalog.Value> values = context();
              values.put("displayName", graph.displays().name(event.actor));
              values.put("revivedDisplayName", graph.displays().name(event.target));
              return values;
            });
        effect(id, "rescue.success", event.actor, event.targetFeet, event.tick);
        break;
      case "player.dead":
        if (targetState(event, PlayerSession.LifeState.DEAD))
          text(
              id + "/title",
              event.target,
              event.targetConnection,
              "DeathTitle",
              "DeathSubTitle",
              ArenaHudScene.Priority.DEAD,
              frame -> context());
        effect(id, "player.fully_dead", event.target, event.targetFeet, event.tick);
        break;
      case "player.revived":
        if (event.cause != LifeStateMachine.ReviveCause.RESCUE) {
          if (targetState(event, PlayerSession.LifeState.ALIVE))
            text(
                id + "/title",
                event.target,
                event.targetConnection,
                "detail.revived",
                null,
                ArenaHudScene.Priority.REVIVE,
                frame -> context());
          effect(
              id,
              event.cause == LifeStateMachine.ReviveCause.MACHINE
                  ? "player.machine_revive"
                  : "player.round_respawn",
              event.target,
              event.targetFeet,
              event.tick);
        }
        break;
      case "player.reconnected":
        text(
            id + "/rejoin",
            event.target,
            event.targetConnection,
            "match.rejoined_dead",
            null,
            null,
            frame -> context());
        effect(id, "player.reconnect", event.target, event.targetFeet, event.tick);
        break;
      default:
        break;
    }
    finished(id);
    return true;
  }

  public void combat(
      List<MobLifecycleService.Event> mobs,
      List<ArenaCombatServices.HitEvent> hits,
      List<EnemyCombatService.DamageEvent> damage) {
    publication();
    for (EnemyCombatService.DamageEvent event : damage)
      if (event.life == PlayerSession.LifeState.DOWNED) downSources.put(event.player, event);
    for (MobLifecycleService.Event event : mobs)
      if (event.sequence > mobThrough) {
        String id = "mob-message/" + event.sequence;
        boolean spawn = event.kind == MobLifecycleService.EventKind.SPAWNED;
        if (event.plan.definition.boss()
            && (spawn
                || event.kind == MobLifecycleService.EventKind.KILLED && event.killer != null))
          text(
              id + "/text",
              null,
              0,
              spawn ? "BossSpawn" : "BossKill",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("name", mobName(event.plan.mob, frame));
                if (!spawn) values.put("displayName", graph.displays().name(event.killer));
                return values;
              });
        if (event.kind == MobLifecycleService.EventKind.KILLED
            && event.removal == MobLifecycleService.Removal.COMBAT
            && graph.loop().profile().badBlood != null) {
          List<String> lines = graph.loop().profile().badBlood.deathLineKeys.get(event.plan.mob);
          if (lines != null)
            text(id + "/undead", null, 0,
                lines.get((int) (event.plan.id % lines.size())), null, null, frame -> {
                  Map<String, TextCatalog.Value> values = context();
                  values.put("name", mobName(event.plan.mob, frame));
                  return values;
                });
        }
        finished(id);
        mobThrough = event.sequence;
      }
    for (ArenaCombatServices.HitEvent event : hits)
      if (event.sequence > hitThrough) {
        String id = "hit-message/" + event.sequence;
        if (event.gold > 0)
          text(
              id + "/gold",
              event.owner,
              event.connection,
              event.critical ? "EarnGoldCritical" : "EarnGold",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("gold", number(event.gold));
                return values;
              });
        finished(id);
        hitThrough = event.sequence;
      }
  }

  public void economy(
      List<ShopService.Event> shops,
      List<TeamMachineService.Event> teams,
      List<ChestController.Event> chests,
      List<PowerupController.Event> powerups) {
    publication();
    for (ShopService.Event e : shops)
      if (e.sequence > shopsThrough) {
        String id = "shop/" + e.sequence;
        String key;
        switch (e.kind) {
          case "WeaponPurchased":
          case "SkillPurchased":
            key = "Shop/Weapon/Purchase";
            break;
          case "ArmorPurchased":
            key = "Shop/Armor/Purchase";
            break;
          case "PerkPurchased":
            key = "Shop/Perks/Purchase";
            break;
          case "WeaponUpgraded":
            key = "UltimateMachine/Upgraded";
            break;
          case "PowerActivated":
            key = "PowerSwitch/Title";
            break;
          case "AmmoRefilled":
            key = null;
            break;
          default:
            throw new IllegalStateException("Unknown committed shop event " + e.kind);
        }
        if (key != null)
          text(
              id + "/text",
              e.kind.equals("PowerActivated") ? null : e.actor,
              e.connection,
              key,
              e.kind.equals("PowerActivated") ? "PowerSwitch/SubTitle" : null,
              e.kind.equals("PowerActivated") ? ArenaHudScene.Priority.POWER : null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("displayName", graph.displays().name(e.actor));
                if (e.weapon != null)
                  values.put("weaponName", weapon(e.item, e.weaponLevel, frame));
                if(e.kind.equals("SkillPurchased"))values.put("weaponName",localized(
                    graph.loop().profile().ui.skills.get(e.item).nameKey,frame));
                ShopContent.Product product = graph.loop().profile().shops.products.get(e.product);
                if (e.kind.equals("ArmorPurchased"))
                  values.put(
                      "armorName",
                      localized(
                          "armor."
                              + product.armor.name()
                              + "."
                              + product.armorPart.name(),
                          frame));
                if (e.kind.equals("PerkPurchased")) {
                  values.put("perkName", perk(e.item, frame, e.perkLevel));
                }
                return values;
              });
        effect(
            id,
            e.kind.equals("PowerActivated")
                ? "power.on"
                : e.kind.equals("WeaponUpgraded")
                    ? "ultimate.purchase"
                    : e.kind.equals("PerkPurchased") ? "shop.perk_purchase" : "shop.success",
            e.actor,
            graph.loop().profile().shops.products.get(e.product).center,
            e.tick);
        finished(id);
        shopsThrough = e.sequence;
      }
    for (TeamMachineService.Event e : teams)
      if (e.sequence > teamsThrough) {
        String id = "team/" + e.sequence;
        boolean resolved = e.kind.equals("WrathResolved");
        text(
            id + "/text",
            null,
            0,
            resolved ? "TeamMachine/DragonsWrath/KillMessage" : "TeamMachine/Activate",
            null,
            null,
            frame -> {
              Map<String, TextCatalog.Value> values = context();
              if (resolved) values.put("killedEnemies", number(e.killed.size()));
              else {
                values.put("displayName", graph.displays().name(e.actor));
                String action =
                    e.action == TeamMachineService.Action.AMMO
                        ? "ammo_supply"
                        : e.action == TeamMachineService.Action.REVIVE
                            ? "full_revive"
                            : "dragons_wrath";
                values.put("purchasedType", localized("team." + action + ".enabled", frame));
              }
              return values;
            });
        if (!resolved)
          effect(
              id,
              "team_machine.purchase",
              e.actor,
              graph.loop().profile().teamMachine.center,
              e.tick);
        else
          effect(id, "team_machine.wrath", e.actor,
              graph.loop().profile().teamMachine.center, e.tick);
        finished(id);
        teamsThrough = e.sequence;
      }
    for (ChestController.Event e : chests)
      if (e.sequence > chestsThrough) {
        String id = "chest/" + e.sequence;
        ChestController.Transaction tx = e.transaction;
        String event = null;
        if (e.kind.equals("ChestAwarded")) {
          text(
              id + "/public",
              null,
              0,
              "WeaponsChest/FoundWeapon",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("displayName", graph.displays().name(tx.actor));
                values.put(
                    "weaponName", weapon(tx.prize, graph.loop().profile().chest.awardLevel, frame));
                return values;
              });
          text(
              id + "/private",
              tx.actor,
              tx.connection,
              "WeaponsChest/PersonalFoundWeapon",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("claimDuration", number(graph.loop().profile().chest.claimTicks / 20));
                values.put(
                    "weaponName", weapon(tx.prize, graph.loop().profile().chest.awardLevel, frame));
                return values;
              });
          event = "chest.award";
        } else if (e.kind.equals("ChestClaimed")) {
          text(
              id + "/claim",
              tx.actor,
              tx.connection,
              "WeaponsChest/Claimed",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("weaponName", weapon(tx.prize, e.claim.level, frame));
                return values;
              });
          if (e.claim.duplicate)
            text(
                id + "/duplicate",
                tx.actor,
                tx.connection,
                "chest.duplicate",
                null,
                null,
                frame ->
                    Collections.singletonMap("weaponName", weapon(tx.prize, e.claim.level, frame)));
          event = "chest.claim";
        } else if (e.kind.equals("ChestMigrationCompleted")) {
          text(id + "/moved", null, 0, "WeaponsChest/Moved", null, null, frame -> context());
          event = "chest.migrate";
        } else if (e.kind.equals("ChestOpened")) event = "chest.open";
        else if (e.kind.equals("ChestRollFrame")) event = "chest.roll";
        else if (e.kind.equals("ChestExpired"))
          event = "chest.expire"; // Private expiry is owned by the native economy port.
        else if (e.kind.equals("ChestAborted")) event = "chest.close";
        if (event != null)
          effect(
              id,
              event,
              tx == null ? null : tx.actor,
              graph.loop().profile().spatial.chestSites.get(e.site).center,
              graph.loop().clock().simulationTick());
        finished(id);
        chestsThrough = e.sequence;
      }
    for (PowerupController.Event e : powerups)
      if (e.sequence > powerupsThrough) {
        String id = "powerup/" + e.sequence;
        if (e.name.equals("PowerupPickedUp")) {
          String root = "Powerups/" + e.kind.name();
          text(
              id + "/title",
              null,
              0,
              root + "/Title",
              null,
              ArenaHudScene.Priority.POWERUP,
              frame -> context());
          text(
              id + "/message",
              null,
              0,
              root + "/Message",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("displayName", graph.displays().name(e.actor));
                values.put(
                    "duration",
                    number(graph.loop().profile().powerups.types.get(e.kind).duration / 20));
                return values;
              });
          effect(id, EffectContent.powerupPickup(e.kind), e.actor, e.drop.position, e.tick);
        }
        finished(id);
        powerupsThrough = e.sequence;
      }
  }

  public boolean released() {
    return life.isEmpty()
        && rejections.isEmpty()
        && flow.isEmpty()
        && audiences.isEmpty()
        && delivered.isEmpty()
        && pendingDoors.isEmpty()
        && pendingBuildables.isEmpty()
        && pendingBoiler.isEmpty()
        && pendingElectrocution.isEmpty()
        && pendingEscape.isEmpty()
        && pendingBreaks.isEmpty()
        && pendingRepairs.isEmpty()
        && pendingCancellations.isEmpty();
  }

  public void world(BukkitArenaRecords output) {
    publication();
    pendingDoors.addAll(graph.doors().drainEvents());
    pendingBreaks.addAll(graph.combat().windows().drainBreakEvents());
    pendingRepairs.addAll(graph.combat().windows().drainEvents());
    pendingCancellations.addAll(graph.combat().windows().drainCancelEvents());
    // Record gameplay before any display failure; the final result must include this exact batch.
    output.publishWorld(
        Collections.unmodifiableList(new ArrayList<>(pendingDoors)),
        Collections.unmodifiableList(new ArrayList<>(pendingBreaks)),
        Collections.unmodifiableList(new ArrayList<>(pendingRepairs)),
        Collections.unmodifiableList(new ArrayList<>(pendingCancellations)));
    for (DoorService.OpenEvent event : pendingDoors)
      if (!openedDoors.contains(event.receipt)) {
        String id = "door/" + event.receipt;
        text(
            id + "/open",
            null,
            0,
            "OpenDoor",
            null,
            null,
            frame -> {
              Map<String, TextCatalog.Value> values = context();
              values.put("displayName", graph.displays().name(event.actor));
              SpatialDefinition.Region region =
                  graph.loop().profile().spatial.regions.get(event.destinationRegion);
              values.put(
                  "doorName",
                  TextCatalog.Value.plain(
                      graph.displays().locale(frame).equals("zh_cn")
                          ? region.zhName
                          : region.enName));
              return values;
            });
        effect(
            id,
            "door.open",
            event.actor,
            graph.loop().profile().spatial.doors.get(event.clickedDoor).anchor,
            event.tick);
        finished(id);
        openedDoors.add(event.receipt);
      }
    for (WindowService.BreakEvent event : pendingBreaks)
      if (event.sequence > breakThrough) {
        String id = "window-break/" + event.sequence;
        effect(id, "window.break", null, event.board.center(), event.tick);
        graph.windowBroken(event);
        finished(id);
        breakThrough = event.sequence;
      }
    for (WindowService.RepairEvent event : pendingRepairs)
      if (event.sequence > repairThrough) {
        String id = "window-repair/" + event.sequence;
        if (event.gold > 0)
          text(
              id + "/gold",
              event.player,
              event.connection,
              "EarnGold",
              null,
              null,
              frame -> {
                Map<String, TextCatalog.Value> values = context();
                values.put("gold", number(event.gold));
                return values;
              });
        if (event.fullWindow)
          text(
              id + "/full",
              event.player,
              event.connection,
              "WindowRepaired",
              null,
              null,
              frame -> context());
        effect(id + "/board", "window.repair", event.player, event.board.center(), event.tick);
        if (event.fullWindow)
          effect(id + "/full", "window.repaired", event.player, event.board.center(), event.tick);
        finished(id);
        repairThrough = event.sequence;
      }
    for (WindowService.CancelEvent event : pendingCancellations)
      if (event.sequence > cancelThrough) {
        LegacyPacketSender.Frame frame = graph.displays().frame(event.player, event.connection);
        if (frame != null && graph.displays().current(frame))
          graph
              .displays()
              .hud()
              .actionbarNotice(
                  frame, "window-cancel/" + event.sequence, "WindowRepairStopped", context(), 20);
        cancelThrough = event.sequence;
      }
    // Keep exact drained prefixes until both consumers accept them.
    pendingDoors.clear();
    pendingBreaks.clear();
    pendingRepairs.clear();
    pendingCancellations.clear();
  }

  public void buildables(PrisonBuildables progress) {
    publication();
    if(progress==null)return;
    pendingBuildables.addAll(progress.drainEvents());
    while(!pendingBuildables.isEmpty()) {
      PrisonBuildables.Event event=pendingBuildables.peek();
      String id="prison/buildable/"+event.receipt+"/"+event.kind;
      PrisonBuildableFeedback.Message sample=PrisonBuildableFeedback.message(event,
          graph.loop().profile().prisonBuildables,graph.loop().profile().prisonCrafting,"en_us",
          graph.displays().name(event.actor));
      if(sample!=null)text(id,null,0,sample.key,null,null,frame->PrisonBuildableFeedback.message(event,
          graph.loop().profile().prisonBuildables,graph.loop().profile().prisonCrafting,
          graph.displays().locale(frame),graph.displays().name(event.actor)).context);
      finished(id);pendingBuildables.remove();
    }
  }

  public void boiler(PrisonBoiler progress) {
    publication();if(progress==null)return;pendingBoiler.addAll(progress.drainEvents());
    while(!pendingBoiler.isEmpty()) {
      PrisonBoiler.Event event=pendingBoiler.peek();String id="prison/boiler/"+event.receipt+"/"+event.state;
      String key=event.state==PrisonBoiler.State.DRAINING?"prison.boiler.started":"prison.boiler.drained";
      text(id,null,0,key,null,null,frame->Collections.emptyMap());finished(id);pendingBoiler.remove();
    }
  }

  public void escape(PrisonEscape progress) {
    publication();if(progress==null)return;pendingEscape.addAll(progress.drainEvents());
    while(!pendingEscape.isEmpty()) {
      PrisonEscape.Event event=pendingEscape.peek();String id="prison/escape/"+event.receipt+"/countdown/"+event.seconds;
      text(id,null,0,"prison.escape."+(event.seconds==1?"second":"seconds"),null,null,
          frame->Collections.singletonMap("seconds",TextCatalog.Value.plain(Integer.toString(event.seconds))));
      finished(id);pendingEscape.remove();
    }
  }
  public void electrocution(PrisonElectrocution progress) {
    publication();if(progress==null)return;pendingElectrocution.addAll(progress.drainEvents());
    while(!pendingElectrocution.isEmpty()) {
      PrisonElectrocution.Event event=pendingElectrocution.peek();String id="prison/electrocuted/"+event.sequence;
      PlayerSession p=graph.life().player(event.player);long connection=graph.loop().connectionGeneration(event.player);
      if(event.downed)electricalDownSources.put(event.player,event.generation);
      else if(p.connected()&&!p.permanentlyLeft()&&p.deathGeneration()==event.generation&&connection>0)
        text(id,event.player,connection,"prison.electrocuted",null,null,frame->Collections.emptyMap());
      finished(id);pendingElectrocution.remove();
    }
  }
  @Override
  public void close() {
    primary();
    Checks.require(released(), "Business text still owns an unfinished prefix");
    sources.clear();
    downSources.clear();
    electricalDownSources.clear();
    rescuing.clear();
    openedDoors.clear();
    rejectionCooldowns.clear();
    closed = true;
  }
}

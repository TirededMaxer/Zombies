package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.ProtocolManager;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PowerupContent;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.economy.PowerupController;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.v1_8_R3.ItemStack;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/** Native display ownership for one real arena, shared by every scene and its return cleanup. */
public final class BukkitArenaDisplays
    implements LegacyHudPort.Bindings,
        LegacyHologramPort.Bindings,
        LegacyEffectPort.Bindings,
        ArenaStatusScene.Bindings,
        BukkitVisibilityPort.Bindings,
        BukkitCorpseAccess.Viewers,
        Listener,
        AutoCloseable {
  public interface Bindings {
    String locale(UUID player);

    com.google.gson.JsonObject leaderboardStatistics();

    void failed(LegacyPacketSender.Frame frame, Throwable failure);

    void rejected(UUID player, ReasonCode reason);
  }

  private static final class Scope {
    final BukkitArenaViewers.Viewer viewer;
    final Set<LegacyViewerResources.Key> drops = new HashSet<>();
    final Set<LegacyViewerResources.Key> hints = new HashSet<>();
    final Set<UUID> hiddenGhosts = new HashSet<>();
    final Object ghostLease = new Object();
    boolean attached, retiring;
    int roundsSelection, speedSelection;
    long leaderboardClickAt;

    Scope(BukkitArenaViewers.Viewer viewer) {
      this.viewer = viewer;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitArenaGraph graph;
  private final BukkitRecoveryManager recovery;
  private final Bindings bindings;
  private final BukkitArenaViewers viewers;
  private final BukkitSelfConcealment self;
  private final BukkitVisibilityPort visibilityPort;
  private final PlayerVisibilityLeases visibility;
  private final LegacyCorpseScene corpses;
  private final BukkitCorpseAccess corpseAccess;
  private final LegacyHudPort hudPort;
  private final ArenaHudScene hud;
  private final ArenaHologramScene holograms;
  private final ArenaStatusScene status;
  private final LegacyEffectPort effects;
  private final BukkitBookPort bookPort;
  private final BookController books;
  private final BukkitBookCommand bookCommand;
  private final TextCatalog texts;
  private final UiRenderer renderer;
  private final List<Vec3> practiceAnchors = new ArrayList<>();
  private final Map<UUID, Scope> scopes = new LinkedHashMap<>();
  private final Map<UUID, String> names = new HashMap<>();
  private long tick;
  private boolean closed;

  public BukkitArenaDisplays(
      Plugin plugin,
      ProtocolManager protocol,
      BukkitRecoveryManager recovery,
      BukkitArenaGraph graph,
      Bindings bindings) {
    primary();
    this.graph = Objects.requireNonNull(graph);
    this.recovery = Objects.requireNonNull(recovery);
    this.bindings = Objects.requireNonNull(bindings);
    texts = new TextCatalog(graph.loop().profile());
    renderer = new UiRenderer(graph.loop().profile());
    practiceAnchors.add(graph.loop().profile().ui.practiceAnchor);
    corpses =
        new LegacyCorpseScene(
            graph.loop().matchId(),
            graph.world().world().getUID(),
            graph.life(),
            p -> {
              Scope scope = scopes.get(p.id);
              Checks.require(scope != null && nativeCurrent(scope), "Missing corpse connection");
              return BukkitCorpseCapture.capture(
                  scope.viewer.player,
                  p,
                  false,
                  renderer.corpseEquipment(scope.viewer.frame, bindings.locale(p.id), p));
            });
    BukkitArenaViewers createdViewers = null;
    BukkitSelfConcealment createdSelf = null;
    BukkitBookPort createdBook = null;
    BukkitBookCommand createdCommand = null;
    try {
      viewers =
          new BukkitArenaViewers(
              plugin,
              protocol,
              recovery,
              graph.world(),
              () -> graph,
              () -> corpseAccess(),
              // These models are computed by P10; no per-entity Bukkit tasks are scheduled.
              (ticket, key) -> {},
              (ticket, error) -> failed(ticket == null ? null : ticket.frame, error));
      createdViewers = viewers;
      self =
          new BukkitSelfConcealment(
              plugin,
              protocol,
              viewers.output(),
              viewers.dispatcher(),
              (ticket, error) -> failed(ticket == null ? null : ticket.frame, error));
      createdSelf = self;
      visibilityPort = new BukkitVisibilityPort(this, self, viewers.output());
      visibility = new PlayerVisibilityLeases(visibilityPort);
      corpseAccess =
          new BukkitCorpseAccess(graph.loop(), corpses, visibility, viewers.output(), this);
      hudPort = new LegacyHudPort(viewers.output(), this);
      hud = new ArenaHudScene(graph.loop(), hudPort);
      holograms =
          new ArenaHologramScene(
              graph.loop(), graph.economy(), graph.doors(), new LegacyHologramPort(this));
      status = new ArenaStatusScene(graph.loop(), graph.combat(), graph.economy().powerups(), this);
      effects = new LegacyEffectPort(viewers.output(), this);
      bookPort =
          new BukkitBookPort(
              graph.ui(),
              viewers.output(),
              new BukkitBookPort.Bindings() {
                public ReasonCode guard(LegacyPacketSender.Frame frame) {
                  return current(frame) ? ReasonCode.OK : ReasonCode.STALE_SESSION;
                }

                public ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame) {
                  return BukkitArenaDisplays.this.ticket(frame);
                }

                public void hints(LegacyPacketSender.Frame frame, boolean hidden) {
                  // hidden is owned by BookController and sampled by waiting-hint publication.
                }

                public void failed(LegacyPacketSender.Frame frame, Throwable error) {
                  BukkitArenaDisplays.this.failed(frame, error);
                }
              });
      createdBook = bookPort;
      books = new BookController(graph.loop(), bookPort, graph::nextInputSequence);
      bookCommand =
          new BukkitBookCommand(
              plugin,
              new BukkitBookCommand.Bindings() {
                public LegacyPacketSender.Frame frame(Player player) {
                  LegacyPacketSender.Frame frame = BukkitArenaDisplays.this.frame(player);
                  return frame != null && current(frame) ? frame : null;
                }

                public BookController controller(LegacyPacketSender.Frame frame) {
                  return current(frame) ? books : null;
                }

                public void rejected(Player player, ReasonCode reason) {
                  bindings.rejected(player.getUniqueId(), reason);
                }
              });
      createdCommand = bookCommand;
      Bukkit.getPluginManager().registerEvents(this, Objects.requireNonNull(plugin));
    } catch (RuntimeException failure) {
      HandlerList.unregisterAll(this);
      if (createdCommand != null)
        try {
          createdCommand.close();
        } catch (RuntimeException error) {
          failure.addSuppressed(error);
        }
      if (createdBook != null)
        try {
          createdBook.close();
        } catch (RuntimeException error) {
          failure.addSuppressed(error);
        }
      if (createdSelf != null)
        try {
          createdSelf.close();
        } catch (RuntimeException error) {
          failure.addSuppressed(error);
        }
      if (createdViewers != null)
        try {
          createdViewers.close();
        } catch (RuntimeException error) {
          failure.addSuppressed(error);
        }
      throw failure;
    }
  }

  private BukkitCorpseAccess corpseAccess() {
    return Objects.requireNonNull(corpseAccess, "Corpse access not installed");
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena displays off owner");
  }

  private boolean nativeCurrent(Scope scope) {
    return scope.viewer.player.isOnline()
        && recovery.online(scope.viewer.frame.viewer) == scope.viewer.player
        && recovery.connectionGeneration(scope.viewer.player) == scope.viewer.frame.connection;
  }

  private Scope scope(LegacyPacketSender.Frame frame) {
    Scope scope = scopes.get(frame.viewer);
    return scope != null && scope.viewer.frame.equals(frame) ? scope : null;
  }

  public void prepare(Player player, long connection) {
    primary();
    Checks.require(!closed, "Displays closed");
    Scope old = scopes.get(player.getUniqueId());
    if (old != null && !nativeCurrent(old)) disconnect(old);
    BukkitArenaViewers.Viewer viewer = viewers.prepare(player, connection);
    old = scopes.get(player.getUniqueId());
    Checks.require(old == null || old.viewer == viewer, "Live display scope replaced");
    scopes.computeIfAbsent(player.getUniqueId(), id -> new Scope(viewer));
    // Real Minecraft account names cannot carry formatting; do not trust display-name plugins.
    names.put(player.getUniqueId(), player.getName());
  }

  public LegacyPacketSender.Frame frame(UUID player, long connection) {
    primary();
    return viewers.frame(player, connection);
  }

  public LegacyPacketSender.Frame frame(Player player) {
    primary();
    Scope scope = scopes.get(player.getUniqueId());
    return scope != null && scope.viewer.player == player ? scope.viewer.frame : null;
  }

  public boolean managed(Player player) {
    primary();
    Scope scope = scopes.get(player.getUniqueId());
    return !closed && scope != null && scope.viewer.player == player && nativeCurrent(scope);
  }

  /** Existing members need a confirmed destination channel before countdown or recovery resumes. */
  public boolean ready() {
    primary();
    if (closed || graph.world().stage() != BukkitWorldLifecycle.Stage.READY) return false;
    for (PlayerSession player : graph.life().players()) {
      long connection = graph.loop().connectionGeneration(player.id);
      if (!player.connected() || player.permanentlyLeft() || connection <= 0) continue;
      LegacyPacketSender.Frame frame = frame(player.id, connection);
      if (frame == null || !current(frame)) return false;
    }
    return true;
  }

  public boolean pending(LegacyPacketSender.Frame frame) {
    primary();
    Scope scope = scope(frame);
    return !closed
        && scope != null
        && !scope.retiring
        && nativeCurrent(scope)
        && scope.viewer.player.getWorld().getUID().equals(frame.world)
        && graph.loop().currentConnection(frame.viewer, frame.connection)
        && !viewers.active(frame);
  }

  /** Native inventory staging needs the protected destination handle before channel readiness. */
  public boolean nativeCurrent(Player player, LegacyPacketSender.Frame frame) {
    primary();
    Scope scope = scope(frame);
    return scope != null && scope.viewer.player == player && viewers.current(frame);
  }

  @Override
  public Player viewer(LegacyPacketSender.Frame frame) {
    primary();
    Scope scope = scope(frame);
    return scope != null && viewers.current(frame) ? scope.viewer.player : null;
  }

  @Override
  public Player viewer(ClientChunkTracker.Ticket ticket) {
    primary();
    Scope scope = scope(ticket.frame);
    return scope != null && scope.viewer.ticket == ticket ? viewer(ticket.frame) : null;
  }

  @Override
  public Vec3 bossAnchor(ClientChunkTracker.Ticket ticket) {
    Player player = viewer(ticket);
    if (player == null) return feet(ticket.frame).add(new Vec3(0, 0, 32));
    Location eye = player.getEyeLocation();
    org.bukkit.util.Vector aim = eye.getDirection().multiply(32);
    // Keep beyond the vanilla 16-block particle range, including when looking up/down.
    return new Vec3(eye.getX() + aim.getX(), eye.getY() + aim.getY(),
        eye.getZ() + aim.getZ());
  }

  @Override
  public boolean spectator(ClientChunkTracker.Ticket ticket) {
    // This plugin admits roster members only; DEAD members already pass the ordinary member gate.
    primary();
    return false;
  }

  @Override
  public Player actor(LegacyPacketSender.Frame viewer, UUID actor) {
    primary();
    Scope scope = scopes.get(actor);
    if (scope == null
        || !viewer.match.equals(scope.viewer.frame.match)
        || !graph.loop().currentConnection(actor, scope.viewer.frame.connection)) return null;
    return viewer(scope.viewer.frame);
  }

  @Override
  public boolean externallyProtected(LegacyPacketSender.Frame frame, UUID actor) {
    primary();
    Player player = actor(frame, actor);
    if (player == null) return false;
    for (org.bukkit.metadata.MetadataValue value : player.getMetadata("vanished"))
      if (value.asBoolean()) return true;
    return false;
  }

  @Override
  public boolean current(LegacyPacketSender.Frame frame) {
    primary();
    Scope scope = scope(frame);
    if (closed
        || scope == null
        || scope.retiring
        || !viewers.active(frame)
        || !graph.loop().currentConnection(frame.viewer, frame.connection)) return false;
    PlayerSession player = graph.life().player(frame.viewer);
    return player.connected() && !player.permanentlyLeft();
  }

  @Override
  public boolean current(ClientChunkTracker.Ticket ticket) {
    primary();
    Scope scope = scope(ticket.frame);
    return scope != null && scope.viewer.ticket == ticket && current(ticket.frame);
  }

  @Override
  public ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame) {
    primary();
    Scope scope = scope(frame);
    return scope == null ? null : scope.viewer.ticket;
  }

  @Override
  public LegacyViewerResources resources(ClientChunkTracker.Ticket ticket) {
    primary();
    Scope scope = scope(ticket.frame);
    return scope != null && scope.viewer.ticket == ticket ? scope.viewer.resources : null;
  }

  @Override
  public LegacyViewerResources resources(LegacyPacketSender.Frame frame) {
    primary();
    Scope scope = scope(frame);
    return scope == null ? null : scope.viewer.resources;
  }

  @Override
  public String locale(LegacyPacketSender.Frame frame) {
    primary();
    String locale = bindings.locale(frame.viewer);
    Checks.require(locale.equals("zh_cn") || locale.equals("en_us"), "Unsupported player locale");
    return locale;
  }

  @Override
  public String locale(ClientChunkTracker.Ticket ticket) {
    return locale(ticket.frame);
  }

  @Override
  public Vec3 feet(LegacyPacketSender.Frame frame) {
    primary();
    Player player = Objects.requireNonNull(viewer(frame), "Stale viewer position");
    Location at = player.getLocation();
    return new Vec3(at.getX(), at.getY(), at.getZ());
  }

  @Override
  public Vec3 feet(ClientChunkTracker.Ticket ticket) {
    return feet(ticket.frame);
  }

  @Override
  public TextCatalog.Value name(UUID actor) {
    primary();
    return TextCatalog.Value.styled(
        "&7" + Objects.requireNonNull(names.get(actor), "Unknown actor"));
  }

  @Override
  public TextCatalog.Value displayName(PlayerSession player) {
    return name(player.id);
  }

  @Override
  public boolean repairing(PlayerSession player) {
    primary();
    for (String window : graph.loop().profile().spatial.windows.keySet())
      if (player.id.equals(graph.combat().windows().repairOwner(window))) return true;
    return false;
  }

  @Override
  public long kills(UUID player) {
    primary();
    return graph.combat().mobs().kills(player);
  }

  @Override
  public String region(PlayerSession player) {
    primary();
    return graph.regions().regionAt(player.feet());
  }

  @Override
  public int childAlive() {
    return graph.combat().childAlive();
  }

  @Override
  public int queuedChildren() {
    return graph.combat().queuedChildren();
  }

  @Override
  public boolean emitterCurrent(EffectRequest request) {
    primary();
    return !closed && graph.effectSourceCurrent(request);
  }

  @Override
  public void failed(LegacyPacketSender.Frame frame, Throwable error) {
    bindings.failed(frame, error);
  }

  @Override
  public void failed(ClientChunkTracker.Ticket ticket, Throwable error) {
    failed(ticket == null ? null : ticket.frame, error);
  }

  public ArenaHudScene hud() {
    return hud;
  }

  public BookController books() {
    return books;
  }

  /** Receipt-backed, once-only native feedback on this exact confirmed viewer connection. */
  public boolean event(
      LegacyPacketSender.Frame frame, String id, net.minecraft.server.v1_8_R3.Packet<?> packet) {
    primary();
    ClientChunkTracker.Ticket ticket = ticket(frame);
    return ticket != null && current(frame) && viewers.output().event(ticket, id, packet);
  }

  public LegacyEffectPort effects() {
    return effects;
  }

  public boolean retireEvent(
      ClientChunkTracker.Ticket ticket, net.minecraft.server.v1_8_R3.Packet<?> packet) {
    primary();
    return ticket == null || viewers.output().retireEvent(ticket, packet);
  }

  public String interaction(LegacyPacketSender.Frame frame, int entity) {
    primary();
    LegacyViewerResources resources = resources(frame);
    return current(frame) && resources != null ? resources.interaction(entity) : null;
  }

  public void serviceTick(long serviceTick) {
    primary();
    Checks.require(serviceTick >= tick && !closed, "Old/closed display clock");
    tick = serviceTick;
    // Remove old consumers before the shared channel drops their receipt identities.
    for (Scope scope : new ArrayList<>(scopes.values()))
      if (!nativeCurrent(scope)) disconnect(scope);
    viewers.tick(tick);
    hudPort.tick();
    bookPort.tick();
    effects.settle(tick);
  }

  /** Call before committed-event text is queued, after ingress has become an actual member. */
  public void preparePublish() {
    primary();
    Checks.require(graph.loop().phase() == ArenaEventLoop.Phase.P10, "Display attach outside P10");
    for (Scope scope : scopes.values())
      if (!scope.attached && current(scope.viewer.frame)) {
        hud.attach(scope.viewer.frame);
        holograms.attach(scope.viewer.frame);
        scope.attached = true;
      }
  }

  /** Before the player bridge replaces downed equipment with spectator tools. */
  public void publish() {
    primary();
    preparePublish();
    Map<ClientChunkTracker.Ticket, LegacyViewerResources> active = new IdentityHashMap<>();
    for (Scope scope : scopes.values())
      if (scope.attached && current(scope.viewer.frame))
        active.put(scope.viewer.ticket, scope.viewer.resources);
    for (Scope scope : scopes.values()) if (scope.attached && current(scope.viewer.frame)) {
      for (PlayerSession actor : graph.life().players()) {
        if (actor.life() != PlayerSession.LifeState.ALIVE) {
          scope.hiddenGhosts.add(actor.id);
          visibility.acquire(scope.viewer.frame, scope.ghostLease, actor.id);
        } else if (scope.hiddenGhosts.contains(actor.id)
            && visibility.release(scope.viewer.frame, scope.ghostLease, actor.id))
          scope.hiddenGhosts.remove(actor.id);
      }
    }
    corpses.publish(graph.loop(), active, visibility, keepBodies());
    status.publish(active);
    holograms.publish();
    for (Scope scope : scopes.values())
      if (current(scope.viewer.frame)) {
        drops(scope);
        waitingHints(scope);
      }
    books.tick();
    Map<String, Integer> health = new LinkedHashMap<>();
    for (PlayerSession actor : graph.life().players()) {
      String name = names.get(actor.id);
      if (name != null && actor.connected() && !actor.permanentlyLeft())
        health.put(name, actor.life() == PlayerSession.LifeState.ALIVE
            ? (int) Math.ceil(actor.hp()) : 0);
    }
    for (Scope scope : scopes.values())
      if (scope.attached && current(scope.viewer.frame)) scope.viewer.resources.health(health);
    hud.publish();
  }

  private boolean keepBodies() {
    MatchStateMachine.State state = graph.loop().flow().state();
    return state == MatchStateMachine.State.ROUND_ACTIVE
        || state == MatchStateMachine.State.INTERMISSION
        || state == MatchStateMachine.State.TECHNICAL_PAUSE;
  }

  /** A failed capture must prevent replacing the equipment that a later retry still needs. */
  public void captureBodies() {
    primary();
    Checks.require(graph.loop().phase() == ArenaEventLoop.Phase.P10, "Corpse capture outside P10");
    corpses.update(graph.loop().flow().round(), keepBodies());
  }

  private void drops(Scope scope) {
    Set<LegacyViewerResources.Key> desired = new HashSet<>();
    long now = graph.loop().clock().simulationTick();
    for (PowerupController.Drop drop : graph.economy().powerups().drops()) {
      if (!drop.visible
          || drop.state != PowerupController.State.AVAILABLE
          || feet(scope.viewer.frame).distanceSquared(drop.position) > 48D * 48D) continue;
      UUID owner =
          UUID.nameUUIDFromBytes(
              (drop.match + "/powerup/" + drop.id).getBytes(StandardCharsets.UTF_8));
      LegacyViewerResources.Key label =
          new LegacyViewerResources.Key(owner, drop.id, "powerup.label");
      LegacyViewerResources.Key icon =
          new LegacyViewerResources.Key(owner, drop.id, "powerup.icon");
      desired.add(label);
      desired.add(icon);
      scope.drops.add(label);
      scope.drops.add(icon);
      String text =
          texts.render(
              "Powerups/" + drop.kind.name() + "/Hologram",
              locale(scope.viewer.frame),
              Collections.emptyMap());
      scope.viewer.resources.living(
          label,
          tick,
          new LegacyViewerResources.LivingView(
              LegacyPacketFactory.Role.ARMOR_STAND,
              drop.position.add(new Vec3(0, .65, 0)),
              0,
              0,
              0,
              LegacyPacketFactory.hologram(text),
              Arrays.asList(null, null, null, null, null),
              null));
      PowerupContent.Type type = graph.loop().profile().powerups.types.get(drop.kind);
      ItemStack item =
          CraftItemStack.asNMSCopy(
              new org.bukkit.inventory.ItemStack(
                  Material.valueOf(type.material), 1, (short) type.data));
      Map<Integer, Object> metadata = new TreeMap<>();
      metadata.put(0, (byte) 0x20);
      metadata.put(4, (byte) 1);
      metadata.put(10, (byte) 0x0E);
      metadata.put(14, new net.minecraft.server.v1_8_R3.Vector3f(-90, 0, 0));
      double yaw = now * 6D % 360;
      // 1.8's right-hand layer is offset from the stand axis. Cancel that offset in world
      // space, including the item's third-person translation, before applying rotation.
      double angle = Math.toRadians(yaw);
      double forward = drop.kind == PowerupContent.Kind.INSTA_KILL ? .5625 : .5;
      double offsetX = .375 * Math.cos(angle) + forward * Math.sin(angle);
      double offsetZ = .375 * Math.sin(angle) - forward * Math.cos(angle);
      scope.viewer.resources.living(
          icon,
          tick,
          new LegacyViewerResources.LivingView(
              LegacyPacketFactory.Role.ARMOR_STAND,
              drop.position.add(new Vec3(offsetX, -.95 + .04 * Math.sin(now * Math.PI / 20), offsetZ)),
              yaw,
              0,
              yaw,
              LegacyPacketFactory.watcher(LegacyPacketFactory.Role.ARMOR_STAND, metadata),
              Arrays.asList(item, null, null, null, null),
              null));
    }
    for (Iterator<LegacyViewerResources.Key> it = scope.drops.iterator(); it.hasNext(); ) {
      LegacyViewerResources.Key key = it.next();
      if (!desired.contains(key) && scope.viewer.resources.remove(key)) it.remove();
    }
  }

  private boolean waiting() {
    MatchStateMachine.State state = graph.loop().flow().state();
    return state == MatchStateMachine.State.WAITING || state == MatchStateMachine.State.COUNTDOWN;
  }

  private Vec3 leaderboardAnchor(String id) {
    com.google.gson.JsonArray point = graph.loop().profile().document("ui-layouts")
        .getAsJsonObject("leaderboards").getAsJsonArray(id + "_anchor");
    return new Vec3(point.get(0).getAsDouble(), point.get(1).getAsDouble(), point.get(2).getAsDouble());
  }

  @Override
  public List<HologramRenderer.Model> additional(LegacyPacketSender.Frame frame) {
    if (!current(frame)) return Collections.emptyList();
    if (!waiting()) {
      Player player=viewer(frame);
      if (player == null) return Collections.emptyList();
      List<HologramRenderer.Model> models=new ArrayList<>(graph.prisonPartLabels(player));
      ProfileSnapshot profile=graph.loop().profile();
      if (profile.prisonBoiler!=null) {
        String loc=locale(frame);
        if (graph.prisonSkills()!=null)
          for (io.github.tirededmaxer.zombies.weapon.PrisonTurrets.Turret turret:graph.prisonSkills().turrets().active())
            models.add(HologramRenderer.label(graph.loop().matchId(),"prison/turret/"+turret.id,
                turret.placement.add(new Vec3(0,1.85,0)),
                loc.equals("zh_cn")?(turret.quantum()?"§d量子炮塔":"§e炮塔")
                    :(turret.quantum()?"§dQuantum Turret":"§eTurret"),null));
        String boilerKey=graph.prisonBoiler().powerAvailable()?"prison.boiler.done"
            :graph.prisonBoiler().state()==io.github.tirededmaxer.zombies.world.PrisonBoiler.State.DRAINING
                ?"prison.boiler.busy":"prison.boiler.use";
        models.add(HologramRenderer.label(graph.loop().matchId(),"prison/boiler/prompt",
            profile.prisonBoiler.selection.add(new Vec3(-1.05,.4,0)),
            texts.render(boilerKey,loc,Collections.emptyMap()),null));
        Map<String,TextCatalog.Value> values=Collections.singletonMap("goldValue",TextCatalog.Value.plain(
            Integer.toString(profile.prisonEscape.prices.get(graph.loop().flow().difficulty()))));
        models.add(HologramRenderer.label(graph.loop().matchId(),"prison/escape/prompt",
            profile.prisonEscape.selection.add(new Vec3(0,1,-.35)),
            texts.render(graph.prisonEscape().started()?"prison.escape.busy":"prison.escape.use",loc,values),null));
      }
      return models;
    }
    Scope scope = scopes.get(frame.viewer);
    com.google.gson.JsonObject snapshot = bindings.leaderboardStatistics();
    if (snapshot == null) return Collections.emptyList();
    List<HologramRenderer.Model> result = new ArrayList<>();
    com.google.gson.JsonObject layout = graph.loop().profile().document("ui-layouts").getAsJsonObject("leaderboards");
    for (String id : Arrays.asList("rounds", "winspeed")) {
      Vec3 anchor = leaderboardAnchor(id);
      if (feet(frame).distanceSquared(anchor) > 48 * 48) continue;
      boolean speed = id.equals("winspeed");
      List<String> lines = LeaderboardRenderer.lines(snapshot, frame.viewer, names.get(frame.viewer),
          speed, speed ? scope.speedSelection : scope.roundsSelection, locale(frame), java.time.LocalDate.now(), graph.loop().profile().id,
          texts.render(GameMap.forProfile(graph.loop().profile().id).textKey, locale(frame),
              Collections.emptyMap()).replaceAll("§.", ""));
      result.addAll(LeaderboardRenderer.models(graph.loop().matchId(), id, anchor,
          layout.get("line_spacing").getAsDouble(), lines));
    }
    return result;
  }

  public boolean leaderboardClick(LegacyPacketSender.Frame frame, String target) {
    if (target == null || !target.startsWith("leaderboard.")) return false;
    if (!current(frame) || !waiting()) return true;
    String id = target.substring("leaderboard.".length());
    if (!id.equals("rounds") && !id.equals("winspeed")) return true;
    Scope scope = scopes.get(frame.viewer);
    Vec3 anchor = leaderboardAnchor(id);
    Vec3 feet = feet(frame);
    // Clickable footer is reachable from the alley; reject forged remote clicks.
    if (Math.hypot(feet.x - anchor.x, feet.z - anchor.z) > 6
        || Math.abs(feet.y - (anchor.y - 5)) > 5 || tick < scope.leaderboardClickAt) return true;
    scope.leaderboardClickAt = tick + 5;
    if (id.equals("rounds")) scope.roundsSelection = (scope.roundsSelection + 1) % 3;
    else scope.speedSelection = (scope.speedSelection + 1) % LeaderboardRenderer.speedSelections(graph.loop().profile().id);
    return true;
  }

  private void waitingHints(Scope scope) {
    Set<LegacyViewerResources.Key> desired = new HashSet<>();
    MatchStateMachine.State state = graph.loop().flow().state();
    boolean waiting =
        state == MatchStateMachine.State.WAITING || state == MatchStateMachine.State.COUNTDOWN;
    if (waiting && !books.hidden(scope.viewer.frame))
      for (int i = 0; i < practiceAnchors.size(); i++) {
        Vec3 at = practiceAnchors.get(i).add(new Vec3(0, 2.3, 0));
        if (feet(scope.viewer.frame).distanceSquared(at) > 48D * 48D) continue;
        UUID owner =
            UUID.nameUUIDFromBytes(
                (graph.loop().matchId() + "/practice/hint/" + i).getBytes(StandardCharsets.UTF_8));
        LegacyViewerResources.Key key = new LegacyViewerResources.Key(owner, 0, "waiting.hint");
        desired.add(key);
        scope.hints.add(key);
        String text =
            texts.render(
                "PracticeDummy/HologramName", locale(scope.viewer.frame), Collections.emptyMap());
        scope.viewer.resources.living(
            key,
            tick,
            new LegacyViewerResources.LivingView(
                LegacyPacketFactory.Role.ARMOR_STAND,
                at,
                0,
                0,
                0,
                LegacyPacketFactory.hologram(text),
                Arrays.asList(null, null, null, null, null),
                null));
      }
    for (Iterator<LegacyViewerResources.Key> it = scope.hints.iterator(); it.hasNext(); ) {
      LegacyViewerResources.Key key = it.next();
      if (!desired.contains(key) && scope.viewer.resources.remove(key)) it.remove();
    }
  }

  /** A live return waits for this connection alone, never another player's pending packets. */
  public boolean release(Player player) {
    primary();
    Scope scope = scopes.get(player.getUniqueId());
    if (scope == null) return true;
    Checks.require(scope.viewer.player == player, "Foreign display return");
    if (!nativeCurrent(scope)) {
      disconnect(scope);
      return true;
    }
    scope.retiring = true;
    LegacyPacketSender.Frame frame = scope.viewer.frame;
    hud.detach(frame);
    books.disconnected(frame.viewer, frame.connection);
    hudPort.tick();
    bookPort.tick();
    effects.settle(tick);
    boolean done = holograms.detach(frame);
    if (!status.detach(scope.viewer.ticket)) done = false;
    if (!corpses.releaseLife(frame, visibility)) done = false;
    for (Iterator<UUID> it = scope.hiddenGhosts.iterator(); it.hasNext();) {
      UUID actor = it.next();
      if (visibility.release(frame, scope.ghostLease, actor)) it.remove();
      else done = false;
    }
    if (!hudPort.released(frame) || !bookPort.released(frame) || !effects.released(frame))
      done = false;
    if (!done || !viewers.release(player)) return false;
    Checks.require(
        visibility.ownedHidden(frame).isEmpty(), "Viewer released with visibility leases");
    scopes.remove(frame.viewer, scope);
    return true;
  }

  private void disconnect(Scope scope) {
    LegacyPacketSender.Frame frame = scope.viewer.frame;
    // Genuine channel departure revokes receipts; no live return may use this shortcut.
    hudPort.disconnected(frame.viewer, frame.connection);
    bookPort.disconnected(frame.viewer, frame.connection);
    effects.disconnected(frame.viewer, frame.connection);
    visibility.disconnected(frame.viewer, frame.connection);
    visibilityPort.disconnected(frame.viewer, frame.connection);
    self.disconnected(scope.viewer.player, frame.connection);
    viewers.disconnected(scope.viewer.player, frame.connection);
    hud.detach(frame);
    books.disconnected(frame.viewer, frame.connection);
    Checks.require(
        holograms.detach(frame) && status.detach(scope.viewer.ticket),
        "Disconnected scene retained resources");
    graph.ui().disconnected(scope.viewer.player, frame.connection);
    graph.menus().disconnected(frame);
    scopes.remove(frame.viewer, scope);
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void captureQuit(PlayerQuitEvent event) {
    Scope scope = scopes.get(event.getPlayer().getUniqueId());
    if (scope == null
        || scope.viewer.player != event.getPlayer()
        || graph.loop().flow().round() == 0) return;
    PlayerSession player = graph.life().player(scope.viewer.frame.viewer);
    if (!player.connected() || player.permanentlyLeft()) return;
    try {
      // Keep an existing frozen downed/dead model instead of resampling ghost equipment.
      if (player.life() != PlayerSession.LifeState.ALIVE)
        for (LegacyCorpseView body : corpses.bodies()) if (body.player.equals(player.id)) return;
      corpses.prepareQuit(
          player,
          BukkitCorpseCapture.capture(
              event.getPlayer(),
              player,
              true,
              renderer.corpseEquipment(scope.viewer.frame, bindings.locale(player.id), player)));
    } catch (RuntimeException error) {
      failed(scope.viewer.frame, error);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void disconnected(PlayerQuitEvent event) {
    Scope scope = scopes.get(event.getPlayer().getUniqueId());
    if (scope != null && scope.viewer.player == event.getPlayer()) disconnect(scope);
  }

  public boolean released() {
    primary();
    return scopes.isEmpty()
        && viewers.released()
        && visibility.relations() == 0
        && self.owned() == 0
        && hudPort.fullyReleased()
        && bookPort.fullyReleased()
        && effects.fullyReleased();
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    Checks.require(released(), "Arena display resources still owned");
    bookCommand.close();
    bookPort.close();
    self.close();
    viewers.close();
    HandlerList.unregisterAll(this);
    names.clear();
    closed = true;
  }
}

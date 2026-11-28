package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;
import java.util.function.*;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** One production room loop and public command owner, with recovery-only first-install support. */
public final class BukkitZombiesRuntime
    implements CommandExecutor, TabCompleter, Listener, AutoCloseable {
  public interface ConfigurationOwner {
    void apply(ProfileSnapshot profile, RuntimeConfiguration config);
  }

  private static final class Preference {
    Future<String> future;
    String language;
    boolean loaded, failed;
    Player notify;
    long connection;
  }

  private static final class Draft {
    final ProfileSnapshot profile;
    final RuntimeConfiguration config;

    Draft(ProfileSnapshot p, RuntimeConfiguration c) {
      profile = p;
      config = c;
    }
  }

  private static final class Again {
    final Player player;
    final long connection, deadline;
    final String mapProfile;

    Again(Player p, long connection, long deadline, String mapProfile) {
      player = p;
      this.connection = connection;
      this.deadline = deadline;
      this.mapProfile = mapProfile;
    }
  }

  private final JavaPlugin plugin;
  private final BukkitRecoveryManager recovery;
  private final Supplier<ProfileSnapshot> profile;
  private final Supplier<RuntimeConfiguration> config;
  private final ConfigurationOwner owner;
  private final MatchRecordStore records;
  private final BukkitMapMenu mapMenu;
  private final ThreadPoolExecutor settings;
  private final OperationsLog operations;
  private final Map<UUID, Preference> preferences = new HashMap<>();
  private final Map<UUID, Again> again = new HashMap<>();
  private final Map<UUID, ArenaManager.Ticket> joinNotices = new HashMap<>();
  private final Map<String, Long> notices = new HashMap<>();
  private final Deque<JsonObject> errors = new ArrayDeque<>();
  private TextCatalog texts;
  private BukkitWorldLifecycle worlds;
  private BukkitArenaFactory factory;
  private BukkitArenaDirectory directory;
  private BukkitTask task;
  private Future<Draft> administration;
  private Future<Boolean> mapCheck;
  private boolean mapReady;
  private Draft reloadDraft;
  private CommandSender administrationSender;
  private String administrationSuccess;
  private boolean replaceConfiguration;
  private long tick, retryInstall;
  private long operationSequence, tickStartedNanos;
  private boolean stopping, closed;

  public BukkitZombiesRuntime(
      JavaPlugin plugin,
      BukkitRecoveryManager recovery,
      Supplier<ProfileSnapshot> profile,
      Supplier<RuntimeConfiguration> config,
      ConfigurationOwner owner) {
    primary();
    this.plugin = plugin;
    this.recovery = recovery;
    this.profile = profile;
    this.config = config;
    this.owner = owner;
    texts = new TextCatalog(profile.get());
    settings =
        new ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(128),
            r -> {
              Thread t = new Thread(r, "Zombies-settings-io");
              t.setDaemon(true);
              return t;
            });
    operations =
        new OperationsLog(
            plugin.getDataFolder().toPath().resolve("logs"),
            settings,
            error -> plugin.getLogger().log(Level.WARNING, "Operational log write failed", error));
    records =
        new MatchRecordStore(
            plugin.getDataFolder().toPath().resolve("state"),
            error -> fault(null, ArenaEventLoop.Phase.SERVICE, error));
    RuntimeConfiguration initialConfig = config.get();
    mapCheck = settings.submit(() -> validateManualMap(initialConfig));
    PluginCommand command =
        Objects.requireNonNull(plugin.getCommand("zombies"), "Missing zombies command");
    command.setExecutor(this);
    command.setTabCompleter(this);
    Bukkit.getPluginManager().registerEvents(this, plugin);
    mapMenu = new BukkitMapMenu(plugin,
        (player, key) -> texts.render(key, locale(player), Collections.emptyMap()),
        this::selectMap);
    task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    operation("runtime_started", null, "OK", 0);
    for (Player p : Bukkit.getOnlinePlayers()) loadPreference(p.getUniqueId());
  }

  private static void primary() {
    Checks.require(Bukkit.isPrimaryThread(), "Zombies runtime off main thread");
  }

  public BukkitRecoveryManager recovery() {
    return recovery;
  }

  public String locale(UUID player) {
    Preference preference = preferences.get(player);
    return preference != null && preference.loaded && preference.language != null
        ? preference.language
        : config.get().language;
  }

  private String locale(CommandSender sender) {
    return sender instanceof Player
        ? locale(((Player) sender).getUniqueId())
        : config.get().language;
  }

  private void message(CommandSender sender, String key, Object... args) {
    if (sender instanceof Player
        && (!((Player) sender).isOnline()
            || Bukkit.getPlayer(((Player) sender).getUniqueId()) != sender)) return;
    Map<String, TextCatalog.Value> context = new HashMap<>();
    context.put("prefix", TextCatalog.Value.styled(""));
    for (int i = 0; i < args.length; i += 2)
      context.put((String) args[i], TextCatalog.Value.plain(String.valueOf(args[i + 1])));
    sender.sendMessage(texts.render(key, locale(sender), context));
  }

  public void rejected(UUID actor, ReasonCode reason) {
    primary();
    if (reason == ReasonCode.OK || reason == ReasonCode.DEFERRED || actor == null) return;
    Player p = recovery.online(actor);
    if (p == null) return;
    String id = actor + "/" + recovery.connectionGeneration(p) + "/" + reason;
    if (tick < notices.getOrDefault(id, 0L)) return;
    notices.put(id, tick + 20);
    for (JsonElement item : profile.get().document("reason-codes").getAsJsonArray("codes")) {
      JsonObject row = item.getAsJsonObject();
      if (!row.get("code").getAsString().equals(reason.name())) continue;
      String key = row.get("default_text_key").getAsString();
      if (key.equals("none")) return;
      // A reason-only rejection has no committed perk/prize identity to put into item-specific
      // text.
      if (reason == ReasonCode.ALREADY_OWNED || reason == ReasonCode.EXPIRED)
        key = "operation.invalid_state";
      message(p, key);
      return;
    }
  }

  public void fault(UUID match, ArenaEventLoop.Phase phase, Throwable failure) {
    primary();
    JsonObject row = operationRecord("runtime_fault", match, "TECHNICAL_FAULT", elapsedTick());
    row.addProperty("phase", phase.name());
    row.addProperty("error", failure.toString());
    errors.add(row);
    while (errors.size() > 16) errors.removeFirst();
    String key = "fault/" + match + "/" + phase + "/" + failure.getClass().getName();
    if (tick >= notices.getOrDefault(key, 0L)) {
      notices.put(key, tick + 100);
      StringWriter stack = new StringWriter();
      failure.printStackTrace(new PrintWriter(stack));
      JsonObject log = row.deepCopy();
      log.addProperty("stack", stack.toString());
      operations.offer(log, config.get().logRetentionDays);
      plugin
          .getLogger()
          .log(
              Level.SEVERE,
              "Zombies match=" + match + " phase=" + phase + " tick=" + tick,
              failure);
    }
  }

  private long elapsedTick() {
    return tickStartedNanos == 0 ? 0 : Math.max(0, System.nanoTime() - tickStartedNanos);
  }

  private JsonObject operationRecord(String type, UUID match, String reason, long duration) {
    JsonObject row = new JsonObject();
    row.addProperty("type", type);
    row.addProperty("eventId", type + "/" + tick + "/" + (++operationSequence));
    row.addProperty("matchId", match == null ? null : match.toString());
    row.addProperty("profileRevision", profile.get().revision);
    String arena = null;
    if (match != null && directory != null)
      for (ArenaManager.Room room : directory.manager().rooms())
        if (room.loop.matchId().equals(match)) {
          arena = room.id;
          row.addProperty("profileRevision", room.loop.profile().revision);
          break;
        }
    row.addProperty("arena", arena);
    row.addProperty("serviceTick", tick);
    row.addProperty("reasonCode", reason);
    row.addProperty("durationNanos", duration);
    row.addProperty("recordQueueDepth", records == null ? 0 : records.pending());
    row.addProperty("settingsQueueDepth", settings.getQueue().size());
    return row;
  }

  private void operation(String type, UUID match, String reason, long duration) {
    operations.offer(operationRecord(type, match, reason, duration), config.get().logRetentionDays);
  }

  private void loadPreference(UUID id) {
    if (preferences.containsKey(id)) return;
    Preference value = new Preference();
    preferences.put(id, value);
    try {
      value.future =
          settings.submit(
              () -> {
                Path parent = plugin.getDataFolder().toPath().resolve("state/preferences");
                Files.createDirectories(parent);
                AtomicJsonStore store =
                    new AtomicJsonStore(parent.resolve(id + ".json"), "player_preferences");
                Optional<AtomicJsonStore.Record> record = store.read();
                if (!record.isPresent()) return null;
                JsonObject payload = record.get().payload().getAsJsonObject();
                if (payload.get("schemaVersion").getAsInt() != 1
                    || !id.toString().equals(payload.get("uuid").getAsString()))
                  throw new IOException("Invalid player preference");
                String language = payload.get("language").getAsString();
                if (!Arrays.asList("zh_cn", "en_us").contains(language))
                  throw new IOException("Unknown preference language");
                return language;
              });
    } catch (RejectedExecutionException busy) {
      preferences.remove(id);
    }
  }

  @EventHandler
  public void joined(PlayerJoinEvent event) {
    if (!stopping) loadPreference(event.getPlayer().getUniqueId());
  }

  private void tick() {
    primary();
    if (closed) return;
    tick++;
    tickStartedNanos = System.nanoTime();
    try {
      records.tick(tick);
      if (mapCheck != null && mapCheck.isDone()) {
        try {
          mapReady = mapCheck.get();
        } catch (InterruptedException failure) {
          Thread.currentThread().interrupt();
          fault(null, ArenaEventLoop.Phase.SERVICE, failure);
        } catch (ExecutionException failure) {
          fault(null, ArenaEventLoop.Phase.SERVICE, failure.getCause());
        }
        mapCheck = null;
      }
      for (Iterator<Map.Entry<UUID, Preference>> it = preferences.entrySet().iterator();
          it.hasNext(); ) {
        Map.Entry<UUID, Preference> entry = it.next();
        Preference value = entry.getValue();
        if (value.future != null && !value.future.isDone()) continue;
        if (value.future != null) {
          try {
            value.language = value.future.get();
            value.loaded = true;
            value.failed = false;
            if (value.notify != null
                && recovery.connectionGeneration(value.notify) == value.connection)
              message(value.notify, "operation.locale", "language", value.language);
          } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            value.failed = true;
            fault(null, ArenaEventLoop.Phase.SERVICE, failure);
          } catch (ExecutionException failure) {
            value.failed = true;
            fault(null, ArenaEventLoop.Phase.SERVICE, failure.getCause());
            if (value.notify != null) message(value.notify, "operation.validation_failed");
          }
          value.future = null;
          value.notify = null;
        }
        if (recovery.online(entry.getKey()) == null) it.remove();
      }
      pollAdministration();
      if (factory != null) {
        factory.tick(tick);
        directory.manager().tick(tick);
      }
      if (directory != null)
        for (Iterator<Map.Entry<UUID, ArenaManager.Ticket>> i = joinNotices.entrySet().iterator();
            i.hasNext(); ) {
          Map.Entry<UUID, ArenaManager.Ticket> entry = i.next();
          ArenaManager.Ticket ticket = entry.getValue();
          if (directory.manager().member(entry.getKey()).orElse(null) != ticket) {
            i.remove();
            continue;
          }
          Player player = recovery.online(entry.getKey());
          if (ticket.state() == ArenaManager.Admission.READY
              && player != null
              && recovery.connectionGeneration(player) == ticket.activeConnection()) {
            message(player, "operation.joined", "arena", ticket.arena);
            i.remove();
          }
        }
      if (reloadDraft != null && (factory == null || factory.drained())) {
        releaseRooms();
        owner.apply(reloadDraft.profile, reloadDraft.config);
        mapReady = true;
        texts = new TextCatalog(reloadDraft.profile);
        operation("configuration_reloaded", null, "OK", elapsedTick());
        message(
            administrationSender, "operation.reload_ok", "revision", reloadDraft.profile.revision);
        reloadDraft = null;
        administrationSender = null;
      }
      if (!stopping
          && reloadDraft == null
          && factory == null
          && records.ready()
          && mapReady
          && tick >= retryInstall
          && recovery.canInstallGameplay()
          && lobbySafe(config.get().lobby)) installRooms();
      for (Iterator<Again> i = again.values().iterator(); i.hasNext(); ) {
        Again intent = i.next();
        Player p = intent.player;
        if (stopping || !p.isOnline() || recovery.connectionGeneration(p) != intent.connection) {
          i.remove();
          continue;
        }
        if (tick >= intent.deadline) {
          message(p, "operation.no_arena");
          i.remove();
          continue;
        }
        if (directory != null
            && !directory.manager().member(p.getUniqueId()).isPresent()
            && recovery.ready(p.getUniqueId())) {
          if (!externalJoinAllowed(p)) {
            i.remove();
            continue;
          }
          ArenaManager.Join joined = directory.joinMap(p, intent.mapProfile);
          if (joined.reason == ReasonCode.OK) {
            joinNotices.put(p.getUniqueId(), joined.ticket);
            i.remove();
          }
        }
      }
      notices.entrySet().removeIf(e -> tick > e.getValue() + 100);
    } catch (RuntimeException failure) {
      fault(null, ArenaEventLoop.Phase.SERVICE, failure);
    } finally {
      if (!closed && !stopping && config.get().diagnosticsEnabled && tick % 200 == 0)
        operation("runtime_tick_sample", null, "OK", elapsedTick());
      tickStartedNanos = 0;
    }
  }

  private void installRooms() {
    try {
      worlds =
          new BukkitWorldLifecycle(
              plugin,
              config.get(),
              Bukkit.getWorldContainer().toPath(),
              world -> {
                RuntimeConfiguration.Lobby lobby = config.get().lobby;
                return (lobby == null || !world.getName().equals(lobby.world))
                    && (Bukkit.getWorlds().isEmpty() || Bukkit.getWorlds().get(0) != world);
              });
      factory =
          new BukkitArenaFactory(
              plugin,
              recovery,
              worlds,
              config.get(),
              records,
              (arena, instance) -> new BukkitArenaPresentation(this, worlds, instance));
      directory = new BukkitArenaDirectory(plugin, recovery, config.get(), factory);
      factory.attach(directory);
      directory.shutdownPump(this::tick);
      recovery.installGameplay(directory);
      plugin.getLogger().info("Zombies room services installed; maps prepare asynchronously.");
      operation("rooms_installed", null, "OK", elapsedTick());
    } catch (IOException | RuntimeException failure) {
      retryInstall = tick + 200;
      fault(null, ArenaEventLoop.Phase.SERVICE, failure);
      if (worlds != null) worlds.close();
      worlds = null;
      factory = null;
      directory = null;
    }
  }

  private boolean lobbySafe(RuntimeConfiguration.Lobby lobby) {
    if (lobby == null) return false;
    World world = Bukkit.getWorld(lobby.world);
    if (world == null || factory != null && factory.ownedWorld(world.getUID())) return false;
    return new ExternalSafePositionQuery(
            new BukkitCollisionWorld(world),
            feet ->
                Math.abs(feet.x) < 29999983
                    && Math.abs(feet.z) < 29999983
                    && feet.y >= 0
                    && feet.y < 256)
        .safe(lobby.feet);
  }

  public void leave(UUID id, boolean playAgain) {
    primary();
    if (directory == null) return;
    Player p = recovery.online(id);
    BukkitArenaGraph current = p == null ? null : graph(p);
    if (playAgain && current != null)
      again.put(id, new Again(p, recovery.connectionGeneration(p), tick + 400,
          current.loop().profile().id));
    directory.manager().leave(id);
  }

  public boolean returnPlayers(UUID match) {
    primary();
    if (directory == null) return true;
    for (ArenaManager.Room room : directory.manager().rooms())
      if (room.match.equals(match)) return directory.manager().returnPlayers(match);
    return true; // Construction failed before any admission reservation existed.
  }

  private BukkitArenaGraph graph(Player player) {
    if (directory == null) return null;
    return directory
        .manager()
        .member(player.getUniqueId())
        .flatMap(t -> factory.graph(t.match))
        .orElse(null);
  }

  public boolean ownsPlayer(UUID player) {
    primary();
    return directory != null && directory.manager().member(player).isPresent();
  }

  private boolean externalJoinAllowed(Player player) {
    io.github.tirededmaxer.zombies.api.ZombiesJoinEvent event =
        new io.github.tirededmaxer.zombies.api.ZombiesJoinEvent(player);
    Bukkit.getPluginManager().callEvent(event);
    return !event.isCancelled();
  }

  private void command(Player player, BukkitArenaGraph graph, String action, Runnable work) {
    long connection = recovery.connectionGeneration(player);
    boolean accepted =
        graph
            .loop()
            .submit(
                player.getUniqueId(),
                graph.nextInputSequence(),
                connection,
                UUID.randomUUID().toString(),
                action.equals("difficulty")
                    ? EnumSet.of(MatchStateMachine.State.WAITING, MatchStateMachine.State.COUNTDOWN)
                    : Collections.singleton(MatchStateMachine.State.WAITING),
                action.equals("difficulty"),
                work);
    if (!accepted) rejected(player.getUniqueId(), ReasonCode.COOLDOWN);
  }

  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void lobbyCommand(PlayerCommandPreprocessEvent event) {
    String command = event.getMessage().trim().toLowerCase(Locale.ROOT);
    if (!Arrays.asList("/hub", "/lobby", "/spawn").contains(command)
        || graph(event.getPlayer()) == null) return;
    event.setCancelled(true);
    onCommand(event.getPlayer(), plugin.getCommand("zombies"), "zombies", new String[] {"leave"});
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
    primary();
    try {
      String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
      String permission =
          sub.equals("admin")
              ? "zombies.admin"
              : sub.equals("start")
                  ? "zombies.start"
                  : sub.equals("stats") || sub.equals("top") ? "zombies.stats" : "zombies.play";
      if (!sender.hasPermission(permission)) {
        message(sender, "operation.no_permission");
        return true;
      }
      if (sub.equals("admin")) return admin(sender, args);
      if (sub.equals("stats")) {
        if (args.length > 2) usage(sender, "stats [player]");
        else stats(sender, args.length == 2 ? args[1] : null);
        return true;
      }
      if (sub.equals("top")) {
        top(sender, args);
        return true;
      }
      if (!(sender instanceof Player)) {
        message(sender, "operation.players_only");
        return true;
      }
      Player p = (Player) sender;
      UUID id = p.getUniqueId();
      BukkitArenaGraph graph = graph(p);
      switch (sub) {
        case "join":
          if (args.length > 2 || args.length == 2 && !sender.hasPermission("zombies.admin")) {
            usage(sender, "join");
            break;
          }
          if (args.length == 2) join(p, args[1]);
          else openMapMenu(p);
          break;
        case "leave":
          if (args.length != 1) {
            usage(sender, "leave");
            break;
          }
          if (graph == null) {
            message(p, "operation.invalid_state");
            break;
          }
          leave(id, false);
          message(p, "operation.recovery");
          break;
        case "start":
          if (args.length != 1) {
            usage(sender, "start");
            break;
          }
          if (graph == null || !graph.ready()) {
            message(p, "operation.invalid_state");
            break;
          }
          BukkitArenaGraph selected = graph;
          command(
              p,
              selected,
              "start",
              () ->
                  rejected(
                      id, selected.loop().flow().start(id, selected.loop().clock().serviceTick())));
          break;
        case "difficulty":
          if (graph == null) {
            message(p, "operation.invalid_state");
            break;
          }
          if (args.length == 1) {
            LegacyPacketSender.Frame frame = graph.displays().frame(p);
            if (frame == null) message(p, "operation.invalid_state");
            else rejected(id, graph.menus().open(frame, UiContent.MenuType.DIFFICULTY));
          } else if (args.length == 2 && Arrays.asList("normal", "hard", "rip").contains(args[1])) {
            BukkitArenaGraph target = graph;
            command(
                p,
                target,
                "difficulty",
                () -> rejected(id, target.loop().flow().difficulty(id, args[1])));
          } else usage(sender, "difficulty normal|hard|rip");
          break;
        case "language":
          if (args.length != 2 || !Arrays.asList("zh_cn", "en_us").contains(args[1])) {
            usage(sender, "language zh_cn|en_us");
            break;
          }
          language(p, args[1]);
          break;
        default:
          usage(
              sender,
              "join | leave | start | difficulty [normal|hard|rip] | language zh_cn|en_us |"
                  + " stats [player] | top rounds|winspeed [difficulty]");
      }
    } catch (RuntimeException failure) {
      fault(null, ArenaEventLoop.Phase.SERVICE, failure);
      message(sender, "operation.validation_failed");
    }
    return true;
  }

  private void join(Player p, String room) {
    join(p, room, null);
  }

  private void openMapMenu(Player player) {
    if (stopping || reloadDraft != null) message(player, "operation.preparing");
    else if (ownsPlayer(player.getUniqueId())) message(player, "operation.already_joined");
    else mapMenu.open(player);
  }

  private void selectMap(Player player, GameMap map) {
    if (!player.hasPermission("zombies.play")) {
      message(player, "operation.no_permission");
      return;
    }
    if (!map.released()) {
      message(player, "map.selector.developing");
      return;
    }
    join(player, null, map.profileId);
  }

  private void join(Player p, String room, String mapProfile) {
    UUID id = p.getUniqueId();
    loadPreference(id);
    Preference preference = preferences.get(id);
    if (stopping
        || reloadDraft != null
        || directory == null
        || preference == null
        || !preference.loaded
        || preference.failed) {
      message(p, "operation.preparing");
      return;
    }
    if (directory.manager().member(id).isPresent()) {
      message(p, "operation.already_joined");
      return;
    }
    if (!externalJoinAllowed(p)) return;
    ArenaManager.Join join = mapProfile == null ? directory.join(p, room)
        : directory.joinMap(p, mapProfile);
    if (join.reason == ReasonCode.OK) {
      joinNotices.put(id, join.ticket);
      message(p, "operation.preparing");
    } else if (join.reason == ReasonCode.NOT_READY) message(p, "operation.no_arena");
    else rejected(id, join.reason);
    return;
  }


  private void usage(CommandSender sender, String suffix) {
    message(sender, "operation.usage", "usage", "/zombies " + suffix);
  }

  private void language(Player player, String language) {
    UUID id = player.getUniqueId();
    loadPreference(id);
    Preference preference = preferences.get(id);
    if (preference == null || preference.future != null) {
      message(player, "operation.preparing");
      return;
    }
    if (preference.failed || !preference.loaded) {
      message(player, "operation.validation_failed");
      return;
    }
    preference.notify = player;
    preference.connection = recovery.connectionGeneration(player);
    try {
      preference.future =
          settings.submit(
              () -> {
                Path directory = plugin.getDataFolder().toPath().resolve("state/preferences");
                Files.createDirectories(directory);
                JsonObject value = new JsonObject();
                value.addProperty("schemaVersion", 1);
                value.addProperty("uuid", id.toString());
                value.addProperty("language", language);
                new AtomicJsonStore(directory.resolve(id + ".json"), "player_preferences")
                    .write(value);
                return language;
              });
    } catch (RejectedExecutionException busy) {
      preference.notify = null;
      message(player, "operation.preparing");
    }
  }

  private UUID resolve(CommandSender sender, String query, JsonObject players) {
    if (query == null) {
      if (sender instanceof Player) return ((Player) sender).getUniqueId();
      message(sender, "operation.players_only");
      return null;
    }
    try {
      return UUID.fromString(query);
    } catch (IllegalArgumentException ignored) {
    }
    Player online = Bukkit.getPlayerExact(query);
    if (online != null) return online.getUniqueId();
    for (Map.Entry<String, JsonElement> entry : players.entrySet())
      if (entry.getValue().getAsJsonObject().get("name").getAsString().equalsIgnoreCase(query))
        return UUID.fromString(entry.getKey());
    return null;
  }

  private void stats(CommandSender sender, String query) {
    if (!records.ready()) {
      message(sender, "operation.preparing");
      return;
    }
    JsonObject players = records.statistics().getAsJsonObject("players");
    UUID id = resolve(sender, query, players);
    if (id == null) {
      message(sender, "operation.top_empty");
      return;
    }
    JsonObject row =
        players.has(id.toString()) ? players.getAsJsonObject(id.toString()) : new JsonObject();
    String name =
        row.has("name")
            ? row.get("name").getAsString()
            : Bukkit.getPlayer(id) != null ? Bukkit.getPlayer(id).getName() : id.toString();
    for (int i = 0; i < MatchRecordStore.COUNTERS.size(); i++) {
      String field = MatchRecordStore.COUNTERS.get(i);
      long value = row.has(field) ? row.get(field).getAsLong() : 0;
      String stat =
          TextCatalog.legacy(texts.template("result." + i, locale(sender)))
              .split("%value%")[0]
              .replaceAll("\u00a7[0-9a-fk-or]", "")
              .replace(":", "")
              .replace("：", "")
              .trim();
      message(
          sender,
          "operation.stats",
          "player",
          name,
          "stat",
          stat,
          "value",
          i == 6 ? time(value) : Long.toString(value));
    }
  }

  public static String time(long ticks) {
    long seconds = Math.max(0, ticks) / 20;
    return String.format(
        Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
  }

  private void top(CommandSender sender, String[] args) {
    if (args.length < 2
        || args.length > 3
        || !Arrays.asList("rounds", "winspeed").contains(args[1])) {
      usage(sender, "top rounds|winspeed [normal|hard|rip]");
      return;
    }
    if (!records.ready()) {
      message(sender, "operation.preparing");
      return;
    }
    BukkitArenaGraph graph = sender instanceof Player ? graph((Player) sender) : null;
    String difficulty =
        args.length == 3 ? args[2] : graph == null ? "normal" : graph.loop().flow().difficulty();
    if (!Arrays.asList("normal", "hard", "rip").contains(difficulty)) {
      usage(sender, "top rounds|winspeed [normal|hard|rip]");
      return;
    }
    List<Map.Entry<String, JsonElement>> rows =
        new ArrayList<>(records.statistics().getAsJsonObject("players").entrySet());
    boolean speed = args[1].equals("winspeed");
    rows.removeIf(
        e ->
            speed
                && (!e.getValue().getAsJsonObject().has("fastestWins")
                    || !e.getValue()
                        .getAsJsonObject()
                        .getAsJsonObject("fastestWins")
                        .has(difficulty)));
    rows.sort(
        (a, b) -> {
          JsonObject left = a.getValue().getAsJsonObject(), right = b.getValue().getAsJsonObject();
          int value;
          if (speed) {
            left = left.getAsJsonObject("fastestWins").getAsJsonObject(difficulty);
            right = right.getAsJsonObject("fastestWins").getAsJsonObject(difficulty);
            value = Long.compare(left.get("ticks").getAsLong(), right.get("ticks").getAsLong());
            if (value == 0)
              value =
                  java.time.Instant.parse(left.get("endUtc").getAsString())
                      .compareTo(java.time.Instant.parse(right.get("endUtc").getAsString()));
          } else
            value =
                Long.compare(
                    right.get("roundsSurvived").getAsLong(),
                    left.get("roundsSurvived").getAsLong());
          return value == 0 ? a.getKey().compareTo(b.getKey()) : value;
        });
    if (rows.isEmpty()) {
      message(sender, "operation.top_empty");
      return;
    }
    for (int i = 0; i < Math.min(10, rows.size()); i++) {
      JsonObject row = rows.get(i).getValue().getAsJsonObject();
      String value =
          speed
              ? time(
                  row.getAsJsonObject("fastestWins")
                      .getAsJsonObject(difficulty)
                      .get("ticks")
                      .getAsLong())
              : row.get("roundsSurvived").getAsString();
      message(
          sender,
          "operation.top",
          "rank",
          i + 1,
          "player",
          row.get("name").getAsString(),
          "value",
          value);
    }
  }

  private boolean idle() {
    if (factory == null) return true;
    for (RuntimeConfiguration.Arena arena : config.get().arenas)
      if (factory.preparing(arena.id)) return false;
    for (ArenaManager.Room room : directory.manager().rooms())
      if (directory.manager().occupied(room.id) != 0
          || room.loop.flow().state() != MatchStateMachine.State.WAITING) return false;
    return true;
  }

  private boolean admin(CommandSender sender, String[] args) {
    if (args.length < 2) {
      usage(sender, "admin status|validate|setlobby|reload|stop|pause|diagnose|round|gold|regeneration");
      return true;
    }
    String action = args[1].toLowerCase(Locale.ROOT);
    if (action.equals("pause") && args.length == 2) {
      if (!(sender instanceof Player)) {
        message(sender, "operation.players_only");
        return true;
      }
      BukkitArenaGraph graph = graph((Player) sender);
      if (stopping || graph == null || graph.loop().toggleAdminPause() != ReasonCode.OK)
        message(sender, "operation.invalid_state");
      else message(sender, graph.loop().adminPaused() ? "operation.paused" : "operation.resumed");
      return true;
    }
    if (action.equals("round") && args.length == 3) {
      if (!(sender instanceof Player)) {
        message(sender, "operation.players_only");
        return true;
      }
      BukkitArenaGraph graph = graph((Player) sender);
      int round;
      try { round = Integer.parseInt(args[2]); }
      catch (NumberFormatException invalid) { usage(sender, "admin round <1-30>"); return true; }
      if (stopping || graph == null || graph.loop().skipToRound(round) != ReasonCode.OK)
        message(sender, "operation.invalid_state");
      else message(sender, "operation.round_jump", "round", round);
      return true;
    }
    if (action.equals("regeneration") && args.length == 3) {
      Player target = Bukkit.getPlayerExact(args[2]);
      BukkitArenaGraph graph = target == null ? null : graph(target);
      PlayerSession session = graph == null ? null : graph.life().player(target.getUniqueId());
      if (stopping || session == null || !session.connected() || !graph.loop().flow().active())
        message(sender, "operation.invalid_state");
      else {
        boolean enabled = graph.life().toggleAdminRegeneration(session.id,
            graph.loop().clock().simulationTick());
        graph.records().adminIntervention();
        message(sender, enabled ? "operation.regeneration_enabled" : "operation.regeneration_disabled",
            "displayName", target.getName());
      }
      return true;
    }
    if (action.equals("gold") && args.length == 4) {
      Player target = Bukkit.getPlayerExact(args[2]);
      BukkitArenaGraph graph = target == null ? null : graph(target);
      long gold;
      try { gold = Long.parseLong(args[3]); }
      catch (NumberFormatException invalid) { usage(sender, "admin gold <player> <amount>"); return true; }
      PlayerSession session = graph == null ? null : graph.life().player(target.getUniqueId());
      if (stopping || session == null || !session.connected() || !graph.loop().flow().active()
          || gold <= 0 || session.wallet.balance() > Long.MAX_VALUE - gold)
        message(sender, "operation.invalid_state");
      else {
        session.wallet.credit(gold);
        graph.records().adminIntervention();
        message(sender, "operation.gold_granted", "displayName", target.getName(), "gold", gold);
      }
      return true;
    }
    if (Arrays.asList("join", "leave", "start", "difficulty").contains(action)) {
      int maximum = action.equals("join") || action.equals("difficulty") ? 4 : 3;
      int minimum = action.equals("difficulty") ? 4 : 3;
      if (args.length < minimum || args.length > maximum) {
        usage(sender, "admin " + action + " <player>" + (maximum == 4 ? " [argument]" : ""));
        return true;
      }
      Player target = Bukkit.getPlayerExact(args[2]);
      if (target == null || !target.isOnline()) {
        message(sender, "operation.invalid_state");
        return true;
      }
      if (action.equals("join")) {
        if (!target.hasPermission("zombies.play")) message(sender, "operation.no_permission");
        else if (args.length == 4) join(target, args[3]);
        else openMapMenu(target);
        return true;
      }
      String[] forwarded =
          args.length == 4 ? new String[] {action, args[3]} : new String[] {action};
      // NPC/console entry uses exactly the player's permissions, guards and ordered command path.
      return onCommand(target, plugin.getCommand("zombies"), "zombies", forwarded);
    }
    if (action.equals("status") && args.length <= 3) {
      boolean found = false;
      for (RuntimeConfiguration.Arena arena : config.get().arenas) {
        if (args.length == 3 && !arena.id.equals(args[2])) continue;
        found = true;
        ArenaManager.Room room = null;
        if (directory != null)
          for (ArenaManager.Room candidate : directory.manager().rooms())
            if (candidate.id.equals(arena.id)) {
              room = candidate;
              break;
            }
        BukkitArenaGraph graph = factory == null ? null : factory.graph(arena.id).orElse(null);
        String state =
            !arena.enabled
                ? "DISABLED"
                : config.get().lobby == null
                    ? "SETUP_ONLY"
                    : !mapReady
                        ? "MAP_REQUIRED"
                        : directory == null
                            ? "RECOVERY_ONLY"
                            : room == null ? "PREPARING" : room.loop.flow().state().name();
        boolean disposed =
            room != null && room.loop.flow().state() == MatchStateMachine.State.DISPOSED;
        message(
            sender,
            "operation.status",
            "arena",
            arena.id,
            "state",
            state,
            "players",
            room == null ? 0 : directory.manager().occupied(room.id),
            "tick",
            room == null ? 0 : room.loop.clock().simulationTick(),
            "pending",
            graph == null
                ? records.pending()
                : disposed ? 0 : graph.records().pending() + graph.effects().pendingPlans(),
            "hostiles",
            graph == null
                ? 0
                : graph.combat().mobs().primaryAlive() + graph.combat().mobs().childAlive(),
            "revision",
            graph == null ? arena.profile.revision : graph.loop().profile().revision);
      }
      if (!found) message(sender, "operation.invalid_state");
      return true;
    }
    if (action.equals("stop") && args.length == 2) {
      if (!(sender instanceof Player)) {
        message(sender, "operation.players_only");
        return true;
      }
      BukkitArenaGraph graph = graph((Player) sender);
      if (graph == null) message(sender, "operation.invalid_state");
      else graph.loop().abort();
      return true;
    }
    if (stopping || administration != null || reloadDraft != null) {
      message(sender, "operation.admin_busy");
      return true;
    }
    if (action.equals("diagnose") && args.length == 3) {
      BukkitArenaGraph graph = factory == null ? null : factory.graph(args[2]).orElse(null);
      if (graph == null) {
        message(sender, "operation.invalid_state");
        return true;
      }
      String id = UUID.randomUUID().toString();
      JsonObject report = graph.records().diagnosticView();
      JsonArray recent = new JsonArray();
      for (JsonObject row : errors) recent.add(row.deepCopy());
      report.add("recentErrors", recent);
      ProfileSnapshot currentProfile = profile.get();
      RuntimeConfiguration currentConfig = config.get();
      administration =
          settings.submit(
              () -> {
                Path path = plugin.getDataFolder().toPath().resolve("diagnostics");
                Files.createDirectories(path);
                new AtomicJsonStore(path.resolve(id + ".json"), "arena_diagnostic").write(report);
                return new Draft(currentProfile, currentConfig);
              });
      administrationSender = sender;
      administrationSuccess = "operation.diagnostic";
      diagnosticId = id;
      replaceConfiguration = false;
      return true;
    }
    if (action.equals("validate") && args.length == 2) {
      administration = settings.submit(this::validateDraft);
      administrationSender = sender;
      administrationSuccess = "operation.validation_ok";
      replaceConfiguration = false;
      return true;
    }
    if (action.equals("reload") && args.length == 2) {
      administration = settings.submit(this::validateDraft);
      administrationSender = sender;
      administrationSuccess = "operation.reload_ok";
      replaceConfiguration = true;
      return true;
    }
    if (action.equals("setlobby") && args.length == 2) {
      if (!(sender instanceof Player)) {
        message(sender, "operation.players_only");
        return true;
      }
      Player player = (Player) sender;
      Location location = player.getLocation();
      if (factory != null && factory.ownedWorld(location.getWorld().getUID())
          || !new ExternalSafePositionQuery(
                  new BukkitCollisionWorld(location.getWorld()), feet -> true)
              .safe(new Vec3(location.getX(), location.getY(), location.getZ()))) {
        message(sender, "operation.invalid_state");
        return true;
      }
      JsonObject values = configJson(plugin.getConfig());
      JsonObject lobby = new JsonObject();
      lobby.addProperty("world", location.getWorld().getName());
      lobby.addProperty("x", location.getX());
      lobby.addProperty("y", location.getY());
      lobby.addProperty("z", location.getZ());
      lobby.addProperty("yaw", ((location.getYaw() % 360 + 540) % 360) - 180);
      lobby.addProperty("pitch", location.getPitch());
      values.add("lobbyLocation", lobby);
      ProfileSnapshot snapshot = profile.get();
      RuntimeConfiguration parsed = new RuntimeConfiguration(values, config.get().profiles);
      administration =
          settings.submit(
              () -> {
                writeConfig(values);
                return new Draft(snapshot, parsed);
              });
      administrationSender = sender;
      administrationSuccess = "operation.setlobby_ok";
      replaceConfiguration = false;
      return true;
    }
    usage(
        sender,
        "admin status [arena] | validate | setlobby | reload | stop | pause | round <1-30> | gold <player> <amount> | regeneration <player> | diagnose <arena>");
    return true;
  }

  private String diagnosticId;

  private void pollAdministration() {
    if (administration == null || !administration.isDone()) return;
    try {
      Draft draft = administration.get();
      if (replaceConfiguration) {
        if (config.get().profiles.revision.equals(draft.config.profiles.revision)
            && config.get().sameExceptDiagnostics(draft.config)) {
          // Preserve the current profile and every room: only the runtime diagnostic option moves.
          owner.apply(profile.get(), draft.config);
          mapReady = true;
          operation("diagnostics_updated", null, "OK", elapsedTick());
          message(administrationSender, "operation.reload_ok", "revision", profile.get().revision);
        } else if (!idle()) message(administrationSender, "operation.reload_busy");
        else {
          reloadDraft = draft;
          if (factory != null) factory.stop();
        }
      } else {
        if (administrationSuccess.equals("operation.validation_ok")) mapReady = true;
        if (administrationSuccess.equals("operation.setlobby_ok")) {
          owner.apply(draft.profile, draft.config);
          texts = new TextCatalog(draft.profile);
        }
        message(administrationSender, administrationSuccess, "reportId", diagnosticId);
      }
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      fault(null, ArenaEventLoop.Phase.SERVICE, error);
    } catch (ExecutionException error) {
      fault(null, ArenaEventLoop.Phase.SERVICE, error.getCause());
      message(administrationSender, "operation.validation_failed");
    } finally {
      administration = null;
      if (reloadDraft == null) administrationSender = null;
    }
  }

  private Draft validateDraft() throws Exception {
    ClassLoader loader = plugin.getClass().getClassLoader();
    DefinitionSource source = DefinitionSource.classpath(loader);
    ProfileCatalog profiles = ProfileCatalog.compile(source);
    ProfileSnapshot snapshot = profiles.require("dead_end_v1").profile;
    YamlConfiguration yaml = new YamlConfiguration();
    yaml.load(plugin.getDataFolder().toPath().resolve("config.yml").toFile());
    RuntimeConfiguration parsed = new RuntimeConfiguration(configJson(yaml), profiles);
    if (!validateManualMap(parsed))
      throw new IOException(
          "Install at least one enabled companion map in plugins/Zombies/templates first");
    return new Draft(snapshot, parsed);
  }

  private boolean validateManualMap(RuntimeConfiguration parsed)
      throws IOException {
    DefinitionSource source = DefinitionSource.classpath(plugin.getClass().getClassLoader());
    boolean available = false;
    for (RuntimeConfiguration.Arena arena : parsed.arenas) {
      if (!arena.enabled) continue;
      TemplateManifest manifest = new TemplateManifest(source.open(arena.templateManifest));
      if (!manifest.id.equals(arena.profile.id))
        throw new IOException("Map/template id mismatch: " + arena.profile.id);
      Path template = plugin.getDataFolder().toPath().resolve(arena.templatePath);
      if (!Files.exists(template, LinkOption.NOFOLLOW_LINKS)) continue;
      new WorldTemplateService(manifest).validate(template);
      new ChunkDiskIndex(template).requireChunks(
          ChunkPreloader.required(arena.profile.spatial.gameplayBounds, 1));
      available = true;
    }
    return available;
  }

  public static JsonObject configJson(ConfigurationSection section) {
    Map<String, Object> values = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : section.getValues(false).entrySet()) {
      Object value = entry.getValue();
      values.put(
          entry.getKey(),
          value instanceof ConfigurationSection ? configJson((ConfigurationSection) value) : value);
    }
    JsonObject json = new Gson().toJsonTree(values).getAsJsonObject();
    if (!json.has("lobbyLocation")) json.add("lobbyLocation", JsonNull.INSTANCE);
    return json;
  }

  private void writeConfig(JsonObject value) throws IOException {
    Path target = plugin.getDataFolder().toPath().resolve("config.yml"),
        temporary = target.resolveSibling(".config-" + UUID.randomUUID() + ".tmp");
    try {
      try (FileChannel out =
          FileChannel.open(temporary, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
        ByteBuffer data = ByteBuffer.wrap(CanonicalJson.bytes(value));
        while (data.hasRemaining()) out.write(data);
        out.force(true);
      }
      Files.move(
          temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      try (FileChannel directory = FileChannel.open(target.getParent(), StandardOpenOption.READ)) {
        directory.force(true);
      } catch (FileSystemException | UnsupportedOperationException unsupported) {
        // Same platform fallback as atomic state stores; the replacement file is already forced.
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {
    List<String> choices = new ArrayList<>();
    if (args.length == 1) {
      if (sender.hasPermission("zombies.play"))
        choices.addAll(Arrays.asList("join", "leave", "difficulty", "language"));
      if (sender.hasPermission("zombies.start")) choices.add("start");
      if (sender.hasPermission("zombies.stats")) choices.addAll(Arrays.asList("stats", "top"));
      if (sender.hasPermission("zombies.admin")) choices.add("admin");
    } else if (args.length == 2
        && sender.hasPermission("zombies.play")
        && args[0].equalsIgnoreCase("difficulty"))
      choices.addAll(Arrays.asList("normal", "hard", "rip"));
    else if (args.length == 2
        && sender.hasPermission("zombies.play")
        && args[0].equalsIgnoreCase("language")) choices.addAll(Arrays.asList("zh_cn", "en_us"));
    else if (args.length == 2
        && sender.hasPermission("zombies.stats")
        && args[0].equalsIgnoreCase("top")) choices.addAll(Arrays.asList("rounds", "winspeed"));
    else if (args.length == 3
        && sender.hasPermission("zombies.stats")
        && args[0].equalsIgnoreCase("top")) choices.addAll(Arrays.asList("normal", "hard", "rip"));
    else if (args.length == 2
        && sender.hasPermission("zombies.admin")
        && args[0].equalsIgnoreCase("admin"))
      choices.addAll(
          Arrays.asList(
              "status",
              "validate",
              "setlobby",
              "reload",
              "stop",
              "pause",
              "diagnose",
              "round",
              "gold",
              "regeneration",
              "join",
              "leave",
              "start",
              "difficulty"));
    else if (args.length == 3
        && args[0].equalsIgnoreCase("admin")
        && Arrays.asList("join", "leave", "start", "difficulty", "gold", "regeneration")
            .contains(args[1].toLowerCase(Locale.ROOT))
        && sender.hasPermission("zombies.admin")) {
      for (Player player : Bukkit.getOnlinePlayers()) choices.add(player.getName());
    } else if (args.length == 4
        && args[0].equalsIgnoreCase("admin")
        && args[1].equalsIgnoreCase("difficulty")
        && sender.hasPermission("zombies.admin"))
      choices.addAll(Arrays.asList("normal", "hard", "rip"));
    else if (args.length == 3
        && args[0].equalsIgnoreCase("admin")
        && Arrays.asList("status", "diagnose").contains(args[1].toLowerCase(Locale.ROOT))
        && sender.hasPermission("zombies.admin")) {
      for (RuntimeConfiguration.Arena arena : config.get().arenas) choices.add(arena.id);
    } else if (directory != null
        && args.length == 2
        && args[0].equalsIgnoreCase("join")
        && sender.hasPermission("zombies.admin"))
      for (ArenaManager.Room room : directory.manager().rooms())
        if (room.loop.flow().state() == MatchStateMachine.State.WAITING
            && directory.manager().occupied(room.id) < 4) choices.add(room.id);
    if (args.length == 3 && args[0].equalsIgnoreCase("admin")
        && args[1].equalsIgnoreCase("round") && sender.hasPermission("zombies.admin"))
      for (int round = 1; round <= 30; round++) choices.add(Integer.toString(round));
    String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
    choices.removeIf(value -> !value.toLowerCase(Locale.ROOT).startsWith(prefix));
    Collections.sort(choices);
    return choices;
  }

  public void beginShutdown() {
    primary();
    if (stopping) return;
    stopping = true;
    mapMenu.close();
    if (task != null) task.cancel();
    again.clear();
    joinNotices.clear();
    if (factory != null) factory.stop();
  }

  private void releaseRooms() {
    if (factory == null) return;
    factory.close();
    recovery.uninstallGameplay(directory);
    worlds.close();
    factory = null;
    directory = null;
    worlds = null;
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    beginShutdown();
    long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (System.nanoTime() < until
        && (factory != null && !factory.drained() || !records.released())) {
      tick();
      LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
    }
    if (factory != null && factory.drained()) releaseRooms();
    else if (worlds != null) {
      plugin.getLogger().severe("Arena cleanup pending; ownership manifests retained. "
          + (factory == null ? "world service closing" : factory.cleanupState()));
      worlds.close();
    }
    operation("runtime_stopped", null, records.released() ? "OK" : "PENDING_RECORD_HANDOFF", 0);
    if (records.released()) records.close();
    else {
      plugin
          .getLogger()
          .warning(
              "Match writes are finishing on the IO worker; durable journals remain the restart"
                  + " authority.");
      records.finishAfterStop(
          error ->
              plugin
                  .getLogger()
                  .log(
                      Level.SEVERE,
                      "Final match write failed; retained journals require restart audit",
                      error));
    }
    settings.shutdown();
    mapCheck = null;
    preferences.clear();
    administration = null;
    administrationSender = null;
    reloadDraft = null;
    HandlerList.unregisterAll(this);
    closed = true;
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.MainThreadDispatcher;
import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.world.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Owns only worlds requested with an exact match UUID; IO and Bukkit registration stay separated.
 */
public final class BukkitWorldLifecycle implements Listener, AutoCloseable {
  public enum Stage {
    COPYING,
    LOADING,
    READY,
    FAILED,
    DISPOSING,
    ORPHAN_PENDING_DELETE,
    DISPOSED
  }

  public static final class Instance {
    public final UUID matchId;
    public final String name;
    public final long generation;
    public final ProfileSnapshot profile;
    private final Path templatePath;
    private final WorldTemplateService templates;
    private Stage stage = Stage.COPYING;
    private World world;
    private BukkitCollisionWorld collision;
    private ChunkPreloader preloader;
    private ArchiveModelPreparation archive;
    private Path path;
    private String failure;
    private boolean cancelled, unloading, archiveAuditing;
    private boolean recovered;
    private long retryCleanup;

    Instance(UUID id, long generation, RuntimeConfiguration.Arena arena,
        Path dataFolder, WorldTemplateService templates) {
      matchId = id;
      name = "zombies_" + id;
      this.generation = generation;
      profile = arena == null ? null : arena.profile;
      templatePath = arena == null ? null : dataFolder.resolve(arena.templatePath);
      this.templates = templates;
    }

    public Stage stage() {
      return stage;
    }

    public World world() {
      return world;
    }

    public BukkitCollisionWorld collision() {
      return collision;
    }

    public String failure() {
      return failure;
    }

    public SortedSet<ChunkPreloader.ChunkKey> required() {
      return preloader == null ? Collections.emptySortedSet() : preloader.required();
    }
  }

  private final JavaPlugin plugin;
  private final WorldTemplateService templates;
  private final Path dataFolder, container;
  private final Map<String, WorldTemplateService> mapTemplates = new HashMap<>();
  private final Map<UUID, Instance> instances = new LinkedHashMap<>();
  private final Map<String, Instance> names = new HashMap<>();
  private final Map<UUID, Integer> spawning = new HashMap<>();
  private final ExecutorService io;
  private final MainThreadDispatcher main;
  private final Predicate<World> reclaimable;
  private Future<List<UUID>> startupAudit;
  private boolean startupReady;
  private long auditRetry;
  private final AtomicBoolean closing = new AtomicBoolean();
  private final WorldProtectionListener protection = new WorldProtectionListener(this);
  private long generation, serviceTick, lastTick = -1;

  public BukkitWorldLifecycle(
      JavaPlugin plugin,
      RuntimeConfiguration config,
      Path container,
      Predicate<World> reclaimable)
      throws IOException {
    requireMain();
    this.plugin = plugin;
    this.dataFolder = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
    this.container = container.toRealPath();
    this.reclaimable = Objects.requireNonNull(reclaimable);
    main =
        new MainThreadDispatcher(
            error ->
                plugin
                    .getLogger()
                    .log(java.util.logging.Level.SEVERE, "Owned world completion failed", error));
    Set<String> fingerprints = new HashSet<>();
    TemplateManifest defaultManifest = null;
    for (ProfileCatalog.MapProfile map : config.profiles.maps()) {
      TemplateManifest manifest = new TemplateManifest(plugin.getResource(map.templateManifest));
      if (!manifest.id.equals(map.profile.id))
        throw new IOException("Map/template id mismatch: " + map.profile.id);
      fingerprints.add(manifest.fingerprint);
      mapTemplates.put(map.profile.id, new WorldTemplateService(manifest));
      if (map.profile.id.equals(config.profileId)) defaultManifest = manifest;
    }
    templates = new WorldTemplateService(Objects.requireNonNull(defaultManifest), fingerprints);
    io =
        Executors.newSingleThreadExecutor(
            r -> {
              Thread t = new Thread(r, "Zombies-world-io");
              t.setDaemon(true);
              return t;
            });
    Bukkit.getPluginManager().registerEvents(this, plugin);
    Bukkit.getPluginManager().registerEvents(protection, plugin);
    scanPreviousInstances();
  }

  private void scanPreviousInstances() {
    startupAudit =
        io.submit(
            () ->
                templates.ownedInstances(
                    container,
                    error ->
                        plugin
                            .getLogger()
                            .log(
                                java.util.logging.Level.WARNING,
                                "Previous instance remains isolated",
                                error)));
  }

  public boolean startupReady() {
    requireMain();
    return startupReady && !closing.get();
  }

  public Instance prepare(UUID match, RuntimeConfiguration.Arena arena) {
    requireMain();
    if (closing.get()) throw new IllegalStateException("World service closing");
    if (!startupReady) throw new IllegalStateException("Previous instance audit pending");
    if (instances.containsKey(match)) throw new IllegalArgumentException("Duplicate match world");
    Instance instance = new Instance(match, ++generation, arena, dataFolder,
        Objects.requireNonNull(mapTemplates.get(arena.profile.id)));
    instances.put(match, instance);
    names.put(instance.name, instance);
    io.execute(
        () -> {
          Path cloned = null;
          try {
            // The operator installs the companion map. Only per-match copies are owned here.
            instance.templates.validate(instance.templatePath);
            cloned = instance.templates.cloneWorld(instance.templatePath, container, match);
            LegacyMapAttributes.prepare(cloned);
            Path path = cloned;
            Set<ChunkPreloader.ChunkKey> disk = new TreeSet<>();
            ChunkDiskIndex index = new ChunkDiskIndex(path);
            for (ChunkPreloader.ChunkKey key :
                ChunkPreloader.required(instance.profile.spatial.gameplayBounds, 1))
              if (index.contains(key.x, key.z)) disk.add(key);
            if (closing.get()) {
              templates.deleteOwned(container, match);
              return;
            }
            post(() -> register(instance, path, disk));
          } catch (Exception e) {
            if (cloned != null)
              try {
                templates.deleteOwned(container, match);
              } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
              }
            post(() -> fail(instance, e));
          }
        });
    return instance;
  }

  private void register(Instance instance, Path path, Set<ChunkPreloader.ChunkKey> disk) {
    requireMain();
    if (closing.get() || instance.cancelled || instances.get(instance.matchId) != instance) {
      cleanupFiles(instance);
      return;
    }
    instance.path = path;
    instance.stage = Stage.LOADING;
    try {
      if (Bukkit.getWorld(instance.name) != null)
        throw new IllegalStateException("A world with this match name already exists");
      WorldCreator creator =
          new WorldCreator(instance.name)
              .environment(World.Environment.NORMAL)
              .generateStructures(false)
              .generator(new NoGeneration(ChunkPreloader.required(instance.profile.spatial.gameplayBounds, 1)));
      World world = Bukkit.createWorld(creator);
      if (world == null) throw new IllegalStateException("World registration returned null");
      instance.world = world;
      bindArchive(instance);
      world.setAutoSave(false);
      configure(world);
      instance.collision = new BukkitCollisionWorld(world);
      instance.preloader =
          new ChunkPreloader(
              instance.profile,
              new ChunkPreloader.Port() {
                public boolean diskExists(int x, int z) {
                  return disk.contains(new ChunkPreloader.ChunkKey(x, z));
                }

                public boolean loaded(int x, int z) {
                  return world.isChunkLoaded(x, z);
                }

                public boolean loadExisting(int x, int z) {
                  return world.loadChunk(x, z, false);
                }
              },
              serviceTick);
    } catch (RuntimeException e) {
      fail(instance, e);
    }
  }

  private void bindArchive(Instance instance) {
    requireMain();
    if (instance.archive != null) return;
    World world = Objects.requireNonNull(instance.world);
    instance.archive =
        new ArchiveModelPreparation(
            world.getUID(),
            instance.profile.archiveModels,
            ChunkPreloader.required(instance.profile.spatial.gameplayBounds, 1),
            new BukkitArchiveModels(
                world,
                () ->
                    instance.world == world
                        && instance.stage == Stage.LOADING
                        && !instance.cancelled
                        && !closing.get()
                        && instances.get(instance.matchId) == instance));
  }

  public boolean archiveSpawnAllowed(org.bukkit.entity.Entity entity) {
    requireMain();
    Instance instance = find(entity.getWorld());
    if (instance == null
        || instance.stage != Stage.LOADING
        || instance.archive == null
        || instance.archiveAuditing) return false;
    ArchiveModelPreparation.View view = BukkitArchiveModels.view(entity);
    return view != null && instance.archive.admit(view);
  }

  public boolean archiveDecoration(org.bukkit.entity.Entity entity) {
    requireMain();
    Instance instance = find(entity.getWorld());
    if (instance == null || instance.profile == null) return false;
    ArchiveModelContent.Model model = instance.profile.archiveModels.models.get(entity.getUniqueId());
    if (model == null || model.label) return false;
    return model.kind == ArchiveModelContent.Kind.ARMOR_STAND
            && entity instanceof org.bukkit.entity.ArmorStand
        || model.kind == ArchiveModelContent.Kind.PAINTING
            && entity instanceof org.bukkit.entity.Painting;
  }

  private void configure(World world) {
    world.setKeepSpawnInMemory(false);
    world.setTime(18000);
    world.setStorm(false);
    world.setThundering(false);
    world.setDifficulty(Difficulty.NORMAL);
    world.setGameRuleValue("doDaylightCycle", "false");
    world.setGameRuleValue("doMobSpawning", "false");
    world.setGameRuleValue("naturalRegeneration", "false");
    world.setGameRuleValue("doFireTick", "false");
    world.setGameRuleValue("mobGriefing", "false");
    world.setGameRuleValue("doMobLoot", "false");
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void init(WorldInitEvent event) {
    Instance instance = names.get(event.getWorld().getName());
    if (instance != null && instance.stage == Stage.LOADING) {
      instance.world = event.getWorld();
      bindArchive(instance);
      configure(event.getWorld());
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void chunkUnload(ChunkUnloadEvent event) {
    Instance i = find(event.getWorld());
    if (i != null
        && !i.unloading
        && (i.stage == Stage.READY || i.stage == Stage.LOADING)
        && i.required()
            .contains(
                new ChunkPreloader.ChunkKey(event.getChunk().getX(), event.getChunk().getZ())))
      event.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void worldUnload(WorldUnloadEvent event) {
    Instance i = find(event.getWorld());
    if (i != null && !i.unloading) event.setCancelled(true);
  }

  public void tick(long tick) {
    requireMain();
    if (tick <= lastTick) throw new IllegalArgumentException("Backwards world service clock");
    lastTick = tick;
    serviceTick = tick;
    main.drain(128);
    if (!startupReady && startupAudit != null && startupAudit.isDone()) {
      try {
        for (UUID id : startupAudit.get()) {
          Instance stale = new Instance(id, ++generation, null, dataFolder, templates);
          stale.recovered = stale.cancelled = true;
          stale.stage = Stage.ORPHAN_PENDING_DELETE;
          stale.path = container.resolve(stale.name);
          stale.world = Bukkit.getWorld(stale.name);
          instances.put(id, stale);
          names.put(stale.name, stale);
        }
        startupReady = true;
      } catch (InterruptedException error) {
        Thread.currentThread().interrupt();
        auditRetry = tick + 200;
      } catch (ExecutionException error) {
        plugin
            .getLogger()
            .log(
                java.util.logging.Level.WARNING,
                "Previous instance audit failed; room allocation remains paused",
                error.getCause());
        auditRetry = tick + 200;
      } finally {
        startupAudit = null;
      }
    }
    if (!startupReady && startupAudit == null && tick >= auditRetry && !closing.get())
      scanPreviousInstances();
    for (Instance stale : new ArrayList<>(instances.values())) {
      if (stale.recovered
          && stale.stage == Stage.ORPHAN_PENDING_DELETE
          && tick >= stale.retryCleanup) {
        stale.retryCleanup = tick + 200;
        dispose(stale.matchId);
      }
    }
    for (Instance i : new ArrayList<>(instances.values()))
      if (i.stage == Stage.LOADING && i.preloader != null) {
        ChunkPreloader.Status s = i.preloader.tick(tick);
        if (s == ChunkPreloader.Status.READY) {
          try {
            i.archiveAuditing = true;
            ArchiveModelPreparation.State prepared = i.archive.tick();
            if (prepared == ArchiveModelPreparation.State.READY) {
              // Audit the original archive first; only the owned instance loses decoration hitboxes.
              for (org.bukkit.entity.Entity entity : i.world.getEntities())
                if (entity instanceof org.bukkit.entity.ArmorStand && archiveDecoration(entity))
                  ((org.bukkit.entity.ArmorStand) entity).setMarker(true);
              // Historical display barriers occupy the prize ray. Clear them only in this
              // disposable instance so clients can click the item above either half of the box.
              for (SpatialDefinition.ChestSite site : i.profile.spatial.chestSites.values())
                for (LegacyBlockState chest : site.blocks)
                  for (int dy = 1; dy <= 2; dy++) {
                    org.bukkit.block.Block block = i.world.getBlockAt(
                        chest.position.x, chest.position.y + dy, chest.position.z);
                    if (block.getType() == Material.BARRIER) block.setType(Material.AIR, false);
                  }
              i.stage = Stage.READY;
            }
            else if (prepared == ArchiveModelPreparation.State.FAILED)
              fail(i, new IOException(i.archive.failure()));
          } catch (RuntimeException error) {
            fail(i, error);
          } finally {
            i.archiveAuditing = false;
          }
        } else if (s == ChunkPreloader.Status.FAILED) fail(i, new IOException(i.preloader.error()));
      }
  }

  public Instance find(World world) {
    if (world == null) return null;
    Instance i = names.get(world.getName());
    return i != null && i.world != null && i.world.getUID().equals(world.getUID()) ? i : null;
  }

  public Collection<Instance> instances() {
    return Collections.unmodifiableCollection(new ArrayList<>(instances.values()));
  }

  public <T> T allowSpawn(World world, Supplier<T> operation) {
    requireMain();
    if (find(world) == null) throw new IllegalArgumentException("Unmanaged spawn");
    spawning.merge(world.getUID(), 1, Integer::sum);
    try {
      return operation.get();
    } finally {
      int depth = spawning.get(world.getUID()) - 1;
      if (depth == 0) spawning.remove(world.getUID());
      else spawning.put(world.getUID(), depth);
    }
  }

  public boolean spawnAllowed(World world) {
    return spawning.getOrDefault(world.getUID(), 0) > 0;
  }

  public boolean mutating(World world) {
    Instance i = find(world);
    return i != null && i.collision != null && i.collision.mutating();
  }

  private void fail(Instance instance, Exception error) {
    requireMain();
    instance.failure = error.getClass().getSimpleName() + ": " + error.getMessage();
    instance.stage = Stage.FAILED;
    plugin
        .getLogger()
        .log(
            java.util.logging.Level.SEVERE,
            "World preparation failed for " + instance.matchId,
            error);
    if (instance.world == null) cleanupFiles(instance);
  }

  /**
   * Returns false while players or a failed unload still hold the world. Never deletes in-use data.
   */
  public boolean dispose(UUID match) {
    requireMain();
    Instance i = instances.get(match);
    if (i == null || i.stage == Stage.DISPOSED) return true;
    i.cancelled = true;
    if (i.world != null) {
      if (i.recovered && !reclaimable.test(i.world)) {
        i.stage = Stage.ORPHAN_PENDING_DELETE;
        return false;
      }
      if (!i.world.getPlayers().isEmpty()) {
        i.stage = Stage.ORPHAN_PENDING_DELETE;
        return false;
      }
      i.unloading = true;
      try {
        if (!Bukkit.unloadWorld(i.world, false)) {
          i.stage = Stage.ORPHAN_PENDING_DELETE;
          return false;
        }
        i.world = null;
      } finally {
        i.unloading = false;
      }
    }
    cleanupFiles(i);
    return i.stage == Stage.DISPOSED;
  }

  private void cleanupFiles(Instance instance) {
    if (io.isShutdown() || instance.stage == Stage.DISPOSING) return;
    instance.stage = Stage.DISPOSING;
    io.execute(
        () -> {
          try {
            templates.deleteOwned(container, instance.matchId);
            post(
                () -> {
                  instance.stage = Stage.DISPOSED;
                  instances.remove(instance.matchId, instance);
                  names.remove(instance.name, instance);
                });
          } catch (Exception e) {
            post(
                () -> {
                  instance.stage = Stage.ORPHAN_PENDING_DELETE;
                  instance.failure = e.getMessage();
                  plugin
                      .getLogger()
                      .log(
                          java.util.logging.Level.WARNING,
                          "Owned world cleanup failed " + instance.matchId,
                          e);
                });
          }
        });
  }

  private void post(Runnable action) {
    if (closing.get()) return;
    main.execute(action);
  }

  @Override
  public void close() {
    requireMain();
    if (closing.get()) return;
    for (Instance i : new ArrayList<>(instances.values())) dispose(i.matchId);
    closing.set(true);
    HandlerList.unregisterAll(this);
    HandlerList.unregisterAll(protection);
    io.shutdown();
    try {
      if (!io.awaitTermination(2, TimeUnit.SECONDS))
        plugin.getLogger().warning("World IO is still finishing; ownership manifests retained");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    main.drain(128);
    main.close();
  }

  private static void requireMain() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("World lifecycle off main thread");
  }

  private static final class NoGeneration extends ChunkGenerator {
    private final Set<ChunkPreloader.ChunkKey> mapChunks;

    NoGeneration(Set<ChunkPreloader.ChunkKey> mapChunks) {
      this.mapChunks = mapChunks;
    }

    private void requireOutsideMap(int x, int z) {
      if (mapChunks.contains(new ChunkPreloader.ChunkKey(x, z)))
        throw new IllegalStateException("Missing owned map chunk " + x + "," + z);
    }

    @Override
    public byte[][] generateBlockSections(
        World world, Random random, int x, int z, BiomeGrid biome) {
      requireOutsideMap(x, z);
      return new byte[16][];
    }

    @Override
    public byte[] generate(World world, Random random, int x, int z) {
      requireOutsideMap(x, z);
      return new byte[32768];
    }

    @Override
    public boolean canSpawn(World world, int x, int z) {
      return false;
    }
  }
}

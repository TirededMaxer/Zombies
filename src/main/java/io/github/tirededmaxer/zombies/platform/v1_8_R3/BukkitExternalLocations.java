package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.persistence.PlayerSnapshot;
import io.github.tirededmaxer.zombies.world.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;
import org.bukkit.*;

/**
 * External safe returns. Disk checks are async; only two existing chunks may be loaded per tick.
 */
public final class BukkitExternalLocations
    implements BukkitPlayerSnapshots.Locations, AutoCloseable {
  private static final class Request {
    final World world;
    final String key;
    final List<ChunkPreloader.ChunkKey> chunks;
    long usedAt;
    final long createdAt;
    Map<ChunkPreloader.ChunkKey, Boolean> exists;
    int next;
    String error;

    Request(World world, String key, List<ChunkPreloader.ChunkKey> chunks, long tick) {
      this.world = world;
      this.key = key;
      this.chunks = chunks;
      usedAt = tick;
      createdAt = tick;
    }
  }

  private final Predicate<UUID> ownedWorld;
  private final Supplier<RuntimeConfiguration.Lobby> lobby;
  private final Executor io, main;
  private final Map<String, Request> requests = new LinkedHashMap<>();
  private final Map<UUID, BukkitCollisionWorld> collisions = new HashMap<>();
  private long serviceTick, lastTick = -1;
  private boolean closed;

  public BukkitExternalLocations(
      Predicate<UUID> ownedWorld,
      Supplier<RuntimeConfiguration.Lobby> lobby,
      Executor io,
      Executor main) {
    this.ownedWorld = Objects.requireNonNull(ownedWorld);
    this.lobby = Objects.requireNonNull(lobby);
    this.io = Objects.requireNonNull(io);
    this.main = Objects.requireNonNull(main);
  }

  private static void primary() {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("External location lookup off main thread");
  }

  @Override
  public Location resolve(PlayerSnapshot.Pose preferred) throws IOException {
    primary();
    if (closed) throw new IOException("External locations closed");
    Location result =
        search(Bukkit.getWorld(preferred.worldId), preferred.feet, preferred.yaw, preferred.pitch);
    if (result != null) return result;
    RuntimeConfiguration.Lobby fallback = lobby.get();
    if (fallback != null) {
      result =
          search(Bukkit.getWorld(fallback.world), fallback.feet, preferred.yaw, preferred.pitch);
      if (result != null) return result;
    }
    throw new IOException(
        "NO_SAFE_POSITION: waiting for existing chunks or a valid external lobby");
  }

  private Location search(World world, Vec3 preferred, float yaw, float pitch) {
    if (world == null || ownedWorld.test(world.getUID())) return null;
    if (Math.abs(preferred.x) > 29999983
        || Math.abs(preferred.z) > 29999983
        || preferred.y < -3
        || preferred.y > 258) return null;
    BukkitCollisionWorld collision = collisions.get(world.getUID());
    if (collision == null || collision.bukkitWorld() != world) {
      collision = new BukkitCollisionWorld(world);
      collisions.put(world.getUID(), collision);
    }
    WorldBorder border = world.getWorldBorder();
    Location center = border.getCenter();
    double half = border.getSize() / 2;
    ExternalSafePositionQuery query =
        new ExternalSafePositionQuery(
            collision,
            p ->
                p.x - .3 >= center.getX() - half
                    && p.x + .3 <= center.getX() + half
                    && p.z - .3 >= center.getZ() - half
                    && p.z + .3 <= center.getZ() + half);
    Optional<Vec3> safe = query.find(preferred);
    if (safe.isPresent()) {
      Vec3 p = safe.get();
      return new Location(world, p.x, p.y, p.z, yaw, pitch);
    }
    queue(world, preferred);
    return null;
  }

  private void queue(World world, Vec3 preferred) {
    int x = (int) Math.floor(preferred.x), z = (int) Math.floor(preferred.z);
    String key = world.getUID() + ":" + x + ":" + z;
    Request old = requests.get(key);
    if (old != null) {
      old.usedAt = serviceTick;
      if (old.exists == null || serviceTick - old.createdAt < 200) return;
      requests.remove(key); // Refresh missing/error metadata so administrator repairs can recover.
    }
    List<ChunkPreloader.ChunkKey> chunks = new ArrayList<>();
    // Radius3 plus body width and native adjacent-cell shape dependencies.
    for (int cx = Math.floorDiv(x - 5, 16); cx <= Math.floorDiv(x + 5, 16); cx++)
      for (int cz = Math.floorDiv(z - 5, 16); cz <= Math.floorDiv(z + 5, 16); cz++)
        chunks.add(new ChunkPreloader.ChunkKey(cx, cz));
    Request request = new Request(world, key, chunks, serviceTick);
    requests.put(key, request);
    Path folder = world.getWorldFolder().toPath();
    Set<ChunkPreloader.ChunkKey> loaded = new HashSet<>();
    for (ChunkPreloader.ChunkKey chunk : chunks)
      if (world.isChunkLoaded(chunk.x, chunk.z)) loaded.add(chunk);
    try {
      io.execute(
          () -> {
            Map<ChunkPreloader.ChunkKey, Boolean> present = new LinkedHashMap<>();
            String error = null;
            try {
              ChunkDiskIndex disk = new ChunkDiskIndex(folder);
              for (ChunkPreloader.ChunkKey chunk : chunks)
                present.put(chunk, loaded.contains(chunk) || disk.contains(chunk.x, chunk.z));
            } catch (Exception e) {
              error = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            final String failure = error;
            main.execute(
                () -> {
                  primary();
                  if (closed || requests.get(key) != request) return;
                  request.exists = present;
                  request.error = failure;
                });
          });
    } catch (RuntimeException failure) {
      request.exists = Collections.emptyMap();
      request.error = failure.getClass().getSimpleName();
    }
  }

  public void tick(long tick) {
    primary();
    if (closed) return;
    if (tick <= lastTick)
      throw new IllegalArgumentException("External location tick must increase");
    lastTick = tick;
    serviceTick = tick;
    int budget = 2;
    Iterator<Request> iterator = requests.values().iterator();
    while (iterator.hasNext()) {
      Request r = iterator.next();
      if (serviceTick - r.usedAt > 1200
          || Bukkit.getWorld(r.world.getUID()) != r.world
          || ownedWorld.test(r.world.getUID())) {
        iterator.remove();
        continue;
      }
      if (r.exists == null || r.error != null) continue;
      while (r.next < r.chunks.size()) {
        ChunkPreloader.ChunkKey chunk = r.chunks.get(r.next);
        if (r.world.isChunkLoaded(chunk.x, chunk.z) || !Boolean.TRUE.equals(r.exists.get(chunk))) {
          r.next++;
          continue;
        }
        if (budget == 0) break;
        budget--;
        r.next++;
        try {
          if (!r.world.loadChunk(chunk.x, chunk.z, false)
              || !r.world.isChunkLoaded(chunk.x, chunk.z)) r.error = "Existing chunk load rejected";
        } catch (RuntimeException error) {
          r.error = "Existing chunk load failed: " + error.getClass().getSimpleName();
        }
        if (r.error != null) break;
      }
    }
    collisions.entrySet().removeIf(e -> Bukkit.getWorld(e.getKey()) != e.getValue().bukkitWorld());
  }

  @Override
  public void close() {
    primary();
    closed = true;
    requests.clear();
    collisions.clear();
  }
}

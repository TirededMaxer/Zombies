package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import java.util.*;

/** Tick-budgeted preload; only false-generation loads through the platform port. */
public final class ChunkPreloader {
  public interface Port {
    boolean diskExists(int x, int z);

    boolean loaded(int x, int z);

    boolean loadExisting(int x, int z);
  }

  public static final class ChunkKey implements Comparable<ChunkKey> {
    public final int x, z;

    public ChunkKey(int x, int z) {
      this.x = x;
      this.z = z;
    }

    @Override
    public int compareTo(ChunkKey k) {
      int c = Integer.compare(x, k.x);
      return c == 0 ? Integer.compare(z, k.z) : c;
    }

    @Override
    public boolean equals(Object o) {
      return o instanceof ChunkKey && x == ((ChunkKey) o).x && z == ((ChunkKey) o).z;
    }

    @Override
    public int hashCode() {
      return Objects.hash(x, z);
    }
  }

  public enum Status {
    LOADING,
    READY,
    FAILED
  }

  private final SortedSet<ChunkKey> required;
  private final Port port;
  private final int budget, timeout;
  private final long started;
  private Status status = Status.LOADING;
  private String error;
  private long lastTick = -1;

  public ChunkPreloader(ProfileSnapshot p, Port port, long started) {
    this.port = port;
    this.started = started;
    com.google.gson.JsonObject choices =
        p.document("wave-design").getAsJsonObject("scheduler_choices");
    budget = choices.get("load_budget_chunks_per_tick").getAsInt();
    timeout = choices.get("preload_timeout_ticks").getAsInt();
    required = required(p.spatial.gameplayBounds, 1);
  }

  public static SortedSet<ChunkKey> required(Bounds bounds, int margin) {
    Checks.require(margin >= 0, "negative margin");
    TreeSet<ChunkKey> keys = new TreeSet<>();
    for (int x = Math.floorDiv((int) Math.floor(bounds.min.x), 16) - margin;
        x <= Math.floorDiv((int) Math.floor(bounds.max.x), 16) + margin;
        x++)
      for (int z = Math.floorDiv((int) Math.floor(bounds.min.z), 16) - margin;
          z <= Math.floorDiv((int) Math.floor(bounds.max.z), 16) + margin;
          z++) keys.add(new ChunkKey(x, z));
    return Collections.unmodifiableSortedSet(keys);
  }

  public Status tick(long serviceTick) {
    if (status != Status.LOADING) return status;
    Checks.require(serviceTick > lastTick && serviceTick >= started, "invalid preload clock");
    lastTick = serviceTick;
    int calls = 0;
    boolean all = true;
    for (ChunkKey key : required) {
      if (!port.diskExists(key.x, key.z)) {
        status = Status.FAILED;
        error = "missing disk chunk " + key.x + "," + key.z;
        return status;
      }
      if (!port.loaded(key.x, key.z)) {
        if (calls < budget) {
          calls++;
          try {
            port.loadExisting(key.x, key.z);
          } catch (RuntimeException e) {
            status = Status.FAILED;
            error =
                "chunk load failed " + key.x + "," + key.z + ": " + e.getClass().getSimpleName();
            return status;
          }
        }
        if (!port.loaded(key.x, key.z)) all = false;
      }
    }
    if (all) status = Status.READY;
    else if (serviceTick - started >= timeout) {
      status = Status.FAILED;
      error = "preload timeout";
    }
    return status;
  }

  public SortedSet<ChunkKey> required() {
    return required;
  }

  public Status status() {
    return status;
  }

  public String error() {
    return error;
  }
}

package io.github.tirededmaxer.zombies.player;

import java.util.*;

/** Main-thread asset lock. Internal restoration permission is scoped to one UUID and call stack. */
public final class PlayerAssetGate {
  private final Thread owner = Thread.currentThread();
  private final Set<UUID> locked = new HashSet<>();
  private final Map<UUID, Integer> mutations = new HashMap<>();

  public interface Mutation<T> {
    T run() throws Exception;
  }

  private void primary() {
    if (Thread.currentThread() != owner)
      throw new IllegalStateException("Asset gate off owner thread");
  }

  public void protect(UUID player, boolean value) {
    primary();
    Objects.requireNonNull(player);
    if (!value && mutations.containsKey(player))
      throw new IllegalStateException("Cannot release inside original application");
    if (value) locked.add(player);
    else locked.remove(player);
  }

  public boolean protectedPlayer(UUID player) {
    primary();
    return locked.contains(player);
  }

  public boolean blocked(UUID player) {
    primary();
    return locked.contains(player) && !mutations.containsKey(player);
  }

  public Set<UUID> players() {
    primary();
    return Collections.unmodifiableSet(new HashSet<>(locked));
  }

  public <T> T mutate(UUID player, Mutation<T> operation) throws Exception {
    primary();
    if (!locked.contains(player))
      throw new IllegalStateException("Restoration requires asset lock");
    mutations.put(player, mutations.getOrDefault(player, 0) + 1);
    try {
      return operation.run();
    } finally {
      int depth = mutations.get(player) - 1;
      if (depth == 0) mutations.remove(player);
      else mutations.put(player, depth);
    }
  }
}

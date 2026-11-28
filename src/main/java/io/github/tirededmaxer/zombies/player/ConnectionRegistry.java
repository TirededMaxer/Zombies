package io.github.tirededmaxer.zombies.player;

import java.util.*;

/** UUID plus connection generation/handle identity. A delayed old Quit cannot detach a new Join. */
public final class ConnectionRegistry<H> {
  public static final class Connection<H> {
    public final UUID player;
    public final long generation;
    public final H handle;

    private Connection(UUID player, long generation, H handle) {
      this.player = player;
      this.generation = generation;
      this.handle = handle;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Map<UUID, Connection<H>> online = new LinkedHashMap<>();
  private long sequence;

  private void primary() {
    if (Thread.currentThread() != owner)
      throw new IllegalStateException("Connection registry off owner thread");
  }

  public Connection<H> attach(UUID id, H handle) {
    primary();
    Objects.requireNonNull(id);
    Objects.requireNonNull(handle);
    Connection<H> old = online.get(id);
    if (old != null && old.handle == handle) return old;
    Connection<H> current = new Connection<>(id, Math.addExact(sequence, 1), handle);
    sequence = current.generation;
    online.put(id, current);
    return current;
  }

  public boolean detach(UUID id, H expected) {
    primary();
    Connection<H> current = online.get(id);
    if (current == null || current.handle != expected) return false;
    online.remove(id);
    return true;
  }

  public Optional<Connection<H>> get(UUID id) {
    primary();
    return Optional.ofNullable(online.get(id));
  }

  public boolean matches(UUID id, long generation) {
    primary();
    Connection<H> c = online.get(id);
    return c != null && c.generation == generation;
  }

  public List<Connection<H>> all() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(online.values()));
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;

/** One authority for plugin-owned concealment; world leases share a viewer connection. */
public final class PlayerVisibilityLeases {
  public interface Port {
    boolean current(LegacyPacketSender.Frame viewer);

    /** Null means no live subject. Identity must change on reconnect, not on world transfer. */
    Object subject(LegacyPacketSender.Frame viewer, UUID actor);

    boolean visible(LegacyPacketSender.Frame viewer, UUID actor, Object subject);

    boolean hide(
        LegacyPacketSender.Frame viewer, UUID actor, Object subject, boolean originallyVisible);

    boolean show(LegacyPacketSender.Frame viewer, UUID actor, Object subject);

    /** The legacy API has no plugin ownership: shared vanish integrations must veto reveals. */
    boolean externallyProtected(LegacyPacketSender.Frame viewer, UUID actor);

    default boolean settle(LegacyPacketSender.Frame viewer, UUID actor) {
      return true;
    }

    default void released(LegacyPacketSender.Frame viewer, UUID actor) {}
  }

  private static final class Viewer {
    final UUID id;
    final long connection;

    Viewer(LegacyPacketSender.Frame frame) {
      id = frame.viewer;
      connection = frame.connection;
    }

    @Override
    public boolean equals(Object value) {
      return value instanceof Viewer
          && id.equals(((Viewer) value).id)
          && connection == ((Viewer) value).connection;
    }

    @Override
    public int hashCode() {
      return Objects.hash(id, connection);
    }
  }

  private static final class Relation {
    final Set<Object> owners = Collections.newSetFromMap(new IdentityHashMap<>());
    Object subject;
    boolean originallyVisible, captured;
    Object releasing;
  }

  private final Thread owner = Thread.currentThread();
  private final Port port;
  private final Map<Viewer, Map<UUID, Relation>> viewers = new HashMap<>();
  private boolean busy;

  public PlayerVisibilityLeases(Port port) {
    this.port = Objects.requireNonNull(port);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Visibility thread/reentrancy");
  }

  private void lease(LegacyPacketSender.Frame current, Object leaseOwner) {
    Objects.requireNonNull(current);
    Objects.requireNonNull(leaseOwner);
    if (leaseOwner instanceof ClientChunkTracker.Ticket) {
      LegacyPacketSender.Frame source = ((ClientChunkTracker.Ticket) leaseOwner).frame;
      Checks.require(
          source.viewer.equals(current.viewer) && source.connection == current.connection,
          "Foreign visibility lease connection");
    }
  }

  public boolean acquire(LegacyPacketSender.Frame current, Object leaseOwner, UUID actor) {
    primary();
    lease(current, leaseOwner);
    Objects.requireNonNull(actor);
    if (!port.current(current)) return false;
    busy = true;
    try {
      Map<UUID, Relation> actors =
          viewers.computeIfAbsent(new Viewer(current), k -> new HashMap<>());
      Relation relation = actors.computeIfAbsent(actor, k -> new Relation());
      relation.owners.add(
          leaseOwner); // A failed/throwing hide may have changed state; retain ownership.
      relation.releasing = null;
      return hide(current, actor, relation);
    } finally {
      busy = false;
    }
  }

  private boolean hide(LegacyPacketSender.Frame current, UUID actor, Relation relation) {
    Object subject = port.subject(current, actor);
    if (subject == null) {
      if (!port.settle(current, actor)) return false;
      if (relation.captured
          && relation.originallyVisible
          && !port.externallyProtected(current, actor)
          && !port.show(current, actor, relation.subject)) return false;
      port.released(current, actor);
      relation.subject = null;
      relation.captured = false;
      return true;
    }
    if (!relation.captured || relation.subject != subject) {
      boolean visible = port.visible(current, actor, subject);
      relation.subject = subject;
      relation.originallyVisible = visible;
      relation.captured = true;
    } else if (port.visible(current, actor, subject)) {
      relation.originallyVisible = true;
    }
    return port.hide(current, actor, subject, relation.originallyVisible);
  }

  /** Release exactly this owner, never another world's or the life state's owner. */
  public boolean release(LegacyPacketSender.Frame current, Object leaseOwner, UUID actor) {
    primary();
    lease(current, leaseOwner);
    Objects.requireNonNull(actor);
    if (!port.current(current)) return false;
    busy = true;
    try {
      Viewer key = new Viewer(current);
      Map<UUID, Relation> actors = viewers.get(key);
      Relation relation = actors == null ? null : actors.get(actor);
      if (relation == null) return true;
      if (!relation.owners.remove(leaseOwner) && relation.releasing != leaseOwner) return true;
      if (!relation.owners.isEmpty()) return hide(current, actor, relation);
      relation.releasing = leaseOwner;
      if (!port.settle(current, actor)) return false;
      // Target reconnect/disconnect invalidates the captured target, not the new session's policy.
      if (relation.captured
          && relation.originallyVisible
          && !port.externallyProtected(current, actor)) {
        if (!port.show(current, actor, relation.subject)) return false;
      }
      port.released(current, actor);
      actors.remove(actor);
      if (actors.isEmpty()) viewers.remove(key);
      return true;
    } finally {
      busy = false;
    }
  }

  /** Actual viewer disconnect only. No hide/show or network sends into a replacement connection. */
  public void disconnected(UUID viewer, long connection) {
    primary();
    Objects.requireNonNull(viewer);
    viewers.keySet().removeIf(key -> key.id.equals(viewer) && key.connection == connection);
  }

  public boolean releaseOwner(LegacyPacketSender.Frame current, Object leaseOwner) {
    primary();
    lease(current, leaseOwner);
    Map<UUID, Relation> actors = viewers.get(new Viewer(current));
    if (actors == null) return true;
    boolean done = true;
    // Include an empty owner set left by a previously failed final show.
    for (Map.Entry<UUID, Relation> entry : new ArrayList<>(actors.entrySet()))
      if ((entry.getValue().owners.contains(leaseOwner) || entry.getValue().releasing == leaseOwner)
          && !release(current, leaseOwner, entry.getKey())) done = false;
    return done;
  }

  public Set<UUID> ownedHidden(LegacyPacketSender.Frame current) {
    primary();
    Map<UUID, Relation> actors = viewers.get(new Viewer(current));
    return actors == null
        ? Collections.emptySet()
        : Collections.unmodifiableSet(new HashSet<>(actors.keySet()));
  }

  public int relations() {
    primary();
    int total = 0;
    for (Map<UUID, Relation> actors : viewers.values()) total += actors.size();
    return total;
  }
}

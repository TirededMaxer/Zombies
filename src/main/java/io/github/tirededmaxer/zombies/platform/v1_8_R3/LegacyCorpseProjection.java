package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** One frozen corpse's acknowledged packet/resource lifecycle, owned by a viewer resource table. */
public final class LegacyCorpseProjection {
  public enum Delivery {
    PENDING,
    DELIVERED,
    DISCARDED
  }

  public interface Host {
    boolean current();

    boolean send(Packet<?> packet);

    boolean hide(UUID player);

    boolean reveal(UUID player);

    void cancelTasks();

    void releaseName(String name);
  }

  public interface DeferredHost {
    Delivery oldDelivery(ClientChunkTracker.Ticket source, Packet<?> offered);

    boolean send(ClientChunkTracker.Ticket target, Packet<?> packet);

    boolean reveal(ClientChunkTracker.Ticket target, UUID player);
  }

  private enum Kind {
    TEAM,
    ADD,
    SPAWN,
    OTHER,
    RESLEEP_BED,
    RESLEEP_TELEPORT,
    TAB_REMOVE,
    DESTROY,
    TEAM_REMOVE
  }

  private final Thread owner = Thread.currentThread();
  private final ClientChunkTracker.Ticket ticket;
  private final Host host;
  private final VirtualBlockOverlay beds;
  private final LegacyCorpseView view;
  private final VirtualBedLayout layout;
  private final int id;
  private final String team, member;
  private final List<Packet<?>> birth;
  private Packet<?> offered;
  private Kind offeredKind;
  private Packet<?> deferredOffered;
  private Kind deferredKind;
  private ClientChunkTracker.Ticket deferredTarget;
  private int stage;
  private long lastTick, tabDeadline = -1;
  private String sleptRevision;
  private String resleepRevision;
  private int resleepStage;
  private boolean teamAdded, tabAdded, spawned, hidden, leased, retiring, tasksCancelled;
  private boolean closed, detached, busy;

  public LegacyCorpseProjection(
      ClientChunkTracker.Ticket ticket,
      Host host,
      VirtualBlockOverlay beds,
      LegacyCorpseView view,
      VirtualBedLayout layout,
      int id,
      String reservedTeam) {
    this.ticket = Objects.requireNonNull(ticket);
    this.host = Objects.requireNonNull(host);
    this.beds = Objects.requireNonNull(beds);
    this.view = Objects.requireNonNull(view);
    this.layout = Objects.requireNonNull(layout);
    this.id = id;
    team = Objects.requireNonNull(reservedTeam);
    Checks.require(id >= 0 && beds.scope() == ticket, "Invalid corpse scope");
    member = view.profile(ticket).getName();
    List<Packet<?>> plan = new ArrayList<>();
    plan.add(
        LegacyPacketFactory.team(
            team,
            0,
            team,
            "",
            "",
            ScoreboardTeamBase.EnumNameTagVisibility.NEVER,
            -1,
            0,
            Collections.singletonList(member)));
    plan.add(
        LegacyPacketFactory.playerInfo(
            PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
            Collections.singletonList(view.info(ticket))));
    // Bed references are acquired between ADD_PLAYER and the first spawn.
    plan.add(
        LegacyPacketFactory.player(
            id, view.fakeUuid(ticket), view.body, view.yaw, view.pitch, 0, view.metadata()));
    plan.add(LegacyPacketFactory.metadata(id, view.metadata()));
    for (int slot = 0; slot < 5; slot++)
      plan.add(LegacyPacketFactory.equipment(id, slot, view.equipment(slot)));
    plan.add(LegacyPacketFactory.bed(id, layout.head));
    plan.add(LegacyPacketFactory.teleport(id, view.body, view.yaw, view.pitch, false));
    birth = Collections.unmodifiableList(plan);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Corpse thread/reentrancy");
  }

  private void tick(long tick) {
    Checks.require(tick >= lastTick, "Old service tick");
    lastTick = tick;
  }

  private Packet<?> removeTab() {
    return LegacyPacketFactory.playerInfo(
        PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER,
        Collections.singletonList(view.info(ticket)));
  }

  private void acknowledge(Kind kind) {
    if (kind == Kind.TEAM) teamAdded = true;
    if (kind == Kind.ADD) {
      tabDeadline = Math.addExact(lastTick, 20);
      tabAdded = true;
    }
    if (kind == Kind.SPAWN) spawned = true;
    if (kind == Kind.TAB_REMOVE) tabAdded = false;
    if (kind == Kind.DESTROY) spawned = false;
    if (kind == Kind.TEAM_REMOVE) teamAdded = false;
    if (kind == Kind.RESLEEP_BED) resleepStage = 1;
    if (kind == Kind.RESLEEP_TELEPORT) {
      sleptRevision = resleepRevision;
      resleepRevision = null;
      resleepStage = 0;
    }
  }

  private boolean packet(Packet<?> packet, Kind kind) {
    if (offered == null) {
      if (kind == Kind.ADD) Math.addExact(lastTick, 20); // Validate before offering any ADD.
      offered = packet;
      offeredKind = kind;
    }
    Checks.require(offeredKind == kind, "Pending corpse phase changed");
    return settle();
  }

  private boolean settle() {
    if (!host.send(offered)) return false;
    acknowledge(offeredKind);
    offered = null;
    offeredKind = null;
    return true;
  }

  public boolean show(long serviceTick) {
    primary();
    tick(serviceTick);
    if (closed || detached || retiring || !host.current()) return false;
    busy = true;
    try {
      hidden = true;
      if (!host.hide(view.player)) return false;
      while (stage < birth.size()) {
        if (stage == 2) {
          leased = true; // acquire may create references before its output is fully acknowledged.
          if (!beds.acquire(id, layout.blocks) || !beds.ready(id)) return false;
        }
        Kind kind =
            stage == 0 ? Kind.TEAM : stage == 1 ? Kind.ADD : stage == 2 ? Kind.SPAWN : Kind.OTHER;
        if (!packet(birth.get(stage), kind)) return false;
        stage++;
      }
      if (sleptRevision == null) sleptRevision = beds.terrainRevision(id);
      // A pending Tab removal must settle before selecting a new terrain replay phase.
      if (offered != null && !settle()) return false;
      if (!beds.acquire(id, layout.blocks) || !beds.ready(id)) return false;
      String current = beds.terrainRevision(id);
      if (resleepStage != 0 || !Objects.equals(current, sleptRevision)) {
        if (resleepStage == 0) {
          resleepRevision = current;
          if (!packet(LegacyPacketFactory.bed(id, layout.head), Kind.RESLEEP_BED)) return false;
        }
        if (!packet(
            LegacyPacketFactory.teleport(id, view.body, view.yaw, view.pitch, false),
            Kind.RESLEEP_TELEPORT)) return false;
      }
      if (tabAdded && serviceTick >= tabDeadline) return packet(removeTab(), Kind.TAB_REMOVE);
      return true;
    } finally {
      busy = false;
    }
  }

  public boolean close(long serviceTick) {
    primary();
    tick(serviceTick);
    if (closed) return !detached;
    retiring = true;
    busy = true;
    try {
      if (!tasksCancelled) {
        host.cancelTasks();
        tasksCancelled = true;
      }
      if (!host.current()) return false;
      // Settle only the offered stage; never finish unoffered body/equipment after revival.
      if (offered != null) {
        if (!settle()) return false;
      }
      if (spawned && !packet(LegacyPacketFactory.destroy(id), Kind.DESTROY)) return false;
      if (tabAdded && !packet(removeTab(), Kind.TAB_REMOVE)) return false;
      if (leased && !beds.release(id)) return false;
      leased = false;
      if (teamAdded
          && !packet(
              LegacyPacketFactory.team(team, 1, null, null, null, null, 0, 0, null),
              Kind.TEAM_REMOVE)) return false;
      if (hidden && !host.reveal(view.player)) return false;
      hidden = false;
      host.releaseName(team);
      closed = true;
      return true;
    } finally {
      busy = false;
    }
  }

  /** Bodies/beds die with the old world, but Tab and teams survive Respawn. */
  public void abandon(boolean disconnect) {
    primary();
    busy = true;
    try {
      if (!tasksCancelled) {
        host.cancelTasks();
        tasksCancelled = true;
      }
    } finally {
      spawned = false;
      leased = false;
      closed = true;
      retiring = true;
      try {
        if (disconnect) {
          offered = deferredOffered = null;
          teamAdded = tabAdded = hidden = false;
          host.releaseName(team);
          detached = false;
        } else detached = true;
      } finally {
        busy = false;
      }
    }
  }

  public boolean finishDetached(ClientChunkTracker.Ticket target, DeferredHost targetHost) {
    primary();
    if (!detached) return true;
    Checks.require(
        target.frame.viewer.equals(ticket.frame.viewer)
            && target.frame.connection == ticket.frame.connection,
        "Foreign corpse cleanup connection");
    busy = true;
    try {
      if (offered != null) {
        Delivery delivery = Objects.requireNonNull(targetHost.oldDelivery(ticket, offered));
        if (delivery == Delivery.PENDING) return false;
        if (delivery == Delivery.DELIVERED) acknowledge(offeredKind);
        offered = null;
        offeredKind = null;
        spawned = false; // Receipt may acknowledge old spawn; it died with the old world.
      }
      if (deferredOffered != null && deferredTarget != target) {
        Delivery delivery =
            Objects.requireNonNull(targetHost.oldDelivery(deferredTarget, deferredOffered));
        if (delivery == Delivery.PENDING) return false;
        if (delivery == Delivery.DELIVERED) acknowledge(deferredKind);
        deferredOffered = null;
        deferredKind = null;
        deferredTarget = null;
      }
      // No old entity/bed packets cross worlds. Only this fake UUID and private team are removed.
      if (tabAdded) {
        if (!deferred(target, targetHost, removeTab(), Kind.TAB_REMOVE)) return false;
      }
      if (teamAdded) {
        if (!deferred(
            target,
            targetHost,
            LegacyPacketFactory.team(team, 1, null, null, null, null, 0, 0, null),
            Kind.TEAM_REMOVE)) return false;
      }
      if (hidden && !targetHost.reveal(target, view.player)) return false;
      hidden = false;
      host.releaseName(team);
      detached = false;
      return true;
    } finally {
      busy = false;
    }
  }

  private boolean deferred(
      ClientChunkTracker.Ticket target, DeferredHost targetHost, Packet<?> packet, Kind kind) {
    if (deferredOffered == null) {
      deferredOffered = packet;
      deferredKind = kind;
      deferredTarget = target;
    }
    Checks.require(
        deferredKind == kind && deferredTarget == target, "Deferred corpse phase changed");
    if (!targetHost.send(target, deferredOffered)) return false;
    acknowledge(deferredKind);
    deferredOffered = null;
    deferredKind = null;
    deferredTarget = null;
    return true;
  }

  public boolean ready() {
    primary();
    return !retiring
        && !closed
        && host.current()
        && stage == birth.size()
        && offered == null
        && beds.ready(id)
        && Objects.equals(sleptRevision, beds.terrainRevision(id));
  }

  public boolean released() {
    primary();
    return closed && !detached;
  }

  public int entityId() {
    return id;
  }

  public boolean retiring() {
    primary();
    return retiring;
  }

  public LegacyCorpseView capture() {
    return view;
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.ArenaEventLoop;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** One arena's authoritative frozen bodies. Capture before applying ghost inventory/visibility. */
public final class LegacyCorpseScene {
  public interface Capture {
    LegacyCorpseView down(PlayerSession player);
  }

  public final UUID match, world;
  private final Thread owner = Thread.currentThread();
  private final LifeStateMachine life;
  private final Capture capture;
  private final Object lifeOwner = new Object();
  private final Map<UUID, LegacyCorpseView> bodies = new LinkedHashMap<>(),
      quitting = new HashMap<>();
  private final Map<UUID, Long> retired = new HashMap<>();
  private int round = -1;
  private boolean busy;

  public LegacyCorpseScene(UUID match, UUID world, LifeStateMachine life, Capture capture) {
    this.match = Objects.requireNonNull(match);
    this.world = Objects.requireNonNull(world);
    this.life = Objects.requireNonNull(life);
    this.capture = Objects.requireNonNull(capture);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Corpse scene thread/reentrancy");
  }

  private void retire(LegacyCorpseView view) {
    retired.merge(view.player, view.downGeneration, Math::max);
  }

  private static void identity(PlayerSession player, LegacyCorpseView view, boolean aliveQuit) {
    long expected =
        aliveQuit ? Math.addExact(player.deathGeneration(), 1) : player.deathGeneration();
    Vec3 feet = aliveQuit ? player.feet() : player.downAnchor();
    Checks.require(
        view.player.equals(player.id)
            && view.downGeneration == expected
            && view.feet.equals(feet)
            && Double.compare(view.yaw, aliveQuit ? player.yaw() : player.downYaw()) == 0
            && Double.compare(view.pitch, aliveQuit ? player.pitch() : player.downPitch()) == 0,
        "Corpse appearance differs from authoritative death pose");
  }

  /**
   * PlayerQuitEvent must call before its native handle disappears; safety input commits death next.
   */
  public void prepareQuit(PlayerSession player, LegacyCorpseView appearance) {
    primary();
    Checks.require(life.player(player.id) == player, "Foreign corpse roster");
    if (bodies.containsKey(player.id) && player.life() != PlayerSession.LifeState.ALIVE) return;
    identity(player, appearance, player.life() == PlayerSession.LifeState.ALIVE);
    LegacyCorpseView previous = quitting.get(player.id);
    if (previous != null && previous.downGeneration == appearance.downGeneration)
      Checks.require(previous.sameCapture(appearance), "Quit appearance reused");
    quitting.put(player.id, appearance);
  }

  /** P10 current view: same round retains DEAD/offline bodies, boundary prevents recapture. */
  public void update(int round, boolean keepBodies) {
    primary();
    Checks.require(round >= 0, "Invalid corpse scene round");
    busy = true;
    try {
      if (!keepBodies || this.round >= 0 && round != this.round) {
        for (LegacyCorpseView view : bodies.values()) retire(view);
        for (LegacyCorpseView view : quitting.values()) retire(view);
        bodies.clear();
        quitting.clear();
        for (PlayerSession player : life.players())
          if ((!keepBodies && player.life() != PlayerSession.LifeState.ALIVE)
              || player.life() == PlayerSession.LifeState.DEAD)
            retired.merge(player.id, player.deathGeneration(), Math::max);
      }
      this.round = round;
      if (!keepBodies) return;
      Set<UUID> present = new HashSet<>();
      for (PlayerSession player : life.players()) {
        present.add(player.id);
        if (player.life() == PlayerSession.LifeState.ALIVE) {
          LegacyCorpseView old = bodies.remove(player.id);
          if (old != null) retire(old);
          quitting.remove(player.id);
          continue;
        }
        LegacyCorpseView current = bodies.get(player.id);
        if (current != null && current.downGeneration != player.deathGeneration()) {
          retire(current);
          bodies.remove(player.id);
          current = null;
        }
        if (current != null) {
          identity(player, current, false);
          continue; // Never sample later spectator equipment, skin or camera rotation.
        }
        if (player.deathGeneration() <= retired.getOrDefault(player.id, -1L)) continue;
        LegacyCorpseView view = quitting.remove(player.id);
        if (view == null && player.life() == PlayerSession.LifeState.DOWNED)
          view = capture.down(player);
        // DEAD cannot be sampled after its inventory/handle is replaced; quitting requires
        // pre-capture.
        Checks.require(view != null, "Death appearance not captured before quit/ghost projection");
        identity(player, view, false);
        bodies.put(player.id, view);
      }
      bodies.keySet().removeIf(id -> !present.contains(id));
      quitting.keySet().removeIf(id -> !present.contains(id));
    } finally {
      busy = false;
    }
  }

  public boolean current(LegacyCorpseView view) {
    primary();
    LegacyCorpseView stored = bodies.get(view.player);
    return stored != null && stored.sameCapture(view);
  }

  public Collection<LegacyCorpseView> bodies() {
    primary();
    return Collections.unmodifiableList(new ArrayList<>(bodies.values()));
  }

  /** Life concealment is independent of body range and persists while the viewer sees no corpse. */
  public boolean protectLife(
      LegacyPacketSender.Frame viewer, PlayerVisibilityLeases visibility, boolean active) {
    primary();
    Checks.require(viewer.match.equals(match), "Foreign life visibility viewer");
    Set<UUID> targets = new HashSet<>(visibility.ownedHidden(viewer));
    Map<UUID, PlayerSession> players = new HashMap<>();
    for (PlayerSession p : life.players()) {
      players.put(p.id, p);
      targets.add(p.id);
    }
    boolean done = true;
    for (UUID id : targets) {
      PlayerSession p = players.get(id);
      boolean conceal =
          active
              && p != null
              && p.connected()
              && !p.permanentlyLeft()
              && p.life() != PlayerSession.LifeState.ALIVE;
      if (conceal
          ? !visibility.acquire(viewer, lifeOwner, id)
          : !visibility.release(viewer, lifeOwner, id)) done = false;
    }
    return done;
  }

  public boolean releaseLife(LegacyPacketSender.Frame current, PlayerVisibilityLeases visibility) {
    primary();
    return visibility.releaseOwner(current, lifeOwner);
  }

  /** Concrete P10 entry, before remaining ghost inventory/UI projection in Services.publish. */
  public boolean publish(
      ArenaEventLoop arena,
      Map<ClientChunkTracker.Ticket, LegacyViewerResources> viewers,
      PlayerVisibilityLeases visibility,
      boolean keepBodies) {
    primary();
    Checks.require(
        arena.phase() == ArenaEventLoop.Phase.P10
            && arena.life() == life
            && arena.matchId().equals(match),
        "Corpse publish requires its actual P10 arena");
    update(arena.flow().round(), keepBodies);
    boolean done = true;
    for (Map.Entry<ClientChunkTracker.Ticket, LegacyViewerResources> entry :
        new ArrayList<>(viewers.entrySet())) {
      ClientChunkTracker.Ticket ticket = entry.getKey();
      LegacyViewerResources resources = entry.getValue();
      Checks.require(
          ticket.frame.match.equals(match)
              && ticket.frame.world.equals(world)
              && resources.scope() == ticket,
          "Foreign corpse presentation resources");
      if (!protectLife(ticket.frame, visibility, keepBodies)) done = false;
      for (LegacyCorpseView view : bodies.values())
        if (!resources.corpse(
            new LegacyViewerResources.Key(view.player, view.downGeneration, "corpse"),
            view,
            arena.clock().serviceTick())) done = false;
      if (!resources.tick(arena.clock().serviceTick())) done = false;
    }
    return done;
  }
}

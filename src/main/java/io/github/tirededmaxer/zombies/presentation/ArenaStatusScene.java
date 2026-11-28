package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.PowerupController;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;

/** P10 status projection into existing per-viewer confirmed living-resource owners. */
public final class ArenaStatusScene {
  public interface Bindings {
    /** Exact connection/world/match generation, membership and original-state protection. */
    boolean current(ClientChunkTracker.Ticket ticket);

    String locale(ClientChunkTracker.Ticket ticket);

    Vec3 feet(ClientChunkTracker.Ticket ticket);

    default Vec3 bossAnchor(ClientChunkTracker.Ticket ticket) {
      return feet(ticket).add(new Vec3(0, -16, 0));
    }

    void failed(ClientChunkTracker.Ticket ticket, Throwable error);
  }

  private static final class Slot {
    final LegacyViewerResources.Key key;
    boolean retiring;
    StatusRenderer.Model model;
    long clearedAt = -1;

    Slot(LegacyViewerResources.Key key) {
      this.key = key;
    }
  }

  private static final class Viewer {
    final ClientChunkTracker.Ticket ticket;
    final LegacyViewerResources resources;
    final Map<UUID, Slot> slots = new LinkedHashMap<>();
    long generation;
    boolean retiring;

    Viewer(ClientChunkTracker.Ticket ticket, LegacyViewerResources resources) {
      this.ticket = ticket;
      this.resources = resources;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop arena;
  private final ArenaCombatServices combat;
  private final PowerupController powerups;
  private final StatusRenderer renderer;
  private final Bindings bindings;
  private final Map<ClientChunkTracker.Ticket, Viewer> viewers = new IdentityHashMap<>();
  private boolean busy;

  public ArenaStatusScene(
      ArenaEventLoop arena,
      ArenaCombatServices combat,
      PowerupController powerups,
      Bindings bindings) {
    this.arena = Objects.requireNonNull(arena);
    this.combat = Objects.requireNonNull(combat);
    this.powerups = Objects.requireNonNull(powerups);
    this.bindings = Objects.requireNonNull(bindings);
    Checks.require(combat.boundTo(arena) && powerups.boundTo(arena), "Foreign status services");
    renderer = new StatusRenderer(arena.profile());
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Status scene thread/reentrancy");
  }

  private boolean current(ClientChunkTracker.Ticket ticket) {
    LegacyPacketSender.Frame f = ticket.frame;
    if (!f.match.equals(arena.matchId()) || !arena.currentConnection(f.viewer, f.connection))
      return false;
    PlayerSession p = arena.life().player(f.viewer);
    return p.connected() && !p.permanentlyLeft() && bindings.current(ticket);
  }

  public boolean detach(ClientChunkTracker.Ticket ticket) {
    primary();
    Viewer v = viewers.get(ticket);
    if (v == null) return true;
    v.retiring = true;
    boolean done = retire(v, Collections.emptySet(), false);
    if (done) viewers.remove(ticket);
    return done;
  }

  private boolean retire(Viewer v, Set<UUID> desired, boolean clearBuff) {
    boolean done = true;
    for (Iterator<Map.Entry<UUID, Slot>> it = v.slots.entrySet().iterator(); it.hasNext(); ) {
      Map.Entry<UUID, Slot> entry = it.next();
      Slot slot = entry.getValue();
      if (desired.contains(entry.getKey()) && !slot.retiring) slot.clearedAt = -1;
      if (!desired.contains(entry.getKey()) || slot.retiring) {
        if (clearBuff && !slot.retiring && slot.model != null
            && slot.model.type == LegacyPacketFactory.Role.WITHER) {
          long tick = arena.clock().serviceTick();
          if (slot.clearedAt < 0) {
            if (!v.resources.living(slot.key, tick,
                slot.model.cleared().positioned(bindings.bossAnchor(v.ticket)).nativeView())) {
              done = false;
              continue;
            }
            slot.clearedAt = tick;
          }
          // The 1.8 HUD caches the last rendered wither for 100 frames after removal. Let it
          // render its final 0.0s title first. Keep full health: the original bar never drains.
          if (tick - slot.clearedAt < 2) {
            done = false;
            continue;
          }
        }
        slot.retiring = true;
        if (v.resources.remove(slot.key)) it.remove();
        else done = false;
      }
    }
    return done;
  }

  /**
   * Mandatory Services.publish call after shared chunk/write scope drain; never own a new timer.
   */
  public boolean publish(Map<ClientChunkTracker.Ticket, LegacyViewerResources> currentViewers) {
    primary();
    Checks.require(arena.phase() == ArenaEventLoop.Phase.P10, "Status publish outside P10");
    Objects.requireNonNull(currentViewers);
    boolean done = true;
    List<PowerupController.Buff> buffs = powerups.activeBuffs(arena.clock().simulationTick());
    List<Hostile> hostiles = new ArrayList<>(combat.mobs().hostiles().values());
    for (Viewer old : new ArrayList<>(viewers.values())) {
      if (!currentViewers.containsKey(old.ticket) || !current(old.ticket) || old.retiring) {
        try {
          if (!detach(old.ticket)) done = false;
        } catch (RuntimeException e) {
          done = false;
          bindings.failed(old.ticket, e);
        }
      }
    }
    for (Map.Entry<ClientChunkTracker.Ticket, LegacyViewerResources> entry :
        new LinkedHashMap<>(currentViewers).entrySet()) {
      ClientChunkTracker.Ticket ticket = entry.getKey();
      if (!current(ticket)) continue;
      Checks.require(
          entry.getValue() != null && entry.getValue().scope() == ticket,
          "Foreign status resource table");
      Viewer v = viewers.get(ticket);
      if (v == null) {
        v = new Viewer(ticket, entry.getValue());
        viewers.put(ticket, v);
      }
      Checks.require(
          v.resources == entry.getValue(), "Status resource table changed within ticket");
      if (v.retiring) {
        done = false;
        continue;
      }
      try {
        Vec3 feet = Objects.requireNonNull(bindings.feet(ticket));
        String locale = bindings.locale(ticket);
        List<StatusRenderer.Model> models = new ArrayList<>();
        boolean keep =
            arena.flow().active()
                || arena.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE;
        if (keep) {
          StatusRenderer.Model buff =
              renderer.buff(arena.matchId(), locale, feet, buffs, arena.clock().simulationTick());
          if (buff != null) models.add(buff.positioned(bindings.bossAnchor(ticket)));
          for (PlayerSession player : arena.life().players())
            models.addAll(renderer.downed(arena.matchId(), locale, feet, player));
          for (Hostile h : hostiles) {
            StatusRenderer.Model boss = renderer.boss(arena.matchId(), locale, feet, h);
            if (boss != null) models.add(boss);
          }
        }
        // Freeze all semantic/native data before any output callback can change live authority.
        Map<UUID, LegacyViewerResources.LivingView> nativeViews = new LinkedHashMap<>();
        Map<UUID, StatusRenderer.Model> desired = new LinkedHashMap<>();
        for (StatusRenderer.Model model : models) {
          Checks.require(desired.put(model.owner, model) == null, "Duplicate status owner");
          nativeViews.put(model.owner, model.nativeView());
        }
        busy = true;
        if (!retire(v, desired.keySet(), true)) done = false;
        for (StatusRenderer.Model model : models) {
          Slot slot = v.slots.get(model.owner);
          if (slot != null && slot.retiring) {
            done = false;
            continue;
          }
          if (slot == null) {
            v.generation = Math.addExact(v.generation, 1);
            slot = new Slot(new LegacyViewerResources.Key(model.owner, v.generation, model.role));
            v.slots.put(model.owner, slot);
          }
          slot.model = model;
          if (!v.resources.living(
              slot.key, arena.clock().serviceTick(), nativeViews.get(model.owner))) done = false;
        }
      } catch (RuntimeException error) {
        done = false;
        bindings.failed(ticket, error);
      } finally {
        busy = false;
      }
    }
    return done;
  }
}

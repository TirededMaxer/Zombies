package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.ChestController;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.world.DoorService;
import java.util.*;

/** Single P10 map-display publisher; inactive scopes retain confirmed-resource retirement. */
public final class ArenaHologramScene {
  public interface Port {
    boolean current(LegacyPacketSender.Frame frame);

    String locale(LegacyPacketSender.Frame frame);

    Vec3 feet(LegacyPacketSender.Frame frame);

    TextCatalog.Value name(UUID actor);

    boolean put(
        LegacyPacketSender.Frame frame,
        LegacyViewerResources.Key key,
        long revision,
        HologramRenderer.Model model);

    boolean remove(LegacyPacketSender.Frame frame, LegacyViewerResources.Key key);

    void failed(LegacyPacketSender.Frame frame, Throwable error);

    default List<HologramRenderer.Model> additional(LegacyPacketSender.Frame frame) {
      return Collections.emptyList();
    }
  }

  private static final class Slot {
    final LegacyViewerResources.Key key;
    boolean retiring;

    Slot(LegacyViewerResources.Key key) {
      this.key = key;
    }
  }

  private static final class Viewer {
    final LegacyPacketSender.Frame frame;
    final Map<UUID, Slot> slots = new LinkedHashMap<>();
    long generation;
    boolean retiring;

    Viewer(LegacyPacketSender.Frame frame) {
      this.frame = frame;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop arena;
  private final ArenaEconomyServices economy;
  private final DoorService doors;
  private final HologramRenderer renderer;
  private final Port port;
  private final Map<LegacyPacketSender.Frame, Viewer> viewers = new LinkedHashMap<>();
  private boolean busy;

  public ArenaHologramScene(
      ArenaEventLoop arena, ArenaEconomyServices economy, DoorService doors, Port port) {
    this.arena = Objects.requireNonNull(arena);
    this.economy = Objects.requireNonNull(economy);
    this.doors = Objects.requireNonNull(doors);
    this.port = Objects.requireNonNull(port);
    Checks.require(
        economy.boundTo(arena) && doors.boundTo(arena.profile().spatial, economy.regions()),
        "Foreign hologram services");
    renderer = new HologramRenderer(arena.profile());
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Hologram scene thread/reentrancy");
  }

  private boolean current(LegacyPacketSender.Frame f) {
    if (!f.match.equals(arena.matchId()) || !arena.currentConnection(f.viewer, f.connection))
      return false;
    PlayerSession p = arena.life().player(f.viewer);
    return p.connected() && !p.permanentlyLeft() && port.current(f);
  }

  public void attach(LegacyPacketSender.Frame frame) {
    primary();
    Checks.require(current(frame), "Stale hologram frame");
    viewers.computeIfAbsent(frame, Viewer::new);
  }

  private boolean retire(Viewer v, Set<UUID> desired) {
    boolean done = true;
    for (Iterator<Map.Entry<UUID, Slot>> it = v.slots.entrySet().iterator(); it.hasNext(); ) {
      Map.Entry<UUID, Slot> e = it.next();
      Slot slot = e.getValue();
      if (!desired.contains(e.getKey()) || slot.retiring) {
        slot.retiring = true;
        if (port.remove(v.frame, slot.key)) it.remove();
        else done = false;
      }
    }
    return done;
  }

  public boolean detach(LegacyPacketSender.Frame frame) {
    primary();
    Viewer v = viewers.get(frame);
    if (v == null) return true;
    v.retiring = true;
    boolean done = retire(v, Collections.emptySet());
    if (done) viewers.remove(frame);
    return done;
  }

  public boolean publish() {
    primary();
    Checks.require(arena.phase() == ArenaEventLoop.Phase.P10, "Holograms outside actual P10");
    boolean done = true;
    ChestController.RenderView chest = economy.chest().renderView();
    TextCatalog.Value roller =
        chest.actor == null
            ? TextCatalog.Value.plain("")
            : Objects.requireNonNull(port.name(chest.actor));
    for (Viewer v : new ArrayList<>(viewers.values())) {
      try {
        if (v.retiring || !current(v.frame)) {
          if (!detach(v.frame)) done = false;
          continue;
        }
        boolean keep =
            arena.flow().active()
                || arena.flow().state() == MatchStateMachine.State.WAITING
                || arena.flow().state() == MatchStateMachine.State.COUNTDOWN
                || arena.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE;
        List<HologramRenderer.Model> models =
            keep
                ? renderer.render(
                    v.frame,
                    port.locale(v.frame),
                    arena.life().player(v.frame.viewer),
                    Objects.requireNonNull(port.feet(v.frame)),
                    economy.regions(),
                    doors,
                    economy.shops().powerOn(),
                    chest,
                    roller,
                    arena.commerceTick())
                : Collections.emptyList();
        models = new ArrayList<>(models);
        if (keep) models.addAll(port.additional(v.frame));
        Set<UUID> desired = new HashSet<>();
        for (HologramRenderer.Model model : models)
          Checks.require(desired.add(model.owner), "Duplicate hologram display owner");
        busy = true;
        if (!retire(v, desired)) done = false;
        for (HologramRenderer.Model model : models) {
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
          if (!port.put(v.frame, slot.key, arena.clock().serviceTick(), model)) done = false;
        }
      } catch (RuntimeException error) {
        done = false;
        port.failed(v.frame, error);
      } finally {
        busy = false;
      }
    }
    return done;
  }
}

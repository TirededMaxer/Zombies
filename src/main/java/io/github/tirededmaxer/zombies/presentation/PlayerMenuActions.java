package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;

/**
 * Actual arena input routing for close/difficulty/dead-spectator actions; no client slot authority.
 */
public final class PlayerMenuActions {
  public static final class Size {
    public final double width, height;

    public Size(double width, double height) {
      this.width = Checks.finite(width, "spectator width");
      this.height = Checks.finite(height, "spectator height");
      Checks.require(
          width > 0 && height > 0 && width <= 32 && height <= 32, "Invalid spectator dimensions");
    }
  }

  public interface Port {
    ReasonCode guard(LegacyPacketSender.Frame frame, UiRenderer.Menu menu);

    Size body(PlayerSession viewer);

    /** Confirm actual same-world teleport and maintain protected ADVENTURE spectator status. */
    ReasonCode teleport(LegacyPacketSender.Frame frame, Vec3 destination, float yaw, float pitch);

    ReasonCode flySpeed(LegacyPacketSender.Frame frame, float speed);

    void close(LegacyPacketSender.Frame frame, UUID nonce);

    void result(UiMenuSessions.Intent intent, ReasonCode reason);
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop loop;
  private final UiMenuSessions menus;
  private final RegionGraph regions;
  private final SafePositionQuery safe;
  private final Port port;
  private final Map<UUID, Speed> speeds = new HashMap<>();

  private static final class Speed {
    final long connection, deathGeneration;
    final int choice;

    Speed(long connection, long deathGeneration, int choice) {
      this.connection = connection;
      this.deathGeneration = deathGeneration;
      this.choice = choice;
    }
  }

  public PlayerMenuActions(
      ArenaEventLoop loop,
      UiMenuSessions menus,
      RegionGraph regions,
      CollisionWorld world,
      Port port) {
    this.loop = Objects.requireNonNull(loop);
    this.menus = Objects.requireNonNull(menus);
    this.regions = Objects.requireNonNull(regions);
    this.port = Objects.requireNonNull(port);
    safe = new SafePositionQuery(loop.profile().spatial, regions, Objects.requireNonNull(world));
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Player menu off owner thread");
  }

  private PlayerSession player(UUID id) {
    for (PlayerSession p : loop.life().players()) if (p.id.equals(id)) return p;
    return null;
  }

  public int selectedSpeed(LegacyPacketSender.Frame frame) {
    primary();
    PlayerSession p = player(frame.viewer);
    Speed speed = speeds.get(frame.viewer);
    return p != null
            && p.life() == PlayerSession.LifeState.DEAD
            && speed != null
            && speed.connection == frame.connection
            && speed.deathGeneration == p.deathGeneration()
        ? speed.choice
        : 1;
  }

  public void disconnected(UUID viewer, long connection) {
    primary();
    Speed speed = speeds.get(viewer);
    if (speed != null && speed.connection == connection) speeds.remove(viewer);
  }

  public boolean submit(UiMenuSessions.Intent intent) {
    primary();
    UiRenderer.Menu menu = intent.menu;
    Checks.require(menu.frame.match.equals(loop.matchId()), "Foreign player menu match");
    if (!menus.current(menu)) return false;
    String action = intent.action.id;
    boolean close = action.equals("close"), difficulty = menu.type == UiContent.MenuType.DIFFICULTY;
    if (!close && menu.type == UiContent.MenuType.TEAM) return false;
    if (difficulty && !close) {
      // Validate the visible holder while handling the click. Closing or reopening the menu
      // afterwards must not revoke a difficulty selection already accepted from that holder.
      ReasonCode guard = Objects.requireNonNull(port.guard(menu.frame, menu));
      if (guard != ReasonCode.OK) {
        port.result(intent, guard);
        return true;
      }
    }
    Set<MatchStateMachine.State> allowed =
        close
            ? EnumSet.allOf(MatchStateMachine.State.class)
            : difficulty
                ? EnumSet.of(MatchStateMachine.State.WAITING, MatchStateMachine.State.COUNTDOWN)
                : EnumSet.of(
                    MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION,
                    MatchStateMachine.State.TECHNICAL_PAUSE,
                    MatchStateMachine.State.WON, MatchStateMachine.State.LOST,
                    MatchStateMachine.State.ABORTED);
    return loop.submit(
        menu.frame.viewer,
        intent.sequence,
        menu.frame.connection,
        "menu/" + intent.request,
        allowed,
        true, // Player menus only change difficulty or the spectator's own view.
        () -> {
          if (!(difficulty && !close) && !menus.matchesOpen(menu.frame, menu.nonce)) return;
          if (close) {
            menus.close(menu.frame, menu.nonce);
            port.close(menu.frame, menu.nonce);
            return;
          }
          ReasonCode reason = execute(intent);
          port.result(intent, reason);
        });
  }

  private ReasonCode execute(UiMenuSessions.Intent intent) {
    UiRenderer.Menu menu = intent.menu;
    PlayerSession viewer = player(menu.frame.viewer);
    if (viewer == null || !viewer.connected() || viewer.permanentlyLeft())
      return ReasonCode.STALE_SESSION;
    if (menu.type == UiContent.MenuType.DIFFICULTY) {
      String id = intent.action.id;
      if (!Arrays.asList("select_normal", "select_hard", "select_rip").contains(id))
        return ReasonCode.INVALID_ITEM;
      return loop.flow().difficulty(viewer.id, id.substring(7));
    }
    ReasonCode guard = Objects.requireNonNull(port.guard(menu.frame, menu));
    if (guard != ReasonCode.OK) return guard;
    if (viewer.life() != PlayerSession.LifeState.DEAD) return ReasonCode.NOT_ALIVE;
    if (menu.type == UiContent.MenuType.SPECTATOR_SETTINGS) {
      if (!intent.action.id.equals("set_fly_speed")) return ReasonCode.INVALID_ITEM;
      UiContent.Button selected = null;
      for (UiContent.Button b : loop.profile().ui.menus.get(menu.type).buttons.values())
        if (b.speed == intent.action.speed && b.flySpeed == intent.action.flySpeed) selected = b;
      if (selected == null) return ReasonCode.INVALID_ITEM;
      ReasonCode result =
          Objects.requireNonNull(port.flySpeed(menu.frame, (float) selected.flySpeed));
      if (result == ReasonCode.OK)
        speeds.put(
            viewer.id, new Speed(menu.frame.connection, viewer.deathGeneration(), selected.speed));
      return result;
    }
    if (menu.type != UiContent.MenuType.TELEPORT || !intent.action.id.equals("teleport"))
      return ReasonCode.INVALID_ITEM;
    PlayerSession target = player(intent.action.target);
    if (target == null
        || !loop.flow().roster().contains(target.id)
        || !target.connected()
        || target.permanentlyLeft()
        || target.life() != PlayerSession.LifeState.ALIVE
        || loop.connectionGeneration(target.id) <= 0) return ReasonCode.INVALID_TARGET;
    Size size = Objects.requireNonNull(port.body(viewer));
    Optional<Vec3> destination =
        safe.find(
            target.feet(), size.width, size.height, regions.opened(), Collections.emptyList(), 0);
    if (!destination.isPresent()) return ReasonCode.NO_SAFE_POSITION;
    ReasonCode result =
        Objects.requireNonNull(
            port.teleport(menu.frame, destination.get(), target.yaw(), target.pitch()));
    if (result == ReasonCode.OK)
      viewer.spectatorPosition(destination.get(), target.yaw(), target.pitch());
    return result;
  }
}

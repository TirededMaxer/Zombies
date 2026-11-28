package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.economy.TeamMachineService;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import java.util.*;

/** Concrete menu-to-authority adapter: quote without mutation, buy through the real P5 queue. */
public final class TeamMenuActions {
  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop loop;
  private final TeamMachineService machine;
  private final UiMenuSessions menus;
  private final java.util.function.BiConsumer<
          UiMenuSessions.Intent, io.github.tirededmaxer.zombies.economy.TransactionService.Receipt>
      result;

  public TeamMenuActions(
      ArenaEventLoop loop,
      TeamMachineService machine,
      UiMenuSessions menus,
      java.util.function.Consumer<io.github.tirededmaxer.zombies.economy.TransactionService.Receipt>
          result) {
    this(loop, machine, (intent, receipt) -> result.accept(receipt), menus);
    Objects.requireNonNull(result);
  }

  public static TeamMenuActions withIntent(
      ArenaEventLoop loop,
      TeamMachineService machine,
      UiMenuSessions menus,
      java.util.function.BiConsumer<
              UiMenuSessions.Intent,
              io.github.tirededmaxer.zombies.economy.TransactionService.Receipt>
          result) {
    return new TeamMenuActions(loop, machine, result, menus);
  }

  private TeamMenuActions(
      ArenaEventLoop loop,
      TeamMachineService machine,
      java.util.function.BiConsumer<
              UiMenuSessions.Intent,
              io.github.tirededmaxer.zombies.economy.TransactionService.Receipt>
          result,
      UiMenuSessions menus) {
    this.loop = Objects.requireNonNull(loop);
    this.machine = Objects.requireNonNull(machine);
    this.menus = Objects.requireNonNull(menus);
    this.result = Objects.requireNonNull(result);
    Checks.require(machine.boundTo(loop), "Team menu must share actual arena machine");
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Team menu off owner thread");
  }

  private TeamMachineService.Action action(String id) {
    switch (id) {
      case "ammo_supply":
        return TeamMachineService.Action.AMMO;
      case "full_revive":
        return TeamMachineService.Action.REVIVE;
      case "dragons_wrath":
        return TeamMachineService.Action.WRATH;
      default:
        throw new IllegalArgumentException("Not a team purchase " + id);
    }
  }

  public UiRenderer.TeamState quote(LegacyPacketSender.Frame frame, UUID nonce) {
    primary();
    Checks.require(frame.match.equals(loop.matchId()), "Foreign team menu arena");
    Map<String, ReasonCode> reasons = new HashMap<>();
    Map<String, Long> prices = new HashMap<>();
    long purchases = machine.wrathPurchases();
    for (String id : Arrays.asList("ammo_supply", "full_revive", "dragons_wrath")) {
      TeamMachineService.Quote quote =
          machine.quote(
              new TeamMachineService.Request(
                  nonce,
                  frame.match,
                  frame.viewer,
                  frame.connection,
                  action(id),
                  nonce.toString(),
                  purchases),
              loop.clock().simulationTick());
      reasons.put(id, quote.reason);
      prices.put(id, quote.price);
    }
    return new UiRenderer.TeamState(
        purchases,
        prices.get("ammo_supply"),
        prices.get("full_revive"),
        prices.get("dragons_wrath"),
        reasons);
  }

  public boolean submit(UiMenuSessions.Intent intent) {
    primary();
    UiRenderer.Menu menu = intent.menu;
    Checks.require(
        menu.type == UiContent.MenuType.TEAM && menu.frame.match.equals(loop.matchId()),
        "Foreign team menu intent");
    TeamMachineService.Action action = action(intent.action.id);
    if (!menus.current(menu)) return false;
    return loop.submit(
        menu.frame.viewer,
        intent.sequence,
        menu.frame.connection,
        "menu/" + intent.request,
        EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE, MatchStateMachine.State.INTERMISSION),
        false,
        () -> {
          // The captured quote survives refresh; close, replacement or a new connection invalidates
          // it.
          if (!menus.matchesOpen(menu.frame, menu.nonce)) return;
          result.accept(
              intent,
              machine.execute(
                  new TeamMachineService.Request(
                      intent.request,
                      menu.frame.match,
                      menu.frame.viewer,
                      menu.frame.connection,
                      action,
                      menu.nonce.toString(),
                      intent.action.quotedWrathPurchases),
                  loop.clock().simulationTick()));
        });
  }
}

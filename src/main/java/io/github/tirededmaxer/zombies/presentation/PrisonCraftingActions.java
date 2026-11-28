package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.economy.PrisonBuildables;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;

/** Server-issued crafting intent, queued into the owning arena's actual input phase. */
public final class PrisonCraftingActions {
  public interface Port {
    ReasonCode guard(LegacyPacketSender.Frame frame,String table);
    void close(LegacyPacketSender.Frame frame,UUID nonce);
    void result(UiMenuSessions.Intent intent,ReasonCode reason);
  }
  private final ArenaEventLoop loop;
  private final UiMenuSessions menus;
  private final PrisonBuildables progress;
  private final Port port;
  public PrisonCraftingActions(ArenaEventLoop loop,UiMenuSessions menus,PrisonBuildables progress,Port port) {
    this.loop=Objects.requireNonNull(loop);this.menus=Objects.requireNonNull(menus);
    this.progress=Objects.requireNonNull(progress);this.port=Objects.requireNonNull(port);
    Checks.require(progress.matchId().equals(loop.matchId()),"Foreign crafting progression");
  }
  public boolean submit(UiMenuSessions.Intent intent) {
    UiRenderer.Menu menu=intent.menu;
    if(menu.type!=UiContent.MenuType.CRAFTING || !menu.frame.match.equals(loop.matchId())
        || menu.interaction==null || !menus.current(menu))return false;
    boolean close=intent.action.id.equals("close");
    if(!close && !intent.action.id.startsWith("craft/"))return false;
    return loop.submit(menu.frame.viewer,intent.sequence,menu.frame.connection,"crafting/"+intent.request,
        close?EnumSet.allOf(MatchStateMachine.State.class):EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE,MatchStateMachine.State.INTERMISSION),
        close,()->{
          if(!menus.matchesOpen(menu.frame,menu.nonce))return;
          if(close) {port.close(menu.frame,menu.nonce);return;}
          ReasonCode guard=port.guard(menu.frame,menu.interaction);
          if(guard!=ReasonCode.OK) {port.result(intent,guard);return;}
          PlayerSession actor=loop.life().player(menu.frame.viewer);
          if(actor==null) {port.result(intent,ReasonCode.STALE_SESSION);return;}
          port.result(intent,progress.craft(intent.request,actor,intent.action.id.substring(6),menu.interaction,true).reason);
        });
  }
}

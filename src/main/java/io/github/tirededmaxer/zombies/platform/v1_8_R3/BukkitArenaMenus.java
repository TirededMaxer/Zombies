package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.economy.PrisonBuildables;
import io.github.tirededmaxer.zombies.world.PrisonWorkbenchAccess;
import io.github.tirededmaxer.zombies.core.BlockPos;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/** Actual holder-backed menu routing and P10 refresh for the arena's four adopted menus. */
public final class BukkitArenaMenus implements AutoCloseable {
  private static final class Open {
    UiRenderer.Menu menu;
    String signature;

    Open(UiRenderer.Menu menu, String signature) {
      this.menu = menu;
      this.signature = signature;
    }
  }

  private static final class View {
    final UiRenderer.TeamState team;
    final List<UiRenderer.Teammate> roster;
    final int speed;
    final String locale, difficulty, signature;

    View(
        UiRenderer.TeamState team,
        List<UiRenderer.Teammate> roster,
        int speed,
        String locale,
        String difficulty,
        String signature) {
      this.team = team;
      this.roster = roster;
      this.speed = speed;
      this.locale = locale;
      this.difficulty = difficulty;
      this.signature = signature;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitArenaGraph graph;
  private final BukkitArenaGraph.Presentation output;
  private final UiRenderer renderer;
  private final TeamMenuActions team;
  private final PlayerMenuActions players;
  private final Map<UUID, Open> open = new LinkedHashMap<>();
  private boolean closed;
  private PrisonBuildables craftingProgress;
  private PrisonWorkbenchAccess workbenches;
  private PrisonCraftingMenu craftingRenderer;
  private PrisonCraftingActions craftingActions;

  public BukkitArenaMenus(BukkitArenaGraph graph, BukkitArenaGraph.Presentation output) {
    primary();
    this.graph = Objects.requireNonNull(graph);
    this.output = Objects.requireNonNull(output);
    renderer = new UiRenderer(graph.loop().profile());
    team =
        TeamMenuActions.withIntent(
            graph.loop(),
            graph.economy().machine(),
            graph.ui().sessions(),
            (intent, receipt) -> result(intent, receipt.reason));
    players =
        new PlayerMenuActions(
            graph.loop(),
            graph.ui().sessions(),
            graph.regions(),
            graph.world().collision(),
            new BukkitSpectatorMenuPort(
                new BukkitSpectatorMenuPort.Bindings() {
                  public Player viewer(LegacyPacketSender.Frame frame) {
                    return graph.displays().viewer(frame);
                  }

                  public LegacyPacketSender.Frame frame(PlayerSession player) {
                    return graph
                        .displays()
                        .frame(player.id, graph.loop().connectionGeneration(player.id));
                  }

                  public ReasonCode guard(LegacyPacketSender.Frame frame, UiRenderer.Menu menu) {
                    ReasonCode reason = eligibility(frame, menu.type);
                    if (reason != ReasonCode.OK) return reason;
                    Optional<UiRenderer.Menu> actual = graph.ui().openMenu(frame);
                    return actual.isPresent()
                            && actual.get().nonce.equals(menu.nonce)
                            && actual.get().type == menu.type
                        ? ReasonCode.OK
                        : ReasonCode.STALE_VIEW;
                  }

                  public void result(UiMenuSessions.Intent intent, ReasonCode reason) {
                    BukkitArenaMenus.this.result(intent, reason);
                  }
                },
                graph.ui(),
                graph.players()));
  }

  public void attachPrisonCrafting(PrisonBuildables progress,PrisonWorkbenchAccess access) {
    primary();
    Checks.require(craftingProgress==null && graph.loop().profile().prisonCrafting!=null
        && progress.matchId().equals(graph.loop().matchId()),"Missing or foreign Prison crafting assembly");
    craftingProgress=progress;workbenches=access;
    craftingRenderer=new PrisonCraftingMenu(graph.loop().profile().prisonCrafting,
        graph.loop().profile().prisonBuildables,progress);
    craftingActions=new PrisonCraftingActions(graph.loop(),graph.ui().sessions(),progress,new PrisonCraftingActions.Port() {
      public ReasonCode guard(LegacyPacketSender.Frame frame,String table) {return craftingEligibility(frame,table);}
      public void close(LegacyPacketSender.Frame frame,UUID nonce) {graph.ui().close(frame,nonce);open.remove(frame.viewer);}
      public void result(UiMenuSessions.Intent intent,ReasonCode reason) {BukkitArenaMenus.this.result(intent,reason);}
    });
  }

  public String workbenchAt(BlockPos at) {
    if(graph.loop().profile().prisonWorkbenches==null)return null;
    for(io.github.tirededmaxer.zombies.definition.PrisonWorkbenchContent.Table table:
        graph.loop().profile().prisonWorkbenches.tables.values())
      if(table.position.equals(at))return table.id;
    return null;
  }

  private ReasonCode craftingEligibility(LegacyPacketSender.Frame frame,String table) {
    if(closed || !graph.displays().current(frame))return ReasonCode.STALE_SESSION;
    if(craftingProgress==null)return ReasonCode.NOT_READY;
    PlayerSession actor=graph.life().player(frame.viewer);Player player=graph.displays().viewer(frame);
    if(player==null || player.getGameMode()!=GameMode.ADVENTURE)return ReasonCode.STALE_SESSION;
    if(actor==null || actor.life()!=PlayerSession.LifeState.ALIVE || player.isFlying() || player.getAllowFlight())return ReasonCode.NOT_ALIVE;
    MatchStateMachine.State state=graph.loop().flow().state();
    if(state!=MatchStateMachine.State.ROUND_ACTIVE && state!=MatchStateMachine.State.INTERMISSION)return ReasonCode.WRONG_STATE;
    return workbenches.guard(graph.displays().feet(frame),table);
  }

  public ReasonCode openCrafting(LegacyPacketSender.Frame frame,String table) {
    primary();ReasonCode guard=craftingEligibility(frame,table);if(guard!=ReasonCode.OK)return guard;
    UUID nonce=UUID.randomUUID();View view=view(frame,UiContent.MenuType.CRAFTING,nonce);
    UiRenderer.Menu menu=craftingRenderer.render(frame,view.locale,nonce,0,table);
    if(!graph.ui().open(menu))return ReasonCode.NOT_READY;
    open.put(frame.viewer,new Open(menu,view.signature));return ReasonCode.OK;
  }

  private UiRenderer.Menu render(UiRenderer.Menu old,View view,long revision) {
    return old.type==UiContent.MenuType.CRAFTING
        ? craftingRenderer.render(old.frame,view.locale,old.nonce,revision,old.interaction)
        : renderer.menu(old.frame,view.locale,old.type,old.nonce,revision,view.team,view.roster,view.speed,view.difficulty);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Arena menus off owner");
  }

  public ReasonCode eligibility(LegacyPacketSender.Frame frame, UiContent.MenuType type) {
    primary();
    if (closed || !graph.displays().current(frame)) return ReasonCode.STALE_SESSION;
    PlayerSession player = graph.life().player(frame.viewer);
    MatchStateMachine flow = graph.loop().flow();
    Player nativePlayer = graph.displays().viewer(frame);
    if (nativePlayer == null || nativePlayer.getGameMode() != GameMode.ADVENTURE)
      return ReasonCode.STALE_SESSION;
    if(type==UiContent.MenuType.CRAFTING) {
      Open owned=open.get(frame.viewer);
      return owned==null?ReasonCode.INVALID_TARGET:craftingEligibility(frame,owned.menu.interaction);
    }
    if (type == UiContent.MenuType.DIFFICULTY) {
      return flow.difficultyAllowed(frame.viewer);
    }
    if (type != UiContent.MenuType.TEAM)
      return (flow.active() || flow.terminal())
              && player.life() == PlayerSession.LifeState.DEAD
              && nativePlayer.getAllowFlight()
              && nativePlayer.isFlying()
          ? ReasonCode.OK
          : ReasonCode.NOT_ALIVE;
    if (flow.state() != MatchStateMachine.State.ROUND_ACTIVE
        && flow.state() != MatchStateMachine.State.INTERMISSION) return ReasonCode.WRONG_STATE;
    if (player.life() != PlayerSession.LifeState.ALIVE
        || nativePlayer.getAllowFlight()
        || nativePlayer.isFlying()) return ReasonCode.NOT_ALIVE;
    if (!graph.regions().isOpen(graph.loop().profile().teamMachine.region))
      return ReasonCode.NOT_ACCESSIBLE;
    if (!Objects.equals(
        graph.loop().profile().teamMachine.region,
        graph.regions().regionAt(graph.displays().feet(frame)))) return ReasonCode.NOT_ACCESSIBLE;
    if (!graph.economy().shops().powerOn()) return ReasonCode.POWER_OFF;
    return graph.displays().feet(frame).distanceSquared(graph.loop().profile().teamMachine.center)
            <= 9
        ? ReasonCode.OK
        : ReasonCode.TOO_FAR;
  }

  public boolean allowed(Player player, UiRenderer.Menu menu) {
    primary();
    return graph.displays().nativeCurrent(player, menu.frame)
        && (menu.type==UiContent.MenuType.CRAFTING?craftingEligibility(menu.frame,menu.interaction):eligibility(menu.frame, menu.type)) == ReasonCode.OK;
  }

  private View view(LegacyPacketSender.Frame frame, UiContent.MenuType type, UUID nonce) {
    String locale = output.locale(frame.viewer);
    UiRenderer.TeamState quote = type == UiContent.MenuType.TEAM ? team.quote(frame, nonce) : null;
    int speed = players.selectedSpeed(frame);
    String difficulty = graph.loop().flow().difficulty();
    List<UiRenderer.Teammate> roster = new ArrayList<>();
    StringBuilder signature = new StringBuilder(locale).append('/').append(speed);
    if(type==UiContent.MenuType.CRAFTING) {
      signature.append(craftingProgress.collectedParts());
      for(String recipe:graph.loop().profile().prisonBuildables.recipes.keySet())signature.append(recipe).append(craftingProgress.unlocked(recipe));
    }
    if (type == UiContent.MenuType.DIFFICULTY) signature.append('/').append(difficulty);
    if (quote != null) {
      signature
          .append('/')
          .append(quote.wrathPurchases)
          .append('/')
          .append(quote.ammoPrice)
          .append('/')
          .append(quote.revivePrice)
          .append('/')
          .append(quote.wrathPrice);
      for (String action : Arrays.asList("ammo_supply", "full_revive", "dragons_wrath"))
        signature.append('/').append(action).append('=').append(quote.reasons.get(action));
    }
    if (type == UiContent.MenuType.TELEPORT)
      for (UUID id : graph.loop().flow().roster()) {
        PlayerSession target = graph.life().player(id);
        LegacyPacketSender.Frame targetFrame =
            graph.displays().frame(id, graph.loop().connectionGeneration(id));
        Player nativeTarget = targetFrame == null ? null : graph.displays().viewer(targetFrame);
        boolean eligible =
            target.connected()
                && !target.permanentlyLeft()
                && target.life() == PlayerSession.LifeState.ALIVE
                && nativeTarget instanceof CraftPlayer
                && graph.displays().current(targetFrame);
        signature.append('/').append(id).append('=').append(eligible);
        // Reserve the roster seat when unavailable; never shift a click to a different teammate.
        if (!eligible) {
          roster.add(null);
          continue;
        }
        GameProfile profile = ((CraftPlayer) nativeTarget).getHandle().getProfile();
        List<ItemView.Skin.Texture> textures = new ArrayList<>();
        for (Property property : profile.getProperties().get("textures")) {
          textures.add(new ItemView.Skin.Texture(property.getValue(), property.getSignature()));
          signature
              .append('/')
              .append(property.getValue())
              .append('/')
              .append(property.getSignature());
        }
        signature.append('/').append(nativeTarget.getName());
        roster.add(
            new UiRenderer.Teammate(
                id,
                true,
                nativeTarget.getName(),
                new ItemView.Skin(id, nativeTarget.getName(), textures)));
      }
    return new View(quote, roster, speed, locale, difficulty, signature.toString());
  }

  public ReasonCode open(LegacyPacketSender.Frame frame, UiContent.MenuType type) {
    primary();
    if(type==UiContent.MenuType.CRAFTING)return ReasonCode.INVALID_TARGET;
    ReasonCode guard = eligibility(frame, type);
    if (guard != ReasonCode.OK) return guard;
    Optional<UiRenderer.Menu> current = graph.ui().openMenu(frame);
    if (current.isPresent() && current.get().type == type) return ReasonCode.OK;
    UUID nonce = UUID.randomUUID();
    View view = view(frame, type, nonce);
    UiRenderer.Menu menu =
        renderer.menu(
            frame, view.locale, type, nonce, 0, view.team, view.roster, view.speed, view.difficulty);
    if (!graph.ui().open(menu)) return ReasonCode.NOT_READY;
    open.put(frame.viewer, new Open(menu, view.signature));
    return ReasonCode.OK;
  }

  public void submit(UiMenuSessions.Intent intent) {
    primary();
    if (closed) return;
    Open owned = open.get(intent.menu.frame.viewer);
    if (owned == null
        || !owned.menu.nonce.equals(intent.menu.nonce)
        || !owned.menu.frame.equals(intent.menu.frame)) return;
    if(intent.menu.type==UiContent.MenuType.CRAFTING) {
      if(craftingActions==null || !craftingActions.submit(intent))result(intent,ReasonCode.STALE_VIEW);
      return;
    }
    boolean queued =
        intent.menu.type == UiContent.MenuType.TEAM && !intent.action.id.equals("close")
            ? team.submit(intent)
            : players.submit(intent);
    if (!queued) result(intent, ReasonCode.STALE_VIEW);
  }

  private void result(UiMenuSessions.Intent intent, ReasonCode reason) {
    if (reason != ReasonCode.OK
        && reason != ReasonCode.DEFERRED
        && graph.displays().current(intent.menu.frame))
      if (intent.menu.type == UiContent.MenuType.TEAM && !intent.action.id.equals("close"))
        graph.messages().teamRejected(intent.menu.frame, reason, intent.action.id);
      else graph.messages().rejected(intent.menu.frame, reason, null, false);
  }

  /** InventoryClick only queues this closure; it never closes a window inside that event. */
  public void expired(UiRenderer.Menu menu) {
    primary();
    if (closed) return;
    graph
        .loop()
        .submit(
            menu.frame.viewer,
            graph.nextInputSequence(),
            menu.frame.connection,
            "menu/expire/" + menu.nonce + "/" + menu.revision,
            EnumSet.allOf(MatchStateMachine.State.class),
            true,
            () -> {
              if (graph.ui().sessions().matchesOpen(menu.frame, menu.nonce)) {
                graph.ui().close(menu.frame, menu.nonce);
                Open owned = open.get(menu.frame.viewer);
                if (owned != null && owned.menu.nonce.equals(menu.nonce))
                  open.remove(menu.frame.viewer);
              }
            });
  }

  public void publish() {
    primary();
    Checks.require(graph.loop().phase() == ArenaEventLoop.Phase.P10, "Menu refresh outside P10");
    for (Open owned : new ArrayList<>(open.values())) {
      UiRenderer.Menu old = owned.menu;
      try {
        if (!graph.ui().sessions().matchesOpen(old.frame, old.nonce)) {
          open.remove(old.frame.viewer, owned);
          continue;
        }
        if (eligibility(old.frame, old.type) != ReasonCode.OK) {
          graph.ui().close(old.frame, old.nonce);
          open.remove(old.frame.viewer, owned);
          continue;
        }
        View view = view(old.frame, old.type, old.nonce);
        if (view.signature.equals(owned.signature)) continue;
        UiRenderer.Menu refreshed=render(old,view,Math.addExact(old.revision,1));
        if (!refreshed.title.equals(old.title)) {
          graph.ui().close(old.frame, old.nonce);
          open.remove(old.frame.viewer, owned);
          if(old.type==UiContent.MenuType.CRAFTING)openCrafting(old.frame,old.interaction);
          else open(old.frame, old.type);
          continue;
        }
        if (graph.ui().refresh(refreshed)) {
          owned.menu = refreshed;
          owned.signature = view.signature;
        } else {
          graph.ui().close(old.frame, old.nonce);
          open.remove(old.frame.viewer, owned);
        }
      } catch (RuntimeException failure) {
        output.failed(old.frame, failure);
      }
    }
  }

  public void disconnected(LegacyPacketSender.Frame frame) {
    primary();
    Open owned = open.get(frame.viewer);
    if (owned != null && owned.menu.frame.equals(frame)) open.remove(frame.viewer);
    players.disconnected(frame.viewer, frame.connection);
  }

  public void release(Player player) {
    primary();
    LegacyPacketSender.Frame frame = graph.displays().frame(player);
    if (frame == null) return;
    if (!player.isOnline()) {
      graph.ui().disconnected(player, frame.connection);
      disconnected(frame);
      return;
    }
    Checks.require(graph.displays().viewer(frame) == player, "Foreign live menu return");
    graph.ui().release(frame);
    disconnected(frame);
  }

  public boolean released() {
    primary();
    return open.isEmpty();
  }

  @Override
  public void close() {
    primary();
    Checks.require(released(), "Arena still owns menus");
    closed = true;
  }
}

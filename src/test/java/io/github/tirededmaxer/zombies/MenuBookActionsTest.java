package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/**
 * Real arena/menu/book authority and native component data; explicit collision/confirmed UI ports.
 */
public class MenuBookActionsTest {
  final UiRenderer renderer = new UiRenderer(PROFILE);

  static LegacyPacketSender.Frame frame(ArenaEventLoop loop, PlayerSession p) {
    return new LegacyPacketSender.Frame(
        p.id, new UUID(48, 1), loop.matchId(), loop.connectionGeneration(p.id), 1);
  }

  final class MenuPort implements PlayerMenuActions.Port {
    final List<ReasonCode> results = new ArrayList<>();
    final List<UUID> closes = new ArrayList<>();
    Vec3 moved;
    float yaw, pitch, fly;
    int teleports;
    ReasonCode guard = ReasonCode.OK, nativeResult = ReasonCode.OK;

    public ReasonCode guard(LegacyPacketSender.Frame f, UiRenderer.Menu m) {
      return guard;
    }

    public PlayerMenuActions.Size body(PlayerSession p) {
      return new PlayerMenuActions.Size(.6, 1.8);
    }

    public ReasonCode teleport(LegacyPacketSender.Frame f, Vec3 at, float yaw, float pitch) {
      if (nativeResult == ReasonCode.OK) {
        moved = at;
        this.yaw = yaw;
        this.pitch = pitch;
        teleports++;
      }
      return nativeResult;
    }

    public ReasonCode flySpeed(LegacyPacketSender.Frame f, float speed) {
      if (nativeResult == ReasonCode.OK) fly = speed;
      return nativeResult;
    }

    public void close(LegacyPacketSender.Frame f, UUID nonce) {
      closes.add(nonce);
    }

    public void result(UiMenuSessions.Intent i, ReasonCode reason) {
      results.add(reason);
    }
  }

  final class Spectators {
    final TeamMachineIntegrationTest.Fixture f = new TeamMachineIntegrationTest().new Fixture(3);
    final PlayerSession viewer = f.buyer(), target = f.players.get(1);
    final MenuPort port = new MenuPort();
    final UiMenuSessions menus =
        new UiMenuSessions(x -> f.loop.currentConnection(x.viewer, x.connection), () -> ++f.input);
    final PlayerMenuActions actions =
        new PlayerMenuActions(f.loop, menus, f.regions, f.world, port);
    final LegacyPacketSender.Frame frame;

    Spectators() {
      f.to(100);
      f.down(viewer);
      f.life.disconnect(viewer.id, false);
      assertEquals(ReasonCode.OK, f.loop.reconnect(viewer.id, 2));
      frame = frame(f.loop, viewer);
      target.move(f.stand);
    }

    UiMenuSessions.Intent click(UiContent.MenuType type, int slot) {
      List<UiRenderer.Teammate> roster =
          Arrays.asList(null, new UiRenderer.Teammate(target.id, true, "Target", null));
      UiRenderer.Menu m =
          renderer.menu(
              frame,
              "en_us",
              type,
              UUID.randomUUID(),
              1,
              null,
              roster,
              actions.selectedSpeed(frame), "normal");
      menus.open(m);
      return menus.click(frame, m.nonce, 1, slot).get();
    }
  }

  @Test
  public void difficultyUsesActualLeaderGuardAndWaitingSafetyPhase() {
    ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(2, "normal", false);
    MenuPort port = new MenuPort();
    FakeCollisionWorld world = new FakeCollisionWorld();
    RegionGraph regions = new RegionGraph(PROFILE.spatial, world);
    UiMenuSessions menus = new UiMenuSessions(x -> true, () -> ++f.sequence);
    PlayerMenuActions actions = new PlayerMenuActions(f.loop, menus, regions, world, port);
    for (int seat : new int[] {1, 0}) {
      LegacyPacketSender.Frame frame = frame(f.loop, f.players.get(seat));
      UiRenderer.Menu m =
          renderer.menu(
              frame,
              "en_us",
              UiContent.MenuType.DIFFICULTY,
              UUID.randomUUID(),
              1,
              null,
              Collections.emptyList(),
              1,
              f.loop.flow().difficulty());
      assertTrue(m.contents.get(11).lore.contains("\u00a7aSelected"));
      assertTrue(m.contents.get(13).lore.contains("\u00a7eClick to select!"));
      menus.open(m);
      assertTrue(actions.submit(menus.click(frame, m.nonce, 1, 13).get()));
      f.loop.tick();
    }
    assertEquals(Arrays.asList(ReasonCode.NOT_LEADER, ReasonCode.OK), port.results);
    assertEquals("hard", f.loop.flow().difficulty());
    assertEquals(MatchStateMachine.State.WAITING, f.loop.flow().state());
    UiRenderer.Menu selected =
        renderer.menu(
            frame(f.loop, f.players.get(0)),
            "en_us",
            UiContent.MenuType.DIFFICULTY,
            UUID.randomUUID(),
            2,
            null,
            Collections.emptyList(),
            1,
            f.loop.flow().difficulty());
    assertTrue(selected.contents.get(13).lore.contains("\u00a7aSelected"));
    assertTrue(selected.contents.get(11).lore.contains("\u00a7eClick to select!"));
  }

  @Test
  public void leaderCanChangeDifficultyDuringCountdownWithoutRestartingIt() {
    ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(1, "normal", false);
    MenuPort port = new MenuPort();
    FakeCollisionWorld world = new FakeCollisionWorld();
    UiMenuSessions menus = new UiMenuSessions(x -> true, () -> ++f.sequence);
    PlayerMenuActions actions =
        new PlayerMenuActions(f.loop, menus, new RegionGraph(PROFILE.spatial, world), world, port);
    LegacyPacketSender.Frame frame = frame(f.loop, f.players.get(0));
    UiRenderer.Menu m =
        renderer.menu(
            frame,
            "en_us",
            UiContent.MenuType.DIFFICULTY,
            UUID.randomUUID(),
            1,
            null,
            Collections.emptyList(),
            1,
            "normal");
    menus.open(m);
    assertTrue(actions.submit(menus.click(frame, m.nonce, 1, 15).get()));
    assertEquals(ReasonCode.OK, f.loop.flow().start(frame.viewer, f.loop.clock().serviceTick()));
    f.loop.tick();
    assertEquals("rip", f.loop.flow().difficulty());
    assertEquals(Collections.singletonList(ReasonCode.OK), port.results);
    assertEquals(MatchStateMachine.State.COUNTDOWN, f.loop.flow().state());
    assertFalse(f.loop.flow().countdown(399));
    assertTrue(f.loop.flow().countdown(400));
    assertEquals(ReasonCode.WRONG_STATE, f.loop.flow().difficulty(frame.viewer, "normal"));
  }

  @Test
  public void acceptedDifficultyClicksSurviveMenuCloseAndReopenAtCountdownDeadline() {
    ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(1, "normal", false);
    MenuPort port = new MenuPort();
    FakeCollisionWorld world = new FakeCollisionWorld();
    UiMenuSessions menus = new UiMenuSessions(x -> true, () -> ++f.sequence);
    PlayerMenuActions actions =
        new PlayerMenuActions(f.loop, menus, new RegionGraph(PROFILE.spatial, world), world, port);
    LegacyPacketSender.Frame frame = frame(f.loop, f.players.get(0));
    assertEquals(ReasonCode.OK, f.loop.flow().start(frame.viewer, 0));
    while (f.loop.clock().serviceTick() < 399) f.loop.tick();
    for (int slot : new int[] {13, 15}) {
      UiRenderer.Menu menu =
          renderer.menu(frame, "zh_cn", UiContent.MenuType.DIFFICULTY, UUID.randomUUID(), 0,
              null, Collections.emptyList(), 1, f.loop.flow().difficulty());
      menus.open(menu);
      UiMenuSessions.Intent click = menus.click(frame, menu.nonce, 0, slot).get();
      assertTrue(actions.submit(click));
      assertFalse(actions.submit(click)); // One captured click cannot be enqueued twice.
      assertTrue(menus.close(frame, menu.nonce));
    }
    port.guard = ReasonCode.STALE_VIEW; // The closed native window no longer authorizes new input.
    f.loop.tick();
    assertEquals(Arrays.asList(ReasonCode.OK, ReasonCode.OK), port.results);
    assertEquals("rip", f.loop.flow().difficulty());
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, f.loop.flow().state());
    assertEquals(PROFILE.round("rip", 1).scheduledCount,
        f.loop.scheduler().remainingPlanned() + f.loop.scheduler().alive());
    assertEquals(400, f.loop.clock().serviceTick());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void difficultyClickRechecksLeaderAtCommitAfterTheOldLeaderLeaves() {
    ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(2, "normal", false);
    MenuPort port = new MenuPort();
    FakeCollisionWorld world = new FakeCollisionWorld();
    UiMenuSessions menus = new UiMenuSessions(x -> true, () -> ++f.sequence);
    PlayerMenuActions actions =
        new PlayerMenuActions(f.loop, menus, new RegionGraph(PROFILE.spatial, world), world, port);
    LegacyPacketSender.Frame frame = frame(f.loop, f.players.get(0));
    UiRenderer.Menu menu =
        renderer.menu(frame, "en_us", UiContent.MenuType.DIFFICULTY, UUID.randomUUID(), 0,
            null, Collections.emptyList(), 1, "normal");
    menus.open(menu);
    assertTrue(actions.submit(menus.click(frame, menu.nonce, 0, 15).get()));
    f.loop.flow().leaveWaiting(frame.viewer, f.loop.clock().serviceTick());
    f.loop.tick();
    assertEquals(Collections.singletonList(ReasonCode.NOT_LEADER), port.results);
    assertEquals("normal", f.loop.flow().difficulty());
    assertEquals(f.players.get(1).id, f.loop.flow().leader());
    assertEquals(ReasonCode.OK, f.loop.flow().difficultyAllowed(f.players.get(1).id));
    assertEquals(ReasonCode.NOT_LEADER, f.loop.flow().difficultyAllowed(frame.viewer));
  }

  @Test
  public void closeIsNonceScopedAndAnOldQueuedCloseCannotCloseReplacement() {
    Spectators s = new Spectators();
    UiMenuSessions.Intent old = s.click(UiContent.MenuType.TELEPORT, 22);
    assertTrue(s.actions.submit(old));
    UiMenuSessions.Intent next = s.click(UiContent.MenuType.TELEPORT, 22);
    s.f.loop.tick();
    assertTrue(s.port.closes.isEmpty());
    assertTrue(s.menus.current(next.menu));
    assertTrue(s.actions.submit(next));
    s.f.loop.tick();
    assertEquals(Collections.singletonList(next.menu.nonce), s.port.closes);
    assertFalse(s.menus.current(next.menu));
  }

  @Test
  public void spectatorTeleportFollowsCurrentAliveTargetSafeStandWithoutMovingCorpseOrReviving() {
    Spectators s = new Spectators();
    UiMenuSessions.Intent click = s.click(UiContent.MenuType.TELEPORT, 12);
    Vec3 corpse = s.viewer.downAnchor();
    s.target.orientation(110, 25);
    Vec3 target = PROFILE.spatial.interactions.get("team_machine").stand;
    s.target.move(target);
    assertTrue(s.actions.submit(click));
    s.f.loop.tick();
    assertEquals(ReasonCode.OK, s.port.results.get(0));
    assertEquals(target, s.viewer.feet());
    assertEquals(corpse, s.viewer.downAnchor());
    assertEquals(110, s.viewer.yaw(), 0);
    assertEquals(25, s.viewer.pitch(), 0);
    assertEquals(PlayerSession.LifeState.DEAD, s.viewer.life());
    assertEquals(1, s.port.teleports);
  }

  @Test
  public void targetDeathAfterClickRejectsInsteadOfFollowingRosterSlotReplacement() {
    Spectators s = new Spectators();
    UiMenuSessions.Intent click = s.click(UiContent.MenuType.TELEPORT, 12);
    s.f.down(s.target);
    assertTrue(s.actions.submit(click));
    s.f.loop.tick();
    assertEquals(ReasonCode.INVALID_TARGET, s.port.results.get(0));
    assertEquals(0, s.port.teleports);
  }

  @Test
  public void unloadedDestinationAndAllNearbyCandidatesReturnNoSafePosition() {
    Spectators s = new Spectators();
    UiMenuSessions.Intent click = s.click(UiContent.MenuType.TELEPORT, 12);
    int cx = (int) Math.floor(s.target.feet().x / 16),
        cz = (int) Math.floor(s.target.feet().z / 16);
    for (int dx = -2; dx <= 2; dx++)
      for (int dz = -2; dz <= 2; dz++)
        s.f.world.unloaded.add(((long) (cx + dx) << 32) | ((cz + dz) & 0xffffffffL));
    assertTrue(s.actions.submit(click));
    s.f.loop.tick();
    assertEquals(ReasonCode.NO_SAFE_POSITION, s.port.results.get(0));
    assertEquals(0, s.port.teleports);
    assertEquals(PlayerSession.LifeState.DEAD, s.viewer.life());
  }

  @Test
  public void confirmedFlySpeedChangesOnlyOwnSpectatorPreferenceAndRevivalResetsSelection() {
    Spectators s = new Spectators();
    double walk = s.viewer.walkSpeed();
    UiMenuSessions.Intent click = s.click(UiContent.MenuType.SPECTATOR_SETTINGS, 7);
    assertTrue(s.actions.submit(click));
    s.f.loop.tick();
    assertEquals(.4, s.port.fly, 1e-7);
    assertEquals(4, s.actions.selectedSpeed(s.frame));
    assertEquals(walk, s.viewer.walkSpeed(), 0);
    assertEquals(PlayerSession.LifeState.ALIVE, s.target.life());
    assertEquals(
        ReasonCode.OK,
        s.f.life.machineRevive(
            Collections.singletonMap(s.viewer.id, s.f.stand), s.f.loop.clock().simulationTick()));
    assertEquals(1, s.actions.selectedSpeed(s.frame));
  }

  @Test
  public void spectatorControlsStillWorkDuringTechnicalPause() {
    Spectators s = new Spectators();
    s.f.ready = false;
    s.f.loop.tick();
    assertEquals(MatchStateMachine.State.TECHNICAL_PAUSE, s.f.loop.flow().state());
    long tick = s.f.loop.clock().simulationTick();
    assertTrue(s.actions.submit(s.click(UiContent.MenuType.SPECTATOR_SETTINGS, 7)));
    s.f.loop.tick();
    assertEquals(Collections.singletonList(ReasonCode.OK), s.port.results);
    assertEquals(.4, s.port.fly, 1e-7);
    assertEquals(tick, s.f.loop.clock().simulationTick());
    assertTrue(s.actions.submit(s.click(UiContent.MenuType.TELEPORT, 12)));
    s.f.loop.tick();
    assertEquals(ReasonCode.OK, s.port.results.get(1));
    assertEquals(1, s.port.teleports);
    assertEquals(tick, s.f.loop.clock().simulationTick());
    assertEquals(PlayerSession.LifeState.DEAD, s.viewer.life());
  }

  @Test
  public void revivalBeforeQueuedSettingsAndFailedPlatformSetterDoNotCommitPreference() {
    Spectators s = new Spectators();
    UiMenuSessions.Intent click = s.click(UiContent.MenuType.SPECTATOR_SETTINGS, 5);
    assertTrue(s.actions.submit(click));
    s.f.life.machineRevive(
        Collections.singletonMap(s.viewer.id, s.f.stand), s.f.loop.clock().simulationTick());
    s.f.loop.tick();
    assertEquals(ReasonCode.NOT_ALIVE, s.port.results.get(0));
    assertEquals(0, s.port.fly, 0);
    Spectators failed = new Spectators();
    failed.port.nativeResult = ReasonCode.STALE_SESSION;
    assertTrue(failed.actions.submit(failed.click(UiContent.MenuType.SPECTATOR_SETTINGS, 7)));
    failed.f.loop.tick();
    assertEquals(1, failed.actions.selectedSpeed(failed.frame));
    assertEquals(ReasonCode.STALE_SESSION, failed.port.results.get(0));
  }

  @Test
  public void currentFramePlatformGuardRejectsBeforeAnySpectatorMutation() {
    Spectators s = new Spectators();
    s.port.guard = ReasonCode.STALE_SESSION;
    Vec3 before = s.viewer.feet();
    assertTrue(s.actions.submit(s.click(UiContent.MenuType.TELEPORT, 12)));
    s.f.loop.tick();
    assertEquals(before, s.viewer.feet());
    assertEquals(0, s.port.teleports);
    assertEquals(ReasonCode.STALE_SESSION, s.port.results.get(0));
  }

  final class BookPort implements BookController.Port {
    ReasonCode guard = ReasonCode.OK;
    boolean confirmed, failHints;
    int calls;
    final List<UUID> releases = new ArrayList<>();
    final List<Boolean> hints = new ArrayList<>();
    Runnable onHints = () -> {};

    public ReasonCode guard(LegacyPacketSender.Frame frame) {
      return guard;
    }

    public boolean show(BookView book) {
      calls++;
      return confirmed;
    }

    public void hints(LegacyPacketSender.Frame frame, boolean hidden) {
      onHints.run();
      if (failHints) throw new IllegalStateException("projection failed");
      hints.add(hidden);
    }

    public void release(BookView book) {
      releases.add(book.nonce);
    }
  }

  final class Books {
    final ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(1, "normal", false);
    final LegacyPacketSender.Frame frame = frame(f.loop, f.players.get(0));
    final BookPort port = new BookPort();
    final BookController books = new BookController(f.loop, port, () -> ++f.sequence);

    UUID open() {
      assertEquals(ReasonCode.OK, books.open(frame, "en_us"));
      books.tick();
      return books.current(frame).get().nonce;
    }
  }

  @Test
  public void bookOpenWaitsForConfirmedPortAndWrongNonceCannotToggleHints() {
    Books b = new Books();
    UUID nonce = b.open();
    assertFalse(b.books.hide(b.frame, nonce));
    assertEquals(ReasonCode.OCCUPIED, b.books.open(b.frame, "en_us"));
    b.port.confirmed = true;
    b.books.tick();
    assertFalse(b.books.hide(b.frame, UUID.randomUUID()));
    assertTrue(b.books.hide(b.frame, nonce));
    assertFalse(b.books.hidden(b.frame));
    b.f.loop.tick();
    assertTrue(b.books.hidden(b.frame));
    assertTrue(b.books.hide(b.frame, nonce));
    b.f.loop.tick();
    assertFalse(b.books.hidden(b.frame));
    assertEquals(Arrays.asList(true, false), b.port.hints);
  }

  @Test
  public void replacingBookInvalidatesQueuedOldButtonAndStartingMatchClearsHiddenSetting() {
    Books b = new Books();
    b.port.confirmed = true;
    UUID old = b.open();
    assertTrue(b.books.hide(b.frame, old));
    UUID next = b.open();
    b.f.loop.tick();
    assertTrue(b.port.hints.isEmpty());
    assertFalse(b.books.hide(b.frame, old));
    assertTrue(b.books.hide(b.frame, next));
    b.f.loop.tick();
    assertTrue(b.books.hidden(b.frame));
    assertEquals(
        ReasonCode.OK, b.f.loop.flow().start(b.frame.viewer, b.f.loop.clock().serviceTick()));
    for (int i = 0; i < 400; i++) b.f.loop.tick();
    b.books.tick();
    assertFalse(b.books.hidden(b.frame));
    assertFalse(b.books.current(b.frame).isPresent());
    assertEquals(ReasonCode.WRONG_STATE, b.books.open(b.frame, "en_us"));
  }

  @Test
  public void hiddenPreferenceCommitsEvenIfItsLaterProjectionFailsAndDisconnectIsScoped() {
    Books b = new Books();
    b.port.confirmed = true;
    UUID nonce = b.open();
    b.port.failHints = true;
    boolean[] committed = {false};
    b.port.onHints = () -> committed[0] = b.books.hidden(b.frame);
    assertTrue(b.books.hide(b.frame, nonce));
    b.f.loop.tick();
    assertTrue(committed[0]);
    assertFalse(
        b.books.hidden(b.frame)); // The enclosing arena fault exits waiting; no stale hints.
    assertFalse(b.f.faults.isEmpty());
    b.books.disconnected(b.frame.viewer, 99);
    assertTrue(b.books.current(b.frame).isPresent());
    b.books.disconnected(b.frame.viewer, b.frame.connection);
    assertFalse(b.books.current(b.frame).isPresent());
  }

  @Test
  public void twoPageNativeComponentsPreserveBothLanguageColorsHoverAndLocalPageActions() {
    Books b = new Books();
    for (String locale : Arrays.asList("en_us", "zh_cn")) {
      UUID nonce = UUID.randomUUID();
      BookView book = new BookView(PROFILE, b.frame, locale, nonce);
      NBTTagCompound root = NativeUiItems.compound(book);
      NBTTagList pages = root.getCompound("tag").getList("pages", 8);
      assertEquals(2, pages.size());
      assertEquals(nonce.toString(), root.getCompound("tag").getString("zombies.book_nonce"));
      JsonObject page = JsonParser.parseString(pages.getString(0)).getAsJsonObject();
      String json = page.toString();
      assertTrue(json.contains("dark_red"));
      assertTrue(json.contains("\"bold\":true"));
      assertTrue(json.contains("\"underlined\":true"));
      assertTrue(json.contains("/zombies book hide " + nonce));
      assertTrue(json.contains("change_page"));
      assertTrue(json.contains("show_text"));
      assertFalse(json.contains("open_url"));
      assertFalse(json.contains("open_file"));
      assertTrue(pages.getString(1).contains("\"value\":\"1\""));
      assertNotNull(IChatBaseComponent.ChatSerializer.a(pages.getString(0)));
      assertEquals(
          book.item.identity.instance.toString(),
          root.getCompound("tag").getString("zombies.instance"));
    }
  }

  @Test
  public void waitingAndDeadSpectatorsKeepAllNineSlotsWhileDownedSelectionStaysLocked() {
    Books b = new Books();
    PlayerSession p = b.f.players.get(0);
    UiRenderer.Inventory waiting =
        renderer.inventory(b.frame, "en_us", UiContent.InventoryState.WAITING, p);
    assertNull(waiting.contents.get(2));
    for (int slot = 0; slot < 9; slot++)
      assertEquals(slot, UiRenderer.selectedProjection(waiting, slot));
    LifeStateMachine life = life(p);
    life.damage(p.id, 100, 0, 100);
    UiRenderer.Inventory down =
        renderer.inventory(b.frame, "en_us", UiContent.InventoryState.DOWNED, p);
    assertEquals(0, UiRenderer.selectedProjection(down, 1));
    life.disconnect(p.id, false);
    UiRenderer.Inventory dead =
        renderer.inventory(b.frame, "en_us", UiContent.InventoryState.DEAD_SPECTATOR, p);
    assertNull(dead.contents.get(1));
    for (int slot = 0; slot < 9; slot++)
      assertEquals(slot, UiRenderer.selectedProjection(dead, slot));
    assertEquals(dead.selected, UiRenderer.selectedProjection(dead, -1));
    assertEquals(dead.selected, UiRenderer.selectedProjection(dead, 9));
  }

  @Test
  public void bookAndMenuControllersRejectWorkerCalls() throws Exception {
    Books b = new Books();
    AtomicReference<Throwable> failure = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                b.books.open(b.frame, "en_us");
              } catch (Throwable t) {
                failure.set(t);
              }
            });
    worker.start();
    worker.join();
    assertTrue(failure.get() instanceof IllegalArgumentException);
  }
  @Test
  public void wipedPlayersCanUseSpectatorSettingsInTerminalState() {
    Spectators s = new Spectators();
    for (PlayerSession p : s.f.players)
      if (p.life() == PlayerSession.LifeState.ALIVE) s.f.down(p);
    s.f.loop.tick();
    assertEquals(MatchStateMachine.State.LOST, s.f.loop.flow().state());
    UiMenuSessions.Intent click = s.click(UiContent.MenuType.SPECTATOR_SETTINGS, 7);
    assertTrue(s.actions.submit(click));
    s.f.loop.tick();
    assertEquals(ReasonCode.OK, s.port.results.get(0));
    assertEquals(.4, s.port.fly, 1e-7);
    assertEquals(4, s.actions.selectedSpeed(s.frame));
    assertEquals(MatchStateMachine.State.LOST, s.f.loop.flow().state());
  }

}

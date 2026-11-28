package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.netty.buffer.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

public class HudSceneTest {
  static final class Fixture implements ArenaHudScene.Port {
    final ArenaEventLoopTest.Fixture f;
    final HudRenderer renderer = new HudRenderer(DomainFixtures.PROFILE);
    final ArenaHudScene scene;
    final UUID world = new UUID(99, 1);
    final Map<UUID, Frame> frames = new LinkedHashMap<>();
    final Map<UUID, TextCatalog.Value> names = new HashMap<>();
    final List<HudRenderer.View> boards = new ArrayList<>();
    final List<ArenaHudScene.Emission> attempted = new ArrayList<>(),
        delivered = new ArrayList<>(),
        retired = new ArrayList<>();
    final List<Throwable> failures = new ArrayList<>();
    final Set<UUID> repairing = new HashSet<>();
    HudRenderer.View captured;
    int children, queued;
    String locale = "en_us";
    boolean admit = true, failOne;

    Fixture(int players, boolean start) {
      f = new ArenaEventLoopTest().new Fixture(players, "normal", start);
      scene = new ArenaHudScene(f.loop, this);
      for (PlayerSession p : f.players) {
        Frame frame = new Frame(p.id, world, f.loop.matchId(), 1, 1);
        frames.put(p.id, frame);
        names.put(p.id, TextCatalog.Value.plain("P" + p.id.getLeastSignificantBits()));
        scene.attach(frame);
      }
      f.publishAction = () -> scene.publish();
    }

    Frame frame(int index) {
      return frames.get(f.players.get(index).id);
    }

    HudRenderer.View capture(int index) {
      f.publishAction =
          () ->
              captured =
                  renderer.capture(
                      f.loop,
                      frame(index),
                      locale,
                      names,
                      repairing.contains(f.players.get(index).id),
                      children,
                      queued,
                      kills(frame(index).viewer),
                      region(f.players.get(index)));
      f.loop.tick();
      return captured;
    }

    @Override
    public boolean current(Frame frame) {
      return frame.equals(frames.get(frame.viewer));
    }

    @Override
    public String locale(Frame frame) {
      return locale;
    }

    @Override
    public TextCatalog.Value displayName(PlayerSession p) {
      return names.get(p.id);
    }

    @Override
    public boolean repairing(PlayerSession p) {
      return repairing.contains(p.id);
    }

    @Override
    public long kills(UUID player) { return 435; }

    @Override
    public String region(PlayerSession player) { return "power_station"; }

    @Override
    public int childAlive() {
      return children;
    }

    @Override
    public int queuedChildren() {
      return queued;
    }

    @Override
    public boolean sidebar(HudRenderer.View view) {
      if (failOne && view.frame.equals(frame(0)))
        throw new IllegalStateException("projection failure");
      boards.add(view);
      return true;
    }

    @Override
    public boolean send(ArenaHudScene.Emission e) {
      attempted.add(e);
      if (!admit) return false;
      delivered.add(e);
      return true;
    }

    @Override
    public void retire(ArenaHudScene.Emission e) {
      retired.add(e);
    }

    @Override
    public void failed(Frame frame, Throwable error) {
      failures.add(error);
    }

    List<ArenaHudScene.Emission> kind(ArenaHudScene.Kind kind) {
      List<ArenaHudScene.Emission> result = new ArrayList<>();
      for (ArenaHudScene.Emission e : delivered) if (e.kind == kind) result.add(e);
      return result;
    }
  }

  @Test
  public void actualP10CountsAllPlannedAndChildrenWithFrozenValues() {
    Fixture x = new Fixture(2, true);
    x.children = 3;
    x.queued = 4;
    x.f.players.get(0).wallet.credit(12345);
    HudRenderer.View view = x.capture(0);
    assertEquals(
        x.f.loop.scheduler().remainingPlanned() + x.f.loop.scheduler().alive() + 7, view.remaining);
    assertEquals(15, view.lines.size());
    assertTrue(view.lines.get(5).contains("12,345"));
    assertTrue(view.lines.get(3).endsWith(Integer.toString(view.remaining)));
    assertTrue(view.lines.get(10).contains("§aNormal"));
    assertTrue(view.lines.get(5).contains("§612,345"));
    assertTrue(view.lines.get(0).matches("§7\\d{2}/\\d{2}/\\d{2}"));
    assertTrue(view.lines.get(11).matches("§fTime: §a\\d{2}:\\d{2} §fKills: §a435"));
    assertEquals("§fArea: §aPower Station", view.lines.get(12));
    assertTrue(view.lines.get(5).contains(": "));
    x.f.players.get(0).wallet.credit(1);
    assertTrue(view.lines.get(5).contains("12,345"));
    try {
      view.lines.add("bad");
      fail();
    } catch (UnsupportedOperationException expected) {
    }
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void chineseNamesShortenOnlyNamesWithoutSplittingUnicodeOrNumbers() {
    Fixture x = new Fixture(2, true);
    x.locale = "zh_cn";
    x.names.put(
        x.f.players.get(0).id,
        TextCatalog.Value.styled("&b[VIP]&d" + String.join("", Collections.nCopies(25, "😀"))));
    HudRenderer.View view = x.capture(0);
    String row = view.lines.get(5);
    assertTrue(row.contains("…"));
    assertTrue(row.contains("§6"));
    SidebarLine split = SidebarLine.split(row);
    assertTrue(split.prefix.length() <= 16 && split.suffix.length() <= 16);
    assertTrue(view.lines.get(10).contains("普通"));
    assertEquals("§f区域： §a发电站", view.lines.get(12));
    assertEquals("0.1", HudRenderer.seconds(1));
    assertEquals("0.2", HudRenderer.seconds(3));
    assertEquals("107374182.4", HudRenderer.seconds(Integer.MAX_VALUE));
  }

  @Test
  public void disconnectedRowsRetainRosterSeatAndAdoptedColors() {
    Fixture x = new Fixture(3, true);
    x.f.loop.disconnect(x.f.players.get(1).id, false);
    HudRenderer.View view = x.capture(0);
    assertTrue(view.lines.get(6).contains("P2"));
    assertTrue(view.lines.get(6).contains("§cQUIT"));
    assertTrue(view.lines.get(7).contains("P3"));
    assertEquals("", view.lines.get(8));
  }

  @Test
  public void actionbarArbitratesStatusesWithoutAmmoCounter() {
    Fixture x = new Fixture(3, true);
    PlayerSession a = x.f.players.get(0), b = x.f.players.get(1);
    a.loadout.select(1);
    assertEquals(HudRenderer.Channel.EMPTY, x.capture(0).channel);
    assertEquals("", x.capture(0).actionbar);
    x.f.to(70);
    x.f.life.damage(b.id, 100, 0, x.f.loop.clock().simulationTick());
    b.setSneaking(false);
    a.setSneaking(true);
    assertEquals(ReasonCode.OK, x.f.life.attemptRescue(a.id, x.f.loop.clock().simulationTick()));
    x.repairing.add(a.id);
    HudRenderer.View rescue = x.capture(0);
    assertEquals(HudRenderer.Channel.RESCUE, rescue.channel);
    assertTrue(rescue.actionbar.contains("P2"));
    assertEquals(HudRenderer.Channel.DOWNED, x.capture(1).channel);
    x.f.life.cancelRescue(a.id, "rescue.cancelled");
    assertEquals(HudRenderer.Channel.REPAIR, x.capture(0).channel);
    x.repairing.clear();
    io.github.tirededmaxer.zombies.weapon.WeaponInstance w = a.loadout.selectedWeapon();
    assertEquals(ReasonCode.OK, w.fire(x.f.loop.clock().simulationTick(), false));
    assertEquals(HudRenderer.Channel.EMPTY, x.capture(0).channel);
    assertEquals("", x.capture(0).actionbar);
    assertEquals(ReasonCode.OK, w.beginReload(x.f.loop.clock().simulationTick()));
    assertEquals(HudRenderer.Channel.RELOAD, x.capture(0).channel);
    a.loadout.select(6);
    assertEquals(HudRenderer.Channel.EMPTY, x.capture(0).channel);
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void deadAndTerminalBranchesNeverPretendToHaveAmmo() {
    Fixture x = new Fixture(3, true);
    x.f.to(70);
    x.f.life.damage(x.f.players.get(1).id, 100, 0, x.f.loop.clock().simulationTick());
    for (int i = 0; i < 501; i++) x.f.loop.tick();
    assertEquals(HudRenderer.Channel.DEAD, x.capture(1).channel);
    x.f.loop.flow().abort(x.f.loop.clock().serviceTick(), x.f.loop.clock().simulationTick());
    HudRenderer.View terminal = x.capture(0);
    assertEquals(HudRenderer.Channel.EMPTY, terminal.channel);
    assertEquals(0, terminal.remaining);
  }

  @Test
  public void oneHudOwnerRefreshesBoardAtTenTicksAndEmptyOnlyOnce() {
    Fixture x = new Fixture(1, false);
    for (int i = 0; i < 21; i++) x.f.loop.tick();
    assertEquals(3, x.boards.size());
    assertEquals(1, x.kind(ArenaHudScene.Kind.ACTIONBAR).size());
    assertEquals("", x.kind(ArenaHudScene.Kind.ACTIONBAR).get(0).text);
    long simulationTick = x.f.loop.clock().simulationTick();
    x.locale = "zh_cn";
    x.scene.actionbarNotice(x.frame(0), "practice/hit", "practice.hit", Collections.emptyMap(), 20);
    x.f.loop.tick();
    List<ArenaHudScene.Emission> bars = x.kind(ArenaHudScene.Kind.ACTIONBAR);
    assertEquals("§c命中！", bars.get(bars.size() - 1).text);
    for (int i = 0; i < 20; i++) x.f.loop.tick();
    bars = x.kind(ArenaHudScene.Kind.ACTIONBAR);
    assertEquals("", bars.get(bars.size() - 1).text);
    assertEquals(simulationTick, x.f.loop.clock().simulationTick());
    assertTrue(x.f.faults.isEmpty());
  }

  @Test
  public void pendingHitNoticeIsSettledThenClearedOnceEvenIfNoticeAlreadyExpired() {
    Fixture x = new Fixture(2, false);
    x.scene.actionbarNotice(x.frame(0), "practice/hit", "practice.hit", Collections.emptyMap(), 2);
    x.admit = false;
    x.f.loop.tick();
    ArenaHudScene.Emission pending = x.attempted.get(0);
    x.f.loop.tick();
    assertSame(pending, x.attempted.get(2));
    x.admit = true;
    x.f.loop.tick();
    List<ArenaHudScene.Emission> bars = x.kind(ArenaHudScene.Kind.ACTIONBAR);
    assertSame(pending, bars.get(0));
    assertEquals("", bars.get(1).text);
    assertNotEquals(pending.id, bars.get(1).id);
    int count = bars.size();
    for (int i = 0; i < 10; i++) x.f.loop.tick();
    assertEquals(count, x.kind(ArenaHudScene.Kind.ACTIONBAR).size());
  }

  @Test
  public void committedChatRetriesExactIdentityAndRejectsConflictingReuse() {
    Fixture x = new Fixture(1, false);
    Map<String, TextCatalog.Value> c =
        Collections.singletonMap("round", TextCatalog.Value.plain("2"));
    x.scene.chat(x.frame(0), "clear2", "round.cleared", c);
    x.scene.chat(x.frame(0), "clear2", "round.cleared", c);
    try {
      x.scene.chat(x.frame(0), "clear2", "match.technical_abort", Collections.emptyMap());
      fail();
    } catch (IllegalArgumentException expected) {
    }
    x.admit = false;
    x.f.loop.tick();
    ArenaHudScene.Emission pending = x.attempted.get(1);
    x.admit = true;
    x.f.loop.tick();
    assertEquals(1, x.kind(ArenaHudScene.Kind.CHAT).size());
    assertSame(pending, x.kind(ArenaHudScene.Kind.CHAT).get(0));
  }

  @Test
  public void openedDoorBroadcastHasIdenticalChatAndSubtitleForEachViewer() {
    for(String locale:Arrays.asList("en_us","zh_cn")) {
      Fixture x = new Fixture(2, false);
      x.locale=locale;
      Map<String,TextCatalog.Value> context=new HashMap<>();
      context.put("prefix",TextCatalog.Value.styled(""));
      context.put("displayName",TextCatalog.Value.plain("DoorOpener"));
      context.put("doorName",TextCatalog.Value.plain("Library"));
      for(int i=0;i<2;i++)x.scene.doorOpened(x.frame(i),"door-receipt",1,context);
      x.f.loop.tick();
      assertEquals(2,x.kind(ArenaHudScene.Kind.CHAT).size());
      assertEquals(2,x.kind(ArenaHudScene.Kind.TITLE).size());
      for(ArenaHudScene.Emission chat:x.kind(ArenaHudScene.Kind.CHAT)) {
        ArenaHudScene.Emission title=x.kind(ArenaHudScene.Kind.TITLE).stream()
            .filter(e->e.frame.equals(chat.frame)).findFirst().get();
        assertEquals(chat.text,title.subtitle);
        assertTrue(title.text.trim().isEmpty());
        assertEquals(3,LegacyHudPort.packets(title).size());
      }
    }
  }

  @Test
  public void titlePriorityAndSequencePreserveChatAndUseExactNativePackets() throws Exception {
    Fixture x = new Fixture(1, false);
    Map<String, TextCatalog.Value> c =
        Collections.singletonMap("round", TextCatalog.Value.plain("30"));
    x.scene.title(x.frame(0), "round", ArenaHudScene.Priority.ROUND, 100, "Round", null, c);
    x.scene.title(
        x.frame(0), "loss", ArenaHudScene.Priority.TERMINAL, 101, "TitleLoose", "SubTitleLoose", c);
    x.scene.title(
        x.frame(0), "win", ArenaHudScene.Priority.TERMINAL, 102, "TitleWin", "SubTitleWin", c);
    x.scene.chat(x.frame(0), "clear", "round.cleared", c);
    x.f.loop.tick();
    List<ArenaHudScene.Emission> titles = x.kind(ArenaHudScene.Kind.TITLE);
    assertEquals(1, titles.size());
    ArenaHudScene.Emission e = titles.get(0);
    assertEquals("title/win", e.id);
    assertEquals(100, e.stay);
    List<Packet<?>> packets = LegacyHudPort.packets(e);
    assertEquals(3, packets.size());
    ByteBuf buffer = Unpooled.buffer();
    try {
      packets.get(0).b(new PacketDataSerializer(buffer));
      PacketDataSerializer reader = new PacketDataSerializer(buffer);
      assertEquals(
          PacketPlayOutTitle.EnumTitleAction.TIMES,
          reader.a(PacketPlayOutTitle.EnumTitleAction.class));
      assertEquals(5, reader.readInt());
      assertEquals(100, reader.readInt());
      assertEquals(10, reader.readInt());
      assertEquals(0, reader.readableBytes());
    } finally {
      buffer.release();
    }
    assertEquals(1, x.kind(ArenaHudScene.Kind.CHAT).size());
    x.scene.title(x.frame(0), "late", ArenaHudScene.Priority.ROUND, 999, "Round", null, c);
    x.f.loop.tick();
    assertEquals(1, x.kind(ArenaHudScene.Kind.TITLE).size());
  }

  @Test
  public void newerTitleRetiresUnknownOfferInsteadOfPlayingOldQueueAfterwards() {
    Fixture x = new Fixture(1, false);
    Map<String, TextCatalog.Value> c =
        Collections.singletonMap("round", TextCatalog.Value.plain("1"));
    x.scene.title(x.frame(0), "round", ArenaHudScene.Priority.ROUND, 1, "Round", null, c);
    x.admit = false;
    x.f.loop.tick();
    ArenaHudScene.Emission old = x.attempted.get(1);
    x.scene.title(
        x.frame(0),
        "down",
        ArenaHudScene.Priority.DOWNED,
        2,
        "KnockedDownTitle",
        null,
        Collections.singletonMap("displayName", TextCatalog.Value.plain("P1")));
    x.admit = true;
    x.f.loop.tick();
    assertTrue(x.retired.contains(old));
    assertEquals(1, x.kind(ArenaHudScene.Kind.TITLE).size());
    assertEquals("title/down", x.kind(ArenaHudScene.Kind.TITLE).get(0).id);
  }

  @Test
  public void retiredWorldFrameNeverPublishesIntoReplacementAndOldDetachIsHarmless() {
    Fixture x = new Fixture(1, false);
    Frame old = x.frame(0);
    x.admit = false;
    x.f.loop.tick();
    Frame replacement = new Frame(old.viewer, new UUID(99, 2), old.match, 1, 2);
    x.frames.put(old.viewer, replacement);
    x.scene.attach(replacement);
    x.scene.detach(old);
    assertEquals(1, x.retired.size());
    x.admit = true;
    x.f.loop.tick();
    for (ArenaHudScene.Emission e : x.delivered) assertEquals(replacement, e.frame);
    assertEquals(replacement, x.boards.get(x.boards.size() - 1).frame);
  }

  @Test
  public void oneViewerProjectionFailureDoesNotPreventAnotherViewerOrChangeAuthority() {
    Fixture x = new Fixture(2, true);
    x.failOne = true;
    x.f.loop.tick();
    assertEquals(1, x.failures.size());
    assertEquals(1, x.boards.size());
    assertEquals(x.frame(1), x.boards.get(0).frame);
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, x.f.loop.flow().state());
    assertTrue(x.f.faults.isEmpty());
    x.failOne = false;
    x.f.loop.tick();
    assertEquals(2, x.boards.size());
    assertEquals(x.frame(0), x.boards.get(1).frame);
  }

  @Test
  public void waitingCountdownTransitionsToNativeFifteenRowGameBoard() {
    Fixture x = new Fixture(1, false);
    assertEquals(ReasonCode.OK, x.f.loop.flow().start(x.f.players.get(0).id, 0));
    SidebarProjectionTest.Sink sink = new SidebarProjectionTest.Sink();
    LegacySidebar nativeBoard = new LegacySidebar("transition", sink);
    for (int i = 0; i < 412; i++) {
      HudRenderer.View view = x.capture(0);
      assertTrue(nativeBoard.update(view.serviceTick, view.title, view.lines));
    }
    assertEquals(MatchStateMachine.State.ROUND_ACTIVE, x.captured.matchState);
    assertEquals(15, x.captured.lines.size());
    assertTrue(x.captured.lines.get(2).contains("Round 1"));
    assertTrue(x.captured.lines.get(11).contains("Kills:"));
    assertTrue(x.failures.toString(), x.failures.isEmpty());
    assertTrue(x.f.faults.toString(), x.f.faults.isEmpty());
    assertTrue(nativeBoard.close());
  }

  @Test
  public void sidebarFailureDoesNotSuppressRoundTitleOrChat() {
    Fixture x = new Fixture(1, true);
    x.failOne = true;
    Map<String, TextCatalog.Value> context = Collections.singletonMap("round", TextCatalog.Value.plain("1"));
    x.scene.title(x.frame(0), "round", ArenaHudScene.Priority.ROUND, 1, "Round", null, context);
    x.scene.chat(x.frame(0), "abort", "match.technical_abort", Collections.emptyMap());
    x.f.loop.tick();
    assertEquals(1, x.failures.size());
    assertEquals(1, x.kind(ArenaHudScene.Kind.TITLE).size());
    assertEquals(1, x.kind(ArenaHudScene.Kind.CHAT).size());
  }

  @Test
  public void p10AndWorkerGuardsRejectUnscheduledPublishing() throws Exception {
    Fixture x = new Fixture(1, false);
    try {
      x.scene.publish();
      fail();
    } catch (IllegalArgumentException expected) {
    }
    AtomicReference<Throwable> failure = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                x.scene.attach(x.frame(0));
              } catch (Throwable e) {
                failure.set(e);
              }
            });
    worker.start();
    worker.join();
    assertTrue(failure.get() instanceof IllegalArgumentException);
  }

  @Test
  public void nativeChatAndActionbarRetainExactColorsAndDistinctPositions() throws Exception {
    Fixture x = new Fixture(1, false);
    x.scene.chat(x.frame(0), "abort", "match.technical_abort", Collections.emptyMap());
    x.f.loop.tick();
    for (ArenaHudScene.Emission e : x.delivered) {
      if (e.kind == ArenaHudScene.Kind.TITLE) continue;
      ByteBuf buffer = Unpooled.buffer();
      try {
        LegacyHudPort.packets(e).get(0).b(new PacketDataSerializer(buffer));
        PacketDataSerializer reader = new PacketDataSerializer(buffer);
        String json = reader.c(32767);
        assertEquals(e.text, IChatBaseComponent.ChatSerializer.a(json).getText());
        assertEquals(e.kind == ArenaHudScene.Kind.CHAT ? 0 : 2, reader.readUnsignedByte());
        assertEquals(0, reader.readableBytes());
      } finally {
        buffer.release();
      }
    }
  }

  @Test
  public void delayedDownedBarCannotHideLaterDeathReminder() {
    Fixture x = new Fixture(3, true);
    x.f.to(70);
    PlayerSession victim = x.f.players.get(1);
    x.f.life.damage(victim.id, 100, 0, x.f.loop.clock().simulationTick());
    x.admit = false;
    x.f.loop.tick();
    ArenaHudScene.Emission pending = null;
    for (ArenaHudScene.Emission e : x.attempted)
      if (e.frame.equals(x.frame(1)) && e.text.contains("YOU WILL DIE")) pending = e;
    assertNotNull(pending);
    for (int i = 0; i < 501; i++) x.f.loop.tick();
    assertEquals(PlayerSession.LifeState.DEAD, victim.life());
    x.admit = true;
    int start = x.delivered.size();
    x.f.loop.tick();
    List<ArenaHudScene.Emission> recent = new ArrayList<>();
    for (int i = start; i < x.delivered.size(); i++)
      if (x.delivered.get(i).frame.equals(x.frame(1))) recent.add(x.delivered.get(i));
    assertEquals(2, recent.size());
    assertSame(pending, recent.get(0));
    assertTrue(recent.get(1).text.contains("RESPAWN NEXT ROUND"));
  }
}

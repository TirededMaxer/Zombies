package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static org.junit.Assert.*;

import com.mojang.authlib.GameProfile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.player.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Actual life authority/native data plus explicit visibility ports, never a Bukkit/MC instance. */
public class PlayerVisibilityTest {
  private static final class Visibility implements PlayerVisibilityLeases.Port {
    final UUID actor = UUID.randomUUID(), viewer = UUID.randomUUID();
    final ClientChunkTracker tracker = new ClientChunkTracker((t, b) -> {});
    final ClientChunkTracker.Ticket first =
        tracker.open(ClientChunkTrackerTest.frame(viewer, UUID.randomUUID(), 1));
    final PlayerVisibilityLeases leases = new PlayerVisibilityLeases(this);
    Object token = new Object();
    boolean bound = true,
        visible = true,
        valid = true,
        protectedActor,
        hideAck = true,
        showAck = true,
        settled = true;
    int hides, shows, releases;
    Runnable onHide = () -> {};

    public boolean current(LegacyPacketSender.Frame frame) {
      return valid;
    }

    public Object subject(LegacyPacketSender.Frame frame, UUID actor) {
      return bound ? token : null;
    }

    public boolean visible(LegacyPacketSender.Frame frame, UUID actor, Object subject) {
      return visible;
    }

    public boolean hide(
        LegacyPacketSender.Frame frame, UUID actor, Object subject, boolean preserveRealTab) {
      hides++;
      visible = false;
      onHide.run();
      return hideAck;
    }

    public boolean show(LegacyPacketSender.Frame frame, UUID actor, Object subject) {
      if (token != subject) return true; // Native adapter never shows a replacement target session.
      shows++;
      if (showAck) visible = true;
      return showAck;
    }

    public boolean externallyProtected(LegacyPacketSender.Frame frame, UUID actor) {
      return protectedActor;
    }

    public boolean settle(LegacyPacketSender.Frame frame, UUID actor) {
      return settled;
    }

    public void released(LegacyPacketSender.Frame frame, UUID actor) {
      releases++;
    }

    boolean acquire(Object owner) {
      return leases.acquire(first.frame, owner, actor);
    }

    boolean release(Object owner) {
      return leases.release(first.frame, owner, actor);
    }
  }

  @Test
  public void bodyCullingReleasesOnlyBodyLeaseWhileLifeLeaseKeepsRealActorHidden() {
    Visibility v = new Visibility();
    Object life = new Object();
    assertTrue(v.acquire(life));
    assertTrue(v.acquire(v.first));
    assertFalse(v.visible);
    assertEquals(1, v.leases.relations());
    assertTrue(v.release(v.first));
    assertEquals(0, v.shows);
    assertFalse(v.visible);
    assertTrue(v.release(life));
    assertTrue(v.visible);
    assertEquals(1, v.shows);
    assertEquals(0, v.leases.relations());
    assertTrue(v.release(life));
    assertEquals(1, v.shows);
  }

  @Test
  public void preexistingHiddenAndCurrentExternalProtectionAreNeverRevealed() {
    Visibility v = new Visibility();
    v.visible = false;
    assertTrue(v.acquire(v.first));
    assertTrue(v.release(v.first));
    assertEquals(0, v.shows);
    assertFalse(v.visible);
    v.visible = true;
    assertTrue(v.acquire(v.first));
    v.protectedActor = true;
    assertTrue(v.release(v.first));
    assertEquals(0, v.shows);
    assertFalse(v.visible);
    assertEquals(0, v.leases.relations());
  }

  @Test
  public void externalRevealDuringOwnedConcealmentUpdatesUnderlyingVisibility() {
    Visibility v = new Visibility();
    v.visible = false;
    assertTrue(v.acquire(v.first));
    v.visible = true;
    assertTrue(v.acquire(v.first));
    assertFalse(v.visible);
    assertTrue(v.release(v.first));
    assertTrue(v.visible);
    assertEquals(1, v.shows);
  }

  @Test
  public void failedHideAndShowKeepExactCleanupOwnerAndSettlePendingEffectsFirst() {
    Visibility v = new Visibility();
    v.hideAck = false;
    assertFalse(v.acquire(v.first));
    assertEquals(1, v.leases.relations());
    assertFalse(v.visible);
    v.settled = false;
    assertFalse(v.release(v.first));
    assertEquals(0, v.shows);
    v.settled = true;
    v.showAck = false;
    assertFalse(v.release(v.first));
    assertEquals(1, v.shows);
    assertTrue(v.release(new Object()));
    assertEquals(1, v.shows); // Cannot steal another retry.
    v.showAck = true;
    assertTrue(v.leases.releaseOwner(v.first.frame, v.first));
    assertEquals(0, v.leases.relations());
    assertTrue(v.visible);
  }

  @Test
  public void throwingHideCannotLoseItsRegisteredLease() {
    Visibility v = new Visibility();
    v.onHide =
        () -> {
          throw new IllegalStateException("native side effect before failure");
        };
    assertThrows(IllegalStateException.class, () -> v.acquire(v.first));
    assertEquals(1, v.leases.relations());
    assertTrue(v.release(v.first));
    assertEquals(1, v.shows);
  }

  @Test
  public void oldWorldLeaseReleaseCannotReleaseNewWorldOrNewConnectionOwner() {
    Visibility v = new Visibility();
    assertTrue(v.acquire(v.first));
    ClientChunkTracker.Ticket second =
        v.tracker.open(ClientChunkTrackerTest.frame(v.viewer, UUID.randomUUID(), 1));
    assertTrue(v.leases.acquire(second.frame, second, v.actor));
    assertTrue(v.leases.release(second.frame, v.first, v.actor));
    assertEquals(0, v.shows);
    ClientChunkTracker.Ticket reconnect =
        v.tracker.open(ClientChunkTrackerTest.frame(v.viewer, UUID.randomUUID(), 2));
    assertThrows(
        IllegalArgumentException.class, () -> v.leases.release(reconnect.frame, second, v.actor));
    v.leases.disconnected(v.viewer, 1);
    assertEquals(0, v.shows);
    assertEquals(0, v.leases.relations());
  }

  @Test
  public void targetReconnectIsNotRevealedByAnOldTargetsCleanup() {
    Visibility v = new Visibility();
    assertTrue(v.acquire(v.first));
    v.token = new Object();
    v.visible = true;
    assertTrue(v.release(v.first));
    assertEquals(0, v.shows);
    assertTrue(v.visible);
    assertTrue(v.acquire(v.first));
    Object life = new Object();
    assertTrue(v.acquire(life));
    assertTrue(v.release(v.first));
    assertFalse(v.visible);
    assertTrue(v.release(life));
    assertTrue(v.visible);
    assertEquals(1, v.shows);
  }

  @Test
  public void retainedOfflineBodyCannotKeepHidingAnActorWhoMovedOutOfThisMatch() {
    Visibility v = new Visibility();
    assertTrue(v.acquire(v.first));
    v.bound = false;
    assertTrue(v.acquire(v.first));
    assertTrue(v.visible);
    assertEquals(1, v.shows);
    assertEquals(
        1, v.leases.relations()); // Logical body owner persists, but no foreign native hide.
    v.bound = true;
    assertTrue(v.acquire(v.first));
    assertFalse(v.visible);
    assertTrue(v.release(v.first));
    assertTrue(v.visible);
    assertEquals(2, v.shows);
  }

  @Test
  public void invalidFrameOwnerThreadAndReentrancyCannotTouchNativeState() throws Exception {
    Visibility v = new Visibility();
    v.valid = false;
    assertFalse(v.acquire(v.first));
    assertEquals(0, v.hides);
    assertEquals(0, v.leases.relations());
    v.valid = true;
    v.onHide = () -> assertThrows(IllegalArgumentException.class, () -> v.release(v.first));
    assertTrue(v.acquire(v.first));
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread t =
        new Thread(
            () -> {
              try {
                v.release(v.first);
              } catch (Throwable e) {
                error.set(e);
              }
            });
    t.start();
    t.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
  }

  private static List<DataWatcher.WatchableObject> values(PacketPlayOutEntityMetadata packet)
      throws Exception {
    java.lang.reflect.Field field = packet.getClass().getDeclaredField("b");
    field.setAccessible(true);
    @SuppressWarnings("unchecked")
    List<DataWatcher.WatchableObject> result =
        (List<DataWatcher.WatchableObject>) field.get(packet);
    return result;
  }

  private static Object value(PacketPlayOutEntityMetadata packet, int index) throws Exception {
    for (DataWatcher.WatchableObject row : values(packet)) if (row.a() == index) return row.b();
    return null;
  }

  private static byte[] encode(Packet<?> packet) throws Exception {
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
    try {
      packet.b(data);
      byte[] bytes = new byte[data.readableBytes()];
      data.readBytes(bytes);
      return bytes;
    } finally {
      data.release();
    }
  }

  @Test
  public void selfMaskOnlyAddsInvisibilityAndKeepsSkinHealthAbsorptionAndOriginalPacket()
      throws Exception {
    Map<Integer, Object> data = new TreeMap<>();
    data.put(0, (byte) 0x1B);
    data.put(6, 15F);
    data.put(10, (byte) 127);
    data.put(17, 3F);
    PacketPlayOutEntityMetadata source =
        LegacyPacketFactory.metadata(
            123, LegacyPacketFactory.watcher(LegacyPacketFactory.Role.PLAYER, data));
    byte[] before = encode(source);
    PacketPlayOutEntityMetadata masked = LegacyPlayerMetadataMask.conceal(source, 123);
    assertNotSame(source, masked);
    assertEquals((byte) 0x3B, value(masked, 0));
    assertEquals(15F, value(masked, 6));
    assertEquals((byte) 127, value(masked, 10));
    assertEquals(3F, value(masked, 17));
    assertArrayEquals(before, encode(source));
    values(source).get(0).a((byte) 0);
    assertEquals((byte) 0x3B, value(masked, 0));
    PacketPlayOutEntityMetadata decoded = new PacketPlayOutEntityMetadata();
    PacketDataSerializer wire = new PacketDataSerializer(Unpooled.wrappedBuffer(encode(masked)));
    try {
      decoded.a(wire);
      assertEquals(0, wire.readableBytes());
      assertEquals((byte) 0x3B, value(decoded, 0));
    } finally {
      wire.release();
    }
  }

  @Test
  public void selfMaskIgnoresOtherIdsAndPartialMetadataWithoutFlags() throws Exception {
    PacketPlayOutEntityMetadata source =
        LegacyPacketFactory.metadata(
            12,
            LegacyPacketFactory.watcher(
                LegacyPacketFactory.Role.PLAYER, Collections.singletonMap(6, 20F)));
    assertSame(source, LegacyPlayerMetadataMask.conceal(source, 12));
    assertSame(source, LegacyPlayerMetadataMask.conceal(source, 13));
    java.lang.reflect.Field field = source.getClass().getDeclaredField("b");
    field.setAccessible(true);
    field.set(source, Arrays.asList(new DataWatcher.WatchableObject(2, 0, 3)));
    assertThrows(
        IllegalArgumentException.class, () -> LegacyPlayerMetadataMask.conceal(source, 12));
  }

  private static LegacyCorpseView appearance(PlayerSession p, boolean quit) {
    boolean aliveQuit = quit && p.life() == PlayerSession.LifeState.ALIVE;
    return new LegacyCorpseView(
        new GameProfile(p.id, "nativeActor"),
        aliveQuit ? p.deathGeneration() + 1 : p.deathGeneration(),
        aliveQuit ? p.feet() : p.downAnchor(),
        aliveQuit ? p.yaw() : p.downYaw(),
        aliveQuit ? p.pitch() : p.downPitch(),
        (byte) 127,
        Arrays.asList(null, null, null, null, null));
  }

  @Test
  public void actualLifeDownDeathAndOfflineKeepOneCaptureUntilRoundCleanup() {
    PlayerSession p = player(1, new Vec3(1, 66, 1));
    p.orientation(45, 10);
    LifeStateMachine life = life(p);
    AtomicInteger captures = new AtomicInteger();
    LegacyCorpseScene scene =
        new LegacyCorpseScene(
            UUID.randomUUID(),
            UUID.randomUUID(),
            life,
            actor -> {
              captures.incrementAndGet();
              return appearance(actor, false);
            });
    scene.update(1, true);
    life.damage(p.id, 100, 0, 60);
    scene.update(1, true);
    LegacyCorpseView first = scene.bodies().iterator().next();
    p.orientation(100, 30);
    for (long t = 61; t <= 560; t++) life.tick(t);
    assertEquals(PlayerSession.LifeState.DEAD, p.life());
    scene.update(1, true);
    life.disconnect(p.id, true);
    scene.update(1, true);
    assertSame(first, scene.bodies().iterator().next());
    assertEquals(1, captures.get());
    scene.update(2, true);
    assertTrue(scene.bodies().isEmpty());
    scene.update(2, true);
    assertTrue(scene.bodies().isEmpty());
    // The supported admin round command can move backwards as well as forwards.
    scene.update(1, true);
    assertTrue(scene.bodies().isEmpty());
    assertEquals(1, captures.get());
  }

  @Test
  public void reviveRemovesBodyAndLaterDownGetsNewGenerationAndCapture() {
    PlayerSession p = player(1, new Vec3(1, 66, 1));
    LifeStateMachine life = life(p);
    LegacyCorpseScene scene =
        new LegacyCorpseScene(
            UUID.randomUUID(), UUID.randomUUID(), life, actor -> appearance(actor, false));
    life.damage(p.id, 100, 0, 60);
    scene.update(1, true);
    LegacyCorpseView first = scene.bodies().iterator().next();
    assertEquals(
        ReasonCode.OK, life.machineRevive(Collections.singletonMap(p.id, new Vec3(2, 66, 2)), 61));
    scene.update(1, true);
    assertTrue(scene.bodies().isEmpty());
    life.damage(p.id, 100, 0, 121);
    scene.update(1, true);
    LegacyCorpseView next = scene.bodies().iterator().next();
    assertEquals(first.downGeneration + 1, next.downGeneration);
    assertNotEquals(first.feet, next.feet);
    assertFalse(scene.current(first));
    assertTrue(scene.current(next));
    scene.update(1, false);
    assertTrue(scene.bodies().isEmpty());
    scene.update(1, true);
    assertTrue(scene.bodies().isEmpty());
  }

  @Test
  public void livingQuitFreezesBeforeHandleLossAndDoesNotReuseRevivedDownGeneration() {
    PlayerSession p = player(1, new Vec3(1, 66, 1));
    LifeStateMachine life = life(p);
    LegacyCorpseScene scene =
        new LegacyCorpseScene(
            UUID.randomUUID(),
            UUID.randomUUID(),
            life,
            actor -> {
              fail("must not sample disconnected inventory");
              return null;
            });
    LegacyCorpseView quit = appearance(p, true);
    scene.prepareQuit(p, quit);
    life.disconnect(p.id, false);
    scene.update(1, true);
    assertSame(quit, scene.bodies().iterator().next());
    assertEquals(1, p.deathGeneration());
    assertEquals(ReasonCode.OK, life.reconnect(p.id));
    assertEquals(
        ReasonCode.OK, life.machineRevive(Collections.singletonMap(p.id, new Vec3(5, 66, 5)), 60));
    scene.update(1, true);
    p.orientation(90, -10);
    LegacyCorpseView again = appearance(p, true);
    scene.prepareQuit(p, again);
    life.disconnect(p.id, false);
    scene.update(1, true);
    assertEquals(2, p.deathGeneration());
    assertEquals(new Vec3(5, 66, 5), p.downAnchor());
    assertSame(again, scene.bodies().iterator().next());
  }

  @Test
  public void sceneRejectsMissingQuitCaptureAndProtectsLifeIndependentOfBodyRange() {
    PlayerSession p = player(1, new Vec3(1, 66, 1));
    LifeStateMachine life = life(p);
    Visibility visibility = new Visibility();
    LegacyCorpseScene scene =
        new LegacyCorpseScene(
            visibility.first.frame.match,
            UUID.randomUUID(),
            life,
            actor -> appearance(actor, false));
    life.damage(p.id, 100, 0, 60);
    scene.update(1, true);
    assertTrue(scene.protectLife(visibility.first.frame, visibility.leases, true));
    assertFalse(visibility.visible);
    assertTrue(scene.releaseLife(visibility.first.frame, visibility.leases));
    assertTrue(visibility.visible);
    PlayerSession uncaptured = player(2, new Vec3(1, 66, 1));
    life.add(uncaptured);
    life.disconnect(uncaptured.id, false);
    assertThrows(IllegalArgumentException.class, () -> scene.update(1, true));
  }

  @Test
  public void corpseRangeUsesExactThreeDimensionalSphereAroundFrozenFeet() {
    Vec3 down = new Vec3(1, 66, 1);
    assertTrue(BukkitCorpseAccess.withinRange(new Vec3(49, 66, 1), down));
    assertTrue(BukkitCorpseAccess.withinRange(new Vec3(1, 114, 1), down));
    assertFalse(BukkitCorpseAccess.withinRange(new Vec3(49.00001, 66, 1), down));
    assertFalse(BukkitCorpseAccess.withinRange(new Vec3(49, 66.05, 1), down));
  }

  @Test
  public void realArenaP10CapturesBeforeGhostInventoryAndClearsAfterActualMachineRevival() {
    ArenaEventLoopTest.Fixture f = new ArenaEventLoopTest().new Fixture(2, "normal");
    PlayerSession p = f.players.get(0);
    f.to(p.invulnerableUntil());
    LegacyCorpseScene scene =
        new LegacyCorpseScene(
            f.loop.matchId(), UUID.randomUUID(), f.life, actor -> appearance(actor, false));
    Visibility v = new Visibility();
    f.publishAction =
        () -> {
          assertEquals(
              io.github.tirededmaxer.zombies.match.ArenaEventLoop.Phase.P10, f.loop.phase());
          assertTrue(scene.publish(f.loop, Collections.emptyMap(), v.leases, true));
        };
    f.combatAction = () -> f.life.damage(p.id, 100, 0, f.loop.clock().simulationTick());
    f.loop.tick();
    assertEquals(1, scene.bodies().size());
    f.combatAction = null;
    assertEquals(
        ReasonCode.OK,
        f.life.machineRevive(
            Collections.singletonMap(p.id, p.downAnchor()), f.loop.clock().simulationTick()));
    f.loop.tick();
    assertTrue(scene.bodies().isEmpty());
    assertTrue(f.faults.isEmpty());
  }

  @Test
  public void nativeRealTabDisplayKeepsRichStyleAndIsDefensiveAgainstLaterMutation()
      throws Exception {
    ChatComponentText display = new ChatComponentText("native");
    display.setChatModifier(new ChatModifier().setColor(EnumChatFormat.GOLD).setBold(true));
    display.addSibling(new ChatComponentText(" suffix"));
    LegacyPacketFactory.PlayerInfo info =
        LegacyPacketFactory.PlayerInfo.nativeDisplay(
            new GameProfile(UUID.randomUUID(), "actor"),
            WorldSettings.EnumGamemode.ADVENTURE,
            17,
            display);
    Packet<?> first =
        LegacyPacketFactory.playerInfo(
            PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
            Collections.singletonList(info));
    byte[] before = encode(first);
    display.getChatModifier().setColor(EnumChatFormat.RED);
    display.addSibling(new ChatComponentText(" changed"));
    assertArrayEquals(
        before,
        encode(
            LegacyPacketFactory.playerInfo(
                PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
                Collections.singletonList(info))));
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.wrappedBuffer(before));
    try {
      assertEquals(
          PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
          data.a(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.class));
      data.e();
      data.g();
      data.c(16);
      assertEquals(0, data.e());
      data.e();
      data.e();
      assertTrue(data.readBoolean());
      String json = IChatBaseComponent.ChatSerializer.a(data.d());
      assertTrue(json.contains("gold"));
      assertTrue(json.contains("bold"));
      assertFalse(json.contains("changed"));
    } finally {
      data.release();
    }
  }
}

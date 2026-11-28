package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.definition.PowerupContent.Kind;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.netty.buffer.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

public class StatusSceneTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;

  private static long seed(Kind kind) {
    for (long s = 0; s < 500; s++)
      if (DeterministicRandom.stream(s, "powerup").nextInt(3) == kind.ordinal()) return s;
    throw new AssertionError();
  }

  private static final class Fixture
      implements ArenaStatusScene.Bindings, LegacyViewerResources.Port {
    final TeamMachineIntegrationTest.Fixture f;
    final PowerupController powers;
    final ClientChunkTracker chunks = new ClientChunkTracker((t, b) -> {});
    final ClientChunkTracker.Ticket ticket;
    final LegacyViewerResources resources;
    final ArenaStatusScene scene;
    final Map<ClientChunkTracker.Ticket, LegacyViewerResources> table = new LinkedHashMap<>();
    final AtomicInteger ids = new AtomicInteger(200);
    final List<Packet<?>> packets = new ArrayList<>();
    final List<Throwable> faults = new ArrayList<>();
    Vec3 feet = new Vec3(0, 64, 0);
    boolean allow = true, admitted = true;

    Fixture(Kind kind) {
      f = new TeamMachineIntegrationTest().new Fixture(2, seed(kind));
      powers = f.economy.powerups();
      ticket =
          chunks.open(
              new LegacyPacketSender.Frame(f.buyer().id, new UUID(77, 1), f.loop.matchId(), 1, 1));
      resources = new LegacyViewerResources(ticket, chunks, this, "zstatus", ids::getAndIncrement);
      table.put(ticket, resources);
      scene = new ArenaStatusScene(f.loop, f.combat, powers, this);
      f.statusPublish = () -> scene.publish(table);
    }

    void load(Vec3 p) throws Exception {
      chunks.observed(
          ticket,
          new NativeChunkPackets()
              .snapshot(
                  ClientChunkTrackerTest.single(
                      (int) Math.floor(p.x / 16), (int) Math.floor(p.z / 16), true, 1, 10496)));
    }

    void pickup() {
      f.reachRound(3, 407);
      long primary =
          f.combat.mobs().entries().stream()
              .filter(
                  e ->
                      e.plan.origin
                          == io.github.tirededmaxer.zombies.mob.MobLifecycleService.Origin.PRIMARY)
              .findFirst()
              .get()
              .plan
              .id;
      f.combatAction =
          () -> {
            f.combatAction = null;
            assertTrue(f.combat.spell(f.buyer().id, primary));
          };
      f.loop.tick();
      PowerupController.Drop d =
          powers.drops().stream()
              .filter(q -> q.state == PowerupController.State.AVAILABLE)
              .findFirst()
              .get();
      f.buyer().move(d.position);
      f.loop.tick();
      assertEquals(
          PowerupController.State.CLAIMED,
          powers.drops().stream().filter(q -> q.id == d.id).findFirst().get().state);
    }

    Hostile boss() {
      f.reachRound(10, 1000);
      return f.combat.mobs().hostiles().values().stream()
          .filter(h -> h.definition.boss())
          .findFirst()
          .get();
    }

    long count(Class<?> type) {
      return packets.stream().filter(type::isInstance).count();
    }

    @Override
    public boolean current(ClientChunkTracker.Ticket t) {
      return t == ticket && allow;
    }

    @Override
    public String locale(ClientChunkTracker.Ticket t) {
      return "en_us";
    }

    @Override
    public Vec3 feet(ClientChunkTracker.Ticket t) {
      return feet;
    }

    @Override
    public void failed(ClientChunkTracker.Ticket t, Throwable error) {
      faults.add(error);
    }

    @Override
    public boolean send(ClientChunkTracker.Ticket t, Packet<?> packet) {
      assertSame(ticket, t);
      if (!admitted) return false;
      ByteBuf b = Unpooled.buffer();
      try {
        packet.b(new PacketDataSerializer(b));
      } catch (Exception e) {
        throw new AssertionError(e);
      } finally {
        b.release();
      }
      packets.add(packet);
      return true;
    }

    @Override
    public void cancelTasks(ClientChunkTracker.Ticket t, LegacyViewerResources.Key key) {}
  }

  private static Hostile boss(String name, int round) {
    MobDefinition d = P.mobs.get(name);
    Vec3 feet = new Vec3(0, 64, 0);
    return new Hostile(
        12,
        d,
        d.attributes(round, 3, 1, 1, 1, false),
        false,
        feet,
        new Bounds(new Vec3(-.4, 64, -.4), new Vec3(.4, 66.2, .4)));
  }

  private static void inject(PowerupController powers, String key, long value) throws Exception {
    Field field = PowerupController.class.getDeclaredField(key);
    field.setAccessible(true);
    field.setLong(powers, value);
  }

  @Test
  public void actualPickupProducesImmutableBuffSnapshotAndNativeWitherAtViewerFeet()
      throws Exception {
    Fixture x = new Fixture(Kind.DOUBLE_GOLD);
    x.pickup();
    long now = x.f.loop.clock().simulationTick();
    List<PowerupController.Buff> buffs = x.powers.activeBuffs(now);
    assertEquals(1, buffs.size());
    assertEquals(Kind.DOUBLE_GOLD, buffs.get(0).kind);
    assertEquals(600, buffs.get(0).duration);
    assertEquals(1, buffs.get(0).generation);
    try {
      buffs.clear();
      fail();
    } catch (UnsupportedOperationException expected) {
    }
    StatusRenderer.Model model =
        new StatusRenderer(P).buff(x.f.loop.matchId(), "zh_cn", x.feet, buffs, now);
    assertEquals(x.feet.y - 16, model.at.y, 0);
    assertEquals(LegacyPacketFactory.Role.WITHER, model.type);
    assertTrue(model.name.contains("§6"));
    assertTrue(model.name.contains("双倍金币"));
    assertEquals(1, model.fraction, 0);
    assertTrue(model.fraction > 0);
    model.nativeView();
    ByteBuf b = Unpooled.buffer();
    try {
      LegacyPacketFactory.living(
              200,
              LegacyPacketFactory.Role.WITHER,
              model.at,
              0,
              0,
              0,
              new Vec3(0, 0, 0),
              model.metadata())
          .b(new PacketDataSerializer(b));
      PacketDataSerializer r = new PacketDataSerializer(b);
      assertEquals(200, r.e());
      assertEquals(64, r.readUnsignedByte());
      r.readInt();
      assertEquals((int) Math.floor(model.at.y * 32), r.readInt());
      r.readInt();
      r.skipBytes(3 + 6);
      List<DataWatcher.WatchableObject> values = DataWatcher.b(r);
      Map<Integer, Object> watcher = new HashMap<>();
      for (DataWatcher.WatchableObject w : values) watcher.put(w.a(), w.b());
      assertEquals((byte) 0x20, watcher.get(0));
      assertEquals(model.name, watcher.get(2));
      assertEquals((float) (300 * model.fraction), (Float) watcher.get(6), 0);
      assertEquals((byte) 0, watcher.get(3));
      for (int i = 17; i <= 19; i++) assertEquals(0, watcher.get(i));
      assertEquals(881, watcher.get(20));
      for (float partial : new float[] {0, .5F, 1})
        assertTrue(Math.abs(2F - ((Integer) watcher.get(20) - partial) / 440F) < .00228F);
      assertEquals(0, r.readableBytes());
    } finally {
      b.release();
    }
  }

  @Test
  public void simultaneousBuffsShareFullBarAndExpireIndependently() throws Exception {
    Fixture x = new Fixture(Kind.INSTA_KILL);
    x.pickup();
    long now = x.f.loop.clock().simulationTick();
    // Explicit authority fixture for coexistence/refresh; real pickup is covered above and before
    // this injection.
    inject(x.powers, "instaEnd", now + 100);
    inject(x.powers, "goldEnd", now + 100);
    inject(x.powers, "goldGeneration", 3);
    StatusRenderer renderer = new StatusRenderer(P);
    StatusRenderer.Model tie =
        renderer.buff(x.f.loop.matchId(), "en_us", x.feet, x.powers.activeBuffs(now), now);
    assertTrue(tie.name.contains("Double Gold"));
    assertTrue(tie.name.contains("Insta Kill"));
    assertTrue(tie.name.contains(" | ") || tie.name.contains("§7| §r"));
    assertEquals(1, tie.fraction, 0);
    inject(x.powers, "goldEnd", now + 600);
    inject(x.powers, "goldGeneration", 4);
    StatusRenderer.Model first =
        renderer.buff(x.f.loop.matchId(), "en_us", x.feet, x.powers.activeBuffs(now), now);
    assertTrue(first.name.contains("Insta Kill"));
    assertTrue(first.name.contains("Double Gold"));
    assertEquals(1, first.fraction, 0);
    StatusRenderer.Model refreshed =
        renderer.buff(
            x.f.loop.matchId(), "en_us", x.feet, x.powers.activeBuffs(now + 100), now + 100);
    assertTrue(refreshed.name.contains("Double Gold"));
    assertFalse(refreshed.name.contains("Insta Kill"));
    assertEquals(1, refreshed.fraction, 0);
    inject(x.powers, "instaEnd", 0);
    StatusRenderer.Model full =
        renderer.buff(x.f.loop.matchId(), "en_us", x.feet, x.powers.activeBuffs(now), now);
    assertEquals(1, full.fraction, 0);
    assertEquals(4, full.sourceGeneration);
  }

  @Test
  public void buffsExpireExclusivelyAndMaxAmmoHasNoCountdown() {
    Fixture x = new Fixture(Kind.MAX_AMMO);
    x.pickup();
    long picked = x.f.loop.clock().simulationTick();
    assertTrue(x.powers.activeBuffs(picked).isEmpty());
    assertTrue(x.powers.activeBuffs(picked + 60).isEmpty());
    Fixture timed = new Fixture(Kind.INSTA_KILL);
    timed.pickup();
    long end = timed.powers.instaEnd();
    assertEquals(1, timed.powers.activeBuffs(end - 1).size());
    assertTrue(timed.powers.activeBuffs(end).isEmpty());
    timed.powers.terminate(end - 1);
    assertTrue(timed.powers.activeBuffs(end - 1).isEmpty());
  }

  @Test
  public void allBossBarsUseTwentyRedPipesAndGrayBracketsWithActualHealthAndSphere() {
    assertEquals("12.1", StatusRenderer.health(12.05));
    assertEquals("12", StatusRenderer.health(12.04));
    assertEquals("0.1", StatusRenderer.health(.05));
    StatusRenderer r = new StatusRenderer(P);
    UUID match = new UUID(7, 1);
    for (String name : Arrays.asList("Bombie", "Inferno", "The Broodmother")) {
      Hostile h = boss(name, name.equals("Bombie") ? 10 : name.equals("Inferno") ? 20 : 30);
      StatusRenderer.Model model = r.boss(match, "en_us", new Vec3(32, 64, 0), h);
      assertNotNull(model);
      assertEquals(66.55, model.at.y, 1e-9);
      assertEquals("§8[§c||||||||||||||||||||§8]", model.name);
      assertEquals(1, model.fraction, 0);
      assertNull(r.boss(match, "en_us", new Vec3(32, 64.01, 0), h));
      model.nativeView();
    }
  }

  @Test
  public void unknownChunksDoNotAllocateAndKnownBuffExpiresWithConfirmedDestroy() throws Exception {
    Fixture x = new Fixture(Kind.INSTA_KILL);
    x.pickup();
    assertEquals(200, x.ids.get());
    x.load(x.feet);
    x.f.loop.tick();
    assertEquals(201, x.ids.get());
    assertEquals(1, x.count(PacketPlayOutSpawnEntityLiving.class));
    long end = x.powers.instaEnd();
    while (x.f.loop.clock().simulationTick() < end) x.f.loop.tick();
    x.f.loop.tick();
    assertEquals(0, x.count(PacketPlayOutEntityDestroy.class));
    Packet<?> cleared = x.packets.get(x.packets.size() - 1);
    assertTrue(cleared instanceof PacketPlayOutEntityMetadata);
    ByteBuf bytes = Unpooled.buffer();
    try {
      cleared.b(new PacketDataSerializer(bytes));
      new PacketDataSerializer(bytes).e();
      Map<Integer, Object> metadata = new HashMap<>();
      for (DataWatcher.WatchableObject value : DataWatcher.b(new PacketDataSerializer(bytes)))
        metadata.put(value.a(), value.b());
      assertTrue(((String) metadata.get(2)).contains("0.0s"));
      assertTrue(((String) metadata.get(2)).contains("Insta"));
      assertEquals(300F, (Float) metadata.get(6), 0);
    } finally {
      bytes.release();
    }
    x.f.loop.tick();
    x.f.loop.tick();
    assertEquals(1, x.count(PacketPlayOutEntityDestroy.class));
    assertTrue(x.faults.isEmpty());
  }

  @Test
  public void bossExitAndReentryUsesNewDisplayGenerationAndLogicalId() throws Exception {
    Fixture x = new Fixture(Kind.MAX_AMMO);
    Hostile h = x.boss();
    x.feet = h.feet();
    x.load(x.feet);
    x.f.loop.tick();
    long born = x.count(PacketPlayOutSpawnEntityLiving.class);
    assertEquals(1, born);
    int oldNext = x.ids.get();
    x.feet = h.feet().add(new Vec3(40, 0, 0));
    x.f.loop.tick();
    assertEquals(1, x.count(PacketPlayOutEntityDestroy.class));
    x.feet = h.feet();
    x.f.loop.tick();
    assertEquals(2, x.count(PacketPlayOutSpawnEntityLiving.class));
    assertEquals(oldNext + 1, x.ids.get());
    assertTrue(x.faults.toString(), x.faults.isEmpty());
  }

  @Test
  public void pendingSpawnRetiresBeforeRangeReentryAndDoesNotLeakDuplicateIds() throws Exception {
    Fixture x = new Fixture(Kind.MAX_AMMO);
    Hostile h = x.boss();
    x.feet = h.feet();
    x.load(x.feet);
    x.admitted = false;
    x.f.loop.tick();
    assertEquals(201, x.ids.get());
    x.feet = h.feet().add(new Vec3(40, 0, 0));
    x.f.loop.tick();
    x.feet = h.feet();
    x.f.loop.tick();
    assertEquals(201, x.ids.get());
    x.admitted = true;
    x.f.loop.tick();
    assertEquals(202, x.ids.get());
    assertEquals(1, x.count(PacketPlayOutEntityDestroy.class));
    assertEquals(2, x.count(PacketPlayOutSpawnEntityLiving.class));
    assertTrue(x.faults.isEmpty());
  }

  @Test
  public void terminalClearsStatusWhileForeignResourcesAndOtherRolesStayOwned() throws Exception {
    Fixture x = new Fixture(Kind.INSTA_KILL);
    x.pickup();
    x.load(x.feet);
    x.f.loop.tick();
    x.f.loop.flow().abort(x.f.loop.clock().serviceTick(), x.f.loop.clock().simulationTick());
    x.f.loop.tick();
    x.f.loop.tick();
    x.f.loop.tick();
    assertEquals(1, x.count(PacketPlayOutEntityDestroy.class));
    assertFalse(x.resources.fullyReleased());
    assertTrue(x.scene.detach(x.ticket));
    assertTrue(x.faults.isEmpty());
  }

  @Test
  public void originalScopeRemovalRetainsPendingResponsibilityAndRetries() throws Exception {
    Fixture x = new Fixture(Kind.INSTA_KILL);
    x.pickup();
    x.load(x.feet);
    x.f.loop.tick();
    x.admitted = false;
    assertFalse(x.scene.detach(x.ticket));
    assertEquals(0, x.count(PacketPlayOutEntityDestroy.class));
    x.admitted = true;
    assertTrue(x.scene.detach(x.ticket));
    assertEquals(1, x.count(PacketPlayOutEntityDestroy.class));
  }

  @Test
  public void committedBossDeathRemovesOnlyItsProjection() throws Exception {
    Fixture x = new Fixture(Kind.MAX_AMMO);
    Hostile h = x.boss();
    x.feet = h.feet();
    x.load(x.feet);
    x.f.loop.tick();
    assertEquals(1, x.count(PacketPlayOutSpawnEntityLiving.class));
    x.f.combatAction =
        () -> {
          x.f.combatAction = null;
          assertTrue(x.f.combat.spell(x.f.buyer().id, h.id));
        };
    x.f.loop.tick();
    assertFalse(h.alive());
    assertEquals(1, x.count(PacketPlayOutEntityDestroy.class));
    assertNull(x.resources.interaction(200));
    assertTrue(x.faults.toString(), x.faults.isEmpty());
  }

  @Test
  public void downedBodyHasFixedDecorationsAndLiveRedCountdown() {
    Fixture x = new Fixture(Kind.MAX_AMMO);
    for (int i = 0; i < 61; i++) x.f.loop.tick();
    x.f.life.damage(x.f.buyer().id, 1000, 0, x.f.loop.clock().simulationTick());
    assertEquals(io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.DOWNED, x.f.buyer().life());
    StatusRenderer renderer = new StatusRenderer(P);
    List<StatusRenderer.Model> models = renderer.downed(x.f.loop.matchId(), "zh_cn", x.f.buyer().feet(), x.f.buyer());
    assertEquals(4, models.size());
    assertEquals("§e" + String.join("", Collections.nCopies(15, "■")), models.get(0).name);
    assertEquals(models.get(0).name, models.get(2).name);
    assertEquals("§e§l按住SHIFT救援队友！", models.get(1).name);
    assertEquals("§c25.0s", models.get(3).name);
    assertTrue(models.get(0).at.y > models.get(3).at.y);
    assertTrue(renderer.downed(x.f.loop.matchId(), "zh_cn", x.f.buyer().feet().add(new Vec3(49,0,0)), x.f.buyer()).isEmpty());
    TextCatalog text = new TextCatalog(P);
    Map<String, TextCatalog.Value> values = new HashMap<>();
    values.put("prefix", TextCatalog.Value.styled(""));
    values.put("displayName", TextCatalog.Value.styled("&7Alice"));
    values.put("area", TextCatalog.Value.plain("旅馆"));
    values.put("name", TextCatalog.Value.plain("僵尸"));
    values.put("time", TextCatalog.Value.plain("25"));
    assertEquals("§7Alice§f§e在§a旅馆§e被§7僵尸§e击倒了！你有§c25秒§e可以救援他们！", text.render("Revive", "zh_cn", values));
    assertEquals("§7Alice§f§7在§a旅馆§7里被击倒！", text.render("downed.subtitle", "zh_cn", values));
  }

  @Test
  public void p10GuardRejectsOutOfOrderPublicationWithoutSending() {
    Fixture x = new Fixture(Kind.MAX_AMMO);
    assertThrows(IllegalArgumentException.class, () -> x.scene.publish(x.table));
    assertTrue(x.packets.isEmpty());
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Explicit live-block/confirmed-output fixture; never reads or writes a Minecraft world. */
public class VirtualBedOverlayTest {
  private static final class PlainItem extends Item {
    PlainItem() {
      super();
    }
  }

  @Test
  public void fiveUnregisteredNativeItemStacksKeepDeepNBTAndIgnoreLaterInventoryMutations() {
    // Item/ItemStack wildcard-data fixture32767 bypasses live material filtering. No registry
    // bootstrap, normal registered material/data wire proof, Entity or World.
    List<ItemStack> equipped = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      ItemStack item = new ItemStack(new PlainItem(), 1, 32767);
      NBTTagCompound tag = new NBTTagCompound();
      tag.setByteArray("opaque", new byte[] {1, 2, (byte) i});
      NBTTagCompound skull = new NBTTagCompound();
      skull.setString("texture", "signed-skin-" + i);
      tag.set("SkullOwner", skull);
      item.setTag(tag);
      equipped.add(item);
    }
    LegacyCorpseView view =
        new LegacyCorpseView(
            new GameProfile(UUID.randomUUID(), "real"),
            2,
            new Vec3(0, 66, 0),
            0,
            0,
            (byte) 127,
            equipped);
    for (ItemStack item : equipped) {
      item.count = 20;
      item.getTag().getCompound("SkullOwner").setString("texture", "spectator");
    }
    equipped.clear();
    for (int i = 0; i < 5; i++) {
      ItemStack captured = view.equipment(i);
      assertEquals(1, captured.count);
      assertEquals(32767, captured.getData());
      assertEquals(
          "signed-skin-" + i, captured.getTag().getCompound("SkullOwner").getString("texture"));
      assertArrayEquals(new byte[] {1, 2, (byte) i}, captured.getTag().getByteArray("opaque"));
      captured.getTag().setByteArray("opaque", new byte[] {9});
      assertArrayEquals(
          new byte[] {1, 2, (byte) i}, view.equipment(i).getTag().getByteArray("opaque"));
    }
  }

  @Test
  public void viewerResourceTeardownWaitsForItsAttachedBedsAndRejectsForeignScope() {
    Fixture f = new Fixture();
    LegacyViewerResources.Port display =
        new LegacyViewerResources.Port() {
          public boolean current(ClientChunkTracker.Ticket t) {
            return true;
          }

          public boolean send(ClientChunkTracker.Ticket t, Packet<?> p) {
            return true;
          }

          public void cancelTasks(ClientChunkTracker.Ticket t, LegacyViewerResources.Key key) {}
        };
    LegacyViewerResources resources =
        new LegacyViewerResources(
            f.ticket, f.tracker, display, "zbedowner", new AtomicInteger(1000)::getAndIncrement);
    resources.attachBeds(f.overlay);
    Fixture other = new Fixture();
    assertThrows(IllegalArgumentException.class, () -> resources.attachBeds(other.overlay));
    assertTrue(f.overlay.acquire(1, f.layout.blocks));
    f.denyAll = true;
    assertFalse(resources.close());
    assertFalse(resources.fullyReleased());
    f.denyAll = false;
    assertTrue(resources.close());
    assertTrue(resources.fullyReleased());
    assertTrue(f.overlay.closed());
  }

  private static final class Fixture implements VirtualBlockOverlay.Port {
    final ClientChunkTracker tracker = new ClientChunkTracker((t, b) -> {});
    final ClientChunkTracker.Ticket ticket =
        tracker.open(ClientChunkTrackerTest.frame(UUID.randomUUID(), UUID.randomUUID(), 1));
    final VirtualBedLayout layout = new VirtualBedLayout(new Vec3(1.25, 66, 1.25), 0);
    final Map<BlockPos, LegacyBlockState> live = new HashMap<>();
    final Set<BlockPos> unknown = new HashSet<>(), forbidden = new HashSet<>();
    final List<LegacyBlockState> accepted = new ArrayList<>(), offered = new ArrayList<>();
    final VirtualBlockOverlay overlay = new VirtualBlockOverlay(ticket, this);
    boolean current = true, denyAll;
    int calls, denyAt = -1, reads;
    Runnable afterAck = () -> {};

    @Override
    public boolean current(ClientChunkTracker.Ticket t) {
      return t == ticket && current;
    }

    @Override
    public boolean known(ClientChunkTracker.Ticket t, BlockPos p) {
      return !unknown.contains(p);
    }

    @Override
    public boolean permitted(ClientChunkTracker.Ticket t, BlockPos p) {
      return !forbidden.contains(p);
    }

    @Override
    public LegacyBlockState live(ClientChunkTracker.Ticket t, BlockPos p) {
      reads++;
      return live.getOrDefault(p, new LegacyBlockState(p, 1, 0));
    }

    @Override
    public boolean send(ClientChunkTracker.Ticket t, LegacyBlockState state) {
      offered.add(state);
      if (++calls == denyAt || denyAll) return false;
      accepted.add(state);
      Runnable action = afterAck;
      afterAck = () -> {};
      action.run();
      return true;
    }
  }

  @Test
  public void yawQuadrantsNegativeFeetAndPackedBoundsUseExactTwoPartBeds() {
    for (double yaw : new double[] {0, 90, 180, 270, -90, 360, 45, -45}) {
      VirtualBedLayout bed = new VirtualBedLayout(new Vec3(-.1, 66.75, -16.01), yaw);
      assertEquals(new BlockPos(-1, 64, -17), bed.foot);
      assertEquals(bed.direction, bed.blocks.get(0).data);
      assertEquals(bed.direction | 12, bed.blocks.get(1).data);
      assertEquals(1, Math.abs(bed.foot.x - bed.head.x) + Math.abs(bed.foot.z - bed.head.z));
      assertThrows(UnsupportedOperationException.class, () -> bed.blocks.clear());
    }
    assertThrows(IllegalArgumentException.class, () -> new VirtualBedLayout(new Vec3(0, 1, 0), 0));
    assertThrows(
        IllegalArgumentException.class, () -> new VirtualBedLayout(new Vec3(33554431, 66, 0), 270));
    assertThrows(
        IllegalArgumentException.class, () -> new VirtualBedLayout(new Vec3(0, 66, 0), Double.NaN));
  }

  @Test
  public void wholePairPreflightRejectsUnknownTileAndConflictingOrientationWithNoPartialLease() {
    Fixture f = new Fixture();
    f.unknown.add(f.layout.head);
    assertFalse(f.overlay.acquire(1, f.layout.blocks));
    assertEquals(0, f.overlay.cells());
    assertEquals(0, f.calls);
    f.unknown.clear();
    f.forbidden.add(f.layout.head);
    assertFalse(f.overlay.acquire(1, f.layout.blocks));
    assertEquals(0, f.overlay.cells());
    f.forbidden.clear();
    assertTrue(f.overlay.acquire(1, f.layout.blocks));
    VirtualBedLayout conflicting = new VirtualBedLayout(new Vec3(1.25, 66, 1.25), 90);
    assertFalse(f.overlay.acquire(2, conflicting.blocks));
    assertFalse(f.overlay.ready(2));
    assertEquals(2, f.calls);
    assertThrows(
        IllegalArgumentException.class,
        () -> f.overlay.acquire(3, Arrays.asList(f.layout.blocks.get(0), f.layout.blocks.get(0))));
  }

  @Test
  public void sharingIdenticalPairDoesNotResendOrRestoreUntilLastOwnerAndUsesLatestWorld() {
    Fixture f = new Fixture();
    assertTrue(f.overlay.acquire(1, f.layout.blocks));
    assertTrue(f.overlay.acquire(2, f.layout.blocks));
    assertEquals(2, f.calls);
    assertTrue(f.overlay.release(1));
    assertEquals(2, f.calls);
    assertTrue(f.overlay.ready(2));
    f.live.put(f.layout.foot, new LegacyBlockState(f.layout.foot, 5, 2));
    f.live.put(f.layout.head, new LegacyBlockState(f.layout.head, 20, 0));
    assertTrue(f.overlay.release(2));
    assertEquals(4, f.calls);
    assertEquals(0, f.overlay.cells());
    assertEquals(f.live.get(f.layout.foot), f.accepted.get(2));
    assertEquals(f.live.get(f.layout.head), f.accepted.get(3));
    int before = f.calls;
    assertTrue(f.overlay.release(2));
    assertEquals(before, f.calls);
  }

  @Test
  public void offeredBedAndRestoreFailuresStayPendingAcrossRepeatedReleaseAndLiveChanges() {
    Fixture f = new Fixture();
    f.denyAt = 1;
    assertFalse(f.overlay.acquire(1, f.layout.blocks));
    assertFalse(f.overlay.ready(1));
    assertTrue(f.overlay.flush());
    assertTrue(f.overlay.ready(1));
    assertEquals(2, f.accepted.size());
    f.denyAll = true;
    assertFalse(f.overlay.release(1));
    assertFalse(f.overlay.release(1));
    assertEquals(2, f.overlay.cells());
    f.live.put(f.layout.foot, new LegacyBlockState(f.layout.foot, 4, 0));
    f.live.put(f.layout.head, new LegacyBlockState(f.layout.head, 5, 1));
    f.denyAll = false;
    assertTrue(f.overlay.release(1));
    assertEquals(0, f.overlay.cells());
    // Confirm old offered restore first, then send the newer actual state rather than a stale
    // cache.
    assertTrue(f.accepted.contains(new LegacyBlockState(f.layout.foot, 1, 0)));
    assertEquals(f.live.get(f.layout.foot), f.accepted.get(f.accepted.size() - 3));
    assertEquals(f.live.get(f.layout.head), f.accepted.get(f.accepted.size() - 1));
  }

  @Test
  public void fullPartialAndPhysicalBlockUpdatesInvalidateSentStateAndRequireReprojection()
      throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.overlay.acquire(1, f.layout.blocks));
    NativeChunkPackets decoder = new NativeChunkPackets();
    f.overlay.chunkChanged(
        f.ticket, decoder.snapshot(ClientChunkTrackerTest.single(0, 0, false, 1, 10240)).columns);
    assertFalse(f.overlay.ready(1));
    assertTrue(f.overlay.flush());
    assertEquals(4, f.calls);
    f.overlay.terrainChanged(f.ticket, Collections.singletonList(f.layout.foot));
    assertFalse(f.overlay.ready(1));
    assertTrue(f.overlay.flush());
    assertEquals(5, f.calls);
    f.denyAt = f.calls + 1;
    f.overlay.terrainChanged(f.ticket, Collections.singletonList(f.layout.foot));
    assertFalse(f.overlay.flush());
    f.overlay.chunkChanged(
        f.ticket, decoder.snapshot(ClientChunkTrackerTest.single(0, 0, true, 1, 10496)).columns);
    int before = f.calls;
    assertTrue(f.overlay.flush());
    assertEquals(before + 3, f.calls); // Stale offered foot ACK, fresh foot and fresh head.
  }

  @Test
  public void unknownColumnsAndOldTicketsDoNotReadWorldAndAbandonNeverSendsOldRestores() {
    Fixture f = new Fixture();
    assertTrue(f.overlay.acquire(1, f.layout.blocks));
    ClientChunkTracker.Ticket old = f.tracker.open(f.ticket.frame);
    f.overlay.terrainChanged(old, Collections.singletonList(f.layout.foot));
    assertTrue(f.overlay.ready(1));
    f.unknown.add(f.layout.foot);
    f.unknown.add(f.layout.head);
    int before = f.calls;
    assertFalse(f.overlay.release(1));
    assertEquals(before, f.calls);
    assertEquals(0, f.reads);
    f.current = false;
    assertFalse(f.overlay.close());
    f.overlay.abandon();
    assertTrue(f.overlay.closed());
    assertEquals(0, f.overlay.cells());
    assertEquals(before, f.calls);
  }

  @Test
  public void closeRetriesAndForeignThreadAndReentrantMutationCannotAlterReferences()
      throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.overlay.acquire(1, f.layout.blocks));
    f.denyAll = true;
    assertFalse(f.overlay.close());
    assertFalse(f.overlay.closed());
    f.denyAll = false;
    assertTrue(f.overlay.close());
    assertTrue(f.overlay.closed());
    Fixture g = new Fixture();
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                g.overlay.acquire(1, g.layout.blocks);
              } catch (Throwable e) {
                error.set(e);
              }
            });
    worker.start();
    worker.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    g.afterAck = () -> assertThrows(IllegalArgumentException.class, () -> g.overlay.release(1));
    assertTrue(g.overlay.acquire(1, g.layout.blocks));
    assertTrue(g.overlay.ready(1));
  }

  @Test
  public void corpseSkinSignaturePoseAndEpochIdentityAreFrozenWithoutAccountQueries()
      throws Exception {
    UUID actor = UUID.randomUUID();
    GameProfile source = new GameProfile(actor, "real");
    source.getProperties().put("textures", new Property("textures", "skin", "signature"));
    source.getProperties().put("not_copied", new Property("not_copied", "extra"));
    LegacyCorpseView view =
        new LegacyCorpseView(
            source,
            7,
            new Vec3(1.25, 66, 1.25),
            45,
            10,
            (byte) 127,
            Arrays.asList(null, null, null, null, null));
    source.getProperties().clear();
    Fixture f = new Fixture();
    GameProfile fake = view.profile(f.ticket);
    assertNotEquals(actor, fake.getId());
    assertEquals(16, fake.getName().length());
    assertEquals(1, fake.getProperties().size());
    Property texture = fake.getProperties().get("textures").iterator().next();
    assertEquals("skin", texture.getValue());
    assertEquals("signature", texture.getSignature());
    fake.getProperties().clear();
    assertEquals(1, view.profile(f.ticket).getProperties().size());
    assertEquals(new Vec3(1.25, 66.05, 1.25), view.body);
    assertEquals(7, view.downGeneration);
    ClientChunkTracker.Ticket next = f.tracker.open(f.ticket.frame);
    assertNotEquals(view.fakeUuid(f.ticket), view.fakeUuid(next));
    PacketPlayOutNamedEntitySpawn packet =
        LegacyPacketFactory.player(
            70, view.fakeUuid(next), view.body, view.yaw, view.pitch, 0, view.metadata());
    java.lang.reflect.Field metadata = packet.getClass().getDeclaredField("i");
    metadata.setAccessible(true);
    DataWatcher watcher = (DataWatcher) metadata.get(packet);
    assertEquals(127, watcher.getByte(10));
    assertEquals(0, watcher.getFloat(17), 0);
    assertEquals(20, watcher.getFloat(6), 0);
    assertNull(view.equipment(4));
  }
}

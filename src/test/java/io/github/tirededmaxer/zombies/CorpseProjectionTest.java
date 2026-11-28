package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Predicate;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Native packet data and explicit confirmed ports, without Server/World/Entity/connection. */
public class CorpseProjectionTest {
  private static LegacyCorpseView view(UUID actor, long generation, Vec3 feet, double yaw) {
    GameProfile profile = new GameProfile(actor, "actual");
    profile.getProperties().put("textures", new Property("textures", "skin", "signature"));
    return new LegacyCorpseView(
        profile,
        generation,
        feet,
        yaw,
        10,
        (byte) 127,
        Arrays.asList(null, null, null, null, null));
  }

  private static byte[] wire(Packet<?> packet) {
    PacketDataSerializer out = new PacketDataSerializer(Unpooled.buffer());
    try {
      packet.b(out);
      byte[] result = new byte[out.readableBytes()];
      out.readBytes(result);
      return result;
    } catch (IOException e) {
      throw new AssertionError(e);
    } finally {
      out.release();
    }
  }

  private static PacketDataSerializer read(Packet<?> packet) {
    return new PacketDataSerializer(Unpooled.wrappedBuffer(wire(packet)));
  }

  private static final class Fixture {
    final UUID actor = UUID.randomUUID();
    final ClientChunkTracker tracker;
    final ClientChunkTracker.Ticket ticket;
    final NativeChunkPackets decoder = new NativeChunkPackets();
    final LegacyCorpseView view = view(actor, 7, new Vec3(1.25, 66, 1.25), 0);
    final List<Packet<?>> offered = new ArrayList<>(), accepted = new ArrayList<>();
    final List<String> events = new ArrayList<>();
    final Set<BlockPos> forbidden = new HashSet<>();
    final VirtualBlockOverlay beds;
    final AtomicInteger ids = new AtomicInteger(1000);
    final LegacyViewerResources resources;
    boolean eligible = true, hideAllowed = true, revealAllowed = true, denyBeds, denyAll;
    int calls, denyAt = -1, cancelled, revealed, released;
    Predicate<Packet<?>> deny = p -> false;
    Runnable afterAck = () -> {};
    LegacyCorpseProjection.Delivery delivery = LegacyCorpseProjection.Delivery.PENDING;

    Fixture() throws Exception {
      LegacyViewerResources[] reference = new LegacyViewerResources[1];
      tracker =
          new ClientChunkTracker(
              (t, columns) -> {
                if (reference[0] != null) reference[0].chunkChanged(t, columns);
              });
      ticket = tracker.open(ClientChunkTrackerTest.frame(UUID.randomUUID(), UUID.randomUUID(), 1));
      tracker.observed(
          ticket, decoder.snapshot(ClientChunkTrackerTest.single(0, 0, true, 1, 10496)));
      beds =
          new VirtualBlockOverlay(
              ticket,
              new VirtualBlockOverlay.Port() {
                public boolean current(ClientChunkTracker.Ticket t) {
                  return tracker.current(t);
                }

                public boolean known(ClientChunkTracker.Ticket t, BlockPos p) {
                  return tracker.known(t, Math.floorDiv(p.x, 16), Math.floorDiv(p.z, 16));
                }

                public boolean permitted(ClientChunkTracker.Ticket t, BlockPos p) {
                  return !forbidden.contains(p);
                }

                public LegacyBlockState live(ClientChunkTracker.Ticket t, BlockPos p) {
                  return new LegacyBlockState(p, 1, 0);
                }

                public boolean send(ClientChunkTracker.Ticket t, LegacyBlockState block) {
                  if (denyBeds) return false;
                  events.add(block.id == 26 ? "bed-block" : "restore");
                  return true;
                }
              });
      resources =
          new LegacyViewerResources(ticket, tracker, port(), "zc_test", ids::getAndIncrement);
      reference[0] = resources;
      resources.attachBeds(beds);
      resources.attachCorpseAccess(
          new LegacyViewerResources.CorpseAccess() {
            public boolean eligible(ClientChunkTracker.Ticket t, LegacyCorpseView v) {
              return eligible;
            }

            public boolean hide(ClientChunkTracker.Ticket t, UUID actor) {
              return hideAllowed;
            }

            public boolean reveal(
                ClientChunkTracker.Ticket leaseOwner,
                ClientChunkTracker.Ticket current,
                UUID actor) {
              assertSame(ticket, leaseOwner);
              assertTrue(tracker.current(current));
              if (!revealAllowed) return false;
              revealed++;
              return true;
            }

            public LegacyCorpseProjection.Delivery oldDelivery(
                ClientChunkTracker.Ticket t, Packet<?> p) {
              return delivery;
            }
          });
    }

    boolean send(Packet<?> packet) {
      offered.add(packet);
      calls++;
      if (denyAll || calls == denyAt || deny.test(packet)) return false;
      wire(packet); // Exercise real native writers for every accepted body/Tab/team packet.
      accepted.add(packet);
      events.add(packet.getClass().getSimpleName());
      Runnable action = afterAck;
      afterAck = () -> {};
      action.run();
      return true;
    }

    LegacyViewerResources.Port port() {
      return new LegacyViewerResources.Port() {
        public boolean current(ClientChunkTracker.Ticket t) {
          return tracker.current(t);
        }

        public boolean send(ClientChunkTracker.Ticket t, Packet<?> p) {
          return Fixture.this.send(p);
        }

        public void cancelTasks(ClientChunkTracker.Ticket t, LegacyViewerResources.Key key) {
          cancelled++;
        }
      };
    }

    LegacyCorpseProjection direct() {
      return new LegacyCorpseProjection(
          ticket,
          new LegacyCorpseProjection.Host() {
            public boolean current() {
              return tracker.current(ticket);
            }

            public boolean send(Packet<?> p) {
              return Fixture.this.send(p);
            }

            public boolean hide(UUID actor) {
              return hideAllowed;
            }

            public boolean reveal(UUID actor) {
              if (!revealAllowed) return false;
              revealed++;
              return true;
            }

            public void cancelTasks() {
              cancelled++;
            }

            public void releaseName(String name) {
              released++;
            }
          },
          beds,
          view,
          view.bed,
          500,
          "zc_direct");
    }

    LegacyViewerResources.Key key() {
      return new LegacyViewerResources.Key(actor, 7, "corpse");
    }

    void terrain() {
      beds.terrainChanged(ticket, Collections.singletonList(view.bed.foot));
    }
  }

  private static int count(List<Packet<?>> packets, Class<?> type) {
    int count = 0;
    for (Packet<?> packet : packets) if (type.isInstance(packet)) count++;
    return count;
  }

  @Test
  public void nativeBirthOrderSkinUuidFiveSlotsBedPoseAndExactServiceDeadline() throws Exception {
    Fixture f = new Fixture();
    LegacyCorpseProjection projection = f.direct();
    assertTrue(projection.show(100));
    assertTrue(projection.ready());
    assertEquals(
        Arrays.asList(
            "PacketPlayOutScoreboardTeam",
            "PacketPlayOutPlayerInfo",
            "bed-block",
            "bed-block",
            "PacketPlayOutNamedEntitySpawn",
            "PacketPlayOutEntityMetadata",
            "PacketPlayOutEntityEquipment",
            "PacketPlayOutEntityEquipment",
            "PacketPlayOutEntityEquipment",
            "PacketPlayOutEntityEquipment",
            "PacketPlayOutEntityEquipment",
            "PacketPlayOutBed",
            "PacketPlayOutEntityTeleport"),
        f.events);
    PacketDataSerializer data = read(f.accepted.get(1));
    try {
      assertEquals(
          PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
          data.a(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.class));
      assertEquals(1, data.e());
      assertEquals(f.view.fakeUuid(f.ticket), data.g());
      assertEquals(f.view.profile(f.ticket).getName(), data.c(16));
      assertEquals(1, data.e());
      assertEquals("textures", data.c(32767));
      assertEquals("skin", data.c(32767));
      assertTrue(data.readBoolean());
      assertEquals("signature", data.c(32767));
    } finally {
      data.release();
    }
    for (int slot = 0; slot < 5; slot++) {
      data = read(f.accepted.get(4 + slot));
      try {
        assertEquals(500, data.e());
        assertEquals(slot, data.readShort());
        assertEquals(-1, data.readShort()); // Explicit null clear in every native slot.
        assertEquals(0, data.readableBytes());
      } finally {
        data.release();
      }
    }
    assertTrue(projection.show(119));
    assertEquals(11, f.accepted.size());
    assertTrue(projection.show(120));
    data = read(f.accepted.get(11));
    try {
      assertEquals(
          PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER,
          data.a(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.class));
      assertEquals(1, data.e());
      assertEquals(f.view.fakeUuid(f.ticket), data.g());
      assertEquals(0, data.readableBytes());
    } finally {
      data.release();
    }
    assertTrue(projection.show(120));
    assertEquals(12, f.accepted.size());
    assertTrue(projection.close(121));
    assertEquals(0, f.beds.cells());
    assertEquals(1, f.revealed);
    assertEquals(1, f.cancelled);
    assertEquals(1, f.released);
    assertTrue(projection.close(122));
    assertEquals(1, f.released);
  }

  @Test
  public void everyBirthFailureRetriesIdenticalOfferWithoutDuplicatingAcknowledgedStages()
      throws Exception {
    for (int stage = 1; stage <= 11; stage++) {
      Fixture f = new Fixture();
      LegacyCorpseProjection projection = f.direct();
      f.denyAt = stage;
      assertFalse(projection.show(0));
      Packet<?> pending = f.offered.get(f.offered.size() - 1);
      assertFalse(projection.ready());
      assertTrue(projection.show(1));
      assertSame(pending, f.offered.get(stage));
      assertEquals(11, f.accepted.size());
      assertEquals(1, count(f.accepted, PacketPlayOutNamedEntitySpawn.class));
      assertTrue(projection.close(2));
    }
  }

  @Test
  public void partialRevivalSettlesOnlyOfferedPacketAndDestroysOnlyAcknowledgedBody()
      throws Exception {
    for (int stage = 1; stage <= 11; stage++) {
      Fixture f = new Fixture();
      LegacyCorpseProjection projection = f.direct();
      f.denyAt = stage;
      assertFalse(projection.show(0));
      assertTrue(projection.close(1));
      assertEquals(stage >= 3 ? 1 : 0, count(f.accepted, PacketPlayOutEntityDestroy.class));
      assertEquals(stage >= 2 ? 2 : 0, count(f.accepted, PacketPlayOutPlayerInfo.class));
      assertEquals(
          Math.max(0, Math.min(5, stage - 4)),
          count(f.accepted, PacketPlayOutEntityEquipment.class));
      assertEquals(0, f.beds.cells());
      assertTrue(projection.released());
    }
  }

  @Test
  public void tabPendingCannotConsumeBedReplayAndReplayPendingKeepsItsContinuation()
      throws Exception {
    Fixture f = new Fixture();
    LegacyCorpseProjection projection = f.direct();
    assertTrue(projection.show(0));
    f.denyAt = f.calls + 1;
    assertFalse(projection.show(20));
    Packet<?> tab = f.offered.get(f.offered.size() - 1);
    f.terrain();
    int before = f.accepted.size();
    assertTrue(projection.show(21));
    assertSame(tab, f.accepted.get(before));
    assertTrue(f.accepted.get(before + 1) instanceof PacketPlayOutBed);
    assertTrue(f.accepted.get(before + 2) instanceof PacketPlayOutEntityTeleport);
    long tick = 22;
    for (Class<?> refused :
        Arrays.asList(PacketPlayOutBed.class, PacketPlayOutEntityTeleport.class)) {
      f.terrain();
      f.deny = refused::isInstance;
      assertFalse(projection.show(tick++));
      Packet<?> pending = f.offered.get(f.offered.size() - 1);
      f.deny = p -> false;
      before = f.offered.size();
      assertTrue(projection.show(tick++));
      assertSame(pending, f.offered.get(before));
      assertTrue(projection.ready());
    }
  }

  @Test
  public void removeRetriesDuringNormalTicksAndCullingDoesNotResurrectRetiredBody()
      throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    assertEquals(1, f.resources.ownedEntities());
    f.deny = PacketPlayOutEntityDestroy.class::isInstance;
    assertFalse(f.resources.remove(f.key()));
    assertFalse(f.resources.tick(1));
    f.deny = p -> false;
    assertTrue(f.resources.tick(2));
    assertEquals(0, f.resources.ownedEntities());
    assertTrue(f.resources.tick(3));
    assertEquals(1, count(f.accepted, PacketPlayOutNamedEntitySpawn.class));
    assertTrue(f.resources.corpse(f.key(), f.view, 4));
    assertEquals(1002, f.ids.get()); // Re-entry uses fresh entity ID.
    f.eligible = false;
    assertTrue(f.resources.tick(5));
    assertEquals(0, f.resources.ownedEntities());
    assertEquals(2, count(f.accepted, PacketPlayOutEntityDestroy.class));
  }

  @Test
  public void unknownAndIneligibleViewsUseNoIdsAndRetainImmutableCaptureAcrossCulling()
      throws Exception {
    Fixture f = new Fixture();
    f.eligible = false;
    assertFalse(f.resources.corpse(f.key(), f.view, 0));
    assertEquals(1000, f.ids.get());
    f.eligible = true;
    f.tracker.observed(
        f.ticket, f.decoder.snapshot(ClientChunkTrackerTest.single(0, 0, true, 0, 0)));
    assertFalse(f.resources.corpse(f.key(), f.view, 1));
    assertEquals(1000, f.ids.get());
    assertThrows(
        IllegalArgumentException.class,
        () -> f.resources.corpse(f.key(), view(f.actor, 7, new Vec3(1.25, 66, 1.25), 90), 2));
    f.tracker.observed(
        f.ticket, f.decoder.snapshot(ClientChunkTrackerTest.single(0, 0, true, 1, 10496)));
    assertTrue(f.resources.corpse(f.key(), f.view, 3));
    assertTrue(f.resources.remove(f.key()));
    assertThrows(
        IllegalArgumentException.class,
        () -> f.resources.corpse(f.key(), view(f.actor, 7, new Vec3(1.25, 66, 2.25), 0), 4));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            f.resources.corpse(
                new LegacyViewerResources.Key(f.actor, 6, "corpse"),
                view(f.actor, 6, new Vec3(1.25, 66, 1.25), 0),
                4));
  }

  @Test
  public void bedFailuresPreventSpawnAndSharedReferencesRestoreOnlyAfterLastCorpse()
      throws Exception {
    Fixture f = new Fixture();
    f.denyBeds = true;
    assertFalse(f.resources.corpse(f.key(), f.view, 0));
    assertEquals(0, count(f.accepted, PacketPlayOutNamedEntitySpawn.class));
    f.denyBeds = false;
    assertTrue(f.resources.tick(1));
    UUID second = UUID.randomUUID();
    LegacyViewerResources.Key key = new LegacyViewerResources.Key(second, 1, "corpse");
    assertTrue(f.resources.corpse(key, view(second, 1, f.view.feet, 0), 2));
    assertEquals(2, Collections.frequency(f.events, "bed-block"));
    assertTrue(f.resources.remove(f.key()));
    assertEquals(0, Collections.frequency(f.events, "restore"));
    assertTrue(f.resources.remove(key));
    assertEquals(2, Collections.frequency(f.events, "restore"));
  }

  @Test
  public void forbiddenPairSelectsAlternativeAndNoCandidateAllocatesNothing() throws Exception {
    Fixture f = new Fixture();
    f.forbidden.add(f.view.bed.head);
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    Packet<?> bed =
        f.accepted.stream().filter(p -> p instanceof PacketPlayOutBed).findFirst().get();
    PacketDataSerializer data = read(bed);
    try {
      data.e();
      BlockPosition head = data.c();
      assertNotEquals(f.view.bed.head, new BlockPos(head.getX(), head.getY(), head.getZ()));
      assertEquals(f.view.bed.head.y, head.getY());
    } finally {
      data.release();
    }
    Fixture g = new Fixture();
    for (int x = -2; x <= 4; x++)
      for (int z = -2; z <= 5; z++) g.forbidden.add(new BlockPos(x, 64, z));
    assertFalse(g.resources.corpse(g.key(), g.view, 0));
    assertEquals(1000, g.ids.get());
    assertEquals(0, g.calls);
  }

  @Test
  public void worldCarryWaitsOldReceiptThenCleansOnlyFakeTabTeamWithStableNewOffers()
      throws Exception {
    for (LegacyCorpseProjection.Delivery delivery :
        Arrays.asList(
            LegacyCorpseProjection.Delivery.DELIVERED, LegacyCorpseProjection.Delivery.DISCARDED)) {
      Fixture f = new Fixture();
      f.denyAt = 2; // ADD not yet acknowledged.
      assertFalse(f.resources.corpse(f.key(), f.view, 0));
      f.resources.abandon(LegacyViewerResources.Departure.WORLD_CHANGE);
      ClientChunkTracker.Ticket next =
          f.tracker.open(ClientChunkTrackerTest.frame(f.ticket.frame.viewer, UUID.randomUUID(), 1));
      int before = f.calls;
      assertFalse(f.resources.finishDetachedSidebar(next, f.port()));
      assertEquals(before, f.calls);
      f.delivery = delivery;
      f.denyAt = f.calls + 1;
      assertFalse(f.resources.finishDetachedSidebar(next, f.port()));
      Packet<?> pending = f.offered.get(f.offered.size() - 1);
      before = f.offered.size();
      assertTrue(f.resources.finishDetachedSidebar(next, f.port()));
      assertSame(pending, f.offered.get(before));
      assertTrue(f.resources.fullyReleased());
      assertEquals(0, f.resources.ownedEntities());
      assertEquals(
          delivery == LegacyCorpseProjection.Delivery.DELIVERED ? 1 : 0,
          count(f.accepted, PacketPlayOutPlayerInfo.class));
      assertEquals(0, count(f.accepted, PacketPlayOutEntityDestroy.class));
      assertEquals(0, Collections.frequency(f.events, "restore"));
    }
  }

  @Test
  public void repeatedDisconnectReleasesCarriedCorpsesWithoutAnyPackets() throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    f.resources.abandon(LegacyViewerResources.Departure.WORLD_CHANGE);
    int before = f.calls;
    f.resources.abandon(LegacyViewerResources.Departure.DISCONNECT);
    assertEquals(before, f.calls);
    assertTrue(f.resources.fullyReleased());
    assertEquals(0, f.resources.ownedEntities());
    assertEquals(1, f.cancelled);
    f.resources.disconnected();
    assertEquals(before, f.calls);
  }

  @Test
  public void releasingAuxiliaryNameDoesNotPermitSecondOwnerOnSameTicket() throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    assertTrue(f.resources.remove(f.key()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new LegacyViewerResources(
                f.ticket, f.tracker, f.port(), "zc_other", f.ids::getAndIncrement));
    assertTrue(f.resources.close());
    assertTrue(f.resources.fullyReleased());
  }

  @Test
  public void everyCleanupPacketKeepsIdenticalPendingOfferAndBedFailureDoesNotRevealEarly()
      throws Exception {
    for (Class<?> refused :
        Arrays.asList(
            PacketPlayOutEntityDestroy.class,
            PacketPlayOutPlayerInfo.class,
            PacketPlayOutScoreboardTeam.class)) {
      Fixture f = new Fixture();
      LegacyCorpseProjection projection = f.direct();
      assertTrue(projection.show(0));
      f.deny = refused::isInstance;
      assertFalse(projection.close(1));
      Packet<?> pending = f.offered.get(f.offered.size() - 1);
      assertFalse(projection.close(2));
      assertSame(pending, f.offered.get(f.offered.size() - 1));
      assertEquals(0, f.revealed);
      f.deny = p -> false;
      int before = f.offered.size();
      assertTrue(projection.close(3));
      assertSame(pending, f.offered.get(before));
      assertEquals(1, count(f.accepted, PacketPlayOutEntityDestroy.class));
      assertEquals(2, count(f.accepted, PacketPlayOutPlayerInfo.class));
      assertEquals(2, count(f.accepted, PacketPlayOutScoreboardTeam.class));
    }
    Fixture f = new Fixture();
    LegacyCorpseProjection projection = f.direct();
    assertTrue(projection.show(0));
    f.denyBeds = true;
    assertFalse(projection.close(1));
    assertEquals(0, f.revealed);
    assertEquals(2, f.beds.cells());
    f.denyBeds = false;
    assertTrue(projection.close(2));
    assertEquals(1, f.revealed);
  }

  @Test
  public void unloadedBodyRetriesCleanupWithoutStarvingOtherKnownCorpse() throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    f.tracker.observed(
        f.ticket, f.decoder.snapshot(ClientChunkTrackerTest.single(0, 0, true, 0, 0)));
    f.tracker.observed(
        f.ticket, f.decoder.snapshot(ClientChunkTrackerTest.single(0, 1, true, 1, 10496)));
    UUID second = UUID.randomUUID();
    LegacyViewerResources.Key key = new LegacyViewerResources.Key(second, 1, "corpse");
    assertTrue(f.resources.corpse(key, view(second, 1, new Vec3(1.25, 66, 17.25), 0), 1));
    assertFalse(f.resources.tick(2)); // Old bed cannot restore an unknown column.
    assertEquals(2, count(f.accepted, PacketPlayOutNamedEntitySpawn.class));
    assertEquals(1, count(f.accepted, PacketPlayOutEntityDestroy.class));
    assertEquals(2, f.resources.ownedEntities());
    f.tracker.observed(
        f.ticket, f.decoder.snapshot(ClientChunkTrackerTest.single(0, 0, true, 1, 10496)));
    assertTrue(f.resources.tick(3));
    assertEquals(1, f.resources.ownedEntities());
    assertTrue(f.resources.close());
  }

  @Test
  public void newerDownGenerationFinishesOldResourcesBeforeAllocatingAnotherBody()
      throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    LegacyViewerResources.Key key = new LegacyViewerResources.Key(f.actor, 8, "corpse");
    LegacyCorpseView next = view(f.actor, 8, f.view.feet, 90);
    f.deny = PacketPlayOutEntityDestroy.class::isInstance;
    assertFalse(f.resources.corpse(key, next, 1));
    assertEquals(1001, f.ids.get());
    f.deny = p -> false;
    assertTrue(f.resources.corpse(key, next, 2));
    assertEquals(1002, f.ids.get());
    assertEquals(1, f.resources.ownedEntities());
    assertEquals(1, count(f.accepted, PacketPlayOutEntityDestroy.class));
    assertThrows(IllegalArgumentException.class, () -> f.resources.corpse(f.key(), f.view, 3));
  }

  @Test
  public void fullyBornWorldCarryRemovesFakeTabAndNameButNeverOldEntityOrBed() throws Exception {
    Fixture f = new Fixture();
    assertTrue(f.resources.corpse(f.key(), f.view, 0));
    f.resources.abandon(LegacyViewerResources.Departure.WORLD_CHANGE);
    assertFalse(f.resources.fullyReleased());
    ClientChunkTracker.Ticket next =
        f.tracker.open(ClientChunkTrackerTest.frame(f.ticket.frame.viewer, UUID.randomUUID(), 1));
    int before = f.accepted.size();
    assertTrue(f.resources.finishDetachedSidebar(next, f.port()));
    assertEquals(2, f.accepted.size() - before);
    assertTrue(f.accepted.get(before) instanceof PacketPlayOutPlayerInfo);
    assertTrue(f.accepted.get(before + 1) instanceof PacketPlayOutScoreboardTeam);
    assertEquals(0, count(f.accepted, PacketPlayOutEntityDestroy.class));
    assertEquals(0, Collections.frequency(f.events, "restore"));
    assertEquals(1, f.revealed);
    assertTrue(f.resources.fullyReleased());
  }

  @Test
  public void secondWorldDuringDeferredTabRemovalResolvesItsActualFirstTargetReceipt()
      throws Exception {
    Fixture f = new Fixture();
    LegacyCorpseProjection projection = f.direct();
    assertTrue(projection.show(0));
    projection.abandon(false);
    f.beds.abandon();
    ClientChunkTracker.Ticket first =
        f.tracker.open(ClientChunkTrackerTest.frame(f.ticket.frame.viewer, UUID.randomUUID(), 1));
    ClientChunkTracker.Ticket second =
        f.tracker.open(ClientChunkTrackerTest.frame(f.ticket.frame.viewer, UUID.randomUUID(), 1));
    AtomicReference<LegacyCorpseProjection.Delivery> result =
        new AtomicReference<>(LegacyCorpseProjection.Delivery.PENDING);
    List<Packet<?>> writes = new ArrayList<>();
    LegacyCorpseProjection.DeferredHost host =
        new LegacyCorpseProjection.DeferredHost() {
          public LegacyCorpseProjection.Delivery oldDelivery(
              ClientChunkTracker.Ticket source, Packet<?> offered) {
            assertSame(first, source);
            assertTrue(offered instanceof PacketPlayOutPlayerInfo);
            return result.get();
          }

          public boolean send(ClientChunkTracker.Ticket target, Packet<?> packet) {
            if (target == first) return false;
            assertSame(second, target);
            writes.add(packet);
            return true;
          }

          public boolean reveal(ClientChunkTracker.Ticket target, UUID actor) {
            return true;
          }
        };
    assertFalse(projection.finishDetached(first, host));
    assertFalse(projection.finishDetached(second, host));
    assertTrue(writes.isEmpty());
    result.set(LegacyCorpseProjection.Delivery.DELIVERED);
    assertTrue(projection.finishDetached(second, host));
    assertEquals(1, writes.size());
    assertTrue(writes.get(0) instanceof PacketPlayOutScoreboardTeam);
    assertTrue(projection.released());
  }

  @Test
  public void refusedFirstHideStillReleasesThePossiblyCreatedVisibilityLease() throws Exception {
    Fixture f = new Fixture();
    LegacyCorpseProjection projection = f.direct();
    f.hideAllowed = false;
    assertFalse(projection.show(0));
    assertEquals(0, f.calls);
    assertTrue(projection.close(1));
    assertEquals(1, f.revealed);
    assertEquals(0, count(f.accepted, PacketPlayOutNamedEntitySpawn.class));
  }

  @Test
  public void revealRefusalAndOwnerThreadReentrancyAreRetryableWithoutDuplicateDestroy()
      throws Exception {
    Fixture f = new Fixture();
    LegacyCorpseProjection projection = f.direct();
    f.hideAllowed = false;
    assertFalse(projection.show(0));
    assertEquals(0, f.calls);
    f.hideAllowed = true;
    f.afterAck = () -> assertThrows(IllegalArgumentException.class, () -> projection.close(1));
    assertTrue(projection.show(0));
    f.revealAllowed = false;
    assertFalse(projection.close(1));
    assertFalse(projection.released());
    f.revealAllowed = true;
    assertTrue(projection.close(2));
    assertEquals(1, count(f.accepted, PacketPlayOutEntityDestroy.class));
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread thread =
        new Thread(
            () -> {
              try {
                projection.show(3);
              } catch (Throwable e) {
                error.set(e);
              }
            });
    thread.start();
    thread.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    assertThrows(IllegalArgumentException.class, () -> projection.close(1));
  }
}

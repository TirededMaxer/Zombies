package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;
import net.minecraft.server.v1_8_R3.NBTCompressedStreamTools;
import net.minecraft.server.v1_8_R3.NBTReadLimiter;
import net.minecraft.server.v1_8_R3.NBTTagCompound;
import net.minecraft.server.v1_8_R3.NBTTagList;
import org.junit.Test;

/** Actual archive data with explicit snapshot/removal ports; no Bukkit world/entity/server. */
public class ArchiveModelPreparationTest {
  private static final ProfileSnapshot P = DomainFixtures.PROFILE;

  private static final class Fixture implements ArchiveModelPreparation.Port {
    final UUID world = new UUID(32, 1);
    final ArchiveModelContent content;
    final Map<UUID, ArchiveModelPreparation.View> live = new LinkedHashMap<>();
    final List<UUID> attempts = new ArrayList<>();
    final ArchiveModelPreparation prep;
    boolean current = true, admitRemoval = true, loseDecoration;
    Runnable snapshotHook;

    Fixture() {
      this(P.archiveModels);
    }

    Fixture(ArchiveModelContent content) {
      this.content = content;
      for (ArchiveModelContent.Model m : content.models.values()) live.put(m.id, view(m, m.feet));
      prep =
          new ArchiveModelPreparation(
              world, content, ChunkPreloader.required(P.spatial.gameplayBounds, 1), this);
    }

    ArchiveModelPreparation.View view(ArchiveModelContent.Model m, Vec3 feet) {
      return new ArchiveModelPreparation.View(
          world, m.id, m.kind, feet, m.name, m.noGravity, m.invisible, m.marker, m.nameVisible);
    }

    @Override
    public boolean current(UUID w) {
      return current && world.equals(w);
    }

    @Override
    public Collection<ArchiveModelPreparation.View> models() {
      if (snapshotHook != null) snapshotHook.run();
      return new ArrayList<>(live.values());
    }

    @Override
    public boolean remove(ArchiveModelPreparation.View expected) {
      attempts.add(expected.id);
      if (!admitRemoval) return false;
      live.remove(expected.id);
      if (loseDecoration) {
        UUID other = live.keySet().iterator().next();
        live.remove(other);
      }
      return true;
    }
  }

  private static ArchiveModelContent withLabel() {
    JsonObject source = P.document("map-models-adopted");
    JsonObject entry = source.getAsJsonArray("armor_stands").get(0).getAsJsonObject();
    entry.addProperty("interaction_id", "weapon_1");
    JsonObject nbt = entry.getAsJsonObject("nbt");
    nbt.addProperty("CustomName", "§aKnown text label");
    nbt.addProperty("CustomNameVisible", 1);
    nbt.addProperty("NoGravity", 1);
    nbt.addProperty("Invisible", 1);
    nbt.addProperty("Marker", 1);
    nbt.addProperty("ShowArms", 0);
    JsonArray items = new JsonArray();
    for (int i = 0; i < 5; i++) items.add(new JsonObject());
    nbt.add("Equipment", items);
    return new ArchiveModelContent(source, P.holograms.entries.keySet());
  }

  @Test
  public void admittedArchiveModelsSurvivePreparationWithoutRemoval() {
    Fixture f = new Fixture();
    int expected = f.live.size();
    assertEquals(expected, f.prep.expected());
    for (ArchiveModelPreparation.View view : f.live.values()) assertTrue(f.prep.admit(view));
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertEquals(expected, f.live.size());
    assertTrue(f.attempts.isEmpty());
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertFalse(f.prep.admit(f.live.values().iterator().next()));
  }

  @Test
  public void savedNbtCopiesAndExactUuidCannotBeChangedByCaller() {
    ArchiveModelContent.Model m = P.archiveModels.models.values().iterator().next();
    JsonObject original = m.nbt();
    assertEquals(
        new UUID(original.get("UUIDMost").getAsLong(), original.get("UUIDLeast").getAsLong()),
        m.id);
    original.addProperty("CustomName", "injected");
    assertEquals("", m.name);
    assertFalse(m.nbt().has("CustomName"));
    assertThrows(UnsupportedOperationException.class, () -> P.archiveModels.models.clear());
  }

  @Test
  public void unknownUuidWrongWorldTypeNameFlagsAndSpawnPoseNeverAdmit() {
    Fixture f = new Fixture();
    ArchiveModelContent.Model m = f.content.models.values().iterator().next();
    assertFalse(
        f.prep.admit(
            new ArchiveModelPreparation.View(
                f.world,
                UUID.randomUUID(),
                m.kind,
                m.feet,
                m.name,
                m.noGravity,
                m.invisible,
                m.marker,
                m.nameVisible)));
    assertFalse(
        f.prep.admit(
            new ArchiveModelPreparation.View(
                UUID.randomUUID(),
                m.id,
                m.kind,
                m.feet,
                m.name,
                m.noGravity,
                m.invisible,
                m.marker,
                m.nameVisible)));
    assertFalse(
        f.prep.admit(
            new ArchiveModelPreparation.View(
                f.world,
                m.id,
                ArchiveModelContent.Kind.PAINTING,
                m.feet,
                m.name,
                m.noGravity,
                m.invisible,
                m.marker,
                m.nameVisible)));
    assertFalse(
        f.prep.admit(
            new ArchiveModelPreparation.View(
                f.world,
                m.id,
                m.kind,
                m.feet,
                "changed",
                m.noGravity,
                m.invisible,
                m.marker,
                m.nameVisible)));
    assertFalse(
        f.prep.admit(
            new ArchiveModelPreparation.View(
                f.world,
                m.id,
                m.kind,
                m.feet,
                m.name,
                !m.noGravity,
                m.invisible,
                m.marker,
                m.nameVisible)));
    assertFalse(f.prep.admit(f.view(m, m.feet.add(new Vec3(.03125, 0, 0)))));
    f.current = false;
    assertFalse(f.prep.admit(f.view(m, m.feet)));
  }

  @Test
  public void missingChangedOrUnknownModelsFailBeforeAnyLabelMutation() {
    Fixture missing = new Fixture(withLabel());
    UUID keep = missing.live.keySet().stream().skip(1).findFirst().get();
    missing.live.remove(keep);
    assertEquals(ArchiveModelPreparation.State.FAILED, missing.prep.tick());
    assertTrue(missing.attempts.isEmpty());
    assertTrue(missing.prep.failure().contains("missing or changed"));
    Fixture changed = new Fixture();
    ArchiveModelContent.Model m = changed.content.models.values().iterator().next();
    changed.live.put(m.id, changed.view(m, m.feet.add(new Vec3(.1, 0, 0))));
    assertEquals(ArchiveModelPreparation.State.FAILED, changed.prep.tick());
    Fixture unknown = new Fixture();
    ArchiveModelPreparation.View v = unknown.live.values().iterator().next();
    UUID extra = UUID.randomUUID();
    unknown.live.put(
        extra,
        new ArchiveModelPreparation.View(
            unknown.world,
            extra,
            v.kind,
            v.feet,
            v.name,
            v.noGravity,
            v.invisible,
            v.marker,
            v.nameVisible));
    assertEquals(ArchiveModelPreparation.State.FAILED, unknown.prep.tick());
    assertTrue(unknown.attempts.isEmpty());
  }

  @Test
  public void onlyExplicitTextOnlyMarkerLabelIsRemovedAfterCompletePreflight() {
    Fixture f = new Fixture(withLabel());
    assertEquals(1, f.content.models.values().stream().filter(m -> m.label).count());
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertEquals(1, f.prep.removed());
    assertEquals(148, f.live.size());
    assertEquals(1, f.attempts.size());
    assertTrue(f.content.models.get(f.attempts.get(0)).label);
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertEquals(1, f.attempts.size());
  }

  @Test
  public void namedEquippedDecorationsRemainDecorationInsteadOfProximityDeletion() {
    JsonObject source = P.document("map-models-adopted");
    JsonObject e = source.getAsJsonArray("armor_stands").get(0).getAsJsonObject();
    e.addProperty("interaction_id", "weapon_1");
    JsonObject n = e.getAsJsonObject("nbt");
    n.addProperty("CustomName", "A decorated statue");
    n.addProperty("CustomNameVisible", 1);
    n.addProperty("Marker", 1);
    ArchiveModelContent c = new ArchiveModelContent(source, P.holograms.entries.keySet());
    Fixture f = new Fixture(c);
    assertFalse(c.models.values().iterator().next().label);
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertEquals(149, f.live.size());
    assertTrue(f.attempts.isEmpty());
  }

  @Test
  public void unconfirmedLabelRemovalRetainsResponsibilityUntilConfirmed() {
    Fixture f = new Fixture(withLabel());
    f.admitRemoval = false;
    assertEquals(ArchiveModelPreparation.State.PREPARING, f.prep.tick());
    assertEquals(0, f.prep.removed());
    assertEquals(149, f.live.size());
    f.admitRemoval = true;
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertEquals(1, f.prep.removed());
    assertEquals(148, f.live.size());
    assertEquals(2, f.attempts.size());
  }

  @Test
  public void aRemovalThatAlsoLosesDecorationCannotProduceReady() {
    Fixture f = new Fixture(withLabel());
    f.loseDecoration = true;
    assertEquals(ArchiveModelPreparation.State.FAILED, f.prep.tick());
    assertEquals(1, f.prep.removed());
    assertTrue(f.prep.failure().contains("lost during removal"));
  }

  @Test
  public void mobileMarkerCanMoveAfterAdmissionButFixedNoGravityCannotDrift() {
    Fixture f = new Fixture();
    ArchiveModelContent.Model mobile =
        f.content.models.values().stream()
            .filter(m -> m.kind == ArchiveModelContent.Kind.ARMOR_STAND && !m.noGravity)
            .findFirst()
            .get();
    ArchiveModelPreparation.View moved = f.view(mobile, mobile.feet.add(new Vec3(0, -.08, 0)));
    assertFalse(f.prep.admit(moved));
    f.live.put(mobile.id, moved);
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
  }

  @Test
  public void duplicateSourceUuidInvalidAnnotationAndExpiredScopeFailClosed() {
    JsonObject source = P.document("map-models-adopted");
    JsonArray a = source.getAsJsonArray("armor_stands");
    a.add(a.get(0).deepCopy());
    assertThrows(
        DefinitionException.class,
        () -> new ArchiveModelContent(source, P.holograms.entries.keySet()));
    JsonObject annotated = P.document("map-models-adopted");
    annotated
        .getAsJsonArray("armor_stands")
        .get(0)
        .getAsJsonObject()
        .addProperty("interaction_id", "unknown-id");
    assertThrows(
        DefinitionException.class,
        () -> new ArchiveModelContent(annotated, P.holograms.entries.keySet()));
    Fixture f = new Fixture();
    f.current = false;
    assertEquals(ArchiveModelPreparation.State.FAILED, f.prep.tick());
    assertTrue(f.attempts.isEmpty());
  }

  @Test
  public void ownerThreadAndReentrantAuditAreRejected() throws Exception {
    Fixture f = new Fixture();
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                f.prep.tick();
              } catch (Throwable e) {
                error.set(e);
              }
            });
    worker.start();
    worker.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    f.snapshotHook = () -> assertThrows(IllegalArgumentException.class, () -> f.prep.tick());
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
  }

  @Test
  public void actualConvertedRegionFilesMatchAllCatalogEntityIdentitiesReadOnly() throws Exception {
    Fixture f = new Fixture();
    Map<UUID, ArchiveModelPreparation.View> actual = new HashMap<>();
    Path region = Paths.get("docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9/region");
    int chunks = 0;
    try (DirectoryStream<Path> files = Files.newDirectoryStream(region, "*.mca")) {
      for (Path file : files) {
        byte[] original = Files.readAllBytes(file);
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
          int[] locations = new int[1024];
          for (int i = 0; i < locations.length; i++) locations[i] = in.readInt();
          for (int location : locations) {
            if (location == 0) continue;
            int sector = location >>> 8, count = location & 255;
            assertTrue(sector >= 2 && count > 0 && ((long) sector + count) * 4096 <= in.length());
            in.seek(sector * 4096L);
            int length = in.readInt();
            int compression = in.readUnsignedByte();
            assertTrue(length > 1 && length <= count * 4096 - 4);
            byte[] payload = new byte[length - 1];
            in.readFully(payload);
            InputStream compressed = new ByteArrayInputStream(payload);
            try (DataInputStream data =
                new DataInputStream(
                    compression == 1
                        ? new GZIPInputStream(compressed)
                        : new InflaterInputStream(compressed))) {
              assertTrue(compression == 1 || compression == 2);
              NBTTagCompound root =
                  NBTCompressedStreamTools.a(
                      (DataInput) data, new NBTReadLimiter(16 * 1024 * 1024));
              NBTTagList entities = root.getCompound("Level").getList("Entities", 10);
              chunks++;
              for (int i = 0; i < entities.size(); i++) {
                NBTTagCompound n = entities.get(i);
                String type = n.getString("id");
                if (!type.equals("ArmorStand") && !type.equals("Painting")) continue;
                UUID id = new UUID(n.getLong("UUIDMost"), n.getLong("UUIDLeast"));
                NBTTagList pos = n.getList("Pos", 6);
                ArchiveModelPreparation.View view =
                    new ArchiveModelPreparation.View(
                        f.world,
                        id,
                        type.equals("ArmorStand")
                            ? ArchiveModelContent.Kind.ARMOR_STAND
                            : ArchiveModelContent.Kind.PAINTING,
                        new Vec3(pos.d(0), pos.d(1), pos.d(2)),
                        n.getString("CustomName"),
                        n.getBoolean("NoGravity"),
                        n.getBoolean("Invisible"),
                        n.getBoolean("Marker"),
                        n.getBoolean("CustomNameVisible"));
                assertNull(actual.put(id, view));
                assertTrue(id.toString(), f.prep.admit(view));
              }
            }
          }
        }
        assertArrayEquals(original, Files.readAllBytes(file));
      }
    }
    assertEquals(256, chunks);
    assertEquals(149, actual.size());
    assertEquals(f.content.models.keySet(), actual.keySet());
    f.live.clear();
    f.live.putAll(actual);
    assertEquals(ArchiveModelPreparation.State.READY, f.prep.tick());
    assertTrue(f.attempts.isEmpty());
  }

  @Test
  public void labelEquippedAfterSnapshotIsNotEligibleForRemoval() {
    Fixture f = new Fixture(withLabel());
    ArchiveModelContent.Model label =
        f.content.models.values().stream().filter(m -> m.label).findFirst().get();
    ArchiveModelPreparation.View changed =
        new ArchiveModelPreparation.View(
            f.world,
            label.id,
            label.kind,
            label.feet,
            label.name,
            label.noGravity,
            label.invisible,
            label.marker,
            label.nameVisible,
            false);
    assertFalse(f.prep.admit(changed));
    f.live.put(label.id, changed);
    assertEquals(ArchiveModelPreparation.State.FAILED, f.prep.tick());
    assertTrue(f.attempts.isEmpty());
  }
}

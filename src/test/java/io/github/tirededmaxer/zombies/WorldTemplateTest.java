package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class WorldTemplateTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();

  private TemplateManifest manifest() throws IOException {
    return new TemplateManifest(
        getClass().getClassLoader().getResourceAsStream("template-manifest.json"));
  }

  private WorldTemplateService service() throws IOException {
    return new WorldTemplateService(manifest());
  }

  private void installMap(WorldTemplateService service, Path target) throws IOException {
    Path source = Paths.get("docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9");
    for (TemplateManifest.FileEntry entry : manifest().files) {
      Path file = target.resolve(entry.path);
      Files.createDirectories(file.getParent());
      Files.copy(source.resolve(entry.path), file);
    }
    service.validate(target);
  }

  @Test
  public void manualTemplateContainsAllRequiredChunks() throws Exception {
    WorldTemplateService s = service();
    Path root = temporary.newFolder("data").toPath();
    Path template = root.resolve("dead_end");
    installMap(s, template);
    s.validate(template);
    ChunkDiskIndex index = new ChunkDiskIndex(template);
    for (int x = -4; x <= 4; x++) for (int z = -3; z <= 5; z++) assertTrue(index.contains(x, z));
    assertFalse(index.contains(1000, 1000));
    assertTrue(Files.isRegularFile(template.resolve("level.dat")));
  }

  @Test
  public void sharedCleanupRecognizesBothMapsAndNeverConfusesTheirTemplates() throws Exception {
    TemplateManifest deadEnd = manifest();
    TemplateManifest blood;
    try (InputStream input = Files.newInputStream(Paths.get("docs/implementation-kit/bad-blood/template-manifest.json"))) {
      blood = new TemplateManifest(input);
    }
    WorldTemplateService deadService = new WorldTemplateService(deadEnd), bloodService = new WorldTemplateService(blood);
    Path container = temporary.newFolder("two-map-worlds").toPath();
    UUID deadId = UUID.randomUUID(), bloodId = UUID.randomUUID();
    deadService.cloneWorld(Paths.get("docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9"), container, deadId);
    bloodService.cloneWorld(Paths.get("docs/implementation-kit/bad-blood/worlds/BadBlood-1.8.9"), container, bloodId);
    try {
      deadService.deleteOwned(container, bloodId);
      fail("A single-map authority cannot delete another map's instance");
    } catch (IOException expected) {
      assertTrue(Files.isDirectory(container.resolve("zombies_" + bloodId)));
    }
    WorldTemplateService shared = new WorldTemplateService(deadEnd,
        new HashSet<>(Arrays.asList(deadEnd.fingerprint, blood.fingerprint)));
    List<IOException> rejected = new ArrayList<>();
    assertEquals(new HashSet<>(Arrays.asList(deadId, bloodId)), new HashSet<>(shared.ownedInstances(container, rejected::add)));
    assertTrue(rejected.toString(), rejected.isEmpty());
    shared.deleteOwned(container, deadId);
    shared.deleteOwned(container, bloodId);
    assertFalse(Files.exists(container.resolve("zombies_" + bloodId)));
  }

  @Test
  public void cloningPreservesSourceHashesAndDeletionCannotTouchOtherWorlds() throws Exception {
    WorldTemplateService s = service();
    Path root = temporary.newFolder("data").toPath(),
        template = root.resolve("dead_end"),
        container = temporary.newFolder("worlds").toPath();
    installMap(s, template);
    UUID id = UUID.randomUUID();
    Path instance = s.cloneWorld(template, container, id);
    s.validate(instance);
    assertFalse(Files.exists(instance.resolve("uid.dat")));
    assertFalse(Files.exists(instance.resolve("session.lock")));
    Path other = container.resolve("mainworld");
    Files.createDirectory(other);
    Files.write(other.resolve("keep.txt"), new byte[] {1});
    s.deleteOwned(container, id);
    s.deleteOwned(container, id);
    assertFalse(Files.exists(instance));
    assertTrue(Files.exists(other.resolve("keep.txt")));
    s.validate(template);
  }

  @Test
  public void changedManualTemplateIsRejectedWithoutOverwriting() throws Exception {
    WorldTemplateService s = service();
    Path root = temporary.newFolder("data").toPath(), template = root.resolve("dead_end");
    installMap(s, template);
    Files.write(template.resolve("level.dat"), new byte[] {9});
    try {
      s.validate(template);
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("hash mismatch"));
    }
    assertArrayEquals(new byte[] {9}, Files.readAllBytes(template.resolve("level.dat")));
  }

  @Test
  public void markerRequiredBeforeDeletingEvenCorrectlyNamedDirectory() throws Exception {
    WorldTemplateService s = service();
    Path container = temporary.newFolder("worlds").toPath();
    UUID id = UUID.randomUUID();
    Path unrelated = container.resolve("zombies_" + id);
    Files.createDirectory(unrelated);
    Files.write(unrelated.resolve("keep.txt"), new byte[] {1});
    try {
      s.deleteOwned(container, id);
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("unmanaged"));
    }
    assertTrue(Files.exists(unrelated.resolve("keep.txt")));
  }

  @Test
  public void symlinkTemplateIsRejectedAndOwnedDeletionDoesNotFollowExternalLink()
      throws Exception {
    WorldTemplateService s = service();
    Path root = temporary.newFolder("data").toPath(),
        template = root.resolve("dead_end"),
        container = temporary.newFolder("worlds").toPath();
    installMap(s, template);
    Path linked = root.resolve("link");
    Files.createSymbolicLink(linked, template);
    try {
      s.validate(linked);
      fail();
    } catch (IOException expected) {
    }
    UUID id = UUID.randomUUID();
    Path instance = s.cloneWorld(template, container, id);
    Path outside = temporary.newFolder("outside").toPath();
    Files.write(outside.resolve("keep.txt"), new byte[] {2});
    Files.createSymbolicLink(instance.resolve("external"), outside);
    s.deleteOwned(container, id);
    assertTrue(Files.exists(outside.resolve("keep.txt")));
  }

  @Test
  public void missingOrMalformedChunkHeaderNeverCausesGeneration() throws Exception {
    Path root = temporary.newFolder("broken").toPath();
    Files.createDirectory(root.resolve("region"));
    Files.write(root.resolve("region/r.0.0.mca"), new byte[8192]);
    ChunkDiskIndex index = new ChunkDiskIndex(root);
    assertFalse(index.contains(0, 0));
    try {
      index.requireChunks(ChunkPreloader.required(DomainFixtures.PROFILE.spatial.gameplayBounds, 1));
      fail();
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("Missing"));
    }
    assertEquals(8192, Files.size(root.resolve("region/r.0.0.mca")));
  }

  @Test
  public void ownershipMarkerUsesDualSlotsWhenAtomicMoveIsUnsupported() throws Exception {
    WorldTemplateService service =
        new WorldTemplateService(
            manifest(),
            path ->
                new io.github.tirededmaxer.zombies.persistence.AtomicJsonStore(
                    path,
                    "world_instance",
                    java.time.Clock.systemUTC(),
                    (from, to) -> {
                      throw new AtomicMoveNotSupportedException(
                          from.toString(), to.toString(), "fixture");
                    }));
    Path root = temporary.newFolder("data").toPath(),
        template = root.resolve("dead_end"),
        container = temporary.newFolder("worlds").toPath();
    installMap(service, template);
    UUID id = UUID.randomUUID();
    Path clone = service.cloneWorld(template, container, id);
    assertTrue(Files.exists(clone.resolve("zombies-instance.json.slot-b")));
    service.deleteOwned(container, id);
    assertFalse(Files.exists(clone));
    service.validate(template);
  }
}

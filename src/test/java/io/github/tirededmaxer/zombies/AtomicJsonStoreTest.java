package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.persistence.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class AtomicJsonStoreTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  private final Clock clock = Clock.fixed(Instant.parse("2026-10-09T00:00:00Z"), ZoneOffset.UTC);

  private Path file() throws IOException {
    return temporary.newFolder().toPath().resolve("snapshot.json");
  }

  private JsonObject value(int n) {
    JsonObject o = new JsonObject();
    o.addProperty("state", n);
    o.addProperty("name", "测试");
    return o;
  }

  private AtomicJsonStore fallback(Path path) {
    return new AtomicJsonStore(
        path,
        "test_snapshot",
        clock,
        (from, to) -> {
          throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "test fixture");
        });
  }

  @Test
  public void canonicalKeysNumbersAndEscapingAreStableAndRejectNonfinite() {
    JsonObject a = new JsonObject();
    a.addProperty("z", 1.0);
    a.addProperty("a", "\n测试");
    JsonObject b = new JsonObject();
    b.addProperty("a", "\n测试");
    b.addProperty("z", 1);
    assertEquals(CanonicalJson.text(a), CanonicalJson.text(b));
    assertEquals("{\"a\":\"\\n测试\",\"z\":1}", CanonicalJson.text(a));
    try {
      CanonicalJson.text(new JsonPrimitive(Double.NaN));
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void normalAtomicWritesRoundTripAndPayloadCannotMutateStore() throws Exception {
    Path path = file();
    AtomicJsonStore store = new AtomicJsonStore(path, "test_snapshot");
    assertFalse(store.read().isPresent());
    assertEquals(1, store.write(value(1)).revision);
    AtomicJsonStore.Record r = store.read().get();
    r.payload().getAsJsonObject().addProperty("state", 99);
    assertEquals(1, store.read().get().payload().getAsJsonObject().get("state").getAsInt());
    assertEquals(2, store.write(value(2)).revision);
    assertEquals(2, new AtomicJsonStore(path, "test_snapshot").read().get().revision);
  }

  @Test
  public void unsupportedAtomicMoveUsesTwoSlotsAndHighestDurableVersion() throws Exception {
    Path path = file();
    AtomicJsonStore store = fallback(path);
    for (int n = 1; n <= 4; n++) assertEquals(n, store.write(value(n)).revision);
    assertTrue(Files.isRegularFile(path.resolveSibling("snapshot.json.slot-a")));
    assertTrue(Files.isRegularFile(path.resolveSibling("snapshot.json.slot-b")));
    assertFalse(Files.exists(path));
    assertEquals(4, new AtomicJsonStore(path, "test_snapshot").read().get().revision);
  }

  @Test
  public void tornInactiveSlotDoesNotDestroyActiveRecord() throws Exception {
    Path path = file();
    AtomicJsonStore store = fallback(path);
    store.write(value(1));
    store.write(value(2));
    Files.write(
        path.resolveSibling("snapshot.json.slot-a"),
        "{\"schemaVersion\":".getBytes(StandardCharsets.UTF_8));
    assertEquals(2, store.read().get().revision);
    assertEquals(3, store.write(value(3)).revision);
  }

  @Test
  public void tornPointerRecoversFromFullyDurableSlots() throws Exception {
    Path path = file();
    AtomicJsonStore store = fallback(path);
    store.write(value(1));
    store.write(value(2));
    Files.write(path.resolveSibling("snapshot.json.pointer"), new byte[] {'{'});
    assertEquals(2, store.read().get().revision);
  }

  @Test
  public void committedActiveSlotCorruptionNeverRollsBackToOlderAssets() throws Exception {
    Path path = file();
    AtomicJsonStore store = fallback(path);
    store.write(value(1));
    store.write(value(2));
    Files.write(path.resolveSibling("snapshot.json.slot-b"), new byte[] {'{'});
    try {
      store.read();
      fail();
    } catch (IOException e) {
      assertTrue(e.getMessage().contains("rolled back"));
    }
  }

  @Test
  public void newerUnknownSchemaIsQuarantinedEvenWhenOlderRecordIsReadable() throws Exception {
    Path path = file();
    AtomicJsonStore store = fallback(path);
    store.write(value(1));
    JsonObject unknown = new JsonObject();
    unknown.addProperty("schemaVersion", 2);
    Files.write(
        path.resolveSibling("snapshot.json.slot-b"),
        unknown.toString().getBytes(StandardCharsets.UTF_8));
    try {
      store.read();
      fail();
    } catch (AtomicJsonStore.UnsupportedSchemaException expected) {
    }
    assertTrue(Files.exists(path.resolveSibling("snapshot.json.slot-a")));
  }

  @Test
  public void failedAtomicReplaceKeepsPreviousRecordAndCleansTemporaryFile() throws Exception {
    Path path = file();
    AtomicJsonStore healthy = new AtomicJsonStore(path, "test_snapshot");
    healthy.write(value(1));
    AtomicJsonStore failed =
        new AtomicJsonStore(
            path,
            "test_snapshot",
            clock,
            (from, to) -> {
              throw new IOException("Injected failure");
            });
    try {
      failed.write(value(2));
      fail();
    } catch (IOException expected) {
    }
    assertEquals(1, healthy.read().get().revision);
    try (java.util.stream.Stream<Path> files = Files.list(path.getParent())) {
      assertFalse(files.anyMatch(p -> p.getFileName().toString().endsWith(".tmp")));
    }
  }

  @Test
  public void badPrimaryHashAndLinkedPathsAreRejected() throws Exception {
    Path path = file();
    AtomicJsonStore store = new AtomicJsonStore(path, "test_snapshot");
    store.write(value(1));
    JsonObject envelope =
        JsonParser.parseString(new String(Files.readAllBytes(path), StandardCharsets.UTF_8))
            .getAsJsonObject();
    envelope.getAsJsonObject("payload").addProperty("state", 99);
    Files.write(path, envelope.toString().getBytes(StandardCharsets.UTF_8));
    try {
      store.read();
      fail();
    } catch (IOException e) {
      assertTrue(e.getMessage().contains("hash mismatch"));
    }
    Path outside = file();
    Files.write(outside, new byte[] {1});
    Files.delete(path);
    Files.createSymbolicLink(path, outside);
    try {
      store.write(value(2));
      fail();
    } catch (IOException e) {
      assertTrue(e.getMessage().contains("Invalid store path"));
    }
    assertArrayEquals(new byte[] {1}, Files.readAllBytes(outside));
  }
}

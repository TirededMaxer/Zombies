package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.DefinitionCompiler;
import java.io.*;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Durable atomic JSON envelopes; unsupported atomic move uses two independently verified slots. */
public final class AtomicJsonStore {
  public interface AtomicMover {
    void replace(Path temporary, Path target) throws IOException;
  }

  public static final class Record {
    public final long revision;
    public final String writtenAtUtc;
    private final JsonElement payload;
    private final String hash;

    Record(long version, String time, JsonElement p, String hash) {
      revision = version;
      writtenAtUtc = time;
      payload = p.deepCopy();
      this.hash = hash;
    }

    public JsonElement payload() {
      return payload.deepCopy();
    }
  }

  private final Path target, a, b, pointer;
  private final String type;
  private final Clock clock;
  private final AtomicMover mover;

  public AtomicJsonStore(Path target, String type) {
    this(
        target,
        type,
        Clock.systemUTC(),
        (from, to) ->
            Files.move(
                from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING));
  }

  public AtomicJsonStore(Path target, String type, Clock clock, AtomicMover mover) {
    if (!type.matches("[a-z][a-z0-9_]{0,47}"))
      throw new IllegalArgumentException("Invalid document type");
    this.target = target.toAbsolutePath().normalize();
    this.type = type;
    this.clock = clock;
    this.mover = mover;
    String name = target.getFileName().toString();
    a = this.target.resolveSibling(name + ".slot-a");
    b = this.target.resolveSibling(name + ".slot-b");
    pointer = this.target.resolveSibling(name + ".pointer");
  }

  public synchronized boolean exists() throws IOException {
    ensurePaths();
    return Files.exists(target, LinkOption.NOFOLLOW_LINKS)
        || Files.exists(a, LinkOption.NOFOLLOW_LINKS)
        || Files.exists(b, LinkOption.NOFOLLOW_LINKS);
  }

  public synchronized Optional<Record> read() throws IOException {
    ensurePaths();
    List<Record> valid = new ArrayList<>();
    List<IOException> invalid = new ArrayList<>();
    for (Path p : Arrays.asList(target, a, b))
      if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)) {
        try {
          valid.add(readRecord(p));
        } catch (UnsupportedSchemaException e) {
          throw e;
        } catch (IOException e) {
          if (p.equals(target)) throw e;
          invalid.add(e);
        }
      }
    Pointer committed = readPointer();
    if (valid.isEmpty()) {
      if (committed != null) throw new IOException("Committed slot is missing or corrupt");
      if (!invalid.isEmpty()) throw invalid.get(0);
      return Optional.empty();
    }
    valid.sort(Comparator.comparingLong(r -> r.revision));
    Record latest = valid.get(valid.size() - 1);
    for (Record r : valid)
      if (r.revision == latest.revision && !r.hash.equals(latest.hash))
        throw new IOException("Conflicting records for storage revision " + latest.revision);
    if (committed != null) {
      if (latest.revision < committed.revision)
        throw new IOException("Committed record cannot be rolled back");
      if (latest.revision == committed.revision) {
        Record active = null;
        try {
          active = readRecord(committed.slot);
        } catch (IOException e) {
          throw new IOException("Committed active slot is corrupt", e);
        }
        if (active.revision != committed.revision || !active.hash.equals(committed.hash))
          throw new IOException("Committed pointer hash mismatch");
      }
    }
    return Optional.of(latest);
  }

  public synchronized Record write(JsonElement payload) throws IOException {
    ensurePaths();
    Optional<Record> current = read();
    long version = current.isPresent() ? Math.addExact(current.get().revision, 1) : 1;
    String time = DateTimeFormatter.ISO_INSTANT.format(clock.instant());
    JsonObject envelope = new JsonObject();
    envelope.addProperty("schemaVersion", 1);
    envelope.addProperty("documentType", type);
    envelope.addProperty("storageRevision", version);
    envelope.addProperty("writtenAtUtc", time);
    envelope.add("payload", payload.deepCopy());
    envelope.addProperty("payloadSha256", DefinitionCompiler.sha256(CanonicalJson.bytes(payload)));
    byte[] bytes = CanonicalJson.bytes(envelope);
    if (bytes.length > 32 * 1024 * 1024) throw new IOException("JSON envelope exceeds32MiB");
    Path temporary =
        target.resolveSibling("." + target.getFileName() + "-" + UUID.randomUUID() + ".tmp");
    writeForced(temporary, bytes, true);
    try {
      mover.replace(temporary, target);
      forceDirectory(target.getParent());
    } catch (AtomicMoveNotSupportedException unsupported) {
      Files.deleteIfExists(temporary);
      Path inactive = chooseInactive();
      writeForced(inactive, bytes, false);
      JsonObject p = new JsonObject();
      p.addProperty("schemaVersion", 1);
      p.addProperty("activeSlot", inactive.equals(a) ? "a" : "b");
      p.addProperty("storageRevision", version);
      p.addProperty("recordSha256", DefinitionCompiler.sha256(bytes));
      writeForced(pointer, CanonicalJson.bytes(p), false);
      forceDirectory(target.getParent());
    } catch (IOException error) {
      Files.deleteIfExists(temporary);
      throw error;
    }
    return new Record(version, time, payload, DefinitionCompiler.sha256(bytes));
  }

  private static final class Pointer {
    final long revision;
    final String hash;
    final Path slot;

    Pointer(long r, String h, Path s) {
      revision = r;
      hash = h;
      slot = s;
    }
  }

  private Pointer readPointer() throws IOException {
    if (!Files.exists(pointer, LinkOption.NOFOLLOW_LINKS)) return null;
    if (Files.size(pointer) > 4096) throw new IOException("Oversized storage pointer");
    try {
      JsonObject o =
          JsonParser.parseString(new String(Files.readAllBytes(pointer), StandardCharsets.UTF_8))
              .getAsJsonObject();
      if (o.has("schemaVersion") && exactLong(o.get("schemaVersion")) != 1)
        throw new UnsupportedSchemaException("Unsupported pointer schema");
      long v = exactLong(o.get("storageRevision"));
      String slot = o.get("activeSlot").getAsString(), hash = o.get("recordSha256").getAsString();
      if (v < 1 || !hash.matches("[a-f0-9]{64}") || !slot.equals("a") && !slot.equals("b"))
        return null;
      return new Pointer(v, hash, slot.equals("a") ? a : b);
    } catch (UnsupportedSchemaException e) {
      throw e;
    } catch (RuntimeException e) {
      return null;
    }
  }

  private Path chooseInactive() throws IOException {
    long av = slotVersion(a), bv = slotVersion(b);
    return av <= bv ? a : b;
  }

  private long slotVersion(Path p) throws IOException {
    if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) return -1;
    try {
      return readRecord(p).revision;
    } catch (UnsupportedSchemaException e) {
      throw e;
    } catch (IOException e) {
      return -1;
    }
  }

  private Record readRecord(Path file) throws IOException {
    if (Files.size(file) > 32 * 1024 * 1024) throw new IOException("Oversized JSON record");
    try {
      JsonObject e =
          JsonParser.parseString(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
              .getAsJsonObject();
      if (exactLong(e.get("schemaVersion")) != 1)
        throw new UnsupportedSchemaException("Unsupported schema in " + file.getFileName());
      if (!type.equals(e.get("documentType").getAsString()))
        throw new IOException("Wrong document type in " + file.getFileName());
      long version = exactLong(e.get("storageRevision"));
      if (version < 1) throw new IOException("Invalid storage revision");
      JsonElement payload = e.get("payload");
      if (payload == null
          || !DefinitionCompiler.sha256(CanonicalJson.bytes(payload))
              .equals(e.get("payloadSha256").getAsString()))
        throw new IOException("Payload hash mismatch in " + file.getFileName());
      String time = e.get("writtenAtUtc").getAsString();
      java.time.Instant.parse(time);
      return new Record(
          version, time, payload, DefinitionCompiler.sha256(Files.readAllBytes(file)));
    } catch (IOException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new IOException("Invalid JSON record " + file.getFileName(), e);
    }
  }

  private static long exactLong(JsonElement e) {
    if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
      throw new IllegalArgumentException("Expected integer");
    return new BigDecimal(e.getAsString()).longValueExact();
  }

  private void ensurePaths() throws IOException {
    Path parent = target.getParent();
    if (Files.isSymbolicLink(parent) || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS))
      throw new IOException("Invalid store directory");
    for (Path p : Arrays.asList(target, a, b, pointer))
      if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)
          && (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(p)))
        throw new IOException("Invalid store path " + p.getFileName());
  }

  private static void writeForced(Path file, byte[] bytes, boolean createNew) throws IOException {
    if (Files.isSymbolicLink(file)) throw new IOException("Refusing linked store path");
    Set<StandardOpenOption> options = new HashSet<>(Arrays.asList(StandardOpenOption.WRITE));
    if (createNew) options.add(StandardOpenOption.CREATE_NEW);
    else {
      options.add(StandardOpenOption.CREATE);
      options.add(StandardOpenOption.TRUNCATE_EXISTING);
    }
    try (FileChannel channel = FileChannel.open(file, options)) {
      ByteBuffer buffer = ByteBuffer.wrap(bytes);
      while (buffer.hasRemaining()) channel.write(buffer);
      channel.force(true);
    }
  }

  private static void forceDirectory(Path path) throws IOException {
    try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
      channel.force(true);
    } catch (FileSystemException | UnsupportedOperationException ignored) {
      /* Best effort directory fsync; the data file itself is always forced. */
    }
  }

  public static final class UnsupportedSchemaException extends IOException {
    UnsupportedSchemaException(String message) {
      super(message);
    }
  }
}

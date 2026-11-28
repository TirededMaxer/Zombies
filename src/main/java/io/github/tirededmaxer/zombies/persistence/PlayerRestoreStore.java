package io.github.tirededmaxer.zombies.persistence;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

/** Single-IO-writer repository using compare-and-set revisions and durable full originals. */
public final class PlayerRestoreStore implements RestoreCoordinator.Backend {
  private final Path directory;

  public PlayerRestoreStore(Path directory) throws IOException {
    this.directory = directory.toAbsolutePath().normalize();
    if (Files.isSymbolicLink(this.directory)) throw new IOException("Linked restore directory");
    Files.createDirectories(this.directory);
    if (!Files.isDirectory(this.directory, LinkOption.NOFOLLOW_LINKS))
      throw new IOException("Invalid restore directory");
  }

  private AtomicJsonStore store(UUID id) {
    return new AtomicJsonStore(directory.resolve(id.toString() + ".json"), "player_restore");
  }

  @Override
  public Optional<RestoreRecord> load(UUID id) throws IOException {
    Optional<AtomicJsonStore.Record> raw = store(id).read();
    if (!raw.isPresent()) return Optional.empty();
    try {
      RestoreRecord record =
          RestoreRecord.fromJson(raw.get().payload().getAsJsonObject(), raw.get().revision);
      if (!record.playerId.equals(id)) throw new IOException("Restore filename ownership mismatch");
      return Optional.of(record);
    } catch (RuntimeException error) {
      throw new IOException("Invalid original for " + id, error);
    }
  }

  @Override
  public RestoreRecord save(RestoreRecord candidate) throws IOException {
    // An old plugin worker may finish after bounded shutdown. CAS and write must share this
    // filesystem lease so another plugin instance cannot read a revision then overwrite it.
    Path lock = directory.resolve(candidate.playerId.toString() + ".writer.lock");
    if (Files.isSymbolicLink(lock)) throw new IOException("Linked restore writer lock");
    try (FileChannel channel =
            FileChannel.open(
                lock,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS);
        FileLock lease = channel.tryLock()) {
      if (lease == null) throw new IOException("Restore writer already active");
      return saveLocked(candidate);
    } catch (OverlappingFileLockException busy) {
      throw new IOException("Restore writer already active", busy);
    }
  }

  private RestoreRecord saveLocked(RestoreRecord candidate) throws IOException {
    Optional<RestoreRecord> existing = load(candidate.playerId);
    long expected = existing.isPresent() ? existing.get().storageRevision : 0;
    if (candidate.storageRevision != expected)
      throw new IOException("Stale restore storage revision");
    if (existing.isPresent()) {
      RestoreRecord old = existing.get();
      if (old.restoreId.equals(candidate.restoreId)) {
        if (!old.matchId.equals(candidate.matchId)
            || !old.original.sha256().equals(candidate.original.sha256()))
          throw new IOException("Attempt to replace owned original assets");
        if (old.stage.ordinal() >= RestoreRecord.Stage.RESTORED_DURABLE.ordinal()
            && candidate.stage.ordinal() < old.stage.ordinal())
          throw new IOException("Durably restored original cannot be replayed");
        if (candidate.stage != RestoreRecord.Stage.RESTORE_PENDING
            && candidate.stage.ordinal() < old.stage.ordinal())
          throw new IOException("Restore stage regression");
        if (candidate.stage != RestoreRecord.Stage.RESTORE_PENDING
            && candidate.stage.ordinal() > old.stage.ordinal() + 1)
          throw new IOException("Restore proof stage skipped");
        if (!old.rejoinEligible && candidate.rejoinEligible)
          throw new IOException("Cannot restore revoked rejoin");
      } else if (old.stage != RestoreRecord.Stage.RELEASED
          || candidate.stage != RestoreRecord.Stage.SNAPSHOT_DURABLE)
        throw new IOException("Another original restore ID is still owned");
    } else if (candidate.stage != RestoreRecord.Stage.SNAPSHOT_DURABLE)
      throw new IOException("Cannot restore without an original");
    AtomicJsonStore.Record written = store(candidate.playerId).write(candidate.toJson());
    return candidate.stored(written.revision);
  }

  /** New ingress can replace only a released original, carrying its current CAS revision. */
  public static RestoreRecord newIngress(
      UUID player, UUID match, PlayerSnapshot original, Optional<RestoreRecord> old) {
    if (old.isPresent() && old.get().stage != RestoreRecord.Stage.RELEASED)
      throw new IllegalStateException("Pending original must be restored before new ingress");
    return new RestoreRecord(player, match, original)
        .stored(old.isPresent() ? old.get().storageRevision : 0);
  }

  public List<UUID> knownPlayers() throws IOException {
    SortedSet<UUID> ids = new TreeSet<>(Comparator.comparing(UUID::toString));
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
      for (Path entry : entries) {
        String name = entry.getFileName().toString();
        int cut = name.indexOf(".json");
        if (cut != 36) continue;
        String suffix = name.substring(cut);
        if (!Arrays.asList(".json", ".json.slot-a", ".json.slot-b", ".json.pointer")
            .contains(suffix)) continue;
        try {
          UUID id = UUID.fromString(name.substring(0, cut));
          if (id.toString().equals(name.substring(0, cut))) ids.add(id);
        } catch (IllegalArgumentException ignored) {
          /* Foreign files never become asset records. */
        }
      }
    }
    return Collections.unmodifiableList(new ArrayList<>(ids));
  }
}

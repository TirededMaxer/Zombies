package io.github.tirededmaxer.zombies.world;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.persistence.AtomicJsonStore;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** File-only side of the world lifecycle. Bukkit world load/unload always occurs separately. */
public final class WorldTemplateService {
  private final TemplateManifest manifest;
  private final Set<String> ownershipFingerprints;
  private final java.util.function.Function<Path, AtomicJsonStore> markerStores;

  public WorldTemplateService(TemplateManifest manifest) {
    this(manifest, path -> new AtomicJsonStore(path, "world_instance"));
  }

  public WorldTemplateService(
      TemplateManifest manifest, java.util.function.Function<Path, AtomicJsonStore> markerStores) {
    this(manifest, Collections.singleton(manifest.fingerprint), markerStores);
  }

  public WorldTemplateService(TemplateManifest manifest, Set<String> ownershipFingerprints) {
    this(manifest, ownershipFingerprints, path -> new AtomicJsonStore(path, "world_instance"));
  }

  private WorldTemplateService(TemplateManifest manifest, Set<String> ownershipFingerprints,
      java.util.function.Function<Path, AtomicJsonStore> markerStores) {
    this.manifest = manifest;
    this.ownershipFingerprints = new HashSet<>(ownershipFingerprints);
    this.markerStores = markerStores;
  }

  public void validate(Path template) throws IOException {
    Path root = checkedDirectory(template);
    for (TemplateManifest.FileEntry e : manifest.files) {
      Path file = root.resolve(e.path);
      noSymlinks(root, file);
      if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
          || Files.size(file) != e.bytes
          || !DefinitionCompiler.sha256(Files.readAllBytes(file)).equals(e.sha256))
        throw new IOException("Template hash mismatch: " + e.path);
    }
  }

  public Path cloneWorld(Path template, Path worldContainer, UUID matchId) throws IOException {
    validate(template);
    Path container = checkedDirectory(worldContainer),
        target = container.resolve("zombies_" + matchId);
    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
      throw new FileAlreadyExistsException(target.toString());
    Files.createDirectory(target);
    boolean owned = false;
    try {
      writeManifest(target, matchId, false);
      owned = true;
      for (TemplateManifest.FileEntry e : manifest.files) {
        Path to = target.resolve(e.path);
        Files.createDirectories(to.getParent());
        Files.copy(template.resolve(e.path), to);
        forceFile(to);
      }
      validate(target);
      writeManifest(target, matchId, true);
      forceDirectory(container);
      return target;
    } catch (IOException | RuntimeException error) {
      try {
        if (owned) deleteOwned(container, matchId);
        else deleteTree(target);
      } catch (IOException cleanup) {
        error.addSuppressed(cleanup);
      }
      throw error;
    }
  }

  /** Caller must already have moved all players and successfully unloaded this exact world. */
  public void deleteOwned(Path worldContainer, UUID matchId) throws IOException {
    Path container = checkedDirectory(worldContainer),
        target = container.resolve("zombies_" + matchId);
    if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return;
    Path root = checkedDirectory(target);
    verifyOwnership(root, matchId);
    deleteOwnedTree(root);
    forceDirectory(container);
  }

  /** Discover only independently verified direct children; invalid markers remain untouched. */
  public List<UUID> ownedInstances(
      Path worldContainer, java.util.function.Consumer<IOException> rejected) throws IOException {
    Path container = checkedDirectory(worldContainer);
    List<UUID> result = new ArrayList<>();
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(container, "zombies_*")) {
      for (Path entry : entries) {
        String name = entry.getFileName().toString();
        UUID id;
        try {
          id = UUID.fromString(name.substring("zombies_".length()));
          if (!name.equals("zombies_" + id)) continue;
        } catch (IllegalArgumentException invalid) {
          continue;
        }
        try {
          verifyOwnership(checkedDirectory(entry), id);
          result.add(id);
        } catch (IOException | RuntimeException invalid) {
          rejected.accept(
              new IOException("Instance retained without ownership proof: " + name, invalid));
        }
      }
    }
    Collections.sort(result);
    return result;
  }

  private void verifyOwnership(Path root, UUID matchId) throws IOException {
    Path marker = root.resolve("zombies-instance.json");
    AtomicJsonStore store = markerStores.apply(marker);
    if (!store.exists()) throw new IOException("Refusing unmanaged world deletion");
    JsonObject o;
    try {
      if (Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
        JsonObject primary =
            JsonParser.parseString(new String(Files.readAllBytes(marker), StandardCharsets.UTF_8))
                .getAsJsonObject();
        // Backward-compatible read of the first development version's bare ownership marker.
        o = primary.has("documentType") ? store.read().get().payload().getAsJsonObject() : primary;
      } else o = store.read().get().payload().getAsJsonObject();
    } catch (RuntimeException error) {
      throw new IOException("Invalid instance marker", error);
    }
    if (o.get("schemaVersion").getAsInt() != 1
        || !"Zombies".equals(o.get("owner").getAsString())
        || !matchId.toString().equals(o.get("matchId").getAsString())
        || !ownershipFingerprints.contains(o.get("templateFingerprint").getAsString()))
      throw new IOException("Instance ownership mismatch");
  }

  private void writeManifest(Path root, UUID match, boolean ready) throws IOException {
    JsonObject o = new JsonObject();
    o.addProperty("schemaVersion", 1);
    o.addProperty("owner", "Zombies");
    o.addProperty("matchId", match.toString());
    o.addProperty("templateFingerprint", manifest.fingerprint);
    o.addProperty("ready", ready);
    markerStores.apply(root.resolve("zombies-instance.json")).write(o);
  }

  private static Path checkedDirectory(Path path) throws IOException {
    Path abs = path.toAbsolutePath().normalize();
    if (Files.isSymbolicLink(abs) || !Files.isDirectory(abs, LinkOption.NOFOLLOW_LINKS))
      throw new IOException("Not a real directory: " + abs);
    return abs.toRealPath();
  }

  private static void noSymlinks(Path root, Path file) throws IOException {
    Path current = root;
    for (Path part : root.relativize(file)) {
      current = current.resolve(part);
      if (Files.isSymbolicLink(current))
        throw new IOException("Symbolic link in template: " + current);
    }
  }

  private static void forceFile(Path file) throws IOException {
    try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
      channel.force(true);
    }
  }

  private static void forceDirectory(Path path) throws IOException {
    try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
      channel.force(true);
    } catch (FileSystemException | UnsupportedOperationException ignored) {
      /* Directory fsync is not supported on all target filesystems. */
    }
  }

  private static void deleteTree(Path root) throws IOException {
    Files.walkFileTree(
        root,
        new SimpleFileVisitor<Path>() {
          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
              throws IOException {
            Files.delete(file);
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult postVisitDirectory(Path dir, IOException error)
              throws IOException {
            if (error != null) throw error;
            Files.delete(dir);
            return FileVisitResult.CONTINUE;
          }
        });
  }

  /** A failed content deletion must retain the proof required by the next cleanup attempt. */
  private static void deleteOwnedTree(Path root) throws IOException {
    String marker = "zombies-instance.json";
    Set<String> proof =
        new HashSet<>(
            Arrays.asList(marker, marker + ".slot-a", marker + ".slot-b", marker + ".pointer"));
    Files.walkFileTree(
        root,
        new SimpleFileVisitor<Path>() {
          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
              throws IOException {
            if (!file.getParent().equals(root) || !proof.contains(file.getFileName().toString()))
              Files.delete(file);
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult postVisitDirectory(Path directory, IOException error)
              throws IOException {
            if (error != null) throw error;
            if (!directory.equals(root)) Files.delete(directory);
            return FileVisitResult.CONTINUE;
          }
        });
    forceDirectory(root);
    for (String name :
        Arrays.asList(marker + ".pointer", marker + ".slot-a", marker + ".slot-b", marker))
      Files.deleteIfExists(root.resolve(name));
    Files.delete(root);
  }
}

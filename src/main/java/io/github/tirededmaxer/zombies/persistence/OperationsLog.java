package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Bounded operational records on the existing settings worker; never owns gameplay durability. */
public final class OperationsLog {
  private final Path directory;
  private final Executor executor;
  private final Consumer<Throwable> failures;
  private final AtomicInteger pending = new AtomicInteger();
  private LocalDate cleanedDay;
  private int cleanedRetention;

  public OperationsLog(Path directory, Executor executor, Consumer<Throwable> failures) {
    this.directory = directory;
    this.executor = executor;
    this.failures = failures;
  }

  /** The caller supplies detached values and its already validated retention configuration. */
  public boolean offer(JsonObject record, int retentionDays) {
    if (pending.incrementAndGet() > 16) {
      pending.decrementAndGet();
      return false;
    }
    final Instant now = Instant.now();
    final LocalDate day = now.atZone(ZoneOffset.UTC).toLocalDate();
    final byte[] bytes;
    try {
      JsonObject frozen = record.deepCopy();
      frozen.addProperty("utc", now.toString());
      bytes = (frozen.toString() + "\n").getBytes(StandardCharsets.UTF_8);
      executor.execute(
          () -> {
            try {
              Files.createDirectories(directory);
              if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Operational log directory is not an owned directory");
              Path file = directory.resolve("operations-" + day + ".jsonl");
              Files.write(
                  file,
                  bytes,
                  StandardOpenOption.CREATE,
                  StandardOpenOption.APPEND,
                  LinkOption.NOFOLLOW_LINKS);
              if (!day.equals(cleanedDay) || cleanedRetention != retentionDays) {
                prune(day, retentionDays);
                cleanedDay = day;
                cleanedRetention = retentionDays;
              }
            } catch (IOException | RuntimeException failure) {
              failures.accept(failure);
            } finally {
              pending.decrementAndGet();
            }
          });
      return true;
    } catch (RuntimeException failure) {
      pending.decrementAndGet();
      failures.accept(failure);
      return false;
    }
  }

  private void prune(LocalDate day, int retentionDays) throws IOException {
    // Today is one of the retained days. Recovery, journals and formal results live elsewhere.
    LocalDate oldest = day.minusDays(Math.max(1, retentionDays) - 1L);
    try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "operations-*.jsonl")) {
      for (Path file : files) {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
        String name = file.getFileName().toString();
        if (!name.matches("operations-[0-9]{4}-[0-9]{2}-[0-9]{2}\\.jsonl")) continue;
        try {
          if (LocalDate.parse(name.substring(11, 21)).isBefore(oldest)) Files.delete(file);
        } catch (DateTimeException invalidName) {
          // Unknown files are not a cleanup candidate.
        }
      }
    }
  }
}

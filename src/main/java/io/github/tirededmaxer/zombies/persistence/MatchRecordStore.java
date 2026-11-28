package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.definition.DefinitionCompiler;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** One bounded IO worker for committed match records, results and atomic aggregate statistics. */
public final class MatchRecordStore implements AutoCloseable {
  private static final class StorageBusy extends IOException {
    StorageBusy(Throwable cause) {
      super("Match storage still held by another owner", cause);
    }
  }

  public static final List<String> COUNTERS =
      Collections.unmodifiableList(
          Arrays.asList(
              "zombiesKilled",
              "roundsSurvived",
              "doorsOpened",
              "windowsRepaired",
              "teammatesRevived",
              "deaths",
              "timeSurvivedTicks"));

  public final class Match {
    public final UUID id;
    private final Deque<Work> pending = new ArrayDeque<>();
    private long nextSequence = 1, acknowledged;
    private String resultHash;
    private boolean resultDurable;
    private boolean releaseAfterWrite;

    private Match(UUID id) {
      this.id = id;
    }

    public void event(String eventId, String type, long tick, JsonObject payload) {
      primary();
      Checks.require(resultHash == null, "Journal event after frozen result");
      enqueue(new Work(this, Kind.JOURNAL, nextSequence, eventId, type, tick, payload));
      nextSequence++;
    }

    public void snapshot(JsonObject value) {
      primary();
      if (resultHash != null) return;
      // Replace an unscheduled diagnostic snapshot; never replace a committed journal/result.
      for (Iterator<Work> i = pending.iterator(); i.hasNext(); ) {
        Work w = i.next();
        if (w.kind == Kind.SNAPSHOT && !inFlight.contains(w)) i.remove();
      }
      enqueue(new Work(this, Kind.SNAPSHOT, 0, null, null, 0, value));
    }

    public void result(JsonObject value) {
      primary();
      Checks.require(id.toString().equals(value.get("matchId").getAsString()), "Foreign result");
      String hash = DefinitionCompiler.sha256(CanonicalJson.bytes(value));
      if (resultHash != null) {
        Checks.require(resultHash.equals(hash), "Changed immutable result");
        return;
      }
      enqueue(new Work(this, Kind.RESULT, 0, null, null, 0, value));
      resultHash = hash;
    }

    private void enqueue(Work work) {
      Checks.require(!closed && !stopping && matches.get(id) == this, "Closed match store");
      Checks.require(pending.size() < 2000, "Match journal backlog exceeds 2000 records");
      pending.addLast(work);
    }

    /** Header must be durable; a slow journal withdraws readiness before further transactions. */
    public boolean ready() {
      primary();
      return initialized
          && acknowledged > 0
          && pending.size() < 2000
          && (pending.isEmpty() || serviceTick - pending.peekFirst().created <= 40);
    }

    public boolean durable() {
      primary();
      return resultDurable && pending.isEmpty();
    }

    public int pending() {
      primary();
      return pending.size();
    }

    public long appliedSequence() {
      primary();
      return nextSequence - 1;
    }

    public long acknowledgedSequence() {
      primary();
      return acknowledged;
    }

    public void release() {
      primary();
      Checks.require(durable(), "Match persistence still owned");
      matches.remove(id, this);
    }

    /** Construction failed before admission; the global owner still drains its abort record. */
    public void releaseAfterWrite() {
      primary();
      releaseAfterWrite = true;
    }
  }

  private enum Kind {
    JOURNAL,
    SNAPSHOT,
    RESULT
  }

  private final class Work {
    final Match match;
    final Kind kind;
    final long sequence, tick, created;
    final String eventId, type;
    final byte[] payload;

    Work(
        Match match,
        Kind kind,
        long sequence,
        String eventId,
        String type,
        long tick,
        JsonObject p) {
      this.match = match;
      this.kind = kind;
      this.sequence = sequence;
      this.eventId = eventId;
      this.type = type;
      this.tick = tick;
      created = serviceTick;
      payload = CanonicalJson.bytes(p);
      Checks.require(payload.length <= 128 * 1024, "Oversized match record");
    }
  }

  private static final class Journal {
    long sequence, validBytes;
    String hash = "";
    JsonObject header;
    boolean terminal;
    final LinkedHashMap<Long, String> recent = new LinkedHashMap<>();

    void accept(long sequence, String hash) {
      this.sequence = sequence;
      this.hash = hash;
      recent.put(sequence, hash);
      if (recent.size() > 256) recent.remove(recent.keySet().iterator().next());
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Path root;
  private final Consumer<Throwable> failures;
  private final Queue<Throwable> diagnostics = new ConcurrentLinkedQueue<>();
  private final ExecutorService io;
  private FileChannel leaseChannel;
  private FileLock lease;
  private final LinkedHashMap<UUID, Match> matches = new LinkedHashMap<>();
  private final Map<UUID, Journal> journals = new HashMap<>(); // IO-worker-only cache
  private final AtomicJsonStore totals;
  private Future<JsonObject> job;
  private List<Work> inFlight = Collections.emptyList();
  private JsonObject workerStats, publicStats;
  private long serviceTick, retryAt, nextMaintenance = 72000;
  private UUID cursor;
  private boolean initialized, stopping, closed;

  public MatchRecordStore(Path stateRoot, Consumer<Throwable> failures) {
    root = stateRoot.toAbsolutePath().normalize();
    this.failures = Objects.requireNonNull(failures);
    totals = new AtomicJsonStore(root.resolve("stats/snapshot.json"), "stats");
    io =
        Executors.newSingleThreadExecutor(
            r -> {
              Thread t = new Thread(r, "Zombies-match-io");
              t.setDaemon(true);
              return t;
            });
    job = io.submit(this::initialize);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Match store off owner thread");
  }

  public boolean ready() {
    primary();
    return initialized && !closed && !stopping;
  }

  public int pending() {
    primary();
    int count = job != null && inFlight.isEmpty() ? 1 : 0;
    for (Match match : matches.values()) count += match.pending.size();
    return count;
  }

  public Match begin(UUID id, JsonObject header) {
    primary();
    Checks.require(ready() && !matches.containsKey(id), "Unavailable/duplicate match store");
    Match match = new Match(Objects.requireNonNull(id));
    matches.put(id, match);
    match.event("begin", "MATCH_PREPARED", 0, header);
    return match;
  }

  public JsonObject statistics() {
    primary();
    Checks.require(initialized, "Statistics audit pending");
    return publicStats.deepCopy();
  }

  /** Main-thread pump; no filesystem or native player operation runs on this thread. */
  public void tick(long tick) {
    primary();
    Checks.require(!closed && tick >= serviceTick, "Invalid match storage clock");
    serviceTick = tick;
    Throwable diagnostic;
    while ((diagnostic = diagnostics.poll()) != null) failures.accept(diagnostic);
    if (job != null) {
      if (!job.isDone()) return;
      try {
        publicStats = job.get();
        initialized = true;
        for (Work w : inFlight) {
          Checks.require(w.match.pending.peekFirst() == w, "Changed committed IO prefix");
          w.match.pending.removeFirst();
          if (w.kind == Kind.JOURNAL) w.match.acknowledged = w.sequence;
          if (w.kind == Kind.RESULT) w.match.resultDurable = true;
        }
      } catch (InterruptedException error) {
        Thread.currentThread().interrupt();
        failures.accept(error);
        retryAt = tick + 20;
      } catch (ExecutionException error) {
        if (!(error.getCause() instanceof StorageBusy)) failures.accept(error.getCause());
        retryAt = tick + 20;
      } finally {
        job = null;
        inFlight = Collections.emptyList();
      }
    }
    if (tick < retryAt) return;
    for (Match match : new ArrayList<>(matches.values()))
      if (match.releaseAfterWrite && match.durable()) match.release();
    if (!initialized) {
      job = io.submit(this::initialize);
      return;
    }
    List<Match> order = new ArrayList<>(matches.values());
    if (cursor != null) {
      int index = -1;
      for (int i = 0; i < order.size(); i++) if (order.get(i).id.equals(cursor)) index = i;
      if (index >= 0) Collections.rotate(order, -(index + 1));
    }
    for (Match match : order) {
      if (match.pending.isEmpty()) continue;
      List<Work> batch = new ArrayList<>();
      for (Work w : match.pending) {
        batch.add(w);
        if (batch.size() == 256) break;
      }
      inFlight = Collections.unmodifiableList(batch);
      cursor = match.id;
      job = io.submit(() -> writeBatch(batch));
      return;
    }
    if (!stopping && tick >= nextMaintenance) {
      nextMaintenance = tick + 72000;
      job =
          io.submit(
              () -> {
                pruneCompletedLogs();
                return workerStats;
              });
    }
  }

  private JsonObject initialize() throws IOException {
    directory(root.resolve("matches"));
    directory(root.resolve("results"));
    directory(root.resolve("stats"));
    acquireLease();
    Optional<AtomicJsonStore.Record> saved = totals.read();
    workerStats = saved.isPresent() ? saved.get().payload().getAsJsonObject() : newStats();
    if (workerStats.get("schemaVersion").getAsInt() != 1
        || !workerStats.has("players")
        || !workerStats.has("appliedResults"))
      throw new IOException("Unsupported statistics payload");
    // Rebuild calendar buckets once, including results aggregated before this feature existed.
    workerStats.add("roundLeaderboards", new JsonObject());
    workerStats.add("maps", new JsonObject());
    // Result envelopes are the replay authority, including two-slot atomic-move fallback files.
    SortedSet<UUID> results = new TreeSet<>();
    try (DirectoryStream<Path> paths = Files.newDirectoryStream(root.resolve("results"))) {
      for (Path path : paths) {
        String name = path.getFileName().toString();
        int end = name.indexOf(".json");
        if (end != 36) continue;
        try {
          results.add(UUID.fromString(name.substring(0, end)));
        } catch (IllegalArgumentException invalid) {
          throw new IOException("Unknown result file", invalid);
        }
      }
    }
    for (UUID id : results) {
      JsonObject result;
      try {
        result =
            resultStore(id)
                .read()
                .orElseThrow(() -> new IOException("Missing result"))
                .payload()
                .getAsJsonObject();
      } catch (IOException | RuntimeException invalid) {
        diagnostics.add(new IOException("Result isolated without replay: " + id, invalid));
        continue;
      }
      // Existing totals already include this result; calendar buckets are rebuilt separately.
      if (workerStats.getAsJsonObject("appliedResults").has(id.toString())) {
        RoundLeaderboardTotals.add(workerStats, result, java.time.ZoneId.systemDefault());
        addMapStatistics(workerStats, result);
      }
      // A valid result with an aggregate write failure remains a retry, never an isolated result.
      aggregate(result);
    }
    try (DirectoryStream<Path> paths = Files.newDirectoryStream(root.resolve("matches"))) {
      for (Path path : paths) {
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path))
          throw new IOException("Unsafe match directory " + path);
        UUID id;
        try {
          id = UUID.fromString(path.getFileName().toString());
        } catch (IllegalArgumentException invalid) {
          throw new IOException("Unknown match directory", invalid);
        }
        if (results.contains(id)) continue;
        Path file = path.resolve("journal.jsonl");
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) continue;
        // Corrupt journals stay untouched and unranked; report without inventing gameplay results.
        try {
          Journal journal = readJournal(id);
          if (journal.header == null) continue;
          JsonObject aborted = new JsonObject();
          aborted.addProperty("schemaVersion", 1);
          aborted.addProperty("matchId", id.toString());
          aborted.addProperty("outcome", "ABORTED");
          aborted.addProperty("ranked", false);
          aborted.addProperty("terminalReason", "TECHNICAL_ABORT_RESTART");
          aborted.addProperty("endUtc", Instant.now().toString());
          aborted.add("roster", new JsonArray());
          if (!journal.terminal) {
            byte[] record =
                journalRecord(
                    id,
                    journal.sequence + 1,
                    "restart.abort",
                    "TECHNICAL_ABORT",
                    0,
                    aborted,
                    journal.hash);
            append(file, record);
          }
          resultStore(id).write(aborted);
          aggregate(aborted);
        } catch (IOException | RuntimeException invalid) {
          diagnostics.add(
              new IOException("Journal isolated without gameplay recovery: " + id, invalid));
        }
      }
    }
    pruneCompletedLogs();
    return workerStats;
  }

  /** Held by this IO worker until its final committed prefixes have finished. */
  private void acquireLease() throws IOException {
    if (lease != null && lease.isValid()) return;
    Path path = root.resolve(".match-store.lock");
    if (Files.isSymbolicLink(path)) throw new IOException("Unsafe match storage lock");
    FileChannel channel =
        FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    try {
      FileLock claimed = channel.tryLock();
      if (claimed == null) throw new StorageBusy(null);
      leaseChannel = channel;
      lease = claimed;
    } catch (IOException | RuntimeException error) {
      try {
        channel.close();
      } catch (IOException closing) {
        error.addSuppressed(closing);
      }
      if (error instanceof StorageBusy) throw (StorageBusy) error;
      if (error instanceof OverlappingFileLockException) throw new StorageBusy(error);
      throw new IOException("Match storage ownership unavailable", error);
    }
  }

  private void releaseLease() {
    try {
      if (leaseChannel != null) leaseChannel.close();
    } catch (IOException failure) {
      diagnostics.add(failure);
    } finally {
      lease = null;
      leaseChannel = null;
    }
  }

  private static final class CompletedLog {
    final UUID id;
    final Instant ended;

    CompletedLog(UUID id, Instant ended) {
      this.id = id;
      this.ended = ended;
    }
  }

  /**
   * Results and aggregate deduplication remain permanent; only verified finished diagnostics age
   * out.
   */
  private void pruneCompletedLogs() throws IOException {
    List<CompletedLog> completed = new ArrayList<>();
    JsonObject applied = workerStats.getAsJsonObject("appliedResults");
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(root.resolve("matches"))) {
      for (Path entry : entries) {
        UUID id;
        try {
          id = UUID.fromString(entry.getFileName().toString());
        } catch (IllegalArgumentException unknown) {
          continue;
        }
        if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)
            || Files.isSymbolicLink(entry)
            || !applied.has(id.toString())) continue;
        try {
          JsonObject result =
              resultStore(id)
                  .read()
                  .orElseThrow(() -> new IOException("Missing retained result"))
                  .payload()
                  .getAsJsonObject();
          if (!id.toString().equals(result.get("matchId").getAsString())
              || !DefinitionCompiler.sha256(CanonicalJson.bytes(result))
                  .equals(applied.get(id.toString()).getAsString()))
            throw new IOException("Result differs from durable aggregate");
          completed.add(new CompletedLog(id, Instant.parse(result.get("endUtc").getAsString())));
        } catch (IOException | RuntimeException invalid) {
          diagnostics.add(new IOException("Completed diagnostics retained: " + id, invalid));
        }
      }
    }
    completed.sort(
        Comparator.comparing((CompletedLog log) -> log.ended)
            .reversed()
            .thenComparing(log -> log.id));
    Instant cutoff = Instant.now().minus(Duration.ofDays(7));
    Set<String> permitted =
        new HashSet<>(
            Arrays.asList(
                "journal.jsonl",
                "snapshot.json",
                "snapshot.json.slot-a",
                "snapshot.json.slot-b",
                "snapshot.json.pointer"));
    for (int i = 0; i < completed.size(); i++) {
      CompletedLog log = completed.get(i);
      if (i < 50 && !log.ended.isBefore(cutoff)) continue;
      Path path = root.resolve("matches/" + log.id);
      try {
        // Audit the chain before deletion; corrupt or unfinished evidence is never silently pruned.
        Journal journal = readJournal(log.id);
        if (Files.exists(path.resolve("journal.jsonl"), LinkOption.NOFOLLOW_LINKS)
            && !journal.terminal) continue;
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
          for (Path child : children) {
            if (!permitted.contains(child.getFileName().toString())
                || !Files.isRegularFile(child, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(child))
              throw new IOException("Unexpected diagnostic file; cleanup refused");
            files.add(child);
          }
        }
        files.sort(
            Comparator.comparing(file -> file.getFileName().toString().equals("journal.jsonl")));
        for (Path file : files) Files.delete(file);
        Files.delete(path);
        journals.remove(log.id);
      } catch (IOException | RuntimeException retained) {
        diagnostics.add(new IOException("Diagnostic cleanup remains pending: " + log.id, retained));
      }
    }
  }

  private static JsonObject newStats() {
    JsonObject value = new JsonObject();
    value.addProperty("schemaVersion", 1);
    value.add("players", new JsonObject());
    value.add("appliedResults", new JsonObject());
    return value;
  }

  private JsonObject writeBatch(List<Work> batch) throws IOException {
    UUID match = batch.get(0).match.id;
    try {
      Journal journal = journals.get(match);
      if (journal == null) {
        journal = readJournal(match);
        journals.put(match, journal);
      }
      List<byte[]> writes = new ArrayList<>();
      for (Work w : batch) {
        JsonObject payload =
            JsonParser.parseString(new String(w.payload, StandardCharsets.UTF_8)).getAsJsonObject();
        if (w.kind == Kind.JOURNAL) {
          if (w.sequence <= journal.sequence) {
            String existing = journal.recent.get(w.sequence);
            // A completed write whose ack was lost must have the same event/payload at that
            // sequence.
            if (existing == null
                || !existing.equals(eventIdentity(w.eventId, w.type, w.tick, payload)))
              throw new IOException("Conflicting journal retry " + w.sequence);
            continue;
          }
          if (w.sequence != journal.sequence + 1) throw new IOException("Journal sequence gap");
          byte[] record =
              journalRecord(match, w.sequence, w.eventId, w.type, w.tick, payload, journal.hash);
          writes.add(record);
          journal.sequence = w.sequence;
          journal.hash = DefinitionCompiler.sha256(record);
          journal.recent.put(w.sequence, eventIdentity(w.eventId, w.type, w.tick, payload));
          if (journal.recent.size() > 256)
            journal.recent.remove(journal.recent.keySet().iterator().next());
        } else if (w.kind == Kind.SNAPSHOT) {
          append(journalPath(match), writes);
          writes.clear();
          payload.addProperty("lastAcknowledgedSequence", journal.sequence);
          new AtomicJsonStore(root.resolve("matches/" + match + "/snapshot.json"), "match_snapshot")
              .write(payload);
        } else {
          append(journalPath(match), writes);
          writes.clear();
          AtomicJsonStore result = resultStore(match);
          Optional<AtomicJsonStore.Record> old = result.read();
          if (old.isPresent()) {
            if (!Arrays.equals(CanonicalJson.bytes(old.get().payload()), w.payload))
              throw new IOException("Different durable result for " + match);
          } else result.write(payload);
          aggregate(payload);
          journals.remove(match);
        }
      }
      append(journalPath(match), writes);
      // Published totals are never mutated; updates replace them with a separately copied payload.
      return workerStats;
    } catch (IOException | RuntimeException error) {
      journals.remove(
          match); // Retry audits the actual file, never assumes a failed force did nothing.
      throw error;
    }
  }

  private static String eventIdentity(String id, String type, long tick, JsonObject payload) {
    JsonObject value = new JsonObject();
    value.addProperty("eventId", id);
    value.addProperty("type", type);
    value.addProperty("tick", tick);
    value.add("payload", payload);
    return DefinitionCompiler.sha256(CanonicalJson.bytes(value));
  }

  private static byte[] journalRecord(
      UUID id,
      long sequence,
      String eventId,
      String type,
      long tick,
      JsonObject payload,
      String previous) {
    JsonObject record = new JsonObject();
    record.addProperty("schemaVersion", 1);
    record.addProperty("sequence", sequence);
    record.addProperty("matchId", id.toString());
    record.addProperty("tick", tick);
    record.addProperty("eventId", eventId);
    record.addProperty("type", type);
    record.addProperty("previousRecordHash", previous);
    record.addProperty("payloadHash", DefinitionCompiler.sha256(CanonicalJson.bytes(payload)));
    record.add("payload", payload);
    return CanonicalJson.bytes(record);
  }

  private Journal readJournal(UUID id) throws IOException {
    Path path = journalPath(id);
    directory(path.getParent());
    Journal state = new Journal();
    if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return state;
    if (Files.isSymbolicLink(path) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
      throw new IOException("Unsafe journal path");
    try (InputStream in = new BufferedInputStream(Files.newInputStream(path))) {
      ByteArrayOutputStream line = new ByteArrayOutputStream();
      int b;
      while ((b = in.read()) != -1) {
        if (b != '\n') {
          if (line.size() >= 256 * 1024) throw new IOException("Oversized journal line");
          line.write(b);
          continue;
        }
        byte[] raw = line.toByteArray();
        line.reset();
        try {
          JsonObject value =
              JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject();
          long sequence = value.get("sequence").getAsLong();
          JsonObject payload = value.getAsJsonObject("payload");
          if (value.get("schemaVersion").getAsInt() != 1
              || sequence != state.sequence + 1
              || !id.toString().equals(value.get("matchId").getAsString())
              || !state.hash.equals(value.get("previousRecordHash").getAsString())
              || !DefinitionCompiler.sha256(CanonicalJson.bytes(payload))
                  .equals(value.get("payloadHash").getAsString())
              || !Arrays.equals(raw, CanonicalJson.bytes(value)))
            throw new IOException("Broken journal chain at " + sequence);
          String type = value.get("type").getAsString();
          state.accept(sequence, DefinitionCompiler.sha256(raw));
          state.recent.put(
              sequence,
              eventIdentity(
                  value.get("eventId").getAsString(),
                  type,
                  value.get("tick").getAsLong(),
                  payload));
          if (sequence == 1 && type.equals("MATCH_PREPARED")) state.header = payload;
          state.terminal |= type.equals("MATCH_TERMINAL") || type.equals("TECHNICAL_ABORT");
          state.validBytes += raw.length + 1;
        } catch (RuntimeException malformed) {
          throw new IOException("Malformed journal", malformed);
        }
      }
      if (line.size() > 0) {
        try (FileChannel file = FileChannel.open(path, StandardOpenOption.WRITE)) {
          file.truncate(state.validBytes);
          file.force(true);
        }
      }
    }
    return state;
  }

  private Path journalPath(UUID id) {
    return root.resolve("matches/" + id + "/journal.jsonl");
  }

  private AtomicJsonStore resultStore(UUID id) {
    return new AtomicJsonStore(root.resolve("results/" + id + ".json"), "match_result");
  }

  private static void directory(Path path) throws IOException {
    Path part = path.getRoot();
    for (Path element : path) {
      part = part.resolve(element);
      if (Files.exists(part, LinkOption.NOFOLLOW_LINKS)) {
        if (Files.isSymbolicLink(part) || !Files.isDirectory(part, LinkOption.NOFOLLOW_LINKS))
          throw new IOException("Unsafe storage directory " + part);
      } else Files.createDirectory(part);
    }
  }

  private static void append(Path path, byte[] record) throws IOException {
    append(path, Collections.singletonList(record));
  }

  private static void append(Path path, List<byte[]> records) throws IOException {
    if (records.isEmpty()) return;
    directory(path.getParent());
    if (Files.isSymbolicLink(path)) throw new IOException("Linked journal");
    boolean created = !Files.exists(path, LinkOption.NOFOLLOW_LINKS);
    try (FileChannel out =
        FileChannel.open(
            path,
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
            StandardOpenOption.APPEND,
            LinkOption.NOFOLLOW_LINKS)) {
      for (byte[] record : records) {
        ByteBuffer bytes = ByteBuffer.allocate(record.length + 1);
        bytes.put(record).put((byte) '\n').flip();
        while (bytes.hasRemaining()) out.write(bytes);
      }
      out.force(true);
    }
    if (created) {
      try (FileChannel dir = FileChannel.open(path.getParent(), StandardOpenOption.READ)) {
        dir.force(true);
      } catch (FileSystemException | UnsupportedOperationException unsupported) {
        // Match the atomic JSON store's platform fallback; journal file force always completed.
      }
    }
  }

  private void aggregate(JsonObject result) throws IOException {
    String id = UUID.fromString(result.get("matchId").getAsString()).toString();
    String hash = DefinitionCompiler.sha256(CanonicalJson.bytes(result));
    JsonObject applied = workerStats.getAsJsonObject("appliedResults");
    if (applied.has(id)) {
      if (!hash.equals(applied.get(id).getAsString()))
        throw new IOException("Changed applied result");
      return;
    }
    if (result.get("schemaVersion").getAsInt() != 1) throw new IOException("Future result schema");
    JsonObject next = workerStats.deepCopy();
    String outcome = result.get("outcome").getAsString();
    if (!Arrays.asList("WON", "LOST", "ABORTED").contains(outcome))
      throw new IOException("Unknown result outcome");
    addPlayers(next, result);
    addMapStatistics(next, result);
    RoundLeaderboardTotals.add(next, result, java.time.ZoneId.systemDefault());
    next.getAsJsonObject("appliedResults").addProperty(id, hash);
    totals.write(next);
    workerStats = next;
  }

  private static void addPlayers(JsonObject statistics, JsonObject result) throws IOException {
    String id = result.get("matchId").getAsString();
    String outcome = result.get("outcome").getAsString();
    if (result.get("ranked").getAsBoolean() && !outcome.equals("ABORTED")) {
      String difficulty = result.get("difficulty").getAsString();
      if (!Arrays.asList("normal", "hard", "rip").contains(difficulty))
        throw new IOException("Result difficulty");
      JsonObject players = statistics.getAsJsonObject("players");
      Set<String> seen = new HashSet<>();
      for (JsonElement item : result.getAsJsonArray("roster")) {
        JsonObject entry = item.getAsJsonObject();
        String player = UUID.fromString(entry.get("uuid").getAsString()).toString();
        if (!seen.add(player)) throw new IOException("Duplicate result member");
        JsonObject total = players.has(player) ? players.getAsJsonObject(player) : new JsonObject();
        total.addProperty("name", entry.get("name").getAsString());
        for (String field : COUNTERS) {
          long value = entry.get(field).getAsLong();
          if (value < 0) throw new IOException("Negative result counter");
          total.addProperty(
              field, Math.addExact(total.has(field) ? total.get(field).getAsLong() : 0, value));
        }
        total.addProperty(
            "games", Math.addExact(total.has("games") ? total.get("games").getAsLong() : 0, 1));
        if (outcome.equals("WON")) {
          total.addProperty(
              "wins", Math.addExact(total.has("wins") ? total.get("wins").getAsLong() : 0, 1));
          boolean escape=result.has("profileId") && result.get("profileId").getAsString().equals("prison_v1")
              && result.has("terminalReason") && result.get("terminalReason").getAsString().equals("PRISON_ESCAPE");
          String board=escape?"escapeFastestWins":"fastestWins";
          JsonObject fastest = total.has(board) ? total.getAsJsonObject(board) : new JsonObject();
          long duration = result.get("durationTicks").getAsLong();
          if (duration < 0) throw new IOException("Negative win duration");
          JsonObject prior = fastest.has(difficulty) ? fastest.getAsJsonObject(difficulty) : null;
          String time = result.get("endUtc").getAsString();
          Instant.parse(time);
          if (prior == null
              || duration < prior.get("ticks").getAsLong()
              || duration == prior.get("ticks").getAsLong()
                  && Instant.parse(time)
                      .isBefore(Instant.parse(prior.get("endUtc").getAsString()))) {
            JsonObject win = new JsonObject();
            win.addProperty("ticks", duration);
            win.addProperty("endUtc", time);
            win.addProperty("matchId", id);
            win.addProperty("players", result.getAsJsonArray("roster").size());
            fastest.add(difficulty, win);
          }
          total.add(board, fastest);
        }
        players.add(player, total);
      }
    }
  }

  private static void addMapStatistics(JsonObject statistics, JsonObject result) throws IOException {
    if (!result.get("ranked").getAsBoolean()
        || !Arrays.asList("WON", "LOST").contains(result.get("outcome").getAsString())) return;
    // Results written before maps were selectable all belong to Dead End.
    String map = result.has("profileId") ? result.get("profileId").getAsString() : "dead_end_v1";
    if (!map.matches("[a-z][a-z0-9_]{0,63}")) throw new IOException("Invalid result map");
    if (!statistics.has("maps")) statistics.add("maps", new JsonObject());
    JsonObject maps = statistics.getAsJsonObject("maps");
    JsonObject totals = maps.has(map) ? maps.getAsJsonObject(map) : new JsonObject();
    if (!totals.has("players")) totals.add("players", new JsonObject());
    addPlayers(totals, result);
    RoundLeaderboardTotals.add(totals, result, java.time.ZoneId.systemDefault());
    maps.add(map, totals);
  }

  public void stop() {
    primary();
    stopping = true;
  }

  public boolean released() {
    primary();
    if (job != null) return false;
    for (Match match : matches.values()) if (!match.pending.isEmpty()) return false;
    return true;
  }

  /**
   * After the owner's bounded shutdown pump, hand immutable committed prefixes to the same worker.
   * An in-flight prefix may repeat; writeBatch verifies identical journal/result identities.
   */
  public void finishAfterStop(Consumer<Throwable> lateFailures) {
    primary();
    if (closed) return;
    Objects.requireNonNull(lateFailures);
    stopping = closed = true;
    List<List<Work>> batches = new ArrayList<>();
    for (Match match : matches.values()) {
      List<Work> batch = new ArrayList<>();
      for (Work work : match.pending) {
        batch.add(work);
        if (batch.size() == 256) {
          batches.add(batch);
          batch = new ArrayList<>();
        }
      }
      if (!batch.isEmpty()) batches.add(batch);
    }
    io.execute(
        () -> {
          try {
            Set<UUID> failedMatches = new HashSet<>();
            for (List<Work> batch : batches) {
              UUID id = batch.get(0).match.id;
              if (failedMatches.contains(id)) continue;
              try {
                writeBatch(batch);
              } catch (IOException | RuntimeException failure) {
                // Continue independent matches; do not pass a failed prefix in the same journal.
                failedMatches.add(id);
                lateFailures.accept(
                    new IOException("Shutdown write remains pending: " + id, failure));
              }
            }
          } finally {
            releaseLease();
          }
        });
    io.shutdown();
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    stop();
    Checks.require(released(), "Committed match writes still pending");
    closed = true;
    io.execute(this::releaseLease);
    io.shutdown();
  }
}

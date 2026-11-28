package io.github.tirededmaxer.zombies.core;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** SplitMix64, with independent SHA-256-derived logical streams. */
public final class DeterministicRandom {
  private long state, drawCount;

  /** Precommit undo only; a snapshot cannot reset a different stream. */
  public static final class Snapshot {
    private final DeterministicRandom owner;
    private final long state, count;

    private Snapshot(DeterministicRandom random) {
      owner = random;
      state = random.state;
      count = random.drawCount;
    }
  }

  public Snapshot snapshot() {
    return new Snapshot(this);
  }

  public void undo(Snapshot before) {
    Checks.require(before != null && before.owner == this, "Foreign random stream undo");
    state = before.state;
    drawCount = before.count;
  }

  public DeterministicRandom(long seed) {
    state = seed;
  }

  public long state() {
    return state;
  }

  public long drawCount() {
    return drawCount;
  }

  /** Detached diagnostics; reading this does not advance or reset the stream. */
  public Map<String, Long> diagnostics() {
    Map<String, Long> value = new LinkedHashMap<>();
    value.put("state", state);
    value.put("drawCount", drawCount);
    return Collections.unmodifiableMap(value);
  }

  public long nextLong() {
    drawCount = Math.addExact(drawCount, 1);
    long z = (state += 0x9E3779B97F4A7C15L);
    z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
    z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
    return z ^ (z >>> 31);
  }

  public double nextDouble() {
    return (nextLong() >>> 11) * 0x1.0p-53;
  }

  public int nextInt(int bound) {
    Checks.require(bound > 0, "bound must be positive");
    long bits, value;
    do {
      bits = nextLong() >>> 1;
      value = bits % bound;
    } while (bits - value + (bound - 1) < 0);
    return (int) value;
  }

  public <T> void shuffle(List<T> values) {
    for (int i = values.size() - 1; i > 0; i--) {
      int j = nextInt(i + 1);
      Collections.swap(values, i, j);
    }
  }

  public static DeterministicRandom stream(long masterSeed, String streamId) {
    try {
      byte[] b =
          MessageDigest.getInstance("SHA-256")
              .digest(
                  ("zombies-v1\n"
                          + String.format(java.util.Locale.ROOT, "%016x", masterSeed)
                          + "\n"
                          + streamId)
                      .getBytes(StandardCharsets.UTF_8));
      long seed = 0;
      for (int i = 0; i < 8; i++) seed = (seed << 8) | (b[i] & 255L);
      return new DeterministicRandom(seed);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}

package io.github.tirededmaxer.zombies.core;

import java.util.*;

/** Safety controls bypass gameplay queue and per-tick budgets; all sorting is server-issued. */
public final class InputQueue {
  public static final class Input {
    public final UUID actor;
    public final long sequence, generation;
    public final String sourceEventId;
    public final Runnable execute;

    public Input(
        UUID actor, long sequence, long generation, String sourceEventId, Runnable execute) {
      this.actor = Objects.requireNonNull(actor);
      this.sequence = sequence;
      this.generation = generation;
      this.sourceEventId = Objects.requireNonNull(sourceEventId);
      this.execute = Objects.requireNonNull(execute);
    }
  }

  private final List<Input> controls = new ArrayList<>(), gameplay = new ArrayList<>();
  private final Map<UUID, Integer> queued = new HashMap<>();
  private final LinkedHashSet<String> seen = new LinkedHashSet<>();

  public boolean offer(Input input, boolean safety) {
    String key = input.actor + "/" + input.generation + "/" + input.sourceEventId;
    if (seen.contains(key)) return false;
    if (!safety && queued.getOrDefault(input.actor, 0) >= 100) return false;
    seen.add(key);
    if (seen.size() > 4096) seen.remove(seen.iterator().next());
    if (safety) controls.add(input);
    else {
      gameplay.add(input);
      queued.merge(input.actor, 1, Integer::sum);
    }
    return true;
  }

  public List<Input> drainSafety() {
    controls.sort(Comparator.comparingLong(i -> i.sequence));
    List<Input> result = new ArrayList<>(controls);
    controls.clear();
    return Collections.unmodifiableList(result);
  }

  public List<Input> drainGameplay() {
    gameplay.sort(Comparator.comparingLong(i -> i.sequence));
    Map<UUID, Integer> accepted = new HashMap<>();
    List<Input> result = new ArrayList<>();
    for (Input i : gameplay) {
      int count = accepted.getOrDefault(i.actor, 0);
      if (count < 20) {
        result.add(i);
        accepted.put(i.actor, count + 1);
      }
    }
    gameplay.clear();
    queued.clear();
    return Collections.unmodifiableList(result);
  }

  public void clear() {
    controls.clear();
    gameplay.clear();
    queued.clear();
    seen.clear();
  }
}

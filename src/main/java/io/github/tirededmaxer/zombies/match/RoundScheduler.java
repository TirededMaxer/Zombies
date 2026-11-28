package io.github.tirededmaxer.zombies.match;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.util.*;

/** Frozen quotas -> deterministic FIFO -> exact registered primary entity set. */
public final class RoundScheduler {
  public interface Spawner {
    Long spawn(Token token) throws Exception;
  }

  public static final class Token {
    public final String mob, visual;
    public final int round, wave;
    public final long plannedAt;
    private int exceptions;
    private long retryAt;

    Token(String m, String v, int r, int w, long t) {
      mob = m;
      visual = v;
      round = r;
      wave = w;
      plannedAt = t;
    }

    public int exceptions() {
      return exceptions;
    }

    public long retryAt() {
      return retryAt;
    }
  }

  public static class SpawnFault extends RuntimeException {
    public SpawnFault(String message, Throwable cause) {
      super(message, cause);
    }
  }

  private final RoundDefinition definition;
  private final DeterministicRandom random;
  private final int cap, rate, retryTicks, watchdog, spawnInterval;
  private long nextSpawnTick;
  private int dispatched;
  private final Deque<Token> pending = new ArrayDeque<>();
  private final Set<Long> alive = new TreeSet<>();
  private long noWindowSince = -1;

  public RoundScheduler(
      ProfileSnapshot profile, String difficulty, int round, DeterministicRandom random) {
    definition = profile.round(difficulty, round);
    this.random = random;
    com.google.gson.JsonObject choices =
        profile.document("wave-design").getAsJsonObject("scheduler_choices");
    cap = choices.get("primary_alive_cap").getAsInt();
    watchdog = choices.get("no_window_watchdog_ticks").getAsInt();
    rate = choices.get("max_spawns_per_tick").getAsInt();
    spawnInterval = choices.get("primary_spawn_interval_ticks").getAsInt();
    retryTicks = 20;
  }

  public void releaseDue(long roundTick) {
    while (dispatched < definition.waves.size()
        && definition.waves.get(dispatched).tick <= roundTick) {
      RoundDefinition.Wave w = definition.waves.get(dispatched++);
      List<Token> tokens = new ArrayList<>();
      for (Map.Entry<String, Integer> e : w.quotas.entrySet()) {
        if(w.variantQuotas.containsKey(e.getKey())) {
          for(Map.Entry<String,Integer> visual:w.variantQuotas.get(e.getKey()).entrySet())
            for(int i=0;i<visual.getValue();i++)tokens.add(new Token(e.getKey(),visual.getKey(),definition.round,w.index,w.tick));
        } else for (int i = 0; i < e.getValue(); i++)
          tokens.add(
              new Token(e.getKey(), w.variants.get(e.getKey()), definition.round, w.index, w.tick));
      }
      random.shuffle(tokens);
      pending.addAll(tokens);
    }
  }

  public int spawn(long simulationTick, Spawner spawner) {
    int n = 0;
    while (n < rate && !pending.isEmpty() && alive.size() < cap
        && simulationTick >= nextSpawnTick) {
      Token t = pending.peek();
      if (simulationTick < t.retryAt) break;
      Long entity;
      try {
        entity = spawner.spawn(t);
      } catch (Exception ex) {
        // Failed native rollback can leave an owned ghost. It cannot be treated as a safe retry.
        if (ex instanceof SpawnFault) throw (SpawnFault) ex;
        t.exceptions++;
        t.retryAt = simulationTick + retryTicks;
        if (t.exceptions >= 10) throw new SpawnFault("10 spawn exceptions for " + t.mob, ex);
        break;
      }
      if (entity == null) {
        t.retryAt = simulationTick + retryTicks;
        if (noWindowSince < 0) noWindowSince = simulationTick;
        if (simulationTick - noWindowSince >= watchdog)
          throw new SpawnFault("no eligible safe window for 600 ticks", null);
        break;
      }
      Checks.require(alive.add(entity), "duplicate primary logical ID");
      pending.remove();
      nextSpawnTick = simulationTick + spawnInterval;
      noWindowSince = -1;
      n++;
    }
    return n;
  }

  public void remove(long id) {
    Checks.require(alive.remove(id), "removing unknown primary");
  }

  public int remainingPlanned() {
    int n = pending.size();
    for (int i = dispatched; i < definition.waves.size(); i++) n += definition.waves.get(i).count;
    return n;
  }

  public int alive() {
    return alive.size();
  }

  public int pending() {
    return pending.size();
  }

  public int dispatched() {
    return dispatched;
  }

  public boolean clear(int childAlive, int queuedChildren, int damagingProjectiles) {
    return dispatched == definition.waves.size()
        && pending.isEmpty()
        && alive.isEmpty()
        && childAlive == 0
        && queuedChildren == 0
        && damagingProjectiles == 0;
  }

  public List<Token> pendingTokens() {
    return Collections.unmodifiableList(new ArrayList<>(pending));
  }

  public void cleanup() {
    pending.clear();
    alive.clear();
  }
}

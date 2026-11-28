package io.github.tirededmaxer.zombies.core;

import java.util.Objects;
import java.util.concurrent.*;

/** Worker completions are queued; owner drains explicitly, including bounded plugin shutdown. */
public final class MainThreadDispatcher implements Executor, AutoCloseable {
  private final Thread owner = Thread.currentThread();
  private final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();
  private final java.util.function.Consumer<Throwable> failures;
  private volatile boolean closed;

  public MainThreadDispatcher(java.util.function.Consumer<Throwable> failures) {
    this.failures = Objects.requireNonNull(failures);
  }

  private void primary() {
    if (Thread.currentThread() != owner)
      throw new IllegalStateException("Dispatcher off owner thread");
  }

  @Override
  public synchronized void execute(Runnable completion) {
    Objects.requireNonNull(completion);
    // A stopped plugin must not reactivate old connections from a late filesystem completion.
    if (!closed) queue.add(completion);
  }

  public int drain(int budget) {
    primary();
    Checks.require(budget > 0, "Invalid dispatcher budget");
    int done = 0;
    while (done < budget) {
      Runnable next = queue.poll();
      if (next == null) break;
      try {
        next.run();
      } catch (RuntimeException failure) {
        failures.accept(failure);
      }
      done++;
    }
    return done;
  }

  public int pending() {
    return queue.size();
  }

  @Override
  public synchronized void close() {
    primary();
    closed = true;
    queue.clear();
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Worker-safe evidence for one submission, not a client rendering acknowledgement. */
public final class PacketWriteReceipt {
  public enum State {
    PENDING,
    DELIVERED,
    DISCARDED,
    FAILED
  }

  private final byte[] expected;
  private final BooleanSupplier active;
  private State state = State.PENDING;
  private boolean output, observed, post, written;
  private Throwable failure;

  public PacketWriteReceipt(byte[] expected, BooleanSupplier active) {
    Checks.require(expected != null && expected.length > 0, "Empty packet evidence");
    this.expected = expected.clone();
    this.active = Objects.requireNonNull(active);
  }

  /** Called as the final output handler before the encoder emits its ByteBuf. */
  public synchronized boolean output(byte[] bytes) {
    if (state != State.PENDING) return false;
    if (!active.getAsBoolean()) {
      state = State.DISCARDED;
      return false;
    }
    if (output || !Arrays.equals(expected, bytes)) {
      fail(new IllegalStateException("Packet output changed or duplicated"));
      return false;
    }
    output = true;
    return true;
  }

  /** Exact ByteBuf immediately after ProtocolLib encoding, before framing/compression. */
  public synchronized boolean observed(byte[] bytes) {
    if (state != State.PENDING) return false;
    if (!output || observed || !Arrays.equals(expected, bytes)) {
      fail(new IllegalStateException("Encoded packet differs from offered payload"));
      return false;
    }
    observed = true;
    return true;
  }

  public synchronized void post(boolean samePacket) {
    if (state != State.PENDING) return;
    if (!samePacket) {
      fail(new IllegalStateException("Packet post marker mismatch"));
      return;
    }
    post = true;
    resolve();
  }

  public synchronized void written(boolean success, Throwable cause) {
    if (state != State.PENDING) return;
    if (!success || !observed) {
      fail(cause != null ? cause : new IllegalStateException("Packet channel write failed"));
      return;
    }
    written = true;
    resolve();
  }

  private void resolve() {
    if (output && observed && post && written) state = State.DELIVERED;
  }

  /** Cancellation is definitive only before encoded bytes exist. */
  public synchronized void discard() {
    if (state == State.PENDING && !output) state = State.DISCARDED;
    else if (state == State.PENDING)
      fail(new IllegalStateException("Discard after encoding is uncertain"));
  }

  /** Retire an unencoded offer; an encoded write still needs its actual outcome. */
  public synchronized boolean cancelBeforeEncoding() {
    if (state == State.PENDING && !output) {
      state = State.DISCARDED;
      return true;
    }
    return state == State.DISCARDED;
  }

  public synchronized void fail(Throwable cause) {
    if (state != State.PENDING) return;
    failure = Objects.requireNonNull(cause);
    state = State.FAILED;
  }

  public synchronized State state() {
    return state;
  }

  public synchronized Throwable failure() {
    return failure;
  }

  /** Failure diagnostics only; stages distinguish a missing post hook from an unwritten packet. */
  public synchronized String progress() {
    return "output=" + output + " observed=" + observed + " post=" + post + " written=" + written;
  }
}

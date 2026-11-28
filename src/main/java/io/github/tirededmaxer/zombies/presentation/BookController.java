package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import java.util.*;
import java.util.function.LongSupplier;

/**
 * Waiting-book ownership and queued hide control; no other gameplay can be reached by its token.
 */
public final class BookController {
  public interface Port {
    ReasonCode guard(LegacyPacketSender.Frame frame);

    /** Install the native book, certify slot update, then certify exactly one GUI-open event. */
    boolean show(BookView book);

    void hints(LegacyPacketSender.Frame frame, boolean hidden);

    void release(BookView book);
  }

  private static final class Session {
    final BookView book;
    boolean shown;

    Session(BookView book) {
      this.book = book;
    }
  }

  private static final class Hidden {
    final LegacyPacketSender.Frame frame;
    final boolean value;

    Hidden(LegacyPacketSender.Frame frame, boolean value) {
      this.frame = frame;
      this.value = value;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop loop;
  private final Port port;
  private final LongSupplier nextSequence;
  private final Map<UUID, Session> sessions = new LinkedHashMap<>();
  private final Map<UUID, Hidden> hidden = new HashMap<>();
  private long lastSequence;

  public BookController(ArenaEventLoop loop, Port port, LongSupplier nextSequence) {
    this.loop = Objects.requireNonNull(loop);
    this.port = Objects.requireNonNull(port);
    this.nextSequence = Objects.requireNonNull(nextSequence);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Book controller off owner thread");
  }

  private boolean waiting() {
    return loop.flow().state() == MatchStateMachine.State.WAITING
        || loop.flow().state() == MatchStateMachine.State.COUNTDOWN;
  }

  private ReasonCode guard(LegacyPacketSender.Frame frame) {
    if (!frame.match.equals(loop.matchId())
        || !loop.currentConnection(frame.viewer, frame.connection)) return ReasonCode.STALE_SESSION;
    if (!waiting()) return ReasonCode.WRONG_STATE;
    return Objects.requireNonNull(port.guard(frame));
  }

  public ReasonCode open(LegacyPacketSender.Frame frame, String locale) {
    primary();
    ReasonCode guard = guard(frame);
    if (guard != ReasonCode.OK) return guard;
    Session old = sessions.get(frame.viewer);
    if (old != null && old.book.frame.equals(frame) && !old.shown) return ReasonCode.OCCUPIED;
    if (old != null) retire(old);
    sessions.put(
        frame.viewer, new Session(new BookView(loop.profile(), frame, locale, UUID.randomUUID())));
    return ReasonCode.OK;
  }

  public boolean hidden(LegacyPacketSender.Frame frame) {
    primary();
    Hidden value = hidden.get(frame.viewer);
    return waiting() && value != null && value.frame.equals(frame) && value.value;
  }

  public boolean hide(LegacyPacketSender.Frame frame, UUID nonce) {
    primary();
    Session session = sessions.get(frame.viewer);
    if (session == null
        || !session.shown
        || !session.book.frame.equals(frame)
        || !session.book.nonce.equals(nonce)
        || guard(frame) != ReasonCode.OK) return false;
    long sequence = nextSequence.getAsLong();
    Checks.require(sequence > lastSequence, "Book input sequence not increasing");
    lastSequence = sequence;
    return loop.submit(
        frame.viewer,
        sequence,
        frame.connection,
        "book/hide/" + nonce + "/" + sequence,
        EnumSet.of(MatchStateMachine.State.WAITING, MatchStateMachine.State.COUNTDOWN),
        true,
        () -> {
          if (sessions.get(frame.viewer) != session || guard(frame) != ReasonCode.OK) return;
          boolean value = !hidden(frame);
          hidden.put(frame.viewer, new Hidden(frame, value));
          port.hints(frame, value);
        });
  }

  public void tick() {
    primary();
    for (Session session : new ArrayList<>(sessions.values())) {
      if (guard(session.book.frame) != ReasonCode.OK) {
        retire(session);
        continue;
      }
      if (!session.shown && port.show(session.book)) session.shown = true;
    }
    for (Hidden value : new ArrayList<>(hidden.values()))
      if (!waiting() || !loop.currentConnection(value.frame.viewer, value.frame.connection)) {
        hidden.remove(value.frame.viewer); // Scene publication no longer creates waiting hints.
      }
  }

  private void retire(Session session) {
    sessions.remove(session.book.frame.viewer, session);
    port.release(session.book);
  }

  public Optional<BookView> current(LegacyPacketSender.Frame frame) {
    primary();
    Session s = sessions.get(frame.viewer);
    return s != null && s.book.frame.equals(frame) ? Optional.of(s.book) : Optional.empty();
  }

  public void disconnected(UUID viewer, long connection) {
    primary();
    Session s = sessions.get(viewer);
    if (s != null && s.book.frame.connection == connection) retire(s);
    Hidden h = hidden.get(viewer);
    if (h != null && h.frame.connection == connection) hidden.remove(viewer);
  }
}

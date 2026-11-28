package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.Packet;

/** Real book slot/open sequence with retained receipts; no native openBook/sendPacket bypass. */
public final class BukkitBookPort implements BookController.Port, AutoCloseable {
  public interface Bindings {
    ReasonCode guard(LegacyPacketSender.Frame frame);

    ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame);

    void hints(LegacyPacketSender.Frame frame, boolean hidden);

    void failed(LegacyPacketSender.Frame frame, Throwable error);
  }

  private static final class Entry {
    final BookView book;
    final ClientChunkTracker.Ticket ticket;
    final Packet<?> open = LegacyPacketFactory.openBook();
    Packet<?> slot, pending;
    boolean installed, slotSent, shown, faulted;

    Entry(BookView book, ClientChunkTracker.Ticket ticket) {
      this.book = book;
      this.ticket = ticket;
    }

    String eventId() {
      return "book/open/" + book.nonce;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitUiProjection ui;
  private final ProtocolPacketOutput output;
  private final Bindings bindings;
  private final Map<UUID, Entry> active = new HashMap<>();
  private final List<Entry> retired = new ArrayList<>();
  private boolean closed;

  public BukkitBookPort(BukkitUiProjection ui, ProtocolPacketOutput output, Bindings bindings) {
    this.ui = Objects.requireNonNull(ui);
    this.output = Objects.requireNonNull(output);
    this.bindings = Objects.requireNonNull(bindings);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && org.bukkit.Bukkit.isPrimaryThread(),
        "Book port off server owner");
  }

  @Override
  public ReasonCode guard(LegacyPacketSender.Frame frame) {
    primary();
    if (closed) return ReasonCode.WRONG_STATE;
    ReasonCode guard = Objects.requireNonNull(bindings.guard(frame));
    if (guard != ReasonCode.OK) return guard;
    for (Entry e : retired)
      if (e.book.frame.viewer.equals(frame.viewer) && e.book.frame.connection == frame.connection)
        return ReasonCode.NOT_READY;
    Entry e = active.get(frame.viewer);
    if (e != null
        && (!e.book.frame.equals(frame)
            || !output.current(e.ticket)
            || e.installed && !ui.bookCurrent(e.book))) return ReasonCode.STALE_SESSION;
    return ui.item(frame, 0).map(i -> i.identity.kind == ItemView.Kind.BOOK).orElse(false)
        ? ReasonCode.OK
        : ReasonCode.INVALID_ITEM;
  }

  @Override
  public boolean show(BookView book) {
    primary();
    if (guard(book.frame) != ReasonCode.OK) return false;
    Entry e = active.get(book.frame.viewer);
    if (e == null) {
      ClientChunkTracker.Ticket ticket = Objects.requireNonNull(bindings.ticket(book.frame));
      Checks.require(
          ticket.frame.equals(book.frame) && output.current(ticket), "Book output frame mismatch");
      e = new Entry(book, ticket);
      active.put(book.frame.viewer, e);
    }
    Checks.require(e.book.nonce.equals(book.nonce), "Book nonce replaced before release");
    if (!e.installed) {
      Optional<net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot> slot = ui.book(book);
      if (!slot.isPresent()) return false;
      e.slot = slot.get();
      e.installed = true;
    }
    if (!e.slotSent) {
      e.pending = e.slot;
      if (!output.state(e.ticket, e.slot)) return false;
      e.pending = null;
      e.slotSent = true;
    }
    if (!e.shown) {
      e.pending = e.open;
      if (!output.event(e.ticket, e.eventId(), e.open)) return false;
      e.pending = null;
      e.shown = true;
    }
    return true;
  }

  @Override
  public void hints(LegacyPacketSender.Frame frame, boolean hidden) {
    primary();
    bindings.hints(frame, hidden);
  }

  @Override
  public void release(BookView book) {
    primary();
    Entry e = active.get(book.frame.viewer);
    if (e == null || !e.book.frame.equals(book.frame) || !e.book.nonce.equals(book.nonce)) return;
    active.remove(book.frame.viewer);
    retired.add(e);
    tick();
  }

  /**
   * Called on service time before book/controller/UI publication. Never reissue an unknown open.
   */
  public void tick() {
    primary();
    for (Entry e : new ArrayList<>(retired)) {
      if (e.faulted) continue;
      try {
        if (e.pending != null) {
          output.cancelBeforeEncoding(e.ticket, e.pending);
          if (output.delivery(e.ticket, e.pending) == LegacyCorpseProjection.Delivery.PENDING)
            continue;
          e.pending = null;
        }
        ui.releaseBook(e.book);
        retired.remove(e);
      } catch (RuntimeException failure) {
        e.faulted = true;
        bindings.failed(e.book.frame, failure);
      }
    }
  }

  public void disconnected(UUID viewer, long connection) {
    primary();
    Entry e = active.get(viewer);
    if (e != null && e.book.frame.connection == connection) {
      active.remove(viewer);
      ui.releaseBook(e.book);
    }
    for (Entry old : new ArrayList<>(retired))
      if (old.book.frame.viewer.equals(viewer) && old.book.frame.connection == connection) {
        ui.releaseBook(old.book);
        retired.remove(old);
      }
  }

  public boolean fullyReleased() {
    primary();
    return active.isEmpty() && retired.isEmpty();
  }

  public boolean released(LegacyPacketSender.Frame frame) {
    primary();
    for (Entry e : active.values()) if (e.book.frame.equals(frame)) return false;
    for (Entry e : retired) if (e.book.frame.equals(frame)) return false;
    return true;
  }

  @Override
  public void close() {
    primary();
    closed = true;
    retired.addAll(active.values());
    active.clear();
    tick();
  }
}

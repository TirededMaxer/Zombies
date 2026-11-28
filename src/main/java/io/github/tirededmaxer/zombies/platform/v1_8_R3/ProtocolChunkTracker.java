package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.*;
import com.comphenix.protocol.events.*;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Passive native chunk/Respawn bridge using shared encoded-payload and Netty write evidence. */
public final class ProtocolChunkTracker implements AutoCloseable {
  private final Thread owner = Thread.currentThread();
  private final ProtocolManager protocol;
  private final Plugin plugin;
  private final MainThreadDispatcher dispatcher;
  private final ClientChunkTracker tracker;

  private static final class Binding {
    final ClientChunkTracker.Ticket ticket;
    final ConfirmedChunkWrites writes;

    Binding(ClientChunkTracker.Ticket ticket, ConfirmedChunkWrites writes) {
      this.ticket = ticket;
      this.writes = writes;
    }
  }

  private final ProtocolPacketOutput output;
  private final Map<Player, Binding> bindings = new IdentityHashMap<>();
  private final BiPredicate<Player, LegacyPacketSender.Frame> guard;
  private final BiConsumer<ClientChunkTracker.Ticket, Throwable> failed;
  private final PacketAdapter listener;
  private long serviceTick;
  private volatile boolean closed;

  public ProtocolChunkTracker(
      Plugin plugin,
      ProtocolManager protocol,
      MainThreadDispatcher dispatcher,
      ClientChunkTracker tracker,
      ProtocolPacketOutput output,
      BiPredicate<Player, LegacyPacketSender.Frame> guard,
      BiConsumer<ClientChunkTracker.Ticket, Throwable> failed) {
    this.plugin = Objects.requireNonNull(plugin);
    this.protocol = Objects.requireNonNull(protocol);
    this.dispatcher = Objects.requireNonNull(dispatcher);
    this.tracker = Objects.requireNonNull(tracker);
    this.output = Objects.requireNonNull(output);
    this.failed = Objects.requireNonNull(failed);
    this.guard = Objects.requireNonNull(guard);
    listener =
        new PacketAdapter(
            plugin,
            ListenerPriority.MONITOR,
            PacketType.Play.Server.MAP_CHUNK,
            PacketType.Play.Server.MAP_CHUNK_BULK,
            PacketType.Play.Server.RESPAWN) {
          @Override
          public void onPacketSending(PacketEvent event) {
            monitor(event);
          }
        };
    protocol.addPacketListener(listener);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Protocol tracker off owner thread");
  }

  public ClientChunkTracker.Ticket attach(Player player, LegacyPacketSender.Frame frame) {
    return bind(player, frame, true);
  }

  /** Called before the controlled world transfer starts, so queued old-world chunks are ignored. */
  public ClientChunkTracker.Ticket prepareTransfer(Player player, LegacyPacketSender.Frame frame) {
    return bind(player, frame, false);
  }

  /** Keep the prepared ticket and its in-flight receipts after the native transfer completes. */
  public boolean completeTransfer(Player player, ClientChunkTracker.Ticket expected) {
    primary();
    synchronized (bindings) {
      Binding binding = bindings.get(player);
      if (closed || binding == null || binding.ticket != expected || !tracker.current(expected))
        return false;
      return player.isOnline()
          && player.getUniqueId().equals(expected.frame.viewer)
          && player.getWorld().getUID().equals(expected.frame.world)
          && guard.test(player, expected.frame);
    }
  }

  private ClientChunkTracker.Ticket bind(
      Player player, LegacyPacketSender.Frame frame, boolean inWorld) {
    primary();
    Checks.require(!closed, "Closed protocol chunk tracker");
    Checks.require(
        player.isOnline()
            && player.getUniqueId().equals(frame.viewer)
            && (!inWorld || player.getWorld().getUID().equals(frame.world))
            && guard.test(player, frame),
        "Viewer/frame mismatch");
    ClientChunkTracker.Ticket ticket = tracker.open(frame);
    synchronized (bindings) {
      Iterator<Map.Entry<Player, Binding>> iterator = bindings.entrySet().iterator();
      while (iterator.hasNext()) {
        Binding old = iterator.next().getValue();
        if (old.ticket.frame.viewer.equals(frame.viewer)) {
          old.writes.close();
          output.expire(old.ticket);
          iterator.remove();
        }
      }
      ConfirmedChunkWrites writes =
          new ConfirmedChunkWrites(
              tracker,
              ticket,
              inWorld,
              () ->
                  player.isOnline()
                      && player.getUniqueId().equals(frame.viewer)
                      && player.getWorld().getUID().equals(frame.world)
                      && guard.test(player, frame),
              error -> invalidate(ticket, error));
      writes.tick(serviceTick);
      bindings.put(player, new Binding(ticket, writes));
    }
    try {
      if (inWorld) output.attach(player, ticket);
      else output.prepareTransfer(player, ticket);
    } catch (RuntimeException failure) {
      invalidate(ticket, failure);
      throw failure;
    }
    return ticket;
  }

  private void monitor(PacketEvent event) {
    if (closed || event.isCancelled() || !event.isServerPacket()) return;
    final Player handle = event.getPlayer(); // Identity only; no mutable Bukkit state on workers.
    final Binding binding;
    synchronized (bindings) {
      binding = bindings.get(handle);
    }
    if (binding == null) return;
    try {
      ConfirmedChunkWrites.Sample sample =
          binding.writes.offer(
              (net.minecraft.server.v1_8_R3.Packet<?>) event.getPacket().getHandle());
      if (sample == null) return;
      if (!output.observe(event, binding.ticket, sample)) {
        // Replacement can race this callback; an expired ticket is safely ignored on owner tick.
        sample.receipt.fail(new IllegalStateException("Chunk output binding unavailable"));
      }
    } catch (RuntimeException failure) {
      dispatcher.execute(() -> invalidate(binding.ticket, failure));
    }
  }

  /** Call before publishing viewer resources, including pause/transfer service ticks. */
  public void tick(long serviceTick) {
    primary();
    Checks.require(serviceTick >= this.serviceTick, "Protocol chunk time moved backwards");
    this.serviceTick = serviceTick;
    if (closed) return;
    List<Binding> active;
    synchronized (bindings) {
      active = new ArrayList<>(bindings.values());
    }
    for (Binding binding : active) binding.writes.tick(serviceTick);
  }

  public boolean detach(Player player, ClientChunkTracker.Ticket expected) {
    primary();
    synchronized (bindings) {
      Binding epoch = bindings.get(player);
      if (epoch == null || epoch.ticket != expected) return false;
      epoch.writes.close();
      bindings.remove(player);
    }
    output.expire(expected);
    tracker.close(expected);
    return true;
  }

  private void invalidate(ClientChunkTracker.Ticket ticket, Throwable error) {
    primary();
    if (!closed && tracker.current(ticket)) {
      synchronized (bindings) {
        for (Binding epoch : bindings.values()) if (epoch.ticket == ticket) epoch.writes.close();
      }
      output.expire(ticket);
      tracker.close(ticket);
      failed.accept(ticket, error);
    }
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    closed = true;
    try {
      protocol.removePacketListener(listener);
    } finally {
      synchronized (bindings) {
        for (Binding epoch : bindings.values()) {
          epoch.writes.close();
          output.expire(epoch.ticket);
          tracker.close(epoch.ticket);
        }
        bindings.clear();
      }
    }
  }
}

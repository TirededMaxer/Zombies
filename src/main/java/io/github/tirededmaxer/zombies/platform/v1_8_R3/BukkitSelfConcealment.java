package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.*;
import com.comphenix.protocol.events.*;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Self hide/show is a client-only overlay; Bukkit hidePlayer(self) is intentionally a no-op. */
public final class BukkitSelfConcealment implements AutoCloseable {
  private static final class Binding {
    final Player player;
    final long connection;
    ClientChunkTracker.Ticket current, pendingTicket;
    Packet<?> pending;
    boolean pendingGhost;
    Boolean acknowledged;
    volatile boolean wanted;
    volatile int entityId;

    Binding(Player player, ClientChunkTracker.Ticket ticket) {
      this.player = player;
      connection = ticket.frame.connection;
      current = ticket;
      entityId = player.getEntityId();
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProtocolManager protocol;
  private final ProtocolPacketOutput output;
  private final MainThreadDispatcher dispatcher;
  private final BiConsumer<ClientChunkTracker.Ticket, Throwable> failures;
  private final Map<Player, Binding> bindings =
      Collections.synchronizedMap(new IdentityHashMap<>());
  private final PacketAdapter listener;
  private volatile boolean closed;

  public BukkitSelfConcealment(
      Plugin plugin,
      ProtocolManager protocol,
      ProtocolPacketOutput output,
      MainThreadDispatcher dispatcher,
      BiConsumer<ClientChunkTracker.Ticket, Throwable> failures) {
    this.protocol = Objects.requireNonNull(protocol);
    this.output = Objects.requireNonNull(output);
    this.dispatcher = Objects.requireNonNull(dispatcher);
    this.failures = Objects.requireNonNull(failures);
    listener =
        new PacketAdapter(
            Objects.requireNonNull(plugin),
            ListenerPriority.HIGHEST,
            PacketType.Play.Server.ENTITY_METADATA) {
          @Override
          public void onPacketSending(PacketEvent event) {
            if (closed || event.isCancelled()) return;
            Binding binding =
                bindings.get(event.getPlayer()); // Identity only; no worker Bukkit reads.
            if (binding == null || !binding.wanted) return;
            try {
              Object source = event.getPacket().getHandle();
              Checks.require(
                  source instanceof PacketPlayOutEntityMetadata,
                  "Self metadata native type changed");
              PacketPlayOutEntityMetadata masked =
                  LegacyPlayerMetadataMask.conceal(
                      (PacketPlayOutEntityMetadata) source, binding.entityId);
              if (masked != source)
                event.setPacket(new PacketContainer(event.getPacketType(), masked));
            } catch (RuntimeException failure) {
              dispatcher.execute(() -> failures.accept(binding.current, failure));
            }
          }
        };
    protocol.addPacketListener(listener);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Self concealment off owner");
  }

  public boolean wanted(Player player) {
    primary();
    Binding binding = bindings.get(player);
    return binding != null && binding.wanted;
  }

  /** Current ticket must already have a published packet output binding. */
  public boolean set(Player player, ClientChunkTracker.Ticket current, boolean conceal) {
    primary();
    if (closed || !output.current(current)) return false;
    Checks.require(
        player instanceof CraftPlayer
            && player.isOnline()
            && player.getUniqueId().equals(current.frame.viewer),
        "Self concealment frame mismatch");
    Binding binding = bindings.get(player);
    if (binding != null && binding.connection != current.frame.connection) {
      bindings.remove(player);
      binding = null;
    }
    if (binding == null) {
      binding = new Binding(player, current);
      bindings.put(player, binding);
    }
    binding.wanted = conceal;
    if (binding.current != current) {
      if (binding.pending != null) {
        LegacyCorpseProjection.Delivery result =
            output.oldDelivery(binding.pendingTicket, binding.pending);
        if (result == LegacyCorpseProjection.Delivery.PENDING) return false;
        binding.pending = null;
      }
      binding.current = current;
      binding.entityId = player.getEntityId();
      binding.acknowledged = null; // Respawn has a new local entity view.
    }
    if (binding.pending != null) {
      if (!output.state(binding.pendingTicket, binding.pending)) return false;
      binding.acknowledged = binding.pendingGhost;
      binding.pending = null;
    }
    if (!Boolean.valueOf(conceal).equals(binding.acknowledged)) {
      byte nativeFlags = ((CraftPlayer) player).getHandle().getDataWatcher().getByte(0);
      byte flags = conceal ? (byte) (nativeFlags | 0x20) : nativeFlags;
      binding.pending =
          LegacyPacketFactory.metadata(
              player.getEntityId(),
              LegacyPacketFactory.watcher(
                  LegacyPacketFactory.Role.PLAYER, Collections.singletonMap(0, flags)));
      binding.pendingTicket = current;
      binding.pendingGhost = conceal;
      if (!output.state(current, binding.pending)) return false;
      binding.acknowledged = conceal;
      binding.pending = null;
    }
    if (!conceal) bindings.remove(player);
    return true;
  }

  public void disconnected(Player player, long connection) {
    primary();
    Binding binding = bindings.get(player);
    if (binding != null && binding.connection == connection) bindings.remove(player);
  }

  public int owned() {
    primary();
    return bindings.size();
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    Checks.require(bindings.isEmpty(), "Self concealment still owned: release or disconnect first");
    closed = true;
    protocol.removePacketListener(listener);
  }
}

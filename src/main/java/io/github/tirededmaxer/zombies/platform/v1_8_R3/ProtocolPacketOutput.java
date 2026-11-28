package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.comphenix.protocol.*;
import com.comphenix.protocol.events.*;
import io.github.tirededmaxer.zombies.core.*;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Actual ProtocolLib submission plus marker, final payload and Netty promise evidence. */
public final class ProtocolPacketOutput implements AutoCloseable {
  private static final String ENCODER = "protocol_lib_encoder";

  private static final class OfferKey {
    final Player player;
    final Object packet;

    OfferKey(Player player, Object packet) {
      this.player = player;
      this.packet = packet;
    }

    public int hashCode() {
      return 31 * System.identityHashCode(player) + System.identityHashCode(packet);
    }

    public boolean equals(Object other) {
      return other instanceof OfferKey
          && ((OfferKey) other).player == player
          && ((OfferKey) other).packet == packet;
    }
  }

  private static final class Connection {
    final Player player;
    final long generation;
    final Channel channel;
    final ReceiptWriteObserver observer = new ReceiptWriteObserver();
    final String name = "zombies_receipt_" + UUID.randomUUID().toString().replace("-", "");
    volatile boolean active = true, ready;
    volatile ClientChunkTracker.Ticket current;

    Connection(Player player, long generation, Channel channel) {
      this.player = player;
      this.generation = generation;
      this.channel = channel;
    }
  }

  private static final class Scope {
    final ClientChunkTracker.Ticket ticket;
    final Connection connection;
    volatile boolean active = true;

    Scope(ClientChunkTracker.Ticket ticket, Connection connection) {
      this.ticket = ticket;
      this.connection = connection;
    }

    boolean valid() {
      return active && connection.active && connection.ready && connection.current == ticket;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Plugin plugin;
  private final ProtocolManager protocol;
  private final LegacyPacketSender sender;
  private final LegacyPacketSender.Guard guard;
  private final ClientChunkTracker chunks;
  private final MainThreadDispatcher dispatcher;
  private final BiConsumer<ClientChunkTracker.Ticket, Throwable> failures;
  private final Map<UUID, Connection> connections = new ConcurrentHashMap<>();
  // Identity Ticket uses Object.equals, safe published lookup for worker validity checks.
  private final Map<ClientChunkTracker.Ticket, Scope> scopes = new ConcurrentHashMap<>();
  private final Map<NetworkMarker, PacketWriteReceipt> markers =
      Collections.synchronizedMap(new IdentityHashMap<>());
  private final Map<OfferKey, NetworkMarker> offers = new ConcurrentHashMap<>();
  private final AcknowledgedPacketOutput output;
  private final PacketAdapter listener;
  private volatile boolean closed;

  public ProtocolPacketOutput(
      Plugin plugin,
      ProtocolManager protocol,
      ClientChunkTracker chunks,
      MainThreadDispatcher dispatcher,
      LegacyPacketSender.Guard guard,
      BiConsumer<ClientChunkTracker.Ticket, Throwable> failures) {
    this.plugin = Objects.requireNonNull(plugin);
    this.protocol = Objects.requireNonNull(protocol);
    this.chunks = Objects.requireNonNull(chunks);
    this.dispatcher = Objects.requireNonNull(dispatcher);
    this.guard = Objects.requireNonNull(guard);
    this.failures = Objects.requireNonNull(failures);
    sender = new LegacyPacketSender(protocol, guard);
    output =
        new AcknowledgedPacketOutput(
            new AcknowledgedPacketOutput.Port() {
              public boolean current(ClientChunkTracker.Ticket ticket) {
                return ProtocolPacketOutput.this.current(ticket);
              }

              public boolean active(ClientChunkTracker.Ticket ticket) {
                Scope scope = scopes.get(ticket);
                return !closed && scope != null && scope.valid();
              }

              public byte[] encode(Packet<?> packet) {
                return wire(packet);
              }

              public boolean submit(
                  ClientChunkTracker.Ticket ticket, Packet<?> packet, PacketWriteReceipt receipt) {
                return ProtocolPacketOutput.this.submit(ticket, packet, receipt);
              }
            },
            600,
            failures);
    listener =
        new PacketAdapter(
            plugin,
            ListenerPriority.HIGHEST,
            PacketType.Play.Server.CUSTOM_PAYLOAD,
            PacketType.Play.Server.SET_SLOT,
            PacketType.Play.Server.CHAT,
            PacketType.Play.Server.ANIMATION,
            PacketType.Play.Server.ENTITY_STATUS,
            PacketType.Play.Server.TITLE,
            PacketType.Play.Server.BED,
            PacketType.Play.Server.ENTITY_EQUIPMENT,
            PacketType.Play.Server.ENTITY_METADATA,
            PacketType.Play.Server.SPAWN_ENTITY_LIVING,
            PacketType.Play.Server.SPAWN_ENTITY,
            PacketType.Play.Server.ENTITY_VELOCITY,
            PacketType.Play.Server.NAMED_ENTITY_SPAWN,
            PacketType.Play.Server.ENTITY_TELEPORT,
            PacketType.Play.Server.ENTITY_HEAD_ROTATION,
            PacketType.Play.Server.ENTITY_DESTROY,
            PacketType.Play.Server.BLOCK_CHANGE,
            PacketType.Play.Server.NAMED_SOUND_EFFECT,
            PacketType.Play.Server.WORLD_PARTICLES,
            PacketType.Play.Server.PLAYER_INFO,
            PacketType.Play.Server.WORLD_BORDER,
            PacketType.Play.Server.SCOREBOARD_OBJECTIVE,
            PacketType.Play.Server.SCOREBOARD_SCORE,
            PacketType.Play.Server.SCOREBOARD_TEAM,
            PacketType.Play.Server.SCOREBOARD_DISPLAY_OBJECTIVE) {
          @Override
          public void onPacketSending(PacketEvent event) {
            NetworkMarker marker = NetworkMarker.getNetworkMarker(event);
            NetworkMarker offered =
                offers.get(new OfferKey(event.getPlayer(), event.getPacket().getHandle()));
            // ProtocolLib4.8 keeps submitted markers in an unsynchronized WeakHashMap.
            // Bind a missing marker to this exact native offer at the sending event.
            if (marker == null && offered != null) {
              event.setNetworkMarker(offered);
              marker = offered;
            }
            if (marker == null && event.getPacketType() == PacketType.Play.Server.NAMED_SOUND_EFFECT) {
              Connection connection = connections.get(event.getPlayer().getUniqueId());
              ClientChunkTracker.Ticket ticket = connection == null ? null : connection.current;
              if (connection != null && connection.active && connection.player == event.getPlayer()
                  && ticket != null && event.getPlayer().getWorld().getUID().equals(ticket.frame.world)
                  && environmentalSound(event.getPacket().getStrings().read(0)))
                event.setCancelled(true);
            }
            PacketWriteReceipt receipt = marker == null ? null : markers.get(marker);
            if (receipt != null && event.isCancelled()) receipt.discard();
          }
        };
    protocol.addPacketListener(listener);
  }

  /** Vanilla1.8 World.makeSound emits cave ambience as a named sound packet. */
  public static boolean environmentalSound(String name) {
    if (name.startsWith("minecraft:")) name = name.substring(10);
    return name.startsWith("ambient.cave.") || name.startsWith("ambient.weather.")
        || name.equals("liquid.water") || name.equals("liquid.lava")
        || name.equals("liquid.lavapop") || name.equals("fire.fire")
        || name.equals("portal.portal");
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Protocol output off server owner");
  }

  public boolean current(ClientChunkTracker.Ticket ticket) {
    primary();
    Scope scope = scopes.get(ticket);
    if (closed || scope == null || !scope.valid() || !chunks.current(ticket)) return false;
    Player player = scope.connection.player;
    return player.isOnline()
        && player.getUniqueId().equals(ticket.frame.viewer)
        && player.getWorld().getUID().equals(ticket.frame.world)
        && guard.current(player, ticket.frame);
  }

  /** Attach after the chunk ticket/world binding exists. Installation is asynchronous on Netty. */
  public void attach(Player player, ClientChunkTracker.Ticket ticket) {
    bind(player, ticket, true);
  }

  /** Bind the destination epoch before the controlled transfer emits vanilla Respawn/chunks. */
  public void prepareTransfer(Player player, ClientChunkTracker.Ticket ticket) {
    bind(player, ticket, false);
  }

  private void bind(Player player, ClientChunkTracker.Ticket ticket, boolean inWorld) {
    primary();
    Checks.require(
        !closed
            && chunks.current(ticket)
            && player instanceof CraftPlayer
            && player.isOnline()
            && player.getUniqueId().equals(ticket.frame.viewer)
            && (!inWorld || player.getWorld().getUID().equals(ticket.frame.world))
            && guard.current(player, ticket.frame),
        "Packet connection/frame mismatch");
    Channel channel = ((CraftPlayer) player).getHandle().playerConnection.networkManager.channel;
    Checks.require(channel != null && channel.isActive(), "Packet channel unavailable");
    Connection connection = connections.get(ticket.frame.viewer);
    if (connection != null
        && (connection.player != player
            || connection.generation != ticket.frame.connection
            || connection.channel != channel)) {
      disconnect(connection);
      connection = null;
    }
    if (connection == null) {
      connection = new Connection(player, ticket.frame.connection, channel);
      connections.put(ticket.frame.viewer, connection);
      final Connection install = connection;
      channel
          .eventLoop()
          .execute(
              () -> {
                if (!install.active || closed) return;
                try {
                  Checks.require(
                      channel.pipeline().get(ENCODER) != null, "ProtocolLib encoder not installed");
                  channel.pipeline().addBefore(ENCODER, install.name, install.observer);
                  install.ready = true;
                } catch (RuntimeException failure) {
                  install.active = false;
                  dispatcher.execute(() -> failures.accept(ticket, failure));
                }
              });
    }
    for (Scope old : scopes.values())
      if (old.connection == connection && old.ticket != ticket) {
        old.active = false;
        output.expire(old.ticket);
      }
    Scope existing = scopes.get(ticket);
    Checks.require(existing == null, "Packet ticket already attached");
    connection.current = ticket;
    scopes.put(ticket, new Scope(ticket, connection));
  }

  /**
   * Witness an existing vanilla packet through the shared observer. Worker-safe; no submission,
   * cancellation, Bukkit state reads or replacement of its payload.
   */
  public boolean observe(
      PacketEvent event, ClientChunkTracker.Ticket ticket, ConfirmedChunkWrites.Sample sample) {
    Objects.requireNonNull(event);
    Objects.requireNonNull(sample);
    Scope scope = scopes.get(ticket);
    if (closed
        || scope == null
        || !scope.active
        || !scope.connection.active
        || scope.connection.current != ticket
        || event.getPlayer() != scope.connection.player) return false;
    Connection connection = scope.connection;
    PacketType type = event.getPacketType();
    NetworkMarker marker = event.getNetworkMarker();
    PacketWriteReceipt receipt = sample.receipt;
    markers.put(marker, receipt);
    marker.addOutputHandler(
        new PacketOutputHandler() {
          public Plugin getPlugin() {
            return plugin;
          }

          public ListenerPriority getPriority() {
            return ListenerPriority.MONITOR;
          }

          public byte[] handle(PacketEvent sent, byte[] bytes) {
            try {
              List<String> names = connection.channel.pipeline().names();
              Checks.require(
                  connection.ready
                      && connection.channel.eventLoop().inEventLoop()
                      && names.indexOf(connection.name) >= 0
                      && names.indexOf(connection.name) + 1 == names.indexOf(ENCODER)
                      && marker.getOutputHandlers().isEmpty(),
                  "Chunk observer/encoder order changed");
              Checks.require(
                  !sent.isCancelled()
                      && sent.getPlayer() == connection.player
                      && sent.getPacketType().equals(type),
                  "Chunk output marker mismatch");
              if (sample.output(bytes)) connection.observer.expect(receipt, false);
            } catch (RuntimeException failure) {
              receipt.fail(failure);
            }
            return bytes;
          }
        });
    marker.addPostListener(
        new PacketPostListener() {
          public Plugin getPlugin() {
            return plugin;
          }

          public void onPostEvent(PacketEvent sent) {
            receipt.post(
                !sent.isCancelled()
                    && sent.getPlayer() == connection.player
                    && sent.getPacketType().equals(type));
            markers.remove(marker);
          }
        });
    return true;
  }

  private boolean submit(
      ClientChunkTracker.Ticket ticket, Packet<?> packet, PacketWriteReceipt receipt) {
    if (!current(ticket)) return false;
    Scope scope = scopes.get(ticket);
    Connection connection = scope.connection;
    NetworkMarker marker = new NetworkMarker.EmptyBufferMarker(ConnectionSide.SERVER_SIDE);
    markers.put(marker, receipt);
    OfferKey offer = new OfferKey(connection.player, packet);
    offers.put(offer, marker);
    marker.addOutputHandler(
        new PacketOutputHandler() {
          public Plugin getPlugin() {
            return plugin;
          }

          public ListenerPriority getPriority() {
            return ListenerPriority.MONITOR;
          }

          public byte[] handle(PacketEvent event, byte[] bytes) {
            try {
              List<String> names = connection.channel.pipeline().names();
              Checks.require(
                  connection.channel.eventLoop().inEventLoop()
                      && names.indexOf(connection.name) + 1 == names.indexOf(ENCODER)
                      && names.indexOf(connection.name) >= 0,
                  "Receipt observer/encoder order changed");
              // Earlier output transforms have completed. Remaining transforms could insert nested
              // indistinguishable writes, so refuse this owned payload instead of acknowledging it.
              Checks.require(
                  marker.getOutputHandlers().isEmpty(), "Output handler after receipt observer");
              if (event.isCancelled()) {
                receipt.discard();
                suppress(connection, receipt);
                return new byte[0];
              }
              boolean accepted = receipt.output(bytes);
              if (!suppress(connection, receipt)) return new byte[0];
              return accepted ? bytes : new byte[0];
            } catch (RuntimeException failure) {
              receipt.fail(failure);
              suppress(connection, receipt);
              return new byte[0];
            }
          }
        });
    marker.addPostListener(
        new PacketPostListener() {
          public Plugin getPlugin() {
            return plugin;
          }

          public void onPostEvent(PacketEvent sent) {
            receipt.post(
                !sent.isCancelled()
                    && sent.getPlayer() == connection.player
                    && sent.getPacketType().equals(LegacyPacketSender.type(packet)));
            markers.remove(marker);
            offers.remove(offer, marker);
          }
        });
    try {
      if (!sender.submit(connection.player, ticket.frame, packet, marker)) {
        markers.remove(marker);
        offers.remove(offer, marker);
        return false;
      }
      return true;
    } catch (InvocationTargetException | RuntimeException failure) {
      receipt.fail(failure);
      // Submission exceptions can be ambiguous. Retain the receipt; never retransmit it blindly.
      return true;
    }
  }

  private boolean suppress(Connection connection, PacketWriteReceipt receipt) {
    if (connection.observer.expect(receipt)) return true;
    // Without the observer, we cannot certify suppression before compression/framing.
    connection.active = false;
    connection.channel.close();
    return false;
  }

  public static byte[] wire(Packet<?> packet) {
    Objects.requireNonNull(
        packet); // Pure native registry; ProtocolLib mapping is probed at submit.
    Integer id = EnumProtocol.PLAY.a(EnumProtocolDirection.CLIENTBOUND, packet);
    Checks.require(id != null && id >= 0, "Native output packet unregistered");
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
    try {
      data.b(id);
      packet.b(data);
      Checks.require(data.readableBytes() <= 2097151, "Native packet exceeds frame limit");
      byte[] bytes = new byte[data.readableBytes()];
      data.readBytes(bytes);
      return bytes;
    } catch (IOException failure) {
      throw new IllegalStateException("Native output encode failed", failure);
    } finally {
      data.release();
    }
  }

  public boolean state(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    return output.state(ticket, packet);
  }

  /** Concrete renderer port; job cancellation stays with the owning arena scheduler. */
  public LegacyViewerResources.Port viewerPort(
      BiConsumer<ClientChunkTracker.Ticket, LegacyViewerResources.Key> cancelTasks) {
    primary();
    Objects.requireNonNull(cancelTasks);
    return new LegacyViewerResources.Port() {
      public boolean current(ClientChunkTracker.Ticket ticket) {
        return ProtocolPacketOutput.this.current(ticket);
      }

      public boolean send(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
        return state(ticket, packet);
      }

      public void cancelTasks(ClientChunkTracker.Ticket ticket, LegacyViewerResources.Key key) {
        primary();
        cancelTasks.accept(ticket, key);
      }

      public LegacyCorpseProjection.Delivery oldDelivery(
          ClientChunkTracker.Ticket source, Packet<?> packet) {
        return ProtocolPacketOutput.this.oldDelivery(source, packet);
      }
    };
  }

  public boolean event(ClientChunkTracker.Ticket ticket, String eventId, Packet<?> packet) {
    primary();
    return output.event(ticket, eventId, packet);
  }

  public void tick(long serviceTick) {
    primary();
    output.tick(serviceTick);
    synchronized (markers) {
      markers.entrySet().removeIf(e -> e.getValue().state() != PacketWriteReceipt.State.PENDING);
      offers.entrySet().removeIf(e -> !markers.containsKey(e.getValue()));
    }
  }

  public void expire(ClientChunkTracker.Ticket ticket) {
    primary();
    Scope scope = scopes.get(ticket);
    if (scope != null) scope.active = false;
    output.expire(ticket);
  }

  public LegacyCorpseProjection.Delivery oldDelivery(
      ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    return output.oldDelivery(ticket, packet);
  }

  public void release(ClientChunkTracker.Ticket ticket) {
    primary();
    output.release(ticket, false);
    Scope scope = scopes.remove(ticket);
    if (scope != null
        && scopes.values().stream().noneMatch(other -> other.connection == scope.connection)) {
      disconnect(scope.connection);
      connections.remove(ticket.frame.viewer, scope.connection);
    }
  }

  public LegacyCorpseProjection.Delivery delivery(
      ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    return output.delivery(ticket, packet);
  }

  public boolean cancelBeforeEncoding(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    return output.cancelBeforeEncoding(ticket, packet);
  }

  public boolean retireEvent(ClientChunkTracker.Ticket ticket, Packet<?> packet) {
    primary();
    return output.retireEvent(ticket, packet);
  }

  public void disconnected(UUID viewer, long generation) {
    primary();
    Connection connection = connections.get(viewer);
    if (connection == null || connection.generation != generation) return;
    disconnect(connection);
    connections.remove(viewer);
  }

  private void disconnect(Connection connection) {
    connection.active = connection.ready = false;
    for (Scope scope : new ArrayList<>(scopes.values()))
      if (scope.connection == connection) {
        scope.active = false;
        output.release(scope.ticket, true);
        scopes.remove(scope.ticket);
      }
    connection
        .channel
        .eventLoop()
        .execute(
            () -> {
              if (connection.channel.pipeline().get(connection.name) == connection.observer)
                connection.channel.pipeline().remove(connection.name);
            });
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    closed = true;
    try {
      protocol.removePacketListener(listener);
    } finally {
      for (Connection connection : new ArrayList<>(connections.values())) disconnect(connection);
      connections.clear();
      scopes.clear();
      markers.clear();
      offers.clear();
    }
  }
}

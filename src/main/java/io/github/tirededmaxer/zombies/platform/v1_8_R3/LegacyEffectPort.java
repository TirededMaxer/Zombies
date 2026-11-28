package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.EffectContent;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Sound;
import org.bukkit.craftbukkit.v1_8_R3.CraftSound;

/** One-shot decorative submission. Unknown receipts stay owned, without late effect replay. */
public final class LegacyEffectPort implements ArenaEffectScene.Port {
  public interface Bindings {
    boolean current(LegacyPacketSender.Frame frame);

    ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame);

    boolean emitterCurrent(EffectRequest request);

    Vec3 feet(LegacyPacketSender.Frame frame);

    void failed(LegacyPacketSender.Frame frame, Throwable error);
  }

  private static final class Pending {
    final ArenaEffectScene.Emission emission;
    final ClientChunkTracker.Ticket ticket;
    final Packet<?> packet;
    boolean failed;

    Pending(ArenaEffectScene.Emission e, ClientChunkTracker.Ticket t, Packet<?> p) {
      emission = e;
      ticket = t;
      packet = p;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProtocolPacketOutput output;
  private final Bindings bindings;
  private final List<Pending> pending = new ArrayList<>();
  private long tick, confirmed, discarded;

  public LegacyEffectPort(ProtocolPacketOutput output, Bindings bindings) {
    this.output = Objects.requireNonNull(output);
    this.bindings = Objects.requireNonNull(bindings);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && org.bukkit.Bukkit.isPrimaryThread(),
        "Native effects off server owner");
  }

  private ClientChunkTracker.Ticket ticket(LegacyPacketSender.Frame frame) {
    ClientChunkTracker.Ticket t = bindings.ticket(frame);
    return t != null && t.frame.equals(frame) && output.current(t) ? t : null;
  }

  @Override
  public boolean current(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.current(frame) && ticket(frame) != null;
  }

  @Override
  public boolean emitterCurrent(EffectRequest request) {
    primary();
    return bindings.emitterCurrent(request);
  }

  @Override
  public Vec3 feet(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.feet(frame);
  }

  @Override
  public void failed(LegacyPacketSender.Frame frame, Throwable error) {
    primary();
    bindings.failed(frame, error);
  }

  /** Standalone fixed native enum/registry mapping and packet data; no world or entity created. */
  public static Packet<?> packet(ArenaEffectScene.Emission e) {
    if (e.sound != null) return sound(e.sound, e.position, e.listenerSound);
    Objects.requireNonNull(e.particle);
    return particles(e.particle, e.position, e.count);
  }

  /** Ordinary damage remains a world hurt sound, independent of the downed transition cue. */
  public static PacketPlayOutNamedSoundEffect playerHurt(Vec3 at) {
    return LegacyPacketFactory.sound(CraftSound.getSound(Sound.HURT_FLESH), at, .9F, 1F);
  }

  public static PacketPlayOutNamedSoundEffect sound(EffectContent.Event sound, Vec3 at) {
    return sound(sound, at, sound.listenerPosition);
  }

  public static PacketPlayOutNamedSoundEffect sound(EffectContent.Event sound, Vec3 at, boolean listener) {
    Objects.requireNonNull(sound.sound);
    String registry = CraftSound.getSound(Sound.valueOf(sound.sound));
    return listener ? LegacyPacketFactory.listenerSound(registry, at, sound.volume, sound.pitch)
        : LegacyPacketFactory.sound(registry, at, sound.volume, sound.pitch);
  }

  public static PacketPlayOutWorldParticles particles(EffectContent.Preset p, Vec3 at, int count) {
    return LegacyPacketFactory.particles(
        EnumParticle.valueOf(p.particle), false, at, p.offset, (float) p.speed, count, p.data());
  }

  public static void validate(EffectContent content) {
    for (EffectContent.Event e : content.events.values())
      if (e.sound != null) sound(e, new Vec3(0, 0, 0));
    for (EffectContent.Preset p : content.presets.values())
      particles(p, new Vec3(0, 0, 0), p.count);
  }

  @Override
  public ArenaEffectScene.Delivery emit(ArenaEffectScene.Emission e) {
    primary();
    if (!current(e.frame) || !emitterCurrent(e.request)) return ArenaEffectScene.Delivery.DROPPED;
    ClientChunkTracker.Ticket t = Objects.requireNonNull(ticket(e.frame));
    for (Pending old : pending)
      if (old.emission.frame.viewer.equals(e.frame.viewer)
          && old.emission.frame.connection == e.frame.connection
          && old.ticket != t) return ArenaEffectScene.Delivery.DROPPED;
    Checks.require(
        e.serviceTick == tick && pending.size() < 4096, "Native effect clock/ownership limit");
    Packet<?> nativePacket = packet(e);
    if (e.listenerSound) {
      org.bukkit.entity.Player listener = org.bukkit.Bukkit.getPlayer(e.frame.viewer);
      if (listener != null) {
        org.bukkit.Location eye = listener.getEyeLocation();
        nativePacket = sound(e.sound, new Vec3(eye.getX(), eye.getY(), eye.getZ()), true);
      }
    }
    Pending p = new Pending(e, t, nativePacket);
    pending.add(p); // Retain responsibility even if submission fails with an unknown write.
    try {
      if (output.event(t, "effect/" + e.id, p.packet)) {
        pending.remove(p);
        confirmed++;
        return ArenaEffectScene.Delivery.CONFIRMED;
      }
      LegacyCorpseProjection.Delivery state = output.delivery(t, p.packet);
      if (state == LegacyCorpseProjection.Delivery.DISCARDED) {
        pending.remove(p);
        discarded++;
        return ArenaEffectScene.Delivery.DROPPED;
      }
      return ArenaEffectScene.Delivery.PENDING;
    } catch (RuntimeException error) {
      p.failed = true;
      bindings.failed(e.frame, error);
      throw error;
    }
  }

  @Override
  public void settle(long serviceTick) {
    primary();
    Checks.require(serviceTick >= tick, "Old native effect service tick");
    tick = serviceTick;
    for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
      Pending p = it.next();
      if (p.failed) continue;
      try {
        // A not-yet-encoded cosmetic packet is stale on the next tick or a changed world/state.
        if (serviceTick > p.emission.serviceTick
            || !current(p.emission.frame)
            || !emitterCurrent(p.emission.request)) output.cancelBeforeEncoding(p.ticket, p.packet);
        LegacyCorpseProjection.Delivery state = output.delivery(p.ticket, p.packet);
        if (state == LegacyCorpseProjection.Delivery.DELIVERED) {
          confirmed++;
          it.remove();
        } else if (state == LegacyCorpseProjection.Delivery.DISCARDED) {
          discarded++;
          it.remove();
        }
      } catch (RuntimeException error) {
        p.failed = true;
        bindings.failed(p.emission.frame, error);
      }
    }
  }

  public long confirmedPackets() {
    primary();
    return confirmed;
  }

  public long discardedPackets() {
    primary();
    return discarded;
  }

  public boolean fullyReleased() {
    primary();
    return pending.isEmpty();
  }

  public boolean released(LegacyPacketSender.Frame frame) {
    primary();
    for (Pending e : pending) if (e.emission.frame.equals(frame)) return false;
    return true;
  }

  /** Must run before shared output disconnect clears the old receipt identities. */
  public void disconnected(UUID viewer, long connection) {
    primary();
    pending.removeIf(
        p -> p.emission.frame.viewer.equals(viewer) && p.emission.frame.connection == connection);
  }
}

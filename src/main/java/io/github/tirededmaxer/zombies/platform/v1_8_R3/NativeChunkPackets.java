package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** Fixed old native chunk packet snapshots only. Does not access a World or instantiate Chunk. */
public final class NativeChunkPackets {
  public enum Kind {
    FULL,
    UNLOAD,
    PARTIAL
  }

  public static final class Column {
    public final int x, z;
    public final Kind kind;

    private Column(int x, int z, Kind kind) {
      this.x = x;
      this.z = z;
      this.kind = kind;
    }
  }

  public static final class Batch {
    public final List<Column> columns;

    private Batch(List<Column> columns) {
      this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
    }
  }

  private final Field singleX = bind(PacketPlayOutMapChunk.class, "a", int.class);
  private final Field singleZ = bind(PacketPlayOutMapChunk.class, "b", int.class);
  private final Field singleMap =
      bind(PacketPlayOutMapChunk.class, "c", PacketPlayOutMapChunk.ChunkMap.class);
  private final Field singleFull = bind(PacketPlayOutMapChunk.class, "d", boolean.class);
  private final Field bulkX = bind(PacketPlayOutMapChunkBulk.class, "a", int[].class);
  private final Field bulkZ = bind(PacketPlayOutMapChunkBulk.class, "b", int[].class);
  private final Field bulkMaps =
      bind(PacketPlayOutMapChunkBulk.class, "c", PacketPlayOutMapChunk.ChunkMap[].class);
  private final Field bulkSky = bind(PacketPlayOutMapChunkBulk.class, "d", boolean.class);

  private static Field bind(Class<?> type, String name, Class<?> expected) {
    try {
      Field field = type.getDeclaredField(name);
      Checks.require(
          field.getType() == expected && !Modifier.isStatic(field.getModifiers()),
          "Native chunk field mismatch " + type.getSimpleName() + "/" + name);
      field.setAccessible(true);
      return field;
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Native chunk binding", e);
    }
  }

  private static int mask(PacketPlayOutMapChunk.ChunkMap map) {
    Objects.requireNonNull(map);
    Objects.requireNonNull(map.a);
    Checks.require(map.b >= Short.MIN_VALUE && map.b <= 65535, "Invalid native section mask");
    return map.b & 65535; // Single packet reader returns signed short, bulk reader unsigned.
  }

  private static int length(int mask, boolean sky, boolean full) {
    return Integer.bitCount(mask) * (10240 + (sky ? 2048 : 0)) + (full ? 256 : 0);
  }

  public Batch snapshot(Object packet) {
    Objects.requireNonNull(packet);
    List<Column> columns = new ArrayList<>();
    try {
      if (packet.getClass() == PacketPlayOutMapChunk.class) {
        int x = singleX.getInt(packet), z = singleZ.getInt(packet);
        boolean full = singleFull.getBoolean(packet);
        PacketPlayOutMapChunk.ChunkMap map = (PacketPlayOutMapChunk.ChunkMap) singleMap.get(packet);
        int mask = mask(map);
        if (full && mask == 0) {
          Checks.require(map.a.length == 0 || map.a.length == 256, "Invalid unload payload");
          columns.add(new Column(x, z, Kind.UNLOAD));
        } else {
          Checks.require(
              map.a.length == length(mask, false, full) || map.a.length == length(mask, true, full),
              "Invalid single chunk payload length");
          columns.add(new Column(x, z, full ? Kind.FULL : Kind.PARTIAL));
        }
      } else if (packet.getClass() == PacketPlayOutMapChunkBulk.class) {
        int[] xs = ((int[]) Objects.requireNonNull(bulkX.get(packet))).clone();
        int[] zs = ((int[]) Objects.requireNonNull(bulkZ.get(packet))).clone();
        PacketPlayOutMapChunk.ChunkMap[] maps =
            ((PacketPlayOutMapChunk.ChunkMap[]) Objects.requireNonNull(bulkMaps.get(packet)))
                .clone();
        boolean sky = bulkSky.getBoolean(packet);
        Checks.require(
            xs.length == zs.length && xs.length == maps.length, "Mismatched bulk columns");
        for (int i = 0; i < xs.length; i++) {
          int mask = mask(maps[i]);
          Checks.require(
              maps[i].a.length == length(mask, sky, true), "Invalid bulk chunk payload length");
          // Bulk packets initialize even a zero-section column with its biome data.
          columns.add(new Column(xs[i], zs[i], Kind.FULL));
        }
      } else throw new IllegalArgumentException("Not a fixed native chunk packet");
    } catch (IllegalAccessException e) {
      throw new IllegalStateException("Native chunk access", e);
    }
    return new Batch(columns);
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** Client self concealment changes only player flags bit0x20; never the real server watcher. */
public final class LegacyPlayerMetadataMask {
  private static final Field ID = field("a", int.class), VALUES = field("b", List.class);

  private static Field field(String name, Class<?> type) {
    try {
      Field field = PacketPlayOutEntityMetadata.class.getDeclaredField(name);
      Checks.require(field.getType() == type, "Player metadata mask layout mismatch");
      field.setAccessible(true);
      return field;
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException(failure);
    }
  }

  public static PacketPlayOutEntityMetadata conceal(
      PacketPlayOutEntityMetadata source, int playerId) {
    Objects.requireNonNull(source);
    try {
      if (ID.getInt(source) != playerId) return source;
      @SuppressWarnings("unchecked")
      List<DataWatcher.WatchableObject> values =
          (List<DataWatcher.WatchableObject>) VALUES.get(source);
      if (values == null) return source;
      boolean flags = false;
      List<DataWatcher.WatchableObject> copy = new ArrayList<>();
      Set<Integer> indices = new HashSet<>();
      for (DataWatcher.WatchableObject value : values) {
        Checks.require(indices.add(value.a()), "Duplicate player watcher index");
        Object changed = value.b();
        if (value.a() == 0) {
          Checks.require(value.c() == 0 && changed instanceof Byte, "Player flags metadata type");
          changed = (byte) (((Byte) changed) | 0x20);
          flags = true;
        }
        DataWatcher.WatchableObject row =
            new DataWatcher.WatchableObject(value.c(), value.a(), changed);
        row.a(value.d());
        copy.add(row);
      }
      if (!flags) return source;
      PacketPlayOutEntityMetadata result = new PacketPlayOutEntityMetadata();
      ID.setInt(result, playerId);
      VALUES.set(result, copy);
      return result;
    } catch (IllegalAccessException failure) {
      throw new IllegalStateException(failure);
    }
  }

  private LegacyPlayerMetadataMask() {}
}

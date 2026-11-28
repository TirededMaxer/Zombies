package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import java.lang.reflect.*;
import net.minecraft.server.v1_8_R3.Entity;

/** Shares Entity's postincrement counter; reserves only, never creates a native entity or world. */
public final class LegacyEntityIdAllocator {
  private final Thread owner = Thread.currentThread();
  private final Field counter;

  public LegacyEntityIdAllocator() {
    try {
      counter = Entity.class.getDeclaredField("entityCount");
      Checks.require(
          counter.getType() == int.class
              && Modifier.isStatic(counter.getModifiers())
              && Modifier.isPrivate(counter.getModifiers()),
          "Wrong fixed Entity counter");
      counter.setAccessible(true);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Missing fixed entity counter binding", error);
    }
  }

  public int reserve() {
    Checks.require(Thread.currentThread() == owner, "Entity ID allocation off owner thread");
    try {
      int next = counter.getInt(null);
      Checks.require(next >= 0 && next < Integer.MAX_VALUE - 1024, "Entity ID capacity exhausted");
      counter.setInt(null, Math.addExact(next, 1));
      return next;
    } catch (IllegalAccessException error) {
      throw new IllegalStateException("Entity counter inaccessible", error);
    }
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.server.v1_8_R3.Entity;
import net.minecraft.server.v1_8_R3.EntityTypes;

/** Forward-only native type aliases; original numeric/name-to-class factories stay untouched. */
public final class NativeMobTypeAliases implements AutoCloseable {
  private static final Map<Class<? extends Entity>, Registration> registrations = new HashMap<>();

  private static final class Registration {
    final Class<? extends Entity> alias;
    final int id;
    final String name;
    final boolean addedId, addedName;
    int references;

    Registration(
        Class<? extends Entity> alias, int id, String name, boolean addedId, boolean addedName) {
      this.alias = alias;
      this.id = id;
      this.name = name;
      this.addedId = addedId;
      this.addedName = addedName;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final List<Registration> held = new ArrayList<>();
  private final Map<Class<? extends Entity>, Integer> ids;
  private final Map<Class<? extends Entity>, String> names;
  private boolean closed;

  @SuppressWarnings("unchecked")
  public NativeMobTypeAliases(Map<Class<? extends Entity>, Class<? extends Entity>> mappings) {
    try {
      ids = (Map<Class<? extends Entity>, Integer>) map("f");
      names = (Map<Class<? extends Entity>, String>) map("d");
    } catch (ReflectiveOperationException failed) {
      throw new IllegalStateException("Fixed native type alias binding failed", failed);
    }
    List<Class<? extends Entity>> aliases = new ArrayList<>(mappings.keySet());
    aliases.sort(Comparator.comparing(Class::getName));
    for (Class<? extends Entity> alias : aliases) {
      Class<? extends Entity> base = mappings.get(alias);
      if (alias == base
          || base == null
          || !base.isAssignableFrom(alias)
          || !ids.containsKey(base)
          || !names.containsKey(base))
        throw new IllegalArgumentException("Invalid native alias base");
      Integer id = ids.get(base);
      String name = names.get(base);
      Registration existing = registrations.get(alias);
      if (ids.containsKey(alias) && !id.equals(ids.get(alias))
          || names.containsKey(alias) && !name.equals(names.get(alias))
          || existing != null && (existing.id != id || !existing.name.equals(name)))
        throw new IllegalStateException("Native alias conflicts with existing owner");
    }
    try {
      for (Class<? extends Entity> alias : aliases) {
        Registration r = registrations.get(alias);
        if (r == null) {
          Class<? extends Entity> base = mappings.get(alias);
          r =
              new Registration(
                  alias,
                  ids.get(base),
                  names.get(base),
                  !ids.containsKey(alias),
                  !names.containsKey(alias));
          registrations.put(alias, r);
        }
        r.references++;
        held.add(r);
        ids.put(alias, r.id);
        names.put(alias, r.name);
      }
    } catch (RuntimeException failed) {
      try {
        close();
      } catch (RuntimeException rollback) {
        failed.addSuppressed(rollback);
      }
      throw failed;
    }
  }

  private static Object map(String name) throws ReflectiveOperationException {
    Field field = EntityTypes.class.getDeclaredField(name);
    if (!Modifier.isStatic(field.getModifiers()) || !Map.class.isAssignableFrom(field.getType()))
      throw new NoSuchFieldException("Native type map signature changed");
    field.setAccessible(true);
    return field.get(null);
  }

  public void close() {
    if (Thread.currentThread() != owner)
      throw new IllegalStateException("Native aliases off owner thread");
    if (closed) return;
    closed = true;
    for (Registration r : held) {
      if (--r.references > 0) continue;
      if (r.addedId && Objects.equals(ids.get(r.alias), r.id)) ids.remove(r.alias);
      if (r.addedName && Objects.equals(names.get(r.alias), r.name)) names.remove(r.alias);
      registrations.remove(r.alias);
    }
    held.clear();
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeMobTypeAliases;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Native registry data only. Neither test alias class is instantiated and no World is created. */
public class NativeMobTypeAliasTest {
  private static class ZombieAlias extends EntityZombie {
    public ZombieAlias(World w) {
      super(w);
    }
  }

  private static class SecondAlias extends EntityZombie {
    public SecondAlias(World w) {
      super(w);
    }
  }

  private static Map<Class<? extends Entity>, Class<? extends Entity>> mappings() {
    Map<Class<? extends Entity>, Class<? extends Entity>> map = new LinkedHashMap<>();
    map.put(ZombieAlias.class, EntityZombie.class);
    return map;
  }

  private static Map<?, ?> map(String name) throws Exception {
    Field f = EntityTypes.class.getDeclaredField(name);
    f.setAccessible(true);
    return (Map<?, ?>) f.get(null);
  }

  @Test
  public void forwardAliasesKeepNativeFactoriesAndRequireLastLeaseBeforeRelease() throws Exception {
    Map<?, ?> ids = map("f"), names = map("d");
    Map<?, ?> idFactories = new HashMap<>(map("e")), nameFactories = new HashMap<>(map("c"));
    Map<?, ?> beforeIds = new HashMap<>(ids), beforeNames = new HashMap<>(names);
    NativeMobTypeAliases one = new NativeMobTypeAliases(mappings()),
        two = new NativeMobTypeAliases(mappings());
    assertEquals(ids.get(EntityZombie.class), ids.get(ZombieAlias.class));
    assertEquals(names.get(EntityZombie.class), names.get(ZombieAlias.class));
    assertEquals(idFactories, map("e"));
    assertEquals(nameFactories, map("c"));
    one.close();
    assertTrue(ids.containsKey(ZombieAlias.class));
    two.close();
    two.close();
    assertEquals(beforeIds, ids);
    assertEquals(beforeNames, names);
  }

  @Test
  public void invalidMappingPrechecksEntireBatchWithoutLeakingFirstAlias() throws Exception {
    Map<Class<? extends Entity>, Class<? extends Entity>> types = mappings();
    types.put(SecondAlias.class, EntityWolf.class);
    Map<?, ?> ids = new HashMap<>(map("f")), names = new HashMap<>(map("d"));
    try {
      new NativeMobTypeAliases(types);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(ids, map("f"));
    assertEquals(names, map("d"));
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import java.lang.reflect.*;
import java.util.*;

/**
 * Fixed-version NMS binding. Native Block collision dispatch retains stairs/fences/multipart
 * shapes.
 */
final class NativeCollisionBinding {
  private final Class<?> worldClass, blockPosClass, aabbClass;
  private final Constructor<?> position, bounds;
  private final Method getType, getBlock, addCollisions;
  private final Field[] coordinates = new Field[6];

  NativeCollisionBinding(ClassLoader loader) throws ReflectiveOperationException {
    String n = "net.minecraft.server.v1_8_R3.";
    worldClass = Class.forName(n + "World", true, loader);
    blockPosClass = Class.forName(n + "BlockPosition", true, loader);
    aabbClass = Class.forName(n + "AxisAlignedBB", true, loader);
    Class<?> state = Class.forName(n + "IBlockData", true, loader),
        block = Class.forName(n + "Block", true, loader),
        entity = Class.forName(n + "Entity", true, loader);
    position = blockPosClass.getConstructor(int.class, int.class, int.class);
    bounds =
        aabbClass.getConstructor(
            double.class, double.class, double.class, double.class, double.class, double.class);
    getType = worldClass.getMethod("getType", blockPosClass);
    getBlock = state.getMethod("getBlock");
    List<Method> matches = new ArrayList<>();
    Class<?>[] signature = {worldClass, blockPosClass, state, aabbClass, List.class, entity};
    for (Method m : block.getMethods())
      if (m.getReturnType() == void.class && Arrays.equals(m.getParameterTypes(), signature))
        matches.add(m);
    if (matches.size() != 1)
      throw new NoSuchMethodException(
          "Expected unique native block multipart collision method, found " + matches.size());
    addCollisions = matches.get(0);
    for (int i = 0; i < 6; i++) {
      coordinates[i] = aabbClass.getField(String.valueOf((char) ('a' + i)));
      if (coordinates[i].getType() != double.class)
        throw new NoSuchFieldException("Native AABB field type changed");
    }
    Object probe = bounds.newInstance(1d, 2d, 3d, 4d, 5d, 6d);
    for (int i = 0; i < 6; i++)
      if (coordinates[i].getDouble(probe) != i + 1)
        throw new IllegalStateException("Native AABB ordering mismatch");
  }

  List<Bounds> query(Object handle, BlockPos pos) {
    if (!worldClass.isInstance(handle))
      throw new IllegalArgumentException("Wrong native world type");
    try {
      Object p = position.newInstance(pos.x, pos.y, pos.z),
          state = getType.invoke(handle, p),
          block = getBlock.invoke(state);
      Object query =
          bounds.newInstance(
              pos.x - 1d, pos.y - 1d, pos.z - 1d, pos.x + 2d, pos.y + 3d, pos.z + 2d);
      List<Object> shapes = new ArrayList<>();
      addCollisions.invoke(block, handle, p, state, query, shapes, null);
      List<Bounds> result = new ArrayList<>();
      for (Object box : shapes) result.add(read(box));
      return Collections.unmodifiableList(result);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Native collision dispatch failed at " + pos, unwrap(e));
    }
  }

  Bounds read(Object box) throws IllegalAccessException {
    if (!aabbClass.isInstance(box))
      throw new IllegalArgumentException("Invalid native collision shape");
    return new Bounds(
        new Vec3(
            coordinates[0].getDouble(box),
            coordinates[1].getDouble(box),
            coordinates[2].getDouble(box)),
        new Vec3(
            coordinates[3].getDouble(box),
            coordinates[4].getDouble(box),
            coordinates[5].getDouble(box)));
  }

  private Throwable unwrap(ReflectiveOperationException e) {
    return e instanceof InvocationTargetException
        ? ((InvocationTargetException) e).getTargetException()
        : e;
  }
}

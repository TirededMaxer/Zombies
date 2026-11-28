package io.github.tirededmaxer.zombies;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.world.LegacyBlockState;
import java.util.*;

/** Test-only explicit geometry; never shipped as a production block-shape fallback. */
public final class FakeCollisionWorld implements CollisionWorld {
  public final Map<BlockPos, LegacyBlockState> blocks = new HashMap<>();
  public final Map<BlockPos, List<Bounds>> shapes = new HashMap<>();
  public int writes, failWrite = -1;
  public boolean failRollback;
  public final Set<BlockPos> hazards = new HashSet<>();
  public final Set<Long> unloaded = new HashSet<>();

  public boolean chunkLoaded(int x, int z) {
    return !unloaded.contains(((long) x << 32) | (z & 0xffffffffL));
  }

  public List<Bounds> blockBoxes(BlockPos p) {
    LegacyBlockState b = readBlock(p);
    if (b.id == 0) return Collections.emptyList();
    return shapes.getOrDefault(
        p,
        Collections.singletonList(
            new Bounds(new Vec3(p.x, p.y, p.z), new Vec3(p.x + 1, p.y + 1, p.z + 1))));
  }

  public boolean hazardous(BlockPos p) {
    return hazards.contains(p);
  }

  public LegacyBlockState readBlock(BlockPos p) {
    return blocks.getOrDefault(p, new LegacyBlockState(p, 0, 0));
  }

  public void writeBlock(LegacyBlockState b) {
    writes++;
    blocks.put(b.position, b);
    if (writes == failWrite || failRollback && writes >= failWrite)
      throw new IllegalStateException("Injected block write failure after mutation");
  }

  public void put(LegacyBlockState b) {
    blocks.put(b.position, b);
  }

  public void floor(BlockPos proxy) {
    put(new LegacyBlockState(proxy.offset(0, -1, 0), 1, 0));
  }

  public void shape(BlockPos p, Bounds... boxes) {
    put(new LegacyBlockState(p, 44, 0));
    shapes.put(p, Arrays.asList(boxes));
  }
}

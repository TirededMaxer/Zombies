package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Owns explicitly measured dynamic water cells; static map blocks are never replaced. */
public final class PrisonFlood {
  private final Thread owner=Thread.currentThread();
  private final CollisionWorld world;
  private final SortedSet<BlockPos> cells;
  private boolean installed,drained;
  public PrisonFlood(CollisionWorld world,Collection<BlockPos> cells) {
    this.world=Objects.requireNonNull(world);TreeSet<BlockPos> copy=new TreeSet<>(cells);
    Checks.require(!copy.isEmpty() && copy.size()==cells.size(),"Empty/duplicate flood cells");
    this.cells=Collections.unmodifiableSortedSet(copy);
  }
  private void primary() {Checks.require(Thread.currentThread()==owner,"Flood off owner thread");}
  public SortedSet<BlockPos> cells() {primary();return cells;}
  public boolean flooded() {primary();return installed && !drained;}
  private void replace(int expected,int target) {
    for(BlockPos p:cells)Checks.require(world.readBlock(p).equals(new LegacyBlockState(p,expected,0)),
        "Unexpected dynamic flood block at "+p);
    List<BlockPos> touched=new ArrayList<>();
    try {
      for(BlockPos p:cells) {touched.add(p);world.writeBlock(new LegacyBlockState(p,target,0));}
    }catch(RuntimeException failure) {
      Collections.reverse(touched);
      for(BlockPos p:touched)try {world.writeBlock(new LegacyBlockState(p,expected,0));}
        catch(RuntimeException undo) {failure.addSuppressed(undo);}
      throw failure;
    }
  }
  public void install() {
    primary();if(installed)return;Checks.require(!drained,"Cannot refill a drained match");
    replace(0,9);installed=true;
  }
  public void drain() {
    primary();Checks.require(installed,"Cannot drain uninstalled flood");if(drained)return;
    replace(9,0);drained=true;
  }
}

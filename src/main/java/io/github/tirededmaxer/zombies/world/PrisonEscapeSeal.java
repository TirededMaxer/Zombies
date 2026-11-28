package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Owns only air in the already-open escape doorway and restores it on every termination. */
public final class PrisonEscapeSeal {
  private final Thread owner=Thread.currentThread();
  private final CollisionWorld world;
  private final SortedSet<BlockPos> cells;
  private final Set<BlockPos> owned=new TreeSet<>();
  public PrisonEscapeSeal(CollisionWorld world,Collection<BlockPos> cells) {
    this.world=Objects.requireNonNull(world);this.cells=Collections.unmodifiableSortedSet(new TreeSet<>(cells));
    Checks.require(!cells.isEmpty() && this.cells.size()==cells.size(),"Empty/duplicate escape seal");
  }
  private void primary(){Checks.require(Thread.currentThread()==owner,"Escape seal off owner thread");}
  public boolean sealed(){primary();return !owned.isEmpty();}
  public void seal() {
    primary();Checks.require(owned.isEmpty(),"Escape doorway already owned");
    for(BlockPos p:cells)Checks.require(world.chunkLoaded(Math.floorDiv(p.x,16),Math.floorDiv(p.z,16))
        && world.readBlock(p).equals(new LegacyBlockState(p,0,0)),"Escape doorway is not open air: "+p);
    try {
      for(BlockPos p:cells){owned.add(p);world.writeBlock(new LegacyBlockState(p,101,0));}
    }catch(RuntimeException failure) {
      try {unseal();}catch(RuntimeException undo){failure.addSuppressed(undo);}throw failure;
    }
  }
  public void unseal() {
    primary();RuntimeException failure=null;
    for(BlockPos p:new ArrayList<>(owned))try {
      LegacyBlockState state=world.readBlock(p);
      Checks.require(state.equals(new LegacyBlockState(p,101,0)) || state.equals(new LegacyBlockState(p,0,0)),"Escape seal changed unexpectedly: "+p);
      world.writeBlock(new LegacyBlockState(p,0,0));owned.remove(p);
    }catch(RuntimeException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
    if(failure!=null)throw failure;
  }
}

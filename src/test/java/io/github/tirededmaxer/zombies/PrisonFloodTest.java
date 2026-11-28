package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Actual measured dry-basin cell list, with explicit mutation-failure test world. */
public class PrisonFloodTest {
  static List<BlockPos> cells() throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/prison-flood-candidate.json"),StandardCharsets.UTF_8)) {
      List<BlockPos> out=new ArrayList<>();for(JsonElement e:JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("cells")) {
        JsonArray p=e.getAsJsonArray();out.add(new BlockPos(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt()));
      }return out;
    }
  }
  @Test public void measuredBasinFillsAndDrainsOnlyItsOwnAirCellsOnce() throws Exception {
    FakeCollisionWorld world=new FakeCollisionWorld();PrisonFlood flood=new PrisonFlood(world,cells());assertEquals(176,flood.cells().size());
    BlockPos outside=new BlockPos(0,60,0);LegacyBlockState stone=new LegacyBlockState(outside,98,0);world.put(stone);
    flood.install();assertTrue(flood.flooded());for(BlockPos p:flood.cells())assertEquals(new LegacyBlockState(p,9,0),world.readBlock(p));
    assertEquals(stone,world.readBlock(outside));int writes=world.writes;flood.install();assertEquals(writes,world.writes);
    flood.drain();assertFalse(flood.flooded());for(BlockPos p:flood.cells())assertEquals(new LegacyBlockState(p,0,0),world.readBlock(p));
    writes=world.writes;flood.drain();flood.install();assertEquals(writes,world.writes);assertEquals(stone,world.readBlock(outside));
  }
  @Test public void foreignStaticBlockIsRejectedBeforeAnyFloodWrites() throws Exception {
    FakeCollisionWorld world=new FakeCollisionWorld();List<BlockPos> cells=cells();world.put(new LegacyBlockState(cells.get(7),98,0));PrisonFlood flood=new PrisonFlood(world,cells);
    try {flood.install();fail();}catch(IllegalArgumentException expected) {}
    assertEquals(0,world.writes);assertFalse(flood.flooded());assertEquals(98,world.readBlock(cells.get(7)).id);
  }
  @Test public void partiallyAppliedFillRestoresAllTouchedAirIncludingTheThrowingWrite() throws Exception {
    FakeCollisionWorld world=new FakeCollisionWorld();PrisonFlood flood=new PrisonFlood(world,cells());world.failWrite=8;
    try {flood.install();fail();}catch(IllegalStateException expected) {}
    assertFalse(flood.flooded());for(BlockPos p:flood.cells())assertEquals(0,world.readBlock(p).id);
    world.failWrite=-1;flood.install();assertTrue(flood.flooded());
  }
  @Test public void failedDrainRestoresWaterAndExternalChangesCannotBeSilentlyDestroyed() throws Exception {
    FakeCollisionWorld world=new FakeCollisionWorld();PrisonFlood flood=new PrisonFlood(world,cells());flood.install();world.failWrite=world.writes+8;
    try {flood.drain();fail();}catch(IllegalStateException expected) {}
    assertTrue(flood.flooded());for(BlockPos p:flood.cells())assertEquals(9,world.readBlock(p).id);
    world.failWrite=-1;BlockPos changed=flood.cells().first();world.put(new LegacyBlockState(changed,1,0));int writes=world.writes;
    try {flood.drain();fail();}catch(IllegalArgumentException expected) {}
    assertEquals(writes,world.writes);assertEquals(1,world.readBlock(changed).id);
  }
}

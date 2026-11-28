package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Native candidates against explicit fake collision; the separate probe supplies actual shapes. */
public class PrisonEscapeAccessTest {
  static JsonObject source() throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/prison-escape-candidate.json"))){return JsonParser.parseReader(r).getAsJsonObject();}
  }
  static class Fixture {
    final PrisonEscapeContent content=new PrisonEscapeContent(source());
    final FakeCollisionWorld world=new FakeCollisionWorld();
    final RegionGraph regions;
    final PrisonEscapeAccess access;
    Fixture() throws Exception {
      JsonObject spatial;try(Reader r=Files.newBufferedReader(Paths.get("docs/implementation-kit/prison/data/spatial-survey.json"))){spatial=JsonParser.parseReader(r).getAsJsonObject();}
      regions=new RegionGraph(new SpatialDefinition(spatial),world);access=new PrisonEscapeAccess(content,world,regions);
      world.floor(BlockPos.floor(content.stand));for(LegacyBlockState b:content.terminal.values())world.put(b);
    }
  }
  @Test public void nativeCandidateUsesItsOwnRoomAndRejectsWallsAndChangedTerminal() throws Exception {
    Fixture f=new Fixture();assertEquals(ReasonCode.NOT_ACCESSIBLE,f.access.guard(f.content.stand));f.regions.unlock(f.content.region);
    assertEquals(ReasonCode.OK,f.access.guard(f.content.stand));assertTrue(f.access.inRoom(f.content.stand.add(new Vec3(0,2,0))));
    BlockPos wall=new BlockPos(64,79,94);f.world.put(new LegacyBlockState(wall,1,0));assertEquals(ReasonCode.NOT_ACCESSIBLE,f.access.guard(f.content.stand));
    f.world.put(new LegacyBlockState(wall,0,0));f.world.put(new LegacyBlockState(BlockPos.floor(f.content.selection),1,0));
    assertEquals(ReasonCode.INVALID_TARGET,f.access.guard(f.content.stand));
  }
  @Test public void doorwaySealNeverOverwritesBuildingsAndRollsBackPartialWrites() throws Exception {
    Fixture f=new Fixture();PrisonEscapeSeal seal=new PrisonEscapeSeal(f.world,f.content.sealCells);
    BlockPos p=f.content.sealCells.iterator().next();f.world.put(new LegacyBlockState(p,95,0));
    try{seal.seal();fail();}catch(IllegalArgumentException expected){}assertEquals(0,f.world.writes);assertFalse(seal.sealed());
    f.world.put(new LegacyBlockState(p,0,0));f.world.failWrite=5;
    try{seal.seal();fail();}catch(IllegalStateException expected){}assertFalse(seal.sealed());
    for(BlockPos at:f.content.sealCells)assertEquals(0,f.world.readBlock(at).id);
    seal.seal();assertTrue(seal.sealed());for(BlockPos at:f.content.sealCells)assertEquals(101,f.world.readBlock(at).id);
    seal.unseal();seal.unseal();assertFalse(seal.sealed());for(BlockPos at:f.content.sealCells)assertEquals(0,f.world.readBlock(at).id);
  }
  @Test public void invalidCoordinatesAndForeignProfileCannotEnableEscape() throws Exception {
    JsonObject row=source();row.getAsJsonArray("seal_cells").add(row.getAsJsonArray("seal_cells").get(0));
    try{new PrisonEscapeContent(row);fail();}catch(DefinitionException expected){}
    row=source();row.getAsJsonArray("seal_cells").get(0).getAsJsonArray().set(0,new JsonPrimitive(63.5));
    try{new PrisonEscapeContent(row);fail();}catch(DefinitionException expected){}
    try{DomainFixtures.withDocuments(Collections.singletonMap("prison-escape",source()),m->{
      JsonObject file=new JsonObject();file.addProperty("path","profiles/prison_v1/data/prison-escape.json");m.getAsJsonArray("files").add(file);
      JsonObject counts=m.getAsJsonObject("expectedCounts");counts.addProperty("documents",counts.get("documents").getAsInt()+1);
    });fail();}catch(DefinitionException expected){assertTrue(expected.getMessage().contains("Prison escape"));}
  }
}

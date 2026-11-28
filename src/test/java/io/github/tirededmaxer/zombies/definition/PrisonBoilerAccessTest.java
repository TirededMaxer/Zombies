package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Candidate native coordinates against explicit test geometry, not source-coordinate acceptance. */
public class PrisonBoilerAccessTest {
  static JsonObject read(String file) throws Exception {
    try(Reader r=Files.newBufferedReader(Paths.get(file),StandardCharsets.UTF_8)) {return JsonParser.parseReader(r).getAsJsonObject();}
  }
  static JsonObject source() throws Exception {return read("docs/implementation-kit/prison/data/prison-boiler-candidate.json");}
  static class Fixture {
    final PrisonBoilerContent content=new PrisonBoilerContent(source());
    final FakeCollisionWorld world=new FakeCollisionWorld();
    final RegionGraph regions=new RegionGraph(new SpatialDefinition(read("docs/implementation-kit/prison/data/spatial-survey.json")),world);
    final PrisonBoilerAccess access=new PrisonBoilerAccess(content,world,regions);
    Fixture() throws Exception {
      world.floor(BlockPos.floor(content.stand));world.put(new LegacyBlockState(content.button,77,content.buttonData));
      // Native buttons have no movement collision. A full cube here would mask a forged through-wall click.
      world.shapes.put(content.button,Collections.emptyList());regions.unlock("boiler_room");
    }
  }
  @Test public void elevatedButtonUsesEyeReachAndAcceptsBothUnpressedAndPressedState() throws Exception {
    Fixture f=new Fixture();assertTrue(f.content.stand.distanceSquared(f.content.selection)>9);
    assertEquals(ReasonCode.OK,f.access.guard(f.content.stand));
    f.world.put(new LegacyBlockState(f.content.button,77,f.content.buttonData|8));
    assertEquals(ReasonCode.OK,f.access.guard(f.content.stand));
  }
  @Test public void replacementOrientationAndUnloadedButtonCannotActivate() throws Exception {
    Fixture f=new Fixture();f.world.put(new LegacyBlockState(f.content.button,77,1));assertEquals(ReasonCode.INVALID_TARGET,f.access.guard(f.content.stand));
    f.world.put(new LegacyBlockState(f.content.button,1,0));assertEquals(ReasonCode.INVALID_TARGET,f.access.guard(f.content.stand));
    f.world.unloaded.add(((long)Math.floorDiv(f.content.button.x,16)<<32)|(Math.floorDiv(f.content.button.z,16)&0xffffffffL));
    assertEquals(ReasonCode.INVALID_TARGET,f.access.guard(f.content.stand));
  }
  @Test public void closedRoomUnsafePoseLongDistanceAndInterveningWallAreRejected() throws Exception {
    Fixture f=new Fixture();f.regions.restore(Collections.emptySet(),f.regions.revision()+1);
    assertEquals(ReasonCode.NOT_ACCESSIBLE,f.access.guard(f.content.stand));f.regions.unlock("boiler_room");
    f.world.hazards.add(BlockPos.floor(f.content.stand));assertEquals(ReasonCode.NO_SAFE_POSITION,f.access.guard(f.content.stand));f.world.hazards.clear();
    Vec3 far=new Vec3(64.5,62,9.5);f.world.floor(BlockPos.floor(far));assertEquals(ReasonCode.TOO_FAR,f.access.guard(far));
    f.world.put(new LegacyBlockState(new BlockPos(68,64,9),1,0));assertEquals(ReasonCode.NOT_ACCESSIBLE,f.access.guard(f.content.stand));
  }
  @Test public void unknownResearchPositionsAndInvalidOrDuplicateCoordinatesAreNotImplicitDefaults() throws Exception {
    try {new PrisonBoilerContent(read("docs/implementation-kit/prison/data/prison-boiler-research.json"));fail();}catch(DefinitionException expected) {}
    JsonObject row=source();row.getAsJsonArray("button").set(0,new JsonPrimitive(68.5));
    try {new PrisonBoilerContent(row);fail();}catch(DefinitionException expected) {}
    row=source();row.getAsJsonArray("blaze_sites").set(1,row.getAsJsonArray("blaze_sites").get(0));
    try {new PrisonBoilerContent(row);fail();}catch(DefinitionException expected) {}
    row=source();row.addProperty("profileId","dead_end_v1");
    try {new PrisonBoilerContent(row);fail();}catch(DefinitionException expected) {}
  }
  @Test public void optionalBoilerDocumentCannotLeakIntoAnExistingMapProfile() throws Exception {
    try {DomainFixtures.withDocuments(Collections.singletonMap("prison-boiler",source()),manifest->{
      JsonObject entry=new JsonObject();entry.addProperty("path","profiles/prison_v1/data/prison-boiler.json");manifest.getAsJsonArray("files").add(entry);
      JsonObject counts=manifest.getAsJsonObject("expectedCounts");counts.addProperty("documents",counts.get("documents").getAsInt()+1);
    });fail();}catch(DefinitionException expected) {assertTrue(expected.getMessage(),expected.getMessage().contains("Prison boiler"));}
  }
}

package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;

/** Actual downloaded-map coordinates; native geometry is validated separately. */
public class PrisonSceneDoorPolicyTest {
  private JsonObject document() throws IOException {
    try (Reader in=Files.newBufferedReader(Paths.get(
        "docs/implementation-kit/prison/data/spatial-survey.json"),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(in).getAsJsonObject();
    }
  }

  @Test public void medicalDropCannotBecomeAReverseNavigationShortcut() throws Exception {
    SpatialDefinition spatial=new SpatialDefinition(document());
    RegionGraph graph=new RegionGraph(spatial,new FakeCollisionWorld());
    graph.openedDoor("door_medical_yard_north");
    assertEquals("door_medical_yard_north",graph.nextDoor("medical_bay","yard").id);
    assertNull(graph.nextDoor("yard","medical_bay"));
    graph.openedDoor("door_medical_courts");
    graph.openedDoor("door_yard_courts");
    assertEquals("door_yard_courts",graph.nextDoor("yard","medical_bay").id);
    assertEquals("door_medical_courts",graph.nextDoor("the_courts","medical_bay").id);
  }

  @Test public void secretWallCannotBePurchasedButScriptedUnlockUsesRealBlocks() throws Exception {
    SpatialDefinition spatial=new SpatialDefinition(document());
    FakeCollisionWorld world=new FakeCollisionWorld();
    RegionGraph graph=new RegionGraph(spatial,world);
    graph.unlock("stockage");
    DoorService service=new DoorService(spatial,world,graph,new TransactionService());
    SpatialDefinition.Door wall=spatial.doors.get("door_stockage_secret");
    for (LegacyBlockState block:wall.closed) world.put(block);
    PlayerSession buyer=DomainFixtures.player(32,new Vec3(99.5,64,-19.5));
    buyer.wallet.credit(5000);
    assertEquals(ReasonCode.NOT_READY,service.open(UUID.randomUUID(),buyer,wall.id,true).reason);
    assertEquals(5000,buyer.wallet.balance());
    assertFalse(graph.isOpen("secret_room"));
    for (LegacyBlockState block:wall.closed)assertEquals(block,world.readBlock(block.position));
    service.unlockAutomatically("secret_room");
    assertTrue(graph.isOpen("secret_room"));
    assertTrue(service.physicallyOpen(wall.id));
    assertEquals(wall.id,graph.nextDoor("stockage","secret_room").id);
    for (LegacyBlockState block:wall.opened)assertEquals(block,world.readBlock(block.position));
    assertEquals(5000,buyer.wallet.balance());
  }

  @Test public void scriptedWallAndOneWayMetadataAreStrict() throws Exception {
    JsonObject scene=document();JsonObject first=scene.getAsJsonArray("doors").get(0).getAsJsonObject();
    first.addProperty("one_way_from","not_a_room");
    try {new SpatialDefinition(scene);fail();}catch(DefinitionException expected) {
      assertTrue(expected.getMessage().contains("Invalid one-way door origin"));
    }
    first.remove("one_way_from");first.addProperty("purchase_enabled","false");
    try {new SpatialDefinition(scene);fail();}catch(DefinitionException expected) {
      assertTrue(expected.getMessage().contains("purchase_enabled must be boolean"));
    }
  }

  @Test public void thickWallsAndDropsCarryMeasuredNavigationTargets() throws Exception {
    SpatialDefinition spatial=new SpatialDefinition(document());
    assertEquals(0,spatial.doors.get("door_medical_yard_north").normalAxis);
    assertEquals(2,spatial.doors.get("door_medical_courts").normalAxis);
    SpatialDefinition.Door drop=spatial.doors.get("door_medical_yard_north");
    Vec3 target=drop.navigationTargets.get("yard");
    assertEquals(94.5,target.x,0);assertEquals(71,target.y,0);
    FakeCollisionWorld world=new FakeCollisionWorld();
    world.floor(new BlockPos(94,71,20));
    RegionGraph graph=new RegionGraph(spatial,world);
    SafePositionQuery safe=new SafePositionQuery(spatial,graph,world);
    assertEquals(target,DoorNavigation.target(drop,"yard",safe,.6,1.95));
    world.hazards.add(new BlockPos(94,70,20));
    assertNull(DoorNavigation.target(drop,"yard",safe,.6,1.95));
    JsonObject invalid=document();
    JsonObject door=invalid.getAsJsonArray("doors").get(0).getAsJsonObject();
    JsonObject destinations=new JsonObject();destinations.add("unknown_room",new JsonArray());
    door.add("navigation_targets",destinations);
    try {new SpatialDefinition(invalid);fail();}catch(DefinitionException expected) {
      assertTrue(expected.getMessage().contains("Invalid door navigation target"));
    }
  }

  @Test public void oldProfilesRejectPrisonConnectionPoliciesAndKeepBidirectionalPurchases() {
    JsonObject spatial=DomainFixtures.PROFILE.document("spatial-adopted");
    spatial.getAsJsonArray("doors").get(0).getAsJsonObject().addProperty("purchase_enabled",false);
    try {DomainFixtures.withDocument("spatial-adopted",spatial);fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Prison-only"));}
    for (String manifest:new String[]{"profile-manifest.json","profiles/bad_blood_v1/profile-manifest.json"}) {
      ProfileSnapshot profile=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader())).compile(manifest);
      for (SpatialDefinition.Door door:profile.spatial.doors.values()) {
        assertTrue(door.purchasable);assertNull(door.oneWayFrom);
      }
    }
  }
}

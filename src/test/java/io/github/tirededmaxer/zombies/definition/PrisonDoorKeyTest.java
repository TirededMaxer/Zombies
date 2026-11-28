package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

/** Known old geometry is a transaction fixture, never Prison world evidence. */
public class PrisonDoorKeyTest {
  private JsonObject keyedSpatial() {
    JsonObject s=DomainFixtures.PROFILE.document("spatial-adopted");
    for (JsonElement element:s.getAsJsonArray("doors")) {
      JsonObject row=element.getAsJsonObject();
      if (row.get("id").getAsString().equals("door_1"))
        row.addProperty("required_key","green_key_pass");
    }
    return s;
  }

  @Test public void teamKeyIsRequiredBeforeChargingAndSurvivesOpening() throws Exception {
    SpatialDefinition spatial=new SpatialDefinition(keyedSpatial());
    FakeCollisionWorld world=new FakeCollisionWorld();
    RegionGraph regions=new RegionGraph(spatial,world);
    SpatialDefinition.Door door=spatial.doors.get("door_1");
    for (LegacyBlockState block:door.closed) world.put(block);
    BlockPos floor=spatial.regions.get("alley").floorCells.stream()
        .filter(p->new Vec3(p.x+.5,p.y,p.z+.5).distanceSquared(door.anchor)<=9)
        .findFirst().get();
    world.floor(floor);
    PlayerSession buyer=DomainFixtures.player(1,new Vec3(floor.x+.5,floor.y,floor.z+.5));
    PlayerSession finder=DomainFixtures.player(2,buyer.feet());
    buyer.wallet.credit(2000);
    LifeStateMachine life=DomainFixtures.life(buyer,finder);
    TransactionService transactions=new TransactionService();
    PrisonBuildableContent content;
    try (Reader reader=new InputStreamReader(getClass().getResourceAsStream(
        "/profiles/prison_v1/data/prison-buildables.json"),StandardCharsets.UTF_8)) {
      content=new PrisonBuildableContent(JsonParser.parseReader(reader).getAsJsonObject());
    }
    PrisonBuildables parts=new PrisonBuildables(new UUID(88,1),content,life,transactions,
        new PrisonBuildables.Port() {
          public ReasonCode collect(PlayerSession actor,PrisonBuildableContent.Part part) {return ReasonCode.OK;}
          public ReasonCode craft(PlayerSession actor,PrisonBuildableContent.Recipe recipe) {return ReasonCode.OK;}
          public void removePart(String id) {}
          public void restorePart(String id) {}
        });
    DoorService doors=new DoorService(spatial,world,regions,transactions,parts::unlocked);
    assertEquals(ReasonCode.NOT_READY,doors.open(UUID.randomUUID(),buyer,door.id,true).reason);
    assertEquals(2000,buyer.wallet.balance());
    assertFalse(regions.isOpen("hotel"));
    for (LegacyBlockState block:door.closed)assertEquals(block,world.readBlock(block.position));
    assertTrue(parts.collect(UUID.randomUUID(),finder,"green_key_pass",true).accepted());
    TransactionService.Receipt receipt=doors.open(UUID.randomUUID(),buyer,door.id,true);
    assertTrue(receipt.accepted());
    assertEquals(750,receipt.chargedGold);
    assertEquals(1350,buyer.wallet.balance());
    assertTrue(regions.isOpen("hotel"));
    assertTrue(parts.unlocked("green_key_pass"));
    assertTrue(doors.physicallyOpen(door.id));
  }

  @Test public void missingKeyBindingDoesNotSilentlyOpenAKeyDoor() {
    SpatialDefinition spatial=new SpatialDefinition(keyedSpatial());
    FakeCollisionWorld world=new FakeCollisionWorld();
    RegionGraph regions=new RegionGraph(spatial,world);
    DoorService doors=new DoorService(spatial,world,regions,new TransactionService());
    PlayerSession player=DomainFixtures.player(1,spatial.doors.get("door_1").anchor);
    player.wallet.credit(2000);
    assertEquals(ReasonCode.NOT_READY,doors.open(UUID.randomUUID(),player,"door_1",true).reason);
    assertEquals(2000,player.wallet.balance());
  }

  @Test public void addingPrisonKeysToAnOldProfileIsRejected() {
    try {DomainFixtures.withDocument("spatial-adopted",keyedSpatial());fail();}
    catch (DefinitionException expected) {
      assertTrue(expected.getMessage().contains("Key-gated door outside a configured Prison profile"));
    }
    assertTrue(DomainFixtures.PROFILE.spatial.doors.values().stream().allMatch(d->d.requiredKey==null));
    ProfileSnapshot bb=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader()))
        .compile("profiles/bad_blood_v1/profile-manifest.json");
    assertNull(DomainFixtures.PROFILE.prisonBuildables);
    assertNull(bb.prisonBuildables);
    assertTrue(bb.spatial.doors.values().stream().allMatch(d->d.requiredKey==null));
  }
}

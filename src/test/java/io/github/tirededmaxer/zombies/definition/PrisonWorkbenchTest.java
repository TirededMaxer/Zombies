package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Real Prison coordinates with explicit test geometry; native reachability is surveyed separately. */
public class PrisonWorkbenchTest {
  private static JsonObject read(String file) throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get(file),StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(r).getAsJsonObject();
    }
  }
  private static JsonObject tables() throws IOException {
    return read("docs/implementation-kit/prison/data/prison-workbenches.json");
  }
  private static final class Fixture implements PrisonBuildables.Port {
    final FakeCollisionWorld world=new FakeCollisionWorld();
    final Vec3 start=new Vec3(74.5,71,4.5);
    final PlayerSession actor=DomainFixtures.player(170,start);
    final LifeStateMachine life=DomainFixtures.life(actor);
    final RegionGraph regions;
    final PrisonWorkbenchAccess access;
    final PrisonBuildables service;
    int receipts;
    Fixture() throws Exception {
      regions=new RegionGraph(new SpatialDefinition(read("docs/implementation-kit/prison/data/spatial-survey.json")),world);
      world.floor(new BlockPos(74,71,4));world.put(new LegacyBlockState(new BlockPos(75,71,4),58,0));
      access=new PrisonWorkbenchAccess(new PrisonWorkbenchContent(tables()),world,regions);
      service=new PrisonBuildables(UUID.randomUUID(),new PrisonBuildableContent(read(
          "src/main/resources/profiles/prison_v1/data/prison-buildables.json")),life,new TransactionService(),this,access);
    }
    UUID next() {return new UUID(170,++receipts);}
    void parts() {
      for(String id:Arrays.asList("faded_yellow_key_pass","yellow_ink","sharpened_tool"))
        assertTrue(service.collect(next(),actor,id,true).accepted());
    }
    public ReasonCode collect(PlayerSession p,PrisonBuildableContent.Part part) {return ReasonCode.OK;}
    public ReasonCode craft(PlayerSession p,PrisonBuildableContent.Recipe recipe) {return ReasonCode.OK;}
    public void removePart(String id) {}
    public void restorePart(String id) {}
  }

  @Test public void actualTableGuardParticipatesInRecipeTransactionAndDedupe() throws Exception {
    Fixture f=new Fixture();f.parts();assertEquals(ReasonCode.OK,f.access.guard(f.start,"workbench_17"));
    UUID input=f.next();TransactionService.Receipt receipt=f.service.craft(input,f.actor,"yellow_key_pass","workbench_17",true);
    assertTrue(receipt.accepted());assertEquals(0,receipt.chargedGold);
    assertTrue(f.service.unlocked("yellow_key_pass"));assertEquals(300,f.actor.wallet.balance());
    assertSame(receipt,f.service.craft(input,f.actor,"yellow_key_pass","workbench_17",true));
    assertEquals(ReasonCode.ALREADY_OWNED,f.service.craft(f.next(),f.actor,"yellow_key_pass","workbench_17",true).reason);
  }

  @Test public void boundWorldCannotUseOldTablelessOverload() throws Exception {
    Fixture f=new Fixture();f.parts();
    assertEquals(ReasonCode.INVALID_TARGET,f.service.craft(f.next(),f.actor,"yellow_key_pass",true).reason);
    assertFalse(f.service.unlocked("yellow_key_pass"));assertEquals(300,f.actor.wallet.balance());
  }

  @Test public void menuCommitRechecksMovedPlayerAndReplacedTable() throws Exception {
    Fixture f=new Fixture();f.parts();
    Vec3 far=new Vec3(80.5,71,4.5);f.world.floor(new BlockPos(80,71,4));f.actor.move(far);
    assertEquals(ReasonCode.TOO_FAR,f.service.craft(f.next(),f.actor,"yellow_key_pass","workbench_17",true).reason);
    f.actor.move(f.start);f.world.put(new LegacyBlockState(new BlockPos(75,71,4),1,0));
    assertEquals(ReasonCode.INVALID_TARGET,f.service.craft(f.next(),f.actor,"yellow_key_pass","workbench_17",true).reason);
    assertFalse(f.service.unlocked("yellow_key_pass"));assertEquals(300,f.actor.wallet.balance());
  }

  @Test public void closedRegionAndInterveningSolidBlockDoNotCraft() throws Exception {
    Fixture f=new Fixture();f.parts();
    f.regions.restore(Collections.emptySet(),f.regions.revision()+1);
    assertEquals(ReasonCode.NOT_ACCESSIBLE,f.service.craft(f.next(),f.actor,"yellow_key_pass","workbench_17",true).reason);
    f.regions.unlock("cell_block");Vec3 at=new Vec3(72.5,71,4.5);f.actor.move(at);
    f.world.floor(new BlockPos(72,71,4));f.world.put(new LegacyBlockState(new BlockPos(74,72,4),1,0));
    assertEquals(ReasonCode.NOT_ACCESSIBLE,f.service.craft(f.next(),f.actor,"yellow_key_pass","workbench_17",true).reason);
    assertFalse(f.service.unlocked("yellow_key_pass"));assertEquals(300,f.actor.wallet.balance());
  }

  @Test public void sourceTablesAreDistinctAndCannotEnterOldProfiles() throws Exception {
    PrisonWorkbenchContent c=new PrisonWorkbenchContent(tables());assertEquals(34,c.tables.size());
    assertEquals(new BlockPos(110,72,6),c.tables.get("workbench_29").position);
    try {DomainFixtures.withDocuments(Collections.singletonMap("prison-workbenches",tables()),manifest->{
      JsonObject entry=new JsonObject();entry.addProperty("path","profiles/prison_v1/data/prison-workbenches.json");
      manifest.getAsJsonArray("files").add(entry);
      JsonObject counts=manifest.getAsJsonObject("expectedCounts");
      counts.addProperty("documents",counts.get("documents").getAsInt()+1);
    });fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Prison workbenches require"));}
    JsonObject invalid=tables();invalid.getAsJsonArray("tables").add(invalid.getAsJsonArray("tables").get(0).deepCopy());
    try {new PrisonWorkbenchContent(invalid);fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Duplicate workbench"));}
  }
}

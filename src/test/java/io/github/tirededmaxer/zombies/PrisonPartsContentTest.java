package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.junit.Test;

public class PrisonPartsContentTest {
  private JsonObject read(String path) throws IOException {
    try(Reader r=Files.newBufferedReader(Paths.get(path),StandardCharsets.UTF_8)) {return JsonParser.parseReader(r).getAsJsonObject();}
  }
  private JsonObject fixture() throws IOException {return read("docs/research/prison/extracted/part-scene-native-fixture.json");}
  private PrisonBuildableContent rules() throws IOException {return new PrisonBuildableContent(read("src/main/resources/profiles/prison_v1/data/prison-buildables.json"));}

  @Test public void partialNativeFixtureCannotStandInForFullProductionCoverage() throws Exception {
    PrisonPartsContent p=new PrisonPartsContent(fixture(),rules());assertEquals(3,p.models.size());
    assertEquals(UiContent.Material.GREEN_RECORD,p.models.get("green_key_pass").material);
    assertEquals("corridors",p.models.get("faded_yellow_key_pass").sites.get(0).region);
    try {p.requireComplete(rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Incomplete physical part coverage"));}
    JsonObject data=fixture();
    try {
      DomainFixtures.withDocuments(Collections.singletonMap("prison-parts",data),manifest->{
        JsonObject file=new JsonObject();file.addProperty("path","profiles/prison_v1/data/prison-parts.json");
        manifest.getAsJsonArray("files").add(file);JsonObject c=manifest.getAsJsonObject("expectedCounts");c.addProperty("documents",c.get("documents").getAsInt()+1);
      });fail();
    }catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Prison parts require"));}
    assertNull(DomainFixtures.PROFILE.prisonParts);
    PrisonPartsContent candidate=new PrisonPartsContent(read("docs/implementation-kit/prison/data/prison-parts-candidate.json"),rules());
    assertEquals(rules().parts.keySet(),candidate.models.keySet());
    assertEquals(2,candidate.models.get("faded_yellow_key_pass").sites.size());
    assertEquals(.15,candidate.models.get("key_pass_blueprint").sites.get(0).selectionOffset.y,0);
    candidate.requireComplete(rules());
    JsonObject missing=read("docs/implementation-kit/prison/data/prison-parts-candidate.json");
    missing.getAsJsonArray("parts").remove(0);
    try {new PrisonPartsContent(missing,rules()).requireComplete(rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Incomplete physical part coverage"));}
  }

  @Test public void physicalSitesMustBelongToThePartsActualSourceAreas() throws Exception {
    JsonObject data=fixture();data.getAsJsonArray("parts").get(0).getAsJsonObject().getAsJsonArray("sites")
        .get(0).getAsJsonObject().addProperty("region_id","yard");
    try {new PrisonPartsContent(data,rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("misplaced part site"));}
    data=fixture();JsonArray rows=data.getAsJsonArray("parts");rows.add(rows.get(0).deepCopy());
    try {new PrisonPartsContent(data,rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("Repeated physical part model"));}
  }

  @Test public void headTextureRequiresAHeadAndPartCoordinatesRemainFinite() throws Exception {
    JsonObject data=fixture();JsonObject first=data.getAsJsonArray("parts").get(0).getAsJsonObject();
    first.addProperty("texture","e30=");
    try {new PrisonPartsContent(data,rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("custom head"));}
    first.addProperty("material","SKULL_ITEM");first.addProperty("data",3);
    assertEquals("e30=",new PrisonPartsContent(data,rules()).models.get("green_key_pass").texture);
    JsonObject site=first.getAsJsonArray("sites").get(0).getAsJsonObject();
    JsonArray offset=new JsonArray();offset.add(0);offset.add(.15);offset.add(0);site.add("selection_offset",offset);
    assertEquals(.15,new PrisonPartsContent(data,rules()).models.get("green_key_pass").sites.get(0).selectionOffset.y,0);
    offset.set(1,new JsonPrimitive(Double.NaN));
    try {new PrisonPartsContent(data,rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("not finite"));}
    site.remove("selection_offset");
    first.getAsJsonArray("sites").get(0).getAsJsonObject().getAsJsonArray("origin").set(0,new JsonPrimitive(Double.NaN));
    try {new PrisonPartsContent(data,rules());fail();}
    catch(DefinitionException expected) {assertTrue(expected.getMessage().contains("not finite"));}
  }
}

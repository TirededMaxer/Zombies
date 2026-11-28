package io.github.tirededmaxer.zombies.definition;

import static org.junit.Assert.*;
import com.google.gson.*;
import java.util.*;
import org.junit.Test;

public class PrisonTeleporterContentTest {
  private ProfileSnapshot profile(){return new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader())).compile("profiles/prison_v1/profile-manifest.json");}
  @Test public void allSixPadsUseRetainedArchiveModelsAndExplicitTiming() {
    ProfileSnapshot p=profile();PrisonTeleporterContent c=p.prisonTeleporters;assertEquals(60,c.chargeTicks);assertEquals(6,c.pads.size());
    Set<UUID> ids=new HashSet<>();for(PrisonTeleporterContent.Pad pad:c.pads.values()) {
      assertEquals(9,pad.blocks.size());assertEquals(12,pad.models.size());
      assertTrue(p.archiveModels.models.keySet().containsAll(pad.models));ids.addAll(pad.models);
      assertEquals(HologramContent.Kind.TELEPORTER,p.holograms.entries.get(pad.id).kind);
    }assertEquals(72,ids.size());
  }
  @Test public void unknownTimingAndOverlappingModelOwnershipAreRejected() {
    JsonObject o=profile().document("prison-teleporters");o.add("charge_ticks",JsonNull.INSTANCE);
    assertThrows(DefinitionException.class,()->new PrisonTeleporterContent(o));
    JsonObject duplicate=profile().document("prison-teleporters");JsonArray pads=duplicate.getAsJsonArray("pads");
    pads.get(1).getAsJsonObject().add("model_uuids",pads.get(0).getAsJsonObject().get("model_uuids").deepCopy());
    assertThrows(DefinitionException.class,()->new PrisonTeleporterContent(duplicate));
  }
  @Test public void missingPadsAndUnboundedPassengerAreaCannotSilentlyLoad() {
    JsonObject o=profile().document("prison-teleporters");o.addProperty("passenger_half_width",2);
    assertThrows(DefinitionException.class,()->new PrisonTeleporterContent(o));
    JsonObject missing=profile().document("prison-teleporters");missing.getAsJsonArray("pads").remove(5);
    assertThrows(DefinitionException.class,()->new PrisonTeleporterContent(missing));
  }
}

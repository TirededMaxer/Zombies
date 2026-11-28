package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;

/** Explicit black-hole motion and area parameters; no inferred defaults from approximate prose. */
public final class PrisonBlackHoleContent {
  public final int lifetimeTicks;
  public final double speed,radius,pullRadius,pullHorizontal,pullVertical,blastRadius;
  public final boolean pullLos,blastLos;
  public PrisonBlackHoleContent(JsonObject o,String path) {
    lifetimeTicks=JsonFields.integer(o,"lifetime_ticks",path);
    speed=JsonFields.number(o,"speed_blocks_per_tick",path);radius=JsonFields.number(o,"collision_radius",path);
    pullRadius=JsonFields.number(o,"pull_radius",path);pullHorizontal=JsonFields.number(o,"pull_horizontal",path);
    pullVertical=JsonFields.number(o,"pull_vertical",path);blastRadius=JsonFields.number(o,"blast_radius",path);
    pullLos=flag(o,"pull_line_of_sight",path);blastLos=flag(o,"blast_line_of_sight",path);
    JsonFields.require(lifetimeTicks>0 && speed>0 && radius>=0 && pullRadius>0 && pullHorizontal>0
        && pullVertical>=0 && blastRadius>0,path,"Invalid black hole parameters");
  }
  private static boolean flag(JsonObject o,String name,String path) {
    JsonElement value=JsonFields.field(o,name,path);
    JsonFields.require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean(),path,"Expected boolean "+name);
    return value.getAsBoolean();
  }
}

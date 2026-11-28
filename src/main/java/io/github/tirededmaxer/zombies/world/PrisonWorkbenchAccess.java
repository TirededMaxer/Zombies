package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PrisonWorkbenchContent;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Checks the live table and native collision before a Prison crafting transaction. */
public final class PrisonWorkbenchAccess {
  private final PrisonWorkbenchContent content;
  private final CollisionWorld world;
  private final RegionGraph regions;
  public PrisonWorkbenchAccess(PrisonWorkbenchContent content,CollisionWorld world,RegionGraph regions) {
    this.content=Objects.requireNonNull(content);this.world=Objects.requireNonNull(world);
    this.regions=Objects.requireNonNull(regions);
  }

  public ReasonCode guard(Vec3 feet,String tableId) {
    PrisonWorkbenchContent.Table table=content.tables.get(tableId);
    if(table==null) return ReasonCode.INVALID_TARGET;
    if(!world.chunkLoaded(Math.floorDiv(table.position.x,16),Math.floorDiv(table.position.z,16))
        || world.readBlock(table.position).id!=58) return ReasonCode.INVALID_TARGET;
    if(!regions.isOpen(table.region))
      return ReasonCode.NOT_ACCESSIBLE;
    Vec3 eye=feet.add(new Vec3(0,1.62,0)),delta=table.position.center().subtract(eye);
    RayQuery.BlockHit hit=new RayQuery(world).firstBlock(eye,delta,content.interactionReach,p->false);
    if(hit==null) return ReasonCode.TOO_FAR;
    return hit.block.equals(table.position)?ReasonCode.OK:ReasonCode.NOT_ACCESSIBLE;
  }
}

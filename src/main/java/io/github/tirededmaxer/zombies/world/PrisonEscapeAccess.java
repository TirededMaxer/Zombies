package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PrisonEscapeContent;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Queued terminal access is rechecked against current room, blocks, eye reach and collision. */
public final class PrisonEscapeAccess {
  private final PrisonEscapeContent content;
  private final CollisionWorld world;
  private final RegionGraph regions;
  public PrisonEscapeAccess(PrisonEscapeContent content,CollisionWorld world,RegionGraph regions) {
    this.content=Objects.requireNonNull(content);this.world=Objects.requireNonNull(world);this.regions=Objects.requireNonNull(regions);
  }
  public boolean inRoom(Vec3 feet){return regions.isOpen(content.region) && content.region.equals(regions.regionBelow(feet,6));}
  public ReasonCode guard(Vec3 feet) {
    if(!inRoom(feet))return ReasonCode.NOT_ACCESSIBLE;
    for(LegacyBlockState state:content.terminal.values())if(!world.chunkLoaded(Math.floorDiv(state.position.x,16),Math.floorDiv(state.position.z,16))
        || !world.readBlock(state.position).equals(state))return ReasonCode.INVALID_TARGET;
    Vec3 eye=feet.add(new Vec3(0,1.62,0)),delta=content.selection.subtract(eye);double distance=Math.sqrt(delta.lengthSquared());
    if(distance>content.reach)return ReasonCode.TOO_FAR;
    RayQuery.BlockHit hit=new RayQuery(world).firstBlock(eye,delta,distance,content.terminal::containsKey);
    return hit!=null && hit.distance<distance-1e-7?ReasonCode.NOT_ACCESSIBLE:ReasonCode.OK;
  }
}

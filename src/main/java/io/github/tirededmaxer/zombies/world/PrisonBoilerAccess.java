package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PrisonBoilerContent;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Eye reach and native visibility for a wall button that has no movement collision box. */
public final class PrisonBoilerAccess {
  private final PrisonBoilerContent content;
  private final CollisionWorld world;
  private final RegionGraph regions;
  public PrisonBoilerAccess(PrisonBoilerContent content,CollisionWorld world,RegionGraph regions) {
    this.content=Objects.requireNonNull(content);this.world=Objects.requireNonNull(world);this.regions=Objects.requireNonNull(regions);
  }
  public ReasonCode guard(Vec3 feet) {
    BlockPos button=content.button;
    if(!world.chunkLoaded(Math.floorDiv(button.x,16),Math.floorDiv(button.z,16)))return ReasonCode.INVALID_TARGET;
    LegacyBlockState state=world.readBlock(button);
    if(state.id!=77 || (state.data&7)!=content.buttonData)return ReasonCode.INVALID_TARGET;
    if(!regions.isOpen(content.region))return ReasonCode.NOT_ACCESSIBLE;
    Vec3 eye=feet.add(new Vec3(0,1.62,0)),delta=content.selection.subtract(eye);
    double distance=Math.sqrt(delta.lengthSquared());
    if(distance>content.reach)return ReasonCode.TOO_FAR;
    RayQuery.BlockHit hit=new RayQuery(world).firstBlock(eye,delta,distance,b->b.equals(button));
    return hit!=null && hit.distance<distance-1e-7?ReasonCode.NOT_ACCESSIBLE:ReasonCode.OK;
  }
}

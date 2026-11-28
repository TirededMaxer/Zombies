package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.definition.PrisonTeleporterContent;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Physical pad membership and safe/open/visible source/destination queries. */
public final class PrisonTeleporterAccess {
  private final PrisonTeleporterContent content;
  private final CollisionWorld world;
  private final RegionGraph regions;
  public PrisonTeleporterAccess(PrisonTeleporterContent c,CollisionWorld w,RegionGraph r){content=c;world=w;regions=r;}
  public boolean usable(String id) {
    PrisonTeleporterContent.Pad p=content.pads.get(id);
    return p!=null && regions.isOpen(p.region) && p.region.equals(regions.regionAt(p.landing)) && StandingSpace.safe(world,p.landing,.6,1.8);
  }
  public Collection<String> destinations() {
    List<String> result=new ArrayList<>();for(String id:content.pads.keySet())if(usable(id))result.add(id);return result;
  }
  public boolean standingOn(Vec3 feet,String id) {
    PrisonTeleporterContent.Pad p=content.pads.get(id);
    return usable(id) && Math.abs(feet.y-p.landing.y)<=content.heightTolerance
        && Math.abs(feet.x-p.landing.x)<content.halfWidth && Math.abs(feet.z-p.landing.z)<content.halfWidth
        && StandingSpace.safe(world,feet,.6,1.8);
  }
  public ReasonCode guard(Vec3 feet,String id) {
    PrisonTeleporterContent.Pad p=content.pads.get(id);if(p==null)return ReasonCode.INVALID_TARGET;
    if(!usable(id) || !regions.isOpen(regions.regionAt(feet)))return ReasonCode.NOT_ACCESSIBLE;
    if(!StandingSpace.safe(world,feet,.6,1.8))return ReasonCode.NO_SAFE_POSITION;
    Vec3 eye=feet.add(new Vec3(0,1.62,0)),delta=p.selection.subtract(eye);double distance=Math.sqrt(delta.lengthSquared());
    if(distance>content.reach)return ReasonCode.TOO_FAR;
    RayQuery.BlockHit hit=new RayQuery(world).firstBlock(eye,delta,distance,b->b.equals(BlockPos.floor(p.selection)));
    return hit!=null && hit.distance<distance-1e-7?ReasonCode.NOT_ACCESSIBLE:ReasonCode.OK;
  }
}

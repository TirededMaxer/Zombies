package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SpatialDefinition;
import java.util.*;

/** Real landing targets beyond an opened door, including measured one-way drops. */
public final class DoorNavigation {
  private DoorNavigation() {}

  public static Vec3 target(SpatialDefinition.Door door,String across,SafePositionQuery safe,
      double width,double height) {
    Vec3 configured=door.navigationTargets.get(across);
    Set<String> allowed=Collections.singleton(across);
    if(configured!=null)
      return safe.safe(configured,width,height,allowed,Collections.emptyList(),0)?configured:null;
    double minY=door.closed.stream().mapToInt(b->b.position.y).min().getAsInt();
    Vec3 center=new Vec3(door.anchor.x,minY,door.anchor.z);
    boolean axisX=door.normalAxis==0;Vec3 crossing=null;
    for(int sign:new int[]{-1,1}) {
      Vec3 preferred=center.add(new Vec3(axisX?sign*2.5:0,0,axisX?0:sign*2.5));
      Optional<Vec3> found=safe.find(preferred,width,height,allowed,Collections.emptyList(),0);
      if(!found.isPresent())continue;
      Vec3 at=found.get();double depth=axisX?at.x-center.x:at.z-center.z;
      if(Math.abs(depth)<1.5)continue;
      if(crossing==null||at.distanceSquared(center)<crossing.distanceSquared(center))crossing=at;
    }
    return crossing;
  }
}

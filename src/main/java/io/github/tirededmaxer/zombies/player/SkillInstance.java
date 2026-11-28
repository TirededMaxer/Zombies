package io.github.tirededmaxer.zombies.player;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.SkillDefinition;
import java.util.*;

/** Owned skill identity and simulation cooldown; displayed item counts are never authority. */
public final class SkillInstance {
  public final UUID id;
  public final SkillDefinition definition;
  private long readyAt;

  public SkillInstance(UUID id,SkillDefinition definition){
    this.id=Objects.requireNonNull(id);this.definition=Objects.requireNonNull(definition);
  }

  public long remaining(long tick){return Math.max(0,readyAt-tick);}
  /** Preserve an owner's continuing deployed-turret cooldown across item replacement. */
  public void retainCooldown(long due){Checks.require(due>=0,"Invalid retained cooldown");readyAt=Math.max(readyAt,due);}

  public ReasonCode use(long tick){
    Checks.require(tick>=0,"Invalid skill tick");
    if(remaining(tick)>0)return ReasonCode.COOLDOWN;
    readyAt=Math.addExact(tick,definition.cooldownTicks);
    return ReasonCode.OK;
  }

  public static final class Snapshot {
    private final SkillInstance owner;
    private final long readyAt;
    private Snapshot(SkillInstance skill){owner=skill;readyAt=skill.readyAt;}
  }
  public Snapshot snapshot(){return new Snapshot(this);}
  public void undo(Snapshot before){
    Checks.require(before!=null && before.owner==this,"Foreign skill snapshot");
    readyAt=before.readyAt;
  }
}

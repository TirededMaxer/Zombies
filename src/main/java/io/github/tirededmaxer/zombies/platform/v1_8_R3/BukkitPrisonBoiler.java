package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.match.ArenaCombatServices;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.Function;
import org.bukkit.Bukkit;

/** Native match owner for the explicit switch, dynamic water and nine Blaze encounters. */
public final class BukkitPrisonBoiler implements PrisonBoiler.Port,AutoCloseable {
  private final PrisonBoilerContent content;
  private final PrisonBoilerAccess access;
  private final PrisonFlood flood;
  private final ArenaCombatServices combat;
  private final ProfileSnapshot profile;
  private final Function<PlayerSession,ReasonCode> sessionGuard;
  private final PrisonBoiler boiler;
  private final PrisonElectrocution electricity;
  private final BukkitCollisionWorld collision;
  private boolean started,closed;
  public BukkitPrisonBoiler(UUID match,ProfileSnapshot profile,LifeStateMachine life,TransactionService ledger,
      BukkitCollisionWorld collision,RegionGraph regions,ArenaCombatServices combat,
      Function<PlayerSession,ReasonCode> sessionGuard) {
    primary();this.profile=Objects.requireNonNull(profile);content=Objects.requireNonNull(profile.prisonBoiler);
    this.combat=Objects.requireNonNull(combat);this.sessionGuard=Objects.requireNonNull(sessionGuard);this.collision=collision;
    access=new PrisonBoilerAccess(content,collision,regions);flood=new PrisonFlood(collision,content.floodCells);
    Checks.require(content.region.equals(regions.regionAt(content.stand))
        && StandingSpace.safe(collision,content.stand,.6,1.8),"Unsafe boiler approach");
    LegacyBlockState button=collision.readBlock(content.button);
    Checks.require(button.id==77 && (button.data&7)==content.buttonData,"Missing native boiler button");
    for(Vec3 at:content.blazeSites)
      Checks.require(content.region.equals(regions.regionAt(at)) && StandingSpace.safe(collision,at,.6,1.8),"Unsafe boiler Blaze site");
    for(BlockPos at:content.floodCells)
      Checks.require("the_deep".equals(regions.regionAt(at.center())),"Flood cell outside The Deep");
    boiler=new PrisonBoiler(match,profile,life,ledger,this,content.drainTicks,content.blazeSites);
    electricity=content.electricalDamage==0?null:new PrisonElectrocution(life,this::wet,
        content.electricalDamage,content.electricalGrace,content.electricalPeriod,content.electricalWarningPeriod);
  }
  private static void primary() {Checks.require(Bukkit.isPrimaryThread(),"Prison boiler off server thread");}
  public PrisonBoiler progress() {primary();return boiler;}
  public PrisonElectrocution electricity(){primary();return electricity;}
  public void tickHazard(long tick){primary();if(!closed&&electricity!=null)electricity.tick(tick);}
  private boolean wet(PlayerSession player) {
    if(!started||closed||!flood.flooded())return false;
    Vec3 feet=player.feet();Bounds body=new Bounds(feet.add(new Vec3(-.3,0,-.3)),feet.add(new Vec3(.3,1.8,.3)));
    for(BlockPos cell:content.floodCells)if(body.overlaps(new Bounds(new Vec3(cell.x,cell.y,cell.z),new Vec3(cell.x+1,cell.y+1,cell.z+1)))
        && collision.readBlock(cell).id==9)return true;
    return false;
  }
  public boolean target(BlockPos at) {primary();return !closed && content.button.equals(at);}
  public void start() {primary();Checks.require(!closed,"Closed Prison boiler");if(started)return;flood.install();started=true;}
  public ReasonCode guard(PlayerSession actor) {
    primary();if(!started || closed)return ReasonCode.WRONG_STATE;
    ReasonCode session=sessionGuard.apply(actor);return session==ReasonCode.OK?access.guard(actor.feet()):session;
  }
  public boolean spawnCapacityAvailable() {primary();return !closed && combat.mobs().childAlive()<profile.mobContent.childCap;}
  public Long spawn(String key,Vec3 at,long tick) throws Exception {
    primary();Checks.require(started && !closed,"Inactive boiler spawn");return combat.mobs().spawnEncounter(key,"Blaze",at,tick);
  }
  public void drain() {primary();flood.drain();}
  public void close() {
    primary();if(closed)return;boiler.terminate();if(electricity!=null)electricity.terminate();
    if(flood.flooded())flood.drain();closed=true;
  }
}

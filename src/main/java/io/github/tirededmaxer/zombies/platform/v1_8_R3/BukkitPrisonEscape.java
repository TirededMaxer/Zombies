package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.match.ArenaCombatServices;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.*;
import org.bukkit.Bukkit;

/** Match-owned doorway, source window encounters and the live power/terminal projection. */
public final class BukkitPrisonEscape implements PrisonEscape.Port,AutoCloseable {
  private final ProfileSnapshot profile;
  private final PrisonEscapeContent content;
  private final PrisonEscapeAccess access;
  private final PrisonEscapeSeal seal;
  private final ArenaCombatServices combat;
  private final Function<PlayerSession,ReasonCode> sessionGuard;
  private final BooleanSupplier power;
  private final PrisonEscape progress;
  private boolean closed;
  public BukkitPrisonEscape(UUID match,ProfileSnapshot profile,LifeStateMachine life,TransactionService ledger,
      BukkitCollisionWorld collision,RegionGraph regions,ArenaCombatServices combat,
      Function<PlayerSession,ReasonCode> sessionGuard,BooleanSupplier power,long seed) {
    primary();this.profile=Objects.requireNonNull(profile);content=Objects.requireNonNull(profile.prisonEscape);
    this.combat=Objects.requireNonNull(combat);this.sessionGuard=Objects.requireNonNull(sessionGuard);this.power=Objects.requireNonNull(power);
    access=new PrisonEscapeAccess(content,collision,regions);seal=new PrisonEscapeSeal(collision,content.sealCells);
    for(Vec3 site:Arrays.asList(content.stand,content.wardenSite))Checks.require(content.region.equals(regions.regionAt(site))
        && StandingSpace.safe(collision,site,.6,1.8),"Unsafe escape approach/Warden site");
    for(LegacyBlockState block:content.terminal.values())Checks.require(collision.readBlock(block.position).equals(block),"Missing helicopter terminal");
    progress=new PrisonEscape(match,profile,content,life,ledger,this,new DeterministicRandom(seed^0x455343415045L));
  }
  private static void primary(){Checks.require(Bukkit.isPrimaryThread(),"Prison escape off server thread");}
  public PrisonEscape progress(){primary();return progress;}
  public boolean target(BlockPos p){primary();return !closed && content.terminal.containsKey(p);}
  public ReasonCode guard(PlayerSession actor) {
    primary();if(closed)return ReasonCode.WRONG_STATE;ReasonCode reason=sessionGuard.apply(actor);return reason==ReasonCode.OK?access.guard(actor.feet()):reason;
  }
  public boolean powered(){primary();return !closed && power.getAsBoolean();}
  public boolean inRoom(PlayerSession player){primary();return access.inRoom(player.feet());}
  public void seal(){primary();Checks.require(!closed,"Closed escape");seal.seal();}
  public void unseal(){primary();seal.unseal();}
  public boolean spawnCapacityAvailable(){primary();return !closed && combat.mobs().childAlive()<profile.mobContent.childCap;}
  public Long spawn(String key,String family,String window,String visual,Vec3 site,long tick) throws Exception {
    primary();Checks.require(!closed,"Closed escape spawn");return window==null?combat.mobs().spawnEncounter(key,family,site,tick)
        :combat.mobs().spawnWindowEncounter(key,family,window,visual,tick);
  }
  public void close(){primary();if(closed)return;progress.terminate();seal.unseal();closed=true;}
}

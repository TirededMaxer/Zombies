package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.*;
import org.bukkit.Bukkit;

/** Owned pad/model identity, source geometry and native group transport. */
public final class BukkitPrisonTeleporters implements PrisonTeleporters.Port,AutoCloseable {
  private final PrisonTeleporterContent content;
  private final PrisonTeleporterAccess access;
  private final BukkitArenaPlayers players;
  private final BooleanSupplier power;
  private final Function<PlayerSession,ReasonCode> sessionGuard;
  private final Map<Integer,String> entities=new HashMap<>();
  private final PrisonTeleporters progress;
  private BiConsumer<String,Long> charged=(pad,tick)->{};
  private boolean closed;
  public BukkitPrisonTeleporters(UUID match,ProfileSnapshot profile,LifeStateMachine life,TransactionService ledger,
      BukkitWorldLifecycle.Instance instance,RegionGraph regions,BukkitArenaPlayers players,
      Function<PlayerSession,ReasonCode> sessionGuard,BooleanSupplier power,long seed) {
    primary();content=Objects.requireNonNull(profile.prisonTeleporters);this.players=players;this.power=power;this.sessionGuard=sessionGuard;
    access=new PrisonTeleporterAccess(content,instance.collision(),regions);
    Map<UUID,String> expected=new HashMap<>();for(PrisonTeleporterContent.Pad pad:content.pads.values()) {
      Checks.require(pad.region.equals(regions.regionAt(pad.landing))
          && StandingSpace.safe(instance.collision(),pad.landing,.6,1.8),"Unsafe teleporter landing: "+pad.id);
      for(UUID model:pad.models)expected.put(model,pad.id);
    }
    for(org.bukkit.entity.Entity e:instance.world().getEntities()) {
      String pad=expected.remove(e.getUniqueId());if(pad!=null)entities.put(e.getEntityId(),pad);
    }
    Checks.require(expected.isEmpty(),"Missing retained teleporter models");
    progress=new PrisonTeleporters(match,life,ledger,this,new Random(seed^0x54454c45504f5254L),content.chargeTicks);
  }
  private static void primary(){Checks.require(Bukkit.isPrimaryThread(),"Prison teleporters off server thread");}
  public PrisonTeleporters progress(){primary();return progress;}
  public void onCharged(BiConsumer<String,Long> callback){primary();charged=Objects.requireNonNull(callback);}
  public void charged(String source,long tick){primary();charged.accept(source,tick);}
  public String target(BlockPos at) {
    primary();if(closed)return null;
    for(PrisonTeleporterContent.Pad pad:content.pads.values())
      // Vanilla clicks hit the center pressure plate above the nine foundation blocks.
      if(pad.blocks.contains(at) || at.equals(BlockPos.floor(pad.landing)))return pad.id;
    return null;
  }
  public String target(int entity){primary();return closed?null:entities.get(entity);}
  public boolean powered(){primary();return !closed && power.getAsBoolean();}
  public ReasonCode guard(PlayerSession actor,String source){primary();if(closed)return ReasonCode.WRONG_STATE;ReasonCode r=sessionGuard.apply(actor);return r==ReasonCode.OK?access.guard(actor.feet(),source):r;}
  public boolean standingOn(PlayerSession actor,String source){primary();return !closed && access.standingOn(actor.feet(),source);}
  public Collection<String> destinations(String source){primary();return closed?Collections.emptyList():access.destinations();}
  public void transport(String source,String destination,List<PlayerSession> group){primary();Checks.require(!closed && access.usable(destination),"Unsafe destination");players.transportGroup(group,content.pads.get(destination).landing);}
  public void close(){primary();if(closed)return;progress.terminate();entities.clear();closed=true;}
}

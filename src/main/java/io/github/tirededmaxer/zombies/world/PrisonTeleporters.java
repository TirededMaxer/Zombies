package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** Prison group transport. Pad geometry and measured charge timing belong to its native adapter. */
public final class PrisonTeleporters {
  public interface Port {
    boolean powered();
    /** Distance, actual interaction pad and open-region checks. */
    ReasonCode guard(PlayerSession actor, String source);
    boolean standingOn(PlayerSession player, String pad);
    /** Only usable destinations with safe landings; source is removed by this service. */
    Collection<String> destinations(String source);
    /** Move the whole group atomically, or restore all positions and throw. */
    void transport(String source, String destination, List<PlayerSession> passengers);
    default void charged(String source,long tick) {}
  }

  private static final class Charge {
    final String source;
    final long due;
    Charge(String source, long due) {this.source=source;this.due=due;}
  }

  private final Thread owner=Thread.currentThread();
  private final UUID match;
  private final LifeStateMachine life;
  private final TransactionService transactions;
  private final Port port;
  private final Random random;
  private final int chargeTicks;
  private final Map<String,Charge> charges=new LinkedHashMap<>();
  private long lastTick=-1;
  private boolean closed;

  /** No default delay: sources say "a few seconds"; native integration must supply explicitly adopted or measured ticks. */
  public PrisonTeleporters(UUID match, LifeStateMachine life, TransactionService transactions,
      Port port, Random random, int chargeTicks) {
    this.match=Objects.requireNonNull(match);this.life=Objects.requireNonNull(life);
    this.transactions=Objects.requireNonNull(transactions);this.port=Objects.requireNonNull(port);
    this.random=Objects.requireNonNull(random);
    Checks.require(chargeTicks>0,"Invalid teleporter charge duration");
    this.chargeTicks=chargeTicks;
  }

  private void primary() {
    Checks.require(Thread.currentThread()==owner,"Prison teleporters off owner thread");
  }

  public int chargingPads() {primary();return charges.size();}

  private boolean eligible(PlayerSession player) {
    return player.connected() && !player.permanentlyLeft()
        && player.life()==PlayerSession.LifeState.ALIVE;
  }

  private List<String> destinations(String source) {
    TreeSet<String> result=new TreeSet<>(port.destinations(source));
    result.remove(source);
    return new ArrayList<>(result);
  }

  public TransactionService.Receipt activate(UUID input,PlayerSession actor,String source,
      long tick,boolean allowed) {
    primary();Objects.requireNonNull(source);
    Checks.require(tick>=0 && tick>=lastTick,"Stale teleporter activation tick");
    return transactions.execute(input,match+"/teleporter/"+actor.id+"/"+source,
        actor.wallet,250,new TransactionService.Mutation() {
      boolean added;
      public ReasonCode validate() {
        if(closed || !allowed)return ReasonCode.WRONG_STATE;
        if(!life.players().contains(actor))return ReasonCode.STALE_SESSION;
        if(!eligible(actor))return ReasonCode.NOT_ALIVE;
        if(!port.powered())return ReasonCode.POWER_OFF;
        if(charges.containsKey(source))return ReasonCode.OCCUPIED;
        ReasonCode guard=port.guard(actor,source);
        if(guard!=ReasonCode.OK)return guard;
        return destinations(source).isEmpty()?ReasonCode.NO_SAFE_POSITION:ReasonCode.OK;
      }
      public void commit() {
        charges.put(source,new Charge(source,Math.addExact(tick,chargeTicks)));added=true;
      }
      public void rollback() {if(added)charges.remove(source);}
    });
  }

  public void tick(long tick) {
    primary();Checks.require(tick>=0 && tick>=lastTick,"Teleporter time moved backwards");
    if(closed || tick==lastTick)return;
    lastTick=tick;
    // Capture all passenger groups before moving any of them. A simultaneous
    // arrival must not become a passenger on another pad in this same tick.
    Map<Charge,List<PlayerSession>> departures=new LinkedHashMap<>();
    Set<UUID> assigned=new HashSet<>();
    for(Charge charge:new ArrayList<>(charges.values())) {
      if(tick<charge.due)continue;
      List<PlayerSession> passengers=new ArrayList<>();
      for(PlayerSession player:life.players())
        if(eligible(player) && !assigned.contains(player.id)
            && port.standingOn(player,charge.source)) {
          passengers.add(player);assigned.add(player.id);
        }
      departures.put(charge,passengers);
    }
    for(Map.Entry<Charge,List<PlayerSession>> entry:departures.entrySet()) {
      Charge charge=entry.getKey();
      charges.remove(charge.source);
      if(!port.powered())continue;
      List<String> targets=destinations(charge.source);
      if(targets.isEmpty())continue;
      String destination=targets.get(random.nextInt(targets.size()));
      if(!entry.getValue().isEmpty())port.transport(charge.source,destination,
          Collections.unmodifiableList(entry.getValue()));
      port.charged(charge.source,tick);
    }
  }

  public void terminate() {primary();closed=true;charges.clear();}
}

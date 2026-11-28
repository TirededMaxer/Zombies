package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import com.google.gson.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** One match's free, once-only boiler activation, nine encounter reservations and delayed drain. */
public final class PrisonBoiler {
  public enum State { COLD, DRAINING, DRAINED }
  public interface Port {
    /** Actual source switch, current pose/connection, distance and open-region guard. */
    ReasonCode guard(PlayerSession actor);
    boolean spawnCapacityAvailable();
    /** Stable key must identify one actual Blaze encounter, including placement retries. */
    Long spawn(String key,Vec3 preferred,long tick) throws Exception;
    /** Atomically remove only the configured dynamic flood, restoring it on failure. */
    void drain();
  }
  public static final class Event {
    public final UUID receipt,actor;
    public final State state;
    public final long tick;
    Event(UUID receipt,UUID actor,State state,long tick) {this.receipt=receipt;this.actor=actor;this.state=state;this.tick=tick;}
  }
  private final Thread owner=Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final LifeStateMachine life;
  private final TransactionService ledger;
  private final Port port;
  private final int drainTicks;
  private final List<Vec3> sites;
  private final Deque<Integer> pending=new ArrayDeque<>();
  private final List<Event> events=new ArrayList<>();
  private State state=State.COLD;
  private UUID activation,actor;
  private long due,last=-1,placementSince=-1;
  private boolean closed;
  public PrisonBoiler(UUID match,ProfileSnapshot profile,LifeStateMachine life,TransactionService ledger,
      Port port,int drainTicks,List<Vec3> sites) {
    Checks.require(profile.id.equals("prison_v1") && profile.mobs.containsKey("Blaze"),"Boiler requires Prison Blaze definitions");
    Checks.require(drainTicks>0 && sites.size()==9 && !sites.contains(null),"Boiler requires explicit drain timing and nine sites");
    this.match=Objects.requireNonNull(match);this.profile=profile;this.life=Objects.requireNonNull(life);this.ledger=Objects.requireNonNull(ledger);
    this.port=Objects.requireNonNull(port);this.drainTicks=drainTicks;this.sites=Collections.unmodifiableList(new ArrayList<>(sites));
  }
  private void primary() {Checks.require(Thread.currentThread()==owner,"Boiler off owner thread");}
  public UUID matchId() {primary();return match;}
  public boolean boundTo(UUID match,ProfileSnapshot profile,LifeStateMachine life) {
    primary();return this.match.equals(match) && this.profile==profile && this.life==life;
  }
  public static JsonArray feedbackEntries() {
    JsonArray entries=new JsonArray();
    String[][] texts={{"prison.power.electrified","&cThis water is electrified! You can't activate the power! How did you even get over here?!?"},
      {"prison.boiler.started","&cIt's beginning to get hot in here..."},
      {"prison.boiler.drained","&aThe Boiler has been activated and drained all the water in The Deep!"}};
    for(String[] text:texts) {
      JsonObject row=new JsonObject();row.addProperty("key",text[0]);
      row.addProperty("en_us",text[1]);
      row.addProperty("zh_cn",text[0].equals("prison.power.electrified")
          ? "&c深渊中的水仍然带电！请先去锅炉房启动排水，再开启电源。"
          : text[0].equals("prison.boiler.started")
              ? "&e锅炉已启动！烈焰人出现，15秒后深渊中的水将排干。"
              : "&a锅炉已排干深渊中的水，现在可以开启电源！");entries.add(row);
    }
    return entries;
  }
  public State state() {primary();return state;}
  public boolean powerAvailable() {primary();return !closed && state==State.DRAINED;}
  public int pending() {primary();return pending.size();}
  public TransactionService.Receipt activate(UUID receipt,PlayerSession player,long tick,boolean allowed) {
    primary();Checks.require(tick>=0 && tick>=last,"Stale boiler activation");
    return ledger.execute(receipt,match+"/boiler/"+player.id,player.wallet,0,new TransactionService.Mutation() {
      int before;
      boolean started;
      public ReasonCode validate() {
        if(closed || !allowed)return ReasonCode.WRONG_STATE;
        if(!life.players().contains(player))return ReasonCode.STALE_SESSION;
        if(!player.connected() || player.permanentlyLeft() || player.life()!=PlayerSession.LifeState.ALIVE)return ReasonCode.NOT_ALIVE;
        if(state!=State.COLD)return ReasonCode.ALREADY_OWNED;
        return port.guard(player);
      }
      public void commit() {
        long end=Math.addExact(tick,drainTicks);before=events.size();started=true;
        activation=receipt;actor=player.id;due=end;state=State.DRAINING;
        for(int i=0;i<9;i++)pending.add(i);
        events.add(new Event(receipt,player.id,State.DRAINING,tick));
      }
      public void rollback() {
        if(!started)return;pending.clear();state=State.COLD;activation=null;actor=null;due=0;
        while(events.size()>before)events.remove(events.size()-1);
      }
    });
  }
  /** Called by the arena simulation clock, including intermission; paused ticks do no work. */
  public void tick(long tick,boolean running) {
    primary();Checks.require(tick>=0 && tick>=last,"Boiler clock moved backwards");
    if(closed || !running || tick==last)return;last=tick;
    if(state==State.COLD)return;
    while(!pending.isEmpty()) {
      if(!port.spawnCapacityAvailable()) {placementSince=-1;break;}
      if(placementSince<0)placementSince=tick;
      int index=pending.peek();
      try {
        if(port.spawn("prison/boiler/"+activation+"/"+index,sites.get(index),tick)!=null) {
          pending.remove();placementSince=-1;continue;
        }
      }catch(Exception failure) {throw new IllegalStateException("Boiler Blaze spawn failed: "+index,failure);}
      if(tick-placementSince>=600)throw new IllegalStateException("Boiler Blaze has no safe placement: "+index);
      break;
    }
    if(state==State.DRAINING && tick>=due) {
      port.drain(); // A failed atomic drain retains DRAINING and can never permit premature power.
      state=State.DRAINED;events.add(new Event(activation,actor,State.DRAINED,tick));
    }
  }
  public List<Event> drainEvents() {primary();List<Event> copy=new ArrayList<>(events);events.clear();return Collections.unmodifiableList(copy);}
  public void terminate() {primary();closed=true;pending.clear();events.clear();}
}

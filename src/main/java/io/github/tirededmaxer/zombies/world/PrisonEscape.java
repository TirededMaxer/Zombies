package io.github.tirededmaxer.zombies.world;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** One timed escape, with durable window encounter reservations and a timer-based win condition. */
public final class PrisonEscape {
  public enum State { READY, HOLDING, COMPLETE }
  public interface Port {
    ReasonCode guard(PlayerSession actor);
    boolean powered();
    boolean inRoom(PlayerSession player);
    /** Must be atomic, or restore the exact former blocks in unseal after a partial failure. */
    void seal();
    void unseal();
    boolean spawnCapacityAvailable();
    Long spawn(String key,String family,String window,String visual,Vec3 site,long tick) throws Exception;
  }
  public static final class Event {
    public final UUID receipt;
    public final int seconds;
    public final long tick;
    Event(UUID receipt,int seconds,long tick){this.receipt=receipt;this.seconds=seconds;this.tick=tick;}
  }
  public static JsonArray feedbackEntries() {
    JsonArray rows=new JsonArray();
    for(String form:Arrays.asList("seconds","second")) {
      JsonObject row=new JsonObject();row.addProperty("key","prison.escape."+form);
      row.addProperty("en_us","&aThe Helicopter is on its way! Hold out for %seconds% more "+form+"!");
      row.addProperty("zh_cn","&a直升机正在赶来！再坚守%seconds%秒！");rows.add(row);
    }return rows;
  }
  private static final class Pending {
    final String key,family,window;final Vec3 site;long since=-1;
    Pending(String key,String family,String window,Vec3 site){this.key=key;this.family=family;this.window=window;this.site=site;}
  }
  private final Thread owner=Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final PrisonEscapeContent content;
  private final LifeStateMachine life;
  private final TransactionService ledger;
  private final Port port;
  private final DeterministicRandom random;
  private final Deque<Pending> pending=new ArrayDeque<>();
  private final List<Event> events=new ArrayList<>();
  private State state=State.READY;
  private UUID activation;
  private long start,last=-1;
  private int waves,lastAnnouncement;
  private boolean warden,closed;
  public PrisonEscape(UUID match,ProfileSnapshot profile,PrisonEscapeContent content,LifeStateMachine life,
      TransactionService ledger,Port port,DeterministicRandom random) {
    Checks.require(profile.id.equals("prison_v1") && profile.mobs.containsKey("Warden"),"Escape requires Prison and Warden");
    for(List<String> group:content.groups)Checks.require(profile.mobs.keySet().containsAll(group),"Unknown escape enemy family");
    Checks.require(profile.spatial.windows.keySet().containsAll(content.windows),"Unknown escape window");
    for(String window:content.windows)Checks.require(profile.spatial.windows.get(window).region.equals(content.region),"Escape window outside room");
    for(Map.Entry<String,String> visual:content.visuals.entrySet())Checks.require(profile.mobContent.visuals.containsKey(visual.getValue())
        && profile.mobContent.visuals.get(visual.getValue()).mob.equals(visual.getKey()),"Wrong escape appearance family");
    Checks.require(profile.spatial.regions.containsKey(content.region) && profile.spatial.gameplayBounds.contains(content.wardenSite),"Invalid escape room/Warden site");
    this.match=Objects.requireNonNull(match);this.profile=profile;this.content=content;this.life=Objects.requireNonNull(life);
    this.ledger=Objects.requireNonNull(ledger);this.port=Objects.requireNonNull(port);this.random=Objects.requireNonNull(random);
  }
  private void primary(){Checks.require(Thread.currentThread()==owner,"Escape off owner thread");}
  public boolean boundTo(UUID match,ProfileSnapshot profile,LifeStateMachine life){primary();return this.match.equals(match)&&this.profile==profile&&this.life==life;}
  public State state(){primary();return state;}
  public boolean started(){primary();return !closed && state!=State.READY;}
  public boolean complete(){primary();return !closed && state==State.COMPLETE;}
  public int pending(){primary();return pending.size();}
  public int waves(){primary();return waves;}
  public long remainingTicks(long tick){primary();return state==State.READY?content.durationTicks:Math.max(0,content.durationTicks-Math.max(0,tick-start));}
  public TransactionService.Receipt activate(UUID receipt,PlayerSession actor,String difficulty,long tick,boolean allowed) {
    primary();Checks.require(tick>=0 && tick>=last,"Stale escape activation");
    Integer price=content.prices.get(difficulty);Checks.require(price!=null,"Unknown escape difficulty");
    return ledger.execute(receipt,match+"/escape/"+actor.id+"/"+difficulty,actor.wallet,price,new TransactionService.Mutation() {
      boolean sealing;
      int before;
      public ReasonCode validate() {
        if(closed || !allowed)return ReasonCode.WRONG_STATE;
        if(!life.players().contains(actor))return ReasonCode.STALE_SESSION;
        if(!actor.connected() || actor.permanentlyLeft() || actor.life()!=PlayerSession.LifeState.ALIVE)return ReasonCode.NOT_ALIVE;
        if(state!=State.READY)return ReasonCode.ALREADY_OWNED;
        ReasonCode guard=port.guard(actor);if(guard!=ReasonCode.OK)return guard;
        if(!port.powered())return ReasonCode.POWER_OFF;
        for(PlayerSession p:life.players())if(p.connected() && !p.permanentlyLeft() && p.life()!=PlayerSession.LifeState.DEAD && !port.inRoom(p))return ReasonCode.NOT_ACCESSIBLE;
        return ReasonCode.OK;
      }
      public void commit(){Math.addExact(tick,content.durationTicks);before=events.size();sealing=true;port.seal();activation=receipt;start=tick;state=State.HOLDING;
        lastAnnouncement=(int)((content.durationTicks+19L)/20);events.add(new Event(receipt,lastAnnouncement,tick));}
      public void rollback(){if(sealing)port.unseal();activation=null;start=0;state=State.READY;lastAnnouncement=0;while(events.size()>before)events.remove(events.size()-1);}
    });
  }
  public void tick(long tick,boolean running) {
    primary();Checks.require(tick>=0 && tick>=last,"Escape clock moved backwards");if(closed || !running || tick==last)return;last=tick;
    if(state!=State.HOLDING)return;
    long elapsed=tick-start;
    if(elapsed>=content.durationTicks){state=State.COMPLETE;pending.clear();return;}
    int seconds=(int)((remainingTicks(tick)+19)/20);
    if(seconds<=10 && seconds!=lastAnnouncement){lastAnnouncement=seconds;events.add(new Event(activation,seconds,tick));}
    while(waves<content.waveCount && elapsed>=(long)waves*content.waveInterval) {
      int wave=waves++;
      for(String window:content.windows) {
        List<String> group=content.groups.get(random.nextInt(content.groups.size()));
        for(int i=0;i<group.size();i++)pending.add(new Pending("prison/escape/"+activation+"/"+wave+"/"+window+"/"+i,group.get(i),window,null));
      }
    }
    if(!warden && elapsed>=content.wardenTick) {warden=true;pending.add(new Pending("prison/escape/"+activation+"/warden","Warden",null,content.wardenSite));}
    while(!pending.isEmpty()) {
      if(!port.spawnCapacityAvailable()){pending.peek().since=-1;return;}
      Pending p=pending.peek();if(p.since<0)p.since=tick;
      try {if(port.spawn(p.key,p.family,p.window,content.visuals.get(p.family),p.site,tick)!=null){pending.remove();continue;}}
      catch(Exception failure){throw new IllegalStateException("Escape encounter spawn failed: "+p.key,failure);}
      if(tick-p.since>=600)throw new IllegalStateException("Escape encounter has no safe placement: "+p.key);
      return;
    }
  }
  public List<Event> drainEvents(){primary();List<Event> copy=new ArrayList<>(events);events.clear();return Collections.unmodifiableList(copy);}
  public void terminate(){primary();closed=true;pending.clear();events.clear();}
}

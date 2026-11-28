package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import java.util.function.Predicate;

/** Continuous owned flood exposure; explicitly adopted damage/timing, ordinary life hurt rules. */
public final class PrisonElectrocution {
  public static final class Event {
    public final UUID player;public final long sequence,generation;public final boolean downed;
    Event(PlayerSession p,long sequence,boolean downed){player=p.id;generation=p.deathGeneration();this.sequence=sequence;this.downed=downed;}
  }
  private static final class Exposure {
    final long generation,revive;long damageAt,warningAt;
    Exposure(PlayerSession p,long now,int grace){generation=p.deathGeneration();revive=p.invulnerableUntil();damageAt=now+grace;warningAt=now;}
    boolean current(PlayerSession p){return generation==p.deathGeneration()&&revive==p.invulnerableUntil();}
  }
  private final Thread owner=Thread.currentThread();
  private final LifeStateMachine life;
  private final Predicate<PlayerSession> wet;
  private final double damage;
  private final int grace,period,warningPeriod;
  private final Map<UUID,Exposure> exposures=new HashMap<>();
  private final List<Event> events=new ArrayList<>();
  private long lastTick=-1,sequence;private boolean closed;
  public PrisonElectrocution(LifeStateMachine life,Predicate<PlayerSession> wet,double damage,int grace,int period,int warningPeriod) {
    this.life=Objects.requireNonNull(life);this.wet=Objects.requireNonNull(wet);this.damage=Checks.finite(damage,"electrical damage");
    Checks.require(damage>0&&grace>=0&&period>0&&warningPeriod>0,"Invalid adopted electrocution rules");
    this.grace=grace;this.period=period;this.warningPeriod=warningPeriod;
  }
  private void primary(){Checks.require(Thread.currentThread()==owner,"Electrocution off owner thread");}
  public void tick(long now) {
    primary();Checks.require(now>=0&&now>=lastTick,"Electrical time moved backwards");if(closed||now==lastTick)return;lastTick=now;
    Set<UUID> active=new HashSet<>();
    for(PlayerSession p:life.players()) {
      if(!p.connected()||p.permanentlyLeft()||p.life()!=PlayerSession.LifeState.ALIVE||!wet.test(p))continue;
      active.add(p.id);Exposure exposure=exposures.get(p.id);
      if(exposure==null||!exposure.current(p)){exposure=new Exposure(p,now,grace);exposures.put(p.id,exposure);}
      if(now>=exposure.warningAt){events.add(new Event(p,++sequence,false));exposure.warningAt=now+warningPeriod;}
      if(now>=exposure.damageAt){
        double dealt=life.damage(p.id,damage,0,now);exposure.damageAt=now+period;
        if(dealt>0&&p.life()==PlayerSession.LifeState.DOWNED)events.add(new Event(p,++sequence,true));
      }
    }
    exposures.keySet().retainAll(active);
  }
  public List<Event> drainEvents(){primary();List<Event> copy=new ArrayList<>(events);events.clear();return Collections.unmodifiableList(copy);}
  public void terminate(){primary();closed=true;exposures.clear();events.clear();}
}

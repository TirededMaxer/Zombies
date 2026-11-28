package io.github.tirededmaxer.zombies.weapon;

import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PrisonTurretContent;
import io.github.tirededmaxer.zombies.economy.TransactionService;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;

/** One match's turret lifetime, target selection and rational-rate firing schedule. */
public final class PrisonTurrets {
  public interface Port {
    /** Actual owned skill, input identity, selected slot, placement and open-region guards. */
    ReasonCode guard(PlayerSession player,Vec3 placement);
    boolean quantum(UUID owner);
    Collection<Hostile> hostiles();
    boolean visible(Turret turret,Hostile target);
    void spawn(Turret turret);
    /** Apply through the arena combat authority, including lifecycle, credit and presentation. */
    void fire(Turret turret,Hostile target,double baseDamage,long tick);
    void remove(Turret turret);
  }

  public static final class Turret {
    public final UUID id,owner,match;
    public final Vec3 placement;
    public final long deployedAt,expiresAt;
    private long target=-1,phaseStarted,nextShot=0;
    private boolean quantum;

    private Turret(UUID id,UUID owner,UUID match,Vec3 placement,long tick,
        int duration,boolean quantum) {
      this.id=id;this.owner=owner;this.match=match;this.placement=placement;
      deployedAt=tick;expiresAt=tick+duration;phaseStarted=tick;this.quantum=quantum;
    }

    public long target() {return target;}
    public boolean quantum() {return quantum;}
  }

  private final Thread owner=Thread.currentThread();
  private final UUID match;
  private final PrisonTurretContent content;
  private final LifeStateMachine life;
  private final TransactionService transactions;
  private final Port port;
  private final Map<UUID,Turret> turrets=new LinkedHashMap<>();
  private final Map<UUID,Long> readyAt=new HashMap<>();
  private long lastTick=-1;
  private boolean closed;

  public PrisonTurrets(UUID match,PrisonTurretContent content,LifeStateMachine life,
      TransactionService transactions,Port port) {
    this.match=Objects.requireNonNull(match);this.content=Objects.requireNonNull(content);
    this.life=Objects.requireNonNull(life);this.transactions=Objects.requireNonNull(transactions);
    this.port=Objects.requireNonNull(port);
  }

  private void primary() {
    Checks.require(Thread.currentThread()==owner,"Prison turrets off owner thread");
  }

  public Collection<Turret> active() {
    primary();return Collections.unmodifiableList(new ArrayList<>(turrets.values()));
  }

  public long cooldownRemaining(UUID actor,long tick) {
    primary();return Math.max(0,readyAt.getOrDefault(actor,0L)-tick);
  }

  public TransactionService.Receipt deploy(UUID receipt,PlayerSession actor,Vec3 placement,
      long tick,boolean allowed) {
    primary();Checks.require(tick>=0 && tick>=lastTick,"Stale turret deployment tick");
    String fingerprint=match+"/turret/"+actor.id+"/"+placement;
    return transactions.execute(receipt,fingerprint,actor.wallet,0,new TransactionService.Mutation() {
      Long previousReady;
      Turret turret;
      boolean started;
      public ReasonCode validate() {
        if (closed || !allowed)return ReasonCode.WRONG_STATE;
        if (!life.players().contains(actor))return ReasonCode.STALE_SESSION;
        if (!actor.connected() || actor.permanentlyLeft()
            || actor.life()!=PlayerSession.LifeState.ALIVE)return ReasonCode.NOT_ALIVE;
        if (cooldownRemaining(actor.id,tick)>0)return ReasonCode.COOLDOWN;
        return port.guard(actor,placement);
      }
      public void commit() {
        turret=new Turret(receipt,actor.id,match,placement,tick,content.activeTicks,port.quantum(actor.id));
        previousReady=readyAt.get(actor.id);
        started=true;
        turrets.put(turret.id,turret);
        readyAt.put(actor.id,tick+content.cooldownTicks);
        port.spawn(turret);
      }
      public void rollback() {
        if (!started)return;
        turrets.remove(turret.id);
        if (previousReady==null)readyAt.remove(actor.id);else readyAt.put(actor.id,previousReady);
        port.remove(turret);
      }
    });
  }

  public void tick(long tick) {
    primary();Checks.require(tick>=lastTick,"Turret time moved backwards");
    if (closed || tick==lastTick)return;
    lastTick=tick;
    for (Turret turret:new ArrayList<>(turrets.values())) {
      if (tick>=turret.expiresAt) {remove(turret);continue;}
      boolean quantum=port.quantum(turret.owner);
      if (quantum!=turret.quantum) {
        turret.quantum=quantum;turret.phaseStarted=tick;turret.nextShot=1;
      }
      Collection<Hostile> candidates=port.hostiles();
      Hostile target=null;
      for (Hostile candidate:candidates)
        if (candidate.id==turret.target && valid(turret,candidate)) {target=candidate;break;}
      if (target==null)
        for (Hostile candidate:candidates)
          if (valid(turret,candidate) && (target==null
              || nearer(turret,candidate,target)))target=candidate;
      turret.target=target==null?-1:target.id;
      int rate=turret.quantum?content.quantumShotsPerSecond:content.shotsPerSecond;
      long elapsed=tick-turret.phaseStarted;
      long due=(turret.nextShot*20+rate-1)/rate;
      if (elapsed<due)continue;
      // No backlog burst after an idle interval or a paused/unobserved tick range.
      turret.nextShot=elapsed*rate/20+1;
      if (target!=null)port.fire(turret,target,content.damageHp,tick);
    }
  }

  private boolean valid(Turret turret,Hostile target) {
    return target.alive() && turret.placement.distanceSquared(target.feet())<=content.rangeSquared
        && port.visible(turret,target);
  }

  private boolean nearer(Turret turret,Hostile a,Hostile b) {
    int comparison=Double.compare(turret.placement.distanceSquared(a.feet()),
        turret.placement.distanceSquared(b.feet()));
    return comparison<0 || comparison==0 && a.id<b.id;
  }

  private void remove(Turret turret) {
    port.remove(turret);turrets.remove(turret.id);
  }

  public void terminate() {
    primary();closed=true;
    RuntimeException failure=null;
    for (Turret turret:new ArrayList<>(turrets.values()))
      try {remove(turret);}catch (RuntimeException ex) {
        if (failure==null)failure=ex;else failure.addSuppressed(ex);
      }
    readyAt.clear();
    if (failure!=null)throw failure;
  }
}

package io.github.tirededmaxer.zombies.combat;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PrisonWardenContent;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One simulation-clock controller per match, with independent state for both RIP Wardens. */
public final class PrisonWardenAbilities {
  public enum Ability { SUMMON, FIREBALL, LIGHTNING }
  public static final class Boss {
    public final UUID match;
    public final long id,born;
    public final String difficulty;
    public Boss(UUID match,long id,long born,String difficulty) {
      this.match=Objects.requireNonNull(match);this.id=id;this.born=born;this.difficulty=Objects.requireNonNull(difficulty);
    }
  }
  public interface Port {
    Collection<Boss> bosses();
    boolean canAct(Boss boss);
    Vec3 feet(Boss boss);
    /** Pulse zero also announces the pattern; later pulses only repeat its warning effect. */
    void warning(Boss boss,Ability ability,Vec3 anchor,int pulse,long tick);
    void summon(Boss boss,UUID cast,Map<String,Integer> quotas,long tick);
    void lightning(Boss boss,Vec3 anchor,long tick);
    void fireball(Boss boss,long tick);
  }
  private enum Phase { WAIT, WINDUP, EMITTING }
  private static final class State {
    final Boss boss;
    Phase phase=Phase.WAIT;
    Ability ability;
    Vec3 anchor;
    UUID cast;
    long due,nextWarning,sequence;
    int pulse,emitted;
    boolean firstComplete;
    State(Boss boss,long due) {this.boss=boss;this.due=due;}
  }
  private final Thread owner=Thread.currentThread();
  private final PrisonWardenContent rules;
  private final DeterministicRandom random;
  private final Port port;
  private final Map<Long,State> states=new TreeMap<>();
  private long last=-1;
  private boolean closed;
  public PrisonWardenAbilities(PrisonWardenContent rules,DeterministicRandom random,Port port) {
    this.rules=Objects.requireNonNull(rules);this.random=Objects.requireNonNull(random);this.port=Objects.requireNonNull(port);
  }
  private void primary() {Checks.require(Thread.currentThread()==owner,"Warden abilities off owner thread");}
  private void wait(State s,long now) {s.phase=Phase.WAIT;s.due=Math.addExact(now,rules.cooldownTicks.get(s.boss.difficulty));}
  public void tick(long now,boolean active) {
    primary();Checks.require(now>=0 && now>=last,"Warden clock moved backwards");if(closed || now==last)return;last=now;
    Map<Long,Boss> alive=new TreeMap<>();for(Boss boss:port.bosses())alive.put(boss.id,boss);
    states.keySet().removeIf(id->!alive.containsKey(id));
    if(!active)return;
    for(Boss boss:alive.values()) {
      State s=states.get(boss.id);
      if(s==null || !s.boss.match.equals(boss.match) || s.boss.born!=boss.born) {
        s=new State(boss,Math.addExact(boss.born,rules.firstTicks.get(boss.difficulty)));states.put(boss.id,s);
      }
      if(!port.canAct(boss)) {if(s.phase!=Phase.WAIT)wait(s,now);continue;}
      if(s.phase==Phase.WAIT) {
        if(now<s.due)continue;
        s.ability=s.firstComplete?Ability.values()[random.nextInt(3)]:Ability.SUMMON;
        s.anchor=port.feet(boss);s.phase=Phase.WINDUP;s.pulse=0;s.emitted=0;s.nextWarning=now;
        s.cast=UUID.nameUUIDFromBytes((boss.match+"/warden/"+boss.id+"/"+(++s.sequence)).getBytes(StandardCharsets.UTF_8));
        s.due=Math.addExact(now,rules.windupTicks.get(s.ability.name().toLowerCase(Locale.ROOT)));
      }
      if(s.phase==Phase.WINDUP) {
        int interval=s.ability==Ability.SUMMON?rules.summonWarningInterval:rules.lightningWarningInterval;
        while(now>=s.nextWarning && s.nextWarning<=s.due
            && (s.pulse==0 || s.ability==Ability.SUMMON && s.pulse<4 || s.ability==Ability.LIGHTNING)) {
          int pulse=s.pulse++;s.nextWarning=Math.addExact(s.nextWarning,interval);
          port.warning(boss,s.ability,s.anchor,pulse,now);
        }
        if(now<s.due)continue;
        if(s.ability==Ability.SUMMON) {
          s.firstComplete=true;wait(s,now);port.summon(boss,s.cast,rules.summons,now);continue;
        }
        if(s.ability==Ability.LIGHTNING) {
          wait(s,now);port.lightning(boss,s.anchor,now);continue;
        }
        s.phase=Phase.EMITTING;s.due=now;
      }
      if(s.phase==Phase.EMITTING && now>=s.due) {
        s.emitted++;
        if(s.emitted==rules.fireballCount)wait(s,now);else s.due=Math.addExact(now,rules.fireballInterval);
        port.fireball(boss,now);
      }
    }
  }
  public void clear() {primary();states.clear();}
  public void terminate() {primary();closed=true;states.clear();}
  public int trackedBosses() {primary();return states.size();}
  public Map<String,Long> randomDiagnostics() {primary();return random.diagnostics();}
}

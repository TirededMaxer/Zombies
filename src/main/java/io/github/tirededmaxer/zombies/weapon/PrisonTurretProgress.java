package io.github.tirededmaxer.zombies.weapon;
import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Explicit per-owner six-pad progress; the secret room unlock itself is shared. */
public final class PrisonTurretProgress {
  public interface Port {
    boolean onPad(Vec3 placement,String pad);
    boolean nearSecretWall(Vec3 placement);
    void openSecretWall();
  }
  public static final class Event {
    public final UUID owner;public final String kind,pad;public final int count;
    Event(UUID owner,String kind,String pad,int count){this.owner=owner;this.kind=kind;this.pad=pad;this.count=count;}
  }
  private final Thread thread=Thread.currentThread();
  private final Set<String> pads;private final Port port;
  private final Map<UUID,Set<String>> visited=new HashMap<>();private final List<Event> events=new ArrayList<>();
  private boolean secret,closed;
  public PrisonTurretProgress(Collection<String> pads,Port port){this.pads=new HashSet<>(pads);this.port=port;Checks.require(this.pads.size()==6,"Expected six Prison pads");}
  private void primary(){Checks.require(Thread.currentThread()==thread,"Turret progress off owner");}
  public boolean quantum(UUID owner){primary();return visited.getOrDefault(owner,Collections.emptySet()).containsAll(pads);}
  public int visited(UUID owner){primary();return visited.getOrDefault(owner,Collections.emptySet()).size();}
  public boolean secretOpen(){primary();return secret;}
  public void charged(String source,Collection<PrisonTurrets.Turret> active,long tick) {
    primary();if(closed)return;Checks.require(pads.contains(source),"Unknown turret pad");
    for(PrisonTurrets.Turret turret:active)if(tick<turret.expiresAt&&port.onPad(turret.placement,source)) {
      Set<String> done=visited.computeIfAbsent(turret.owner,p->new HashSet<>());
      if(done.add(source)) {
        events.add(new Event(turret.owner,"pad",source,done.size()));
        if(done.size()==6)events.add(new Event(turret.owner,"quantum",source,6));
      }
    }
  }
  public void deployed(PrisonTurrets.Turret turret) {
    primary();if(closed||secret||!quantum(turret.owner)||!port.nearSecretWall(turret.placement))return;
    port.openSecretWall();secret=true;events.add(new Event(turret.owner,"secret",null,6));
  }
  public List<Event> drainEvents(){primary();List<Event> copy=new ArrayList<>(events);events.clear();return Collections.unmodifiableList(copy);}
  public void terminate(){primary();closed=true;visited.clear();events.clear();}
}

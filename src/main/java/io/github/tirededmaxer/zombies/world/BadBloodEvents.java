package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.definition.BadBloodContent;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import java.util.*;

/** Map events are owned by one arena and survive round boundaries until fired once. */
public final class BadBloodEvents {
  public interface Port {
    default boolean spawnCapacityAvailable() { return true; }
    void rain();
    void openHall(String region);
    Long spawn(String key, BadBloodContent.Spawn spawn, long tick) throws Exception;
  }
  private static final class Pending {
    final String key;
    final BadBloodContent.Spawn spawn;
    long since = -1;
    Pending(String key, BadBloodContent.Spawn spawn) { this.key=key; this.spawn=spawn; }
  }
  private final BadBloodContent content;
  private final Port port;
  private final Set<String> triggered = new HashSet<>();
  private final Deque<Pending> pending = new ArrayDeque<>();
  private boolean raining, hall, closed;

  public BadBloodEvents(BadBloodContent content, Port port) {
    this.content=Objects.requireNonNull(content); this.port=Objects.requireNonNull(port);
  }
  public void beforeSpawn(String mob, int round) {
    if (!closed && !hall && mob.equals("Wither") && round >= content.hallRound) {
      port.openHall(content.hallRegion);
      hall=true;
    }
  }
  public void tick(Set<String> opened, boolean powered, boolean active, long tick) {
    if (closed) return;
    if (!raining && opened.contains(content.rainRegion)) { port.rain(); raining=true; }
    for (BadBloodContent.Encounter event : content.encounters)
      if (!triggered.contains(event.id) && opened.contains(event.region) && (!event.power || powered)) {
        for (int i=0; i<event.spawns.size(); i++)
          pending.add(new Pending(event.id+"/"+i, event.spawns.get(i)));
        triggered.add(event.id);
      }
    if (!active || pending.isEmpty()) return;
    Pending next=pending.peek();
    // A full child quota is normal backpressure, not a failed map placement.
    if(!port.spawnCapacityAvailable()){next.since=-1;return;}
    if (next.since<0) next.since=tick;
    try {
      if (port.spawn(next.key,next.spawn,tick)!=null) { pending.remove(); return; }
    } catch (Exception failure) {
      throw new IllegalStateException("Bad Blood encounter spawn failed: "+next.key,failure);
    }
    if (tick-next.since>=600)
      throw new IllegalStateException("Bad Blood encounter has no safe placement: "+next.key);
  }
  public int pending() { return pending.size(); }
  public void terminate() { closed=true; pending.clear(); }
}

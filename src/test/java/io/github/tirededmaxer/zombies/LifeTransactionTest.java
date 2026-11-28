package io.github.tirededmaxer.zombies;

import static io.github.tirededmaxer.zombies.DomainFixtures.*;
import static io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.*;
import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.lang.reflect.Field;
import java.util.*;
import org.junit.Test;

/** Transaction undo and committed event delivery, with actual domain objects and no MC runtime. */
public class LifeTransactionTest {
  private static final class Consumer implements LifeStateMachine.Events {
    final Map<Long, String> applied = new LinkedHashMap<>();
    final List<Long> attempts = new ArrayList<>();
    boolean fail;
    Runnable after;

    public void event(String name, UUID actor, UUID target) {
      throw new AssertionError("Stable committed API must be used");
    }

    public void committed(long sequence, String name, UUID actor, UUID target) {
      attempts.add(sequence);
      applied.put(sequence, name);
      if (fail) {
        fail = false;
        throw new IllegalStateException("Consumer failed after applying");
      }
      if (after != null) {
        Runnable callback = after;
        after = null;
        callback.run();
      }
    }
  }

  @Test
  public void undoRestoresRescueBleedPoseActionsAndEventQueueButNeverWallet() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    Consumer consumer = new Consumer();
    LifeStateMachine life = new LifeStateMachine(consumer);
    life.add(a);
    life.add(b);
    b.orientation(42, -7);
    life.damage(b.id, 100, 0, 60);
    a.setSneaking(true);
    life.attemptRescue(a.id, 60);
    life.tick(60);
    WeaponInstance gun = a.loadout.weapon(1);
    gun.restoreAmmo(2, 4);
    assertEquals(ReasonCode.OK, gun.beginReload(61));
    long generation = gun.generation(), end = gun.reloadEndTick();
    LifeStateMachine.Snapshot snapshot = life.snapshot();
    life.disconnect(a.id, false);
    life.reconnect(a.id);
    life.machineRevivePlaced(
        Collections.singletonMap(
            b.id, new LifeStateMachine.RevivePlacement(new Vec3(3, 0, 0), 99, 20)),
        61);
    b.loadout.setPerk(0, "extra_health");
    a.wallet.credit(123);
    life.undo(snapshot);
    assertTrue(a.connected());
    assertTrue(a.sneaking());
    assertEquals(ALIVE, a.life());
    assertEquals(DOWNED, b.life());
    assertEquals(a.id, b.rescueOwner());
    assertEquals(b.id, a.rescueTarget());
    assertEquals(1, b.rescueProgress());
    assertEquals(500, b.bleedRemaining());
    assertEquals(new Vec3(1, 0, 0), b.downAnchor());
    assertEquals(42, b.downYaw(), 0);
    assertEquals(-7, b.downPitch(), 0);
    assertEquals(0, a.deaths());
    assertFalse(b.loadout.hasPerk("extra_health"));
    assertSame(gun, a.loadout.weapon(1));
    assertEquals(2, gun.clip());
    assertEquals(4, gun.reserve());
    assertEquals(generation, gun.generation());
    assertEquals(end, gun.reloadEndTick());
    assertEquals(123, a.wallet.balance());
    life.publishEvents();
    assertEquals(
        Arrays.asList("player.downed", "player.damaged", "rescue.started"),
        new ArrayList<>(consumer.applied.values()));
    life.tick(61); // Undo also restores the processed-tick guard.
    assertEquals(2, b.rescueProgress());
  }

  @Test
  public void retryKeepsSequenceAndNewCallbackEventsWaitForNextPublish() {
    PlayerSession p = player(1, new Vec3(0, 0, 0));
    Consumer consumer = new Consumer();
    LifeStateMachine life = new LifeStateMachine(consumer);
    life.add(p);
    life.damage(p.id, 100, 0, 60);
    consumer.fail = true;
    assertThrows(IllegalStateException.class, life::publishEvents);
    assertEquals(Collections.singletonList(1L), consumer.attempts);
    consumer.after = () -> life.disconnect(p.id, false);
    life.publishEvents();
    assertEquals(Arrays.asList(1L, 1L, 2L), consumer.attempts);
    assertEquals(2, consumer.applied.size());
    life.publishEvents();
    assertEquals(Arrays.asList(1L, 1L, 2L, 3L, 4L), consumer.attempts);
    assertEquals("player.dead", consumer.applied.get(3L));
    assertEquals("player.disconnected", consumer.applied.get(4L));
    life.publishEvents();
    assertEquals(5, consumer.attempts.size());
  }

  @Test
  public void humanRescueRestoresFrozenDownPoseAfterCameraMovement() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    LifeStateMachine life = life(a, b);
    b.orientation(71, -12);
    life.damage(b.id, 100, 0, 60);
    b.orientation(-140, 80);
    a.setSneaking(true);
    life.attemptRescue(a.id, 60);
    for (int tick = 60; tick <= 89; tick++) life.tick(tick);
    assertEquals(ALIVE, b.life());
    assertEquals(71, b.yaw(), 0);
    assertEquals(-12, b.pitch(), 0);
    assertEquals(new Vec3(1, 0, 0), b.feet());
  }

  @Test
  public void machineGroupFailureRestoresAlreadyRevivedPlayerRescuerAndEvents() throws Exception {
    PlayerSession a = player(1, new Vec3(0, 0, 0)),
        b = player(2, new Vec3(1, 0, 0)),
        rescuer = player(3, new Vec3(0, 0, 1));
    Consumer consumer = new Consumer();
    LifeStateMachine life = new LifeStateMachine(consumer);
    for (PlayerSession p : Arrays.asList(a, b, rescuer)) life.add(p);
    life.damage(a.id, 100, 0, 60);
    life.damage(b.id, 100, 0, 60);
    rescuer.setSneaking(true);
    life.attemptRescue(rescuer.id, 60);
    life.tick(60);
    Field generation = WeaponInstance.class.getDeclaredField("generation");
    generation.setAccessible(true);
    generation.setLong(b.loadout.weapon(1), Long.MAX_VALUE);
    Map<UUID, LifeStateMachine.RevivePlacement> targets = new LinkedHashMap<>();
    for (PlayerSession p : Arrays.asList(b, a))
      targets.put(p.id, new LifeStateMachine.RevivePlacement(new Vec3(5, 0, 0), 90, 0));
    assertThrows(ArithmeticException.class, () -> life.machineRevivePlaced(targets, 61));
    assertEquals(DOWNED, a.life());
    assertEquals(DOWNED, b.life());
    assertEquals(1, a.rescueProgress());
    assertEquals(rescuer.id, a.rescueOwner());
    assertEquals(a.id, rescuer.rescueTarget());
    assertEquals(Long.MAX_VALUE, b.loadout.weapon(1).generation());
    life.publishEvents();
    assertFalse(consumer.applied.containsValue("player.revived"));
    assertFalse(consumer.applied.containsValue("rescue.cancelled"));
  }

  @Test
  public void machineArithmeticFailureOccursBeforeAnyTargetChange() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(2, new Vec3(1, 0, 0));
    LifeStateMachine life = life(a, b);
    life.damage(a.id, 100, 0, 60);
    life.damage(b.id, 100, 0, 60);
    Map<UUID, Vec3> targets = new LinkedHashMap<>();
    targets.put(a.id, new Vec3(3, 0, 0));
    targets.put(b.id, new Vec3(3, 0, 0));
    assertThrows(ArithmeticException.class, () -> life.machineRevive(targets, Long.MAX_VALUE - 20));
    assertEquals(DOWNED, a.life());
    assertEquals(DOWNED, b.life());
    assertEquals(new Vec3(0, 0, 0), a.feet());
    assertEquals(500, a.bleedRemaining());
  }

  @Test
  public void foreignUndoCannotChangeEitherArena() {
    PlayerSession a = player(1, new Vec3(0, 0, 0)), b = player(1, new Vec3(4, 0, 0));
    LifeStateMachine first = life(a), second = life(b);
    LifeStateMachine.Snapshot snapshot = first.snapshot();
    second.damage(b.id, 100, 0, 60);
    assertThrows(IllegalArgumentException.class, () -> second.undo(snapshot));
    assertEquals(ALIVE, a.life());
    assertEquals(DOWNED, b.life());
  }
}

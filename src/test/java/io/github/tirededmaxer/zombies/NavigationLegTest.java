package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.world.NavigationLeg;
import org.junit.Test;

public class NavigationLegTest {
  @Test public void cryptShortcutKeepsTheRecordedApproachInsteadOfRepathingToAFarEndpoint() {
    NavigationLeg leg = new NavigationLeg();
    Object path = new Object();
    Vec3 end = new Vec3(-39.5, 67, 13.5);
    assertFalse(leg.offPath(path, 10, new Vec3(-25.977232455, 67, 9.946316151), end));
    // Captured native route 4: these are normal forward positions while the shortcut
    // endpoint is respectively 11.93 and 5.73 blocks away.
    assertFalse(leg.offPath(path, 10, new Vec3(-28.257048110, 67, 9.512869573), end));
    assertFalse(leg.offPath(path, 10, new Vec3(-34.114546179, 67, 11.547082785), end));
    assertTrue(leg.offPath(path, 10, new Vec3(-34.114546179, 67, 16), end));
  }

  @Test public void staircaseJumpStaysOnItsLegAndRealDisplacementStillInvalidatesIt() {
    NavigationLeg leg = new NavigationLeg();
    Object path = new Object();
    Vec3 end = new Vec3(-46.5, 69, 15.5);
    assertFalse(leg.offPath(path, 2, new Vec3(-46.5, 67.5, 16.5), end));
    assertFalse(leg.offPath(path, 2, new Vec3(-46.468259231, 68.419999987, 16.361064868), end));
    assertTrue(leg.offPath(path, 2, new Vec3(-44, 68.42, 16.36), end));
  }

  @Test public void aNewNativePathOrWaypointStartsANewLeg() {
    NavigationLeg leg = new NavigationLeg();
    Object first = new Object(), replacement = new Object();
    Vec3 end = new Vec3(10, 70, 0), displaced = new Vec3(0, 70, 3);
    assertFalse(leg.offPath(first, 1, new Vec3(0, 70, 0), end));
    assertTrue(leg.offPath(first, 1, displaced, end));
    assertFalse(leg.offPath(replacement, 1, displaced, end));
    assertFalse(leg.offPath(replacement, 2, new Vec3(0, 73, 3), end));
    assertTrue(leg.offPath(replacement, 2, new Vec3(-2, 73, 3), end));
  }
}

package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import java.util.*;

/** Real loaded geometry and immutable map-object ownership shared by native economy ports. */
public final class EconomyWorldAccess {
  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final RegionGraph regions;
  private final CollisionWorld world;
  private final SafePositionQuery safe;
  private final Map<String, LegacyBlockState> interactions = new TreeMap<>();

  public EconomyWorldAccess(ProfileSnapshot profile, RegionGraph regions, CollisionWorld world) {
    this.profile = Objects.requireNonNull(profile);
    this.regions = Objects.requireNonNull(regions);
    this.world = Objects.requireNonNull(world);
    safe = new SafePositionQuery(profile.spatial, regions, world);
    for (SpatialDefinition.Interaction at : profile.spatial.interactions.values()) {
      Checks.require(loaded(at.block), "Economy interaction chunk not preloaded: " + at.id);
      LegacyBlockState state = Objects.requireNonNull(world.readBlock(at.block));
      Checks.require(state.position.equals(at.block), "Foreign economy block read");
      interactions.put(at.id, state);
    }
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Economy geometry off owner thread");
  }

  private boolean loaded(BlockPos at) {
    return at.y >= 0
        && at.y <= 255
        && world.chunkLoaded(Math.floorDiv(at.x, 16), Math.floorDiv(at.z, 16));
  }

  public boolean interaction(String id) {
    primary();
    LegacyBlockState expected = interactions.get(id);
    return expected != null
        && loaded(expected.position)
        && expected.equals(world.readBlock(expected.position));
  }

  public boolean chest(SpatialDefinition.ChestSite site) {
    primary();
    if (site == null || profile.chest.sites.get(site.id) != site) return false;
    for (LegacyBlockState state : site.blocks)
      if (!loaded(state.position) || !state.equals(world.readBlock(state.position))) return false;
    // Locked Hotel is a valid substrate even before any player can use it.
    return true;
  }

  /** Desired is the committed death position plus the profile's visual offset. */
  public Vec3 powerup(Vec3 desired) {
    primary();
    Objects.requireNonNull(desired);
    Vec3 death = desired.add(new Vec3(0, -profile.powerups.visualHeight, 0));
    // The virtual item uses its own clearance, not guessed player or solid-cube geometry.
    // Death can occur airborne or outside a window, beyond the local player search.
    Vec3 floor = safe.findOnRegionFloor(
            death, .5, 1.2, regions.opened(), Collections.emptyList(), 0)
        .orElseThrow(() ->
            new IllegalStateException("No real safe powerup floor in any opened room"));
    Vec3 result = floor.add(new Vec3(0, profile.powerups.visualHeight, 0));
    Checks.require(
        profile.spatial.gameplayBounds.contains(result), "Powerup visual outside bounds");
    return result;
  }

}

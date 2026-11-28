package io.github.tirededmaxer.zombies.mob;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.CollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;

/** One match's real-shape spawn selection; retries never draw another window preference. */
public final class MobSpawnPlacement {
  public static final class Size {
    public final double width, height;

    public Size(double width, double height) {
      this.width = Checks.finite(width, "native width");
      this.height = Checks.finite(height, "native height");
      Checks.require(
          width > 0 && height > 0 && width <= 32 && height <= 32, "Invalid native dimensions");
    }
  }

  public interface Dimensions {
    Size actual(MobLifecycleService.Plan plan);
  }

  private static final class Choice {
    final String family, window;
    final int round, wave;

    Choice(MobLifecycleService.Plan p, String window) {
      family = p.mob;
      round = p.round;
      wave = p.wave;
      this.window = window;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final ProfileSnapshot profile;
  private final RegionGraph regions;
  private final CollisionWorld world;
  private final LifeStateMachine life;
  private final Dimensions dimensions;
  private final SafePositionQuery safe;
  // Accepted Dead End/Bad Blood baseline. Prison uses occupied sections instead.
  private static final double WINDOW_RADIUS_SQUARED = 40D * 40D;
  private final Map<Long, Choice> choices = new TreeMap<>();
  private final Map<Long, Vec3> siteLocations = new TreeMap<>();
  private boolean closed;

  public MobSpawnPlacement(
      UUID match,
      ProfileSnapshot profile,
      RegionGraph regions,
      CollisionWorld world,
      LifeStateMachine life,
      Dimensions dimensions) {
    this.match = Objects.requireNonNull(match);
    this.profile = Objects.requireNonNull(profile);
    this.regions = Objects.requireNonNull(regions);
    this.world = Objects.requireNonNull(world);
    this.life = Objects.requireNonNull(life);
    this.dimensions = Objects.requireNonNull(dimensions);
    safe = new SafePositionQuery(profile.spatial, regions, world);

  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Mob placement off owner thread");
  }

  private void guard(MobLifecycleService.Plan p) {
    primary();
    Checks.require(!closed && p.match.equals(match), "Closed/foreign mob placement");
  }

  public MobLifecycleService.Location primary(
      MobLifecycleService.Plan p, DeterministicRandom random) {
    guard(p);
    Checks.require(
        p.origin == MobLifecycleService.Origin.PRIMARY, "Child submitted to primary placement");
    Size size = Objects.requireNonNull(dimensions.actual(p), "Missing actual native size");
    if (p.definition.spawn.kind == MobSpawnRule.Kind.SITES) {
      Vec3 assigned = siteLocations.get(p.id);
      if (assigned != null) return new MobLifecycleService.Location(assigned, null, true);
      List<Vec3> points = new ArrayList<>();
      List<Vec3> overflow = new ArrayList<>();
      MobSpawnRule rule = p.definition.spawn;
      for (MobSpawnRule.Site site : rule.sites) {
        String region = site.region;
        if (!regions.isOpen(region)) continue;
        Vec3 anchor = site.feet;
        for (double dx : new double[] {0, -rule.overflowDistance, rule.overflowDistance})
          for (double dz : new double[] {0, -rule.overflowDistance, rule.overflowDistance}) {
            Vec3 preferred = anchor.add(new Vec3(dx, 0, dz));
            Optional<Vec3> floor = safe.find(preferred, size.width, size.height,
                Collections.singleton(region), new ArrayList<>(siteLocations.values()), rule.separation);
            if (!floor.isPresent()) continue;
            Vec3 at = floor.get();
            List<Vec3> candidates = dx == 0 && dz == 0 && at.equals(anchor) ? points : overflow;
            boolean separate = true;
            for (Vec3 other : candidates) if (at.distanceSquared(other) < rule.separation * rule.separation) separate = false;
            if (separate) candidates.add(at);
          }
      }
      if (points.isEmpty()) points = overflow;
      if (points.isEmpty()) return null;
      Choice choice = choices.get(p.id);
      if (choice == null) {
        choice = new Choice(p, Integer.toString(random.nextInt(points.size())));
        choices.put(p.id, choice);
      }
      assigned = points.get(Integer.parseInt(choice.window) % points.size());
      siteLocations.put(p.id, assigned);
      return new MobLifecycleService.Location(assigned, null, true);
    }

    if (p.definition.spawn.kind == MobSpawnRule.Kind.FIXED) {
      MobSpawnRule rule = p.definition.spawn;
      MobSpawnRule.Site site = rule.sites.get(0);
      if (!regions.isOpen(site.region)) return null;
      List<Vec3> alive = new ArrayList<>();
      for (PlayerSession player : life.players())
        if (player.connected() && !player.permanentlyLeft()
            && player.life() == PlayerSession.LifeState.ALIVE) alive.add(player.feet());
      Optional<Vec3> at;
      if (rule.airborne) {
        boolean clear = StandingSpace.clearBody(world, site.feet, size.width, size.height);
        for (Vec3 player : alive)
          if (site.feet.distanceSquared(player) < rule.avoidPlayers * rule.avoidPlayers) clear = false;
        at = clear ? Optional.of(site.feet) : Optional.empty();
      } else at = safe.find(site.feet, size.width, size.height,
          Collections.singleton(site.region), alive, rule.avoidPlayers);
      return at.isPresent() ? new MobLifecycleService.Location(at.get(), null, true) : null;
    }
    List<SpatialDefinition.Window> candidates = new ArrayList<>();
    for (SpatialDefinition.Window w : profile.spatial.windows.values())
      if (regions.isOpen(w.region)
          && activeWindow(w)
          && profile.spatial.gameplayBounds.contains(w.spawn)
          && StandingSpace.safe(world, w.spawn, size.width, size.height)
          && safe.find(
                  w.landing,
                  size.width,
                  size.height,
                  Collections.singleton(w.region),
                  Collections.emptyList(),
                  0)
              .isPresent()) candidates.add(w);
    candidates.sort(Comparator.comparing(w -> w.id));
    Choice choice = choices.get(p.id);
    if (choice != null)
      Checks.require(
          choice.family.equals(p.mob) && choice.round == p.round && choice.wave == p.wave,
          "Placement identity changed");
    if (candidates.isEmpty()) return null;
    if (choice == null) {
      choice =
          new Choice(
              p, candidates.get(Objects.requireNonNull(random).nextInt(candidates.size())).id);
      choices.put(p.id, choice);
    }
    SpatialDefinition.Window selected = candidates.get(0);
    for (SpatialDefinition.Window w : candidates)
      if (w.id.compareTo(choice.window) >= 0) {
        selected = w;
        break;
      }
    return new MobLifecycleService.Location(selected.spawn, selected.id, false);
  }

  private boolean activeWindow(SpatialDefinition.Window window) {
    for (PlayerSession player : life.players())
      if (player.connected() && !player.permanentlyLeft()
          && player.life() == PlayerSession.LifeState.ALIVE) {
        if (GameMap.PRISON.profileId.equals(profile.id)) {
          // June 26, 2024 official Prison patch: all windows in an occupied section
          // are active regardless of distance. A nearby player in another section
          // must not activate this section's windows.
          if (window.region.equals(regions.regionBelow(player.feet(), 32))) return true;
        } else if (player.feet().distanceSquared(window.spawn) <= WINDOW_RADIUS_SQUARED)
          return true;
      }
    return false;
  }

  public MobLifecycleService.Location child(MobLifecycleService.Plan p, Vec3 preferred) {
    guard(p);
    Checks.require(
        p.origin == MobLifecycleService.Origin.CHILD, "Primary submitted to child placement");
    Size size = Objects.requireNonNull(dimensions.actual(p), "Missing actual native size");
    String region =
        regions.regionAt(Objects.requireNonNull(p.parentAnchor, "Missing child source anchor"));
    if (region == null || !regions.isOpen(region)) return null;
    Optional<Vec3> at =
        safe.find(
            preferred,
            size.width,
            size.height,
            Collections.singleton(region),
            Collections.emptyList(),
            0);
    return at.isPresent() ? new MobLifecycleService.Location(at.get(), null, true) : null;
  }

  public MobLifecycleService.Location encounter(MobLifecycleService.Plan p, Vec3 preferred) {
    guard(p);
    Checks.require(p.origin == MobLifecycleService.Origin.ENCOUNTER, "Wrong encounter origin");
    Size size = Objects.requireNonNull(dimensions.actual(p));
    String region = regions.regionAt(preferred);
    if (region == null || !regions.isOpen(region)) return null;
    Optional<Vec3> at = safe.find(preferred, size.width, size.height,
        Collections.singleton(region), Collections.emptyList(), 0);
    return at.isPresent() ? new MobLifecycleService.Location(at.get(), null, true) : null;
  }

  public MobLifecycleService.Location windowEncounter(MobLifecycleService.Plan p,String id) {
    guard(p);Checks.require(profile.id.equals("prison_v1") && p.origin==MobLifecycleService.Origin.ENCOUNTER,"Wrong window encounter profile/origin");
    SpatialDefinition.Window w=Objects.requireNonNull(profile.spatial.windows.get(id),"Unknown encounter window");
    Size size=Objects.requireNonNull(dimensions.actual(p));
    if(!regions.isOpen(w.region) || !profile.spatial.gameplayBounds.contains(w.spawn)
        || !StandingSpace.safe(world,w.spawn,size.width,size.height)
        || !safe.find(w.landing,size.width,size.height,Collections.singleton(w.region),Collections.emptyList(),0).isPresent())return null;
    return new MobLifecycleService.Location(w.spawn,w.id,false);
  }

  public void release(long id) {
    primary();
    choices.remove(id);
    siteLocations.remove(id);
  }

  public int preferences() {
    primary();
    return choices.size();
  }

  public void terminate() {
    primary();
    closed = true;
    choices.clear();
    siteLocations.clear();
  }
}

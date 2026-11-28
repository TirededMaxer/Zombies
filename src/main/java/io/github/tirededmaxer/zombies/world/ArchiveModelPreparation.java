package io.github.tirededmaxer.zombies.world;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ArchiveModelContent;
import java.util.*;

/**
 * Scoped preparation only. READY cannot precede archive identity audit and confirmed label removal.
 */
public final class ArchiveModelPreparation {
  public static final class View {
    public final UUID world, id;
    public final ArchiveModelContent.Kind kind;
    public final Vec3 feet;
    public final String name;
    public final boolean noGravity, invisible, marker, nameVisible, equipmentEmpty;

    public View(
        UUID world,
        UUID id,
        ArchiveModelContent.Kind kind,
        Vec3 feet,
        String name,
        boolean noGravity,
        boolean invisible,
        boolean marker,
        boolean nameVisible) {
      this(world, id, kind, feet, name, noGravity, invisible, marker, nameVisible, true);
    }

    public View(
        UUID world,
        UUID id,
        ArchiveModelContent.Kind kind,
        Vec3 feet,
        String name,
        boolean noGravity,
        boolean invisible,
        boolean marker,
        boolean nameVisible,
        boolean equipmentEmpty) {
      this.world = Objects.requireNonNull(world);
      this.id = Objects.requireNonNull(id);
      this.kind = Objects.requireNonNull(kind);
      this.feet = Objects.requireNonNull(feet);
      this.name = name == null ? "" : name;
      this.noGravity = noGravity;
      this.invisible = invisible;
      this.marker = marker;
      this.nameVisible = nameVisible;
      this.equipmentEmpty = equipmentEmpty;
    }
  }

  public interface Port {
    boolean current(UUID world);

    Collection<View> models();

    /**
     * Remove only this exact native identity in the original owned world; true verifies absence.
     */
    boolean remove(View expected);
  }

  public enum State {
    PREPARING,
    READY,
    FAILED
  }

  public final UUID world;
  private final Thread owner = Thread.currentThread();
  private final Map<UUID, ArchiveModelContent.Model> required = new LinkedHashMap<>();
  private final Port port;
  private State state = State.PREPARING;
  private final Set<UUID> removed = new HashSet<>();
  private String failure;
  private boolean busy;

  public ArchiveModelPreparation(
      UUID world, ArchiveModelContent content, Set<ChunkPreloader.ChunkKey> chunks, Port port) {
    this.world = Objects.requireNonNull(world);
    this.port = Objects.requireNonNull(port);
    for (ArchiveModelContent.Model model : content.models.values()) {
      ChunkPreloader.ChunkKey chunk =
          new ChunkPreloader.ChunkKey(
              (int) Math.floor(model.feet.x / 16), (int) Math.floor(model.feet.z / 16));
      if (chunks.contains(chunk)) required.put(model.id, model);
    }
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && !busy, "Archive preparation thread/reentrancy");
  }

  public State state() {
    primary();
    return state;
  }

  public String failure() {
    primary();
    return failure;
  }

  public int expected() {
    primary();
    return required.size();
  }

  public int removed() {
    primary();
    return removed.size();
  }

  private boolean same(ArchiveModelContent.Model source, View view, boolean atSpawn) {
    return source != null
        && world.equals(view.world)
        && source.kind == view.kind
        && source.name.equals(view.name)
        && (!source.label || view.equipmentEmpty)
        && (source.kind != ArchiveModelContent.Kind.ARMOR_STAND
            || source.noGravity == view.noGravity
                && source.invisible == view.invisible
                && source.marker == view.marker
                && source.nameVisible == view.nameVisible)
        && (!atSpawn && !source.noGravity && !source.label
            || source.feet.distanceSquared(view.feet) <= 1e-12);
  }

  /** Exact saved identity/pose gate during load; it is not a blanket ArmorStand allowance. */
  public boolean admit(View view) {
    primary();
    return state == State.PREPARING
        && port.current(world)
        && same(required.get(view.id), view, true);
  }

  public State tick() {
    primary();
    if (state != State.PREPARING) return state;
    busy = true;
    try {
      Checks.require(port.current(world), "Archive world ownership expired");
      Map<UUID, View> live = new LinkedHashMap<>();
      for (View view : port.models()) {
        Checks.require(world.equals(view.world), "Foreign archive world snapshot");
        Checks.require(live.put(view.id, view) == null, "Duplicate archive native UUID");
        Checks.require(required.containsKey(view.id), "Unexpected archive decoration " + view.id);
      }
      for (ArchiveModelContent.Model model : required.values()) {
        View view = live.get(model.id);
        if (removed.contains(model.id)) {
          Checks.require(view == null, "Removed archive label reappeared");
          continue;
        }
        Checks.require(
            view != null && same(model, view, false),
            "Archive model missing or changed: " + model.catalogId);
      }
      // Complete preflight before the first mutation. Partial confirmed removals retain ownership.
      boolean done = true;
      for (ArchiveModelContent.Model model : required.values()) {
        if (!model.label || removed.contains(model.id)) continue;
        if (port.remove(live.get(model.id))) removed.add(model.id);
        else done = false;
      }
      if (done) {
        Map<UUID, View> remaining = new HashMap<>();
        for (View view : port.models()) {
          Checks.require(
              world.equals(view.world) && remaining.put(view.id, view) == null,
              "Invalid archive removal verification");
          ArchiveModelContent.Model model = required.get(view.id);
          Checks.require(
              model != null && !removed.contains(view.id) && same(model, view, false),
              "Archive removal changed another model");
        }
        for (ArchiveModelContent.Model model : required.values())
          if (!removed.contains(model.id))
            Checks.require(
                remaining.containsKey(model.id), "Archive decoration lost during removal");
        state = State.READY;
      }
    } catch (RuntimeException error) {
      failure = error.getClass().getSimpleName() + ": " + error.getMessage();
      state = State.FAILED;
    } finally {
      busy = false;
    }
    return state;
  }
}

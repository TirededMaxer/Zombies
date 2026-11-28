package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ArchiveModelContent;
import io.github.tirededmaxer.zombies.world.ArchiveModelPreparation;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.bukkit.*;
import org.bukkit.entity.*;

/** Exact owned-world decoration audit/removal adapter; no source template or block writes. */
public final class BukkitArchiveModels implements ArchiveModelPreparation.Port {
  private final Thread owner = Thread.currentThread();
  private final World world;
  private final BooleanSupplier current;

  public BukkitArchiveModels(World world, BooleanSupplier current) {
    this.world = Objects.requireNonNull(world);
    this.current = Objects.requireNonNull(current);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Archive adapter off server owner");
  }

  public static ArchiveModelPreparation.View view(Entity e) {
    Checks.require(Bukkit.isPrimaryThread(), "Archive entity snapshot off server owner");
    Location at = e.getLocation();
    if (e instanceof ArmorStand) {
      ArmorStand a = (ArmorStand) e;
      return new ArchiveModelPreparation.View(
          e.getWorld().getUID(),
          e.getUniqueId(),
          ArchiveModelContent.Kind.ARMOR_STAND,
          new Vec3(at.getX(), at.getY(), at.getZ()),
          e.getCustomName(),
          !a.hasGravity(),
          !a.isVisible(),
          a.isMarker(),
          e.isCustomNameVisible(),
          emptyEquipment(a));
    }
    if (e instanceof Painting)
      return new ArchiveModelPreparation.View(
          e.getWorld().getUID(),
          e.getUniqueId(),
          ArchiveModelContent.Kind.PAINTING,
          new Vec3(at.getX(), at.getY(), at.getZ()),
          e.getCustomName(),
          false,
          false,
          false,
          e.isCustomNameVisible());
    return null;
  }

  private static boolean emptyEquipment(ArmorStand stand) {
    List<org.bukkit.inventory.ItemStack> items =
        new ArrayList<>(Arrays.asList(stand.getEquipment().getArmorContents()));
    items.add(stand.getEquipment().getItemInHand());
    for (org.bukkit.inventory.ItemStack item : items)
      if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) return false;
    return true;
  }

  @Override
  public boolean current(UUID world) {
    primary();
    return this.world.getUID().equals(world) && current.getAsBoolean();
  }

  @Override
  public Collection<ArchiveModelPreparation.View> models() {
    primary();
    Checks.require(current(world.getUID()), "Expired archive world");
    List<ArchiveModelPreparation.View> result = new ArrayList<>();
    for (Entity e : world.getEntities())
      if (e.isValid()) {
        ArchiveModelPreparation.View v = view(e);
        if (v != null) result.add(v);
      }
    return Collections.unmodifiableList(result);
  }

  @Override
  public boolean remove(ArchiveModelPreparation.View expected) {
    primary();
    Checks.require(current(expected.world), "Expired archive removal scope");
    Entity target = null;
    for (Entity e : world.getEntities())
      if (e.isValid() && e.getUniqueId().equals(expected.id)) {
        Checks.require(target == null, "Duplicate native archive UUID");
        target = e;
      }
    if (target == null) return true;
    ArchiveModelPreparation.View actual = view(target);
    Checks.require(
        actual != null
            && actual.kind == expected.kind
            && actual.name.equals(expected.name)
            && actual.feet.equals(expected.feet)
            && actual.noGravity == expected.noGravity
            && actual.invisible == expected.invisible
            && actual.marker == expected.marker
            && actual.nameVisible == expected.nameVisible
            && actual.equipmentEmpty == expected.equipmentEmpty,
        "Archive removal identity changed");
    target.remove();
    for (Entity e : world.getEntities())
      if (e.isValid() && e.getUniqueId().equals(expected.id)) return false;
    return true;
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;

/** Actual main-thread stand-icon construction and shared confirmed viewer-resource projection. */
public final class LegacyHologramPort implements ArenaHologramScene.Port {
  public interface Bindings {
    boolean current(LegacyPacketSender.Frame frame);

    /** Keep retired frame resource tables until their exact owned output is released. */
    LegacyViewerResources resources(LegacyPacketSender.Frame frame);

    String locale(LegacyPacketSender.Frame frame);

    Vec3 feet(LegacyPacketSender.Frame frame);

    TextCatalog.Value name(UUID actor);

    void failed(LegacyPacketSender.Frame frame, Throwable error);

    default List<HologramRenderer.Model> additional(LegacyPacketSender.Frame frame) {
      return Collections.emptyList();
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Bindings bindings;

  public LegacyHologramPort(Bindings bindings) {
    this.bindings = Objects.requireNonNull(bindings);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && org.bukkit.Bukkit.isPrimaryThread(),
        "Native holograms off server owner");
  }

  private LegacyViewerResources resources(LegacyPacketSender.Frame frame) {
    LegacyViewerResources r = bindings.resources(frame);
    Checks.require(r != null && r.scope().frame.equals(frame), "Foreign hologram resource scope");
    return r;
  }

  @Override
  public boolean current(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.current(frame);
  }

  @Override
  public String locale(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.locale(frame);
  }

  @Override
  public Vec3 feet(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.feet(frame);
  }

  @Override
  public TextCatalog.Value name(UUID actor) {
    primary();
    return bindings.name(actor);
  }

  @Override
  public void failed(LegacyPacketSender.Frame frame, Throwable error) {
    primary();
    bindings.failed(frame, error);
  }

  @Override
  public List<HologramRenderer.Model> additional(LegacyPacketSender.Frame frame) {
    primary();
    return bindings.additional(frame);
  }

  @Override
  public boolean put(
      LegacyPacketSender.Frame frame,
      LegacyViewerResources.Key key,
      long revision,
      HologramRenderer.Model model) {
    primary();
    if (!current(frame)) return false;
    Checks.require(
        key.owner.equals(model.owner) && key.role.equals(model.role),
        "Foreign hologram model identity");
    List<net.minecraft.server.v1_8_R3.ItemStack> equipment = new ArrayList<>();
    for (ItemView item : model.equipment)
      equipment.add(item == null ? null
          : org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack.asNMSCopy(NativeUiItems.stack(item)));
    return resources(frame)
        .living(
            key,
            revision,
            model.nativeEquipmentView(equipment));
  }

  @Override
  public boolean remove(LegacyPacketSender.Frame frame, LegacyViewerResources.Key key) {
    primary();
    return resources(frame).remove(key);
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.presentation.ItemView;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;

/** Native skin layers plus committed gear, before ghost projection or quit removes the handle. */
public final class BukkitCorpseCapture {
  public static LegacyCorpseView capture(
      Player player, PlayerSession session, boolean quitting, List<ItemView> committedGear) {
    Checks.require(
        Bukkit.isPrimaryThread()
            && player instanceof CraftPlayer
            && player.getUniqueId().equals(session.id),
        "Corpse capture actor/owner mismatch");
    boolean livingQuit = quitting && session.life() == PlayerSession.LifeState.ALIVE;
    Checks.require(
        livingQuit || session.life() != PlayerSession.LifeState.ALIVE,
        "Corpse capture requires down/dead or living quit");
    Vec3 feet = livingQuit ? session.feet() : session.downAnchor();
    Checks.require(feet != null, "Corpse lacks authoritative anchor");
    long generation =
        livingQuit ? Math.addExact(session.deathGeneration(), 1) : session.deathGeneration();
    EntityPlayer nativePlayer = ((CraftPlayer) player).getHandle();
    Checks.require(committedGear.size() == 5, "Committed corpse equipment layout");
    List<ItemStack> equipment = new ArrayList<>();
    for (ItemView item : committedGear) {
      Checks.require(item == null || item.identity.owner.equals(session.id), "Foreign corpse item");
      equipment.add(item == null ? null : CraftItemStack.asNMSCopy(NativeUiItems.stack(item)));
    }
    return new LegacyCorpseView(
        nativePlayer.getProfile(),
        generation,
        feet,
        livingQuit ? session.yaw() : session.downYaw(),
        livingQuit ? session.pitch() : session.downPitch(),
        nativePlayer.getDataWatcher().getByte(10),
        equipment);
  }

  private BukkitCorpseCapture() {}
}

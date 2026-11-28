package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.weather.*;

/** Only managed-instance world events are intercepted. Ordinary server worlds are untouched. */
public final class WorldProtectionListener implements Listener {
  private final BukkitWorldLifecycle worlds;

  public WorldProtectionListener(BukkitWorldLifecycle worlds) {
    this.worlds = worlds;
  }

  private boolean owned(World world) {
    return worlds.find(world) != null;
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void breakBlock(BlockBreakEvent e) {
    if (owned(e.getBlock().getWorld()) && !worlds.mutating(e.getBlock().getWorld()))
      e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void place(BlockPlaceEvent e) {
    if (owned(e.getBlock().getWorld()) && !worlds.mutating(e.getBlock().getWorld()))
      e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void ignite(BlockIgniteEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void burn(BlockBurnEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void spread(BlockSpreadEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void flow(BlockFromToEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void piston(BlockPistonExtendEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void piston(BlockPistonRetractEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void bucket(PlayerBucketEmptyEvent e) {
    if (owned(e.getPlayer().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void bucket(PlayerBucketFillEvent e) {
    if (owned(e.getPlayer().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void explode(EntityExplodeEvent e) {
    if (owned(e.getLocation().getWorld())) {
      e.blockList().clear();
      e.setYield(0);
      e.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void blockExplode(BlockExplodeEvent e) {
    if (owned(e.getBlock().getWorld())) {
      e.blockList().clear();
      e.setYield(0);
      e.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void change(EntityChangeBlockEvent e) {
    if (owned(e.getBlock().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void creature(CreatureSpawnEvent e) {
    BukkitWorldLifecycle.Instance i = worlds.find(e.getLocation().getWorld());
    if (i != null
        && !worlds.spawnAllowed(e.getLocation().getWorld())
        && !worlds.archiveSpawnAllowed(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void archiveDamage(EntityDamageEvent e) {
    if (worlds.archiveDecoration(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void archiveManipulate(PlayerArmorStandManipulateEvent e) {
    if (worlds.archiveDecoration(e.getRightClicked())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void archiveHanging(HangingBreakEvent e) {
    if (worlds.archiveDecoration(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void drop(ItemSpawnEvent e) {
    if (owned(e.getLocation().getWorld())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void weather(WeatherChangeEvent e) {
    if (owned(e.getWorld()) && e.toWeatherState()) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void thunder(ThunderChangeEvent e) {
    if (owned(e.getWorld()) && e.toThunderState()) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void death(EntityDeathEvent e) {
    if (owned(e.getEntity().getWorld())) {
      e.getDrops().clear();
      e.setDroppedExp(0);
    }
  }
}

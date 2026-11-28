package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.player.PlayerAssetGate;
import java.util.Objects;
import org.bukkit.Location;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.projectiles.ProjectileSource;

/** Restoration asset guards only. Quit/Join and safety control remain available. */
public final class PlayerAssetListener implements Listener {
  private final PlayerAssetGate gate;

  public PlayerAssetListener(PlayerAssetGate gate) {
    this.gate = Objects.requireNonNull(gate);
  }

  private boolean blocked(Entity entity) {
    return entity instanceof Player && gate.blocked(entity.getUniqueId());
  }

  private boolean attackBlocked(Entity entity) {
    if (blocked(entity)) return true;
    if (entity instanceof Projectile) {
      ProjectileSource source = ((Projectile) entity).getShooter();
      return source instanceof Player && blocked((Player) source);
    }
    return false;
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void click(InventoryClickEvent e) {
    if (blocked(e.getWhoClicked())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void drag(InventoryDragEvent e) {
    if (blocked(e.getWhoClicked())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void open(InventoryOpenEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void drop(PlayerDropItemEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void pickup(PlayerPickupItemEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void interact(PlayerInteractEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void entity(PlayerInteractEntityEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void stand(PlayerArmorStandManipulateEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void consume(PlayerItemConsumeEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void breakBlock(BlockBreakEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void place(BlockPlaceEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void emptyBucket(PlayerBucketEmptyEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void fillBucket(PlayerBucketFillEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void shear(PlayerShearEntityEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void enchant(EnchantItemEvent e) {
    if (blocked(e.getEnchanter())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void damage(EntityDamageEvent e) {
    if (blocked(e.getEntity())
        || e instanceof EntityDamageByEntityEvent
            && attackBlocked(((EntityDamageByEntityEvent) e).getDamager())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void regain(EntityRegainHealthEvent e) {
    if (blocked(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void food(FoodLevelChangeEvent e) {
    if (blocked(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void experience(PlayerExpChangeEvent e) {
    if (blocked(e.getPlayer())) e.setAmount(0);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void bow(EntityShootBowEvent e) {
    if (blocked(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void projectile(ProjectileLaunchEvent e) {
    if (attackBlocked(e.getEntity())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void teleport(PlayerTeleportEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void mode(PlayerGameModeChangeEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void flight(PlayerToggleFlightEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void slot(PlayerItemHeldEvent e) {
    if (blocked(e.getPlayer())) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void move(PlayerMoveEvent e) {
    if (e instanceof PlayerTeleportEvent || !blocked(e.getPlayer()) || e.getTo() == null) return;
    Location from = e.getFrom(), to = e.getTo();
    if (from.getWorld() != to.getWorld()
        || from.getX() != to.getX()
        || from.getY() != to.getY()
        || from.getZ() != to.getZ()) {
      Location held = from.clone();
      held.setYaw(to.getYaw());
      held.setPitch(to.getPitch());
      e.setTo(held);
    }
  }
}

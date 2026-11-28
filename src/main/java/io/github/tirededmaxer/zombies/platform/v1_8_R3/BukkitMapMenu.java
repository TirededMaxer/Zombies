package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.GameMap;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

/** Lobby chest menu. No player assets are taken until the selected map admits them. */
public final class BukkitMapMenu implements Listener, AutoCloseable {
  private static final class View implements InventoryHolder {
    final UUID viewer;
    Inventory inventory;
    boolean submitted;

    View(UUID viewer) { this.viewer = viewer; }

    @Override public Inventory getInventory() { return inventory; }
  }

  private final JavaPlugin plugin;
  private final BiFunction<Player, String, String> text;
  private final BiConsumer<Player, GameMap> select;
  private boolean closed;

  public BukkitMapMenu(JavaPlugin plugin, BiFunction<Player, String, String> text,
      BiConsumer<Player, GameMap> select) {
    this.plugin = plugin;
    this.text = text;
    this.select = select;
    Bukkit.getPluginManager().registerEvents(this, plugin);
  }

  public void open(Player player) {
    if (closed) return;
    View view = new View(player.getUniqueId());
    view.inventory = Bukkit.createInventory(view, 27, text.apply(player, "map.selector.title"));
    for (GameMap map : GameMap.values()) {
      Material icon = map == GameMap.DEAD_END ? Material.ROTTEN_FLESH
          : map == GameMap.BAD_BLOOD ? Material.NETHER_BRICK : Material.IRON_FENCE;
      ItemStack item = new ItemStack(icon);
      ItemMeta meta = item.getItemMeta();
      meta.setDisplayName(text.apply(player, map.textKey));
      meta.setLore(Collections.singletonList(text.apply(player,
          map.released() ? "map.selector.match" : "map.selector.developing")));
      item.setItemMeta(meta);
      view.inventory.setItem(map.slot, item);
    }
    player.openInventory(view.inventory);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void click(InventoryClickEvent event) {
    Inventory top = event.getView().getTopInventory();
    if (!(top.getHolder() instanceof View)) return;
    event.setCancelled(true);
    if (closed || !(event.getWhoClicked() instanceof Player)) return;
    View view = (View) top.getHolder();
    Player player = (Player) event.getWhoClicked();
    if (view.submitted || !view.viewer.equals(player.getUniqueId())
        || event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;
    for (GameMap map : GameMap.values()) {
      if (event.getRawSlot() != map.slot) continue;
      view.submitted = true;
      Bukkit.getScheduler().runTask(plugin, () -> {
        if (closed || !player.isOnline()
            || player.getOpenInventory().getTopInventory().getHolder() != view) return;
        player.closeInventory();
        select.accept(player, map);
      });
      return;
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void drag(InventoryDragEvent event) {
    if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
  }

  @Override public void close() {
    closed = true;
    HandlerList.unregisterAll(this);
    for (Player player : Bukkit.getOnlinePlayers())
      if (player.getOpenInventory().getTopInventory().getHolder() instanceof View)
        player.closeInventory();
  }
}

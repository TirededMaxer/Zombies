package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.presentation.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.Plugin;

/** Real inventory/holder projection and cancel-first event bridge; domain intents remain queued. */
public final class BukkitUiProjection implements Listener, AutoCloseable {
  public interface Bindings {
    Player viewer(LegacyPacketSender.Frame frame);

    boolean current(Player player, LegacyPacketSender.Frame frame);

    boolean managed(Player player);

    /** Includes life, menu type, machine region/radius/power and current arena phase. */
    boolean menuAllowed(Player player, UiRenderer.Menu menu);

    /**
     * Must enqueue on the arena; never mutate inventory or execute purchases inside click events.
     */
    void submit(UiMenuSessions.Intent intent);

    long nextInputSequence();

    /** Queue closure on the next owner phase; Bukkit close/open inside InventoryClick is unsafe. */
    void expired(UiRenderer.Menu menu);

    void failed(LegacyPacketSender.Frame frame, Throwable failure);
  }

  private static final class Holder implements InventoryHolder {
    UiRenderer.Menu menu;
    Inventory inventory;
    ItemStack[] expected;

    Holder(UiRenderer.Menu menu, ItemStack[] expected) {
      this.menu = menu;
      this.expected = expected;
    }

    @Override
    public Inventory getInventory() {
      return inventory;
    }
  }

  private static final class Projection {
    final UiRenderer.Inventory view;
    final ItemStack[] expected;

    Projection(UiRenderer.Inventory view, ItemStack[] expected) {
      this.view = view;
      this.expected = expected;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Bindings bindings;
  private final UiMenuSessions sessions;
  private final Map<Player, Holder> holders = new IdentityHashMap<>();
  private final Map<Player, Projection> inventories = new IdentityHashMap<>();
  private final Map<Player, BookView> books = new IdentityHashMap<>();
  private boolean closed;

  public BukkitUiProjection(Plugin plugin, Bindings bindings) {
    this.bindings = Objects.requireNonNull(bindings);
    sessions = new UiMenuSessions(frame -> player(frame) != null, bindings::nextInputSequence);
    Bukkit.getPluginManager().registerEvents(this, Objects.requireNonNull(plugin));
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(), "Bukkit UI off server owner");
  }

  private Player player(LegacyPacketSender.Frame frame) {
    primary();
    if (closed) return null;
    Player p = bindings.viewer(frame);
    return p != null
            && p.isOnline()
            && p.getUniqueId().equals(frame.viewer)
            && p.getWorld().getUID().equals(frame.world)
            && bindings.current(p, frame)
        ? p
        : null;
  }

  public UiMenuSessions sessions() {
    primary();
    return sessions;
  }

  private ItemStack[] items(List<ItemView> views) {
    ItemStack[] out = new ItemStack[views.size()];
    for (int i = 0; i < out.length; i++)
      if (views.get(i) != null) out[i] = NativeUiItems.stack(views.get(i));
    return out;
  }

  private static ItemStack[] copy(ItemStack[] items) {
    ItemStack[] out = items.clone();
    for (int i = 0; i < out.length; i++) if (out[i] != null) out[i] = out[i].clone();
    return out;
  }

  private static boolean same(ItemStack a, ItemStack b) {
    return net.minecraft.server.v1_8_R3.ItemStack.matches(
        CraftItemStack.asNMSCopy(a), CraftItemStack.asNMSCopy(b));
  }

  /** Caller must capture corpse appearance before replacing a downed/dead player's native gear. */
  public boolean inventory(UiRenderer.Inventory view) {
    primary();
    Player player = player(view.frame);
    if (player == null) return false;
    ItemStack[] contents = items(view.contents), armor = items(view.armor);
    BookView book = books.get(player);
    if (book != null) {
      if (view.state == io.github.tirededmaxer.zombies.definition.UiContent.InventoryState.WAITING
          && book.frame.equals(view.frame)
          && view.contents.get(0) != null
          && view.contents.get(0).bookPages.equals(book.item.bookPages))
        contents[0] = NativeUiItems.stack(book);
      else books.remove(player);
    }
    PlayerInventory target = player.getInventory();
    ItemStack[] before = copy(target.getContents()), oldArmor = copy(target.getArmorContents());
    int selected = target.getHeldItemSlot();
    try {
      for (int slot = 0; slot < 36; slot++)
        if (!same(before[slot], contents[slot]))
          target.setItem(slot, contents[slot] == null ? null : contents[slot].clone());
      boolean armorChanged = false;
      for (int slot = 0; slot < 4; slot++)
        if (!same(oldArmor[slot], armor[slot])) armorChanged = true;
      if (armorChanged) target.setArmorContents(copy(armor));
      int desiredSlot = UiRenderer.selectedProjection(view, selected);
      if (selected != desiredSlot) target.setHeldItemSlot(desiredSlot);
      inventories.put(player, new Projection(view, contents));
      return true;
    } catch (RuntimeException failure) {
      try {
        target.setContents(before);
        target.setArmorContents(oldArmor);
        target.setHeldItemSlot(selected);
      } catch (RuntimeException undo) {
        failure.addSuppressed(undo);
      }
      bindings.failed(view.frame, failure);
      return false;
    }
  }

  public Optional<net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot> book(BookView book) {
    primary();
    Player player = player(book.frame);
    Projection projected = inventories.get(player);
    if (player == null
        || projected == null
        || !projected.view.frame.equals(book.frame)
        || projected.view.state
            != io.github.tirededmaxer.zombies.definition.UiContent.InventoryState.WAITING
        || player.getInventory().getHeldItemSlot() != 0
        || !item(book.frame, 0).map(i -> i.identity.kind == ItemView.Kind.BOOK).orElse(false))
      return Optional.empty();
    ItemStack replacement = NativeUiItems.stack(book);
    player.getInventory().setItem(0, replacement.clone());
    ItemStack[] expected = copy(projected.expected);
    expected[0] = replacement;
    inventories.put(player, new Projection(projected.view, expected));
    books.put(player, book);
    return Optional.of(LegacyPacketFactory.bookSlot(CraftItemStack.asNMSCopy(replacement)));
  }

  public void releaseBook(BookView book) {
    primary();
    books
        .entrySet()
        .removeIf(
            e -> e.getValue().nonce.equals(book.nonce) && e.getValue().frame.equals(book.frame));
  }

  /**
   * Retire only this exact frame's server registries; original inventory restoration is separate.
   */
  public void release(LegacyPacketSender.Frame frame) {
    primary();
    for (Map.Entry<Player, Holder> entry : new ArrayList<>(holders.entrySet())) {
      Holder holder = entry.getValue();
      if (!holder.menu.frame.equals(frame)) continue;
      holders.remove(entry.getKey());
      sessions.close(frame, holder.menu.nonce);
      if (player(frame) == entry.getKey()
          && entry.getKey().getOpenInventory().getTopInventory().getHolder() == holder)
        entry.getKey().closeInventory();
    }
    inventories.entrySet().removeIf(e -> e.getValue().view.frame.equals(frame));
    books.entrySet().removeIf(e -> e.getValue().frame.equals(frame));
  }

  public boolean bookCurrent(BookView book) {
    primary();
    Player player = player(book.frame);
    BookView current = books.get(player);
    return player != null
        && current != null
        && current.nonce.equals(book.nonce)
        && player.getInventory().getHeldItemSlot() == 0
        && item(book.frame, 0).isPresent();
  }

  /** Cross-check server slot registry plus complete native item, never display name alone. */
  public Optional<ItemView> item(LegacyPacketSender.Frame frame, int slot) {
    if (!slotCurrent(frame, slot)) return Optional.empty();
    return Optional.ofNullable(inventories.get(player(frame)).view.contents.get(slot));
  }

  /** Includes a legitimately empty slot; Optional.empty alone cannot distinguish tampering. */
  public boolean slotCurrent(LegacyPacketSender.Frame frame, int slot) {
    primary();
    Player player = player(frame);
    if (player == null || slot < 0 || slot >= 36) return false;
    Projection projected = inventories.get(player);
    if (projected == null || !projected.view.frame.equals(frame)) return false;
    ItemStack actual = player.getInventory().getItem(slot);
    if (same(projected.expected[slot], actual)) return true;
    // Spigot's right-click handler clears zero-count stacks after the interact event.
    // The current owned projection retains the empty gun until P10 restores its icon.
    ItemView item = projected.view.contents.get(slot);
    return actual == null
        && item != null
        && item.identity.kind == ItemView.Kind.WEAPON
        && item.amount == 0;
  }

  /** Validate the open holder's ownership and all native contents. */
  public Optional<UiRenderer.Menu> openMenu(LegacyPacketSender.Frame frame) {
    primary();
    Player player = player(frame);
    Holder holder = holders.get(player);
    if (player == null
        || holder == null
        || !holder.menu.frame.equals(frame)
        || !sessions.current(holder.menu)
        || player.getOpenInventory().getTopInventory().getHolder() != holder) return Optional.empty();
    ItemStack[] actual = holder.inventory.getContents();
    if (actual.length != holder.expected.length) return Optional.empty();
    for (int slot = 0; slot < actual.length; slot++)
      if (!same(holder.expected[slot], actual[slot])) return Optional.empty();
    return Optional.of(holder.menu);
  }

  public boolean open(UiRenderer.Menu menu) {
    primary();
    Player player = player(menu.frame);
    if (player == null || !bindings.menuAllowed(player, menu)) return false;
    Checks.require(menu.title.length() <= 32, "Legacy inventory title exceeds32 characters");
    ItemStack[] contents = items(menu.contents);
    Holder holder = new Holder(menu, contents), old = holders.get(player);
    holder.inventory = Bukkit.createInventory(holder, contents.length, menu.title);
    holder.inventory.setContents(copy(contents));
    sessions.open(menu);
    holders.put(player, holder);
    try {
      player.openInventory(holder.inventory);
      Checks.require(
          player.getOpenInventory().getTopInventory().getHolder() == holder,
          "Mode menu opening refused");
      return true;
    } catch (RuntimeException failure) {
      sessions.close(menu.frame, menu.nonce);
      holders.remove(player);
      // Old inventory may already have closed; do not revive it from a saved holder reference.
      if (old != null) sessions.close(old.menu.frame, old.menu.nonce);
      bindings.failed(menu.frame, failure);
      return false;
    }
  }

  public boolean refresh(UiRenderer.Menu menu) {
    primary();
    Player player = player(menu.frame);
    if (player == null) return false;
    Holder holder = holders.get(player);
    if (holder == null
        || !holder.menu.frame.equals(menu.frame)
        || !holder.menu.nonce.equals(menu.nonce)
        || player.getOpenInventory().getTopInventory().getHolder() != holder) return false;
    if (!bindings.menuAllowed(player, menu)) {
      close(menu.frame, menu.nonce);
      return false;
    }
    Checks.require(
        menu.type == holder.menu.type
            && menu.revision > holder.menu.revision
            && menu.contents.size() == holder.expected.length
            && menu.title.equals(holder.menu.title),
        "Invalid in-place menu refresh");
    ItemStack[] contents = items(menu.contents), before = copy(holder.inventory.getContents());
    try {
      holder.inventory.setContents(copy(contents));
      Checks.require(sessions.refresh(menu), "Menu registry expired during refresh");
      holder.menu = menu;
      holder.expected = contents;
      return true;
    } catch (RuntimeException failure) {
      try {
        holder.inventory.setContents(before);
      } catch (RuntimeException undo) {
        failure.addSuppressed(undo);
      }
      bindings.failed(menu.frame, failure);
      return false;
    }
  }

  public boolean close(LegacyPacketSender.Frame frame, UUID nonce) {
    primary();
    Player player = bindings.viewer(frame);
    Holder holder = holders.get(player);
    if (holder == null || !holder.menu.frame.equals(frame) || !holder.menu.nonce.equals(nonce))
      return false;
    holders.remove(player);
    sessions.close(frame, nonce);
    if (player != null && player.getOpenInventory().getTopInventory().getHolder() == holder)
      player.closeInventory();
    return true;
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void click(InventoryClickEvent event) {
    primary();
    if (!(event.getWhoClicked() instanceof Player)) return;
    Player player = (Player) event.getWhoClicked();
    if (closed || !bindings.managed(player)) return;
    event.setCancelled(true);
    if (event instanceof InventoryCreativeEvent
        || event.isShiftClick()
        || !(event.getClick() == ClickType.LEFT || event.getClick() == ClickType.RIGHT)) return;
    Holder holder = holders.get(player);
    if (holder == null
        || event.getView().getTopInventory().getHolder() != holder
        || player(holder.menu.frame) != player) return;
    if (!bindings.menuAllowed(player, holder.menu)) {
      bindings.expired(holder.menu);
      return;
    }
    int slot = event.getRawSlot();
    if (slot < 0
        || slot >= holder.expected.length
        || !same(holder.expected[slot], event.getCurrentItem())) return;
    sessions
        .click(holder.menu.frame, holder.menu.nonce, holder.menu.revision, slot)
        .ifPresent(bindings::submit);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void drag(InventoryDragEvent event) {
    primary();
    if (!closed
        && event.getWhoClicked() instanceof Player
        && bindings.managed((Player) event.getWhoClicked())) event.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void drop(PlayerDropItemEvent event) {
    primary();
    if (!closed && bindings.managed(event.getPlayer())) event.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void inventoryClosed(InventoryCloseEvent event) {
    primary();
    if (!(event.getPlayer() instanceof Player)) return;
    Player player = (Player) event.getPlayer();
    Holder holder = holders.get(player);
    if (holder != null && event.getInventory().getHolder() == holder) {
      holders.remove(player);
      sessions.close(holder.menu.frame, holder.menu.nonce);
    }
  }

  public void disconnected(Player player, long connection) {
    primary();
    Holder holder = holders.get(player);
    if (holder != null && holder.menu.frame.connection == connection) holders.remove(player);
    Projection projection = inventories.get(player);
    if (projection != null && projection.view.frame.connection == connection)
      inventories.remove(player);
    BookView book = books.get(player);
    if (book != null && book.frame.connection == connection) books.remove(player);
    sessions.disconnected(player.getUniqueId(), connection);
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    for (Map.Entry<Player, Holder> entry : new ArrayList<>(holders.entrySet())) {
      Player player = entry.getKey();
      Holder holder = entry.getValue();
      sessions.disconnected(holder.menu.frame.viewer, holder.menu.frame.connection);
      if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == holder)
        player.closeInventory();
    }
    holders.clear();
    closed = true;
    inventories.clear();
    books.clear();
    HandlerList.unregisterAll(this);
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.presentation.BookController;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;

/** Private click-command bridge; only a current waiting book's own hide nonce is actionable. */
public final class BukkitBookCommand implements Listener, AutoCloseable {
  public interface Bindings {
    /** Must resolve this exact current Player handle, never only its UUID. */
    LegacyPacketSender.Frame frame(Player player);

    BookController controller(LegacyPacketSender.Frame frame);

    void rejected(Player player, ReasonCode reason);
  }

  private final Thread owner = Thread.currentThread();
  private final Bindings bindings;
  private boolean closed;

  public BukkitBookCommand(Plugin plugin, Bindings bindings) {
    this.bindings = Objects.requireNonNull(bindings);
    Bukkit.getPluginManager().registerEvents(this, Objects.requireNonNull(plugin));
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void command(PlayerCommandPreprocessEvent event) {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Book command off server owner");
    if (closed) return;
    String[] words = event.getMessage().trim().split("\\s+");
    if (words.length < 2
        || !words[0].equalsIgnoreCase("/zombies")
        || !words[1].equalsIgnoreCase("book")) return;
    Player p = event.getPlayer();
    LegacyPacketSender.Frame frame = bindings.frame(p);
    if (frame == null) return; // Normal command dispatcher handles unbound users.
    event.setCancelled(true);
    if (!p.isOnline() || !frame.viewer.equals(p.getUniqueId())) {
      bindings.rejected(p, ReasonCode.STALE_SESSION);
      return;
    }
    if (words.length != 4
        || !words[2].equals("hide")
        || !words[3].matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
      bindings.rejected(p, ReasonCode.INVALID_ITEM);
      return;
    }
    BookController controller = bindings.controller(frame);
    if (controller == null || !controller.hide(frame, UUID.fromString(words[3])))
      bindings.rejected(p, ReasonCode.STALE_VIEW);
  }

  @Override
  public void close() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Book command close off owner");
    closed = true;
    HandlerList.unregisterAll(this);
  }
}

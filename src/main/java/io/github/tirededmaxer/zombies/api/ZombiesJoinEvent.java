package io.github.tirededmaxer.zombies.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Fired on the server thread before reserving a room, including console and play-again joins. */
public final class ZombiesJoinEvent extends PlayerEvent implements Cancellable {
  private static final HandlerList HANDLERS = new HandlerList();
  private boolean cancelled;

  public ZombiesJoinEvent(Player player) {
    super(player);
  }

  public boolean isCancelled() { return cancelled; }
  public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
  public HandlerList getHandlers() { return HANDLERS; }
  public static HandlerList getHandlerList() { return HANDLERS; }
}

package local.practicebridge;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.common.PlayerUtil;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.hotbar.HotbarService;
import dev.revere.alley.feature.music.MusicService;
import dev.revere.alley.feature.spawn.SpawnService;
import dev.revere.alley.library.command.CommandFramework;
import io.github.tirededmaxer.zombies.ZombiesPlugin;
import io.github.tirededmaxer.zombies.api.ZombiesJoinEvent;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockEvent;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.inventory.InventoryEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.world.WorldEvent;
import org.bukkit.event.world.ChunkEvent;
import org.bukkit.event.weather.WeatherEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Local integration of Alley and Zombies. Neither game can mutate the other game's players. */
public final class PracticeBridge extends JavaPlugin implements Listener {
  private static PracticeBridge instance;
  private final Set<UUID> outside = new HashSet<>();
  private final Set<Plugin> scoped = Collections.newSetFromMap(new IdentityHashMap<Plugin, Boolean>());

  public void onEnable() {
    instance = this;
    new WorldCreator("Arenas").generateStructures(false).generator(new ChunkGenerator() {
      public byte[][] generateBlockSections(World w, Random r, int x, int z, BiomeGrid b) {
        return new byte[16][];
      }
    }).createWorld();
    Bukkit.getPluginManager().registerEvents(this, this);
    Plugin alley = Bukkit.getPluginManager().getPlugin("Alley");
    if (alley != null && alley.isEnabled()) scope(alley);
    Bukkit.getScheduler().runTaskTimer(this, this::transitions, 1, 1);
  }

  public static boolean zombieWorld(World world) {
    return world != null && world.getName().startsWith("zombies_");
  }

  public static boolean isZombies(Player player) {
    if (player == null) return false;
    if (zombieWorld(player.getWorld())) return true;
    if (!Bukkit.isPrimaryThread()) return false;
    Plugin plugin = Bukkit.getPluginManager().getPlugin("Zombies");
    return plugin instanceof ZombiesPlugin && plugin.isEnabled()
        && ((ZombiesPlugin) plugin).ownsPlayer(player.getUniqueId());
  }

  /** Used by the patched Alley loops, including its tab list and name tag updates. */
  public static Collection<? extends Player> pvpPlayers(Collection<? extends Player> players) {
    List<Player> result = new ArrayList<>();
    for (Player p : players) if (!isZombies(p)) result.add(p);
    return result;
  }

  public static List<World> pvpWorlds(List<World> worlds) {
    List<World> result = new ArrayList<>();
    for (World world : worlds) if (!zombieWorld(world)) result.add(world);
    return result;
  }

  public static boolean pvpParticipant(dev.revere.alley.feature.match.model.GameParticipant<?> team) {
    for (dev.revere.alley.feature.match.model.GamePlayer player : team.getAllPlayers())
      if (isZombies(Bukkit.getPlayer(player.getUuid()))) return false;
    return true;
  }

  public static boolean pvpParticipants(
      List<? extends dev.revere.alley.feature.match.model.GameParticipant<?>> teams) {
    for (dev.revere.alley.feature.match.model.GameParticipant<?> team : teams)
      if (!pvpParticipant(team)) return false;
    return true;
  }

  public static dev.revere.alley.feature.arena.internal.types.StandAloneArena adjustCopy(
      dev.revere.alley.feature.arena.internal.types.StandAloneArena copy,
      dev.revere.alley.feature.arena.internal.types.StandAloneArena original) {
    int dy = copy.getMinimum().getBlockY() - original.getMinimum().getBlockY();
    copy.setVoidLevel(original.getVoidLevel() + dy);
    if (copy.getPos1() != null) copy.getPos1().setPitch(original.getPos1().getPitch());
    if (copy.getPos2() != null) copy.getPos2().setPitch(original.getPos2().getPitch());
    return copy;
  }

  public static dev.revere.alley.feature.arena.internal.types.StandAloneArena readyCopy(
      dev.revere.alley.feature.arena.internal.types.StandAloneArena copy) {
    for (Location spawn : Arrays.asList(copy.getPos1(), copy.getPos2())) {
      if (spawn == null || !spawn.clone().subtract(0, 1, 0).getBlock().getType().isSolid()
          || spawn.getBlock().getType().isSolid()
          || spawn.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
        throw new IllegalStateException("Arena copy is not ready: " + copy.getName());
      }
    }
    return copy;
  }

  public static void copyKitSetting(dev.revere.alley.feature.kit.Kit kit,
      dev.revere.alley.feature.kit.setting.KitSetting template) {
    dev.revere.alley.feature.kit.setting.KitSetting copy = AlleyPlugin.getInstance()
        .getService(dev.revere.alley.feature.kit.setting.KitSettingService.class)
        .createSettingByName(template.getName());
    copy.setEnabled(template.isEnabled());
    kit.addKitSetting(copy);
  }

  public static boolean busy(Player player) {
    return isZombies(player);
  }

  @EventHandler
  public void enabled(PluginEnableEvent event) {
    if (event.getPlugin().getName().equals("Alley")) scope(event.getPlugin());
  }

  private boolean owned(Event event) {
    // Login/quit must still load and save Alley's profile while Zombies owns gameplay.
    if (event instanceof PlayerJoinEvent || event instanceof PlayerLoginEvent
        || event instanceof PlayerQuitEvent) return false;
    if (event instanceof PlayerTeleportEvent) {
      PlayerTeleportEvent teleport = (PlayerTeleportEvent) event;
      return isZombies(teleport.getPlayer()) || zombieWorld(teleport.getFrom().getWorld())
          || teleport.getTo() != null && zombieWorld(teleport.getTo().getWorld());
    }
    if (event instanceof PlayerEvent) return isZombies(((PlayerEvent) event).getPlayer());
    if (event instanceof EntityEvent) return zombieWorld(((EntityEvent) event).getEntity().getWorld());
    if (event instanceof BlockEvent) return zombieWorld(((BlockEvent) event).getBlock().getWorld());
    if (event instanceof WorldEvent) return zombieWorld(((WorldEvent) event).getWorld());
    if (event instanceof ChunkEvent) return zombieWorld(((ChunkEvent) event).getWorld());
    if (event instanceof WeatherEvent) return zombieWorld(((WeatherEvent) event).getWorld());
    if (event instanceof InventoryInteractEvent)
      return ((InventoryInteractEvent) event).getWhoClicked() instanceof Player
          && isZombies((Player) ((InventoryInteractEvent) event).getWhoClicked());
    if (event instanceof InventoryOpenEvent)
      return ((InventoryOpenEvent) event).getPlayer() instanceof Player
          && isZombies((Player) ((InventoryOpenEvent) event).getPlayer());
    if (event instanceof InventoryEvent)
      for (org.bukkit.entity.HumanEntity viewer : ((InventoryEvent) event).getViewers())
        if (viewer instanceof Player && isZombies((Player) viewer)) return true;
    return false;
  }

  private void scope(Plugin alley) {
    if (!scoped.add(alley)) return;
    int count = 0;
    for (HandlerList list : HandlerList.getHandlerLists()) {
      for (RegisteredListener original : list.getRegisteredListeners()) {
        if (original.getPlugin() != alley) continue;
        list.unregister(original);
        list.register(new RegisteredListener(original.getListener(), (listener, event) -> {
          if (!owned(event)) original.callEvent(event);
        }, original.getPriority(), alley, original.isIgnoringCancelled()));
        count++;
      }
    }
    getLogger().info("Scoped " + count + " Alley event handlers to PVP worlds and players.");
  }

  private AlleyPlugin alley() {
    Plugin p = Bukkit.getPluginManager().getPlugin("Alley");
    return p instanceof AlleyPlugin && p.isEnabled() ? (AlleyPlugin) p : null;
  }

  @EventHandler(ignoreCancelled = true)
  public void joining(ZombiesJoinEvent event) {
    AlleyPlugin a = alley();
    if (a == null) return;
    Profile p = a.getService(ProfileService.class).getProfile(event.getPlayer().getUniqueId());
    if (p == null || p.isBusy() || p.getMatch() != null || p.getFfaMatch() != null
        || p.getParty() != null || p.getQueueProfile() != null || p.getTournament() != null) {
      event.setCancelled(true);
      event.getPlayer().sendMessage(ChatColor.RED + "请先结束 PVP 对局、离开匹配队列或 PVP 队伍，再加入僵尸末日。");
    }
  }

  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void command(PlayerCommandPreprocessEvent event) {
    String[] words = event.getMessage().substring(1).split("\\s+");
    String root = words[0].toLowerCase(Locale.ROOT);
    if (root.contains(":")) root = root.substring(root.indexOf(':') + 1);
    // Alley also declares /spawn as an admin command; route all public return aliases here.
    if (root.equals("hub") || root.equals("lobby") || root.equals("spawn")) {
      event.setCancelled(true);
      onCommand(event.getPlayer(), getCommand("hub"), root, new String[0]);
      return;
    }
    int target = root.equals("forcequeue") ? 1
        : root.equals("queue") && words.length > 1 && words[1].equalsIgnoreCase("force") ? 2 : -1;
    if (target >= 0 && words.length > target && isZombies(Bukkit.getPlayerExact(words[target]))) {
      event.setCancelled(true);
      event.getPlayer().sendMessage(ChatColor.RED + "该玩家正在僵尸末日中，请先让他退出，再加入 PVP 队列。");
      return;
    }
    if (!isZombies(event.getPlayer())) return;
    AlleyPlugin a = alley();
    if (a == null) return;
    for (String label : a.getService(CommandFramework.class).getCommandMap().keySet()) {
      if (!root.equalsIgnoreCase(label.split("\\.", 2)[0])) continue;
      event.setCancelled(true);
      event.getPlayer().sendMessage(ChatColor.RED + "请先使用 /hub 离开僵尸末日，再使用 PVP 指令。");
      return;
    }
  }

  // 1.8 pre-cancels eating at full hunger, but Soup must still heal health.
  @EventHandler(priority = EventPriority.HIGHEST)
  public void soup(PlayerInteractEvent event) {
    if (isZombies(event.getPlayer()) || event.getItem() == null
        || event.getItem().getType() != Material.MUSHROOM_SOUP
        || !event.getAction().name().startsWith("RIGHT_CLICK")) return;
    AlleyPlugin a = alley();
    if (a == null) return;
    Player player = event.getPlayer();
    Profile profile = a.getService(ProfileService.class).getProfile(player.getUniqueId());
    if (profile == null || !profile.getState().name().equals("PLAYING")
        || profile.getMatch() == null
        || !profile.getMatch().getKit().getName().equals("soup")) return;
    event.setCancelled(true);
    if (player.getHealth() < player.getMaxHealth())
      player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + 7));
    else if (player.getFoodLevel() < 20) {
      player.setFoodLevel(Math.min(20, player.getFoodLevel() + 7));
      player.setSaturation(Math.min(20, player.getSaturation() + 7));
    } else return;
    org.bukkit.inventory.ItemStack hand = player.getItemInHand();
    if (hand.getAmount() == 1) player.setItemInHand(new org.bukkit.inventory.ItemStack(Material.BOWL));
    else {
      hand.setAmount(hand.getAmount() - 1);
      player.getInventory().addItem(new org.bukkit.inventory.ItemStack(Material.BOWL));
    }
    player.updateInventory();
  }

  private void transitions() {
    AlleyPlugin a = alley();
    if (a == null) return;
    Set<UUID> online = new HashSet<>();
    for (Player p : Bukkit.getOnlinePlayers()) {
      UUID id = p.getUniqueId(); online.add(id);
      if (isZombies(p)) {
        if (outside.add(id)) {
          a.getService(MusicService.class).stopMusic(p);
          dev.revere.alley.library.menu.Menu.currentlyOpenedMenus.remove(p.getName());
        }
      } else if (outside.remove(id)) {
        // Recovery can restore a saved scoreboard from an earlier connection.
        // Rebuild Alley's entries against a fresh board instead of appending stale identifiers.
        dev.revere.alley.library.assemble.AssembleService boards =
            a.getService(dev.revere.alley.library.assemble.AssembleService.class);
        boards.removeBoard(p);
        boards.createBoard(p);
        a.getService(HotbarService.class).applyHotbarItems(p);
      }
    }
    outside.retainAll(online);
  }

  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
    if (!(sender instanceof Player)) { sender.sendMessage("该指令只能在游戏内使用。"); return true; }
    Player player = (Player) sender;
    if (isZombies(player)) { player.performCommand("zombies leave"); return true; }
    AlleyPlugin a = alley();
    if (a == null) return true;
    Profile p = a.getService(ProfileService.class).getProfile(player.getUniqueId());
    if (p.getMatch() != null) {
      if (p.getState().name().equals("SPECTATING")) p.getMatch().removeSpectator(player, false);
      else p.getMatch().handleDisconnect(player);
      return true;
    }
    if (p.getTournament() != null)
      a.getService(dev.revere.alley.feature.tournament.TournamentService.class).handlePlayerDeparture(player);
    if (p.getFfaMatch() != null) p.getFfaMatch().leave(player);
    if (p.getState().name().equals("WAITING")) player.performCommand("leavequeue");
    PlayerUtil.reset(player, false, true);
    a.getService(SpawnService.class).teleportToSpawn(player);
    a.getService(HotbarService.class).applyHotbarItems(player);
    return true;
  }
}

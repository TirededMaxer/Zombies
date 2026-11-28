package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.persistence.*;
import io.github.tirededmaxer.zombies.player.PlayerAssetGate;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import net.minecraft.server.v1_8_R3.NBTTagCompound;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.scoreboard.CraftScoreboard;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.*;
import org.bukkit.scoreboard.Scoreboard;

/** Main-thread capture/application bridge. Does not own gameplay state or recover arena items. */
public final class BukkitPlayerSnapshots {
  public interface Locations {
    Location resolve(PlayerSnapshot.Pose preferred) throws Exception;
  }

  public interface Presentation {
    void releaseOwned(Player player) throws Exception;
  }

  private final NativePlayerAssets nativeAssets = new NativePlayerAssets();
  private final PlayerAssetGate gate;
  private final Predicate<UUID> ownedWorld;
  private final Locations locations;
  private final Presentation presentation;
  private final Map<UUID, Scoreboard> originalBoards = new HashMap<>();
  private final Map<UUID, UUID> boardOwners = new HashMap<>();
  private final Set<UUID> boardWarnings = new HashSet<>();

  public BukkitPlayerSnapshots(
      PlayerAssetGate gate,
      Predicate<UUID> ownedWorld,
      Locations locations,
      Presentation presentation) {
    this.gate = Objects.requireNonNull(gate);
    this.ownedWorld = Objects.requireNonNull(ownedWorld);
    this.locations = Objects.requireNonNull(locations);
    this.presentation = Objects.requireNonNull(presentation);
  }

  private void requirePlayer(Player player) {
    if (!Bukkit.isPrimaryThread()
        || !player.isOnline()
        || player.isDead()
        || !gate.protectedPlayer(player.getUniqueId()))
      throw new IllegalStateException(
          "Snapshot requires online alive protected player on main thread");
  }

  private static boolean empty(ItemStack item) {
    return item == null || item.getType() == Material.AIR;
  }

  public PlayerSnapshot capture(Player player, UUID restoreId) throws Exception {
    requirePlayer(player);
    if (player.isSleeping() || player.isInsideVehicle())
      throw new IOException("Sleeping/mounted ingress requires an unoccupied player");
    if (ownedWorld.test(player.getWorld().getUID()))
      throw new IOException("Cannot capture arena world as original");
    if (!empty(player.getItemOnCursor()))
      throw new IOException("Unowned cursor item; ingress refused");
    return gate.mutate(
        player.getUniqueId(),
        () -> {
          player.closeInventory();
          if (!empty(player.getItemOnCursor()))
            throw new IOException("Cursor became occupied while closing container");
          PlayerSnapshot snapshot = read(player, restoreId, true);
          UUID previous = boardOwners.put(player.getUniqueId(), restoreId);
          if (previous != null && !previous.equals(restoreId)) released(previous);
          originalBoards.put(restoreId, player.getScoreboard());
          return snapshot;
        });
  }

  private PlayerSnapshot read(Player player, UUID restoreId, boolean captureBoard)
      throws IOException {
    PlayerSnapshot.Builder b = new PlayerSnapshot.Builder();
    b.restoreId = restoreId;
    ItemStack[] inventory = player.getInventory().getContents(),
        armor = player.getInventory().getArmorContents();
    if (inventory.length != 36 || armor.length != 4)
      throw new IOException("Unexpected 1.8 inventory layout");
    for (int i = 0; i < 36; i++) b.inventory.set(i, nativeAssets.captureItem(inventory[i]));
    for (int i = 0; i < 4; i++) b.armor.set(i, nativeAssets.captureItem(armor[i]));
    b.heldSlot = player.getInventory().getHeldItemSlot();
    b.hp = player.getHealth();
    b.maxHp = player.getMaxHealth();
    b.food = player.getFoodLevel();
    b.saturation = player.getSaturation();
    b.exhaustion = player.getExhaustion();
    b.level = player.getLevel();
    b.totalExp = player.getTotalExperience();
    b.exp = player.getExp();
    b.fireTicks = player.getFireTicks();
    b.fallDistance = player.getFallDistance();
    b.absorption = nativeAssets.absorption(player);
    b.gamemode = PlayerSnapshot.GameMode.valueOf(player.getGameMode().name());
    b.allowFlight = player.getAllowFlight();
    b.flying = player.isFlying();
    b.flySpeed = player.getFlySpeed();
    b.walkSpeed = player.getWalkSpeed();
    b.healthScaled = player.isHealthScaled();
    b.healthScale = player.getHealthScale();
    b.remainingAir = player.getRemainingAir();
    b.maximumAir = player.getMaximumAir();
    b.noDamageTicks = ((CraftPlayer) player).getHandle().noDamageTicks;
    b.invulnerableTicks = ((CraftPlayer) player).getHandle().invulnerableTicks;
    b.maximumNoDamageTicks = player.getMaximumNoDamageTicks();
    b.lastDamage = player.getLastDamage();
    for (PotionEffect effect : player.getActivePotionEffects())
      b.potions.add(
          new PlayerSnapshot.Potion(
              effect.getType().getId(),
              effect.getDuration(),
              effect.getAmplifier(),
              effect.isAmbient(),
              effect.hasParticles()));
    b.potions.sort(Comparator.comparingInt(p -> p.typeId));
    b.attributes = nativeAssets.captureAttributes(player);
    b.scoreboard =
        captureBoard
            ? NativeScoreboardSnapshot.capture(
                ((CraftScoreboard) player.getScoreboard()).getHandle())
            : new com.google.gson.JsonObject();
    b.location = pose(player.getLocation());
    org.bukkit.util.Vector motion = player.getVelocity();
    b.velocity = new Vec3(motion.getX(), motion.getY(), motion.getZ());
    return b.build();
  }

  public static PlayerSnapshot.Pose pose(Location location) {
    return new PlayerSnapshot.Pose(
        location.getWorld().getUID(),
        location.getWorld().getName(),
        new Vec3(location.getX(), location.getY(), location.getZ()),
        location.getYaw(),
        location.getPitch());
  }

  public PlayerSnapshot.Pose apply(Player player, PlayerSnapshot original) throws Exception {
    requirePlayer(player);
    if (original.schemaVersion != 2)
      throw new IOException("Legacy original incomplete; refusing guessed recovery");
    // Decode every critical item and attribute before the first destructive setter.
    ItemStack[] inventory = new ItemStack[36], armor = new ItemStack[4];
    for (int i = 0; i < 36; i++) inventory[i] = nativeAssets.restoreItem(original.inventory.get(i));
    for (int i = 0; i < 4; i++) armor[i] = nativeAssets.restoreItem(original.armor.get(i));
    NBTTagCompound attributes = NativePlayerAssets.decodeCompound(original.attributes);
    NativePlayerAssets.validateAttributes(
        ((CraftPlayer) player).getHandle().getAttributeMap(), attributes);
    List<PotionEffect> effects = new ArrayList<>();
    for (PlayerSnapshot.Potion p : original.potions) {
      PotionEffectType type = PotionEffectType.getById(p.typeId);
      if (type == null) throw new IOException("Unavailable original potion " + p.typeId);
      effects.add(new PotionEffect(type, p.duration, p.amplifier, p.ambient, p.particles));
    }
    Location destination =
        Objects.requireNonNull(locations.resolve(original.location), "NO_SAFE_POSITION").clone();
    if (destination.getWorld() == null || ownedWorld.test(destination.getWorld().getUID()))
      throw new IOException("Invalid original destination world");
    destination.setYaw(original.location.yaw);
    destination.setPitch(original.location.pitch);
    Scoreboard board = originalBoards.get(original.restoreId);
    if (board == null) {
      board = Bukkit.getScoreboardManager().getNewScoreboard();
      try {
        NativeScoreboardSnapshot.populateEmpty(
            ((CraftScoreboard) board).getHandle(), original.scoreboard());
      } catch (IOException unavailable) {
        board = Bukkit.getScoreboardManager().getMainScoreboard();
        if (boardWarnings.add(original.restoreId))
          Bukkit.getLogger()
              .warning(
                  "Zombies restored original assets with default scoreboard for restore "
                      + original.restoreId
                      + ": "
                      + unavailable.getMessage());
      }
    }
    final Scoreboard restoredBoard = board;
    return gate.mutate(
        player.getUniqueId(),
        () -> {
          presentation.releaseOwned(player);
          player.closeInventory();
          if (!empty(player.getItemOnCursor()))
            throw new IOException("Cannot discard unexpected protected cursor");
          // ChangedWorld handlers may mutate player state. Teleport first, then apply originals.
          if (!player.teleport(destination)) throw new IOException("Original teleport refused");
          requirePlayer(player);
          for (PotionEffect effect : new ArrayList<>(player.getActivePotionEffects()))
            player.removePotionEffect(effect.getType());
          if (player.isFlying()) player.setFlying(false);
          player.setGameMode(GameMode.valueOf(original.gamemode.name()));
          player.setAllowFlight(original.allowFlight);
          NativePlayerAssets.applyAttributes(
              ((CraftPlayer) player).getHandle().getAttributeMap(), attributes);
          for (PotionEffect effect : effects)
            if (!player.addPotionEffect(effect, true))
              throw new IOException("Original effect refused");
          // Potion application may replace same-UUID modifiers; finish with exact saved
          // flags/values.
          NativePlayerAssets.applyAttributes(
              ((CraftPlayer) player).getHandle().getAttributeMap(), attributes);
          if (Double.compare(player.getMaxHealth(), original.maxHp) != 0)
            throw new IOException("Original effective maxHP differs");
          player.getInventory().setContents(inventory);
          player.getInventory().setArmorContents(armor);
          player.getInventory().setHeldItemSlot(original.heldSlot);
          player.setFoodLevel(original.food);
          player.setSaturation((float) original.saturation);
          player.setExhaustion((float) original.exhaustion);
          player.setLevel(original.level);
          player.setTotalExperience(original.totalExp);
          player.setExp((float) original.exp);
          player.setWalkSpeed((float) original.walkSpeed);
          player.setFlySpeed((float) original.flySpeed);
          player.setFlying(original.flying);
          player.setHealthScale(original.healthScale);
          player.setHealthScaled(original.healthScaled);
          nativeAssets.absorption(player, original.absorption);
          player.setHealth(original.hp);
          player.setVelocity(
              new org.bukkit.util.Vector(
                  original.velocity.x, original.velocity.y, original.velocity.z));
          player.setMaximumAir(original.maximumAir);
          player.setRemainingAir(original.remainingAir);
          player.setMaximumNoDamageTicks(original.maximumNoDamageTicks);
          player.setNoDamageTicks(original.noDamageTicks);
          ((CraftPlayer) player).getHandle().invulnerableTicks = original.invulnerableTicks;
          player.setLastDamage(original.lastDamage);
          player.setFireTicks(original.fireTicks);
          player.setFallDistance((float) original.fallDistance);
          player.setScoreboard(restoredBoard);
          PlayerSnapshot.Pose restoredPose = pose(destination);
          OriginalStateComparison.verify(
              original, read(player, original.restoreId, false), restoredPose);
          player.updateInventory();
          return restoredPose;
        });
  }

  /** Reapply in this same main-thread batch: native timers may have advanced during durable IO. */
  public Callable<Boolean> saveVerification(Player player, PlayerSnapshot original)
      throws Exception {
    apply(player, original);
    return nativeAssets.saveVerification(player);
  }

  public void released(UUID restoreId) {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Scoreboard cache release off main thread");
    originalBoards.remove(restoreId);
    boardWarnings.remove(restoreId);
    boardOwners.values().removeIf(restoreId::equals);
  }

  public void noOriginalRecord(UUID player) {
    if (!Bukkit.isPrimaryThread())
      throw new IllegalStateException("Capture resource cleanup off main thread");
    UUID original = boardOwners.get(player);
    if (original != null) released(original);
  }
}

import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import io.github.tirededmaxer.zombies.match.MatchStateMachine;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import net.minecraft.server.v1_8_R3.MinecraftServer;

/** Isolated four-client server CPU fixture. Does not modify the installed plugin. */
public final class PerformanceHost extends JavaPlugin {
  private BukkitArenaFactory factory;
  private BukkitArenaGraph graph;
  private String room, difficulty;
  private long started, lastSample;
  private boolean stopping;
  private static Object field(Object target, String name) throws Exception {
    Field value = target.getClass().getDeclaredField(name);
    value.setAccessible(true);
    return value.get(target);
  }
  public void onEnable() {
    try {
      room = new String(Files.readAllBytes(Paths.get("performance-room.txt")), StandardCharsets.UTF_8).trim();
      difficulty = new String(Files.readAllBytes(Paths.get("difficulty.txt")), StandardCharsets.UTF_8).trim();
    } catch (Exception error) { throw new IllegalStateException(error); }
    new BukkitRunnable() {
      public void run() {
        try { step(); }
        catch (Throwable error) { error.printStackTrace(); Bukkit.shutdown(); cancel(); }
      }
    }.runTaskTimer(this, 20, 20);
  }
  private void step() throws Exception {
    if (factory == null) {
      Object plugin = Bukkit.getPluginManager().getPlugin("Zombies");
      Object runtime = field(plugin, "runtime");
      if (runtime == null) return;
      factory = (BukkitArenaFactory) field(runtime, "factory");
    }
    if (stopping) { if (factory.drained()) Bukkit.shutdown(); return; }
    if (Files.exists(Paths.get("performance-stop.flag")) || started > 0 && System.currentTimeMillis() - started > 150000) {
      factory.stop(); stopping = true; return;
    }
    Optional<BukkitArenaGraph> candidate = factory.graph(room);
    if (!candidate.isPresent() || !candidate.get().ready()) return;
    graph = candidate.get();
    for (String name : Arrays.asList("PrisonProbeA", "PrisonProbeB", "PrisonProbeC", "PrisonProbeD")) {
      Player player = Bukkit.getPlayerExact(name);
      if (player != null && player.getTicksLived() > 60 && !graph.loop().flow().roster().contains(player.getUniqueId())) {
        player.setOp(true);
        Bukkit.dispatchCommand(player, "zombies join " + room);
      }
    }
    MatchStateMachine.State state = graph.loop().flow().state();
    if (state == MatchStateMachine.State.WAITING || state == MatchStateMachine.State.COUNTDOWN)
      graph.loop().flow().difficulty(graph.loop().flow().leader(), difficulty);
    if (state != MatchStateMachine.State.ROUND_ACTIVE) return;
    if (started == 0) {
      for (String region : graph.loop().profile().spatial.regions.keySet()) {
        graph.doors().unlockAutomatically(region);
        graph.regions().unlock(region);
      }
      for (PlayerSession player : graph.life().players()) {
        Field invulnerable = PlayerSession.class.getDeclaredField("invulnerableUntil");
        invulnerable.setAccessible(true);
        invulnerable.setLong(player, Long.MAX_VALUE);
        if (Files.exists(Paths.get("performance-fire.flag")))
          player.loadout.replaceWeapon(1, new WeaponInstance(UUID.randomUUID(),
              graph.loop().profile().weapons.get("rifle"), 1));
      }
      graph.loop().skipToRound(25);
      started = System.currentTimeMillis();
      Files.write(Paths.get("performance-ready.txt"), (room + " " + difficulty).getBytes(StandardCharsets.UTF_8));
    }
    if (System.currentTimeMillis() - lastSample < 1000) return;
    lastSample = System.currentTimeMillis();
    if (Files.exists(Paths.get("performance-fire.flag"))) {
      for (PlayerSession player : graph.life().players()) {
        player.loadout.weapon(1).refill();
        JsonObject plan = new JsonObject();
        plan.addProperty("enabled", true);
        plan.addProperty("weapon", "rifle");
        plan.addProperty("interval_seconds", .12);
        plan.addProperty("held_slot", 1);
        JsonArray target = new JsonArray();
        target.add(player.feet().x); target.add(player.feet().y + 50); target.add(player.feet().z);
        plan.add("target", target);
        Path path = Paths.get("combat-" + Bukkit.getPlayer(player.id).getName() + "-plan.json");
        Path temporary = Paths.get(path.toString() + ".next");
        Files.write(temporary, plan.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      }
    }
    long[] ticks = MinecraftServer.getServer().h.clone();
    Arrays.sort(ticks);
    double sum = 0;
    for (long tick : ticks) sum += tick / 1000000.0;
    JsonObject sample = new JsonObject();
    sample.addProperty("elapsed_ms", lastSample - started);
    sample.addProperty("room", room);
    sample.addProperty("difficulty", difficulty);
    sample.addProperty("players", graph.life().players().size());
    sample.addProperty("hostiles", graph.combat().mobs().hostiles().size());
    sample.addProperty("entities", graph.world().world().getEntities().size());
    sample.addProperty("mean_mspt", sum / ticks.length);
    sample.addProperty("p95_mspt", ticks[(int) (ticks.length * .95)] / 1000000.0);
    sample.addProperty("max_mspt", ticks[ticks.length - 1] / 1000000.0);
    sample.addProperty("tps_1m", MinecraftServer.getServer().recentTps[0]);
    sample.addProperty("heap_bytes", Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
    Object output = field(((BukkitArenaViewers) field(graph.displays(), "viewers")).output(), "output");
    int events = 0, pending = 0;
    for (Object scope : ((Map<?, ?>) field(output, "scopes")).values()) {
      events += ((Map<?, ?>) field(scope, "events")).size();
      try { pending += ((Set<?>) field(scope, "pending")).size(); }
      catch (NoSuchFieldException oldVersion) { pending = -1; }
    }
    sample.addProperty("event_history", events);
    sample.addProperty("pending_receipts", pending);
    Files.write(Paths.get("performance-samples.jsonl"), (sample + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }
}

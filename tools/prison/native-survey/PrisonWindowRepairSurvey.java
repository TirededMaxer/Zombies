import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.Hostile;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitCollisionWorld;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Native block writes and production repair transactions with explicit logical actor fixtures. */
final class PrisonWindowRepairSurvey {
  static void start(JavaPlugin plugin, BukkitCollisionWorld world) throws Exception {
    Path source = Paths.get("process-fixture-profile");
    ProfileSnapshot profile = new DefinitionCompiler(path -> Files.newInputStream(source.resolve(path)))
        .compile("profiles/prison_v1/profile-manifest.json");
    RegionGraph regions = new RegionGraph(profile.spatial, world);
    for (String region : profile.spatial.regions.keySet()) regions.unlock(region);
    WindowService windows = new WindowService(profile, world, regions);
    List<SpatialDefinition.Window> cases = new ArrayList<>(profile.spatial.windows.values());
    JsonArray observations = new JsonArray();
    new BukkitRunnable() {
      int index, elapsed;
      long tick;
      boolean repairing;
      PlayerSession actor;
      Hostile breaker;
      JsonObject row;

      private void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
      }

      public void run() {
        try {
          if (index == cases.size()) {
            JsonObject result = new JsonObject();
            result.addProperty("status", "native_window_break_repair_passed");
            result.addProperty("profile_revision", profile.revision);
            result.addProperty("cases", observations.size());
            result.addProperty("actor_scope", "Logical ALIVE/sneaking player and hostile fixtures at declared anchors. Actual Bukkit world, compiled Prison profile, WindowService block writes, timers and wallet transactions. Player network input and hostile navigation covered separately.");
            result.add("observations", observations);
            Files.write(Paths.get("native-window-repair-result.json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(result).getBytes(StandardCharsets.UTF_8));
            cancel();
            Bukkit.shutdown();
            return;
          }
          SpatialDefinition.Window window = cases.get(index);
          if (actor == null) {
            for (LegacyBlockState board : window.boards)
              check(world.readBlock(board.position).equals(board), "Changed initial board " + window.id);
            actor = new PlayerSession(new UUID(0, index + 1), window.landing, new PlayerRules(profile), tick);
            actor.setSneaking(true);
            Vec3 anchor = window.breakAnchor;
            breaker = new Hostile(index + 1, profile.mobs.get("Zombie"),
                profile.attributes("Zombie", "normal", 1, 1), false, anchor,
                new Bounds(anchor.subtract(new Vec3(.3, 0, .3)), anchor.add(new Vec3(.3, 1.95, .3))));
            check(windows.continueBreak(window.id, breaker.id, anchor) == ReasonCode.OK, "Break claim rejected");
            row = new JsonObject();
            row.addProperty("window", window.id);
            row.addProperty("boards", window.boards.size());
            elapsed = 0;
            repairing = false;
          }
          if (!repairing) {
            windows.breaks(tick++, Collections.singletonMap(breaker.id, breaker),
                Collections.singletonMap(breaker.id, window.breakAnchor), id -> true);
            if (windows.allMissing(window.id)) {
              List<WindowService.BreakEvent> events = windows.drainBreakEvents();
              check(events.size() == window.boards.size(), "Wrong break event count");
              for (LegacyBlockState board : window.boards)
                check(world.readBlock(board.position).equals(board.air()), "Board not removed");
              row.addProperty("break_ticks", elapsed + 1);
              check(windows.claimRepair(window.id, actor, Collections.emptyList()) == ReasonCode.OK, "Repair claim rejected");
              repairing = true;
              elapsed = -1;
            }
          } else {
            windows.repairs(tick++, Collections.emptyMap(), Collections.singletonMap(actor.id, actor), false);
            if (windows.missing(window.id) == 0) {
              List<WindowService.RepairEvent> events = windows.drainEvents();
              int gold = profile.document("economy-adopted").getAsJsonObject("repair").get("gold_per_board").getAsInt();
              check(events.size() == window.boards.size(), "Wrong repair event count");
              check(actor.wallet.balance() == (long) gold * window.boards.size(), "Wrong repair reward");
              check(events.get(events.size() - 1).fullWindow, "Missing completed window event");
              for (LegacyBlockState board : window.boards)
                check(world.readBlock(board.position).equals(board), "Board restore mismatch");
              check(windows.claimRepair(window.id, actor, Collections.emptyList()) == ReasonCode.NO_MISSING_BOARD, "Full window reward can repeat");
              row.addProperty("repair_ticks", elapsed + 1);
              row.addProperty("gold", actor.wallet.balance());
              row.addProperty("native_blocks_restored", true);
              observations.add(row);
              plugin.getLogger().info("WINDOW REPAIR " + (++index) + "/" + cases.size() + " " + window.id);
              actor = null;
            }
          }
          if (++elapsed > 1000) throw new IllegalStateException("Window fixture timed out " + window.id);
        } catch (Throwable failure) {
          cancel();
          failure.printStackTrace();
          try {
            Files.write(Paths.get("native-survey-failed.txt"), Collections.singleton(failure.toString()), StandardCharsets.UTF_8);
          } catch (Exception ignored) { }
          Bukkit.shutdown();
        }
      }
    }.runTaskTimer(plugin, 1, 1);
  }
}

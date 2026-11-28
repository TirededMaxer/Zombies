package io.github.tirededmaxer.zombies;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.bootstrap.RuntimeConfiguration;
import io.github.tirededmaxer.zombies.definition.DefinitionSource;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.definition.ProfileCatalog;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitRecoveryManager;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.BukkitZombiesRuntime;
import io.github.tirededmaxer.zombies.presentation.TextCatalog;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/** Recovery-first production bootstrap for the fixed native server and adopted profile. */
public final class ZombiesPlugin extends JavaPlugin {
  private ProfileSnapshot profile;
  private ProfileCatalog profiles;
  private RuntimeConfiguration configuration;
  private TextCatalog texts;
  private BukkitRecoveryManager recovery;
  private BukkitZombiesRuntime runtime;

  @Override
  public void onEnable() {
    try {
      String runtimePackage = getServer().getClass().getPackage().getName();
      if (!runtimePackage.endsWith(".v1_8_R3")) {
        throw new IllegalStateException(
            "Unsupported server: " + runtimePackage + "; requires v1_8_R3");
      }
      // Asset recovery depends on the fixed native adapter, not on gameplay/content/ProtocolLib.
      recovery = new BukkitRecoveryManager(this, () -> configuration, () -> texts);
      profiles = ProfileCatalog.compile(DefinitionSource.classpath(getClassLoader()));
      ProfileSnapshot compiled = profiles.require("dead_end_v1").profile;
      profile = compiled;
      texts = new TextCatalog(compiled);
      saveDefaultConfig();
      JsonObject json = BukkitZombiesRuntime.configJson(getConfig());
      RuntimeConfiguration parsed = new RuntimeConfiguration(json, profiles);
      configuration = parsed;
      Plugin protocol = getServer().getPluginManager().getPlugin("ProtocolLib");
      if (protocol == null
          || !protocol.isEnabled()
          || !"4.8.0".equals(protocol.getDescription().getVersion()))
        getLogger()
            .warning(
                "Gameplay unavailable: ProtocolLib 4.8.0 is required; original recovery remains"
                    + " enabled.");
      getLogger()
          .info(
              "Compiled "
                  + compiled.id
                  + " revision "
                  + compiled.revision
                  + "; maps=" + profiles.maps().size());
      getLogger()
          .info("Original recovery enabled; configure a safe lobby with /zombies admin setlobby.");
      installRuntime();
    } catch (RuntimeException | IOException error) {
      getLogger().log(Level.SEVERE, "Zombies startup validation failed", error);
      if (recovery == null) getServer().getPluginManager().disablePlugin(this);
      else getLogger().severe("Gameplay disabled; original-state recovery remains available.");
      if (recovery != null && profile != null && texts != null && runtime == null) {
        try {
          // Invalid operator configuration remains on disk; recovery/admin commands use the
          // packaged null-lobby default until an explicit valid reload succeeds.
          try (InputStreamReader reader =
              new InputStreamReader(getResource("config.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration fallback = YamlConfiguration.loadConfiguration(reader);
            configuration =
                new RuntimeConfiguration(BukkitZombiesRuntime.configJson(fallback), profiles);
          }
          installRuntime();
        } catch (RuntimeException | IOException fallbackFailure) {
          getLogger()
              .log(Level.SEVERE, "Could not install recovery-only command entry", fallbackFailure);
        }
      }
    }
  }

  private void installRuntime() {
    runtime =
        new BukkitZombiesRuntime(
            this,
            recovery,
            () -> profile,
            () -> configuration,
            (nextProfile, nextConfig) -> {
              profile = nextProfile;
              configuration = nextConfig;
              profiles = nextConfig.profiles;
              texts = new TextCatalog(nextProfile);
              reloadConfig();
            });
  }

  public ProfileSnapshot profile() {
    return profile;
  }

  public RuntimeConfiguration runtimeConfiguration() {
    return configuration;
  }

  /** Server-thread query for lobby/game integrations, including pending room admissions. */
  public boolean ownsPlayer(java.util.UUID player) {
    return runtime != null && runtime.ownsPlayer(player);
  }

  @Override
  public void onDisable() {
    if (runtime != null) runtime.beginShutdown();
    if (recovery != null) {
      recovery.close();
      recovery = null;
    }
    if (runtime != null) {
      runtime.close();
      runtime = null;
    }
    texts = null;
    configuration = null;
    profile = null;
    getLogger().info("Zombies disabled.");
  }
}

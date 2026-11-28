package io.github.tirededmaxer.zombies.definition;

/** Standalone packaged-map check; does not load Bukkit or start Minecraft. */
public final class ProfileCheck {
  private ProfileCheck() {}

  public static void main(String[] args) throws java.io.IOException {
    ProfileCatalog catalog = ProfileCatalog.compile(
        DefinitionSource.classpath(ProfileCheck.class.getClassLoader()));
    for (ProfileCatalog.MapProfile map : catalog.maps()) {
      ProfileSnapshot p = map.profile;
      int waves = 0, levels = 0, rounds = 0;
      for (WeaponDefinition weapon : p.weapons.values()) levels += weapon.levels.size();
      for (java.util.List<RoundDefinition> difficulty : p.rounds.values()) {
        rounds += difficulty.size();
        for (RoundDefinition round : difficulty) waves += round.waves.size();
      }
      System.out.println("profile=" + p.id + " revision=" + p.revision + " weapons="
          + p.weapons.size() + " levels=" + levels + " mobs=" + p.mobs.size()
          + " rounds=" + rounds + " waves=" + waves);
    }
  }
}

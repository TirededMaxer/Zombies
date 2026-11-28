package io.github.tirededmaxer.zombies.core;

/** Public map identities; room IDs are operator configuration, never map selections. */
public enum GameMap {
  DEAD_END("dead_end_v1", "map.dead_end", 11),
  BAD_BLOOD("bad_blood_v1", "map.bad_blood", 13),
  PRISON("prison_v1", "map.prison", 15);

  public final String profileId, textKey;
  public final int slot;

  GameMap(String profileId, String textKey, int slot) {
    this.profileId = profileId;
    this.textKey = textKey;
    this.slot = slot;
  }

  public static GameMap forProfile(String id) {
    for (GameMap map : values()) if (map.profileId.equals(id)) return map;
    throw new IllegalArgumentException("Unknown game map " + id);
  }

  public boolean released() {
    return true;
  }
}

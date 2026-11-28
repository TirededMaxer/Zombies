package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.persistence.BinarySnapshot;
import java.io.IOException;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** Complete fixed-version scoreboard data. Never mutates a shared original scoreboard. */
public final class NativeScoreboardSnapshot {
  private NativeScoreboardSnapshot() {}

  public static JsonObject capture(Scoreboard board) throws IOException {
    NBTTagCompound data = snapshot(board);
    // Validate unsupported third-party criteria/fields at capture, before accepting an asset.
    restore(data);
    JsonObject result = new JsonObject();
    result.addProperty("schemaVersion", 1);
    result.addProperty("platform", "v1_8_R3");
    result.add("nbt", NativePlayerAssets.encodeCompound(data).toJson());
    return result;
  }

  public static Scoreboard restore(JsonObject json) throws IOException {
    try {
      if (!json.keySet().equals(new HashSet<>(Arrays.asList("schemaVersion", "platform", "nbt")))
          || !json.get("schemaVersion").isJsonPrimitive()
          || !json.getAsJsonPrimitive("schemaVersion").isNumber()
          || !json.get("schemaVersion").getAsBigDecimal().equals(java.math.BigDecimal.ONE)
          || !json.get("platform").isJsonPrimitive()
          || !json.getAsJsonPrimitive("platform").isString()
          || !"v1_8_R3".equals(json.get("platform").getAsString()))
        throw new IOException("Unsupported native scoreboard envelope");
      return restore(
          NativePlayerAssets.decodeCompound(BinarySnapshot.fromJson(json.getAsJsonObject("nbt"))));
    } catch (RuntimeException error) {
      throw new IOException("Invalid native scoreboard snapshot", error);
    }
  }

  public static NBTTagCompound snapshot(Scoreboard board) {
    Objects.requireNonNull(board);
    NBTTagCompound data = new NBTTagCompound();
    NBTTagList objectives = new NBTTagList(), scores = new NBTTagList(), teams = new NBTTagList();
    List<ScoreboardObjective> ordered = new ArrayList<>(board.getObjectives());
    ordered.sort(Comparator.comparing(ScoreboardObjective::getName));
    for (ScoreboardObjective objective : ordered) {
      NBTTagCompound item = new NBTTagCompound();
      item.setString("Name", objective.getName());
      item.setString("Criteria", objective.getCriteria().getName());
      item.setString("DisplayName", objective.getDisplayName());
      item.setString("RenderType", objective.e().name());
      objectives.add(item);
      List<ScoreboardScore> values = new ArrayList<>(board.getScoresForObjective(objective));
      values.sort(Comparator.comparing(ScoreboardScore::getPlayerName));
      for (ScoreboardScore score : values) {
        NBTTagCompound value = new NBTTagCompound();
        value.setString("Objective", objective.getName());
        value.setString("Entry", score.getPlayerName());
        value.setInt("Score", score.getScore());
        value.setBoolean("Locked", score.g());
        scores.add(value);
      }
    }
    NBTTagCompound slots = new NBTTagCompound();
    for (int i = 0; i < 19; i++) {
      ScoreboardObjective objective = board.getObjectiveForSlot(i);
      if (objective != null) slots.setString("slot_" + i, objective.getName());
    }
    List<ScoreboardTeam> orderedTeams = new ArrayList<>(board.getTeams());
    orderedTeams.sort(Comparator.comparing(ScoreboardTeam::getName));
    for (ScoreboardTeam team : orderedTeams) {
      NBTTagCompound item = new NBTTagCompound();
      item.setString("Name", team.getName());
      item.setString("DisplayName", team.getDisplayName());
      item.setString("Prefix", team.getPrefix());
      item.setString("Suffix", team.getSuffix());
      item.setBoolean("FriendlyFire", team.allowFriendlyFire());
      item.setBoolean("FriendlyInvisibles", team.canSeeFriendlyInvisibles());
      item.setString("NameTagVisibility", team.getNameTagVisibility().name());
      item.setString("DeathMessageVisibility", team.j().name());
      item.setString("Color", team.l().name());
      NBTTagList entries = new NBTTagList();
      for (String entry : new TreeSet<>(team.getPlayerNameSet()))
        entries.add(new NBTTagString(entry));
      item.set("Entries", entries);
      teams.add(item);
    }
    data.set("Objectives", objectives);
    data.set("Scores", scores);
    data.set("DisplaySlots", slots);
    data.set("Teams", teams);
    return data;
  }

  /** Builds a private candidate; malformed data can never partially change a live shared board. */
  public static Scoreboard restore(NBTTagCompound data) throws IOException {
    return restore(data, new Scoreboard());
  }

  /** Only an unpublished fresh board may be populated, after complete detached validation. */
  public static void populateEmpty(Scoreboard target, JsonObject snapshot) throws IOException {
    Scoreboard candidate = restore(snapshot);
    if (!target.getObjectives().isEmpty()
        || !target.getScores().isEmpty()
        || !target.getTeams().isEmpty())
      throw new IOException("Cannot populate an existing/shared scoreboard");
    for (int i = 0; i < 19; i++)
      if (target.getObjectiveForSlot(i) != null)
        throw new IOException("Cannot populate an existing display slot");
    restore(snapshot(candidate), target);
  }

  private static Scoreboard restore(NBTTagCompound data, Scoreboard board) throws IOException {
    try {
      keys(data, "Objectives", "Scores", "DisplaySlots", "Teams");
      for (NBTTagCompound item : compounds(data, "Objectives")) {
        keys(item, "Name", "Criteria", "DisplayName", "RenderType");
        String name = text(item, "Name", 16), criterion = text(item, "Criteria", 256);
        IScoreboardCriteria criteria = IScoreboardCriteria.criteria.get(criterion);
        if (criteria == null)
          throw new IOException("Unavailable scoreboard criterion: " + criterion);
        ScoreboardObjective objective = board.registerObjective(name, criteria);
        objective.setDisplayName(text(item, "DisplayName", 32767));
        objective.a(
            IScoreboardCriteria.EnumScoreboardHealthDisplay.valueOf(text(item, "RenderType", 32)));
      }
      Set<String> pairs = new HashSet<>();
      for (NBTTagCompound item : compounds(data, "Scores")) {
        keys(item, "Objective", "Entry", "Score", "Locked");
        String name = text(item, "Objective", 16), entry = text(item, "Entry", 40);
        ScoreboardObjective objective = board.getObjective(name);
        if (objective == null || !pairs.add(name + '\0' + entry))
          throw new IOException("Invalid/duplicate scoreboard score");
        type(item, "Score", 3);
        ScoreboardScore score = board.getPlayerScoreForObjective(entry, objective);
        score.setScore(
            item.getInt("Score")); // Native setter also restores read-only health scores.
        score.a(bool(item, "Locked"));
      }
      type(data, "DisplaySlots", 10);
      NBTTagCompound slots = data.getCompound("DisplaySlots");
      for (String slot : slots.c()) {
        int index = -1;
        for (int i = 0; i < 19; i++) if (slot.equals("slot_" + i)) index = i;
        if (index < 0) throw new IOException("Unknown scoreboard display slot");
        ScoreboardObjective objective = board.getObjective(text(slots, slot, 16));
        if (objective == null) throw new IOException("Display references unknown objective");
        board.setDisplaySlot(index, objective);
      }
      Set<String> memberships = new HashSet<>();
      for (NBTTagCompound item : compounds(data, "Teams")) {
        keys(
            item,
            "Name",
            "DisplayName",
            "Prefix",
            "Suffix",
            "FriendlyFire",
            "FriendlyInvisibles",
            "NameTagVisibility",
            "DeathMessageVisibility",
            "Color",
            "Entries");
        ScoreboardTeam team = board.createTeam(text(item, "Name", 16));
        team.setDisplayName(text(item, "DisplayName", 32767));
        team.setPrefix(text(item, "Prefix", 32767));
        team.setSuffix(text(item, "Suffix", 32767));
        team.setAllowFriendlyFire(bool(item, "FriendlyFire"));
        team.setCanSeeFriendlyInvisibles(bool(item, "FriendlyInvisibles"));
        team.setNameTagVisibility(
            ScoreboardTeamBase.EnumNameTagVisibility.valueOf(text(item, "NameTagVisibility", 32)));
        team.b(
            ScoreboardTeamBase.EnumNameTagVisibility.valueOf(
                text(item, "DeathMessageVisibility", 32)));
        team.a(EnumChatFormat.valueOf(text(item, "Color", 32)));
        NBTTagList entries = list(item, "Entries", 8);
        for (int i = 0; i < entries.size(); i++) {
          String entry = entries.getString(i);
          if (entry.length() > 40 || !memberships.add(entry))
            throw new IOException("Invalid/duplicate team membership");
          if (!board.addPlayerToTeam(entry, team.getName()))
            throw new IOException("Team membership refused");
        }
      }
      return board;
    } catch (RuntimeException error) {
      throw new IOException("Invalid native scoreboard data", error);
    }
  }

  private static List<NBTTagCompound> compounds(NBTTagCompound root, String key)
      throws IOException {
    NBTTagList list = list(root, key, 10);
    List<NBTTagCompound> values = new ArrayList<>();
    for (int i = 0; i < list.size(); i++) values.add(list.get(i));
    return values;
  }

  private static NBTTagList list(NBTTagCompound root, String key, int elementType)
      throws IOException {
    type(root, key, 9);
    NBTTagList list = (NBTTagList) root.get(key);
    if (!list.isEmpty() && list.f() != elementType)
      throw new IOException("Wrong scoreboard list element type: " + key);
    return list;
  }

  private static void keys(NBTTagCompound root, String... keys) throws IOException {
    if (!root.c().equals(new HashSet<>(Arrays.asList(keys))))
      throw new IOException("Unknown/missing scoreboard fields");
  }

  private static void type(NBTTagCompound root, String key, int type) throws IOException {
    if (!root.hasKeyOfType(key, type)) throw new IOException("Wrong scoreboard field type: " + key);
  }

  private static String text(NBTTagCompound root, String key, int max) throws IOException {
    type(root, key, 8);
    String value = root.getString(key);
    if (value.length() > max || value.indexOf('\0') >= 0)
      throw new IOException("Invalid scoreboard text: " + key);
    return value;
  }

  private static boolean bool(NBTTagCompound root, String key) throws IOException {
    type(root, key, 1);
    byte value = root.getByte(key);
    if (value != 0 && value != 1) throw new IOException("Invalid scoreboard boolean: " + key);
    return value == 1;
  }
}

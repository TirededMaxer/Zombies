package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeScoreboardSnapshot;
import java.io.IOException;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Real native data classes only; creates no server, world or player connection. */
public class NativeScoreboardTest {
  private Scoreboard fixture() {
    Scoreboard board = new Scoreboard();
    ScoreboardObjective health = board.registerObjective("hearts", IScoreboardCriteria.g);
    health.setDisplayName("§c外部生命值");
    health.a(IScoreboardCriteria.EnumScoreboardHealthDisplay.HEARTS);
    ScoreboardObjective dummy = board.registerObjective("counter", IScoreboardCriteria.b);
    dummy.setDisplayName("§b外部数据");
    board.getPlayerScoreForObjective("§a中文条目", health).setScore(37);
    ScoreboardScore score = board.getPlayerScoreForObjective("negative", dummy);
    score.setScore(Integer.MIN_VALUE);
    score.a(true);
    for (int i = 0; i < 19; i++) board.setDisplaySlot(i, i % 2 == 0 ? health : dummy);
    ScoreboardTeam team = board.createTeam("external");
    team.setDisplayName("外部队伍");
    team.setPrefix("§9前缀");
    team.setSuffix("§r后缀");
    team.setAllowFriendlyFire(false);
    team.setCanSeeFriendlyInvisibles(false);
    team.setNameTagVisibility(ScoreboardTeamBase.EnumNameTagVisibility.HIDE_FOR_OTHER_TEAMS);
    team.b(ScoreboardTeamBase.EnumNameTagVisibility.NEVER);
    team.a(EnumChatFormat.AQUA);
    board.addPlayerToTeam("member", team.getName());
    board.addPlayerToTeam("team-only-entry", team.getName());
    return board;
  }

  @Test
  public void fullRoundTripPreservesNineteenSlotsReadonlyScoresAndTeamFlags() throws Exception {
    Scoreboard original = fixture();
    JsonObject stored = NativeScoreboardSnapshot.capture(original);
    Scoreboard restored = NativeScoreboardSnapshot.restore(stored);
    assertEquals(
        NativeScoreboardSnapshot.snapshot(original), NativeScoreboardSnapshot.snapshot(restored));
    assertTrue(restored.getObjective("hearts").getCriteria().isReadOnly());
    assertEquals(
        37,
        restored.getPlayerScoreForObjective("§a中文条目", restored.getObjective("hearts")).getScore());
    assertTrue(
        restored.getPlayerScoreForObjective("negative", restored.getObjective("counter")).g());
    assertEquals(EnumChatFormat.AQUA, restored.getTeam("external").l());
    assertEquals(ScoreboardTeamBase.EnumNameTagVisibility.NEVER, restored.getTeam("external").j());
    for (int i = 0; i < 19; i++)
      assertEquals(
          original.getObjectiveForSlot(i).getName(), restored.getObjectiveForSlot(i).getName());
    assertNull(restored.getObjective("invented"));
    assertEquals(
        2, restored.getScores().size()); // A team-only entry must not create a phantom score.
  }

  @Test
  public void captureIsDetachedAndReconstructionNeverRewindsSharedOriginal() throws Exception {
    Scoreboard original = fixture();
    JsonObject stored = NativeScoreboardSnapshot.capture(original);
    original.getTeam("external").setPrefix("later-external-change");
    Scoreboard restored = NativeScoreboardSnapshot.restore(stored);
    restored.getTeam("external").setPrefix("private-change");
    assertEquals("later-external-change", original.getTeam("external").getPrefix());
    assertEquals("§9前缀", NativeScoreboardSnapshot.restore(stored).getTeam("external").getPrefix());
  }

  @Test
  public void missingCriterionBadRenderAndUnknownDisplayCannotSilentlyBecomeDummy()
      throws Exception {
    NBTTagCompound data = NativeScoreboardSnapshot.snapshot(fixture());
    data.getList("Objectives", 10).get(0).setString("Criteria", "third.party.missing");
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    data.getList("Objectives", 10).get(0).setString("RenderType", "invented");
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    data.getCompound("DisplaySlots").setString("slot_19", "hearts");
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    data.getCompound("DisplaySlots").setString("slot_18", "missing");
    refuse(data);
  }

  @Test
  public void duplicateScoresMembershipAndNamesAreRejectedInsteadOfOverwriting() throws Exception {
    NBTTagCompound data = NativeScoreboardSnapshot.snapshot(fixture());
    NBTTagList scores = data.getList("Scores", 10);
    scores.add(scores.get(0).clone());
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    NBTTagList entries = data.getList("Teams", 10).get(0).getList("Entries", 8);
    entries.add(new NBTTagString("member"));
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    NBTTagList objectives = data.getList("Objectives", 10);
    objectives.add(objectives.get(0).clone());
    refuse(data);
  }

  @Test
  public void wrongNBTTypeUnknownFieldAndNonBooleanFlagCannotUseNativeDefaults() throws Exception {
    NBTTagCompound data = NativeScoreboardSnapshot.snapshot(fixture());
    data.setString("Scores", "wrong list type");
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    data.getList("Scores", 10).get(0).setString("Score", "37");
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    data.getList("Teams", 10).get(0).setByte("FriendlyFire", (byte) 2);
    refuse(data);
    data = NativeScoreboardSnapshot.snapshot(fixture());
    data.setString("future-field", "unknown");
    refuse(data);
  }

  @Test
  public void emptyBoardRoundTripsAndFutureEnvelopeOrTamperedHashIsRejected() throws Exception {
    JsonObject snapshot = NativeScoreboardSnapshot.capture(new Scoreboard());
    assertTrue(NativeScoreboardSnapshot.restore(snapshot).getObjectives().isEmpty());
    JsonObject future = snapshot.deepCopy();
    future.addProperty("schemaVersion", 2);
    refuse(future);
    JsonObject wrongType = snapshot.deepCopy();
    wrongType.addProperty("schemaVersion", "1");
    refuse(wrongType);
    snapshot.getAsJsonObject("nbt").addProperty("sha256", "corrupt");
    refuse(snapshot);
  }

  private void refuse(NBTTagCompound data) throws Exception {
    try {
      NativeScoreboardSnapshot.restore(data);
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void populatePrivatePlatformCandidatePreservesScoresAndRefusesSharedBoards()
      throws Exception {
    JsonObject saved = NativeScoreboardSnapshot.capture(fixture());
    Scoreboard target = new Scoreboard();
    NativeScoreboardSnapshot.populateEmpty(target, saved);
    assertEquals(
        NativeScoreboardSnapshot.snapshot(fixture()), NativeScoreboardSnapshot.snapshot(target));
    target.getTeam("external").setPrefix("external-update");
    try {
      NativeScoreboardSnapshot.populateEmpty(target, saved);
      fail();
    } catch (IOException expected) {
    }
    assertEquals("external-update", target.getTeam("external").getPrefix());
  }

  private void refuse(JsonObject data) throws Exception {
    try {
      NativeScoreboardSnapshot.restore(data);
      fail();
    } catch (IOException expected) {
    }
  }
}

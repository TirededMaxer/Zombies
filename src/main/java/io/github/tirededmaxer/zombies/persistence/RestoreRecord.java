package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.core.Checks;
import java.util.*;

/** Durable original ownership. Restoring never replaces the captured original. */
public final class RestoreRecord {
  public enum Stage {
    SNAPSHOT_DURABLE,
    ARENA_BOUND,
    RESTORE_PENDING,
    RESTORE_APPLIED,
    PLAYERDATA_SAVED,
    RESTORED_DURABLE,
    RELEASED
  }

  public final UUID playerId, matchId, restoreId;
  public final PlayerSnapshot original;
  public final Stage stage;
  public final boolean rejoinEligible;
  public final long storageRevision;

  public RestoreRecord(UUID playerId, UUID matchId, PlayerSnapshot original) {
    this(playerId, matchId, original, Stage.SNAPSHOT_DURABLE, true, 0);
  }

  private RestoreRecord(
      UUID player,
      UUID match,
      PlayerSnapshot original,
      Stage stage,
      boolean eligible,
      long revision) {
    playerId = Objects.requireNonNull(player);
    matchId = Objects.requireNonNull(match);
    this.original = Objects.requireNonNull(original);
    restoreId = original.restoreId;
    this.stage = Objects.requireNonNull(stage);
    rejoinEligible = eligible;
    Checks.require(revision >= 0, "Invalid storage revision");
    storageRevision = revision;
    Checks.require(
        stage.ordinal() < Stage.RESTORE_PENDING.ordinal() || !eligible,
        "Returning player cannot rejoin");
  }

  public RestoreRecord advance(Stage next) {
    Checks.require(next.ordinal() >= stage.ordinal(), "Restore stage cannot regress");
    Checks.require(next.ordinal() <= stage.ordinal() + 1, "Restore stage cannot skip saved proof");
    return new RestoreRecord(
        playerId,
        matchId,
        original,
        next,
        next.ordinal() < Stage.RESTORE_PENDING.ordinal() && rejoinEligible,
        storageRevision);
  }

  /** Recovery is an explicit new apply attempt, never a release of an old snapshot. */
  public RestoreRecord pending() {
    Checks.require(
        stage.ordinal() < Stage.RESTORED_DURABLE.ordinal(),
        "Durably restored asset cannot be replayed");
    return new RestoreRecord(
        playerId, matchId, original, Stage.RESTORE_PENDING, false, storageRevision);
  }

  RestoreRecord stored(long revision) {
    return new RestoreRecord(playerId, matchId, original, stage, rejoinEligible, revision);
  }

  JsonObject toJson() {
    JsonObject o = new JsonObject();
    o.addProperty("schemaVersion", 1);
    o.addProperty("playerId", playerId.toString());
    o.addProperty("matchId", matchId.toString());
    o.addProperty("restoreId", restoreId.toString());
    o.addProperty("stage", stage.name());
    o.addProperty("rejoinEligible", rejoinEligible);
    o.add("original", original.toJson());
    o.addProperty("originalSha256", original.sha256());
    return o;
  }

  static RestoreRecord fromJson(JsonObject o, long revision) {
    SnapshotJson.keys(
        o,
        "schemaVersion",
        "playerId",
        "matchId",
        "restoreId",
        "stage",
        "rejoinEligible",
        "original",
        "originalSha256");
    Checks.require(SnapshotJson.integer(o, "schemaVersion") == 1, "Unsupported restore schema");
    PlayerSnapshot original = PlayerSnapshot.fromJson(SnapshotJson.object(o, "original"));
    Checks.require(
        original.restoreId.equals(SnapshotJson.uuid(o, "restoreId")),
        "Restore ID differs from original");
    Checks.require(
        original.sha256().equals(SnapshotJson.text(o, "originalSha256")),
        "Original asset hash mismatch");
    return new RestoreRecord(
        SnapshotJson.uuid(o, "playerId"),
        SnapshotJson.uuid(o, "matchId"),
        original,
        Stage.valueOf(SnapshotJson.text(o, "stage")),
        SnapshotJson.bool(o, "rejoinEligible"),
        revision);
  }
}

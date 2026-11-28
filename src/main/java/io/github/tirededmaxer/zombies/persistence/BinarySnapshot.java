package io.github.tirededmaxer.zombies.persistence;

import com.google.gson.JsonObject;
import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.definition.DefinitionCompiler;
import java.util.*;

/** Immutable full native NBT bytes. The platform validates/decompresses their native type. */
public final class BinarySnapshot {
  public static final int MAX_BYTES = 2 * 1024 * 1024;
  private final byte[] bytes;
  public final String sha256;

  public BinarySnapshot(byte[] bytes) {
    Objects.requireNonNull(bytes);
    Checks.require(bytes.length > 0 && bytes.length <= MAX_BYTES, "Invalid binary asset length");
    this.bytes = bytes.clone();
    sha256 = DefinitionCompiler.sha256(this.bytes);
  }

  public byte[] bytes() {
    return bytes.clone();
  }

  public JsonObject toJson() {
    JsonObject object = new JsonObject();
    object.addProperty("base64", Base64.getEncoder().encodeToString(bytes));
    object.addProperty("sha256", sha256);
    return object;
  }

  public static BinarySnapshot fromJson(JsonObject object) {
    SnapshotJson.keys(object, "base64", "sha256");
    String encoded = SnapshotJson.text(object, "base64");
    Checks.require(encoded.length() <= 4 * ((MAX_BYTES + 2) / 3), "Oversized binary asset");
    byte[] bytes = Base64.getDecoder().decode(encoded);
    Checks.require(
        Base64.getEncoder().encodeToString(bytes).equals(encoded), "Noncanonical base64");
    BinarySnapshot result = new BinarySnapshot(bytes);
    Checks.require(
        result.sha256.equals(SnapshotJson.text(object, "sha256")), "Asset hash mismatch");
    return result;
  }
}

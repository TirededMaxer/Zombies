package io.github.tirededmaxer.zombies.world;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.definition.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class TemplateManifest {
  public static final class FileEntry {
    public final String path, sha256;
    public final long bytes;

    FileEntry(String path, String sha, long bytes) {
      this.path = path;
      sha256 = sha;
      this.bytes = bytes;
    }
  }

  public final String id, fingerprint;
  public final List<FileEntry> files;

  public TemplateManifest(InputStream input) throws IOException {
    byte[] content;
    try (InputStream in = input;
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      if (in == null) throw new FileNotFoundException("template-manifest.json");
      byte[] b = new byte[4096];
      int n;
      while ((n = in.read(b)) != -1) {
        out.write(b, 0, n);
        if (out.size() > 65536) throw new IOException("Manifest too large");
      }
      content = out.toByteArray();
    }
    JsonObject o =
        JsonParser.parseString(new String(content, StandardCharsets.UTF_8)).getAsJsonObject();
    if (o.get("schemaVersion").getAsInt() != 1)
      throw new IOException("Unsupported manifest schema");
    id = o.get("templateId").getAsString();
    List<FileEntry> entries = new ArrayList<>();
    Set<String> paths = new HashSet<>();
    for (JsonElement e : o.getAsJsonArray("files")) {
      JsonObject f = e.getAsJsonObject();
      String path = f.get("path").getAsString(), sha = f.get("sha256").getAsString();
      long bytes = f.get("bytes").getAsLong();
      if (!path.matches("level\\.dat|region/r\\.-?[0-9]+\\.-?[0-9]+\\.mca")
          || !paths.add(path)
          || !sha.matches("[0-9a-f]{64}")
          || bytes <= 0
          || bytes > 64 * 1024 * 1024) throw new IOException("Invalid manifest file " + path);
      entries.add(new FileEntry(path, sha, bytes));
    }
    if (entries.size() != 5)
      throw new IOException("Expected exact level.dat and four region files");
    files = Collections.unmodifiableList(entries);
    fingerprint = DefinitionCompiler.sha256(content);
  }
}

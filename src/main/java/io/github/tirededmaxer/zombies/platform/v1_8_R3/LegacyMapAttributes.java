package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import java.io.*;
import java.nio.file.*;
import java.nio.file.Path;
import net.minecraft.server.v1_8_R3.*;

/** Normalize only obsolete decoration attributes in an owned copy before native world loading. */
final class LegacyMapAttributes {
  static void prepare(Path ownedWorld) throws IOException {
    try (DirectoryStream<Path> files =
        Files.newDirectoryStream(ownedWorld.resolve("region"), "*.mca")) {
      for (Path file : files) {
        RegionFile region = new RegionFile(file.toFile());
        try {
          for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++) {
              if (!region.chunkExists(x, z)) continue;
              NBTTagCompound root;
              try (DataInputStream in = region.a(x, z)) {
                if (in == null) throw new IOException("Missing owned map chunk payload");
                root =
                    NBTCompressedStreamTools.a(
                        (DataInput) in, new NBTReadLimiter(16 * 1024 * 1024));
              }
              boolean changed = false;
              NBTTagList entities = root.getCompound("Level").getList("Entities", 10);
              for (int i = 0; i < entities.size(); i++) {
                NBTTagCompound entity = entities.get(i);
                if (!entity.getString("id").equals("ArmorStand")) continue;
                NBTTagList attributes = entity.getList("Attributes", 10);
                for (int j = attributes.size() - 1; j >= 0; j--) {
                  String name = attributes.get(j).getString("Name");
                  if (name.equals("generic.armor") || name.equals("generic.armorToughness")) {
                    attributes.a(j);
                    changed = true;
                  }
                }
              }
              if (changed)
                try (DataOutputStream out = region.b(x, z)) {
                  NBTCompressedStreamTools.a(root, (DataOutput) out);
                }
            }
        } finally {
          region.c();
        }
      }
    }
  }
}

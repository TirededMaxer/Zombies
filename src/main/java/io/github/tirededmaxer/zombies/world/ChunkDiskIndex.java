package io.github.tirededmaxer.zombies.world;

import java.io.*;
import java.nio.file.*;

/** Region-header validation. This checks disk existence, never generates or loads chunks. */
public final class ChunkDiskIndex {
  private final Path world;

  public ChunkDiskIndex(Path world) {
    this.world = world.toAbsolutePath().normalize();
  }

  public boolean contains(int x, int z) throws IOException {
    int rx = Math.floorDiv(x, 32), rz = Math.floorDiv(z, 32);
    Path file = world.resolve("region/r." + rx + "." + rz + ".mca");
    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(file))
      return false;
    try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
      if (in.length() < 8192) return false;
      in.seek(4L * (Math.floorMod(x, 32) + Math.floorMod(z, 32) * 32));
      int location = in.readInt(), sector = location >>> 8, count = location & 255;
      if (sector < 2 || count == 0 || (sector + (long) count) * 4096 > in.length()) return false;
      in.seek(sector * 4096L);
      int length = in.readInt();
      int compression = in.readUnsignedByte();
      return length > 1 && length <= count * 4096 - 4 && (compression == 1 || compression == 2);
    }
  }

  public void requireChunks(Iterable<ChunkPreloader.ChunkKey> required) throws IOException {
    for (ChunkPreloader.ChunkKey key : required)
      if (!contains(key.x, key.z))
        throw new IOException("Missing or corrupt required chunk " + key.x + "," + key.z);
  }
}

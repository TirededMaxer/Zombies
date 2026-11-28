import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;

/** Applies only the local multi-game integration to the provided official Alley 2.2.15 JAR. */
public final class PatchAlley {
  private static final String BRIDGE = "local/practicebridge/PracticeBridge";

  private static void playerGuard(MethodVisitor mv, int slot, boolean returnsBoolean) {
    mv.visitVarInsn(Opcodes.ALOAD, slot);
    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "isZombies", "(Lorg/bukkit/entity/Player;)Z", false);
    Label proceed = new Label(); mv.visitJumpInsn(Opcodes.IFEQ, proceed);
    if (returnsBoolean) mv.visitInsn(Opcodes.ICONST_0);
    mv.visitInsn(returnsBoolean ? Opcodes.IRETURN : Opcodes.RETURN);
    mv.visitLabel(proceed); mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
  }

  private static void participantGuard(MethodVisitor mv, int slot, boolean list) {
    mv.visitVarInsn(Opcodes.ALOAD, slot);
    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, list ? "pvpParticipants" : "pvpParticipant",
        list ? "(Ljava/util/List;)Z" : "(Ldev/revere/alley/feature/match/model/GameParticipant;)Z", false);
    Label proceed = new Label(); mv.visitJumpInsn(Opcodes.IFNE, proceed);
    mv.visitInsn(Opcodes.RETURN);
    mv.visitLabel(proceed); mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
  }

  private static boolean playerMutation(String name, String method) {
    return name.equals("dev/revere/alley/common/PlayerUtil") && method.equals("reset")
        || name.endsWith("/feature/spawn/internal/SpawnServiceImpl") && method.equals("teleportToSpawn")
        || name.endsWith("/feature/hotbar/internal/HotbarServiceImpl") && method.equals("applyHotbarItems")
        || name.endsWith("/library/menu/Menu") && method.equals("openMenu")
        || name.endsWith("/common/reflect/Reflection") && method.equals("sendPacket")
        || name.endsWith("/feature/queue/Queue") && method.equals("addPlayer")
        || name.endsWith("/feature/party/internal/PartyServiceImpl")
            && (method.equals("createParty") || method.equals("joinParty"))
        || name.endsWith("/feature/match/Match") && method.equals("addSpectator")
        || name.endsWith("/feature/ffa/internal/DefaultFFAMatch")
            && (method.equals("join") || method.equals("forceJoin"));
  }
  public static void main(String[] args) throws Exception {
    Path input = Paths.get(args[0]), classes = Paths.get(args[1]), output = Paths.get(args[2]);
    int[] changed = {0};
    try (ZipInputStream in = new ZipInputStream(Files.newInputStream(input));
         ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(output))) {
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        if (entry.isDirectory()) continue;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192]; int n;
        while ((n = in.read(chunk)) > 0) buffer.write(chunk, 0, n);
        byte[] bytes = buffer.toByteArray();
        Path replacement = classes.resolve(entry.getName());
        if (Files.isRegularFile(replacement)) bytes = Files.readAllBytes(replacement);
        else if (entry.getName().endsWith(".class") && entry.getName().startsWith("dev/revere/alley/")) {
          ClassReader reader = new ClassReader(bytes);
          ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
          final String name = reader.getClassName();
          reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
              MethodVisitor mv = super.visitMethod(access, method, descriptor, signature, exceptions);
              return new MethodVisitor(Opcodes.ASM9, mv) {
                public void visitCode() {
                  super.visitCode();
                  if (playerMutation(name, method) && descriptor.startsWith("(Lorg/bukkit/entity/Player;")
                      && descriptor.endsWith(")V")) {
                    playerGuard(mv, (access & Opcodes.ACC_STATIC) == 0 ? 1 : 0, false); changed[0]++;
                  }
                  if (name.endsWith("/feature/match/Match") && method.equals("pullPlayerIntoMatch")) {
                    playerGuard(mv, 1, true); changed[0]++;
                  }
                  if (name.endsWith("/feature/match/internal/MatchServiceImpl")) {
                    if (method.equals("createAndStartMatch")) {
                      if (descriptor.contains("Ljava/util/List;")) participantGuard(mv, 3, true);
                      else { participantGuard(mv, 3, false); participantGuard(mv, 4, false); }
                      changed[0]++;
                    } else if (method.equals("createTournamentMatch")) {
                      participantGuard(mv, 4, false); participantGuard(mv, 5, false); changed[0]++;
                    }
                  }
                  // Player.isBusy must include ownership by Zombies, before queue/duel checks.
                  if (name.endsWith("/core/profile/Profile") && method.equals("isBusy") && descriptor.equals("()Z")) {
                    visitVarInsn(Opcodes.ALOAD, 0);
                    visitFieldInsn(Opcodes.GETFIELD, name, "uuid", "Ljava/util/UUID;");
                    visitMethodInsn(Opcodes.INVOKESTATIC, "org/bukkit/Bukkit", "getPlayer", "(Ljava/util/UUID;)Lorg/bukkit/entity/Player;", false);
                    visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "busy", "(Lorg/bukkit/entity/Player;)Z", false);
                    Label proceed = new Label(); visitJumpInsn(Opcodes.IFEQ, proceed);
                    visitInsn(Opcodes.ICONST_1); visitInsn(Opcodes.IRETURN); visitLabel(proceed);
                    visitFrame(Opcodes.F_SAME, 0, null, 0, null); changed[0]++;
                  }
                  if (name.endsWith("/feature/music/internal/MusicServiceImpl") && method.equals("startMusic")) {
                    visitVarInsn(Opcodes.ALOAD, 1);
                    visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "isZombies", "(Lorg/bukkit/entity/Player;)Z", false);
                    Label proceed = new Label(); visitJumpInsn(Opcodes.IFEQ, proceed);
                    visitInsn(Opcodes.RETURN); visitLabel(proceed); visitFrame(Opcodes.F_SAME, 0, null, 0, null); changed[0]++;
                  }
                }
                public void visitInsn(int opcode) {
                  String arena = "Ldev/revere/alley/feature/arena/internal/types/StandAloneArena;";
                  if (opcode == Opcodes.ARETURN && name.endsWith("/arena/internal/types/StandAloneArena") && method.equals("createCopy")) {
                    visitVarInsn(Opcodes.ALOAD, 0);
                    visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "adjustCopy", "(" + arena + arena + ")" + arena, false);
                    changed[0]++;
                  }
                  if (opcode == Opcodes.ARETURN && name.endsWith("/arena/internal/ArenaServiceImpl") && method.equals("createTemporaryArenaCopy")) {
                    visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "readyCopy", "(" + arena + ")" + arena, false);
                    changed[0]++;
                  }
                  super.visitInsn(opcode);
                }
                public void visitMethodInsn(int op, String owner, String method, String desc, boolean itf) {
                  if (name.contains("/feature/kit/") && owner.equals("dev/revere/alley/feature/kit/Kit") && method.equals("addKitSetting")) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "copyKitSetting", "(Ldev/revere/alley/feature/kit/Kit;Ldev/revere/alley/feature/kit/setting/KitSetting;)V", false);
                    changed[0]++;
                    return;
                  }
                  super.visitMethodInsn(op, owner, method, desc, itf);
                  boolean worldCleanup = name.endsWith("/feature/match/task/other/ArrowRemovalTask")
                      || name.endsWith("/common/server/ServerEnvironmentImpl");
                  if (worldCleanup && method.equals("getWorlds") && desc.equals("()Ljava/util/List;")
                      && (owner.equals("org/bukkit/Bukkit") || owner.equals("org/bukkit/Server"))) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "pvpWorlds", "(Ljava/util/List;)Ljava/util/List;", false);
                    changed[0]++;
                  }
                  boolean presentation = name.contains("/visual/") || name.contains("/feature/visibility/") || name.contains("/feature/cosmetic/")
                      || name.equals("dev/revere/alley/feature/match/task/other/MatchPearlCooldownTask")
                      || name.endsWith("/common/server/ServerEnvironmentImpl");
                  if (!presentation || !method.equals("getOnlinePlayers") || !desc.equals("()Ljava/util/Collection;")) return;
                  if (owner.equals("org/bukkit/Bukkit") || owner.equals("org/bukkit/Server")) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "pvpPlayers", "(Ljava/util/Collection;)Ljava/util/Collection;", false);
                    changed[0]++;
                  }
                }
              };
            }
          }, 0);
          bytes = writer.toByteArray();
        }
        if (entry.getName().equals("plugin.yml")) {
          String yaml = new String(bytes, "UTF-8").replace("softDepend:", "softdepend:\n  - PracticeBridge");
          if (!yaml.contains("PracticeBridge")) throw new IllegalStateException("Missing bridge load order");
          bytes = yaml.getBytes("UTF-8");
        }
        ZipEntry next = new ZipEntry(entry.getName()); next.setTime(0L); out.putNextEntry(next); out.write(bytes); out.closeEntry();
      }
    }
    System.out.println("Patched Alley integration sites: " + changed[0]);
  }
}

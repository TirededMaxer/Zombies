package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.netty.buffer.*;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Actual native writers/readers on ByteBuf data only; no server/world/entity/player connection. */
public class LegacyPacketCodecTest {
  @Test
  public void playerInfoAllActionsCarryOnlyTheirConditionalFields() throws Exception {
    UUID id = UUID.fromString("12345678-1234-5678-1234-567812345678");
    GameProfile profile = new GameProfile(id, "corpse_123456789");
    profile.getProperties().put("textures", new Property("textures", "value", "signature"));
    profile.getProperties().put("custom", new Property("custom", "unsigned"));
    LegacyPacketFactory.PlayerInfo entry =
        new LegacyPacketFactory.PlayerInfo(
            profile, WorldSettings.EnumGamemode.SPECTATOR, 123, "§a中文 \"name\"");
    profile.getProperties().clear(); // Source mutations cannot change the captured skin.
    for (PacketPlayOutPlayerInfo.EnumPlayerInfoAction action :
        PacketPlayOutPlayerInfo.EnumPlayerInfoAction.values()) {
      PacketPlayOutPlayerInfo packet =
          LegacyPacketFactory.playerInfo(action, Collections.singletonList(entry));
      PacketDataSerializer raw = encode(packet);
      try {
        assertEquals(action.ordinal(), raw.e());
        assertEquals(1, raw.e());
        assertEquals(id, raw.g());
        switch (action) {
          case ADD_PLAYER:
            assertEquals("corpse_123456789", raw.c(16));
            assertEquals(2, raw.e());
            Map<String, String> values = new HashMap<>();
            for (int i = 0; i < 2; i++) {
              String name = raw.c(32767);
              values.put(name, raw.c(32767));
              boolean signed = raw.readBoolean();
              assertEquals(name.equals("textures"), signed);
              if (signed) assertEquals("signature", raw.c(32767));
            }
            assertEquals("value", values.get("textures"));
            assertEquals("unsigned", values.get("custom"));
            assertEquals(3, raw.e());
            assertEquals(123, raw.e());
            assertTrue(raw.readBoolean());
            assertEquals("§a中文 \"name\"", raw.d().getText());
            break;
          case UPDATE_GAME_MODE:
            assertEquals(3, raw.e());
            break;
          case UPDATE_LATENCY:
            assertEquals(123, raw.e());
            break;
          case UPDATE_DISPLAY_NAME:
            assertTrue(raw.readBoolean());
            assertEquals("§a中文 \"name\"", raw.d().getText());
            break;
          case REMOVE_PLAYER:
            break;
          default:
            fail();
        }
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
      assertArrayEquals(bytes(packet), bytes(decode(new PacketPlayOutPlayerInfo(), bytes(packet))));
    }
  }

  @Test
  public void playerInfoNullDisplayRemovalAndEachPacketOwnsItsProfile() throws Exception {
    UUID id = UUID.randomUUID();
    LegacyPacketFactory.PlayerInfo removal =
        new LegacyPacketFactory.PlayerInfo(new GameProfile(id, null), null, 0, null);
    for (PacketPlayOutPlayerInfo.EnumPlayerInfoAction action :
        Arrays.asList(
            PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER,
            PacketPlayOutPlayerInfo.EnumPlayerInfoAction.UPDATE_DISPLAY_NAME)) {
      PacketDataSerializer raw =
          encode(LegacyPacketFactory.playerInfo(action, Collections.singletonList(removal)));
      try {
        assertEquals(action.ordinal(), raw.e());
        assertEquals(1, raw.e());
        assertEquals(id, raw.g());
        if (action == PacketPlayOutPlayerInfo.EnumPlayerInfoAction.UPDATE_DISPLAY_NAME)
          assertFalse(raw.readBoolean());
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
    }
    GameProfile source = new GameProfile(id, "corpse");
    source.getProperties().put("textures", new Property("textures", "skin", "signed"));
    LegacyPacketFactory.PlayerInfo entry =
        new LegacyPacketFactory.PlayerInfo(
            source, WorldSettings.EnumGamemode.SURVIVAL, 0, "§6corpse");
    PacketPlayOutPlayerInfo packet =
        LegacyPacketFactory.playerInfo(
            PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
            Collections.singletonList(entry));
    byte[] expected = bytes(packet);
    @SuppressWarnings("unchecked")
    List<PacketPlayOutPlayerInfo.PlayerInfoData> data =
        (List<PacketPlayOutPlayerInfo.PlayerInfoData>) field(packet, "b");
    data.get(0).a().getProperties().clear();
    data.get(0).d().addSibling(new ChatComponentText("corrupted"));
    assertArrayEquals(
        expected,
        bytes(
            LegacyPacketFactory.playerInfo(
                PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
                Collections.singletonList(entry))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.playerInfo(
                PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,
                Collections.singletonList(removal)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.playerInfo(
                PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER,
                Arrays.asList(removal, removal)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new LegacyPacketFactory.PlayerInfo(
                new GameProfile(id, "12345678901234567"), null, 0, null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.playerInfo(
                PacketPlayOutPlayerInfo.EnumPlayerInfoAction.UPDATE_GAME_MODE,
                Collections.singletonList(removal)));
  }

  @Test
  public void borderAllSixActionsUseExactWarningOrderAndVarLong() throws Exception {
    LegacyPacketFactory.Border state =
        new LegacyPacketFactory.Border(-.125, 25.75, 60000000, 1234, 9876543210L, 29999984, 17, 31);
    for (PacketPlayOutWorldBorder.EnumWorldBorderAction action :
        PacketPlayOutWorldBorder.EnumWorldBorderAction.values()) {
      PacketPlayOutWorldBorder packet = LegacyPacketFactory.border(action, state);
      PacketDataSerializer raw = encode(packet);
      try {
        assertEquals(action.ordinal(), raw.e());
        switch (action) {
          case SET_SIZE:
            assertEquals(1234, raw.readDouble(), 0);
            break;
          case LERP_SIZE:
            assertEquals(60000000, raw.readDouble(), 0);
            assertEquals(1234, raw.readDouble(), 0);
            assertEquals(9876543210L, raw.f());
            break;
          case SET_CENTER:
            assertEquals(-.125, raw.readDouble(), 0);
            assertEquals(25.75, raw.readDouble(), 0);
            break;
          case INITIALIZE:
            assertEquals(-.125, raw.readDouble(), 0);
            assertEquals(25.75, raw.readDouble(), 0);
            assertEquals(60000000, raw.readDouble(), 0);
            assertEquals(1234, raw.readDouble(), 0);
            assertEquals(9876543210L, raw.f());
            assertEquals(29999984, raw.e());
            assertEquals(17, raw.e());
            assertEquals(31, raw.e());
            break;
          case SET_WARNING_BLOCKS:
            assertEquals(17, raw.e());
            break;
          case SET_WARNING_TIME:
            assertEquals(31, raw.e());
            break;
          default:
            fail();
        }
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
      assertArrayEquals(
          bytes(packet), bytes(decode(new PacketPlayOutWorldBorder(), bytes(packet))));
    }
    assertThrows(
        IllegalArgumentException.class,
        () -> new LegacyPacketFactory.Border(Double.NaN, 0, 1, 1, 0, 1, 0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> new LegacyPacketFactory.Border(0, 0, 1, 1, -1, 1, 0, 0));
  }

  @Test
  public void sidebarObjectivesBothRenderTypesAllModesAndAllDisplaySlots() throws Exception {
    for (int mode = 0; mode < 3; mode++) {
      for (IScoreboardCriteria.EnumScoreboardHealthDisplay render :
          IScoreboardCriteria.EnumScoreboardHealthDisplay.values()) {
        PacketPlayOutScoreboardObjective packet =
            LegacyPacketFactory.objective(
                "1234567890123456", mode, mode == 1 ? null : "§6穷途末路", mode == 1 ? null : render);
        PacketDataSerializer raw = encode(packet);
        try {
          assertEquals("1234567890123456", raw.c(16));
          assertEquals(mode, raw.readByte());
          if (mode != 1) {
            assertEquals("§6穷途末路", raw.c(32));
            assertEquals(render.a(), raw.c(16));
          }
          assertEquals(0, raw.readableBytes());
        } finally {
          raw.release();
        }
        assertArrayEquals(
            bytes(packet), bytes(decode(new PacketPlayOutScoreboardObjective(), bytes(packet))));
      }
    }
    for (int slot = 0; slot <= 18; slot++)
      for (String name : Arrays.asList("objective", "")) {
        PacketPlayOutScoreboardDisplayObjective packet =
            LegacyPacketFactory.displayObjective(slot, name);
        PacketDataSerializer raw = encode(packet);
        try {
          assertEquals(slot, raw.readByte());
          assertEquals(name, raw.c(16));
          assertEquals(0, raw.readableBytes());
        } finally {
          raw.release();
        }
        assertArrayEquals(
            bytes(packet),
            bytes(decode(new PacketPlayOutScoreboardDisplayObjective(), bytes(packet))));
      }
    assertThrows(
        IllegalArgumentException.class, () -> LegacyPacketFactory.displayObjective(19, ""));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.objective(
                "", 0, "x", IScoreboardCriteria.EnumScoreboardHealthDisplay.INTEGER));
  }

  @Test
  public void scoreRemovalOmitsValueIncludingGlobalRemovalAndSignedScore() throws Exception {
    for (PacketPlayOutScoreboardScore.EnumScoreboardAction action :
        PacketPlayOutScoreboardScore.EnumScoreboardAction.values()) {
      for (int score : new int[] {Integer.MIN_VALUE, -1, 0, 15, Integer.MAX_VALUE}) {
        PacketPlayOutScoreboardScore packet =
            LegacyPacketFactory.score("§0§r", "sidebar", score, action);
        PacketDataSerializer raw = encode(packet);
        try {
          assertEquals("§0§r", raw.c(40));
          assertEquals(action.ordinal(), raw.e());
          assertEquals("sidebar", raw.c(16));
          if (action == PacketPlayOutScoreboardScore.EnumScoreboardAction.CHANGE)
            assertEquals(score, raw.e());
          assertEquals(0, raw.readableBytes());
        } finally {
          raw.release();
        }
        assertArrayEquals(
            bytes(packet), bytes(decode(new PacketPlayOutScoreboardScore(), bytes(packet))));
      }
    }
    PacketPlayOutScoreboardScore global =
        LegacyPacketFactory.score(
            "entry", "", 0, PacketPlayOutScoreboardScore.EnumScoreboardAction.REMOVE);
    assertArrayEquals(
        bytes(global), bytes(decode(new PacketPlayOutScoreboardScore(), bytes(global))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.score(
                "entry", "", 0, PacketPlayOutScoreboardScore.EnumScoreboardAction.CHANGE));
  }

  @Test
  public void teamsFiveModesRespectFieldsCopiesColorsAndNameVisibility() throws Exception {
    for (int mode = 0; mode <= 4; mode++) {
      for (ScoreboardTeamBase.EnumNameTagVisibility visibility :
          ScoreboardTeamBase.EnumNameTagVisibility.values()) {
        for (int color : new int[] {-1, 0, 15}) {
          List<String> members = new ArrayList<>(Arrays.asList("§0", "§1"));
          PacketPlayOutScoreboardTeam packet =
              LegacyPacketFactory.team(
                  "team", mode, "§6display", "§a前缀", "§7后缀", visibility, color, 3, members);
          members.clear();
          PacketDataSerializer raw = encode(packet);
          try {
            assertEquals("team", raw.c(16));
            assertEquals(mode, raw.readByte());
            if (mode == 0 || mode == 2) {
              assertEquals("§6display", raw.c(32));
              assertEquals("§a前缀", raw.c(16));
              assertEquals("§7后缀", raw.c(16));
              assertEquals(3, raw.readByte());
              assertEquals(visibility.e, raw.c(32));
              assertEquals(color, raw.readByte());
            }
            if (mode == 0 || mode == 3 || mode == 4) {
              assertEquals(2, raw.e());
              assertEquals("§0", raw.c(40));
              assertEquals("§1", raw.c(40));
            }
            assertEquals(0, raw.readableBytes());
          } finally {
            raw.release();
          }
          assertArrayEquals(
              bytes(packet), bytes(decode(new PacketPlayOutScoreboardTeam(), bytes(packet))));
        }
      }
    }
    PacketPlayOutScoreboardTeam removed =
        LegacyPacketFactory.team("team", 1, null, null, null, null, 99, 99, null);
    assertArrayEquals(
        bytes(removed), bytes(decode(new PacketPlayOutScoreboardTeam(), bytes(removed))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.team(
                "team", 3, null, null, null, null, 0, 0, Collections.emptyList()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.team(
                "team",
                0,
                "x",
                "x",
                "x",
                ScoreboardTeamBase.EnumNameTagVisibility.ALWAYS,
                16,
                0,
                Collections.emptyList()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.team(
                "team", 4, null, null, null, null, 0, 0, Arrays.asList("x", "x")));
  }

  private static PacketDataSerializer encode(Packet<?> packet) throws Exception {
    PacketDataSerializer bytes = new PacketDataSerializer(Unpooled.buffer());
    packet.b(bytes);
    return bytes;
  }

  private static byte[] bytes(Packet<?> packet) throws Exception {
    PacketDataSerializer encoded = encode(packet);
    try {
      byte[] result = new byte[encoded.readableBytes()];
      encoded.readBytes(result);
      return result;
    } finally {
      encoded.release();
    }
  }

  private static <T extends Packet<?>> T decode(T packet, byte[] bytes) throws Exception {
    PacketDataSerializer input = new PacketDataSerializer(Unpooled.wrappedBuffer(bytes));
    try {
      packet.a(input);
      assertEquals("Native reader must consume all bytes", 0, input.readableBytes());
      return packet;
    } finally {
      input.release();
    }
  }

  private static Object field(Object packet, String name) throws Exception {
    Field field = packet.getClass().getDeclaredField(name);
    field.setAccessible(true);
    return field.get(packet);
  }

  @Test
  public void chatUsesExplicitOldChannelAndEscapedNativeComponent() throws Exception {
    for (int channel = 0; channel <= 2; channel++) {
      PacketPlayOutChat packet = LegacyPacketFactory.chat("§a中文 \"quoted\" \\ line\nnext", channel);
      PacketDataSerializer raw = encode(packet);
      try {
        String json = raw.c(32767);
        assertTrue(json.contains("\\\"quoted\\\""));
        assertTrue(json.contains("\\nnext"));
        assertEquals(channel, raw.readByte());
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
      PacketPlayOutChat decoded = decode(new PacketPlayOutChat(), bytes(packet));
      assertEquals((byte) channel, field(decoded, "b"));
      assertArrayEquals(bytes(packet), bytes(decoded));
    }
    assertThrows(IllegalArgumentException.class, () -> LegacyPacketFactory.chat("x", 3));
    assertThrows(IllegalArgumentException.class, () -> LegacyPacketFactory.component("\uD800"));
    char[] quotes = new char[20000];
    Arrays.fill(quotes, '"');
    assertThrows(
        IllegalArgumentException.class, () -> LegacyPacketFactory.component(new String(quotes)));
  }

  @Test
  public void titleAllFiveActionsUseOldConditionalPayloads() throws Exception {
    List<Packet<?>> title = LegacyPacketFactory.title("§c胜利", "§7队伍", 5, 40, 10);
    assertEquals(
        Arrays.asList(2, 1, 0),
        Arrays.asList(
            ((PacketPlayOutTitle.EnumTitleAction) field(title.get(0), "a")).ordinal(),
            ((PacketPlayOutTitle.EnumTitleAction) field(title.get(1), "a")).ordinal(),
            ((PacketPlayOutTitle.EnumTitleAction) field(title.get(2), "a")).ordinal()));
    for (Packet<?> p : title)
      assertArrayEquals(bytes(p), bytes(decode(new PacketPlayOutTitle(), bytes(p))));
    for (boolean reset : Arrays.asList(false, true)) {
      PacketDataSerializer raw = encode(LegacyPacketFactory.clearTitle(reset));
      try {
        assertEquals(reset ? 4 : 3, raw.e());
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
    }
  }

  @Test
  public void negativeEntityAndSoundCoordinatesHaveDifferentRoundingAndAnglesAreSigned()
      throws Exception {
    assertEquals(-4, LegacyPacketFactory.entityCoordinate(-.1));
    assertEquals(0, LegacyPacketFactory.soundCoordinate(-.1));
    assertEquals((byte) -64, LegacyPacketFactory.angle(-90));
    PacketPlayOutEntityTeleport p =
        LegacyPacketFactory.teleport(27, new Vec3(-.1, 67.0625, 2), -90, 45, true);
    PacketDataSerializer raw = encode(p);
    try {
      assertEquals(27, raw.e());
      assertEquals(-4, raw.readInt());
      assertEquals(2146, raw.readInt());
      assertEquals(64, raw.readInt());
      assertEquals(-64, raw.readByte());
      assertEquals(32, raw.readByte());
      assertTrue(raw.readBoolean());
      assertEquals(0, raw.readableBytes());
    } finally {
      raw.release();
    }
    assertArrayEquals(bytes(p), bytes(decode(new PacketPlayOutEntityTeleport(), bytes(p))));
    PacketPlayOutEntityHeadRotation head = LegacyPacketFactory.headRotation(27, -90);
    assertArrayEquals(
        bytes(head), bytes(decode(new PacketPlayOutEntityHeadRotation(), bytes(head))));
    assertThrows(
        IllegalArgumentException.class,
        () -> LegacyPacketFactory.entityCoordinate(Double.MAX_VALUE));
    assertThrows(
        IllegalArgumentException.class,
        () -> LegacyPacketFactory.teleport(1, new Vec3(0, 0, 0), 0, 91, false));
  }

  @Test
  public void bedUsesRealBlockLongAndEquipmentIsExactlyOneOldSlot() throws Exception {
    PacketPlayOutBed bed = LegacyPacketFactory.bed(42, new BlockPos(-1, 67, -2));
    PacketDataSerializer raw = encode(bed);
    try {
      assertEquals(42, raw.e());
      assertEquals(new BlockPosition(-1, 67, -2).asLong(), raw.readLong());
    } finally {
      raw.release();
    }
    assertArrayEquals(bytes(bed), bytes(decode(new PacketPlayOutBed(), bytes(bed))));
    for (int slot = 0; slot <= 4; slot++) {
      PacketPlayOutEntityEquipment p = LegacyPacketFactory.equipment(42, slot, null);
      raw = encode(p);
      try {
        assertEquals(42, raw.e());
        assertEquals(slot, raw.readShort());
        assertEquals(-1, raw.readShort());
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
      assertArrayEquals(bytes(p), bytes(decode(new PacketPlayOutEntityEquipment(), bytes(p))));
    }
    assertThrows(IllegalArgumentException.class, () -> LegacyPacketFactory.equipment(42, 5, null));
  }

  @Test
  public void livingWriterRotationPrecedesVelocityAndMetadataHasExactMarkerTypes()
      throws Exception {
    LegacyPacketFactory.Metadata data = LegacyPacketFactory.hologram("§a浮空字");
    PacketPlayOutSpawnEntityLiving p =
        LegacyPacketFactory.living(
            128,
            LegacyPacketFactory.Role.ARMOR_STAND,
            new Vec3(-.1, 70, 5),
            -90,
            45,
            180,
            new Vec3(4, -4, .1),
            data);
    PacketDataSerializer raw = encode(p);
    try {
      assertEquals(128, raw.e());
      assertEquals(30, raw.readUnsignedByte());
      assertEquals(-4, raw.readInt());
      assertEquals(2240, raw.readInt());
      assertEquals(160, raw.readInt());
      assertEquals(-64, raw.readByte());
      assertEquals(32, raw.readByte());
      assertEquals(-128, raw.readByte());
      assertEquals(31200, raw.readShort());
      assertEquals(-31200, raw.readShort());
      assertEquals(800, raw.readShort());
      List<DataWatcher.WatchableObject> watchers = DataWatcher.b(raw);
      assertEquals(5, watchers.size());
      assertEquals(0, raw.readableBytes());
      Map<Integer, Object> values = new HashMap<>();
      for (DataWatcher.WatchableObject w : watchers) values.put(w.a(), w.b());
      assertEquals((byte) 32, values.get(0));
      assertEquals((byte) 26, values.get(10));
      assertEquals("§a浮空字", values.get(2));
    } finally {
      raw.release();
    }
    PacketPlayOutSpawnEntityLiving read = decode(new PacketPlayOutSpawnEntityLiving(), bytes(p));
    assertEquals(30, field(read, "b"));
    assertEquals(31200, field(read, "f"));
    PacketPlayOutEntityMetadata meta = LegacyPacketFactory.metadata(128, data);
    assertArrayEquals(bytes(meta), bytes(decode(new PacketPlayOutEntityMetadata(), bytes(meta))));
    Map<Integer, Object> wrong = new HashMap<>();
    wrong.put(10, 1);
    assertThrows(
        IllegalArgumentException.class,
        () -> LegacyPacketFactory.watcher(LegacyPacketFactory.Role.ARMOR_STAND, wrong));
  }

  @Test
  public void playerGuardianAndWitherMetadataRemainDistinctWithoutNativeEntities()
      throws Exception {
    Map<Integer, Object> values = new HashMap<>();
    values.put(10, (byte) 127);
    values.put(16, (byte) 0);
    values.put(17, 0F);
    values.put(18, 7);
    LegacyPacketFactory.Metadata player =
        LegacyPacketFactory.watcher(LegacyPacketFactory.Role.PLAYER, values);
    UUID uuid = new UUID(33, 44);
    PacketPlayOutNamedEntitySpawn p =
        LegacyPacketFactory.player(22, uuid, new Vec3(-.1, 67, 0), -90, 0, 267, player);
    PacketPlayOutNamedEntitySpawn read = decode(new PacketPlayOutNamedEntitySpawn(), bytes(p));
    assertEquals(uuid, field(read, "b"));
    assertEquals(-4, field(read, "c"));
    assertEquals(267, field(read, "h"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.living(
                22,
                LegacyPacketFactory.Role.GUARDIAN,
                new Vec3(0, 0, 0),
                0,
                0,
                0,
                new Vec3(0, 0, 0),
                player));
    for (LegacyPacketFactory.Role role :
        Arrays.asList(LegacyPacketFactory.Role.GUARDIAN, LegacyPacketFactory.Role.WITHER)) {
      values = new HashMap<>();
      values.put(0, (byte) 32);
      values.put(6, 100F);
      if (role == LegacyPacketFactory.Role.GUARDIAN) {
        values.put(16, 0);
        values.put(17, 0);
      } else for (int i = 17; i <= 20; i++) values.put(i, 0);
      PacketPlayOutSpawnEntityLiving entity =
          LegacyPacketFactory.living(
              23,
              role,
              new Vec3(0, 0, 0),
              0,
              0,
              0,
              new Vec3(0, 0, 0),
              LegacyPacketFactory.watcher(role, values));
      assertEquals(
          role == LegacyPacketFactory.Role.WITHER ? 64 : 68,
          field(decode(new PacketPlayOutSpawnEntityLiving(), bytes(entity)), "b"));
    }
  }

  @Test
  public void particlePayloadHasBooleanBeforeFloatsAndExactEnumDataCount() throws Exception {
    for (EnumParticle particle : EnumParticle.values()) {
      int[] data = new int[particle.d()];
      Arrays.fill(data, 1);
      PacketPlayOutWorldParticles p =
          LegacyPacketFactory.particles(
              particle, true, new Vec3(-.1, 2, 3), new Vec3(.2, .3, .4), .5F, 8, data);
      PacketDataSerializer raw = encode(p);
      try {
        assertEquals(particle.c(), raw.readInt());
        assertTrue(raw.readBoolean());
        assertEquals(-.1F, raw.readFloat(), 0);
        for (int i = 0; i < 6; i++) raw.readFloat();
        assertEquals(8, raw.readInt());
        for (int value : data) assertEquals(value, raw.e());
        assertEquals(0, raw.readableBytes());
      } finally {
        raw.release();
      }
      assertArrayEquals(bytes(p), bytes(decode(new PacketPlayOutWorldParticles(), bytes(p))));
    }
    assertThrows(
        IllegalArgumentException.class,
        () ->
            LegacyPacketFactory.particles(
                EnumParticle.ITEM_CRACK, false, new Vec3(0, 0, 0), new Vec3(0, 0, 0), 0, 1, 1));
  }

  @Test
  public void soundPitchCannotWrapAndDestroyInputCannotChangeAfterConstruction() throws Exception {
    PacketPlayOutNamedSoundEffect sound =
        LegacyPacketFactory.sound("game.player.hurt", new Vec3(-.1, 2, 3), 1, 1.5F);
    PacketDataSerializer raw = encode(sound);
    try {
      assertEquals("game.player.hurt", raw.c(256));
      assertEquals(0, raw.readInt());
      assertEquals(16, raw.readInt());
      assertEquals(24, raw.readInt());
      assertEquals(1F, raw.readFloat(), 0);
      assertEquals(94, raw.readUnsignedByte());
    } finally {
      raw.release();
    }
    assertArrayEquals(
        bytes(sound), bytes(decode(new PacketPlayOutNamedSoundEffect(), bytes(sound))));
    assertThrows(
        IllegalArgumentException.class,
        () -> LegacyPacketFactory.sound("x", new Vec3(0, 0, 0), 1, 5));
    int[] ids = {1, 128, 2000};
    PacketPlayOutEntityDestroy destroy = LegacyPacketFactory.destroy(ids);
    ids[0] = 999;
    assertArrayEquals(
        new int[] {1, 128, 2000},
        (int[]) field(decode(new PacketPlayOutEntityDestroy(), bytes(destroy)), "a"));
    assertThrows(IllegalArgumentException.class, () -> LegacyPacketFactory.destroy(1, 1));
  }

  @Test
  public void blackHoleCoalObjectUsesNativeFallingBlockDataAndZeroStationaryMotion() throws Exception {
    PacketPlayOutSpawnEntity packet=LegacyPacketFactory.projectile(73,LegacyPacketFactory.ProjectileType.COAL_BLOCK,
        new Vec3(8.5,65,9.9),0,0,new Vec3(0,0,0));
    PacketPlayOutSpawnEntity decoded=decode(new PacketPlayOutSpawnEntity(),bytes(packet));
    assertEquals(73,field(decoded,"a"));assertEquals(70,field(decoded,"j"));assertEquals(173,field(decoded,"k"));
    assertEquals(0,field(decoded,"e"));assertEquals(0,field(decoded,"f"));assertEquals(0,field(decoded,"g"));
    assertArrayEquals(bytes(packet),bytes(decoded));
  }

  @Test
  public void nativeCounterReservationUsesPostincrementAndNeverWraps() throws Exception {
    Field field = Entity.class.getDeclaredField("entityCount");
    field.setAccessible(true);
    int before = field.getInt(null);
    try {
      LegacyEntityIdAllocator allocator = new LegacyEntityIdAllocator();
      assertEquals(before, allocator.reserve());
      assertEquals(before + 1, allocator.reserve());
      assertEquals(before + 2, field.getInt(null));
      field.setInt(null, Integer.MAX_VALUE - 1024);
      assertThrows(IllegalArgumentException.class, allocator::reserve);
      assertEquals(Integer.MAX_VALUE - 1024, field.getInt(null));
    } finally {
      field.setInt(null, before);
    } // Test JVM only; production never rolls IDs back.
  }
}

package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;

import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyCorpseProjection;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacySidebar;
import io.github.tirededmaxer.zombies.presentation.SidebarLine;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.v1_8_R3.*;
import org.junit.Test;

/** Native packet codecs plus an explicit acknowledging transport fixture; no server or client. */
public class SidebarProjectionTest {
  private static Object field(Packet<?> packet, String name) throws Exception {
    Field field = packet.getClass().getDeclaredField(name);
    field.setAccessible(true);
    return field.get(packet);
  }

  private static byte[] encode(Packet<?> packet) throws Exception {
    PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
    try {
      packet.b(data);
      byte[] result = new byte[data.readableBytes()];
      data.readBytes(result);
      return result;
    } finally {
      data.release();
    }
  }

  static final class Sink implements LegacySidebar.Sink {
    int calls, failAt = -1, throwAt = -1;
    final List<Packet<?>> packets = new ArrayList<>();
    final List<String> receipts = new ArrayList<>();

    @Override
    public boolean send(Packet<?> packet) {
      if (++calls == failAt) return false;
      if (calls == throwAt) throw new IllegalStateException("transport fixture fault");
      try {
        byte[] wire = encode(packet);
        Packet<?> read = packet.getClass().getDeclaredConstructor().newInstance();
        PacketDataSerializer input = new PacketDataSerializer(Unpooled.wrappedBuffer(wire));
        try {
          read.a(input);
          assertEquals(0, input.readableBytes());
        } finally {
          input.release();
        }
        assertArrayEquals(wire, encode(read));
        packets.add(read);
        receipts.add(
            packet.getClass().getSimpleName() + ":" + Base64.getEncoder().encodeToString(wire));
        return true;
      } catch (Exception e) {
        throw new AssertionError(e);
      }
    }
  }

  /** Independently interpret visible characters/style, including the invisible unique entry. */
  private static List<String> rendered(String text) {
    char color = 'f';
    Set<Character> format = new TreeSet<>();
    List<String> result = new ArrayList<>();
    for (int i = 0; i < text.length(); ) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      if (cp == '§') {
        char code = Character.toLowerCase(text.charAt(i++));
        if (code == 'r') {
          color = 'f';
          format.clear();
        } else if ("0123456789abcdef".indexOf(code) >= 0) {
          color = code;
          format.clear();
        } else format.add(code);
      } else result.add(color + "/" + format + "/" + cp);
    }
    return result;
  }

  @Test
  public void healthBelowNamesUpdatesAndRetiresOnlyItsOwnObjective() throws Exception {
    Sink sink = new Sink();
    LegacySidebar board = new LegacySidebar("healthcase", sink);
    assertTrue(board.update(1, "Zombies", Arrays.asList("Waiting")));
    Map<String, Integer> values = new LinkedHashMap<>();
    values.put("Alice", 20);
    values.put("Bob", 30);
    assertTrue(board.health(values));
    assertTrue(sink.packets.stream().anyMatch(p -> {
      try { return p instanceof PacketPlayOutScoreboardDisplayObjective && (Integer) field(p, "a") == 2
          && field(p, "b").equals("healthcase_hp"); }
      catch (Exception error) { throw new AssertionError(error); }
    }));
    int before = sink.packets.size();
    assertTrue(board.health(values));
    assertEquals(before, sink.packets.size());
    values.put("Alice", 7);
    values.remove("Bob");
    assertTrue(board.health(values));
    assertEquals(before + 2, sink.packets.size());
    assertEquals("Alice", field(sink.packets.get(sink.packets.size() - 1), "a"));
    assertEquals(7, field(sink.packets.get(sink.packets.size() - 1), "c"));
    assertTrue(board.close());
    assertTrue(sink.packets.stream().anyMatch(p -> {
      try { return p instanceof PacketPlayOutScoreboardObjective && field(p, "a").equals("healthcase_hp")
          && (Integer) field(p, "d") == 1; }
      catch (Exception error) { throw new AssertionError(error); }
    }));
  }

  @Test
  public void lineSplitPreservesColorDecorationsAndCompleteUnicodeTokens() {
    for (String line :
        Arrays.asList(
            "",
            "12345678901234567890123456789012",
            "§a§l12345678901234567890",
            "§A§L1234567890§cABC§rDEF",
            "§l§o12345678901234567890",
            "123456789012345😀后续",
            "§a12345678901234§c12345678901234")) {
      SidebarLine split = SidebarLine.split(line);
      assertTrue(split.prefix.length() <= 16);
      assertTrue(split.suffix.length() <= 16);
      assertEquals(rendered(line), rendered(split.prefix + "§0§1§2§r" + split.suffix));
      assertFalse(split.prefix.endsWith("§"));
      if (!split.prefix.isEmpty())
        assertFalse(Character.isHighSurrogate(split.prefix.charAt(split.prefix.length() - 1)));
    }
    SidebarLine styled = SidebarLine.split("§a§l12345678901234567890");
    assertTrue(styled.suffix.startsWith("§a§l"));
    assertEquals(16, SidebarLine.split("12345678901234567890123456789012").suffix.length());
  }

  @Test
  public void overBudgetAndMalformedLinesRejectBeforeAnyProjectionMutation() {
    for (String text :
        Arrays.asList("123456789012345678901234567890123", "x§", "x§z", "\uD800", "\uDC00", "a\nb"))
      assertThrows(IllegalArgumentException.class, () -> SidebarLine.split(text));
    Sink sink = new Sink();
    LegacySidebar board = new LegacySidebar("za123", sink);
    assertTrue(board.update(1, "§6标题", Collections.singletonList("valid")));
    int before = sink.packets.size();
    assertThrows(
        IllegalArgumentException.class, () -> board.update(2, "title", Arrays.asList("new", "x§")));
    assertTrue(board.update(1, "§6标题", Collections.singletonList("valid")));
    assertEquals(before, sink.packets.size());
  }

  @Test
  public void fifteenRowsIncludeRepeatedBlanksWithUniqueInvisibleEntriesAndStableDiff()
      throws Exception {
    Sink sink = new Sink();
    LegacySidebar board = new LegacySidebar("z0123456789a", sink);
    List<String> rows = new ArrayList<>(Collections.nCopies(15, ""));
    assertTrue(board.update(1, "§6穷途末路", rows));
    assertEquals(32, sink.packets.size()); // Objective, 15 team+score pairs, display.
    Set<String> entries = new HashSet<>(), teams = new HashSet<>();
    int expectedScore = 15;
    for (Packet<?> packet : sink.packets) {
      if (packet instanceof PacketPlayOutScoreboardTeam) {
        assertTrue(teams.add((String) field(packet, "a")));
        assertTrue(((String) field(packet, "a")).length() <= 16);
        assertEquals(0, field(packet, "h"));
        assertEquals("", field(packet, "c"));
        assertEquals("", field(packet, "d"));
      }
      if (packet instanceof PacketPlayOutScoreboardScore) {
        String entry = (String) field(packet, "a");
        assertTrue(entries.add(entry));
        assertTrue(entry.length() <= 40);
        assertTrue(rendered(entry).isEmpty());
        assertEquals(expectedScore--, field(packet, "c"));
      }
    }
    assertEquals(15, entries.size());
    rows.set(3, "§a金币: §61000");
    assertTrue(board.update(2, "§6穷途末路", rows));
    assertEquals(33, sink.packets.size());
    Packet<?> changed = sink.packets.get(32);
    assertTrue(changed instanceof PacketPlayOutScoreboardTeam);
    assertEquals(2, field(changed, "h"));
    assertEquals("§a金币: §61000", field(changed, "c"));
    assertTrue(board.flush());
    assertEquals(33, sink.packets.size());
    assertTrue(board.update(3, "§c新标题", rows));
    assertEquals(34, sink.packets.size());
    assertEquals(2, field(sink.packets.get(33), "d"));
  }

  @Test
  public void everyInitialPacketRejectionResumesWithoutRepeatingAcknowledgedCreates() {
    List<String> rows = Arrays.asList("§a第一行", "", "§6第三行");
    Sink baseline = new Sink();
    assertTrue(new LegacySidebar("same", baseline).update(1, "title", rows));
    for (int fail = 1; fail <= baseline.packets.size(); fail++) {
      Sink sink = new Sink();
      sink.failAt = fail;
      LegacySidebar board = new LegacySidebar("same", sink);
      assertFalse(board.update(1, "title", rows));
      assertTrue(board.flush());
      assertEquals(baseline.receipts, sink.receipts);
    }
  }

  @Test
  public void newerViewSettlesOfferedOldPacketThenSupersedesUnofferedRows() throws Exception {
    Sink sink = new Sink();
    sink.failAt = 3;
    LegacySidebar board = new LegacySidebar("partial", sink);
    assertFalse(board.update(1, "title", Arrays.asList("old", "never-created")));
    assertTrue(board.update(2, "title", Collections.singletonList("new")));
    assertEquals(6, sink.packets.size());
    assertEquals(2, field(sink.packets.get(2), "c")); // Confirm the offered old score first.
    assertEquals(2, field(sink.packets.get(3), "h"));
    assertEquals("new", field(sink.packets.get(3), "c"));
    assertEquals(1, field(sink.packets.get(4), "c"));
    assertTrue(board.update(3, "title", Collections.emptyList()));
    assertEquals(8, sink.packets.size());
    assertEquals(
        PacketPlayOutScoreboardScore.EnumScoreboardAction.REMOVE, field(sink.packets.get(6), "d"));
    assertEquals(1, field(sink.packets.get(7), "h"));
    assertTrue(board.close());
    assertTrue(board.closed());
  }

  @Test
  public void everyCleanupPacketRejectionRetainsOwnershipUntilSuccessfulAndCloseIsIdempotent() {
    List<String> rows = Arrays.asList("one", "two", "three");
    Sink baseline = new Sink();
    LegacySidebar expected = new LegacySidebar("clean", baseline);
    assertTrue(expected.update(1, "title", rows));
    int initial = baseline.calls;
    assertTrue(expected.close());
    int total = baseline.calls;
    for (int fail = initial + 1; fail <= total; fail++) {
      Sink sink = new Sink();
      LegacySidebar board = new LegacySidebar("clean", sink);
      assertTrue(board.update(1, "title", rows));
      sink.failAt = fail;
      assertFalse(board.close());
      assertFalse(board.closed());
      assertThrows(IllegalArgumentException.class, () -> board.update(2, "title", rows));
      assertTrue(board.close());
      assertTrue(board.closed());
      assertEquals(baseline.receipts, sink.receipts);
      int end = sink.calls;
      assertTrue(board.close());
      assertEquals(end, sink.calls);
    }
  }

  @Test
  public void failedTransportExceptionRetriesAndAbandonedWorldNeverReceivesCleanup() {
    Sink sink = new Sink();
    sink.throwAt = 3;
    LegacySidebar board = new LegacySidebar("throwing", sink);
    assertThrows(
        IllegalStateException.class,
        () -> board.update(1, "title", Collections.singletonList("one")));
    assertTrue(board.flush());
    int before = sink.calls;
    board.abandon();
    assertTrue(board.closed());
    assertTrue(board.close());
    assertEquals(before, sink.calls);
    Sink denied = new Sink();
    denied.failAt = 1;
    LegacySidebar unknown = new LegacySidebar("denied", denied);
    assertFalse(unknown.update(1, "title", Collections.singletonList("one")));
    assertTrue(unknown.close());
    assertEquals(
        3, denied.calls); // Pending create may finish; remove exactly that owned objective.
    assertEquals(2, denied.packets.size());
    assertTrue(denied.packets.get(0) instanceof PacketPlayOutScoreboardObjective);
    assertTrue(denied.packets.get(1) instanceof PacketPlayOutScoreboardObjective);
  }

  @Test
  public void eachOldWorldPendingStageRequiresOutcomeBeforeOwnedCleanupOnNewFrame() {
    for (boolean delivered : Arrays.asList(false, true)) {
      for (int stage = 1; stage <= 4; stage++) {
        Sink old = new Sink();
        old.failAt = stage;
        LegacySidebar board = new LegacySidebar("carry", old);
        assertFalse(board.update(1, "old", Collections.singletonList("old-row")));
        board.prepareHandoff();
        Sink next = new Sink();
        assertFalse(board.settlePrevious(p -> LegacyCorpseProjection.Delivery.PENDING));
        assertFalse(board.closeWith(next));
        assertEquals(0, next.calls);
        assertTrue(
            board.settlePrevious(
                p ->
                    delivered
                        ? LegacyCorpseProjection.Delivery.DELIVERED
                        : LegacyCorpseProjection.Delivery.DISCARDED));
        assertTrue(board.closeWith(next));
        assertEquals(delivered ? Math.min(stage, 3) : stage - 1, next.packets.size());
        for (Packet<?> packet : next.packets)
          assertFalse(packet instanceof PacketPlayOutScoreboardDisplayObjective);
        assertEquals(stage, old.calls); // No old source packet was ever resent to the new frame.
      }
    }
  }

  @Test
  public void secondCleanupWorldWaitsForFirstCleanupOfferInsteadOfResubmittingIt()
      throws Exception {
    Sink old = new Sink();
    LegacySidebar board = new LegacySidebar("three", old);
    assertTrue(board.update(1, "old", Collections.singletonList("row")));
    io.github.tirededmaxer.zombies.platform.v1_8_R3.ClientChunkTracker tracker =
        new io.github.tirededmaxer.zombies.platform.v1_8_R3.ClientChunkTracker((t, b) -> {});
    UUID viewer = UUID.randomUUID();
    io.github.tirededmaxer.zombies.platform.v1_8_R3.ClientChunkTracker.Ticket first =
        tracker.open(ClientChunkTrackerTest.frame(viewer, UUID.randomUUID(), 1));
    io.github.tirededmaxer.zombies.platform.v1_8_R3.ClientChunkTracker.Ticket second =
        tracker.open(ClientChunkTrackerTest.frame(viewer, UUID.randomUUID(), 1));
    Sink firstSink = new Sink();
    firstSink.failAt = 1;
    assertFalse(
        board.closeWith(
            first,
            firstSink,
            (t, p) -> {
              fail();
              return null;
            }));
    Sink secondSink = new Sink();
    assertFalse(
        board.closeWith(
            second,
            secondSink,
            (t, p) -> {
              assertSame(first, t);
              return LegacyCorpseProjection.Delivery.PENDING;
            }));
    assertEquals(0, secondSink.calls);
    assertTrue(
        board.closeWith(
            second,
            secondSink,
            (t, p) -> {
              assertSame(first, t);
              return LegacyCorpseProjection.Delivery.DELIVERED;
            }));
    assertEquals(2, secondSink.packets.size()); // The score REMOVE already completed on first.
    assertTrue(secondSink.packets.get(0) instanceof PacketPlayOutScoreboardTeam);
    assertTrue(secondSink.packets.get(1) instanceof PacketPlayOutScoreboardObjective);
  }

  @Test
  public void staleRevisionsCrossThreadAndReentrantChangesCannotAlterBoard() throws Exception {
    Sink sink = new Sink();
    LegacySidebar board = new LegacySidebar("guards", sink);
    assertTrue(board.update(5, "title", Collections.singletonList("one")));
    assertThrows(
        IllegalArgumentException.class,
        () -> board.update(4, "title", Collections.singletonList("one")));
    assertThrows(
        IllegalArgumentException.class,
        () -> board.update(5, "title", Collections.singletonList("two")));
    AtomicReference<Throwable> error = new AtomicReference<>();
    Thread thread =
        new Thread(
            () -> {
              try {
                board.close();
              } catch (Throwable e) {
                error.set(e);
              }
            });
    thread.start();
    thread.join();
    assertTrue(error.get() instanceof IllegalArgumentException);
    LegacySidebar[] holder = new LegacySidebar[1];
    Sink accepted = new Sink();
    holder[0] =
        new LegacySidebar(
            "reentrant",
            packet -> {
              assertThrows(
                  IllegalArgumentException.class,
                  () -> holder[0].update(2, "bad", Collections.singletonList("bad")));
              assertThrows(IllegalArgumentException.class, () -> holder[0].close());
              return accepted.send(packet);
            });
    assertTrue(holder[0].update(1, "title", Collections.singletonList("one")));
    assertEquals(4, accepted.packets.size());
  }
}

package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.match.ArenaEventLoop;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import java.util.*;

/** Single P10 HUD owner. No independent actionbar timers or reads back from client display. */
public final class ArenaHudScene {
  public enum Kind {
    ACTIONBAR,
    CHAT,
    TITLE
  }

  public enum Priority {
    POWER,
    DOOR,
    POWERUP,
    ROUND,
    REVIVE,
    DOWNED,
    DEAD,
    TERMINAL
  }

  public static final class Emission {
    public final Frame frame;
    public final String id, text, subtitle;
    public final Kind kind;
    public final int fadeIn, stay, fadeOut;

    private Emission(
        Frame frame,
        String id,
        Kind kind,
        String text,
        String subtitle,
        int fadeIn,
        int stay,
        int fadeOut) {
      this.frame = frame;
      this.id = id;
      this.kind = kind;
      this.text = text;
      this.subtitle = subtitle;
      this.fadeIn = fadeIn;
      this.stay = stay;
      this.fadeOut = fadeOut;
    }

    private boolean same(Emission other) {
      return kind == other.kind
          && text.equals(other.text)
          && subtitle.equals(other.subtitle)
          && fadeIn == other.fadeIn
          && stay == other.stay
          && fadeOut == other.fadeOut;
    }
  }

  public interface Port {
    /** Must prove actual connection/world/match generation and asset/transport protection. */
    boolean current(Frame frame);

    String locale(Frame frame);

    TextCatalog.Value displayName(PlayerSession player);

    boolean repairing(PlayerSession player);

    long kills(UUID player);

    String region(PlayerSession player);

    int childAlive();

    int queuedChildren();

    boolean sidebar(HudRenderer.View view);

    /** True means confirmed delivery; false retries this exact immutable emission. */
    boolean send(Emission emission);

    /** Retain unresolved transport responsibility without replaying a retired offer. */
    void retire(Emission emission);

    void failed(Frame frame, Throwable error);
  }

  private static final class TitleChoice {
    final Emission emission;
    final Priority priority;
    final long sequence;

    TitleChoice(Emission emission, Priority priority, long sequence) {
      this.emission = emission;
      this.priority = priority;
      this.sequence = sequence;
    }
  }

  private static final class Viewer {
    final Frame frame;
    final Deque<Emission> chat = new ArrayDeque<>(), titles = new ArrayDeque<>();
    final Map<String, Emission> identities = new HashMap<>();
    TitleChoice choice;
    Emission bar;
    Emission notice;
    long noticeUntil;
    HudRenderer.View desired, last;
    long boardAt = -1, barAt = -1;
    boolean terminal;
    String sentBar, sentLocale, barLocale;
    HudRenderer.Channel sentChannel, barChannel;
    long barSequence;

    Viewer(Frame frame) {
      this.frame = frame;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ArenaEventLoop arena;
  private final HudRenderer renderer;
  private final Port port;
  private final Map<UUID, Viewer> viewers = new LinkedHashMap<>();
  private boolean busy;

  public ArenaHudScene(ArenaEventLoop arena, Port port) {
    this.arena = Objects.requireNonNull(arena);
    this.port = Objects.requireNonNull(port);
    renderer = new HudRenderer(arena.profile());
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "HUD scene thread/reentrancy");
  }

  private boolean current(Frame frame) {
    if (!frame.match.equals(arena.matchId())
        || !arena.currentConnection(frame.viewer, frame.connection)) return false;
    PlayerSession p = arena.life().player(frame.viewer);
    return p.connected() && !p.permanentlyLeft() && port.current(frame);
  }

  /** Bind after actual transfer/chunk/output scope establishment; never infer a current world. */
  public void attach(Frame frame) {
    primary();
    Checks.require(current(frame), "Unavailable HUD frame");
    Viewer old = viewers.get(frame.viewer);
    if (old != null && old.frame.equals(frame)) return;
    if (old != null) detach(old.frame);
    viewers.put(frame.viewer, new Viewer(frame));
  }

  public void detach(Frame frame) {
    primary();
    Viewer v = viewers.get(frame.viewer);
    if (v == null || !v.frame.equals(frame)) return;
    // Leave it owned if retirement itself fails; original recovery must not silently erase it.
    if (v.bar != null) {
      port.retire(v.bar);
      v.bar = null;
    }
    while (!v.chat.isEmpty()) {
      port.retire(v.chat.peek());
      v.chat.remove();
    }
    while (!v.titles.isEmpty()) {
      port.retire(v.titles.peek());
      v.titles.remove();
    }
    viewers.remove(frame.viewer);
  }

  private Viewer viewer(Frame frame) {
    Viewer v = viewers.get(frame.viewer);
    Checks.require(v != null && v.frame.equals(frame) && current(frame), "Stale HUD recipient");
    return v;
  }

  private boolean register(Viewer v, Emission emission) {
    Checks.require(
        emission.id != null && !emission.id.isEmpty() && emission.id.length() <= 256,
        "Invalid HUD event identity");
    Emission previous = v.identities.get(emission.id);
    if (previous != null) {
      Checks.require(previous.same(emission), "HUD event identity reused with different content");
      return false;
    }
    Checks.require(
        v.identities.size() < 65536 && v.chat.size() + v.titles.size() < 4096,
        "HUD event ownership limit");
    v.identities.put(emission.id, emission);
    return true;
  }

  /**
   * Caller supplies a committed domain event identity and its captured typed actor/target context.
   */
  public void chat(
      Frame frame, String eventId, String key, Map<String, TextCatalog.Value> context) {
    primary();
    Viewer v = viewer(frame);
    Emission e =
        new Emission(
            frame,
            "chat/" + eventId,
            Kind.CHAT,
            renderer.text(key, port.locale(frame), context),
            "",
            0,
            0,
            0);
    if (register(v, e)) v.chat.add(e);
  }

  /** Short committed notices remain below down/dead/rescue/repair actionbar authority. */
  public void actionbarNotice(
      Frame frame, String eventId, String key, Map<String, TextCatalog.Value> context, int ticks) {
    primary();
    Checks.require(ticks > 0 && ticks <= 1200, "Invalid actionbar notice duration");
    Viewer v = viewer(frame);
    Emission e =
        new Emission(
            frame,
            "notice/" + eventId,
            Kind.ACTIONBAR,
            renderer.text(key, port.locale(frame), context),
            "",
            0,
            0,
            0);
    if (!register(v, e)) return;
    v.notice = e;
    v.noticeUntil = Math.addExact(arena.clock().serviceTick(), ticks);
    v.barAt = -1;
  }

  /** The door receipt publishes identical localized content through both channels. */
  public void doorOpened(Frame frame, String eventId, long sequence,
      Map<String, TextCatalog.Value> context) {
    chat(frame, eventId, "OpenDoor", context);
    title(frame, eventId + "/subtitle", Priority.DOOR, sequence, "blank", "OpenDoor", context);
  }

  /** Select only this publish batch's winning title; losing titles never play next tick. */
  public void title(
      Frame frame,
      String eventId,
      Priority priority,
      long inputSequence,
      String titleKey,
      String subtitleKey,
      Map<String, TextCatalog.Value> context) {
    primary();
    Checks.require(inputSequence >= 0, "Negative HUD input sequence");
    Objects.requireNonNull(priority);
    Viewer v = viewer(frame);
    String locale = port.locale(frame);
    Emission e =
        new Emission(
            frame,
            "title/" + eventId,
            Kind.TITLE,
            renderer.text(titleKey, locale, context),
            subtitleKey == null ? "" : renderer.text(subtitleKey, locale, context),
            renderer.fadeIn,
            priority == Priority.TERMINAL ? renderer.resultStay : renderer.titleStay,
            renderer.fadeOut);
    if (!register(v, e)) return;
    if (v.terminal) return;
    if (v.choice == null
        || priority.compareTo(v.choice.priority) > 0
        || priority == v.choice.priority && inputSequence >= v.choice.sequence)
      v.choice = new TitleChoice(e, priority, inputSequence);
  }

  /** Mandatory call from actual Services.publish; transport failures do not mutate gameplay. */
  public boolean publish() {
    primary();
    Checks.require(arena.phase() == ArenaEventLoop.Phase.P10, "HUD publish outside P10");
    boolean done = true;
    // Snapshot shared names/counts once, before any platform projection can run callbacks.
    Map<UUID, TextCatalog.Value> names = new HashMap<>();
    for (PlayerSession p : arena.life().players())
      names.put(p.id, Objects.requireNonNull(port.displayName(p)));
    int children = port.childAlive(), queued = port.queuedChildren();
    for (Viewer v : new ArrayList<>(viewers.values())) {
      if (!current(v.frame)) {
        detach(v.frame);
        continue;
      }
      try {
        v.desired =
            renderer.capture(
                arena,
                v.frame,
                port.locale(v.frame),
                names,
                port.repairing(arena.life().player(v.frame.viewer)),
                children,
                queued,
                port.kills(v.frame.viewer),
                port.region(arena.life().player(v.frame.viewer)));
        if (v.choice != null) {
          while (!v.titles.isEmpty()) {
            port.retire(v.titles.peek());
            v.titles.remove();
          }
          v.titles.add(v.choice.emission);
          if (v.choice.priority == Priority.TERMINAL) v.terminal = true;
          v.choice = null;
        }
        busy = true;
        if (!flush(v)) done = false;
      } catch (RuntimeException error) {
        done = false;
        port.failed(v.frame, error);
      } finally {
        busy = false;
      }
    }
    return done;
  }

  private boolean flush(Viewer v) {
    HudRenderer.View desired = v.desired;
    boolean changedState =
        v.last == null
            || !desired.locale.equals(v.last.locale)
            || desired.matchState != v.last.matchState
            || desired.life != v.last.life;
    boolean done = true;
    if (changedState || v.boardAt < 0 || desired.serviceTick - v.boardAt >= renderer.sidebarTicks) {
      try {
        if (port.sidebar(desired)) v.boardAt = desired.serviceTick;
        else done = false;
      } catch (RuntimeException failure) {
        done = false;
        port.failed(v.frame, failure);
      }
    }
    // An offered message survives a newer desired value until its exact receipt is known.
    if (v.bar != null) {
      if (port.send(v.bar)) {
        v.sentBar = v.bar.text;
        v.sentLocale = v.barLocale;
        v.sentChannel = v.barChannel;
        v.bar = null;
        v.barAt = desired.serviceTick;
      } else done = false;
    }
    if (v.notice != null && arena.clock().serviceTick() >= v.noticeUntil) v.notice = null;
    boolean notice =
        v.notice != null
            && (desired.channel == HudRenderer.Channel.EMPTY
                || desired.channel == HudRenderer.Channel.RELOAD
                || desired.channel == HudRenderer.Channel.COOLDOWN);
    HudRenderer.Channel channel = notice ? HudRenderer.Channel.NOTICE : desired.channel;
    String actionbar = notice ? v.notice.text : desired.actionbar;
    int interval = channel == HudRenderer.Channel.DOWNED ? 2 : 5;
    boolean changedChannel = channel != v.sentChannel || !desired.locale.equals(v.sentLocale);
    if (v.bar == null
        && (changedState
            || changedChannel
            || v.barAt < 0
            || actionbar.isEmpty() && v.sentBar != null && !v.sentBar.isEmpty()
            || desired.serviceTick - v.barAt >= interval)) {
      // Empty is sent on first projection and on clearing a prior nonempty bar only.
      if (!actionbar.isEmpty() || v.sentBar == null || !v.sentBar.isEmpty()) {
        v.barChannel = channel;
        v.barLocale = desired.locale;
        v.bar =
            new Emission(
                v.frame,
                "bar/" + (v.barSequence = Math.addExact(v.barSequence, 1)),
                Kind.ACTIONBAR,
                actionbar,
                "",
                0,
                0,
                0);
        if (port.send(v.bar)) {
          v.sentBar = v.bar.text;
          v.sentLocale = v.barLocale;
          v.sentChannel = v.barChannel;
          v.bar = null;
          v.barAt = desired.serviceTick;
        } else done = false;
      } else v.barAt = desired.serviceTick;
    }
    if (!drain(v.chat)) done = false;
    if (!drain(v.titles)) done = false;
    v.last = desired;
    return done;
  }

  private boolean drain(Deque<Emission> queue) {
    int n = 0;
    while (!queue.isEmpty() && n++ < 32) {
      if (!port.send(queue.peek())) return false;
      queue.remove();
    }
    return queue.isEmpty();
  }
}

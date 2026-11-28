package io.github.tirededmaxer.zombies.presentation;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Captures current authority once in P10; views never retain live players or weapons. */
public final class HudRenderer {
  public enum Channel {
    EMPTY,
    NOTICE,
    DOWNED,
    DEAD,
    RESCUE,
    REPAIR,
    RELOAD,
    COOLDOWN
  }

  public static final class View {
    public final Frame frame;
    public final String locale, title, actionbar;
    public final List<String> lines;
    public final Channel channel;
    public final MatchStateMachine.State matchState;
    public final PlayerSession.LifeState life;
    public final long serviceTick, simulationTick;
    public final int remaining;

    private View(
        Frame frame,
        String locale,
        String title,
        List<String> lines,
        String actionbar,
        Channel channel,
        ArenaEventLoop arena,
        PlayerSession p,
        int remaining) {
      this.frame = frame;
      this.locale = locale;
      this.title = title;
      this.lines = Collections.unmodifiableList(new ArrayList<>(lines));
      this.actionbar = actionbar;
      this.channel = channel;
      this.remaining = remaining;
      matchState = arena.flow().state();
      life = p.life();
      serviceTick = arena.clock().serviceTick();
      simulationTick = arena.clock().simulationTick();
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ProfileSnapshot profile;
  private final TextCatalog texts;
  private final List<String> lineKeys = new ArrayList<>();
  private final List<String> waitingLineKeys = new ArrayList<>();
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM/dd/yy");
  public final int sidebarTicks, fadeIn, fadeOut, titleStay, resultStay;
  private final String titleKey;

  public HudRenderer(ProfileSnapshot profile) {
    this.profile = Objects.requireNonNull(profile);
    texts = new TextCatalog(profile);
    JsonObject ui = profile.document("ui-layouts"), board = ui.getAsJsonObject("scoreboard");
    titleKey = board.get("title").getAsString();
    for (JsonElement e : board.getAsJsonArray("lines")) lineKeys.add(e.getAsString());
    for (JsonElement e : board.getAsJsonArray("waiting_lines"))
      waitingLineKeys.add(e.getAsString());
    Checks.require(!waitingLineKeys.isEmpty() && waitingLineKeys.size() <= 15, "Invalid waiting HUD");
    Checks.require(!lineKeys.isEmpty() && lineKeys.size() <= 15, "Invalid game HUD");
    sidebarTicks = board.get("refresh_ticks").getAsInt();
    JsonObject times = ui.getAsJsonObject("title_timing");
    fadeIn = times.get("fade_in").getAsInt();
    fadeOut = times.get("fade_out").getAsInt();
    titleStay = times.get("stay").getAsInt();
    resultStay = times.get("win_lose_stay").getAsInt();
    Checks.require(
        sidebarTicks > 0 && fadeIn >= 0 && fadeOut >= 0 && titleStay >= 0 && resultStay >= 0,
        "Invalid HUD timing");
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "HUD off owner thread");
  }

  public String text(String key, String locale, Map<String, TextCatalog.Value> context) {
    primary();
    return texts.render(key, locale, context);
  }

  public static String seconds(int ticks) {
    Checks.require(ticks >= 0, "Negative countdown");
    // ceil(ticks/2)/10, without overflowing ticks+1.
    long tenths = ticks / 2L + ticks % 2;
    return tenths / 10 + "." + tenths % 10;
  }

  private String row(String locale, TextCatalog.Value display, String state) {
    Map<String, TextCatalog.Value> c = new HashMap<>();
    c.put("status_color", TextCatalog.Value.styled("&7"));
    c.put("state", TextCatalog.Value.styled(state));
    String name = display.styled ? TextCatalog.legacy(display.text) : display.text;
    while (true) {
      c.put(
          "displayName",
          display.styled ? TextCatalog.Value.styled(name) : TextCatalog.Value.plain(name));
      String rendered = text("score.player", locale, c);
      try {
        SidebarLine.split(rendered);
        return rendered;
      } catch (IllegalArgumentException unfit) {
        String raw = name.endsWith("…") ? name.substring(0, name.length() - 1) : name;
        Checks.require(
            !raw.isEmpty(), "HUD row cannot fit without truncating numeric/state fields");
        int cut = raw.offsetByCodePoints(raw.length(), -1);
        if (cut > 0 && raw.charAt(cut - 1) == '§') cut--;
        name = raw.substring(0, cut) + "…";
        // Remove a trailing format token before the ellipsis only when there is no visible
        // character left. A trusted rank with an invalid token is rejected, never guessed.
        if (cut == 0) {
          c.put("displayName", TextCatalog.Value.plain("…"));
          String minimal = text("score.player", locale, c);
          SidebarLine.split(minimal);
          return minimal;
        }
      }
    }
  }

  /** Preserve the label/colors and shorten only the dynamic area when the legacy wire is full. */
  private String areaLine(String locale, Map<String, TextCatalog.Value> context, String area) {
    int length=area.codePointCount(0,area.length());
    for(int keep=length;keep>=0;keep--){
      String value=keep==length?area:area.substring(0,area.offsetByCodePoints(0,keep))+"…";
      context.put("area",TextCatalog.Value.plain(value));
      String rendered=text("score.area",locale,context);
      try {SidebarLine.split(rendered);return rendered;}
      catch(IllegalArgumentException unfit){if(keep==0)throw unfit;}
    }
    throw new IllegalStateException("Unreachable sidebar area formatting");
  }

  public View capture(
      ArenaEventLoop arena,
      Frame frame,
      String locale,
      Map<UUID, TextCatalog.Value> names,
      boolean repairing,
      int childAlive,
      int queuedChildren,
      long kills,
      String regionId) {
    primary();
    Checks.require(
        arena.phase() == ArenaEventLoop.Phase.P10
            && arena.profile() == profile
            && arena.matchId().equals(frame.match)
            && arena.currentConnection(frame.viewer, frame.connection),
        "HUD capture requires actual current P10 arena");
    Checks.require(childAlive >= 0 && queuedChildren >= 0, "Negative child count");
    PlayerSession viewer = arena.life().player(frame.viewer);
    Checks.require(viewer.connected() && !viewer.permanentlyLeft(), "Unavailable HUD viewer");
    int remaining =
        arena.scheduler() == null
            ? 0
            : Math.addExact(arena.scheduler().remainingPlanned(), arena.scheduler().alive());
    remaining = Math.addExact(remaining, Math.addExact(childAlive, queuedChildren));
    Map<String, TextCatalog.Value> context = new HashMap<>();
    context.put("round", TextCatalog.Value.plain(Integer.toString(arena.flow().round())));
    context.put("count", TextCatalog.Value.plain(Integer.toString(remaining)));
    context.put("gold", TextCatalog.Value.plain(UiRenderer.gold(viewer.wallet.balance())));
    context.put("date", TextCatalog.Value.plain(LocalDate.now().format(DATE)));
    context.put("kills", TextCatalog.Value.plain(Long.toString(kills)));
    long elapsedSeconds = arena.clock().simulationTick() / 20;
    context.put("time", TextCatalog.Value.plain(
        String.format(Locale.ROOT, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)));
    SpatialDefinition.Region region = regionId == null ? null : profile.spatial.regions.get(regionId);
    String area=region == null ? "—" : locale.equals("zh_cn") ? region.zhName : region.enName;
    context.put("area", TextCatalog.Value.plain(area));
    context.put("players", TextCatalog.Value.plain(Integer.toString(arena.flow().roster().size())));
    context.put("capacity", TextCatalog.Value.plain(Integer.toString(arena.flow().capacity())));
    context.put(
        "seconds",
        TextCatalog.Value.plain(
            Long.toString((arena.flow().countdownRemainingTicks(arena.clock().serviceTick()) + 19) / 20)));
    String d = arena.flow().difficulty();
    String difficultyKey =
        d.equals("normal")
            ? "Difficulty/Normal"
            : d.equals("hard") ? "Difficulty/Hard" : "Difficulty/RIP";
    context.put(
        "difficulty",
        TextCatalog.Value.styled(text(difficultyKey, locale, Collections.emptyMap())));
    List<UUID> roster = new ArrayList<>(arena.flow().roster());
    Map<UUID, PlayerSession> admitted = new HashMap<>();
    for (PlayerSession player : arena.life().players()) admitted.put(player.id, player);
    List<String> lines = new ArrayList<>();
    boolean waiting = arena.flow().state() == MatchStateMachine.State.WAITING
        || arena.flow().state() == MatchStateMachine.State.COUNTDOWN;
    for (String configuredKey : waiting ? waitingLineKeys : lineKeys) {
      String key = configuredKey.equals("score.waiting_state")
          ? arena.flow().state() == MatchStateMachine.State.COUNTDOWN ? "score.starting" : "score.waiting"
          : configuredKey;
      if (key.startsWith("score.player:")) {
        int seat = Integer.parseInt(key.substring(key.indexOf(':') + 1));
        if (seat >= roster.size()) {
          lines.add("");
          continue;
        }
        PlayerSession p = admitted.get(roster.get(seat));
        // A roster seat is reserved before durable ingress and life registration have completed.
        if (p == null) {
          lines.add("");
          continue;
        }
        String state =
            !p.connected() || p.permanentlyLeft()
                ? text("QuitState", locale, Collections.emptyMap())
                : p.life() == PlayerSession.LifeState.DOWNED
                    ? text("ReviveState", locale, Collections.emptyMap())
                    : p.life() == PlayerSession.LifeState.DEAD
                        ? text("DeadState", locale, Collections.emptyMap())
                        : "§6" + UiRenderer.gold(p.wallet.balance());
        lines.add(
            row(
                locale,
                Objects.requireNonNull(names.get(p.id), "Missing roster display name"),
                state));
      } else lines.add(key.equals("blank") ? "" : key.equals("score.area")
          ? areaLine(locale,context,area) : text(key, locale, context));
    }
    for (String line : lines) SidebarLine.split(line);
    String bar = "";
    Channel channel = Channel.EMPTY;
    boolean game =
        arena.flow().active() || arena.flow().state() == MatchStateMachine.State.TECHNICAL_PAUSE;
    if (game && viewer.life() == PlayerSession.LifeState.DOWNED) {
      context.put("time", TextCatalog.Value.plain(seconds(viewer.bleedRemaining())));
      bar = text("ReviveActionBar", locale, context);
      channel = Channel.DOWNED;
    } else if (game && viewer.life() == PlayerSession.LifeState.DEAD) {
      bar = text("death.actionbar", locale, context);
      channel = Channel.DEAD;
    } else if (game && viewer.rescueTarget() != null) {
      PlayerSession target = arena.life().player(viewer.rescueTarget());
      Checks.require(
          target.life() == PlayerSession.LifeState.DOWNED && viewer.id.equals(target.rescueOwner()),
          "Inconsistent rescue HUD owner");
      int required =
          viewer.loadout.hasPerk("fast_revive")
              ? target.rules.fastRescueTicks
              : target.rules.rescueTicks;
      context.put(
          "time",
          TextCatalog.Value.plain(seconds(Math.max(0, required - target.rescueProgress()))));
      context.put("displayName", Objects.requireNonNull(names.get(target.id)));
      bar = text("revive.progress", locale, context);
      channel = Channel.RESCUE;
    } else if (game && repairing) {
      bar = text("WindowRepairInformation", locale, context);
      channel = Channel.REPAIR;
    } else if (game && viewer.life() == PlayerSession.LifeState.ALIVE) {
      WeaponInstance w = viewer.loadout.selectedWeapon();
      if (w != null && w.reloadEndTick() > arena.clock().simulationTick()) {
        bar = text("WeaponReloadInformation", locale, context);
        channel = Channel.RELOAD;
      }
    }
    return new View(
        frame,
        locale,
        text(titleKey, locale, context),
        lines,
        bar,
        channel,
        arena,
        viewer,
        remaining);
  }
}

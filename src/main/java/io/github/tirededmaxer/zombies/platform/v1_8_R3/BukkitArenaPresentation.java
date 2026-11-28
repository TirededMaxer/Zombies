package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import com.google.gson.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.MobLifecycleService;
import io.github.tirededmaxer.zombies.persistence.MatchRecordStore;
import io.github.tirededmaxer.zombies.player.PlayerSession;
import io.github.tirededmaxer.zombies.weapon.WeaponCombatService;
import io.github.tirededmaxer.zombies.presentation.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.craftbukkit.v1_8_R3.CraftSound;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;

/** Production presentation, practice targets, final statistics and confirmed world-return owner. */
public final class BukkitArenaPresentation implements BukkitArenaGraph.Presentation {
  private static final class Pending {
    final LegacyPacketSender.Frame frame;
    final String id;
    final Packet<?> packet;
    final long created;
    final int particles;
    final String particleGroup;
    boolean attempted;
    ClientChunkTracker.Ticket ticket;

    Pending(
        LegacyPacketSender.Frame frame,
        String id,
        Packet<?> packet,
        long created,
        int particles,
        String particleGroup) {
      this.frame = frame;
      this.id = id;
      this.packet = packet;
      this.created = created;
      this.particles = particles;
      this.particleGroup = particleGroup;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final BukkitZombiesRuntime runtime;
  private final BukkitWorldLifecycle worlds;
  private final BukkitWorldLifecycle.Instance instance;
  private final Map<LegacyPacketSender.Frame, Set<LegacyViewerResources.Key>> dummyKeys =
      new HashMap<>();
  private final Map<LegacyPacketSender.Frame, Set<LegacyViewerResources.Key>> projectileKeys =
      new HashMap<>();
  private final Map<LegacyPacketSender.Frame, Long> chestNotes = new HashMap<>();
  private final Map<LegacyPacketSender.Frame, Set<BlockPos>> flameBlocks = new HashMap<>();
  private final Map<LegacyPacketSender.Frame, Long> nextPractice = new HashMap<>();
  private final Map<String, List<LegacyViewerResources.LivingView>> dummies = new HashMap<>();
  private final List<Vec3> anchors = new ArrayList<>();
  private final List<Pending> pending = new ArrayList<>();
  private final List<NativeMobPlatform.SkillFrame> skills = new ArrayList<>();
  private final Set<LegacyPacketSender.Frame> resultSent = new HashSet<>();
  private BukkitArenaGraph graph;
  private RayQuery rays;
  private TextCatalog texts;
  private long sequence, mobThrough, hitThrough, damageThrough, traceThrough;
  private boolean terminal, closed;

  public BukkitArenaPresentation(
      BukkitZombiesRuntime runtime,
      BukkitWorldLifecycle worlds,
      BukkitWorldLifecycle.Instance instance) {
    this.runtime = Objects.requireNonNull(runtime);
    this.worlds = Objects.requireNonNull(worlds);
    this.instance = Objects.requireNonNull(instance);
  }

  private void primary() {
    Checks.require(
        Thread.currentThread() == owner && Bukkit.isPrimaryThread(),
        "Arena presentation off owner");
  }

  @Override
  public void attach(BukkitArenaGraph graph) {
    primary();
    Checks.require(this.graph == null && graph.world() == instance, "Foreign presentation graph");
    this.graph = graph;
    rays = new RayQuery(instance.collision());
    texts = new TextCatalog(graph.loop().profile());
    anchors.add(graph.loop().profile().ui.practiceAnchor);
    for (String locale : Arrays.asList("zh_cn", "en_us")) {
      List<LegacyViewerResources.LivingView> models = new ArrayList<>();
      for (Vec3 anchor : anchors) {
        Map<Integer, Object> metadata = new TreeMap<>();
        metadata.put(0, (byte) 0);
        metadata.put(2, texts.render("PracticeDummy/Name", locale, Collections.emptyMap()));
        metadata.put(3, (byte) 1);
        metadata.put(4, (byte) 1);
        metadata.put(6, 20F);
        metadata.put(12, (byte) 0); // Adult zombie.
        metadata.put(13, (byte) 0); // No villager form.
        metadata.put(14, (byte) 0); // No conversion animation.
        metadata.put(15, (byte) 1); // No AI; no movement/head tracking.
        models.add(
            new LegacyViewerResources.LivingView(
                LegacyPacketFactory.Role.ZOMBIE,
                anchor,
                graph.loop().profile().ui.practiceYaw,
                0,
                graph.loop().profile().ui.practiceYaw,
                LegacyPacketFactory.watcher(LegacyPacketFactory.Role.ZOMBIE, metadata),
                Arrays.asList(null, null, null, null, null),
                "practice.dummy"));
      }
      dummies.put(locale, Collections.unmodifiableList(models));
    }
  }

  @Override
  public void serviceTick(long tick) {
    primary();
    pending.removeIf(p -> !p.attempted && (tick > p.created || !graph.displays().current(p.frame)));
    nextPractice.keySet().removeIf(f -> !graph.displays().current(f));
    dummyKeys.keySet().removeIf(f -> graph.displays().resources(f) == null);
    projectileKeys.keySet().removeIf(f -> graph.displays().resources(f) == null);
    chestNotes.keySet().removeIf(f -> !graph.displays().current(f));
    resultSent.removeIf(f -> graph.displays().resources(f) == null);
  }

  @Override
  public boolean resourcesReady() {
    primary();
    return !closed && graph != null && anchors.size() == 1 && dummies.size() == 2;
  }

  @Override
  public void prisonSkillEffect(UUID request,String kind,Vec3 from,Vec3 to) {
    primary();if(terminal)return;String id="prison/skill/"+request;
    if(kind.equals("heal"))nearby(id,to,LegacyPacketFactory.particles(EnumParticle.HEART,false,
        to.add(new Vec3(0,1,0)),new Vec3(.4,.5,.4),0,8),8,id);
    else if(kind.equals("lightning"))instance.world().strikeLightningEffect(new Location(instance.world(),to.x,to.y,to.z));
    else if(kind.equals("turret")) {
      Vec3 delta=to.subtract(from);for(int i=0;i<4;i++) {
        Vec3 point=from.add(delta.scale(i/4D));nearby(id+"/"+i,point,LegacyPacketFactory.particles(EnumParticle.CRIT,false,point,new Vec3(0,0,0),0,1),1,id);
      }
    }
  }

  @Override
  public void nativeSkill(NativeMobPlatform.SkillFrame frame) {
    primary();
    Checks.require(frame.plan.match.equals(instance.matchId), "Foreign native skill");
    if (!terminal && frame.emitted > 0 && skills.size() < 128) skills.add(frame);
  }

  private List<LegacyPacketSender.Frame> frames() {
    List<LegacyPacketSender.Frame> values = new ArrayList<>();
    for (PlayerSession p : graph.life().players()) {
      LegacyPacketSender.Frame frame =
          graph.displays().frame(p.id, graph.loop().connectionGeneration(p.id));
      if (frame != null && graph.displays().current(frame)) values.add(frame);
    }
    return values;
  }

  private void feedback(LegacyPacketSender.Frame frame, String id, Packet<?> packet) {
    feedback(frame, id, packet, 0, null);
  }

  private void feedback(
      LegacyPacketSender.Frame frame, String id, Packet<?> packet, int particles, String group) {
    Checks.require(
        !(packet instanceof PacketPlayOutWorldParticles) || particles > 0,
        "Unbudgeted raw particle packet");
    if (pending.size() >= 1024 || !graph.displays().current(frame)) return;
    pending.add(
        new Pending(frame, id, packet, graph.loop().clock().serviceTick(), particles, group));
  }

  private void nearby(String id, Vec3 position, Packet<?> packet) {
    nearby(id, position, packet, 0, null);
  }

  private void nearby(String id, Vec3 position, Packet<?> packet, int particles, String group) {
    for (LegacyPacketSender.Frame frame : frames())
      if (graph.displays().feet(frame).distanceSquared(position) <= 48D * 48D)
        feedback(frame, id, packet, particles, group);
  }

  private void nearbySound(String id, Vec3 position, EffectContent.Event sound, UUID actor) {
    for (LegacyPacketSender.Frame frame : frames()) {
      Vec3 feet = graph.displays().feet(frame);
      boolean listener = sound.listenerPosition && frame.viewer.equals(actor);
      if ((!sound.buyerOnly || frame.viewer.equals(actor))
          && (listener || feet.distanceSquared(position) <= sound.soundRadiusSquared))
        feedback(frame, id, LegacyEffectPort.sound(sound, listener ? ears(frame) : position, listener));
    }
  }

  private void spatialSound(String id, Vec3 position, Sound sound, float volume, float pitch) {
    nearby(id, position, LegacyPacketFactory.sound(CraftSound.getSound(sound), position, volume, pitch));
  }

  private void globalSound(String id, Sound sound, float volume, float pitch) {
    for (LegacyPacketSender.Frame frame : frames())
      feedback(frame, id, LegacyPacketFactory.listenerSound(CraftSound.getSound(sound), ears(frame), volume, pitch));
  }

  @Override
  public void practice(LegacyPacketSender.Frame frame, boolean fire) {
    primary();
    MatchStateMachine.State state = graph.loop().flow().state();
    Player player = graph.displays().viewer(frame);
    if (terminal
        || player == null
        || !graph.displays().current(frame)
        || state != MatchStateMachine.State.WAITING && state != MatchStateMachine.State.COUNTDOWN
        || player.getInventory().getHeldItemSlot() != 1
        || !graph.ui().slotCurrent(frame, 1)) return;
    if (!fire) return; // Infinite practice ammunition has no reload/empty/headshot sounds.
    long tick = graph.loop().clock().serviceTick();
    if (tick < nextPractice.getOrDefault(frame, 0L)) return;
    nextPractice.put(frame, tick + 10);
    Location eye = player.getEyeLocation();
    Vec3 start = new Vec3(eye.getX(), eye.getY(), eye.getZ());
    org.bukkit.util.Vector look = eye.getDirection();
    Vec3 direction = new Vec3(look.getX(), look.getY(), look.getZ()).normalize();
    RayQuery.BlockHit block = rays.firstBlock(start, direction, 48, p -> false);
    double distance = block == null ? 48 : block.distance;
    boolean hit = false;
    for (Vec3 anchor : anchors) {
      double target =
          new Bounds(anchor.add(new Vec3(-.3, 0, -.3)), anchor.add(new Vec3(.3, 1.95, .3)))
              .ray(start, direction, distance);
      if (target < distance) {
        distance = target;
        hit = true;
      }
    }
    Vec3 end = start.add(direction.scale(distance));
    String id = "practice/" + frame.viewer + "/" + (++sequence);
    EffectContent.Event sound = graph.loop().profile().effects.events.get("weapon.pistol.attack");
    nearbySound(id + "/fire", start, sound, frame.viewer);
    EffectContent.Preset preset = graph.loop().profile().effects.presets.get("bullet");
    int points = Math.min(preset.maxPoints, Math.max(1, (int) Math.ceil(distance / .5) + 1));
    for (int i = 0; i < points; i++) {
      Vec3 point = points == 1 ? end : start.add(direction.scale(distance * i / (points - 1)));
      nearby(
          id + "/particle/" + i,
          point,
          LegacyEffectPort.particles(preset, point, preset.count),
          preset.count,
          id + "/trail");
    }
    if (hit) {
      feedback(
          frame,
          id + "/hit",
          LegacyPacketFactory.listenerSound(CraftSound.getSound(Sound.ORB_PICKUP), ears(frame), .5F, 1F));
      graph.displays().hud().actionbarNotice(
          frame, id + "/hit-notice", "practice.hit", Collections.emptyMap(), 20);
      for (LegacyPacketSender.Frame observer : frames()) {
        LegacyViewerResources resources = graph.displays().resources(observer);
        if (resources == null) continue;
        for (LegacyViewerResources.Key key :
            dummyKeys.getOrDefault(observer, Collections.emptySet())) {
          PacketPlayOutAnimation animation = resources.hurtAnimation(key);
          if (animation != null) feedback(observer, id + "/hurt", animation);
        }
      }
    }
  }

  public void windowBroken(io.github.tirededmaxer.zombies.world.WindowService.BreakEvent event) {
    primary();
    Vec3 at = event.board.center();
    String id = "window/fragments/" + event.sequence;
    nearby(id, at, LegacyPacketFactory.particles(EnumParticle.BLOCK_CRACK, false, at,
        new Vec3(.3, .25, .3), .08F, 24, event.original.id | event.original.data << 12), 24, id);
  }

  @Override
  public void publish(
      List<MobLifecycleService.Event> mobs,
      List<ArenaCombatServices.HitEvent> hits,
      List<EnemyCombatService.DamageEvent> damage,
      List<BukkitCombatPort.Trace> traces) {
    primary();
    for (MobLifecycleService.Event event : mobs) {
      if (event.sequence <= mobThrough) continue;
      if (!terminal && event.kind == MobLifecycleService.EventKind.SPAWNED
          && event.plan.definition.boss()
          && event.tick == graph.loop().clock().simulationTick()) {
        // Effect-only Bukkit lightning produces the native flash without damage or ignition.
        instance.world().strikeLightningEffect(new Location(instance.world(),
            event.feet.x, event.feet.y, event.feet.z));
        for (LegacyPacketSender.Frame frame : frames()) {
          Vec3 ears = ears(frame);
          feedback(frame, "boss/thunder/" + event.sequence,
              LegacyPacketFactory.listenerSound(CraftSound.getSound(Sound.AMBIENCE_THUNDER), ears, 1F, 1F));
          feedback(frame, "boss/flash/" + event.sequence,
              LegacyPacketFactory.particles(EnumParticle.EXPLOSION_HUGE, true,
                  event.feet.add(new Vec3(0, 1, 0)), new Vec3(0, 0, 0), 0, 1), 1,
              "boss/flash/" + event.sequence);
        }
      }
      if (!terminal && event.kind == MobLifecycleService.EventKind.KILLED
          && event.plan.mob.equals("Lil Bombie")
          && event.tick == graph.loop().clock().simulationTick()) {
        String id = "mob/lil-death/" + event.sequence;
        Vec3 at = event.feet.add(new Vec3(0, .5, 0));
        nearby(id, at, LegacyPacketFactory.particles(EnumParticle.EXPLOSION_LARGE,
            false, at, new Vec3(0, 0, 0), 0, 1), 1, id);
        spatialSound(id + "/sound", at, Sound.EXPLODE, .8F, 1.2F);
      }
      if (event.kind == MobLifecycleService.EventKind.KILLED
          && event.plan.definition.boss()
          && event.tick <= graph.loop().clock().simulationTick())
        globalSound("boss/defeated/" + event.sequence, Sound.IRONGOLEM_DEATH, .85F, .8F);
      mobThrough = event.sequence;
    }
    Set<UUID> hitSounds = new HashSet<>();
    Set<Long> hurtMobs = new HashSet<>();
    for (ArenaCombatServices.HitEvent hit : hits) {
      if (hit.sequence <= hitThrough) continue;
      Entity entity = graph.nativeMobs().entity(hit.target);
      if (entity != null && hit.appliedHp > 0
          && hit.tick == graph.loop().clock().simulationTick() && hurtMobs.add(hit.target))
        nearby("mob/hurt/" + hit.sequence, hit.point,
            !hit.ranged && !hit.periodic && hit.damageKind.equals("WEAPON")
                ? LegacyPacketFactory.hurtAnimation(entity.getId())
                : LegacyPacketFactory.hurtStatus(entity.getId()));
      if (hit.ranged && hit.appliedHp > 0 && !hit.periodic && hit.damageKind.equals("WEAPON")
          && hit.tick == graph.loop().clock().simulationTick() && hitSounds.add(hit.owner)) {
          LegacyPacketSender.Frame frame = graph.displays().frame(hit.owner,
              graph.loop().connectionGeneration(hit.owner));
          if (frame != null) feedback(frame, "weapon/hit/" + hit.sequence,
              LegacyPacketFactory.listenerSound(CraftSound.getSound(Sound.ORB_PICKUP), ears(frame), .5F, 1F));
      }
      hitThrough = hit.sequence;
    }
    for (EnemyCombatService.DamageEvent hit : damage) {
      if (hit.sequence <= damageThrough) continue;
      Player p = runtime.recovery().online(hit.player);
      PlayerSession target = graph.life().player(hit.player);
      if (p instanceof CraftPlayer
          && p.getWorld() == instance.world()
          && hit.appliedHp > 0
          && hit.tick == graph.loop().clock().simulationTick()
          && target.deathGeneration() == hit.deathGeneration
          && target.life() == hit.life) {
        nearby(
            "player/hurt/" + hit.sequence,
            hit.feet,
            new PacketPlayOutAnimation(((CraftPlayer) p).getHandle(), 1));
        if (hit.life == PlayerSession.LifeState.ALIVE)
          nearby("player/hurt-sound/" + hit.sequence, hit.feet,
              LegacyEffectPort.playerHurt(hit.feet));
      }
      damageThrough = hit.sequence;
    }
    int trails = 0;
    for (BukkitCombatPort.Trace trace : traces) {
      if (trace.sequence <= traceThrough) continue;
      if(!terminal && trace.kind.equals("weapon/black_hole_explode")
          && trace.tick==graph.loop().clock().simulationTick()) {
        String id="weapon/black-hole/explode/"+trace.sequence;
        nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.EXPLOSION_LARGE,false,
            trace.to,new Vec3(0,0,0),0,1),1,id);
      }
      if (!terminal
          && trace.kind.startsWith("enemy/")
          && trace.tick == graph.loop().clock().simulationTick()
          && trails++ < 32) {
        if(trace.kind.startsWith("enemy/prison/")) {
          String id="prison/combat/"+trace.sequence;
          if(trace.kind.endsWith("_explosion")) {
            nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.EXPLOSION_NORMAL,false,
                trace.to,new Vec3(.1,.1,.1),0,2),2,id);
            spatialSound(id+"/sound",trace.to,Sound.EXPLODE,.6F,1.2F);
          }else if(trace.kind.contains("/arrow_"))nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.CRIT,false,
              trace.to,new Vec3(.025,.025,.025),0,2),2,id);
          traceThrough=trace.sequence;continue;
        }
        if(trace.kind.startsWith("enemy/warden/")) {
          PrisonWardenContent rule=graph.loop().profile().prisonWarden;
          String ability=trace.kind.substring("enemy/warden/".length());String id="warden/ability/"+trace.sequence;
          if(rule!=null && (ability.startsWith("windup/") || ability.startsWith("warning/"))) {
            boolean announce=ability.startsWith("windup/");String name=ability.substring(ability.indexOf('/')+1);
            if(announce)for(LegacyPacketSender.Frame frame:frames())
              graph.displays().hud().chat(frame,id,"prison.warden.warning",
                  Collections.singletonMap("ability",TextCatalog.Value.plain(rule.abilityName(name,graph.displays().locale(frame)))));
            nearby(id+"/warning",trace.to,LegacyPacketFactory.sound(rule.warningSound,trace.to,
                (float)rule.warningVolume,(float)rule.warningPitch));
          } else if(rule!=null && ability.equals("lightning"))
            instance.world().strikeLightningEffect(new Location(instance.world(),trace.to.x,trace.to.y,trace.to.z));
          traceThrough=trace.sequence;continue;
        }
        if (trace.kind.startsWith("enemy/wither/")) {
          String ability=trace.kind.substring("enemy/wither/".length());
          String id="wither/ability/"+trace.sequence;
          if (ability.equals("blocked")) {
            for (LegacyPacketSender.Frame frame : frames())
              if (frame.viewer.equals(trace.actor))
                graph.displays().hud().chat(frame,id,"bad_blood.wither.blocked",Collections.emptyMap());
          } else if (ability.startsWith("windup/")) {
            String key="bad_blood.wither."+ability.substring("windup/".length());
            for (LegacyPacketSender.Frame frame : frames())
              graph.displays().hud().chat(frame,id,key,Collections.emptyMap());
            nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.SMOKE_LARGE,false,
                trace.to.add(new Vec3(0,.2,0)),new Vec3(.4,.15,.4),.02F,12),12,id);
            spatialSound(id+"/sound",trace.from,Sound.WITHER_IDLE,.8F,.8F);
          } else if (ability.equals("lightning")) {
            instance.world().strikeLightningEffect(new Location(instance.world(),
                trace.to.x,trace.to.y,trace.to.z));
            spatialSound(id+"/sound",trace.to,Sound.AMBIENCE_THUNDER,.8F,1F);
          } else if (ability.equals("earthquake")) {
            nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.BLOCK_CRACK,false,
                trace.to,new Vec3(.4,.1,.4),.15F,24,1),24,id);
            spatialSound(id+"/sound",trace.to,Sound.EXPLODE,.8F,.6F);
          } else if (ability.equals("inferno")) {
            nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.FLAME,false,
                trace.to.add(new Vec3(0,1,0)),new Vec3(.3,.6,.3),.03F,20),20,id);
            spatialSound(id+"/sound",trace.to,Sound.FIRE_IGNITE,.8F,1F);
          } else if (ability.equals("cocoa")) {
            nearby(id,trace.to,LegacyPacketFactory.particles(EnumParticle.EXPLOSION_NORMAL,false,
                trace.to,new Vec3(.15,.15,.15),.04F,8),8,id);
            spatialSound(id+"/sound",trace.to,Sound.EXPLODE,.45F,1.5F);
          }
          traceThrough=trace.sequence;
          continue;
        }
        if (trace.kind.equals("enemy/beam")) {
          Vec3 delta = trace.to.subtract(trace.from);
          int points = Math.min(64, Math.max(1, (int) Math.ceil(Math.sqrt(delta.lengthSquared()) / .35)));
          for (int i = 0; i <= points; i++) {
            Vec3 point = trace.from.add(delta.scale(i / (double) points));
            String id = "enemy/beam/" + trace.sequence + "/" + i;
            nearby(id, point, LegacyPacketFactory.particles(EnumParticle.CRIT_MAGIC,
                false, point, new Vec3(0, 0, 0), 0, 1), 1, "enemy/beam/" + trace.sequence);
          }
          spatialSound("enemy/beam-sound/" + trace.sequence, trace.from, Sound.GHAST_FIREBALL, .55F, 1.65F);
          traceThrough = trace.sequence;
          continue;
        }
        EnumParticle particle =
            trace.family.equals("Witch") ? EnumParticle.SPELL_WITCH : trace.kind.equals("enemy/impact")
                ? trace.family.equals("Inferno") ? EnumParticle.EXPLOSION_LARGE : EnumParticle.EXPLOSION_NORMAL
                : trace.family.equals("Wither") ? EnumParticle.SMOKE_NORMAL
                    : trace.family.equals("Skelefish") ? EnumParticle.CRIT : EnumParticle.FLAME;
        nearby(
            "enemy/trace/" + trace.sequence,
            trace.to,
            LegacyPacketFactory.particles(
                particle, false, trace.to, new Vec3(.025, .025, .025), 0, 2),
            2,
            "enemy/trace/" + trace.sequence);
        if (trace.kind.equals("enemy/impact") && !trace.family.equals("Skelefish"))
          spatialSound("enemy/impact-sound/" + trace.sequence, trace.to,
              trace.family.equals("Witch") ? Sound.GLASS : Sound.EXPLODE, .6F, 1.2F);
      }
      traceThrough = trace.sequence;
    }
  }

  @Override
  public void publish(List<MatchStateMachine.Transition> changes, ArenaClock clock) {
    primary();
    Checks.require(graph.loop().phase() == ArenaEventLoop.Phase.P10, "Presentation outside P10");
    List<LegacyPacketSender.Frame> active = frames();
    boolean waiting =
        graph.loop().flow().state() == MatchStateMachine.State.WAITING
            || graph.loop().flow().state() == MatchStateMachine.State.COUNTDOWN;
    for (LegacyPacketSender.Frame frame : active) {
      try {
        LegacyViewerResources resources = graph.displays().resources(frame);
        if (resources == null) continue;
        Set<LegacyViewerResources.Key> keys =
            dummyKeys.computeIfAbsent(frame, f -> new HashSet<>());
        for (int i = 0; i < anchors.size(); i++) {
          LegacyViewerResources.Key key =
              new LegacyViewerResources.Key(
                  UUID.nameUUIDFromBytes(
                      (instance.matchId + "/practice/" + i).getBytes(StandardCharsets.UTF_8)),
                  0,
                  "practice.dummy");
          if (waiting
              && graph.displays().feet(frame).distanceSquared(anchors.get(i)) <= 48D * 48D) {
            keys.add(key);
            resources.living(key, clock.serviceTick(), dummies.get(locale(frame.viewer)).get(i));
          } else {
            if (keys.contains(key) && resources.remove(key)) keys.remove(key);
          }
        }
      } catch (RuntimeException error) {
        failed(frame, error);
      }
    }
    chestMusic(active);
    projectileModels(active, clock);
    fireTrailBlocks(active, clock);
    for (NativeMobPlatform.SkillFrame skill : skills) {
      if (!terminal && skill.plan.mob.equals("Endermite")
          && skill.phase == io.github.tirededmaxer.zombies.mob.MobAiService.SkillPhase.COOLDOWN) {
        String id = "skill/mite-teleport/" + skill.plan.id + "/" + skill.tick;
        nearby(id, skill.feet, LegacyPacketFactory.particles(EnumParticle.PORTAL, false,
            skill.feet, new Vec3(.3, .25, .3), .2F, 12), 12, id);

      }
      if (!terminal && skill.phase == io.github.tirededmaxer.zombies.mob.MobAiService.SkillPhase.EMITTING
          && skill.plan.definition.skill.explosion()) {
        String id = "skill/explosion/" + skill.plan.id + "/" + skill.tick;
        Vec3 at = skill.feet.add(new Vec3(0, .5, 0));
        boolean small = skill.plan.mob.equals("Lil Bombie");
        nearby(id, at, LegacyPacketFactory.particles(small ? EnumParticle.EXPLOSION_LARGE
            : EnumParticle.EXPLOSION_HUGE, false,
            at, new Vec3(0, 0, 0), 0, 1), 1, id);
        spatialSound(id + "/sound", at, Sound.EXPLODE, small ? .8F : 1F, small ? 1.2F : .9F);
      }
      Entity entity = graph.nativeMobs().entity(skill.plan.id);
      if (entity != null && !terminal)
        nearby(
            "skill/swing/" + skill.plan.id + "/" + skill.tick + "/" + skill.emitted,
            skill.feet,
            new PacketPlayOutAnimation(entity, 0));
    }
    skills.clear();
    if (terminal && graph.records().released()) {
      Optional<JsonObject> result = graph.records().resultView();
      if (result.isPresent())
        for (LegacyPacketSender.Frame frame : active) {
          if (resultSent.contains(frame)) continue;
          JsonObject summary = result.get();

          String outcome = summary.get("outcome").getAsString().toLowerCase(Locale.ROOT);
          resultLine(frame, "outcome", "result." + outcome, Collections.emptyMap());
          Map<String, TextCatalog.Value> overview = new HashMap<>();
          String difficulty = summary.get("difficulty").getAsString();
          boolean chinese = graph.displays().locale(frame).equals("zh_cn");
          String shownDifficulty = difficulty.equals("normal") ? (chinese ? "普通" : "Normal")
              : difficulty.equals("hard") ? (chinese ? "困难" : "Hard") : (chinese ? "安息" : "RIP");
          overview.put("difficulty", TextCatalog.Value.plain(shownDifficulty));
          overview.put("mapName", TextCatalog.Value.plain(texts.render(
              GameMap.forProfile(graph.loop().profile().id).textKey,
              graph.displays().locale(frame), Collections.emptyMap())));
          overview.put("time", TextCatalog.Value.plain(
              BukkitZombiesRuntime.time(summary.get("durationTicks").getAsLong())));
          resultLine(frame, "overview", "result.overview", overview);
          List<JsonObject> leaders = new ArrayList<>();
          for (JsonElement row : summary.getAsJsonArray("roster")) leaders.add(row.getAsJsonObject());
          leaders.sort(Comparator.comparingLong((JsonObject row) ->
              row.get("zombiesKilled").getAsLong()).reversed()
              .thenComparing(row -> row.get("name").getAsString()));
          if (!leaders.isEmpty()) {
            JsonObject leader = leaders.get(0);
            Map<String, TextCatalog.Value> values = new HashMap<>();
            values.put("displayName", TextCatalog.Value.plain(leader.get("name").getAsString()));
            values.put("value", TextCatalog.Value.plain(leader.get("zombiesKilled").getAsString()));
            resultLine(frame, "leader", "result.team_entry", values);
          }
          for (JsonObject entry : leaders) {
            if (!frame.viewer.toString().equals(entry.get("uuid").getAsString())) continue;
            Map<String, TextCatalog.Value> values = new HashMap<>();
            values.put("value", TextCatalog.Value.plain(entry.get("zombiesKilled").getAsString()));
            values.put("round", TextCatalog.Value.plain(entry.get("roundsSurvived").getAsString()));
            resultLine(frame, "combat", "result.personal_combat", values);
            values.put("value", TextCatalog.Value.plain(entry.get("doorsOpened").getAsString()));
            values.put("count", TextCatalog.Value.plain(entry.get("windowsRepaired").getAsString()));
            resultLine(frame, "building", "result.personal_building", values);
            values.put("value", TextCatalog.Value.plain(entry.get("teammatesRevived").getAsString()));
            values.put("count", TextCatalog.Value.plain(entry.get("deaths").getAsString()));
            values.put("time", TextCatalog.Value.plain(BukkitZombiesRuntime.time(
                entry.get("timeSurvivedTicks").getAsLong())));
            resultLine(frame, "life", "result.personal_life", values);
          }
          resultLine(frame, "ranking", summary.get("ranked").getAsBoolean()
              ? "result.space" : "result.unranked", Collections.emptyMap());

          resultSent.add(frame);
        }
    }
  }

  private Vec3 ears(LegacyPacketSender.Frame frame) {
    Player p = graph.displays().viewer(frame);
    if (p == null) return graph.displays().feet(frame).add(new Vec3(0, 1.62, 0));
    Location eye = p.getEyeLocation();
    return new Vec3(eye.getX(), eye.getY(), eye.getZ());
  }

  /** Four-second original note-box phrase, ending exactly when the80tick roll awards. */
  private void chestMusic(List<LegacyPacketSender.Frame> frames) {
    io.github.tirededmaxer.zombies.economy.ChestController chest = graph.economy().chest();
    if (terminal || chest.stage() != io.github.tirededmaxer.zombies.economy.ChestController.Stage.ROLLING) return;
    io.github.tirededmaxer.zombies.economy.ChestController.Transaction roll = chest.transaction();
    long age = graph.loop().commerceTick() - roll.started;
    if (age < 0 || age >= graph.loop().profile().chest.awardTicks || age % 5 != 0) return;
    int[] melody = {0, 4, 7, 12, 7, 4, 2, 7, 4, 7, 11, 14, 12, 7, 4, 12};
    int note = melody[(int) (age / 5) % melody.length];
    for (LegacyPacketSender.Frame frame : frames) {
      long stamp = graph.loop().commerceTick();
      if (chestNotes.getOrDefault(frame, -1L) == stamp
          || graph.displays().feet(frame).distanceSquared(chest.site().center) > 24D * 24D) continue;
      chestNotes.put(frame, stamp);
      feedback(frame, "chest/music/" + roll.receipt + "/" + age,
          LegacyPacketFactory.listenerSound(CraftSound.getSound(Sound.NOTE_PIANO), ears(frame),
              .65F, (float) Math.pow(2, (note - 12) / 12D)));
    }
  }

  private void resultLine(LegacyPacketSender.Frame frame, String id, String key,
      Map<String, TextCatalog.Value> values) {
    graph.displays().hud().chat(frame, "result/" + id, key, values);
  }

  @Override
  public void flushFeedback() {
    primary();
    Checks.require(graph.loop().phase() == ArenaEventLoop.Phase.P10, "Native feedback outside P10");
    long now = graph.loop().clock().serviceTick();
    Map<LegacyPacketSender.Frame, Map<String, List<Pending>>> groups = new LinkedHashMap<>();
    for (Pending p : pending)
      if (!p.attempted && p.created == now && p.particles > 0 && graph.displays().current(p.frame))
        groups
            .computeIfAbsent(p.frame, ignored -> new LinkedHashMap<>())
            .computeIfAbsent(p.particleGroup, ignored -> new ArrayList<>())
            .add(p);
    Set<Pending> selected = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Map.Entry<LegacyPacketSender.Frame, Map<String, List<Pending>>> viewer :
        groups.entrySet()) {
      try {
        for (List<Pending> points : viewer.getValue().values()) {
          int count =
              graph
                  .effects()
                  .reserveExternalParticles(
                      viewer.getKey(), points.size(), points.get(0).particles);
          for (int i = 0; i < count; i++)
            selected.add(points.get((int) EffectGeometry.index(i, count, points.size())));
        }
      } catch (RuntimeException error) {
        failed(viewer.getKey(), error);
      }
    }
    for (Iterator<Pending> i = pending.iterator(); i.hasNext(); ) {
      Pending p = i.next();
      try {
        if (p.created != now || !graph.displays().current(p.frame)) {
          if (!p.attempted || graph.displays().retireEvent(p.ticket, p.packet)) i.remove();
          continue;
        }
        if (!p.attempted) {
          if (p.particles > 0 && !selected.contains(p)
              || p.packet instanceof PacketPlayOutNamedSoundEffect
                  // The one boss-defeat cue must survive a same-tick burst of split/death sounds.
                  && !p.id.startsWith("boss/defeated/")
                  && !graph.effects().reserveExternalSound(p.frame)) {
            i.remove();
            continue;
          }
          p.ticket = graph.displays().ticket(p.frame);
          p.attempted = true;
        }
        if (graph.displays().event(p.frame, p.id, p.packet)) i.remove();
      } catch (RuntimeException error) {
        failed(p.frame, error);
      }
    }
  }

  @Override
  public void roundStarted(int round, boolean first, long tick) {
    nextPractice.clear();
  }

  private void projectileModels(List<LegacyPacketSender.Frame> active, ArenaClock clock) {
    MatchStateMachine.State state=graph.loop().flow().state();
    boolean battle=state==MatchStateMachine.State.ROUND_ACTIVE
        || state==MatchStateMachine.State.INTERMISSION && graph.loop().escaping();
    List<EnemyCombatService.Shot> shots =
        !terminal && battle
            ? graph.combat().enemy().projectiles()
            : Collections.emptyList();
    List<WeaponCombatService.BlackHoleView> holes=!terminal
        && battle
        ?graph.combat().weapons().blackHoles():Collections.emptyList();
    Map<LegacyViewerResources.Key, LegacyViewerResources.ProjectileView> models = new HashMap<>();
    for (LegacyPacketSender.Frame frame : active) {
      try {
        LegacyViewerResources resources = graph.displays().resources(frame);
        if (resources == null) continue;
        Set<LegacyViewerResources.Key> keys =
            projectileKeys.computeIfAbsent(frame, ignored -> new HashSet<>());
        Set<LegacyViewerResources.Key> desired = new HashSet<>();
        for(WeaponCombatService.BlackHoleView hole:holes) {
          if(graph.displays().feet(frame).distanceSquared(hole.position)>48D*48D)continue;
          UUID owner=UUID.nameUUIDFromBytes((instance.matchId+"/black-hole/"+hole.id).getBytes(StandardCharsets.UTF_8));
          LegacyViewerResources.Key key=new LegacyViewerResources.Key(owner,hole.bornTick,"weapon.black_hole");
          desired.add(key);keys.add(key);
          resources.projectile(key,clock.serviceTick(),new LegacyViewerResources.ProjectileView(
              LegacyPacketFactory.ProjectileType.COAL_BLOCK,hole.position,hole.velocity));
        }
        for (EnemyCombatService.Shot shot : shots) {
          if (graph.displays().feet(frame).distanceSquared(shot.position()) > 48D * 48D) continue;
          UUID owner =
              UUID.nameUUIDFromBytes(
                  (instance.matchId + "/enemy-shot/" + shot.id).getBytes(StandardCharsets.UTF_8));
          LegacyViewerResources.Key key =
              new LegacyViewerResources.Key(owner, shot.bornTick, "enemy.projectile");
          desired.add(key);
          keys.add(key);
          LegacyViewerResources.ProjectileView model =
              models.computeIfAbsent(
                  key,
                  ignored ->
                      new LegacyViewerResources.ProjectileView(
                          shot.item!=null?LegacyPacketFactory.ProjectileType.ITEM:shot.potion!=0
                              ? shot.potion==32660 ? LegacyPacketFactory.ProjectileType.POTION_POISON
                                  : shot.potion==32696 ? LegacyPacketFactory.ProjectileType.POTION_WEAKNESS
                                      : LegacyPacketFactory.ProjectileType.POTION_HARM
                              : shot.family.equals("Wither")
                              ? LegacyPacketFactory.ProjectileType.WITHER_SKULL
                              : shot.kind==MobSkill.Kind.ARROW || shot.family.equals("Skelefish") || shot.family.equals("Witch")
                              ? LegacyPacketFactory.ProjectileType.ARROW
                              : shot.blastRadius > 0
                                  ? LegacyPacketFactory.ProjectileType.FIREBALL
                                  : LegacyPacketFactory.ProjectileType.SMALL_FIREBALL,
                          shot.position(),
                          shot.velocity(),shot.item==null?null:new ItemStack(Item.getById(shot.item.legacyId),1,0)));
          resources.projectile(key, clock.serviceTick(), model);
        }
        for(EnemyCombatService.CocoaMine mine:graph.combat().enemy().cocoaMines()) {
          if(graph.displays().feet(frame).distanceSquared(mine.feet)>48D*48D)continue;
          UUID owner=UUID.nameUUIDFromBytes((instance.matchId+"/cocoa/"+mine.id).getBytes(StandardCharsets.UTF_8));
          LegacyViewerResources.Key key=new LegacyViewerResources.Key(owner,mine.id,"enemy.cocoa");
          desired.add(key);keys.add(key);
          Map<Integer,Object> metadata=new TreeMap<>();
          metadata.put(0,(byte)0x20);metadata.put(4,(byte)1);metadata.put(10,(byte)0x0E);
          metadata.put(14,new Vector3f(-90,0,0));
          ItemStack item=CraftItemStack.asNMSCopy(new org.bukkit.inventory.ItemStack(org.bukkit.Material.INK_SACK,1,(short)3));
          resources.living(key,clock.serviceTick(),new LegacyViewerResources.LivingView(
              LegacyPacketFactory.Role.ARMOR_STAND,mine.feet.add(new Vec3(.375,-.8,-.5)),0,0,0,
              LegacyPacketFactory.watcher(LegacyPacketFactory.Role.ARMOR_STAND,metadata),
              Arrays.asList(item,null,null,null,null),null));
        }
        for (Iterator<LegacyViewerResources.Key> it = keys.iterator(); it.hasNext(); ) {
          LegacyViewerResources.Key key = it.next();
          if (!desired.contains(key) && resources.remove(key)) it.remove();
        }
      } catch (RuntimeException error) {
        failed(frame, error);
      }
    }
  }

  private void fireTrailBlocks(List<LegacyPacketSender.Frame> active, ArenaClock clock) {
    if (active.isEmpty()) {
      flameBlocks.clear();
      return;
    }
    Set<BlockPos> desired = new HashSet<>();
    if (!terminal) for (EnemyCombatService.FirePatch patch : graph.combat().enemy().firePatches()) {
      if (patch.blockVisual) desired.add(patch.block);
      else if (clock.simulationTick() % 4 == 0) {
        String id = "fire/carpet/" + clock.serviceTick() + "/" + patch.block;
        nearby(id, patch.position, LegacyPacketFactory.particles(EnumParticle.FLAME, false,
            patch.position, new Vec3(.3, .08, .3), .02F, 6), 6, id);
      }
    }
    net.minecraft.server.v1_8_R3.World world =
        ((org.bukkit.craftbukkit.v1_8_R3.CraftWorld) instance.world()).getHandle();
    for (LegacyPacketSender.Frame frame : active) {
      Set<BlockPos> shown = flameBlocks.computeIfAbsent(frame, ignored -> new HashSet<>());
      for (Iterator<BlockPos> it = shown.iterator(); it.hasNext();) {
        BlockPos at = it.next();
        if (!desired.contains(at)) {
          feedback(frame, "fire/restore/" + clock.serviceTick() + "/" + at,
              LegacyPacketFactory.block(at, world.getType(new BlockPosition(at.x, at.y, at.z))));
          it.remove();
        }
      }
      for (BlockPos at : desired) if (shown.add(at) || clock.simulationTick() % 20 == 0)
        feedback(frame, "fire/show/" + clock.serviceTick() + "/" + at,
            LegacyPacketFactory.block(at, Blocks.FIRE.getBlockData()));
    }
  }

  @Override
  public void terminate(MatchStateMachine.State outcome, String reason) {
    terminal = true;
    nextPractice.clear();
    skills.clear();
  }

  @Override
  public boolean returnPlayers() {
    return runtime.returnPlayers(instance.matchId);
  }

  @Override
  public boolean disposeWorld() {
    return worlds.dispose(instance.matchId);
  }

  @Override
  public void leave(UUID player, boolean playAgain) {
    runtime.leave(player, playAgain);
  }

  @Override
  public void releasePlayer(Player player) {
    UUID id = player.getUniqueId();
    dummyKeys.keySet().removeIf(f -> f.viewer.equals(id));
    projectileKeys.keySet().removeIf(f -> f.viewer.equals(id));
    chestNotes.keySet().removeIf(f -> f.viewer.equals(id));
    flameBlocks.keySet().removeIf(f -> f.viewer.equals(id));
    nextPractice.keySet().removeIf(f -> f.viewer.equals(id));
    pending.removeIf(p -> p.frame.viewer.equals(id));
    resultSent.removeIf(f -> f.viewer.equals(id));
  }

  @Override
  public String locale(UUID player) {
    return runtime.locale(player);
  }

  @Override
  public int fireTicks(UUID player, long tick) {
    EnemyCombatService.Fire fire = graph.combat().enemy().fire(player);
    return fire == null ? 0 : (int) Math.min(32767, Math.max(0, fire.endTick - tick));
  }

  @Override
  public void rejected(UUID actor, ReasonCode reason) {
    runtime.rejected(actor, reason);
  }

  @Override
  public void fault(Throwable error, ArenaEventLoop.Phase phase) {
    runtime.fault(instance.matchId, phase, error);
  }

  @Override
  public void failed(UUID player, Throwable error) {
    runtime.fault(instance.matchId, graph.loop().phase(), error);
  }

  @Override
  public void failed(LegacyPacketSender.Frame frame, Throwable error) {
    failed(frame == null ? null : frame.viewer, error);
  }

  @Override
  public boolean released() {
    primary();
    if (closed || graph == null) return true;
    if (!pending.isEmpty() || !skills.isEmpty()) return false;
    for (Set<LegacyViewerResources.Key> keys : dummyKeys.values())
      if (!keys.isEmpty()) return false;
    for (Set<LegacyViewerResources.Key> keys : projectileKeys.values())
      if (!keys.isEmpty()) return false;
    return true;
  }

  @Override
  public void close() {
    primary();
    if (closed) return;
    Checks.require(released(), "Presentation still owns pending resources");
    closed = true;
    dummies.clear();
    anchors.clear();
    dummyKeys.clear();
    projectileKeys.clear();
    resultSent.clear();
    nextPractice.clear();
  }
}

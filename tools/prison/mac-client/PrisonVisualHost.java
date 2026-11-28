import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.internal.gson.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Private visual host only. Uses production room admission and never drives another test's arena. */
public final class PrisonVisualHost extends JavaPlugin implements org.bukkit.event.Listener {
  private BukkitArenaFactory factory;private final Set<UUID> joined=new HashSet<>();private boolean stopping;
  private String lastReview = "";
  private UUID reviewMatch;
  private io.github.tirededmaxer.zombies.player.Loadout.Snapshot reviewLoadout;
  private String room = "prison_1";
  private final List<String> rooms = new ArrayList<>(Collections.singletonList("prison_1"));
  private static Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
  public void onEnable(){
    try {
      if (Files.exists(Paths.get("visual-rooms.json"))) {
        rooms.clear();
        JsonArray configured = new JsonParser().parse(new String(
            Files.readAllBytes(Paths.get("visual-rooms.json")), StandardCharsets.UTF_8)).getAsJsonArray();
        for (JsonElement value : configured) rooms.add(value.getAsString());
      }
    } catch (Exception failure) { throw new IllegalStateException("Visual room configuration", failure); }
    Bukkit.getPluginManager().registerEvents(this, this);
    new BukkitRunnable(){public void run(){try{step();}catch(Exception error){error.printStackTrace();cancel();}}}.runTaskTimer(this,20,20);
  }
  @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR, ignoreCancelled=false)
  public void observeInput(org.bukkit.event.player.PlayerInteractEvent event) throws java.io.IOException {
    if (!event.getPlayer().getName().equals("PrisonVisual")) return;
    JsonObject row = new JsonObject();
    row.addProperty("time_ms", System.currentTimeMillis());
    row.addProperty("world", event.getPlayer().getWorld().getName());
    row.addProperty("action", event.getAction().name());
    Files.write(Paths.get("visual-native-input-events.jsonl"), (row.toString() + "\n").getBytes(StandardCharsets.UTF_8),
        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }
  @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR, ignoreCancelled=false)
  public void observeAnimation(org.bukkit.event.player.PlayerAnimationEvent event) throws java.io.IOException {
    if (!event.getPlayer().getName().equals("PrisonVisual")) return;
    JsonObject row = new JsonObject();
    row.addProperty("time_ms", System.currentTimeMillis());
    row.addProperty("world", event.getPlayer().getWorld().getName());
    row.addProperty("action", "ARM_SWING");
    Files.write(Paths.get("visual-native-input-events.jsonl"), (row.toString() + "\n").getBytes(StandardCharsets.UTF_8),
        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }
  private void step()throws Exception{
    if(factory==null){Object plugin=Bukkit.getPluginManager().getPlugin("Zombies");if(plugin==null)return;Object runtime=field(plugin,"runtime");if(runtime==null)return;factory=(BukkitArenaFactory)field(runtime,"factory");if(factory==null)return;}
    if(Files.exists(Paths.get("visual-shutdown.flag"))){if(!stopping){factory.stop();stopping=true;}if(factory.drained())Bukkit.shutdown();return;}
    if (Files.exists(Paths.get("visual-room.txt"))) {
      String selected = new String(Files.readAllBytes(Paths.get("visual-room.txt")), StandardCharsets.UTF_8).trim();
      if (!rooms.contains(selected)) throw new IllegalArgumentException("Unknown visual room");
      if (!room.equals(selected)) {
        room=selected;joined.clear();lastReview="";reviewMatch=null;reviewLoadout=null;
      }
    }
    Optional<BukkitArenaGraph> candidate=factory.graph(room);if(!candidate.isPresent()||!candidate.get().ready())return;
    BukkitArenaGraph graph=candidate.get();JsonObject status=new JsonObject();status.addProperty("status","production_graph_ready_for_native_macos_visual_inspection");status.addProperty("profile_revision",graph.loop().profile().revision);status.addProperty("managed_world",graph.world().world().getName());status.addProperty("flow",graph.loop().flow().state().name());
    status.addProperty("room_id",room);status.addProperty("profile_id",graph.loop().profile().id);
    JsonArray roomStates=new JsonArray();
    for (String id : rooms) {
      JsonObject state=new JsonObject();state.addProperty("room",id);
      Optional<BukkitArenaGraph> other=factory.graph(id);
      state.addProperty("ready",other.isPresent() && other.get().ready());
      if (other.isPresent() && other.get().ready()) {
        state.addProperty("profile",other.get().loop().profile().id);
        state.addProperty("world",other.get().world().world().getName());
        state.addProperty("match",other.get().loop().matchId().toString());
        state.addProperty("flow",other.get().loop().flow().state().name());
        Player visual=Bukkit.getPlayerExact("PrisonVisual");
        state.addProperty("visual_roster_member",visual!=null && other.get().loop().flow().roster().contains(visual.getUniqueId()));
      }
      roomStates.add(state);
    }
    status.add("rooms",roomStates);
    for(String name:Arrays.asList("PrisonVisual","PrisonWitness")){
      Player player=Bukkit.getPlayerExact(name);if(player==null||!player.isOnline())continue;
      if(!Files.exists(Paths.get("visual-admission-paused.flag"))&&!graph.loop().flow().roster().contains(player.getUniqueId())&&player.getTicksLived()>100){player.setOp(true);Bukkit.dispatchCommand(player,"zombies join "+room);}
      if(graph.loop().flow().roster().contains(player.getUniqueId()))joined.add(player.getUniqueId());
    }
    status.addProperty("admitted_visual_clients",joined.size());
    status.addProperty("power_on",graph.economy().shops().powerOn());
    if(graph.prisonBoiler()!=null)status.addProperty("boiler_state",graph.prisonBoiler().state().name());
    if(graph.prisonEscape()!=null)status.addProperty("escape_state",graph.prisonEscape().state().name());
    JsonArray openDoors=new JsonArray();
    for(String door:graph.loop().profile().spatial.doors.keySet())
      if(graph.doors().physicallyOpen(door))openDoors.add(door);
    status.add("physically_open_doors",openDoors);
    status.addProperty("chest_stage", graph.economy().chest().stage().name());
    status.addProperty("chest_site", graph.economy().chest().site().id);
    status.addProperty("commerce_tick", graph.loop().commerceTick());
    if (graph.loop().profile().prisonBuildables != null) {
      BukkitPrisonParts parts = (BukkitPrisonParts) field(graph, "prisonParts");
      if (parts != null) {
        JsonArray collected = new JsonArray();
        for (String part : parts.progress().collectedParts()) collected.add(part);
        status.add("collected_parts", collected);
        JsonArray recipes = new JsonArray();
        for (String recipe : graph.loop().profile().prisonBuildables.recipes.keySet())
          if (parts.progress().unlocked(recipe)) recipes.add(recipe);
        status.add("unlocked_recipes", recipes);
      }
    }
    io.github.tirededmaxer.zombies.economy.ChestController.Transaction roll = graph.economy().chest().transaction();
    if (roll != null) {
      status.addProperty("chest_prize", roll.prize);
      status.addProperty("chest_award", roll.award);
      status.addProperty("chest_deadline", roll.deadline);
    }
    Player visual = Bukkit.getPlayerExact("PrisonVisual");
    io.github.tirededmaxer.zombies.player.PlayerSession actor = null;
    if (visual != null)
      for (io.github.tirededmaxer.zombies.player.PlayerSession player : graph.life().players())
        if (player.id.equals(visual.getUniqueId())) actor = player;
    if (actor != null) {
      status.addProperty("visual_gold", actor.wallet.balance());
      status.addProperty("visual_health", actor.hp());
      status.addProperty("visual_walk_speed", visual.getWalkSpeed());
      JsonArray weapons = new JsonArray();
      for (io.github.tirededmaxer.zombies.weapon.WeaponInstance weapon : actor.loadout.weapons()) {
        JsonObject item = new JsonObject();
        item.addProperty("id", weapon.definition.id);
        item.addProperty("clip", weapon.clip());
        item.addProperty("reload_end", weapon.reloadEndTick());
        weapons.add(item);
      }
      status.add("visual_weapons", weapons);
      if (actor.loadout.skill() != null) {
        status.addProperty("visual_skill", actor.loadout.skill().definition.id);
        status.addProperty("skill_cooldown", actor.loadout.skill().remaining(graph.loop().clock().simulationTick()));
      }
      if (graph.prisonSkills() != null)
        status.addProperty("active_turrets", graph.prisonSkills().turrets().active().size());
    }
    Files.write(Paths.get("visual-host-status.json"),status.toString().getBytes(StandardCharsets.UTF_8));
    review(graph);
  }

  /** Isolated display fixture. Requests bind to a compiled shop or crafting station. */
  private void review(BukkitArenaGraph graph) throws Exception {
    Path input = Paths.get("visual-review-request.json");
    if (!Files.exists(input)) return;
    JsonObject request = new JsonParser().parse(new String(Files.readAllBytes(input), StandardCharsets.UTF_8)).getAsJsonObject();
    String id = request.get("id").getAsString();
    if (id.equals(lastReview)) return;
    Player viewer = Bukkit.getPlayerExact("PrisonVisual");
    if (viewer == null || !graph.loop().flow().roster().contains(viewer.getUniqueId())) return;
    lastReview = id;
    JsonObject response = new JsonObject();
    response.addProperty("id", id);
    try {
      io.github.tirededmaxer.zombies.player.PlayerSession actor = graph.life().player(viewer.getUniqueId());
      if (actor.life() != io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.ALIVE)
        throw new IllegalStateException("Review requires an active player");
      if (request.has("fund") && request.get("fund").getAsBoolean() && actor.wallet.balance() < 100000)
        actor.wallet.credit(100000 - actor.wallet.balance());
      if (request.has("skill")) {
        actor.loadout.replaceSkill(new io.github.tirededmaxer.zombies.player.SkillInstance(
            UUID.randomUUID(), Objects.requireNonNull(graph.loop().profile().skills.get(request.get("skill").getAsString()))));
        response.addProperty("skill_inventory_fixture", true);
      }
      if (request.has("weapon")) {
        actor.loadout.replaceWeapon(1, new io.github.tirededmaxer.zombies.weapon.WeaponInstance(
            UUID.randomUUID(), graph.loop().profile().weapon(request.get("weapon").getAsString()),
            request.has("level") ? request.get("level").getAsInt() : 0));
        response.addProperty("weapon_inventory_fixture", true);
      }
      if (request.has("owned")) {
        if (!graph.loop().matchId().equals(reviewMatch)) {
          reviewMatch = graph.loop().matchId();
          reviewLoadout = actor.loadout.snapshot();
        }
        double oldMaximum = actor.maxHealth();
        actor.loadout.undo(reviewLoadout);
        if (request.get("owned").getAsBoolean()) {
          io.github.tirededmaxer.zombies.definition.ShopContent.Product product = graph.loop().profile().shops.products.get(request.get("shop").getAsString());
          int level = request.has("level") ? request.get("level").getAsInt() : 0;
          switch (product.kind) {
            case ARMOR:
              actor.loadout.armor(product.armorPart, product.armor);
              break;
            case WEAPON:
              actor.loadout.replaceWeapon(1, new io.github.tirededmaxer.zombies.weapon.WeaponInstance(
                  UUID.randomUUID(), graph.loop().profile().weapon(product.item), level));
              break;
            case SKILL:
              actor.loadout.replaceSkill(new io.github.tirededmaxer.zombies.player.SkillInstance(
                  UUID.randomUUID(), graph.loop().profile().skills.get(product.item)));
              break;
            case PERK:
              int maximum = graph.loop().profile().shops.perkMaxLevels.get(product.item);
              int tier = request.has("level") ? level : maximum;
              if (tier < 1 || tier > maximum) throw new IllegalArgumentException("Review perk tier");
              actor.loadout.setPerk(0, product.item, tier);
              break;
            default:
              throw new IllegalArgumentException("Shop has no owned display state");
          }
        }
        actor.applyPerkHealthChange(oldMaximum);
        response.addProperty("loadout_fixture", true);
        response.addProperty("max_health", actor.maxHealth());
      }
      for (String region : graph.loop().profile().spatial.regions.keySet()) {
        if (!request.has("open_doors") || request.get("open_doors").getAsBoolean())
          graph.doors().unlockAutomatically(region);
        graph.regions().unlock(region);
      }
      Field power = graph.economy().shops().getClass().getDeclaredField("powerOn");
      power.setAccessible(true);
      power.setBoolean(graph.economy().shops(), request.get("power").getAsBoolean());
      if (request.has("active_chest")) {
        io.github.tirededmaxer.zombies.economy.ChestController chest = graph.economy().chest();
        if (chest.stage() != io.github.tirededmaxer.zombies.economy.ChestController.Stage.IDLE)
          throw new IllegalStateException("Active-site fixture requires an idle chest");
        String siteId = request.get("active_chest").getAsString();
        io.github.tirededmaxer.zombies.definition.SpatialDefinition.ChestSite selected =
            graph.loop().profile().spatial.chestSites.get(siteId);
        if (selected == null) throw new IllegalArgumentException("Unknown active-site fixture");
        Field site = chest.getClass().getDeclaredField("site");
        site.setAccessible(true);
        site.set(chest, selected);
        Field revision = chest.getClass().getDeclaredField("revision");
        revision.setAccessible(true);
        revision.setLong(chest, Math.addExact(revision.getLong(chest), 1));
        response.addProperty("active_site_fixture", siteId);
      }
      io.github.tirededmaxer.zombies.core.Vec3 stand;
      if (request.has("shop")) {
        io.github.tirededmaxer.zombies.definition.SpatialDefinition.Interaction shop = graph.loop().profile().spatial.interactions.get(request.get("shop").getAsString());
        stand = shop.stand;
        if (request.has("backoff")) {
          double backoff = request.get("backoff").getAsDouble();
          if (backoff < 0 || backoff > 2) throw new IllegalArgumentException("Review backoff");
          JsonArray normal = graph.loop().profile().document("spatial-adopted").getAsJsonArray("interactions");
          for (JsonElement element : normal) {
            JsonObject at = element.getAsJsonObject();
            if (!shop.id.equals(at.get("id").getAsString())) continue;
            JsonArray direction = at.getAsJsonArray("panel_normal");
            stand = stand.add(new io.github.tirededmaxer.zombies.core.Vec3(
                direction.get(0).getAsDouble() * backoff, 0, direction.get(2).getAsDouble() * backoff));
          }
        }
      } else if (request.has("pose")) {
        JsonArray point=request.getAsJsonArray("pose");
        if (point.size()!=3) throw new IllegalArgumentException("Review pose dimensions");
        stand=new io.github.tirededmaxer.zombies.core.Vec3(
            point.get(0).getAsDouble(),point.get(1).getAsDouble(),point.get(2).getAsDouble());
      } else if (request.has("part")) {
        String partId = request.get("part").getAsString();
        BukkitPrisonParts parts = (BukkitPrisonParts) field(graph, "prisonParts");
        io.github.tirededmaxer.zombies.definition.PrisonPartsContent.Site site = parts.selected(partId);
        org.bukkit.entity.ArmorStand model = parts.model(partId);
        if (site == null || model == null || !model.isValid())
          throw new IllegalArgumentException("Part model unavailable");
        stand = site.stand;
        if (request.has("part_render_y_offset")) {
          double offset = request.get("part_render_y_offset").getAsDouble();
          if (!Double.isFinite(offset) || Math.abs(offset) > 1)
            throw new IllegalArgumentException("Part render diagnostic offset");
          model.teleport(new org.bukkit.Location(model.getWorld(), site.origin.x,
              site.origin.y + offset, site.origin.z, site.yaw, 0));
          response.addProperty("part_render_y_offset_fixture", offset);
        }
        if (request.has("part_backoff")) {
          double backoff = request.get("part_backoff").getAsDouble();
          if (!Double.isFinite(backoff) || backoff < 0 || backoff > 2)
            throw new IllegalArgumentException("Part review backoff");
          double dx = stand.x - site.origin.x, dz = stand.z - site.origin.z;
          double distance = Math.hypot(dx, dz);
          if (distance == 0) throw new IllegalArgumentException("Part review direction");
          stand = stand.add(new io.github.tirededmaxer.zombies.core.Vec3(
              dx / distance * backoff, 0, dz / distance * backoff));
        }
        io.github.tirededmaxer.zombies.core.Vec3 target = site.origin.add(site.selectionOffset == null
            ? new io.github.tirededmaxer.zombies.core.Vec3(0, .5, 0) : site.selectionOffset);
        JsonArray selection = new JsonArray();
        selection.add(target.x); selection.add(target.y); selection.add(target.z);
        response.add("part_target", selection);
        response.addProperty("part_entity_id", model.getEntityId());
        response.addProperty("part_site", site.id);
      } else if (request.has("chest")) {
        String requested = request.get("chest").getAsString();
        io.github.tirededmaxer.zombies.definition.SpatialDefinition.ChestSite chest =
            requested.equals("active") ? graph.economy().chest().site()
                : graph.loop().profile().spatial.chestSites.get(requested);
        if (chest == null) throw new IllegalArgumentException("Unknown chest site");
        stand = chest.stand;
        response.addProperty("chest_site", chest.id);
        response.addProperty("active_chest_site", graph.economy().chest().site().id);
      } else {
        String table = request.get("table").getAsString();
        if (!graph.loop().profile().prisonWorkbenches.tables.containsKey(table))
          throw new IllegalArgumentException("Unknown workbench");
        JsonArray sites = new JsonParser().parse(new String(Files.readAllBytes(Paths.get("visual-workbench-sites.json")), StandardCharsets.UTF_8)).getAsJsonArray();
        stand = null;
        for (JsonElement element : sites) {
          JsonObject site = element.getAsJsonObject();
          if (!table.equals(site.get("id").getAsString()) || !site.get("reachable").getAsBoolean()) continue;
          JsonArray at = site.getAsJsonArray("stand");
          stand = new io.github.tirededmaxer.zombies.core.Vec3(at.get(0).getAsDouble(), at.get(1).getAsDouble(), at.get(2).getAsDouble());
        }
        if (stand == null) throw new IllegalArgumentException("Workbench has no measured stand");
      }
      if (!graph.regions().isOpen(graph.regions().regionAt(stand))
          || !io.github.tirededmaxer.zombies.world.StandingSpace.clearBodyInOwnedWater(
              graph.world().collision(), stand, .6, 1.8, graph.loop().profile().prisonBoiler==null
                  ? Collections.emptySet() : graph.loop().profile().prisonBoiler.floodCells))
        throw new IllegalArgumentException("Review stand intersects native geometry or lies outside opened regions");
      graph.players().transportGroup(Collections.singletonList(actor), stand);
      if (request.has("shop")) {
        io.github.tirededmaxer.zombies.definition.HologramContent.Entry display = graph.loop().profile().holograms.entries.get(request.get("shop").getAsString());
        response.addProperty("label_anchor_clear", io.github.tirededmaxer.zombies.world.StandingSpace.clearBody(graph.world().collision(), display.anchor, .01, .01));
        response.addProperty("label_visible_point_clear", io.github.tirededmaxer.zombies.world.StandingSpace.clearBody(graph.world().collision(), display.anchor.add(new io.github.tirededmaxer.zombies.core.Vec3(0, .5, 0)), .01, .01));
        if (request.get("shop").getAsString().startsWith("armor_"))
          response.addProperty("armor_stand_clear", io.github.tirededmaxer.zombies.world.StandingSpace.clearBody(graph.world().collision(), display.iconAnchor.add(new io.github.tirededmaxer.zombies.core.Vec3(0, -.9875 / 2, 0)), .25, .9875));
      }
      response.addProperty("status", "display_fixture_applied");
      response.addProperty("scope", "Explicit region/power/position and optional loadout/funds display fixtures. Purchases and map progression retain separate evidence.");
      response.addProperty("feet", stand.toString());
    } catch (Exception failure) {
      response.addProperty("error", failure.toString());
    }
    Files.write(Paths.get("visual-review-response.json"), response.toString().getBytes(StandardCharsets.UTF_8));
  }
}

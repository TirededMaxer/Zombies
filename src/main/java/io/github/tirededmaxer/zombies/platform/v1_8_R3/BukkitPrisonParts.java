package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.combat.RayQuery;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.ItemView;
import io.github.tirededmaxer.zombies.presentation.HologramRenderer;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import java.util.function.Function;
import java.nio.charset.StandardCharsets;
import net.minecraft.server.v1_8_R3.NBTTagCompound;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftEntity;
import org.bukkit.entity.ArmorStand;

/** Match-owned native displays and the world-side part/crafting transaction port. */
public final class BukkitPrisonParts implements PrisonBuildables.Port,AutoCloseable {
  private final UUID match;
  private final BukkitCollisionWorld collision;
  private final RegionGraph regions;
  private final PrisonPartsContent content;
  private final Function<Location,ArmorStand> spawner;
  private final Map<String,PrisonPartsContent.Site> selected=new TreeMap<>();
  private final Map<String,ArmorStand> stands=new HashMap<>();
  private final Map<Integer,String> nativeIds=new HashMap<>();
  private final PrisonBuildables progress;
  private boolean started,closed;

  public BukkitPrisonParts(UUID match,PrisonPartsContent content,PrisonBuildableContent rules,
      LifeStateMachine life,TransactionService ledger,BukkitCollisionWorld collision,RegionGraph regions,
      PrisonWorkbenchAccess tables,Function<Location,ArmorStand> spawner,long seed) {
    this.match=Objects.requireNonNull(match);this.content=Objects.requireNonNull(content);
    this.collision=Objects.requireNonNull(collision);this.regions=Objects.requireNonNull(regions);
    this.spawner=Objects.requireNonNull(spawner);
    Random random=new Random(seed);
    for(PrisonPartsContent.Model model:content.models.values()) {
      PrisonPartsContent.Site site=model.sites.get(random.nextInt(model.sites.size()));
      Checks.require(site.region.equals(regions.regionAt(site.stand))
          && StandingSpace.safe(collision,site.stand,.6,1.8),"Unsafe part approach "+model.part);
      selected.put(model.part,site);
    }
    progress=new PrisonBuildables(match,rules,life,ledger,this,Objects.requireNonNull(tables));
  }
  private void primary() {Checks.require(Bukkit.isPrimaryThread(),"Prison parts off server thread");}
  public PrisonBuildables progress() {primary();return progress;}
  public PrisonPartsContent.Site selected(String part) {primary();return selected.get(part);}
  public String part(int nativeId) {
    primary();String id=nativeIds.get(nativeId);ArmorStand stand=id==null?null:stands.get(id);
    return !closed && stand!=null && stand.isValid() && stand.getEntityId()==nativeId
        && stand.getWorld()==collision.bukkitWorld()?id:null;
  }
  public boolean accepts(boolean attack) {
    return content.input==PrisonPartsContent.Input.BOTH
        || attack && content.input==PrisonPartsContent.Input.ATTACK
        || !attack && content.input==PrisonPartsContent.Input.RIGHT_CLICK;
  }
  public void start() {
    primary();Checks.require(!closed,"Closed Prison parts");if(started)return;started=true;
    try {for(String id:selected.keySet())spawn(id);}
    catch(RuntimeException failure) {try {close();}catch(RuntimeException cleanup) {failure.addSuppressed(cleanup);}throw failure;}
  }
  private void spawn(String id) {
    PrisonPartsContent.Site site=selected.get(id);PrisonPartsContent.Model model=content.models.get(id);
    ArmorStand stand=Objects.requireNonNull(spawner.apply(
        new Location(collision.bukkitWorld(),site.origin.x,site.origin.y,site.origin.z,site.yaw,0)),"Missing native part model");
    stands.put(id,stand);nativeIds.put(stand.getEntityId(),id);
    net.minecraft.server.v1_8_R3.Entity entity=((CraftEntity)stand).getHandle();
    try {
      Checks.require(stand.getWorld()==collision.bukkitWorld() && !entity.dead && entity.valid
          && entity.world.entityList.contains(entity),"Native part registration rejected: "+id);
      stand.setSmall(true);stand.setGravity(false);stand.setVisible(false);stand.setArms(true);
      stand.setBasePlate(false);stand.setMarker(false);stand.setRemoveWhenFarAway(false);
      stand.setCustomName("");stand.setCustomNameVisible(false);
      // A fixed display can overlap the archive's invisible barriers or shelf backs.
      // Its configured selection point must still be inside the real native entity body.
      if(site.selectionOffset!=null)
        Checks.require(body(stand).contains(site.origin.add(site.selectionOffset)),"Part selection outside native body: "+id);
      UUID itemId=UUID.nameUUIDFromBytes((match+"/part/"+id).getBytes(StandardCharsets.UTF_8));
      LegacyPacketSender.Frame frame=new LegacyPacketSender.Frame(itemId,collision.bukkitWorld().getUID(),match,1,1);
      ItemView.Skin skin=model.texture==null?null:new ItemView.Skin(itemId,"part_"+itemId.toString().substring(0,8),
          Collections.singletonList(new ItemView.Skin.Texture(model.texture,null)));
      ItemView item=new ItemView(model.material,model.data,1,model.name,Collections.emptyList(),Collections.emptyMap(),
          new ItemView.Identity(frame,ItemView.Kind.TOOL,itemId),null,0,skin,null,null,Collections.emptyList());
      stand.setItemInHand(NativeUiItems.stack(item));
      NBTTagCompound nbt=new NBTTagCompound();entity.e(nbt);
      nbt.setBoolean("Invulnerable",true);nbt.setBoolean("Silent",true);nbt.setInt("DisabledSlots",0x1F1F1F);entity.f(nbt);
    } catch(RuntimeException error) {nativeIds.remove(stand.getEntityId());removeNative(stand);stands.remove(id);throw error;}
  }
  public ReasonCode collect(PlayerSession actor,PrisonBuildableContent.Part part) {
    primary();if(closed || !started)return ReasonCode.WRONG_STATE;
    ArmorStand stand=stands.get(part.id);PrisonPartsContent.Site site=selected.get(part.id);
    if(stand==null || part(stand.getEntityId())==null || site==null)return ReasonCode.INVALID_TARGET;
    if(!regions.isOpen(site.region))return ReasonCode.NOT_ACCESSIBLE;
    Vec3 eye=actor.feet().add(new Vec3(0,1.62,0));
    double yaw=Math.toRadians(actor.yaw()),pitch=Math.toRadians(actor.pitch());
    Vec3 direction=new Vec3(-Math.sin(yaw)*Math.cos(pitch),-Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
    if(Objects.equals(targeted(eye,direction),stand.getEntityId()))return ReasonCode.OK;
    Bounds body=body(stand);
    if(body.distanceSquared(eye)>content.pickupReach*content.pickupReach)return ReasonCode.TOO_FAR;
    if(body.contains(eye))return ReasonCode.OK;
    Vec3 target=site.selectionOffset==null?body.min.add(body.max).scale(.5):site.origin.add(site.selectionOffset);
    Vec3 delta=target.subtract(eye);
    double distance=Math.sqrt(delta.lengthSquared());
    if(distance>content.pickupReach)return ReasonCode.TOO_FAR;
    RayQuery.BlockHit hit=new RayQuery(collision).firstBlock(eye,delta,distance,p->false);
    return hit!=null && hit.distance<distance-1e-7?ReasonCode.NOT_ACCESSIBLE:ReasonCode.OK;
  }
  /** A held part extends outside its small stand's native body. Resolve it before backing shops. */
  public Integer targeted(Vec3 eye,Vec3 direction) {
    primary();if(closed || !started)return null;
    direction=direction.normalize();
    RayQuery.BlockHit wall=new RayQuery(collision).firstBlock(eye,direction,content.pickupReach,p->false);
    double nearest=wall==null?content.pickupReach:wall.distance;
    Integer result=null;
    for(ArmorStand stand:stands.values()) {
      double distance=body(stand).expand(.25).ray(eye,direction,content.pickupReach);
      if(distance<nearest) {nearest=distance;result=stand.getEntityId();}
    }
    return result;
  }
  public List<HologramRenderer.Model> labels(Integer nativeId,java.util.function.Function<String,String> nameFor) {
    primary();String target=nativeId==null?null:part(nativeId);
    List<HologramRenderer.Model> labels=new ArrayList<>();
    for(Map.Entry<String,PrisonPartsContent.Site> entry:selected.entrySet()) {
      String id=entry.getKey();PrisonPartsContent.Site site=entry.getValue();
      String name=id.equals(target)&&regions.isOpen(site.region)?nameFor.apply(id):"";
      labels.add(HologramRenderer.label(match,"prison/part/"+id,
          site.origin.add(new Vec3(0,.35,0)),name,null));
    }
    return labels;
  }
  public ReasonCode craft(PlayerSession actor,PrisonBuildableContent.Recipe recipe) {
    primary();return closed || !started?ReasonCode.WRONG_STATE:ReasonCode.OK;
  }
  public void removePart(String id) {
    primary();ArmorStand stand=stands.get(id);Checks.require(stand!=null,"Missing native part "+id);
    nativeIds.remove(stand.getEntityId());removeNative(stand);stands.remove(id);
  }
  public void restorePart(String id) {
    primary();Checks.require(!closed && selected.containsKey(id),"Cannot restore part "+id);
    ArmorStand old=stands.get(id);
    if(old!=null) {nativeIds.remove(old.getEntityId());removeNative(old);stands.remove(id);}
    spawn(id);
  }
  public int liveModels() {primary();return stands.size();}
  public ArmorStand model(String id) {primary();return stands.get(id);}
  private Bounds body(ArmorStand stand) {
    net.minecraft.server.v1_8_R3.AxisAlignedBB b=((CraftEntity)stand).getHandle().getBoundingBox();
    return new Bounds(new Vec3(b.a,b.b,b.c),new Vec3(b.d,b.e,b.f));
  }
  private void removeNative(ArmorStand stand) {
    net.minecraft.server.v1_8_R3.Entity entity=((CraftEntity)stand).getHandle();
    // Match-owned entities use the same immediate world/tracker cleanup as native mobs.
    entity.world.removeEntity(entity);
  }
  @Override public void close() {
    primary();if(closed)return;closed=true;progress.terminate();
    for(ArmorStand stand:stands.values())removeNative(stand);stands.clear();nativeIds.clear();
  }
}

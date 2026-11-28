import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.match.*;
import io.github.tirededmaxer.zombies.mob.*;
import io.github.tirededmaxer.zombies.combat.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.github.tirededmaxer.zombies.world.*;
import io.github.tirededmaxer.zombies.economy.PowerupController;
import java.util.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Disposable acceptance driver. This plugin is never copied into the main server. */
public final class BadBloodRuntimeProbe extends JavaPlugin {
  private MobLifecycleService.Entry activeRoute;
  static Object field(Object o,String name) throws Exception {
    Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
  }
  BukkitArenaGraph graph(String arena) throws Exception {
    Object runtime=field(Bukkit.getPluginManager().getPlugin("Zombies"),"runtime");
    BukkitArenaFactory factory=(BukkitArenaFactory)field(runtime,"factory");
    return factory.graph(arena).orElseThrow(() -> new IllegalStateException("Arena not ready"));
  }
  public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
    try {
      BukkitArenaGraph g=graph(args.length>1?args[1]:"bad_blood_1");
      String action=args[0];
      if(action.equals("status")) {
        sender.sendMessage(g.cleanupState());
        if(activeRoute!=null && g.nativeMobs().entity(activeRoute.plan.id)!=null){NativeMobPlatform.NavigationView v=g.nativeMobs().navigationView(activeRoute);sender.sendMessage("ROUTE "+activeRoute.hostile.feet()+" next="+v.next+" end="+v.end+" move="+v.movementTarget+" index="+v.index+"/"+v.length);}
        sender.sendMessage("profile="+g.loop().profile().id+" tick="+g.loop().clock().simulationTick()+" "+g.loop().flow().state()+" round="+g.loop().flow().round()+" mobs="+g.combat().mobs().entries().size()+" open="+g.regions().opened());
        for(MobLifecycleService.Entry e:g.combat().mobs().entries())sender.sendMessage(e.plan.mob+"/"+e.plan.id+" "+e.hostile.feet()+" hp="+e.hostile.hp()+" window="+e.window+" phase="+(g.combat().ai().view(e.plan.id)==null?"new":g.combat().ai().view(e.plan.id).phase));
        for(PlayerSession ps:g.life().players())sender.sendMessage("PLAYER "+ps.id+" "+ps.life()+" hp="+ps.hp()+" feet="+ps.feet()+" gold="+ps.wallet.balance()+" selected="+ps.loadout.selectedSlot());
      } else if(action.equals("stoptasks")) {
        Bukkit.getScheduler().cancelTasks(this);
      } else if(action.equals("recover")) {
        MobLifecycleService.Entry entry=null;
        for(MobLifecycleService.Entry candidate:g.combat().mobs().entries())
          if(candidate.hostile.alive()&&candidate.exitedWindow()){entry=candidate;break;}
        if(entry==null)throw new IllegalStateException("Requires an inside hostile");
        double hp=entry.hostile.hp();Vec3 airborne=null;
        SafePositionQuery search=new SafePositionQuery(g.loop().profile().spatial,g.regions(),g.world().collision());
        for(int y=74;y<=78&&airborne==null;y++)for(int x=11;x<=18&&airborne==null;x++)for(int z=-4;z<=4;z++) {
          Vec3 at=new Vec3(x+.5,y,z+.5);
          if(StandingSpace.clearBody(g.world().collision(),at,.6,1.95)
              && !search.find(at,.6,1.95,g.regions().opened(),Collections.singletonList(at),.6).isPresent()){
            airborne=at;break;
          }
        }
        if(airborne==null)throw new IllegalStateException("No airborne recovery regression point");
        g.combat().mobs().move(entry.plan.id,g.nativeMobs().teleport(entry,airborne));
        MobLifecycleService.Geometry restored=g.nativeMobs().recover(entry,airborne);
        if(restored==null||hp!=entry.hostile.hp())throw new IllegalStateException("Recovery lost hostile");
        g.combat().mobs().move(entry.plan.id,restored);
        if(!StandingSpace.safe(g.world().collision(),restored.feet,
            restored.bounds.max.x-restored.bounds.min.x,restored.bounds.max.y-restored.bounds.min.y))
          throw new IllegalStateException("Recovery lacks real support");
        getLogger().info("RECOVERY id="+entry.plan.id+" hp="+hp+" from="+airborne+" to="+restored.feet);
      } else if(action.equals("airdrop")) {
        if(g.loop().flow().state()!=MatchStateMachine.State.ROUND_ACTIVE)
          throw new IllegalStateException("Airdrop probe requires an active wave");
        Player player=Bukkit.getPlayerExact("CodexVisual");PlayerSession ps=g.life().player(player.getUniqueId());
        Vec3 airborne=null;
        SafePositionQuery search=new SafePositionQuery(g.loop().profile().spatial,g.regions(),g.world().collision());
        for(int y=72;y<=78&&airborne==null;y++)for(int x=11;x<=18&&airborne==null;x++)for(int z=-4;z<=4;z++) {
          Vec3 at=new Vec3(x+.5,y,z+.5);
          if(StandingSpace.clearBody(g.world().collision(),at,.6,1.95)
              && !search.find(at,.5,1.2,g.regions().opened(),Collections.emptyList(),0).isPresent()){
            airborne=at;break;
          }
        }
        if(airborne==null)throw new IllegalStateException("No airborne placement regression point");
        Long id=g.combat().mobs().spawnEncounter("airdrop/"+UUID.randomUUID(),"Zombie",
            new Vec3(14.5,68,.5),g.loop().clock().simulationTick());
        if(id==null)throw new IllegalStateException("No airdrop test mob");
        MobLifecycleService.Entry mob=g.combat().mobs().entry(id);
        getLogger().info("AIRDROP death position="+airborne);
        g.combat().mobs().move(id,g.nativeMobs().teleport(mob,airborne));
        new DamageService(g.loop().profile()).periodic(ps.id,mob.hostile,mob.hostile.hp()-1,"airdrop-preparation");
        ((Map<Long,List<PowerupContent.Kind>>)field(g.economy().powerups(),"carriers"))
            .put(id,new ArrayList<>(Arrays.asList(PowerupContent.Kind.values())));
        io.github.tirededmaxer.zombies.weapon.WeaponInstance gun=ps.loadout.selectedWeapon();gun.refill();
        g.loop().submit(ps.id,999999,g.loop().connectionGeneration(ps.id),"airdrop/"+id,
            Collections.singleton(MatchStateMachine.State.ROUND_ACTIVE),false,()->{
          Location eye=player.getEyeLocation();Vec3 d=mob.hostile.feet().add(new Vec3(0,.9,0))
              .subtract(new Vec3(eye.getX(),eye.getY(),eye.getZ()));
          float yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z));
          float pitch=(float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z)));
          ps.orientation(yaw,pitch);
          net.minecraft.server.v1_8_R3.EntityPlayer n=((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)player).getHandle();n.yaw=yaw;n.pitch=pitch;
          getLogger().info("AIRDROP fire="+g.combat().fire(UUID.randomUUID(),ps.id,
              g.loop().connectionGeneration(ps.id),gun.id).reason+" mob="+id);
        });
        new BukkitRunnable(){public void run(){
          getLogger().info("AIRDROP result="+g.loop().flow().state()+" drops="+g.economy().powerups().drops().size());
          for(PowerupController.Drop drop:g.economy().powerups().drops())getLogger().info("AIRDROP "+drop.kind+" "+drop.position);
        }}.runTaskLater(this,10);
      } else if(action.equals("solo")) {
        Player player=Bukkit.getPlayerExact("CodexVisual");
        PlayerSession ps=g.life().player(player.getUniqueId());
        if(g.life().players().size()!=1)throw new IllegalStateException("Requires solo roster");
        if(g.loop().flow().state()==MatchStateMachine.State.WAITING)
          Bukkit.dispatchCommand(player,"zombies start");
        new BukkitRunnable(){int elapsed,last=-1;long sequence=1;List<String> rows=new ArrayList<>();
          public void run(){try {
            long tick=g.loop().clock().simulationTick();int round=g.loop().flow().round();
            if(round!=last){last=round;
              if(round==1){
                ps.loadout.replaceWeapon(1,new io.github.tirededmaxer.zombies.weapon.WeaponInstance(
                    UUID.randomUUID(),g.loop().profile().weapon("shotgun"),1));
                ps.loadout.select(1);player.getInventory().setHeldItemSlot(1);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"zombies admin regeneration "+player.getName());
              }
              if(round>0)ps.loadout.selectedWeapon().refill();
              if(round==3)g.doors().unlockAutomatically("mansion");
              if(round==5)g.doors().unlockAutomatically("library");
              if(round==7)g.doors().unlockAutomatically("crypts");
              if(round==8)g.doors().unlockAutomatically("graveyard");
              getLogger().info("SOLO round="+round+" tick="+tick);
            }
            if(++elapsed%20==0)rows.add(tick+","+round+","+g.loop().flow().state()+","+ps.life()+","+ps.hp()+",\""+ps.feet()+"\","+g.combat().mobs().entries().size()+","+g.combat().mobs().childAlive());
            if(g.loop().flow().terminal()||round>11||elapsed>36000){
              getLogger().info("SOLO END round="+round+" state="+g.loop().flow().state()+" reason="+g.loop().flow().terminalReason());finish();return;}
            if(g.loop().flow().state()!=MatchStateMachine.State.ROUND_ACTIVE||elapsed%5!=0)return;
            Location eye=player.getEyeLocation();Vec3 start=new Vec3(eye.getX(),eye.getY(),eye.getZ());
            Vec3 aim=null;double nearest=Double.MAX_VALUE;
            for(MobLifecycleService.Entry e:g.combat().mobs().entries()) {
              if(!e.hostile.alive()||!e.exitedWindow())continue;
              Bounds box=e.hostile.bounds();Vec3 at=box.min.add(box.max).scale(.5);
              double distance=at.distanceSquared(start);
              if(distance<nearest&&new RayQuery(g.world().collision()).clear(start,at)){aim=at;nearest=distance;}
            }
            if(aim==null)return;
            final Vec3 direction=aim.subtract(start);
            final io.github.tirededmaxer.zombies.weapon.WeaponInstance weapon=ps.loadout.selectedWeapon();
            final long seq=sequence++;
            g.loop().submit(ps.id,seq,g.loop().connectionGeneration(ps.id),"solo/"+seq,
                Collections.singleton(MatchStateMachine.State.ROUND_ACTIVE),false,()->{
              float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
              float pitch=(float)-Math.toDegrees(Math.atan2(direction.y,Math.hypot(direction.x,direction.z)));
              ps.orientation(yaw,pitch);
              net.minecraft.server.v1_8_R3.EntityPlayer nativePlayer=((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)player).getHandle();
              nativePlayer.yaw=yaw;nativePlayer.pitch=pitch;
              if(weapon.clip()==0)g.combat().reload(UUID.randomUUID(),ps.id,g.loop().connectionGeneration(ps.id),weapon.id);
              else g.combat().fire(UUID.randomUUID(),ps.id,g.loop().connectionGeneration(ps.id),weapon.id);
            });
          }catch(Throwable t){t.printStackTrace();finish();}}
          void finish(){cancel();try{Files.write(Paths.get("solo-native.csv"),rows,StandardCharsets.UTF_8);}catch(Exception x){x.printStackTrace();}}
        }.runTaskTimer(this,1,1);
      } else if(action.equals("campaign")) {
        new BukkitRunnable(){int elapsed;int last=-1;public void run(){
          try {
            if(g.loop().flow().terminal()||g.loop().flow().round()>9||++elapsed>18000){
              sender.sendMessage("CAMPAIGN END state="+g.loop().flow().state()+" round="+g.loop().flow().round()+" tick="+g.loop().clock().simulationTick());cancel();return;
            }
            int r=g.loop().flow().round();
            if(r!=last){last=r;sender.sendMessage("CAMPAIGN round="+r+" tick="+g.loop().clock().simulationTick());}
            if(r>=2)for(String region:g.loop().profile().spatial.regions.keySet())g.doors().unlockAutomatically(region);
            if(g.loop().flow().state()==MatchStateMachine.State.ROUND_ACTIVE && g.loop().clock().roundTick()>600)kill(g,null);
          }catch(Throwable t){cancel();t.printStackTrace();}
        }}.runTaskTimer(this,1,1);
      } else if(action.equals("skillstands")) {
        List<String> rows=new ArrayList<>();RayQuery ray=new RayQuery(g.world().collision());
        for(ShopContent.Product product:g.loop().profile().shops.products.values())if(product.kind==ShopContent.Kind.PERK) {
          SpatialDefinition.Interaction a=g.loop().profile().spatial.interactions.get(product.id);
          HologramContent.Entry h=g.loop().profile().holograms.entries.get(product.id);
          int data=g.world().collision().readBlock(a.block).data&7;
          Vec3 normal=data==1?new Vec3(1,0,0):data==2?new Vec3(-1,0,0):data==3?new Vec3(0,0,1):new Vec3(0,0,-1);
          Vec3 want=a.block.center().add(normal.scale(1.5));Vec3 best=null;double distance=Double.MAX_VALUE;
          for(BlockPos floor:g.loop().profile().spatial.regions.get(product.region).floorCells) {
            Vec3 feet=new Vec3(floor.x+.5,floor.y,floor.z+.5);
            if(!StandingSpace.safe(g.world().collision(),feet,.6,1.8)||feet.distanceSquared(a.block.center())>9)continue;
            if(feet.subtract(a.block.center()).dot(normal)<.5)continue;
            boolean visible=true;for(int i=0;i<2;i++)if(!ray.clear(feet.add(new Vec3(0,1.62,0)),h.anchor.add(new Vec3(0,.5-i*g.loop().profile().holograms.lineSpacing,0))))visible=false;
            if(!visible)continue;double d=feet.distanceSquared(want);if(d<distance){distance=d;best=feet;}
          }
          rows.add(product.id+"\t"+normal+"\t"+best);
        }
        Files.write(Paths.get("skillstands-"+g.loop().profile().id+".tsv"),rows,StandardCharsets.UTF_8);
      } else if(action.equals("shopcheck")) {
        Player n=Bukkit.getPlayerExact("CodexVisual");PlayerSession p=g.life().player(n.getUniqueId());
        SpatialDefinition.Interaction at=g.loop().profile().spatial.interactions.get(args[2]);
        Object access=field(field(g,"economyPort"),"access");
        Object expected=((Map<?,?>)field(access,"interactions")).get(at.id);
        sender.sendMessage("SHOPCHECK inventory="+n.getOpenInventory().getType()+" slot="+n.getInventory().getHeldItemSlot()+" logicalSlot="+p.loadout.selectedSlot()+" paused="+g.loop().adminPaused()+" pose="+g.players().poseCurrent(g.players().frame(p.id,g.loop().connectionGeneration(p.id)))+" current="+g.world().collision().readBlock(at.block)+" expected="+expected);
      } else if(action.equals("focus")) {
        final String keep=args[2];
        new BukkitRunnable(){int left=2400;public void run(){
          try {if(--left<=0||g.loop().flow().terminal()){cancel();return;}kill(g,keep);}catch(Throwable t){cancel();t.printStackTrace();}
        }}.runTaskTimer(this,1,1);
      } else if(action.equals("buff")) {
        Object powerups=g.economy().powerups();
        for(String name:new String[]{"goldEnd","goldGeneration"}) {
          Field f=powerups.getClass().getDeclaredField(name);f.setAccessible(true);
          f.setLong(powerups,name.equals("goldEnd")?g.loop().clock().simulationTick()+60:1);
        }
      } else if(action.equals("sustain")) {
        Player p=Bukkit.getPlayerExact("CodexVisual");PlayerSession ps=g.life().player(p.getUniqueId());
        Field hp=PlayerSession.class.getDeclaredField("hp");hp.setAccessible(true);
        new BukkitRunnable(){int left=12000;public void run(){try{if(--left<=0||g.loop().flow().terminal()){cancel();return;}hp.setDouble(ps,ps.maxHealth());}catch(Exception e){cancel();throw new RuntimeException(e);}}}.runTaskTimer(this,1,1);
      } else if(action.equals("equip")) {
        Player p=Bukkit.getPlayerExact("CodexVisual");PlayerSession ps=g.life().player(p.getUniqueId());
        ps.loadout.replaceWeapon(0,new io.github.tirededmaxer.zombies.weapon.WeaponInstance(UUID.randomUUID(),g.loop().profile().weapon(args[2]),0));
      } else if(action.equals("spawn")) {
        Long id=g.combat().mobs().spawnEncounter("acceptance/"+UUID.randomUUID(),args[2].replace("_"," "),new Vec3(Double.parseDouble(args[3]),Double.parseDouble(args[4]),Double.parseDouble(args[5])),g.loop().clock().simulationTick());
        if(id==null)throw new IllegalArgumentException("No safe encounter point");
        net.minecraft.server.v1_8_R3.EntityInsentient entity=g.nativeMobs().entity(id);
        getLogger().info("APPEARANCE "+args[2]+" invisible="+entity.isInvisible()+" body="+entity.width+"x"+entity.length+" head="+entity.getEquipment(4));
        sender.sendMessage("acceptanceMob="+id);
      } else if(action.equals("gravegrid")) {
        net.minecraft.server.v1_8_R3.WorldServer world=((org.bukkit.craftbukkit.v1_8_R3.CraftWorld)g.world().world()).getHandle();
        net.minecraft.server.v1_8_R3.EntitySkeleton skeleton=new net.minecraft.server.v1_8_R3.EntitySkeleton(world);skeleton.setSkeletonType(1);
        List<String> rows=new ArrayList<>();rows.add("x,z,y,region,short,tall,native,blocks");
        for(int z=8;z<=38;z++)for(int x=-30;x<=-10;x++) {
          Vec3 at=new Vec3(x+.5,67,z+.5);StringBuilder blocks=new StringBuilder();
          for(int y=66;y<=72;y++){LegacyBlockState block=g.world().collision().readBlock(new BlockPos(x,y,z));blocks.append(y).append(':').append(block.id).append('/').append(block.data).append(';');}
          int code=net.minecraft.server.v1_8_R3.PathfinderNormal.a(world,skeleton,x,67,z,1,3,1,false,true,true);
          rows.add(x+","+z+",67,"+g.regions().regionAt(at)+","+StandingSpace.safe(g.world().collision(),at,.7,1.8)+","+StandingSpace.safe(g.world().collision(),at,.7,2.4)+","+code+",\""+blocks+"\"");
        }
        Files.write(Paths.get("gravegrid.csv"),rows,StandardCharsets.UTF_8);
        rows.clear();skeleton.setPosition(-20.5,67,10.5);skeleton.onGround=true;
        skeleton.getAttributeInstance(net.minecraft.server.v1_8_R3.GenericAttributes.FOLLOW_RANGE).setValue(64);
        for(double[] target:new double[][]{{-23.5,67,28.5},{-23.5,67,10.5},{-23.5,67,14.5},{-23.5,67,23.5},{-18.5,67,36.5}}){
          net.minecraft.server.v1_8_R3.PathEntity path=skeleton.getNavigation().a(target[0],target[1],target[2]);
          rows.add("target="+Arrays.toString(target)+" size="+skeleton.width+"x"+skeleton.length);
          if(path!=null)for(int i=0;i<path.d();i++)rows.add(path.a(skeleton,i).toString());
        }
        Files.write(Paths.get("grave-native-paths.txt"),rows,StandardCharsets.UTF_8);
      } else if(action.equals("trace")) {
        final String filename=args[2];if(!filename.matches("[a-zA-Z0-9_-]+"))throw new IllegalArgumentException("Name");
        new BukkitRunnable(){int left=160;List<String> rows=new ArrayList<>();public void run(){
          long tick=g.loop().clock().simulationTick();
          for(MobLifecycleService.Entry e:g.combat().mobs().entries()){
            net.minecraft.server.v1_8_R3.EntityInsentient n=g.nativeMobs().entity(e.plan.id);
            if(n!=null)rows.add(tick+","+e.plan.id+","+e.plan.mob+","+e.hostile.hp()+","+n.locX+","+n.locY+","+n.locZ+","+n.motX+","+n.motY+","+n.motZ+","+n.getHealth()+","+n.isInvisible()+","+n.hasEffect(net.minecraft.server.v1_8_R3.MobEffectList.INVISIBILITY.id));
          }
          if(--left==0){cancel();try{Files.write(Paths.get("trace-"+filename+".csv"),rows,StandardCharsets.UTF_8);}catch(Exception e){throw new RuntimeException(e);}}
        }}.runTaskTimer(this,1,1);
      } else if(action.equals("hurtmob")) {
        Player p=Bukkit.getPlayerExact("CodexVisual");
        for(MobLifecycleService.Entry e:g.combat().mobs().entries())if(e.plan.mob.equals(args[2])) {
          new DamageService(g.loop().profile()).periodic(p.getUniqueId(),e.hostile,Double.parseDouble(args[3]),"test");
          if(!e.hostile.alive())g.combat().mobs().combatDeath(e.plan.id,p.getUniqueId(),g.loop().clock().simulationTick());
        }
      } else if(action.equals("scene")) {
        if(!args[2].equals("doors"))throw new IllegalArgumentException("Scene mode");
        ((Set<?>)field(g.doors(),"removed")).clear();g.doors().installBarriers();
      } else if(action.equals("chestroll")) {
        Player p=Bukkit.getPlayerExact("CodexVisual");long connection=g.loop().connectionGeneration(p.getUniqueId());
        io.github.tirededmaxer.zombies.economy.ChestController c=g.economy().chest();
        io.github.tirededmaxer.zombies.economy.ChestController.Request request=
            new io.github.tirededmaxer.zombies.economy.ChestController.Request(UUID.randomUUID(),
                g.loop().matchId(),p.getUniqueId(),connection,c.site().id,c.generation(),
                io.github.tirededmaxer.zombies.economy.ChestController.Action.OPEN,null);
        g.loop().submit(p.getUniqueId(),g.nextInputSequence(),connection,request.id.toString(),
            EnumSet.of(MatchStateMachine.State.ROUND_ACTIVE,MatchStateMachine.State.INTERMISSION),false,
            ()->getLogger().info("BOX OPEN "+request.site+" "+g.economy().chest(request).reason));
      } else if(action.equals("resetbox")) {
        Object c=g.economy().chest();
        Field current=c.getClass().getDeclaredField("current");current.setAccessible(true);current.set(c,null);
        Field stage=c.getClass().getDeclaredField("stage");stage.setAccessible(true);
        stage.set(c,io.github.tirededmaxer.zombies.economy.ChestController.Stage.IDLE);
      } else if(action.equals("chestsite")) {
        Object chest=g.economy().chest();
        Field site=chest.getClass().getDeclaredField("site");site.setAccessible(true);
        site.set(chest,Objects.requireNonNull(g.loop().profile().spatial.chestSites.get(args[2])));
        for(String name:new String[]{"revision","generation"}){Field f=chest.getClass().getDeclaredField(name);f.setAccessible(true);f.setLong(chest,f.getLong(chest)+1);}
      } else if(action.equals("openall")) {
        for(String r:g.loop().profile().spatial.regions.keySet())g.doors().unlockAutomatically(r);
      } else if(action.equals("kill")) {
        kill(g,args.length>2?args[2]:null);
      } else if(action.equals("pose")) {
        Player p=Bukkit.getPlayerExact("CodexVisual");PlayerSession s=g.life().player(p.getUniqueId());
        Vec3 target=new Vec3(Double.parseDouble(args[2]),Double.parseDouble(args[3]),Double.parseDouble(args[4]));
        if(!StandingSpace.safe(g.world().collision(),target,.6,1.8))
          target=new SafePositionQuery(g.loop().profile().spatial,g.regions(),g.world().collision())
              .find(target,.6,1.8,g.regions().opened(),Collections.emptyList(),0)
              .orElseThrow(()->new IllegalArgumentException("Unsafe test pose"));
        s.move(target);if(args.length>5)s.orientation(Float.parseFloat(args[5]),0);
        ArenaPlayerBridge bridge=(ArenaPlayerBridge)field(g,"bridge");
        Object state=((Map<?,?>)field(bridge,"states")).get(s.id);
        Field relocate=state.getClass().getDeclaredField("relocation");relocate.setAccessible(true);relocate.setBoolean(state,true);
      } else if(action.equals("labels")) labels(g);
      else if(action.equals("routes")) routes(g,args.length>2?args[2].replace("_"," "):"Zombie",args.length>3?Integer.parseInt(args[3]):0,args.length>4?Integer.parseInt(args[4]):Integer.MAX_VALUE);
      else if(action.equals("paths")) paths(g,args.length>2?args[2]:"Zombie");
      sender.sendMessage("Probe "+action+" complete");
    } catch(Exception e) { e.printStackTrace();sender.sendMessage(e.toString()); }
    return true;
  }
  private void kill(BukkitArenaGraph g,String keep) {
    Player p=Bukkit.getPlayerExact("CodexVisual");
    for(MobLifecycleService.Entry e:new ArrayList<>(g.combat().mobs().entries()))if(keep==null||!(e.plan.mob.equals(keep)||("id:"+e.plan.id).equals(keep))) {
      new DamageService(g.loop().profile()).spell(p.getUniqueId(),e.hostile);
      g.combat().mobs().combatDeath(e.plan.id,p.getUniqueId(),g.loop().clock().simulationTick());
    }
  }
  private void labels(BukkitArenaGraph g) throws Exception {
    ProfileSnapshot p=g.loop().profile();RayQuery ray=new RayQuery(g.world().collision());
    List<String> lines=new ArrayList<>();lines.add("id,kind,viewer,anchor,clearPoint,visibleFromStand,blocking");
    Method doorAnchor=io.github.tirededmaxer.zombies.presentation.HologramRenderer.class.getDeclaredMethod("doorTextAnchor",HologramContent.Entry.class,SpatialDefinition.Door.class,Vec3.class);doorAnchor.setAccessible(true);
    for(HologramContent.Entry h:p.holograms.entries.values()) {
      List<Vec3> stands=new ArrayList<>();
      if(h.kind==HologramContent.Kind.SHOP)stands.add(p.spatial.interactions.get(h.id).stand);
      else if(h.kind==HologramContent.Kind.CHEST)stands.add(p.spatial.chestSites.get(h.id).stand);
      else {
        SpatialDefinition.Door d=p.spatial.doors.get(h.id);boolean axisX=d.closed.get(0).position.x==d.closed.get(d.closed.size()-1).position.x;
        double floor=d.closed.stream().mapToInt(b->b.position.y).min().getAsInt();
        for(int sign:new int[]{-1,1}) {
          Vec3 want=new Vec3(d.anchor.x+(axisX?sign*3:0),floor,d.anchor.z+(axisX?0:sign*3));
          Vec3 found=null;double best=Double.MAX_VALUE;
          for(String id:d.regions)for(BlockPos b:p.spatial.regions.get(id).floorCells) {
            Vec3 v=new Vec3(b.x+.5,b.y,b.z+.5);double depth=axisX?v.x-d.anchor.x:v.z-d.anchor.z;
            if(depth*sign<1.1||!StandingSpace.safe(g.world().collision(),v,.6,1.8))continue;
            double distance=v.distanceSquared(want);if(distance<best){found=v;best=distance;}
          }
          if(found==null)throw new IllegalStateException("No door viewer "+h.id);stands.add(found);
        }
      }
      for(Vec3 stand:stands) {
        Vec3 anchor=h.kind==HologramContent.Kind.DOOR?(Vec3)doorAnchor.invoke(null,h,p.spatial.doors.get(h.id),stand):h.anchor;
        int count=h.lines.size();for(List<String> state:h.states.values())count=Math.max(count,state.size());
        for(int i=0;i<count;i++) {
          Vec3 at=anchor.add(new Vec3(0,.5-i*p.holograms.lineSpacing,0)),eye=stand.add(new Vec3(0,1.62,0));
          RayQuery.BlockHit hit=ray.firstBlock(eye,at.subtract(eye),Math.sqrt(at.distanceSquared(eye)),b->false);
          lines.add(h.id+"/"+i+","+h.kind+",\""+stand+"\",\""+at+"\","+StandingSpace.clearBody(g.world().collision(),at,.02,.02)+","+ray.clear(eye,at)+",\""+(hit==null?"":hit.block)+"\"");
          if(h.kind==HologramContent.Kind.CHEST) {
            if(i<h.lines.size()) {
              Vec3 idle=at.add(new Vec3(0,h.idleYOffset,0)).add(h.idleHorizontalOffset);
              lines.add(h.id+"#idle/"+i+","+h.kind+",\""+stand+"\",\""+idle+"\","+StandingSpace.clearBody(g.world().collision(),idle,.02,.02)+","+ray.clear(eye,idle)+",");
            }
            Vec3 claim=at.add(new Vec3(0,.4,0));
            lines.add(h.id+"#claim/"+i+","+h.kind+",\""+stand+"\",\""+claim+"\","+StandingSpace.clearBody(g.world().collision(),claim,.02,.02)+","+ray.clear(eye,claim)+",");
          }
        }
      }
    }
    io.github.tirededmaxer.zombies.internal.gson.JsonObject boards=p.document("ui-layouts").getAsJsonObject("leaderboards");
    for(String id:new String[]{"rounds","winspeed"}) {
      io.github.tirededmaxer.zombies.internal.gson.JsonArray a=boards.getAsJsonArray(id+"_anchor");Vec3 anchor=new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
      int count=id.equals("rounds")?17:19;
      for(SpatialDefinition.Spawn spawn:p.spatial.playerSpawns)for(int i=0;i<count;i++) {
        Vec3 at=anchor.add(new Vec3(0,.5-i*boards.get("line_spacing").getAsDouble(),0));
        lines.add("leaderboard_"+id+"/"+i+",BOARD,\""+spawn.feet+"\",\""+at+"\","+StandingSpace.clearBody(g.world().collision(),at,.02,.02)+","+ray.clear(spawn.feet.add(new Vec3(0,1.62,0)),at)+",");
      }
    }
    Files.write(Paths.get("native-labels-"+p.id+".csv"),lines,StandardCharsets.UTF_8);
    List<String> sites=new ArrayList<>();sites.add("id,declaredRegion,actualRegion,standingSafe,feet");
    for(SpatialDefinition.Interaction at:p.spatial.interactions.values())sites.add(at.id+","+at.region+","+g.regions().regionAt(at.stand)+","+StandingSpace.safe(g.world().collision(),at.stand,.6,1.8)+",\""+at.stand+"\"");
    for(SpatialDefinition.ChestSite at:p.spatial.chestSites.values())sites.add(at.id+","+at.region+","+g.regions().regionAt(at.stand)+","+StandingSpace.safe(g.world().collision(),at.stand,.6,1.8)+",\""+at.stand+"\"");
    Files.write(Paths.get("native-sites-"+p.id+".csv"),sites,StandardCharsets.UTF_8);
  }
  private void routes(BukkitArenaGraph g,String family,int first,int last) throws Exception {
    if(g.loop().flow().state()!=MatchStateMachine.State.WAITING)throw new IllegalStateException("Requires waiting arena");
    for(String r:g.loop().profile().spatial.regions.keySet())g.doors().unlockAutomatically(r);
    ProfileSnapshot p=g.loop().profile();NativeMobPlatform nativeMobs=g.nativeMobs();
    List<String[]> pairs=new ArrayList<>();
    for(SpatialDefinition.Door d:p.spatial.doors.values())for(int side=0;side<2;side++)pairs.add(new String[]{d.id,d.regions.get(side),d.regions.get(1-side)});
    Map<String,Vec3> seeds=new HashMap<>();
    double[][] points=p.id.equals("bad_blood_v1")?new double[][]{{16.5,68,-4.5},{-7.5,73,.5},{-8.5,73,-33.5},{-20.5,67,10.5},{-18.5,67,-37.5},{-45.5,73,-5.5},{-27.5,73,.5},{-18.5,67,36.5}}:new double[0][];
    String[] regions={"courtyard","mansion","library","crypts","dungeon","balcony","great_hall","graveyard"};
    for(int i=0;i<points.length;i++) {
      Vec3 q=new Vec3(points[i][0],points[i][1],points[i][2]);
      seeds.put(regions[i],new SafePositionQuery(p.spatial,g.regions(),g.world().collision()).find(q,.6,1.8,Collections.singleton(regions[i]),Collections.emptyList(),0).orElseThrow(()->new IllegalStateException("No seed")));
    }
    if(points.length==0)for(SpatialDefinition.Region region:p.spatial.regions.values()) {
      double x=0,y=0,z=0;for(BlockPos b:region.floorCells){x+=b.x+.5;y+=b.y;z+=b.z+.5;}
      final Vec3 center=new Vec3(x/region.floorCells.size(),y/region.floorCells.size(),z/region.floorCells.size());
      List<BlockPos> candidates=new ArrayList<>(region.floorCells);candidates.sort(Comparator.comparingDouble(b->new Vec3(b.x+.5,b.y,b.z+.5).distanceSquared(center)));
      for(BlockPos b:candidates) {
        for(double height:g.regions().surfaces(b,b.x+.5,b.z+.5)) {
          Vec3 at=new Vec3(b.x+.5,height,b.z+.5);
          if(region.id.equals(g.regions().regionAt(at))&&StandingSpace.safe(g.world().collision(),at,.6,1.95)){seeds.put(region.id,at);break;}
        }
        if(seeds.containsKey(region.id))break;
      }
      if(!seeds.containsKey(region.id))throw new IllegalStateException("No native route seed "+region.id);
    }
    MobLifecycleService mobs=new MobLifecycleService(g.loop().matchId(),p,new MobLifecycleService.Port(){
      public MobLifecycleService.Location primaryLocation(MobLifecycleService.Plan plan,DeterministicRandom random){return null;}
      public MobLifecycleService.Location childLocation(MobLifecycleService.Plan plan,Vec3 at){return null;}
      public MobLifecycleService.Location encounterLocation(MobLifecycleService.Plan plan,Vec3 at){
        MobSpawnPlacement.Size size=nativeMobs.dimensions(plan);
        Vec3 point=new SafePositionQuery(p.spatial,g.regions(),g.world().collision()).find(at,size.width,size.height,Collections.singleton(g.regions().regionAt(at)),Collections.emptyList(),0).orElseThrow(()->new IllegalStateException("No body-sized native seed"));
        return new MobLifecycleService.Location(point,null,true);
      }
      public MobLifecycleService.Geometry spawn(MobLifecycleService.Plan plan,MobLifecycleService.Location at){return nativeMobs.spawn(plan,at);}
      public void remove(long id,MobLifecycleService.Removal why){nativeMobs.remove(id,why);}
      public void cancelActions(long id){}
      public void primaryRemoved(long id){}
    },new DeterministicRandom(1));
    mobs.startRound("normal",30);
    LifeStateMachine life=new LifeStateMachine((a,b,c)->{});
    PlayerSession aim=new PlayerSession(new UUID(0,7),seeds.values().iterator().next(),new PlayerRules(p),0);life.add(aim);
    Field immune=PlayerSession.class.getDeclaredField("invulnerableUntil");immune.setAccessible(true);immune.setLong(aim,Long.MAX_VALUE);
    WindowService windows=new WindowService(p,g.world().collision(),g.regions());
    EnemyCombatService enemy=new EnemyCombatService(p,mobs,life,g.world().collision(),new EnemyCombatService.Port(){
      public boolean activeRound(){return true;}
      public boolean canTarget(PlayerSession s){return true;}
      public Bounds playerBounds(PlayerSession s){return SafePositionQuery.body(s.feet(),.6,1.8);}
      public Vec3 mobEye(MobLifecycleService.Entry e){return nativeMobs.eye(e);}
      public double armor(PlayerSession s){return 0;}
      public void cancelRepair(UUID id){}
      public void knockback(PlayerSession s,Vec3 at,double x,double y){}
      public void projectile(EnemyCombatService.Shot shot,Vec3 a,Vec3 b,boolean impact){}
    },new DeterministicRandom(2));
    MobAiService ai=new MobAiService(p,life,mobs,new StatusService(new DamageService(p)),enemy,windows,nativeMobs);
    List<String> result=new ArrayList<>(),trace=new ArrayList<>();result.add("door,from,to,family,arrived,ticks,start,target,final,recoveries");trace.add("route,tick,feet,next,end,index,length,move");
    new BukkitRunnable(){int which=first,elapsed=0;long tick=1;MobLifecycleService.Entry e;Vec3 target,start;
      public void run(){try {
        if(e==null){String[] pair=pairs.get(which);start=seeds.get(pair[1]);target=seeds.get(pair[2]);aim.move(target);Long id=mobs.spawnEncounter("route/"+which,family,start,tick);e=mobs.entry(id);start=e.hostile.feet();activeRoute=e;elapsed=0;}
        ai.tick(tick);
        boolean arrived=CombatMath.meleeReach(e.hostile.bounds().max.x-e.hostile.bounds().min.x,.6,e.hostile.feet(),target)&&new RayQuery(g.world().collision()).clear(nativeMobs.eye(e),target.add(new Vec3(0,1,0)));
        if(arrived||elapsed>=800){String[] pair=pairs.get(which);result.add(pair[0]+","+pair[1]+","+pair[2]+","+family+","+arrived+","+elapsed+",\""+start+"\",\""+target+"\",\""+e.hostile.feet()+"\","+(ai.view(e.plan.id)==null?0:ai.view(e.plan.id).recoveries));new DamageService(p).spell(new UUID(0,1),e.hostile);mobs.combatDeath(e.plan.id,new UUID(0,1),tick);getLogger().info("Route "+which+" "+pairs.get(which)[1]+"->"+pairs.get(which)[2]+" arrived="+arrived+" ticks="+elapsed+" feet="+e.hostile.feet());Files.write(Paths.get("native-routes-"+p.id+"-"+family.replace(" ","_")+".csv"),result,StandardCharsets.UTF_8);Files.write(Paths.get("native-route-trace-"+p.id+"-"+family.replace(" ","_")+".csv"),trace,StandardCharsets.UTF_8);e=null;activeRoute=null;which++;if(which==pairs.size()||which>last){finish();return;}tick++;return;
        }
        if(elapsed%10==0){NativeMobPlatform.NavigationView n=nativeMobs.navigationView(e);trace.add(which+","+elapsed+",\""+e.hostile.feet()+"\",\""+n.next+"\",\""+n.end+"\","+n.index+","+n.length+",\""+n.movementTarget+"\"");}
        tick++;elapsed++;
      }catch(Throwable failure){failure.printStackTrace();finish();}}
      void finish(){cancel();ai.terminate();enemy.terminate();mobs.terminate(tick);try{Files.write(Paths.get("native-routes-"+p.id+"-"+family.replace(" ","_")+".csv"),result,StandardCharsets.UTF_8);Files.write(Paths.get("native-route-trace-"+p.id+"-"+family.replace(" ","_")+".csv"),trace,StandardCharsets.UTF_8);}catch(Exception x){x.printStackTrace();}getLogger().info("Native routes done "+which);}
    }.runTaskTimer(this,1,1);
  }
  private void paths(BukkitArenaGraph g,String family) throws Exception {
    if(g.loop().flow().state()!=MatchStateMachine.State.WAITING)throw new IllegalStateException("Path acceptance requires empty waiting arena");
    for(String r:g.loop().profile().spatial.regions.keySet())g.doors().unlockAutomatically(r);
    ProfileSnapshot p=g.loop().profile();NativeMobPlatform nativeMobs=g.nativeMobs();
    WindowService windows=new WindowService(p,g.world().collision(),g.regions());
    LifeStateMachine life=new LifeStateMachine((a,b,c) -> {});
    SpatialDefinition.Window[] chosen={null};MobLifecycleService[] holder={null};
    MobLifecycleService mobs=new MobLifecycleService(g.loop().matchId(),p,new MobLifecycleService.Port() {
      public MobLifecycleService.Location primaryLocation(MobLifecycleService.Plan plan,DeterministicRandom random) {
        nativeMobs.dimensions(plan);return new MobLifecycleService.Location(chosen[0].spawn,chosen[0].id,false);
      }
      public MobLifecycleService.Location childLocation(MobLifecycleService.Plan plan,Vec3 at) { return null; }
      public MobLifecycleService.Geometry spawn(MobLifecycleService.Plan plan,MobLifecycleService.Location at) { return nativeMobs.spawn(plan,at); }
      public void remove(long id,MobLifecycleService.Removal why) { nativeMobs.remove(id,why); }
      public void cancelActions(long id) { windows.cancelHostile(id); }
      public void primaryRemoved(long id) {}
    },new DeterministicRandom(1));
    holder[0]=mobs;
    String primary=family.equals("Ellie")?"Lily":family;int round=0;
    for(RoundDefinition rd:p.rounds.get("normal"))for(RoundDefinition.Wave wave:rd.waves)
      if(round==0 && wave.quotas.containsKey(primary))round=rd.round;
    if(round==0)throw new IllegalArgumentException("Unknown scheduled family");
    mobs.startRound("normal",round);
    EnemyCombatService enemy=new EnemyCombatService(p,mobs,life,g.world().collision(),new EnemyCombatService.Port() {
      public boolean activeRound(){return true;}
      public boolean canTarget(PlayerSession p){return false;}
      public Bounds playerBounds(PlayerSession p){throw new AssertionError();}
      public Vec3 mobEye(MobLifecycleService.Entry e){return nativeMobs.eye(e);}
      public double armor(PlayerSession p){return 0;}
      public void cancelRepair(UUID id){}
      public void knockback(PlayerSession p,Vec3 at,double x,double y){}
      public void projectile(EnemyCombatService.Shot s,Vec3 a,Vec3 b,boolean i){}
    },new DeterministicRandom(2));
    MobAiService ai=new MobAiService(p,life,mobs,new StatusService(new DamageService(p)),enemy,windows,nativeMobs);
    RoundScheduler r=new RoundScheduler(p,"normal",round,new DeterministicRandom(3));r.releaseDue(Long.MAX_VALUE);
    RoundScheduler.Token token=null;for(RoundScheduler.Token t:r.pendingTokens())if(t.mob.equals(primary)){token=t;break;}
    Map<Long,String> ids=new TreeMap<>();
    for(SpatialDefinition.Window w:p.spatial.windows.values()) {
      chosen[0]=w;Long id=mobs.spawnPrimary(token,0);ids.put(id,w.id);
    }
    if(family.equals("Ellie")) {
      for(MobLifecycleService.Entry e:new ArrayList<>(mobs.entries())) {
        new DamageService(p).spell(new UUID(0,1),e.hostile);mobs.combatDeath(e.plan.id,new UUID(0,1),1);
      }
      mobs.children(2);ids.clear();for(MobLifecycleService.Entry e:mobs.entries())ids.put(e.plan.id,e.window);
    }
    new BukkitRunnable() {
      long now=3;
      public void run() {
        try {
          ai.tick(now);enemy.tick(now,true);now++;
          boolean complete=true;for(MobLifecycleService.Entry e:mobs.entries())if(!e.exitedWindow())complete=false;
          if(complete || now>=1200)finish(null);
        } catch(Throwable failure){finish(failure);}
      }
      void finish(Throwable failure) {
        cancel();List<String> lines=new ArrayList<>();lines.add("window,exited,feet,phase,nativePath,missingBoards");
        for(MobLifecycleService.Entry e:mobs.entries()) {
          MobAiService.View v=ai.view(e.plan.id);
          NativeMobPlatform.NavigationView n=nativeMobs.navigationView(e);
          lines.add(ids.get(e.plan.id)+","+e.exitedWindow()+",\""+e.hostile.feet()+"\","+(v==null?"none":v.phase)+","+n.state+","+windows.missing(e.window));
        }
        if(failure!=null){failure.printStackTrace();lines.add("FAILURE,"+failure);}
        try{Files.write(Paths.get("native-path-"+family.replace(" ","_")+".csv"),lines,StandardCharsets.UTF_8);}catch(Exception e){e.printStackTrace();}
        ai.terminate();enemy.terminate();mobs.terminate(now);
        for(SpatialDefinition.Window w:p.spatial.windows.values())for(LegacyBlockState b:w.boards)g.world().collision().writeBlock(b);
        getLogger().info("Native window paths finished ticks="+now+" failure="+failure);
      }
    }.runTaskTimer(this,1,1);
  }
}

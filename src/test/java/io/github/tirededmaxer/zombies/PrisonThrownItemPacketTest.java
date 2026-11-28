package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.*;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;
import org.junit.*;

/** Native item registry and packet writers only; no server/entity/world or client is started. */
public class PrisonThrownItemPacketTest {
  @BeforeClass public static void registry(){DispenserRegistry.c();}
  static Object field(Object value,String name) throws Exception {Field f=value.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(value);}
  static byte[] bytes(Packet<?> packet) throws Exception {
    PacketDataSerializer out=new PacketDataSerializer(Unpooled.buffer());try{packet.b(out);byte[] bytes=new byte[out.readableBytes()];out.readBytes(bytes);return bytes;}finally{out.release();}
  }
  static <T extends Packet<?>> T decode(T packet,byte[] bytes) throws Exception {
    PacketDataSerializer in=new PacketDataSerializer(Unpooled.wrappedBuffer(bytes));try{packet.a(in);assertEquals(0,in.readableBytes());return packet;}finally{in.release();}
  }
  @Test public void itemObjectTwoCarriesNativePrismarineAndTntMetadataWithoutAPickupEntity() throws Exception {
    for(int material:new int[]{46,409}) {
      ItemStack source=new ItemStack(Item.getById(material),1,0);
      LegacyViewerResources.ProjectileView view=new LegacyViewerResources.ProjectileView(LegacyPacketFactory.ProjectileType.ITEM,new Vec3(1.5,65,2.5),new Vec3(0,0,0),source);
      source.count=8;
      List<Packet<?>> packets=view.plan(800,null);assertEquals(3,packets.size());
      PacketPlayOutSpawnEntity spawn=decode(new PacketPlayOutSpawnEntity(),bytes(packets.get(0)));
      assertEquals(2,field(spawn,"j"));assertEquals(1,field(spawn,"k"));assertEquals(0,field(spawn,"e"));assertEquals(0,field(spawn,"f"));assertEquals(0,field(spawn,"g"));
      PacketPlayOutEntityMetadata metadata=decode(new PacketPlayOutEntityMetadata(),bytes(packets.get(1)));
      assertEquals(800,field(metadata,"a"));List<?> entries=(List<?>)field(metadata,"b");assertEquals(1,entries.size());
      DataWatcher.WatchableObject item=(DataWatcher.WatchableObject)entries.get(0);assertEquals(10,item.a());
      ItemStack held=(ItemStack)item.b();assertEquals(material,Item.getId(held.getItem()));assertEquals(1,held.count);assertEquals(0,held.getData());
      assertArrayEquals(bytes(packets.get(0)),bytes(spawn));assertArrayEquals(bytes(packets.get(1)),bytes(metadata));
      LegacyViewerResources.ProjectileView next=new LegacyViewerResources.ProjectileView(LegacyPacketFactory.ProjectileType.ITEM,new Vec3(1.5,65,3),new Vec3(0,0,.5),new ItemStack(Item.getById(material),1,0));
      List<Packet<?>> moved=next.plan(800,view);assertEquals(2,moved.size());assertTrue(moved.get(0) instanceof PacketPlayOutEntityTeleport);assertTrue(moved.get(1) instanceof PacketPlayOutEntityVelocity);
    }
  }
  @Test public void projectileViewsRejectMismatchedItemPayloadsAndCloneTagState() throws Exception {
    ItemStack source=new ItemStack(Item.getById(409),1,0);NBTTagCompound tag=new NBTTagCompound();tag.setString("marker","captured");source.setTag(tag);
    LegacyViewerResources.ProjectileView view=new LegacyViewerResources.ProjectileView(LegacyPacketFactory.ProjectileType.ITEM,new Vec3(0,65,0),new Vec3(0,0,1),source);
    source.getTag().setString("marker","changed");PacketPlayOutEntityMetadata metadata=decode(new PacketPlayOutEntityMetadata(),bytes(view.plan(801,null).get(1)));
    ItemStack held=(ItemStack)((DataWatcher.WatchableObject)((List<?>)field(metadata,"b")).get(0)).b();assertEquals("captured",held.getTag().getString("marker"));
    try{new LegacyViewerResources.ProjectileView(LegacyPacketFactory.ProjectileType.ITEM,new Vec3(0,0,0),new Vec3(0,0,0));fail();}catch(IllegalArgumentException expected){}
    try{new LegacyViewerResources.ProjectileView(LegacyPacketFactory.ProjectileType.ARROW,new Vec3(0,0,0),new Vec3(0,0,0),source);fail();}catch(IllegalArgumentException expected){}
  }
}

package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.UUID;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.entity.Player;
import org.junit.Test;
import io.github.tirededmaxer.zombies.core.Vec3;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.player.*;

public class ArenaPlayerAttributesTest {
  @Test public void fractionalArmorDamageAtFortyEightHpProjectsNativeFloatWithoutChangingAuthority() {
    ProfileSnapshot profile=new DefinitionCompiler(DefinitionSource.classpath(getClass().getClassLoader())).compile("profiles/prison_v1/profile-manifest.json");
    PlayerSession actor=new PlayerSession(UUID.randomUUID(),new Vec3(0,0,0),new PlayerRules(profile),0);
    double before=actor.maxHealth();actor.loadout.setPerk(0,"extra_health",7);actor.applyPerkHealthChange(before);
    LifeStateMachine life=new LifeStateMachine((event,a,b)->{});life.add(actor);
    assertEquals(48,actor.hp(),0);assertEquals(.4,life.damage(actor.id,2,20,60),1e-12);
    assertEquals(47.6,actor.hp(),1e-12);
    final float[] nativeHealth={0};
    Player player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},(proxy,method,args)->{
      if(method.getName().equals("setHealth")){nativeHealth[0]=((Double)args[0]).floatValue();return null;}
      if(method.getName().equals("getHealth"))return (double)nativeHealth[0];
      throw new AssertionError(method.getName());
    });
    BukkitArenaPlayers.health(player,actor.hp());assertEquals(47.6,actor.hp(),1e-12);
    assertTrue(Math.abs(player.getHealth()-actor.hp())>1e-6);
    for(double hp:new double[]{48,47.6,47.2,33.6,19.6,1,.4})BukkitArenaPlayers.health(player,hp);
  }
  @Test public void healthProjectionStillRejectsAnAlteredNativeValue() {
    Player player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},(proxy,method,args)->{
      if(method.getName().equals("setHealth"))return null;
      if(method.getName().equals("getHealth"))return (double)Math.nextUp(47.6F);
      throw new AssertionError(method.getName());
    });
    try {BukkitArenaPlayers.health(player,47.6);fail("Changed native health must not be accepted");}
    catch(IllegalArgumentException expected){assertEquals("Native player health projection rejected",expected.getMessage());}
  }
  @Test
  public void repeatedProjectionKeepsVanillaSprintAndComposesWithSpeedPerk() {
    AttributeInstance speed = new AttributeMapServer().b(GenericAttributes.MOVEMENT_SPEED);
    UUID sprintId = UUID.fromString("662A6B8D-DA3E-4C1C-8813-96EA6097278D");
    AttributeModifier sprint =
        new AttributeModifier(sprintId, "Sprinting speed boost", (double) .3F, 2).a(false);
    speed.b(sprint);
    for (int tick = 0; tick < 40; tick++) {
      BukkitArenaPlayers.movement(speed, .1, false, true);
      assertSame(sprint, speed.a(sprintId));
      assertEquals(.13, speed.getValue(), 1e-8);
    }
    BukkitArenaPlayers.movement(speed, .1, true, true);
    assertEquals(.156, speed.getValue(), 1e-8);
    BukkitArenaPlayers.movement(speed, .1, true, false);
    assertEquals(.12, speed.getValue(), 1e-8);
    BukkitArenaPlayers.movement(speed, .1, false, false);
    assertEquals(.1, speed.getValue(), 0);
    assertTrue(speed.c().isEmpty());
    // Recover a player whose sprint flag survived the old projection clearing its modifier.
    BukkitArenaPlayers.movement(speed, .1, false, true);
    assertEquals(.13, speed.getValue(), 1e-8);
  }

  @Test
  public void unchangedAmmoDoesNotDirtyExperienceAndShotsStillUpdateBothFields() {
    final int[] level = {0}, total = {500}, writes = {0};
    final float[] progress = {0};
    Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
        new Class<?>[] {Player.class}, (proxy, method, args) -> {
          switch (method.getName()) {
            case "getLevel": return level[0];
            case "getExp": return progress[0];
            case "getTotalExperience": return total[0];
            case "setLevel": level[0] = (int) args[0]; break;
            case "setExp": progress[0] = (float) args[0]; break;
            case "setTotalExperience": total[0] = (int) args[0]; break;
            default: throw new AssertionError(method.getName());
          }
          writes[0]++;
          return null;
        });
    BukkitArenaPlayers.ammo(player, 310, 1);
    assertEquals(3, writes[0]);
    for (int tick = 0; tick < 40; tick++) BukkitArenaPlayers.ammo(player, 310, 1);
    assertEquals(3, writes[0]);
    BukkitArenaPlayers.ammo(player, 309, 309F / 310);
    assertEquals(5, writes[0]);
    assertEquals(309, level[0]);
    assertEquals(309F / 310, progress[0], 0);
    BukkitArenaPlayers.ammo(player, 0, 0);
    assertEquals(7, writes[0]);
    assertEquals(0, total[0]);
  }

  @Test public void frostSlownessSurvivesProjectionComposesWithSpeedAndSprintAndExpires() {
    AttributeInstance speed=new AttributeMapServer().b(GenericAttributes.MOVEMENT_SPEED);
    UUID slowId=UUID.fromString("7107DE5E-7CE8-4030-940E-514C1F160890");
    BukkitArenaPlayers.movement(speed,.1,false,false,2);
    AttributeModifier slow=speed.a(slowId);assertNotNull(slow);
    assertEquals(.055,speed.getValue(),1e-8);
    for(int tick=0;tick<100;tick++) {
      BukkitArenaPlayers.movement(speed,.1,true,true,2);
      assertSame(slow,speed.a(slowId));assertEquals(.0858,speed.getValue(),1e-8);
    }
    BukkitArenaPlayers.movement(speed,.1,true,true,-1);
    assertNull(speed.a(slowId));assertEquals(.156,speed.getValue(),1e-8);
    BukkitArenaPlayers.movement(speed,.1,false,false);
    assertEquals(.1,speed.getValue(),0);assertTrue(speed.c().isEmpty());
  }
}

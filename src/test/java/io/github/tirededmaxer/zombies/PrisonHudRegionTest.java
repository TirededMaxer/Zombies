package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.presentation.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender.Frame;
import java.util.*;
import org.junit.Test;

/** Full candidate's actual P10 HUD capture, including its longest English region name. */
public class PrisonHudRegionTest {
  @Test public void waitingHudIdentifiesPrisonInBothLanguages() {
    ProfileSnapshot p=PrisonProfileCompileTest.compile();
    for(String locale:Arrays.asList("en_us","zh_cn")){
      ArenaEventLoopTest.Fixture f=new ArenaEventLoopTest().new Fixture(1,"normal",false,UUID.randomUUID(),p);
      Frame frame=new Frame(f.players.get(0).id,UUID.randomUUID(),f.loop.matchId(),1,1);HudRenderer renderer=new HudRenderer(p);
      final HudRenderer.View[] captured={null};
      f.publishAction=()->captured[0]=renderer.capture(f.loop,frame,locale,
          Collections.singletonMap(frame.viewer,TextCatalog.Value.plain("PrisonVisual")),false,40,0,0,"cell_block");
      f.loop.tick();assertTrue(f.faults.toString(),f.faults.isEmpty());assertNotNull(captured[0]);
      assertEquals(io.github.tirededmaxer.zombies.match.MatchStateMachine.State.WAITING,captured[0].matchState);
      String expected=locale.equals("en_us")?"§fMap: §aPrison":"§f地图： §a监狱风云";
      assertTrue(captured[0].lines.toString(),captured[0].lines.contains(expected));
    }
  }
  @Test public void allRegionNamesFitLegacySidebarWithoutChangingStoredNamesOrLosingStats() {
    ProfileSnapshot p=PrisonProfileCompileTest.compile();
    for(String locale:Arrays.asList("en_us","zh_cn"))for(SpatialDefinition.Region region:p.spatial.regions.values()){
      ArenaEventLoopTest.Fixture f=new ArenaEventLoopTest().new Fixture(1,"normal",true,UUID.randomUUID(),p);
      Frame frame=new Frame(f.players.get(0).id,UUID.randomUUID(),f.loop.matchId(),1,1);HudRenderer renderer=new HudRenderer(p);
      f.players.get(0).wallet.credit(100000);
      final HudRenderer.View[] captured={null};
      f.publishAction=()->captured[0]=renderer.capture(f.loop,frame,locale,
          Collections.singletonMap(frame.viewer,TextCatalog.Value.styled("&6[MVP+] &bPrisonProbeA")),false,40,0,161,region.id);
      f.loop.tick();assertTrue(locale+"/"+region.id+" "+f.faults,f.faults.isEmpty());assertNotNull(captured[0]);
      HudRenderer.View view=captured[0];for(String line:view.lines){SidebarLine split=SidebarLine.split(line);assertTrue(split.prefix.length()<=16&&split.suffix.length()<=16);}
      assertTrue(view.lines.toString(),view.lines.stream().anyMatch(s->s.contains("161")));
      String name=locale.equals("zh_cn")?region.zhName:region.enName;
      String area=view.lines.stream().filter(s->s.startsWith(locale.equals("zh_cn")?"§f区域":"§fArea:")).findFirst().get();
      if(locale.equals("en_us")&&region.id.equals("head_managers_office"))assertTrue(area,area.endsWith("…"));
      else assertTrue(area,area.contains(name));
    }
    assertEquals("Head Manager's Office",p.spatial.regions.get("head_managers_office").enName);
  }
}

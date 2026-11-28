package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.presentation.TextCatalog;
import io.github.tirededmaxer.zombies.world.*;
import java.util.*;
import org.junit.Test;

/** Map layout regressions; native collision and client views are checked in the isolated server. */
public class BadBloodPlacementTest {
  private final ProfileSnapshot p = new DefinitionCompiler(DefinitionSource.classpath(
      getClass().getClassLoader())).compile("profiles/bad_blood_v1/profile-manifest.json");

  @Test public void onlyUpperTwoWindowRowsCanBeBrokenOrRepaired() {
    assertEquals(30, p.spatial.windows.size());
    for (SpatialDefinition.Window window : p.spatial.windows.values()) {
      Set<Integer> rows = new TreeSet<>();
      for (LegacyBlockState block : window.boards) rows.add(block.position.y);
      assertEquals(window.id, 2, rows.size());
      assertEquals(window.id, 1, Collections.max(rows)-Collections.min(rows));
    }
  }

  @Test public void doorShuttersContainOneConnectedOpeningWithoutDecorationColumns() {
    for (SpatialDefinition.Door door : p.spatial.doors.values()) {
      Set<BlockPos> remaining = new HashSet<>();
      for (LegacyBlockState block : door.closed) remaining.add(block.position);
      Deque<BlockPos> queue = new ArrayDeque<>();queue.add(remaining.iterator().next());
      while (!queue.isEmpty()) {
        BlockPos at = queue.remove();if (!remaining.remove(at)) continue;
        for (int[] step : new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}})
          if (remaining.contains(at.offset(step[0],step[1],step[2]))) queue.add(at.offset(step[0],step[1],step[2]));
      }
      assertTrue(door.id+remaining, remaining.isEmpty());
    }
  }

  @Test public void chestLabelsUseDoubleChestCenterAndArmorUsesSharedPanelLayout() {
    for (SpatialDefinition.ChestSite site : p.spatial.chestSites.values()) {
      HologramContent.Entry h = p.holograms.entries.get(site.id);
      double x=0,y=0,z=0;for (LegacyBlockState b:site.blocks){x+=b.position.x+.5;y+=b.position.y;z+=b.position.z+.5;}
      assertEquals(x/site.blocks.size(),h.anchor.x,1e-9);
      assertEquals(new Vec3(0,0,0),h.idleHorizontalOffset);
      assertEquals(y/site.blocks.size()+2.1-(site.id.equals("chest_mansion")?.25:0),h.anchor.y,1e-9);
      assertEquals(z/site.blocks.size(),h.anchor.z,1e-9);
    }
    for (ShopContent.Product product:p.shops.products.values()) if(product.kind==ShopContent.Kind.ARMOR) {
      HologramContent.Entry h=p.holograms.entries.get(product.id);
      SpatialDefinition.Interaction panel=p.spatial.interactions.get(product.id);
      double center=(panel.clickBlocks.stream().mapToInt(b->b.y).min().getAsInt()
          +panel.clickBlocks.stream().mapToInt(b->b.y).max().getAsInt()+1)/2D;
      assertEquals(center,h.iconAnchor.y,1e-9);assertEquals(center-1,h.anchor.y,1e-9);
    }
  }

  private ChestController chest(ProfileSnapshot profile,long seed) {
    return new ChestController(UUID.randomUUID(),profile,DomainFixtures.life(),
        new RegionGraph(profile.spatial,new FakeCollisionWorld()),new TransactionService(),seed,new ChestController.Port(){
          public ReasonCode guard(PlayerSession a,SpatialDefinition.ChestSite s,ChestController.Request r){return ReasonCode.OK;}
          public boolean validSite(SpatialDefinition.ChestSite s){return true;}
          public boolean expired(ChestController.Notice n,long connection){return true;}
        });
  }

  @Test public void startingBoxUsesFiveRecordedRoomsDeterministicallyAndPreservesDeadEnd() {
    Set<String> chosen=new TreeSet<>();
    for(long seed=0;seed<64;seed++) {
      ChestController a=chest(p,seed),b=chest(p,seed);
      assertEquals(a.site().id,b.site().id);chosen.add(a.site().region);
      assertFalse(a.site().region.equals("courtyard"));
      assertEquals(0,a.prizeDraws());assertEquals(0,a.migrationDraws());
      assertEquals("chest_hotel",chest(DomainFixtures.PROFILE,seed).site().id);
    }
    assertEquals(new TreeSet<>(Arrays.asList("mansion","library","balcony","crypts","dungeon")),chosen);
  }

  @Test public void bothMapsKeepMessageColoredSpacedPunctuationAndYellowRoundTimer() {
    for(ProfileSnapshot profile:Arrays.asList(p,DomainFixtures.PROFILE)) {
      TextCatalog text=new TextCatalog(profile);
      for(String locale:Arrays.asList("zh_cn","en_us")) {
        for(String key:Arrays.asList("OpenDoor","Shop/Armor/Purchase","Shop/Weapon/Purchase","Shop/Perks/Purchase","UltimateMachine/Upgraded")) {
          String color=key.equals("OpenDoor")?"7":key.startsWith("Shop/Armor")||key.startsWith("Shop/Weapon")?"a":"e";
          assertTrue(key,text.template(key,locale).endsWith(" &"+color+"!"));
        }
        assertTrue(text.template("round.next",locale).contains("&e%time%"));
      }
    }
  }
}

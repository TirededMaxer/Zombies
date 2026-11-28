package io.github.tirededmaxer.zombies;
import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.*;
import io.github.tirededmaxer.zombies.economy.*;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

/** Actual economy/event-loop constructor with late-bound team progress; world ports are fixtures. */
public class PrisonEconomyProgressionBindingTest {
  static class Fixture implements PrisonBuildables.Port {
    final ProfileSnapshot profile=PrisonProfileCompileTest.compile();
    final AtomicReference<PrisonBuildables> reference=new AtomicReference<>();
    final TeamMachineIntegrationTest.Fixture arena=new TeamMachineIntegrationTest().new Fixture(1,491,profile,"normal",
        key->reference.get()!=null&&reference.get().unlocked(key));
    PrisonBuildables progress;
    void attach(){progress=new PrisonBuildables(arena.loop.matchId(),profile.prisonBuildables,arena.life,arena.transactions,this);reference.set(progress);}
    TransactionService.Receipt buy(String shop,ShopService.Action action){
      arena.buyer().move(profile.spatial.interactions.get(shop).stand);arena.buyer().loadout.select(1);
      TransactionService.Receipt[] result={null};arena.submit(arena.buyer(),()->result[0]=arena.economy.shop(new ShopService.Request(UUID.randomUUID(),arena.loop.matchId(),arena.buyer().id,1,action,shop,null)));arena.loop.tick();return result[0];
    }
    void collectRecipe(String recipe){for(String id:profile.prisonBuildables.recipes.get(recipe).parts)assertTrue(progress.collect(UUID.randomUUID(),arena.buyer(),id,true).accepted());}
    public ReasonCode collect(PlayerSession p,PrisonBuildableContent.Part part){return ReasonCode.OK;}
    public ReasonCode craft(PlayerSession p,PrisonBuildableContent.Recipe recipe){return ReasonCode.OK;}
    public void removePart(String id){}
    public void restorePart(String id){}
  }
  @Test public void economyObservesTurretRecipeOnlyAfterActualCollectionAndCraftFollowingLateBinding() {
    Fixture f=new Fixture();long before=f.arena.buyer().wallet.balance();
    assertEquals(ReasonCode.NOT_READY,f.buy("skill_deployable_turret",ShopService.Action.BUY_SKILL).reason);assertEquals(before,f.arena.buyer().wallet.balance());
    f.attach();f.collectRecipe("deployable_turret");assertFalse(f.progress.unlocked("deployable_turret"));
    assertEquals(ReasonCode.NOT_READY,f.buy("skill_deployable_turret",ShopService.Action.BUY_SKILL).reason);
    assertTrue(f.progress.craft(UUID.randomUUID(),f.arena.buyer(),"deployable_turret",true).accepted());before=f.arena.buyer().wallet.balance();
    assertTrue(f.buy("skill_deployable_turret",ShopService.Action.BUY_SKILL).accepted());assertEquals(before-1450,f.arena.buyer().wallet.balance());
    assertEquals("deployable_turret",f.arena.buyer().loadout.skill().definition.id);assertTrue(f.arena.faults.toString(),f.arena.faults.isEmpty());
  }
  @Test public void economyObservesAutomaticBallerCompletionAndKeepsRecipeGateBeforeFourthBasketball() {
    Fixture f=new Fixture();f.attach();List<String> parts=new ArrayList<>(f.profile.prisonBuildables.recipes.get("the_baller").parts);
    for(int i=0;i<3;i++)assertTrue(f.progress.collect(UUID.randomUUID(),f.arena.buyer(),parts.get(i),true).accepted());
    assertEquals(ReasonCode.NOT_READY,f.buy("weapon_the_baller",ShopService.Action.BUY_WEAPON).reason);
    assertTrue(f.progress.collect(UUID.randomUUID(),f.arena.buyer(),parts.get(3),true).accepted());assertTrue(f.progress.unlocked("the_baller"));
    long before=f.arena.buyer().wallet.balance();assertTrue(f.buy("weapon_the_baller",ShopService.Action.BUY_WEAPON).accepted());
    assertEquals(before-1200,f.arena.buyer().wallet.balance());assertEquals("the_baller",f.arena.buyer().loadout.weapon(0).definition.id);
    assertEquals("pistol",f.arena.buyer().loadout.selectedWeapon().definition.id);
  }
}

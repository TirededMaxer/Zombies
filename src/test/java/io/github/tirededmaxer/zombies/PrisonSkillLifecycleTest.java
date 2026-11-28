package io.github.tirededmaxer.zombies;

import static org.junit.Assert.*;
import static io.github.tirededmaxer.zombies.player.PlayerSession.LifeState.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ProfileSnapshot;
import io.github.tirededmaxer.zombies.player.*;
import java.util.*;
import org.junit.Test;

/** Actual life/loadout transitions on explicit domain geometry; no native reconnect claim. */
public class PrisonSkillLifecycleTest {
  private PlayerSession player(int id, ProfileSnapshot profile) {
    PlayerSession p=DomainFixtures.player(id,new Vec3(id,0,0),profile);
    SkillInstance skill=new SkillInstance(UUID.randomUUID(),profile.skills.get("deployable_turret"));
    skill.retainCooldown(1200);p.loadout.replaceSkill(skill);return p;
  }
  private void bleedOut(LifeStateMachine life,PlayerSession p,long start) {
    assertTrue(life.damage(p.id,1000,0,start)>0);assertEquals(DOWNED,p.life());
    for(long tick=start;tick<=start+500;tick++)life.tick(tick);
    assertEquals(DEAD,p.life());
  }
  @Test public void deadSkillIsRetainedForSameRoundMachineReviveThenClearedAtNextRound()throws Exception {
    ProfileSnapshot profile=PrisonSkillPrizeTest.profile();PlayerSession p=player(1,profile);
    LifeStateMachine life=DomainFixtures.life(p);SkillInstance owned=p.loadout.skill();
    bleedOut(life,p,60);assertSame(owned,p.loadout.skill());
    assertEquals(ReasonCode.OK,life.machineRevive(Collections.singletonMap(p.id,new Vec3(1,0,0)),560));
    assertEquals(ALIVE,p.life());assertSame(owned,p.loadout.skill());assertEquals(640,owned.remaining(560));
    bleedOut(life,p,620);assertSame(owned,p.loadout.skill());
    life.roundBoundary(Collections.singletonMap(p.id,new Vec3(1,0,0)),1120);
    assertEquals(ALIVE,p.life());assertNull(p.loadout.skill());
  }
  @Test public void aliveAndDownedPlayersKeepTheSameSkillAcrossRoundBoundary()throws Exception {
    ProfileSnapshot profile=PrisonSkillPrizeTest.profile();PlayerSession a=player(1,profile),b=player(2,profile);
    LifeStateMachine life=DomainFixtures.life(a,b);SkillInstance first=a.loadout.skill(),second=b.loadout.skill();
    life.damage(b.id,1000,0,60);assertEquals(DOWNED,b.life());
    Map<UUID,Vec3> spawn=new HashMap<>();spawn.put(a.id,a.feet());spawn.put(b.id,b.feet());life.roundBoundary(spawn,61);
    assertEquals(ALIVE,b.life());assertSame(first,a.loadout.skill());assertSame(second,b.loadout.skill());
  }
  @Test public void reconnectClearsSkillWithoutRevivingPlayer()throws Exception {
    ProfileSnapshot profile=PrisonSkillPrizeTest.profile();PlayerSession p=player(1,profile);
    LifeStateMachine life=DomainFixtures.life(p);SkillInstance owned=p.loadout.skill();
    life.disconnect(p.id,false);assertEquals(DEAD,p.life());assertSame(owned,p.loadout.skill());
    assertEquals(ReasonCode.OK,life.reconnect(p.id,2));assertTrue(p.connected());assertEquals(DEAD,p.life());
    assertNull(p.loadout.skill());
  }
}

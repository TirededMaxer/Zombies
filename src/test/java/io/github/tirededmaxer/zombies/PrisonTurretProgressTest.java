package io.github.tirededmaxer.zombies;
import static org.junit.Assert.*;
import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.weapon.*;
import java.util.*;
import org.junit.Test;

public class PrisonTurretProgressTest {
  static class Fixture implements PrisonTurretProgress.Port {
    final PrisonTurretsTest.Fixture base=new PrisonTurretsTest.Fixture();
    final PrisonTurretProgress progress=new PrisonTurretProgress(Arrays.asList("a","b","c","d","e","f"),this);
    String source="a";boolean wall,fail;int opens;
    Fixture()throws Exception{assertTrue(base.deploy(base.a,0).accepted());assertTrue(base.deploy(base.b,0).accepted());}
    public boolean onPad(Vec3 at,String pad){return at.equals(base.a.feet())&&pad.equals(source);}
    public boolean nearSecretWall(Vec3 at){return wall;}
    public void openSecretWall(){if(fail)throw new IllegalStateException("native wall rollback");opens++;}
    void all(){for(String pad:Arrays.asList("a","b","c","d","e","f")){source=pad;progress.charged(pad,base.turrets.active(),10);}}
    PrisonTurrets.Turret a(){return base.turrets.active().stream().filter(t->t.owner.equals(base.a.id)).findFirst().get();}
  }
  @Test public void sixDistinctChargesUpgradeOnlyTheOwnerWithATurretOnThePad()throws Exception {
    Fixture f=new Fixture();f.progress.charged("a",f.base.turrets.active(),10);f.progress.charged("a",f.base.turrets.active(),20);
    assertEquals(1,f.progress.visited(f.base.a.id));f.all();assertTrue(f.progress.quantum(f.base.a.id));assertFalse(f.progress.quantum(f.base.b.id));
    assertEquals(7,f.progress.drainEvents().size());assertTrue(f.progress.drainEvents().isEmpty());
  }
  @Test public void expiredTurretsAndFailedWallMutationCannotCommitSecretProgress()throws Exception {
    Fixture f=new Fixture();f.progress.charged("a",f.base.turrets.active(),400);assertEquals(0,f.progress.visited(f.base.a.id));f.all();
    f.progress.deployed(f.a());assertEquals(0,f.opens);f.wall=true;f.fail=true;
    assertThrows(IllegalStateException.class,()->f.progress.deployed(f.a()));assertFalse(f.progress.secretOpen());
    f.fail=false;f.progress.deployed(f.a());f.progress.deployed(f.a());assertTrue(f.progress.secretOpen());assertEquals(1,f.opens);
  }
  @Test public void deployedTurretPersistsForProgressAfterOwnerDisconnectAndTerminationStopsIt()throws Exception {
    Fixture f=new Fixture();f.base.life.disconnect(f.base.a.id,false);f.all();assertTrue(f.progress.quantum(f.base.a.id));
    f.progress.terminate();f.wall=true;f.progress.deployed(f.a());assertEquals(0,f.opens);
  }
}

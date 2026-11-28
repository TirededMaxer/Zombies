"""Prepare a disposable loopback Spigot survey; never starts the main server."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import zipfile
import argparse

ROOT=Path(__file__).resolve().parents[3]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--output',default='native-map-survey')
parser.add_argument('--windows',action='store_true')
parser.add_argument('--prepared',action='store_true',help='Survey the prepared gameplay template instead of the untouched download.')
parser.add_argument('--scene',action='store_true',help='Validate compiled spatial regions, windows and door snapshots.')
parser.add_argument('--motion',action='store_true',help='Run production zombie/controller physics through every allowed gate direction.')
parser.add_argument('--window-motion',action='store_true',help='Run native spawn-to-approach-to-landing movement for all windows with boards removed.')
parser.add_argument('--shared-window-motion',action='store_true',help='Run both cross-outlet routes in the measured Corridors/Cafeteria compartment.')
parser.add_argument('--workbenches',action='store_true',help='Validate actual table access with the production guard and native block rays.')
parser.add_argument('--parts',action='store_true',help='Run provisional native part models and collection, not original-site certification.')
parser.add_argument('--prison-bodies',action='store_true',help='Use every distinct entity/age body in the current Prison visual profile.')
parser.add_argument('--window-repair',action='store_true',help='Validate every window through actual native block break/repair transactions.')
args=parser.parse_args()
assert not args.shared_window_motion or args.window_motion and args.prison_bodies and args.prepared
assert args.output.replace('-','').isalnum()
OUT=ROOT/'build/prison'/args.output
JAVA=Path('/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin')
assert 'eula=true' in (ROOT/'server/eula.txt').read_text().lower()
assert not OUT.exists(), 'Keep any previous evidence; choose a new survey directory rather than reset it.'
OUT.mkdir(parents=True)
world_source=ROOT/('docs/implementation-kit/prison/worlds/Prison-1.8.9' if args.prepared
                  else 'build/prison/downloaded-world/Prison')
shutil.copytree(world_source,OUT/'Prison')
shutil.copy2(ROOT/'server/spigot-1.8.8.jar',OUT/'spigot-1.8.8.jar')
shutil.copy2(ROOT/'server/eula.txt',OUT/'eula.txt')
(OUT/'server.properties').write_text('''server-ip=127.0.0.1
server-port=59668
online-mode=false
level-name=Prison
level-type=FLAT
generator-settings=3;0;1;
generate-structures=false
spawn-protection=0
spawn-monsters=false
spawn-animals=false
spawn-npcs=false
allow-nether=false
enable-query=false
enable-rcon=false
max-players=1
view-distance=3
network-compression-threshold=-1
motd=Disposable Prison map survey
''')
(OUT/'bukkit.yml').write_text('settings:\n  allow-end: false\n  shutdown-message: Survey completed\n')
gson=ROOT/'build/prison/maven-cache/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar'
assert gson.is_file()
classes=OUT/'probe-classes';classes.mkdir()
subprocess.run([str(JAVA/'javac'),'-source','8','-target','8','-encoding','UTF-8',
                '-cp',str(gson)+':'+str(ROOT/'server/spigot-1.8.8.jar')+':'+str(ROOT/'target/classes'),
                '-d',str(classes),*[str(p) for p in Path(__file__).parent.glob('*.java')]],check=True)
# Mirror production's Gson relocation: Spigot embeds an older, incompatible Gson API.
package=OUT/'probe-package';package.mkdir()
merged=package/'target/classes';merged.mkdir(parents=True)
for folder in [ROOT/'target/classes',classes]:
    for path in folder.rglob('*.class'):
        target=merged/path.relative_to(folder);target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(path,target)
(merged/'plugin.yml').write_text('name: PrisonMapSurvey\nversion: 1\nmain: PrisonMapSurvey\n')
(package/'pom.xml').write_text('''<project xmlns="http://maven.apache.org/POM/4.0.0">
<modelVersion>4.0.0</modelVersion><groupId>local.prison.survey</groupId>
<artifactId>prison-map-survey</artifactId><version>1</version>
<dependencies><dependency><groupId>com.google.code.gson</groupId><artifactId>gson</artifactId>
<version>2.10.1</version></dependency></dependencies>
<build><plugins><plugin><groupId>org.apache.maven.plugins</groupId><artifactId>maven-shade-plugin</artifactId>
<version>3.6.0</version><configuration><createDependencyReducedPom>false</createDependencyReducedPom>
<relocations><relocation><pattern>com.google.gson</pattern>
<shadedPattern>io.github.tirededmaxer.zombies.internal.gson</shadedPattern></relocation></relocations>
<filters><filter><artifact>*:*</artifact><excludes><exclude>META-INF/*.SF</exclude><exclude>META-INF/*.DSA</exclude>
<exclude>META-INF/*.RSA</exclude><exclude>META-INF/versions/**</exclude><exclude>module-info.class</exclude>
</excludes></filter></filters></configuration></plugin></plugins></build></project>''')
subprocess.run(['mvn','-q','-o','-f',str(package/'pom.xml'),
    '-Dmaven.repo.local='+str(ROOT/'build/prison/maven-cache'),
    'org.apache.maven.plugins:maven-jar-plugin:3.4.2:jar',
    'org.apache.maven.plugins:maven-shade-plugin:3.6.0:shade'],check=True)
(OUT/'plugins').mkdir()
shutil.copy2(package/'target/prison-map-survey-1.jar',OUT/'plugins/PrisonMapSurvey.jar')
with zipfile.ZipFile(OUT/'plugins/PrisonMapSurvey.jar') as jar:
    assert 'io/github/tirededmaxer/zombies/internal/gson/JsonObject.class' in jar.namelist()
    assert not any(name.startswith('com/google/gson/') for name in jar.namelist())

manifest=[dict(path=str(p.relative_to(OUT/'Prison')),sha256=hashlib.sha256(p.read_bytes()).hexdigest())
          for p in sorted((OUT/'Prison').rglob('*')) if p.is_file()]
(OUT/'input-world-hashes.json').write_text(json.dumps(manifest,indent=2)+'\n')
if args.windows:
    shutil.copy2(ROOT/'docs/research/prison/extracted/map-window-survey.json',OUT/'window-candidates.json')
if args.scene or args.motion or args.window_motion or args.workbenches or args.parts:
    assert args.prepared
    shutil.copy2(ROOT/'docs/implementation-kit/prison/data/spatial-survey.json',OUT/'spatial-candidate.json')
    shutil.copy2(ROOT/'docs/research/prison/extracted/region-floor-samples.json',OUT/'region-floor-samples.json')
    shutil.copy2(ROOT/'docs/research/prison/extracted/map-teleporter-survey.json',OUT/'map-teleporter-survey.json')
if args.prison_bodies:
    assert args.window_motion or args.motion
    body_source=ROOT/'docs/implementation-kit/prison/data/mob-visuals-adopted.json'
    variants=json.loads(body_source.read_text())['variants']
    unique=sorted({(v['entity_type_1_8'],v['baby'])for v in variants})
    (OUT/'motion-bodies.json').write_text(json.dumps([dict(entity_type_1_8=kind,baby=baby)for kind,baby in unique],indent=2)+'\n')
if args.window_motion:
    (OUT/'window-motion.enabled').touch()
if args.shared_window_motion:
    routes=[dict(source_window=source,window=outlet)for source,outlet in [('window_36','window_37'),('window_37','window_36')]]
    (OUT/'window-motion-cases.json').write_text(json.dumps(dict(routes=routes),indent=2)+'\n')
if args.window_repair:
    assert args.prepared
    (OUT/'window-repair.enabled').touch()
    target=OUT/'process-fixture-profile'
    for path in (ROOT/'target/classes').rglob('*.json'):
        dest=target/path.relative_to(ROOT/'target/classes')
        dest.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(path,dest)
    (OUT/'process-fixture-profile-hashes.json').write_text(json.dumps([
        dict(path=str(path.relative_to(target)),sha256=hashlib.sha256(path.read_bytes()).hexdigest())
        for path in sorted(target.rglob('*.json'))],indent=2)+'\n')
if args.motion:
    shutil.copy2(ROOT/'build/prison/native-scene-path-survey/native-scene-result.json',OUT/'gate-motion-cases.json')
inputs=[Path(__file__),*Path(__file__).parent.glob('*.java')]
if args.prison_bodies:inputs.append(body_source)
inputs += [ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/NativeMobPlatform.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/world/DoorNavigation.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/world/PrisonWorkbenchAccess.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/definition/PrisonWorkbenchContent.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/economy/PrisonBuildables.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/definition/PrisonPartsContent.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitPrisonParts.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitArenaGraph.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitWorldLifecycle.java',
           ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/WorldProtectionListener.java']
(OUT/'probe-source-hashes.json').write_text(json.dumps([
    dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in inputs],indent=2)+'\n')
print(OUT)

(OUT/'probe-jar-sha256.txt').write_text(hashlib.sha256((OUT/'plugins/PrisonMapSurvey.jar').read_bytes()).hexdigest()+'\n')

(OUT/'probe-dependencies.json').write_text(json.dumps([dict(path=str(gson.relative_to(ROOT)),sha256=hashlib.sha256(gson.read_bytes()).hexdigest(),relocation='io.github.tirededmaxer.zombies.internal.gson')],indent=2)+'\n')

if args.workbenches:
    shutil.copy2(ROOT/'docs/implementation-kit/prison/data/prison-workbenches.json',OUT/'prison-workbenches.json')
    shutil.copy2(ROOT/'docs/research/prison/extracted/workbench-survey-candidates.json',OUT/'workbench-survey-candidates.json')

if args.parts:
    shutil.copy2(ROOT/'docs/implementation-kit/prison/data/prison-workbenches.json',OUT/'prison-workbenches.json')
    shutil.copy2(ROOT/'docs/research/prison/extracted/part-scene-native-fixture.json',OUT/'prison-parts-fixture.json')
    shutil.copy2(ROOT/'docs/research/prison/extracted/prison-part-site-candidates.json',OUT/'prison-part-site-candidates.json')
    shutil.copy2(ROOT/'docs/implementation-kit/prison/data/prison-parts-candidate.json',OUT/'prison-parts-candidate.json')
    shutil.copy2(ROOT/'src/main/resources/profiles/prison_v1/data/prison-buildables.json',OUT/'prison-buildables.json')
    target=OUT/'process-fixture-profile'
    for path in (ROOT/'target/classes').rglob('*.json'):
        dest=target/path.relative_to(ROOT/'target/classes');dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(path,dest)
    (OUT/'process-fixture-profile-hashes.json').write_text(json.dumps([dict(path=str(p.relative_to(target)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in sorted(target.rglob('*.json'))],indent=2)+'\n')

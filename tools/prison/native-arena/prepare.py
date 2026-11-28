"""Prepare production Zombies+ProtocolLib and a private Prison-only arena in an isolated host."""
from pathlib import Path
import argparse,hashlib,json,shutil,subprocess,zipfile,uuid
ROOT=Path(__file__).resolve().parents[3]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output',required=True);p.add_argument('--player-transport',action='store_true');p.add_argument('--electrocution',action='store_true');p.add_argument('--skills',action='store_true');p.add_argument('--progression',action='store_true');p.add_argument('--commerce',action='store_true');p.add_argument('--acquired-secret',action='store_true');p.add_argument('--lifecycle',action='store_true');p.add_argument('--escape-game',action='store_true');p.add_argument('--survival-game',action='store_true');p.add_argument('--difficulty',choices=['normal','hard','rip'],default='normal');p.add_argument('--chinese-teammate',action='store_true');args=p.parse_args()
assert not args.electrocution or args.player_transport
assert not args.skills or args.player_transport and not args.electrocution
assert not args.progression or args.player_transport and not args.electrocution and not args.skills
assert not args.commerce or args.progression
assert not args.acquired_secret or args.progression
assert not args.lifecycle or args.player_transport and not (args.progression or args.skills or args.electrocution)
assert not args.escape_game or args.progression and not (args.commerce or args.acquired_secret)
assert not args.survival_game or args.progression and not (args.commerce or args.acquired_secret or args.escape_game)
assert not args.chinese_teammate or args.player_transport
port=int(__import__('os').environ.get('PRISON_PROBE_PORT','59668'));assert 1024<=port<=65535
subprocess.run(['python3',str(ROOT/'tools/prison/native-survey/prepare.py'),'--output',args.output,'--prepared'],check=True)
out=ROOT/'build/prison'/args.output;plugins=out/'plugins';base=plugins/'PrisonMapSurvey.jar';candidate=plugins/'ZombiesCandidate.jar'
properties=out/'server.properties';properties.write_text(properties.read_text().replace('server-port=59668','server-port='+str(port)))
(out/'arena-host.json').write_text(json.dumps(dict(host='127.0.0.1',port=port),indent=2)+'\n')
if args.player_transport:
    (out/'player-transport.flag').touch()
    properties=out/'server.properties';properties.write_text(properties.read_text().replace('max-players=1','max-players=4'))
if args.electrocution:(out/'electrocution.flag').touch()
if args.skills:(out/'skills.flag').touch()
if args.commerce:(out/'commerce.flag').touch()
if args.acquired_secret:(out/'acquired-secret.flag').touch()
if args.lifecycle:(out/'lifecycle.flag').touch()
if args.escape_game:(out/'escape-game.flag').touch()
if args.survival_game:(out/'survival-game.flag').touch()
if args.chinese_teammate:(out/'chinese-teammate.flag').touch()
(out/'difficulty.txt').write_text(args.difficulty+'\n')
if args.progression:
    (out/'progression.flag').touch()
    doors={}
    for row in json.loads((ROOT/'docs/research/prison/extracted/native-gate-motion-result.json').read_text())['observations']:
        assert row['reached_with_native_motion'];doors.setdefault(row['door'],{})[row['from_region']]=row['from']
    benches=[dict(id=r['id'],stand=r['stand'])for r in json.loads((ROOT/'docs/research/prison/extracted/native-workbench-result.json').read_text())['observations']if r['reachable']]
    (out/'progression-approaches.json').write_text(json.dumps(dict(doors=doors,benches=benches),indent=2)+'\n')
payload={}
with zipfile.ZipFile(base)as jar:
    for row in jar.infolist():
        if row.filename.endswith('.class')and'/'not in row.filename:continue
        if row.filename!='plugin.yml':payload[row.filename]=jar.read(row.filename)
for f in(ROOT/'target/classes').rglob('*'):
    if f.is_file()and f.suffix!='.class':payload[str(f.relative_to(ROOT/'target/classes'))]=f.read_bytes()
catalog=json.loads((ROOT/'src/main/resources/map-catalog.json').read_text())
if not any(row['id']=='prison_v1'for row in catalog['maps']):
    catalog['maps'].append(dict(id='prison_v1',manifest='profiles/prison_v1/profile-manifest.json',templatePath='templates/prison',templateManifest='profiles/prison_v1/template-manifest.json'))
payload['map-catalog.json']=(json.dumps(catalog,indent=2)+'\n').encode()
payload['profiles/prison_v1/template-manifest.json']=(ROOT/'docs/implementation-kit/prison/template-manifest.json').read_bytes()
with zipfile.ZipFile(candidate,'w',zipfile.ZIP_DEFLATED)as jar:
    for name,data in payload.items():jar.writestr(name,data)
base.unlink();shutil.copy2(ROOT/'server/plugins/ProtocolLib.jar',plugins/'ProtocolLib.jar')
data=plugins/'Zombies';data.mkdir();shutil.copytree(ROOT/'docs/implementation-kit/prison/worlds/Prison-1.8.9',data/'templates/prison')
config=json.loads((ROOT/'src/main/resources/config.yml').read_text().split('\n',1)[1]);config.update(languageDefault='en_us',maxConcurrentArenas=1,diagnosticsEnabled=True,
    lobbyLocation=dict(world='Prison',x=64.5,y=71,z=.5,yaw=0,pitch=0),arenas=[dict(id='prison_1',profileId='prison_v1',enabled=True)])
(data/'config.yml').write_text(json.dumps(config,indent=2)+'\n')
# Source96 identities are checked inside the managed clone, independently of replacement models.
entities=json.loads((ROOT/'docs/research/prison/extracted/downloaded-map-entities.json').read_text());expected=[]
for e in entities:
    x,y,z=e['Pos']
    if -5<=x<=30 and 55<=y<=58 and -26<=z<=-23:continue
    expected.append(str(uuid.UUID(int=((e['UUIDMost']&((1<<64)-1))<<64)|(e['UUIDLeast']&((1<<64)-1)))))
assert len(expected)==96
(out/'expected-source-entities.json').write_text(json.dumps(expected,indent=2)+'\n')
source=Path(__file__).with_name('PrisonArenaProbe.java');classes=out/'arena-probe-classes';classes.mkdir()
subprocess.run(['/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/javac','-source','8','-target','8','-encoding','UTF-8','-cp',str(candidate)+':'+str(out/'spigot-1.8.8.jar'),'-d',str(classes),*[str(s)for s in source.parent.glob('*.java')]],check=True)
preference_files=[]
if args.chinese_teammate:
    preferences=data/'state/preferences'
    subprocess.run(['/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/java','-cp',str(classes)+':'+str(candidate)+':'+str(out/'spigot-1.8.8.jar'),'PrisonPreferenceFixture',str(preferences)],check=True)
    preference_files=list(preferences.glob('*.json'));assert len(preference_files)==1
with zipfile.ZipFile(plugins/'PrisonArenaProbe.jar','w',zipfile.ZIP_DEFLATED)as jar:
    jar.writestr('plugin.yml','name: PrisonArenaProbe\nversion: 1\nmain: PrisonArenaProbe\ndepend: [Zombies]\n')
    for f in classes.rglob('*.class'):jar.write(f,str(f.relative_to(classes)))
inputs=[Path(__file__),source,ROOT/'src/main/java/io/github/tirededmaxer/zombies/bootstrap/RuntimeConfiguration.java',
    ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitArenaGraph.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/NativeMobPlatform.java',
    ROOT/'src/main/resources/profiles/prison_v1/profile-manifest.json',ROOT/'docs/implementation-kit/prison/template-manifest.json']
inputs += [Path(__file__).with_name('PrisonProgressionProbe.java'),ROOT/'docs/research/prison/extracted/native-gate-motion-result.json',ROOT/'docs/research/prison/extracted/native-workbench-result.json']
inputs += [Path(__file__).with_name('PrisonCommerceProbe.java'),ROOT/'src/main/java/io/github/tirededmaxer/zombies/match/ArenaEconomyServices.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/economy/ChestController.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/economy/TeamMachineService.java']
inputs += [Path(__file__).with_name('PrisonSecretProbe.java')]
inputs += [Path(__file__).with_name('PrisonLifecycleProbe.java'),ROOT/'src/main/java/io/github/tirededmaxer/zombies/player/LifeStateMachine.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/player/Loadout.java']
inputs += [Path(__file__).with_name('PrisonEscapeGameProbe.java'),ROOT/'src/main/java/io/github/tirededmaxer/zombies/world/PrisonEscape.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitPrisonEscape.java']
inputs += [ROOT/'src/main/java/io/github/tirededmaxer/zombies/presentation/HudRenderer.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/presentation/SidebarLine.java']
inputs += [ROOT/'src/main/java/io/github/tirededmaxer/zombies/presentation/TextCatalog.java',Path(__file__).parents[1]/'build-profile.py']
inputs += [Path(__file__).with_name('PrisonSurvivalGameProbe.java'),Path(__file__).with_name('PrisonPreferenceFixture.java')]
inputs += [ROOT/p for p in ['tools/prison/native-arena/clients.py','tools/prison/build-teleporters.py',
    'src/main/java/io/github/tirededmaxer/zombies/definition/PrisonTeleporterContent.java',
    'src/main/java/io/github/tirededmaxer/zombies/world/PrisonTeleporterAccess.java',
    'src/main/java/io/github/tirededmaxer/zombies/world/PrisonTeleporters.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitPrisonTeleporters.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitArenaPlayers.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitArenaInput.java']]
inputs += [ROOT/p for p in ['tools/prison/build-boiler.py',
    'src/main/java/io/github/tirededmaxer/zombies/world/PrisonElectrocution.java',
    'src/main/java/io/github/tirededmaxer/zombies/world/StandingSpace.java',
    'src/main/java/io/github/tirededmaxer/zombies/player/ArenaPlayerBridge.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitPrisonBoiler.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitArenaMessages.java']]
inputs += [ROOT/p for p in ['tools/prison/build-skill-runtime.py',
    'src/main/java/io/github/tirededmaxer/zombies/definition/PrisonSkillRuntimeContent.java',
    'src/main/java/io/github/tirededmaxer/zombies/weapon/PrisonLightning.java',
    'src/main/java/io/github/tirededmaxer/zombies/weapon/PrisonHeal.java',
    'src/main/java/io/github/tirededmaxer/zombies/weapon/PrisonTurrets.java',
    'src/main/java/io/github/tirededmaxer/zombies/weapon/PrisonTurretProgress.java',
    'src/main/java/io/github/tirededmaxer/zombies/combat/DamageService.java',
    'src/main/java/io/github/tirededmaxer/zombies/match/ArenaCombatServices.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitPrisonSkills.java',
    'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitArenaPresentation.java']]
inputs=list(dict.fromkeys(inputs+sorted((ROOT/'src/main/java').rglob('*.java'))))
(out/'arena-source-hashes.json').write_text(json.dumps([dict(path=str(f.relative_to(ROOT)),sha256=hashlib.sha256(f.read_bytes()).hexdigest())for f in inputs],indent=2)+'\n')
(out/'arena-artifact-hashes.json').write_text(json.dumps([dict(path=str(f.relative_to(out)),sha256=hashlib.sha256(f.read_bytes()).hexdigest())for f in [candidate,plugins/'ProtocolLib.jar',plugins/'PrisonArenaProbe.jar',out/'arena-host.json',out/'server.properties']+preference_files],indent=2)+'\n')
print(out)

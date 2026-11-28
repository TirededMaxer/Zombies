#!/usr/bin/env python3
"""Check the shaded artifact, packaged definitions and existing regression results."""
import argparse,hashlib,json,struct,subprocess,zipfile,xml.etree.ElementTree as ET
from pathlib import Path
R=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser()
parser.add_argument('--jar',default='target/zombies-0.1.0-SNAPSHOT.jar')
parser.add_argument('--compile-only',action='store_true',help='Check the artifact without claiming an executed regression suite')
args=parser.parse_args();jar=R/args.jar
issues=[]
with zipfile.ZipFile(jar) as z:
 names=z.namelist();classes=[n for n in names if n.endswith('.class')];versions={n:struct.unpack('>H',z.read(n)[6:8])[0] for n in classes}
 if any(v>52 for v in versions.values()):issues.append('Non-Java-8 class in artifact')
 for forbidden in ['org/bukkit/','net/minecraft/','com/mojang/','org/junit/','com/google/gson/','org/hamcrest/','com/comphenix/']:
  if any(n.startswith(forbidden) for n in names):issues.append('Bundled forbidden dependency '+forbidden)
 catalog=json.loads(z.read('map-catalog.json'))
 world_roots={'dead_end_v1':'docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9',
              'bad_blood_v1':'docs/implementation-kit/bad-blood/worlds/BadBlood-1.8.9'}
 for map_entry in catalog['maps']:
  manifest=json.loads(z.read(map_entry['manifest']))
  for f in manifest['files']:
   if hashlib.sha256(z.read(f['path'])).hexdigest()!=f['sha256']:issues.append('Packaged hash mismatch '+f['path'])
  template=json.loads(z.read(map_entry['templateManifest']))
  for f in template['files']:
   raw=(R/world_roots[map_entry['id']]/f['path']).read_bytes()
   if len(raw)!=f['bytes'] or hashlib.sha256(raw).hexdigest()!=f['sha256']:issues.append('Companion map hash mismatch '+map_entry['id']+'/'+f['path'])
  if any(n.startswith(map_entry['templatePath']+'/') for n in names):issues.append('Map must be manually installed, not bundled: '+map_entry['id'])
 if len([n for n in names if n.startswith('profile/data/') and n.endswith('.json')])!=27:issues.append('Profile input count')
 if not any(n.startswith('io/github/tirededmaxer/zombies/internal/gson/') for n in names):issues.append('Relocated Gson missing')
 if 'softdepend: [ProtocolLib]' not in z.read('plugin.yml').decode().splitlines():issues.append('ProtocolLib gameplay load-order dependency missing')
result=subprocess.run(['java','-cp',str(jar),'io.github.tirededmaxer.zombies.definition.ProfileCheck'],capture_output=True,text=True)
if result.returncode:issues.append('Packaged compiler failed: '+result.stderr)
suites=[] if args.compile_only else [ET.parse(p).getroot() for p in sorted((R/'target/surefire-reports').glob('TEST-*.xml'))]
tests=sum(int(s.get('tests',0)) for s in suites);failures=sum(int(s.get('failures',0))+int(s.get('errors',0)) for s in suites);skipped=sum(int(s.get('skipped',0)) for s in suites)
if not args.compile_only and (tests==0 or failures or skipped):issues.append('Missing or unsuccessful domain test results')
test_java_versions=sorted({p.get('value') for s in suites for p in s.findall('./properties/property') if p.get('name')=='java.version'})
report={'status':'passed' if not issues else 'failed','artifact':str(jar.relative_to(R)),'sha256':hashlib.sha256(jar.read_bytes()).hexdigest(),'packaged_profile':result.stdout.strip(),'tests':tests,'failures':failures,'skipped':skipped,'test_suites':[{'name':s.get('name'),'tests':int(s.get('tests',0)),'failures':int(s.get('failures',0))+int(s.get('errors',0))} for s in suites],'class_count':len(classes),'highest_class_version':max(versions.values()),'issues':issues,'scope':'Java8 shaded artifact, adopted data and companion map fingerprints, Gson relocation and packaged definition compilation. Runtime evidence is recorded separately in build/runtime-verification.json.','minecraft_executed':False,'goal_complete':False}
report['tests_executed']=False
report['regression_results_loaded']=bool(suites)
if args.compile_only: report['scope'] += ' Compilation-only check.'
else: report['scope'] += ' Includes existing automated regression results.'
report['test_java_versions']=test_java_versions
(R/'build/verification.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(report,ensure_ascii=False,indent=2));raise SystemExit(bool(issues))

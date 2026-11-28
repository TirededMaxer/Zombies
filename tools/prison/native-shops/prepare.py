"""Prepare an isolated read-only native geometry check for all32shop interactions."""
from pathlib import Path
import argparse,hashlib,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[3]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output',required=True);args=p.parse_args()
subprocess.run(['python3',str(ROOT/'tools/prison/native-survey/prepare.py'),'--output',args.output,'--prepared','--scene'],check=True)
out=ROOT/'build/prison'/args.output;source=Path(__file__).with_name('PrisonShopSurvey.java');classes=out/'shop-classes';classes.mkdir();jar=out/'plugins/PrisonMapSurvey.jar'
subprocess.run(['/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/javac','-source','8','-target','8','-encoding','UTF-8','-cp',str(jar)+':'+str(out/'spigot-1.8.8.jar'),'-d',str(classes),str(source)],check=True)
temp=jar.with_suffix('.replacement.jar')
with zipfile.ZipFile(jar)as old,zipfile.ZipFile(temp,'w',zipfile.ZIP_DEFLATED)as new:
    for entry in old.infolist():
        if entry.filename!='plugin.yml':new.writestr(entry,old.read(entry.filename))
    new.writestr('plugin.yml','name: PrisonShopSurvey\nversion: 1\nmain: PrisonShopSurvey\n')
    for f in classes.rglob('*.class'):new.write(f,str(f.relative_to(classes)))
temp.replace(jar)
spatial=ROOT/'docs/implementation-kit/prison/data/spatial-adopted.json';(out/'spatial-candidate.json').write_text(spatial.read_text())
inputs=[Path(__file__),source,spatial,ROOT/'docs/research/prison/extracted/map-interaction-bindings.json',ROOT/'tools/prison/build-shop-bindings.py',
    ROOT/'src/main/java/io/github/tirededmaxer/zombies/combat/RayQuery.java',ROOT/'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/BukkitCollisionWorld.java']
hashes=json.loads((out/'probe-source-hashes.json').read_text());hashes +=[dict(path=str(f.relative_to(ROOT)),sha256=hashlib.sha256(f.read_bytes()).hexdigest())for f in inputs]
(out/'probe-source-hashes.json').write_text(json.dumps(hashes,indent=2)+'\n');(out/'probe-jar-sha256.txt').write_text(hashlib.sha256(jar.read_bytes()).hexdigest()+'\n')
print(out)

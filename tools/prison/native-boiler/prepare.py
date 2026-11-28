"""Prepare a disposable native candidate switch/Blaze-site/flood probe, without the main server."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import zipfile
ROOT=Path(__file__).resolve().parents[3]
parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--output',required=True);args=parser.parse_args()
subprocess.run(['python3',str(ROOT/'tools/prison/native-survey/prepare.py'),'--output',args.output,'--prepared','--scene'],check=True)
out=ROOT/'build/prison'/args.output
source=Path(__file__).with_name('PrisonBoilerSurvey.java');classes=out/'boiler-classes';classes.mkdir()
java='/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/javac'
jar=out/'plugins/PrisonMapSurvey.jar'
subprocess.run([java,'-source','8','-target','8','-encoding','UTF-8','-cp',str(jar)+':'+str(out/'spigot-1.8.8.jar'),'-d',str(classes),str(source)],check=True)
temp=jar.with_suffix('.replacement.jar')
with zipfile.ZipFile(jar) as old,zipfile.ZipFile(temp,'w',zipfile.ZIP_DEFLATED) as new:
    for entry in old.infolist():
        if entry.filename!='plugin.yml':new.writestr(entry,old.read(entry.filename))
    new.writestr('plugin.yml','name: PrisonBoilerSurvey\nversion: 1\nmain: PrisonBoilerSurvey\n')
    for p in classes.rglob('*.class'):new.write(p,str(p.relative_to(classes)))
temp.replace(jar)
candidate=ROOT/'docs/implementation-kit/prison/data/prison-boiler-candidate.json'
(out/'boiler-candidate.json').write_text(candidate.read_text())
inputs=[Path(__file__),source,candidate]
inputs += [ROOT/'src/main/java/io/github/tirededmaxer/zombies'/p for p in [
    'definition/PrisonBoilerContent.java','world/PrisonBoilerAccess.java','world/PrisonFlood.java',
    'platform/v1_8_R3/BukkitPrisonBoiler.java','platform/v1_8_R3/BukkitArenaInput.java','platform/v1_8_R3/BukkitEconomyPort.java']]
hashes=json.loads((out/'probe-source-hashes.json').read_text())
hashes += [dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in inputs]
(out/'probe-source-hashes.json').write_text(json.dumps(hashes,indent=2)+'\n')
(out/'probe-jar-sha256.txt').write_text(hashlib.sha256(jar.read_bytes()).hexdigest()+'\n')
print(out)

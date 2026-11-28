"""Convert a newly prepared private arena host into a manually inspected macOS visual host."""
from pathlib import Path
import argparse,hashlib,json,subprocess,zipfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output',default='native-visual-macos-v1');a=p.parse_args();assert a.output.replace('-','').isalnum()
ROOT=Path(__file__).resolve().parents[3];out=ROOT/'build/prison'/a.output
assert out.is_dir()and not(out/'plugins/PrisonVisualHost.jar').exists()
classes=out/'visual-host-classes';classes.mkdir(exist_ok=True)
java='/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/'
source=Path(__file__).with_name('PrisonVisualHost.java');candidate=out/'plugins/ZombiesCandidate.jar'
subprocess.run([java+'javac','-source','8','-target','8','-encoding','UTF-8','-cp',str(candidate)+':'+str(out/'spigot-1.8.8.jar'),'-d',str(classes),str(source)],check=True)
(out/'prepared-artifacts').mkdir();(out/'plugins/PrisonArenaProbe.jar').rename(out/'prepared-artifacts/PrisonArenaProbe.jar')
with zipfile.ZipFile(out/'plugins/PrisonVisualHost.jar','w',zipfile.ZIP_DEFLATED)as jar:
    jar.writestr('plugin.yml','name: PrisonVisualHost\nversion: 1\nmain: PrisonVisualHost\ndepend: [Zombies]\n')
    for f in classes.rglob('*.class'):jar.write(f,str(f.relative_to(classes)))
inputs=[source,Path(__file__),candidate,out/'plugins/ProtocolLib.jar',out/'plugins/PrisonVisualHost.jar',out/'server.properties']
(out/'visual-host-input-hashes.json').write_text(json.dumps([dict(path=str(f.relative_to(ROOT)),sha256=hashlib.sha256(f.read_bytes()).hexdigest())for f in inputs],indent=2)+'\n')
(out/'visual-workbench-sites.json').write_text(json.dumps(json.loads((ROOT/'docs/research/prison/extracted/native-workbench-result.json').read_text())['observations'],indent=2)+'\n')
print('Private visual host prepared; no server launched')

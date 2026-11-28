"""Launch the isolated native macOS 1.8.9 client using the recovered successful runtime."""
from pathlib import Path
import argparse,hashlib,json,subprocess,uuid
ROOT=Path(__file__).resolve().parents[3]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--runtime-only',action='store_true');p.add_argument('--assist',action='store_true');p.add_argument('--arm64',action='store_true');a=p.parse_args()
out=ROOT/'build/prison/mac-client-1.8.9';d=json.loads((out/('prepared-arm64.json'if a.arm64 else'prepared.json')).read_text())
assert d['platform']==('macOS-arm64'if a.arm64 else'macOS-x86_64-Rosetta')
for row in d['inputs']:
    path=out/row['path'];assert path.is_relative_to(out)and hashlib.new(row['algorithm'],path.read_bytes()).hexdigest()==row['hash'],path
command=[d['java']]
if a.assist:
    control=out/'control';classes=control/'classes';classes.mkdir(parents=True,exist_ok=True)
    compiler='/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/'
    gson=next((out/'libraries/com/google/code/gson/gson').glob('*/*.jar'))
    source=Path(__file__).with_name('ClientAssist.java')
    subprocess.run([compiler+'javac','-source','8','-target','8','-encoding','UTF-8','-cp',str(gson),'-d',str(classes),str(source)],check=True)
    manifest=control/'manifest.mf';manifest.write_text('Manifest-Version: 1.0\nPremain-Class: org.codex.prisonassist.ClientAssist\n\n')
    subprocess.run([compiler+'jar','cfm',str(control/'assist.jar'),str(manifest),'-C',str(classes),'org'],check=True)
    command+=['-javaagent:'+str(control/'assist.jar')+'='+str(control)]
if a.runtime_only:command+=['-version']
else:
    identity=str(uuid.UUID(bytes=hashlib.md5(b'OfflinePlayer:PrisonVisual').digest(),version=3))
    command+=([]if a.arm64 else['-XstartOnFirstThread','-Djava.awt.headless=true'])
    command+=['-Xms256m','-Xmx1024m','-Xdock:name=Prison 1.8.9','-Djava.library.path='+d['natives'],*d['logargs'],'-cp',':'.join(d['classpath']),d['main_class'],
        '--username','PrisonVisual','--version','1.8.9','--gameDir',d['game'],'--assetsDir',d['assets'],'--assetIndex',d['asset_index'],
        '--uuid',identity,'--accessToken','0','--userProperties','{}','--userType','legacy','--width','1280','--height','720']
    (out/'launch-arguments.json').write_text(json.dumps(command,indent=2)+'\n')
raise SystemExit(subprocess.run(command,cwd=out).returncode)

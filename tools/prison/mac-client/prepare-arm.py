"""Recover the newer successful ARM Java8/LWJGL2.9.4 environment from the October20 run."""
from pathlib import Path
import hashlib,json,shutil,urllib.request,zipfile
ROOT=Path(__file__).resolve().parents[3];out=ROOT/'build/prison/mac-client-1.8.9'
d=json.loads((out/'prepared.json').read_text());version=json.loads((out/'version.json').read_text())
inputs=list(d['inputs']);replacement={}
for library in version['libraries']:
    if library['name']not in ['org.lwjgl.lwjgl:lwjgl:2.9.4-nightly-20150209','org.lwjgl.lwjgl:lwjgl_util:2.9.4-nightly-20150209']:continue
    spec=library['downloads']['artifact'];path=out/'libraries'/spec['path'];path.parent.mkdir(parents=True,exist_ok=True)
    with urllib.request.urlopen(spec['url'],timeout=45)as response:data=response.read()
    assert hashlib.sha1(data).hexdigest()==spec['sha1'];path.write_bytes(data)
    replacement['lwjgl_util'if':lwjgl_util:'in library['name']else'lwjgl']=str(path)
    inputs.append(dict(path=str(path.relative_to(out)),algorithm='sha1',hash=spec['sha1'],url=spec['url'],source='official_download'))
url='https://api.github.com/repos/MinecraftMachina/lwjgl/releases/tags/2.9.4-20150209-mmachina.2'
with urllib.request.urlopen(url,timeout=45)as response:release=json.load(response)
asset=next(a for a in release['assets']if a['name']=='lwjgl-platform-2.9.4-nightly-20150209-natives-osx.jar')
archive=out/'libraries'/asset['name']
with urllib.request.urlopen(asset['browser_download_url'],timeout=45)as response:data=response.read()
archive.write_bytes(data);digest=hashlib.sha256(data).hexdigest()
if asset.get('digest'):assert asset['digest']=='sha256:'+digest
inputs.append(dict(path=str(archive.relative_to(out)),algorithm='sha256',hash=digest,url=asset['browser_download_url'],source='author_release_same_as_previous_success'))
natives=out/'natives-arm64';natives.mkdir(exist_ok=True)
with zipfile.ZipFile(archive)as jar:
    for name in jar.namelist():
        if name.endswith(('.dylib','.jnilib')):
            path=natives/Path(name).name;path.write_bytes(jar.read(name))
            inputs.append(dict(path=str(path.relative_to(out)),algorithm='sha256',hash=hashlib.sha256(path.read_bytes()).hexdigest(),url=asset['browser_download_url'],source='author_native_extraction'))
d['classpath']=[replacement['lwjgl_util']if'/lwjgl_util/2.9.2-'in path else replacement['lwjgl']if'/lwjgl/2.9.2-'in path else path for path in d['classpath']]
d.update(platform='macOS-arm64',java='/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/java',natives=str(natives),inputs=inputs,previous_success_evidence='docs/research/vanilla-bossbar-2026-10-20/README.md; original chat October20 vanilla launch with ARM Java8 and LWJGL2.9.4')
d['java_executable_sha256']=hashlib.sha256(Path(d['java']).read_bytes()).hexdigest()
(out/'prepared-arm64.json').write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(status='prepared_not_launched',platform=d['platform'],native_files=[f.name for f in natives.iterdir()],native_release_sha256=digest)))

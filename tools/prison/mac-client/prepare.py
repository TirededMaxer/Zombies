"""Prepare the previously successful native macOS x86_64 vanilla 1.8.9 environment."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import argparse,hashlib,http.client,json,os,re,shutil,tarfile,time,urllib.request,zipfile

ROOT=Path(__file__).resolve().parents[3]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--resume',action='store_true');a=p.parse_args()
out=ROOT/'build/prison/mac-client-1.8.9';cache=Path('/Users/mac/Library/Application Support/minecraft')
assert not out.exists()or a.resume
out.mkdir(parents=True,exist_ok=a.resume);inputs=[]
def fetch(url):
    for attempt in range(4):
        try:
            with urllib.request.urlopen(url,timeout=45)as response:return response.read()
        except (OSError,http.client.HTTPException):
            if attempt==3:raise
            time.sleep(attempt+1)
def digest(data,algorithm='sha1'):return hashlib.new(algorithm,data).hexdigest()
def obtain(spec,destination,existing=None,algorithm='sha1'):
    wanted=spec['sha1'if algorithm=='sha1'else'sha256'];source='official_download'
    if destination.is_file()and digest(destination.read_bytes(),algorithm)==wanted:
        data=destination.read_bytes();source='verified_resume'
    elif existing and existing.is_file()and digest(existing.read_bytes(),algorithm)==wanted:
        data=existing.read_bytes();source='verified_local_cache'
    else:data=fetch(spec['url'])
    assert digest(data,algorithm)==wanted,destination
    destination.parent.mkdir(parents=True,exist_ok=True);destination.write_bytes(data)
    inputs.append(dict(path=str(destination.relative_to(out)),algorithm=algorithm,hash=wanted,url=spec['url'],source=source))
    return destination
manifest_url='https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'
index=json.loads(fetch(manifest_url));entry=next(v for v in index['versions']if v['id']=='1.8.9')
raw=fetch(entry['url']);assert digest(raw)==entry['sha1'];version=json.loads(raw);(out/'version.json').write_bytes(raw)
client=obtain(version['downloads']['client'],out/'client.jar',cache/'versions/1.8.9/1.8.9.jar')
assert digest(client.read_bytes())=='3870888a6c3d349d3771a3e9d16c9bf5e076b908'
classpath=[];archives=[]
for library in version['libraries']:
    allowed=not library.get('rules')
    for rule in library.get('rules',[]):
        condition=rule.get('os',{})
        if condition.get('name','osx')!='osx':continue
        if condition.get('arch')and not re.search(condition['arch'],'x86_64'):continue
        if condition.get('version')and not re.search(condition['version'],os.uname().release):continue
        allowed=rule['action']=='allow'
    if not allowed:continue
    downloads=library['downloads']
    if'artifact'in downloads:
        spec=downloads['artifact'];path=Path(spec['path']);assert not path.is_absolute()and'..'not in path.parts
        classpath.append(obtain(spec,out/'libraries'/path,cache/'libraries'/path))
    if'osx'in library.get('natives',{}):
        spec=downloads['classifiers'][library['natives']['osx'].replace('${arch}','64')];path=Path(spec['path'])
        assert not path.is_absolute()and'..'not in path.parts
        archives.append(obtain(spec,out/'libraries'/path,cache/'libraries'/path))
natives=out/'natives';natives.mkdir(exist_ok=True)
for archive in archives:
    with zipfile.ZipFile(archive)as jar:
        for name in jar.namelist():
            path=Path(name);assert not path.is_absolute()and'..'not in path.parts
            if name.startswith('META-INF/')or name.endswith('/'):continue
            target=natives/path.name;target.write_bytes(jar.read(name))
asset_spec=version['assetIndex'];asset_raw=fetch(asset_spec['url']);assert digest(asset_raw)==asset_spec['sha1']
destination=out/'assets/indexes'/(asset_spec['id']+'.json');destination.parent.mkdir(parents=True,exist_ok=True);destination.write_bytes(asset_raw)
assets=sorted({v['hash']for v in json.loads(asset_raw)['objects'].values()})
def asset(value):
    assert re.fullmatch('[0-9a-f]{40}',value)
    return obtain(dict(sha1=value,url='https://resources.download.minecraft.net/'+value[:2]+'/'+value),out/'assets/objects'/value[:2]/value,cache/'assets/objects'/value[:2]/value)
with ThreadPoolExecutor(max_workers=6)as pool:list(pool.map(asset,assets))
print('Verified assets:',len(assets),flush=True)
logging=version.get('logging',{}).get('client');logargs=[]
if logging:
    spec=logging['file'];path=obtain(spec,out/'assets/log_configs'/spec['id'])
    logargs=[logging['argument'].replace('${path}',str(path))]
runtime_url='https://corretto.aws/downloads/resources/8.504.04.1/amazon-corretto-8.504.04.1-macosx-x64.tar.gz'
runtime_sha='8f8fc4975487ab9cf636c826942fff65cc56b0a91bdc5a2bd91a3d8849e7a3f4'
archive=obtain(dict(url=runtime_url,sha256=runtime_sha),out/'java8-x64.tar.gz',algorithm='sha256')
with tarfile.open(archive)as tar:
    for member in tar.getmembers():
        path=Path(member.name);assert not path.is_absolute()and'..'not in path.parts
    tar.extractall(out/'runtime',filter='data')
java=next((out/'runtime').glob('**/Contents/Home/bin/java'))
game=out/'game';game.mkdir(exist_ok=True)
(game/'options.txt').write_text('lang:en_US\nguiScale:2\nrenderDistance:6\nmaxFps:60\nfancyGraphics:false\nclouds:false\nmipmapLevels:0\nfullscreen:false\npauseOnLostFocus:false\n')
prepared=dict(status='prepared_not_launched',platform='macOS-x86_64-Rosetta',version='1.8.9',java=str(java),main_class=version['mainClass'],classpath=[str(client)]+[str(f)for f in classpath],natives=str(natives),game=str(game),assets=str(out/'assets'),asset_index=asset_spec['id'],asset_count=len(assets),logargs=logargs,metadata_source=entry['url'],runtime_version='Corretto8.504.04.1',previous_success_evidence='build/runtime-verification.json#/graphical_client_environment',inputs=sorted(inputs,key=lambda e:e['path']))
(out/'prepared.json').write_text(json.dumps(prepared,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(status=prepared['status'],java=str(java),assets=len(assets),libraries=len(classpath))),flush=True)

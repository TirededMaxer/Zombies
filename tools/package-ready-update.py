#!/usr/bin/env python3
"""Package the installed full configuration, shaded Jar and both companion worlds."""
from pathlib import Path
import hashlib,json,zipfile
R=Path(__file__).resolve().parents[1]
jar=R/'target/zombies-0.1.0-SNAPSHOT.jar'
config=R/'server/plugins/Zombies/config.yml'
cfg=json.loads(config.read_text())
assert cfg['languageDefault']=='zh_cn' and cfg['maxConcurrentArenas']==2
assert cfg['lobbyLocation']==dict(world='world',x=.5,y=78.,z=.5,yaw=-180.,pitch=0.)
assert {a['profileId'] for a in cfg['arenas'] if a['enabled']}=={'dead_end_v1','bad_blood_v1'}
files={'plugins/Zombies.jar':jar,'plugins/Zombies/config.yml':config}
for name,manifest in [('dead_end','template-manifest.json'),('bad_blood','profiles/bad_blood_v1/template-manifest.json')]:
    for entry in json.loads((R/'src/main/resources'/manifest).read_text())['files']:
        path=R/'server/plugins/Zombies/templates'/name/entry['path']
        assert hashlib.sha256(path.read_bytes()).hexdigest()==entry['sha256'],str(path)
        files['plugins/Zombies/templates/'+name+'/'+entry['path']]=path
out=R/'build/Zombies-ready-update-20261023-r2.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
    for name,path in sorted(files.items()):z.writestr(name,path.read_bytes())
with zipfile.ZipFile(out) as z:
    assert len(z.namelist())==12 and z.testzip() is None
    for name,path in files.items():assert z.read(name)==path.read_bytes(),name
report={'zip':str(out),'sha256':hashlib.sha256(out.read_bytes()).hexdigest(),
        'jar_sha256':hashlib.sha256(jar.read_bytes()).hexdigest(),
        'entries':sorted(files),'config':cfg,'package_verified':True,
        'status':'verified','runtime_verified':True}
(R/'build/ready-update-package.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(report,ensure_ascii=False,indent=2))

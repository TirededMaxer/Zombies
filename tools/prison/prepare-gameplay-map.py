"""Remove only measured author helpers from the downloaded Prison template.

Keep the downloaded ZIP untouched. Preserve every gameplay block, saved model
pose/equipment and tile payload; do not construct replacement buildings.
"""
import collections
import csv
import gzip
import hashlib
import importlib.util
import json
from pathlib import Path
import zipfile

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'docs/research/prison/assets/Prison.zip'
OUT=ROOT/'docs/implementation-kit/prison/worlds/Prison-1.8.9'
EVIDENCE=ROOT/'docs/research/prison/extracted'
spec=importlib.util.spec_from_file_location('legacy_nbt',ROOT/'docs/implementation-kit/working-profile/scripts/convert-map.py')
n=importlib.util.module_from_spec(spec);spec.loader.exec_module(n)
assert n.hashdata(SOURCE.read_bytes())=='43bbf131933d77096cf1ba624d75455d3248c5df03d0298be1187c74e2b0eb50'
T=n.Tag

def helper_block(p,bid):
    x,y,z=p
    if y in (30,38,46):
        assert bid in (95,35), (p,bid)
        return True
    if y in (31,39,47):
        assert bid==63, (p,bid)
        return True
    return -5<=x<=29 and 56<=y<=58 and -26<=z<=-23

removed=[];removed_entities=[];removed_tiles=[];expected={};expected_entities=[];expected_tiles=[]
source_blocks=collections.Counter();regions={};chunks=[]
with zipfile.ZipFile(SOURCE) as archive:
    for filename in sorted(archive.namelist()):
        if not filename.endswith('.mca'):
            continue
        raw=archive.read(filename);output={}
        for i in range(1024):
            row=n.loadchunk(raw,i)
            if not row:
                continue
            name,root=row;c=root.v['Level'].v;cx,cz=n.val(c,'xPos'),n.val(c,'zPos')
            for section in n.members(c,'Sections'):
                s=section.v;blocks=bytearray(s['Blocks'].v);data=bytearray(s['Data'].v)
                assert not any(n.val(s,'Add',b'')), 'Unexpected extended block IDs'
                for j,bid in enumerate(blocks):
                    if not bid:
                        continue
                    p=(cx*16+(j&15),n.val(s,'Y')*16+(j>>8),cz*16+((j>>4)&15))
                    state=bid,n.nib(data,j);source_blocks['total']+=1
                    if helper_block(p,bid):
                        removed.append(dict(position=list(p),id=bid,data=state[1],
                                            reason='author_floor_plan' if p[1]<50 else 'author_model_sample'))
                        blocks[j]=0;data[j//2]&=~(15<<(4*(j%2)))
                    else:
                        expected[p]=state
                s['Blocks']=T(7,bytes(blocks));s['Data']=T(7,bytes(data))
            entities=[]
            for e in n.members(c,'Entities'):
                x,y,z=[p.v for p in n.members(e.v,'Pos')]
                if -5<=x<=30 and 55<=y<=58 and -26<=z<=-23:
                    assert n.val(e.v,'id')=='ArmorStand'
                    removed_entities.append([x,y,z])
                else:
                    expected_entities.append(n.encode('',e));entities.append(e)
            c['Entities']=T(9,(10,entities))
            removed_positions={tuple(b['position']) for b in removed}
            tiles=[]
            for tile in n.members(c,'TileEntities'):
                tv=tile.v;p=(n.val(tv,'x'),n.val(tv,'y'),n.val(tv,'z'))
                if p in removed_positions:
                    removed_tiles.append(dict(position=list(p),id=n.val(tv,'id')))
                else:
                    expected_tiles.append(n.encode('',tile));tiles.append(tile)
            c['TileEntities']=T(9,(10,tiles))
            # Lighting is calculated from the prepared world, without altering terrain states.
            c['LightPopulated']=T(1,0)
            output[i]=n.encode(name,root)
            chunks.append(dict(chunk=[cx,cz],block_state_sha256=n.signature(c)))
        regions[Path(filename).name]=output
    level_name,level=n.Reader(gzip.decompress(archive.read('Prison/level.dat'))).root();d=level.v['Data'].v
    assert (76,71.0,0) in {(int(r['x']),float(r['y']),int(r['z']))
                          for r in csv.DictReader((ROOT/'build/prison/native-map-survey/native-floor.csv').open())}
    d.update(LevelName=T(8,'Prison 1.8.9'),GameType=T(3,2),SpawnX=T(3,76),SpawnY=T(3,71),SpawnZ=T(3,0),
             generatorName=T(8,'flat'),generatorVersion=T(3,0),generatorOptions=T(8,'3;0;1;'),
             Time=T(4,6000),DayTime=T(4,6000),initialized=T(1,1))
    d['GameRules']=T(10,{k:T(8,v) for k,v in dict(doMobSpawning='false',doDaylightCycle='false',
        doFireTick='false',randomTickSpeed='0',mobGriefing='false',keepInventory='true',
        commandBlockOutput='false').items()})

assert len(removed)==2236 and len(removed_entities)==26 and len(removed_tiles)==30
assert len(expected)==343059 and len(expected_entities)==96 and len(expected_tiles)==960
(OUT/'region').mkdir(parents=True,exist_ok=True)
(OUT/'level.dat').write_bytes(gzip.compress(n.encode(level_name,level),mtime=0))
for filename,cs in regions.items():
    (OUT/'region'/filename).write_bytes(n.write_region(cs))

# Read back every block/entity/tile from the emitted world, independent of the
# source iteration. All remaining NBT model and tile payloads must be byte-identical.
actual={};actual_entities=[];actual_tiles=[];read_chunks=[]
for path in sorted((OUT/'region').glob('*.mca')):
    raw=path.read_bytes()
    for i in range(1024):
        row=n.loadchunk(raw,i)
        if not row:
            continue
        name,root=row;c=root.v['Level'].v;cx,cz=n.val(c,'xPos'),n.val(c,'zPos')
        assert n.encode(*n.Reader(n.encode(name,root)).root())==n.encode(name,root)
        read_chunks.append(dict(chunk=[cx,cz],block_state_sha256=n.signature(c)))
        for section in n.members(c,'Sections'):
            s=section.v
            for j,bid in enumerate(s['Blocks'].v):
                if bid:
                    p=(cx*16+(j&15),n.val(s,'Y')*16+(j>>8),cz*16+((j>>4)&15))
                    assert p not in actual;actual[p]=bid,n.nib(s['Data'].v,j)
        actual_entities.extend(n.encode('',e) for e in n.members(c,'Entities'))
        actual_tiles.extend(n.encode('',t) for t in n.members(c,'TileEntities'))
assert actual==expected
assert sorted(actual_entities)==sorted(expected_entities)
assert sorted(actual_tiles)==sorted(expected_tiles)
assert sorted(read_chunks,key=lambda c:c['chunk'])==sorted(chunks,key=lambda c:c['chunk'])
files=[dict(path=str(p.relative_to(OUT)),bytes=p.stat().st_size,sha256=n.hashdata(p.read_bytes()))
       for p in sorted(OUT.rglob('*')) if p.is_file()]
assert len(files)==5
n.jsonsave(OUT.parents[1]/'template-manifest.json',dict(schemaVersion=1,templateId='prison_v1',files=files))
n.jsonsave(EVIDENCE/'gameplay-map-removals.json',dict(blocks=removed,entities=removed_entities,tiles=removed_tiles))
report=dict(status='gameplay_template_offline_preparation_passed',source_archive_sha256=n.hashdata(SOURCE.read_bytes()),
    no_buildings_reconstructed=True,source_block_count=source_blocks['total'],remaining_blocks=len(actual),
    removed_author_blocks=len(removed),removed_author_entities=len(removed_entities),removed_author_tiles=len(removed_tiles),
    preserved_entities=len(actual_entities),preserved_tiles=len(actual_tiles),
    every_other_block_state_identical=True,all_remaining_entity_and_tile_nbt_identical=True,
    chunks=len(chunks),files=files,world_spawn=[76,71,0],
    world_spawn_scope='Safe template fallback in Cell Block, not a claim about original player seats.',
    native_loaded=False,client_validated=False,released=False)
n.jsonsave(EVIDENCE/'gameplay-map-preparation.json',report)
print(json.dumps({k:v for k,v in report.items() if k!='files'},ensure_ascii=False))

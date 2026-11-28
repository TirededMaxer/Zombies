"""Bind retained native measurements to their exact input world hashes."""
import csv
import gzip
import hashlib
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'docs/research/prison/extracted'
RAW=ROOT/'build/prison/native-map-survey'
PREPARED=ROOT/'build/prison/native-prepared-map-survey'
WINDOWS=ROOT/'build/prison/native-window-survey-throats'

def read(path):
    return json.loads(path.read_text())

def save(path,data):
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')

def hashes(rows):
    return {r['path']:r['sha256'] for r in rows}

source=read(E/'downloaded-map-audit.json')
prepared=read(E/'gameplay-map-preparation.json')
assert hashes(read(RAW/'input-world-hashes.json'))==hashes(source['files'])
assert hashes(read(WINDOWS/'input-world-hashes.json'))==hashes(source['files'])
assert hashes(read(PREPARED/'input-world-hashes.json'))==hashes(prepared['files'])
world=ROOT/'docs/implementation-kit/prison/worlds/Prison-1.8.9'
for row in prepared['files']:
    assert hashlib.sha256((world/row['path']).read_bytes()).hexdigest()==row['sha256']
for folder in (RAW,PREPARED,WINDOWS):
    assert not (folder/'native-survey-failed.txt').exists()
    log=(folder/'logs/latest.log').read_text()
    assert 'Stopping server' in log and 'Saving chunks' in log
    assert 'ERROR' not in log and 'Exception' not in log

def floors(folder):
    return {(int(r['x']),float(r['y']),int(r['z'])):r['tall_safe']
            for r in csv.DictReader((folder/'native-floor.csv').open())}

old,new=floors(RAW),floors(PREPARED)
lost=set(old)-set(new);added=set(new)-set(old)
assert len(lost)==1 and not added,(lost,added)
assert all(-5<=x<=29 and -26<=z<=-23 and y<=59 for x,y,z in lost)
assert all(old[p]==new[p] for p in new)

def blocks(folder):
    return {(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data']))
            for r in csv.DictReader((folder/'native-blocks.csv').open())}

old_blocks,new_blocks=blocks(RAW),blocks(PREPARED)
changes={p:(old_blocks.get(p,(0,0)),new_blocks.get(p,(0,0)))
         for p in old_blocks.keys()|new_blocks.keys()
         if old_blocks.get(p,(0,0))!=new_blocks.get(p,(0,0))}
removed={tuple(r['position']) for r in read(E/'gameplay-map-removals.json')['blocks']}
assert len(changes)==5
assert all(p in removed and after==(0,0) for p,(before,after) in changes.items())

window_report=read(WINDOWS/'native-window-result.json')
assert window_report['window_count']==len(window_report['windows'])==62
assert all(w['original_boards_restored'] for w in window_report['windows'])
totals={}
for kind in ('player','adult','tall'):
    for scope in ('crossing','throat'):
        passed=[w['id'] for w in window_report['windows']
                if any(pair[kind+'_'+scope+'_clear'] for pair in w['supported_side_pairs'])]
        totals[kind+'_'+scope]=len(passed)
        assert len(passed)==(61 if scope=='crossing' else 62)
        if scope=='crossing':
            assert {w['id'] for w in window_report['windows']}-set(passed)=={'window_48'}
save(E/'native-window-geometry.json',window_report)
geometry=read(E/'map-window-survey.json')
by_id={w['id']:w for w in window_report['windows']}
for window in geometry['windows']:
    window['native_opening_observations']=by_id[window['id']]
    if window['id']=='window_48':
        window['route_note']='Corridors window 4: opening is clear, but the inside low beam prevents a level crossing. Drop after clearing the sill; native movement still needs testing.'
geometry['native_opening_geometry_tested']=True
geometry['native_traversal_tested']=False
save(E/'map-window-survey.json',geometry)

native_result=read(PREPARED/'native-survey-result.json')
assert native_result['loaded_armor_stands']==prepared['preserved_entities']==96
assert native_result['floors']==len(new)==49256
assert (76,71.0,0) in new
prepared['native_loaded']=True
prepared['native_validation']='native-prepared-map-verification.json'
save(E/'gameplay-map-preparation.json',prepared)
for filename in ('native-floor.csv','native-blocks.csv'):
    (E/('prepared-'+filename+'.gz')).write_bytes(gzip.compress((PREPARED/filename).read_bytes(),mtime=0))
report=dict(status='prepared_world_native_load_and_geometry_preservation_passed',
            raw_floor_count=len(old),prepared_floor_count=len(new),
            removed_sample_only_floor=[list(p) for p in sorted(lost)],
            gameplay_floor_coordinates_and_tall_safety_unchanged=True,
            native_block_changes=[dict(position=list(p),before=list(a),after=list(b)) for p,(a,b) in sorted(changes.items())],
            result=native_result,window_geometry_counts=totals,
            window_route_exception='window_48 needs descent after the sill; full native movement is not yet tested.',
            input_world_hashes=read(PREPARED/'input-world-hashes.json'),
            probe_source_hashes=read(PREPARED/'probe-source-hashes.json'),
            native_gameplay_validated=False,client_validated=False,released=False)
save(E/'native-prepared-map-verification.json',report)
print(json.dumps({k:report[k] for k in ('status','raw_floor_count','prepared_floor_count',
                                       'removed_sample_only_floor','window_geometry_counts')},ensure_ascii=False))

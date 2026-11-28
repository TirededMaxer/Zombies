"""Measure Prison windows/pads from the downloaded map's native survey."""
import collections
import csv
import gzip
import hashlib
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
BASE=ROOT/'docs/research/prison/extracted'
NATIVE=ROOT/'build/prison/native-map-survey'

def save(name, value):
    (BASE/name).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n')

result=json.loads((NATIVE/'native-survey-result.json').read_text())
assert result['status']=='native_map_survey_passed'
blocks={(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data']))
        for r in csv.DictReader((NATIVE/'native-blocks.csv').open())}
floors={(int(r['x'])+.5,float(r['y']),int(r['z'])+.5):r['tall_safe']=='true'
        for r in csv.DictReader((NATIVE/'native-floor.csv').open())}
# Closed windows have precisely a 2x2 plane of oak lower slabs, above two stone
# sill slabs. Do not identify arbitrary furniture merely by proximity to anchors.
remaining={p for p,state in blocks.items() if state==(126,0)}
windows=[]
while remaining:
    seed=min(remaining);remaining.remove(seed);group={seed};queue=collections.deque([seed])
    while queue:
        p=queue.popleft()
        for axis in range(3):
            for direction in (-1,1):
                other=list(p);other[axis]+=direction;other=tuple(other)
                if other in remaining:
                    remaining.remove(other);group.add(other);queue.append(other)
    lo=[min(p[i] for p in group) for i in range(3)]
    hi=[max(p[i] for p in group) for i in range(3)]
    if len(group)!=4 or hi[1]-lo[1]!=1 or sorted(hi[i]-lo[i] for i in (0,2))!=[0,1]:
        continue
    sill=sorted((x,y-1,z) for x,y,z in group if y==lo[1])
    assert all(blocks.get(p)==(44,0) for p in sill), (lo,sill)
    windows.append(dict(id='window_%02d'%(len(windows)+1),
        lo=lo, hi=hi, center=[(lo[i]+hi[i]+1)/2 for i in range(3)],
        normal_axis=0 if lo[0]==hi[0] else 2,
        board_blocks=[dict(position=list(p),id=126,data=0) for p in sorted(group)],
        sill_blocks=[dict(position=list(p),id=44,data=0) for p in sill],
        source_anchor=None, source_room=None, source_ordinal=None,
        region_candidate=None, assignment='unassigned_physical_window'))
assert len(windows)==62
aliases={'Cell Blocks':'cell_block','Showers':'shower_room','???':'secret_room'}
def region(name):
    return aliases.get(name,name.lower().replace("'",'').replace(' ','_'))
references=json.loads((BASE/'downloaded-map-window-overlap.json').read_text())
rejected=[]
for reference in references:
    point=reference['source_anchor']
    if tuple(point) not in floors:
        rejected.append(dict(room=reference['room'],ordinal=reference['ordinal'],anchor=point,
            reason='No native supported/clear standing surface at this exact coordinate; not auto-assigned.'))
        continue
    distances=sorted(windows,key=lambda w:sum((point[i]-w['center'][i])**2 for i in range(3)))
    window=distances[0]
    assert window['source_anchor'] is None, ('ambiguous duplicate reference',reference)
    delta=[point[i]-window['center'][i] for i in range(3)]
    assert abs(delta[window['normal_axis']])>=.5 and sum(v*v for v in delta)<=41, (reference,window['lo'],delta)
    window.update(source_anchor=point,source_room=reference['room'],source_ordinal=reference['ordinal'],
                  region_candidate=region(reference['room']),assignment='community_anchor_and_measured_rectangle',
                  outside_sign=1 if delta[window['normal_axis']]>0 else -1,
                  source_anchor_native_safe=True)
unassigned=[w for w in windows if w['source_anchor'] is None]
assert len(rejected)==len(unassigned)==1
assert unassigned[0]['lo']==[66,66,-21]
unassigned[0].update(region_candidate='boiler_room',assignment='boiler_geometry_candidate_reference_mismatch')
save('map-window-survey.json',dict(status='native_geometry_measured_bindings_pending',windows=windows,
    rejected_references=rejected, window_count=62,source_matched_windows=61,
    board_count_per_window=4, board_total=248, native_traversal_tested=False,
    source_archive_sha256='43bbf131933d77096cf1ba624d75455d3248c5df03d0298be1187c74e2b0eb50'))

models=json.loads((BASE/'downloaded-map-model-survey.json').read_text())['teleporter_models']
pad_regions={(51.5,9.5):'shower_room',(55.5,22.5):'yard',(97.5,66.5):'the_courts',
             (119.5,8.5):'basement_corridor',(122.5,11.5):'corridors',(93.5,-17.5):'the_deep'}
pads=[]
for model in models:
    if model['role']!='map_pad':
        continue
    x,y,z=model['armor_stand_centroid']
    surfaces=[p for p in floors if p[0]==x and p[2]==z and y+1<=p[1]<=y+3]
    assert len(surfaces)==1,(x,y,z,surfaces)
    feet=surfaces[0];region_id=pad_regions[x,z]
    pads.append(dict(id='teleporter_'+region_id,region_id=region_id,
                     center_landing=list(feet),native_safe=True,native_tall_safe=floors[feet],
                     interaction_bounds_verified=False,passenger_bounds_verified=False,
                     saved_model_entities=model['entity_indices']))
assert len(pads)==6
save('map-teleporter-survey.json',dict(status='six_native_center_landings_measured',pads=pads,
    shared_passenger_radius=None,charge_ticks=None,native_transport_tested=False))
for name in ['native-floor.csv','native-blocks.csv']:
    data=(NATIVE/name).read_bytes()
    (BASE/(name+'.gz')).write_bytes(gzip.compress(data,mtime=0))
save('native-map-survey.json',dict(result=result,
    input_world_hashes=json.loads((NATIVE/'input-world-hashes.json').read_text()),
    outputs=[dict(file=name+'.gz',uncompressed_sha256=hashlib.sha256((NATIVE/name).read_bytes()).hexdigest())
             for name in ['native-floor.csv','native-blocks.csv']],
    scope='Real native block shapes and supported surfaces, including roofs and exterior terrain; '
          'not yet a player-area partition, mob route test or client acceptance.'))
print(json.dumps(dict(native_floors=len(floors),windows=len(windows),matched_windows=61,
                      rejected_anchors=rejected,teleporter_center_landings=len(pads)),ensure_ascii=False))

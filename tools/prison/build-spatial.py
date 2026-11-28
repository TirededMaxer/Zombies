"""Compile measured Prison regions and physical connections, not a new map."""
import collections
import csv
import hashlib
import json
import math
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
INPUT=Path(__file__).with_name('spatial-survey-input.json')
E=ROOT/'docs/research/prison/extracted'
OUT=ROOT/'docs/implementation-kit/prison/data'
NATIVE=ROOT/'build/prison/native-prepared-map-survey'
settings=json.loads(INPUT.read_text())
floors={(int(r['x']),float(r['y']),int(r['z']))
        for r in csv.DictReader((NATIVE/'native-floor.csv').open())}
blocks={(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data']))
        for r in csv.DictReader((NATIVE/'native-blocks.csv').open())}
by_column=collections.defaultdict(list)
for point in sorted(floors):
    by_column[point[0],point[2]].append(point)

# Closed source gates/windows split the actual supported surfaces into rooms.
# This adjacency is only a labelling aid; native movement remains a separate gate.
labels={};region_floors={}
for region in settings['regions']:
    seed=tuple(region['seed']);assert seed in floors,region
    assert seed not in labels, ('Two room seeds are connected while source gates are closed',region)
    connected={seed};queue=collections.deque([seed])
    while queue:
        x,y,z=queue.popleft()
        for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
            for other in by_column.get((x+dx,z+dz),[]):
                if abs(other[1]-y)<=1.01 and other not in connected:
                    connected.add(other);queue.append(other)
    assert not connected.intersection(labels)
    labels.update({p:region['id'] for p in connected})
    region_floors[region['id']]=connected

def point_region(p,tolerance=.0001):
    column=by_column.get((math.floor(p[0]),math.floor(p[2])),[])
    candidates=sorted((abs(q[1]-p[1]),labels[q]) for q in column
                      if q in labels and abs(q[1]-p[1])<=tolerance)
    return candidates[0][1] if candidates else None

def state(p,bid=None,data=None):
    original=blocks.get(tuple(p),(0,0))
    return dict(position=list(p),id=original[0] if bid is None else bid,
                data=original[1] if data is None else data)

regions=[dict(id=r['id'],en_name=r['en'],zh_name=r['zh'],initially_open=r['id']=='cell_block',
              floor_cells=[list(p) for p in sorted({(x,math.floor(y),z)
                           for x,y,z in region_floors[r['id']]})]) for r in settings['regions']]
region_samples=[dict(region_id=r['id'],feet=[x+.5,y,z+.5])
                for r in settings['regions'] for x,y,z in sorted(region_floors[r['id']])]
doors=[];observations=[]
color={'green_key_pass':5,'yellow_key_pass':4,'red_key_pass':14,'black_key_pass':15}
for row in settings['key_doors']:
    x,y,z=row['glass_lo'];glass=[]
    for axis in (0,2):
        candidate=[]
        for offset in range(3):
            p=[x,y,z];p[axis]+=offset;candidate.append(tuple(p))
        if all(blocks.get(p)==(95,0) for p in candidate):
            glass=candidate;break
    assert glass,row
    normal=2 if axis==0 else 0
    coordinates=[]
    for gx,gy,gz in glass:
        assert blocks[gx,gy-1,gz]==(159,color[row['key']])
        assert blocks[gx,gy+1,gz][0]==blocks[gx,gy+2,gz][0]==155
        coordinates.extend((gx,yy,gz) for yy in range(gy-1,gy+3))
    center=[sum(p[i]+.5 for p in glass)/3 for i in range(3)]
    sides=[]
    for sign in (-1,1):
        p=center[:];p[normal]+=sign;p[1]=y-1
        candidates=sorted((abs(q[1]-p[1]),q) for q in by_column[math.floor(p[0]),math.floor(p[2])]
                          if q in labels and abs(q[1]-p[1])<=1)
        assert candidates,(row,p)
        q=candidates[0][1];sides.append(dict(region_id=labels[q],feet=[q[0]+.5,q[1],q[2]+.5]))
    assert [p['region_id'] for p in sides]==row['regions'],(row,sides)
    door_id='door_'+'_'.join(row['regions'])
    door=dict(id=door_id,regions=row['regions'],price=row['price'],required_key=row['key'],
              closed_blocks=[state(p) for p in sorted(coordinates)],
              open_blocks=[state(p,0,0) for p in sorted(coordinates)])
    doors.append(door);observations.append(dict(id=door_id,kind='measured_key_gate',sides=sides,
        key_color_matches_wiki=True,opening_bounds_verified_by_source_video=False))

for wall in settings['wall_doors']+[settings['secret_wall']]:
    lo,hi=wall['lo'],wall['hi']
    points=[(x,y,z) for x in range(lo[0],hi[0]+1) for y in range(lo[1],hi[1]+1)
            for z in range(lo[2],hi[2]+1) if blocks.get((x,y,z),(0,0))[0]]
    assert points
    door=dict(id='door_'+wall['id'],regions=wall['regions'],price=wall['price'],
              closed_blocks=[state(p) for p in points],open_blocks=[state(p,0,0) for p in points])
    for field in ('one_way_from','purchase_enabled','normal_axis','navigation_targets'):
        if field in wall:door[field]=wall[field]
    doors.append(door);observations.append(dict(id=door['id'],kind='measured_wall_opening_candidate',
        bounds=[lo,hi],opening_bounds_verified_by_source_video=False,
        note='Only these source blocks are removed on activation; physical extents require native checks.'))
assert len(doors)==25 and len({tuple(b['position']) for d in doors for b in d['closed_blocks']})==sum(len(d['closed_blocks']) for d in doors)

window_survey=json.loads((E/'map-window-survey.json').read_text())
windows=[];window_notes=[]
for measured in window_survey['windows']:
    source_sign=measured.get('outside_sign',-1)
    outside='positive_side' if source_sign>0 else 'negative_side'
    inside='negative_side' if source_sign>0 else 'positive_side'
    pairs=[pair for pair in measured['native_opening_observations']['supported_side_pairs']
           if point_region(pair[inside],.6)==measured['region_candidate']]
    assert pairs,measured['id']
    pairs.sort(key=lambda pair:(not pair['adult_crossing_clear'],sum(
        (pair[outside][i]-measured['center'][i])**2 for i in (0,2))))
    selected=pairs[0]
    spawn=measured['source_anchor']
    if spawn is None:
        assert measured['lo']==[66,66,-21]
        spawn=max(pairs,key=lambda pair:sum((pair[outside][i]-measured['center'][i])**2 for i in (0,2)))[outside]
    yaw=(-90 if source_sign<0 else 90) if measured['normal_axis']==0 else (0 if source_sign<0 else 180)
    approach=settings.get('window_approach_candidates',{}).get(measured['id'],selected[outside])
    assert (math.floor(approach[0]),approach[1],math.floor(approach[2])) in floors
    windows.append(dict(id=measured['id'],region_id=measured['region_candidate'],spawn=spawn,
        approach=approach,inside_landing=selected[inside],spawn_yaw=yaw,spawn_pitch=0,
        board_blocks=measured['board_blocks'],vault=dict(duration_ticks=12,arc_height=.5)))
    window_notes.append(dict(id=measured['id'],spawn_source='community_reference' if measured['source_anchor']
        else 'native_exterior_candidate_replaces_unsafe_community_reference',
        approach_native_grid_center_correction=measured['id'] in settings.get('window_approach_candidates',{}),
        native_supported_sides=True,native_throat_clear=selected['adult_throat_clear'],
        constant_height_crossing_clear=selected['adult_crossing_clear'],
        engine_route_parameters='12/.5 are candidate legacy short-body sampling parameters, not original timing measurements.'))

# Source-labelled machines, the video-matched power device and secret terminal.
interactions=[]
for anchor in json.loads((E/'map-interaction-anchors.json').read_text())['anchors']:
    if anchor['kind'] not in ('perk','weapon') and anchor.get('item_id')!='power_switch':continue
    item=anchor['id'].split('/')[1]
    assert point_region(anchor['stand'])==anchor['region_id']
    assert all(tuple(p) in blocks for p in anchor['click_blocks'])
    if anchor['kind']=='perk':source=dict(perk=item.upper(),gold=anchor['price_gold'])
    elif anchor['kind']=='weapon':source=dict(weaponType=item.upper(),purchasePrice=anchor['price_gold'],refillPrice=anchor['wall_refill_price_displayed_gold'])
    else:source=dict(price=anchor['price_gold'])
    interactions.append(dict(id='power_switch' if item=='power_switch' else anchor['kind']+'_'+item,
        kind='power_switch' if item=='power_switch' else anchor['kind'],region_id=anchor['region_id'],
        position=anchor['machine_block'],stand=anchor['stand'],click_blocks=anchor['click_blocks'],
        panel_normal=anchor['panel_normal'],source=source,
        evidence=dict(map_sign=anchor['block'],map_label=anchor.get('map_label'),source_frame=anchor.get('source_frame'),
            wiki_record=anchor['id'],source_status='retained_map_and_named_source_matched_native_click_pending',
            original_video_position_verified=False)))

spawns=[]
for p in settings['player_spawn_candidates']:
    assert point_region(p)=='cell_block'
    spawns.append(dict(position=p,yaw=-90,pitch=0))
scene=dict(status='measured_geometry_candidate_native_bindings_in_progress',profileId='prison_v1',
    regions=regions,doors=doors,windows=windows,chest_sites=[],interactions=interactions,player_spawns=spawns,
    gameplay_bounds={'x':[-13,168],'y':[58,109],'z':[-54,131]},
    source_notes='Chinese area names are project translations. Four player seats and wall cut extents are candidates. '
                 'Two labelled perk machines, video-matched power device and secret weapon terminal are bound here; other shops, chests and parts remain incomplete.')
OUT.mkdir(parents=True,exist_ok=True)
def save(path,data):path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')
save(OUT/'spatial-survey.json',scene)
save(E/'region-floor-samples.json',region_samples)
save(E/'map-door-survey.json',dict(doors=observations,source_input_sha256=hashlib.sha256(INPUT.read_bytes()).hexdigest(),
    source_rules='Retained jp-prison.txt Map(Prison), cross-checked with actual gate colors and named native components.',
    native_connection_tested=False))
save(E/'spatial-build-report.json',dict(status=scene['status'],regions=len(regions),doors=len(doors),windows=len(windows),
    region_floor_samples=len(region_samples),floor_proxies=sum(len(r['floor_cells']) for r in regions),
    perk_interaction_candidates=sum(r['kind']=='perk' for r in interactions),weapon_interaction_candidates=sum(r['kind']=='weapon' for r in interactions),
    power_interaction_candidates=sum(r['kind']=='power_switch' for r in interactions),
    region_counts={rid:len(points) for rid,points in region_floors.items()},window_notes=window_notes,
    native_region_resolution_tested=False,native_door_mutation_tested=False,released=False))
print(json.dumps(dict(regions=len(regions),doors=len(doors),windows=len(windows),native_region_floor_samples=len(region_samples)),ensure_ascii=False))

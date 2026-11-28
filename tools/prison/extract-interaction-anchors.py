"""Cross-check saved map labels/pad models against retained wiki shop records."""
import csv
import hashlib
import json
import math
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'docs/research/prison/extracted'
def read(name): return json.loads((E/name).read_text())
shops=read('prison-map-content-candidates.json')['shops']
by_id={s['id']:s for s in shops}
floors=read('region-floor-samples.json')
blocks={(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data']))
        for r in csv.DictReader((ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv').open())}
anchors=[]
labels={'Flame Bullets':'cafeteria/flame_bullets','Frozen Bullets':'kitchen/frozen_bullets'}
for sign in read('downloaded-map-signs.json'):
    matches=[label for label in labels if label in sign['lines']]
    if not matches:continue
    label=matches[0];shop=by_id[labels[label]];p=sign['position'];state=blocks[tuple(p)]
    assert state[0]==68
    dx,dz={2:(0,-1),3:(0,1),4:(-1,0),5:(1,0)}[state[1]]
    center=[v+.5 for v in p]
    candidates=[r['feet'] for r in floors if r['region_id']==shop['region_id']
        and (r['feet'][0]-center[0])*dx+(r['feet'][2]-center[2])*dz>0
        and sum((r['feet'][i]-center[i])**2 for i in range(3))<=3.5**2]
    assert candidates,shop['id']
    stand=min(candidates,key=lambda at:sum((at[i]-center[i])**2 for i in range(3)))
    button=[p[0],p[1]-1,p[2]];machine=[button[0]-dx,button[1],button[2]-dz]
    assert blocks[tuple(button)][0]==77
    assert blocks[tuple(machine)][0]==({'Flame Bullets':87,'Frozen Bullets':174}[label])
    anchors.append(dict(machine_block=machine,button_block=button,click_blocks=[p,button,machine],
        panel_normal=[dx,0,dz],id=shop['id'],kind=shop['kind'],region_id=shop['region_id'],price_gold=shop['price_gold'],
        block=p,block_state=list(state),stand=stand,map_label=label,
        evidence='Exact saved-map sign text plus named native room and retained JP wiki row.',
        video_position_validated=False,native_click_validated=False))
# The secret terminal is a unique six-glass panel at the end of the downloaded passage.
# The retained original frame names the gun and shows the same quartz/grey frame.
observations=read('black-hole-combat-observations.json')
frame=next(r['frame'] for r in observations['frames'] if r['frame']['seconds']==94)
panel=[[x,y,-38] for x in range(98,101) for y in range(62,64)]
assert all(blocks[tuple(p)]==(95,0) for p in panel)
assert all(blocks[x,64,-38]==(44,7) for x in range(98,101))
assert blocks[98,61,-38]==(23,3) and blocks[100,61,-38]==(118,0)
stand=[99.5,61.0,-36.5]
assert any(r['region_id']=='secret_room' and r['feet']==stand for r in floors)
shop=by_id['stockage/black_hole_gun']
anchors.append(dict(id=shop['id'],kind='weapon',item_id=shop['item_id'],wiki_region_id=shop['region_id'],
    region_id='secret_room',price_gold=shop['price_gold'],wall_refill_price_displayed_gold=400,
    block=[99,62,-38],block_state=[95,0],machine_block=[99,62,-38],click_blocks=panel,
    panel_normal=[0,0,1],stand=stand,source_frame=frame,
    evidence='Original labelled Black Hole Gun terminal and downloaded unique end-passage glass/quartz/grey-wool panel. '
             'Wiki groups the hidden room under Stockage; native region is secret_room.',
    original_center_or_label_pose_certified=False,video_position_validated=False,native_click_validated=False))
# The named power device is visible after the dynamic water disappears in the actual2026 POV.
power=read('power-switch-observations.json');observed=power['native_correspondence']
assert blocks[tuple(observed['hay'])]==(170,0) and blocks[tuple(observed['lamp'])]==(123,0)
assert blocks[tuple(observed['white_slab'])]==(44,7)
assert all(blocks[tuple(p)]==(159,4) for p in observed['yellow_front'])
assert blocks[tuple(observed['button'])]==(77,2) and blocks[tuple(observed['lever'])]==(69,2)
stand=[93.5,60.0,-2.5]
assert any(r['region_id']=='the_deep' and r['feet']==stand for r in floors)
shop=by_id['the_deep/power_switch']
anchors.append(dict(id=shop['id'],kind='machine',item_id='power_switch',region_id=shop['region_id'],
    price_gold=shop['price_gold'],block=[95,61,-2],block_state=[159,4],machine_block=[95,61,-2],
    click_blocks=observed['yellow_front']+[observed['hay'],observed['lamp'],observed['button'],observed['lever']],
    panel_normal=[-1,0,0],stand=stand,source_frame=power['observations'][0]['frame'],
    evidence='Actual2026 Power Switch label/1,000 Gold and unique paired yellow/hay/lamp device beside wood scaffold match saved native geometry. '
        'Exact click extents and floating label pose are candidates; no source coordinate HUD.',
    original_center_or_label_pose_certified=False,video_position_validated=False,native_click_validated=False))
pads=read('map-teleporter-survey.json')
assert len(pads['pads'])==6
for pad in pads['pads']:
    region=pad['region_id'];shop=by_id[region+'/teleporter']
    anchors.append(dict(id=shop['id'],kind='teleporter',region_id=region,price_gold=shop['price_gold'],
        stand=pad['center_landing'],map_model=pad['id'],
        evidence='Saved checker pad and pearl model plus native safe center and retained JP wiki row.',
        passenger_bounds_verified=False,charge_delay_verified=False,native_click_validated=False))
assert len(anchors)==10
report=dict(status='ten_map_and_source_anchor_candidates_not_full_interaction_profile',anchors=anchors,
    unresolved_shop_ids=sorted(set(by_id)-{a['id'] for a in anchors}),
    source_hashes=[dict(path='docs/research/prison/extracted/'+name,sha256=hashlib.sha256((E/name).read_bytes()).hexdigest())
        for name in ('downloaded-map-signs.json','map-teleporter-survey.json','prison-map-content-candidates.json','black-hole-combat-observations.json','power-switch-observations.json')],
    runtime_shops_bound=False)
(E/'map-interaction-anchors.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(anchors=len(anchors),unresolved_shop_records=len(report['unresolved_shop_ids'])),ensure_ascii=False))

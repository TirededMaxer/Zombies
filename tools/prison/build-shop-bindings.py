"""Bind source shop/event records to retained models and explicit candidate anchors."""
from pathlib import Path
import collections,csv,hashlib,json,math
ROOT=Path(__file__).resolve().parents[2];E=ROOT/'docs/research/prison/extracted';D=ROOT/'docs/implementation-kit/prison/data'
def read(p):return json.loads(p.read_text())
source=read(E/'prison-map-content-candidates.json');shops={s['id']:s for s in source['shops']}
old=read(E/'map-interaction-anchors.json');anchors={r['id']:r for r in old['anchors']}
blocks={(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data']))for r in csv.DictReader((ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv').open())}
floors=read(E/'region-floor-samples.json')
by_region=collections.defaultdict(list)
for row in floors:by_region[row['region_id']].append(row['feet'])
panels={
 'cell_block/rifle':[54,79,4], 'corridors/shotgun':[124,65,7], 'corridors/sniper':[133,79,9],
 'corridors/leather_chest_and_boots':[109,72,-2], 'cafeteria/leather_helmet_and_leggings':[106,72,15],
 'shower_room/shotgun':[51,72,-11], 'library/chainmail_chest_and_boots':[122,79,-15],
 'medical_bay/nail_gun':[107,79,15], 'yard/rocket_launcher':[46,72,14],
 'yard/chainmail_helmet_and_leggings':[92,72,15], 'the_courts/double_barrel_shotgun':[98,72,39],
 'the_courts/the_baller':[131,72,58], 'basement_corridor/rail_gun':[98,65,9],
 'the_deep/diamond_boots':[74,63,11], 'guards_gunroom/diamond_helmet':[24,72,20],
 'guards_gunroom/deployable_turret':[32,63,9], 'guards_quarters/iron_chest_and_boots':[37,74,16],
 'isolation/iron_helmet_and_leggings':[17,72,52], 'offices/diamond_leggings':[82,72,80],
 'offices/diamond_chestplate':[63,72,78]}
# These six same-room assignments have multiple plausible panels; retain their selected identity.
ambiguous={'yard/rocket_launcher','yard/chainmail_helmet_and_leggings','the_courts/double_barrel_shotgun',
 'the_courts/the_baller','offices/diamond_leggings','offices/diamond_chestplate'}
buttons={
 'cell_block/fast_revive':[91,71,-6], 'visitors_room/quick_fire':[131,72,-19],
 'corridors/speed':[117,72,1],
 'monitor_room/extra_weapon':[109,79,11], 'medical_bay/extra_health':[115,79,26],
 'yard/mega_critical_bullets':[61,72,57], 'the_courts/golden_bullets':[114,72,76],
 'shower_room/ultimate_machine':[37,72,10], 'alleyway/team_machine':[61,72,62]}
def stand(region,center,axis,normal=None):
    choices=[p for p in by_region[region]if 1<=abs(p[axis]-center[axis])<=3.5
        and (normal is None or (p[axis]-center[axis])*normal[axis]>0)
        and sum((p[i]-center[i])**2 for i in range(3))<=4.5**2]
    assert choices,(region,center)
    return min(choices,key=lambda p:(sum((p[i]-center[i])**2 for i in range(3)),p))
for id,seed in panels.items():
    shop=shops[id];assert blocks[tuple(seed)]==(95,0)
    found={tuple(seed)};todo=[tuple(seed)]
    while todo:
        p=todo.pop()
        for axis in range(3):
            for delta in(-1,1):
                q=list(p);q[axis]+=delta;q=tuple(q)
                if q not in found and blocks.get(q)==(95,0):found.add(q);todo.append(q)
    assert len(found)in(4,6),(id,len(found))
    lo=[min(p[i]for p in found)for i in range(3)];hi=[max(p[i]for p in found)for i in range(3)]
    axis=0 if lo[0]==hi[0] else 2;assert lo[axis]==hi[axis] and hi[1]-lo[1]==1
    center=[sum(p[i]+.5 for p in found)/len(found)for i in range(3)]
    at=stand(shop['region_id'],center,axis);normal=[0,0,0];normal[axis]=1 if at[axis]>center[axis]else -1
    anchors[id]=dict(id=id,kind=shop['kind'],item_id=shop['item_id'],region_id=shop['region_id'],
        price_gold=shop['price_gold'],block=seed,machine_block=seed,block_state=[95,0],
        click_blocks=[list(p)for p in sorted(found)],panel_normal=normal,stand=at,display_center=center,
        evidence='Actual saved glass display component in the source-named room and matching source shop roster/location prose.',
        identity_assignment='working_same_room_panel_assignment'if id in ambiguous else 'unique_room_display_candidate',
        original_shop_identity_certified=False,video_position_validated=False,native_click_validated=False)
for id,pos in buttons.items():
    shop=shops[id];state=blocks[tuple(pos)];assert state[0]==77,(id,state)
    normal={1:[1,0,0],2:[-1,0,0],3:[0,0,1],4:[0,0,-1]}[state[1]&7];axis=0 if normal[0]else 2
    body=[pos[i]-normal[i]for i in range(3)];assert blocks[tuple(body)][0]!=0
    at=stand(shop['region_id'],[v+.5 for v in pos],axis,normal)
    anchors[id]=dict(id=id,kind=shop['kind'],item_id=shop['item_id'],region_id=shop['region_id'],
        price_gold=shop.get('price_gold'),block=pos,machine_block=body,block_state=list(state),click_blocks=[pos,body],
        panel_normal=normal,stand=at,evidence='Retained button/body and source room/location prose. Named machine identity is a working selection, not an authenticated source coordinate.',
        original_shop_identity_certified=False,video_position_validated=False,native_click_validated=False)
boiler=read(D/'prison-boiler-candidate.json');escape=read(D/'prison-escape-candidate.json')
anchors['boiler_room/boiler']=dict(id='boiler_room/boiler',kind='machine',item_id='boiler',region_id='boiler_room',
    block=boiler['button'],stand=boiler['stand'],evidence='Existing Boiler candidate access binding; original switch remains unconfirmed.')
anchors['head_managers_office/helicopter']=dict(id='head_managers_office/helicopter',kind='machine',item_id='helicopter',
    region_id=escape['region_id'],block=escape['terminal_blocks'][2]['position'],stand=escape['stand'],
    evidence='Existing Escape desk candidate access binding; original terminal remains unconfirmed.')
anchors['corridors/speed'].update(video_position_validated=True,
    original_shop_identity_certified=True,identity_assignment='matched_original_video_machine',
    evidence='Original normal film2466s shows迅捷500金币 above the white wool/anvil machine, matching its retained button and corridor closet geometry.')
assert set(anchors)==set(shops) and len(anchors)==41,(set(shops)-set(anchors),set(anchors)-set(shops))
interactions=[]
for id,anchor in anchors.items():
    shop=shops[id];kind=shop['kind'];item=shop['item_id']
    if kind=='teleporter' or item in('boiler','helicopter'):continue
    if kind=='weapon':
        options=dict(weaponType=item.upper(),purchasePrice=shop['price_gold'],refillPrice=0 if item=='the_baller'else 400)
    elif kind=='armor':options=dict(position=dict(zip(('x','y','z'),anchor['machine_block'])),quality=shop['quality'],part=shop['part'],price=shop['price_gold'])
    elif kind=='perk':options=dict(perk=item.upper(),gold=shop['price_gold']or shop['level_prices_gold'][0])
    elif kind=='skill':options=dict(skillType=item,purchasePrice=shop['price_gold'])
    else:kind=item;options=dict(price=shop['price_gold'])if shop['price_gold']else{}
    if shop.get('required_buildable'):options['requires_buildable']=shop['required_buildable']
    if kind=='skill' and item=='deployable_turret':options['requires_buildable']='deployable_turret'
    ident=item if kind in('power_switch','ultimate_machine','team_machine')else kind+'_'+item
    if item=='shotgun':ident+='_'+shop['region_id']
    interactions.append(dict(id=ident,kind=kind,region_id=anchor['region_id'],position=anchor['machine_block'],
        stand=anchor['stand'],click_blocks=anchor['click_blocks'],panel_normal=anchor['panel_normal'],source=options,
        evidence=dict(wiki_record=id,identity_assignment=anchor.get('identity_assignment','retained_machine_candidate'),original_shop_identity_certified=anchor.get('original_shop_identity_certified',False))))
assert len(interactions)==33 and len({r['id']for r in interactions})==33
files=[E/'prison-map-content-candidates.json',E/'map-interaction-anchors.json',E/'region-floor-samples.json',
    ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv',D/'prison-boiler-candidate.json',D/'prison-escape-candidate.json']
out=dict(schemaVersion=1,profileId='prison_v1',status='all41_source_records_bound_to_explicit_native_geometry_candidates',
    anchors=list(anchors.values()),interactions=interactions,source_record_count=41,shop_interaction_count=33,
    unresolved_shop_ids=[],unverified_same_room_panel_assignments=sorted(ambiguous),
    inputs=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest())for p in files],
    source_scope='Source rooms/products/prices are retained. Speed uses its matched original-film machine. Other candidate coordinates and six same-room panel assignments retain their recorded source limits.',
    native_complete_shop_flow_validated=False,full_profile_compiled=False,released=False)
(E/'map-interaction-bindings.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
spatial=read(D/'spatial-survey.json');spatial['interactions']=interactions
spatial['source_notes']='Measured native Prison geometry, source shop roster and explicit working bindings. See map-interaction-bindings.json for unverified identities. Chest placements/full Profile are assembled separately.'
(D/'spatial-adopted.json').write_text(json.dumps(spatial,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(source_records=41,shop_interactions=33,same_room_unverified=len(ambiguous))))

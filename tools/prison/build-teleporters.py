"""Six retained native pads; explicit adopted timing/bounds, source group/payment semantics."""
from pathlib import Path
import hashlib,json,uuid
ROOT=Path(__file__).resolve().parents[2]
survey=ROOT/'docs/research/prison/extracted/map-teleporter-survey.json'
entities=ROOT/'docs/research/prison/extracted/downloaded-map-entities.json'
models=json.loads(entities.read_text())
pads=[]
for row in json.loads(survey.read_text())['pads']:
    x,y,z=row['center_landing'];blocks=[[int(x)+dx,int(y)-1,int(z)+dz] for dx in range(-1,2) for dz in range(-1,2)]
    ids=[]
    for i in row['saved_model_entities']:
        e=models[i];ids.append(str(uuid.UUID(int=((e['UUIDMost']&((1<<64)-1))<<64)|(e['UUIDLeast']&((1<<64)-1)))))
    pads.append(dict(id=row['id'],region_id=row['region_id'],landing=[x,y,z],selection=[x,y-.01,z],click_blocks=blocks,model_uuids=ids))
out=dict(schemaVersion=1,profileId='prison_v1',charge_ticks=60,passenger_half_width=1.5,passenger_height_tolerance=.25,interaction_reach=4.5,pads=pads,
    status='six_measured_centers_with_explicit_working_charge_and_pad_bounds',
    source='https://w.atwiki.jp/hypixeljp/pages/225.html',
    source_rule='250 Gold, requires power, after a few seconds all players standing on a pad travel to one other random pad. Payment by activator only.',
    adopted_rule='60 simulation ticks, feet within 3x3 horizontal pad bounds and0.25 vertical tolerance; only open-region native-safe destinations; no collision-model changes. Exact original delay, bounds and locked-room eligibility unmeasured.',
    inputs=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest())for p in [survey,entities]],
    original_delay_certified=False,original_bounds_certified=False,native_player_transport_validated=False,released=False)
target=ROOT/'docs/implementation-kit/prison/data/prison-teleporters.json';target.write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(pads=len(pads),charge_ticks=60)))

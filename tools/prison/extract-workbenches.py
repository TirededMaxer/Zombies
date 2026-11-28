"""Find actual crafting tables and nearby room-supported approach candidates."""
import csv
import hashlib
import json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'docs/research/prison/extracted'
floors=json.loads((E/'region-floor-samples.json').read_text())
blocks=list(csv.DictReader((ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv').open()))
tables=[];queries=[]
for block in blocks:
    if block['id']!='58':continue
    p=[int(block[k]) for k in ('x','y','z')];center=[v+.5 for v in p]
    options=[]
    for row in floors:
        at=row['feet']
        if at[1]>p[1]+.01:continue
        eye=[at[0],at[1]+1.62,at[2]]
        distance=sum((eye[i]-center[i])**2 for i in range(3))
        if distance<=4.5**2:options.append((distance,row))
    assert options,p
    options.sort(key=lambda r:(r[0],r[1]['region_id'],r[1]['feet']))
    region=options[0][1]['region_id']
    candidates=[row['feet'] for _,row in options if row['region_id']==region][:32]
    tid='workbench_%02d'%(len(tables)+1)
    tables.append(dict(id=tid,region_id=region,position=p))
    queries.append(dict(id=tid,region_id=region,position=p,stand_candidates=candidates))
content=dict(schemaVersion=1,profileId='prison_v1',interaction_reach=4.5,tables=tables,
    source_notes='Actual ID 58 blocks. Wiki says right-click crafting tables; 4.5-block selection is the vanilla interaction reach used by this adapter. Native reachability is checked separately; original eligibility of every decorative table remains to be compared.')
path=ROOT/'docs/implementation-kit/prison/data/prison-workbenches.json'
path.write_text(json.dumps(content,ensure_ascii=False,indent=2)+'\n')
(E/'workbench-survey-candidates.json').write_text(json.dumps(dict(status='native_selection_pending',
    source_content_sha256=hashlib.sha256(path.read_bytes()).hexdigest(),tables=queries),ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(tables=len(tables),regions=len({t['region_id'] for t in tables}))))

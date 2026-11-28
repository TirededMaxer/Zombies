"""Compile the recorded Bad Blood stage deltas without importing Dead End's HP/speed rules."""
from pathlib import Path
import collections,copy,json
ROOT=Path(__file__).resolve().parents[2]
DATA=ROOT/'docs/implementation-kit/bad-blood/data'
MODES=['normal','hard','rip']
raw={mode:json.loads((DATA/f'source-rounds-{mode}.json').read_text()) for mode in MODES}
names=set()
for doc in raw.values():
 names.update(r['mob'] for r in doc['attribute_deltas']+doc['area_triggered_mobs'])
# The Normal paste leaves this one row blank. Use the named Wiki's Normal base HP;
# the other fields are explicitly adopted from the paired regional zombie model.
gertrude_normal={'health':200,'movement_attribute':.3,'armor_points':8,'attack_attribute':3,'strength_as_recorded':30,
 'equipment_as_recorded':'a player skull + grey leather armour','hand_as_recorded':'a stone sword'}
result=[]
for name in sorted(names):
 stages={};normal_changes=[];notes=[]
 for mode in MODES:
  doc=raw[mode]
  primary=[r for r in doc['attribute_deltas'] if r['mob']==name and r['child_of'] is None]
  if not primary:
   primary=[r for r in doc['attribute_deltas'] if r['mob']==name]
  misc=[r for r in doc['area_triggered_mobs'] if r['mob']==name]
  if misc:
   fields=copy.deepcopy(misc[0]['fields'])
   if name=='Gertrude' and mode=='normal':
    assert not fields
    fields=gertrude_normal.copy()
    notes.append('Normal Gertrude: Wiki HP200; movement/armor/attack/model adopted from paired Clarence row. Raw paste is blank.')
   primary=[dict(round=1,wave=1,fields=fields,source_line=misc[0]['source_line'])]
  # Empowered Zombie does not occur in Normal; its baseline only supports the
  # required typed family table. No Normal wave contains this family.
  if not primary and mode=='normal' and name=='Empowered Zombie':
   primary=copy.deepcopy([r for r in raw['hard']['attribute_deltas'] if r['mob']==name and r['child_of'] is None])
   notes.append('No Normal Empowered Zombie quotas. Normal family baseline copied from Hard solely to define the shared family.')
  assert primary,(mode,name,'missing baseline')
  state={'follow_range':64}
  rows=[];changes=[]
  for row in sorted(primary,key=lambda r:(r['round'],r['wave'])):
   state.update(row['fields'])
   assert {'health','movement_attribute','armor_points'}.issubset(state),(mode,name,row)
   numeric={k:copy.deepcopy(state[k]) for k in ['health','movement_attribute','armor_points','follow_range']}
   stage=dict(round=row['round'],wave=row['wave'],hp=numeric['health'],armor_points=numeric['armor_points'],
       movement_attribute=numeric['movement_attribute'],follow_range=numeric['follow_range'],source_line=row['source_line'])
   if state.get('strength_as_recorded') is not None:stage['strength_as_recorded']=state['strength_as_recorded']
   if rows and stage['round']==rows[-1]['round'] and stage['wave']==rows[-1]['wave']:rows[-1]=stage
   else:rows.append(stage)
   fields={k:v for k,v in row['fields'].items() if k in numeric}
   if not changes:fields=numeric
   changes.append(dict(round_as_stated=row['round'],wave_as_stated=row['wave'],source_default_wave=row['wave'],
       available_from_round=1 if misc else min(x['round'] for x in primary),changed_fields_only=fields))
  stages[mode]=rows
  if name=='Slime':
   parent_first=min((rd['round'],w['wave']) for rd in doc['rounds'] for w in rd['waves'] if 'Slime Zombie' in w['mob_quotas'])
   if parent_first<(rows[0]['round'],rows[0]['wave']):
    early=copy.deepcopy(rows[0]);early.update(round=parent_first[0],wave=parent_first[1],origin='Initial Slime attributes also apply to earlier Slime Zombie death children; recorded first field appearance remains unchanged')
    rows.insert(0,early)
  if mode=='normal':normal_changes=changes
 # A family's earliest appearance can precede Normal on another difficulty.
 first=min(row['round'] for rows in stages.values() for row in rows)
 normal_changes[0]['available_from_round']=first
 child_deltas={}
 for mode,doc in raw.items():
  for row in doc['attribute_deltas']:
   if row['mob']==name and row['child_of'] and name=='Slime':
    fields={k:v for k,v in row['fields'].items() if k in ['health','movement_attribute','armor_points','follow_range']}
    if fields:child_deltas.setdefault(row['child_of'],{}).setdefault(mode,[]).append(dict(round=row['round'],wave=row['wave'],fields=fields,source_line=row['source_line']))
 result.append(dict(name=name,changes=normal_changes,health_by_difficulty=stages,child_attribute_deltas=child_deltas,
     origin='edcr1 per-difficulty snapshots and ordered deltas; no global HP/speed factor',notes=notes))
assert len(result)==24
out={'status':'compiled recorded snapshots; parent-specific deltas and source conflicts preserved',
 'source_set':{mode:raw[mode]['source'] for mode in MODES},
 'movement_policy':'Use recorded per-difficulty movement_attribute with multiplier1; do not additionally apply Dead End 1/1.1/1.2.',
 'attack_policy':'Source attack_attribute and Strength labels remain evidence; effective server melee values are defined separately in mob-combat-adopted.',
 'families':result}
(DATA/'mob-attributes-adopted.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'families':len(result),'stages':{m:sum(len(f['health_by_difficulty'][m]) for f in result) for m in MODES}},indent=2))

"""Convert the explicit Prison Normal rows without inventing Hard/RIP compositions."""
from pathlib import Path
import hashlib
import json

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'docs/research/prison/extracted/normal-wave-candidates.json'
KR=ROOT/'docs/research/prison/extracted/kr-round-and-health-candidates.json'
source=json.loads(SOURCE.read_text())
APPEARANCES=ROOT/'docs/implementation-kit/prison/data/normal-wave-appearance-bindings.json'
appearance=json.loads(APPEARANCES.read_text())
bindings={(r['round'],r['wave']):r for r in appearance['bindings']}
assert source['difficulty']=='normal' and len(source['rounds'])==30 and not source['issues']
rounds=[]; unresolved=[]
for number,r in enumerate(source['rounds'],1):
    assert r['round']==number
    waves=[]
    for w in r['waves']:
        quotas={}
        for mob in w['mobs']:
            assert mob['count']>0
            name=mob['name_as_stated'];quotas[name]=quotas.get(name,0)+mob['count']
            if mob['subset_as_stated'] is not None:
                unresolved.append(dict(round=number,wave=w['wave'],mob=name,subset=mob['subset_as_stated'],
                    note=w['notes_as_stated'],scope='Subset count binds fixed appearance tokens within the existing family quota; no extra spawns. Four omitted repeated wardrobe notes retain explicit inference records.'))
        assert sum(quotas.values())==w['total_as_stated']
        visual=bindings[number,w['wave']]
        assert set(visual['equipment_variants'])|set(visual['equipment_variant_quotas'])==set(quotas)
        waves.append(dict(wave=w['wave'],tick=w['ticks_as_stated'],scheduled_count=sum(quotas.values()),
            mob_quotas=quotas,equipment_variants=visual['equipment_variants'],equipment_variant_quotas=visual['equipment_variant_quotas'],source_prefixes=w['timer_categories'],
            source_pointer=f"docs/research/prison/extracted/normal-wave-candidates.json#/rounds/{number-1}/waves/{w['wave']-1}",
            source_notes=w['notes_as_stated'],source_mobs=w['mobs'],
            dynamic_children_as_stated=w['total_parenthesis_as_stated']))
    rounds.append(dict(round=number,scheduled_count_sum=sum(w['scheduled_count'] for w in waves),waves=waves,
        source_total_as_stated=r['total_as_stated']))
result=dict(schemaVersion=1,profileId='prison_v1',difficulty='normal',status='source_quotas_and_candidate_equipment_bound_native_enemy_profile_incomplete',
    runtime_integrated=False,rounds=rounds,source_files=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in (SOURCE,KR,APPEARANCES)],
    source_equipment_subsets_bound=unresolved,source_equipment_subsets_unresolved=appearance['source_equipment_subsets_unresolved'],other_events_as_stated=source['other_events_as_stated'],
    kr_total_comparisons=json.loads(KR.read_text())['normal_total_comparisons'],
    fidelity_gaps=['Source head textures, exact garment coverage/dyes and four carried-forward parenthetical equipment states remain unverified.',
        'Enemy names are retained verbatim, including source spelling; enemy definitions/native behavior remain to implement.',
        'Primary scheduled quotas exclude boss offspring/summons and Boiler/Escape event spawns; these require separate services.',
        'Hard and RIP per-wave compositions are not established by this Normal table; do not duplicate Normal.'],
    full_profile_compiled=False,released=False)
p=ROOT/'docs/implementation-kit/prison/data/rounds-designed-normal.json'
p.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(rounds=len(rounds),waves=sum(len(r['waves']) for r in rounds),scheduled_total=sum(r['scheduled_count_sum'] for r in rounds),bound_subsets=len(unresolved),unresolved_subsets=len(appearance['source_equipment_subsets_unresolved']))))

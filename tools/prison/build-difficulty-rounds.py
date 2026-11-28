"""Adopt distinct Hard/RIP working compositions against source round totals, with inference recorded."""
from pathlib import Path
import copy,hashlib,json
ROOT=Path(__file__).resolve().parents[2];D=ROOT/'docs/implementation-kit/prison/data';E=ROOT/'docs/research/prison/extracted'
def read(p):return json.loads(p.read_text())
normal=read(D/'rounds-designed-normal.json');kr=read(E/'kr-round-and-health-candidates.json')
bosses={'Angry Prisoner Zombie','Corrupeted Pigman','Warden'}
inputs=[D/'rounds-designed-normal.json',E/'kr-round-and-health-candidates.json',E/'difficulty-wave-hypotheses.json',
    E/'hard-rip-video-sources.json',ROOT/'docs/research/prison/sources/nmz-wave_times.json']
for mode,numerator in [('hard',6),('rip',7)]:
    rounds=[];comparisons=[]
    for original,source in zip(normal['rounds'],kr['rounds']):
        number=original['round'];round=copy.deepcopy(original)
        for wave in round['waves']:
            quotas={};mixed={}
            for name,count in wave['mob_quotas'].items():
                if name in bosses:quotas[name]=2 if mode=='rip' and number==30 and name=='Warden' else count
                elif name in wave['equipment_variant_quotas']:
                    groups={key:value*numerator//5 for key,value in wave['equipment_variant_quotas'][name].items()}
                    mixed[name]=groups;quotas[name]=sum(groups.values())
                else:quotas[name]=count*numerator//5
            wave['mob_quotas']=quotas;wave['equipment_variant_quotas']=mixed
            wave['composition_origin']='Working inference: floor each Normal equipment subgroup * '+str(numerator)+'/5; preserve named boss quota except source RIP R30 two Wardens.'
            wave['source_mobs_origin']='Retained source_mobs field describes the Normal template only, not a Hard/RIP per-wave transcription.'
            if number==7 and wave['wave']==3:
                quotas['Zombie Wolf']+=1
                wave['round7_adjustment']='Working choice: add one Zombie Wolf in the last wave to match verified round total. Video narrows the final group but does not certify this extra family; original per-wave identity remains unresolved.'
            wave['scheduled_count']=sum(quotas.values())
        round['scheduled_count_sum']=sum(w['scheduled_count'] for w in round['waves'])
        total=source['difficulties'][mode]['total_as_stated']
        assert round['scheduled_count_sum']==total,(mode,number,round['scheduled_count_sum'],total)
        round['source_total_as_stated']=total
        round['composition_certified']=False
        comparisons.append(dict(round=number,adopted_total=round['scheduled_count_sum'],source_total=total))
        rounds.append(round)
    output=dict(schemaVersion=1,profileId='prison_v1',difficulty=mode,status='adopted_working_compositions_source_round_totals_not_original_per_wave_certification',
        runtime_integrated=False,rounds=rounds,source_files=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest())for p in inputs],
        source_round_total_comparisons=comparisons,
        adopted_choices=['Normal wave times adopted; fixed community helper independently matches all30 Normal timer rows but does not prove difficulty-specific timing.',
            'Equipment subgroup scaling matches source totals in29of30 rounds before adjustment. This supports a working allocation, not source certification of each wave.',
            'R7 adds one Zombie Wolf to the last wave. Hard21/RIP26 totals are video-confirmed; exact additional family is a selected working value.',
            'Appearance progression follows the Normal equipment bindings; Hard/RIP-specific wardrobe timings are not independently certified.',
            'Normal source_mobs/notes/pointers remain provenance of the derivation, not a direct transcript of this difficulty.'],
        full_profile_compiled=False,original_per_wave_compositions_certified=False,released=False)
    target=D/('rounds-designed-'+mode+'.json');target.write_text(json.dumps(output,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(dict(difficulty=mode,rounds=len(rounds),waves=sum(len(r['waves'])for r in rounds),total=sum(r['scheduled_count_sum']for r in rounds))))

"""Explicit working Warden tuning; retain research nulls as unverified original parameters."""
from pathlib import Path
import hashlib,json
ROOT=Path(__file__).resolve().parents[2];D=ROOT/'docs/implementation-kit/prison/data';E=ROOT/'docs/research/prison/extracted'
source=json.loads((D/'prison-warden-research.json').read_text())
output={**source,'status':'adopted_working_parameters_not_original_numeric_certification',
    'first_ticks':{m:300 for m in ('normal','hard','rip')},
    'cooldown_ticks':{m:300 for m in ('normal','hard','rip')},
    'windup_ticks':dict(summon=60,fireball=20,lightning=120),
    'summon_warning_interval_ticks':15,'lightning_warning_interval_ticks':10,
    'fireball':dict(count=12,interval_ticks=5,lifetime_ticks=100,speed=.9,gravity=0,damage_hp=6,blast_radius=2.5,fire_ticks=40),
    'lightning':dict(radius=8,damage_hp=12,line_of_sight=False,bypass_armor=False),
    'warning_sound':'note.pling','warning_volume':.8,'warning_pitch':1,
    'adopted_choices':[
        'Source first pattern, later random selection, four summon warnings and six+six quota are retained.',
        'Source approximate20s pattern spacing is implemented as15s post-completion cooldown. Windups/emission duration yield roughly18-21s between warning starts; this is explicit tuning, not an exact source timer.',
        'First15s delay and summon3s windup are working choices consistent with sampled warning context, not frame-certified entity spawn boundaries.',
        'Lightning6s windup uses the KR approximate six-second warning as a selected120tick value.8block radius,12HP,through-wall area damage with ordinary armor are selected engineering behavior.',
        'Fireball12x5tick volley,1s windup, speed/radius/damage/lifetime and alarm sound are working parameters.',
        'All modes use the same controller timings. Existing final-damage factors apply once; per-mode source absolute HP remains separate.'],
    'unverified':['Exact original delay/cooldown, fireball count/cadence/ballistics/damage and lightning geometry/damage.',
        'Actual native Warden fight, client warning/volley/strike and complete escape/two-Warden games.'],
    'original_parameters_certified':False}
inputs=[D/'prison-warden-research.json',E/'warden-pattern-observations.json',E/'jp-prison.txt',ROOT/'docs/research/prison/sources/kr-wiki.html']
output['inputs']=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest())for p in inputs]
target=D/'prison-warden-candidate.json';target.write_text(json.dumps(output,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(output=str(target.relative_to(ROOT)),fireballs=12,lightning_windup=120)))

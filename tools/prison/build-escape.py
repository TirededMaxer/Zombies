"""Build an explicit Normal escape implementation candidate from source rules and native geometry."""
from pathlib import Path
import csv,hashlib,json
ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'docs/research/prison/extracted'
spatial=ROOT/'docs/implementation-kit/prison/data/spatial-survey.json'
s=json.loads(spatial.read_text());region='head_managers_office'
floor=E/'region-floor-samples.json'
floors={tuple(r['feet']) for r in json.loads(floor.read_text()) if r['region_id']==region}
stand=[64.5,78,93.5];warden=[64.5,78.0625,85.5]
assert tuple(stand) in floors and tuple(warden) in floors
windows=[w['id'] for w in s['windows'] if w['region_id']==region]
assert windows==['window_11','window_12','window_28','window_29'],windows
blocks={(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data'])) for r in csv.DictReader((ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv').open())}
models=ROOT/'docs/implementation-kit/prison/data/mob-visuals-candidate.json'
escape_model=next(v for v in json.loads(models.read_text())['variants'] if v['id']=='prison_prisoner_zombie_escape_diamond')
assert escape_model['mob']=='Prisoner Zombie' and escape_model['main_hand']=='DIAMOND_SWORD'
terminal=[dict(position=[x,78,95],id=blocks[x,78,95][0],data=blocks[x,78,95][1]) for x in range(62,67)]
assert [(r['id'],r['data']) for r in terminal]==[(5,5),(126,13),(126,13),(126,13),(5,5)]
door=next(d for d in s['doors'] if d['id']=='door_offices_head_managers_office')
seal=[b['position'] for b in door['closed_blocks']]
assert len(seal)==12
out=dict(schemaVersion=1,profileId='prison_v1',status='normal_source_rules_with_explicit_native_binding_candidates',
 region_id=region,duration_ticks=2400,wave_interval_ticks=300,wave_count=8,warden_tick=1200,
 prices=dict(normal=3250,hard=5000,rip=7500),windows=windows,
 equipment_variants={'Prisoner Zombie':'prison_prisoner_zombie_escape_diamond'},
 groups=[{'Prisoner Zombie':1,'Baby Prisoner Pigman':1,'Bomb':1,'Human Zombie':1,'Inferno Pigman':1},
         {'Prisoner Zombie':1,'Baby Prisoner Pigman':1,'Bomb':1,'Scuba Zombie':1,'Knight Drowned':1}],
 stand=stand,selection=[64.5,78.75,95.05],interaction_reach=4.5,terminal_blocks=terminal,seal_cells=seal,warden_site=warden,
 source_urls=['https://w.atwiki.jp/hypixeljp/pages/225.html','https://www.speedrun.com/hypixel_zombies/runs/yl2rpg3z'],
 scope='Normal wave schedule/pools and all three prices. Hard/RIP escape wave composition is not certified; no complete profile is enabled by this file.',
 adopted_choices=['Choose one of the two five-enemy groups independently per window per wave; source choice granularity unspecified.',
  'Keep living enemies and freeze ordinary wave dispatch/round advancement during escape; source recording keeps Round 2 until timer victory.',
  'Connected ALIVE/DOWNED members must be in the room; DEAD or disconnected members are excluded.',
  'KR explicitly describes escape Prisoner Zombie with diamond sword/boots and iron leggings; bind a separate encounter appearance even in early rounds.',
  'Terminal selection, exact 12-cell iron-bar seal and central Warden site are working geometry candidates; exact source coordinates are unconfirmed.'],
 conflicts=['KR source includes Murder Pigman in escape pool; JP groups retained for the current Normal implementation candidate.'],
 inputs=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in [spatial,floor,E/'jp-prison.txt',ROOT/'docs/research/prison/sources/kr-wiki.html',models,E/'escape-source-20260331.json',ROOT/'build/prison/escape-activation-and-finish/manifest.json']],
 original_terminal_and_seal_certified=False,native_access_and_seal_validated=False,native_complete_arena_validated=False,
 full_profile_compiled=False,client_full_match_validated=False,released=False)
path=ROOT/'docs/implementation-kit/prison/data/prison-escape-candidate.json';path.write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(output=str(path.relative_to(ROOT)),windows=windows,seal_cells=len(seal))))

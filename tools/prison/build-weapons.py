"""Build the independent Prison weapon inputs from retained Wiki rows.

Ballistic values not established by these rows stay explicitly provisional.
This file does not create a complete profile or enable the map.
"""
from pathlib import Path
import hashlib
import json

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/implementation-kit/prison/data/weapon-runtime-adopted.json'
KR=ROOT/'docs/research/prison/extracted/kr-weapons-and-skills-candidates.json'
JP=ROOT/'docs/research/prison/extracted/jp-weapons-tables.json'
# damage is per pellet; total ammunition includes the loaded magazine.
STATS={
 'knife':[(6,None,None,24,0),(6,None,None,24,0)],
 'the_puncher':[(6,None,None,24,0),(6,None,None,24,0)],
 'the_baller':[(4,None,None,24,0),(4,None,None,24,0)],
 'pistol':[(6,10,300,10,30),(6,14,448,8,20)],
 'shotgun':[(4.5,5,65,28,30),(4.5,5,80,20,20)],
 'rifle':[(6,32,288,4,30),(8,35,315,4,20)],
 'sniper':[(30,4,40,20,30),(40,5,60,20,30)],
 'rocket_launcher':[(13,4,20,40,60),(18,4,32,30,40)],
 'nail_gun':[(1.5,16,350,6,40),(2.5,36,650,4,34),(3.5,42,900,3,28),(5,64,1200,2,22)],
 'rail_gun':[(5,1,12,20,100),(6,1,12,18,80),(7,1,18,16,64),(9,2,24,12,40)],
 'black_hole_gun':[(20,1,8,40,60)],
 'flamethrower':[(2,50,350,2,60),(2,50,500,2,36)],
 'zombie_zapper':[(12,10,100,10,40),(18,10,120,10,30)],
 'gold_digger':[(6,7,70,10,30),(8,10,100,10,28),(10,13,130,8,26),(12,16,160,6,24),(15,20,200,6,22),(20,25,250,5,20)],
 'double_barrel_shotgun':[(7,2,20,6,60),(7,2,30,6,50),(8,2,36,6,50),(8,2,42,6,46)],
}
REWARDS={'knife':10,'the_puncher':10,'the_baller':10,'pistol':10,'shotgun':8,'rifle':7,'sniper':30,
 'rocket_launcher':30,'nail_gun':3,'rail_gun':5,'black_hole_gun':0,'flamethrower':4,'zombie_zapper':15,'gold_digger':10,'double_barrel_shotgun':8}
MATERIALS={'the_baller':'GOLD_AXE','nail_gun':'WOOD_HOE','rail_gun':'DIAMOND_HOE',
 'black_hole_gun':'FLINT','double_barrel_shotgun':None}
legacy_items=json.loads((ROOT/'docs/implementation-kit/working-profile/data/ui-layouts.json').read_text())
MATERIALS.update({r['weapon_id']:r['material'] for r in legacy_items['active_weapon_items'] if r['level']==0})
# Retain already implemented shared effects. This is explicit input reuse, not source certification.
shared=json.loads((ROOT/'docs/implementation-kit/working-profile/data/weapon-runtime-adopted.json').read_text())
shared={w['weapon_id']:w for w in shared['weapons']}
source={w['id']:w for w in json.loads(KR.read_text())['prison_items'] if w['id'] not in ('heal','lightning_rod','deployable_turret')}
assert set(STATS)==set(source) and len(STATS)==15
weapons=[]
for name,stats in STATS.items():
    melee=stats[0][1] is None
    row=dict(weapon_id=name,range_blocks=3 if melee else 48,pellets=1,cone_degrees=0,
        penetration_targets=1,penetration_damage_multiplier=1,headshot_multiplier=1 if melee else 1.5,
        headshot_bypass_armor=True,projectile_radius=.05,knockback_horizontal=.35 if melee else .12,
        knockback_vertical=.2 if melee else .05,material=MATERIALS[name],runtime_integrated=True)
    if name in shared:
        row.update({k:v for k,v in shared[name].items() if k not in ('levels','stats_selection','weapon_id','material')})
    row['levels']=[dict(level=i,damage_hp=d,magazine_capacity=c,reserve_capacity=a,fire_ticks=f,reload_ticks=r,
        upgrade_price=1500 if i else 0,knockback_skill_ticks=(100 if i==0 else 60) if name=='the_puncher' else None)
        for i,(d,c,a,f,r) in enumerate(stats)]
    if name=='the_baller':row.update(stun_ticks_by_level=[20,30],boss_status_immune=True)
    if name=='black_hole_gun':
        row.update(wall_refill_allowed=False,domain_behavior_implemented=True,parameter_configuration_complete=True,
            black_hole=dict(lifetime_ticks=140,speed_blocks_per_tick=.15,collision_radius=.15,pull_radius=6,
                pull_horizontal=.15,pull_vertical=.05,blast_radius=6,pull_line_of_sight=True,blast_line_of_sight=True),
            black_hole_parameter_origin='Explicit working values:140ticks from launch adopts KR approximate7s; speed/radii/forces/LOS are selected engineering inputs, not original-server measurements. Research nulls remain the record of unknown original values.')
    if name=='knife':row.update(undead_bonus_at_level1=5,bonus_origin='Prison adopts KR Smite II effective undead damage11 from6+5. The prior shared-map +3 selection remains separate.')
    if name=='the_puncher':row['normal_hit']='6HP to up to3/5 enemies with24tick configured fire interval; knockback cooldown100/60ticks is independent.'
    if name=='rocket_launcher':row.update(rocket_direct_damage_multiplier=.5,rocket_blast_damage_multiplier=.5,rocket_direct_receives_blast=True,rocket_blast_rewards=False,
        blast_falloff='linear max(0,1-distance/3); Prison direct0.5 and blast0.5 split is configured below, and the direct target also receives its local blast portion')
    if name in ('shotgun','double_barrel_shotgun'):row.update(range_blocks=12,pellets=10,cone_degrees=6)
    if name=='nail_gun':row.update(range_blocks=8,pellets=3,cone_degrees=3,headshot_gold=4)
    if name=='sniper':row['penetration_targets']=2
    if name=='rail_gun':row.update(range_blocks=64,pellets=10,penetration_targets=0,headshot_gold=10)
    if name=='zombie_zapper':
        row.update(headshot_gold=20,chain_extra_targets=3,chain_extra_targets_by_level=[3,4],chain_damage_multiplier=1)
    if not melee:
        row.update(headshots_enabled=name not in ('rocket_launcher','flamethrower','black_hole_gun'),headshot_multiplier=1)
    row['source']={'kr_heading':source[name]['heading_as_stated'],'kr_rows':source[name]['stat_rows_as_stated'],
        'provenance':'Retained KR weapon table and JP base/upgrade rows; selections/conflicts below. Not an original-server measurement.'}
    weapons.append(row)
result=dict(schemaVersion=1,profileId='prison_v1',status='independent_weapon_inputs_in_progress_not_complete_profile',
    source_files=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest(),role='source_stats' if p in (KR,JP) else 'inherited_engine_working_inputs_not_original_measurements') for p in (KR,JP,ROOT/'docs/implementation-kit/working-profile/data/weapon-runtime-adopted.json',ROOT/'docs/implementation-kit/working-profile/data/ui-layouts.json')],
    weapons=weapons,hit_gold_all_levels=REWARDS,
    selections=[
      dict(weapon='ranged',field='headshot_damage',selected='base damage with armor bypass, no extra multiplier',reason='JP/KR mechanics and first-hand Hypixel forum1210823/page-8 distinguish armor bypass from1.5x Gold. Explicit enablement keeps critical rewards and Mega Critical active with damage multiplier1.'),
      dict(weapon='sniper',field='penetration_targets',selected=2,reason='JP explicitly limits Sniper to two targets; KR pierce1 means one additional target. Replace inherited five-target working value for Prison.'),
      dict(weapon='zombie_zapper',field='chain',selected='3/4 additional enemies, full base damage without headshots',reason='JP/KR agree3/4 secondary targets; Hypixel forum4724719 reports12x4 and18x5 total damage. Replace inherited5 targets at0.5 damage for Prison.'),
      dict(weapon='pistol',field='ultimate_total_ammo',selected=448,alternative=450,reason='Retain existing explicit official Pistol448/14 source selection; KR says 450. Needs Prison tooltip comparison.'),
      dict(weapon='double_barrel_shotgun',field='base_total_ammo',selected=20,alternative=30,reason='KR base table and JP upgrade-I 20->30 agree; JP base row says 30.'),
      dict(weapon='double_barrel_shotgun',field='pellets',selected=10,alternative=9,reason='KR explicit pellet table, provisional until same-version shot measurement.'),
      dict(weapon='the_baller',field='damage_hp',selected=4,alternative=3,reason='KR raw damage 4 (6 critical), JP lists 3; provisional until original tooltip/hit measurement.'),
      dict(weapon='nail_gun',field='headshot_gold',selected=4,alternative=5,reason='JP pair 3/4 selected pending per-pellet original reward comparison.'),
      dict(weapon='rocket_launcher',field='damage_hp',selected='6.5/9 direct plus up to 6.5/9 blast',reason='KR table and JP description: displayed 13/18 includes both direct and explosion. Blast does not award hit gold.'),
      dict(weapon='gold_digger',field='level5_fire_ticks',selected=5,reason='KR 0.25 seconds = 5 ticks; do not inherit old-map 4 ticks.'),
      dict(weapon='knife',field='ultimate_undead_bonus',selected=5,alternative=3,reason='KR 6->11 undead effective damage; old-map effective +3 remains unchanged. Prison value provisional.'),
      dict(weapon='black_hole_gun',field='wall_refill_allowed',selected=False,reason='Original 2024-06-28 footage at 106-109s repeatedly refuses wall refill. Author explicitly directs players to Team Machine; do not turn wall-only rejection into a global refill ban. See black-hole-combat-observations.json.'),
      dict(weapon='black_hole_gun',field='black_hole',selected='140tick launch lifetime; .15block/tick; radius6 pull/blast; .15/.05 force; LOS required',reason='Working tuning enables the existing delayed pull/explosion service. KR says roughly7s, not an exact measured lifetime; exact original parameters and native/client battle remain unverified.'),
    ],fidelity_gaps=[
      'Ranges, spreads, knockback and collision radii are working inputs; not all measured in Prison.',
      'Melee animation swing gating remains the existing native path; source 1.2s table timing is not yet a validated effective hit interval.',
      'Shared material identities need Prison inventory comparison. Baller/Nail/Rail/Black Hole materials follow Wiki descriptions; Double Barrel material is left null until verified.',
      'Black Hole Gun pull/explosion now has an explicit working configuration; original numeric certification and native/client acceptance remain incomplete. This does not enable a complete playable profile.',
      'Rocket radius/falloff and Zapper chain count/multiplier still need source measurement/integration.',
      'UI items, weapon prizes, shop coordinates and full Prison profile still need assembly.'
    ],full_profile_compiled=False,released=False)
OUT.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(weapons=len(weapons),levels=sum(len(w['levels']) for w in weapons),output=str(OUT.relative_to(ROOT)))))

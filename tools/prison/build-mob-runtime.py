"""Independent Prison enemy attributes/combat/spawns; exact source facts and working choices stay distinct."""
from pathlib import Path
import copy,csv,gzip,hashlib,json

ROOT=Path(__file__).resolve().parents[2]
D=ROOT/'docs/implementation-kit/prison/data';E=ROOT/'docs/research/prison/extracted'
def read(p):return json.loads(p.read_text())
def save(n,value):(D/(n+'.json')).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n')
enemy=read(D/'prison-enemies.json');models=read(D/'mob-visuals-candidate.json')
bodies={v['mob']:v for v in models['variants'] if v['id'].endswith('_base')}
spatial=read(D/'spatial-survey.json')
floors={tuple(r['feet']) for r in read(E/'region-floor-samples.json') if r['region_id']=='cell_block'}
with gzip.open(E/'prepared-native-floor.csv.gz','rt') as stream:
    tall={(int(r['x'])+.5,float(r['y']),int(r['z'])+.5) for r in csv.DictReader(stream) if r['tall_safe']=='true'}
def sites(points,region):return [dict(region=region,position=p) for p in points]
# Repeated, measured cell interiors and central floor. These are explicit candidate spawn anchors.
cells=[[x+.5,y,z+.5] for x in (61,68,75,82,89) for z in (-9,9) for y in (71,78)]
cells=[min((p for p in floors & tall if p[0]==at[0] and p[1]==at[1] and abs(p[2]-at[2])<=1),
           key=lambda p:(abs(p[2]-at[2]),p)) for at in cells]
guards=[[x+.5,71,.5] for x in (58,64,71,78,85,92,98)]
assert all(tuple(p) in floors & tall for p in cells+guards)
boiler=read(D/'prison-boiler-candidate.json')
spawns=dict(window=dict(kind='WINDOW'),
    cell_interiors=dict(kind='SITES',sites=sites(cells,'cell_block'),separation=1.2,overflow_distance=0),
    cell_guards=dict(kind='SITES',sites=sites(guards,'cell_block'),separation=1.2,overflow_distance=1),
    boiler_blazes=dict(kind='SITES',sites=sites(boiler['blaze_sites'],'boiler_room'),stationary=True,
        airborne=True,separation=1.5,overflow_distance=1))
# Source gives qualitative roles, not these numeric attack/speed values. No old mob row is copied.
stats={
 'Zombie':(.25,3), 'Prisoner Zombie':(.25,3), 'Celled Prisoner Zombie':(.25,3),
 'Prisoner Pigman':(.25,5), 'Celled Prisoner Pigman':(.25,5), 'Guard Zombie':(.27,4),
 'Baby Prisoner Pigman':(.34,6), 'Zombie Wolf':(.30,4), 'Celled Prisoner Pigman Follower':(.12,3),
 'Tank Zombie':(.18,4), 'Prisoner Skeleton':(.25,2), 'Shady Skeleton':(.27,2),
 'Bomb':(.25,0), 'Human Zombie':(.25,3), 'Murder Zombie':(.28,7), 'Murder Pigman':(.28,7),
 'Inferno Pigman':(.28,5), 'King Drowned':(.27,6), 'Tank Drowned':(.28,6),
 'Basketball Zombie':(.30,4), 'Frost Zombie':(.25,3), 'Drowned':(.27,4), 'Scuba Zombie':(.28,4),
 'Drowned Wolf':(.34,5), 'Knight Drowned':(.28,10), 'Fly Zombie':(.28,5), 'Fly Pigman':(.28,6),
 'Nurse Zombie':(.25,4), 'Blaze':(.23,0), 'Angry Prisoner Zombie':(.32,7),
 'Angry Prisoner Zombie Minion':(.30,6), 'Angry Prisoner Zombie Follower':(.36,5),
 'Corrupeted Pigman':(.32,8), 'Headless Pigman':(.32,6), 'Warden':(.34,9)}
assert set(stats)=={r['name'] for r in enemy['families']}==set(bodies)
bosses={'Angry Prisoner Zombie','Corrupeted Pigman','Warden'}
armor={'LEATHER':(1,2,3,1),'GOLD':(1,3,5,2),'CHAINMAIL':(1,4,5,2),'IRON':(2,5,6,2),'DIAMOND':(3,6,8,3)}
def points(model):
    total=2 if model['entity_type_1_8'] in ('ZOMBIE','PIG_ZOMBIE') else 0
    for item in list(model['equipment'].values())+([model['head']] if model['head'] else []):
        material=item['material'];quality,_,slot=material.rpartition('_')
        if quality in armor and slot in ('BOOTS','LEGGINGS','CHESTPLATE','HELMET'):
            total+=armor[quality][('BOOTS','LEGGINGS','CHESTPLATE','HELMET').index(slot)]
    return min(total,20)
combat=[];attributes=[]
for source in enemy['families']:
    name=source['name'];movement,damage=stats[name];model=bodies[name]
    fire=model['entity_type_1_8'] in ('PIG_ZOMBIE','BLAZE') or name=='Inferno Pigman'
    immune=dict(fire=fire,poison=False,frozen=False,stun=False,knockback=False,fall=True,drowning=True,explosion=False)
    if name=='Tank Zombie':immune['projectile_knockback']=True
    if name in bosses:immune.update(instant_kill=True,frozen=True,stun=True,knockback=True)
    spawn='cell_interiors' if name.startswith('Celled ') else 'cell_guards' if name=='Guard Zombie' else 'boiler_blazes' if name=='Blaze' else 'window'
    row=dict(name=name,boss=name in bosses,melee_base_hp=damage,attack_ticks=5 if name=='Scuba Zombie' else 10,
        first_attack_delay_ticks=10,player_knockback=[.25,.2],immune=immune,size=None,skill=None,
        spawn_profile=spawn,vanilla_ai_disabled=True,vanilla_strength=False,vanilla_equipment_damage=False,
        damage_growth='base*(1+.02*(round-1))*difficulty.final_attack_damage, once',
        parameter_origin='Independent Prison working parameters. HP/body/equipment/roles derive from retained sources; exact numeric speed, effective melee damage, cadence and immunity choices are not original-server measurements.')
    for key,value in source['combat_overrides'].items():row[key]=copy.deepcopy(value)
    if name=='Blaze':
        row.update(melee_enabled=False,skill=dict(kind='fireball_burst',range=18,windup_ticks=10,cooldown_ticks=60,
            count=3,interval_ticks=6,damage_hp=5,speed=.8,gravity=0,blast_radius=1.5,fire_ticks=40))
        row['parameter_origin']+=' Boiler Blazes use a three-fireball working burst; exact original cadence/damage is unverified.'
    if name=='Corrupeted Pigman':
        row['damage_summons']=dict(health_fraction=.25,mob_quotas={'Headless Pigman':3})
        row['conditional_summon_choice']='Source specifies repeated groups of3 on an unspecified condition. Adopt once at75/50/25percent HP, never on lethal damage; exact original trigger is unverified.'
    if name=='Shady Skeleton':
        row['traits']=dict(proximity_invisibility_radius=8)
        row['invisibility_choice']='Source says near players hides body but retains head.8block 3D feet radius, any living target, no LOS requirement and reveal when none are near are explicit working choices.'
    if name=='Warden':row['external_controller']='prison-warden'
    combat.append(row)
    def change(round,speed):
        return dict(round_as_stated=round,wave_as_stated=1,source_default_wave=1,changed_fields_only=dict(
            health=source['health_by_difficulty']['normal'][0]['hp'],movement_attribute=speed,armor_points=points(model),follow_range=40))
    changes=[change(1,movement)]
    if name=='Tank Zombie':changes.extend([change(11,.25),change(19,.28)])
    attributes.append(dict(name=name,changes=changes,health_by_difficulty=copy.deepcopy(source['health_by_difficulty']),
        child_attribute_deltas=copy.deepcopy(source['child_attribute_deltas']),
        armor_origin='Base wardrobe fallback only; selected appearance computes ItemArmor plus native Zombie2 at spawn.',
        movement_origin='Source relative speeds adopted as numeric working values; Tank recovery at R11/R19 is an engineering progression.'))
inputs=[D/'prison-enemies.json',D/'mob-visuals-candidate.json',D/'spatial-survey.json',D/'prison-boiler-candidate.json',
    E/'region-floor-samples.json',E/'prepared-native-floor.csv.gz',E/'jp-prison.txt',ROOT/'docs/research/prison/sources/kr-wiki.html']
meta=dict(schemaVersion=1,profileId='prison_v1',status='independent_working_enemy_definitions_with_explicit_remaining_behaviors',
    inputs=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in inputs],
    full_profile_compiled=False,native_complete_combat_validated=False,released=False)
save('mob-combat-adopted',dict(**meta,mobs=combat,spawn_profiles=spawns,
    ranged=dict(projectile_lifetime_ticks=100,origin='Explicit working5s maximum for ordinary enemy projectiles; Warden has its own configured100tick lifetime.'),
    spawn_origin='Source fixes Celled families in cells and Guards in the central Cell Block.20cell/7guard anchors are measured native safe-floor candidates, not source-coordinate certification. Bosses enter eligible windows; child/Boiler/Escape services supply encounter locations.',
    remaining=['Original Shady radius and Corrupeted trigger certification','Warden native fight and exact parameter certification','Original heads, exact wardrobe and numeric source comparison']))
save('mob-attributes-adopted',dict(**meta,families=attributes,merge_rule='Ordered working movement deltas; absolute per-difficulty source HP; selected appearance armor; parent-specific HP after difficulty.',
    source_health_stages=sum(len(s) for r in attributes for s in r['health_by_difficulty'].values())))
print(json.dumps(dict(families=len(combat),spawn_profiles=len(spawns),cell_sites=len(cells),guard_sites=len(guards),blaze_sites=len(boiler['blaze_sites']))))

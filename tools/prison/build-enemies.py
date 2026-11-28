"""Compile source-backed Prison health stages and explicit behavior choices, without inventing models."""
from pathlib import Path
import hashlib
import html
import json
import re
ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'docs/research/prison/extracted/kr-round-and-health-candidates.json'
HTML=ROOT/'docs/research/prison/sources/kr-wiki.html'
JP=ROOT/'docs/research/prison/extracted/jp-prison.txt'
assert 'Minion3体' in JP.read_text() and 'Follower3体' in JP.read_text()
raw=HTML.read_text()
footnotes={}
for piece in re.split(r"<span class=['\"]footnote-list['\"]>",raw)[1:]:
    m=re.search(r"id=['\"]fn-([^'\"]+)",piece)
    if m:
        text=' '.join(html.unescape(re.sub('<[^>]+>',' ',piece)).split())
        if text:footnotes[m[1]]=text
# Each inner list maps one HP triple in a retained table, including shared headers.
NAMES={8:[['Zombie']],9:[['Prisoner Zombie','Celled Prisoner Zombie']],10:[['Prisoner Pigman','Celled Prisoner Pigman']],
 11:[['Guard Zombie']],12:[['Baby Prisoner Pigman']],13:[['Zombie Wolf']],14:[['Celled Prisoner Pigman Follower']],
 15:[['Tank Zombie']],16:[['Prisoner Skeleton']],17:[['Shady Skeleton']],18:[['Bomb']],19:[['Human Zombie']],
 20:[['Murder Zombie']],21:[['Murder Pigman']],22:[['Inferno Pigman']],23:[['King Drowned']],24:[['Tank Drowned']],
 25:[['Basketball Zombie']],26:[['Frost Zombie']],27:[['Drowned']],28:[['Scuba Zombie']],29:[['Drowned Wolf']],
 30:[['Knight Drowned']],31:[['Fly Zombie']],32:[['Fly Pigman']],33:[['Nurse Zombie']],34:[['Blaze']],
 35:[['Angry Prisoner Zombie'],['Angry Prisoner Zombie Minion'],['Angry Prisoner Zombie Follower']],
 36:[['Corrupeted Pigman'],['Headless Pigman']],37:[['Warden']]}
# Footnotes in the source HP row refer to later absolute HP, not a difficulty multiplier.
NOTES={'Prisoner Zombie':[None,25,26],'Celled Prisoner Zombie':[None,25,26],
 'Prisoner Pigman':[None,27,28],'Celled Prisoner Pigman':[None,27,28],'Guard Zombie':[None,29,31],
 'Baby Prisoner Pigman':[None,33,34],'Tank Zombie':[None,35,36],'Shady Skeleton':[None,37,38],
 'Bomb':[None,39,40],'Human Zombie':[None,41,42],'King Drowned':[None,44,45],
 'Tank Drowned':[None,46,47],'Basketball Zombie':[None,48,49],'Blaze':[None,52,53]}
families=[]
for table in json.loads(SOURCE.read_text())['health_tables']:
    index=table['source_table'];names=NAMES[index];triples=table['normal_hard_rip_hp_triples']
    assert len(names)==len(triples),(index,names,triples)
    for aliases,hps in zip(names,triples):
        for name in aliases:
            health={};children={};notes={}
            for i,mode in enumerate(('normal','hard','rip')):
                health[mode]=[dict(round=1,wave=1,hp=hps[i])]
                note=NOTES.get(name,[None]*3)[i]
                if note is None:continue
                text=footnotes[str(note)];notes[mode]=dict(id=note,text=text)
                if name=='Blaze':
                    extra=[(11,48 if mode=='hard' else 53),(21,50 if mode=='hard' else 55)]
                else:extra=[(int(r),int(hp)) for r,hp in re.findall(r'라운드\s*(\d+):\s*(\d+)\s*HP',text)]
                for r,hp in extra:
                    if name=='Guard Zombie' and r==30:
                        children.setdefault('Warden',{}).setdefault(mode,[]).append(dict(round=r,wave=1,fields={'health':hp}))
                    else:health[mode].append(dict(round=r,wave=1,hp=hp))
            row=dict(name=name,health_by_difficulty=health,child_attribute_deltas=children,
                source_table=index,source_rows=table['raw_rows'],source_footnotes=notes,combat_overrides={})
            if name=='Angry Prisoner Zombie':
                health['normal'][0]['melee_damage_hp']=10
                row['melee_damage_source']='KR Prison boss prose explicitly states10HP against an unarmored player on Normal. Other difficulty damage retains the declared project choices.'
            if name in ('Angry Prisoner Zombie','Angry Prisoner Zombie Minion'):
                child='Angry Prisoner Zombie Minion' if name=='Angry Prisoner Zombie' else 'Angry Prisoner Zombie Follower'
                row['death_offspring_quotas']={child:3,'Guard Zombie':3}
                row['death_offspring_source']='JP Prison boss entries and KR Angry Prisoner Zombie prose both specify three descendants plus three Guards at each death generation.'
            if name=='Frost Zombie':
                row['combat_overrides']={'melee_slowness':{'duration_ticks':100,'amplifier':2,'probability':1.0}}
                row['behavior_choice']='JP says hit applies Slowness III for 5s; KR says probabilistic without exact probability. Working JP 100% choice; not original-server verified.'
            if name=='Nurse Zombie':
                row['combat_overrides']={'traits':{'heal_hp':2,'heal_ticks':120}}
                row['behavior_choice']='KR specifies self-heal 2 HP each 6s; JP describes nearby healing. Working self-heal choice; aura remains unresolved.'
            if name in ('Prisoner Skeleton','Shady Skeleton','Human Zombie','Bomb','King Drowned','Drowned'):
                skill=dict(kind='arrow',range=18,windup_ticks=10,cooldown_ticks=40,count=1,interval_ticks=0,
                    damage_hp=3,speed=1.2,gravity=.05,spread_degrees=0)
                if name=='Human Zombie':
                    skill.update(kind='hitscan',count=3,interval_ticks=3,cooldown_ticks=50,damage_hp=2,speed=0,gravity=0)
                elif name=='Bomb':
                    skill.update(kind='thrown_item',projectile_material='TNT',damage_hp=4,speed=.8,gravity=.025,
                        blast_radius=3,blast_linear_falloff=True)
                    row['combat_overrides'].update(melee_enabled=False,on_death_explosion=dict(radius=2.5,damage_hp=4,linear_falloff=True))
                elif name in ('Drowned','King Drowned'):
                    skill.update(kind='thrown_item',projectile_material='PRISMARINE_SHARD',damage_hp=18 if name=='King Drowned' else 6,
                        speed=.9,gravity=.02)
                row['combat_overrides']['skill']=skill
                row['combat_working_choices']='Source attack role and Human three-shot count are retained. Range, timing, ballistics, ordinary shot damage, Bomb radius/damage and linear AABB falloff are explicit engineering choices. King Drowned18HP follows KR prose; JP describes its attack qualitatively as low. No native/server measurement is claimed.'
            if name in ('Inferno Pigman','Fly Zombie','Fly Pigman'):
                row['combat_overrides']['skill']=dict(kind='melee_ignite',fire_ticks=40)
                row['combat_working_choices']='JP names ignition on melee (KR also confirms Fly/Fry ignition).40tick fire duration adopts the existing project combat cadence, not a measured original duration.'
            if name.startswith('Fly '):row['source_name_alias']='Fry '+name[4:]
            families.append(row)
assert len(families)==35 and len({r['name'] for r in families})==35
result=dict(schemaVersion=1,profileId='prison_v1',status='source_health_and_explicit_behavior_inputs_not_complete_enemy_profile',
    families=families,sources=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in (SOURCE,HTML,JP)],
    notes=['HP is absolute for each difficulty/stage; do not multiply by old-map HP modifiers.',
        'Guard Zombie R30 footnote HP belongs to Warden children, not all earlier Guards.',
        'Source states RIP round30 has two Wardens; Normal round quota must not be copied to RIP.',
        'Escape Warden child HP depends on the current round; unnamed stage values remain unverified.',
        'Angry Prisoner root/minion death quotas are independently stated by JP and KR prose; no new timer or condition is inferred.',
        'Movement, base melee damage, appearances, spawns and remaining skills are not supplied by this health table.',
        'Ranged/ignition roles are supplemented from retained JP/KR prose; selected timings/ballistics/damage are explicitly marked working choices, not health-table facts.'],
    full_profile_compiled=False,native_combat_validated=False,released=False)
out=ROOT/'docs/implementation-kit/prison/data/prison-enemies.json';out.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(families=len(families),health_stages=sum(len(s) for r in families for s in r['health_by_difficulty'].values()),warden_child_hp=sum(len(s) for r in families for child in r['child_attribute_deltas'].values() for s in child.values()))))

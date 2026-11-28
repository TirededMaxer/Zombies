"""Assemble the complete compilable Prison candidate, retaining explicit fidelity/acceptance gaps."""
from pathlib import Path
import copy,csv,hashlib,json,math
ROOT=Path(__file__).resolve().parents[2];D=ROOT/'docs/implementation-kit/prison/data';E=ROOT/'docs/research/prison/extracted';SHARED=ROOT/'docs/implementation-kit/working-profile/data';RES=ROOT/'src/main/resources/profiles/prison_v1'
def read(p):return json.loads(p.read_text())
def save(n,v):(D/(n+'.json')).write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n')
def base(n):return read(SHARED/(n+'.json'))
sp=read(D/'spatial-adopted.json');bindings=read(E/'map-interaction-bindings.json');econ=read(D/'economy-adopted.json');perks=read(D/'perks-player-adopted.json');weapons=read(D/'weapon-runtime-adopted.json')['weapons']
blocks={(int(r['x']),int(r['y']),int(r['z'])):int(r['id'])for r in csv.DictReader((ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv').open())}
floors=read(E/'region-floor-samples.json');floor_by={r['id']:{tuple(p)for p in r['floor_cells']}for r in sp['regions']}
avoid=[r['stand']for r in sp['interactions']]+[r['position']for r in sp['player_spawns']]
avoid +=[w['inside_landing']for w in sp['windows']]
avoid +=[b['position']for d in sp['doors']for b in d['closed_blocks']]
chests=[];scene=[]
chest_references={row['region_id']:row for row in read(E/'chest-reference-anchors.json')['sites']}
for region in('cell_block','shower_room','library','yard','offices','stockage','the_deep'):
    if region in chest_references:
        chest=copy.deepcopy(chest_references[region])
        for block in chest['pair_blocks']:
            position=tuple(block['position'])
            assert blocks.get(position,0)==0 and position in floor_by[region],position
        chests.append(chest);scene+=chest['pair_blocks']
        avoid.append([sum(block['position'][i]+.5 for block in chest['pair_blocks'])/2 for i in range(3)])
        continue
    candidates=[]
    for f in floors:
        if f['region_id']!=region:continue
        fx,y,fz=f['feet'];x,z=math.floor(fx),math.floor(fz)
        if y!=int(y):continue
        y=int(y)
        if not all((x+dx,y,z+dz)in floor_by[region]for dx in(-1,0,1,2)for dz in(-2,-1,0,1)):continue
        if any(blocks.get((x+dx,y+dy,z+dz),0)!=0 for dx in(0,1)for dy in(0,1,2)for dz in(-2,-1,0)):continue
        center=[x+1,y+.5,z+.5]
        if any(sum((a[i]-center[i])**2 for i in range(3))<16 for a in avoid):continue
        candidates.append((x,y,z))
    assert candidates,region
    x,y,z=min(candidates);pair=[dict(position=[x+dx,y,z],id=54,data=2)for dx in(0,1)]
    chests.append(dict(site_id='chest_'+region,region_id=region,position=dict(x=x,y=y,z=z),
        interaction_stand=[x+1,y,z-1.5],pair_blocks=pair,gold=1000,
        origin='Explicit working chest placement on measured open native floor. Original count/location is unverified; no source building block is overwritten.'))
    scene+=pair;avoid.append([x+1,y,z+.5])
sp['chest_sites']=chests;sp['scene_blocks']=scene;save('spatial-adopted',sp)
archive=[]
for nbt in read(E/'downloaded-map-entities.json'):
    x,y,z=nbt['Pos']
    if -5<=x<=30 and 55<=y<=58 and -26<=z<=-23:continue
    assert nbt['id']=='ArmorStand'
    archive.append(dict(id='prison_archive_'+str(len(archive)).zfill(3),nbt=nbt,interaction_id=None))
assert len(archive)==96
save('map-models-adopted',dict(status='exact96retained_archive_entities_no_proximity_reclassification',armor_stands=archive,paintings=[],tile_entities=[],
    source='Exact UUID/NBT from downloaded entities, excluding the26helper samples removed by prepare-gameplay-map.py. Decorative and teleporter models are retained; no inferred shop replacement is authorized.'))
save('map-conversion-report',dict(profileId='prison_v1',source='Downloaded Prison-1.8.9 template',source_sha256='43bbf131933d77096cf1ba624d75455d3248c5df03d0298be1187c74e2b0eb50',
    note=f'Scene installs only{len(scene)}air-substrate chest blocks. Original chest locations/count remain unverified.'))
wave=base('wave-design');wave.update(status='Prison_source_Normal_and_explicit_working_Hard_RIP',lifecycle=[],summary=[dict(difficulty=m,rounds=30,waves=91,scheduled=n)for m,n in [('normal',1220),('hard',1343),('rip',1583)]],
    allocation=dict(origin='Normal source table; Hard/RIP explicit subgroup allocation andR7extraWolf. See rounds-designed files.'),attribute_disambiguation=[],remaining=['Exact original Hard/RIP per-wave composition and candidate numeric source comparison'])
save('wave-design',wave)
initial_chests=[c['site_id']for c in chests if c['region_id']!='cell_block']
ch=base('chest-migration');ch.update(status='Prison_source_prize_pool_shared_transactions',initial_site=initial_chests[0],initial_sites=initial_chests,candidate_sites=chests,
    remaining=['Original chest count/locations and exact model/labels require source comparison.'])
pool=['flamethrower','the_puncher','gold_digger','zombie_zapper'];skillpool=['heal','lightning_rod']
ch['prize_pool'].update(weapons=pool,skills=skillpool,weights={p:1 for p in pool+skillpool},direct_purchase_weapons=econ['wall_weapons']);save('chest-migration',ch)
power=base('powerups-adopted');patterns=read(ROOT/'docs/research/prison/sources/nmz-powerup_patterns.json')['maps']['prison']
power.update(status='Prison_retained_fixed_community_patterns_with_explicit_shared_drop_policy',round_patterns={k:[r['rounds']for r in v]for k,v in patterns.items()},cleanup_rounds=[10,20,30],random_double_gold_chance=.1,
    schedule='Choose one of two sequences per scheduled kind at match start. Actual primary-kill timing and10percent Double Gold chance retain the project drop policy; not an original-server measurement.')
save('powerups-adopted',power)
ui=base('ui-layouts');catalog=base('ui-catalog');texts={r['key']:r for r in catalog['entries']}
waiting=read(E/'prison-waiting-scene-candidates.json')['sites']
ui['leaderboards'].update(rounds_anchor=waiting['rounds'],winspeed_anchor=waiting['winspeed'],
    placement='Independent Prison Cell Block candidates on measured clear native columns. Original pregame board positions are unverified; no Dead End Alley coordinates or building edits.')
practice=ui['practice'];practice['shared_type_reference']={key:practice.pop(key)for key in ['source_url','source_time_seconds','source_game_date']if key in practice}
practice.update(position=waiting['practice'],yaw=90.0,positions='One stationary bare adult practice zombie on measured Cell Block floor, facing the waiting spawn.',
    position_origin='Independent Prison candidate from downloaded native block/floor survey; original Prison training position unverified.',
    entity_origin='Shared project practice target type retained; original Prison pregame target appearance unverified.')
def text(key,en,zh):texts[key]=dict(key=key,en_us=en,zh_cn=zh,origin='Prison working localized projection; original literal wording/colors unverified.')
for color,en,zh in [('green','Green','绿色'),('yellow','Yellow','黄色'),('red','Red','红色'),('black','Black','黑色')]:
    text('prison.door.requires.'+color+'_key_pass','%prefix%&cYour team needs the &f'+en+' Key Pass&c to open this door.','%prefix%&c开启这扇门需要团队先获得&f'+zh+'通行卡&c。')
text('WeaponsChest/NotActive','%prefix%&cThis Lucky Chest is not active right now! Find the active Lucky Chest in %area%.','%prefix%&c这个武器箱当前不可用！当前启用的武器箱位于%area%。')
texts['score.map'].update(en_us='&fMap: &aPrison',zh_cn='&f地图： &a监狱风云',
    origin='Prison profile identity and user-provided Chinese map name; shared waiting palette retained. Original server literal wording remains unverified.')
for key in ['Shop/Perks/RequiresPower','UltimateMachine/RequiresPower','TeamMachine/RequiresPower']:
    row=texts[key];row['en_us']=row['en_us'].replace('the &a&lPower Station','&a&lThe Deep');row['zh_cn']=row['zh_cn'].replace('发电站','深渊')
    row['origin']='Shared project power-off wording/palette with Prison power-switch room binding from spatial-adopted.json; original literal Prison message unverified.'
health_lore=['Gain 4 maximum HP per tier, up to 7 tiers.','每级增加4点最大生命值，最多7级。']
ui['perk_lore']['extra_health']=health_lore
texts['perk.extra_health.lore'].update(en_us='&7'+health_lore[0],zh_cn='&7'+health_lore[1],
    origin='Prison seven-tier +4HP rule from perks-player-adopted.json; shared project lore palette retained.')
# Committed attacker/boss feedback uses these dynamic keys, beyond static menu/hologram references.
# Keep accepted shared translations; new families retain their source English name in both locales.
shared_name_keys={row['key']for row in read(ROOT/'docs/development/contracts/engineering-messages.json')['entries']}
for family in read(D/'prison-enemies.json')['families']:
    name=family['name'];key='mob.name.'+name.lower().replace(' ','_')
    if key not in texts and key not in shared_name_keys:
        text(key,name,name);texts[key]['source_label']='prison-enemies.json#/families canonical English name; original Chinese localization unverified'
names={'knife':('Knife','小刀'),'the_puncher':('The Puncher','重拳'),'the_baller':('The Baller','篮球手'),'pistol':('Pistol','手枪'),'rifle':('Rifle','步枪'),'shotgun':('Shotgun','霰弹枪'),'sniper':('Sniper','狙击枪'),'rocket_launcher':('Rocket Launcher','火箭筒'),'nail_gun':('Nail Gun','射钉枪'),'rail_gun':('Rail Gun','轨道枪'),'black_hole_gun':('Black Hole Gun','黑洞枪'),'flamethrower':('Flamethrower','火焰喷射器'),'gold_digger':('Gold Digger','淘金者'),'zombie_zapper':('Zombie Zapper','僵尸电击枪'),'double_barrel_shotgun':('Double Barrel Shotgun','双管霰弹枪')}
pascal=lambda n:''.join(w.title()for w in n.split('_'))
items=[];template=next(r for r in ui['active_weapon_items']if r['weapon_id']=='pistol'and r['level']==0)
for w in weapons:
    id=w['weapon_id'];en,zh=names[id]
    text('legacy/Weapon/'+pascal(id)+'/DisplayName',en,zh)
    for level in w['levels']:
        n=level['level'];key=f'weapon.active.{id}.{n}';suffix=(''if not n else ' Ultimate'+(' '+str(n)if n>1 else''));text(key,'&6'+en+suffix,'&6'+zh+(''if not n else ' '+str(n)))
        row=copy.deepcopy(template);row.update(weapon_id=id,level=n,material=w['material']or'IRON_BARDING',display_name_key=key,description_keys=[],identity_nbt={'zombies.weapon':id,'zombies.level':n},runtime_stats_ref=f'weapon-runtime-adopted.json#/weapons/{id}/levels/{n}')
        items.append(row)
ui['active_weapon_items']=items
for slot in ui['inventory']['alive']:
    if slot['slot']==4:slot['content']='SKILL'
for p in perks['perks']:
    id=p['id'];label=' '.join(w.title()for w in id.split('_'));key='legacy/Perks/'+pascal(id)+'/DisplayName'
    if key not in texts:text(key,label,{'golden_bullets':'黄金子弹','mega_critical_bullets':'超级暴击子弹'}.get(id,label))
    if 'perk.'+id+'.lore'not in texts:text('perk.'+id+'.lore',label,label)
texts['legacy/Perks/Speed/DisplayName'].update(zh_cn='&9&l迅捷',
    origin='Prison Chinese name transcribed from original film2466s; existing project palette retained.')
skills=read(RES/'data/prison-skills.json')
for row in skills['texts']:texts[row['key']]=copy.deepcopy(row)
for s in skills['skills']:
    assert s['item']['name_key']in texts
    assert all(key in texts for key in s['item']['description_keys'])
save('ui-layouts',ui)
holo=base('holograms-adopted');templates=holo['entries'];entries=[]
armor_localization=read(E/'prison-armor-localization.json')['labels']
def tpl(prefix):return copy.deepcopy(next(r for r in templates if r['id'].startswith(prefix)))
anchors={r['id']:r for r in bindings['anchors']}
for at in sp['interactions']:
    kind=at['kind'];options=at['source'];center=[v+.5 for v in at['position']];src=anchors[at['evidence']['wiki_record']]
    center=src.get('display_center',center)
    # Panel samples are block centers. Place the display beyond the solid face.
    center=[center[i]+at['panel_normal'][i]*.8 for i in range(3)]
    if at['id']=='perk_fast_revive':center[1]+=.3
    if kind=='weapon':r=tpl('weapon_');item=options['weaponType'].lower();r.update(icon=next(w['material']or'IRON_BARDING'for w in weapons if w['weapon_id']==item),owned_price=options['refillPrice'],params=dict(weaponName=item,goldValue=options['purchasePrice']))
    elif kind=='armor':
        r=tpl('armor_');key='armor.'+options['quality']+'.'+options['part'];label=options['quality'].title()+' '+options['part'].replace('_',' ').title();text(key,'&a'+label,'&a'+armor_localization[key])
        r.update(icon=options['quality']+'_'+('CHESTPLATE'if options['part']in('CHEST_AND_BOOTS','CHESTPLATE')else'LEGGINGS'if options['part']=='LEGGINGS'else'HELMET'if options['part']in('HELMET_AND_LEGGINGS','HELMET')else'BOOTS'),line_keys=[key,'Shop/Armor/NotUnlocked'],state_sets={'unowned':[key,'Shop/Armor/NotUnlocked'],'owned':[key,'Shop/Armor/Unlocked']},params=dict(goldValue=options['price']))
    elif kind=='perk':r=tpl('perk_');id=options['perk'].lower();r.update(icon=next(p['material']for p in perks['perks']if p['id']==id),params=dict(perkName=id,goldValue=options['gold']))
    elif kind=='skill':
        r=tpl('weapon_');key='skill.deployable_turret.name';r.update(icon='TRIPWIRE_HOOK',owned_price=0,line_keys=[key,'Shop/Weapon/NotUnlocked'],state_sets={'unowned':[key,'Shop/Weapon/NotUnlocked'],'owned':[key,'Shop/Armor/Unlocked']},params=dict(goldValue=options['purchasePrice']))
    else:r=tpl(kind);r['params']={'goldValue':econ['prices']['power'if kind=='power_switch'else'ultimate_per_level']}if kind!='team_machine'else{}
    r.update(id=at['id'],region_id=at['region_id'],anchor=[center[0],center[1]+.2,center[2]],icon_anchor=[center[0],center[1]+.9,center[2]])
    r['anchor_origin']='Derived Prison panel center plus0.8block outward along the measured panel normal; project display placement, original entity coordinates unverified.'
    if at['id']=='perk_fast_revive':r['anchor_origin']+=' Text and icon are raised0.3block to clear the protruding white base at the English off footer.'
    if kind=='perk':
        r['icon_anchor'][1]-=.5
        r['anchor_origin']+=' Speed icon lowered0.5block after native inspection of the shared raised-hand model above its slab cap.'
    if kind in ('armor','weapon'):r['icon_anchor'][1]=r['anchor'][1]+1.2
    if kind in ('armor','weapon','skill'):
        r['anchor'][1]-=1.35
        r['icon_anchor'][1]-=1.35
        r['anchor_origin']+=' Text and item lowered together1.35blocks after the user normal-eye-height review.'
    if at['id']=='weapon_black_hole_gun':
        r['anchor'][1]+=.5
        r['icon_anchor'][1]+=.5
        r['anchor_origin']+=' Half-block panel offset compensated by0.5block after its price intersected the HUD in the horizontal-view check.'
    if kind=='armor' and options['part']in('HELMET_AND_LEGGINGS','HELMET'):
        r['icon_anchor'][1]-=.25
        r['anchor_origin']+=' Head equipment lowered another0.25block after native horizontal-view clipping review.'
    if kind=='skill':
        r['icon_anchor'][1]-=.45
        r['anchor_origin']+=' Hand-held turret icon lowered another0.45block after native horizontal-view review.'
    entries.append(r)
for door in sp['doors']:
    if not door.get('purchase_enabled',True):continue
    r=tpl('door_');ps=[b['position']for b in door['closed_blocks']];r.update(id=door['id'],anchor=[(min(p[i]for p in ps)+max(p[i]for p in ps)+1)/2 for i in range(3)],params=dict(doorName=door['regions'][1],goldValue=door['price']));r['anchor'][1]-=1.15;entries.append(r)
for c in chests:
    r=tpl('chest_');ps=[b['position']for b in c['pair_blocks']]
    center=[sum(p[i]+.5 for p in ps)/len(ps)for i in range(3)]
    center[1]+=1.6
    r.update(id=c['site_id'],region_id=c['region_id'],anchor=center,
        anchor_origin='Double chest horizontal center with the shared accepted2.1block text height above its base. Prison site coordinates remain adopted candidates.')
    entries.append(r)
text('prison.teleporter.name','&aTeleporter','&a传送器')
text('prison.teleporter.use','&6Right click -250Gold','&6右键使用 -250金币')
text('prison.teleporter.off','&cRequires power','&c需要电力')
text('prison.electrocuted','&cYou are being electrocuted! Get out of the water!','&c你正在触电！快离开水面！')
text('prison.electricity.cause','Electrocution','触电')
text('prison.turret.pad','&aTurret teleporter progress: %count%/6','&a炮塔传送器进度：%count%/6')
text('prison.turret.quantum','&dQuantum Turret unlocked!','&d量子炮塔已解锁！')
text('prison.turret.secret','&aThe secret wall has opened!','&a秘密墙已开启！')
for pad in read(D/'prison-teleporters.json')['pads']:
    x,y,z=pad['landing'];entries.append(dict(id=pad['id'],region_id=pad['region_id'],anchor=[x,y+1.2,z],line_keys=['prison.teleporter.name','prison.teleporter.use'],state_sets=dict(on=['prison.teleporter.name','prison.teleporter.use'],off=['prison.teleporter.name','prison.teleporter.off']),params={}))
holo['entries']=entries;save('holograms-adopted',holo);catalog['entries']=list(texts.values());save('ui-catalog',catalog)
effects=base('effects-adopted');old=copy.deepcopy(effects['weapon_profiles']);aliases={'the_baller':'the_puncher','nail_gun':'shotgun','rail_gun':'sniper','black_hole_gun':'elder_gun','double_barrel_shotgun':'shotgun'}
effects['weapon_profiles']={w['weapon_id']:old[w['weapon_id']if w['weapon_id']in old else aliases[w['weapon_id']]]for w in weapons};save('effects-adopted',effects)
particles=base('particle-presets');ordinary=copy.deepcopy(particles['mob_event_bindings']['Zombie']);particles['mob_event_bindings']={m['name']:copy.deepcopy(ordinary)for m in read(D/'mob-combat-adopted.json')['mobs']};save('particle-presets',particles)
events=read(ROOT/'docs/development/contracts/event-bindings.json')
for binding in events['bindings']:
    if binding['text_key']=='WeaponsChest/NotActive':binding['required_placeholders']=['prefix','area']
save('event-bindings',events)
mapping={'mob-visuals-adopted':'mob-visuals-candidate','mob-head-textures':'mob-head-textures-candidate','prison-warden':'prison-warden-candidate','prison-boiler':'prison-boiler-candidate','prison-escape':'prison-escape-candidate','prison-parts':'prison-parts-candidate'}
for target,source in mapping.items():save(target,read(D/(source+'.json')))
own={'spatial-adopted','map-models-adopted','map-conversion-report','wave-design','mob-attributes-adopted','mob-combat-adopted','mob-visuals-adopted','mob-head-textures','weapon-runtime-adopted','economy-adopted','perks-player-adopted','powerups-adopted','chest-migration','ui-catalog','ui-layouts','holograms-adopted','effects-adopted','particle-presets','event-bindings','rounds-designed-normal','rounds-designed-hard','rounds-designed-rip'}
extra=['prison-enemies','prison-buildables','prison-skills','prison-turret','prison-workbenches','prison-crafting-ui','prison-parts','prison-warden','prison-boiler','prison-escape','prison-teleporters','prison-skill-runtime']
manifest=read(ROOT/'src/main/resources/profile-manifest.json');manifest['profileId']='prison_v1'
for row in manifest['files']:
    name=Path(row['path']).stem
    if name in own:row['path']='profiles/prison_v1/data/'+name+'.json'
for name in extra:manifest['files'].append(dict(path='profiles/prison_v1/data/'+name+'.json'))
for name in sorted(own|set(extra)-{'prison-buildables','prison-skills','prison-turret'}):
    (RES/'data'/(name+'.json')).write_text((D/(name+'.json')).read_text())
for row in manifest['files']:
    p=ROOT/'src/main/resources'/row['path']
    if not p.exists():p=(ROOT/'docs/development/contracts'/Path(row['path']).name)if'/contracts/'in row['path']else SHARED/Path(row['path']).name
    row['sha256']=hashlib.sha256(p.read_bytes()).hexdigest()
counts=manifest['expectedCounts'];counts.update(documents=len(manifest['files']),weaponFamilies=15,weaponLevels=39,mobFamilies=35,visuals=46,roundsPerDifficulty=30,waves=273,
    scheduledTotals=dict(normal=1220,hard=1343,rip=1583),spatial=dict(regions=22,doors=25,windows=62,chest_sites=len(chests),interactions=33),chestPool=6,skillFamilies=3)
(RES/'profile-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(documents=len(manifest['files']),chest_candidates=len(chests),shop_interactions=33,full_profile_compiled=False)))

"""Compile the Bad Blood map delta, reusing unchanged shared documents by reference.

This builds a reviewable runtime profile. Catalog admission is a separate step
following native geometry and gameplay verification.
"""
from pathlib import Path
import copy,json,re,hashlib,shutil,csv
R=Path(__file__).resolve().parents[2];D=R/'docs/implementation-kit/bad-blood/data';BASE=R/'docs/implementation-kit/working-profile/data';RES=R/'src/main/resources/profiles/bad_blood_v1';RES.mkdir(parents=True,exist_ok=True)
def load(n):return json.loads((BASE/(n+'.json')).read_text())
def own(n):return json.loads((D/(n+'.json')).read_text())
def save(n,d):(D/(n+'.json')).write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def slug(n):return re.sub(r'[^a-z0-9]+','_',n.lower()).strip('_')
sp=own('spatial-adopted');survey=json.load(open(R/'docs/research/bad-blood/sources/spatial-survey.json'))
econ=load('economy-adopted');econ['wall_weapons']=['rifle','shotgun','sniper'];econ['status']='Bad Blood prices from map guides; shared transaction rules inherited';save('economy-adopted',econ)
pp=load('perks-player-adopted');pp['perks']=[p for p in pp['perks'] if p['id']!='flame_bullets']
for p in pp['perks']:
 if p['id']=='extra_health':p['max_level']=3;p['effect']['max_health_add']=4;p['source']='Bad Blood Extra Health: three purchases, +4HP each; guide source-index.json'
pp['armor']['shops']=[]
inter=[]
for p in survey['wall_panels']:
 item=p['item_candidate'];region=p['region_candidate'];pos=p['center_block'];normal=p['outward_normal_candidate'];src={}
 if item in ['shotgun','rifle','sniper']:
  kind='weapon';src={'weaponType':item.upper(),'purchasePrice':econ['prices'][item],'refillPrice':econ['refill_prices'][item]};id='weapon_'+item
 else:
  kind='armor';q,part=item.split('_');quality=q.upper();part='UPPER_BODY' if part=='upper' else 'LOWER_BODY';price={'leather_upper':250,'gold_lower':400,'iron_lower':700,'iron_upper':800}[item]
  src={'position':dict(zip(['x','y','z'],pos)),'price':price,'part':part,'quality':quality};id='armor_'+item;pp['armor']['shops'].append({'source':src,'slots':['HELMET','CHESTPLATE'] if part=='UPPER_BODY' else ['LEGGINGS','BOOTS']})
 clicks=[]
 for a in range(-1,2):
  for y in range(-1,2):clicks.append([pos[0]+(a if normal[2] else 0),pos[1]+y,pos[2]+(a if normal[0] else 0)])
 inter.append({'id':id,'kind':kind,'region_id':region,'position':pos,'stand':[pos[0]+.5+normal[0]*1.5,pos[1]-1,pos[2]+.5+normal[2]*1.5],'click_blocks':clicks,'source':src,'panel_normal':normal})
# Legacy button/lever attachment encodes the room-facing normal.
B={tuple(r[:3]):r[3:] for r in json.load(open('/private/tmp/zombies-bad-blood-blocks.json'))}
B.update({tuple(r['position']):[r['id'],r['data']] for r in survey['runtime_scene_blocks']})
def facing(pos):
 block,data=B[tuple(pos)];data=data&7
 return ({1:[1,0,0],2:[-1,0,0],3:[0,0,1],4:[0,0,-1]} if block in [69,77,143] else {}).get(data,[0,0,-1])
for b in survey['buttons']:
 item=b['item_candidate'];pos=b['block'];region=b['region_candidate']
 if item=='power_candidate':kind='power_switch';id='power_switch';src={'gold':econ['prices']['power']}
 elif item=='ultimate_machine':kind='ultimate_machine';id=item;src={}
 else:kind='perk';id='perk_'+item;src={'perk':item.upper(),'gold':econ['perk_prices'][item]}
 normal=facing(pos)
 inter.append({'id':id,'kind':kind,'region_id':region,'position':pos,'stand':[pos[0]+.5+normal[0]*1.5,pos[1]-1,pos[2]+.5+normal[2]*1.5],'source':src,'panel_normal':normal})
tm=survey['team_machine'];pos=tm['block'];inter.append({'id':'team_machine','kind':'team_machine','region_id':'great_hall','position':pos,'stand':[pos[0]+.5+facing(pos)[0]*1.5,pos[1]-1,pos[2]+.5+facing(pos)[2]*1.5],'source':{},'panel_normal':facing(pos)})
native_floor=R/'docs/research/bad-blood/sources/native-floor.csv'
if native_floor.exists():
 floors={(int(r['x']),float(r['y']),int(r['z'])) for r in csv.DictReader(native_floor.open())}
 region_cells={r['id']:{tuple(p) for p in r['floor_cells']} for r in sp['regions']}
 for at in inter:
  preferred=at['stand'];candidates=[p for p in floors if (p[0],int(p[1]),p[2]) in region_cells[at['region_id']]]
  p=min(candidates,key=lambda p:(p[0]+.5-preferred[0])**2+(p[1]-preferred[1])**2+(p[2]+.5-preferred[2])**2)
  at['stand']=[p[0]+.5,p[1],p[2]+.5]
  if 'panel_normal' in at:
   axis=0 if at['panel_normal'][0] else 2
   sign=1 if at['stand'][axis]>at['position'][axis]+.5 else -1
   at['panel_normal']=[sign if axis==0 else 0,0,sign if axis==2 else 0]
# A double chest's reference stand must be on native room floor in front of its facing,
# within the shared three-block purchase radius, rather than inside its second half.
for c in sp['chest_sites']:
 blocks=c['pair_blocks'];center=[sum(b['position'][i]+(.5 if i!=1 else 0) for b in blocks)/len(blocks) for i in range(3)]
 normal={2:[0,0,-1],3:[0,0,1],4:[-1,0,0],5:[1,0,0]}[blocks[0]['data']]
 preferred=[center[i]+normal[i]*2 for i in range(3)]
 candidates=[v for v in floors if (v[0],int(v[1]),v[2]) in region_cells[c['region_id']] and sum((v[i]+(.5 if i!=1 else 0)-center[i])**2 for i in range(3))<=9]
 v=min(candidates,key=lambda v:(sum((v[i]+(.5 if i!=1 else 0)-preferred[i])**2 for i in range(3)),v))
 c['interaction_stand']=[v[0]+.5,v[1],v[2]+.5]
sp['interactions']=inter;sp['scene_blocks']=survey['runtime_scene_blocks'];save('spatial-adopted',sp);save('perks-player-adopted',pp)
ch=load('chest-migration');ch['initial_site']='chest_mansion';ch['initial_sites']=['chest_'+r for r in ['mansion','library','balcony','crypts','dungeon']];ch['candidate_sites']=sp['chest_sites'];pool=ch['prize_pool'];pool['direct_purchase_weapons']=econ['wall_weapons'];pool['weapons']=sorted(set(load('effects-adopted')['weapon_profiles'])-set(econ['wall_weapons'])-{'pistol','knife','practice_gun'});pool['weights']={w:1 for w in pool['weapons']};save('chest-migration',ch)
models=json.load(open(R/'docs/research/bad-blood/sources/community-mob-models.json'));model_by={m['name']:m['entity'] for m in models};model_by['Gertrude']=model_by['Gertude'];model_by['Pig Zombie']=model_by['Zombie Pigman'];model_by['Zombie Wolf']=model_by['Wolf Zombie']
head_rows=own('mob-head-textures')
if not any(t['name']=='BB_KingSlime_Crowned' for t in head_rows):
 import base64
 value=base64.b64encode(json.dumps({'textures':{'SKIN':{'url':'http://textures.minecraft.net/texture/a1217de1adf13c994504a46f3d74ba12cff823d01dc79c2debb38f430caaad09'}}},separators=(',',':')).encode()).decode()
 head_rows.append({'name':'BB_KingSlime_Crowned','uuid':'568637df3a1fd85d004134872763d89e','unsigned_skull':True,'textures_property':{'name':'textures','value':value},'origin':'Crowned green slime reconstruction resource, https://mcheads.ru/en/monsters/envb (84228); original Hypixel texture identity unverified'})
 save('mob-head-textures',head_rows)
if not any(t['name']=='BB_Invisible_Ghost' for t in head_rows):
 import base64
 value=base64.b64encode(json.dumps({'textures':{'SKIN':{'url':'http://textures.minecraft.net/texture/c70c7e7e4932e7f8bedae6fea90d8e31ae7c1f25eef6ac5e92a94d7ec1c753af'}}},separators=(',',':')).encode()).decode()
 head_rows.append({'name':'BB_Invisible_Ghost','uuid':'8c1cd5cbf9eb3bec8d1f8cf4d038b3ac','unsigned_skull':True,'textures_property':{'name':'textures','value':value},'origin':'Gray ghost substitute authorized by user on 2026-10-27; https://mcheads.ru/en/humanoid/ufqm; similar appearance, not the original Hypixel texture'})
 save('mob-head-textures',head_rows)
textures={t['name']:t for t in head_rows}
attributes=own('mob-attributes-adopted');families=[f['name'] for f in attributes['families']]
basecombat=load('mob-combat-adopted');template=copy.deepcopy(basecombat['mobs'][0]);mobs=[];variants=[];by={};sources={mode:own('source-rounds-'+mode) for mode in ['normal','hard','rip']}
entity={'Pig Zombie':'PIG_ZOMBIE','Zombie Wolf':'WOLF','Ellie':'WOLF','Slime':'SLIME','Witch':'WITCH','Cave Spider':'CAVE_SPIDER','Wither Skeleton':'WITHER_SKELETON','Wither':'WITHER','Creeper':'CREEPER','Charged Creeper':'CREEPER'}
base_damage={'Zombie':3,'Slime Zombie':3,'Slime':0,'Witch':2,'Zombie Wolf':3,'Werewolf':4,'Lily':5,'Ellie':6,'Pig Zombie':5,'Empowered Zombie':7,'Wither Zombie':7,'Wither Skeleton':6,'Invisible Zombie':6,'Creeper':0,'Charged Creeper':0,"Herobrine's Minion":8,'King Slime':6,'Wither':0,'Herobrine':9,'Adam':6,'Steve':6,'Clarence':9,'Gertrude':8,'Cave Spider':4}
# Each source stage gets its own appearance, preserving difficulty-specific hands.
color={'black':0,'lime':0x80c71f,'grey':0x808080,'red':0xb02e26,'blue':0x3c44aa,'yellow':0xfed83d,'purple':0x8932b8}
hand_map={'wooden axe':'WOOD_AXE','stone axe':'STONE_AXE','iron axe':'IRON_AXE','diamond axe':'DIAMOND_AXE','stone sword':'STONE_SWORD','iron sword':'IRON_SWORD','diamond sword':'DIAMOND_SWORD','gold sword':'GOLD_SWORD','slimeball':'SLIME_BALL'}
for name in families:
 mob=copy.deepcopy(template);mob.update(name=name,melee_base_hp=base_damage[name],boss=name in ['King Slime','Wither','Herobrine'],spawn_profile='slime_field' if name=='Slime' else 'field' if name in ['Wither Skeleton',"Herobrine's Minion"] else 'wither' if name=='Wither' else 'herobrine' if name=='Herobrine' else 'window',size=2 if name=='Slime' else None)
 mob['damage_growth']='multiply by1+0.02*(round-1), then difficulty final_attack_damage once'
 mob['damage_origin']='Selected effective combat damage; source attack/Strength are retained separately. Growth/difficulty uses inherited combat pipeline pending native balancing.'
 mob['immune']['instant_kill']=name in ['Lily','Ellie','Adam','Steve','Clarence','King Slime','Wither','Herobrine']
 for key in ['fire','poison','frozen','stun','knockback']:
  mob['immune'][key]=(name in ['Wither Skeleton','Wither'] or (name in ['King Slime','Herobrine','Clarence'] and key=='knockback') or (name=='Pig Zombie' and key in ['fire','poison']))
 if name=='Wither Skeleton':mob['headshot_shield']=True
 if name in ['Creeper','Charged Creeper']:
  mob['skill']={'kind':'self_explosion','trigger_radius':3,'windup_ticks':20,'cooldown_ticks':40,'radius':3 if name=='Creeper' else 5,'damage_hp':6 if name=='Creeper' else 10,'kill_self':True,'trigger_on_damage':name=='Charged Creeper'}
 elif name=='King Slime':mob['skill']={'kind':'summon','mob':'Slime','count':1,'interval_ticks':100,'max_alive':2}
 elif name=='Witch':mob['skill']={'kind':'potion','range':14,'windup_ticks':15,'cooldown_ticks':60,'count':1,'speed':1.0,'gravity':.05,'damage_hp':6,'blast_radius':4}
 elif name=='Wither':mob['skill']={'kind':'fireball_burst','range':20,'windup_ticks':20,'cooldown_ticks':60,'count':1,'speed':.55,'gravity':0,'damage_hp':3,'blast_radius':1.5}
 elif name=='Herobrine':mob['skill']={'kind':'summon','mob':"Herobrine's Minion",'families':["Herobrine's Minion",'Invisible Zombie'],'count':2,'interval_ticks':120,'max_alive':2}
 else:mob['skill']=None
 if name=='Slime Zombie':mob['skill']={'kind':'melee_only','on_death':{'mob':'Slime','count':1}}
 mobs.append(mob)
 for mode,source in sources.items():
  rows=[r for r in source['attribute_deltas'] if r['mob']==name and r['child_of'] is None]
  if not rows:rows=[r for r in source['attribute_deltas'] if r['mob']==name]
  misc=[r for r in source['area_triggered_mobs'] if r['mob']==name]
  if misc:rows=[dict(round=1,wave=1,fields=misc[0]['fields'])]
  if not rows and name=='Empowered Zombie' and mode=='normal':continue
  state={};by[name,mode]=[]
  for row in rows:
   state.update(row['fields']);eq=state.get('equipment_as_recorded','');gear={};hand=None;head=None
   for part in ['BOOTS','LEGGINGS','CHESTPLATE']:
    item=None;col=None
    if name in ['Adam','Steve','Clarence','Gertrude'] and not eq:
     # Normal source omits wardrobe; retain the existing reconstruction palette explicitly.
     col={'Adam':'blue','Steve':'red','Clarence':'yellow','Gertrude':'grey'}[name] if part=='CHESTPLATE' else 'purple' if name=='Clarence' and part=='BOOTS' else 'black' if part=='BOOTS' else 'grey';item='LEATHER_'+part
    else:
     # Full-set descriptions supply defaults; named pieces override them even when
     # they precede the full set ("iron chestplate + chain armour").
     pieces=list(re.finditer(r'(?:(black|white|grey|gray|lime|blue|red|yellow|purple) )?(leather|chain|iron|gold) (armour|chestplate and leggings|chestplate|leggings|pants|boots)',eq))
     for full in [True,False]:
      for match in pieces:
       shade,material,slot=match.groups()
       if (slot=='armour')!=full:continue
       slots=['BOOTS','LEGGINGS','CHESTPLATE'] if full else ['CHESTPLATE','LEGGINGS'] if slot=='chestplate and leggings' else [{'pants':'LEGGINGS','leggings':'LEGGINGS','boots':'BOOTS','chestplate':'CHESTPLATE'}[slot]]
       if part in slots:
        item={'chain':'CHAINMAIL','leather':'LEATHER','iron':'IRON','gold':'GOLD'}[material]+'_'+part
        col=(shade or 'black') if material=='leather' else None
    if item:
     gear[part]={'material':item}
     if col:gear[part]['display_color_rgb']=color['grey' if col=='gray' else col]
   raw=model_by.get(name,{})
   hats=raw.get('ArmorItems',[{},{},{},{}]);hat=hats[3] if len(hats)>3 else {}
   if name=='Wither Zombie':head={'material':'SKULL_ITEM','data':1}
   elif name=='Wither Skeleton':head={'material':'PUMPKIN'}
   elif name=='Invisible Zombie':head={'material':'SKULL_ITEM','data':3,'texture_ref':'BB_Invisible_Ghost'}
   elif name in ['Slime Zombie','King Slime','Werewolf','Lily','Adam','Steve','Clarence','Gertrude','Herobrine',"Herobrine's Minion"]:
    ref={'Slime Zombie':'MHF_Slime','King Slime':'BB_KingSlime_Crowned','Werewolf':'MHF_Wolf',"Herobrine's Minion":'MHF_Herobrine'}.get(name,hat.get('tag',{}).get('SkullOwner'))
    if ref not in textures:raise ValueError(('missing frozen head',name,ref))
    head={'material':'SKULL_ITEM','data':3,'texture_ref':ref}
   hand=next((v for k,v in hand_map.items() if k in state.get('hand_as_recorded','')),None)
   available=min(r['round'] for r in rows)
   if name=='Slime':available=min(available,min(rd['round'] for rd in source['rounds'] for w in rd['waves'] if 'Slime Zombie' in w['mob_quotas']))
   v={'id':f'bb_{slug(name)}_{mode}_{row["round"]}_{row["wave"]}','mob':name,'from_round':row['round'],'from_wave':row['wave'],'difficulties':[mode],'available_from_round':available,'entity_type_1_8':entity.get(name,'ZOMBIE'),'equipment':gear,'main_hand':hand,'head':head,'baby':name=='Ellie','angry':name in ['Zombie Wolf','Ellie'],'invisible':name=='Invisible Zombie','charged':name=='Charged Creeper','origin':'edcr1 equipment text; community named head references; dye RGB working choice'}
   variants.append(v);by[name,mode].append(v)
# Duplicate deltas at one stage are merged by source extraction; keep final appearance.
variants=list({v['id']:v for v in variants}.values())
save('mob-visuals-adopted',{'status':'recorded stage equipment with community head and selected RGB; visual acceptance pending','variants':variants})
# Field spawn and boss sites stay map-bound. Native safe placement selects actual support.
field=[]
for region,xyz in [('courtyard',[16.5,68,0.5]),('mansion',[-7.5,73,0.5]),('library',[-8.5,73,-34.5]),('crypts',[-21.5,67,9.5]),('dungeon',[-18.5,67,-37.5]),('balcony',[-45.5,73,-5.5]),('great_hall',[-27.5,73,0.5])]:field.append({'region':region,'position':xyz})
basecombat.pop('blaze_spawn',None);basecombat.pop('blaze_spawn_origin',None);basecombat.pop('boss_spawn',None)
basecombat['special_boundary']='Bad Blood: window, field and stationary Wither spawns; map-specific traits, encounters and boss abilities below. Numeric reconstruction choices are identified at their owning fields.'
basecombat['mobs']=mobs;basecombat['spawn_profiles']={'window':{'kind':'WINDOW'},'slime_field':{'kind':'SITES','sites':[{'region':'courtyard','position':[16.5,68,0.5]}]},'field':{'kind':'SITES','overflow_distance':1.5,'separation':.8,'sites':field},'wither':{'kind':'FIXED','stationary':True,'airborne':True,'sites':[{'region':'great_hall','position':[-27.5,73,0.5],'yaw':-90}]},'herobrine':{'kind':'FIXED','sites':[{'region':'great_hall','position':[-29.5,73,0.5]}]}}
def point(region, preferred):
 cells=next(r['floor_cells'] for r in sp['regions'] if r['id']==region)
 p=min(cells,key=lambda p:sum((p[i]-preferred[i])**2 for i in range(3)))
 return [p[0]+.5,p[1],p[2]+.5]
triggers=[]
for id,region,groups,power in [
 ('crypt_spiders','crypts',[('Cave Spider',5,[-21,67,10])],False),
 ('dungeon_spiders','dungeon',[('Cave Spider',6,[-18,67,-37])],False),
 ('library_undead','library',[('Adam',1,[-8,73,-36]),('Steve',1,[-11,73,-36])],False),
 ('graveyard_undead','graveyard',[('Gertrude',1,[-22,67,36])],False),
 ('power_undead','balcony',[('Clarence',1,[-45,73,-5])],True)]:
 spawns=[]
 for name,count,pref in groups:
  for n in range(count):spawns.append({'mob':name,'position':point(region,[pref[0]+n%3,pref[1],pref[2]+n//3])})
 triggers.append({'id':id,'region':region,'power':power,'spawns':spawns})
for mob in mobs:
 name=mob['name'];traits={}
 if name in ["Herobrine's Minion",'Herobrine']:
  traits.update(teleport_damage_fraction=.1 if name=='Herobrine' else .5,repeat_teleport=name=='Herobrine',teleport_sites={'kind':'SITES','sites':field})
 if name in ['Wither','Witch']:
  traits.update(heal_hp=1 if name=='Wither' else 4,heal_ticks=20 if name=='Wither' else 80)
 if name=='Herobrine':traits.update(age_movement_gain=.01,age_movement_cap=2)
 if name=='Witch':traits.update(distant_haste_gain=.05,distant_haste_cap=3,distant_haste_ticks=40)
 if name in ['King Slime','Slime Zombie']:traits.update(rain_movement=1.25,rain_damage=1.25)
 if traits:mob['traits']=traits
basecombat['bad_blood']={'rain_after_region':'mansion','hall_region':'great_hall','hall_round':20,'encounters':triggers,'ellie_cocoa':{'lifetime_ticks':80,'arming_ticks':10,'radius':1.25,'damage_hp':2},'clarence_lightning':{'interval_ticks':100,'damage_hp':.5},'special_parameter_origin':'mechanic types from source; cocoa timing/damage and Clarence interval/damage reconstruction choices','lily_companions':{m:next(c['count_per_parent'] for r in source['rounds'] for w in r['waves'] for c in w['spawn_children'] if c['parent']=='Lily') for m,source in sources.items()},'hero_lightning_hp':{'normal':8,'hard':15,'rip':25},'hero_lightning_origin':'50/25 percent thresholds and RIP 25HP from source; normal/hard effective damage reconstruction choices','wither':{'first_ticks':100,'cooldown_ticks':160,'windup_ticks':30,'inferno_ticks':60,'lightning_hp':3,'inferno_hp':2,'quake_velocity_min':.42,'quake_velocity_max':1.0,'parameter_origin':'attack types and regeneration from source; skill timing, damage and launch velocity are explicit reconstruction choices'},'placement_origin':'measured support cells; event anchors reconstruction choice pending native/video check'}
death_lines={'Lily':[('Whatever...','随便吧……')],'Adam':[('Noooo!','不——！'),('No you.','不，是你。')],'Steve':[('I was getting bored anyway.','反正我也开始无聊了。'),('Yikes!','哎呀！')],'Clarence':[('Gertrude never should have bought this house.','格特鲁德就不该买下这座房子。')],'Gertrude':[('Clarence never should have bought this house.','克拉伦斯就不该买下这座房子。')]}
basecombat['bad_blood']['death_line_keys']={name:['bad_blood.death.'+slug(name)+'.'+str(i) for i in range(len(lines))] for name,lines in death_lines.items()}
save('mob-combat-adopted',basecombat)
waves=load('wave-design');waves['lifecycle']=[];waves['provisional_difficulty_modifiers']={m:{'health':1,'movement':1,'final_attack_damage':v} for m,v in [('normal',1),('hard',1.15),('rip',1.3)]};waves['allocation']={'source':'edcr1 observed species quotas; no weighted redistribution'};save('wave-design',waves)
for mode,source in sources.items():
 rounds=copy.deepcopy(source['rounds'])
 for rd in rounds:
  for w in rd['waves']:
   w['equipment_variants']={}
   for name in w['mob_quotas']:
    choices=[v for v in by[name,mode] if (v['from_round'],v['from_wave'])<=(rd['round'],w['wave'])];assert choices,(mode,name,rd['round'],w['wave']);w['equipment_variants'][name]=choices[-1]['id']
 save('rounds-designed-'+mode,{'difficulty':mode,'status':'recorded community quotas, unchanged','source':source['source'],'rounds':rounds})
particles=load('particle-presets');particles['mob_event_bindings']={n:{'hit':'mob_hit','death':'mob_death','ambient':None,'skill':'fire_charge' if n in ['Wither','Herobrine','Witch'] else None,'child_spawn':'silverfish_spawn'} for n in families};save('particle-presets',particles)
powerups=load('powerups-adopted')
powerups.update(status='Bad Blood original-server guide sequences; independent per-kind selection per match',
 round_patterns={'insta_kill':[[2,5,8,11,14,17,23],[3,6,9,12,18,21,24]],'max_ammo':[[2,5,8,12,16,21,26],[3,6,9,13,17,22,27]]},
 cleanup_rounds=[10,15,20,25,30],random_double_gold_chance=.1,
 schedule='Choose one sequence for each kind at match creation; assign carriers among first-wave spawn slots, counting earlier door encounters; combat death releases carried items',
 drop_policy='Sequence and first-wave/door-carrier rules: https://hypixel.net/threads/guide-wip-a-guide-into-zombies-speedrunning.1896036/ ; random Double Gold 10% per eligible round: Namu powerup page; exact carrier selection distribution is a reconstruction choice',
 boss_round_cleanup='Unclaimed items and carriers clear at rounds10/15/20/25/30; Lily round5 is exempt')
save('powerups-adopted',powerups)
# Preserve shared language/color contracts and create map-owned geometry labels.
h=load('holograms-adopted');entries=[]
for at in inter:
 kind=at['kind'];pos=at['position'];normal=at.get('panel_normal',[0,0,-1]);anchor=[pos[0]+.5+normal[0]*.62,pos[1]+.6,pos[2]+.5+normal[2]*.62];params={};icon=None;sets=None
 if kind=='weapon':
  item=at['source']['weaponType'].lower();params={'weaponName':item,'goldValue':econ['prices'][item]};lines=['Shop/Weapon/Name','Shop/Weapon/NotUnlocked'];icon={'rifle':'STONE_HOE','shotgun':'IRON_HOE','sniper':'WOOD_SPADE'}[item];sets={'unowned':lines,'owned':['Shop/Weapon/AmmoName','Shop/Weapon/NotUnlocked']}
 elif kind=='armor':
  anchor[1]=pos[1]-.5
  src=at['source'];params={'goldValue':src['price']};lines=['armor.'+src['quality']+'.'+src['part'],'Shop/Armor/NotUnlocked'];sets={'unowned':lines,'owned':[lines[0],'Shop/Armor/Unlocked']};icon=src['quality']+('_CHESTPLATE' if src['part']=='UPPER_BODY' else '_LEGGINGS')
 elif kind=='perk':
  anchor[0]=pos[0]+.5-normal[0]*.38;anchor[2]=pos[2]+.5-normal[2]*.38
  item=at['source']['perk'].lower();params={'perkName':item,'goldValue':econ['perk_prices'][item]};proto=next(e for e in h['entries'] if e['id'].startswith('perk') and e['params'].get('perkName')==item);lines=proto['line_keys'];sets=copy.deepcopy(proto['state_sets']);icon=next(p['material'] for p in pp['perks'] if p['id']==item)
 else:
  proto=next(e for e in h['entries'] if e['id']=={'power_switch':'power_switch','ultimate_machine':'ultimate_machine','team_machine':'team_machine'}[kind]);lines=proto['line_keys'];sets=copy.deepcopy(proto['state_sets']);params=proto['params'];icon=proto.get('icon')
 e={'id':at['id'],'region_id':at['region_id'],'anchor':anchor,'line_keys':lines,'params':params,'icon':icon,'icon_anchor':[pos[0]+.5+normal[0]*.85,pos[1]+.5,pos[2]+.5+normal[2]*.85] if kind=='armor' else [anchor[0],pos[1]+.5,anchor[2]] if kind=='perk' else [anchor[0],anchor[1]-.1,anchor[2]],'requires_power':kind in ['perk','ultimate_machine','team_machine'],'unpowered_footer':'Shop/Perks/InactiveHologramFooter'}
 if sets:e['state_sets']=sets
 if kind=='weapon':e['owned_price']=econ['refill_prices'][at['source']['weaponType'].lower()]
 entries.append(e)
for d in sp['doors']:
 p=[sum(st['position'][i]+.5 for st in d['closed_blocks'])/len(d['closed_blocks']) for i in range(3)];entries.append({'id':d['id'],'anchor':p,'line_keys':['door.name','door.cost'],'params':{'doorName':d['regions'][1],'goldValue':d['price']}})
for e in entries:
 if e['id']=='door_library_dungeon':e['door_side_y']=[74,71]
for c in sp['chest_sites']:
 p=[sum(b['position'][i]+(.5 if i!=1 else 0) for b in c['pair_blocks'])/len(c['pair_blocks']) for i in range(3)]
 normal={2:[0,0,-1],3:[0,0,1],4:[-1,0,0],5:[1,0,0]}[c['pair_blocks'][0]['data']]
 # All chest stages share a center half a block beyond the double chest front face.
 vertical=next(v for v in survey['chests'] if 'chest_'+v['region_candidate']==c['site_id']).get('hologram_offset',[0,0,0])[1]
 entries.append({'id':c['site_id'],'region_id':c['region_id'],'idle_y_offset':-.6,'anchor':[p[0],p[1]+2.1+vertical,p[2]],'line_keys':['WeaponsChest/Inactive/Hologram/0','WeaponsChest/Inactive/Hologram/1'],'state_sets':copy.deepcopy(next(e for e in h['entries'] if e['id'].startswith('chest_'))['state_sets']),'params':{'goldValue':1000}})
h['entries']=entries;save('holograms-adopted',h)
ui=load('ui-catalog');entry=copy.deepcopy(next(e for e in ui['entries'] if e['key']=='armor.GOLD.UPPER_BODY'));entry['key']='armor.GOLD.LOWER_BODY';entry['en_us']=entry['en_us'].replace('Helmet','Leggings').replace('Chestplate','Boots');entry['zh_cn']=entry['zh_cn'].replace('头盔','护腿').replace('胸甲','靴子');ui['entries'].append(entry)
map_line=next(e for e in ui['entries'] if e['key']=='score.map')
map_line.update(en_us='&fMap: &aBad Blood',zh_cn='&f地图: &a坏血之宫')
for text in ui['entries']:
 if text['key'] in ['Shop/Perks/RequiresPower','UltimateMachine/RequiresPower','TeamMachine/RequiresPower']:
  text['en_us']=text['en_us'].replace('Power Station','Balcony');text['zh_cn']=text['zh_cn'].replace('发电站','露台')
 if text['key']=='perk.extra_health.lore':text.update(en_us='&7Gain 4 maximum HP per level, up to 3 levels.',zh_cn='&7每级增加4点最大生命值，最多3级。')
for key,en,zh in [('escape','&cYou cannot escape...','&c你无法逃脱……'),('blocked','&cYou cannot damage &5Wither &cfrom that far away!','&c你无法从这么远的距离对&5凋零&c造成伤害！'),('lightning','&cWither &7- &eLightning Strike!','&c凋零 &7- &e闪电打击！'),('earthquake','&cWither &7- &eEarthquake!','&c凋零 &7- &e地震！'),('inferno','&cWither &7- &eInferno!','&c凋零 &7- &e烈焰！')]:
 ui['entries'].append({'key':'bad_blood.wither.'+key,'en_us':en,'zh_cn':zh,'origin':'escape English line source-backed; translated text and skill announcements reconstruction choice'})
known={e['key'] for e in ui['entries']}|{e['key'] for e in json.load(open(R/'docs/development/contracts/engineering-messages.json'))['entries']}
zh_mobs={'Adam':'亚当','Steve':'史蒂夫','Clarence':'克拉伦斯','Gertrude':'格特鲁德','Lily':'莉莉','Ellie':'艾莉','Slime Zombie':'史莱姆僵尸','Slime':'史莱姆','Witch':'女巫','Zombie Wolf':'僵尸狼','Werewolf':'狼人','Pig Zombie':'猪人僵尸','Empowered Zombie':'强化僵尸','Wither Zombie':'凋零僵尸','Wither Skeleton':'凋零骷髅','Invisible Zombie':'隐形僵尸','Creeper':'苦力怕','Charged Creeper':'高压苦力怕',"Herobrine's Minion":'Herobrine的仆从','Herobrine':'Herobrine','Wither':'凋零','King Slime':'史莱姆王','Cave Spider':'洞穴蜘蛛','Zombie':'僵尸'}
for name in families:
 key='mob.name.'+name.lower().replace(' ','_')
 if key not in known:ui['entries'].append({'key':key,'en_us':name,'zh_cn':zh_mobs[name],'origin':'English source name; project Chinese translation'})
for name,lines in death_lines.items():
 for i,(en,zh) in enumerate(lines):ui['entries'].append({'key':basecombat['bad_blood']['death_line_keys'][name][i],'en_us':'&c[UNDEAD] %name%&f: '+en,'zh_cn':'&c[亡灵] %name%&f：'+zh,'origin':'Original English death dialogue transcribed in Namu Bad Blood; project Chinese translation; sentence punctuation completed at user request'})
for text in ui['entries']:text['zh_cn']=text['zh_cn'].replace(':','：')
save('ui-catalog',ui)
save('map-models-adopted',{'status':'converted community map; dynamic labels own interactions','armor_stands':[],'paintings':[],'tile_entities':[]})
save('map-conversion-report',json.load(open(R/'docs/research/bad-blood/sources/map-conversion-report.json')))
win=load('windows-adopted');win['window_ids']=[w['id'] for w in sp['windows']];save('windows-adopted',win)
layouts=load('ui-layouts');layouts['practice'].update(position=[16.5,68,-6.5],yaw=0,positions='single bare practice zombie in Bad Blood Courtyard',position_origin='native surveyed courtyard cell; reconstruction placement')
layouts['leaderboards'].update(rounds_anchor=[12.5,73.7,-8.5],winspeed_anchor=[12.5,73.7,7.5],placement='Bad Blood Courtyard waiting displays; reconstruction placement')
save('ui-layouts',layouts)
# One manifest; unchanged shared files retain their existing hashes and paths.
manifest=json.load(open(R/'src/main/resources/profile-manifest.json'));manifest['profileId']='bad_blood_v1'
for f in manifest['files']:
 name=Path(f['path']).name
 if (D/name).exists():f['path']='profiles/bad_blood_v1/data/'+name;f['sha256']=hashlib.sha256((D/name).read_bytes()).hexdigest()
c=manifest['expectedCounts'];c.update(mobFamilies=len(mobs),visuals=len(variants),waves=sum(sum(len(r['waves']) for r in s['rounds']) for s in sources.values()),scheduledTotals={m:sum(r['scheduled_count_sum'] for r in s['rounds']) for m,s in sources.items()},chestPool=len(pool['weapons']))
c['spatial']={k:len(sp[k]) for k in ['regions','doors','windows','chest_sites','interactions']}
(RES/'profile-manifest.json').write_text(json.dumps(manifest,indent=2)+'\n');shutil.copyfile(R/'docs/implementation-kit/bad-blood/template-manifest.json',RES/'template-manifest.json')
print('Built profile:',c)

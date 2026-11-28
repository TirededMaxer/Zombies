"""Bind Prison Normal equipment to real family/model IDs; retain unresolved original heads explicitly."""
from pathlib import Path
import copy,hashlib,json,re
ROOT=Path(__file__).resolve().parents[2];D=ROOT/'docs/implementation-kit/prison/data';E=ROOT/'docs/research/prison/extracted'
def read(p):return json.loads(p.read_text())
def save(name,v):(D/name).write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n')
def slug(s):return re.sub('[^a-z0-9]+','_',s.lower()).strip('_')
source=read(E/'normal-wave-candidates.json');families=[r['name'] for r in read(D/'prison-enemies.json')['families']]
jp=(E/'jp-prison.txt').read_text()
colors=dict(orange=0xD87F33,navy=0x253858,red=0xB02E26,blue=0x3C44AA,cyan=0x3AB3DA,teal=0x169C9C,white=0xF9FFFE,black=0x1D1D21,yellow=0xFED83D)
def item(material,color=None,data=None):
 r=dict(material=material)
 if color:r['display_color_rgb']=colors[color]
 if data is not None:r['data']=data
 return r
def leather(color,slots=('CHESTPLATE','LEGGINGS')):return {s:item('LEATHER_'+s,color) for s in slots}
def iron_tank(boots):return dict(CHESTPLATE=item('IRON_CHESTPLATE'),LEGGINGS=item('CHAINMAIL_LEGGINGS'),BOOTS=item(boots+'_BOOTS'))
pigmen={'Prisoner Pigman','Celled Prisoner Pigman','Baby Prisoner Pigman','Murder Pigman','Fly Pigman','Warden'}
plain={'Zombie','Zombie Wolf','Drowned Wolf','Blaze','Warden'}
base={}
for name in families:
 kind='PIG_ZOMBIE' if name in pigmen else 'WOLF' if name in {'Zombie Wolf','Drowned Wolf'} else 'SKELETON' if name in {'Prisoner Skeleton','Shady Skeleton'} else 'BLAZE' if name=='Blaze' else 'ZOMBIE'
 base[name]=dict(entity_type_1_8=kind,baby=name in {'Baby Prisoner Pigman','Angry Prisoner Zombie Follower'},angry=kind in {'PIG_ZOMBIE','WOLF'},equipment={} if name in plain else leather('orange'),main_hand=None,head=None,
  drops=False,burn_in_sun=False,known_model_elements=['JP/KR named entity/body family and stated equipment, where present.'],
  unresolved_original_elements=[] if name in {'Zombie','Zombie Wolf','Drowned Wolf','Blaze'} else ['Original head texture/helmet detail and exact leather dye/slot coverage remain unverified.'])
 # No modern DROWNED entity, no PigZombie body inferred solely from a name.
 if name in {'Inferno Pigman','Celled Prisoner Pigman Follower','Corrupeted Pigman'}:
  base[name]['body_choice']='JP explicitly describes a Zombie carrying a pigman-like head; KR Inferno wording differs. Use ZOMBIE, not a modern entity.'
for name in ['Baby Prisoner Pigman','Celled Prisoner Pigman Follower']:base[name]['main_hand']='WOOD_SWORD'
base['Guard Zombie'].update(equipment=leather('navy'),main_hand='STICK')
base['Tank Zombie'].update(equipment=iron_tank('IRON'))
base['Tank Zombie']['unresolved_original_elements'].append('Face-shield original block/head not identified; no invented helmet used.')
base['Tank Drowned'].update(equipment=iron_tank('CHAINMAIL'),main_hand='IRON_AXE')
base['Shady Skeleton'].update(equipment={},head=item('SKULL_ITEM',data=0))
base['Shady Skeleton']['unresolved_original_elements'].append('Near-player invisibility/toggling is behavior, not a permanent invisible model flag.')
base['Shady Skeleton']['unresolved_original_elements'].append('Vanilla skeleton skull0 keeps a head visible while the body is hidden; original hat/head texture remains unconfirmed.')
base['Bomb'].update(equipment=leather('black'))
base['Human Zombie'].update(equipment={},main_hand='WOOD_HOE',head=item('SKULL_ITEM',data=3))
base['Human Zombie']['unresolved_original_elements']=['Unsigned default Steve player head is a working appearance; exact original skin and wardrobe are unverified.']
base['Murder Zombie'].update(equipment=dict(CHESTPLATE=item('LEATHER_CHESTPLATE','red'),LEGGINGS=item('CHAINMAIL_LEGGINGS')),main_hand='IRON_AXE')
base['Murder Pigman'].update(equipment={s:item('CHAINMAIL_'+s) for s in ['CHESTPLATE','LEGGINGS','BOOTS']},main_hand='GOLD_AXE')
base['Inferno Pigman'].update(equipment=leather('red'),main_hand='BLAZE_ROD')
base['King Drowned'].update(equipment={s:item('GOLD_'+s) for s in ['CHESTPLATE','LEGGINGS','BOOTS']},main_hand='GOLD_SWORD',head=item('LEATHER_HELMET','yellow'))
base['Basketball Zombie'].update(equipment=leather('blue'),main_hand=dict(material='SKULL_ITEM',data=3,texture_ref='PRISON_Basketball_Working_Candidate'))
base['Basketball Zombie']['unresolved_original_elements'].append('Held basketball reuses the existing part texture282 candidate; original enemy basketball texture unconfirmed.')
base['Frost Zombie'].update(equipment=leather('cyan'))
base['Drowned'].update(main_hand='PRISMARINE_SHARD')
base['Scuba Zombie']['unresolved_original_elements'].append('Goggles head not identified; no fabricated texture.')
base['Knight Drowned'].update(equipment=leather('teal'),main_hand='DIAMOND_SWORD')
for name in ['Fly Zombie','Fly Pigman']:
 base[name].update(equipment={s:item('LEATHER_'+s,'red' if s in ['HELMET','CHESTPLATE'] else 'yellow') for s in ['HELMET','CHESTPLATE','LEGGINGS','BOOTS']},main_hand='STONE_SPADE')
base['Nurse Zombie'].update(equipment=leather('white'))
for name,hand in [('Angry Prisoner Zombie','IRON_SWORD'),('Angry Prisoner Zombie Minion','STONE_SWORD'),('Angry Prisoner Zombie Follower','WOOD_SWORD')]:base[name].update(equipment=leather('red'),main_hand=hand)
base['Corrupeted Pigman'].update(equipment=dict(LEGGINGS=item('DIAMOND_LEGGINGS'),BOOTS=item('DIAMOND_BOOTS')),main_hand='DIAMOND_SPADE')
base['Headless Pigman'].update(main_hand='GOLD_SWORD',head=item('WOOL',data=15))
base['Headless Pigman']['unresolved_original_elements'].append('Opaque black wool is an explicit black-head substitute; original texture not identified.')
variants=[];ids={}
def add(name,key,stage=(1,1),**changes):
 v=copy.deepcopy(base[name]);v.update(changes);v.update(id='prison_'+slug(name)+'_'+key,mob=name,from_round=stage[0],from_wave=stage[1],available_from_round=1,armor_from_equipment=True,
  origin='JP Prison enemy prose / Normal equipment notes; KR named descriptions. Dye RGB and unstated garment slots are working choices, not original measurements.')
 assert v['id'] not in ids;ids[v['id']]=v;variants.append(v);return v['id']
baseids={name:add(name,'base') for name in families}
# Explicit reusable equipment states; requests freeze the chosen ID on each token.
pz='Prisoner Zombie';cz='Celled Prisoner Zombie';hz='Human Zombie';bp='Baby Prisoner Pigman';frz='Frost Zombie'
wood=add(pz,'wood',(4,1),main_hand='WOOD_SWORD')
stone=add(pz,'stone_chain_boots',(8,2),main_hand='STONE_SWORD',equipment={**leather('orange'),'BOOTS':item('CHAINMAIL_BOOTS')})
iron=add(pz,'iron_chain_boots',(16,3),main_hand='IRON_SWORD',equipment={**leather('orange'),'BOOTS':item('CHAINMAIL_BOOTS')})
iron2=add(pz,'iron_iron_boots',(22,2),main_hand='IRON_SWORD',equipment={**leather('orange'),'BOOTS':item('IRON_BOOTS')})
iron3=add(pz,'iron_diamond_boots',(26,1),main_hand='IRON_SWORD',equipment={**leather('orange'),'BOOTS':item('DIAMOND_BOOTS')})
czwood=add(cz,'wood',(6,1),main_hand='WOOD_SWORD')
bpstone=add(bp,'stone',(16,2),main_hand='STONE_SWORD')
hzstone=add(hz,'stone_chain_chest',(14,3),main_hand='STONE_HOE',equipment=dict(CHESTPLATE=item('CHAINMAIL_CHESTPLATE')))
frstone=add(frz,'stone',(24,1),main_hand='STONE_SWORD');frdiamond=add(frz,'diamond',(29,1),main_hand='DIAMOND_SWORD')
add(pz,'escape_diamond',(30,5),main_hand='DIAMOND_SWORD',equipment=dict(CHESTPLATE=item('LEATHER_CHESTPLATE','orange'),LEGGINGS=item('IRON_LEGGINGS'),BOOTS=item('DIAMOND_BOOTS')))
# These declarations do not claim exact faces or wardrobe completion.
assert len(variants)==46 and len(baseids)==35
current=baseids.copy();subset_state={};bindings=[];inferred=[]
for r in source['rounds']:
 for w in r['waves']:
  n,wi=r['round'],w['wave'];note=w['notes_as_stated'];assign={};mixed={}
  updates={(4,1):{pz:wood},(4,3):{pz:baseids[pz]},(6,1):{pz:wood,cz:czwood},(7,3):{cz:baseids[cz]},
   (11,1):{pz:stone},(14,3):{hz:hzstone},(16,1):{pz:wood},(16,2):{bp:bpstone},(16,3):{pz:iron},
   (18,3):{hz:baseids[hz]},(22,2):{pz:iron2},(24,1):{frz:frstone},(26,1):{pz:iron3,hz:hzstone},(29,1):{frz:frdiamond}}
  current.update(updates.get((n,wi),{}))
  subset_updates={(6,2):{pz:baseids[pz]},(8,2):{pz:stone},(10,2):{cz:czwood},(17,1):{pz:stone}}
  subset_state.update(subset_updates.get((n,wi),{}))
  for mob in w['mobs']:
   name=mob['name_as_stated'];count=mob['count'];subset=mob['subset_as_stated'];default=current[name]
   if subset is None:assign[name]=default
   else:
    assert 0<subset<count and name in subset_state,(n,wi,name)
    selected=subset_state[name];assert selected!=default,(n,wi,name)
    mixed[name]={selected:subset,default:count-subset}
    if not note:inferred.append(dict(round=n,wave=wi,mob=name,subset=subset,adopted_visual_id=selected,
     choice='Carry the most recent parenthetical equipment state for this family. Count is source-backed; omitted repeated wardrobe text is an implementation inference.'))
  bindings.append(dict(round=n,wave=wi,equipment_variants=assign,equipment_variant_quotas=mixed))
textures=[]
part=next(p for p in read(D/'prison-parts-candidate.json')['parts'] if p['id']=='orange_basketball')
textures.append(dict(name='PRISON_Basketball_Working_Candidate',uuid=hashlib.md5(part['texture'].encode()).hexdigest(),unsigned_skull=True,
 textures_property=dict(name='textures',value=part['texture']),origin='Existing part candidate282; original held enemy texture is unconfirmed.'))
inputs=[E/'jp-prison.txt',ROOT/'docs/research/prison/sources/kr-wiki.html',E/'normal-wave-candidates.json',D/'prison-parts-candidate.json',D/'prison-enemies.json']
provenance=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in inputs]
save('mob-visuals-candidate.json',dict(schemaVersion=1,profileId='prison_v1',status='source_body_and_equipment_with_unresolved_original_heads',variants=variants,
 source_files=provenance,armor_policy='Custom damage uses equipped 1.8 ItemArmor points plus the native Zombie/PigZombie intrinsic2, clamped20. Unstated garment slots remain adopted wardrobe choices, not original-server armor measurements.',heads_and_exact_dyes_certified=False,full_profile_compiled=False,released=False))
save('mob-head-textures-candidate.json',textures)
save('normal-wave-appearance-bindings.json',dict(schemaVersion=1,profileId='prison_v1',difficulty='normal',bindings=bindings,source_equipment_subsets_bound=8,
 source_equipment_subsets_unresolved=inferred,source_files=provenance,full_profile_compiled=False,released=False))
print(json.dumps(dict(families=len(baseids),appearances=len(variants),bound_waves=len(bindings),bound_subsets=8,source_inferences=len(inferred))))

"""Independent Prison shop/perk economy using source records and explicit shared project rules."""
from pathlib import Path
import copy,hashlib,json
ROOT=Path(__file__).resolve().parents[2];D=ROOT/'docs/implementation-kit/prison/data';E=ROOT/'docs/research/prison/extracted';SHARED=ROOT/'docs/implementation-kit/working-profile/data'
def read(p):return json.loads(p.read_text())
def save(name,data):(D/(name+'.json')).write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')
bindings=read(E/'map-interaction-bindings.json');shops=read(E/'prison-map-content-candidates.json')['shops']
econ=read(SHARED/'economy-adopted.json');player=read(SHARED/'perks-player-adopted.json')
weapon=read(D/'weapon-runtime-adopted.json');weapons={r['weapon_id'] for r in weapon['weapons']}
econ.update(status='independent_Prison_source_prices_with_shared_user_economy_rules',profileId='prison_v1',
    hit_gold_all_levels=weapon['hit_gold_all_levels'],wall_weapons=sorted({s['item_id']for s in shops if s['kind']=='weapon'}),
    child_rewards=dict(default='same positive weapon-hit rewards; children remain excluded from powerup drops'))
econ['prices']={k:v for k,v in econ['prices'].items()if k not in('rifle','shotgun','sniper','rocket_launcher')}
econ['perk_prices']={};econ['refill_prices']={}
for shop in shops:
    item=shop['item_id']
    if shop['kind']in('weapon','skill'):econ['prices'][item]=shop['price_gold']
    if shop['kind']=='weapon' and item!='the_baller':econ['refill_prices'][item]=400
    if shop['kind']=='perk':econ['perk_prices'][item]=shop['price_gold']or shop['level_prices_gold'][0]
econ['hit_source']='Independent Prison weapon rows; per-pellet/current positive-damage and zero periodic/kill/assist rewards preserve the existing user rules.'
econ['price_sources']=['JP retained Prison map table; extra-health7tier schedule; shared user Team Machine/Chest rules.']
known={p['id']:p for p in player['perks']};perks=[]
for shop in shops:
    if shop['kind']!='perk':continue
    item=shop['item_id'];price=econ['perk_prices'][item]
    if item in known:row=copy.deepcopy(known[item]);row['price']=price
    else:row=dict(id=item,price=price,material='GOLD_INGOT'if item=='mega_critical_bullets'else'GOLD_ORE',effect={},source='Retained JP perk table appearance and effect.',original_verified=False)
    if item=='extra_health':row.update(max_level=7,level_prices=shop['level_prices_gold'],effect=dict(max_health_add=4,purchase_current_health='add4 capped to new maximum; shared project edge rule'),source='Prison source seven tiers of+4HP.')
    if item=='mega_critical_bullets':row['effect']=dict(extra_damage_on_headshot=2,selection='JP specifies+2HP on a critical hit; a flat per-positive-head-hit bonus, not a multiplier.')
    if item=='golden_bullets':row['effect']=dict(extra_gold_on_headshot=3,selection='Existing Prison per-hit headshot reward implementation; Double Gold doubles the bonus.')
    perks.append(row)
player.update(status='independent_Prison_perks_and_armor_with_shared_player_lifecycle_rules',profileId='prison_v1',perks=perks)
armor=[]
slotsets=dict(CHEST_AND_BOOTS=['CHESTPLATE','BOOTS'],HELMET_AND_LEGGINGS=['HELMET','LEGGINGS'],
    CHESTPLATE=['CHESTPLATE'],LEGGINGS=['LEGGINGS'],HELMET=['HELMET'],BOOTS=['BOOTS'])
for at in bindings['interactions']:
    if at['kind']=='armor':armor.append(dict(source=at['source'],slots=slotsets[at['source']['part']]))
player['armor']['shops']=armor
inputs=[E/'map-interaction-bindings.json',E/'prison-map-content-candidates.json',D/'weapon-runtime-adopted.json',
    SHARED/'economy-adopted.json',SHARED/'perks-player-adopted.json']
meta=dict(inputs=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest())for p in inputs],
    shared_rule_scope='Player lifecycle/regeneration/revive, existing perk mechanics and global economy rules are explicitly shared project behavior; old map shop rows/coordinates/weapon rosters are replaced.',
    full_profile_compiled=False,native_complete_shop_flow_validated=False,released=False)
econ.update(meta);player.update(meta);save('economy-adopted',econ);save('perks-player-adopted',player)
print(json.dumps(dict(wall_weapon_families=len(econ['wall_weapons']),weapon_shops=sum(s['kind']=='weapon'for s in shops),perks=len(perks),armor_shops=len(armor),skill_shops=1)))

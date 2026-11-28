"""Generate user-approved gameplay overrides; never modify original evidence tables."""
from pathlib import Path
import json, math, collections
P=Path(__file__).resolve().parents[1]; K=P.parent; D=P/'data'
def read(p): return json.loads(p.read_text())
def save(name,value): (D/name).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n')
policy=read(D/'adoption-policy.json')
policy['source_order']=['用户最新明确规则','原服明确证据（不与用户规则冲突时）','已批准的复刻AI/效果与项目设计','缺颜色原证据继续标为待核对']
policy['user_approved'].update(custom_wave_quotas=True,custom_sound_particle_parameters=True,rescue_rules=True,chest_migration_each_round=True)
policy['active_overrides']='gameplay-decisions.json'
save('adoption-policy.json',policy)
rescue={
 'status':'user_rules_with_explicit_engineering_choices','original_verified':False,'runtime_integrated':False,
 'user_fixed':{
  'radius_blocks':2,'radius_squared':4,'metric':'3D Euclidean; boundary inclusive','center':'victim downed foot XYZ snapshot','rescuer_anchor':'feet XYZ','line_of_sight_required':False,'facing_required':False,
  'ownership':'first valid sneak-start attempt; single rescuer; no acceleration by others',
  'reset_to_zero_on':['release_sneak','outside_sphere','positive_applied_damage_to_rescuer','rescuer_downed','rescuer_disconnect'],
  'bleedout_during_rescue':'pause_remaining_ticks','bleedout_on_cancel':'resume_remaining_ticks_without_reset',
  'fast_revive_always_effective':True,'repeated_down_penalty':False,
  'revived_health':'current_effective_max_health','invulnerability_ticks':60,
  'restore_from_down_snapshot':['movement_speed','magazine_ammo','reserve_ammo','perks'],
  'perks_on_full_death':'retain_for_remainder_of_current_round',
  'perks_on_same_round_machine_revive':'retain_current_perks',
  'perks_on_next_round_respawn':'clear_all_before_max_health_recalculation',
  'perks_on_reconnect':'clear_all',
  'rescue_sound':None},
 'engineering_choices':{
  'owner_tie_break':'server event sequence, then UUID lexical order',
  'attempt_definition':'sneak begins in sphere OR enters sphere while sneaking; no automatic takeover by an already-waiting rescuer; new attempt required after release',
  'one_rescuer_one_target':True,'target_selection':'nearest downed snapshot, tie UUID; target stays locked until cancel or completion',
  'target_change':'cancel previous attempt and reset progress; new valid attempt required',
  'progress_tick':'validate owner and target first; then increment one tick; completion occurs at required duration',
  'bleedout_tick':'decrement only if downed and no valid owner; at zero become fully dead; cancellation resumes in that same tick',
  'damage_filter':'only uncancelled positive applied damage interrupts; blocked/invulnerable damage does not',
  'completion_at_deadline':'valid rescue completion precedes bleedout evaluation; no owner means expiry wins over a later attempt',
  'snapshot_ammo':'snapshot after the lethal damage transaction; freeze reload timer while downed; resume remaining reload after rescue',
  'armor_and_absorption':'retain armor; do not invent absorption on rescue; exact historical absorption behavior remains unverified',
  'machine_round_boundary':'round-start transaction runs atomically first; afterward no same-round perk retention for a player respawned at the boundary',
  'machine_after_reconnect':'do not restore perks already cleared by reconnect',
  'fully_dead_no_active_perk_effects':'keep owned perk IDs, disable active effects while spectating; machine revival reactivates retained perks',
  'next_round_scope':'only fully dead players respawning; living and successfully rescued players keep perks',
  'team_wipe_order':['apply queued player damage/disconnect state changes','if no connected living combat players, mark match terminal once','cancel rescues and future waves','remove corpses and mobs without loot/split callbacks','emit defeat UI and sound once'],
  'simultaneous_last_enemy_and_last_player':'team wipe takes priority over round clear',
  'corpse_cleanup':'remove victim corpse on successful revival or full death; match cleanup removes all remaining corpses'},
 'not_fixed_by_user':{
  'normal_rescue_duration_ticks':None,'fast_revive_duration_ticks':None,'bleedout_duration_ticks':None,
  'reason':'用户未指定完整救援耗时/倒地总时长；来源默认与历史样本不同，不能用本轮边界确认顺带认证。Fast Revive始终生效不等于已确定耗时。',
  'extra_weapon_after_perk_loss':'第三枪如何处理仍需既有物品保留规则；不擅自删除武器',
  'other_remaining':['Full Revive完整目标集与无目标交易','金币/护甲/武器/弹药在机器、跨回合和重连路径的完整保留规则','尸体姿态、视角、浮空字颜色和位置']}}
save('revive-death.json',rescue)
chest={
 'status':'user_trigger_with_project_transaction_design','original_verified':False,'runtime_integrated':False,
 'trigger':'each nonterminal round_clear','exclude_current_region':True,'destination_region_must_be_open':True,
 'selection':'uniform among eligible other open regions with configured chest sites, then uniform among valid sites in that region',
 'no_candidate':'keep current site','initial_site':'not changed by this decision; still requires binding',
 'candidate_sites':[dict(site_id='chest_'+str(i+1),**x,region_id=None) for i,x in enumerate(read(K/'data/map-layout.json')['template']['luckyChests'])],
 'region_binding':'must bind site to actual region before enabling automatic migration; fail configuration validation when region_id missing',
 'transaction':{'round_clear':'set pending migration keyed by match_id/round_id; stop accepting new rolls',
 'in_flight':'finish already-paid roll and existing claim window; never delete awarded item during migration',
 'after_transaction_closed':'select destination using current unlocks, remove old display/click target, atomically set location, recreate display, reopen rolls',
 'duration_ticks':20,'cooldown_begins':'after transaction closed','claim_window_ticks':200,'claim_expiry':'use existing unclaimed-award policy; expiry must close transaction','duplicate_event':'idempotent by match_id/round_id','match_terminal':'cancel pending migration; final round goes directly to match cleanup'},
 'roll_presentation':{'update_at_ticks':[0,4,8,12,16,20,24,28,32,36,40,46,52,60,70],'award_at_ticks':80,'visual_items':'presentation only; actual prize chosen once by pool rules; sounds do not reroll prize'},
 'remaining':['four site-to-region bindings','initial site','prize pool and precise weights','claim ownership and expired prize policy are not decided by migration permission']}
save('chest-migration.json',chest)
# Mob attributes remain source data: merge deltas, never treat attack attribute as final damage.
source_mobs=read(K/'data/mobs.json')['attribute_changes']; names=[x['name_as_source'] for x in source_mobs]
def attributes(name,r,w):
 result={}
 for x in next(m['changes'] for m in source_mobs if m['name_as_source']==name):
  at=(int(x['round_as_stated']),int(x.get('wave_as_stated') or x.get('source_default_wave') or 1))
  if at<=(r,w):result.update(x['changed_fields_only'])
 if not result and name=='Bombie' and r==5:result.update(next(m['changes'][0]['changed_fields_only'] for m in source_mobs if m['name_as_source']==name))
 if result.get('movement_attribute')=='0.35/0.34':result['movement_attribute']=.34
 return result
def threat(name,r,w):
 a=attributes(name,r,w)
 if not a:raise ValueError((name,r,w))
 # A composition heuristic, NOT a Minecraft damage formula.
 return round(a['health']/20*(1+a.get('armor_points',0)/25)*(a['movement_attribute']/.25)*(1+a.get('attack_attribute',0)/10)*(1.3 if name in ['Magma Zombie','Skelefish','Enderman Zombie','Blaze','Guardian Zombie'] else 1),6)
codes=dict(Z='Zombie',P='Pig Zombie',W='Zombie Wolf',L='Lil Bombie',E='Empowered Zombie',F='Fire Zombie',M='Magma Zombie',B='Blaze',S='Skelefish',G='Guardian Zombie',N='Enderman Zombie')
rosters=['Z','Z P','Z P','Z W','Z W L','Z P W','Z P E','Z E W','Z W','Z P W L','Z E F','Z E M','Z P E','Z F M','Z L F B','Z P E F M','Z E W F','Z M B','Z P F M','F M','Z W S','G','Z N','Z S N','Z L G','W','Z G N','Z S G N','Z W G','Z G N']
bosses={5:'Bombie',10:'Bombie',15:'Bombie',20:'Inferno',25:'Inferno',30:'The Broodmother'}
children={'Magma Cube','Silverfish','Endermite'}
diffs={'normal':(0,1,1,1),'hard':(.6,1.25,1.15,1.03),'rip':(1.2,1.6,1.3,1.06)}
summary=[]
for difficulty,(bias,hp,damage,speed) in diffs.items():
 src=read(K/'data'/f'rounds-{difficulty}.json'); rounds=[]
 for original in src['rounds']:
  r=original['round'];waves=[];total=collections.Counter()
  for wave in original['waves']:
   w=wave['wave'];count=wave['source_mob_count'];quotas={};hasboss='BOSS' in wave['source_prefixes']
   if hasboss:quotas[bosses[r]]=1;count-=1
   allowed=[codes[c] for c in rosters[r-1].split()]
   weights={n:(3 if n=='Zombie' else 1)*threat(n,r,w)**bias for n in allowed}
   # Largest remainder allocation with deterministic tie break; the scheduled budget stays exact.
   raw={n:count*v/sum(weights.values()) for n,v in weights.items()};q={n:int(v) for n,v in raw.items()}
   for n in sorted(raw,key=lambda n:(-(raw[n]-q[n]),n))[:count-sum(q.values())]:q[n]+=1
   quotas.update({n:v for n,v in q.items() if v});total.update(quotas)
   waves.append(dict(wave=w,tick=wave['tick'],source_prefixes=wave['source_prefixes'],scheduled_count=wave['source_mob_count'],mob_quotas=quotas,source_pointer=f'data/rounds-{difficulty}.json#/rounds/{r-1}/waves/{w-1}',composition_strength_score=round(sum(threat(n,r,w)*c for n,c in quotas.items())*hp*damage,3)))
  rounds.append(dict(round=r,scheduled_count_sum=original['scheduled_count_sum'],waves=waves,round_mob_quotas=dict(total),composition_strength_score=round(sum(w['composition_strength_score'] for w in waves),3)))
 save(f'rounds-designed-{difficulty}.json',dict(difficulty=difficulty,status='project_designed_not_original_quotas',runtime_integrated=False,source_schedule=f'data/rounds-{difficulty}.json',normal_species_source='evidence/current-atwiki-wave-source-audit.json; normalized project interpretation reused for Hard/RIP',rounds=rounds))
 summary.append(dict(difficulty=difficulty,rounds=len(rounds),waves=sum(len(r['waves']) for r in rounds),scheduled=sum(r['scheduled_count_sum'] for r in rounds)))
lines=['# 三难度逐波怪种配额（本项目设计）','','保持原候选调度时间和数量。不是原服配额，也不是实战平衡验收。以下每行是一波；tick从本项目回合开始事件计。','','| 难度 | 回合 | 波 | tick | 数量 | 怪种数量 |','|---|---:|---:|---:|---:|---|']
for d in diffs:
 for r in read(D/f'rounds-designed-{d}.json')['rounds']:
  for w in r['waves']:lines.append(f"| {d} | {r['round']} | {w['wave']} | {w['tick']} | {w['scheduled_count']} | "+'、'.join(f'{n} × {c}' for n,c in w['mob_quotas'].items())+' |')
(P/'逐波配额.md').write_text('\n'.join(lines)+'\n')
wavepolicy={
 'status':'project_design_user_authorized','summary':summary,'source_schedule_preserved':True,'attribute_disambiguation':[dict(mob='Fire Zombie',round=19,field='movement_attribute',source_value='0.35/0.34',project_value=.34,reason='select conservative candidate explicitly; not source correction')],
 'allocation':{'formula':'weight=(3 if Zombie else 1)*threat**difficulty_bias; largest remainder integer allocation','difficulty_bias':{d:v[0] for d,v in diffs.items()},'threat_formula':'health/20*(1+armor/25)*(movement/.25)*(1+attack_attribute/10)*special_bonus','special_bonus':{'factor':1.3,'mobs':['Magma Zombie','Skelefish','Enderman Zombie','Blaze','Guardian Zombie']},'meaning':'heuristic composition strength only; attack_attribute is NOT final player damage','boss':'one boss per BOSS-tagged wave, included in scheduled_count; BOSS-only wave is only boss','boss_family_by_round':bosses,'early_boss_attributes':'RIP R5 Bombie uses first available R10 baseline as a project choice; source first-appearance claim not changed','primary_children':'Magma Cube/Silverfish/Endermite excluded from scheduled primary quotas; generated through lifecycle','skeleton_alias':'Wiki Skeleton/Skelefish collapsed into the Skelefish skeleton parent; not two separate primary species','round13_14':'missing punctuation normalized explicitly through roster list'},
 'scheduler_choices':{'tick_zero':'round_start transaction after dead-player respawn','spawn_order':'seeded shuffle of expanded quotas; save seed for replay','spawn_rate':'up to 4 planned entities per server tick; tick in table means first attempt, spillover remains pending','boss_spawn':'boss tagged entries use configured boss sites; WINDOW-tagged nonbosses use eligible windows','window_eligible':'open region, loaded chunk, squared 3D distance from window spawn to at least one connected living player feet <=2500','window_choice':'uniform over unique eligible windows, not over players','no_window':'keep pending; retry every20ticks; never decrement quota as if spawned','blocked_position':'try other eligible window; keep pending if none','round_clear':'all scheduled waves dispatched AND pending_spawn=0 AND active_hostiles=0 AND queued_child_spawns=0 AND damaging_projectiles=0','projectiles':'expire at configured projectile lifetime; no indefinite round-clear blocker','counter':'unspawned planned + active hostiles + queued child spawns; child generation can increase display count','split_atomicity':'queue children before removing parent from active count; no split on cleanup'},
 'provisional_difficulty_modifiers':{d:dict(health=v[1],final_attack_damage=v[2],movement=v[3]) for d,v in diffs.items()},
 'modifier_boundary':'Health/movement multiply merged source attributes; damage modifier applies once to resolved base damage, never multiply Strength/held-item again. Bosses and children use same modifiers. These are authored defaults, not original difficulty proof.',
 'lifecycle':[
  dict(parent='Magma Zombie',child='Magma Cube',trigger='death_after_window_exit',count=3,before_window_exit_count=0),
  dict(parent='Skelefish',child='Silverfish',trigger='every100ticks_after_window_exit_while_parent_alive',count=1,max_live_children_per_parent=3,source_conflict='periodic vs arrow-hit unresolved; periodic is project choice'),
  dict(parent='Enderman Zombie',child='Endermite',trigger='death_after_window_exit',count=2,source_count_unknown=True)],
 'child_defaults':dict(lifetime_ticks=600,counts_for_round_clear=True,counts_in_scheduled_quota=False,spawn_cap_per_arena=96,on_cap='drop_new_child_spawn_without_reward',on_lifetime_expire='remove_without_kill_reward',magma_cube_vanilla_split=False,gold_on_magma_cube_kill=0),
 'remaining':['实际出生位置/区域绑定','特殊技能最终战斗参数绑定与1.8引擎适配','1/2/3/4人实战平衡；目前不缩放人数','子怪除Magma Cube以外金币沿用后续经济绑定，未由视觉或配额权限决定']}
save('wave-design.json',wavepolicy)
save('mob-attributes-adopted.json',dict(status='source_normal_deltas_with_authored_difficulty_multipliers',families=[dict(name=n,source_pointer=f'data/mobs.json#/attribute_changes/{i}',changes=source_mobs[i]['changes'],damage_warning='attack_attribute not effective damage; preserve equipment and Strength description separately') for i,n in enumerate(names)],difficulty_modifiers=wavepolicy['provisional_difficulty_modifiers'],project_attribute_overrides=wavepolicy['attribute_disambiguation'],early_boss_baseline=wavepolicy['allocation']['early_boss_attributes'],merge_rule='inherit all previous changed fields by (round,wave); no missing-field-to-zero conversion',all_original_special_skills_complete=False))
# Presentation profiles use 1.8 enums only. Parameters below are project design.
particle_types=['CRIT','FIREWORKS_SPARK','SMOKE_NORMAL','FLAME','WATER_DROP','CRIT_MAGIC','SLIME','PORTAL','SPELL_WITCH','CLOUD','VILLAGER_HAPPY','ENCHANTMENT_TABLE','EXPLOSION_LARGE']
presets={}
def particle(id,kind,geometry,**extra):
 presets[id]=dict(particle_1_8=kind,geometry=geometry,count_per_point=1,offset=[0,0,0],speed=0,packet_data=[],**extra)
particle('bullet','CRIT','line',step_blocks=.5,max_points=48,duration_ticks=1)
particle('rifle','FIREWORKS_SPARK','line',step_blocks=.65,max_points=48,duration_ticks=1)
particle('shotgun','SMOKE_NORMAL','actual_pellet_lines',step_blocks=1,max_points=36,duration_ticks=1)
particle('fire','FLAME','actual_hit_ray',step_blocks=.35,max_points=28,duration_ticks=1)
particle('water','WATER_DROP','actual_hit_ray',step_blocks=.3,max_points=36,duration_ticks=1)
particle('rocket_trail','SMOKE_NORMAL','projectile_position',interval_ticks=2,max_points=2,duration_ticks='until impact or projectile removal')
particle('rocket_impact','EXPLOSION_LARGE','point',max_points=1,duration_ticks=1)
particle('elder','CRIT_MAGIC','line',step_blocks=.35,max_points=64,duration_ticks=1)
particle('dart','SLIME','line',step_blocks=.7,max_points=24,duration_ticks=1)
particle('sniper','FIREWORKS_SPARK','line',step_blocks=.8,max_points=64,duration_ticks=1)
particle('punch','CLOUD','horizontal_ring',radius_start=.2,radius_end=1.2,samples=12,duration_ticks=4,interval_ticks=2,max_points=24)
particle('knife','CRIT','hit_point',max_points=3,duration_ticks=1)
particle('gold','CRIT','line',step_blocks=.5,max_points=48,duration_ticks=1)
particle('zapper','CRIT_MAGIC','segmented_chain',step_blocks=.35,transverse_jitter=.08,max_points=64,duration_ticks=2,seed='shot_id; endpoints fixed to actual hit targets; no new target search for visuals')
particle('fire_charge','FLAME','horizontal_ring',radius_start=.3,radius_end=1.3,samples=16,duration_ticks=20,interval_ticks=4,max_points=80)
particle('magma_split','FLAME','horizontal_ring',radius_start=.2,radius_end=.9,samples=12,duration_ticks=8,interval_ticks=2,max_points=48)
particle('ender_split','PORTAL','double_helix',radius=.4,height=1.2,turns=1,samples_per_strand=10,duration_ticks=8,interval_ticks=2,max_points=80)
particle('silverfish_spawn','SPELL_WITCH','point',max_points=5,duration_ticks=1)
particle('guardian_charge','CRIT_MAGIC','horizontal_ring',radius_start=.2,radius_end=1,samples=12,duration_ticks=16,interval_ticks=4,max_points=48)
particle('mob_hit','CRIT','hit_point',max_points=2,duration_ticks=1)
particle('mob_death','SMOKE_NORMAL','point',max_points=5,duration_ticks=1)
particle('interaction','VILLAGER_HAPPY','horizontal_ring',radius_start=.35,radius_end=.65,samples=8,duration_ticks=4,interval_ticks=2,max_points=16)
particle('chest_migrate','ENCHANTMENT_TABLE','double_helix',radius=.45,height=1.4,turns=1.5,samples_per_strand=12,duration_ticks=20,interval_ticks=4,max_points=120)
particle('rescue_progress','VILLAGER_HAPPY','horizontal_ring',radius_start=.45,radius_end=.45,samples=8,duration_ticks='while valid rescue owner',interval_ticks=10,max_points=8)
particles=dict(status='project_authored_visual_defaults',runtime_integrated=False,allowed_types=particle_types,presets=presets,
 geometry_contract={'origin':'event anchor: shot eye/muzzle, projectile position, hit position or entity feet; ring Y=feet+0.12','line':'sample resolved collision ray from start through actual penetrations to stop; shorten step sampling count uniformly to cap; never extend beyond hit','ring':'theta=2*pi*j/samples; radius linear over elapsed/duration; x=cos(theta)*radius,z=sin(theta)*radius','double_helix':'u=j/(samples_per_strand-1), theta=2*pi*(turns*u+elapsed/duration)+strand*pi; y=height*u; x/z=radius*cos/sin(theta)','point':'emit at anchor; each requested point separate or packet count batch, preserving particle cap','actual_pellet_lines':'distribute max_points across actual pellet rays; do not resample damage spread','interval':'emit t=0,interval,... strictly before duration; max_points is total cap per event unless duration is conditional; conditional cap per emission','lifetime':'duration is server emission period; intrinsic client particle lifetime cannot be forced by this setting; stop future emissions on entity/match removal','color':'vanilla particle palette; no resource pack or modern particle types'},
 budgets=dict(visible_radius_blocks=32,per_listener_particles_per_tick=160,per_listener_packets_per_tick=96,priority=['attack_telegraph','shot','impact','split','interaction','ambient'],overflow='thin deterministic samples of lower priority; never delay or drop combat calculations',ambient_interval_ticks=10,ambient_max_points=2),
 mob_event_bindings={n:dict(hit='mob_hit',death='mob_death',ambient=None,skill=None) for n in names},
 interaction_bindings={'purchase_success':'interaction','power_on':'interaction','chest_migrate':'chest_migrate','rescue_progress':'rescue_progress','rescue_success':'interaction','window_repair':None,'door_open':None,'powerup_pickup':'interaction','easter_eggs':'no generic effect; bind only after specific trigger established'})
for n in ['Fire Zombie','Magma Zombie','Blaze','Inferno']:particles['mob_event_bindings'][n].update(skill='fire_charge',ambient='fire')
for n in ['Magma Zombie','Enderman Zombie','Skelefish']:particles['mob_event_bindings'][n]['child_spawn']={'Magma Zombie':'magma_split','Enderman Zombie':'ender_split','Skelefish':'silverfish_spawn'}[n]
for n in ['Guardian Zombie','Bombie','Lil Bombie','The Broodmother']:particles['mob_event_bindings'][n]['skill']='guardian_charge' if n=='Guardian Zombie' else 'fire_charge'
particles['mob_event_contract']='skill binds to gameplay windup, not an independent attack timer; ambient uses only point at feet+0.6 and ambient budget (not a full ray); child_spawn at actual spawned child locations. Visual preset radius never defines attack range.'
save('particle-presets.json',particles)
legacy=read(K/'replica-supplement/data/phloxz-config-1.8.json'); events=[]
def sound(id,snd,volume=0.6,pitch=1.0,scope='arena_nearby_24',particle_id=None,**extra):
 events.append(dict(id=id,bukkit_sound_1_8=snd,volume=volume if snd else 0,pitch=pitch,delay_ticks=0,repeats=1,position='listener' if scope=='arena_all' else 'event_position',listeners=scope,particle_profile=particle_id,original_verified=False,**extra))
weaponmap={'Pistol':('pistol','bullet'),'Rifle':('rifle','rifle'),'Shotgun':('shotgun','shotgun'),'Flamethrower':('flamethrower','fire'),'ZombieSoaker':('zombie_soaker','water'),'RocketLauncher':('rocket_launcher','rocket_trail'),'ElderGun':('elder_gun','elder'),'BlowDart':('blow_dart','dart'),'Sniper':('sniper','sniper'),'ThePuncher':('the_puncher','punch'),'ZombieZapper':('zombie_zapper','zapper')}
# Use exact legacy configuration identifiers rather than inference from display names.
for key,(wid,pid) in weaponmap.items():
 assert key in legacy['Weapon'],key
 sound('weapon.'+wid+'.attack',legacy['Weapon'][key]['ShootSound'],.6,1.2,particle_id=pid,provenance='sound: Phloxz Weapon/'+key+'; geometry, pitch, volume: project design')
sound('weapon.knife.attack',None,particle_id='knife',trigger='successful melee hit')
sound('weapon.gold_digger.attack','DIG_STONE',.55,1.2,particle_id='gold',provenance='historical sound clue + authored mix')
for id in ['weapon.reload_start','weapon.reload_end','weapon.empty','weapon.headshot','rescue.start','rescue.progress','rescue.cancel','rescue.success']:
 sound(id,None,particle_id='rescue_progress' if id=='rescue.progress' else ('interaction' if id=='rescue.success' else None),reason='user explicitly requires silence')
sound('round.start','WITHER_SPAWN',.35,1.3,'arena_all')
sound('round.clear','NOTE_PLING',.45,1.2,'arena_all',skip_if_match_terminal=True)
for id in ['match.win','match.lose']:sound(id,'ENDERDRAGON_DEATH',.8,1,'arena_all',dedupe_key='match_id/terminal_result')
for id in ['player.downed','player.fully_dead']:sound(id,'HURT_FLESH',.9,1,'arena_nearby_16',dedupe='do not replay if vanilla hurt sound was emitted for same event in same tick')
for id in ['player.round_respawn','player.machine_revive','player.reconnect']:sound(id,None)
for id,snd,pitch in [('chest.open','CHEST_OPEN',1),('chest.close','CHEST_CLOSE',1),('chest.roll','ORB_PICKUP',1.3),('chest.award','NOTE_PLING',1.5),('chest.claim','ORB_PICKUP',1.1),('chest.expire','CHEST_CLOSE',.8),('chest.migrate','ENDERMAN_TELEPORT',.8)]:
 sound(id,snd,.45,pitch,particle_id='chest_migrate' if id=='chest.migrate' else None)
for id,snd,pitch in [('shop.success','ORB_PICKUP',1.2),('shop.no_money','NOTE_BASS',.8),('shop.invalid','NOTE_BASS',.8),('shop.cooldown','NOTE_STICKS',.8),('door.open','DOOR_OPEN',1),('power.on','BLAZE_DEATH',1),('team_machine.purchase','ORB_PICKUP',1.2),('ultimate.purchase','ORB_PICKUP',1.2),('powerup.pickup','ORB_PICKUP',1.3),('window.break','ZOMBIE_WOOD',.8),('window.repair','ZOMBIE_WOOD',1.2),('window.repaired','ANVIL_LAND',1.5)]:sound(id,snd,.45,pitch)
sound('mob.skill','FIZZ',.3,.9,minimum_interval_per_emitter_ticks=10,particle_binding='particle-presets mob_event_bindings; emit once')
sound('mob.split','FIZZ',.3,1.3,particle_binding='particle-presets mob_event_bindings child_spawn; emit once')
sound('weapon.rocket.impact','EXPLODE',.5,1,particle_id='rocket_impact')
save('effects-adopted.json',dict(status='user_rules_and_project_authored_mix',runtime_integrated=False,events=events,weapon_profiles={wid:'weapon.'+wid+'.attack' for wid in [x[0] for x in weaponmap.values()]+['knife','gold_digger']},all_weapon_levels='base and every Ultimate level share exactly the same sound and particle profile, including Gold Digger; never scale effect counts with upgrade',silent_events=['weapon.reload_start','weapon.reload_end','weapon.empty','weapon.headshot','rescue.start','rescue.progress','rescue.cancel','rescue.success'],listener_contract='arena members/spectators in same world only; nearby suffix is 3D max radius in blocks; private errors only buyer; arena_all sends once at each listener position. No world-global sound or dragon entity.',event_overrides={'shop.no_money':'buyer_only','shop.invalid':'buyer_only','shop.cooldown':'buyer_only','chest.roll':'at roll_presentation.update_at_ticks only','chest.award':'at award_at_ticks only','chest.migrate':'once at old site; destination uses particles only','rescue.success':'silent even when same revival triggers other sound dispatcher'},mix_limits=dict(per_listener_sounds_per_tick=6,per_emitter_same_event_min_ticks=2,priority=['match','round','player','weapon','shop','chest','mob','window'],deduplicate_by='match/event/transaction/emitter/tick; per shot sound once, not once per pellet'),mob_defaults='vanilla entity idle/hurt/death sounds unless explicitly overridden; mob.skill and mob.split are single generic bindings replaced by specific presets when appropriate; do not stack generic and specific sounds',api_references=['https://raw.githubusercontent.com/SpigotMC/Spigot-API/master/src/main/java/org/bukkit/Sound.java','https://raw.githubusercontent.com/Marcelektro/MavenMCP-1.8.9/master/src/main/java/net/minecraft/util/EnumParticleTypes.java'],boundary='Event registry and rendering contract only; must still bind to Java gameplay and validate in 1.8.9. No reload/empty/headshot sound through alternate generic hit events.'))
# Development status is deliberately field-specific, never a blanket original-evidence closure.
status=read(D/'development-status.json'); userids={'REV-01','REV-02','REV-05','REV-06','REV-07','REV-08','REV-09','DEATH-04'}
partial={'WAVE-09':'无窗与阻塞重试已设计；主怪实体上限、区块加载/故障处理仍待定','FLOW-05':'最后怪与最后活人同tick时团灭优先；其他超时/特殊结算分支仍待定','REV-10':'救起满血/3秒无敌/移速弹药技能明确；吸收等未全定','DOWN-08':'团灭顺序已设计；其他倒地伤害处理仍待细化','DEATH-11':'清理时机已设计；尸体外观未定','DEATH-12':'团灭顺序已设计；离线重连全流程未定','WAVE-01':'三档266波怪种数量已设计；装备变体仍随source delta/appearance绑定','CHEST-04':'动画tick与音效已设计；奖池/抽取交易未全定','CHEST-06':'200tick领取窗口为项目暂定；过期奖品处理仍待定','DEATH-03':'倒地就地救援弹药保留；其余复活路径未全定'}
for row in status['items']:
 id=row['gap_id']; group=id.split('-')[0]
 if id in userids:row.update(development_status='user_rule_ready_for_implementation',adoption='revive-death.json')
 elif id in partial:row.update(development_status='partially_resolved_explicit_remainder',adoption='wave-design.json' if group=='WAVE' else 'chest-migration.json' if group=='CHEST' else 'revive-death.json',remaining=partial[id])
 elif id in ['CHEST-08','CHEST-09']:row.update(development_status='rule_ready_spatial_binding_pending',adoption='chest-migration.json')
 elif id in ['WAVE-02','WAVE-03','WAVE-04','WAVE-05','WAVE-06','WAVE-07','WAVE-08','WAVE-10']:row.update(development_status='project_design_ready_for_implementation',adoption='wave-design.json')
 elif group in ['SOUND','PART']:row.update(development_status='designed_core_events_ready_runtime_binding_pending',adoption='effects-adopted.json',remaining='原服一致性未验证；1.8挂接/视听验收及特定彩蛋触发仍待完成')
 elif group in ['DOWN','REV','DEATH']:row.update(development_status='specific_material_or_rule_still_needed',adoption='revive-death.json')
status['policy']='原服证据状态保留；最新用户规则优先。三难度怪种配额和声音粒子允许项目设计。救援时长、空间/UI颜色、其他经济/复活路径不得随便宣称已确定。'
save('development-status.json',status)
save('gameplay-decisions.json',dict(date='2026-10-08',status='material_configuration_not_plugin_implementation',precedence='latest user clarification > earlier user wording > source candidates',references=['revive-death.json','chest-migration.json','wave-design.json','mob-attributes-adopted.json','effects-adopted.json','particle-presets.json'],superseded=['immediate perk deletion at full death','random chest migration after whole match','Fast Revive repeated-down penalty','reload/empty/headshot sounds','different pre/post Ultimate effects'],boundary='用户规则不是原服取证结果；源表不改，工作采用表可替换。',counts=dict(mob_families=len(names),rounds=90,waves=sum(x['waves'] for x in summary),weapon_effect_profiles=13,effect_events=len(events),particle_presets=len(presets))))
print(json.dumps(read(D/'gameplay-decisions.json')['counts'],ensure_ascii=False))

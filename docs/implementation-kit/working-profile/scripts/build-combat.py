"""Choose concrete runtime inputs from evidence and explicitly delegated fallback design."""
from pathlib import Path
import json,math,copy,re
P=Path(__file__).resolve().parents[1];K=P.parent;D=P/'data'
def read(n):return json.loads((D/n).read_text())
def root(n):return json.loads((K/n).read_text())
def save(n,x):(D/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
raw=root('data/weapons.json')['entries'];legacy=root('replica-supplement/data/phloxz-config-1.8.json');families=sorted({x['weapon_id'] for x in raw});out=[]
def normalize(x):return {k:(v['display_value'] if isinstance(v,dict) else v) for k,v in x.items()}
for id in families:
 old=[x for x in raw if x['weapon_id']==id and x['id'].startswith('skyline')];later=[x for x in raw if x['weapon_id']==id and x['id'].startswith('littlephilip')];levels=[]
 if id=='gold_digger':
  for i,x in enumerate(later):levels.append((i,normalize(x['base_display']),x['id']))
  levels.append((5,normalize(later[-1]['upgrade_display']),later[-1]['id']+' upgrade'))
 elif later:
  x=later[0];levels=[(0,normalize(x['base_display']),x['id']),(1,normalize(x['upgrade_display']),x['id'])]
 else:levels=[(0 if x['state']=='base' else 1,normalize(x['stats']),x['id']) for x in old]
 assert levels,id
 normalized=[]
 for level,st,source in levels:
  if id=='pistol' and level==1:st.update(ammo_display=448,clip_display=14)
  melee=id in ['knife','the_puncher'];dm=st.get('damage_hp_display',6)
  fire=st.get('fire_interval_seconds_display',.5)
  normalized.append(dict(level=level,damage_hp=dm,magazine_capacity=None if melee else st['clip_display'],reserve_capacity=None if melee else st['ammo_display'],fire_ticks=math.ceil(fire*20),reload_ticks=0 if melee else math.ceil(st['reload_seconds_display']*20),upgrade_price=0 if level==0 else 1500,source_fixture=source,source_stats=st,adoption='display numbers adopted as working combat inputs by authorization, not runtime measurement',knockback_skill_ticks=int(st.get('knockback_cooldown_seconds_display',.5)*20) if id=='the_puncher' else None))
 row=dict(weapon_id=id,levels=normalized,range_blocks=48,pellets=1,cone_degrees=0,penetration_targets=1,penetration_damage_multiplier=1,headshot_multiplier=1.5,headshot_bypass_armor=True,projectile_radius=.05,knockback_horizontal=.12,knockback_vertical=.05,upgraded_same_effects=True,stats_selection='later dated image pairs where present; otherwise Skyline; official Pistol448/14 override; all values held fixed across difficulty',runtime_integrated=False)
 if id=='knife':row.update(range_blocks=3,headshot_multiplier=1,undead_bonus_at_level1=3,bonus_origin='Selected Hypixel effective damage6 base /9 ultimate against undead; Smite II visual, not vanilla bonus recomputation',material='IRON_SWORD')
 if id=='the_puncher':row.update(range_blocks=3,headshot_multiplier=1,targets_by_level=[3,5],skill_horizontal=1.4,skill_vertical=.45,selection='nearest hostile to player feet; distance then entity ID; cone-free sphere',normal_hit='6HP to up to3/5 targets every10ticks; area damage independent of knockback cooldown')
 if id=='shotgun':row.update(pellets=8,cone_degrees=6,range_blocks=12,knockback_horizontal=.025)
 if id=='pistol':row['ultimate_burst']=dict(shots=2,offset_ticks=[0,1],ammo_each=1,one_remaining='fire1 only',damage_each=6,break_on_down=True)
 if id=='sniper':row.update(range_blocks=64,penetration_targets=5)
 if id=='rocket_launcher':row.update(headshot_multiplier=1,range_blocks=40,flight_blocks_per_tick=1.0,gravity=0,blast_radius=3,blast_falloff='linear max(0,1-distance/3); direct target receives level damage once without an additional blast stack',blast_los=True,terrain_damage=False,explode_on_expiry=False,flight_max_ticks=80)
 if id=='flamethrower':row.update(range_blocks=8,cone_degrees=10,headshot_multiplier=1,fire_ticks=40,fire_damage_hp=1,fire_damage_interval_ticks=20,fire_family_multiplier=.5)
 if id=='zombie_soaker':row.update(fire_family_multiplier=3,fire_family=['Fire Zombie','Magma Zombie','Magma Cube','Blaze','Inferno'],source_conflict='3x chosen from visible historical lore, not inferred from3/4block recognizer token')
 if id=='zombie_zapper':row.update(chain_radius=5,chain_extra_targets=5,chain_damage_multiplier=.5,chain_headshot=False,chain_recursive=False,chain_dedupe='direct target excluded; sort distance then ID; walls block secondary chain')
 if id=='elder_gun':row.update(penetration_targets=5,stun_ticks=20,stun_refresh='max remaining,20; bosses immune',beam_radius=.12)
 if id=='blow_dart':row.update(poison_hp_per_tick=1,poison_interval_ticks=20,poison_duration_ticks=60,poison_stack='refresh, no stacking; may kill; no additional gold',slow_multiplier=.75,slow_ticks=40,boss_status_immune=True)
 out.append(row)
weapon=dict(status='implementation_inputs_selected_not_original_measurements',weapons=out,
 common=dict(input='each right-click packet requests one attack; accept only when current gun cooldown elapsed; no server autofire after input stops',cooldown='per weapon instance, persists across switch; first shot immediate',reload='left-click or empty trigger; if reserve>0 and clip not full; switch/down/death/upgrade cancels timer and keeps existing ammo; no ammo moved until completion; missing clip rounds subtracted from reserve',ammo_semantics='adopt Ammo as reserve capacity, separate magazine; never silently switch historical total-vs-reserve interpretation',reload_boundary='completion before fire in same tick; death/damage state transition before item input',ray_origin='player eye location at event; no client-provided origin',collision='analytic ray vs1.8 world block collision AABBs, nearest positive intersection; transparent window panes designated board blocks ignored only from inside gameplay; doors/walls stop shots; players/corpses/holograms/shop stands skipped',head_box='upper30percent of living entity current hitbox; floor/ceiling boundary inclusive; small child mobs no headshot; helmets/guardian decoration do not alter box',spread='seeded independent uniform yaw/pitch in±cone_degrees per pellet; visual beam follows same ray',damage_order=['base per projectile/pellet','family and headshot multiplier','armor reduction unless headshot bypass','explicit elemental immunity/resistance','apply HP double precision, clamp0; no damage rounding','award integer gold once via economy contract'],armor='damage * (1-min(20,armor_points)/25); use resolved mob armor once, no vanilla second reduction',invulnerability='hostile noDamageTicks=0 for gun system; process distinct same-tick shots sequentially, skip dead targets; player damage cooldown10ticks shared except revival60tick invulnerability',knockback='sum same-tick impulses then cap horizontal1.5, vertical.5; bosses immune; preserve on-ground handling',ultimate='right-click machine with held supported gun/knife/puncher, power and1500gold required; debit and increment1level, refill new capacity, cancel reload; reject max/invalid/insufficient without debit'),
 uncertainty='Gun sizes/ranges/spread/skill values not present in source are deliberate project defaults. This does not certify a common historic Hypixel version.',source_order=['official update override','later dated complete display pair','older complete display fixture','explicit project edge fallback'])
save('weapon-runtime-adopted.json',weapon)
# Concrete skill layer uses the selected ZAP AI contracts; source Strength labels are NOT applied as potions.
names=[x['name'] for x in read('mob-attributes-adopted.json')['families']];bosses=['Bombie','Inferno','The Broodmother'];fire=['Fire Zombie','Magma Zombie','Magma Cube','Blaze','Inferno'];damage={'Zombie':3,'Pig Zombie':5,'Zombie Wolf':4,'Lil Bombie':3,'Empowered Zombie':6,'Fire Zombie':4,'Magma Zombie':4,'Magma Cube':0,'Blaze':6,'Skelefish':2,'Silverfish':2,'Guardian Zombie':6,'Enderman Zombie':6,'Endermite':2,'Bombie':6,'Inferno':7,'The Broodmother':8}
skills={
 'Lil Bombie':dict(kind='self_explosion',trigger_radius=2,windup_ticks=20,cooldown_ticks=0,radius=2.5,damage_hp=6,kill_self=True),
 'Bombie':dict(kind='radial_explosion',trigger_radius=3,windup_ticks=30,cooldown_ticks=100,radius=4,damage_hp=10,kill_self=False),
 'Inferno':dict(kind='fireball_burst',range=20,windup_ticks=20,cooldown_ticks=100,count=3,interval_ticks=5,spread_degrees=5,speed=0.7,gravity=0,damage_hp=6,blast_radius=2,fire_ticks=40,summon=dict(mob='Blaze',count=2,interval_ticks=200,max_alive=4)),
 'The Broodmother':dict(kind='summon',mob='Silverfish',count=3,interval_ticks=160,max_alive=9,on_death=dict(mob='Silverfish',count=5)),
 'Blaze':dict(kind='fireball_burst',range=16,windup_ticks=20,cooldown_ticks=80,count=3,interval_ticks=6,spread_degrees=4,speed=.6,gravity=0,damage_hp=4,blast_radius=0,fire_ticks=40),
 'Skelefish':dict(kind='arrow',range=18,windup_ticks=10,cooldown_ticks=40,count=1,speed=1.2,gravity=.05,spread_degrees=2,damage_hp=4),
 'Fire Zombie':dict(kind='melee_ignite',fire_ticks=40),
 'Guardian Zombie':dict(kind='melee_only',head_guardian='visual decoration only; no invented guardian laser'),
 'Enderman Zombie':dict(kind='melee_only',teleport=False)}
for name,s in skills.items():s['origin']='source visual identity/lifecycle where available; missing timings/counts/damage authored fallback';s['windup_cancel']='cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick'
rows=[]
for name in names:
 rows.append(dict(name=name,melee_base_hp=damage[name],damage_origin='project selected effective base; source attack attribute and extreme Strength labels preserved for research only',damage_growth='multiply by1+0.02*(round-1), then difficulty final_attack_damage once; MagmaCube remains0',vanilla_strength=False,vanilla_equipment_damage=False,attack_ticks=10,first_attack_delay_ticks=10,player_knockback=[.25,.2],immune=dict(fire=name in fire,poison=name in bosses,frozen=name in bosses+['Blaze'],stun=name in bosses,knockback=name in bosses,fall=True,drowning=True,explosion=False),size=1 if name=='Magma Cube' else None,vanilla_ai_disabled=True,skill=skills.get(name),name_visible='boss only; ordinary mobs have no constant nameplate',ambient_effect='particle-presets mob_event_bindings'))
existing_placement=read('mob-combat-adopted.json')
sp=read('spatial-adopted.json');spawn=sp['player_spawns'][0]['position'];boss_spawn=next(w['inside_landing'] for w in sp['windows'] if w['region_id']=='alley')
for row in rows:
 row['boss']=row['name'] in ['Bombie','Inferno','The Broodmother']
 row['spawn_profile']='dead_end_boss' if row['boss'] else 'blaze' if row['name']=='Blaze' else 'window'
save('mob-combat-adopted.json',dict(status='ZAP algorithm contracts + source attributes + authorized project skill defaults',mobs=rows,boss_spawn=dict(position=boss_spawn,yaw=0,pitch=0,origin='selected valid inside-Alley landing; original boss coordinate not measured',safety='nearest same unlocked region safe point at least3blocks from alive players; retain pending if none'),boss_bar=dict(segments=20,format='&8[&c%filled%&7%empty%&8]',filled_char='▌',empty_char='▌',filled_count='ceil(20*hp/maxHP)',update_ticks=2,offset_y=2.5,view_distance=32),ranged=dict(require_los=True,stop_moving_during_windup=True,projectile_lifetime_ticks=100,can_hit_players='connected ALIVE arena only',terrain_damage=False,projectile_collision='swept sphere radius.15 against blocks and player AABBs; nearest collision; no through-wall blasts',damage='specific skill damage * current difficulty factor once; no melee round growth',all_projectiles_cleanup='emitter death cancels unlaunched burst; launched projectiles remain until hit/expiry unless match ends'),children=dict(bindings='wave-design child_spawn_project_defaults plus skill summon contracts',size_magma_cube=1,positions='golden-angle offsets radius.5 around parent; validate collision; queue before parent removal',parent_dead='existing children persist; periodic summons stop',cap='96 combined children; suppress new child attempts if cap reached; no reward; primary quotas untouched',scheduled_count=False,scoreboard=True,kill_stat=True,powerup_drop=False,lifetime_ticks=600),special_boundary='Guardian/Enderman active skills beyond source known lifecycle omitted as project choices; visuals and numeric candidates retained. These are tunable defaults, not recovered Hypixel code.'))
# Concrete finite machine/overlay controls formerly scattered among gap notes.
e=read('economy-adopted.json');e['team_machine']=dict(shared_cooldown_ticks=20,ammo_targets='all connected arena members including DOWNED/DEAD snapshots; no gold transfer',wrath=dict(delay_ticks=40,radius_blocks=15,center='buyer feet XYZ captured at successful transaction',distance='3D squared<=225',line_of_sight=False,targets='all live arena hostiles incl bosses and children in sphere at detonation',effect='lethal custom damage, no headshot; killer=buyer; no per-hit gold because not weapon hit',buyer_dies_or_quits='committed activation still resolves; match terminal cancels without retrospective refund'));save('economy-adopted.json',e)
r=read('revive-death.json');r['engineering_choices']['snapshot_ammo']='capture exact clip/reserve; cancel pending reload without moving ammo; no frozen reload task resumes';r['engineering_choices']['downed_red_tint']=dict(method='per-viewer WorldBorder warning overlay only; preserve real border',warning_distance=2147483647,warning_time=0,size=60000000,center='player downed anchor',interpolation=False,restore='on every revival/rejoin/arena leave/terminal restore actual world border; no shared world border mutation',visual_strength='legacy client-dependent; runtime comparison required');save('revive-death.json',r)
print(json.dumps(dict(weapon_families=len(out),weapon_levels=sum(len(w['levels']) for w in out),mob_families=len(rows))))

# Placement policies are explicit and independent from boss identity.
c=read('mob-combat-adopted.json')
c['blaze_spawn']=existing_placement['blaze_spawn']
c['boss_spawn']=existing_placement['boss_spawn']
c['spawn_profiles']={'window':dict(kind='WINDOW'),'dead_end_boss':dict(kind='FIXED',avoid_players=3,sites=[dict(region='alley',position=c['boss_spawn']['position'],yaw=0,pitch=0)]),'blaze':dict(kind='SITES',stationary=True,airborne=True,overflow_distance=1.75,separation=1.5,sites=[dict(region=p['region'],position=p['ground_anchor']) for p in c.get('blaze_spawn',[])])}
save('mob-combat-adopted.json',c)

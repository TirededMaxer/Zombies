"""Apply bounded video observations without modifying historical source snapshots."""
from pathlib import Path
import json,hashlib,re
P=Path(__file__).resolve().parents[1];D=P/'data';S=P/'sources/video-visual-check'
def rd(p):return json.loads(p.read_text())
def save(n,x):(D/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
video='https://www.youtube.com/watch?v=DCWBqMcMgZU'
frames=rd(S/'frames.json')
for f in frames:
 f['sha256']=hashlib.sha256((S/f['file']).read_bytes()).hexdigest()
 f['video_url']=video if f['file'].startswith('moon-') else 'https://www.youtube.com/watch?v=qbc3o0lCQ1I'
 f['use']='bounded visual reference; filename is capture intention, not a claim that named event is visible'
observations=[
 ('perk_palette',['moon-1063-extraweapon-machine.jpg','moon-0991-rooftop.jpg'],'Skill header blue (&9); owned state green ACTIVE (&a).'),
 ('machine_palette',['moon-1074-garden.jpg','moon-1578-team-menu.jpg'],'Ultimate/Team Machine green bold (&a&l); price gold (&6), 1,500 separator; Team prompt yellow (&e).'),
 ('chest_palette',['moon-1108-chest-roll.jpg','moon-1117-chest-claim.jpg'],'Lucky Chest dark purple (&5); rolling player sentence yellow bold (&e&l); weapon gold (&6).'),
 ('weapon_upgrade',['moon-1080-ultimate.jpg','moon-2540-broodmother.jpg'],'Shotgun Ultimate and Sniper Ultimate use suffix; gold bold held name and enchanted glint.'),
 ('inventory',['moon-0010-round1.jpg','moon-1060-extraweapon.jpg'],'Before Extra Weapon slot3 is empty; skill slots6-8; empty gun light gray dye silhouette and empty perk gray dye silhouette, selected by vanilla reference comparison, not raw item-NBT recovery.'),
 ('team_layout',['moon-1578-team-menu.jpg','moon-1580-team-hover.jpg'],'27 upper slots: arrow11, golden apple13, dragon egg15, barrier22. No tooltip is visible in either frame.'),
 ('armor_palette',['moon-0216-armor.jpg','moon-1112-chest-award.jpg'],'Armor name green (&a); price and UNLOCKED gold (&6).'),
 ('sidebar',['moon-0010-round1.jpg','moon-1652-inferno.jpg'],'2023 order: date/server, round, remaining mobs, roster with per-player gold/state, kills, time, map, footer. Gold uses commas.'),
]
save('video-visual-audit.json',dict(date='2026-10-08',primary=dict(url=video,title='EASY Guide to WIN Zombies in Dead End SOLO (NO Teammates Required)!',channel='Moon amour',published='2023-04-07',in_game_date='04/05/23',duration_seconds=2678.721),frames=frames,observations=[dict(id=i,frames=f,observation=t) for i,f,t in observations],limitations=['The author explicitly says at23:53 that his resource pack makes Zombie Zapper red. Exclude this color/texture and do not certify the whole recording as vanilla.','Video compression/lighting cannot recover raw leather RGB or signed custom-head texture properties. The3MHF skins and24equipment RGB variants remain adopted choices.','Round20/30 capture filenames do not certify close-up Inferno/Broodmother textures.','Supplement qbc3o0lCQ1I also has modified hearts/perk sprites; rejected as vanilla texture authority.','Color codes are standard Minecraft palette mappings corroborated visually, not raw server text interception.','Chinese is project translation; unseen states retain explicit authored/source status.'],official_texture_manifest='sources/vanilla-1.8.9/manifest.json',minecraft_executed=False))
cat=rd(D/'ui-catalog.json');rows={r['key']:r for r in cat['entries']}
def change(k,en,zh,obs):
 r=rows[k];r.update(en_us=en,zh_cn=zh,origin='2023 video corroboration + project Chinese translation',visual_evidence='video-visual-audit.json#'+obs,color_visual_corroborated=True,original_hypixel_color_verified=False)
change('Shop/Perks/HologramHeader','&9%perkName%','&9%perkName%','perk_palette')
change('Shop/Perks/Unlocked','&aACTIVE','&a已激活','perk_palette')
change('inventory.empty_gun','&6Gun #%slotNumber%','&6枪械 #%slotNumber%','inventory')
for k in ['UltimateMachine/HologramHeader','UltimateMachine/ActiveHologramFooter','TeamMachine/HologramHeader','TeamMachine/ActiveHologramFooter','Shop/Armor/Unlocked']:
 rows[k].update(color_visual_corroborated=True,visual_evidence='video-visual-audit.json',original_hypixel_color_verified=False)
for k,r in rows.items():
 if k.startswith('weapon.active.') and 'Ultimate ' in r['en_us']:
  r['en_us']=re.sub(r'Ultimate (.*)',r'\1 Ultimate',r['en_us']);r['visual_evidence']='video-visual-audit.json#weapon_upgrade'
cat['number_format']['gold']='integer with comma thousands separators, e.g.1,500; same grouping in both locales'
save('ui-catalog.json',cat)
u=rd(D/'ui-layouts.json')
for x in u['active_weapon_items']:
 if x['weapon_id']=='gold_digger':x['material']='GOLD_PICKAXE';x['material_origin']='replica-enum-declarations GOLDEN_PICKAXE, translated to Bukkit1.8 GOLD_PICKAXE; previous GOLD_HOE fallback corrected, not newly video-verified'
 if x['level']>0 and x['weapon_id']!='knife':x['enchantments']={'DURABILITY':1};x['glint_origin']='visual glint observed on upgraded Sniper/Shotgun; hidden enchantment mechanism is project choice, combat ignores vanilla enchantments'
for x in u['weapon_item_fixtures']:
 if x['weapon_id']=='gold_digger':x['material']='GOLD_PICKAXE'
u['inventory']['alive'][3]['content']='extra_weapon_or_air_until_unlocked'
# The old field remains as a resolver rather than one glass item for all roles.
u['inventory']['placeholder']=dict(by_role={'empty_gun':dict(material='INK_SACK',data=7,name_key='inventory.empty_gun',slotNumber='2 or3'), 'empty_perk':dict(material='INK_SACK',data=8,name_key='inventory.empty_perk'), 'locked_gun':dict(material='AIR',data=0)},origin='video silhouette + official vanilla sprite comparison; moderate confidence in item identity, no NBT proof')
u['menus']['team']['visual_evidence']='video-visual-audit.json#team_layout'
u['scoreboard']['historical_2023_observation']=dict(order=['date/server','Round','Zombies Left','blank','four player gold/state lines','blank','Zombie Kills','Time','Map','blank','footer'],source='video-visual-audit.json#sidebar',note='Reference retained separately; active project scoreboard remains authored because current template has different fields.')
save('ui-layouts.json',u)
scope=rd(D/'production-scope.json');scope['source_policy']['same_era_map']=dict(status='user_approved_working_assumption',rule='Adopt the converted historical world as fixed map baseline; no same-era block-by-block proof required to begin production.',original_block_identity_proven=False);save('production-scope.json',scope)
print('visual observations',len(observations),'frames',len(frames),'official textures',len(rd(P/'sources/vanilla-1.8.9/manifest.json')['files']))

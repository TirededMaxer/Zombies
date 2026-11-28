"""Complete adopted-color ledger; visual evidence is not server string interception."""
from pathlib import Path
import json,re,hashlib,collections,html
P=Path(__file__).resolve().parents[1];K=P.parent;D=P/'data'
rd=lambda n:json.loads((D/n).read_text())
def save(n,v):(D/n).write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n')
palette={k:dict(name=n,hex='#'+h) for k,n,h in [('0','黑','000000'),('1','深蓝','0000AA'),('2','深绿','00AA00'),('3','深青','00AAAA'),('4','深红','AA0000'),('5','紫','AA00AA'),('6','金','FFAA00'),('7','灰','AAAAAA'),('8','深灰','555555'),('9','蓝','5555FF'),('a','绿','55FF55'),('b','青','55FFFF'),('c','红','FF5555'),('d','浅紫','FF55FF'),('e','黄','FFFF55'),('f','白','FFFFFF')]}
cat=rd('ui-catalog.json');rows={x['key']:x for x in cat['entries']};corrections=[]
refs={
 'down':'assets/reference/51546aa0ef9f-gaara-down-timer-1598.464.jpg',
 'death':'assets/reference/733085054f71-cast-local-death-817.819.jpg',
 'rescue':'assets/reference/9b22eb491569-BV1LR4y1P7cm-1635.149.png',
 'corpse':'assets/reference/7fda99a09e19-statistics2017-00.png',
 'results':'assets/reference/4d6f96c4562e-sumo-second-win-stats-2306.016.jpg',
 'powerups':'assets/reference/10134b9d6e50-sumo-second-double-gold-1801.280.jpg',
 'maxammo':'assets/reference/975c54832325-statistics2017-07.png',
 'instakill':'assets/reference/ebb9970d372f-statistics2017-08.png',
 'puncher':'assets/reference/51fdd2fb2142-guide-015.png',
 'weaponlore':'assets/reference/a7fd38bc794c-guide-004.png',
 'fullrevive':'assets/reference/294d88144d83-20d6YjS1abs-725.663-full-revive-tooltip.png',
 'ammo':'assets/reference/4cc7853a5b07-BV1LR4y1P7cm-2294.133.png',
 'close':'assets/reference/8ed67d84cca2-20d6YjS1abs-725.073-close-tooltip.png',
 'book':'assets/reference/be1e5e04ebb5-tutorial-diary-page2-072.334.jpg',
 'bookhover':'assets/reference/57d4bbb51d3b-tutorial-sumo-controls-hover-019.059.jpg',
 'difficulty':'assets/reference/cc70e326c3b9-official-2018-party-options.png',
 'oldperk':'assets/reference/062d0b0dcd1e-guide-067.png',
 'newperk':'working-profile/sources/video-visual-check/moon-1063-extraweapon-machine.jpg',
 'common':'working-profile/sources/video-visual-check/moon-0010-round1.jpg',
}
def put(k,en,zh,ref=None,status='project_authored'):
 old=rows.get(k,{}).get('en_us');r=rows.setdefault(k,dict(key=k))
 r.update(en_us=en,zh_cn=zh,origin='complete color review',original_hypixel_color_verified=False,color_review=dict(status=status,evidence=([refs[ref]] if ref else []),scope='color roles only; not exact original wording or unshown state'))
 if old!=en:corrections.append(dict(key=k,before=old,after=en))
def mark(k,ref,status='visual_color_roles'):
 rows[k]['color_review']=dict(status=status,evidence=[refs[ref]],scope='color roles, not raw original formatting bytes')
put('ReviveActionBar','&c&lYOU WILL DIE IN &e&l%time%s&c&l!','&c&l你将在 &e&l%time%秒&c&l后死亡！','down','visual_color_roles')
put('revive.progress','&2Reviving %displayName% &7- &c%time%s','&2正在救援 %displayName% &7- &c%time%秒','rescue','visual_color_roles')
put('death.actionbar','&e&lYOU WILL RESPAWN NEXT ROUND!','&e&l你将在下一回合复活！','death','visual_color_roles')
put('corpse.prompt','&e&lHOLD SNEAK TO REVIVE!','&e&l按住潜行进行救援！','corpse','visual_color_roles')
put('corpse.timer','&c%time%s','&c%time%秒','corpse','visual_color_roles')
put('corpse.decoration','&e&l••••••••••••••','&e&l••••••••••••••','corpse','visual_color_roles')
# Do not flatten styled player identities to a hard-coded white.
for k in ['KnockedDownTitle','Revive','Revived','ReviveDead','ReviveDeadUnknown']:
 r=rows[k];put(k,r['en_us'].replace('&f%','%'),r['zh_cn'].replace('&f%','%'),'rescue' if k in ['Revive','Revived'] else 'death','visual_color_roles')
put('prefix','','','common','visual_absence_in_observed_game_chat')
for k in ['DeathTitle','DeathSubTitle','DeadState','QuitState','ReviveState']:mark(k,'death')
for k in ['TitleWin','SubTitleWin','TitleLoose','SubTitleLoose','GameOver']:mark(k,'results')
for i in range(7):
 k='result.'+str(i);r=rows[k];put(k,r['en_us'].replace('&7','&f').replace('&e','&a'),r['zh_cn'].replace('&7','&f').replace('&e','&a'),'results','visual_palette_applied_to_project_stat_labels')
put('weapon.stat.upgrade','&7• %label%: &8%old% ➜ &a%new%','&7• %label%：&8%old% ➜ &a%new%','weaponlore','visual_color_roles')
for k in list(rows):
 if k.startswith('weapon.active.the_puncher.') or (k.startswith('weapon.fixture.') and 'The Puncher' in rows[k]['en_us']):
  r=rows[k];put(k,r['en_us'].replace('&6','&a'),r['zh_cn'].replace('&6','&a'),'puncher','visual_color_roles')
 if k.startswith('weapon.active.knife.'):
  r=rows[k];put(k,r['en_us'].replace('&6','&a'),r['zh_cn'].replace('&6','&a'),None,'replica_source_adopted')
 if k.startswith('weapon.stat.'):mark(k,'weaponlore')
for t,ref in [('DOUBLE_GOLD','powerups'),('MAX_AMMO','maxammo'),('INSTA_KILL','instakill')]:
 for suffix in ['Title','Hologram']:mark('Powerups/'+t+'/'+suffix,ref)
put('powerup.bossbar','%effectName% &7- &a%time%s','%effectName% &7- &a%time%秒','powerups','visual_color_roles')
for k in ['team.full_revive.enabled','team.full_revive.lore.0','team.full_revive.lore.1','menu.cost','menu.purchase']:mark(k,'fullrevive')
for k in ['team.ammo_supply.enabled','team.ammo_supply.lore.0']:mark(k,'ammo')
mark('TeamMachine/CloseItem/DisplayName','close')
put('team.ammo_supply.enabled','&a&lAmmo Supply','&a&l弹药补给','ammo','visual_color_roles')
# Historical book colors apply to named components; do not imply invented prose is the original book.
for k,en,zh in [('book.heading','&4&l&nHypixel Zombies','&4&l&nHypixel 僵尸末日'),('book.controls','&0&l&nControls','&0&l&n操作说明'),('book.hide','&4&lHIDE','&4&l隐藏'),('book.back','&2&lGO BACK','&2&l返回'),('book.controls_button','&2&lCONTROLS','&2&l操作说明'),('book.controls_hover','&eClick to see a list of controls.','&e点击查看操作列表。'),('book.back_hover','&eClick to go back.','&e点击返回。')]:put(k,en,zh,'bookhover' if 'hover' in k or 'heading' in k else 'book','visual_color_roles')
put('book.1','&6RIGHT-CLICK &0to shoot. &6LEFT-CLICK &0to reload.','&6右键点击 &0射击。&6左键点击 &0装填。','book','visual_palette_applied_to_project_text')
put('menu.difficulty.hard.name','&a&lDifficulty &7- &cHard','&a&l难度 &7- &c困难','difficulty','visual_color_roles')
for k in ['Difficulty/Hard','menu.select']:mark(k,'difficulty')
# Use the already indexed original tooltip color roles, retaining per-fixture evidence.
weapon_sources=json.loads((K/'data/weapons.json').read_text())['entries']
for k,r in rows.items():
 if k.startswith('weapon.fixture.'):
  ident=k[len('weapon.fixture.'):-len('.name')]
  source=next((x for x in weapon_sources if x['id']==ident),None)
  if source and source.get('colors'):
   r['color_review']=dict(status='indexed_original_tooltip_color',evidence=[source['source_snapshot']+source['source_pointer']],scope='existing original screenshot color transcription; exact server style bytes unknown')
# Complete formatting ledger, including no-color defaults and every dynamic token.
for r in rows.values():
 if 'color_review' not in r:
  if r.get('color_visual_corroborated'):status='visual_color_roles';e=[r.get('visual_evidence','video-visual-audit.json')]
  elif r.get('source_pointer') or 'replica' in r.get('origin',''):status='replica_source_adopted';e=[r.get('source_pointer') or 'replica-supplement/data/phloxz-config-1.8.json']
  else:status='project_authored_or_unverified';e=[]
  r['color_review']=dict(status=status,evidence=e,scope='adopted color fixed; original fidelity remains unverified unless source visual explicitly covers role')
 r['color_review']['color_codes']=re.findall(r'[&§]([0-9a-f])',r['en_us'],re.I)
 r['color_review']['format_codes']=re.findall(r'[&§]([klmno])',r['en_us'],re.I)
 r['color_review']['dynamic_tokens']=re.findall(r'%([^%]+)%',r['en_us'])
 r['color_review']['unstyled_default']='no glyph' if not r['en_us'].strip() else ('container title #404040' if r['key'] in ['TeamMachine/InventoryName','menu.difficulty'] else 'white #FFFFFF before first explicit code; named dynamic token overrides per resolver')
cat['entries']=list(rows.values());cat['color_policy']='color-contract.json; all templates have explicit review status; no blanket original confirmation';save('ui-catalog.json',cat)
u=rd('ui-layouts.json');u['book']['component_keys']={k:k for k in rows if k.startswith('book.') and not k[-1].isdigit()};u['menus']['difficulty']['items'][1]['name_key']='menu.difficulty.hard.name';u['downed_display']=dict(actionbar='ReviveActionBar',rescuer_actionbar='revive.progress',dead_actionbar='death.actionbar',corpse_hologram=['corpse.decoration','corpse.prompt','corpse.decoration','corpse.timer']);save('ui-layouts.json',u)
# Native particle colors: multiply these client tints by texture, light and alpha.
native={
 'CRIT':('米灰到棕橙','s in[.6,.9);RGB=(s,s,s), green*=.96 and blue*=.9 each update','EntityCrit2FX.java'),
 'CRIT_MAGIC':('青蓝到青绿','MagicFactory multiplies initial CRIT RGB by(.3,.8,1); client aging changes G/B','EntityCrit2FX.java'),
 'FIREWORKS_SPARK':('白色闪光','default SparkFX tint white; no server firework RGB NBT supplied by this particle packet','EntityFirework.java'),
 'SMOKE_NORMAL':('黑灰烟雾','RGB=(s,s,s),s in[0,.3)','EntitySmokeFX.java'),
 'FLAME':('橙黄火焰','RGB=(1,1,1); orange/yellow comes from flame texture; brightness evolves','EntityFlameFX.java'),
 'WATER_DROP':('蓝色水滴','RGB=(1,1,1); blue comes from particle atlas cells19..22','EntityRainFX.java'),
 'SLIME':('绿色黏液碎片','SlimeFactory uses slime_ball item texture with white tint','EntityBreakingFX.java'),
 'PORTAL':('紫色末影粒子','RGB=(.9s,.3s,s),s in[.4,1)','EntityPortalFX.java'),
 'SPELL_WITCH':('紫红法术','RGB=(s,0,s),s in[.35,.85)','EntitySpellParticleFX.java'),
 'CLOUD':('白灰云雾','RGB=(s,s,s),s in[.7,1]','EntityCloudFX.java'),
 'VILLAGER_HAPPY':('绿色星形','HappyVillagerFactory uses atlas82 with RGB=(1,1,1); color is in texture','EntityAuraFX.java'),
 'ENCHANTMENT_TABLE':('微蓝白色符文','RGB=(.9s,.9s,s),s in[.4,1); atlas glyph225..250','EntityEnchantmentTableParticleFX.java'),
 'EXPLOSION_LARGE':('白灰爆炸','RGB=(s,s,s),s in[.4,1); explosion animation texture','EntityLargeExplodeFX.java')}
p=rd('particle-presets.json')
for ident,v in p['presets'].items():
 name,formula,src=native[v['particle_1_8']];v['color']=dict(family_zh=name,mode='native_1_8_9_texture_and_tint',client_tint_rule=formula,source='sources/particle-color-reference/'+src,server_rgb_override=None,hypixel_original_verified=False,adoption='user_authorized_project_effect',same_at_all_weapon_levels=True)
save('particle-presets.json',p)
e=rd('effects-adopted.json');interaction={'shop.success':'purchase_success','power.on':'power_on','team_machine.purchase':'purchase_success','ultimate.purchase':'purchase_success','powerup.pickup':'powerup_pickup'}
for v in e['events']:
 profiles=[]
 if v.get('particle_profile'):profiles.append(v['particle_profile'])
 if v['id'] in interaction:
  prof=p['interaction_bindings'][interaction[v['id']]]
  if prof and prof not in profiles:profiles.append(prof)
 if v['id']=='mob.skill':profiles=sorted({m['skill'] for m in p['mob_event_bindings'].values() if m.get('skill')})
 if v['id']=='mob.split':profiles=sorted({m['child_spawn'] for m in p['mob_event_bindings'].values() if m.get('child_spawn')})
 v['color_binding']=dict(particle_profiles=profiles,colors=[p['presets'][x]['color']['family_zh'] for x in profiles],when_empty='no extra particle color; sound-only or native entity/UI effect',dispatch='resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick')
save('effects-adopted.json',e)
contract=dict(palette=palette,styles={'l':'bold','o':'italic','n':'underline','m':'strikethrough','k':'obfuscated','r':'reset to container default and clear styles'},engine='Minecraft1.8.9 non-anaglyph; color code resets styles, style code preserves color; shadow uses quarter RGB; actual world text is lit/blended',scope='all current catalog entries, all24particle presets, all52event mappings; not every unobserved original-server branch',dynamic_tokens={
 'displayName/revivedDisplayName':'preserve trusted player display color/rank component; project fallback gray &7; never force white, never accept player-injected formatting',
 'name':'context-specific mob/boss or rescuer display component; ordinary mob chat name uses &f fallback, bosses use BombieName/InfernoName/TheBroodmotherName; Guardian &b and Lil Bombie &c visually supported. Restore following literal style explicitly',
 'weaponName':'plain localized name in shop heading/purchase/upgrade fragments where caller sets color; colored item name for chest reward/claim placeholders without color; Puncher/Knife green, other guns gold',
 'perkName/armorName/doorName':'plain localized string; outer template sets style',
 'effectName':'Double Gold &6, Max Ammo &9, Insta Kill &c',
 'status_color':'trusted player color for player name; state rendered separately: &6gold amount,&eREVIVE,&cDEAD/QUIT',
 'difficulty':'Normal &a,Hard &c,RIP &4; choice except Hard color corroborated',
 'numeric_and_other_tokens':'unformatted numeric/plain text, inherit exact surrounding fragment; no section-sign injection'},
 native_nonparticle=[dict(id='bossbar_fill',color='vanilla1.8 purple/magenta GUI texture',status='visual_native',evidence=refs['powerups']),dict(id='entity_hurt',color='red overlay',status='native_client'),dict(id='enchant_glint',color='vanilla purple animated item overlay',status='video_corrob',evidence='video-visual-audit.json#weapon_upgrade'),dict(id='downed_vignette',color='red world-border warning vignette',status='project_authored'),dict(id='fire_overlay',color='orange/yellow flame texture',status='native_client'),dict(id='ammo_xp_number',color='native XP #80FF20 with black outline, GuiIngame.java:438',status='visual_native',evidence=refs['common']),dict(id='match_win_lose',color='no added dragon beam/dragon entity; sound ENDERDRAGON_DEATH only; title Win&a/Lose&c',status='existing_project_contract')],
 era_conflicts=[dict(field='perk hologram',older='2017/2018 aqua &b appearance',newer='2023 blue &9 appearance',adopted='&9',evidence=[refs['oldperk'],refs['newperk']],reason='use2023visual baseline; same-era map assumption does not prove UI never changed')],
 native_color_source='sources/particle-color-reference/manifest.json',native_texture_source='sources/vanilla-color-assets/manifest.json',corrections=corrections,remaining_original_evidence=['Unshown failure/disabled/cooldown/no-target menu states','Spectator settings and most waiting/practice item hover colors','Exact same-version text formatting for all336+templates; family-level observations do not prove unseen members','24particle mappings are authorized project design, not proof of Hypixel packet types/RGB','Rank-dependent player colors remain contextual; fixed-color screenshot is not universal'],runtime_acceptance=False)
save('color-contract.json',contract)
# Include original map text fields in the audit without promoting decorative snapshot text to active UI.
world=[]
def walk(v,path=''):
 if isinstance(v,dict):
  for k,x in v.items():
   q=path+'/'+k
   if isinstance(x,str) and (k in ['CustomName','Text1','Text2','Text3','Text4'] or (k=='Name' and ('display' in path))):world.append(dict(pointer=q,raw=x,status='preserved_map_nbt',not_active_catalog=True))
   walk(x,q)
 elif isinstance(v,list):
  for i,x in enumerate(v):walk(x,path+'/'+str(i))
walk(rd('map-models-adopted.json'));save('map-text-color-audit.json',dict(items=world,policy='preserve literal NBT/JSON colors; hide old gameplay holograms when spawning active replacements; no recolor of world snapshot'))
counts=collections.Counter(r['color_review']['status'] for r in rows.values());audit=dict(text_count=len(rows),review_status_counts=dict(counts),particle_presets=len(p['presets']),effect_events=len(e['events']),map_text_fields=len(world),references=[dict(id=k,file=v,sha256=hashlib.sha256((K/v).read_bytes()).hexdigest()) for k,v in refs.items()],unreviewed_catalog_entries=[],all_original_confirmed=False)
save('color-audit-summary.json',audit)
# Human-readable exhaustive reference, not an in-game rendering claim.
lines=['# 全部文字与特效颜色清单','','当前所有制作条目均已登记采用颜色；“采用值齐全”不等于“全部原服已证实”。每条带证据状态，未展示的错误态等明确保留未确认。','',f'共{len(rows)}条双语模板、24个粒子预设、52个事件映射、{len(world)}个地图文字字段。源文件见[color-contract.json](data/color-contract.json)。','','## 本轮修正','','倒地倒计时改为红色正文/黄色秒数；救援进度采用深绿正文/玩家显示色/灰横线/红秒数；结算统计改白标签/绿数值；击退斧名称改绿；补充死亡行动栏、尸体提示、教学书组件和Hard选项颜色；去掉原服样本不存在的固定[Zombies]聊天前缀。原始历史证据不改。','','## 证据状态说明','','visual_color_roles：画面确认颜色角色；indexed_original_tooltip_color：已索引的原服物品截图；replica_source_adopted：采用复刻配置，未获原服逐项画面；project_authored_or_unverified：项目设计或尚未确认；visual_palette_applied：已观察色系用于自编文字；visual_absence：观察画面中没有该固定前缀。','','## 文字逐项','','|键|英文（完整色码）|中文（完整色码）|依据状态|','|---|---|---|---|']
for r in rows.values():lines.append('|'+r['key']+'|`'+r['en_us'].replace('|','\\|')+'`|`'+r['zh_cn'].replace('|','\\|')+'`|'+r['color_review']['status']+'|')
lines+=['','## 特效逐项','','这些特效沿用用户已授权的项目设计。颜色来自原版1.8.9客户端纹理与着色规则，不伪造一个不变的HEX值。','','|预设|粒子类型|最终色系|客户端着色规则|','|---|---|---|---|']
for k,v in p['presets'].items():lines.append(f"|{k}|{v['particle_1_8']}|{v['color']['family_zh']}|{v['color']['client_tint_rule']}|")
lines+=['','## 仍未证实为原服的部分','','\n'.join('- '+x for x in contract['remaining_original_evidence']),'','颜色代码与皮革染色/贴图色不同；原生粒子随机亮度、阴影、世界光照和资源包都会改变最终像素。未使用本机MC。']
(P/'全部文字与特效颜色.md').write_text('\n'.join(lines)+'\n')
print(json.dumps({k:v for k,v in audit.items() if k!='references'},ensure_ascii=False))
# Searchable color preview: explicit font-rendering approximation, not a game screenshot.
def preview(text,default='#FFFFFF'):
 color=default;styles=set();parts=[]
 for token in re.split(r'([&§][0-9a-fk-or])',text):
  if re.fullmatch(r'[&§][0-9a-fk-or]',token):
   code=token[1]
   if code in palette:color=palette[code]['hex'];styles.clear()
   elif code=='r':color=default;styles.clear()
   else:styles.add(code)
  else:
   style=f'color:{color};'+('font-weight:700;' if 'l'in styles else '')+('font-style:italic;' if 'o'in styles else '')+('text-decoration:underline;' if 'n'in styles else '')
   parts.append('<span style="'+style+'">'+html.escape(token)+'</span>')
 return ''.join(parts)
labels={'visual_color_roles':'画面颜色角色','indexed_original_tooltip_color':'原服物品截图索引','replica_source_adopted':'复刻配置采用','project_authored_or_unverified':'项目设计或未证实','visual_palette_applied_to_project_text':'已观察色系用于自编文字','visual_palette_applied_to_project_stat_labels':'已观察色系用于自编统计','visual_absence_in_observed_game_chat':'画面未见固定前缀'}
page=['<!doctype html><meta charset="utf-8"><title>文字与特效颜色</title><style>body{background:#17191d;color:#ddd;font:15px system-ui;margin:30px}input{width:90%;padding:12px;background:#30343b;color:white;border:1px solid #666;position:sticky;top:8px}table{border-collapse:collapse;width:100%}td,th{padding:12px;border-bottom:1px solid #444;text-align:left;vertical-align:top}small{color:#aaa}code{font-size:11px;overflow-wrap:anywhere}.sample{background:#0e1015;padding:8px;text-shadow:1px 1px #000;min-width:280px}.paper{background:#eee2bd;text-shadow:none}.tag{font-size:12px;max-width:180px}a{color:#9cf}</style><h1>全部文字与特效颜色</h1><p>当前采用颜色预览；系统字体模拟，不是 Minecraft 实际渲染。占位符仍显示为变量。每条的原服证据状态单独列明。</p><input id="q" placeholder="搜索键、中文、英文或证据状态"><p>'+html.escape(' · '.join(labels[k]+' '+str(v) for k,v in audit['review_status_counts'].items()))+'</p><table><thead><tr><th>条目</th><th>中文</th><th>英文</th><th>证据状态</th></tr></thead><tbody>']
for r in rows.values():
 key=r['key'];default='#404040' if key in ['TeamMachine/InventoryName','menu.difficulty'] else '#FFFFFF';paper=key.startswith('book.') and 'hover' not in key
 page.append('<tr class="entry"><td><code>'+html.escape(key)+'</code></td><td class="sample '+('paper' if paper else '')+'">'+preview(r['zh_cn'],default)+'</td><td class="sample '+('paper' if paper else '')+'">'+preview(r['en_us'],default)+'</td><td class="tag">'+html.escape(labels[r['color_review']['status']])+'<br><small>'+html.escape(' / '.join(r['color_review']['evidence']))+'</small></td></tr>')
page.append('</tbody></table><h2>粒子颜色</h2><p>以下为原生纹理和客户端着色共同决定的颜色。项目选用这些效果；没有声称 Hypixel 使用同一数据包。</p><table>')
for k,v in p['presets'].items():page.append('<tr class="entry"><td>'+k+'</td><td>'+v['particle_1_8']+'</td><td>'+v['color']['family_zh']+'</td><td>'+html.escape(v['color']['client_tint_rule'])+'</td></tr>')
page.append('</table><script>document.getElementById("q").addEventListener("input",e=>{let q=e.target.value.toLowerCase();document.querySelectorAll(".entry").forEach(r=>r.hidden=!r.textContent.toLowerCase().includes(q))})</script>')
(P/'颜色总览.html').write_text('\n'.join(page))

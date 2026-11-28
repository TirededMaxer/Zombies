"""Curate development fixtures from the frozen research records; no game execution."""
from pathlib import Path
from collections import defaultdict,Counter
import json,hashlib,re,shutil
K=Path(__file__).resolve().parents[1]; ROOT=K.parent.parent
R=ROOT/'docs/research/evidence-2026-10-04'; O=Path('/Users/mac/Documents/Codex/2026-10-02/zai/outputs/zombies-research-v2'); F=Path('/Users/mac/Documents/Codex/2026-10-02/zai/outputs/zombies-research'); RAW=Path('/Users/mac/Documents/Codex/2026-10-02/zai/work/zombies-research')
for d in ['data','evidence','assets/reference','assets/textures','assets/maps','spec']: (K/d).mkdir(parents=True,exist_ok=True)
def read(p):return json.loads(p.read_text())
def save(n,x):(K/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
def md(n,s):(K/n).write_text(s+'\n')
def slug(s):return re.sub('[^a-z0-9]+','_',s.lower()).strip('_')
assets={}; sources={}; missing_refs=[]
def asset(p):
 p=Path(p)
 if not p.is_file():missing_refs.append(str(p));return None
 b=p.read_bytes();h=hashlib.sha256(b).hexdigest()
 folder='maps' if p.suffix=='.zip' else 'textures' if 'texture' in str(p) or 'head-skins' in str(p) else 'reference'
 name=f'assets/{folder}/{h[:12]}-{p.name}'
 if h not in assets:
  shutil.copy2(p,K/name);assets[h]=dict(file=name,sha256=h,bytes=len(b),original_paths=[str(p)])
 elif str(p) not in assets[h]['original_paths']:assets[h]['original_paths'].append(str(p))
 return assets[h]['file']
def snap(p):
 p=Path(p);name=('current' if R in p.parents else 'previous' if O in p.parents else 'first' if F in p.parents else 'raw')+'-'+p.name
 dest=K/'evidence'/name
 if str(p) not in sources:
  shutil.copy2(p,dest);sources[str(p)]=dict(original=str(p),file='evidence/'+name,sha256=hashlib.sha256(p.read_bytes()).hexdigest())
 return 'evidence/'+name
def refs(obj,origin):
 out=[]
 def walk(v):
  if isinstance(v,dict):
   for x in v.values():walk(x)
  elif isinstance(v,list):
   for x in v:walk(x)
  elif isinstance(v,str) and not v.startswith(('http:','https:')) and re.search(r'\.(png|jpe?g|webp)$',v):
   choices=[Path(v)] if v.startswith('/') else [origin/v,R/v,O/v,RAW/v,F/v]
   p=next((p for p in choices if p.is_file()),None)
   if p:
    x=asset(p)
    if x not in out:out.append(x)
 walk(obj);return out
# Curated backing records, not failed-search logs or full downloaded source repositories.
selection={
 'map':['historical-map-object-candidates','historical-map-summary','historical-map-block-registry-audit','historical-map-extended-block-ids','historical-window-marker-comparison','historical-map-texture-downloads','map-sign-text-comparison','map-candidate-spatial-comparison','easter-map-point-candidates'],
 'weapons':['skyline-weapon-tooltips','historical-weapon-shop-holograms','soaker-image-recheck','hit-economy-source-audit'],
 'ui':['historical-visible-text','historical-machine-holograms','official-party-menu','menu-tooltip-observations','percy-team-machine-observations','dragon-wrath-historical-tooltip','lucky-chest-2024-observations','kaisheng-public-guide-observations','tutorial-book-candidates','tutorial-ui-observations','tutorial-ui-followup','tutorial-hover-observations','archive-pregame-inventory-audit','formatted-chat-candidates','official-refill-text-candidates','nmz-recognizer-source-audit'],
 'mobs':['littlephilip-mob-appearance-audit','community-mob-attribute-changes','child-mob-lifecycle-audit'],
 'player':['gaara-round-respawn-observations','cast-death-spectator-observations','sumo-death-result-observations','sumo-remaining-candidates','revive-followup','death-retention-version-audit','spectator-source-followup'],
 'effects':['weapon-sound-candidates','nonweapon-sound-candidates','replay-and-sound-route-audit'],
 'rounds':['atwiki-wave-source-audit','zu-special-wave-clues','faircauth-source-audit']}
for names in selection.values():
 for n in names:snap(R/'data'/f'{n}.json')
for n in ['historical-weapon-ui','historical-mob-appearance','candidate-map-template','community-window-coordinates','window-coordinate-interpretation','map-object-details','map-object-summary','english-chat-patterns','bilingual-recognition','nmz-powerup-patterns','round-evidence','head-skin-manifest']:
 snap(O/'data'/f'{n}.json')
for n in ['patch-ledger','conflict-decisions','working-profile','target-field-matrix']:snap(R/'consolidated'/f'{n}.json')
# Actual source-backed rules and explicit working inheritance. Newest source wins only on its own field.
mat=read(R/'consolidated/target-field-matrix.json');rules=[]
for row in mat['rules']:
 rules.append(dict(id='rule.'+row['field'],field=row['field'],value=row['working_value'],unit='blocks' if 'distance_blocks' in row['field'] else None,evidence_scope=row['target_confidence'],source_patch=row['last_explicit_patch'],use='target_anchor' if row['target_confidence'].startswith('explicit') else 'working_inheritance',unresolved=row['unknown']))
for field,value in [('controls.shoot','RIGHT_CLICK'),('controls.reload','LEFT_CLICK'),('controls.buy','RIGHT_CLICK'),('controls.repair_window','HOLD_SNEAK'),('controls.revive','HOLD_SNEAK'),('story.victory_round',30)]:
 rules.append(dict(id='rule.'+field,field=field,value=value,use='historical_rule_working_inheritance',source_patch='launch',unresolved=[]))
hit=read(R/'data/hit-economy-source-audit.json')
for i,st in enumerate(hit['official_statements']):rules.append(dict(id=f'official_combat_{i+1}',use='dated_official_rule_not_complete_formula',source=st['url'],date=st['date'],statement=st))
rules +=[dict(id='rule.fast_revive.suppression',field='fast_revive.suppression',value='frequent_downs_within_time_window',use='official_design_at_2024_01_15',source_patch='jan2024_reply',threshold=None,window_seconds=None),dict(id='rule.currency.separation',value='match_gold_and_arcade_rewards_are_distinct',use='implementation_constraint',source_patch='summer2018')]
save('data/rules.json',dict(profile='DE-2024-06-26-research',rules=rules,source_ledger=snap(R/'consolidated/patch-ledger.json'),not_executable_current_plugin_config=True))
# Normalize the tooltip numbers without inventing underlying precision or mechanics.
statmap={'Damage':('damage_hp_display','HP'),'Ammo':('ammo_display','display_count'),'Clip Ammo':('clip_display','display_count'),'Fire Rate':('fire_interval_seconds_display','seconds_display'),'Reload':('reload_seconds_display','seconds_display'),'Enemies Affected':('enemies_affected_display','targets_display'),'Knockback Cooldown':('knockback_cooldown_seconds_display','seconds_display'),'Bonus Damage':('bonus_damage_display','raw')}
weapons=[]
for i,e in enumerate(read(R/'data/skyline-weapon-tooltips.json')['entries']):
 name=e['name_visible'];group=re.sub(r' Ultimate(?: [IVX]+)?$','',name);stats={}
 for line in e['visible_stat_lines']:
  label,val=line.split(':',1);key,unit=statmap[label];parts=[s.strip() for s in val.split('→')]
  def value(s):
   if unit=='raw':return s
   m=re.fullmatch(r'([0-9]+(?:\.[0-9]+)?)(?: HP|s)?',s)
   return float(m[1]) if m and '.' in m[1] else int(m[1]) if m else s
  stats[key]=dict(unit=unit,display_value=value(parts[-1]),base_or_previous_upgrade_display=value(parts[0]) if len(parts)==2 else None,arrow_present=len(parts)==2,source_literal=line)
 weapons.append(dict(id=f'skyline-{i:02d}',weapon_id=slug(group),name_visible=name,state=e['state'],stats=stats,tooltip_lines=e['normalized_visible_lines'],colors=e['visible_colors'],enchantment=e.get('visible_enchantment_line'),source_snapshot=snap(R/'data/skyline-weapon-tooltips.json'),source_pointer=f'/entries/{i}',source_url=e['page_url'],source_date=e.get('upload_date_as_displayed'),date_kind='upload_not_capture',map_confirmed=False,original_client_confirmed=False,use='historical_ui_fixture',runtime_damage_verified=False,assets=refs(e,R)))
for i,e in enumerate(read(O/'data/historical-weapon-ui.json')['entries']):
 group=re.sub(r' [IVX]+$','',e['weapon']);weapons.append(dict(id=f'littlephilip-{i:02d}',weapon_id=slug(group),name_visible=e['weapon'],base_display=e['before'],upgrade_display=e['after'],source_snapshot=snap(O/'data/historical-weapon-ui.json'),source_pointer=f'/entries/{i}',source_url=e['source'],source_date=e.get('source_image_label'),date_kind='attachment_label_not_capture',use='historical_ui_fixture',runtime_damage_verified=False,assets=refs(e,O)))
# Most recent directly observed extra display precision is retained, not rounded into older tooltip.
lc=read(R/'data/lucky-chest-2024-observations.json')
weapons.append(dict(id='soaker-chat-2024',weapon_id='zombie_soaker',name_visible='水枪',display_summary=lc['soaker_claim_summary'],date='2024-08-08',source_snapshot=snap(R/'data/lucky-chest-2024-observations.json'),source_pointer='/soaker_claim_summary',use='later_chat_display_fixture_not_hover_lore',assets=refs(lc['soaker_claim_summary'],R)))
save('data/weapons.json',dict(entries=weapons,notes=['Fire Rate保留来源单位s，不转为每秒发数或调度tick。','Arrow是基础/上一升级→本升级，不是日期变化。','Ammo是否包含Clip未知，不先减去弹夹。','Soaker0.2s/0.25s保留各自显示，未证明真实改速或舍入规则。','近战属性栏不能当服务器1.8.9物品lore。'],pistol_override=dict(clip_display=14,ammo_display=448,source_patch='sep2018',scope='仅目标档；不修改历史fixture')))
# All waves including the RIP special rows stay intact, useful for scheduler fixtures.
for diff,code in [('normal','DEN'),('hard','DEH'),('rip','DER')]:
 p=O/'data'/f'{code}_WAVES.json';rows=[]
 for ri,r in enumerate(read(p),1):
  waves=[]
  for wi,w in enumerate(r['waves'],1):waves.append(dict(wave=wi,tick=w['ticks'],source_prefixes=w['prefixes'],source_mob_count=w['mobCount'],mob_quotas=None,source_payload=w))
  rows.append(dict(round=ri,waves=waves,scheduled_count_sum=sum(x['source_mob_count'] for x in waves),sum_is_not_total_kills=True))
 save(f'data/rounds-{diff}.json',dict(difficulty=diff,use='community_scheduler_fixture',original_server_version=None,source_snapshot=snap(p),rounds=rows,not_proven=['每波怪种配额','计时起点','实体间隔与顺序','Boss/分裂是否计入','人数影响','目标版一致性']))
# Spatial building inputs: exact file-derived coordinates, provenance carried with them.
world=read(O/'data/candidate-map-template.json');win=read(R/'data/historical-window-marker-comparison.json')
save('data/map-layout.json',dict(use='community_layout_candidate',template=world,template_source=snap(O/'data/candidate-map-template.json'),not_runtime_defaults=['autoStartStop','preventBuilding'],windows=[dict(id=f'{slug(w["room"])}_{w["window"]}',room=w['room'],community_fixed_point_raw=w['addon_raw'],candidate_world_position=w['addon_halved'],historical_red_carpet_at_floor=w['red_carpet_at_floor'],accepted_spawn_position=False) for w in win['entries']],window_source=snap(R/'data/historical-window-marker-comparison.json'),coordinate_warning='仅除2解释社区定点坐标；不作平移、取整或镜像修正；与现代模板位置不同须核查。',unknown=['区域体积','玩家出生朝向','门开合方块差分','机器点击体积','浮空字坐标']))
map_assets=[]
for p,version in [(R/'downloads/Zombies-2017-09-26.zip','1.12.1'),(RAW/'ZombiesDeadEndWorld.zip','1.20.4')]:map_assets.append(dict(file=asset(p),saved_version=version,accepted_original_world=False,use='static_conversion_and_comparison_input'))
tex=[]
for e in read(R/'data/historical-map-texture-downloads.json')['entries']:
 tex.append(dict(file=asset(R/e['file']),texture_url=e['download_url'],positions=e['archive_occurrences'],use='candidate_map_decoration_not_enemy_skin'))
save('data/map-assets.json',dict(worlds=map_assets,head_textures=tex,legacy_nbt=snap(R/'data/historical-map-object-candidates.json'),modern_nbt=snap(O/'data/map-object-details.json'),legacy_compatibility='异常扩展ID在Y8；不删除后宣称无损。建筑ID在1.8表内不等于完整NBT已兼容。'))
# UI/text source fixtures, retain exact visible strings; format-code candidates stay separate.
ui=[]
for n in selection['ui']:
 d=read(R/'data'/f'{n}.json');ui.append(dict(id=n,source_snapshot=snap(R/'data'/f'{n}.json'),use='source_specific_ui_fixture' if n not in ['formatted-chat-candidates','nmz-recognizer-source-audit','archive-pregame-inventory-audit'] else 'candidate_not_original_catalog',assets=refs(d,R)))
save('data/ui-evidence.json',dict(entries=ui,exact_target_locale_catalog_complete=False))
texts=[]
for n,arr in [('historical-visible-text','rows'),('historical-machine-holograms','entries'),('historical-weapon-shop-holograms','entries')]:
 d=read(R/'data'/f'{n}.json')
 for i,e in enumerate(d[arr]):texts.append(dict(id=f'{n}:{i}',source_snapshot=snap(R/'data'/f'{n}.json'),source_pointer=f'/{arr}/{i}',value=e,use='visible_text_fixture',assets=refs(e,R)))
for n,fields in [('percy-team-machine-observations',['chat']),('lucky-chest-2024-observations',['chat','holograms'])]:
 d=read(R/'data'/f'{n}.json')
 for key in fields:
  for i,e in enumerate(d[key]):texts.append(dict(id=f'{n}:{key}:{i}',source_snapshot=snap(R/'data'/f'{n}.json'),source_pointer=f'/{key}/{i}',value=e,use='visible_text_fixture',assets=refs(e,R)))
save('data/text-fixtures.json',dict(entries=texts,template_policy='不把示例姓名数字自动变成已验证占位符；不猜§色码；不把英语剩余文本自行翻成官方中文。',recognizer_candidates=[snap(O/'data/english-chat-patterns.json'),snap(O/'data/bilingual-recognition.json'),snap(R/'data/formatted-chat-candidates.json')]))
menus=[dict(id='team-en-2018',date='2018-11-16',rows=3,columns=9,slots_zero_based=[11,13,15,22],full_revive=read(R/'data/percy-team-machine-observations.json')['tooltip'],source=snap(R/'data/percy-team-machine-observations.json'),use='dated_visual_fixture'),dict(id='team-zh-sample-2022',date='2022-04-25',client='1.16.5',rows=3,columns=9,ammo_supply=read(R/'data/menu-tooltip-observations.json')['entries'][0],source=snap(R/'data/menu-tooltip-observations.json'),use='dated_visual_fixture_not_1_8_9_pixels'),dict(id='party-official-2018',value=read(R/'data/official-party-menu.json'),source=snap(R/'data/official-party-menu.json'),use='partial_official_screenshot')]
save('data/menus.json',dict(slot_indexing='zero_based',entries=menus,ultimate_menu_exists=None,warning='不因团队机器有菜单就预设Ultimate也有菜单。'))
# Costs are useful arithmetic fixtures but never all merged into one economy silently.
prices=[]
for n,key in [('historical-machine-holograms','entries'),('historical-weapon-shop-holograms','entries'),('kaisheng-public-guide-observations','shop_image_observations'),('historical-visible-text','rows')]:
 for i,e in enumerate(read(R/'data'/f'{n}.json')[key]):
  val=e.get('price_displayed',e.get('value'))
  if val is None and len(e.get('visible_lines',[]))>1 and isinstance(e['visible_lines'][1],str):
   m=re.fullmatch(r'([0-9,]+) Gold',e['visible_lines'][1]);val=int(m[1].replace(',','')) if m else None
  if val is not None:prices.append(dict(id=f'{n}:{i}',item=e.get('name_visible',e.get('weapon',e.get('name',e.get('visible_lines',[None])[0]))),display_price=val,source_snapshot=snap(R/'data'/f'{n}.json'),source_pointer=f'/{key}/{i}',use='historical_price_fixture'))
transactions=[dict(id='full_revive_2018',balances=[16997,14997,12997],cost_each=2000,source=snap(R/'data/percy-team-machine-observations.json'),scope='两笔观察；计分板更新延迟，不要求同帧同步'),dict(id='lucky_chest_2024',balances=[2773,1773],cost_each=1000,source=snap(R/'data/lucky-chest-2024-observations.json'),scope='一次录像消费')]
transactions.extend([dict(id='ammo_supply_2022',balances=[9563,8563],cost_each=1000,source='https://www.bilibili.com/video/BV1LR4y1P7cm/',source_observation=13,scope='一次录像消费'),dict(id='sniper_ultimate_2022',balances=[3074,1574],cost_each=1500,source='https://www.bilibili.com/video/BV1LR4y1P7cm/',source_observation=17,scope='单次狙击枪强化')])
save('data/economy.json',dict(prices=prices,transactions=transactions,hit_formula=None,source_for_hit_candidates=snap(R/'data/hit-economy-source-audit.json'),currency_domains=['match_gold','arcade_reward_coins'],target_prices_complete=False))
# Mob composition/art: preserve per-round change rows, do not forward-fill invisible guesses.
m=read(R/'data/community-mob-attribute-changes.json');appear=read(R/'data/littlephilip-mob-appearance-audit.json')
save('data/mobs.json',dict(use='normal_attribute_candidates_and_historical_visual_fixtures',attribute_changes=m['mobs'],attribute_source=snap(R/'data/community-mob-attribute-changes.json'),warnings=m['limitations']+['attack_attribute不是玩家最终承伤；药水等级、装备和减伤顺序未核实。','changes只保留变化行，不擅自补齐未列回合或Hard/RIP。'],appearances=[dict(source_value=e,assets=refs(e,R)) for e in appear['entries']],appearance_source=snap(R/'data/littlephilip-mob-appearance-audit.json'),lifecycle_source=snap(R/'data/child-mob-lifecycle-audit.json')))
for group in ['player','effects']:
 entries=[]
 for n in selection[group]:
  d=read(R/'data'/f'{n}.json');value=d if n!='replay-and-sound-route-audit' else {k:d[k] for k in ['sound_rendering_boundary','candidate_sound_inventory','outcome']}
  entries.append(dict(id=n,source_snapshot=snap(R/'data'/f'{n}.json'),assets=refs(d,R),value=value))
 save('data/'+group+'.json',dict(entries=entries,use='source_scoped_behavior_or_sound_fixtures',not_accepted_as_global_runtime_parameters=True))
# Useful continuous and isolated observations, excluding cross-map replay and pending screenshot.
v=read(R/'data/video-observations.json')['sources'];selected=[]
for s in v:
 if s.get('map')=='Alien Arcadium':continue
 for i,ob in enumerate(s['observations']):
  selected.append(dict(id=f'{s["id"]}:{i}',source_url=s['url'],scoreboard_date=s.get('scoreboard_date_visible'),publication_date=s.get('publication_date'),client_version=s.get('client_version'),language=s.get('language'),resource_pack=s.get('resource_pack'),limits=s.get('limitations',[]),observation=ob,assets=refs(ob,R)))
save('data/visual-cases.json',dict(entries=selected,use='visual_or_state_sequence_acceptance_reference; exact timing not implied'))
# Rebase narrative cross-references in curated behavior records. The evidence
# snapshots above retain the byte-identical original paths and content.
aliases={str(Path(p).relative_to(R)):row['file'] for p,row in sources.items() if R in Path(p).parents}
def localize(value):
 if isinstance(value,dict):return {k:localize(v) for k,v in value.items()}
 if isinstance(value,list):return [localize(v) for v in value]
 if isinstance(value,str):
  for original,replacement in aliases.items():
   value=re.sub(r'(?<![\w/])'+re.escape(original)+r'(?![\w/])',lambda m:replacement,value)
 return value
for name in ['player','effects','visual-cases']:
 d=localize(read(K/f'data/{name}.json'))
 d['reference_path_policy']='Cross-references rebased to this kit; byte-identical originals remain in evidence/.'
 save(f'data/{name}.json',d)
# Highest-value first-round image and implementation-boundary notes.
for p in F.rglob('*'):
 if p.is_file() and p.name in ['de-floorplan.jpg','official-2017.png','official-2017-2.png','official-2017-3.png','scoreboard.png','hotbar.png','lucky-chest.png']:asset(p)
snap(F/'研究结论.md');snap(F/'视觉证据.md')
for p in [RAW/'addon-LICENSE.txt']:
 if p.exists():snap(p)
# Table views with actual numbers, not another list of file paths.
ls=['# 武器：可用于物品和配置设计的实际数据','','历史UI数据不冒充实际伤害。表格保留原显示精度；目标终极手枪覆盖值只改14/448两个字段。','', '| 名称/状态 | 显示值 | 来源记录 |','|---|---|---|']
for w in weapons:
 vals='；'.join(x['source_literal'] for x in w.get('stats',{}).values())
 if not vals:vals=json.dumps(w.get('base_display',w.get('display_summary','详见完整悬停')),ensure_ascii=False)+' → '+json.dumps(w.get('upgrade_display',''),ensure_ascii=False)
 ls.append(f'| {w["name_visible"]} | {vals} | `{w["id"]}` |')
ls+=['','完整名称、lore、颜色、逐条图片与JSON指针见[data/weapons.json](../data/weapons.json)。13个武器组含近战；Gold Digger五次升级各自独立。', '', '喷水枪2024领取摘要为0.25s、3x；旧悬停为0.2s及异常3blockX。它们不能先舍入再合并。']
md('spec/武器.md','\n'.join(ls))
ls=['# 三难度逐波候选','','每格为 `tick:数量[标记]`。tick沿用社区文件，不自行假设计时从标题出现、第一怪或回合清空时开始。','', '| 回合 | Normal | Hard | RIP |','|---|---|---|---|']
rr=[read(K/f'data/rounds-{d}.json')['rounds'] for d in ['normal','hard','rip']]
for i in range(30):
 ls.append('| '+str(i+1)+' | '+' | '.join('; '.join(f'{w["tick"]}:{w["source_mob_count"]}[{",".join(w["source_prefixes"])}]' for w in rows[i]['waves']) for rows in rr)+' |')
ls+=['','此表可直接作为调度器输入样本，不能生成确定的怪种配额。RIP第10/20回合额外波保留。各行数量之和不是Boss/分裂后最终击杀数。']
md('spec/30回合.md','\n'.join(ls))
ls=['# 地图与交互点候选','','两个世界ZIP和NBT、39张历史头颅装饰贴图已经随包保存。仅作静态转换/定位输入，没有在MC加载。','', '| 区域 | 窗口 | 解码世界坐标 | 旧图地毯对应 |','|---|---|---|---|']
for w in win['entries']:ls.append(f'| {w["room"]} | {w["window"]} | {w["addon_halved"]} | {w["red_carpet_at_floor"]} |')
ls+=['','## 门连接与候选价格','','这些是Lama复刻配置值，不是原服已验收值。','', '| 连接 | 候选Gold | 门体两个角点 |','|---|---|---|']
for d in world['doors']:ls.append(f'| {d["area1"]} ↔ {d["area2"]} | {d["gold"]} | `{json.dumps(d["position"])}` |')
ls+=['','武器店3、护甲店5、宝箱点4、Perk点7及电源/团队机器的候选位置见[data/map-layout.json](../data/map-layout.json)。模板中的`autoStartStop=false/preventBuilding=false`不作为原服玩法。']
md('spec/地图点位.md','\n'.join(ls))
ls=['# 可复用UI与交易样本','','## 团队机器','','27格；0起算物品位置11、13、15、22。2018英语Full Revive：13槽、golden_apple:0、2000 Gold。2022简体画面Ammo Supply在11槽、1000金钱；不能据此补齐另两项简中名称。','', 'Full Revive的原英文正文为两行：`Revives all downed and dead` / `teammates.`；按钮提示`Click to purchase!`。精确§格式码仍缺。', '', '2022 Ammo Supply正文：`填满你和队友所有武器的弹药。`；名称仍是英文。不要自动翻译成自拟官方名。','', 'Party Options为36格，Hard悬停位13；11及31部分图标可见。不能据遮挡图猜全部选项/第四档。','', 'Ultimate是否存在独立菜单仍未确定，先保留交互契约，不照团队机器编造一个界面。','', '## 历史可见价格','','| 商品 | 显示价格 | 记录 |','|---|---|---|']
for p in prices:ls.append(f'| {p["item"] or "名称被裁切"} | {p["display_price"]} | {p["id"]} |')
ls+=['','Full Revive16997→14997→12997、幸运箱2773→1773可直接作交易扣款样本；它们不证明冷却、涨价、失败交易、多人同时点击的规则。','', '全部转录与截图在[data/text-fixtures.json](../data/text-fixtures.json)、[data/menus.json](../data/menus.json)、[data/ui-evidence.json](../data/ui-evidence.json)。高级物品调试行不属于服务器lore。']
md('spec/UI与经济.md','\n'.join(ls))
save('data/source-manifest.json',dict(sources=list(sources.values()),assets=list(assets.values()),unresolved_asset_paths=missing_refs))
save('data/kit-summary.json',dict(weapons=len(weapons),weapon_groups=len(set(w['weapon_id'] for w in weapons)),rules=len(rules),rounds=90,waves={d:sum(len(x['waves']) for x in read(K/f'data/rounds-{d}.json')['rounds']) for d in ['normal','hard','rip']},window_candidates=30,mob_families=len(m['mobs']),mob_visual_variants=len(appear['entries']),menu_snapshots=len(menus),text_fixtures=len(texts),visual_cases=len(selected),copied_assets=len(assets),source_snapshots=len(sources),complete_original_spec=False))
print(json.dumps(read(K/'data/kit-summary.json'),ensure_ascii=False))

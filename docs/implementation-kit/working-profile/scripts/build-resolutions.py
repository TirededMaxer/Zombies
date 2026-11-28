from pathlib import Path
import json
P=Path(__file__).resolve().parents[1];K=P.parent;D=P/'data'
def rd(p):return json.loads(p.read_text())
def save(n,x):(D/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
paths={
 'VER':['production-scope.json'], 'MAP':['map-conversion-report.json','spatial-adopted.json','map-models-adopted.json'],
 'AREA':['spatial-adopted.json'], 'WIN':['windows-adopted.json','spatial-adopted.json'],
 'DISPLAY':['holograms-adopted.json','map-models-adopted.json','ui-catalog.json'],
 'MENU':['ui-layouts.json','ui-catalog.json','economy-adopted.json'], 'INV':['ui-layouts.json','ui-catalog.json'],
 'GUN':['weapon-runtime-adopted.json','ai-combat-adopted.json'], 'SPECW':['weapon-runtime-adopted.json'],
 'ECON':['economy-adopted.json','spatial-adopted.json'], 'PERK':['perks-player-adopted.json'],
 'CHEST':['chest-migration.json','holograms-adopted.json','ui-catalog.json'],
 'MOB':['mob-attributes-adopted.json','mob-combat-adopted.json','mob-visuals-adopted.json','mob-head-textures.json'],
 'WAVE':['wave-design.json','rounds-designed-normal.json','rounds-designed-hard.json','rounds-designed-rip.json','mob-visuals-adopted.json'],
 'AI':['ai-combat-adopted.json','mob-combat-adopted.json','match-flow-adopted.json'],
 'BOSS':['mob-combat-adopted.json','wave-design.json'], 'CHILD':['wave-design.json','mob-combat-adopted.json'],
 'PLAYER':['perks-player-adopted.json','revive-death.json'], 'DOWN':['revive-death.json','corpse-model.json','holograms-adopted.json'],
 'REV':['revive-death.json','economy-adopted.json'], 'DEATH':['revive-death.json','corpse-model.json','ui-layouts.json'],
 'POWER':['powerups-adopted.json','effects-adopted.json'], 'TEXT':['ui-catalog.json','ui-layouts.json','holograms-adopted.json'],
 'SOUND':['effects-adopted.json'], 'PART':['particle-presets.json','effects-adopted.json'],
 'FLOW':['match-flow-adopted.json','ui-layouts.json'], 'LANG':['ui-catalog.json','ui-layouts.json']}
# Concrete outstanding material/evidence checks, distinct from an implementation backlog.
left=[
 ('MAP-03','光照与天空实际渲染','需在获准的1.8.9验证环境检查天空光、块光、日照和视距；离线NBT无法证明最终画面。','client_acceptance'),
 ('MAP-07','Y=8原始扩展ID','21001个异常ID已按坐标记录并清为空气；其原始含义仍无证据。游戏层Y>=16未改。','source_fidelity'),
 ('MAP-08','历史/现代告示牌差异','不合并现代新增牌；工作图保留历史存档。54/69牌的来源差异保留为历史说明；按用户同年代地图一致的前提使用现有地图，不阻塞制作。','source_fidelity'),
 ('AREA-01','楼梯、半砖与跨层边界','4147格连通地面是离线区域代理；需运行时AABB验证边缘、楼梯、栏杆、跃过门槛时区域归属。','client_acceptance'),
 ('AREA-07','所有出生及机器落点','已给出落点和安全选择规则；需逐点验证玩家体积、叠人、墙角、楼板以及临时阻挡。','client_acceptance'),
 ('WIN-01','30窗及5处旧坐标异常','已用模板绑定地图并选择内侧落点；需确认实际可刷、路径可达，不能把离线匹配称为原服坐标认证。','client_acceptance'),
 ('WIN-05','30条翻窗轨迹','已给起终点/12tick/.35弧高；还需检查实际实体体积与窗板碰撞，必要时逐窗调整。','client_acceptance'),
 ('DISPLAY-01','148盔甲架与机器归属','NBT完整保留，3格内最近机器只是自动绑定；需确认有歧义的装饰组、朝向以及新旧浮空字重复显示。','visual_acceptance'),
 ('DISPLAY-06','每个状态的原服精确颜色','全部350条模板、24粒子和52事件已列采用色；原服颜色仍有未展示错误态、观战/候场悬停等。逐键证据状态见color-audit-summary.json、color-contract.json及全部文字与特效颜色.md；不得把项目定稿当原服认证。','source_fidelity'),
 ('DISPLAY-07','31处浮空字实际视觉位置','数值锚点已齐，行距.25；需实际视角检查遮挡、与机器模型重叠和滚动奖励高度。','visual_acceptance'),
 ('MENU-01','队伍选项及观战设置的原服布局','当前有可实现布局；未拍到的格位/选中态采用项目设计，仍缺原服对应画面。','source_fidelity'),
 ('INV-07','原版教学书两页与HIDE/CONTROLS','现有玩法文本是项目自编，尚未获得目标版完整书页、按钮组件和所有点击分支；工作规则另定，不能标成原文。','source_fidelity'),
 ('MOB-06','原服特殊怪头颅贴图','已固定3份公开MHF皮肤与哈希；无法证明与原服Magma/Ender/Inferno纹理完全相同。Guardian头为待适配叠加方案。','source_fidelity'),
 ('MOB-05','24个装备变体实际外观','已给实体类型、持物、护甲和染色；RGB是参考图色系的项目选择，需实际比对色值、Guardian相对位置和幼年体型。','visual_acceptance'),
 ('DEATH-11','携带装备的平躺玩家模型','有生命周期、皮肤与装备快照合同；1.8假玩家睡姿/虚拟床包适配尚未实现验证，尤其Tab清理与装备渲染。','client_acceptance'),
 ('DOWN-06','倒地红屏效果','按个人WorldBorder警告设计，实际强度取决于1.8客户端；需验证出现和清除，不得影响真实世界边界。','client_acceptance'),
 ('LANG-05','双语换行与1.8计分板限长','文本格式校验通过仍不能替代中文字宽、Lore换行、书页行数和16字符队伍前后缀的实际渲染检查。','visual_acceptance'),
 ('GUN-01','采用武器参数与原服实测','13族30等级状态有明确采用值和冲突出处；未证明显示值就是原服实际伤害、备弹语义或每发tick。','source_fidelity'),
 ('WAVE-01','三难度配额与实战平衡','90回合/266波配额和装备引用完整；属于用户批准分配，需1/2/3/4人完成实战，不按人数缩放数据。','gameplay_acceptance'),
 ('SOUND-08','完整事件听感','52事件的声音、静音、音量/音高/听众已定义；需核验1.8实际枚举/重叠/衰减、龙死亡音的完整播放。','client_acceptance'),
 ('PART-02','24种预设的实际视觉品质','数量和轨迹已给；粒子寿命为客户端原生，仍需检视密度、链路、蓄力与分裂效果及多人性能。','visual_acceptance')]
remaining=[dict(id='CHECK-'+str(i+1).zfill(2),gap_id=g,title=t,detail=d,type=k) for i,(g,t,d,k) in enumerate(left)]
save('remaining-checks.json',dict(no_pending_user_questions=True,items=remaining,boundary='来源一致性缺口、客户端验收与工程实现分开；不是21个必须继续询问用户的规则问题。'))
bygap={}
for r in remaining:bygap.setdefault(r['gap_id'],[]).append(r['id'])
items=[]
for g in rd(K/'data/missing-materials.json')['items']:
 files=paths[g['group']];assert all((D/f).exists() for f in files)
 items.append(dict(gap_id=g['id'],field=g['missing'],evidence_status=g['status'],development_status='working_defaults_selected_requires_engine_binding',adoption=files[0],adoption_files=files,original_verified=False,remaining_checks=bygap.get(g['id'],[]),remaining='相关工作值已选定；需实现、回归和实际客户端验证。原服证据状态不因授权设计而关闭。'))
save('development-status.json',dict(policy='按最新逐项授权采用具体工作配置；260项是证据字段索引，不是完整原服认证或已实现代码计数。',items=items))
d=rd(D/'gameplay-decisions.json');d['references']=sorted({f for fs in paths.values() for f in fs});d['counts'].update(active_gap_items=260,regions=8,window_count=30,chest_sites=5,chest_prizes=8,mob_equipment_variants=24,ui_strings=len(rd(D/'ui-catalog.json')['entries']));d['superseded']+=['fourth difficulty attribution','starter pistol/knife/practice gun in chest','four unbound chest sites','full death immediately removing corpse','resume frozen reload after rescue'];save('gameplay-decisions.json',d)
print(json.dumps(dict(active_fields=len(items),remaining_material_and_acceptance_checks=len(remaining))))

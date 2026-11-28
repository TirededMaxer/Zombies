from pathlib import Path
import json,hashlib,re
K=Path(__file__).resolve().parents[1]; R=K.parent/'research/evidence-2026-10-04';F=Path('/Users/mac/Documents/Codex/2026-10-02/zai/outputs/zombies-research')
def read(n):return json.loads((K/n).read_text())
def save(n,x):(K/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
def md(n,s):(K/n).write_text(s+'\n')
s=read('data/kit-summary.json');g=read('data/missing-materials.json');mf=read('data/source-manifest.json')
# A development-facing organization, not a claim about Hypixel's private architecture.
modules=[
 ('match','对局与候场','WAITING、COUNTDOWN、ROUND_ACTIVE、ROUND_BREAK、WON、LOST等为本插件建议状态名；真实转移时机由证据定义。',['data/rules.json','data/visual-cases.json'],['VER','FLOW']),
 ('world','世界/区域/门窗','载入副本、区域检测、门窗状态、坐标映射、机器摆放。',['data/map-layout.json','data/map-assets.json'],['MAP','AREA','WIN','DISPLAY']),
 ('rounds','回合与刷怪','按难度调度；源表保留空配额，当前开发采用working-profile的项目设计配额。',['data/rounds-normal.json','data/rounds-hard.json','data/rounds-rip.json'],['WAVE','MOB','AI','BOSS','CHILD']),
 ('combat','武器与伤害','显示数据与实际伤害/弹道分字段；物品身份不要依赖可翻译displayName。',['data/weapons.json','data/mobs.json','data/rules.json'],['GUN','SPECW','MOB','AI']),
 ('economy','交易与技能','局内Gold和Arcade币分账；成功/失败/并发交易保留独立事件。',['data/economy.json','data/ui-evidence.json'],['ECON','PERK','CHEST','POWER']),
 ('player','玩家生命周期','ALIVE/DOWNED/DEAD_SPECTATOR是建议业务状态；网络在线与否作为独立标记，断线按用户指示进入完全死亡状态。',['data/player.json','data/rules.json'],['PLAYER','DOWN','REV','DEATH']),
 ('presentation','菜单/文本/浮空字','物品槽用0起算；可见文字、格式码、客户端调试行分开存储。',['data/menus.json','data/text-fixtures.json','data/ui-evidence.json'],['DISPLAY','MENU','INV','TEXT','LANG']),
 ('effects','声音与粒子','每个事件独立描述声音层/粒子参数；社区识别音高不直接当最终播放参数。',['data/effects.json'],['SOUND','PART']),
 ('results','结算','按工作方案统计并结算；可选内容已移出本插件范围。',['data/visual-cases.json','working-profile/data/match-flow-adopted.json'],['FLOW'])]
save('data/module-map.json',dict(status='proposed_plugin_organization_not_hypixel_source',modules=[dict(id=i,name=n,responsibility=r,inputs=fs,missing_groups=gs) for i,n,r,fs,gs in modules]))
md('spec/开发接入.md','''# 如何把材料用于当前插件

仓库目前只有`ZombiesPlugin`启停日志，依赖Spigot 1.8.8 API，Java release 8；没有玩法数据加载器。这套JSON是**配置设计、加载器开发、界面制作和回归样本输入**，不能仅复制进resources就宣称已经接入。

## 数据约定

- 用稳定内部ID区分物品、区域和事件；可翻译名字单独管理。候选源码中的`Apartment/Apartments`、`Rooftop/Roof Top`保留来源名称，建立明确映射，不静默替换可见字。
- 槽位统一0起算，坐标保留原精度；距离的公式和比较符未确定时留空。社区定点窗口只做已审计的÷2，不额外移位。
- `null`代表未取得素材，不代表0、关闭或无限制。`false`必须有明确语义，不能把未测定写成false。
- `*_display`仅是UI数值；实际伤害、调度tick、弹药语义分别建字段。显示0.2s不可自动推断正好4tick。
- 社区波次中`mobCount`和`prefixes`原样保留；逐怪种配额缺失时不按均匀随机填补后称为原服。
- `use`和来源必须跟着值走。历史画面可用于对应年代显示样本；主档采用旧值时保留“沿用待验”标记。

## 状态事件建议

对局状态与玩家生命状态分开。在线/离线单独记录；用户明确退出即完全死亡，重连保持死亡。对局结束与回合结束分别处理，实体/界面/任务的清理与奖励记账独立。

可先建立这些事件接口：`RoundStarted`、`WaveDue`、`EnemySpawned`、`EnemyKilled`、`WindowBoardRepaired`、`PurchaseCommitted`、`WeaponReloadStarted/Completed/Cancelled`、`PlayerDowned`、`ReviveStarted/Interrupted/Completed`、`PlayerBledOut`、`PlayerRespawned`、`ConnectionChanged`、`MatchFinished`。这些是我们建议的代码接口名，不是取得的Hypixel源码。

在参数未明确的模块中，记录输入/状态/输出，便于后续替换。用户已批准的复刻或项目设计必须标记来源；救援技能清理等最新规则见working-profile，不被历史证据覆盖。

## 当前能直接落地的工作

1. 根据`rules.json`做按键、30回合流程、难度权限及目标版开关的规格实现。
2. 根据武器显示表、菜单格位和文本样本实现物品/界面数据模型与历史渲染样本。
3. 源表用于保留证据；当前调度器采用working-profile/data/rounds-designed-*.json，三难度90回合/266波配额是获准的项目设计。
4. 用30窗口和8门候选在静态地图副本上标注并做空间配置编辑；地图加载/转换仍须另行验证。
5. 用四组交易和死亡/救援录像建立事件回放样本，检查扣款、状态转换和UI的相对先后。
6. 用原图和39张装饰纹理重建已有对象外观。声音/粒子按working-profile当前事件注册表挂接，参数为获准设计，不宣称原服实测。

本次只整理材料，没有修改Java玩法、安装依赖或启动Minecraft。全量字段缺口见根目录《缺失素材逐项清单》。
''')
# Concrete behavior fixtures, scoped to the evidence, not blanket assertions about the target.
cases=[
 ('CTRL-01','历史官方基础操作','右键武器','触发射击；左键为装填，潜行用于修窗/救援','data/rules.json','official_rule_working_inheritance'),
 ('PISTOL-01','2018-09补丁后的工作配置','载入终极手枪显示值','clip=14,maxAmmo=448；不得覆盖历史图15/450','data/rules.json','working_target_config'),
 ('WIN-01','2024-06-26窗口距离节点','生成旧地图窗口启用配置','radius=50；距离公式仍须WIN/WAVE取证','data/rules.json','explicit_numeric_anchor'),
 ('TEAM-01','2018-11-16英语菜单fixture','打开27格团队机器','13槽金苹果data0；Full Revive对应完整英文悬停','data/menus.json','historical_visual_fixture'),
 ('TEAM-02','2022-04-25简体画面fixture','悬停11槽','名字仍为Ammo Supply，正文中文，显示1000金钱','data/menus.json','historical_visual_fixture'),
 ('COST-01','Percy2018样本','两次Full Revive','16997→14997→12997；计分板可晚于消息更新','data/economy.json','observed_transaction'),
 ('COST-02','2022教程样本','Ammo Supply一次','9563→8563','data/economy.json','observed_transaction'),
 ('COST-03','2022教程样本','狙击枪强化一次','3074→1574','data/economy.json','observed_transaction'),
 ('COST-04','2024幸运箱样本','开箱一次','2773→1773','data/economy.json','observed_transaction'),
 ('RIP-10','社区调度输入','读取RIP第10回合','不得丢掉960tick额外波；它的怪种仍未知','data/rounds-rip.json','candidate_parser_fixture'),
 ('RIP-20','社区调度输入','读取RIP第20回合','不得丢掉1040tick额外波；它的怪种仍未知','data/rounds-rip.json','candidate_parser_fixture'),
 ('TEXT-01','原英文样本','救起1人','保持原样You revived 1 players!，不擅自纠正文法','data/text-fixtures.json','historical_visual_fixture'),
 ('STATE-01','Gaara2017单局','R14死亡→R15返回','金币1313保持、枪恢复、两个技能图标消失；22→26弹药不推通用公式','data/player.json','historical_case_only'),
 ('STATE-02','2022救援序列','救援期间切枪/开火','该样本进度仍继续；不推出所有受击/走远情况','data/player.json','historical_case_only'),
 ('UI-01','2017结算样本','比较胜利和失败','两者侧栏均可有Game Over!；不能仅此判败','data/player.json','historical_visual_fixture'),
 ('LOCALE-01','混合语言样本','中文菜单加载未翻译名称','保留英文名称，不把自行翻译标成官方简中','data/text-fixtures.json','presentation_constraint')]
save('data/acceptance-fixtures.json',dict(purpose='供未来实现使用的观察样本；不是本次已运行游戏测试',cases=[dict(id=i,scope=sc,input=inp,expected=out,evidence=f,status=st) for i,sc,inp,out,f,st in cases]))
# Compact mob numeric tables and sound candidates.
mob=read('data/mobs.json');ls=['# 怪物候选参数与外观','','下表来自Normal社区属性变化表，原表只列变化字段。空白不是0，也不自动沿用上一行。attack是属性，不是玩家最终承伤。','', '| 怪物 | 回合 | 本次变化字段 |','|---|---|---|']
for m in mob['attribute_changes']:
 for c in m['changes']:ls.append(f'| {m["name_as_source"]} | {c["round_as_stated"]} | `{json.dumps(c["changed_fields_only"],ensure_ascii=False)}` |')
ls+=['','22个外观变体的照片、作者回合标签及装备限制均随包保留在[data/mobs.json](../data/mobs.json)。韩文装备原文未擅自改成官方中文物品名。Hard/RIP原始属性不可由Normal反证；当前工作方案的难度倍率是用户授权设计，见working-profile。']
md('spec/怪物.md','\n'.join(ls))
effect=read('data/effects.json');ls=['# 声音与粒子制作输入','','这是接收声音识别器的候选映射，可用于定位声音事件；没有原始Hypixel包，不能作最终音量/音高配置。识别输入pitch=2.5不等于最终听感pitch。','', '| 武器 | 候选1.8声音ID | 识别器pitch | DE范围 |','|---|---|---|---|']
for e in effect['entries']:
 if e['id']=='weapon-sound-candidates':
  for x in e['value']['entries']:ls.append(f'| {x["weapon"]} | `{x["sound_id"]}` | {x["recognizer_pitch"]} | {x["dead_end_scope"]} |')
ls+=['','Rainbow Rifle和Double Barrel两行仅保留排除依据，不加入Dead End。Rocket/近战、装填/空弹/命中等完整声音仍待补。','', '2018-09官方已确认开局/回合/结束和各补给激活音存在，因此事件接口可以确定；具体声音层、参数与时序在缺口SOUND组。粒子没有足够精确数值，相关字段保持空值。']
md('spec/音效与粒子.md','\n'.join(ls))
# Explain positive value and explicit exclusion for all collected source locations.
allm=json.loads((R/'consolidated/material-catalog.json').read_text())['materials'];known={x['path'] for x in allm}
for p in F.rglob('*'):
 if p.is_file() and p.name!='.DS_Store' and str(p) not in known:
  allm.append(dict(path=str(p),sha256=hashlib.sha256(p.read_bytes()).hexdigest(),package='first_package'))
src={x['original']:x['file'] for x in mf['sources']};byhash={x['sha256']:x['file'] for x in mf['assets']}
selection=[]
for x in allm:
 p=Path(x['path']);key=x['path'];reason='溯源/交叉核对资料；不再作为第二份独立事实复制';use='research_support'
 dest=src.get(key) or byhash.get(x['sha256'])
 if dest:use='bundled';reason='已提取为开发数据或可视/地图资产'
 elif any(w in p.name for w in ['in-progress','route','acquisition','search','candidates','manifest','integrity']):use='trace_only';reason='取证过程、未核实线索或包元数据；不进入开发默认值'
 elif p.suffix in ['.java','.kt','.py']:use='method_only';reason='社区实现/解析方法，不作为Hypixel服务端规范或直接移植代码'
 selection.append(dict(original=key,decision=use,reason=reason,bundled_file=dest))
save('data/material-selection.json',dict(input_file_count=len(selection),input_scope='上轮1013文件目录加第一轮交付包；完全相同字节只保留一个资产',entries=selection))
md('README.md',f'''# Zombies 插件制作材料包

本包提取研究资料中可用于**规格实现、配置设计、物品/UI制作、地图重建和行为验收**的内容。重点是可读取的数据和配套原图；检索失败日志、重复网页、未核实下载线索不进入主表。

沿用主研究档 **Dead End / 2024-06-26公告后 / 原版Java 1.8.9目标客户端**。Normal为主，Hard/RIP分开。项目目前为Spigot1.8.8 API、Java8最小入口；这些JSON是开发输入，尚未接到插件运行时。

## 直接拿来做什么

| 模块 | 已整理的可用内容 | 入口 |
|---|---|---|
| 规则 | {s['rules']}项按键、流程、版本开关、官方说明与工作值；每项带证据性质 | [rules.json](data/rules.json) |
| 武器 | 13组，40条完整/部分历史提示+2024水枪摘要，共{s['weapons']}条；数值已规范化，lore/颜色/附魔/图片保留 | [武器表](spec/武器.md)、[数据](data/weapons.json) |
| 波次 | 三档各30回合；Normal88/Hard88/RIP90波；tick、数量、prefix完整保留 | [30回合表](spec/30回合.md) |
| 地图 | 2个世界候选ZIP、30窗口、8门、3武器店、5护甲店、4箱点、7Perk点、机器位置与NBT、39张装饰头颅纹理 | [地图点位](spec/地图点位.md)、[资产](data/map-assets.json) |
| UI/文本 | 3组菜单样本、52条集中转录、完整书页/按钮/机器/观战等证据 | [UI与经济](spec/UI与经济.md)、[文本](data/text-fixtures.json) |
| 经济 | 历史价格表、七Perk价格、四组实际扣款样本；局内与Arcade币区分 | [economy.json](data/economy.json) |
| 怪物 | 17类Normal属性变化、22种可见装备变体与原图 | [怪物表](spec/怪物.md)、[数据](data/mobs.json) |
| 状态 | 倒地、救援、死亡、跨回合复活、重连修复的来源和可见顺序 | [player.json](data/player.json) |
| 效果 | 武器/非武器声音识别线索与1.8名称映射，原声参数缺口明确 | [声音表](spec/音效与粒子.md) |
| 验收 | {s['visual_cases']}个DE录像观察样本、16条开发验收fixture | [visual-cases.json](data/visual-cases.json)、[acceptance-fixtures.json](data/acceptance-fixtures.json) |

原图、贴图和候选世界已复制到`assets/`并按字节去重，当前{s['copied_assets']}个资产；{s['source_snapshots']}份精选证据快照在`evidence/`。路径映射、原位置及SHA-256见[source-manifest.json](data/source-manifest.json)，不需要回旧目录找对应图片。

## 使用时的三种性质

- **明确规则/节点**：可写入规格，如按键、30回合、2018手枪改值、2024窗口50格。仍保留历史范围；旧值延续至目标档标作工作假设。
- **已见画面/交易**：可直接做对应年代的显示与行为fixture，如Full Revive13槽、golden_apple:0、两次各扣2000；不能据单次交易推全体价格规则。
- **社区/存档候选**：可节约建图和原型配置工作，如门窗和波次。必须留验证标记；不混入“原服已确定参数”。

所有旧值和冲突值都保留来源。`null`不是0；升级箭头不是补丁前后；格式色家族不是精确§码；模组识别常量不是原始服务端配置。**这套包可直接服务开发，但不是一个已经证明100%正确的可运行配置。**

## 还缺什么

已细分为 **{g['total_items']}项 / {g['categories']}组**，覆盖此前43个系统，每项带编号、具体字段、已有资料、所需素材和验收条件：

**[缺失素材逐项清单](缺失素材逐项清单.md)** · [机器可读缺口](data/missing-materials.json)

已有候选待验证、历史部分已取得、来源冲突、完全缺参数分别标记；数量不是复刻完成率。优先补主档身份/地图边界、逐波怪种、实际战斗与AI、完整双语物品、状态参数和原声粒子。无需重新绘制原版僵尸或武器像素图，缺的是原版实体/物品的选择、NBT、行为及呈现参数。

## 接入与维护

[开发接入约定](spec/开发接入.md)给出当前工程适配方式和建议模块边界。`data/module-map.json`把模块连到数据文件和缺口编号。未来实现只消费明确选定的资料层，避免自动把候选当默认值。

`material-selection.json`登记本次从全部历史资料中保留/引用/仅溯源的选择。运行`scripts/build-kit.py`、`build-gaps.py`、`build-guide.py`可从研究原件重建；重建依赖旧来源目录，正常阅读/使用本包数据与图片不依赖旧目录。

运行输入的指纹由配置编译器和构建检查维护；不再保留重复的材料包校验脚本与报告。

本次没有修改玩法源码、安装服务端依赖或使用本机Minecraft；没有生成自拟官方汉化。校验只证明包内数据保留、链接和文件完整，不证明原服行为已验收。
''')
print('selected input catalog',len(selection),'guide ready')

# Keep later replica findings separate from the original 69-snapshot evidence layer.
replica_summary=K/'replica-supplement/summary.json'
if replica_summary.exists():
 rp=json.loads(replica_summary.read_text())
 guide=(K/'README.md').read_text()
 section=f'''## 2026-10-08 复刻项目补充

新增 **{rp['findings']}条源码/配置发现**，对应 **{rp['gaps_with_references']}个已有缺口**；另外{rp['gaps_without_new_references']}项本轮没有新增直接素材。原服证据新增闭合0项。

**[复刻项目精选材料与结论](replica-supplement/README.md)** · **[260项逐项对应](replica-supplement/缺口对应.md)** · [固定源码发现](replica-supplement/发现明细.md)

包括此前Lama06仓库及7个fork核查、ZAP、Nordy、KingRainbow原型和Phloxz作者公开1.8/1.12配置；排除了同名游戏、辅助模组和仅受启发项目。补充层带{rp['selected_source_files']}份精选原件、英文/音效候选与实现参考，不覆盖原服主表。

'''
 guide=guide.replace('## 直接拿来做什么',section+'## 直接拿来做什么',1)
 (K/'README.md').write_text(guide)

if (K/'working-profile/README.md').exists():
 guide=(K/'README.md').read_text()
 addition='''## 最新采用标准与地图交付

按2026-10-08最新指示：**用户明确规则优先；AI/战斗允许复刻参考，配额和声音/粒子允许项目设计；中文可自译，颜色保持要求。** 已交付历史地图的1.8.9离线转换版本、暂定AI方案、三难度90回合/266波项目配额、13武器族30等级状态、17怪种/24装备变体、350条双语、31处浮空字、52声音事件、24粒子预设。地图离线定位8区域/8门/30窗/5箱位；奖池为8种，明确排除初始手枪、小刀和练习枪。当前260项是原服证据清单，开发状态另列。

**[当前制作材料与剩余缺口](working-profile/README.md)** · [1.8.9转换地图](working-profile/DeadEnd-1.8.9-converted.zip) · [开发状态](working-profile/data/development-status.json)

地图结构/保存内容校验通过，尚未启动MC进行加载验收。颜色码相对采用文本已保留；社区文本颜色的原服一致性仍待核对。

'''
 guide=guide.replace('## 2026-10-08 复刻项目补充',addition+'## 2026-10-08 复刻项目补充',1)
 (K/'README.md').write_text(guide)

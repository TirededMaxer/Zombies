from pathlib import Path
import json
K=Path(__file__).resolve().parents[1]; R=K.parent/'research/evidence-2026-10-04'
def save(n,x):(K/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
groups=[];gaps=[]
def group(code,title,systems,existing,evidence,method,items,scope='Dead End主研究档；原版1.8.9；英文与官方简中',priority='P0'):
 rows=[]
 for line in items.strip().splitlines():
  key,desc,*status=line.split('|');id=f'{code}-{len(rows)+1:02d}'
  row=dict(id=id,group=code,field=key,missing=desc,status=status[0] if status else 'not_determined',applies_to=scope,existing_evidence=existing,evidence_files=evidence,needed_material=method,acceptance='在指定地图/难度/版本/状态下给出该字段的明确值、单位或完整分支，并附可追溯原始证据；单张图只验可见内容，统计估计不标绝对概率。',priority=priority)
  rows.append(row);gaps.append(row)
 groups.append(dict(id=code,title=title,audit_systems=systems,existing=existing,evidence_files=evidence,items=[x['id'] for x in rows]))
group('VER','版本与采样身份',['版本','难度'],'主档2024-06-26；三档官方记录已有。',['data/rules.json','evidence/current-conflict-decisions.json'],'能定位补丁的原服完整场次/文件，含客户端、语言、资源设置及队伍信息。','''server_build|同一场次与目标公告部署状态的对应关系|needs_target_validation
client|原版1.8.9身份、GUI比例、分辨率、FOV、粒子/声音设置
resource_pack|用于验收画面与录音是否原版资源，哪些为模组覆盖
fourth_difficulty|用户提到的第四档完整名称、入口和是否属于本目标版本|unresolved_scope
party_size|1/2/3/4人及中途离开是否改变波次、伤害、金币或刷怪
historical_inheritance|19项工作值中旧公告沿用到主档的逐字段复核|needs_target_validation
locale_deployment|同一服务端版本对应的英文与官方简中资源版本''')
group('MAP','地图实体与方块',['世界'],'两个世界ZIP可解析；建筑占位对比、39张装饰头颅已具备。',['data/map-assets.json','data/map-layout.json'],'可定位版本的原服地图/区域走查或逐块对照记录。','''blocks|目标版每块ID/data及楼梯、半砖、门、栏杆等朝向/连接状态|candidate_requires_validation
collision|可通行与不可通行面、屏障、隐形阻挡和地图外边界
lighting|光源、天空光、时间、天气、天空/视距效果
hidden_routes|隐藏房间入口、窗外通道、捷径的精确方块状态
map_patch_diff|2017/2018漏洞修复涉及的具体方块坐标差分
conversion|候选1.12.1/1.20.4到1.8.8世界格式、实体NBT的无损转换结果|candidate_requires_validation
legacy_y8|历史ZIP在Y=8的异常扩展ID原本是什么及是否影响目标地图|conflict
signs|54/69块牌中差异、新增商店牌的原服归属和精确样式|candidate_requires_validation
reset|每局门/窗/机器/装饰/掉落如何恢复到初始地图状态''')
group('AREA','区域、门和出生点',['房间与门','出生与重生'],'8扇门连接/价格候选；30窗口坐标；2024同区开区购买有官方说明。',['data/map-layout.json','data/rules.json'],'带坐标的区域边界走查、各门完整开门过程、各类出生/复活位置记录。','''region_volumes|八区域完整三维边界和重叠/空隙优先级
region_labels|内部区域标识与所有可见英/简中名称对应
spawn_initial|候场→开局每名玩家出生坐标、yaw/pitch和分配规则
spawn_round|完全死亡→下一回合重生坐标、朝向及多人分配
spawn_rescue|就地救援后的精确位置偏移和朝向
spawn_team|队伍机器传送到操作者的位置偏移、朝向与操作者移动时取值
spawn_fallback|目标位置阻塞、越界或操作者断线时的安全落点
closed_door|每扇门关闭方块集合、材质与碰撞|candidate_requires_validation
open_door|每扇门开启后方块集合及更新顺序
unlock|门的共享解锁、两侧价格/提示、重复/同时付款处理|candidate_requires_validation''')
group('WIN','窗口破坏、修复与翻越',['窗口'],'30社区定点坐标已解码，25点对应历史红地毯；范围50格有官方节点。',['data/map-layout.json'],'逐窗坐标与破坏/修理连续录像；带事件时间和每次金币变化。','''coordinates|30个点中每个是否真正出生点；5个未对应地毯点的原服位置|candidate_requires_validation
boards|每窗板条方块、朝向、初始条数、破坏次序
attack_time|每块板的破坏耗时、怪种差异和首次等待
multi_breakers|多个怪同时破窗的计时合并与竞争
vault|怪物翻窗起点/终点、轨迹、时长、碰撞与无敌状态
repair_radius|玩家修理半径、距离度量、视线、朝向与高度判定
repair_rate|首块及后续修复间隔、松开潜行后的进度保留
repair_blocking|附近敌人是否阻断，检测范围与状态
repair_credit|多人同时修窗奖励归属、每块收益和每回合/全局上限
window_reset|回合或补给修复与怪物正在拆窗时的先后关系''')
group('DISPLAY','机器模型、浮空字和悬浮图标',['机器模型','浮空字'],'候选盔甲架NBT、装饰贴图、机器/武器/门等历史文字已有。',['data/map-assets.json','data/text-fixtures.json'],'各交互物的实体/物品参数及带坐标多视角画面；分玩家状态采样。','''machine_identity|每组装饰盔甲架对应哪台机器/商店，不能把装饰头当怪物皮肤|candidate_requires_validation
entity_pose|每个实体坐标/旋转/Pose、Small/Invisible/Marker/重力等标记|candidate_requires_validation
equipment|模型各装备槽的物品ID/data/NBT/染色与头颅Properties|candidate_requires_validation
click_box|点击实体类型、交互包目标、点击盒和可交互距离
hologram_text|每个状态每行原文、顺序和占位符|historical_partial
hologram_format|每行精确§颜色/粗体/斜体/重置和空格
hologram_position|每行世界坐标、行距、锚点高度与移动关联
visibility|显示距离、遮挡、观察方向及逐玩家可见性
update_order|先扣款/换图标/改文字的时间顺序和客户端刷新
floating_item|悬浮武器等图标ID/data、附魔光效、数量、朝向、旋转/浮动周期''',priority='P1')
group('MENU','全部容器菜单',['箱子界面','Ultimate','Team Machine','机器状态'],'团队机器27格、11/13/15/22槽；英语Full Revive与简体Ammo Supply；Party Options部分图已知。',['data/menus.json','data/ui-evidence.json'],'每一菜单每个物品在各状态的展开悬停；需要原始NBT/容器事件以确定精确元数据。','''party_all_slots|Party Options全部36格物品、空格、名称/lore和选中状态|historical_partial
party_permissions|队长/非队长、人数不足、进行中、解散队伍的界面和点击结果
team_ammo|Ammo Supply同目标版英文/官方简中完整lore、物品NBT|historical_partial
team_revive|Full Revive同目标版英文/官方简中完整lore、物品NBT|historical_partial
team_wrath|Dead End故事模式Dragon’s Wrath完整悬停、ID/data与价格；现有完整图为Endless且地图未确认|scope_unverified
close_item|团队与队伍菜单Close/返回物品的完整双语悬停、NBT|historical_partial
ultimate_interaction|Ultimate究竟直接作用手持物还是开菜单；如有菜单需完整布局
upgrade_errors|空手、近战、不支持物品、无钱、满级、正在装填时的强化反馈
machine_states|无电、未开区域、余额不足、技能满、武器满级、冷却、倒地/死亡状态的显示和点击结果
container_clicks|左右键、Shift点击、数字键、双击、拖动、丢弃、关闭/距离过远时的处理''',priority='P1')
group('INV','玩家物品栏与教学书',['玩家背包','武器显示'],'早期候场书0床8，2022战斗热栏及物品外观，部分完整书页/悬停已有。',['data/ui-evidence.json','data/weapons.json','data/visual-cases.json'],'原版1.8.9各状态完整背包、热栏、护甲栏与逐物品悬停，书按钮交互过程。','''all_slots|候场/战斗/倒地/死亡/结算每个状态0–35格和护甲栏内容|historical_partial
slot_policy|武器/刀/第三枪/技能/返回物固定槽及更换顺序
placeholder|Gun #3等占位物在购买/移除Extra Weapon/死亡后的ID、data、名称/lore
item_nbt|每个物品数量、显示名、lore、附魔、HideFlags、Unbreakable、耐久数据
item_restrictions|换槽、拖放、丢弃、拾取、Q/数字键等操作的限制
ammo_display|EXP条比例/经验等级数字/耐久条与弹匣、备弹、装填进度的映射
book_pages|目标版两页完整英/简中内容、组件/换行和coins→gold后的确切大小写|historical_partial
book_hide|HIDE完整悬停、点击后效果、隐藏状态何时恢复
book_navigation|CONTROLS/GO BACK/Done/翻页按钮的目标版样式、点击事件|historical_partial
leave_bed|返回大厅床的完整双语名称/lore、延迟、取消方式及跨重生行为''',priority='P1')
group('GUN','所有武器共用机制',['武器射击','弹道','命中'],'13武器组的40条历史悬停+2024水枪摘要；部分官方规则与识别器常量。',['data/weapons.json','data/rules.json','data/effects.json'],'每枪每等级固定目标/距离/护甲的受控事件记录，附原始射击/装填时间及命中结果。','''target_stats|每枪各等级伤害/总弹药/弹夹/射速/装填在目标版的同版确认|needs_target_validation
input_repeat|单击、按住、连点射击的触发规律和客户端重复输入处理
shot_clock|射击冷却tick精度、首次射击、换枪后共享或独立冷却
reload_cancel|手动/空弹装填，切枪、倒地、升级、补弹后的继续/取消规则
ammo_semantics|Ammo是否包含Clip；部分弹夹装填是否消耗/回收剩弹
origin|射线或投射物从眼/枪口/身体哪个坐标发出
spread|每发弹丸数、散射角、随机分布、后坐力与是否共用随机数
range|最大射程、步进/碰撞算法和边界处命中
penetration|穿透目标上限、排序、墙体/玻璃/屏障规则及伤害衰减
head_hitbox|各实体头部判定盒、头盔/骑乘的影响
armor_order|爆头绕过护甲之外，护甲/药水/附魔/特殊抗性/取整的准确结算顺序
iframes|同tick多弹、无敌帧、多人同时命中的伤害接收
knockback|水平/垂直击退、各怪抗性、Boss是否免疫
critical_gold|爆头/穿透/多弹显示与实际金币结算是否按弹丸或目标
friendly_collision|队友、倒地身体、浮空字、商店实体是否挡枪及处理优先级''')
group('SPECW','逐把武器的专属缺口',['武器射击','命中'],'基础/升级显示表已有，专属效果只得到文字或候选值。',['data/weapons.json','evidence/current-conflict-decisions.json'],'针对对应武器单变量录像/事件记录；数值冲突还需明确更新或同版独立测量。','''pistol|Pistol双发是否耗2发、两颗时序/散射/单颗伤害与弹药不足一对时行为
shotgun|Shotgun弹丸数量、散射分布、逐弹伤害/金币和同目标多弹结算
rifle|Rifle4/5→6/6→8HP、256/288/280/315/320弹药及400/500价格的准确版本/显示语义|conflict
sniper|Sniper20/30等旧伤害、900/700/候选750价格的切换；穿透和爆头规则|conflict
rocket|Rocket20、13→18、10HP来源冲突；爆炸半径、衰减、直击叠加、飞行速度|conflict
flamethrower|Flamethrower锥体/射程、点燃时长和DoT tick、刷新/叠加、火怪抗性
soaker|Soaker0.2/0.25s显示与实际射速，3blockX/4blockX/3x语义，哪些怪算火怪|conflict
zapper|Zombie Zapper链半径、目标上限、重复命中、主次目标伤害与对Boss规则
elder|Elder Gun贯穿人数、眩晕时长/刷新/免疫、光束粗细和命中顺序
blowdart|Blow Dart毒伤/减速等级、持续、tick、叠加/免疫和升级后变化
gold_digger|Gold Digger五级各次价格、补弹价/补量、极小射速差是否仅显示舍入
knife|Knife基础实际伤害/冷却/范围，Smite II升级对各怪类的结算
puncher|The Puncher半径、目标选择、实际伤害/击退向量，5→3s冷却的开始点''')
group('ECON','金币收入与扣款',['金币收入','金币支出'],'可用四组扣款样本及历史价格；命中识别常量是候选；Arcade币已独立。',['data/economy.json','data/rules.json'],'分离命中/爆头/击杀/修窗等事件的前后金币记录；同武器多目标与双倍状态对照。','''body_reward|每种武器/每等级身体命中Gold、每弹/每目标结算|candidate_requires_validation
head_reward|每种武器/每等级爆头Gold及与身体奖励叠加关系|candidate_requires_validation
kill_reward|击杀、助攻、最后一击、DoT击杀、Boss和子怪分别是否另给钱
repair_reward|每板修窗收益、多人归属、回合上限与重置
round_reward|回合结束/复活/胜利的局内Gold，不能与Arcade奖励混用
double_gold|双倍适用事件、倍率、取整顺序和开始/结束同tick处理
rounding|所有小数伤害收益的floor/round/ceil、累计小数和负数保护
shared_reward|团队共享触发条件、死亡/离线玩家是否分到收益
shop_prices|各门/枪/护甲/Perk/补弹/强化在主档的完整价格表|needs_target_validation
atomic_purchase|同tick多人点击、重复包、余额不足、满弹/满级是否扣款或退回
team_scaling|团队机器连续使用涨价/冷却、按人/按局计价与重置''')
group('PERK','七种技能与护甲',['护甲墙','玩家状态','机器状态'],'七Perk历史价格/部分机器图，护甲墙局部图；2025替换修复另分版本。',['data/economy.json','data/ui-evidence.json','data/map-layout.json'],'每种Perk前后玩家属性、射击/救援时间和死亡/替换过程；护甲各部位购买对照。','''extra_health|Extra Health增加生命量、购买时是否补血、死亡/替换后的当前血量处理
speed|Speed精确移速修饰、跑步/潜行/倒地恢复时叠加
quick_fire|Quick Fire影响射击还是装填、各枪系数、tick取整与换枪边界
flame_bullets|Flame Bullets触发概率、点燃/伤害、持续/叠加及免疫
frozen_bullets|Frozen Bullets触发概率、减速等级/时长、Boss免疫和刷新
extra_weapon|Extra Weapon第三槽选取、满枪替换、移除时留下哪两把及弹药保留
fast_revive|Fast Revive加速归属于救援者还是倒地者、时长及重复倒地抑制
perk_replace|七技能持有上限、满槽替换选择UI、是否退款和状态清理
armor_slots|每处购买对应哪几个护甲槽、ID/data/NBT和各部位减伤
armor_downgrade|高低阶混搭、同级/更低护甲购买限制、换件价格和失败提示''')
group('CHEST','幸运箱随机与领取',['Lucky Chest'],'2024购买1000与领取/抽取浮空字，Blow Dart确曾出现DE。',['data/ui-evidence.json','data/visual-cases.json'],'多局抽箱完整事件；精确概率需可验证权重数据或官方规则，有限样本只能估计。','''loot_pool|目标版完整武器池及各模式/难度可选项目
weights|每物品精确权重、保底/动态权重、玩家已有物品的过滤
initial_location|四候选点中初始箱位置和随机选择规律
roll_sequence|抽取时长、展示项目序列、更新间隔、音效时序
purchase_owner|谁可开箱、并发锁、离开/倒地/死亡/断线后的抽取归属
claim_timer|领取期限起点、显示舍入、过期处理；识别器10s需同版确认|candidate_requires_validation
claim_replace|领取与枪槽选择、重复武器、Extra Weapon、当前手持物之间的规则
moving_trigger|迁移阈值、概率、触发对象、是否退款、重新出现延迟
moving_destination|目的地点抽样、未开区域、当前点排除和多人视角
chest_states|空闲/抽取/可领取/超时/迁移/无钱/他人占用全部英简中文字和图标''')
group('MOB','怪物每类每回合参数',['怪物配置'],'17类Normal社区属性变化、22种外观图；均非同版完整配置。',['data/mobs.json'],'各类在各难度/回合/波次的实体属性和装备记录，辅以受控伤害。','''base_entity|17类怪及子怪/Boss的原版实体类型、年龄/size、变种与骑乘关系|historical_partial
health|各难度各回合HP、最大HP、护甲/抗性与装备减伤|candidate_requires_validation
attack|attack attribute/药水/武器作用后的玩家实际承伤，按玩家护甲分别记录|candidate_requires_validation
speed|基础移速attribute、药水等级、各回合变化及实际每秒速度|candidate_requires_validation
equipment_slots|头/胸/腿/脚/手持每槽ID/data/附魔/染色/NBT|historical_partial
head_texture|怪物头盔/头颅贴图和Properties；已有39张仅为地图装饰候选
name_visibility|怪物名称、可见距离、是否常显、伤害/死亡时是否变化
immunities|火/毒/冻/晕/击退/坠落/爆炸各类免疫与难度差异
ambient_effects|每类自身粒子、受击/攻击动画、火焰外观与音效''',scope='Zombie、Pig Zombie、Zombie Wolf、Lil Bombie、Empowered Zombie、Fire Zombie、Magma Zombie、Magma Cube、Blaze、Skelefish、Silverfish、Guardian Zombie、Enderman Zombie、Endermite、Bombie、Inferno、The Broodmother；Normal/Hard/RIP分别')
group('WAVE','30回合生成调度',['刷怪调度'],'Normal88/Hard88/RIP90波时间和数量候选完整；范围50格。',['data/rounds-normal.json','data/rounds-hard.json','data/rounds-rip.json','data/map-layout.json'],'三个难度逐波可定位全流程记录；补怪种计数、出生点及随机决策证据。','''quotas|Normal/Hard/RIP各30回合每波每种怪数量，含装备变体
clock_origin|tick从回合标题、回合开始事件还是第一只怪算起|candidate_requires_validation
intra_wave|同波各只生成间隔、顺序、同时生成和随机打散规则
rip_special|RIP第10/20回合额外48/52秒波的具体怪种与计数|candidate_requires_validation
boss_count|Boss及召唤/死亡分裂是否含在mobCount/计分板剩余怪数中
window_distance|50格采用水平/三维/加权距离、Y轴、<或<=及坐标锚点
eligible_players|活着/倒地/死亡/离线/观战/区域外玩家对启用窗口的影响
sampling|先选人还是先选窗、距离权重、多人权重、区域锁定
spawn_failure|无有效窗、窗外堵塞、实体上限、区块未载入的重试/补偿
round_end|最后一怪死亡与未生成波/子怪/投射物的完成判定顺序''')
group('AI','移动与攻击AI',['移动 AI','近战','远程'],'仅外观/行为描述与社区属性，未有完整原服算法。',['data/mobs.json','data/rules.json'],'固定位置/路线/视线/多人距离的受控录像或事件轨迹；逐怪类分开。','''target_select|初始索敌距离、最近/随机/仇恨选择与平局规则
retarget|重选频率、目标死亡/倒地/越区/断线后的切换
line_of_sight|墙体、门、玻璃、上下楼和窗内外的视线规则
pathfinding|可走节点、门/楼梯/半砖/跳跃、路径重算频率
stuck_recovery|卡住检测、重新寻路/传送/跳过/清怪策略
melee_range|各实体实际近战距离/高度/角度和碰撞判定
melee_cooldown|攻击间隔、首次攻击延迟、动画与伤害时刻
melee_knockback|对玩家水平/垂直击退及连续攻击无敌帧
ranged_projectile|箭/火球等数量、速度、散布、重力、碰撞和爆炸
ranged_schedule|远程蓄力、冷却、移动中能否发射、发射前怪死亡的处理''')
group('BOSS','三只Boss专属规则',['Boss'],'Bombie/Inferno/The Broodmother历史图和社区HP候选已有。',['data/mobs.json'],'每只Boss完整技能循环与定距受击记录，含不同难度。','''bombie_explosion|Bombie爆炸触发距离/蓄力/冷却/范围/伤害/击退/可否打断
inferno_fire|Inferno召唤种类数量、火球/火焰范围/伤害/周期与清理
broodmother_children|The Broodmother召唤与死亡产物种类、数量、时机、装备/年龄
boss_immunity|三Boss对头部、爆炸、毒、火、眩晕、减速、击退的免疫规则
boss_bar|头顶红色字符血条的完整字符、段数、括号、颜色、血量映射与更新
boss_spawn|生成点、朝向、出场消息/标题/粒子/音效和首次行动
boss_victory|第30回合Boss与随从/子怪/投射物未清完时何时判胜''')
group('CHILD','子怪与死亡分裂',['死亡分裂'],'三种子怪候选HP及历史文字已有，部分说法冲突。',['data/mobs.json','evidence/current-child-mob-lifecycle-audit.json'],'连续观察母体死亡/攻击/计时触发和子怪全生命周期，分别在窗内外测试。','''magma_split|岩浆僵尸分裂数量、子怪size/位置、窗内死亡是否不分裂|conflict
silverfish_trigger|Skelefish每5秒生成或箭命中生成、两者是否并存|conflict
endermite_trigger|Enderman Zombie生成末影螨条件、数量和冷却
child_lifetime|子怪是否30秒消失、起算点和失去目标时变化|candidate_requires_validation
child_damage|岩浆怪/蠹虫/末影螨实际伤害及0伤害/低伤害冲突|conflict
child_accounting|子怪是否计剩余数、击杀数、金币、补给与回合结束
child_cleanup|母体死亡、玩家倒地、回合结束或团灭后子怪去留''')
group('PLAYER','玩家基础生存参数',['玩家状态'],'部分HUD/药水画面与Perk描述，精确参数尚缺。',['data/player.json','data/visual-cases.json'],'固定受击后逐tick生命/饥饿/药水/速度记录，含购买技能前后。','''base_health|基础最大生命与各来源额外生命、吸收心的先后顺序
regeneration|脱战回血等待、每次回血量、频率及被击中重置
hunger|饥饿/饱和度是否固定、冲刺限制与自然回血条件
walk_speed|步行/疾跑/潜行基准速度、枪械持有是否影响
fall_fire|坠落、着火、岩浆/水、窒息等伤害启用范围
invulnerability|出生/重生/救起后无敌时间、动画与是否可攻击
potion_cleanup|换回合、倒地、死亡、下局的药水/火焰/吸收清理
self_damage|火箭/爆炸/范围技能是否伤自己或队友''')
group('DOWN','倒地呈现与计时',['倒地'],'25s历史聊天、空热栏、dismount文字、REVIVE和红屏引入节点已知。',['data/player.json','data/visual-cases.json'],'倒地瞬间至救起或死亡的未剪辑第一/第三人称记录和状态数据。','''transition|伤害到0与倒地事件触发顺序、致死余量处理
down_duration|25s在目标版/各难度是否一致，计时起点与舍入|needs_target_validation
body_entity|倒地身体实体/坐骑/姿态、皮肤/昵称、真实玩家位置和碰撞
movement|倒地能否移动/转向/跳跃/潜行及允许距离
inventory_lock|倒地装备/热栏隐藏方式、是否可射击/近战/使用已开菜单
red_screen|红屏强度、边界/插值、视角与客户端渲染方法
marker|REVIVE浮空字逐行格式、位置、剩余时间显示
bleedout|倒地到期、继续受击、全员倒地/断线时的死亡与失败顺序''')
group('REV','救援与团队复活',['救援','Team Machine'],'2022救援进度序列，切枪开火时仍继续；Fast Revive频繁倒地抑制获官方确认。',['data/player.json','data/menus.json','data/rules.json'],'两人/多人定距潜行救援，记录输入、距离、倒地钟、救援条与恢复属性。','''radius|开始/继续救援距离、距离度量和Y轴限制
line_of_sight|是否需视线/朝向，隔墙、门、楼板可否救援
normal_duration|普通救援完整耗时，非倒计时截图的剩余值
fast_duration|Fast Revive生效的完整耗时与tick精度
suppression_count|频繁倒地抑制阈值、计数归属与触发顺序
suppression_window|抑制时间窗口、滑动/固定计算、重置与冷却
multi_rescuers|多人救同一人是否加速，计分和完成消息归属
interruption|松潜行、走远、换目标、受击、救援者倒地/掉线后的进度
bleedout_extension|开始/取消/重启救援是否延长或重置倒地钟|candidate_requires_validation
restore|救起生命/吸收/护甲/弹药/技能/移速和无敌时间
full_revive_targets|Full Revive对活着/倒地/完全死亡/离线队友的目标集与无目标扣款
machine_wrath|Dragon’s Wrath在DE故事的伤害、范围、延迟、目标/墙体及Boss影响|scope_unverified''')
group('DEATH','完全死亡、观战与重连',['死亡与观战','掉线重连'],'2017同局金币保留/枪恢复/技能丢失，2019尸体保留及后续护甲修复已有。',['data/player.json','data/rules.json'],'按活着/倒地/死亡/结算分别退出重连，并完成下一回合/机器复活前后对照。','''retention_gold|完全死亡、机器复活、回合复活、重连分别保留多少金币|historical_partial
retention_weapons|枪、升级层、第三枪、刀/击退棒在各路径的保留和槽位|historical_partial
retention_ammo|装填中死亡22→26的原因；各枪弹匣/备弹/装填进度如何保留|conflict
retention_perks|各技能在倒地救起、完全死亡、重连和机器复活中的保留|historical_partial
retention_armor|不同退出状态/跨回合/旁观重连的护甲保留，与补丁条件对应|needs_target_validation
spectator_hotbar|观战0/4/7/8等物品、槽7有纸/无纸差异、双语悬停和功能|conflict
spectator_menu|传送菜单所有格位、队友名字/头像/状态/点击效果与旁观设置
spectator_motion|旁观飞行速度、穿墙、边界、跟随目标与退出跟随
rejoin_limit|重连期限、入口、队伍关系、场次结束/满人后的处理
rejoin_position|活着/倒地/死亡退出后回来位置、朝向、状态及倒地钟是否继续
corpse_cleanup|尸体何时删除、离线皮肤/昵称显示及多次死亡是否累积
last_player|最后活人离开、无人在线、团灭同时断线时的继续/失败/清理''')
group('POWER','全局补给',['补给'],'Double Gold30s历史聊天和顶部条；社区周期/声音识别只是候选。',['evidence/previous-nmz-powerup-patterns.json','data/effects.json','data/visual-cases.json'],'逐回合补给生成到消失的完整记录；击杀触发、状态切换与叠加对照。','''roster|Dead End目标版补给种类；不把AA的Carpenter/Shopping Spree等自动加入
round_pattern|各30回合出现周期与可用效果列表|candidate_requires_validation
trigger|按击杀数/随机概率/固定波次掉落，Boss/子怪是否触发
spawn_position|落点、离地高度、与浮空字/墙/楼板碰撞
item_model|每种物品ID/data、旋转/浮动、粒子和名称
pickup|拾取半径、玩家状态、队伍广播范围、同tick多人触碰
expiry|存活时间、闪烁起点/节奏、消失效果
stacking|同种刷新/叠加、异种并存和同tick结束/开始
max_ammo|是否补满弹匣、备弹、正在装填枪和死亡/离线玩家
insta_kill|对Boss/子怪/护甲/DoT/多弹的秒杀与金币/击杀计数
double_gold_duration|30s是否目标版固定；计时起点/剩余条舍入和结束提示|needs_target_validation''')
group('TEXT','聊天、标题与计分板',['聊天','标题与 Action Bar','计分板'],'52条整理文本、17正则/27格式候选及大量画面；精确字节与全量双语仍缺。',['data/text-fixtures.json','data/visual-cases.json'],'每个事件/接收者的原始文本组件或完整同版截图；标题还需时间序列。','''chat_catalog|进入/离开/重连、购买/失败、修窗、强化、技能、箱子、补给、倒地/救援/死亡的全量消息|historical_partial
chat_format|每条完整§/组件格式、标点、空格、粗体、颜色、点击/悬停
placeholders|自己/队友、昵称/等级、怪名、房间、单复数和数字的替换规则
recipients|仅自己、队友、全场、旁观者分别收到哪些提示与顺序
chat_cooldown|重复操作是否限频，多久再提示，失败提示的优先级
titles|开局/每回合/Boss/补给/胜败标题副标题全部英简中内容
fade_timing|每种标题淡入/停留/淡出和相互覆盖、Action Bar优先级
scoreboard_rows|标题、服务器/日期、时间/怪数/回合/区域、空行和分数列精确顺序
player_rows|队员排序、名字等级色、生命/金币/离线/倒地状态与长度截断
score_update|计分板刷新周期、扣款与怪数变动到显示的延迟及格式''',priority='P1')
group('SOUND','所有事件的声音',['音效'],'12武器识别行（2个其他地图排除）及6非武器线索；没有完整原声参数表。',['data/effects.json'],'干净1.8.9原声事件或可公开验证声音包记录，单独触发并记录服务端输入参数。','''shoot_ids|13武器组每等级射击/近战声音ID；Rocket/Knife/Puncher尤其缺|candidate_requires_validation
weapon_events|装填开始/完成、空弹、命中/爆头、升级、补弹的声音序列
round_events|开局、回合预告/开始/结束、Boss、胜利、失败的声音序列|candidate_requires_validation
shop_events|门/护甲/Perk/电源/团队机器/Ultimate成功、失败、无钱、冷却音
chest_events|抽取循环、出奖、领取、过期、迁移的音效和间隔
player_events|受击、倒地、救援进度、成功、死亡、重生与重连音
world_events|破窗、修窗、翻窗、各怪攻击/分裂/死亡音
parameters|以上每个事件每个音层的1.8.9 ID、pitch、volume、位置、延迟、次数
listeners|本人/队友/旁观者听众范围、衰减和并发叠加
resource_pitch|识别器2.5等输入音高与资源随机音高/客户端clamp的关系，不能直接当听感|candidate_requires_validation''',priority='P1')
group('PART','所有事件的粒子',['粒子'],'Soaker粒子变更和少量画面，未有数值参数。',['data/effects.json','data/visual-cases.json'],'固定相机/距离原版材质录像与粒子事件参数记录，逐武器/怪物/事件分离。','''weapon_particles|每枪每等级子弹/火焰/水流/电链/光束的类型和颜色
particle_geometry|每种粒子的数量、起终点、偏移、方向、速度、RGB/data
particle_timing|发射间隔、存活、命中/穿透/墙体后清理和可见距离
mob_particles|怪物自身、蓄力、攻击、受击、死亡/分裂粒子
interaction_particles|机器/门/箱子/补给/修窗/救援的粒子
cosmetics_filter|剥离玩家移动轨迹/胜利舞及资源包粒子，确认原服默认效果''',priority='P1')
group('FLOW','候场、练习、结束与周边',['等待与练习','结束'],'候场人数/倒计时/取消提示、胜败七项结算及历史热栏已有。',['data/visual-cases.json','data/player.json','data/rules.json'],'从加入到离场/下一局的完整录像，覆盖人数变化、队伍权限和边界结束。','''pregame_counts|最少/最大人数、自动开始条件、加入离开人数变化的提示
countdown|满人/少人倒计时时长、取消/重启/加速和提示时点
practice_gun|练习枪完整ID/NBT/lore、弹药/伤害/装填与结束清理
practice_dummy|假人实体、位置、碰撞、命中判定、目标反馈与限频
win_loss|最终怪、Boss/子怪、全员倒地、超时、退出同tick的胜败优先级
result_ui|胜/败完整双语标题、七项统计、按钮/热栏、点击结果|historical_partial
stats_semantics|击杀/死亡/倒地/救援/修窗/存活回合/用时各项计数起止
leaderboards|排行榜完整布局、类别切换、无记录/平局、周期/时区和持久化
next_game|结算等待、再开一局、回大厅、同服复用时属性/实体清理
network_rewards|Arcade币/经验/成就奖励的完整文案与数值；哪些全网功能需本插件仿真''',priority='P1')
group('LANG','官方简中与语言行为',['双语系统'],'26识别键与简体画面样本；Crowdin按用户指示跳过。',['data/text-fixtures.json','data/ui-evidence.json'],'可访问的官方历史文本导出或同版双语对照；保持原有英文回退。','''complete_zh_cn|所有物品/lore/机器/菜单/聊天/标题/书页的完整官方简中|historical_partial
english_fallback|哪些未翻译词应保留英文，缺键回退规则
language_switch|语言选择入口、切换何时生效及已打开菜单/已生成浮空字更新
mixed_viewers|同局不同语言玩家看到的公共浮空字/怪名/队友事件是否独立
font_wrapping|原版1.8.9中文字体/GUI缩放下的逐行换行与溢出
number_format|金币千分位、小数位、倒计时舍入、空格/全半角与单复数规则''',priority='P1')
# Removed optional content and the unsupported fourth-difficulty attribution.
gaps=[g for g in gaps if g['id']!='VER-04']
for g in groups:g['items']=[i for i in g['items'] if i!='VER-04']
# Preserve stable IDs for remaining scope.
audit=json.loads((R/'data/completion-audit.json').read_text());covered={s for g in groups for s in g['audit_systems']};expected={x['system'] for x in audit['field_checklist']} - {'彩蛋'}
assert expected<=covered,expected-covered
# Attach inspected replica references without changing any original evidence status.
replica_path=K/'replica-supplement/gap-crosswalk.json'
replica_rows={x['gap_id']:x for x in json.loads(replica_path.read_text())['items']} if replica_path.exists() else {}
for item in gaps:
 row=replica_rows.get(item['id'])
 if row:
  item['replica_reference_ids']=row['replica_reference_ids']
  item['replica_material_status']=row['new_material_status']
  item['replica_crosswalk']='replica-supplement/gap-crosswalk.json'
working_path=K/'working-profile/data/development-status.json'
if working_path.exists():
 working_rows={x['gap_id']:x for x in json.loads(working_path.read_text())['items']}
 for item in gaps:
  item['development_status']=working_rows[item['id']]['development_status']
  item['development_adoption']=working_rows[item['id']]['adoption']
  if working_rows[item['id']].get('remaining'):item['development_remaining']=working_rows[item['id']]['remaining']
save('data/missing-materials.json',dict(target='DE-2024-06-26-research',total_items=len(gaps),categories=len(groups),covered_audit_systems=len(expected),status_definitions={'not_determined':'缺明确参数/分支证据','needs_target_validation':'历史或其他时点已有证据，缺主档验证','candidate_requires_validation':'已有候选数据，缺原服确认','historical_partial':'有局部已观察资料，缺剩余状态/字段','conflict':'有不能合并的相互冲突值或解释','unresolved_scope':'尚未确认属于目标范围','scope_unverified':'资料存在，但地图/模式范围不符或未确认'},priority_meaning='P0核心规则/定位；P1显示/完整流程。当前范围260项，按用户指示移除可选内容及第四难度误归因。',groups=groups,items=gaps))
lines=['# 还缺什么素材：逐字段清单','',f'共 **{len(gaps)} 项**，分 **{len(groups)} 组**，覆盖当前 **42 个系统**。这是取证任务数，不是文件数或完成率。每项有稳定编号；已有候选不等于从零寻找。','', '“有资料但缺主档确认”与“完全缺参数”分别标记。缺口面向100%一致；当前已有数据依然可用于原型、物品显示和事件测试。','']
labels={'not_determined':'缺参数/分支','needs_target_validation':'待主档复核','candidate_requires_validation':'已有候选待验','historical_partial':'已有部分','conflict':'存在冲突','unresolved_scope':'范围未明','scope_unverified':'地图/模式未证实'}
for g in groups:
 lines +=[f'## {g["id"]} · {g["title"]}','','已具备：'+g['existing'],'','| 编号 | 具体缺少什么 | 状态 |','|---|---|---|']
 for x in gaps:
  if x['group']==g['id']:lines.append(f'| {x["id"]} | {x["missing"]} | {labels[x["status"]]} |')
 lines+=['','所需取证：'+next(x['needed_material'] for x in gaps if x['group']==g['id']),'']
lines+=['## 收集记录必须附带的信息','','来源URL/文件哈希、画面或事件定位、地图/难度、服务端时间边界、客户端版本、语言、资源包/模组、参与人数、前置状态、输入、输出。未知项留空，不以看起来合理的默认值关闭缺口。','', '完整机器可读条目含适用范围、现有证据、所需素材、验收条件和优先级，见[data/missing-materials.json](data/missing-materials.json)。未经用户同意，不使用本机MC取证。']
if replica_rows:
 lines+=['','## 2026-10-08 复刻项目补充','','已按当前260个编号逐项挂接社区实现/配置参考；未改变原服证据状态。查[本轮缺口对应](replica-supplement/缺口对应.md)和[精选材料入口](replica-supplement/README.md)。JSON每行的replica_reference_ids可直接追到固定提交源码。']
if working_path.exists():
 lines[2]+=' 按2026-10-08最新用户指示，救援按用户规则，配额/效果允许项目设计，AI允许复刻暂定、中文允许自译；本表是原服证据差距，不是全部阻塞开发。见[当前开发方案](working-profile/README.md)。'
(K/'缺失素材逐项清单.md').write_text('\n'.join(lines)+'\n')
print('groups',len(groups),'missing fields',len(gaps),'prior systems covered',len(expected))

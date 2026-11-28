# Prison 世界模板

`worlds/Prison-1.8.9/` 来自 Hypixel Map Archive 的 Zombies Maps/Prison.zip。`template-manifest.json` 固定当前 5 个文件哈希，templateId 为 `prison_v1`。原包保留在研究目录，游戏模板只去除作者辅助对象并设置安全世界选项，没有重建建筑。

来源与审计见 `../../research/prison/地图下载检索.md`、`../../research/prison/extracted/downloaded-map-audit.json`。原包保存在 `../../research/prison/assets/Prison.zip`。`tools/prison/inspect-downloaded-map.py` 仅将原样世界解至 `build/prison/downloaded-world/Prison`；`tools/prison/prepare-gameplay-map.py` 生成本目录的游戏模板。

已删除 2,236 个作者辅助方块、26 个样品盔甲架和 30 个相应方块实体。其余 343,059 个方块及元数据、96 个模型盔甲架的完整 NBT、960 个方块实体的完整 NBT 均与原包一致。底部真实地基保留。世界出生备用点设为原生安全的 Cell Block `(76,71,0)`，四个玩家席位仍需独立测定，未声称该备用点是原服席位。

原生 1.8.8 隔离加载通过；清理前后全部游戏地面及大体型净空结果一致，只少了作者样品龙蛋上的 1 个站立面。报告为 `../../research/prison/extracted/native-prepared-map-verification.json`。地图几何和模型加载已验证；22 区域的 12,428 个地面采样、25 连接的 48 个允许通行方向、62 窗口的成年 Zombie 原生移动通过。窗口测试预先移除了窗板，其他体型、完整玩法和客户端视觉仍需验收。完整候选 Profile 现已通过正式编译，发布入口保持关闭。

`data/spatial-adopted.json` 包含32个购买交互、6处工作幸运箱及既有22区域/25门/62窗。`map-interaction-bindings.json`为全部40条来源商店/事件记录提供候选锚点；6个同房间面板归属及部分按钮身份未认证原版。隔离原生检查通过全部32处站位/区域/射线，以及6处54格双箱的安全站位和箱面射线；12个新增方块全部恢复，服已关闭。常规商店实际购买尚未验收；完整受管世界已原生启动，六座传送器的双人真实连接/右键交易/延时传送与取消回滚通过。

`src/main/resources/profiles/prison_v1/profile-manifest.json` 是44份文档的完整候选入口，包含15武器/39级、3技能、35敌人/46外观、三难度273波和部件/锅炉/逃脱。主目录没有开放Prison。正式编译、双语39级物品/3技能/全部商店投影与六传送器双语提示通过；905项完整回归通过。实际ZombiesPlugin+ProtocolLib的受管世界、96源模型/12箱方块、35家族原生候选实体及双人入场/首回合/传送交易通过。整合编译快照以 `build/prison/complete-profile-verification.json` 的manifest与资源哈希为准，单项生成文件的历史未验收标志不表示整合验收已完成。原生整局/客户端/发布标志仍false。

`data/prison-workbenches.json` 登记实际 34 个工作台方块（13 区域）。原生访问检查找到 31 个可选方块，另外 3 个被相邻完整碰撞箱封闭；没有改变下载建筑。世界访问器已参与部件合成服务的提交校验，原生右键和菜单路由已接入。

`data/prison-crafting-ui.json` 是未发布的四配方合成菜单候选，提供双语部件状态。部件原生装配已连接团队进度、工作台菜单和钥匙门，首次开局生成实体并在结束时清理。仅在完整 Prison Profile 提供全部 19 种部件的位置定义时启用；当前完整候选已包含19种部件的22个工程候选点，真实拾取/合成与整局仍需继续验收。布局、图标和文案未通过原服合成菜单画面对照，客户端 GUI 未验收。

研究目录的 `part-scene-native-fixture.json` 包含两个流程测试位置和一个录像指示支撑位置的候选。隔离服验证了实际物品 ID、实体保护、距离/遮挡/区域拒绝、每部件全队各 100 金币、去重、原生移除失败后的事务回滚与模型重生，以及结束时移除未拾取模型并恢复原有 96 个盔甲架。证据为 `../../research/prison/extracted/native-parts-result.json`。

`../../research/prison/extracted/prison-part-site-candidates.json` 将录像 164 秒指示的 Yard 活塞对应到 `[52,71,49]`，并记录相邻工作台和墙块。支撑对应、候选展示净空、安全站位、关闭区域拒绝和开放区域可达均经原生检查；展示中心/姿态和拾取输入仍是候选，不能据此发布完整 Profile。

正式部件生成调用使用受管世界的 `allowSpawn` 许可。最新原生探针还检查同类生物生成事件边界：未获许可的生成被取消，许可范围内可正常生成及回滚重生，退出范围后许可释放。完整候选已启动受管世界；全量部件原生拾取/合成、三难度战斗与整局仍待验收。


`data/weapon-runtime-adopted.json` 提供 15 种武器的 39 级独立运行输入。三份 `rounds-designed-*.json` 各含 30 回合、91 波，主怪总量 Normal1220 / Hard1343 / RIP1583。普通逐波来自 JP 表；Hard/RIP 以装备子组缩放分配，R7 末波额外一只 Zombie Wolf 是明示采用值，尚未认证原版逐波组成。生成器为 `build-weapons.py`、`build-rounds.py` 和 `build-difficulty-rounds.py`，均在 `tools/prison/`。这些文件尚未构成完整 Profile。


`data/prison-enemies.json` 由 `tools/prison/build-enemies.py` 从保留 KR 血量表和脚注生成，包含 35 怪种、139 个三难度绝对血量阶段及 Warden 子怪 HP 覆盖。`build-mob-runtime.py` 生成独立 `mob-combat-adopted.json` / `mob-attributes-adopted.json`，提供全部35种基础战斗/移动/免疫和四类出生策略，未复制旧图敌人行。具体速度、有效近战伤害、频率和未注明的技能值为工程采用值。Frost、Nurse、远程/点燃、死亡分裂、Shady 动态隐身与 Corrupeted 条件召唤已接入。Shady 8格隐身和75/50/25%HP各召唤3个Headless为明确工作规则，原版触发值未认证；隐身保留头部装备，当前骨架头0是模型替代候选。

Warden 的首次固定召唤、后续随机模式、6+6 子怪、火球和雷击伤害路由已经实现。`build-warden.py` 生成 `data/prison-warden-candidate.json`：首次15秒、完成后冷却15秒、召唤3秒/火球1秒/雷击6秒预警、12发火球；具体弹道/伤害/半径等均明示为工程采用。三难度实际HP/子怪、有限火球和雷击伤害集成检查通过。`prison-warden-research.json` 继续保留未知原版值的null，不将候选数值回填为原服事实。原生Boss、两Warden和完整逃脱战斗尚未验收。

黑洞枪已有碰墙停留、Boss吸引、一次延迟爆炸及只发包煤炭块显示候选。`build-weapons.py` 现配置140tick发射起算寿命、0.15格/tick、6格吸引/爆炸范围和可见性规则，均明示为工作参数。140tick采用保留KR正文的约7秒，不是原版精确测量。实际配置通过完整寿命、碰墙、吸引、单次20HP爆炸和无命中金币检查；缺失配置的拒绝开火仍有检查。墙购补弹按源录像拒绝，团队补给继续有效。研究模板保留null，原生武器/客户端和完整Profile仍未验收。

商店现支持独立技能产品：炮塔按配方门槛购买后进入技能槽，重复购买不重置冷却，武器槽不受影响。定义、原生点击分发和渲染出口已有检查；实际购买坐标与原版标签/消息仍待核准，尚未据此启用完整 Prison Profile。

锅炉控制器支持免费单次启动、九个 Blaze 请求、跨回合状态及 300 tick 排水来源候选，已接入对局调度/清场计数和电源交易前置。`data/prison-boiler-research.json` 登记仍缺的正式开关/出生点、伤害和表现绑定。

`data/prison-flood-candidate.json` 提供从下载世界测得的 176 格干燥盆地候选。隔离原生场景验证安装水体、持续 300 tick、危险液体投影和原样排水；失败回滚另有检查。该清单不是原版完整洪水边界认证，正式受管世界运行验收和玩家带电伤害仍待完成。

锅炉原生装配、实际方块点击队列、共享电源前置和来源聊天出口现已实现。`data/prison-boiler-candidate.json` 是显式工作候选：最高原生按钮及九个干燥站位通过原生访问/碰撞检查，但尚未确定为原版坐标。`verify-boiler-survey.py` 保留该狭窄验收范围；没有完整 Profile、原生输入事件/整局或带电伤害验收，地图入口继续禁用。

The Deep 电源已通过源视频标签、双黄色机身与干草/灯/白顶板对应到下载世界，加入 `data/spatial-survey.json` 的 `power_switch` 候选。原生站位、区域和八条选取射线通过；实际购买、完整电源前置表现和客户端仍待验收。目前共十个交互锚点，另三十条商店记录未定位。

`data/prison-enemies.json` 现包含 Angry Prisoner Zombie 和 Minion 的两代死亡子怪配额，各为后继怪三只与 Guard 三只，直接进入真实生命周期和三难度 HP 冻结。波次格式另支持 Prison 专用 `equipment_variant_quotas`：按怪种列出每个外观 ID 的数量，总和必须等于该种怪配额，且不能同时使用单外观字段。调度在打乱前保留每只怪的确切外观，不将装备子组变成额外怪种或子怪。

### 直升机逃脱候选

`data/prison-escape-candidate.json` 提供 Normal 来源规则：120 秒、八波四窗各五只、60 秒 Warden，以及三难度价格。实际事务/比赛循环支持封门、防守期间冻结普通派发与回合推进、保留现存敌人、暂停和计时胜利；团灭/技术中止优先。逃脱用时独立存储，Prison 预备大厅可切换六页 30 回合/逃脱难度排行，旧图保留三页。

下载世界的桌面、四窗、12 格铁栏和 Warden 站位通过 `native-escape-terminal-seal` 原生候选检查，全部原块恢复。实际 Bukkit 输入和完整逃脱战斗未验收；精确原服模型/点击范围、Hard/RIP 逃脱逐波和来源敌池冲突继续核对。该候选不能单独启用完整 Profile，入口保持关闭。证据见 `../../research/prison/extracted/escape-observations.json`、`native-escape-result.json` 和 `build/prison/escape-integration-verification.json`。

### 来源装备候选与逐波绑定

`build-enemy-appearances.py` 生成 `data/mob-visuals-candidate.json`、`mob-head-textures-candidate.json` 和 `normal-wave-appearance-bindings.json`；随后运行 `build-rounds.py`，将实际外观 ID 写入普通 30 回合、91 波及八处混合装备配额。35 怪种共 46 个状态包括独立的逃脱 Prisoner Zombie 钻石装备。四处省略重复装备说明的子组仍保留沿用前文的推断记录。

体型、已述装备和固定 1.8 材料已进入实际解析/原生物品链路。原版头部和精确衣物/RGB 尚未完整，默认 Steve/黑羊毛头/篮球 282 都明确为工作候选。`native-escape-equipment-bindings` 验证 124 件装备、31 种材料的注册表和 NBT，未生成/渲染或战斗验收全部敌人，不能以此启用完整 Profile。

### 敌人投掷与死亡效果

`data/prison-enemies.json` 现包含来源攻击角色和已标注的工作参数：Human 三连射，Prisoner/Shady Skeleton 箭，Bomb 投掷/死亡爆炸，Drowned 系列碎片及 Inferno/Fly 点燃。Bomb 死亡效果在 HP 致死后同步结算，团灭可优先于清场；技术清理不引爆。投掷物由领域服务唯一结算，客户端用 object2/ItemStack 显示，未创建可捡取实体。

原生注册表/包检查和伤害集成通过；具体范围、时序、普通伤害、TNT 显示与衰减函数均保留工程候选说明。没有原生/客户端完整投掷战斗或完整 Profile 验收。间歇启动逃脱现可正常执行敌人伤害和弹体显示。


### 受管世界与传送器

`data/map-models-adopted.json` 按原UUID/NBT精确登记96个保留模型。空表不能表示“保留模板”：原生归档白名单会正确拒绝未声明的模型，当前已登记且通过实际加载。运行配置schema只为已安装的目录ID扩展arena枚举，冻结旧图文档保持不变。

`data/prison-teleporters.json` 绑定六个实测中心、72个源模型和54个平台块。250Gold/供电/同组共同随机目的地来自JP；60tick、3×3脚部范围、0.25高度容差及仅开放安全区域是明示工程采用。未声称原服精确延时、载客范围和锁区规则。

`native-teleporter-two-clients-v4` 用两个真实离线47协议连接，经管理员专用入口入场并进入首回合；右键USE_ENTITY与重复INTERACT/INTERACT_AT只扣发起者250，60tick后两人同处另一平台。故意取消第二人原生传送时，所有尝试移动的人恢复原位，逻辑位置未提交。开门/通电/钱包及初始平台位置为测试设置；没有渲染器或完整通关。原生等待区投影现不查询尚未登记玩家的战斗减速状态，修复该测试暴露的入场回滚。证据为`../../research/prison/extracted/native-managed-arena-result.json`，隔离服已关闭且受管世界已删除。


### The Deep带电水体

`prison-boiler-candidate.json` 现在明确采用4HP/20tick、进入20tick宽限、警告40tick重复，伤害保留常规受击冷却/复活无敌且不按护甲减免。源录像103.9秒的警告原文与JP持续浸水致死规则已核对；原服伤害、精确节奏和完整水域仍未认证。身体接触声明的动态水格且原生块仍为9才触发，离水/倒地/掉线/排水重置暴露。只有这些Prison水格允许活动玩家进入；自动出生/恢复落点仍拒水，其他水与岩浆仍触发既有安全恢复。

`native-electrocution-two-clients-v2` 验证两个真实连接的水内位置被保留、各扣4HP、持续浸水倒地、干燥队友存活、客户端原警告及环境倒地来源消息，以及直接排水后不再伤害。直接排水/开门/通电/钱包/源位置是明确夹具，不代表真实锅炉按键与完整流程通过。服务器已关闭、受管世界已移除；全量896项回归通过。证据`../../research/prison/extracted/native-managed-arena-result.json`与`electrocution-adopted-observations.json`。


### 原生技能与秘密墙

`data/prison-skill-runtime.json` 是第44份整合文档。Heal采用8格无LOS范围；Lightning采用原版英文提示/KR的“瞄准敌人及目标附近”解释，48格瞄准、8格范围和80→20线性衰减为明示采用值。JP描述与此中心点有差异，保留在来源记录。成功释放固定50基础金币，独立于敌人数；Double Gold按共享经济翻倍。攻击使用普通护甲，不叠武器爆头/命中金币/秒杀，击杀走既有生命/配额/统计链路。

炮塔原生放在安全脚部位置，保留官方5HP/5次每秒、量子6次每秒、5格/20秒/60秒；使用源档案候选头部和原生盔甲架，量子沿用该头部并改变层级标签，原版量子纹理/姿态未认证。物品替换保留使用者炮塔冷却；已部署体持续至寿命结束。每位使用者累计六源平台后升级量子，再于Stockage秘密墙附近部署，实际通过门/导航服务共享开启secret_room。精确进度归属、放置/墙距和原生外观属于明示采用。

`native-three-skills-quest-v5` 两个真实47连接完成重复物品包与传送包测试：Heal16/8计入独立1HP/12tick回血；Lightning对原生Tank普通护甲实际结算35.2HP且只加50Gold；原生纹理头部炮塔击杀该敌人、400tick后移除；六次60tick传送累计扣1500，量子升级后新部署打开12墙块和区域/导航。取得技能、HP、开门/供电、冻结敌人移动及任务部署间的冷却重置/起点移动为夹具。整条原生链路、清理和关闭通过，仍不是完整取得/合成/通关或客户端渲染。905项完整离线测试通过。

技能证据在`../../research/prison/extracted/native-skill-runtime-result.json`。此前触电证据另存`native-electrocution-result.json`，是43文档快照；服务代码未以该旧探针冒充44文档共存验收，当前水体/技能共存继续在完整原生游戏范围中验证。

### 实际部件、钥匙门与墙购

`native-acquisition-progression-v4`从仅Cell Block开放且未授予任何部件/钥匙/配方/技能/电力的状态，用两个真实47协议连接完成79步：19种部件、4次工作台菜单合成、24扇常规付费门、锅炉9只Blaze/300tick排水后购电、30种非密室商品实际购买。每位队友部件奖励1900Gold、所有扣费与物品槽位/防具/Perk替换/Ultimate升级通过。资金、管理回血、冻结敌人和已开放源站位间的安全移动为夹具，未认证步行战斗路线或整局通关。

实际购买暴露并修复商店未连接合成进度的问题；现在原生图向经济服务提供实际团队配方查询。907项完整离线测试通过，84个旧文件/交付Jar哈希保持。证据`../../research/prison/extracted/native-acquisition-progression-result.json`；服务器已停止且受管世界删除。幸运箱、团队机器、秘密墙后BHG、重连、三难度整局与客户端视觉继续推进，公开入口未启用。

### 正常冷却的获取后秘密任务

`native-acquired-secret-v4`从上述实际获取继续，用同一座已买炮塔完成六平台和墙前第七次部署，相邻至少1200tick且无冷却重置，实际扣1500、解锁量子、打开12墙块；随后2150购BHG、核对1装填+7备用、实际发射并验证原墙拒绝补弹。弹体配置140tick，观察器在141tick确认消失，未将观察延迟当作原版寿命测量。

里程碑证据`../../research/prison/extracted/native-acquired-secret-milestone.json`保留其后的失败：随机抽到近战The Puncher时测试误查主枪槽，原始整轮状态仍failed，正常退休标志未到达。只认证已完成的秘密链路，清理/停服/世界移除另行检查。箱子与团队机器由独立复测继续，不声称组合整轮通过。

### 幸运箱、团队机器与技能生命周期

`native-acquisition-commerce-v4`完整通过：重新实际获取后9次随机抽取覆盖两种枪与Heal/Lightning，重复技能按200tick窗口过期；实际菜单1000双人补弹、2000倒地复活至购买者、3000/4000两次龙息清除原生Tank。生产经济事件确认龙息间隔40tick，观察器42tick才读到结果，两者分开记录。资金、回血、冻结敌人/安全移动及受伤/弹药/测试目标设置为夹具。证据`../../research/prison/extracted/native-acquisition-commerce-result.json`；正常图退休、停服和世界移除通过。

随后修复技能清理：完全DEAD在下一回合清除技能，重连清除且仍为DEAD；同回合机器复活及存活/仅倒地跨回合保留原技能与冷却。新增3项实际生命/装备转换检查，完整回归910项通过。该修复晚于上述原生快照，真实断线重连仍待验证，不能用旧JAR记录认证新生命周期代码。整局/视觉/发布仍未完成。

新的`native-skill-lifecycle-v1`随后用新JAR实际验证socket断线与重新登录：连接1→3、正式持久化恢复后保持DEAD并清技能；替换技能实例不能绕过使用者炮塔冷却，原生炮塔跨断线/重连继续至原400tick截止。技能授予/替换、管理回血和敌人冻结是夹具。证据`../../research/prison/extracted/native-skill-lifecycle-result.json`，整轮通过且正常图退休、停服和世界移除。下一回合/admin边界的原生清理仍待整局验证，未用此探针代替通关或视觉验收。


### 2026-11-04 当前整局与接管核对

Normal1220、Hard1343、RIP1583个主怪均已在不跳回合、不加速时钟的实际30回合原生流程生成并击杀；三难度逃脱亦各有完整2400tick/161敌人验证。装备、资金、回血及安全站位辅助等夹具见各自`native-survival-game-*-result.json`与`native-escape-game-*-result.json`，不认证普通玩家平衡或全部步行路线。全部原生记录保留其独立源码/JAR/资源快照。

原版1.8.9已恢复Mac ARM Java8/LWJGL2.9.4运行，实际候场双语地图名、规则书/难度菜单、活动HUD、统计及自然团灭/重复候场/正常重启已有证据。候场榜单和练习靶改为监狱独立测量候选，完整可读/点击/命中继续验收。后续按用户要求只在Mac测试。

两会话复核还修正了监狱电源提示错指旧发电站、额外生命说明错写10HP的问题。当前44文档完整回归917项通过，84旧图受保护文件保持。具体已接管要求、后续修正优先级和剩余项见[接管复核](../../development/prison/接管复核.md)。不同体型通路、破窗/修窗、双侧共享窗口、完整外显、公开入口/配置与交付尚需收尾，地图继续未发布。

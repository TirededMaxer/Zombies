# 开发任务与交付

按下列顺序形成可验证增量。每步应在本地修改、构建和验证；实现已开始，实际代码与验证进展见[实现进展](implementation-progress.md)；文档不是运行完成证明。按M0至M1建立内核和世界能力后继续全部阶段。

| 阶段 | 开发内容 | 依赖 | 完成定义 |
| --- | --- | --- | --- |
| M0 配置与核心 | DefinitionCompiler、纯领域模型、时钟、种子、事务、日志接口 | 当前材料 | 所有引用闭合；90回合配额、全部参数载入；领域测试可无MC运行 |
| M1 世界与平台 | 1.8_R3 adapter、ProtocolLib、模板克隆、碰撞、入场/返还快照 | M0 | 8区域8门30窗5箱位可定位；入场退出不改变原资产；清理可重入 |
| M2 最小战斗 | ALIVE/DOWNED/DEAD、Pistol/Knife、基础Zombie、R1调度、金币 | M1 | 真实1.8.9单回合闭环、救援/团灭/重连关键时序通过 |
| M3 完整内容 | 13武器30状态、17家族24变体、Boss/子怪、三难度30回合 | M2 | 全部射击/属性/AI/波次用例及cap压力模拟通过 |
| M4 购买与复活 | 门/护甲/电力/7技能、团队机器、8项箱子、道具 | M3 | 并发购买无重复扣费；箱子跨回合和三种复活路径通过 |
| M5 全部展示 | 350键+新增键、菜单、物品/书、31浮空字、尸体、52声音/24粒子 | M2至M4 | 双语全状态截图、躺姿皮肤装备、静音/龙音/颜色验收 |
| M6 运维与韧性 | 命令权限、统计、恢复、技术暂停、多房间、诊断 | M1至M5 | 崩溃、掉线、资源回收和隔离路径通过；性能问题按实际场景处理 |
| M7 发布候选 | 完整多人流程、构建锁定、安装包、许可、回归记录 | M6 | 发布门槛全部满足，提供可重现构建和测试证据 |

## 工程任务颗粒度

每个模块任务至少包含定义加载、命令守卫、成功变化、拒绝结果、取消/销毁、领域测试与UI事件映射。一个功能不能只做到“看得到模型”就算完成；比如箱子必须同时完成扣钱、随机固定、动画、领取、过期、迁移和重连提示。

开发者实现前读取对应需求追踪行与采用JSON；实现后把case从planned改为有证据的passed/failed，不回写研究资料的original_verified。发现字段对不上先修规格/编译映射，不在Java里加无记录魔法常量。

## 接口集成检查点

M1先验证躺尸所需的1.8假玩家sleep/虚拟床能力，避免到M5才发现协议方案不可用；只验证协议，不提前实现另一套救援规则。M2使用最终LifeStateMachine，不能做“临时vanilla死亡以后再替换”。M3使用最终DamageService，不能不同枪各自调用vanilla伤害。M4所有购买统一TransactionService，不能菜单直接改钱包。

各阶段都保持源码当前入口 `io.github.tirededmaxer.zombies.ZombiesPlugin` 与Maven坐标兼容；只有适配层可import NMS/ProtocolLib，领域测试不依赖其类加载。最终Jar只包含一套业务入口。

## 逐模块编码清单

下表是完整插件的责任边界，不是已完成模块列表。每行必须同时交付“定义→守卫→提交→事件→清理→拒绝/故障验收”，具体全部数值、字段与操作仍使用规范附件的唯一来源；不能只完成本表的主入口便勾选整行。

| 模块 | 入口/内部执行 | 输出与同步交接 | 必须回收与验证 |
| --- | --- | --- | --- |
| 参数编译 | compile immutable ProfileSnapshot、typed sourceMap | 武器/怪/波次/地图/技能/UI/效果引用闭合；发布唯一fingerprint | 全27采用输入+工程合同，未知字段/hash/类型/引用失败；定义不可被业务改写 |
| 运维配置 | schema parse、setlobby、reload plan | 原子替换完整RuntimeConfiguration；固定template路径 | 错误保持旧引用；未知键/重名/非法大厅/未来schema拒绝 |
| 房间与入场 | reserve、capture、enter/rejoin/leave | 全局UUID绑定与固定roster、ready、host、restoreId | 四人上限；准备中席位不ready；旧回执/离场/入场失败释放；不重捕模式库存 |
| 世界模板 | install、clone、register、preload | 单场WorldRef与81chunk可用状态 | 目录归属/hash、不生成地形、取消复制、玩家未返还不得删除 |
| 地图拓扑 | region lookup、door command、revision | 8区域8门真实块与导航/UI失效 | 双开区域连接免费；部分失败全undo；半砖/楼梯真实支撑 |
| 窗户 | breaker/repair owner、board commit | 30窗板状态、逐板金币/统计、整窗事件 | 互斥owner、拆修顺序、cap、20/30tick、角度/距离、release后无旧进度 |
| 比赛循环 | four clocks、P1..P10、terminal arbiter | 单一阶段顺序与唯一TerminalRecord | 暂停/时限/团灭抢占、每场只tick一次、service返还不冻结 |
| 波次与容量 | round plan、release wave、FIFO spawn | 90回合266波tokens、主怪/子怪预留计数 | 128+96上限、每tick4、故障重试、全清条件、无配额丢失 |
| 怪物构造 | SpawnPlan、native commit、visual lookup | 17族24变体、正式Hostile/模型注册 | 装备/纹理/size/baby/Guardian全部定义；生成rollback无奖励 |
| AI与寻路 | target、path、window/vault、skill frame | 每个实体绝对due、合法目标、真实路径 | 眩晕/目标失效/door revision、600tick卡住重寻路、20tick后安全脱困、严禁穿墙假瞬移 |
| 怪物技能 | windup/emitting/cooldown、敌弹 | 各技能锁、LOS/射程、玩家DamageIntent | 未发部分取消、已发弹保留、周期召唤/自爆正确RemovalReason |
| 怪物死亡/分裂 | positive lethal、reserve children、remove | 一次MobKilled、归属统计、drop计划 | 子token先于清场，超时抑制；cleanup/expiry不分裂/不发钱 |
| 武器实例 | create/select/reload/upgrade/fill | 13武器30等级、槽位/clip/reserve/generation | 替换/倒地/补弹取消旧任务；冷却/装填精确tick，无Vanilla额外伤害 |
| 武器攻击 | instant/pellets/penetration/burst/rocket/chain/melee | 原子扣弹→伤害/金币→同步死亡→真实路径 | 全特殊枪顺序、exact sweep、Boss免疫、目标去重、终局弹体失效 |
| 状态与玩家受伤 | apply/pulse/expire、armor/immunity/cooldown | 正伤害取消救援、火毒归属、唯一倒地 | DoT尾脉冲/刷新、无重复vanilla、Boss逐字段、60tick/10tick边界 |
| 玩家生命 | down/rescue/cancel/dead/3 revive paths | 球形2、单owner、500bleed、30/6救援、技能周期 | 坐标固定、受击/退出清进度；下一回合/重连清技能；无第四复活 |
| 玩家派生状态 | perks/armor/speed/maxHP/loadout | 单次完整技能集合派生、owned/effective隔离 | 丢ExtraWeapon删slot3；HP不重复叠；DEAD技能不对世界生效 |
| 钱包/交易 | plan→validate→debit→apply→receipt | 扣款与效果一起提交，正命中/修窗来源可核算 | 首个拒绝零扣费、幂等、before全undo、失败不可遗留半交易 |
| 商店/电力/强化 | door/weapon/refill/armor/perk/power/upgrade | 真实锚点3格与当前报价/手持槽 | 已有/满级/满弹/无电/无槽/不活拒绝；失败不取消救援 |
| 团队机器 | ammo/revive/wrath plans | 共同20tick冷却、全部目标原子提交或定点任务 | 倒地/死亡弹药权威；原回合技能；Wrath延迟不跨清场/终局 |
| 箱子 | roll/settleAward/claim/expire/migrate | 八项等概率奖、80开奖、200领取、20迁移 | 已付奖跨间歇、过期一私聊、别人无权、同枪保级、无候选原位 |
| 道具与buff | drop plan、touch order、expire | 首合格击杀一次drop、MaxAmmo/InstaKill/DoubleGold | 稳定首触碰、Boss回合清drop不清buff、刷新不叠层、观战不可捡 |
| 文字与库存 | locale resolve、item/book/40slot projection | 382键/token、完整lore、HP/弹药经验投影 | 拒绝注色/身份伪造、三生命/候场无外物、正确恢复原状 |
| 菜单/HUD/浮空字 | Holder nonce、ReadView diff、channel arbitration | 4菜单全部状态、31锚点与动态提示 | 旧nonce/语言/连接隔离、低优先不延迟回放、显示不改业务 |
| 尸体/协议资源 | fake spawn、skin/equipment/bed、viewer tracking | 水平躺姿、真实皮肤持物、红屏/Guardian/增益条 | chunk实际发到才spawn、ID/Tab/床引用、离场/跨世界完整释放 |
| 声音/粒子 | committed event→EffectPlan→budget | 52事件24preset、真实轨迹/锚点/颜色/听众 | 静音名单、强化同效果、龙死亡音、160/96/6预算、视觉流独立 |
| 原状返还 | durable snapshot→protected apply→save→release | 完整NBT/属性/板/位置与实际playerdata证明 | 旧连接/关闭/文件故障、完成后不重放旧资产、锁释放有durable依据 |
| 日志/结果/统计 | ordered journal、unique result、aggregate CAS | 七项统计、按难度最快榜、语言偏好 | Hash链/背压、result去重、ABORT/unranked过滤、离线时间不累计 |
| 命令/管理 | typed parser、permissions、target resolution | 全公开子命令/aliases/补全/内部书nonce | 玩家/控制台差别、参数首错、无生产作弊入口、不泄露私有路径 |
| 诊断/性能/交付 | 运行日志、资源回收、2场隔离 | build/profile/dependency SHA、验收证据与发行说明 | 实体上限和registry清理有效；按实际问题附加性能记录 |

每个模块至少保存一组正常提交、一组首守卫拒绝、一组重复/失效令牌、一组取消或关闭和一组关键故障证据；它们可以复用478个规范场景，不要求机械地再复制一套测试。逐拒绝分支不能只返回预设错误码，要执行真实owner方法与适配器故障注入。平台/客户场景仍须在获准环境中实际执行。所有任务可按已有依赖独立推进，缺客户端授权不会把文档参数改成未知或删除用户规则。

## 最终交付清单

- 可重现构建源码、Zombies Jar、校验和、固定依赖说明、默认配置。
- 编译profile、世界模板、采用值和补充设计revision、完整来源/许可清单。
- 安装与命令说明、权限表、备份/升级/回退/故障恢复操作。
- 领域测试和适配器结果、客户端场景录像/截图索引、实际资源回收记录，性能记录按需附加。
- 已知限制仅列真实未覆盖情况；不得把未做客户端测试写为“全功能完成”。

## 对当前材料的结论

当前采用值已足够形成完整工作版本，尚需完成的是Java实现、平台适配和运行验收。后续取证可继续改进原版相似度，但不会自动覆盖此规格。实现中出现尚未明确的边界，按已有规则和本规格工程原则补齐并登记，而不重新让用户逐项选择常规实现细节。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/09-build-config.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

## 完整接口责任入口

上表继续细化为[35模块责任合同](appendices/implementation-contracts.md)，每模块列实际输入、方法、守卫、提交、取消、故障、资源回收和证据等级。所有56动作的owner严格对应操作合同；构造依赖必须闭合且无环。完整完成条件见[交付门槛](details/22-completion-contracts.md)，敌方伤害/导航具体边界见[专项细则](details/21-enemy-combat.md)。

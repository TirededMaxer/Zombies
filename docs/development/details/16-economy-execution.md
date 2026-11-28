# 购买 技能 箱子与道具执行

本章的交易统一使用TransactionService。每次先构造MutationPlan和before快照，再验证、付款、修改、提交receipt和领域事件；显示失败发生在提交后，只重建显示。所有价格从[经济参数](../appendices/catalog.md)读取，玩家输入和旧GUI报价均不是价格真相。

## 现有商店实现与接入责任

ShopContent已将17个地图商品编译为不可变Product：3墙枪、5护甲、7技能、电力和Ultimate；Team Machine由独立多目标控制器负责。价格跨经济表/商品源交叉核对，护甲购买槽与质量明确校验。Product.center为交互块中心，stand只用于参考站位。Loadout保存上下护甲质量，护甲点取固定1.8原生材料值；死亡/回合不重置已购护甲，resetForMatch才清空。

ShopService对应BUY_WEAPON/REFILL/BUY_ARMOR/BUY_PERK/POWER_ON/UPGRADE的当前实际实现，构造绑定同场life/region/transaction，attach绑定同profileRevision的ArenaEventLoop。execute必须在P5、当前simulationTick和连接generation，平台Port还必须检查真实世界/模式/chunk/交互归属/GUI nonce和revision；这些平台检查不能以测试返回OK替代。Request携带捕获nonce/objectRevision和强化目标实例，价格始终服务器计算。

Loadout.Snapshot与WeaponInstance.Snapshot为提交前undo保留原对象身份、所有弹药、等级、冷却、装填截止及generation、技能、选中槽和两组护甲。undo不调用普通refill/clearPerks，避免删除第三枪或把旧任务错误取消；PlayerSession.undoPerkHealth只恢复当前生命状态未变的旧HP，不能成为额外复活入口。成功交易后取消本人救援，普通拒绝不取消；已飞出弹体仍由既有shot snapshot持有。

ShopService的已提交Event冻结match、receipt、actor/connection、序号/tick、实际武器ID、商品与收费及旧技能；UPGRADE的item是武器ID，不是机器商品ID。P10消费者按match/stream/sequence去重并在成功后acknowledgeThrough；终局关闭接入但保留未确认事件供最终日志/显示重试。重复receipt不产生第二次事件。当前此服务已可在领域循环执行，正式输入、菜单与完整ServiceGraph仍需接通，不能因此开放READY。

## 商品计划

| 业务 | 必须保存的before状态 | commit变化 | 取消与失败 |
| --- | --- | --- | --- |
| 门 | 钱包、门原块、gateOpened、openedRegions/revision | 首次区域收费；已有两开区连接免费；移除本门块、刷新导航/UI | 部分方块失败全量undo，undo失败技术故障 |
| 新枪 | 目标槽旧instance、任务generation、钱包 | 新基础枪满弹、替换槽、取消旧任务 | 不地面掉落旧枪、不补退其历史售价 |
| 同枪补弹 | clip/reserve/reload、钱包 | 保级补满、取消装填 | 两项全满拒绝，无扣费 |
| 护甲 | 对应上/下两件、护甲点、钱包 | 更换成定义组合，重新派生总护甲 | 同档/降档拒绝；不回血 |
| 技能 | owned集合、槽映射、maxHP/HP/speed/槽权限、钱包 | 最终集合一次派生；旧技能无退款 | 同技能或无合法替换槽拒绝 |
| 电力 | powerOn/revision、钱包 | 单向false到true，全场更新 | 已开启免费拒绝 |
| 强化 | 等级、弹药、任务generation、钱包 | 单级升，满新容量，取消reload/burst | 满级、无电、非手持正式实例拒绝 |
| 队伍动作 | 买家钱包、共同readyTick、目标列表及全部before | 原子修改全部合格在线成员或登记Wrath任务 | 不留下半复活/半补弹 |
| 箱子开抽 | 钱包、控制器stage、PRNG before、receipt | 一次扣1000并固定prize | 内部commit失败恢复全before；死亡/离线/过期不退款 |

门的物理gate和区域状态独立。该门所属区域在其他路径已打开时，剩余连接免费开启，不能再次收费；门解锁影响的显示/导航用统一revision更新。不得将所有同区域的门自动当成已开而跳过其物理状态。

## 武器槽与技能槽

新枪和箱奖先查同枪；同枪保级补满。不是同枪时优先手持的已解锁枪槽1/2/3，随后最低编号空槽。两者都无则返回NEED_WEAPON_SLOT，提示选择替换槽；领取失败不消耗奖品、不刷新期限。Puncher始终换slot0。未解锁slot3不是空位。

技能先查相同ID，已有即拒绝；少于3项用最低空位6/7/8，满3项须实际手持其中一个技能槽。替换事务先计算完整新集合，再应用派生值，不能先停旧技能造成中间死亡、再装新技能。丢Extra Weapon立即删除slot3实例和任务；不转移弹药或将它塞到隐藏库存。

Speed只用一种20%增速实现；Extra Health最大+10且获得当前+10、失去clamp；Quick Fire只改普通攻击ready间隔；Fast Revive始终6tick；Flame/Frozen读取免疫；Extra Weapon只解锁一个枪槽。DEAD的owned保留当回合，effective空，技能UI来自对应生命投影，不允许死者的Speed/Fast/Extra Health影响世界。

## 团队机器提交

TeamMachineContent/TeamMachineService与ArenaEconomyServices已接入实际领域循环：共享同场Profile、Life、RegionGraph、Ledger，P5接受当前连接的请求，P6在AI后、周期召唤前结算Wrath，P10按match/stream/sequence发布并确认提交事件。平台Port必须核对真实世界、chunk、菜单nonce和对象归属，复活站立尺寸必须取真实原生身体；领域联调的明确测试端口不能替代生产端口。未确认事件阻止dispose，以保留消费重试。

LifeStateMachine.Snapshot保存同一PlayerSession/WeaponInstance身份及生命、连接、姿态、倒地姿态、救援owner/target/进度、倒计时、HP、免疫、计数、装填/generation、负载和待发事件/序号；不包含钱包或外部资产。机器计划在提交前捕获全部before，任何目标失败会恢复整组与队列，不调用普通refill冒充undo。revivePlaced先核对所有目标及免疫时钟算术；生命事件通过committed(sequence,...)发布，消费异常保留当前与后续，消费端须去重，回调新产生事件留到下一次publish。人工救援使用倒地时冻结yaw/pitch，机器使用购买时冻结买家yaw/pitch；倒地摄像头变化不转动尸体或改写人工复活姿态。

三个按钮共用readyTick，成功后T+20；余额不足、无目标或无效果不推进。菜单只是报价视图，点击在本次P5重查3格、区域、电力、ALIVE、nonce与当前报价。

TEAM_AMMO目标是当前在线原roster的正式枪，包含DOWNED/DEAD权威loadout。先列所有实际缺弹的实例，全部已满拒绝；补满后一次发布各人的库存dirty，不将观战工具误当武器。

TEAM_REVIVE先列当前在线DOWNED/DEAD，快照买家脚坐标/yaw并为每目标计算可站立位置；玩家之间允许同点，实体固块仍检查。全部安全与目标generation合法才提交付款和统一复活。由life服务取消目标/owner救援、恢复本回合owned、满maxHP、60tick免疫、尸体清理；机器不加人工TeammatesRevived。P3边界已清技能时机器不得恢复前回合技能。

TEAM_WRATH以成功买家脚点固定40tick后任务，价格=3000+1000*成功次数；登记后成功次数+1。到期radius15球、无LOS杀仍活敌，包含Boss/子怪，走COMBAT死亡/分裂，无命中金币。买家移动/倒地/掉线不撤销；终局取消不退款。旧报价升价时STALE_VIEW刷新，不暗扣新价。

## 箱子双层状态

现有ChestContent已从chest-migration与spatial/economy/ShopContent编译不可变的初始箱位、8件排序奖池、动画时点、开奖/领取/迁移时长及价格；校验池恰好覆盖非墙购且非初始武器、所有权重为1、5个箱位的实际双箱坐标/id/data与价格一致。资料中的initial_site包含人工说明，编译器只接受已登记完整说明或纯chest_hotel ID并明确绑定Hotel，不通过截取任意文字猜测ID。原采用资料保持不变。

ChestController已进入ArenaEconomyServices的实际领域服务图。Request绑定match、actor/connection、site/generation、OPEN或CLAIM及原transaction；P5重新核对同场原roster、ALIVE、同区域、双箱平均中心3格、原生Port和当前箱位。OPEN仅ROUND_ACTIVE，CLAIM允许ROUND_ACTIVE/INTERMISSION；每人新箱子意图至少相隔4tick，原成功回执重复不再扣费或抽样。P5先settle开奖/过期，P8推进视觉与迁移，P9登记去重clear，P10确认经济事件和私聊。平台Port仍必须核对真实世界/模式/chunk/原双箱/交互归属；当前尚未安装完整Gameplay或真实箱子显示。

开奖流chestPrize、迁移流chestMove与visual/chest完全独立。成功开抽先扣款，再固定排序池结果，保存draw ordinal、origin round和不可变时间；内部Before恢复life/loadout、roll/history、stage/revision、事件序号/队列及抽奖流state/count。DeterministicRandom.Snapshot只允许恢复原流。动画消费视觉流，发布的ROLLING呈现事件将真实prize置null；transaction/transactions诊断视图保存已选结果，日志消费者从该不可变记录保存结果与draw，不能把诊断视图直接发送客户端。领取提交事件冻结实际weapon UUID、slot、level和duplicate，后续显示不能重新读当前手持枪猜本次奖品。

过期移除active transaction和可领取奖品，只保留EXPIRED诊断记录。Notice按原receipt去重，P10只对同场当前连接发送chest.expired；Port返回false或抛错保留，离线重连DEAD也可收到提示，终局将未送Notice标DISCARDED并清队列。Port须按match/receipt去重，防止发送后消费异常导致重复私聊。显示事件和Notice各自确认，重试不能重新付费或应用奖品。

非终局clear设置pendingRound，重复clear不新抽；旧单领取或到期后P8从其他已开且原生有效site按区域再按site均匀选择。无候选原位完成且零随机消耗。MIGRATING保留原site20tick，完成时重新检查已选目的地、一次换site/generation并发提交事件；目的地失效为技术中止，不重抽一个替代位置。消费失败保留提交事件，不能回滚已经选择/完成的位置；未确认经济流阻止dispose。

ChestController持活动site和IDLE/ROLLING/CLAIMABLE/MIGRATING；ChestTransaction持独立receipt和ROLLING/CLAIMABLE/CLAIMED/EXPIRED/ABORTED。结案交易留诊断/回执去重，不将其复用给下位买家。初始Hotel箱可以处于锁区，不能因此换到Alley。

开奖随机流只在成功开抽提交时取一次nextInt(8)，池排序固定：blow_dart、elder_gun、flamethrower、gold_digger、rocket_launcher、the_puncher、zombie_soaker、zombie_zapper。Knife/Pistol/Practice及墙购三枪不入池。已拥有枪仍可抽中，不做保底或排除。

| 当前条件 | 输入 | 必须结果 |
| --- | --- | --- |
| IDLE，合格且无迁移请求 | 原箱右键 | 收费一次，存prize、started/award/deadline、owner |
| ROLLING | 任何右键 | 不另收、不领奖、不跳过80tick |
| CLAIMABLE，原owner有效且now<deadline | 右键 | 原子放槽或同枪补满，CLAIMED一次 |
| CLAIMABLE，别人/DEAD/超距 | 右键 | 不领取，不改owner/期限 |
| CLAIMABLE，无槽 | 原owner右键 | NEED_WEAPON_SLOT，奖品仍在 |
| now>=deadline | 原owner右键或系统过期 | 不领取；EXPIRED、删奖、一次私聊 |
| 有pendingMigration且交易未结束 | 清场 | 禁新抽，旧单继续 |
| 交易已结案 | 迁移请求 | 按当前已开区选择目的地并MIGRATING20tick |
| 无其他已开有箱区 | 迁移请求 | 保持site，完成请求，不重抽无限等待 |
| 终局 | 任意箱状态 | 失效未来任务，清奖/显示/队列，不再迁移 |

动画只读visual随机流，在相对0/4/8/12/16/20/24/28/32/36/40/46/52/60/70tick换显示；80tick才出实际奖。动画第几件不能改变固定prize。领取范围[award,award+200)，截止tick无宽限。技术暂停冻结动画与期限；买家死亡/离线不冻结。

领取输入在P5，通常动画在P8；因此领取前以当前tick调用幂等settleDueAward，使award tick的合法点击立即有效。P8检查同一个stage不重复开奖。Wrath到期时如果清场已进入间歇且没有活敌，直接关闭任务且无伤害/退款，不保留到下一回合。

## 迁移的原子交接

pendingMigration键为matchId/clearedRound，重复clear不新增请求。非终局清场停止新单，等旧交易结案后从当前区域以外、已开且配置有可用箱位的区域均匀选一个，再从其有效site均匀选一个。先验证目的地块/chunk/模型，不先移除旧目标再发现新点不可用。

迁移stage20tick期间两个点都不接受交易。交接更新site/generation，销毁旧浮空字、奖品和点击映射，按新site创建显示；显示失败可重建而不回滚目的地选择。初始locked Hotel在首回合清场后也遵循同候选规则。间歇至少200并等待迁移完成，最坏已有开抽约300tick；不得定时删除已付奖。

## 道具掉落与领取

PowerupContent已编译三种material/data/duration、1.5格球、1200寿命、1000闪烁起点和5tick间隔；规则为明确项目轮次计划，不从原版概率推断。PowerupController已绑定实际Loop/Combat，在P3重置本轮生成计数并处理Boss边界，P4使Buff和掉落到期，P8读取同场已提交怪物事件、落位和拾取。MobLifecycleService.Event新增不可变feet，SPAWNED/KILLED保留实际位置，CHILD_SUPPRESSED可为null；只读events视图不替代P10原发布者的drain。生成/击杀事件按原提交序号处理，杀在同tick新波生成之前时不能用稍后的生成数补造掉落资格；读取游标和实际primary ID集合阻止显示重试重复计数。

floorClamp是必需的原生Port，输入实际死点+Y0.7，输出经过真实地板/碰撞校正的位置；禁止生产使用测试原样返回。缺死点、无安全点、越界或原生异常进入当前技术故障中止，不以悬空/穿墙位置强行发奖。canPickup还必须重验实际世界/模式/连接。当前这些Port未安装到完整Gameplay；领域测试使用明确返回位置和资格的测试端口，不能当作地图/客户端验收。

P8按DropId再按UUID字符串稳定顺序处理同时触碰，脚到位置的3维平方距离<=2.25；最先合格者一次CLAIMED。Max Ammo通过完整Life before/undo对全体在线原roster原子补弹，不变技能/生命或钱包，失败恢复原武器对象与任务generation、掉落和事件。同类Buff设置本次pickupTick+duration并增加generation，不与旧倍数叠加；两种end独立。P4到期与now<end getter共同保证截止tick的P5攻击已失去Buff。Insta Kill只由直接武器DamageService使用，周期火/毒不继承；Double Gold同时接到WeaponCombat与同一个WindowService，购买Ledger价格不受影响。

ArenaEconomyServices装配PowerupController后显式bindPowerups到Combat，完整经济图中的武器金币/InstaKill和P7修窗只读该权威；独立战斗测试图仍提供其mandatory Effects Port，不能据此开放READY。经济Publisher通过publishEconomy消费Shop/Team/Chest/Powerup四流并各自确认，故障重试不重做掉落或效果。Boss清理只处理AVAILABLE，不清团队Buff；终局关闭后清未拾取与Buff，未确认事件继续阻止dispose。

掉落计划按回合编号3的倍数、从R3开始且无Boss标记；本回合实际主怪生成数达到ceil(planCount*0.5)后的首个合格主怪COMBAT击杀只触发一次。Boss/子怪、不合格移除、仅pending达到阈值都不触发。类型按seed偏移轮转Max Ammo/Insta Kill/Double Gold；未掉落不跨回合补发。

保存DropId、原round、createdTick、expiry=T+1200、位置、kind和AVAILABLE。展示Y+0.7经安全落地修正，无原生可捡Item实体。P8按稳定触碰顺序筛在线ALIVE脚距<=1.5，首个有效领取提交CLAIMED；其他人同tick看到已领取。T+1000开始5tick闪烁只影响显示，expiry不变。

Max Ammo补满在线成员含DOWNED/DEAD；Insta Kill200tick、Double Gold600tick，同种刷新end、不乘层数，不同种共存。Boss回合开始清掉未捡Drop，不清已持团队buff；普通间歇继续到期。观战者只接显示，不能触碰拾取。

## 经济核对

每钱包满足当前=0+有效直接命中+合法修窗+已记录退款-成功支出。修窗cap按基础金币100先算，再按当前Double Gold；武器金币按基础*爆头1.5*双倍2最后floor一次。击杀、DoT、救援、清场和胜利均不额外发钱。异常检测保存最近回执及来源，不为修复显示余额而随意设金币。

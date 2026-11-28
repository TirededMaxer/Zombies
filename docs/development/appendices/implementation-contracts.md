# 完整插件逐模块责任合同

由implementation-contracts.json生成。每项必须同时实现成功、拒绝、取消、故障、回收与指定等级证据；本表不标记现有Java代码完成。依赖表示构造能力顺序，运行时回调统一在ServiceGraph绑定。

## DefinitionCompiler

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/12-definition-compiler.md) |
| 依赖 | 无 |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 27采用JSON、6打包工程合同、sourceMap/hash |
| 方法责任 | compile；resolve；freeze |
| 守卫 | schema、单位、引用、用户固定规则 |
| 提交 | 不可变ProfileSnapshot和revision |
| 取消 | 新资料失败保留旧snapshot |
| 故障 | 字段路径错误禁止Gameplay |
| 清理 | 关闭只释放本次资源引用 |
| 必需证据等级 | domain；documentation |

## RuntimeConfiguration

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/09-build-config.md) |
| 依赖 | DefinitionCompiler |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | config.schema、当前运维配置 |
| 方法责任 | parse；planReload；setLobby |
| 守卫 | 未知键、重复房间、未来schema、固定模板路径 |
| 提交 | 完整不可变配置原子swap |
| 取消 | reload退休空旧场，新snapshot一次切换 |
| 故障 | 错误保持旧配置和接入状态 |
| 清理 | 不清restore记录 |
| 必需证据等级 | domain；adapter |

## NativePlatform

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/06-platform-packets.md) |
| 依赖 | 无 |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 固定v1_8_R3源码、BuildTools指纹、ProtocolLib4.8.0 |
| 方法责任 | bind；probe；geometry；NBT；packet |
| 守卫 | 全部签名与协议fixture通过 |
| 提交 | 实际碰撞/属性/编码能力 |
| 取消 | 技术暂停pin而不推进领域时钟 |
| 故障 | 绑定失败保留恢复或DISABLED |
| 清理 | 所有fake ID、native handle、监听owner清理 |
| 必需证据等级 | adapter；client |

## RestoreCoordinator

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/19-restoration-execution.md) |
| 依赖 | NativePlatform |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 完整PlayerSnapshot、受控store、连接generation |
| 方法责任 | capture；enter；rebind；restore；save；release |
| 守卫 | 原状先durable，锁先于异步查盘 |
| 提交 | 完整原资产与真实playerdata核验 |
| 取消 | 离线pending，旧连接不解新锁 |
| 故障 | 文件损坏/未来schema拒绝，关闭保留pending |
| 清理 | RESTORED_DURABLE只release，不重放旧资产 |
| 必需证据等级 | domain；adapter；recovery |

## WorldLifecycle

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/05-spatial-algorithms.md) |
| 依赖 | NativePlatform |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 固定模板5文件、81chunk、match/world归属 |
| 方法责任 | clone；register；preload；unload；delete |
| 守卫 | 无地形生成、最多2chunk每serviceTick |
| 提交 | 唯一WorldRef和READY |
| 取消 | 复制取消回执不能复活旧场 |
| 故障 | 缺块/1200tick/卸载失败隔离重试 |
| 清理 | 无玩家且卸载成功才删自有目录 |
| 必需证据等级 | domain；adapter；recovery |

## RegionGraph

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/05-spatial-algorithms.md) |
| 依赖 | WorldLifecycle；DefinitionCompiler |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 8区/8门/地板代理与真实支撑 |
| 方法责任 | locate；open；revision；safePoint |
| 守卫 | 脚点实际支撑、开放区、危险块、AABB |
| 提交 | 唯一区域拓扑revision |
| 取消 | 场终局拒绝新修改 |
| 故障 | 无安全点不扩锁区/猜整块碰撞 |
| 清理 | 世界销毁后清缓存 |
| 必需证据等级 | domain；adapter |

## TransactionService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/03-operation-branches.md) |
| 依赖 | 无 |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 钱包、commandId、before/MutationPlan |
| 方法责任 | validate；debit；apply；receipt；undo |
| 守卫 | 拒绝零收费、actor/对象/连接去重 |
| 提交 | 金币与效果原子提交 |
| 取消 | 失败恢复全部before |
| 故障 | undo失败立即技术故障 |
| 清理 | 本场回执保留到完全回收 |
| 必需证据等级 | domain |

## ArenaManager

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/13-service-assembly.md) |
| 依赖 | RestoreCoordinator；WorldLifecycle；RuntimeConfiguration |
| 唯一负责动作 | JOIN；LEAVE；RESULT_RETURN |
| 输入 | 房间目录、席位reservation、UUID绑定 |
| 方法责任 | reserve；join；leave；return；nextMatch |
| 守卫 | 唯一绑定、1..4、durable ready、房间状态 |
| 提交 | 固定roster/joinOrder/host/restoreId |
| 取消 | 离场取消旧回执，重入沿用原状 |
| 故障 | 入场失败走恢复，不应用无快照库存 |
| 清理 | 返还/回收完才释放并发容量 |
| 必需证据等级 | domain；adapter；recovery |

## LifeStateMachine

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/17-player-execution.md) |
| 依赖 | DefinitionCompiler |
| 唯一负责动作 | REJOIN；DISCONNECT；BLEED_EXPIRE；DO_DOWN |
| 输入 | 固定roster、loadout、位置/连接快照 |
| 方法责任 | damage；down；dead；rejoin；bleed；regen |
| 守卫 | ALIVE、正伤害、无敌/冷却、生命代际 |
| 提交 | 单一生命/HP/技能权威与downAnchor |
| 取消 | 倒地/掉线立即撤动作锁 |
| 故障 | 非法第4复活路径拒绝 |
| 清理 | 终局清锁和负状态，原资产由restore管 |
| 必需证据等级 | domain；adapter |

## MatchStateMachine

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/01-kernel.md) |
| 依赖 | DefinitionCompiler |
| 唯一负责动作 | START；SELECT_DIFFICULTY |
| 输入 | ready/host、四时钟、难度、终局仲裁 |
| 方法责任 | countdown；start；changeDifficulty；transition |
| 守卫 | 1..4全部ready；活动难度固定 |
| 提交 | 唯一状态和terminal，倒数取消条件 |
| 取消 | 技术暂停保留stateAge |
| 故障 | 团灭/超时/技术故障优先于clear |
| 清理 | 不发布重复胜败或新结果 |
| 必需证据等级 | domain |

## ArenaEventLoop

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/01-kernel.md) |
| 依赖 | MatchStateMachine；LifeStateMachine |
| 唯一负责动作 | TECH_PAUSE；TECH_RESUME |
| 输入 | InputQueue、安全控制、十阶段Services |
| 方法责任 | tick；pause；resume；attach |
| 守卫 | owner线程、一次tick、同match/life |
| 提交 | 固定P1..P10与时钟推进 |
| 取消 | 暂停仅service安全维护；终局停止奖励 |
| 故障 | 阶段异常进入同一故障/仲裁入口 |
| 清理 | 取消业务任务，清理失败维护重试 |
| 必需证据等级 | domain；adapter |

## LocaleService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/07-ui-renderer.md) |
| 依赖 | DefinitionCompiler |
| 唯一负责动作 | SET_LOCALE |
| 输入 | UUID语言偏好、TextCatalog、viewer generation |
| 方法责任 | resolve；setLocale；savePreference |
| 守卫 | 仅zh_cn/en_us，token上下文完整 |
| 提交 | 每viewer下一tick刷新，durable偏好 |
| 取消 | 旧语言显示批失效 |
| 故障 | 不回退错误名称/注入色码 |
| 清理 | 清view缓存，偏好与场数据独立 |
| 必需证据等级 | domain；client |

## DoorService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/05-spatial-algorithms.md) |
| 依赖 | RegionGraph；TransactionService |
| 唯一负责动作 | BUY_DOOR |
| 输入 | 门原块、钱包、opened区和revision |
| 方法责任 | quote；open；undo |
| 守卫 | 实际3格与ALIVE；双开连接免费 |
| 提交 | 完整门块/区域同步提交 |
| 取消 | 失败全还原，不留半开门 |
| 故障 | 原块undo失败技术中止 |
| 清理 | 场关闭只销毁自有块/world资源 |
| 必需证据等级 | domain；adapter |

## WindowService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/14-mob-execution.md) |
| 依赖 | RegionGraph；TransactionService |
| 唯一负责动作 | REPAIR_START；REPAIR_COMPLETE；BREAK_BOARD；REPAIR_CANCEL；BREAK_CANCEL |
| 输入 | 30窗板、实际眼/脚、敌AABB、owner |
| 方法责任 | claimBreak；breaks；claimRepair；repairs；cancel |
| 守卫 | 20拆/30修；一个breaker/repairer；正伤害取消 |
| 提交 | 板状态/金币cap/整窗完成事件 |
| 取消 | 松shift、失距、眩晕、死亡清进度 |
| 故障 | 块提交失败还原，不能预发奖励 |
| 清理 | 清双向owners和本轮cap |
| 必需证据等级 | domain；adapter |

## RoundController

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../04-match.md) |
| 依赖 | DefinitionCompiler |
| 唯一负责动作 | ROUND_START；ROUND_CLEAR |
| 输入 | 90回合266波、roundTick、主/子/弹计数 |
| 方法责任 | startRound；release；spawnRetry；clear |
| 守卫 | 主128、子96、每tick4、固定FIFO |
| 提交 | 每主配额token守恒、边界复活 |
| 取消 | 重试20、10失败、无窗600故障 |
| 故障 | 生成回滚故障立刻中止，不吞配额 |
| 清理 | 取消未派发计划，无奖清实体 |
| 必需证据等级 | domain；adapter |

## MobFactory

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/14-mob-execution.md) |
| 依赖 | NativePlatform；RegionGraph；DefinitionCompiler |
| 唯一负责动作 | SPAWN |
| 输入 | SpawnPlan/冻结属性与24外观/实际窗 |
| 方法责任 | create；register；rollback |
| 守卫 | 临时owner先登记、无自然装备/伤害AI |
| 提交 | 真实native+AABB与Hostile原子注册 |
| 取消 | 普通失败保留token，fatal orphan保留 |
| 故障 | 原生rollback失败不可恢复 |
| 清理 | 无掉落/自然分裂，所有临时实体可重试删 |
| 必需证据等级 | domain；adapter；client |

## MobController

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/14-mob-execution.md) |
| 依赖 | DefinitionCompiler；RegionGraph；NativePlatform |
| 唯一负责动作 | MOB_DEATH；CHILD_EXPIRE；VAULT_BEGIN；VAULT_END |
| 输入 | Hostile registry、子怪预留、状态、实际geometry |
| 方法责任 | frame；vault；death；periodic；children；expire |
| 守卫 | 越窗条件、96预留、600寿命、COMBAT原因 |
| 提交 | 一次击杀；子token先于主配额释放 |
| 取消 | stun撤breaker/未发技能，周期不积攒 |
| 故障 | 实体失踪或无合法安全恢复位置时中止 |
| 清理 | 所有entries/orphans逐个重试清理 |
| 必需证据等级 | domain；adapter；client |

## EnemyCombatService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/21-enemy-combat.md) |
| 依赖 | LifeStateMachine；DefinitionCompiler；RegionGraph |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 冻结技能、实际眼/AABB、enemy_spread |
| 方法责任 | melee；launch；blast；fire；tick |
| 守卫 | 同场ALIVE、LOS/范围、无敌/冷却 |
| 提交 | 正伤害事件、实际火/飞行计划 |
| 取消 | 发射源亡弹保留，目标复活火清 |
| 故障 | 模拟/原生重复伤害禁止 |
| 清理 | 终局清飞弹/火；已提交事件保留到消费 |
| 必需证据等级 | domain；adapter；client |

## DamageService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/04-combat-algorithms.md) |
| 依赖 | DefinitionCompiler；TransactionService |
| 唯一负责动作 | DAMAGE；WRATH_RESOLVE |
| 输入 | ShotSnapshot、实际命中、Hostile、原场钱包 |
| 方法责任 | apply；periodic；kill；wrathResolve |
| 守卫 | 目标存活、dedupe、护甲/免疫/Boss边界 |
| 提交 | 正伤害/金币；同步唯一MobKilled |
| 取消 | 来源断线不转金币给另一场 |
| 故障 | 伤害/子怪致死回调同步失败进入技术故障 |
| 清理 | 清状态、已发弹归场终局取消 |
| 必需证据等级 | domain |

## WeaponService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/15-weapon-execution.md) |
| 依赖 | DamageService；DefinitionCompiler |
| 唯一负责动作 | SELECT_SLOT；FIRE；MELEE；UPGRADE |
| 输入 | 13族30等级、权威instance/实际aim |
| 方法责任 | select；fire；melee；upgrade；replace |
| 守卫 | 当前槽/generation、ALIVE、冷却、ammo |
| 提交 | 一次扣弹、路径/命中/金币与特殊枪计划 |
| 取消 | 取消未发burst，保留已发rocket |
| 故障 | 原版攻击取消，不能测试端口入场 |
| 清理 | 终局任务/impulse/回执回收 |
| 必需证据等级 | domain；adapter；client |

## ReloadService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/15-weapon-execution.md) |
| 依赖 | WeaponService |
| 唯一负责动作 | RELOAD；RELOAD_COMPLETE |
| 输入 | clip/reserve/capacity、reloadGeneration/due |
| 方法责任 | request；complete；cancel；fill |
| 守卫 | 正式实例、非满clip、reserve>0 |
| 提交 | P4搬min容量差/reserve，弹药守恒 |
| 取消 | 换枪/倒地/强化/补弹撤旧due |
| 故障 | 旧连接/旧instance回执拒绝 |
| 清理 | 终局清reload而不扣预备弹 |
| 必需证据等级 | domain |

## ShopService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/16-economy-execution.md) |
| 依赖 | TransactionService；WeaponService；RegionGraph |
| 唯一负责动作 | BUY_WEAPON；REFILL；BUY_ARMOR；POWER_ON；TEAM_AMMO；TEAM_WRATH |
| 输入 | 墙枪/护甲/电力/队伍按钮当前报价 |
| 方法责任 | buy；refill；armor；power；teamAmmo；teamWrath |
| 守卫 | 3格、开放区、电力、ALIVE、nonce/revision |
| 提交 | before全原子；team20冷却；Wrath定点40 |
| 取消 | 成功才取消救援/修窗，失败不取消 |
| 故障 | 无效果/无目标不扣费，旧高价刷新 |
| 清理 | 终局撤法术、无退款/跨回合攻击 |
| 必需证据等级 | domain；adapter；client |

## PerkService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/16-economy-execution.md) |
| 依赖 | TransactionService；LifeStateMachine |
| 唯一负责动作 | BUY_PERK |
| 输入 | 7perk、owned/effective、槽6/7/8 |
| 方法责任 | buy；replace；derive；clear |
| 守卫 | 同perk拒绝，满槽必须手持合法perk槽 |
| 提交 | 一次完整集合派生HP/speed/额外枪 |
| 取消 | 失ExtraWeapon删slot3及任务 |
| 故障 | 不叠双Speed/Health、不发中间死亡 |
| 清理 | 下一回合DEAD/重连清owned，机器当回合保留 |
| 必需证据等级 | domain；client |

## ReviveService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/17-player-execution.md) |
| 依赖 | LifeStateMachine；RegionGraph；TransactionService |
| 唯一负责动作 | TEAM_REVIVE；RESCUE_START；RESCUE_CANCEL；RESCUE_COMPLETE |
| 输入 | 球形脚距、shift、双向owner、技能/安全点 |
| 方法责任 | claim；cancel；progress；rescue；machine；boundary |
| 守卫 | 2格球无LOS、最先owner、Fast始终6 |
| 提交 | 30/6进度；满HP/60无敌；三路径 |
| 取消 | 正伤害/松shift/掉线清零，取消续bleed |
| 故障 | 无安全点不半复活/半扣费 |
| 清理 | 清owners/尸体/负状态，保留权威ammo |
| 必需证据等级 | domain；adapter；client |

## ChestController

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/16-economy-execution.md) |
| 依赖 | TransactionService；WeaponService；RegionGraph |
| 唯一负责动作 | CHEST_ROLL；CHEST_AWARD；CHEST_CLAIM；CHEST_EXPIRE；CHEST_MIGRATE；MIGRATION_COMPLETE |
| 输入 | 5箱位、8等权池、开奖/期限/迁移状态 |
| 方法责任 | roll；settleAward；claim；expire；migrate |
| 守卫 | owner/3格/ALIVE、award<=now<deadline |
| 提交 | 一次1000，固定奖，80开奖，200领取 |
| 取消 | 付费单跨间歇，结案才迁移20 |
| 故障 | 无槽不消奖、无候选原位，不重抽 |
| 清理 | 终局奖清，过期一次私聊，receipt不重放 |
| 必需证据等级 | domain；adapter；client |

## PowerupController

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/16-economy-execution.md) |
| 依赖 | DamageService；LifeStateMachine；DefinitionCompiler |
| 唯一负责动作 | POWERUP_PICKUP；BUFF_EXPIRE；DROP_EXPIRE |
| 输入 | drop合格回合/第一击杀、触碰快照、buff |
| 方法责任 | create；pickup；expire；refresh |
| 守卫 | 在线ALIVE，事件顺序/UUID首触碰 |
| 提交 | 每合格round至多一次drop；buff刷新不叠 |
| 取消 | Boss回合清地面drop不清已持buff |
| 故障 | DEAD不捡，过期不补奖励 |
| 清理 | 终局地面/持有buff全清 |
| 必需证据等级 | domain；adapter；client |

## TerminalArbiter

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/01-kernel.md) |
| 依赖 | MatchStateMachine；LifeStateMachine |
| 唯一负责动作 | TERMINATE |
| 输入 | 故障/团灭/超时/clear同帧事实 |
| 方法责任 | evaluate；terminate；freezeResult |
| 守卫 | ABORT先、WIPE、TIMEOUT、CLEAR30 |
| 提交 | 一次terminal/七项结果，停止业务 |
| 取消 | WON/LOST+400serviceTick返还，ABORT立即 |
| 故障 | 清理故障不生成第二result |
| 清理 | 保留失败资源owner维护到释放 |
| 必需证据等级 | domain；recovery |

## UiService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/18-presentation-execution.md) |
| 依赖 | LocaleService；NativePlatform |
| 唯一负责动作 | SPECTATOR_TELEPORT；SPECTATOR_SPEED |
| 输入 | 不可变ReadView、layouts/holograms、viewer |
| 方法责任 | inventory；menu；book；HUD；spectate；diff |
| 守卫 | nonce/connection/chunk、实际安全观战点 |
| 提交 | 40槽/4menu/31锚点、标题/ActionBar仲裁 |
| 取消 | 语言/生命变化失效旧view |
| 故障 | 呈现失败desired保留，重建不重复交易 |
| 清理 | 自有板/Tab/ID/床/边界/view全部释放 |
| 必需证据等级 | domain；adapter；client |

## CorpseRenderer

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/06-platform-packets.md) |
| 依赖 | UiService；NativePlatform |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 倒地外观皮肤/装备、viewer已收chunk |
| 方法责任 | spawn；sleep；refresh；destroy |
| 守卫 | 同场48格、downGeneration、实际chunk |
| 提交 | 一具水平fake player+虚拟床/Tab |
| 取消 | 救起/跨回合/离场销毁旧generation |
| 故障 | 包错保留重建，不回滚life |
| 清理 | 床引用最后释放还原live块、不全服show |
| 必需证据等级 | adapter；client |

## EffectService

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/11-effects-runtime.md) |
| 依赖 | NativePlatform；DefinitionCompiler |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 52event/24preset、实际轨迹、visual流 |
| 方法责任 | plan；sample；budget；emit；cancel |
| 守卫 | silent列表、同world听众、强化同效果 |
| 提交 | 160粒子/96包/6声预算、真实路径 |
| 取消 | 旧generation延时失效，终局声音service时钟 |
| 故障 | 装饰失败不改变碰撞/伤害/随机奖 |
| 清理 | 停止ambient/windup，不吞关键销毁包 |
| 必需证据等级 | domain；adapter；client；performance |

## JournalStore

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/08-storage-recovery.md) |
| 依赖 | 无 |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 不可变event、sequence/hash链、单IO队列 |
| 方法责任 | append；fsync；rotate；recover |
| 守卫 | 受控目录、完整行/校验/未知schema拒绝 |
| 提交 | 可验证有序journal，不做异步领域修改 |
| 取消 | 背压暂停simulation，安全leave不等待日志 |
| 故障 | IO故障技术暂停/中止，保留cause |
| 清理 | 默认30天；pending restore/result不得轮转删 |
| 必需证据等级 | domain；recovery |

## ResultStore

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/19-restoration-execution.md) |
| 依赖 | JournalStore |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | immutable terminal、resultId、7stats |
| 方法责任 | commit；load；reconcile |
| 守卫 | 同resultId同payload；ABORT/unranked过滤 |
| 提交 | durable唯一result，不改冻结统计 |
| 取消 | 重复提交无额外wins/deaths |
| 故障 | 同ID异payload拒绝，不覆盖旧结果 |
| 清理 | 未聚合result保留重试 |
| 必需证据等级 | domain；recovery |

## StatsStore

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../12-persistence.md) |
| 依赖 | ResultStore |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | durable result、UUID、难度/排名规则 |
| 方法责任 | aggregate；query；top |
| 守卫 | resultId去重、未知玩家不上网解析 |
| 提交 | 累计7项、各难度最快榜、最多10 |
| 取消 | 异步查询回当前connection，旧view丢弃 |
| 故障 | 聚合失败由result重试，不给虚假排名 |
| 清理 | 统计不因场销毁清，审计可重算 |
| 必需证据等级 | domain；recovery |

## CommandRouter

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../11-operations.md) |
| 依赖 | ArenaManager；UiService；StatsStore |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | /zombies与/z、player/console、权限 |
| 方法责任 | parse；dispatch；complete；admin；internalBook |
| 守卫 | 参数数量/权限、host、book nonce20s |
| 提交 | 类型化intent；查询不变业务状态 |
| 取消 | 安全leave绕限流，旧nonce不能换人 |
| 故障 | 玩家不显示路径/堆栈，admin诊断无凭据 |
| 清理 | 正式包无免费金币/跳关入口 |
| 必需证据等级 | domain；adapter；client |

## ServiceGraph

| 项目 | 合同 |
| --- | --- |
| 详细规范 | [详情](../details/13-service-assembly.md) |
| 依赖 | CommandRouter；EffectService；CorpseRenderer；RoundController；MobFactory；MobController；EnemyCombatService；ShopService；PerkService；ReviveService；ChestController；PowerupController；TerminalArbiter；DoorService；WindowService；ReloadService；ArenaEventLoop |
| 唯一负责动作 | 能力服务，不持命令入口 |
| 输入 | 全部mandatory ports、环境探针、恢复审计 |
| 方法责任 | install；attach；publish；close |
| 守卫 | 全部完成且有效大厅才READY，无test/no-op端口 |
| 提交 | 单场UUID/同life/同loop一次attach、双房隔离 |
| 取消 | stopIngress先，保留恢复监听到资产安全 |
| 故障 | 安装失败逆序回收，单场错误不关其他场 |
| 清理 | resource registry各类别归零或有具体pending责任 |
| 必需证据等级 | domain；adapter；client；performance；recovery |

## 全部动作唯一负责者

| Action | 规范owner |
| --- | --- |
| BLEED_EXPIRE | LifeStateMachine |
| BREAK_BOARD | WindowService |
| BREAK_CANCEL | WindowService |
| BUFF_EXPIRE | PowerupController |
| BUY_ARMOR | ShopService |
| BUY_DOOR | DoorService |
| BUY_PERK | PerkService |
| BUY_WEAPON | ShopService |
| CHEST_AWARD | ChestController |
| CHEST_CLAIM | ChestController |
| CHEST_EXPIRE | ChestController |
| CHEST_MIGRATE | ChestController |
| CHEST_ROLL | ChestController |
| CHILD_EXPIRE | MobController |
| DAMAGE | DamageService |
| DISCONNECT | LifeStateMachine |
| DO_DOWN | LifeStateMachine |
| DROP_EXPIRE | PowerupController |
| FIRE | WeaponService |
| JOIN | ArenaManager |
| LEAVE | ArenaManager |
| MELEE | WeaponService |
| MIGRATION_COMPLETE | ChestController |
| MOB_DEATH | MobController |
| POWERUP_PICKUP | PowerupController |
| POWER_ON | ShopService |
| REFILL | ShopService |
| REJOIN | LifeStateMachine |
| RELOAD | ReloadService |
| RELOAD_COMPLETE | ReloadService |
| REPAIR_CANCEL | WindowService |
| REPAIR_COMPLETE | WindowService |
| REPAIR_START | WindowService |
| RESCUE_CANCEL | ReviveService |
| RESCUE_COMPLETE | ReviveService |
| RESCUE_START | ReviveService |
| RESULT_RETURN | ArenaManager |
| ROUND_CLEAR | RoundController |
| ROUND_START | RoundController |
| SELECT_DIFFICULTY | MatchStateMachine |
| SELECT_SLOT | WeaponService |
| SET_LOCALE | LocaleService |
| SPAWN | MobFactory |
| SPECTATOR_SPEED | UiService |
| SPECTATOR_TELEPORT | UiService |
| START | MatchStateMachine |
| TEAM_AMMO | ShopService |
| TEAM_REVIVE | ReviveService |
| TEAM_WRATH | ShopService |
| TECH_PAUSE | ArenaEventLoop |
| TECH_RESUME | ArenaEventLoop |
| TERMINATE | TerminalArbiter |
| UPGRADE | WeaponService |
| VAULT_BEGIN | MobController |
| VAULT_END | MobController |
| WRATH_RESOLVE | DamageService |


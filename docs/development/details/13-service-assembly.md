# 启动 服务组装与输入路由

本章规定从插件加载到首个比赛tick的调用关系。数值和价格仍以[参数目录](../appendices/catalog.md)为准；流程中的对象是目标接口，不意味着对应Java类已经全部实现。

## 服务装配顺序

Bootstrap在主线程取得插件目录、world container、服务端包版本和ProtocolLib版本，先核对固定服务端版本并注册原状恢复/资产锁，再创建只读DefinitionSource及诊断器。校验平台版本、全部输入指纹、配置schema、模板指纹与既存恢复记录格式后，才允许组装可加入房间。错误分为不可用平台的DISABLED、玩法资料/依赖不可用的RECOVERY_ONLY、缺大厅的SETUP_ONLY和全部玩法服务就绪后的READY，不把三者混为同一个布尔值。

| 层级 | 服务 | 创建所需输入 | 启动后交给谁 |
| --- | --- | --- | --- |
| 进程共享 | DefinitionCompiler、TextCatalog、LocaleService | 只读资源、规范版本 | 各场固定ProfileSnapshot |
| 平台共享 | NativeBinding、PacketFactory、PlayerSnapshotAdapter | 固定v1_8_R3、ProtocolLib、方法探针 | 场次端口与恢复协调器 |
| 文件共享 | 单IO worker、RestoreStore、ResultStore、StatsStore | 受控目录、AtomicJsonStore | 异步不可变完成回执 |
| 世界共享 | WorldTemplateService、BukkitWorldLifecycle | 模板、world container、主线程调度 | 每个match的WorldRef |
| 房间目录 | ArenaManager | 配置、恢复协调器、世界生命周期 | 玩家绑定与新场分配 |
| 场次独有 | 时钟、输入队列、事务、玩家、怪物、波次、门窗、箱子、道具 | matchId、generation、seed、固定profile、WorldRef | ArenaEventLoop |
| 场次投影 | ReadView、UiService、CorpseRenderer、EffectService | 场次registry、显示端口、TextCatalog | 逐viewer输出 |

服务只在装配处连接依赖，业务方法不能从静态全局变量找另一个房间。异步worker持DTO和文件路径，不能持Player、World、Inventory、NMS实体。需要Bukkit查询时先在主线程取得快照，完成回执回主线程再重验generation。

## 启动模式与入口矩阵

| 模式 | 进入条件 | 可执行入口 | 离开条件 |
| --- | --- | --- | --- |
| DISABLED | 固定v1_8_R3不支持，或关键原状存储/资产保护无法建立 | 插件不接受命令；服务器日志说明失败原因 | 修复平台/存储后重新启动；不能强行开场 |
| RECOVERY_ONLY | 原状服务可用，但玩法资料、配置、ProtocolLib、协议探针或恢复审计未就绪 | 既存玩家原状恢复；admin status/validate；可解析有效配置时允许setlobby；leave继续安全恢复 | 全量校验成功且新旧资源无冲突，再原子安装玩法服务 |
| SETUP_ONLY | 玩法前置已通过，大厅未配置/不安全 | status/validate/setlobby与原状恢复；拒绝join/start | 有效大厅提交成功，全部恢复审计及服务图安装成功 |
| READY | 固定依赖和探针全部通过、配置/模板有效、原状审计无错误、完整服务图已安装 | 权限与领域守卫允许的公开命令和玩法 | 关闭先stopIngress；新配置失败保留原快照；关键运行故障由场次暂停/中止而非假可用 |

这些是目标启动模式，当前开发Jar仅有已实现的恢复/编译入口，不能仅因config有效就报告READY。READY赋值在全部必需端口、监听、commands与主循环注册完成之后；任何安装失败逆序释放本次新增资源，保留已工作的原状恢复。

admin reload不重启活动服务：先检查无PREPARING/COUNTDOWN/ROUND_ACTIVE/INTERMISSION/TECHNICAL_PAUSE及尚占用资源的结果期，禁止新reservation；空WAITING房间也要明确退休其旧世界/显示后才使用新快照建立新场。解析、模板/hash、schema、文本、依赖和引用全部通过后一次swap profile引用；失败恢复接入且旧配置/定义保持不变。既存restore记录不属于可被reload清空的资源。

## 一个房间与一个场次

arenaId是配置房间名；matchId是本次比赛UUID。上一局的DISPOSING不能因房间再次WAITING而重新激活。只有上一局资源释放或明确隔离、玩家恢复完成、并发容量释放后，才创建该房间下一局的matchId。玩家reservation与房间席位是独立表：快照持久化中的席位占名额但不算ready。

世界状态为COPYING、REGISTERING、PRELOADING、READY、DISPOSING或FAILED的内部资源阶段；它不替代ArenaState。PREPARING在世界READY、资源验证和服务组装完成后才转WAITING。入场者保持外部资产保护，不能在复制中的目录中传送。

## 入场调用序列

1. ArenaManager验证UUID未绑定其他场、无未完成返还、房间可加入并预留席位；生成restoreId与连接generation。
2. PlayerSnapshotAdapter在主线程完整捕获原状；RestoreStore异步持久化。捕获之后到入场提交之前启用资产锁，防止原物品发生交易而让旧快照覆盖新资产。
3. durable回执回主线程，检查席位、restoreId、玩家连接、matchId/generation及房间阶段。失效则释放预留，按原状恢复协议结束保护；不能把旧回执当新连接入场成功。
4. 在完整世界READY后传到固定等待位置，应用候场库存、ADVENTURE、食物、HUD和教学显示；所有成功才提交ARENA_BOUND。
5. 记录joinOrder和ready。四人ready触发自动倒数；房主手动开始要求全部当前成员ready。候场显示失败可重建，入场资产失败则锁定恢复，不让未保存原状者开局。

同场临时掉线的重入调用REJOIN并沿用原restoreId，直接DEAD、清技能，不能重新捕获模式库存。新玩家尝试加入正在战斗的房间拒绝；原成员主动永久离开后也拒绝重入旧局。

## 输入事件到领域命令

监听器只完成范围拦截、平台值读取、输入归一、原版路径取消和入队。执行守卫由服务在对应阶段重新检查，不能以监听当时的ALIVE代替执行时生命状态。协议线程到主线程仅传UUID、实体ID和动作；主线程解析实际世界、眼坐标、槽位、实体registry。

| 原始输入 | 解析规则 | 领域去向 |
| --- | --- | --- |
| 右键真实门块 | 精确BlockPos反查DoorId | BUY_DOOR |
| 右键墙枪/技能/机器块或自有图标 | 固定InteractionId，完整距离/区域重验 | BUY_WEAPON、BUY_PERK或开菜单 |
| 右键活动双箱 | 两箱块集合反查唯一site；中心为两块中心平均 | CHEST_ROLL或CHEST_CLAIM |
| 持枪右键非交互目标 | 实际WeaponInstanceId、眼坐标/视角 | FIRE；空弹归RELOAD |
| 持枪左键 | 不执行vanilla攻击 | RELOAD |
| 持近战挥击/攻击实体 | sourceEventId合并，服务端射线选目标 | MELEE |
| 潜行切换/位置变化 | 先最近可救目标，再合法修窗；owner按输入序号 | RESCUE_START/CANCEL或REPAIR_START/CANCEL |
| 菜单点击 | Holder、viewer、nonce、rawSlot及revision | 对应业务命令；关闭为显示动作 |
| Quit/Kick/leave | 安全队列，不能被普通限流丢弃 | DISCONNECT/LEAVE |
| 未登记实体/方块 | 不创建隐藏商店入口 | 无业务动作 |

同次右键命中交互点时先处理该交互，不再同时开枪。交互失败显示其原因，不回退为一发子弹；否则余额不足点击箱子会意外攻击。平台不能根据物品名称、标牌文字或GUI标题识别业务身份。

## 主循环与异步完成

一个Bukkit主循环每serviceTick读取所有房间，每房间至多调用一次loop；顺序按arenaId稳定。技术暂停仅处理安全控制、故障重试和必要显示，不推进simulationTick。输入和异步完成分别排队，完成回执仅能在安全入口改变资源/恢复阶段，不能在P6中途插入支付。

每个命令的阶段、时钟、失效令牌和资源影响见[执行路由](../contracts/execution-routing.json)。DAMAGE、DO_DOWN、MOB_DEATH是调用者当前阶段内的同步子操作，不能推到下一tick造成击杀后仍攻击或团灭后仍付款。

## 战斗领域的具体组装

ArenaCombatServices实现ArenaEventLoop.Services并持有MobLifecycleService、WeaponCombatService、EnemyCombatService、MobAiService及同一个WindowService。构造器要求场次UUID、固定profile/seed、同一LifeStateMachine、真实碰撞端口、窗服务、原生/显示Port及其余玩法Services；attach只允许一次，且必须是使用此Services实例、同match与同life的Loop，不能绑定另一房间。

roundStarted建立本轮不可变属性阶段并重置修窗本轮cap；spawner使用生命周期的真正注册结果，primaryRemoved只通知当前RoundScheduler。P4过期非周期状态，P5类型化fire/reload入口要求实际阶段；P6固定AI/拆板→其他登记领域法术→合格周期召唤预留→敌弹/玩家模式火→武器延迟弹/DoT。P7救援/bleed后由同窗服务完成修窗；P8处理子怪尝试与过期；P9从同一生命周期读取子怪/预留，将敌弹、武器弹体/未发burst及其他正式独立伤害任务相加。remaining.combat不得再执行相同AI/敌弹；remaining.repair不得再运行相同窗进度。

Port的actorGuard仍必须补充真实游戏模式、同世界、菜单和动作等平台守卫；ready不能靠领域组装单独满足。原生生成、安全窗口/子怪点、AI/敌弹、经济/箱子/道具、显示与持久化端口均仍须真实实现，不能用测试端口开放游戏。该组装目前只证明完整领域交接已进入代码。

每次命中同步完成生命与金币，致死由生命周期预留/移除并清该目标状态，再记录不可变HitEvent；实际正伤害更新怪物进展参考。敌方正伤害由同life同步撤救援/倒地，撤修窗并登记EnemyDamageEvent。P10按match/事件流类型/sequence消费已提交mob/hit/enemy事件；部分投影失败保留该批，下帧重投，消费者幂等，不能再执行伤害。终局先清武器/敌弹/模式火/AI任务和窗owner，再尝试所有native生命周期对象并调用其余服务清理；一个模块异常不能跳过另一个模块，失败资源保留到成功回收。

## 所有权与关闭

实际经济层ArenaEconomyServices持有同场ShopService、TeamMachineService、ChestController和PowerupController，并要求构造时提供全部Port、种子与Publisher；attach还核对其确为ArenaCombatServices的remaining，并显式将Powerup权威绑定到战斗金币/InstaKill及修窗。P3初始化道具回合与Boss清理，P4处理道具/Buff到期，P5公开shop/team/chest入口，P6执行机器延迟法术，P8执行箱子动画/迁移与道具落位/拾取，P9将roundCleared交给箱子，migrationComplete必须同时满足箱子及其余世界条件。P10通过publishEconomy消费四个独立事件流，按match/stream/sequence去重并成功后确认；这个名称与战斗Port.publish分开，避免Java泛型擦除冲突。过期私聊通过箱子Port在P10单独重试；终局关闭购买/道具并保留未确认事件，disposeWorld先检查四流均已确认。真实商品监听、模型/菜单/声音粒子及日志端口仍须完成后才能开放READY。

进程服务关闭前先拒绝新join/reload；场次置终局并增加generation；取消有伤害任务；保留必要恢复监听直到在线资产返还结束；清逐viewer资源；传出玩家；卸载世界；停止异步接入。IO有界等待和恢复未完成记录遵守[存储细则](08-storage-recovery.md)。单个房间失败不能关闭其他房间的世界或清空其输入队列。

服务装配失败要逆序关闭已创建资源并保留原异常cause。无权删除的目录只隔离记录；文件清理失败不是把场次标DISPOSED并释放一切引用的理由。


## 原地图模型预加载校验与标签去重边界

D70新增ArchiveModelContent、ArchiveModelPreparation和BukkitArchiveModels，挂接BukkitWorldLifecycle的WorldInit/预加载READY前置。目录和实际region数据均为148个盔甲架+1幅画；所有盔甲架无CustomName，因此当前待去重文本标签为0。32条nearest interaction注释只是空间关联，不能据此删除技能机器、团队机器等装饰。所有原目录NBT深复制保存，无修改模板/region/方块或清空饰物装备。

只有目录中明确关联真实interaction、有非空可见名称、NoGravity/Invisible/Marker、无arms及空五装备的文本角色可列入清理；有装备的命名雕像仍保留。Port只针对原owned world中确切UUID/type/name/位置/flags/当前空装备对象删除，确认不再valid后才记录完成；清理前检查整批，清理后核对其余装饰，失败/缺失/变化/跨世界/重复UUID/未确认不能READY。

预加载期间生成守卫从“允许所有ARMOR_STAND”改为确切目录对象的UUID/type/name/flags和原初位置；NativeMob显式allowSpawn lease仍独立。WorldInit先绑定审核并关闭默认出生区加载，全部81必需chunk加载后执行实际模型检查再READY，audit重入期间拒绝未授权生成。147个NoGravity模型要求保持初始位置；目录中唯一正常重力marker及painting在加载后允许原生行为，不强制旧Pos，但初始admit仍需精确Pos。CraftArmorStand.hasGravity与native NoGravity的反向关系已对固定源码核对。

对确切目录装饰增加伤害、装备操纵和挂画破坏取消，其他world不处理，原生怪物/虚拟显示不因此获得装饰身份。实际Bukkit getter/事件/实体加载与物理未运行，尤其原生1.8装备兼容和painting/正常重力marker仍需真实环境检查；审核不能冒充客户端地图验收。

ArchiveModelPreparationTest13项通过：实际目录全部保留、32注释不删、UUID/NBT不可变、生成身份/flags/pose、缺失/未知/变化、精确label/带装备statue、清理拒绝/误伤、移动marker、线程/重入及加载后新增装备拒绝。额外只读测试解析实际四个region文件共256chunk的native NBT，核对149实体UUID/Pos/flags并确认文件字节未变。这个测试没有构造World/Entity/MinecraftServer/玩家连接或启动游戏。完整场次Factory、Native加载和客户端验收继续进行。


## 已提交战斗效果的消费者绑定（D72/D73）

完整Factory在SERVICE构造同场ArenaEffectScene、ArenaWeaponEffects、ArenaMobEffects并分别attach到ArenaCombatServices，READY之前检查两个消费者均已安装。native emitterCurrent先检查当前world/场次，再由实际桥的owns验证对应不可变request；请求数值相同的重建对象没有source身份。Legacy trace/skill callback仅诊断，不能另开第二条声音粒子路径。场景remaining.publish保证在两桥发布之后运行，原生settle及终局回收继续共享ProtocolPacketOutput责任边界。

效果和日志的独立前缀分别确认。效果消费者失败但日志成功时，下一tick保留的视觉会过期丢弃并确认；不会重放伤害/付款。已安装消费者的任一前缀/技能记录未确认，disposeWorld返回false。完整工厂、房间/实际input/player平台、其他业务效果绑定与真实声音隔离尚未安装，不能仅凭这些消费者开放半套玩法。


## 房间目录与持久化入场交接的实现（D74）

ArenaManager已拥有启用房间目录、maxConcurrentArenas限制、场次/world唯一身份、房间递增generation、按arenaId排序的逐场tick，以及UUID到确切Ticket的唯一绑定。install要求全新WAITING/SERVICE、空roster/life、同一固定profile和Factory的真实资源就绪证明；不能用“资料编译通过”当场次Factory已安装。当前原生Factory尚未实现，此目录没有在ZombiesPlugin开放房间。

join先检查连接代际、恢复完成资格、管理员指定房间或自动匹配最多占位/arenaId平手选择、房间阶段与真实资源；然后ArenaEventLoop.reserveIngress把到达顺序登记到真实roster，ready=false。四个未保存完原状者就占满四席，但life没有成员，manual start返回NOT_READY，也不触发自动倒数。不得等异步保存完才占位，或让晚回执抢走房主顺序。

RestoreCoordinator在SNAPSHOT_DURABLE后调用stageIngress：重验Ticket、match/room/generation/connection和WAITING，在原状资产锁scope内调用Factory候场投影，得到同UUID的PlayerSession。此时只是STAGED，life尚未注册。只有ARENA_BOUND持久化后的ENTERED确切Ticket回执提交registerReady；拒绝旧Ticket/连接，重复成功回执不能使已离线原成员永久退出。LifeStateMachine.addOrdered按reserved roster保持正式出生顺序，不以回执完成先后排序。

离场先撤false预留或实际roster，记录RETURNING，保留目录席位与UUID绑定，直到RESTORED/有效NO_RECORD确认；不能在此期间再入另一房间。部分候场投影失败也走受保护返还。returnOriginal调用前标记已派发，防止同步BUSY回执递归进入；BUSY/派发失败在下一tick重试，不重复捕获原状。原状恢复已有快照所有权/CAS和恢复重试，不由目录另造存储副本。

活动局READY掉线由真实loop.disconnect同步标DEAD，Ticket OFFLINE；等新连接恢复同restoreId，再在原锁scope内投影DEAD，REBOUND_DEAD才更新连接并执行loop.reconnect清技能。旧Quit忽略，候场掉线永久返还。DEAD投影途中再次掉线保留OFFLINE资格，下次仍DEAD、不再捕获；终局或永久离场拒绝同局恢复。后台完成返还的离线成员解除目录绑定，不能因迟来ENTERED回执复活。

普通胜败按采用结果显示delay到期才请求原状；returnPlayers(match)要所有目录成员已恢复释放才返回true。retire额外要求loop DISPOSED且Factory证实原生world/显示等资源释放，才可同arenaId下一场。关闭先禁接入/abort各loop，并执行一次终局清理，再派发全部原状返还；清理失败仍由原资源权威保留，不能让取消主循环跳过清理。

BukkitArenaDirectory实现现有Gameplay恢复桥，Factory端口必须提供真实候场/DEAD/owned显示释放/世界和完整资源证明，不能生产返回成功空实现。BukkitRecoveryManager增加确切在线handle/generation解析与assetGate供同平台组装；recovered现转发全部结果，初次ENTERED由捕获Ticket的回调单独提交，返还确认可以结束房间绑定。适配目前仅编译，未运行Bukkit Player/世界或客户端。

ArenaAdmissionTest12项使用实际ArenaManager、ArenaEventLoop、LifeStateMachine、RestoreCoordinator、PlayerRestoreStore及临时文件/可控异步队列；物理/候场与原状应用为明确测试端口。验证四席预留、快照/绑定durable边界、逆序回执、入场中leave、部分投影失败、旧Ticket/代际、同原状DEAD重连与中途再断线、返还派发失败、双房间稳定tick与并发限制、结果延迟/原生释放分离。完整Factory、真实世界分配/玩家投影/input/commands和进程安装继续实现，不把这些测试当可玩房间证明。


D75增加真实玩家桥装配要求：完整Factory给ArenaEventLoop.Services.capturePlayers连接同场ArenaPlayerBridge.capture，resourcesReady包含实际player synchronization；候场和DEAD重绑从Directory调用，P3安全出生/首次姿态和P10生命/库存从同桥输出。BukkitArenaPlayers必须绑定READY原世界、完整UI/frame源及既有recovery；合法观战传送/速度用它的NativeOperations。返还时确认旧显示/网络责任后，按ownedConnection释放物理记录，再让原状adapter覆盖玩家资产；不能以新登录generation误删或遗漏旧绑定。当前此平台类仅编译，完整Factory和进程安装仍待实现。


D76提供BukkitCombatPort实际组装顺序：READY世界/regions/nativeMobs/UI→native combat port（不含loop/player）→经济/combat/loop及领域attach→BukkitArenaPlayers/ArenaPlayerBridge attach→native combat attach exact loop/combat/economy/players。它的P10 Output必须对实际业务事件和已结算trace做幂等日志/显示，pending不得被关闭越过；射击/蓄力已有独立效果消费者，不从legacy trace重发。原生经济端口、完整Factory、输入/命令、敌弹和hurt反馈及进程安装继续实现，不能以端口已编译代替READY。

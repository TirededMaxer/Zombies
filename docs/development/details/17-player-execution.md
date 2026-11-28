# 玩家生命 救援与尸体交接

原玩家资产、模式PlayerSession和CorpseState是三份不同状态。原资产只用于离场返还；loadout/技能/金币是模式权威；尸体只保存倒地外观。不能在救起时用尸体快照覆盖被团队补弹更新的loadout。

## 生命与连接组合

| 模式状态 | 玩家连接 | 是否可受敌伤 | 是否可救人/购买 | 是否可被复活 |
| --- | --- | --- | --- | --- |
| ALIVE | 在线有效 | 过无敌/冷却守卫后可以 | 通过动作守卫可以 | 不作为复活目标 |
| DOWNED | 在线有效 | 不可以 | 不可以 | 单人救援、团队机器、回合边界 |
| DEAD | 在线有效 | 不可以 | 仅观战工具 | 团队机器、回合边界 |
| DEAD | 暂离线且可重入 | 不可以 | 不可以 | 离线不复活；重连先DEAD |
| DEAD | 永久离场 | 不可以 | 不可以 | 原场不再复活/重入 |

离线不新增OFFLINE生命枚举；connected与present/rejoinEligible单独记录。断线ALIVE或DOWNED转完全死亡并记一次Deaths；已DEAD再断线不重复计数。同场重连清owned技能，维持DEAD；如果原场已终局则返还外部原状。

## 正伤害到倒地

玩家DamageIntent先检查同场模式来源、ALIVE、60tick无敌、10tick受击冷却；合法伤害经过护甲一次、扣HP并更新lastPositiveDamageTick和tookPositiveDamage。0、取消、无敌和冷却拒绝不取消救援、不重置回血时间。

致死时本调用同步提交DOWNED：固定downAnchor脚/yaw与downGeneration，HP用于维持真实实体不vanilla死亡，bleed=500，owned技能不销毁；保存手持/四件装备皮肤外观；取消该玩家的reload/burst、菜单、修窗、本人救援及被其持有的目标锁；清火/落距；登记尸体并发倒地事件。真人隐藏和空栏是投影，真实Player不能被杀成重生屏。

同tick重复致死只能返回无效目标，不重置500tick或复制尸体。倒地发生tick不扣bleed，之后无owner才每模拟tick减1。最后在线ALIVE转DOWNED时终局仲裁先于排队机器和救援完成；不能以手速补一次购买回退团灭。

## 救援尝试与归属

尝试只由进入潜行或已潜行跨入2格球触发。计算救援者当前脚到目标固定倒地脚平方<=4，包含垂直分量、不查墙或朝向；目标必须同场在线DOWNED，救援者在线ALIVE且本tick无正伤害。多个可救目标选最近，平手目标UUID；同目标最先有效inputSequence取得owner，平手救援者UUID。

owner是双向索引rescuer->target及target->rescuer，同一事务写两者。取得锁取消该救援者reload和未提交修窗，progress初0、当前有效tick计1；普通30/Fast6。失败尝试不改原有owner。旁观潜行者不会自动接替，取消后必须新的潜行/跨入尝试。

## 持续验证与取消

P7用当前连接/位置/潜行/生命和generation重验；不能只依赖PlayerMoveEvent漏报。持续有效owner时完全暂停bleed，取消进度清零并解除两端索引，取消tick继续倒计时，除最初倒地tick外。

| 原因 | 清进度 | 恢复bleed | 额外反馈 |
| --- | --- | --- | --- |
| 松潜行或平方距>4 | 是 | 当tick恢复 | 更新ActionBar，无声音 |
| 实际正伤害 | 是 | 当tick恢复 | 当tick不得立即再救 |
| owner倒地/死亡/掉线/永久离开 | 是 | 当tick恢复 | 清双向锁 |
| owner成功攻击/装填/购买/领取 | 是 | 当tick恢复 | action_changed；失败购买不取消 |
| target被机器救起/边界复活/完全死亡 | 是 | 不再对该非DOWNED扣 | 清尸体/提示按新状态 |
| 技术暂停 | 否 | 冻结 | 恢复前先重验 |
| 场次终局 | 是 | 停止全部玩法 | 无未来救起回调 |

目标bleed=1但owner仍有效时先完成救援，可成功；owner被P6伤害取消则P7减到0完全死亡。Fast Revive没有临时失效、重复倒地惩罚或多人加速。

## 三条复活共用提交

RevivePlan包含path、target/downGeneration、保留技能集合、目的地、满血值、免疫期限与尸体资源列表。先验证空间/资格和所有目标，再提交life=ALIVE、effective派生、HP=maxHP、immunityEnd=T+60、lastPositiveDamage=T、清负状态和锁，最后投影库存/真实可见性。60tick无敌为[T,T+60)，T+60可伤。

单人救援在原downAnchor/yaw，阻塞才使用固定安全搜索，保留owned/装备/武器等级/当前弹药；给owner人工救援统计+1。团队机器在买家购买脚点/yaw，可多个目标同点，保留本回合owned，不加人工救援统计。回合边界在线DOWNED保留owned，DEAD先清owned再在线复活，离线DEAD也清owned但不生成ALIVE。

完全死亡在本回合只停effective，owned留着可被机器恢复；下一回合或重连才清。失Extra Health与Extra Weapon由最终集合派生，不触发第二次死亡；slot3删除且其他槽/护甲/金币/等级/弹药不变。不存在床、原生respawn、重连直接活或其他第四复活路线。

## 完全死亡和观战

bleed到0原子标DEAD、Deaths+1、停回血/伤害/装填、owned保留本回合、尸体保留。线上真人采用受保护ADVENTURE飞行，装备不可见，工具栏指南针/设置/再次游玩/返回大厅；观战工具不与loadout共用槽实体。

传送点击重验目标在线ALIVE和安全点，不改变本人的DEAD。速度设置只改观战flySpeed，复活/返还按目标状态恢复。观战不能碰撞修窗、买机器、当怪物目标、拾道具、压力板开关或刷金币。永久leave撤销旧场rejoin资格，完成外部资产恢复后才能加入新场。

## 尸体与真人交接

CorpseState键为playerUUID/downGeneration，姿态与装备在倒地捕获，期间不追随玩家观战位置。创建独立fake UUID/entityId、皮肤、持物及四件装备；床只发viewer虚拟块。48格内同场有目标chunk的viewer创建，离范围销毁，再进入按generation重建。

DOWNED和完全DEAD保留同一具，不因重连补第二具。复活先清尸体、假Tab、床引用和个人红屏，再恢复真人/装备显示；所有清理包失败可下次重建，不能回滚ALIVE。下回合与终局删除所有应清尸体；回调带旧downGeneration不得毁新倒地尸体。

真人隐藏记录入场canSee及本插件实际hide的viewer关系，退出只逆转自己造成的隐藏。未知第三方同时间vanish是集成冲突，需隔离验证，不能用全服showPlayer重置所有插件状态。本人倒地只锁脚、允许转头，不把真实玩家睡床导致全局睡眠行为。


## 真实玩家平台交接实现（D75）

ArenaEventLoop.Services新增必需capturePlayers，P1安全队列之后、资源/团灭/开局边界之前调用，同场combat/economy组装向remaining转交。ArenaPlayerBridge绑定同loop/world/RegionGraph/实际碰撞端口，采集只读取位置/头部视角/潜行，HP、技能和背包仍是领域权威；不从原生物品名称或当前原生HP还原玩法。

stageWaiting要求SERVICE和实际reservation Ticket，原状durable调用scope内用真实body宽高在首个采用出生位安全查询，先原生候场和WAITING栏，再由已有ARENA_BOUND回执注册ready。formal spawn query保持reserved joinOrder，离线/永久离场座位仍占索引，不能让其他成员换位。P3首次正式投影使用采用yaw/pitch，现有loop继续负责初始刀/手枪、金币/技能清零；本桥不另结算开局。安全回退避开本次已经分配的出生点，半径使用身体宽度乘sqrt(2)，避免多人回退到同一位置。

不可变Projection保存玩家/match/world/connection、life/downGeneration、脚/视角、当前max/HP/walkSpeed/战斗火剩余和初始/候场/传送/固定/飞行标记。life/代际改变、重连或失败的原生/库存写入保留debt；拥有可用安全领域脚点的局部移动恢复标记relocation并阻止本人的普通操作。原生传送和库存成功前，P1不得以旧身体位置覆盖新的复活坐标。Factory resourcesReady必须包含synchronizedPlayers，缺失sample或待写debt进入实际技术暂停。P10尝试所有成员并汇总失败，不能因一人写失败跳过他人，失败责任保留；这是实际native写入边界，不是客户端确认。

DOWNED固定downAnchor、HP1、空显示栏，允许转头但corpse downYaw不变；loadout/技能/弹药不清。ALIVE复活按当前领域满血、技能移速和提交位置投影。技术暂停固定ALIVE脚、保留仍在潜行的输入，不取消owner或推进bleed/救援；恢复后现有P7持续重验。DEAD用ADVENTURE飞行/工具栏，采集观战camera不移动downAnchor、不产生复活；范围内飞行不要求每一步脚下有支撑。离地图或ALIVE进入未开区域，用最后真实安全点和已开区碰撞查询回收。倒地或暂停若原生位置被移走，持续重新固定。

同场DEAD重绑只在SERVICE/活动旧成员和原状锁scope内投影；可以安全回收旧camera，但不改离线life/连接。REBOUND_DEAD才由已有loop.reconnect提交；之后P1接收已确认原生camera，保留同一尸体和死亡统计，没有第四复活入口。

BukkitArenaPlayers直接使用固定CraftPlayer/EntityPlayer宽高与精确live handle/generation，loaded chunk传送后检查同世界/位置/视角，变更被hook改写即失败。首次入场/重绑必须有该UUID原状mutation scope。生命属性与移动modifier清理、ADVENTURE、关闭health scaling、absorption0、current20/30HP/一次Speed增量、饥饿/饱和20、XP0/air300及战斗火期限均有代码；vanilla环境/攻击/回血不结算领域伤害。倒地与暂停锁脚、DEAD飞行，默认flySpeed读取菜单speed1，后续菜单选择不被每tick重置，复活复位默认。

监听仅作用本port持有的确切连接：取消原生伤害/攻击、回血、饥饿、外部模式/飞行和传送。本人Move锁脚保留目标yaw/pitch；原生写入以同UUID同步scope放行，不向其他玩家开放。BukkitSpectatorMenuPort的合法传送/速度及回滚改用此owner提供的NativeOperations，避免保护监听拦掉自己的动作。owns同时核对当前frame/世界/场次/代际，ownedConnection供新连接返还旧原状时准确释放旧物理绑定；关闭不能越过未释放绑定。

ArenaPlayerBridgeTest12项运行真实P1/P6/P10和生命/经济服务，native body/pose/apply/UI为明确测试端口，候场阶段使用实际reservation和采用地板形状；durable文件边界另由ArenaAdmissionTest取证。验证新脚坐标不被旧sample覆盖、失败隔离/暂停、倒地外观与头视角、有效技能/火期限、观战工具/camera、救援暂停、缺样本取消普通射击、越界回收、离线座位和DEAD重绑。没有创建真实World/Player/server或运行客户端；原生事件/传送/UI/碰撞隔离仍需获准环境验证。

完整native Factory已把本桥stageWaiting/stageDead、P1 capture、P3 spawn/roundStarted、P10 publish和恢复release接入同场资源图。P3先为所有应投影成员保留状态，再逐人尝试原生写入并汇总失败；一人失败不跳过其他成员，未确认状态保留debt。2026-10-11隔离Spigot运行确认四个实际开局位置与采用坐标一致，旧候场位置不再覆盖新出生位置；完整通关和实际客户端验收仍未结束。

原生采样额外检查活人身体是否穿入实际方块碰撞箱；若区块到达延迟等导致站在方块内部，回到最近已验证安全脚点。此检查不要求落地支撑，正常跳跃和落台继续采样；倒地与观战仍按各自锁定/飞行规则。只在穿块、危险块、越界或进入未开区域时触发恢复，不能以“未落地”作为传回理由。

2026-10-12原生贴墙边界：StandingSpace对实体身体与实体方块相交使用1e-7格接触容差，兼容1.8原生0.6F身宽与客户端0.6D坐标的浮点差。容差只影响实体方块接触判定，危险方块、区块可用性、区域归属和地板支撑仍使用原守卫；超过容差的实际穿入继续触发恢复。旧构建在旅馆购买路线重复暂停/恢复，不能把旧运行记为完整后期验收；相关SpatialAndDoorTest既有危险/闭区场景补入贴墙与实际穿入检查，和ArenaPlayerBridgeTest合计22项通过。

同次修正区分局部位置纠正与原生失败：P1已选定安全领域脚点的越界/穿块恢复只标记该玩家relocation，清潜行并取消救援；不因此暂停全场。该连接poseCurrent在P10原生传送与库存确认前为false，普通输入、射击、购买与拾取被拒绝。其他玩家继续正常回合；P10写入失败仍保留debt，下一P1使全场进入原有技术暂停，缺失sample同样保留全场保护。BukkitArenaPlayers.owns继续仅表示连接/世界资源归属，poseCurrent单独表示操作资格，不以临时位置债务撤销入场、尸体或资产归属。既有ArenaPlayerBridge越界场景验证纠正期间本人未就绪、另一玩家成功射击、P10后本人就绪且ROUND_ACTIVE，相关两套共22项通过。

局部恢复不提供免伤：原生敌方目标保持在线ALIVE资格；原生传送尚未确认时，敌弹/近战使用已选择的安全领域脚点和实际站立尺寸构造身体。武器输入资格单独检查poseCurrent，不再通过撤销敌方目标资格阻止射击。

## 2026-10-12 倒地固定外部视角

原服Cast录像PKyKkfOET1w在805.893秒可见本地BrickBuilderMC为REVIVE、热栏清空并从外部看到身体；sumo录像aFTTTe-unmc在769.679/771.835秒出现坐骑离开提示及空栏。它们支持视角与身体分离，但不能证明服务器修改了客户端F5设置或所有年代使用同一种内部实现。2024官方论坛5732387也明确区分倒地不能移动、完全死亡才可移动。

采用设计：DOWNED仍为被锁定的ADVENTURE实体，救援球中心仍为downAnchor；只向本人发送不可见、无碰撞、未加入World或tracker的固定座位，将客户端本人的实体附着其上，Camera保持本人。原版1.8.9切到其他实体镜头时不发送PlayerSP转头数据，因此不能依靠外部Camera实体跟随输入。虚拟座位不会成为服务端玩家的真实坐骑，服务端脚点和救援中心不变。

观察点按原倒地yaw向后3格、脚点上2格建立；从身体中心射线遇实体方块则退到表面内侧0.2格，防止穿墙视角。具体距离为项目设计参数，不能称原服精确取证值。Marker坐骑高度为零，玩家乘坐偏移-0.35和眼高1.62，座位Y设为观察点Y-1.27。座位朝向固定，不随转头旋转。客户端保留本人正常鼠标输入，yaw可绕转、pitch保留原生-90至90度完整范围；禁止行走/跳跃/飞行/传送及攻击。真人隐藏继续使用既有可恢复的self visibility overlay，不改原生永久隐身状态。

座位由连接代次+死亡代次拥有，重入新倒地先退休旧座位；救援/机器/回合复活、完全死亡、退出与房间返还均先解除虚拟乘坐、Camera(realPlayer)、销毁虚拟座位，再执行生命转换传送；断线仅退休旧连接缓存。不得更改客户端全局F5选项，不需要客户端模组。尸体固定downYaw和冻结装备，不能随观察方向旋转；完全死亡恢复已有自由观战与四工具规则。


2026-10-12已撤销原生连接：BukkitArenaPlayers.connected同时要求当前Viewer Frame；capture、roundStarted与publish跳过已撤销port连接，允许正常Quit在下一tick更新生命权威。不会把连接撤销到Quit之间的短窗口当成采样/背包故障或全场暂停；仍有效Frame的真正sample异常保留原安全处理。ArenaPlayerBridgeTest原有贴墙/安全回退场景补入撤销连接后健康玩家继续正常开枪与投影的核对，12项通过。


空枪的原生库存兼容：Spigot右键包处理会在交互事件后清除count=0栈。当前同连接库存投影中amount=0且kind=WEAPON的槽位允许实际null，下一P10重新投影图标；其他物品或非空枪仍核对完整原生栈。射击/装填继续校验连接、选中枪位和WeaponInstance身份，弹药只读领域权威。

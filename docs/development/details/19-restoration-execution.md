# 原状快照 恢复协调与文件交接

玩家入场原状是关键资产。每个UUID最多一份活动restoreId，每份快照完整覆盖36槽、4护甲及[字段字典](../appendices/runtime-models.md)规定的全部属性；战斗日志或模式loadout不能代替原状文件。

## 捕获时点与资产锁

主线程捕获前关掉原容器，将cursor item放回其正确原状语义：首次入场要求无正在拖拽/未归属cursor物品，无法安全归属时拒绝入场，不能丢cursor。捕获后到durable确认期间锁库存/交易/丢弃/拾取/外部传送等资产变化，并保留原状，不先清包；离线回执失效走完整恢复检查。

入场捕获的原位置必须是已有外部世界，不接受本插件比赛世界作为外部归还来源。先验证玩家仍活且在合法可入场状态，再捕获属性；外部正在死亡/重生或其他插件恢复事务中的玩家拒绝入场，不用HP0原状创建新的合法游戏玩家。

## 完整ItemNBT

ItemSnapshot包含legacyMaterial/id/data/amount/damage、压缩二进制NBT base64及SHA。实际还原以完整NBT为真相，辅助字段只用于诊断与交叉校验；未知原始tag不能丢掉。Bukkit普通ItemMeta转换可能无法表达任意tag，适配器必须选完整NMS clone与mirror路径，并以带自定义compound/list/字节数组的fixture证明往返。

读取base64检查大小、hash和NBT根类型，再构造item；损坏关键物品拒绝解除保护，不能用AIR替换并写RESTORED。快照中的null保持空槽，序号固定不压缩；armor数组顺序在capture和restore一致并通过四件不同物品fixture核对。不可把复制同一ItemStack引用放进多个槽。

## 属性和效果恢复顺序

1. 确定原WorldRef或已验证大厅安全点，保持restore lock，停止模式任务并清自有显示。
2. 在全部ItemNBT/属性/效果计划通过预检后，保持锁先传到外部安全点并检查仍在线/活着；WorldChanged同步回调结束后再清模式药水/属性修正/火状态，恢复原游戏模式和飞行资格。这样其他插件的跨世界回调不会覆盖已恢复字段。
3. 恢复原生基础属性及必要modifier快照，再恢复原药水type、amplifier、duration、ambient和显示标记，最后再次覆盖完整属性，保留药水重建可能改写的同UUID modifier的原Saved标记。maxHP辅助值用于核验，不能把含Health Boost的有效maxHP设为base后再叠同药水。
4. setContents与setArmorContents覆盖，恢复heldSlot、food/saturation、exp/level/totalExp、walk/flySpeed、flying、absorption、HP、fire/fall、空气/原生受伤窗口和原velocity；原朝向在安全传送中恢复，先maxHP后HP clamp。
5. 恢复计分板和本插件造成的隐藏关系，真实worldborder；移除自有nonce/假实体/库存标记。
6. 保存实际playerdata，确认关键原状确实已写，异步持久RESTORED_DURABLE后才解除保护并标RELEASED。

属性modifier应以固定版本原生AttributeMap的完整NBT快照保存，modifier UUID/type/value不靠通用maxHP数字猜回；这份opaque对象属于原状扩展字段，不属于玩法技能。原效果在比赛期间冻结剩余duration，返还按捕获值重建，不能让原外部效果在后台继续消耗再同时还原旧库存。

## playerdata保存的成功条件

Bukkit saveData的返回不是成功证明。平台调用后读取玩家实际playerdata文件，对Inventory、SelectedItemSlot、Attributes、HP、food、XP、效果、模式/能力和World/Pos等关键子树核验，使用NBT语义比较而非压缩文件byte相等。字段名/类型与固定版本原生fixture绑定；未知项保留，不推测现代NBT名称。

在线NMS数据也再次核对关键集合，确保其他插件没有在恢复锁中直接改API。保存失败、playerdata没有更新或关键项不匹配，记录PLAYERDATA_SAVED未完成，保持保护并重试；不伪写RESTORED。原位置无法用时记录实际fallback并核验合法fallback位置，不以位置有差异否认完整资产返还。

playerdata核验只能比较在保存瞬间稳定的字段；药水duration、fireTicks等随引擎流逝应在同一受控capture/save批次产生expected快照，不能隔几tick拿初始值生硬比。字段差异记录pointer和摘要，默认诊断不打印全ItemNBT。

## 恢复状态与崩溃窗口

| 最后持久状态 | 重启/Join操作 | 禁止操作 |
| --- | --- | --- |
| SNAPSHOT_PREPARING | 未有有效原状不得改包；释放未commit席位 | 从模式库存补造原状 |
| SNAPSHOT_DURABLE/ARENA_BOUND | 若旧场终止，覆盖原状并保存；活动同场受保护重绑定DEAD | 跳过pending检查直接加入新局 |
| RESTORE_PENDING | 重做覆盖、保存、核验 | addItem叠加返还 |
| RESTORE_APPLIED | 仍重做覆盖并保存核验，完成前锁定 | 只凭内存已应用解除保护 |
| PLAYERDATA_SAVED | 保持锁；可显式回到PENDING重新覆盖/保存/核验，再提交RESTORED | 与另一restore writer并发写同文件或直接解锁 |
| RESTORED_DURABLE | 只补写RELEASED，成功后解锁并清残留资源，不再次apply或saveData | 回退PENDING或重写旧物品 |
| RELEASED | 不应用旧快照；清残留资源；以后允许全新restoreId | 重启再次返还旧物品 |

同场临时rejoin不标RELEASED：原状记录继续绑定旧restoreId，清临时物品并以权威DEAD工具重建；它不是外部资产返还。永久leave先撤销资格，再完整返还，只有RELEASED后才新入场生成新restoreId。

## 外部位置和计分板

原世界UUID优先，name只用于诊断；world缺失用已配置安全大厅。原位置附近搜索同一外部世界支撑面，不能把比赛openedRegions限制用于外部大厅，也不能隐式创建新地形。所有返还位置无效则保持玩家受保护和承载世界，不删除世界；管理员setlobby后自动重试。

计分板同进程优先恢复保存的有效引用；崩溃后使用可重建objective/criteria/displaySlot/scores/team/entries/flags快照。只读criteria需固定平台支持，不通过正常可写Score API假装恢复；不可复原则默认板并诊断，库存恢复状态和显示恢复状态分开记录。现代字段不硬塞到1.8模板。

## 外部玩家状态的逐字段执行合同

这里保存的是进入比赛之前的外部状态，和LifeStateMachine中的护甲、无敌及技能完全分开。捕获与应用都由主线程完成；IO只拿不可变DTO或字节。字段类型及约束也同步列入[字段字典](../contracts/runtime-models.json)。下列扩展字段已进入v2 DTO与Bukkit适配代码；连接/启动/关闭和真实平台验证的覆盖范围见[实现进展](../implementation-progress.md)，不能仅凭字段存在于文档宣称已经恢复。

| 状态组 | 捕获内容 | 应用与核验 |
| --- | --- | --- |
| 物品 | inventory[0..35]、armor[0..3]、heldSlot、每件完整ItemNBT | 36槽按原索引覆盖，护甲按Bukkit数组顺序boots/leggings/chestplate/helmet覆盖；null保持空；最后恢复0..8持有槽 |
| 光标 | 捕获前必须无未归属cursor；关闭容器后再次确认 | 不把cursor当第37格，不清掉或偷偷丢弃；不能安全回归则入场拒绝且原物品保留 |
| 生命/属性 | hp、有效maxHp、所有原生基础属性及modifier UUID/name/value/operation/Saved | 清模式效果后恢复；maxHp只作有效值核验，不写成base再加Health Boost；HP用恢复后的有效maxHP限幅，异常差异拒绝完成 |
| 原效果 | typeId、amplifier、duration、ambient、particles | 外部效果剩余时间在比赛期间冻结；同ID只保留一条；对属性的同UUID modifier不得重复叠加 |
| 饥饿 | food、saturation、exhaustion | 三字段独立恢复；不能仅恢复food让比赛积累的exhaustion在下一tick扣掉原饥饿 |
| 经验 | level、totalExp、exp fraction | 用各原setter按level→totalExp→exp覆盖，不调用giveExp累加；比较最终三值 |
| 模式/移动 | gamemode、allowFlight、flying、flySpeed、walkSpeed | 先停当前飞行，恢复模式和权限，再恢复速度及flying；不把未允许飞行的玩家设为flying |
| 血条缩放 | healthScale、healthScaled | scale有限且>0；先setHealthScale，再setHealthScaled，因为前者会自动开启缩放；不修改真实HP来模拟显示 |
| 空气 | maximumAir、remainingAir | 先上限后余量；remainingAir按signed int保存，不把负的溺水计数改成0 |
| 原生受伤窗口 | maximumNoDamageTicks、noDamageTicks、lastDamage、invulnerableTicks | 原生noDamageTicks与invulnerableTicks分别捕获/恢复，不能用CraftPlayer.getNoDamageTicks的max合并值；invulnerableTicks为signed int，原引擎会无条件递减至负数；和本插件60tick救起无敌分离 |
| 物理速度 | velocity(x,y,z) | 捕获原native motion，先安全传送再恢复，保存前实时核验；不能把比赛击退带回外部世界 |
| 火焰/摔落/吸收 | fireTicks、fallDistance、absorption | fireTicks精确保留负值；非负有限fall/absorption；通过原生吸收接口恢复，不转成技能或药水 |
| 位置 | worldUUID、worldName诊断、feet double、yaw、pitch | worldUUID定位，实际安全点与原朝向一起记录；fallback只影响位置，不修改库存或属性 |
| 显示与可见性 | 原计分板引用+持久快照、本插件实际造成的hide关系、逐viewer自有边界/床/实体 | 只撤销本插件自己的操作；不得全服showPlayer或修改共享原计分板来还原单个玩家 |

所有数值先检查有限和平台范围，不能用NaN或Infinity创建“已捕获”快照。应用前完整解码所有40个槽和属性计划，关键资产损坏时在第一次覆盖之前失败；若平台setter/其他插件中途异常，锁保持且原durable快照不变，重试再次覆盖整套。

当前PlayerSnapshot封套schemaVersion=2，外层RestoreRecord保持schemaVersion=1。新增持久字段必须提升明确的快照schema并提供旧版处理，不能靠给缺失字段补默认值改变originalSha256后继续信任旧hash。先校验原格式hash，再迁移到新格式；当前读取无schemaVersion的旧PlayerSnapshot会保留原格式及hash；平台apply明确拒绝缺失扩展字段的旧快照并保持锁，要求有来源的人工恢复/迁移，不把默认值或比赛值补成原状。尚未启用的开发快照也不能在版本升级时被静默覆盖。

## 1.8原生计分板完整格式

固定平台适配器采用`{schemaVersion:1, platform:"v1_8_R3", nbt:{base64,sha256}}`封套。持久值不保存CraftScoreboard对象；originalHandleId只在同一进程cache中关联restoreId。native NBT根固定为Objectives、Scores、DisplaySlots、Teams，未知键/错误类型拒绝，二进制大小及解压读取上限均沿用2MiB资产限制。

| 集合 | 每条必须保存的字段 | 约束与重建 |
| --- | --- | --- |
| Objectives | Name、Criteria、DisplayName、RenderType | Name<=16 UTF-16长度；同名拒绝；Criteria必须存在固定版本注册表，不回退dummy；RenderType为INTEGER/HEARTS；保留颜色控制 |
| Scores | Objective、Entry、Score、Locked | 只捕获实际存在的分数，不调用会创建score的查询；Entry<=40；Score完整signed int；(Objective,Entry)唯一；Locked为byte0/1，保留trigger锁 |
| DisplaySlots | slot_0至slot_18的非空目标名 | 空槽不写键；恰好对应19个native槽；同目标可占多个槽；不存在的目标和slot_19等非法键拒绝 |
| Teams | Name、DisplayName、Prefix、Suffix、FriendlyFire、FriendlyInvisibles、NameTagVisibility、DeathMessageVisibility、Color、Entries | Name<=16；Entries每值<=40，同板一个entry最多属于一个队；两种visibility分别保留；Color保留EnumChatFormat；flags只byte0/1 |

name/death visibility各为ALWAYS、NEVER、HIDE_FOR_OTHER_TEAMS、HIDE_FOR_OWN_TEAM。显示字符串保存原字符串，不把颜色控制删除后比较；显示/prefix/suffix完整保存，2MiB总量保护，单字符串UTF-16<=32767用于解码界限，不按比赛HUD行宽裁切外部资产。

按objective名、每目标entry名、team名和team entries排序后序列化，确定性比较NBT语义。恢复先建立私有candidate native Scoreboard，逐项验证并填入，最后才由主线程切换玩家的板。read-only health分数通过原生setScore恢复，不能走拒绝只读criteria的Bukkit Score setter。恢复新板不能对原共享板先clear，再逐项填回。

同进程有效原板优先直接重新绑定，让其他插件在比赛期间合法更新的共享板保持当前状态；冻结副本只用于引用丢失/进程重启。未知第三方criteria无法重建时诊断并使用默认板，这属于非资产显示降级，不能因此把损坏库存也当作可降级。不要使用原生PersistentScoreboard加载的截断、忽略未知criterion、缺字段默认值来伪造完整还原。

## 资产锁事件与内部应用范围

| 类别 | 被保护玩家的守卫 | 内部例外 |
| --- | --- | --- |
| 库存/交易 | cancel Click/Drag/Creative/Open及容器快捷交换；拦丢弃、拾取、实体交易 | 原状apply只能在该UUID的scoped mutation上下文内覆盖；不设全局“关保护”开关 |
| 使用/地形 | 拦Interact、InteractEntity、Break/Place、桶、消耗品使用 | 不允许模式购买期间绕过锁；恢复只做明确DTO应用 |
| 生命/经验 | 拦正受伤、回血、FoodLevelChange、ExpChange；攻击受保护者或被保护者攻击均拦 | 恢复HP/食物/XP setter在内部scope；伤害来源同时检查projectile shooter |
| 模式/移动 | 拦外部Teleport、GameModeChange、FlightToggle；锁定位置变化，不拦单独视角更新 | 返还安全传送与原模式恢复在内部scope；不能临时解锁以传送 |
| 连接/控制 | Join先建立锁再查盘；Quit/Kick仍继续，leave/disconnect安全意图不中断 | 旧connectionGeneration回执只处理原记录；不能改新连接的模式库存 |

监听器不能可靠阻止第三方直接API改包，所以apply后、save前必须捕获实时状态，与预期原状逐字段比较；saveData生成的expected必须来自这次已验证状态。仅把“当前错误库存”写盘，再证明文件等于当前库存，不构成原状恢复证明。原效果duration/fire/air等时间字段按同一主线程批次捕获，以批次值核验文件，避免跨tick误报。

## 外部安全点搜索与关闭交接

返还不使用Dead End区域图。先检查原世界仍已加载、不是本插件比赛世界、原脚点站立盒无碰撞、有真实支撑且无危险块。失败时在原点水平半径3格、上下2格内以固定距离/y/x/z顺序搜索真实支撑高度；楼梯/半砖高度来自native多碰撞盒。搜索不得生成新区块；已存在但未加载的chunk可通过独立受控预算加载，每serviceTick最多2块，确认磁盘存在后loadChunk(false)，异步不调用World。

原世界搜索耗尽后按相同守卫验证配置大厅。两处均无合法点则NO_SAFE_POSITION，保留资产锁、原状文件和当前承载世界，setlobby后20serviceTick重试；不能偷偷用world spawn跳过守卫。恢复位置本身按UUID和connectionGeneration绑定，结果回执过期不能传送下一次连接。

服务关闭先拒绝新入场→停比赛新业务→为在线玩家发起返还→处理主线程apply/save→串行IO持久化→主线程最终release。IO回调投递主线程队列；onDisable最多2秒wall内显式排空必要队列，不能只等待IO线程并把它等主线程的回执饿死。超时保留最后durable阶段，不能为了释放锁先写RELEASED。离线玩家仅保留pending记录，下一Join先恢复。显示清理失败单独记录，不跳过库存处理；有玩家仍在实例则不卸载/删除世界。

## 本节必须核验的故障向量

1. RESTORE_APPLIED保存失败：保持锁，重启重做全覆盖与文件核验。
2. PLAYERDATA_SAVED后crash：允许回到PENDING重做核验，original hash/restoreId不变。
3. RESTORED_DURABLE后、RELEASED前crash：只补release；后来获得的物品、经验、板不得被原状覆盖；补release写失败仍锁定且不apply。
4. 板的health只读分数、多显示槽、trigger Locked、team-only entry、两种visibility/颜色往返相等；非法类型、未知criteria和重复会员不静默默认。
5. Health Boost原属性+药水、Saved=false外部modifier、开启/关闭health scaling分别还原，不增加第二份modifier。
6. exhaustion与饥饿、负air/负fire/负invulnerableTicks、原受伤窗口、velocity和吸收分别还原，不能拿比赛默认值覆盖。
7. 原世界不可用且大厅缺失：玩家保留在可承载世界受保护，资源清理不删世界；管理员设置有效大厅后自动恢复。
8. 第三方在恢复中直接setContents：预期原状与实时状态核验失败，不能用actual-to-file相等解除保护。
9. 旧连接回执、入场durable之前离线、shutdown队列排空/超时、cursor无法归属：各分支不复制/丢失原资产，不接受新局覆盖活动restoreId。

## 日志与结果交接

JournalWriter按sequence连续追加规范envelope，previousRecordHash保证中间不能丢行；完整JSON字节+LF写入。最后未完成一行可截断，完整中间hash不符整场隔离。诊断snapshot每200simulationTick生成；不用于崩溃后继续半场或重发箱奖。

最终TerminalRecord只生成一次，写durable result后按matchId应用StatsStore，将aggregate与appliedResults放同一AtomicJsonStore payload提交。重复结果返回已处理；未durable、ABORTED或unranked不入正式榜。WON/LOST现场显示无需等全榜刷新，但不能向玩家虚报已入榜；提交失败保留待提交记录并后台重试。

## IO所有权与背压

每个路径一个worker writer，sequence/revision由该writer维护；不并行new两个AtomicJsonStore写同UUID。普通日志允许批量，未ack40serviceTick或队列2000暂停，200tick未恢复中止；关键入场/返还/result必须durable ack。等待期间只冻结模式业务，安全leave/disconnect/恢复维护继续。

关闭最多2秒wall等待关键IO；超时保留有效pending原状，下一Join先恢复。目录fsync不可用记录平台限制并执行已选双槽协议，不先删上一版本。主文件/已commit活跃槽损坏不退到可能过期资产；未来schema隔离拒绝覆盖。

## 平台接入的具体接口与边界

BukkitRestorePlatform实现RestoreCoordinator.Platform，Connections提供主线程在线Player解析与connectionGeneration核对；Arenas.stageIngress只应用受保护候场投影，调用者必须等ENTERED回执、ARENA_BOUND已durable后才registerReady。stageDeadRebind只建立原场权威DEAD投影，不新捕获原状。BukkitPlayerSnapshots负责捕获、整套apply和saveVerification；PlayerAssetGate与PlayerAssetListener分别持有锁和拦截Bukkit事件。所有端口为必填，不能用成功空实现开游戏入口。

BukkitPlayerSnapshots先拒绝睡眠/骑乘入场以及非空cursor；读40槽和全部字段，缓存同进程原计分板。apply完整解码ItemNBT和预检属性集合，再解析实际外部安全位置，在单个UUID mutation scope内执行原状恢复。即时OriginalStateComparison逐字段比较原状与实时捕获，计分板/本插件隐藏资源单独交接，位置允许本次已经验证的fallback。saveVerification在当前主线程批次重新apply/核验后调用NativePlayerAssets.saveVerification，防止前一次apply等待异步APPLIED落盘期间原生计时字段流逝而误判；不能把文件等于actual作为文件等于original的替代。

持有原native状态、World/Player/Scoreboard的所有方法都只能主线程调用；返回的文件核验Callable只持有受控Path和不可变字节，不持Bukkit对象。恢复成功后服务图按restoreId调用released移除原板cache；进入比赛时暂时解除入场锁不能清原板cache，因为它还属于本场未完成原状。

BukkitExternalLocations先按原worldUUID搜索，再按当前配置大厅搜索；不创建世界。loaded-only查询在读取任意可能依赖邻接形状的格之前检查邻接chunk；盘上存在检查由串行IO worker处理，主线程只执行loadChunk(false)，每serviceTick至多2次。缺失或失败metadata每200serviceTick可重新检查，未使用请求1200serviceTick释放，world实例替换/关闭时旧回执失效。调用者失败保持恢复锁，每20serviceTick重试；大厅后续修复可被发现，不把旧的缺块缓存永久保存。

1.8原生playerdata会保存Air、Motion、Fire等，但部分Bukkit显示/运行字段不在原生文件格式中。文件核验仅对固定平台真实可持久化的关键子树作NBT语义比较；healthScale、maximumAir、原生伤害窗口等运行字段通过同批实时PlayerSnapshot核验。不能声称原生未序列化字段已经存在于playerdata，也不能因服务端重启后原生重置这些运行字段，去重放RELEASED库存；恢复DTO的durable原状文件继续承担审计记录。

这些类与BukkitRecoveryManager、RecoverySupervisor、ConnectionRegistry、MainThreadDispatcher已接入启动入口；Join先锁、连接隔离、20serviceTick重试和onDisable排空已进入代码。真实Bukkit环境尚未运行，完整Gameplay服务图仍未接入，不能仅凭编译通过把本节完整平台联调标为passed。

## 连接与启动恢复的实现合同

ConnectionRegistry以UUID、递增generation和实际连接handle identity三者关联。相同handle重复登记不制造假重连，detach必须携带原handle；延迟旧Quit不能删除新Join。Bukkit桥还核对Bukkit.getPlayer(id)等于当前handle和在线状态。所有状态改动在主线程，IO回执不得凭UUID直接修改玩家。

RecoverySupervisor.joined先锁后排队读盘，成功无记录只解锁且不改库存。暂时掉线保留ARENA_BOUND资格，永久离开或关闭把恢复资格撤销。失败/BUSY每20serviceTick重试；正在读盘的same-match rebind遇永久return必须走原状返还，不能先重绑定DEAD再宣称return完成。旧连接proof或RELEASED回执均不能解除新连接的Join锁；新连接须完成自己的查盘和恢复判定。

BukkitRecoveryManager初始化state/restore仓库、单IO worker、主线程dispatcher、外部位置、快照和资产监听，在LOWEST Join登记、MONITOR Quit撤连接。启动时已有在线玩家同样先保护/检查；异步原状记录审计只核对文件格式、hash和版本，不能冒充native/world/client验证。不可应用的旧schema或损坏记录阻止新Gameplay安装；管理员修复后可重新触发审计，既存原状不自动删。

固定v1_8_R3恢复不需要ProtocolLib。plugin.yml采用softdepend保证安装时加载顺序；installGameplay仍强制已启用ProtocolLib4.8.0、有效配置/大厅、原状审计完成且无错误。玩法定义/配置/ProtocolLib失败保留原状恢复，禁止加入/开始游戏；不注册假成功的空Gameplay端口。完整房间、命令和玩法服务未完成前不会installGameplay。

MainThreadDispatcher由worker投递不可变回执，正常每tick最多处理1024个；单回调RuntimeException独立诊断并继续后续回调。关闭时先stopIngressAndMatches、禁止新入场，强制现有连接返还；主线程显式排空回执与维护，每50ms最多推进一个服务tick，wall等待总计最多2秒。成功返还者正常释放，未完成者保留durable原状并在卸载保护监听之前断开该在线玩家；管理员须在恢复可用前继续限制登录，不能声称卸载后的监听仍能保护。

关闭dispatcher后旧worker完成回执被丢弃，不重新激活旧玩家/世界；已经提交的FS写入可完成，IO使用shutdown不强行中断半写。每份原状的CAS读取/写入包在受控UUID.writer.lock文件的OS lease内，tryLock失败不改变原状并等待重试，防止旧插件worker与重启后的新实例同时覆盖同一路径。lock拒绝符号链接，释放后保留普通lock文件不计为原状记录。

原板cache在durable RELEASED回调按restoreId幂等清除。读盘证明没有原状时可清理未durable捕获缓存；缓存按玩家归属维护，连续失败入场不会累积无上限旧板。显示/cache清理问题不授权再次返还库存。

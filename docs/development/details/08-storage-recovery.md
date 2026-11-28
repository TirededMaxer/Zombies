# 持久化格式与失败恢复细节

## 文件和版本

每个JSON文件有schemaVersion、documentType、writtenAtUtc、payload、payloadSha256；日期用于审计和排行同tick平手，玩法仍以模拟tick。schemaVersion首版1；未知更高版本只读隔离并拒绝加载，不“尽量读”后覆盖损坏。文件名只从UUID与固定枚举生成，不使用玩家显示名。

日志一行一个envelope，含sequence从1连续、previousRecordHash、payloadHash和eventId，LF分隔UTF-8；hash输入为规范化JSON（键ASCII字典序、无多余空白、数字禁止NaN），内容先构造完整字节再write。中间行hash断裂不跳过继续汇总，整场隔离；仅最后不完整行允许截断到上个完整记录。

## 玩家原状保存状态机

NONE → SNAPSHOT_PREPARING → SNAPSHOT_DURABLE → ARENA_BOUND → RESTORE_PENDING → RESTORE_APPLIED → PLAYERDATA_SAVED → RESTORED_DURABLE → RELEASED。正常提交只前进；RESTORED_DURABLE之前的失败恢复允许显式回到RESTORE_PENDING重新覆盖并核验，不能重新捕获原状或恢复rejoin资格。RESTORED_DURABLE已证明原状和playerdata完整提交，重启只补写RELEASED并解锁，不能再覆盖/保存旧原状。restoreId是每次进入新场生成的新UUID；同场临时重连沿用这份原状资产，不把临时DEAD工具栏存成新原状。

SNAPSHOT_DURABLE之前不改变原库存。RESTORE_APPLIED之后仍锁交互；必须调用平台玩家数据保存并确认成功，再将RESTORED写盘；然后才解锁并归还普通世界控制权。这样避免“完成标记已写，但Minecraft playerdata还保存游戏工具”的崩溃窗口。若存玩家数据失败保留pending，下次join在允许交互前覆盖恢复；不可只把JSON标成功。

插件不能对外部其他插件在恢复锁期间擅自改库存承诺原子性，故所有常见库存事件都拦截，第三方直接API改包列为集成冲突诊断。正常工作不会复制：每次使用setContents/setArmorContents覆盖，绝不addItem；restoreId完成后不再用旧快照覆盖后来获得的新物品。

## 同场重连与主动离开

断线保留rosterReservation与原restoreId；重连先清掉可能持久化的游戏物品，再绑定原比赛权威loadout为DEAD投影，不开放外界交互。这是恢复协议的一次受保护重绑定，不把同restoreId标RELEASED再覆盖它。若比赛已终局或玩家主动永久离场，则走完整返还并RELEASED。

主动leave标roster.present=false、rejoinEligible=false、life=DEAD，角色仍占旧roster统计位置但不再允许机器/边界复活；新游戏可在restore完成后加入。临时掉线则present=false、rejoinEligible=true。两个场次对同UUID的reservation只允许一个activeBinding，但旧场可留不可重入的统计记录和尸体。

## WAL与快照

业务付款的内存commit不每笔同步阻塞磁盘；按主线程顺序产生journal批次，单IO worker每serviceTick可批量flush。核心入场快照、最终result与还原完成标记要求durable ack；普通战斗日志最多允许40serviceTick未ack，超过暂停，200tick仍失败中止。队列上限2000条；满时不再接新交易，不丢旧回执悄悄继续。

每200simulationTick写诊断snapshot，包含lastAppliedSequence、profileRevision、match state、roster、wave queues、wallets、loadouts、seed state。它不用于恢复半场战斗，只用于诊断重演和核对。写快照失败不删除上一份，临时文件不被启动读取为有效版本。

原子文件流程为同目录temp → write全量 → fsync temp → rename替换 → 尽可能fsync目录 → durable ack。文件系统不支持atomic move时使用双槽A/B+version+hash，先写未激活槽再更新小型pointer，不在异常后先删除旧文件。

## 结果与排行榜

result唯一键matchId，记录profileRevision、difficulty、seed、roster、start/endUTC、durationTicks、terminalReason、ranked、七项个人统计。先durable result，再以resultId集合检查aggregate是否已应用，更新stats snapshot和appliedResults作为同一payload原子替换。崩溃重放不会出现stats已加但去重集合未写的分裂状态。

正式LOST的过程统计是否写入：写入七项及TotalRoundsSurvived，FastestWin只接受WON；ABORTED不写任何正式累计。参与者永久退出后的已获得击杀等可保留在最终result，TimeSurvived不再累计；每个round clear只有当时present且connected的原成员记RoundsSurvived。

同一玩家最快成绩按difficulty取最小durationTicks；相等先早completedAt再UUID；队伍成绩给每个合格胜利结束时仍在该场的成员记录同一duration。中途永久离开者不获得那场FastestWin，重连回来参与到胜利者可以记录。debug/unranked过滤发生在写aggregate前，不靠UI隐藏。

## 关闭流程与时限

onDisable先停止新业务，主线程同步快照当前所需Bukkit状态；取消循环；应用online原状还原并保存playerdata；等待独立IO worker刷关键记录最多2秒wall time。这里只允许停服路径有界等待，正常tick不得阻塞等磁盘。超时把未完成restore留在已durable原状记录，不假写RESTORED；离线玩家下次join恢复。

向客户端发清理包失败不阻止服务器数据恢复。世界卸载/删除在玩家已不在副本之后，无法卸载则保留manifest以便下次回收；不能为了删除目录把玩家数据所在路径误删。每个清理步骤单独try/finally记录failure，异常不会跳过后续任务。

## 故障矩阵

| 故障点 | 玩家资产 | 比赛处理 | 重试 |
| --- | --- | --- | --- |
| 原状快照写失败 | 未改库存 | 拒绝入场 | 下一次join可重试 |
| 模板复制半途失败 | 仍受原状保护 | PREPARING失败 | 删除自有partial重建 |
| 普通交易展示失败 | 已提交游戏效果 | 继续比赛 | 下次UI revision重建 |
| 门方块部分写失败 | 原钱包与门块undo | 暂停，undo不可恢复则ABORT | 不重复收费 |
| journal积压 | 原状durable仍有效 | 暂停，超时ABORT | 服务时钟20tick检查 |
| result落盘失败 | 可正常恢复原状 | 结果待提交，不虚报入榜 | 后台重试/保留临时记录 |
| RESTORE后存playerdata失败 | 锁定已恢复状态 | 不允许重新入场 | 下次登录重放 |
| 虚拟床清理包失败 | 真实世界未改 | 日志，viewer重连恢复 | chunk重发或下次join |
| 实例目录删除失败 | 已返还玩家 | 房间资源隔离 | 下次启动manifest清理 |

## 所有返还位置均失效

原世界不存在且大厅未配置/不安全时，保持玩家受恢复锁保护，拒绝任何资产交互，保留当前可承载世界而不删除它，向管理员报告NO_SAFE_POSITION。管理员setlobby有效后自动重试返还；不私自创建地形或把人传到虚空。此状态资源manifest保留，不能为了让清理计数归零强行丢弃玩家。

## 双槽实现约束

AtomicJsonStore以storageRevision单调版本选取完整hash有效记录；正常路径使用主文件原子替换，异常路径写较旧/空槽并fsync后提交带全记录hash的小指针。主文件损坏不能静默回退；指针证明已提交的槽损坏时也禁止回退为更旧玩家资产。只有未提交的非活跃槽断写或指针断写允许用完整持久槽恢复。未知schema无论在主文件、槽或指针出现均拒绝覆盖。调用方必须由同一个IO worker串行持有同路径store，不能为一份玩家原状并行构造两个writer。

离线成员退出/终局返还使用connection=0请求，必须先持久化RESTORE_PENDING且禁止同场重绑，再发RETURN_PENDING_DURABLE回执。目录收到该回执只释放旧房间席位，原状记录及资产保护继续保留，下次登录按原快照恢复。PENDING_OFFLINE本身不证明退出已持久化，不能据此移除席位；新连接出现时旧connection=0回执不得影响它的恢复流程。

离线退出、返还和关闭统一由RecoverySupervisor派发connection=0任务并回传持久化结果；不能像在线请求那样要求存在连接，也不能静默丢弃结果。退出事件清理该旧连接的原生属性/位置投影缓存，不触碰领域尸体或原状记录；新Player句柄存在时旧Quit回调不得清理新投影。玩法对象released必须同时包含该投影端口已释放，关闭前置条件与退休判定一致。

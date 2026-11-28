# 持久化与故障处理

## 数据目录和职责

```text
plugins/Zombies/
  config.yml
  profiles/dead_end_v1/
  templates/dead_end/
  state/restore/<playerUuid>.json
  state/matches/<matchId>/journal.jsonl
  state/matches/<matchId>/snapshot.json
  state/results/<matchId>.json
  state/stats/snapshot.json
  state/preferences/<playerUuid>.json
  diagnostics/
```

世界实例位于受管理world container，不塞进插件数据目录给WorldCreator错误寻找。日志JSON记录schemaVersion、sequence、matchId、tick、type、payload、checksum，按单场顺序追加；校验和为完整payload UTF-8 SHA256。快照临时同目录写入、flush/fsync、原子rename；启动只接受完整校验记录，末行截断可以丢弃并记录恢复说明。

## 入场前快照

保存完整inventory/armor ItemStack NBT、heldSlot、HP/maxHP、food/saturation、exp/level/totalExp、potions、gamemode、allowFlight/flying/flySpeed/walkSpeed、location/worldUUID、fireTicks、fallDistance、scoreboard引用所需还原信息、显示/隐藏关系及所属插件的viewer状态。真实server inventory数据必须先在主线程序列化成不可变DTO。

入场过程为 PREPARE_RESTORE_RECORD → 异步持久化确认 → 主线程检查玩家仍在线/资格和generation → 清原物品与应用候场loadout。未确认durable不能更改库存。写盘失败拒绝加入，无玩家资产损失。玩家入场期间锁定重复join意图，不允许两个场次共享一份还原快照。

## 正常返还与幂等

退出时先禁止所有游戏输入，保存 `RESTORE_PENDING` 状态，主线程用完整快照覆盖玩家库存和基础属性，不把“给回物品”实现为addItem。返回原安全世界/位置，缺世界用配置大厅；恢复旧计分板有效引用或可重建数据，否则服务器默认板并记录。完整快照的扩展字段、schemaVersion=2与应用顺序见[恢复执行](details/19-restoration-execution.md)。

覆盖完成后先保存平台玩家实际playerdata并确认成功，再落盘 `RESTORED_DURABLE` 标记，补写 `RELEASED` 成功后才解除退出保护并释放运行缓存；原状记录保留用于审计。待确认阶段禁止移动/交易/丢物等可能消耗被还原资产的行为。仅在 `RESTORED_DURABLE` 之前的崩溃窗口重做整套覆盖；完成标记之后只补release，不得再次覆盖后来获得的资产。快照删除不是正确性标记，恢复完成记录必须可验证。

断线时Bukkit可能仍保存游戏临时物品，因此仅靠PlayerQuitEvent给回东西不足够。重连在允许任何交互之前检查未完成恢复记录：要回同场则在恢复锁内清理临时库存并重新绑定原席位显示DEAD，保留原restoreId且不对外释放；要离开则只还原。不会用旧的游戏库存覆盖用户在大厅正常获得的新资产。

## 比赛记录和统计

场内金币、门、波次、弹药等持内存权威状态，关键交易与阶段改变追加journal，普通连续位置不逐tick刷盘。每200tick生成不可变诊断快照；IO积压超过2000条或40tick不能提交关键记录即技术暂停，恢复失败中止。磁盘写入失败不能无限堆积内存。

快照记录主怪FIFO（种类、装备变体、波次、计划tick、失败次数及retryAt）、子怪队列（父ID、锚点、候选位置及失败次数）、在场敌人位置/HP/归属、箱子交易和迁移、各装备的槽位/弹药/装填/冷却、技能与护甲、倒地救援和无敌边界。包含master seed和所有仍持有的随机流state/drawCount，读取不改变流；powerup记录一次性种子偏移。lastAppliedSequence是已排入日志的事件序号，lastAcknowledgedSequence是确认前缀；acceptedSequences分别记录各业务事件流的消费前缀。快照及admin diagnose均在主线程捕获脱离权威对象的JSON，再交IO线程写盘，不据此恢复半场比赛。

比赛存储的IO owner持有state/.match-store.lock的独占文件锁。新实例在旧owner完成尾部写盘并释放锁之前，不读取/汇总该目录；等待时保持未就绪，不产生第二写者。正常关闭和有界关闭后的交接都由原IO线程最后释放锁。该锁不替代每玩家恢复事务的原有身份、版本与durable边界。

胜敗结果先生成按matchId唯一不可变result，durable后汇入总统计；重放时以(matchId,playerUuid)去重。ABORTED记录技术原因，不计胜/败和排行；场内调试场次同样不入榜。旧比赛可保留部分诊断数据，但不能向正式统计加半场奖励。

已完成比赛的journal和诊断快照保留最多最近50场且不超过7天；正式result、累计统计及去重标记长期保留。启动恢复之后及每72000服务tick空闲时，由同一IO线程清理；删除前核对result与累计去重哈希、终局日志校验链及目录文件白名单。未完成、损坏、归属不明或清理失败的记录保留并报告，不影响正式统计。

| 统计 | 增加条件 |
| --- | --- |
| ZombiesKilled | 玩家归属的实际致死一次；包含子怪；排除cleanup/过期/无主自爆 |
| RoundsSurvived | 该回合清场时仍连接的原roster成员，每人每round一次，不要求ALIVE |
| DoorsOpened | 成功付费解锁事务的买家一次 |
| WindowsRepaired | 实际复原一个缺失板块的玩家一次，金币封顶不影响计数 |
| TeammatesRevived | 队友潜行救援完成的owner一次；机器不作为人工救援次数 |
| Deaths | 转为完全DEAD一次，倒地不计；重复断线不重复 |
| TimeSurvived | 该成员在正式比赛内连接的模拟tick累计，DOWNED/DEAD观战算，技术暂停/离线不算 |

比赛总体计时与个人时间分开。最快通关以从R1开始到R30胜利的比赛simulationTicks（含间歇）为准；排行榜按难度分组，保持人数作为展示信息不归一化数值。TotalRoundsSurvived按个人累计，FastestWin按升序时间、完成时间戳、UUID稳定打破平手；没有胜利记录不填0秒最快。

## 崩溃恢复

启动扫描未terminal的journal/实例manifest，统一记 TECHNICAL_ABORT，不尝试恢复到某波中间。恢复未处理玩家快照，隔离旧实例，清理失败重试；不能重播箱子动画或再次发奖。已durable但尚未汇总的result可以幂等重放统计；半写result不补造胜利。

断电可能丢最近诊断tick，不影响入场前快照必须durable的要求。比赛金币不是外部货币，不在崩溃后赔入外部钱包。技术中止时只退未提交的交易，已提交但因终局清理消失的本局物品不转出游戏。

## 性能与隔离

单场主怪128+子怪96上限；空间索引按chunk/网格维护敌人和交互点，射线只检查沿途格及候选AABB，不能每枪扫描全部世界实体。AI与展示按既定tick频率错峰，伤害、救援和时钟仍每tick确定执行。缓存不可变文本fragment，状态revision未改不全量重发lore。

性能采样在出现卡顿或修改高频路径时执行，记录场景、TPS与插件耗时，定位对应热点。低TPS不跳过配额、不缩短救援、不漏子弹；模拟时间相对现实变慢，日志同时记录TPS与wall time用于诊断。

两场并行测试必须验证金币、目标、区块锁、packet听众、scoreboard、个人worldborder、日志和清理互不串场。每局结束资源registry全部归零，任务、实体、假tab和虚拟床按实际开局/结束/退出路径核对；定义缓存可以跨局保留。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/08-storage-recovery.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

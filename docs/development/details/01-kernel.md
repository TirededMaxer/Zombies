# 执行内核与精确时间边界

本章细化主文档的比赛循环。相同seed和有序输入必须产生相同业务状态；网络包数量、观众数、异步IO完成顺序不能改变随机结果。工程细节有明确新决策时见decision登记，用户规定的半径、救援、奖池与技能生命周期不变。

## 四种时钟

| 时钟 | 初始化 | 递增条件 | 用途 |
| --- | --- | --- | --- |
| serviceTick | 插件成功启动时0 | 每次服务端主循环调用+1 | IO/区块重试、入场保护、皮肤缓存、结果返回 |
| stateAge | 进入状态时0 | 当前状态正常运行tick结束+1，技术暂停不增加被暂停状态年龄 | 候场倒数400、间歇至少200 |
| simulationTick | R1开始0 | ROUND_ACTIVE/INTERMISSION完整业务tick结束+1 | 武器、增益、复活无敌、144000总时限 |
| roundTick | 每次roundStart=0 | 仅ROUND_ACTIVE完整tick结束+1 | 表格中波次时间，不把间歇算作下一回合出怪等待 |

WON/LOST进入时保存resultEnteredServiceTick；差值达到400触发返还，即使simulationTick已冻结也能结束。ABORTED不等400，直接进入恢复流水线。技术暂停保存pausedState、pausedStateAge、startedServiceTick；状态被暂停期间客户端展示冷冻后的剩余时间，而非倒退回初始值。

## 时间比较约定

绝对期限统一写endTick，允许动作时用now<endTick，到期now>=endTick。冷却可用时now>=readyTick；无敌在[reviveTick,reviveTick+60)。计划wave tick200只在roundTick=200或恢复后首次达到该值时派发一次；调用poll不可重复展开配额。

持续进度与期限分开：倒地在T设bleedRemaining=500，T本身不消耗，在T+1开始每个无owner模拟tick减1；救援在T取得owner，T校验成功即计第1tick，普通在T+29完成，Fast在T+5完成。与此前“每tick加1”一致，不额外多等一tick。取消在T立即清零并在T扣1倒计时，除非T就是最初倒地创建tick。

状态效果在T应用，fire40tick的伤害脉冲在T+20、T+40；poison60tick在T+20、T+40、T+60。到期最后一发先结算，然后移除状态。区别于伤害无敌的半开区间，这里用周期调度nextPulse<=endTick，不能先清效果再漏掉最后一发。刷新只延长endTick=max(old,T+duration)，不重置nextPulse；故持续射击不会无限推迟燃烧。slow/stun没有周期脉冲，到now>=endTick移除后可移动。

regeneration以lastPositiveDamageTick为基准：T+100第一次回1HP，随后每20；满血时仍按时钟节奏，不积蓄回血。复活满血并重设lastPositiveDamageTick到复活tick，避免从倒地期间累积额外回复。新怪spawnTick=当前T，首攻ready=T+10；不得在生成后同tick近战。

## 输入标准化

主线程为每次真实可操作事件分配inputSequence。网络原始move/look只维护最新输入快照，不占20条业务交互预算；disconnect/leave/teardown属于安全控制流，不得因20/tick或100队列上限被丢弃。冷却拒绝保留原因但不产生新支付receipt。

武器普通交互由Bukkit PlayerInteractEvent入口归一，实体近战由EntityDamageByEntityEvent取消原版后归一；packet USE_ENTITY仅处理本插件假实体/图标。两条监听不得各执行一遍相同攻击。单个输入带sourceEventId，重入dedupe；连续合法右键仍各有新事件ID。1.8无offhand，不添加现代双手兼容判断。

move事件仅在坐标实际跨边界时生成rescueEnter/rescueExit；持续转头不重置救援。救援开始、修窗开始与购买共用玩家动作锁：救援可取消尚未完成修窗/装填，开始射击或成功购买则主动退出当前救援（记录取消原因action_changed，无奖励）；此为补充操作冲突规则，不增加Fast Revive惩罚。

## 每阶段责任

沿用主章十阶段，明确各阶段数据：P1读取安全队列/已截获伤害并更新生命；P2终局抢占；P3边界；P4到期装填、无敌与非周期状态、回血；P5交互；P6计划生成/AI/移动弹体/DoT到期最后脉冲；P7救援与bleed，再处理修窗完成；P8子怪/掉落/箱子；P9终局/清场；P10呈现与写日志、时钟递增。

P4不能先移除P6尚有最后脉冲的DoT。当前tick中新应用的状态不能在相同tick跑首次周期脉冲。P6造成的伤害立即标记tookPositiveDamage并撤销救援，P7不能用旧owner继续完成。P5完成队伍机器复活后P6攻击会经过60tick无敌。P3重生不抢救在P1已发生的最后活人退出，P2团灭先终止。

INTERMISSION不调度新波、怪AI或正式枪攻击；允许换槽、装填、购买、修窗、救援、拾道具，时间推进。因为进入间歇时伤害弹体已空，不会残留飞弹杀人。计时到期和增益仍推进；终局永远停止奖励处理。WAITING/COUNTDOWN只允许练习武器，不执行LifeStateMachine的团灭条件。

INTERMISSION中玩家已有的模式燃烧仍按原期限在P6结算，经过无敌/受击冷却和护甲已选周期规则，可导致DOWNED；不产生新AI攻击或新弹体。DAMAGE/DO_DOWN合同因此允许这一受限分支。Wrath到期若全场无活敌，关闭该任务且无伤害/退款，不跨下一回合再次施法。

CHEST_CLAIM在P5先调用一次幂等settleDueAward：now>=awardTick且仍ROLLING时先转CLAIMABLE，再检查owner/距离/期限。因此award tick可领取，P8不会重复发奖。now>=deadline仍拒绝，稍后P8过期清理不带来宽限。

## 排序和锁

主线程业务锁是对象所有权状态，不使用阻塞mutex。取得顺序Arena → Player UUID升序 → Object逻辑ID。一次跨人复活先构造所有目标的新状态，再一起提交。禁止调用另一个异步回调来完成半个支付。

同tick服务动作按inputSequence，实体自动动作按logicalEntityId，子怪排队按parentId/childIndex。若两个玩家同时触碰道具，以检测事件sequence再UUID排序。无事件序号的纯空间扫描按UUID字典序固定，不以迭代顺序决定。

## 终局仲裁伪代码

```text
if unrecoverableTechnicalFailure: terminate(ABORTED)
elif activeMatch and connectedAliveCount == 0: terminate(LOST, WIPE)
elif activeMatch and simulationTick >= 144000: terminate(LOST, TIMEOUT)
elif round == 30 and clearPredicate: terminate(WON)
elif state == ROUND_ACTIVE and clearPredicate: finishRoundOnce()
```

技术暂停不是技术中止，不自动获得上述第一优先级；暂停期间有人退出造成无活人，立即完成团灭清理；若同时已判不可恢复异常则ABORTED优先。阶段检查使用同一个TerminalArbiter，不能各模块自行发TitleWin/TitleLoose。

## 生命周期令牌

每个延时回调携带matchId、arenaGeneration、ownerId、ownerGeneration、dueTick、clockType。满足当前generation且owner仍存在才执行。取消仅增加generation并从索引移除，不依赖扫描所有Runnable。结果期任务用serviceTick，战斗任务用simulationTick；注册类型错误在开发断言中失败。

定义不变量：一个玩家最多一个场次绑定；terminalRecord从null只能赋值一次；计时不为负；死亡generation内最多一具尸体和一次Deaths；一波最多派发一次；一个主怪计划token恰处于UNRELEASED/PENDING/ALIVE/REMOVED之一；所有REMOVED reason明确combat/cleanup/expiry。每tick末在debug模式检查这些不变量，生产按关键写入点检查。

## 候场ready的定义

ready不增加按钮：玩家原状快照durable、已传到等待区、练习/书投影成功且连接有效即ready。四个ready自动倒数；未durable的入场占位不算ready、不触发比赛开始。手动开局要求所有当前参与者ready，人数1..4；否则NOT_READY，不把未保存原状的玩家强行拉进战斗。

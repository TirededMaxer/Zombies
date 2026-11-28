# 敌方伤害与导航端口完整合同

本章细化怪物对玩家的所有伤害入口，与[怪物帧执行](14-mob-execution.md)、[玩家生命](17-player-execution.md)和[场次组装](13-service-assembly.md)共同实施。属性与技能数值取固定profile，以下补足调度和碰撞边界，不修改用户救援、复活或配额规则。新增工程决策D52明确本章选择。

## 唯一伤害路径

EnemyCombatService持有敌方近战、模拟弹体、爆炸和玩家模式燃烧。原生怪物攻击、火球、箭、原生着火和实体爆炸均拦截；不得同时让Bukkit原版事件和领域服务扣血。原生生命值只投影权威HP；DOWNED实体维持非致死原生HP，不能出现重生屏。来源必须属于当前match，不按显示名判定身份。

同步调用顺序固定为：目标资格 → 伤害无敌/冷却 → 护甲 → 扣HP → 正伤害时间 → 救援取消 → 必要的DOWNED与锁清理 → 修窗取消 → 已提交伤害事件 → 仍ALIVE者击退。life.damage负责生命与救援；EnemyCombatService不复制另一份倒地状态机。生命转换后立即重验目标，致死攻击不得再给同一玩家附火或击退。

目标资格同时要求：原roster中同一PlayerSession身份、连接有效、未永久离场、ALIVE、当前场WorldRef和合法模式。旧连接的Player句柄、同UUID另一场对象、DOWNED、DEAD及外部旁观者均无效。来源资格要求当前生命周期Entry身份一致、未移除、Hostile存活及ROUND_ACTIVE；已有飞弹和已有火状态不要求发射者仍存活。

## 伤害算式与拒绝

普通近战rawHP取生成时冻结的阶段值：基础近战 × (1 + 0.02 × (round - 1)) × 难度系数。技能rawHP只取技能基础伤害 × 难度系数，不能重复乘回合成长。直接攻击、箭、火球和爆炸均一次计算 `rawHP * (1 - min(20, armorPoints) / 25)`；玩家模式燃烧每脉冲实际1HP，输入护甲0，不再二次减免。

所有伤害都服从60tick复活无敌和10tick受击冷却。T发生正伤害则T至T+9内下一次伤害拒绝，T+10可伤；无敌截止tick同样可伤。拒绝伤害不更新lastPositiveDamageTick、不取消救援/修窗、不附火、不发DamageApplied、不增加敌方进展。金币、InstaKill、DoubleGold和玩家爆头倍率从不进入敌方管线。

appliedHP按玩家实际剩余HP封顶，rawHP与appliedHP分别保存，过量伤害不生成负HP。只有正appliedHP产生伤害事件。例：raw=6、armor=10时理论3.6；剩HP=2时applied=2并同步DOWNED；技能火状态不再给这个DOWNED玩家登记。

## 普通近战

攻击范围按实际怪物AABB宽度与玩家AABB宽度，使用CombatMath.meleeReach的冻结公式 `脚点距离平方 <= 2 * mobWidth² + playerWidth`；LOS从怪物实际眼点到玩家实际身体AABB中心，用真实多碰撞盒。射程资格采用脚点三维距离，不以水平圆柱代替。近战首次ready=bornTick+10，后续攻击间隔从怪物定义读取。

常规target选择不要求LOS，取脚点三维平方距离最近的有效ALIVE，平手保持roster加入顺序；每20tick重选，原目标失效立即重选。LOS只在实际近战和技能守卫使用，避免隔墙玩家被从寻路目标集合永久排除。正常路径10tick重算、OFF_PATH15tick，门的navigationRevision改变立即使路径重算；这些周期按bornTick建立，不凭hash迭代给怪物随机额外等待。

只有范围和LOS成立才消耗攻击冷却；目标无敌仍算一次已尝试攻击而消耗冷却，不允许每tick重试无敌玩家。攻击时再次验证目标，不使用20tick前缓存的坐标。技能蓄力和连发期间暂停普通近战；技能COOLDOWN期间可正常近战。没有合法目标停止路径，不攻击DOWNED尸体。

正伤害且目标仍ALIVE时按定义player_knockback给冲量；方向由攻击源到玩家水平向量，零向量时使用固定朝向回退，最终叠加/限幅按[战斗算法](04-combat-algorithms.md)。Fire Zombie只在自己的近战正伤害后附40tick模式燃烧。

## 技能时间与锁定目标

READY最早bornTick+1可尝试技能，满足当前目标资格、脚距<=定义range和眼到身体LOS后开始WINDUP；开始tick计时，不在生成同tick放技能。锁skillTarget UUID及当前生命/连接资格，不因常规retarget换人而自动转移蓄力。

每个WINDUP/EMITTING帧先重验锁定目标，再检查now>=skillDue。目标失效、超距、LOS被墙挡、眩晕均取消未发部分；从取消tick计算完整技能冷却。取消帧不再用新目标近战。已发模拟弹继续，不回收它们给怪物补发。

无跳帧正常时间线：Blaze在T蓄力，T+20/T+26/T+32三发，T+112可再次技能；Inferno在T+20/T+25/T+30/T+35/T+40五发，T+140可再次技能；Skelefish在T+10一箭，T+50可再次技能。每发从当帧眼点朝锁定目标当帧身体中心瞄准，不预测客户端未来位置。Bombie在T+30爆炸，T+130可再技能。Lil Bombie在T+20爆炸并SELF_EXPLOSION移除。

技能发射帧只提交一次emission；同一simulationTick重复调用视为程序错误。技术暂停不调用AI.tick，所有due保留；恢复从原simulationTick继续，不把暂停serviceTick补为连射次数。

## 模拟敌弹

Shot在发射时固定match、source逻辑ID、family、bornTick、rawHP、blastRadius、gravity、fireTicks与初始位置/速度。飞行不从发射者当前等级重取伤害。shots按正long ID升序遍历；平台效果端口必须当场复制位置和参数成不可变DTO，不能把可变Shot引用留到未来P10反读。

方向为normalize(targetBodyCenter - mobEye)；零长度使用(0,0,1)。散布仅当spreadDegrees>0时从独立enemy_spread流取yaw、pitch各一个均匀值，区间[-spread,+spread)。不消费玩家combat_spread或visual流。速度为direction × 定义speed，重力每tick位置更新后从velocity.y减gravity。

发射帧进入P6后立即推进第一段。对旧position至position+velocity做半径0.15的精确球扫掠；方块用原生多盒，玩家用实际AABB。候选只含当前ALIVE有效连接，按最早距离排序，接触距离差不超过1e-9时视为并列，墙与玩家同距墙优先，玩家同距按UUID字符串。未命中才保存新position并应用重力；命中先从shots移除，再回调伤害，避免倒地/终局回调二次处理同弹。

寿命区间[bornTick,bornTick+100)，到截止tick直接静默移除，不再飞行或补爆炸。零速度帧保持位置且继续应用重力；没有原版真实伤害弹体。发射者死亡不撤销；match终局、世界销毁或场generation失效立即撤销。P9清场必须统计敌弹与玩家火箭/未发burst及其他正式有伤害任务，不能因场上怪死光就忽略一支仍飞行的箭。

## 火球命中与爆炸

无爆炸范围的Blaze火球和Skelefish箭只对首个玩家直击一次。Inferno火球对首个玩家直击一次，再检查爆炸半径内其他有效玩家；同一玩家不能同时吃这枚弹的直击和范围伤害。直击使用球扫掠接触资格，即使玩家脚点在爆炸球外，直击仍有效；其他人的范围资格用脚点三维距离<=radius。

敌方范围伤害不按距离衰减，圈内完整rawHP后统一护甲；不得套用玩家火箭的线性衰减公式。命中方块时爆点取真实接触点；LOS原点沿入射方向反向偏移0.0001格，避免起点在墙内误伤背后玩家。每个候选的LOS终点为其身体中心，原生墙/楼梯/半砖均可遮挡。

Bombie/Lil Bombie爆点为怪物脚点，LOS从实际怪物眼点而非埋在地板的脚点发出。先遍历当前roster并逐个重验生命，再结算爆炸；之前被同次爆炸打倒的人不得继续产生ALIVE衍生效果。爆炸不改方块、不生成原版爆炸实体、不推怪。Lil Bombie爆炸后移除，即使范围内玩家都无敌也完成自爆；玩家提前击杀才走COMBAT击杀/奖励。Bombie不自杀。

当前所有爆炸横/纵击退采用0.25/0.2，与冻结怪物公共击退一致。未来改变只通过对应定义版本，不按粒子轨迹反推碰撞。技能画面可在无伤害时存在，但DamageApplied只对应正伤害。

## 玩家模式燃烧

Fire记录source、deathGeneration、reviveEpoch、endTick、nextPulse。新火T设置end=T+duration、next=T+20；旧火有效时仅延长end=max(old,T+duration)，更新source，不重设next。40tick火在T+20和T+40各尝试1HP；尾脉冲先结算再清状态。

fire脉冲也服从无敌/受击冷却，拒绝该次仍推进nextPulse，不累积为未来补伤。只在实际正伤害后取消救援/修窗，不产生击退，不乘护甲/难度/回合成长。ROUND_ACTIVE和INTERMISSION均推进已存在的模式火；后者禁止新怪技能和敌弹。发射源消失不删火，目标DOWNED/DEAD、掉线、复活epoch改变或终局则清火。

epoch必须能区分同一玩家同一deathGeneration的机器复活/边界重生；当前领域实现用复活后的invulnerableUntil作为epoch，状态DTO不能拿连接重绑前的值复用。真人原生fireTicks只视觉投影，不产生第二份灼伤；恢复玩家原状时按外部snapshot回填原生signed fireTicks。

## 原生导航端口逐方法责任

| 方法 | 输入与输出 | 成功条件 | 失败处理 |
| --- | --- | --- | --- |
| geometry | 固定Entry → 实际feet/AABB | native handle仍属match/世界，坐标有限，实体已注册 | 句柄缺失/错世界立即场故障；不得返回旧盒掩盖消失 |
| eye | 固定Entry → 实际眼坐标 | 原生眼高与当帧真实位置 | 不使用玩家1.62常量替代全部怪物 |
| path | Entry → ACTIVE/FINISHED/NONE/OFF_PATH | 真实导航状态；OFF_PATH使用冻结路径偏离规则 | 无绑定视为故障，不能永远返回ACTIVE |
| movement | Entry + 绝对movement属性 | 基础 × 当前最强slow；强度变化时赋值 | 不乘两遍减速，不叠Potion造成永久漂移 |
| navigate | Entry + 目标点 + 绝对movement | 设置原生movement属性并以导航倍率1寻路 | 不把movement又作为倍率乘一次；错误进入场故障 |
| stop | Entry | 清原生路径/目标攻击，取消水平控制 | 不自动清领域技能/生命，不借此删除实体 |
| teleport | Entry + 翻窗脚点 → 实际geometry | 主线程真实移动，再读geometry；保持逻辑身份 | 中途失败保留清理owner并故障；不伪造成功位置 |
| landing | Entry + 内落点 → geometry或null | 找到安全点且已真实移到该处 | 无安全点返回null转VAULT_PENDING；native故障抛错 |
| recover | Entry + 原窗口/当前区域点 → geometry或null | 同允许区域安全恢复、保持HP/状态/ID | 无安全点技术中止，不扩到锁区或删怪清场 |
| navigationRevision | 无 → 非负long | 门状态提交后单调变化 | 不能用显示刷新次数充当拓扑revision |
| pin | Entry | 技术暂停/落点等待停止原生速度、跌落/导航 | 不推进技能/寿命、不删除状态；恢复按领域movement重新投影 |
| skill | Entry快照 + phase/tick/emitted | 排队不可变效果DTO | 纯显示失败隔离重建，不能回滚已发弹/自爆 |

geometry/eye等只许主线程查询。状态变化在P4，P6读取最强slow并赋绝对速度；解除slow恢复生成时冻结基础movement。眩晕取消breaker和未发技能，停止导航；受控翻窗期间还须固定真实位置，不能让重力在被眩晕期间穿入板块。

## 卡住恢复的精确流程

每怪保存progressFeet、progressDamageTick、stuckSince、recoveryDue、recoveries。地面脚点相对参考点的水平位移达到max(0.25格, 两倍实际体宽)，Blaze三维位移达到0.25格、自己受到/造成一次正伤害，或执行通过距离与视线判定的近战攻击，视为进展，更新参考点和stuckSince、清recoveryDue；从不清recoveries总次数。普通蓄力/连发/12tick翻窗可扣除等待帧，未知VAULT_PENDING不能无限豁免。

600模拟tick无进展，先释放break owner/未发技能并重算路径，记录一次恢复尝试，等待20tick宽限；宽限内有进展即取消退让。到宽限截止仍卡住，窗外回固定窗外安全点，室内仅在当前已开区域固定搜索；实际移位后更新geometry、stuckSince与阶段，保留HP/状态/配额/出生寿命/击杀归属。恢复次数作为累计诊断值，第4次及后续恢复继续使用相同安全流程；没有合法点仍按地图故障中止。恢复保留原怪物身份，击杀和金币只来自有效战斗。

## 组装时序与事件

P6固定：调度主怪 → AI各Entry帧/拆窗 → 其他已登记领域法术 → 合格周期子怪预留 → 敌弹与玩家模式火 → 玩家延迟弹/火毒。P7先救援/bleed再修窗，修窗必须读本tick正伤害标记。P8子怪生成/过期；P9把所有正式伤害弹数纳入清场；P10消费已提交敌伤/mob/hit事件。技术暂停在serviceTick和P10进入点均pin，模拟时钟冻结。

DamageEvent包含match上下文、sequence、tick、source、player、kind、rawHP、appliedHP、remainingHP与提交后life；只在正伤害创建。journal、统计、UI都用已提交事件；重复投影不能重新扣血。事件键包含类型，不能把不同流的sequence=1混为同一事件。自爆后效果端口仍可用已冻结Entry外观，不再查询已移除native handle。

测试入口及完整预期见[敌伤与导航验收](../appendices/enemy-acceptance.md)。这些是计划场景；既有178个测试没有证明本章全部AI/敌弹边界已运行通过。

2026-10-14攻击补充：Guardian为18格即时射线，16tick蓄力/40tick冷却/5HP；Broodmother为20格范围内逐存活玩家有视线射线，20tick蓄力/80tick冷却/8HP。所有射线命中走同一玩家伤害及护甲管线，原生实体不执行第二次伤害。Inferno路径火焰100tick/接触点燃40tick，领域记录与客户端视觉分离；详见主章素材复核。

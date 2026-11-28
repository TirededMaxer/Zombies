# 怪物与战斗

## 属性合并和外观

按 `mob-attributes-adopted.families[].changes` 的 round、wave 升序继承增量；缺字段继承而非置零。17家族的血量采用health_by_difficulty绝对值，移速乘1／1.1／1.2一次，伤害仍乘1／1.15／1.30一次。Bombie召唤的Lil Bombie读取独立血量覆盖，不混同波次主怪。available_from_round允许复用首个来源基准来生成高难度提前出场的Pig／Empowered／Bombie／Inferno／Broodmother，不修改其实际配额时刻。

外观按难度、round／wave及显式variant选取。Hard／RIP的Empowered从R13、Magma Zombie从R14改持钻石剑。Guardian的Hard R22第二波起、RIP R22起采用钻石胸甲／护腿／靴子，守卫者头和射线技能保持；这套护甲在插件伤害中为19点（17点装备加2点僵尸基础），原生装备AttributeModifiers清空，不再叠加伤害。Wiki只确认Hard R22的混合34／38HP及皮甲／钻甲，并未给分波比例，因此首波34HP皮甲、后续波38HP钻甲是本项目选定的分配；狼Hard／RIP R6的双血量也按首波高、后续低分配。Normal R17狼16／20的未定位变体保留原16。以上分配写在health_source，不能称为原服逐波实测。

生命、移动、护甲的完整变化表见附录规范源；源码中 attack_attribute 和 Strength 文本只保留研究信息，不直接作为有效攻击。有效近战为 `melee_base_hp * (1 + 0.02*(round-1)) * difficulty.final_attack_damage`，Magma Cube 的基础近战为2HP，同样应用回合和难度系数。远程/技能用对应 skill.damage_hp 乘难度一次，不乘近战回合增长。

| 家族 | 基础近战 HP | 主体行为 |
| --- | --- | --- |
| Zombie | 3 | 接近、破窗、近战 |
| Pig Zombie | 5 | 同上，按模型表持械 |
| Zombie Wolf | 4 | 狼模型和自定义目标 |
| Lil Bombie | 3 | 2 格触发，20 tick 蓄力，2.5 格 6 HP 自爆 |
| Empowered Zombie | 6 | 采用外观与属性增量，近战 |
| Fire Zombie | 4 | 命中点燃 40 tick |
| Magma Zombie | 4 | 越窗后死亡分裂2只size2中型Magma Cube，可攻击且不再分裂 |
| Magma Cube | 2 | 中型子怪，主动近战；不再分裂，无命中金币 |
| Blaze | 6 | 已开放小巷/发电站的安全地面点，相距至少1.5格；位置锁定、禁止追踪移动；16格射程、3发火球 |
| Skelefish | 2 | 骷髅主体；18格箭矢、10tick蓄力、40tick冷却；保持6—10格距离；近4格玩家触发周期银鱼 |
| Silverfish | 2 | 子怪近战 |
| Guardian Zombie | 6 | 18格Elder Gun式射线；16tick蓄力、40tick冷却、5HP；可近战 |
| Enderman Zombie | 6 | 受击60tick内速度×1.35，免疫击退和减速；越窗后死亡生成2个Endermite |
| Endermite | 2 | 子怪近战；距离目标超过8格时每40tick尝试传送至同已开放区域安全点 |
| Bombie | 6 | 3 格触发、30 tick 蓄力、100 tick 冷却，4 格 10 HP 爆炸，不自杀 |
| Inferno | 7 | 5连火球、近战点燃、移动火焰路径 |
| The Broodmother | 8 | 对20格内有视线的每个存活玩家射击；20tick蓄力、80tick冷却、8HP |

原版自然 AI、随机装备掉落、阳光燃烧、原版 Strength 伤害、原版 Cube 二次分裂全部关闭。保留所需原版外形、步行动画和选定原生声音，属性不能在 NMS 和 DamageService 各计算一次。Boss 名牌使用 20 格血条、ceil(20*hp/maxHP)、2 tick 刷新、真实实体身体顶部+0.35、32 格可见；普通怪不常显名字。

## 目标和导航

每 20 tick 从同场同世界、在线 ALIVE、有效游戏模式的玩家中选三维欧氏距离最近者，无 LOS 门槛。并列按玩家稳定 roster 序号后 UUID。失效目标立即清除，下一个 AI 更新选新目标；DOWNED、DEAD、假尸体、商店图标和观战者永不成为目标。

正常寻路每 10 tick 重算，偏离路径触发 15 tick 档重算。使用 1.8 原生地面导航完成绕障；窗的接近、拆板、翻越是独立状态，不让普通导航强行穿过窗。没有路径按卡怪恢复规则，不每 tick 暴力遍历全图。

近战首次生成后延迟 10 tick，以后攻击冷却 10 tick；范围采用已选 ZAP 契约 `distanceSquared <= mobWidth*mobWidth*2 + targetWidth`，单位沿用该算法的判定式，不把它误写为半径平方。伤害仍必须通过玩家无敌与生命状态检查。Boss 免疫击退，普通怪根据状态免疫表处理。

## 技能状态机

技能为 READY → WINDUP → EMITTING → COOLDOWN。进入蓄力检查范围和 LOS，停止普通移动；每次发射前重新检查目标仍 ALIVE、LOS、范围及施法者仍有效，失败取消尚未发出的部分，进入本技能正常冷却。已飞出的弹体保留到命中/寿命结束；比赛终局统一删除。

补充设计：READY 第一次判定可以在生成后第 1 个 AI tick 发生；需要蓄力的技能不能跳过 windup。近战与技能共享动作锁，WINDUP/EMITTING 不并行近战；COOLDOWN 允许普通近战。冷却从最后一发或取消时开始；周期召唤从生成 tick 起按固定 interval 运行，不因目标切换重置。

Blaze 火球速度 0.6 格/tick，3 发间隔 6 tick，散布 4 度，4 HP，爆炸半径 0，点燃 40 tick。Inferno 20 格射程、20 tick 蓄力、100 tick 冷却，5发间隔5tick、速度0.7、散布5度、6HP、爆炸半径2；不召唤Blaze。近战点燃40tick，每走入新方格留100tick火焰，接触点燃40tick。Skelefish 箭速 1.2、重力 0.05、散布 2 度、4 HP。

敌弹寿命最多 100 tick，以半径 0.15 的扫掠球检测方块与玩家 AABB 的最先碰撞，不可用每 tick 落点单点检测穿墙。爆炸不破地形、无穿墙溅射。未另给衰减的怪物爆炸对合法半径内有 LOS 的玩家施加完整技能伤害一次；不能同时再叠加原版火球碰撞伤害。Lil Bombie 自爆移除不算玩家击杀，无额外金币。

Bombie每200tick尝试召唤2个Lil Bombie，同父上限4。Broodmother采用守卫者式群体射线，移除先前无素材依据的银鱼召唤。Skelefish越窗后每100tick且有存活玩家位于4格内时生成1个Silverfish，同父上限3。Boss 特设出生位为 (36.5,69.0625,15.5)，要求离活玩家至少 3 格；不合法寻找同已开区域安全点，否则 pending。

## 子怪与死亡原子性

父怪收到合法致死伤害时先标记死亡不可再受击，计算分裂条件，按全场 96 上限预留子怪名额并登记队列，再移出 activeHostiles，最后投影死亡。只有越过窗口的 Magma/Enderman 会分裂，VAULT 尚未完成不算 INSIDE。清理、超寿命、自爆以及技术回收不触发战斗死亡分裂。

子怪位置使用父体周围半径 0.5 的黄金角偏移，逐一检查碰撞；受阻最多排队 20 tick，仍无合法位置放弃预留且无奖励。上限已满时直接抑制新子怪，不减少任何主怪配额。子怪寿命 600 tick，过期无击杀和金币，仍计入此前敌人剩余和清场条件。父怪死亡不清掉现存子怪，周期召唤停止。

周期生成者死亡时只取消未开始的周期，不取消已预留的有效分裂。每条队列持 parentGeneration 与 spawnReason，重试不重新随机数、不重复登记。全场 `primaryAlive + childAlive <= 224`，预留计入子怪容量避免同 tick 超限。

## 唯一伤害管线

`DamageIntent` 包含 sourceId、shotId/skillId、targetId、rawHp、damageKind、hitPosition、headshot、goldEligible。先检查比赛、目标存活、是否同场和合法来源，再计算伤害和免疫；结果中 appliedHp>0 才触发受伤、取消救援和金币。

玩家基础护甲使用 1.8 护甲点，减伤 `D*(1-min(20,armor)/25)`，不叠原版二次减伤。玩家共享 10 tick 受击冷却：期间非无敌伤害请求仍拒绝，不采用 vanilla 的“差额伤害”路径；60 tick 复活无敌更优先。无敌到期 tick 可受伤，区间为 [reviveTick,reviveTick+60)。伤害最终使 HP<=0 转 DOWNED 而非 vanilla 死亡。

武器对怪物的爆头、护甲、元素计算见武器章；有效命中后同 tick 第二发必须看到第一发导致的死亡。外部非模式伤害、跌落、溺水、窒息、岩浆、友伤和自爆伤害取消；只有本模式明确标记的敌人攻击和燃烧可伤玩家。

状态容器统一管理火、毒、减速、眩晕，计时可暂停。同一火焰来源重复命中刷新到 max(剩余,40)，不叠层；每 20 tick 1 HP 的燃烧由本插件计算，原版火伤事件取消，实体着火仅表现。火免疫不影响武器直接弹体命中，喷火器对火系直接伤害乘 0.5 后照常计算。毒每 20 tick 1 HP 持续 60，可致死；全部 DoT 无命中金币。多个减速取更强倍率，持续时间独立，过期从基础移动属性重算，不能反复乘到零。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/04-combat-algorithms.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

寻路保留仍有效且目标未移动一格的原生路径，按已有路径刷新间隔处理失效/结束/偏离路径；区域拓扑revision变化立即重算。避免每个刷新周期重置同一路径而绕圈。

Lil Bombie实际EMITTING自爆事件在实体移除后仍发布一次EXPLOSION_LARGE（中心脚上0.5格、数量1、偏移/速度0）与原版EXPLODE（音量0.8、音高1.2），不再调用原版爆炸伤害或破坏地形。

## 2026-10-14素材复核

早期[原服攻略](https://hypixel.net/threads/massive-guide-zombies-what-you-need-to-know-30-postitive-ratings-2-helpers-responses.1218161/)记载了静止烈焰人、守卫者Elder Gun式射击、Bombie召唤小怪、Inferno火球与火焰路径；[Dead End参考](https://w.atwiki.jp/hypixeljp/pages/225.html)补足5连发、末影系受击加速/免疫、Broodmother群体射击。行为采用素材；未测得的伤害、间隔和坐标采用上述项目设计值。

每个BOSS实际SPAWNED提交后在其实际脚点调用一次strikeLightningEffect，只有闪电表现，不造成雷击伤害或点火。Bombie爆炸为EXPLOSION_HUGE与EXPLODE音量1/音高0.9；Lil Bombie自爆及被击杀显示EXPLOSION_LARGE。守卫者/Broodmother的射线沿实际碰撞终点生成CRIT_MAGIC青蓝粒子、复用Elder Gun攻击声；射线被方块阻挡，死亡/倒地玩家不参与攻击。

Inferno火焰使用领域FirePatch，100tick到期，回合清理时移除。空格对场内观众投影原版FIRE方块，过期恢复真实方块；地毯/半砖脚面用FLAME粒子，保持客户端与服务端原有碰撞一致。火焰只通过敌方伤害管线点燃，保留原版地形，不蔓延、不烧毁方块。烈焰人从生成起停止物理运动，AI仍选择目标并发射火球；静止等待不进入卡怪恢复。

2026-10-14：战斗死亡立即从配额和敌对逻辑注销，原生实体血量置零并发送死亡状态3，保留20服务tick原版倒地动画，随后清理；回合跳转、回收和失败回滚直接清理。延迟死亡实体仍受原生伤害／掉落保护，关闭时取消定时清理并回收。SurfaceNavigation保留既有半砖支持面判断并恢复原版同层碰撞安全的直线节点跳过，减少空旷地面逐格拐弯；换目标需新目标距离平方小于旧目标的75%，有效路线的目的地移动不足2格不重建。小刀普通击退水平0.35／竖直0.2，拳套0.3／0.2，Boss免疫合同保留。

近战距离且视线可达时停止导航，不再持续追赶玩家脚点；击退施加后保留4原生实体tick的惯性，期间导航不重写控制器，普通stop不清除击退水平动量，技术暂停pin仍立即清零所有速度。

2026-10-15（头部实现于2026-10-20修正）：Guardian Zombie与The Broodmother在原生头盔槽佩戴MHF_Guardian签名头颅；守卫者僵尸保留青色皮甲，Broodmother保留金甲。头部随原生实体转动与同步，取消额外守卫者实体投影。来源：[原服怪物说明](https://hypixel.net/threads/useful-notes-for-zombies.1758197/)、Mojang官方MHF_Guardian材质；具体纹理采用官方模型头，原服贴图哈希尚未核对。Empowered Zombie在头上方2.05格显示SMOKE_NORMAL。Boss出生同时发送视觉闪电和插件标记的私有雷声，环境音过滤不吞掉该雷声。烈焰人使用4个ground_anchor；优先空闲固定点，额外配额再使用附近安全分离点。Chrome录像校准了南窗、发电站双箱右侧黄色底座、小巷白红车辆旁道路三处地标；脚点采用方格中心，另一小巷点仍为项目设定。原服全点精确XYZ仍未确认。4点原生体积碰撞与区域检查通过；此前不重叠/不移动的原生行为证据保留。

## 2026-10-18出窗修正

怪物在出窗阶段只由原生移动控制器朝室内落点行走，半砖窗沿由原生0.6格迈步高度通过，取消碰撞时强制跳跃；完成出窗的同一AI帧接续追踪玩家的寻路。正常出窗不设置上抛速度、不按弧线移动脚点、不传送。名义开口满足体型后仍要观察真实移动：持续20tick没有0.25格水平进展时，以每块20tick继续拆除剩余木板，每拆一块就重试通过。两只怪拥堵时保持单个破窗拥有者，不能叠加破窗速度；不能因VAULT阶段而无限暂停卡住检测。全部木板消失后仍保留既有卡住恢复流程，不能假造击杀或减少配额。

2026-10-18衔接与出生复核：确认越窗完成的同一P6帧继续执行INSIDE追踪，不插入额外停止/等候帧。对配套1.8地图30个窗外通道做站立格连通性深度核对；window_07归正到(25.5,69,2.5)，window_10归正到(23.5,68,-35.5)。非烈焰人、非Boss主怪统一使用已开启区域窗口的spawn深点，候选不安全则等待或选其他合规窗口，不回退到approach。Boss/烈焰人使用专用点，分裂/召唤子怪仍在来源位置附近出生。

2026-10-19窗后通道修正：即使同窗的其他怪已经拆出开口，仍先沿原生路线走到该怪出生窗的approach；距离该点水平不超过1格、垂直差不超过0.6格，才允许进入窗口通过阶段。入口容差覆盖原生整数格路线与小数approach间约0.85格的终点偏差。不能从深处直接朝室内landing直走而撞上通道侧墙。越窗完成时清除旧通道目的地缓存，在同一P6帧立即计算玩家追踪路线，不增加冷却或停止帧。窗前卡住的首次重寻路目标也改为approach；保留出窗拥堵时继续破窗的规则。

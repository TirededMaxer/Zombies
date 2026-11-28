# 玩家与救援死亡

## 状态模型

连接状态与生命状态分离，`CONNECTED/OFFLINE` 不能代替 `ALIVE/DOWNED/DEAD`。候场和结果模式由 ArenaState 控制。存活统计只认在线 ALIVE，尸体数量不参与团灭判断。

| 起点 | 触发 | 终点 | 核心处理 |
| --- | --- | --- | --- |
| ALIVE | 合法致死伤害 | DOWNED | 截断 vanilla 死亡、HP 设 1、拍外观、500 tick 倒计时 |
| DOWNED | 有效队友救援完成 | ALIVE | 原倒地点、保留 loadout/perks、满 HP、60 tick 无敌 |
| DOWNED | 500 tick 非救援倒计时耗尽 | DEAD | 停用技能、保留本回合 ownedPerks、观战 |
| ALIVE / DOWNED | 退出或掉线 | DEAD/OFFLINE | 同步完全死亡、取消自身/他人救援、保留尸体 |
| DOWNED / DEAD | 团队机器 | ALIVE | 仅在线，买家购买时安全点，同回合技能保留 |
| DOWNED | 下回合边界 | ALIVE | 在线保留技能，出生位复活 |
| DEAD | 下回合边界 | ALIVE 或离线 DEAD | 清全部技能，在线复活，离线不复活 |
| OFFLINE | 原 UUID 重连 | DEAD/CONNECTED | 清技能，观战，不能直接 ALIVE |

没有管理员普通 `/revive` 玩家命令、床复活、死亡屏幕复活或重新加入直接活人等第四入口。测试专用 fixture 不注册为生产命令。

## 基础玩家规则

基础 HP20，walkSpeed0.2，原版疾跑，正式存活/倒地阶段常驻挖掘疲劳V与生命恢复III，饥饿/饱和固定20，关闭自然回血；按独立的12 tick节拍回复1 HP；受伤后不额外延迟，也不重置恢复节拍。隐身、观战飞行和倒地固定位置只属于展示/权限，不修改 loadout。

吸收指 vanilla 黄色额外心，不纳入本模式，absorptionAmount 固定 0；Extra Health 是最大红心 +10。所有复活无敌是伤害判定窗口，不用吸收盾代替。玩家普通伤害冷却10tick，回血计时只由实际 appliedHp>0 重置；取消/无敌伤害不取消救援。

## 倒地原子事务

第一次致死时：取消 vanilla 死亡 → 设置 DOWNED 及 downGeneration → 保存固定脚坐标/yaw、当前手持/四件护甲外观快照 → 取消武器装填/未发 burst/购买窗口/修窗与救援 → 锁移动并清火/落距 → 真实玩家隐藏并显示躺尸 → 发布倒地 UI。重复伤害不能刷新500tick。

倒地创建当tick不扣bleed，下一模拟tick才开始；有效救援尝试当tick计第一tick。倒地者允许视角转动，不允许移动、跳跃、冲刺、攻击、使用、购买、丢弃；后续所有环境和战斗伤害取消。真实玩家仍由本插件持有并固定位置，不能真正杀掉变成 vanilla respawn screen。DOWNED 热键栏显示空；实际 loadout 不销毁。

尸体外观快照 immutable；弹药、金币、技能身份和护甲权威状态在 PlayerSession/Loadout。救起时从权威状态恢复，所以期间团队补弹有效。移速由倒地前有效技能配置恢复；本模式玩家没有额外敌方减速技能，不能随意重置为无 Speed。

## 救援判定

倒地固定脚坐标为球心，救援者当前脚坐标到球心距离平方 `<=4.0`，包含所有垂直分量，跨墙跨板有效，无 LOS、无朝向约束。使用 double 原值，不把范围改成水平圆柱或“眼睛距尸体头部”。

开始尝试有两种：在范围内进入潜行；已经潜行时跨入范围。要求救援者在线 ALIVE、本 tick 未受实际正伤害、无另一个救援目标。多个目标选最近倒地点，等距 UUID；成功后锁定直到结束，不每 tick 自动换人。

目标没有 owner 时，最早有效尝试占用；同一 tick 用输入序号，仍并列用救援者 UUID。一个目标最多一个 owner，一个 owner 最多一个目标。其他潜行者只能等待，不共享进度；owner 取消后他们须重新产生尝试（退出再进入范围或松潜行再潜行），不能静站自动接管。

每 tick 先验证 owner/target，任一不合法就 progress=0、解除锁；仍合法则进度+1，达到30tick完成，Fast Revive为6tick。持续有效救援期间 bleedTicks 完全不减。取消后当 tick 恢复倒计时；之后重新开始不继承进度。Fast Revive 不做重复倒地惩罚。

取消条件完整包括松潜行、平方距离>4、实际正伤害、owner DOWNED/DEAD/OFFLINE、target不再DOWNED、比赛终局/技术清理。技术暂停本身冻结进度且保留合法 owner，恢复时先重验位置和连接，不能静态暂停扣时间。

原生松潜行和走出当前受救者范围的事件进入P1安全队列，保留同一tick内松开再按下、越界再返回的取消边沿。取消前尚未执行的救援尝试失效；取消后产生的新尝试可在P5重新占用，进度从0开始。其他救援者在现有owner尚未取消时产生的尝试不进入等待队列，owner取消后必须有新尝试。松潜行同时清修窗进度。

完成时先 CAS 目标 stillDOWNED/downGeneration，一次复活；满当前 maxHP、60tick无敌、原脚坐标/yaw、恢复权威 loadout/技能、清尸体/边界/救援锁。无救援声音，TeammatesRevived 对 owner +1；无金币。需要1tick即可完成且 bleedTicks=1 时，只要owner持续有效就成功；没有owner先倒计时归零后再尝试无效。

## 完全死亡、回合和重连

完全死亡记 Deaths 一次，DOWNED 不计死亡。ownedPerks 保留至下一回合开始前，effectivePerks停用；正常尸体不删。在线 DEAD 隐藏真实装备/实体，提供受限制的观战飞行和四件观战工具。不能攻击、触发压力板/拾取、开箱、购买或充当怪物目标。

回合开始处理：在线 DOWNED 直接复活保留技能；DEAD 全部清技能后在线者复活；离线保持 DEAD 但技能清空。失去 Extra Weapon 删除槽3武器，不替换槽1/2；其他已持武器等级、当前弹药、护甲和金币保留。无需额外金币补发或自动恢复 Pistol。

重连首先处理外部状态恢复记录，若同一比赛仍活动且原席位有效，进入该场 DEAD 观战并清技能；本场完全结束则回大厅/原位置并恢复入场前物品。一个断线 episode 只记一次完全死亡，DEAD 已经掉线不再加 Deaths。重连后仍可以被在线买家 Full Revive 或下回合复活。

点击退出也等同离线完全死亡，保留该席位至终局，不给其他玩家顶替。点击“再次游玩”先永久离开本场并完成还原，再寻找新 WAITING 房间；旧场尸体维持到原清理条件，不靠再次游玩复活原场。

## 尸体和逐观察者显示

存活玩家位于地图边界内、但脚点没有区域归属时，视为未进入开放区域，P1使用既有最后安全位置恢复并在P10传送。区域查询返回空值不会触发技术暂停。

使用 ProtocolLib 的 fake player：独立 UUID/entityId，复制玩家 GameProfile textures/signature，位置 downFoot+Y0.05，按捕获 yaw 平躺，手持和四件护甲保持快照。不得用僵尸或仅头颅盔甲架代替。

包序列由1.8适配器封装为 add player info → named spawn → metadata/equipment → sleep pose；必要虚拟床只给该观察者发 block change，不改服务器世界。需要先让皮肤被客户端加载；补充默认 tab 暂留20tick后移除 fake UUID，仅清假条目不能移除真人。实际包字段/床方位由适配器集成测试确定并冻结为 fixture。

观察者为同场同世界48格内玩家/观战者，进范围/重连/chunk可见时重建，离开销毁。每个 viewer 保存已发送 entity IDs 和虚拟床原块；销毁时先 destroy entity/假tab，再恢复真正方块。两尸体床坐标冲突使用 per-viewer 引用计数，最后一个释放时还原实时服务器方块而非过期截图。

DOWNED个人边界红色提示采用既有配置 warningDistance2147483647、warningTime0、size60000000、center=downAnchor。任何复活、退出、终局或插件关闭必须恢复实际 world border。这个效果不是服务器真实世界边界移动。

尸体在完全死亡和断线后保留，任何成功复活、下回合尸体清理、比赛 teardown 删除。fullDEAD到同场重连不创建第二具；同玩家再次倒地使用新 downGeneration，不复用过期包回调。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/01-kernel.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

默认药水来源：2017攻略与已有录像支持生命恢复III；出于旧版论坛中Mining Fatigue I和录像中Mining Fatigue 5的冲突，本版采用录像观察的挖掘疲劳V（原生amplifier=4）。生命恢复III按1.8.8原生节拍50>>2=12tick，每次回复1HP；已移除没有Wiki依据的100tick受伤延迟。恢复计时独立于受伤计时，连续受击也不能无限推迟恢复。原生EntityRegainHealthEvent继续取消，由领域HP统一恢复以避免双倍回血。候场/完全死亡移除这两项，退出恢复原有药水。

2026-10-15终局：全员置为DEAD，清空全部技能并恢复20最大/当前生命，清除额外吸收，使用隐藏真实模型的自定义旁观状态（ADVENTURE+飞行）以保留指南针/设置/纸/返回床。正常回合中DEAD仍按此前约定保留技能至下一回合，以支持当回合团队机器复活。尸体显示在任意回合变化时清理，包括管理员向前或向后跳回合。

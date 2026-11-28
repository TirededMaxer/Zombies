# 武器系统

## 武器与等级

[完整数值表](appendices/catalog.md)列出 13 种武器的 30 个有效等级状态，以及范围、弹片、扩散、穿透、技能和命中金币。所有武器在三种难度采用相同玩家侧数值。Gold Digger 有 0 至 5 六级，其他武器 0/1 两级；显示 I 至 VI 只属于文案，不改变内部等级。

初始 Knife 放槽 0，Pistol 放槽 1；槽 2 为第二枪空位，槽 3 只有 Extra Weapon 时启用。Puncher 替换近战槽，不占枪槽。PracticeGun 只存在候场，不能升级、入奖池、进入正式 loadout 或造成奖励。

每件武器用 instanceId 关联服务端 Loadout；ItemStack 的 displayName/lore 只是投影，不能作为武器识别依据。1.8 没有 PDC，适配器可用自有 NBT 标记与服务端槽位 registry 交叉校验；非法标记物品不产生攻击。

## 输入与弹药

枪右键为一次射击请求；不在玩家停止输入后自动连续开火。近战左键挥击/实体攻击统一归一为一次 melee 请求，右键近战无攻击，取消原版剑伤害。枪左键或空弹右键请求装填；开着菜单、DOWNED、DEAD、切出比赛世界均不能开火。

枪械冷却独立持久于实例；切枪不能重置，包括Puncher击退技能的100/60tick冷却。Quick Fire 的实际间隔 `max(1,ceil(baseFireTicks*0.75))`，不缩短装填或 Puncher 独立技能冷却。首次开火立即允许，成功扣一发并设置 nextAttackTick；无弹只启动合法装填，不扣 reserve、不播放空弹声音。

reserve 是独立备弹容量，不包含当前弹匣。装填前 clip 未满、reserve>0、实例仍在当前槽且未装填；完成时 `moved=min(capacity-clip,reserve)`，clip+=moved，reserve-=moved。计时期间不先扣 reserve；切换武器保留原实例的换弹计时，P4遍历全部拥有的武器完成换弹。倒地、死亡、升级、武器替换取消计时且保持当时弹药。完成和开火同 tick 先完成。已在装填中的连续射击或再次装填输入静默拒绝，装填进度继续显示；命令和交易的失败提示保留。

团队补弹、Max Ammo、直购补弹、升级补满均直接更新权威 clip/reserve 并取消当前装填 generation。倒地/死亡期间只能由允许的团队效果修改 loadout，不能在复活时用旧倒地快照覆盖新弹药。

## 射击流程

1. 检查 ALIVE、活动状态、实例/等级、菜单、冷却、弹药；依据主线程眼坐标和实际视角生成 ShotId。
2. 每次 trigger 扣除规定弹药，快照等级、伤害、武器增益及开火者 UUID；确定本次随机散布并记录有效来源。
3. 对射线/投射物做方块与敌人 AABB 最近交点查询。玩家、尸体、图标、浮空字不是枪目标。
4. 逐目标调用 DamageService，同一 `(shotId,pelletIndex,targetId,damagePart)` 只处理一次。
5. 提交命中金币和状态效果；效果服务使用本次实际路径，不能重新抽散布。
6. 批量更新 ammo/XP、武器 lore 和受影响怪物 HP，按本武器通用效果配置播放一次开火音。

子弹通常为即时射线；火箭使用模拟投射物。服务器使用最新眼位置，客户端提供的命中实体只当输入提示。地图板块例外见地图章，墙和门始终停止射击。手持枪攻击近处原版实体不能绕过这套管线。

## 碰撞与伤害

射线范围和 projectile_radius 从武器定义读取；原点在玩家眼睛，零方向拒绝。对实际方块碰撞盒及敌人扩张半径 AABB 求最小非负 t。并列先方块再实体，防止贴墙命中墙后敌人；穿透按距离/逻辑 ID 排序，达到目标数或墙面停止。扩张仅用于命中，爆头用命中点相对真实 AABB 的上 30%，上下边界含端点；小子怪不爆头。

伤害依次为等级基础每弹/每片伤害 → 家族倍率和合法爆头倍率 → 护甲（真实爆头且支持 bypass 时跳过）→ 元素免疫/抗性 → double HP 扣除 → 整数金币。旧图依据 headshot_multiplier 判断爆头能力。监狱使用独立的 headshots_enabled 声明能力，枪械爆头采用基础伤害及护甲忽略，伤害倍率为 1，金币仍按爆头规则结算，Mega Critical 另加 2 HP。近战、喷火器、火箭及黑洞枪不生成枪械爆头事件。

怪物护甲减伤 `D*(1-min(20,armor_points)/25)`，枪系统敌方 noDamageTicks=0，独立弹片可同 tick 命中。金币按每个实际正伤害弹片/目标计，致死后剩余弹片不继续刷钱。普通击退按表累加，同 tick 总水平封顶 1.5、垂直 0.5；Boss 免疫。命中技能的视觉范围不扩大攻击范围。

## 各武器特殊逻辑

| 武器 | 特殊执行契约 |
| --- | --- |
| Pistol Ultimate | 一个 trigger 安排 tick 0/1 两发，每发各耗 1 弹、各 6 HP；只剩 1 发就发 1；倒地取消未发射弹；切枪/替换也取消，已扣出的首发不退 |
| Rifle | 48 格单目标射线，每次输入冷却校验 |
| Shotgun | 一次耗 1 弹，8 条独立散布射线，yaw/pitch 各在 [-6,+6) 度均匀抽样，12 格范围；每片 4.5 HP |
| Sniper | 64 格最多穿透 5 个目标，不衰减，遇实体不是立即停止但遇墙停止 |
| Rocket Launcher | 速度 1 格/tick、无重力、范围 40、寿命最多 80 tick；命中才爆炸，过期不爆；半径 3 线性衰减且 LOS；直击目标只吃等级直接伤害一次 |
| Elder Gun | 48 格最多穿透 5、beam 半径 0.12；命中眩晕 20 tick，重复取 max，Boss 免疫 |
| Flamethrower | 8 格、散布 10 度、无爆头；直接命中并点燃 40 tick；火系直接伤害 0.5 倍，免疫点燃 |
| Blow Dart | 单目标加毒 60 tick，每 20 tick 1 HP；减速 0.75 倍 40 tick；Boss 免疫这些附加状态 |
| Zombie Soaker | 对 Fire Zombie、Magma Zombie、Magma Cube、Blaze、Inferno 直接伤害 3 倍 |
| Zombie Zapper | 主目标外最多 5 个、5 格内额外敌人，按距主目标再 ID 排序；墙挡次级链，各为本次基础伤害 0.5 倍，不爆头、不递归 |
| Gold Digger | 每次升级 1500，逐级至 5；六级共用一个声音/粒子 profile |
| Knife | 基础 4 HP/10 tick、3 格；强化给 undead 额外 5 HP，先加再减护甲，不再执行 vanilla Smite |
| The Puncher | 普通 5 HP/10 tick、3 格；首次有效近战且技能就绪，对附近最近 3/5 敌人施击退 1.4/0.45；技能冷却 100/60 tick；附加击退不额外造成伤害或金币 |

补充设计：已射出的火箭保留射击时武器/技能快照，射手倒地不删除；离线射手的有效命中金币可记其仍存在的 roster wallet，但不使其复活。比赛终局后的任何投射物无伤害、无金币。持续团队 Insta Kill / Double Gold 在实际命中 tick 取当前团队状态，不能把曾有增益永久附着在子弹上。

尸体/模型枪只是快照，不能拿来再次开火；物品耐久、攻击附魔和 vanilla 伤害均不影响业务数值。弹药 UI 使用 clip 与 reserve 当前值，界面原生经验等级显示由 UI 章统一管理。

## 升级事务

在 Ultimate Machine 右键，要求已通电、ALIVE、距离合法、当前手持可强化武器/近战、未满级、1500 金币。一次事务扣款、level+1、取消装填/未发 burst、按新容量补满弹药并换投影。失败无扣费。每级前后效果 profile 不变；Gold Digger 多级升级也不能改变粒子数量、颜色或声音音高。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/04-combat-algorithms.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

近战不使用WeaponInstance.nextAttackTick限制。正式原生输入每tick采样EntityPlayer.ar/as挥手状态；同一原生挥手周期只接受一次近战，周期重启后可再次挥击。挖掘疲劳I控制原生挥手长度；切换武器不绕过该周期。Puncher自身击退技能冷却仍保持独立。

原生ARM_ANIMATION对同一局内连接的枪械／练习枪补发左键换弹输入，解决冒险模式对地面／墙面不触发LEFT_CLICK_BLOCK的问题；保留原生挥手包，近战不经此补发路径，仍由原攻击／交互输入按挥手周期判定。

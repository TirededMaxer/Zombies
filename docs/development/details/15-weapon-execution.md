# 武器请求 弹体与命中提交

所有13武器30等级的完整值见[武器目录](../appendices/catalog.md)。本章将输入、实例、射线、特殊攻击、状态和金币连接为一次明确请求，不重复维护数值表。

## 攻击上下文

合法请求构造AttackContext：matchId/generation、actor/connectionGeneration、inputSequence、weaponInstanceId/generation、levelDefinition、实际selectedSlot、眼坐标、归一方向、simulationTick、玩家有效技能快照。shotId是该场唯一正long，pelletIndex从0开始。已经射出的弹体持ShotSnapshot，不能持可被升级修改的WeaponInstance引用。

守卫按统一顺序检查场次、在线ALIVE、ROUND_ACTIVE、当前真实实例、菜单/动作冲突、冷却和弹药。失败不扣弹、不消耗战斗散布随机数、不取消已有救援；空弹通过装填守卫后取消救援并装填。正式攻击成功先取消本人的救援/未提交修窗，随后扣弹和安排冷却。监听取消原版伤害、耐久、右键物品效果和掉落。

## 一次射击的不可分割修改

在扣弹前构造所有可静态验证的定义与路径参数；扣弹提交后由同一调用完成即时射线结算。内部异常无法安全回滚已经发生的目标死亡、分裂或金币时进入技术暂停/中止，不能只返一发弹并保留击杀。普通未命中是成功射击，合法消耗一弹与冷却。

射线按真实墙面停止点及目标交点排序。每个正伤害提交返回appliedHP、killed、gold、status和实际hit点；Wallet消费者即时记同场shooting roster，下一次命中读到更新后的目标生命。GoldAward和MobKilled分别记录，不能从伤害数再推算击杀奖励。

## 射线与目标选择

射线起点为实际眼坐标，范围来自该等级；DDA使用supercover遍历，在多轴边界同时触碰时检查所有侧格并去重，包含栅栏高于所属块的碰撞部分。方块以平台原生多AABB为真相，未加载chunk抛资源故障并暂停，不能隐式生成或把未知块当空气。

即时细射线不扩张方块；实体盒按定义projectile radius扩张。Elder的0.12覆盖通用0.05。实体与方块t相等方块先；单目标取首个，Sniper/Elder取墙前最多5个不同ID。窗口板例外必须基于ray起点所在内侧和该窗白名单，不能全图所有木板通透。

爆头由原始AABB上30%和clamp后的实际表面点判断；Magma Cube/Silverfish/Endermite禁爆头。headshot倍率1的武器不产生爆头或绕甲。穿透不衰减；金币逐实际新目标正伤害独立结算。

## 特殊武器执行表

| 武器 | 执行顺序 | 单独的去重/取消范围 |
| --- | --- | --- |
| Pistol强化 | trigger首发立即；第二发due=T+1，重新确认实例/手持/ALIVE及有弹，各耗1 | 同trigger不同subshotId；切换、倒地、替换取消未发第二发 |
| Shotgun | 一次耗1，8片各抽yaw/pitch[-6,6)，依pelletIndex结算 | 每片可以同目标一次；目标死亡后余片无伤害/奖励 |
| Sniper/Elder | 同一ray最多5目标；Elder正伤害附眩晕20 | 每目标一次，Boss不眩晕 |
| Rocket | 一次创建独立模拟弹，速度1，无重力，距离40、寿命80 | 弹体generation；碰撞只爆一次，超距/过期只删 |
| Flamethrower | 8格10度散布的直接命中，火系直接0.5；合法目标点燃40 | 直接伤害和火状态不同part，DoT不发命中金币 |
| Blow Dart | 单目标直接伤害，毒60、每20tick1HP，慢0.75持续40 | Boss拒绝毒/附加慢；同种刷新不重置脉冲 |
| Soaker | 火系家族直接乘3，再进行合法爆头/护甲 | 不借粒子范围增加命中目标 |
| Zapper | 主目标命中后，主目标周围5格最多5额外目标，距/ID排序，LOS，各基础0.5 | 次级不爆头、不递归；次级间不再链式选择 |
| Knife强化 | undead基础加5，然后统一护甲；近战3格 | 原生附魔只显示，不追加vanilla Smite |
| Puncher | 普通命中5HP；技能就绪时最近3/5敌击退1.4/0.45，100/60tick冷却 | 附加击退无伤害/金币；Boss占选择位但免冲量 |
| Rifle/Gold Digger | 单目标射线，等级只读当前snapshot | 强化不重置实例之外的旧弹体数据 |

Pistol第二发的眼坐标与方向在实际子发tick读取，武器等级/技能以已提交trigger快照为准；由于切换/升级会取消子发，不会借升级后的新实例继续旧burst。第一发只剩一弹时第二发自然取消，不自动借装填创造多一发。声音合并按效果2tick最小间隔，不能删掉第二发伤害。

Zapper以主目标实际命中时脚点作中心；记录额外目标快照后逐个重验仍存活。已经被主发杀死的主目标不再次计入次级，列表里被先前次级杀死的目标后续跳过；不能补选第六个延长上限。

## 火箭与敌弹

每个模拟tick先截取不超过剩余射程的运动线段，对扩张方块/实体做扫掠球；最早碰撞固定actualHitPoint。火箭直击目标只接受等级直接伤害一次，其他敌人用脚到爆心d<3的线性衰减，并有方块LOS。怪物爆炸用定义完整技能HP，无玩家火箭式衰减。处理后移除弹体及索引，P9才判断清场。

射手倒地/离线不删除已射弹；使用仍存在旧场roster的钱包和统计归属，不写其新场钱包。终局一律失效，无伤害、金币、分裂或掉落。弹体不需要真实箭/fireball实体来提供伤害，展示端只投影实际当前位置。

## 伤害提交及状态

有效伤害顺序为基础及武器家族修正、爆头、护甲、元素抵抗、当前团队InstaKill、HP扣除、金币与状态。Double Gold/Insta Kill在命中tick读取，不固化到整条火箭寿命。原正常伤害为0时InstaKill不绕免疫杀怪；Boss正常伤害。

直接命中火/毒状态归属最后有效施加者，刷新end=max(old,T+duration)，保持nextPulse。火毒可共存，P6先fire后poison，目标死亡则后续跳过。周期1HP是实际伤害，无护甲二次运算、无金币；Boss免疫逐字段判断，不能把所有Boss统一禁火。

## 装填与补弹

RELOAD创建generation和dueTick，不先扣reserve。到期在P4核对仍拥有该实例、在线ALIVE、没有取消，再搬min(capacity-clip,reserve)。切换保留原武器换弹；升级、替换、倒地、死亡或团队补弹增加generation并取消未来完成，已搬弹不重复。INTERMISSION可装填，暂停冻结due比较，终局取消。

购买补弹、Max Ammo和团队补弹都通过同一fill方法：clip/reserve设当前等级容量、取消reload；合法队伍效果可修改DOWNED/DEAD权威loadout。救援恢复只重新投影该loadout，不能回放倒地时旧弹量。

## 近战与击退

近战从实际眼方向查3格目标和方块LOS，空气挥击不加金币；频率由原生挥手周期和挖掘疲劳V控制，每周期一次；WeaponInstance不为近战设普通攻击CD，不能通过同次Bukkit挥击与实体事件打两遍。累计击退按每tick水平1.5/Y0.5封顶，由实际攻击起点算方向，零向量回退射击朝向再+Z。Boss免疫后不产生人为位置跳动。

验收必须核对clip、reserve、readyTick、各目标HP/armor、receipt/event数量、各状态期限、死亡子token、金币及实际路径，而非只核对枪声或一条伤害消息。

## 战斗服务与场次服务图的交接

WeaponCombatService持有单场matchId、主线程owner、战斗散布流、shot序号、已接受请求回执、待发burst、已发rocket、状态容器及本tick冲量。它不自己查Bukkit全服玩家，不自己调用实体remove，也不自行判断回合清场。以下端口是完整服务图必须提供的业务连接，缺一项不能开放游戏入口。

| 端口 | 输入与返回 | 接入方必须保证 |
| --- | --- | --- |
| guard | actor、connectionGeneration、formalAttack→ReasonCode | 正式攻击仅ROUND_ACTIVE；装填允许INTERMISSION；阶段、连接与比赛generation重验；失败零修改 |
| roster | actor→原场PlayerSession | 使用原场固定参赛记录；射手离线或进了新场，旧弹体仍不得给新场钱包加钱 |
| aim | actor→实际眼坐标/归一方向 | 发射时读取平台主线程值；第二发重新读取，不用客户端提交的任意坐标 |
| hostiles | 逻辑ID→当前活敌 | 单一registry；真实实体映射、死亡及子token由MobController管理 |
| ignoredBoards | 本次ray起点→方块白名单predicate | 仅合法内侧窗口板；不能全局忽略木板或门 |
| cancelConflicts | actor→取消结果 | 攻击/装填成功路径取消救援与未完成修窗；拒绝攻击不调用 |
| hit/periodicHit | Shot/状态归属、目标、DamageResult、命中点 | 同步完成首次致死、取消AI、子怪预留、原生移除、击杀统计与drop计划；回调返回前registry已无死目标 |
| teamBuffs | 命中tick→DoubleGold/InstaKill | 实时只读当前队伍增益，不用发射时旧值 |
| impulse | 活敌、已合并限幅delta | 只给仍活同场实体叠加本tick冲量；保留既有运动/向下速度，不当作瞬移 |
| trace | Shot、实际起止、路径kind | 只登记P10展示计划；发包失败不能抛回付款或返弹路径 |

P4移除非周期控制状态并完成装填；P5按输入顺序请求即时攻击；P6处理到期第二发、火箭、周期火毒、冲量；P9读取主怪/子怪/有伤害弹体及未发第二发数量。首发已杀最后一个目标但仍有合法第二发时，不能在P5提前跳下一回合。所有阶段只调用一次对应服务入口。

damage.commit之后必须先完成hit死亡回调，才允许同shot后续穿透、弹片或链目标继续；周期回调可同步删除本目标状态，状态迭代使用ID快照并重验对象，不在可被回调修改的map iterator上继续。先移除已碰撞rocket再回调爆炸，避免回调异常重试再爆一次。

接受的requestId回执关联actor及weaponInstanceId，重投返回原结果且不再次扣弹、绘制轨迹、递增shot或抽散布。接入层在查业务回执前仍校验当前场次/连接generation；不能因为命令曾成功就把旧连接认成当前连接。拒绝回执不阻止之后新的合法请求。

终局调用terminate清burst/rocket/status/impulse与任务索引。单枪替换只撤尚未发出的旧instance任务，已发弹体仍用独立ShotSnapshot；实体死亡只清该目标状态，不顺便清射手的其他弹体。上述接口已部分进入代码；是否接入可玩服务图与实际平台验证，以[实现进展](../implementation-progress.md)为准。

显式requestReload与fire共用回执，但回执还包括connectionGeneration与操作类型；同UUID不能把已成功fire改当reload，也不能给后来连接重放旧结果。先校验当前场次/连接，再读取缓存；terminate后的旧成功回执也不能恢复动作。满clip、近战、无reserve、已有reload或生命不合格均先拒绝，不取消救援/修窗，不借弹、不抽散布。

cancelInstance只撤该instance未发burst，已飞rocket保留。Puncher技能冷却按实例保留至原到期tick，切枪不清除；P6清理已到期的冷却索引，终局统一清空。P9读damagingProjectiles前重新剔除已因换槽、装填、generation变化、倒地、断线或耗尽弹药失效的burst；取消在本tick生效，不能为了等下一tick才清旧任务而拖延回合。尚合法的下一tick第二发仍计入清场阻塞。


## 原生窗口射线例外（D76）

WindowBulletPolicy按本次实际ray origin的RegionGraph所属已开区域选对应window，只把origin在由spawn→inside_landing定义的水平内侧、且当前block完全等于原board snapshot的位置列入不可变白名单。横向法线为零时不放行，不扩大到同类木板、门或其他区域；板已换成别的材质不忽略。每次新的子弹/火箭位置重新查询，本次同步射线不共享全图旧白名单。

30个采用窗口的spawn/inside landing相对board中心方向已检查，内侧均正、外侧均负。WindowBulletPolicyTest6项使用实际RegionGraph/RayQuery与采用位置、明确测试地板/板盒，验证室内放行、室外拦截、未开区域、原板材质变化、异区隔离，以及穿过合法板后仍被下一堵墙拦截。没有以完整方块测试盒冒充原生pane/半砖形状；实际BukkitCollisionWorld多盒及真实地图射线仍须运行验收。

## 2026-10-12 弹药显示与总量纠正

原服候场手枪画面为物品堆叠10、经验等级300；武器资料的Ammo表示包含弹匣的总容量。历史JSON字段`reserve_capacity`沿用原资料总数，加载时保留为`totalCapacity`，派生真实备用容量`reserveCapacity = totalCapacity - clipCapacity`，不可再次把弹匣加到开局总量。手枪普通级10+290=300，强化级14+434=448。补弹/购买/升级填满这两个派生容量；装填只将备用转入弹匣，保持总数；每一发实际射击扣弹匣并使总数减1。

所有持有枪械的ItemView.amount逐帧等于权威clip，近战仍1；空弹匣保留带身份NBT的0数量枪械，原生客户端以红色0显示，不能删除物品或读回数量作为战斗依据。当前采用最大弹匣50，均在1.8原生计数范围。仅ALIVE战斗中的当前选中枪械投影经验等级clip+reserve；切换枪械立即切换，近战/候场/倒地/完全死亡为0。装填期间经验条按剩余模拟tick从0增长至完成，其他时间清空；技术暂停不推进。进度及总数随P10失败重试，不重放射击或补弹。

2026-10-12补齐打空自动换弹：每次真实发射后clip为0且reserve>0，立即beginReload(该发射tick)，无须再次右击；强化手枪在第二发实际扣弹后同样执行。剩余弹药为0时不创建装填，空枪仍显示0。保留第一发与第二发伤害/特效和发射回执，回执重试不重新扣弹或重启装填；切枪/倒地/救援取消仍使用已有动作代次规则，不增加装填或空弹音效。

2026-10-18近战修正：小刀和击退棒的直接命中复用1.8.8 EntityLiving原生击退，含速度折半、0.4基础冲量、击退抗性及疾跑附加冲量；不调用原生伤害。普通持枪/工具/空手接触仅追加击退，不追加伤害或金币，保留左键装填。击退棒原有范围技能独立保留；Boss免疫及固定烈焰人位置规则继续有效。近战不进入ORB_PICKUP命中确认声音分支，枪械仍保留。

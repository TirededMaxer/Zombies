# 怪物生成 导航与技能执行

属性、装备和技能参数逐项采用[怪物目录](../appendices/catalog.md)；本章将这些定义连接成可实现的实体控制。主怪和子怪共用伤害、状态和销毁入口，来源与配额身份分别保存。

## 属性与模型的生成计划

SpawnPlan在生成前冻结familyId、visualId、difficulty、round/wave、maxHP、movement、armor、技能定义、父ID、来源和位置。属性增量按阶段继承，装备版本独立挑选；不能让后续回合更新已经存活的怪。子怪采用实际生成阶段，不复用父体旧属性。RIP R5 Bombie是唯一允许首个可用Boss基线向前使用的已登记特例。

此处冻结以当前实际尝试为单位，bornTick在真正成功时生效；跨失败尝试不保留旧bornTick。逻辑ID/选窗偏好跨主怪重试稳定，子怪parentAnchor在排队时冻结。真实尺寸、alley Boss位置、chunk及注册后验证、临时handle和orphan责任统一取[D55出生细则](23-rejection-placement.md)，不能以自然语言选窗或假Geometry补正式端口。

实体构造和注册分两阶段：先预留容量与逻辑ID，创建未进入业务registry的原生实体，移除自然目标/攻击AI，设置必要导航、装备、掉落率、原生HP投影和自定义属性，再插入世界并验证实际AABB。最后一次提交token为ALIVE及registry索引；任一步异常移除临时实体、释放容量、保留原token并增加故障次数。不得把异常生成计作击杀。

外观的原版实体种类、baby/size、四件装备、手持物、染色、头颅与Guardian附件全部读取visual条目。装备附魔只为外观，不能增加DamageService伤害。不得生成自然随机帽子、随机武器、原版Magma二次分裂或未经定义的掉落。纯视觉Guardian没有服务器碰撞体或第二份生命。

## 每只怪物的控制帧

按逻辑ID排序执行以下顺序；本帧已removed的对象立即跳过。

1. 检查实体句柄、世界、generation、HP与registry一致；句柄丢失为技术故障，不伪称玩家击杀。
2. 过期非周期状态在P4已移除；本帧读取当前有效眩晕/减速。眩晕不取消先前飞出的弹体。
3. 立即剔除失效目标；到目标选择周期重新按脚点三维距离、roster顺序、UUID选最近ALIVE。
4. 根据窗口阶段推进APPROACH/BREAK/VAULT/VAULT_PENDING；未进入INSIDE不启用室内路径和越窗后的周期召唤。
5. 室内检查技能READY/WINDUP/EMITTING/COOLDOWN，动作锁阻止蓄力期间普通近战。
6. 没有技能占用时更新导航并在首次spawn+10及后续冷却合法时近战；计算范围和方块LOS，提交唯一玩家DamageIntent。
7. 处理到期周期召唤、卡住监控和位置索引。已死亡对象不继续该帧的后半部分。

目标选择20tick、正常路径10tick、偏离路径15tick按定义运行；不要求每只怪物每tick重新扫描全部玩家和地图。给新怪建立绝对dueTick，错峰调度不能延迟首次合法行为超过合同规定。

## 窗外与翻窗

APPROACH导航到出生窗外锚点；存在板时申请WindowService唯一breaker。占用失败保持等待，不在另一个AI内修改木板。BREAK每20tick只能完成一板，距离使用实际眼坐标到窗中心的严格平方<9；脱离、眩晕、死亡或目标窗无效释放owner和未提交进度。

最后板拆完后转VAULT；暂停普通导航，按12tick弧线更新真实位置并保留可受击资格。首帧i=1，u=i/12，弧顶0.35；末帧安全点再次验证。成功进入INSIDE才设hasExitedWindow=true；途中致死不触发Magma/Enderman分裂。无法站立转VAULT_PENDING，按20tick重试并纳入故障监控，不能把实体永久卡在墙中。

窗口归属记录在SpawnToken/MobState，攻击者换目标不改变其已选窗。门开启改变区域导航revision，现有室内路径失效重算；不得据此给实体跨墙瞬移。

## 技能的公共调度

READY只有定义范围、目标资格、LOS成立才开始WINDUP。保存技能generation、目标UUID和开始tick，视觉服务从这一份计划画蓄力。WINDUP到dueTick再次验证；不满足则取消未发部分并从取消tick开始正常冷却。EMITTING每次发射前同样检查，在最后一发提交后进入COOLDOWN。目标换人不能把同一蓄力自动转嫁给新人。

投射方向为实际发射坐标到该发射tick的目标位置，散布使用战斗随机流；视觉只读已确定方向。火球/箭进入ProjectileService，不调用vanilla射击生成第二枚真实伤害弹。重力在位置推进之后应用；敌弹半径0.15、寿命100，扫掠检测最早方块/玩家命中。

| 家族 | 状态结束动作 | 取消/死亡边界 |
| --- | --- | --- |
| Lil Bombie | 2格内开始20tick蓄力；2.5格6HP爆炸后自爆移除 | 被玩家提前杀走正常击杀；成功自爆不算玩家击杀 |
| Fire Zombie | 合法近战正伤害后尝试附加40tick火状态 | 被无敌拒绝的攻击不点燃 |
| Blaze | 16格，20tick蓄力，3发间隔6、速0.6、4HP；最后一发后冷却80 | 每发重验；火系免点燃；无爆炸范围 |
| Skelefish | 18格，10tick蓄力，速1.2重力0.05、4HP箭；冷却40 | 越窗后每100tick且有存活玩家位于4格内时最多1银鱼，存活子怪上限3 |
| Bombie | 3格开始30tick蓄力；4格10HP爆炸，冷却100 | 爆炸不自杀，不破坏地图；有效LOS才伤害；每200tick尝试召唤2个Lil Bombie，同父上限4 |
| Inferno | 20格，20tick蓄力，5发间隔5、速0.7、6HP、爆炸半径2；冷却100 | 近战点燃40tick、路径火焰100tick；不召唤Blaze |
| Broodmother | 20格内全部可见ALIVE玩家各一道Elder Gun式射线，20tick蓄力/80tick冷却/8HP | 死亡、倒地或遮挡玩家不参与；移除旧银鱼召唤 |
| Guardian Zombie | 18格射线、16tick蓄力/40tick冷却/5HP与近战 | CRIT_MAGIC青蓝射线与Elder Gun攻击声 |
| Enderman Zombie | 受击后60tick移速×1.35，免疫击退/减速 | 越窗战斗致死2 Endermite，子怪超过8格时每40tick尝试安全传送 |
| Magma Zombie | 普通追击近战 | 越窗战斗致死3 size1 Magma Cube |

表中值与采用材料同步；完整属性阶段和技能免疫仍读取定义。近战强度按基础*(1+0.02*(round-1))*难度，技能只乘难度；玩家护甲和10tick冷却在玩家管线计算一次。

## 死亡与子怪预留

战斗致死先提交removedReason=COMBAT并使其不可再次受击；计算子怪触发资格、父代局部上限和96全场容量，先预留每个合法子token，再移除父体索引。随后发布唯一MobKilled、统计归属、合法道具掉落和视觉死亡。clean/expiry/self-explosion使用独立RemovalReason，不能消费击杀事件。

子怪初位为半径0.5黄金角，逐个查实际碰撞与已开区域；受阻排队最多20tick，未生成预留仍阻止清场。达到容量时抑制新子怪且无奖励，不削减主配额。父亡后已有子怪保留；未开始的周期召唤取消，已预留的战斗分裂继续。子怪spawn+600到期移除、无击杀金币，Magma Cube永不获得普通命中金币。

父代3/4/9上限限制周期召唤，计算活子怪加未生成预留，避免同tick超额。Broodmother死亡额外5只受全场96上限，不被周期9上限吃掉；父亡后不再周期召唤。子怪预留在queuedTick+20即过期，不在截止帧追加一次尝试；成功生成时才固定bornTick、当前回合/波次属性和外观。重试保留原逻辑ID/父ID/黄金角站位，不重抽种类或偏移。

周期绝对due以父体spawnTick为基准；未越窗或当次眩晕时跳过本次召唤并进入下一个正常周期，不把过期机会积攒为恢复时爆发。子怪尝试按parentId、childIndex、reservationId稳定排序；死亡顺序决定预留容量先后，不能让hash map迭代顺序决定实际生成顺序。到期子怪在P8清理，P5/P6已发生的有效战斗死亡仍走其正式归属。

## 生命周期服务和注册故障

MobContent把24个外观、死亡/周期子怪规则、128/96容量和600寿命编译成独立不可变定义；Magma Cube size1来自战斗定义，不能因visual条目没有size而回退到随机原生大小。ProfileSnapshot持有这份编译结果；属性和外观分别解析，RIP R5 Bombie仍使用登记的早期例外。

MobLifecycleService持有唯一hostiles/entries、主怪/子怪计数、带父ID的预留、移除原因、原场击杀归属与有sequence/tick的已提交事件。SpawnPlan带match、逻辑ID、难度、round/wave、出生tick、origin、parent、属性和外观；平台必须先登记可清理的临时native handle，再插世界和返回真实feet/AABB。spawn抛错时remove(SPAWN_ROLLBACK)必须幂等清该handle。

普通生成错误保留主配额并由RoundScheduler按20tick/最多10次重试；子怪普通失败在其20tick窗口内重试后无奖抑制。原生回滚本身失败是不可恢复SpawnFault，主怪也不等待十次：立刻中止，记录orphaned ID作为仍有清理责任的对象。terminate先尝试全部orphan和已注册实体；一项失败仍继续其他项，保留失败对象，下次维护重试，不以计数归零掩盖原生残留。

HP致死已由DamageService提交；combatDeath只在该HP确实为0时执行一次。先预留子怪，再取消状态/破窗/AI，确认native移除，最后释放主怪scheduler token、更新registry与击杀归属。COMBAT/EXPIRY/SELF_EXPLOSION/CLEANUP分开事件；生命周期内部先缓冲已提交事件，由P10消费者处理，生成回调中的展示异常不能把成功注册误报成可重试生成失败。

## 卡住与故障

记录进展参考脚点和stuckStartTick，600tick内地面怪净水平位移至少max(0.25格, 两倍实际体宽)，Blaze净三维位移至少0.25格、发生正伤害或执行合法近战攻击视为进展。正常蓄力/翻窗显式等待可扣除，但不允许未知状态无限暂停监控。恢复先重算路径，再按既定窗口/同已开区安全点退让，保留HP、状态、token与统计身份；已经进入地图内的怪物恢复搜索排除当前脚点周围max(0.5,身体宽度)范围，不能把传回原点计为完成恢复；恢复次数仅用于诊断，同一实体可以再次脱困；无合法恢复点仍按地图故障处理，保留配额和击杀账目。

原生目标、位置、HP与导航适配需要运行探针；探针失败不得回退为穿墙移动或vanilla攻击。测试应区分纯算法帧与真实导航验收。


## 固定原生模型与导航适配

MobAppearance在编译时将24外观转换为8原版实体类型、五个原生装备槽、baby/size/angry和纯显示Guardian附件；共73件已配置装备、38个皮革颜色与3个完整签名头颅。NativeMobEquipment生成规范id/Count/Damage/tag，display.color与SkullOwner的Id/Name/Properties/textures/Value/Signature保持采用值；空AttributeModifiers防止装备改变原生攻击/速度，Unbreakable与掉落率0不替代领域护甲。Guardian保持单独显示定义，不注册第二个服务器碰撞体。

NativeMobPlatform只能绑定READY实例，先登记临时逻辑ID/native ID清理责任再赋外观、属性、位置并在allowSpawn范围注册CUSTOM。最后再清goalSelector/targetSelector，防止Skeleton装备setter重新安装原版射击AI。实际几何来自native feet/AABB/眼高，生成与落点验证真实StandingSpace/SafePositionQuery；寻路将绝对movement设置一次，Navigation倍率1；每次寻路将FOLLOW_RANGE设置为max(64,ceil(目标欧氏距离)+16)，使默认16格搜索范围的狼/小型怪与同场全区域目标选择一致，避免每次固定分配整张地图的搜索缓存；OFF_PATH为当前节点三维距离平方>2.25。原生HP归一投影为正20HP比例，领域Boss高HP不受native1024上限截断。受控实体统一使用SurfaceNavigation：保留原生路径生成、移动控制和碰撞，按实际宽度判定到达：脚点接近节点下方真实支撑面或原生节点高度时均可推进。地毯等薄覆盖物使用真实支撑高度，半砖边沿已经处于原生节点高度的身体保留原生到达判断，避免重算路径后反复退回较低的起点格；依次推进节点，不做跨节点直线捷径。

自有比赛副本的内存Spigot设置将monsterActivationRange与animalActivationRange设为0，再构造敌人，使其defaultActivationState为true；避免默认32格范围及无原生goal target时的每四tick停一tick影响领域AI的20tick节奏。设置仅属于该比赛世界对象。

受控子类在pause/vault时跳过原生t_，防止重力和移动控制在两次领域帧之间推进；活动geometry解除技术pause，landing/recovery实际传到安全点后才解除vault。Magma size1且die仅标移除，不调用自然分裂。原生所有owned受伤/owned近战输出先取消；正式玩家近战输入桥必须仍对已取消事件归一，不能因取消标记丢输入。真实世界固定18000且不走昼夜循环，阳光燃烧不能新增独立模式伤害。

自定义类用于冻结tick，但1.8 EntityTypes按具体class查协议ID：NativeMobTypeAliases仅加入class→原版ID/name，原版ID→class和name→class表完全不变。多场引用计数，最后一份lease且本插件实体确实清理后才移除自有alias；不构造Entity/World做数据测试。固定相关源码指纹见build/compatibility-sources.json的native_mob_source_inspection。D54登记这些工程选择；实际native生成、碰撞、追踪、寻路和客户外观仍需获准环境运行验收，不能用离线NBT/registry测试替代。


## 原生战斗端口组装实现（D76）

BukkitCombatPort已实现完整ArenaCombatServices.Port方法，连接同READY world的NativeMobPlatform和MobSpawnPlacement。构造阶段不要求loop或BukkitArenaPlayers，避免“loop依赖combat port、player port又依赖loop”的环；构造领域combat/economy/loop和player bridge后，SERVICE一次attach精确profile/life/world、实际combat.remaining economy及已绑定player port。BukkitArenaFactory已按此顺序实例化并登记完整Graph，生产Runtime按恢复审计、固定依赖和大厅条件安装房间；真实服务端仍未运行验收。

生成使用真正原生宽高预检、已开窗/安全Boss/子怪位查询和真正native注册。SPAWN_ROLLBACK移除临时句柄但不丢稳定窗偏好；取消动作与正常移除释放偏好。geometry/eye/path/movement/navigate/stop/vault/landing/recover/pin/impulse转交固定原生平台；冲量先核对同一仍活Hostile权威，生命/数量仍由同场Lifecycle持有，不能因native消失假造击杀。

玩家目标和操作重验精确CraftPlayer/recovery handle代际、READY同世界、在线ALIVE、ADVENTURE/无飞行、资产不受恢复保护与实际当前frame。目标盒是原生AABB，武器眼/方向是执行时getEyeLocation。武器操作额外要求服务端当前槽和完整UI预期NBT，match/owner/weaponInstance等于当前Loadout选中枪；名称不能授权攻击，未投影的旧物品也不能授权另一把新枪。打开非CRAFTING容器拒绝射击；实际默认ContainerPlayer/CraftInventoryCrafting路径已对固定源码核对。当前等级/弹药/护甲仍用领域值，护甲点只算一次。

玩家击退以既有速度加采用水平/竖直增量，水平为脚到伤害来源的XZ单位向量；同点没有假方向或随机数，保留已有垂直运动。DoubleGold/InstaKill从实际绑定的同场PowerupController当前tick读取，不在native端另维护Buff。修窗取消后的提示只登记诊断，实际owner已被现有WindowService取消。

实际武器路径、敌弹移动/碰撞和技能阶段诊断冻结match/sequence/tick/source/actor/family/from/to，4096有界；溢出只丢装饰记录，回调不执行IO或UI。P10 Output消费mob/hit/player damage及准确trace前缀；失败保留，成功仅移除捕获前缀。Factory必须提供持久化/显示消费者，不能空成功；旧trace不能重复播放已有ArenaWeaponEffects/ArenaMobEffects的射击/蓄力。真实敌弹外观、玩家hurt反馈、日志统计仍待完整绑定，没有生成第二条vanilla伤害弹。

关闭要先没有领域怪物和未消费trace，再关闭位置偏好/native实体与类型alias；native关闭失败不宣称端口已释放。物理/导航/速度/真实玩家NBT及实际Output目前只有编译证据，未运行Minecraft；完整原生Factory、原生经济/输入/命令和进程安装仍须实现。


敌弹客户端模型已由BukkitArenaPresentation接入：P10读取EnemyCombatService当前Shot副本，Skelefish用对象60箭、Blaze用对象64小火球、带爆炸半径的Inferno用对象63火球。对象仅存在于精确viewer资源scope，按当前位置/速度生成和更新，命中/到期/离开视野/未知区块/技术暂停/终局均撤除，重建使用新原生ID；不创建vanilla服务端弹体、不增加碰撞或伤害。出生方向不得归一化零向量，每tick的位置/速度投影约束客户端预测；客户端视觉插值仍需实际验收。对象生成与LivingView共用同一部分回执/销毁路径，速度包失败后仍持有已生成对象，完成该回执后再销毁。

2026-10-14越窗路线：第一步在窗外对齐当前开口中心；随后升到最低无碰撞跨越高度，沿中心线跨过下沿半砖，进入室内后下降到原落点。继续12tick，全段每0.05格用真实方块形状检查；仅拆当前体型所需木板。window_10/28旧出生点偏边，斜线跨越会碰保留板/窗框，该路线已用配套地图30窗×原生成人/小僵尸/狼尺寸确认。该查询用于碰撞验证，不作为90次实际怪物动画记录。

2026-10-18覆盖旧的12tick脚点轨迹说明：出窗阶段使用原生移动控制器、重力、碰撞和触地跳跃；追踪玩家的导航在确认室内落地后启动。20tick无0.25格水平进展时继续拆一块剩余板，拆完重试，拥堵时仍为单拥有者；VAULT本身不再无条件豁免卡住监测。历史vaultRoute碰撞查询保留作地图分析，已不驱动实际出窗。

越窗转INSIDE后在同一AI帧执行追踪/攻击判定，不以正常等待或停步作为过渡。30窗深点离线复核已修正window_07与window_10，普通PRIMARY的实际选点只使用window.spawn，APPROACH仅为出窗路径目标。

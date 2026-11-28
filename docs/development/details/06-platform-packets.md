# Bukkit和1.8协议适配规格

## 版本接口边界

生产只识别v1_8_R3，ProtocolLib4.8.0。使用其符号PacketType而不是抄当前协议十六进制ID；[官方PacketType源码](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/src/main/java/com/comphenix/protocol/PacketType.java)保留旧BED、TITLE、WORLD_BORDER别名。元数据通过[WrappedDataWatcher](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/src/main/java/com/comphenix/protocol/wrappers/WrappedDataWatcher.java)封装，字段类型必须针对1.8构造探针核对。较新版本的类中存在某常量，不代表1.8能使用它。

编写LegacyPacketFactory时使用编译期v1_8_R3构造器或ProtocolLib结构accessor；每种packet都有本地序列化fixture，枚举、字段索引和类型在factory单点定义。未验证的索引不得分散写进业务类；探针不满足预期类型时禁用玩法入口并给出具体adapter错误。此处规定语义字段与包序列，实际序列化通过集成测试确认，不能用文档凭空证明运行成功。

## 监听桥

| 输入/事件 | 入口责任 | 域动作 |
| --- | --- | --- |
| PlayerInteractEvent | 取消原版使用，识别左右键与登记block | FIRE/RELOAD/PURCHASE/CLAIM |
| EntityDamageByEntityEvent | 对模式实体取消vanilla二次伤害，合法来源归一 | MELEE/ENEMY_DAMAGE |
| EntityDamageEvent | 过滤fall/fire等，管理环境和伤害来源token | 唯一DamageIntent或拒绝 |
| PlayerMoveEvent | 固定DOWNED脚，更新ALIVE安全点/区域 | rescue enter/exit、outside recovery |
| PlayerToggleSneakEvent | 保留切换顺序 | RESCUE_ATTEMPT/CANCEL或WINDOW_REPAIR |
| PlayerItemHeldEvent | 新槽验证，取消旧reload/burst | SELECT_SLOT |
| InventoryClick/Drag/Close | 本插件Holder识别，非法搬运取消 | MENU_ACTION/CLOSE |
| Drop/Pickup/Exp/Food/RegainHealth | 取消模式不允许的vanilla路径 | Powerup由自有检测驱动 |
| Quit/Kick/Join | connectionGeneration，安全优先队列 | DISCONNECT/REJOIN |
| PlayerDeath/Respawn | 不应发生；记录适配失败，隔离玩家和中止该场 | 无第四条复活路径 |
| ChunkUnload/WorldUnload | 保护活动自有chunk/world | 自有关闭context例外 |
| Protocol USE_ENTITY | 只认本插件viewer假实体映射 | 图标/练习靶，不能穿越校验 |

可取消事件在HIGHEST做本插件拦截，MONITOR只核对/记录，不修改事件。外部已取消伤害不重新启用；本插件自己制造的DamageIntent没有第二次通过vanilla扣HP。实际取消与递归防护用arena/source token，不能全局ThreadLocal一关就屏蔽其他房间。

## 输出包合同

| 用途 | 1.8通道 | 必要语义字段和清理 |
| --- | --- | --- |
| ActionBar | CHAT | JSON text/component，position=2；清空同通道 |
| 标题 | TITLE | TIMES后SUBTITLE/TITLE；优先终局，清理RESET |
| 普通聊天/书 | CHAT/ItemStack书NBT | 转义文本，白名单hover/click组件 |
| 尸体皮肤 | PLAYER_INFO | ADD_PLAYER独立fake UUID+skin；20tick后REMOVE_PLAYER |
| 尸体主体 | NAMED_ENTITY_SPAWN | 独立entityId、位置、yaw/pitch、profileUUID |
| 睡姿 | BED | fake entityId、viewer虚拟床BlockPosition；配合teleport校正 |
| 装备 | ENTITY_EQUIPMENT | 1.8槽0手持、1靴、2腿、3胸、4头，完整ItemStack |
| 元数据 | ENTITY_METADATA | 真实1.8类型的flags/name/visibility/pose等 |
| 浮空字 | SPAWN_ENTITY_LIVING | armor stand invisibility/noGravity/marker+name；一行一个 |
| 增益条 | SPAWN_ENTITY_LIVING/ENTITY_METADATA | fake Wither隐身、health/名称，无真实服务端怪 |
| 移动和销毁 | ENTITY_TELEPORT/ENTITY_DESTROY | viewer持有ID才更新；销毁释放关联映射 |
| 虚拟床 | BLOCK_CHANGE | 只发该viewer，清理重新读live block还原 |
| 红屏 | WORLD_BORDER | warningDistance/time/center/size，退出恢复真实border |
| 声音 | NAMED_SOUND_EFFECT | registry声音映射/音量/音高/锚点；只发合法听众 |
| 粒子 | WORLD_PARTICLES | 类型、offset/speed/count/data，预算扣真实count |
| 侧栏 | SCOREBOARD_OBJECTIVE/SCORE/SCOREBOARD_TEAM/DISPLAY_OBJECTIVE | 每viewer独立objective/team/entries；离开删除自有对象 |

不使用现代SET_ACTION_BAR_TEXT/BOSS包为1.8实现HUD。PacketContainer结构依旧版本建立，不用现代示例的List装备替代旧单槽包。客户端伪造操作不存在entityId时静默拒绝，不能从数值映射去操作真实玩家实体。

## 尸体实现序列

viewer可以看到目标时：注册fake UUID/entityId →发送ADD_PLAYER →虚拟床两块 →spawn →metadata/equipment →BED →按downAnchor+0.05校正定位 →安排20serviceTick后移除fake tab。重新进入范围先确认旧generation已destroy，不能只重发spawn而保留旧床引用。

床水平朝向按倒地yaw量化四方向；展示身体yaw仍采用原yaw并允许适配器校正睡姿方向差。床head/foot两个坐标各保存引用，真实块变更时缓存不当权威；最后还原直接读取该坐标当前真实状态。viewer离线没有可发送通道，只清服务端引用，重连初始完整chunk自然是原世界；仍不得将虚拟床写世界文件。

隐藏DOWNED/DEAD真人仅对同场其他viewer；恢复ALIVE先销毁尸体/床再恢复真人装备/可见性，自己保留视角控制。1.8没有按插件计数的现代hidePlayer重载，记录进入时canSee状态，只恢复本插件造成的隐藏；其他插件后续也隐藏的情况需集成冲突检查，不能无条件showPlayer全服。

## Guardian和图标

Guardian Zombie装饰用packet GUARDIAN，offset(0,1.5,0)、非elder，随母体每2tick及传送立即更新；无server hitbox，不把attachment的受击包传给DamageService。跟随母体死亡一起destroy，脱离视距按32格策略重建。MHF三头采用固定base64纹理源，不以在线账号查询临时换皮。

图标旋转3度/tick，bob=0.08*sin(2π*age/60)，phase按objectId稳定初始化；低预算可降更新频率但不能改逻辑位置判定。图标packet实体点击映射到InteractionId，再完整验证区域、3格范围、ALIVE和nonce，不能通过远程entityId越距购物。

## 旧版限制验收

逐包探针检查每一类可构造、序列化和客户端解析；尸体必须验证换肤、盔甲四槽、持物、Tab删除、bed两块还原，特别是观众未加载目标chunk时先不发实体。重连/跨世界必须重建viewer generation，不能复用旧entityId可见集合。

1.8实时观战采用ADVENTURE+allowFlight和本插件隐藏/碰撞守卫，避免原生SPECTATOR丢失既定工具栏交互；观战者任何世界交互全部取消。DOWNED真实实体保持ADVENTURE，不通过vanilla sleep来锁定所有人时间。恢复原游戏模式和flySpeed必须先移出arena guard再完整恢复。

## 已选择的原生碰撞绑定

v1_8_R3碰撞适配通过缓存的反射绑定实际原生Block多盒查询方法，参数必须唯一匹配World、BlockPosition、IBlockData、AxisAlignedBB、List、Entity，并返回void。调用原生方块类的动态分派保留楼梯/栅栏等形状。AABB构造器以六个不同数值探测a..f的顺序，不满足时拒绝该适配器；不降级成整方块碰撞。实体眼坐标由平台明确传给修窗/破窗服务，不能用碰撞盒顶部减任意数代替。

官方固定版本来自[1.8.8提交清单](https://hub.spigotmc.org/versions/1.8.8.json)，检查文件的提交和hash见[来源记录](../../../build/compatibility-sources.json)。该提交的CraftServer在默认出生区加载前发出WorldInitEvent；适配器在此关闭keepSpawnInMemory，然后仅调用loadChunk(x,z,false)。源码核对属于接口证据，真实方法探针与世界运行仍需要后续验收。

## 固定字段合同与编码

[原生字段附录](../appendices/protocol-reference.md)列出全部21种输出包的存储字段、线上写入顺序、条件字段和26条元数据，机器可读源为[protocol-layouts.json](../contracts/protocol-layouts.json)。37份源码采用固定Spigot→CraftBukkit→映射原生的覆盖优先级，并保存SHA；不能拿未打补丁的Chat字段排列猜ProtocolLib索引。contract中的fixture/client均保持planned。

| 数据 | 精确编码 | 拒绝条件与边界 |
| --- | --- | --- |
| entity XYZ | floor(double*32)写signed Int | 先检查有限与int可表示；-0.1编码-4；不可向零截断成-3 |
| 声音XYZ | (int)(double*8)写signed Int | 源构造器向零截断，-0.1编码0；不能套实体floor |
| yaw/pitch/headYaw | (byte)((int)(degrees*256/360)) | 先归一/限幅角度；整数转换向零截断；yaw-90为byte-64 |
| 生物初速度 | (int)(clamp(v,-3.9,3.9)*8000)写Short | fake默认0；真实方向参数不能超范围回绕 |
| sound pitch | (int)(pitch*63)写Byte，客户端按unsigned读 | factory先检查有限合法范围与量化结果0..255；native构造器末尾clamp不修复已算出的字段，不能依赖它防回绕 |
| 普通BlockPosition | 原生asLong/fromLong与writeLong | XYZ从真实BlockPos获得；虚拟床绝不把实体fixed-point当方块坐标 |
| 字符串 | UTF8字节长度VarInt+字节 | 编码器总上限32767字节；具体name/prefix/entry还受其旧包读取限制，不能只检查Java字符数 |
| ItemStack | 固定PacketDataSerializer ItemStack路径 | null表示空，material/data/NBT源已预检；护甲与手持各自clone；外部原状仍用完整NBT持久codec |

metadata header=((typeId<<5)|(index&31))&255，末尾Byte127。typeId固定0 Byte、1 Short、2 Integer、3 Float、4 String、5 ItemStack、6 BlockPosition、7 Vector3f；该列表中的BlockPosition写三个Int，区别于普通BED/BLOCK_CHANGE的packed Long。条目索引唯一且类型与声明类一致；为确定性fixture按index排序。不得发送type3/index31，因为header会与127结束符冲突。

父类Entity的flags index0隐身位为0x20；Living HP为index6 Float；Player皮肤部件为index10 Byte，吸收为index17 Float。ArmorStand index10也是Byte，却表示small/NoGravity/arms/NoBasePlate/marker；浮空字使用0x1A加Entity隐身，不能拿玩家skin mask代替。1.8没有现代pose metadata：躺姿通过BED序列。Guardian flags index16为Integer、beam target17为Integer；附件两项0，既不elder也不发激光。Wither头目标17/18/19与出生无敌20均Integer0，血条HP从Living6投影。

SPAWN_ENTITY_LIVING的type是Byte，30 ArmorStand、64 Wither、68 Guardian；原生类字段velocity排在rotation之前，而wire rotation先于velocity。WORLD_PARTICLES原生longDistance字段声明在后，但wire是particleId之后立即写Boolean；其typeId写Int，不是VarInt。上述两处必须用序列化fixture验证，不能按反射字段总表的序号顺写。

## 虚拟ID和状态包的确定性处理

现有LegacyPacketFactory已提供全部21类原生包的基础构造：Chat、Title、NamedEntitySpawn、Bed、单槽Equipment、Metadata、SpawnLiving、Teleport、HeadRotation、Destroy、BlockChange、Sound、Particles、PlayerInfo、WorldBorder以及四类Scoreboard。使用真实固定构造器或带精确字段名/类型预检的单点反射；业务只传语义值。Metadata封装保存Role且不暴露可变Watcher，按26条字段合同检查Player/ArmorStand/Guardian/Wither类型和索引，生物/玩家spawn拒绝错Role；Vector3f值有限并复制。Name字符串保留已冻结色码，JSON由原生ChatSerializer转义，既查原文也查最终JSON UTF8长度，避免引号/换行扩张越界。

LegacyEntityIdAllocator已直接绑定Entity.entityCount，按照固定Entity构造器的后递增返回旧值，不构造Entity/World。owner thread上next<0或next>=Integer.MAX_VALUE-1024时拒绝且不改计数；1024是D56登记的溢出余量，不在生产回退或复用ID。独立测试为避免污染测试JVM恢复计数，这不是生产释放接口。

LegacyPacketSender已编译使用ProtocolLib4.8.0，明确映射全部21种旧版符号PacketType；实际send要求Bukkit主线程、在线目标、精确viewer UUID/world以及mandatory Guard的当前connection/match/generation和通道就绪，使用ProtocolLib而非直接写PlayerConnection。未开启真实服务器执行PacketContainer accessor/transport/监听取消或网络探针，不能把编译视为已发包；最终呈现管理必须核对输出通道、监听结果和实际viewer映射。

LegacyPacketCodecTest的15项测试实际执行原生ByteBuf写/读：三个Chat通道与JSON转义/长度、Title五action、负坐标/角度、Bed/五空装备槽、SpawnLiving线上顺序与Marker、角色Metadata/NamedPlayer、所有EnumParticle数据长度、Sound量化/Destroy defensive copy及ID后递增/溢出拒绝。SpawnLiving/NamedPlayer原生reader保存另一份列表而非writer的Watcher，测试核对read字段/消耗完整输入，不将这些对象强行再写。测试没有创建MinecraftServer/World/Entity实例或Player连接。新增PlayerInfo五action的签名/无签名属性、nullable display和profile防御复制，WorldBorder六action/长VarLong/警告顺序，以及Objective三mode/两render、19个Display槽、Score两action/有符号分数、Team五mode/颜色/Visibility均已执行writer/reader。完整ItemNBT/BlockChange注册表、完整资源/床/显示管理及client外观仍须完成；protocol-layouts的完整fixture/client状态不因此升级。

LegacyEntityIdAllocator在主线程单点绑定固定Entity.entityCount的private static int，申请ID与真实Entity构造器共用同一递增序列；申请只预留计数，不构造世界或真实怪。成功预留的ID不回退、不在本插件生命周期复用；到计数溢出风险时拒绝新显示并诊断，不绕成旧ID。方法/字段签名探针失败禁止玩法安装。其他插件自行使用未登记fake ID列为协议冲突测试，不能承诺任意第三方的硬编码ID都安全。

假UUID与真人不同，固定从本次match/owner/generation/role生成；profile name为合法<=16字符的内部短名，展示玩家名通过已冻结文字/skin，而非越界profile名。仅复制已有textures值与签名；REMOVE_PLAYER只包含fake UUID。ADD、spawn、equipment、bed成功状态分别登记；部分发送失败销毁已成功部分，释放本角色床引用，标dirty后在合法viewer帧重建，不发半套重复spawn。

状态型包以(viewer,key,revision)幂等，事件型声音以(eventId,emitter,receiver)去重，不能靠相同文字抑制两次真实事件。释放次序为取消owner任务→destroy已发实体→清fake Tab→释放两块床引用→还原live块→删除click映射。viewer离线只清服务端集合；跨世界回执旧generation失效，新世界不得收到旧床还原。

每种packet fixture必须分别验证write/read往返、线上条件字段、负坐标和空装备，再记录client实际外观；PlayerInfo覆盖5种action，Title覆盖5种action，WorldBorder覆盖6种action，Objective覆盖3种mode，Score覆盖2种action，Team覆盖5种mode。源码字段合同已经确定，当前15项测试已覆盖上述action/mode的独立native序列化；非空装备和BlockChange registry尚未验证。ProtocolLib accessor类型探针、实际transport和客户端验收仍是实施工作。

## 已实现区块观察与连接票据

NativeChunkPackets绑定实际v1_8_R3 MapChunk与Bulk字段并输出不可变坐标批次，不创建Chunk/World。Single的full+mask0为卸载，支持0/256字节原生形式；partial只改变既知区块的数据，不初始化可见性。Bulk中的0段+256biome字节仍是完整列。单包与批量逐列检查section mask和10240/12288字节每段加可选256biome的实际长度，批次有一个非法列即整体拒绝。

ClientChunkTracker逐viewer维护连接/world/match Frame和唯一epoch Ticket；相同Frame值重新open仍更换identity，防止A→B→A旧回调复活。位置用floor(x/16)处理负坐标，未知与已关闭ticket不可见。FULL重复发送仍通知显示层，以便重新覆盖虚拟床；partial不增加known，UNLOAD删除。NativeChunkPackets与ClientChunkTracker的8项测试执行固定原生reader和主线程dispatcher，覆盖两维光照、mask高位、空段Bulk、长度拒绝、两个观众、ABA、重连、队列顺序和线程/溢出边界。

ProtocolChunkTracker已改为必需共享ProtocolPacketOutput的被动观察桥。MONITOR冻结native wire与不可变列批次，最终output及紧邻encoder的ByteBuf匹配、同player/type未取消post和实际Netty promise成功共同构成证据。worker仅以Player identity查询已发布绑定，不读Bukkit位置/世界；owner service tick按实际编码顺序提交，并核对当前Ticket、实际世界与mandatory Guard。prepareTransfer在受控传送前建立目的地票据和发送scope；完成后使用completeTransfer保留原票据及未决回执，不再次attach/open。旧队列列在Respawn屏障前忽略，允许任何非空列前的双Respawn；非空列后未经准备的新Respawn会隔离viewer。关闭移除listener并释放绑定，旧回调不能重新开通。

此处known是服务端网络写入后观察，不是客户端已渲染ACK；实际集成还须验证取消、异步插件、同维度双Respawn与初始区块顺序。回调时机依据[ProtocolLib4.8 NetworkProcessor](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/src/main/java/com/comphenix/protocol/injector/NetworkProcessor.java)及[ChannelInjector.finalWrite](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/src/main/java/com/comphenix/protocol/injector/netty/ChannelInjector.java)。单包/Bulk/Respawn客户端语义辅助核对了[公开1.8.9映射客户端源码](https://raw.githubusercontent.com/Marcelektro/MavenMCP-1.8.9/master/src/main/java/net/minecraft/client/network/NetHandlerPlayClient.java)，该镜像不是固定client二进制运行证据。

## 虚拟床与倒地外观的已实现基础

VirtualBedLayout的首选床脚为floor(downFeet)下方2格，主体仍为原脚点+Y0.05，不将身体移动到床下。最近90度量化对应原生South/West/North/East，foot为26:data0..3，head为26:data12..15（HEAD+OCCUPIED）。检查0..255高度、26bit坐标与相邻同向床头，超界不回绕。实际renderer必须检查同场视距/安全候选/非tile；首选两格不可用或冲突时选择其他已知候选，不能偷偷覆盖别人不同方向的床。

VirtualBlockOverlay按ticket和logical corpse ID保存整对引用。任一格未知/不允许时不建立半对；相同state可共用，不同state冲突拒绝。只有最后引用释放才恢复当前真实block。发送未确认保持同一pending state，重复release不得把尚未恢复的owner误报完成。旧恢复包确认后重新读live状态，必要时再发更新后的真实块。Full/partial列重发、UNLOAD及real BLOCK_CHANGE按cell epoch失效缓存；partial可能覆盖床所在section，保守重发。未知列不读World，不发旧恢复；换世界/断线abandon清账本。owner线程与重入守卫保护原子引用。

BukkitVirtualBlockPort只有读取真实CraftWorld和confirmed packet output，没有world setter。只读固定Block.isTileEntity字段，拒绝箱子/告示牌等tile；最后恢复若底块被外部变成tile则报告技术故障，不能仅恢复方块ID而丢掉NBT。固定native registry解析id/data并核对canonical值和Block.d中的实际state。这个适配器仅编译，未运行真实World/BlockChange注册表；不把测试端口的LegacyBlockState当成原生地图运行。LegacyViewerResources可绑定同票据overlay，close等待床恢复，abandon不向新世界发旧块。

LegacyCorpseView冻结真实GameProfile的已有textures值/签名、skin parts、手持与四护甲原生ItemStack/NBT及倒地脚点/yaw/pitch，不查询账号或改成僵尸模型。每次profile/装备getter防御复制；metadata使用玩家旧索引、silent、20视觉HP、0吸收/分数和捕获skin mask。假UUID加入viewer epoch，避免A→B→A后旧20tick Tab任务删除新身体；内部ASCII name16。模型生存、救起/下一回合移除仍由生命事件驱动，Snapshot本身不制造实体或第四条复活路径。

VirtualBedOverlayTest新增10项：方向/负坐标/范围、两格预检、共用和最新真实块、失败/反复release/旧恢复新状态、full/partial/实体块失效、未知列与旧票据、清理/线程/重入、皮肤/metadata/epoch、五槽深NBT以及资源owner绑定等待。非空ItemStack测试使用32767通配data绕过未初始化的Material过滤，只证克隆count/NBT；普通武器注册表/合法data和真实装备包编码仍未验证。上述基础之后新增完整尸体包计划和资源表接入，见下节；真人可见关系的实际适配与睡姿/皮肤/碰撞/客户端视觉仍须验收。

## 冻结尸体包计划与回收

LegacyCorpseProjection已接入LegacyViewerResources：私有NEVER名称团队→ADD_PLAYER→两块床确认→NamedPlayer→Metadata→装备0..4→BED→body定位。所有阶段失败都保留同一offered对象；成功阶段只记录一次。20serviceTick从ADD确认起算，完整身体创建后检查期限并只删fake UUID；暂停不冻结服务时钟。创建长时间未完成仍保留其有主的待处理Tab，取消时立即走确认式清理。真人hide/reveal是必需能力，不能用一个无条件true实现冒充真实隐藏。

同一player/downGeneration只接受一份冻结capture；完整native ItemStack.matches检查item/count/data/NBT，姿态/皮肤mask/textures签名也必须相同，出范围物理移除后仍保留该约束。新generation必须先回收旧模型。候选先首选床，再依次radius1、2的Chebyshev边界，按x/z升序；未知、tile或冲突拒绝，无候选不预留ID。tick重新检查同场生命/48格球与body列；该资格由完整ReadView能力提供，当前专项fixture不证明其真实Bukkit绑定。

地形revision变化先重发床块，再BED/定位；重试记录精确阶段，不能把待确认的Tab REMOVE当作新的BED确认。删除先取消任务，结清已offered阶段，跳过未offered阶段，只destroy已确认生成的ID，再fake Tab、床恢复、私有名称团队、可见租约。未知列床恢复继续持有责任，其他已知列模型仍可推进；整表flush逐owner推进，不被一个等待回收对象阻断。辅助名称释放不解除仍持侧栏名称的独占owner。

换世界不发送旧destroy/旧床还原。必须先用oldDelivery区分旧offered的PENDING/DELIVERED/DISCARDED，再向同一viewer/connection的当前票据清fake Tab/team；新帧清理本身失败也保留同一包。release同时携带原leaseOwner和当前frame，防止旧世界清理释放新身体的隐藏租约。真实断线只丢账本，无网络发送。旧客户端是否保留Tab/team仍须结合实际传输/客户端确认。

CorpseProjectionTest新增16项，包含11处创建拒绝、各清理包拒绝、部分创建救起、原生顺序/签名/五空槽/只删假UUID、准确服务时钟、Tab与重躺互斥、范围/未知列、共享床/备用候选/零候选、新旧generation、卸载不阻塞其他模型、跨世界旧回执三状态和稳定新offer、断线、命名独占、真人隐藏拒绝/恢复拒绝及线程/重入。运行真实native packet writers，装备wire仅为空槽；非空合法武器registry、真实hide/show、ProtocolLib receipt backend、所有ReadView/GUI/effects和完整Gameplay仍未完成，不将这些测试升级为客户端外观验收。

## 发送准入与真实写入回执

[ProtocolLib4.8 ChannelInjector](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/src/main/java/com/comphenix/protocol/injector/netty/ChannelInjector.java)在encoder的super.write后调用finalWrite，但没有读取ChannelPromise成功状态；[NetworkProcessor](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/src/main/java/com/comphenix/protocol/injector/NetworkProcessor.java)直接派发post listeners。因此LegacyPacketSender的true只表示准入/提交，不能作为模型资源生成成功。新增submit接受独立NetworkMarker，全部提交仍走ProtocolLib，不直接调用PlayerConnection.sendPacket。

PacketWriteReceipt同时等待原生PLAY clientbound注册表ID+payload的完整匹配、最终output handler、紧邻ProtocolLib encoder之后的ByteBuf内容、同一Player handle/type且未取消的post，以及Netty实际写入promise成功。后两者可不同顺序，只有全部成立才DELIVERED；取消/过期未编码为DISCARDED，payload变化/截断/重复、错误post、写失败和超时为FAILED。FAILED可能包含不确定结果，绝不冒充DISCARDED或盲目重发。这里的成功仍是服务端写入证据，不是客户端渲染确认。

ReceiptWriteObserver连接到固定encoder之前，按outbound方向观察已编码数据；同连接仅有一个待观测输出。安装/移除在event loop，编码回调检查紧邻顺序；额外后续output handler、嵌套输出或顺序变化拒绝。被丢弃的空编码在观察器处释放并终止，不进入原生压缩/成帧，也不生成空网络帧；失去观察器时无法认证抑制，停止该故障连接并保留故障证据。Netty4.0没有unvoid，创建新的可观测promise，结果转发原promise，包括void promise。

AcknowledgedPacketOutput以精确ticket/type/wire维护状态offer。相等状态payload轮询不再次提交；收到DELIVERED才推进并释放状态offer。Chat/Title/Sound/Particles只能走独立eventId；相同bytes的两个事件各发一次，已完成eventId保持幂等，改内容复用ID拒绝。被外部修改的同一个排队native对象会失败，不会作为另一payload再次提交。取消/明确未排队拒绝可重试，所有尝试共用首个offer的600serviceTick期限。失败只通知场次一次，通知者应排队故障处理，不在回执遍历中重入输出表。

ProtocolPacketOutput提供具体viewerPort及state/event入口，可供BukkitVirtualBlockPort的confirmed output使用。主线程验证Bukkit状态和mandatory Frame Guard，网络线程只读已发布scope有效性。受控换世界前必须expire旧ticket，并由ProtocolChunkTracker.prepareTransfer绑定目的地scope以观察原生Respawn；完成后completeTransfer沿用该票据。普通已在世界内的新观众由tracker.attach完成双方绑定；调用方不能对同票据重复output.attach。新连接不能沿用旧channel。已编码的旧包等待其真实结果，同一个native offered对象用于oldDelivery查询。资源回收完成才release过期scope；不确定结果保留所有权，真正断线才允许无网络清账本。安装、真实ProtocolLib事件/marker/accessor和socket路径仍仅编译，尚未在运行中的服务器绑定。

LegacySidebar改为保留精确offered和captured ack closure。新revision只替换未offered部分，先结清旧offered，再做最新diff；close也不能忘记一个尚未确认、可能稍后创建成功的objective/team。世界移交先读取该source的真实结果，DELIVERED登记资源再删，DISCARDED跳过，PENDING继续保留。清理期间再换世界，侧栏和尸体假Tab/team都保留上一清理target的receipt，不能把它重新提交到下一target而漏掉旧结果。D57/D59的“supersede pending desired”仅指未offered计划，不允许无视已提交包。

PacketReceiptTest新增16项，实际运行固定Native EnumProtocol和packet writers、Netty EmbeddedChannel、延迟/失败/void promise、原生PacketCompressor，并联调真实offer账本与LegacySidebar；没有socket、MinecraftServer/World/Entity/Player连接。覆盖post与future顺序、payload变化、过期编码、空输出不成帧、状态poll、事件身份、取消累计超时、未知结果、三个旧世界结果、对象被修改、线程/重入及侧栏更新/清理。SidebarProjectionTest现10项，CorpseProjectionTest现17项，新增逐旧阶段/连续换清理世界的回执检查。实际ProtocolLib类初始化需要真实Bukkit；独立wire测试不调用其PacketType类，也不伪造Bukkit server来掩盖这一边界。

原Chunk/Respawn post桥已升级为共享写入证据，具体顺序和验收范围见下节；known仍不是客户端渲染ACK。真人隐藏租约与冻结尸体场景已有编译适配，完整ReadView、合法非空装备与BlockChange注册表、完整房间/UI/effects/统计和真实客户端验收继续执行，整插件仍未开放游戏。


## 真人可见关系与冻结场景接入

D63对应PlayerVisibilityLeases、BukkitVisibilityPort、BukkitSelfConcealment、BukkitCorpseCapture、LegacyCorpseScene与BukkitCorpseAccess。生命隐藏与尸体视距隐藏分别持有引用，释放一项不能显示仍有另一引用的真人。先保存目标连接身份与原可见状态，再hide；失败也保留责任，只允许原owner重试最终release。已有外部隐藏和显式外部保护的其他玩家不由本插件擅自show。目标重连后不能向新连接释放旧目标隐藏；离线留尸不意味着隐藏已去别场的真人。

其他观众以Bukkit隐藏关系和确认式real entity destroy遮蔽真人；原来可见的real Tab独立补回，fake corpse Tab仍独立20tick移除。富文本保存native ChatSerializer组件，保留颜色、装饰与子组件。showPlayer/canSee仅证明服务器关系，不能称客户端已完成spawn。本人的原生ENTITY_METADATA只覆盖flags0的0x20位，保留其他flags、字段和dirty标记；恢复复制当前native flags。该metadata复制专用于实际玩家字段，不承诺任意复杂watcher值深克隆，也未验证任意第三方客户端隐藏覆盖组合。

必须先捕获真实装备/皮肤/skin mask和权威坐标，再改幽灵库存。活着退出生成新死亡代际和当时姿态，倒地后退出继续使用原捕获。Scene留存倒地至完全死亡及离线，救起/下一回合/终局移除，并阻止旧代际复现；遗漏退出捕获时不从幽灵库存伪造死者外观。scene.publish仅可在同life的真实ArenaEventLoop P10执行，先生命隐藏再尸体资源表。资格检查同场/连接/世界、相同捕获，48格球形视距以冻结脚点为中心。PlayerVisibilityTest18项与CorpseProjectionTest18项通过；P10专项观众表为空，仅证明顺序和生命交接，真实模型/皮肤/躺姿仍待实服客户端取证。

## 被动区块回执与编码顺序提交

D64对应ConfirmedChunkWrites及ProtocolPacketOutput.observe。它观察既有vanilla包，不发送第二份Chunk/Respawn，也不改变其bytes或取消状态；证据不成立时停止该viewer的显示资格并报告故障。ReceiptWriteObserver的passive模式即使遇到payload不符也转发原ByteBuf和promise，不能像本插件拥有的显示包那样抑制vanilla流。

每个sample在MONITOR保存完整原生PLAY header/payload和不可变列批次。最终output完成匹配后才加入编码顺序队列；post和promise可异序完成，队首未知时后续成功sample也不能先登记。先FULL后UNLOAD的回执即使逆序返回，最终仍为未知列；Respawn先编码但未确认时，随后成功的目的地列等待屏障。准备后的旧队列列若早于Respawn编码则忽略；空Bulk不算已写非空列，允许同维度双Respawn。部分更新不初始化known，FULL重发仍通知虚拟床，UNLOAD删除列。

协议桥服务时钟在绑定之间连续，新绑定继承当前时刻。每项证据未知600serviceTick故障，最多4096待处理sample；不会重发vanilla流或把未知结果当成取消。owner tick在P10显示前执行，暂停和传送期间也要推进。断线/关闭/替代Ticket退役观察账本，迟到结果不登记新世界；技术故障只报告一次。

ConfirmedChunkWritesTest14项与PacketReceiptTest新增2项执行独立native数据和实际Netty EmbeddedChannel promise，覆盖编码顺序、逆序完成、双Respawn、空Bulk、部分更新/重复全列/卸载、不可变快照、取消、600tick超时、写失败、旧epoch、线程/world守卫、4096背压与被动转发。实际ProtocolLib监听器/marker/encoder安装与运行中的channel仍仅编译，测试没有socket或MinecraftServer/World/Player连接；发布仍需真实1.8.9客户端验收。


## 交互书与HUD的原生输出

新增SetSlot和CustomPayload固定协议合同，来源总计37份。说明书写原生window0/slot36，1.8 MC|BOpen是空载荷，没有hand byte；独立Native NBT/ChatSerializer测试核对颜色、click/hover和页码，native writer核对线上空载荷及槽位。BukkitBookPort持有确切原生packet，确认slot再发open；BookController/HIDE命令桥的时序见UI章。退休操作只取消未编码offer并查询已有delivery，不调用state/event重发取消的包。

LegacyHudPort提供实际CHAT0、ActionBar CHAT2以及TIMES/SUBTITLE/TITLE顺序，复用共享ProtocolPacketOutput与LegacyViewerResources。每Emission预构造并保留原生包，单个确认后才推进cursor；新标题退休旧未决标题，未编码可取消，已编码未知继续等回执，退休未决阻止同连接的新事件输出。物理断线先清HudPort/BookPort再清共享回执，原状恢复和viewer资源回收仍由完整Factory负责。HudSceneTest实际执行native writer并核对颜色/通道和5/100/10终局时长；Bukkit绑定、ProtocolLib实际送包、书窗口和客户端HUD未运行。


2026-10-12原生连接故障边界：ProtocolPacketOutput与ProtocolChunkTracker的明确Ticket故障只撤销该Viewer.valid，并记录一次玩家/场次诊断；下一主线程调度按同Player handle+connection代次断开。不得在回执遍历中同步清理容器，不把同连接故障升级成全场技术暂停。旧Ticket或已撤销Viewer的迟到故障不触碰新连接；没有Ticket的共享基础设施故障仍走原有场次报告。倒地/尸体/侧栏等待确认资源通过正常PlayerQuit路径abandon并退休写入scope；原状档案仍由原有持久化恢复机制收敛。超时诊断现在包含包类、viewer及output/observed/post/written四阶段，未把未知结果标成成功，也未盲目重发。

隔离运行844854eb验证：临时NativeProbe只对CodexTwo当前Ticket注入transport failure callback（明确是故障注入，未宣称实际socket超时已复现）；其连接断开，CodexThree继续正常命中/金币/清场，清完第1、2回合并进入第3回合，journal零TECHNICAL_PAUSE。CodexTwo重新登录后按DEAD观战重绑；中止与shutdown后只余外部大厅，零未恢复原状/清理待处理错误。此前b90f1c77首次注入揭示同tick属性投影访问已撤销Frame，发生一次P10故障；已修复并保存前后证据。原始f2127e76超时根因尚未复现，图形客户端原生OpenGL/窗口故障与插件传输故障的关联未证实。

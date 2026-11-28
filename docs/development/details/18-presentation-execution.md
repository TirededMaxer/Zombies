# 显示资源 颜色与协议交接

UI和效果读取不可变ReadView，不直接修改金币、HP、装备身份或箱奖。全部文本见[398键与颜色目录](../appendices/catalog.md)，实体/物品NBT和效果参数继续保留原始规范JSON，不从截图像素重猜已冻结值。

## 显示缓存与失效

ViewerContext包含UUID、connectionGeneration、worldUUID、matchId/generation、locale、已知chunk集合、显示对象集合及最后ReadViewRevision。场次状态、生命、库存、金币、电力、区域、箱子、locale分别设dirty。每tick统一汇总，立即变化优先发送，其他按定义5/10/2tick刷新；不能每个service各开一个覆盖ActionBar的定时器。

| 显示对象 | 权威输入 | 创建时机 | 结束/失效条件 |
| --- | --- | --- | --- |
| 热键栏/护甲 | life、loadout、定义、locale | 入场、开局、换槽、购入、复活 | 离场恢复原资产；DEAD换观战投影 |
| lore/经验 | 当前等级clip/reserve/reload | 实例revision变化 | 实例替换/取消，不显示旧弹量 |
| 菜单 | Holder/nonce、报价、资格 | 合法点击机器/工具 | 关闭、超距、倒地、切世界、旧generation |
| Sidebar | arena/roster read view | 入场及连接重建 | 删除自有objective/team，再恢复外部板 |
| 静态浮空字/图标 | interactionId、viewer拥有状态/语言 | 同场chunk可见且32格内 | 超距、门开、箱迁移、离场 |
| 尸体/提示/虚拟床 | downGeneration、外观快照、bleed/owner | DOWNED，viewer同场48格内 | 复活、边界、终局、viewer离开 |
| Boss头顶血条 | family、hp/maxHP、位置 | 活Boss32格内 | Boss移除、超距或终局 |
| 团队增益条 | 期限、类型、locale | 有持续buff | 到期、换优先buff、离场、终局 |
| 声音/粒子 | 已提交DomainEvent及实际路径 | 事件绑定合法 | generation、条件/期限或预算过滤 |

输出只记录成功送出的对象；send失败的spawn不登记为已可见，方便下帧完整重建。销毁反复调用幂等，未登记的ID不任意向viewer发送destroy。

## 文字格式与颜色

模板先编译颜色/粗体/斜体/下划线/reset fragment，再插类型化变量，最终输出legacy或chat component。数字、玩家普通名、区域/武器本地化名不得被重新解析为任意&/§控制码。服务器rank可用可信style token，插入后恢复原模板格式；不允许玩家名携带click/hover。

398个键逐个保存en_us/zh_cn、准确颜色token序列和占位符集合；历史兼容键可以只做渲染fixture，不新建对应玩法。菜单原生标题#404040、经验数字#80FF20、紫色Wither条和原生纹理属客户端合同；不能给这类原生元素添加错误色码试图“接近截图”。

不支持任意资源包改色的验收承诺。默认1.8.9材质、GUI Normal/Large、中文/英文作为既定矩阵；每个文字色码顺序、动态变量及reset都要检查。中文翻译使用当前采用稿，不再要求Crowdin登录/发送申请。

## 库存与菜单的身份

每件模式物品标记matchId/generation、ownerUUID、kind和instanceId，服务端槽位registry交叉校验。NBT即使被复制也不能复制业务WeaponInstance；物品名相同不是合法身份。库存投影setContents或按槽diff，事件桥阻止shift/number-key/double-click/drag/crafting/creative搬运，不能只取消top inventory左键。

GUI Holder保存viewer、menuType、matchId、connectionGeneration、openNonce、renderedRevision；关闭只匹配当前nonce。rawSlot不是本菜单顶部有效动作槽则取消搬运后不执行业务。旧nonce、伪造slot、他人Holder和旧连接返回无业务变化。团队菜单动作成功仍保留并刷新；掉地/超距等先取消菜单再执行新生命投影。

武器lore以active30状态定义为准，顺序、空行、附魔、HideFlags63、Unbreakable和material/data完整保留；近战不显示枪弹字段。状态参数从实际Definition和WeaponInstance格式化，不能把历史fixture的过期数字直接写入lore。三种生命与候场完整36槽加4护甲投影都必须构建，不只写前9槽而留下原库存。

## Sidebar的精确拆分

条目按15行模板，各行使用唯一不可见entry；score决定顺序而非重复文本键。prefix/suffix各16协议字符，§+格式码作为不可分割token，UTF16代理对不可拆。prefix末端有效格式要补到suffix并计入16预算，数值不截断；长名字用已登记短名规则。空行仍唯一entry，不能被去重合并。

刷新步骤为删除旧不存在entry、更新需要的team prefix/suffix、设置score、切换display objective。locale变更整板重建，仅对该viewer；不会以共享Bukkit板改掉其他语言玩家。退出只移除自有team/objective，外部板按原状恢复。

## 虚拟实体注册与视距

VirtualEntityKey由match、owner、generation、role、viewer组成；role区分尸体、尸体字、Guardian、图标、Boss字、练习靶和Wither。entityId不得与真实服务器实体或另一fake冲突；ID按D50从原生Entity.entityCount分配，插件生命周期内不复用、不回退；溢出风险拒绝新建显示。角色销毁取消自己的任务、床引用和Tab项，不扫描并销毁同场所有fake。

chunk未发给viewer时不发送该处spawn。只用World.isChunkLoaded不能证明客户端已收到；PacketTracker在实际MAP_CHUNK发送与UNLOAD状态维护viewer已知集合，连接/世界变更清空。未完成初始chunk发送的显示标pending，在下一合法显示帧重建。

## 1.8包工厂验收合同

PacketFactory为每用途建立固定版本factory，适配探针校验实际字段类型与长度，业务不散落numeric field index。factory至少覆盖CHAT/TITLE、PLAYER_INFO、NAMED_ENTITY_SPAWN、BED、ENTITY_EQUIPMENT、ENTITY_METADATA、SPAWN_ENTITY_LIVING、ENTITY_TELEPORT/DESTROY、BLOCK_CHANGE、WORLD_BORDER、NAMED_SOUND_EFFECT、WORLD_PARTICLES以及四类SCOREBOARD包。

每个fixture保存server build SHA、ProtocolLib SHA、packetType、semanticPayload、writerFieldTypes、序列化结果hash、客户端预期和实际验收证据。metadata键/类型由固定v1_8_R3实体watcher探针取得，不引用现代姿态索引；解析/构造失败则平台不可用，不发近似包。

尸体发ADD_PLAYER、两块虚拟床、spawn、metadata/equipment、BED与定位校正，20serviceTick后只删假Tab。1.8装备单槽依次0手、1靴、2腿、3胸、4头；完整ItemNBT不得为展示lore重建后丢纹理。床碰撞只在viewer客户端表现，绝不写真实世界。

床引用表键viewer/world/blockPos，保存引用集合和当前目标bed状态；释放最后一个引用才发live block还原。多个尸体冲突按同一表管理，不能把别的床提前清掉；真实块在显示期间改变，最终读live状态而非初始快照。断线只清引用，重连完整chunk恢复原世界。

## 效果计划与预算

EffectPlan由既有52事件、24preset以及静音名单编译。禁止reload/空弹/headshot/rescue声音；死亡HURT_FLESH，胜败完整ENDERDRAGON_DEATH。所有武器等级共用同一效果profile；强化不可改变声音音高、数量、颜色或轨迹定义。

粒子位置使用真实ray、chain、projectile和hit点；采样、基底和duration见[几何细则](11-effects-runtime.md)。每viewer每tick160真实粒子/96粒子包/6声音，同事件最小声音间隔2tick，声24格、粒子32格；高优先仍不得越上限。预算丢弃只影响装饰，不吞状态包、床还原、销毁、警告或碰撞。

nearby先查同世界同场再平方距离；arena_all只向当前成员/观战者，各人位置发胜败音，不追离场者到大厅。视觉随机独立，改变观众数或粒子预算不能改变shot随机、箱奖和波序。

## 一次渲染失败的处理

PresentationBatch有revision与causation；状态已commit则发包失败不能退款、取消击杀或恢复死者。失败对象标dirty并记录受影响viewer/key，下次完整重建，连续失败隔离该viewer通道并报告诊断。缺占位符抑制该条，不能显示未替换%...%或空数值。发布验收必须消除这些缺上下文分支，而非靠容错掩盖缺失内容。

## 已实现侧栏投影的范围

SidebarLine按完整§格式token与UTF16代理对拆分，prefix/suffix分别不超过16字符。不可见entry末端reset后，suffix补齐prefix的有效颜色和装饰；suffix起始颜色/reset本已覆盖时不重复占预算。无法完整表示时在发送与desired替换前拒绝，交给既定短名解析；不会截掉数字。

LegacySidebar以外部registry预留的1至12字符namespace管理独立objective、14个team和由namespace导出的36字符不可见entry。相同空行不会合并。输入revision单调且同revision内容相同，整个desired先验证并复制，已确认的title/team/score/display状态逐项产生diff。创建或更新发送被拒/抛错时只保留该项待重试，不重复已确认创建；新revision可以替代未发出的旧目标。减少行先删已确认score/team；close逐项清理并保留所有权直到成功，abandon用于旧连接/世界epoch，只清服务器记录、不向新世界发旧包。owner thread及重入守卫保护状态。

SidebarProjectionTest的8项测试包含样式可见结果比较、Unicode/格式边界、14重复空行、局部diff、逐个初始/清理包拒绝、部分发送被新版本替代、异常重试、离线遗弃及线程/重入/旧revision拒绝。Sink明确是确认式测试端口，实际应用还须连接viewer资源registry、完整ReadView/短名解析和经监测的ProtocolLib transport；不宣称真实客户端侧栏已验证。

## 已实现观众资源所有权

LegacyViewerResources按一个ClientChunkTracker Ticket独占资源owner，namespace在连接级租约表中预留；跨世界保留旧名称，不能让新侧栏重用尚未清理的旧namespace。Namespace还须按原状外部板选名。LivingView保存角色、位置、角度、immutable Metadata和5个克隆装备槽，并通过独立原生writer预检。默认ID来源仍是LegacyEntityIdAllocator；测试才注入明确的递增数据端口。未知chunk或失效Frame不申请实体ID。

每个owner/generation/role保存desired revision、捕获的staged计划、cursor、spawn确认、已提交view和task清理状态。发送为false时保持同一已提交给Port的Packet等待确认；新view先确认旧计划，再逐字段diff最新Metadata/位置/头向/装备。确认过的spawn不重复；首次出生计划未完整确认前不开放点击映射。已经完整确认且语义target/type未变的实体，在后续位置/装备动画计划等待期间仍保留点击映射；desired或staged改换语义目标、退休、旧Frame或未知chunk立即撤销。移除先取消本角色任务，再等当前已offered的单个包确认，丢弃未offered后续阶段，最后仅destroy已确认spawn的自有ID。destroy被拒仍保留记录；unknown ID/已退役/失效Frame/未知chunk没有interaction映射，实际购物仍需业务3格/资格/nonce守卫。代际与revision记录在物理移除后保留，旧view不能复活实体；同generation更换原生type拒绝。

Metadata现在保存不可变值表，每一次Metadata/Living/NamedPlayer包重新建立DataWatcher并复制Vector3f，避免外部监听器改一个包后影响后续view。区块卸载将关联living对象标记退役，P10完成清理；重新可见申请新的原生ID。真实距离选择、guardian每2tick、图标bob/旋转等仍由完整ReadView/renderer接入，不把“服务端区块已加载”当作已知客户端列。

离场必须区分DISCONNECT与WORLD_CHANGE。断线丢弃client状态，不发旧包；切世界的实体账本失效，但1.8 Respawn保留scoreboard，因此保留旧侧栏确认状态与namespace租约。finishDetachedSidebar只允许同viewer/同connection的合法新Ticket，以新Frame通道删旧自有score/team/objective，禁止盲清slot1覆盖新板；删除旧objective自动清它自己的绑定。未完成时fullyReleased=false，close不得报告全部释放；真正断线可disconnected无网络丢弃租约。

ViewerResourcesTest的9项测试通过原生writer覆盖未知chunk/旧Frame零分配、逐个birth包拒绝后续传、局部diff、pending创建取消与destroy拒绝、卸载/重建/旧代际、两观众隔离、task取消故障、线程/重入/Watcher防御复制及跨世界侧栏延续/命名冲突/拒绝重试/不清新slot。Port目前仍是明确确认的测试端口，真实ProtocolLib post-write/取消/异常接入和pending receipts跨世界收敛仍需完整通道管理验证；此代码不是完整尸体/虚拟床/菜单/效果或可玩游戏交付。

## 床能力绑定与尸体冻结资料

观众资源表现在可attachBeds一次绑定相同Ticket的VirtualBlockOverlay。P10刷新包含床层；清理living后仍须等待overlay.close恢复完毕才释放侧栏/世界票据，换世界或断线则abandon旧床，侧栏仍按其独立跨世界租约规则清理。未绑定overlay的living-only测试作用域不伪造原生床；完整Gameplay READY必须提供这一能力。

LegacyCorpseView提供皮肤与全装备冻结数据及首选VirtualBedLayout；尸体独立UUID的hashCode奇偶与原玩家一致，保持1.8.9默认Steve/Alex纹理及手臂模型（官方client.jar的bmz类字节码确认），自定义textures及签名照原捕获复制，源码测试边界见[协议章](06-platform-packets.md)。LegacyCorpseProjection现已实现名称团队、全尸体包序列、备用床位、20serviceTick假Tab和确认式回收，LegacyViewerResources逐tick重检资格并接入；专项原生包/确认端口测试见协议章。真人可见关系租约、同场/48格球形资格与P10冻结场景已有适配代码和领域/native数据测试；全ReadView、真实连接发送与客户端躺姿仍需接入和验证。

## 回执接入与旧显示移交

ProtocolPacketOutput的具体viewerPort现已提供state packet与oldDelivery；BukkitVirtualBlockPort可使用其state接口作为confirmed output。提交、原生编码、post与Netty实际promise分别登记，只有组合证据才推进资源。实现和专项证明见[协议章](06-platform-packets.md)。Chunk/Respawn桥已接入共享写入证据，owner tick按编码顺序提交；真实通道绑定未运行。

侧栏及尸体清理保留每个已offered包和其来源ticket，后续ReadView不覆盖未决结果；连续世界切换同样要结清上一清理帧。原有“新view supersede”只应用于尚未提交工作。隐藏真人的独立引用及Bukkit适配已加入；全UI/effects与完整Gameplay继续接入。


## 实际P10场景与协议桥调用顺序

ProtocolChunkTracker现在必需ProtocolPacketOutput，提供attach/prepareTransfer/completeTransfer/tick。普通观众attach同时绑定两者；受控换世界先expire旧发送scope，再prepareTransfer目的地Frame，实际传送完成后completeTransfer保持同一Ticket。不能再次open该Frame，否则会遗失传送途中积累的目的地证据。每个服务tick先drain owner dispatcher，再推进输出/区块回执，最后发布P10模型；暂停同样推进service tick。known是完整发送证据，仍不是客户端渲染回执。

BukkitCorpseCapture在幽灵库存改写和退出句柄失效前执行；live quit使用新死亡代际，已倒地者继续使用原冻结外观。LegacyCorpseScene.publish要求真实ArenaEventLoop P10及同life对象，先更新身体集合、维护connected非ALIVE生命隐藏，再按各Ticket资源表发布尸体并tick。BukkitCorpseAccess使用实际viewer feet、冻结down feet、48格球形范围和明确观战绑定。body回收不能解除仍存在的生命隐藏；最后生命/尸体引用清理时才考虑原可见状态与外部保护。

被动vanilla写入失败不撤销既有领域状态，也不重发区块。600serviceTick未知或4096待处理上限会使该viewer ticket失效并进入故障处理；回调执行/错误和释放由owner协调。完整Arena factory必须装配上述实际能力及全部其他显示，当前启动入口尚未开放房间。


## 完整物品投影与Holder桥

UiRenderer/UiContent及NativeUiItems已提供30武器等级、7技能、四种36+4背包和四菜单的实际视图；BukkitUiProjection提供主线程native item构造、背包diff、Holder open/refresh/close与cancel-first事件桥，UiMenuSessions维护Frame/nonce/revision和共享输入序列。团队按钮通过TeamMenuActions接到实际P5购买，详细范围见[UI执行章](07-ui-renderer.md)。完整native ItemStack注册表/Bukkit窗口/客户端仍未运行。

真实Factory必须先绑定原状保护、viewer身份和菜单空间资格，先捕获尸体再改ghost装备，再发布背包/menu view；所有菜单close/open移出InventoryClick回调。Difficulty/teleport/speed、工具/交互书、HUD/SideBar完整ReadView、浮空字、BossBar和全部声音粒子继续接入，当前新增代码不意味着所有可见内容或可玩房间已经完成。


## 实际P10 HUD发布与精确事件回执

当前菜单/交互书与HUD已实现D66/D67，详细字段、仲裁和证据见UI/协议章。ArenaHudScene.attach要求已建立的实际Frame/output scope；publish只能从所属ArenaEventLoop.P10调用。Bindings必须保存离线队员名字，提供当前locale、受原状保护的viewer、实际修窗owner和MobLifecycle子怪计数，禁止靠客户端显示反推业务。

LegacyHudPort.sideBar使用同Ticket的LegacyViewerResources；chat/title/actionbar使用共享确认式event输出，每个Emission的原生包及cursor固定。刷新/新标题不覆盖未知offer；退休仅cancel-before-encoding和query delivery，已编码未知保持所有权，不能以重发或清缓存解决。退休未知阻止同连接新事件发送，真实断线按先HudPort后共享输出顺序释放。

侧栏14行/10tick，ActionBar普通5tick/倒地2tick，标题5/40/10与终局5/100/10直接读取采用布局。每viewer每tick每类chat/title最多推进32条，排队4096和已见事件身份65536上限显式故障，不能吞聊天或改变金币/生命。失败诊断为显示通道故障；完整Factory须协调隔离、恢复和输出服务时钟。15项HUD测试已运行领域/native数据范围，真实发送与客户端尚未执行；静态/动态浮空字、BossBar、声音粒子和完整游戏装配继续实现。


## 团队增益血条与Boss生命字的当前实现

D68新增PowerupController.activeBuffs的不可变当前快照、StatusRenderer和ArenaStatusScene。publish要求所属实际P10及同场已绑定combat/powerup，Bindings证明当前Frame/原状保护/locale/实际viewer脚点，使用现有同Ticket资源表；禁止用画面中的血量或倒数反写业务。快照不含MAX_AMMO、已到期或关闭的Buff，记录真实end/generation及采用duration。

团队只投影一个Wither条，按最早绝对到期及kind.id字典序选取，timer一位小数向上取整，比例remaining/duration。同类刷新按新期限回满；不同增益同时存在时切到当前最早者，同一显示owner保持一个native模型。Wither type64，隐身/静音，HP=300×比例，17/18/19头目标和20无敌字段为0，五装备槽为空，无交互映射。位置仍采用viewer脚下16格的既定待验方案，必须在真实1.8.9客户端检查血条显示/视角/机体不可见；本轮不能证明这些效果。

Boss生命字仅投影存活Boss及32格球形视距，保留Bombie/Inferno/TheBroodmother采用名称颜色，HP来自实际Hostile且按HALF_UP一位小数去尾零；取实际碰撞盒顶面+0.35Y、feet的X/Z，marker ArmorStand无交互和装备。这个+0.35是明确工程补全。普通怪及分裂子怪不因此获得Boss标记，视觉比例/文字不会改HP或伤害。

超距、死亡和终局只remove本Scene的Key，确认前保持sticky retiring，重新进入后采用递增显示代际/新native ID。未知客户端column不分配ID；切世界/断线保留原resource账本直到完整Factory先结清/关闭它，Scene不能盲弃其他侧栏/尸体/床/模型责任。所有新语义与native视图构造完再输出，失败诊断针对该观众。

StatusSceneTest11项使用实际TeamMachineIntegration的完整领域循环/经济/怪物图、明确地图/native/navigation/transport端口及独立native packet writer；包括真实掉落拾取、Buff快照/到期、三Boss颜色与空间、原生Wither字段、unknown column、视距重进/未决退休、Boss死亡、终局及P10守卫。共存/平局/刷新额外采用明确注入的controller状态，不是实际服务器取证。未运行MinecraftServer/World/Entity/玩家连接/客户端，真实Factory绑定及可见性验收仍待完成。


## 31地图浮空字、独立图标与箱子安全快照

D69新增HologramContent、HologramRenderer、ArenaHologramScene与LegacyHologramPort。ProfileSnapshot编译18交互/8门/5箱位全部31条，检查ID覆盖、区域、文本状态集及价格/商品引用；输入只读，53研究源指纹未改。Renderer读取实际loadout、电力、已开区域与物理门，墙枪已持有时显示当前等级名及补弹价格，护甲相同或更高质量显示UNLOCKED，技能断电先于持有态。Door侧别来自实际脚点所在区域，文字显示对侧本地化区域；两侧已经开放时按真实开门交易显示0金币，已物理打开即隐藏。关闭区域不显示商店。

ChestController.RenderView只提供当前stage/site/actor/generation/deadline和显示武器；滚动只读独立visual随机流的最后已提交动画样本（首次可空），CLAIMABLE后才暴露奖品。管理诊断Transaction继续独立，Renderer不能用它提前知道结果。箱子只当前位置可见，MIGRATING期间隐藏；IDLE、ROLLING、CLAIMABLE完整采用2/3/5行布局、奖品名称颜色及领取倒数。

每行按anchor起始Y递减0.25；图标使用独立icon_anchor、5tick采样的3度/tick旋转与0.08幅度/60tick bob，模拟暂停即冻结动画，不消耗箱奖/波序/武器随机。图标采用packet ArmorStand手持槽模型，icon_anchor作为stand脚点加0.4格校正，空五装备后仅hand放置完整Material/data/身份NBT，无名字文本；flags隐身/静音，文字使用0x1A marker，购买图标使用0x0E（无重力、无底座、有手臂且保留客户端可选中体），右臂Pose(-90,0,0)。旧头槽会使普通工具/材料不显示，或者把护甲错误渲染为头部装备，已撤回。工具、胸甲和技能物品统一显示真实物品模型，不使用头盔层代替。没有图标的电源/团队/强化机额外持有一个无文字、无装备、0x0A的私有点击体，中心位于采用交互方块中心，宽0.5高1.975；仍走相同玩家状态、已开区域、距离、供电、价格和当前frame守卫，不修改地图或生成服务端实体。已在隔离官方1.8.9确认步枪完整物品模型和隐藏stand。地图离线检查显示八个武器/护甲点的原锚点上方为实心墙，及perk_5为barrier；对应文字与图标的XZ各向房间空气侧移动1格，固定写入采用锚点及生成器。其余购买点逐个原生观测仍待完成，不能把这些工程锚点称为精确原版截图位置。文字和图标各按自身锚点32格球形范围，不能把图标移到最后一行。

ArenaHologramScene只在所属实际P10发布，检查同场economy/RegionGraph/DoorService；候场/倒数/游戏/技术暂停显示采用地图状态，是否允许购买仍由业务输入守卫裁决，终局清理。角色owner/Key唯一，未决退休保持sticky，重进提高显示generation；glyph/icon在共享资源确认出生后才有interactionId，输入必须额外重查Frame、生命、3格与商品资格。Native适配按真实Frame找保留的资源表，NativeUiItems及Craft NMS副本生成图标，在现有ViewerResources确认式diff输出。

HologramSceneTest13项实际运行比赛/经济/采用空间与门事务，验证31条中当前可见布局的双语/参数、购买和持有态、独立动画/视距、箱子动画与开奖边界/迁移、P10/退休/终局、已锁区域与五护甲。glyph Native LivingView及icon完整compound执行；确认式Model Port为明确测试端口，真实Native ItemStack注册表/图标装备/网络/窗口/客户端未运行。完整Factory还须按模型目录去重原地图label entities，并完成输入、旧资源关闭及实际客户端外观验收，避免源标签与动态标签重复。


原地图标签去重现在采用D70的精确目录角色规则，已接WorldInit与preload READY前审核。当前实际148盔甲架无CustomName，故0标签删除；32个近交互模型为装饰并保留，不能按距离推断成UI。详情与只读256chunk/149实体测试见服务装配章。Native装饰事件保护适配已编译，实际加载/物理/装备与客户端仍待验收。

2026-10-12尸体装备来源修正：皮肤GameProfile、皮肤层仍读取当前原生玩家；手持与四护甲槽从已提交Loadout通过UiRenderer.corpseEquipment构造不可变ItemView，再使用同一NativeUiItems/NMS路径编码并由LegacyCorpseView深拷贝。不再从尚未刷新或已清空的原生背包回采装备，覆盖P5购买/强化后P6同tick倒地的情况。此接口只返回五件尸体外观，不返回ALIVE库存；public inventory继续拒绝以ALIVE状态渲染DOWNED/DEAD并保持倒地空栏。活人退出的捕获也使用同一已提交装备源；已有冻结尸体不重新采样。

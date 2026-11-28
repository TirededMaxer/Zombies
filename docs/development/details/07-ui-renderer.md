# UI渲染与反馈的完整处理

## 展示数据源

UI只读ArenaReadView、PlayerReadView、DefinitionIndex。每个view包含revision、locale、当前生命状态、库存、钱包、门电力、箱子stage、队伍状态。渲染缓存key为(viewerUUID,connectionGeneration,locale,objectId,stateRevision)，不能只用objectId造成中文/英文或owned状态串人。

文本来源350键保持；新增工程键只补不存在分支。[事件绑定表](../contracts/event-bindings.json)列主要事件，其占位符按模板自动提取。所有未使用的历史fixture键保持资料但不生成额外UI。UI引用到已删除EGG键是构建错误。

## 格式流水线

读取本地化模板 → 解析&0..f与&k..o/&r为样式token → 占位符按声明类型插入 → 转换为legacy string或chat JSON → 检查目标通道长度。先替换再正则整体吃&会让玩家名字注入颜色，故用户非可信文本必须作为纯文本token。数字Long.toString后使用Locale.ROOT千位逗号，不受机器中文/英文区域影响。

countdown文本为ceil(ticks/2)/10且一位小数；500为25.0，499仍25.0，498为24.9，1为0.1，0只在已过期状态隐藏，不显示还能救的0.0。match time为分钟总数+两位秒，120分钟显示120:00而非回绕00:00。

displayName插入可信rank样式，若无rank则&7；后续文字恢复模板该处应有样式。weaponName用于商品标题时纯本地化名，奖品正文无外部色时使用武器固有名色。effectName固定DoubleGold&6、MaxAmmo&9、InstaKill&c。其余占位符只允许已登记resolver，没有通用反射读取玩家字段。

## 热键栏和lore

0近战，1/2枪，3ExtraWeapon，4/5空，6/7/8技能。当前选中槽非法时回到上一个合法槽，仍无效回0。枪械堆叠数量显示弹匣余量；经验等级显示弹匣与储备弹药总量，经验条显示其占总容量的比例。弹药数字和比例未改变时不重复调用经验赋值接口。

每个有效武器状态按active_weapon_items的material/data/enchantments/hide_flags=63构建；Unbreakable为真实NBT且隐藏不破损说明。近战Smite只呈现附魔，DamageService已计加成，vanilla攻击事件被取消。强化光效按fixture附魔表现，不能给所有基础枪强加紫光。

lore顺序为对应description_keys → 源定义要求的空行 → damage/ammo/clip/fire interval/reload/upgrade提示模板；近战省略ammo/reload字段，Puncher使用targets与技能cooldown。数值显示由同一个Definition生成，seconds=ticks/20保持可表达小数，去无意义末尾零。原有描述中的数值若与已采用运行值冲突，编译器将数值token化以当前值渲染，并记录fixture差异，不能同时显示两组伤害。

## 菜单刷新和点击确认

Holder含viewer、menuType、matchId、connectionGeneration、openNonce、renderedRevision；InventoryClose只关闭匹配nonce，延迟旧close不能关掉刚开的新菜单。点击rawSlot仅0..topSize-1允许动作，底部玩家栏所有搬运取消。空白格点击无声无状态改变。

TEAM按11/13/15/22固定，无电/没钱/无目标/冷却/不存活各由guard首个理由决定末行。标题和物品base/lore保持现有colors；disabled物品由其name_by_state可用键，没有对应键时采用既有错误footer，不随意新造物品。价格及共同冷却在三按钮同步刷新，旧Wrath报价返回STALE_VIEW。

传送菜单按roster槽序列10/12/14/16，离线和非ALIVE位置为空，不压缩导致指向突然换人；头颅保存目标UUID，点击重查其生命状态。close slot22固定BARRIER；spectator_settings点击只影响本人的速度，选中标记用既有样式无法表达时在lore追加已登记绿色选中键。

## HUD仲裁

ActionBar顺序：DOWNED倒计时 → DEAD提醒（独立生命分支） →救援进度 →修窗进度 →装填 →有效冷却提示。弹药只显示在堆叠数量和经验条，不占用ActionBar。提示消失需发送一次空条后恢复低优先级；state变化立即刷新，普通5tick刷新，倒地timer2tick刷新。

Title优先terminal > completelyDead > downed > revive > round > powerup > power。低优先同tick被高优先替代但对应聊天照发；同优先按inputSequence后一个覆盖，terminal只能一次。低优先被覆盖不排队到之后显示过时信息。fade/stay/fadeOut严格采用主章时间。

SideBar最多15行、每10tick diff更新，先删除不再存在的entries再更新teams；为每行分配不可见唯一entry。拆分prefix/suffix时按legacy字符预算包含§色码字符，不能截断单个§+code或UTF16代理对；suffix前补传承格式占其16字符预算。数值不能截断，只对长玩家展示名缩短并加省略符；如果32字符容纳不了布局，使用已登记短名resolver，而不是丢Gold字段。

## 展示实体和资源

每个viewer真实发送集合为可见范围∩同场世界∩该状态visibility。door关闭才显示，开启即destroy；箱子只当前site显示活跃信息，未激活箱体仍是地图方块但无可购买浮空字；副本原始箱内NBT不能作为能领取的游戏物品。

浮空字anchor为第一行，后续行Y递减0.25；尸体anchor=downFeet+(0,1.65,0)，四行按材料顺序。图标anchor独立，不能自动移动到文字最后一行。31个静态锚点与临时箱奖/尸体/道具不混为同一种生命周期。

增益条只显示瞬间击杀和双倍金币；弹药满载即时生效，不显示增益条。只显示最早结束的当前增益名称与倒计时，以其绝对endTick（相同按ID）计算条进度；结束后显示下一项，刷新使百分比回满。fake Wither跟随观看方向前方16格，隐身且无真实服务端实体。到期先发送无可见文字、零生命的元数据，确认写入后留2个服务tick供客户端渲染，再销毁；有新增益时恢复同一条。1.8客户端会缓存最后一次渲染的Boss状态100帧，清空可避免0.1秒文字残留，空条边框仍由客户端缓存自然消失。

## 玩家可见反馈完整性

购买成功只在commit后播成功提示，金币奖励可合并同tick之和但不得把不同玩家合成一条。失败理由限流不改变状态；抽箱过期离线消息有单独queued/delivered/discarded状态，收到重连消息不意味已复活。纸张再次游玩若暂无房间，玩家仍已正常离开旧场并恢复，不回滚成旧场活人。

所有颜色详情见完整目录，不把“16色齐全”当350文本实际排版都通过。验收需要包含每菜单错误态、每种倒地/救援/死亡提示、三难度标题、动态玩家rank、同枪重复奖、领奖过期、箱子无候选、所有管理员异常提示。

## 事件语义和占位符

[完整resolver合同](../contracts/text-resolvers.json)逐一约束全部文本变量、来源、格式和事件中的人物身份。事件表中的player.downed.broadcast使用Revive；rescue.started.title使用ReviveTitle；rescue.broadcast使用Revived。前两者分别是倒地广播和开始救援，不能当作救援完成消息。完成标题使用项目新增绿色detail.revived。倒数取消使用match.countdown_cancelled，不使用表示重新开始倒数的GameStopCountdown。

WindowRepaired仅在最后缺失木板恢复时发送。每块板的金币通过统一gold.earned发放/显示，不额外触发整窗完成。没有可用枪槽时使用黄色detail.select_gun_slot；“已拥有此枪，请切换后补弹”的旧模板不能用来描述新枪替换槽缺失。全部原始350键继续保留，修正事件绑定而不改写历史文字。

显示变量必须由当前事件快照和菜单行定义显式提供：缺失上下文时抑制该条并写结构化错误，不输出空变量或原始占位符；不阻止已经提交的经济/生命操作。动态格式变量不能从未经处理的玩家名字直接读取颜色。上述失败均须在发布前测试中消除。


## 当前物品与菜单投影实现

UiContent已接入ProfileSnapshot编译，完整覆盖active_weapon_items的30个状态、四种36槽背包、四种菜单、七种技能图标和两页书。武器覆盖/identity、名称与lore引用、材料/附魔值、菜单槽位和声明动作均检查；历史52个fixture继续只作研究资料。UiRenderer输出完整只读36+4背包和菜单视图，保留资料描述/空行/名字色码/附魔，数字由WeaponDefinition生成。容量在lore中显示，实际剩余弹药继续由WeaponInstance/HUD负责；武器Stack数量不充当弹匣。升级提示只列下一等级变化，近战不出现枪弹/装填字段，Puncher使用targets和独立击退冷却。

存活背包固定槽位和灰色占位，第三枪位无技能时为空；倒地只清客户端投影，不清领域技能或武器；死亡为0/4/7/8四工具，候场为书/练习枪/离开。完整装备为靴/腿/胸/头顺序，ghost投影前必须捕获尸体真实外观。原生NBT以NativeUiItems生成，保留display/lore、Unbreakable、HideFlags63、hidden enchant、空AttributeModifiers、match/generation/owner/kind/instance及武器等级。头颅只复制既有textures/signature，书页为native ChatSerializer JSON；两页内容已构建，交互HIDE/悬停/页码控制尚待接入。

BukkitUiProjection是实际库存与Holder适配代码，先预构造所有新物品，再按槽diff，必要时更新护甲和选中槽；setter失败尝试回滚临时视觉before-state并报告平台故障，不回滚已经提交的领域购买/伤害。维护完整Frame/槽位/native item交叉校验，名字或复制NBT不能独立授权武器业务。普通顶层左右点击只有Holder/nonce/revision及真实空间资格均合法才生成意图；其余搬运、drag/drop/creative/number/shift/double click取消。关闭和重新打开由owner队列执行，不在InventoryClick事件内改变视图。真实Bindings、库存原状恢复锁交接及实际Bukkit行为仍待完整ServiceGraph装配与运行验证。

UiMenuSessions在连接生命周期内禁止openNonce复用，拒绝旧世界/旧连接/错误revision/底部槽/晚到旧close。所有输入sequence必须来自完整服务器输入序列，不另起菜单计数器。已捕获意图保存当时报价和requestId；后续刷新不改历史意图，关闭/替换菜单则执行时失效。

TeamMachineService.quote重用购买的实际守卫和效果校验，仅生成只读报价，不扣费、不commit、不新增交易回执；TeamMenuActions将三个按钮映射实际ArenaEventLoop P5。共同冷却/无目标/金币不足顺序与交易一致，POWER_OFF使用团队机器专属说明，钱不足才用红色name_by_state。龙之怒保留原purchases报价，过期点击返回STALE_VIEW；成功保留菜单，重复输入不再扣钱。其他菜单的难度/安全观战传送/飞行速度、热键工具和书控制路由继续接入。

UiProjectionTest16项覆盖全部30状态双语名字/颜色/NBT、材料枚举、近战/Puncher/448-14强化手枪、36+4/技能/ghost/候场、四菜单/错误footer/稳定roster/签名头颅、nonce/revision/线程/旧状态以及实际P5付款、防重复和旧报价拒绝。测试运行独立native数据与明确领域/碰撞端口，没有Bukkit窗口、原生registry ItemStack构造、服务器或客户端。D65登记该范围。工程目录增加11个必要键，当前为350基础+43工程=393键，原采用资料与53研究源未改。


## 菜单动作、交互书与统一HUD的当前实现

D66补齐PlayerMenuActions：WAITING队长难度选择、DEAD观战安全传送和四档飞行速度进入真实队列，执行重查Frame/nonce/连接/生命/当前目标；传送只移动观战相机，冻结downAnchor保持原位。速度偏好绑定当前连接和死亡代际，救起后的实际物理飞行复位仍属于完整玩家状态适配。

BookView/BookController与BukkitBookCommand提供双语两页、16色和格式、hover、local翻页和当前连接/nonce专属HIDE。隐藏值在排队动作提交后更新，结束候场即失效；NativeUiItems序列化原生ChatSerializer JSON。BukkitUiProjection保留候场/观战已选工具槽及交互书覆盖，并按确切Frame/nonce释放。说明书实际slot36→MC|BOpen交接见协议章。15项菜单/书及2项新增回执测试通过，实际原生注册表/书GUI/玩家传送仍未运行。

D67实现HudRenderer和ArenaHudScene：在真实P10冻结14行侧栏与唯一ActionBar。稳定roster座位、完整主怪计划/排队/存活加子怪数、当前金币与难度颜色均从权威读；ALIVE队员行显示金色金币，其他采用ReviveState/DeadState/QuitState。名字仅按完整颜色token及Unicode码点缩短并追加省略号，金币/状态保留；不足容纳时明确拒绝，不猜数字。倒地/救援剩余时间按ceil(ticks/2)/10一位小数，FastRevive看救援者。修窗资格必须由实际WindowService只读绑定提供。

每观众10serviceTick侧栏、普通5tick/倒地2tickActionBar，生命/通道/语言变化立即；技术暂停继续服务刷新而显示冻结模拟值。单个尚未确认的条目先结清，再显示最新优先级；已确认文字/通道/locale单独保存，迟到旧弹药条也会清空一次，迟到旧倒地条不能遮住新死亡提醒。标题在一次发布批次内按优先级和输入序号选择，低优先落选不延后播放，聊天独立；新标题退休旧未决offer，terminal每Frame一次。断线/切世界不向新Frame发送旧事件。

15项HUD专项测试使用实际ArenaEventLoop、明确的名字/修窗/怪数/发送测试端口及独立原生包writer。完整房间Factory、入场/工具输入、真实绑定、HUD客户端外观、BossBar/浮空字/效果和实服验收仍待完成；这些测试不改变478项完整规范验收的planned状态。


团队Buff条和Boss生命字已新增D68的实际P10投影，复用现有确认式资源表，详情见显示执行章。快照来自当前PowerupController和MobLifecycleService，选最早到期，三Boss名称/颜色及HP格式保留，原生Wither脚下16格方案仍待客户端验证。空间高度工程补全为实际Boss盒顶面+0.35Y。完整Factory、静态/交互浮空字、其他模型、声音粒子与获准环境验收继续进行。


31组交互/门/箱位的类型化浮空字及图标已实现D69的P10发布，文字价格/名称从实际业务读取，箱子只读安全显示快照；详见显示执行章。图标目前是独立锚点的marker stand头槽方案，原生ItemStack构造仅编译，13项测试执行glyph/native compound与明确的显示端口。原地图标签去重、真实输入/Factory以及客户端图标中心和朝向仍待验证，不以Native数据通过当外观验收。

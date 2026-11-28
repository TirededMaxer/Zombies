# 声音与粒子

## 事件调度

54个事件与13个武器效果profile来自effects-adopted，24个预设来自particle-presets；完整事件表、音量音高、重复延迟、听众和预设在附录。业务发 `EffectEvent(matchId,eventId,transactionId,emitterId,anchor,targets,tick)`，EffectService解析为最终视听输出。特效不搜索新的受伤目标，不改变实体生命或技能冷却。

静音黑名单先于所有规则：weapon.reload_end、empty、headshot、rescue.start、progress、cancel、success。允许救援进度粒子；“无声音”不能被通用成功音或命中音绕过。每把武器所有等级使用同一效果profile，包括Gold Digger六级；伤害/冷却变化不意味着粒子数量、音高或颜色变化。

match.win和match.lose使用ENDERDRAGON_DEATH，在每个同场听众自身位置发送一次，避免音源距离导致有人听不到；不生成龙、不使用实体死亡来间接播放。完全死亡HURT_FLESH按registry，倒地/受伤音由对应事件规范负责，防止同一伤害再叠原版hurt音两次。

## 粒子几何和颜色

| 预设类别 | 实现 |
| --- | --- |
| line | 沿已结算射线采样到实际碰撞终点，穿透路径可连续，不能延伸到墙后 |
| actual_pellet_lines | 在实际八弹片路径间分配max_points，不重新生成随机散布 |
| ring | theta=2πj/samples；radius随elapsed/duration线性变化；Y=feet+0.12 |
| double_helix | u=j/(samples-1)，theta=2π(turns*u+elapsed/duration)+strand*π，y=height*u |
| segmented_chain | 实际选中目标端点间分段，按shotId固定抖动；不找额外目标 |
| point | 在事件锚点发出，逐点或批包都计真实粒子数量 |

逐预设offset/speed/count/max_points/duration/interval直接读源JSON。服务端发射时刻为0、interval…且严格小于duration；duration控制发射周期，不代表可强制客户端粒子瞬间消失。终局停止后续发射，客户端已收到的原生粒子自然消失。

颜色由1.8.9原生纹理与tint决定。CRIT米灰至棕橙，FIREWORKS_SPARK白，SMOKE黑灰，FLAME橙黄，WATER_DROP蓝，CRIT_MAGIC青蓝青绿，SLIME绿，CLOUD白灰，PORTAL紫，SPELL_WITCH洋红，VILLAGER_HAPPY绿星，ENCHANTMENT_TABLE淡蓝白，EXPLOSION_LARGE白灰。完整映射随预设color字段，不把这些动态纹理误当可固定RGB的现代REDSTONE粒子。

怪物ambient只在脚+0.6点状发，每10tick最多2点；技能粒子绑定真实windup，不用独立计时重复“假蓄力”。分裂粒子在真实成功生成的子怪位置发，受上限压掉的子怪不显示已生成效果。视觉半径永远不能决定爆炸/攻击半径。

## 接收人与预算

声音仅同arena同world成员/观战者；普通nearby默认24格三维半径，粒子32格。shop.no_money/invalid/cooldown仅买家。arena_all在每位听众位置发送一次，不能通过全world广播泄露其他场次声音。

每听众每tick声音最多6，优先match、round、player、weapon、shop、chest、mob、window。同emitter同event最少2tick；按match/event/transaction/emitter/tick去重。一次枪trigger的开火音不是每弹片重复；Pistol双发按实际子发事件遵循registry和2tick去重策略，不能为了强化改变声音配置。

粒子每听众每tick最多160个、96个包，优先attack_telegraph、shot、impact、split、interaction、ambient。超预算对低优先级作确定性等距抽样，所有碰撞和伤害照常执行；不把战斗排队等粒子。性能计数记录requested/emitted/dropped，不自动改难度或出生总量。

## 覆盖关系与清理

registry中event.particle_profile为空时还须解析color_binding、interaction_bindings和mob_event_bindings；不能因字段为空漏掉既定交互效果。具体怪物技能/分裂绑定替代generic mob.skill/split，不叠两层同预设。一个规范化事件键只能投影一次。

箱子roll只在规定15个时刻更新声音/图标，award只在80tick一次；migrate只在旧点一次声音，新点仅粒子。玩家退出或切世界立刻从听众移除；generation不符的延时重复全部取消。原生实体ambient/hurt/death保留范围内，通过自有适配器限制同场听众，其他实体不受插件全局静音影响。

客户端验收分别确认声音枚举兼容、音高音量、最大听距、静音路径、同等级一致性、各颜色族和多场隔离；不把本机JSON通过当作听觉或视觉通过。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/06-platform-packets.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

具体采样和预算分配见[效果运行细则](details/11-effects-runtime.md)。

2026-10-14环境音：固定1.8服务端World.makeSound通过NAMED_SOUND_EFFECT发送ambient.cave.cave。ProtocolPacketOutput在比赛观众当前连接/世界范围内过滤未由本插件标记的矿洞、天气、水/岩浆、火焰和传送门环境音包；武器、回合、命中和技能的已标记反馈保留，离场不再过滤。BOSS出生strikeLightningEffect仅视觉雷击，伤害仍由领域战斗管线管理。

2026-10-15：枪械有效命中播放与练习靶相同的ORB_PICKUP；每个已提交命中事件去重。射手自己的开火声使用其当前眼坐标居中发送，其他听众仍按枪口世界坐标衰减。失败反馈为ENDERMAN_TELEPORT。

回合清场round.clear采用LEVEL_UP升级音，音量0.8、音高1，只向本局玩家播放；终局仍保留胜败的末影龙死亡音。

## 2026-10-16 音效与常驻粒子修正

- 专用提示及操作者自己的开枪／命中反馈对本局听众逐人做耳边混音；购买失败等私人反馈只发给操作者。世界音效及队友枪声保留位置与距离衰减。
- 末影人传送音只用于购买失败；换弹、菜单、救援等操作失败及箱子迁移均不播放该音效。
- 守卫者射线及守卫者枪改用 GHAST_FIREBALL，音量 0.55、音高 1.65；Boss 出生保留闪电雷声。Boss 被击败播放 ENDERDRAGON_GROWL（末影龙咆哮），音量 0.85、音高 1，最终回合击杀也播放。整局胜败仍播放末影龙死亡音效。
- 强化僵尸使用头顶烟雾；火焰、岩浆、烈焰人与 Inferno 使用头顶火焰；守卫者僵尸使用水滴，末影类使用传送粒子，蛛母使用魔法粒子。每4tick按实体ID错开取实时头顶位置，共用预算内最多预留24粒子。
- 道具条只显示最早到期效果的名称、剩余时间和填充比例，结束后显示下一项；瞬杀10秒、双倍金币30秒，弹药满载即时完成且不占条。管理员暂停冻结倒计时。


## 2026-10-16 纯服务端全局听感

`LegacyPacketFactory.listenerSound` 仅用于专门设计的回合、胜败、增益、购买提示、箱子音符、Boss出生提示，以及操作者自己的开枪／命中反馈。破窗、修窗、实体叫声、受伤／死亡、怪物技能和爆炸使用事件位置与距离衰减。队友枪声保留空间感；原生实体声音不改写，PVP音效不受此系统控制。

抽奖旋律的音符去重键使用本次抽奖交易receipt与音符时刻；箱位generation仅表示迁移，不能作为抽奖次数。同一箱位连续抽奖时，每笔交易都独立播放完整80tick旋律，同一音符的重试仍只播放一次。

1.8.9 没有任意音效的“关闭空间化”协议字段，但可利用音频引擎的线性衰减实现接近背景音乐的听感：虚拟音源位于各听众眼睛正上方 1,000,000 格，以 `packetVolume = height / (16 × (1 − gain))` 设置听距，客户端实际输出恢复为设计音量。满音量取 1023/1024，避免无限听距，损失小于 0.009 dB。远处垂直音源使正常移动与转向后的左右偏移很小。它不创建实体、不改客户端、不下发资源包，也不需要修改 Spigot 本体。

隔离原版 1.8.9 音频库验证了 4 档音量与 5 种移动／视角组合：实际 OpenAL 增益误差（非满音量）小于 0.000008；移动约 128 格后的方向投影小于 0.000081；全部正常播放且无 OpenAL 错误。测试主音量设为零，结论为引擎参数验证，未冒充人工听感验收。这里不声称与未公开的 Hygot 实现相同。记录见 `build/global-audio/verification.json`。


## 2026-10-19 范围与可见性修正

以上历史全局规则按最新用户确认收窄：只有专用提示与自己的开枪／命中反馈使用耳边混音，世界声音保持空间感。步枪、狙击、拳套和僵尸电击枪采用可区分的音色／音高，火箭筒与吹箭区分音高；同一武器强化前后保持一致，属于项目调音。

瞬杀与双倍金币同时生效时，条上只显示最早结束的效果及其倒计时；该效果结束后显示下一项，弹药满载不占条。头顶标识每4tick按实体ID错开发送，跟随实时头顶；共用160粒子总预算，其中最多24个优先留给头顶标识，并轮换实体次序。结束且无延迟计划的特效记录只保留最近1200服务tick，避免长局积累到容量上限。

2026-10-20 Boss条核对：1.8.9没有独立BossBar协议；当前恢复现有每观众数据包资源表的原生凋零投影方案，不向Bukkit世界插入实体，没有AI/碰撞/掉落；隐身、静音、隐藏头顶名牌，metadata20=881按官方1.8.9 RenderWither公式缩小模型及护盾；显示位置距视角32格，取消上下看时的高度截断。按最早到期增益显示并沿用到期清字／销毁流程。弹药补满不显示倒计时，PVP不接入此显示。

原版客户端限制：BossStatus存在100渲染帧缓存，health=0仍绘制底框；现有2服务tick清字后销毁尚未彻底解决残余空条。客户端组件和自定义HUD通道已经回滚；后续实现仅接受纯原版Minecraft1.8.9客户端，不要求安装模组或修改客户端。

2026-10-20音效追加：龙之怒在WrathResolved生效时向本局玩家播放ENDERDRAGON_GROWL（1.8.9 mob.enderdragon.growl，对应新版entity.ender_dragon.ambient）；怪物破窗改为ZOMBIE_WOODBREAK（新版entity.wither.break_block使用相同的mob/zombie/woodbreak音源），保留窗户处空间音。回合开始使用WITHER_SPAWN（pitch1），BOSS击败使用WITHER_DEATH。倒地使用ENDERDRAGON_GROWL、pitch0.5、volume0.9，向本局玩家耳边播放，不发送给主城或PVP。此为用户确认的BV1WgivBFEv3低吼音效；原版事件仍会随机选择growl1—4，不固定growl3文件。胜败音仍为此前要求的末影龙死亡音。

## 2026-10-20 受伤与购买分流

普通正伤害仅播放空间化HURT_FLESH（game.neutral.hurt），不再复用player.downed。只有真实ALIVE→DOWNED事件触发本局低音高末影龙低吼；救援开始／取消／成功保持静音。

技能购买成功独立使用shop.perk_purchase：FIREWORK_TWINKLE，volume0.6、pitch1.1，沿用购买提示的本局听众范围。武器、护甲等其他购买继续ORB_PICKUP。电击枪攻击采用项目设计替代FIZZ（volume0.65、pitch1.8），保留既有青蓝电击粒子与攻击逻辑。

12种远程武器具有不同的音源／音高／音量组合；火箭筒与吹箭共用SHOOT_ARROW音源，音高分别0.65与1.8，不宣称12个基础音源全部不同。步枪继续FIREWORK_BLAST / pitch1.55；从BV1vu411f7GG中提取的FIREWORK_LARGE_BLAST / pitch2.0候选待用户试听批准，未应用，材料见docs/research/rifle-audio-2026-10-20。

2026-10-20用户试听后确认：步枪改为FIREWORK_LARGE_BLAST，pitch2.0、volume0.6，各级一致。换弹声正在取证，仅查找候选，既有reload_start/reload_end静音规则继续保留。

## 2026-10-20 换弹和BOSS击败音最终确认

成功开始换弹时播放一次HORSE_GALLOP，pitch0.5、volume0.6。手动换弹、空弹触发、最后一发自动换弹以及终极手枪第二连发耗尽均从真实成功状态生成RELOAD_START表现事件；重复请求和正在装填、满弹、无后备弹等失败分支不生成声音。该事件不创建射击记录，不推进弹道随机数，不增加命中或扣除弹药。自己听耳边音，同局24格内队友听空间音；装填结束继续静音，不增加循环声。

BOSS击败改为IRONGOLEM_DEATH，pitch0.8、volume0.85，向本局玩家播放一次。回合开始WITHER_SPAWN、清场LEVEL_UP、胜败ENDERDRAGON_DEATH、倒地ENDERDRAGON_GROWL不变。不是把BOSS击败音复用到普通怪死亡。

2026-10-21近战声音修复：由于原生伤害事件被取消，近战与零伤害徒手／持枪接触的原生受伤音不会自动触发。现在成功近战接触由NativeMobPlatform在怪物位置播放其原版物种受伤声，每只怪每服务端世界tick一次；P10近战只发Animation1，不再同时发Status2造成双响。远程及其他伤害保持Status2。近战无枪械ORB_PICKUP提示音；致死不叠加受伤声，仍走Status3死亡声与20tick尸体消失流程。所有这类声音保留方向和距离衰减，PVP不受影响。

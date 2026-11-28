# 资料编译和全参数绑定

## 编译阶段

DefinitionCompiler的输入为当前53文件基线中选定的规范JSON与工程合同。输出是不可变ProfileSnapshot及sourceMap。编译器不读用户MC目录、不启动服务器来补默认值、不从原始wiki重复推导已选配额。

流程固定：校验原始文件SHA → 解析UTF8和schema → 建立稳定ID索引 → 合并引用 → 编译属性增量/波次/物品 → 解析空间和显示 → 验证跨模块守恒/边界 → 计算profileRevision → 写临时编译目录 → 完整校验 → 原子切换当前profile。任何一步失败保留原可用profile。

sourceMap每个输出字段记录sourceFile、JSON Pointer、authority=USER/ADOPTED/ENGINEERING、transformId。来自本规格的补充值关联D29..D40，不能让新的魔法数无出处。资料中的status/original_verified/provenance保留诊断侧，不转换成游戏BUFF或UI。

## 绑定表

| 定义族 | 源 | 编译输出和检查 |
| --- | --- | --- |
| 比赛 | match-flow、wave-design | 人数/状态/时限、主子怪上限、重试预算、三难度倍率 |
| 波次 | rounds-designed三文件 | 每round连续waves、tick、quota token、visualId，90round/266wave不重算组成 |
| 怪物属性 | mob-attributes | 增量按round/wave合并，不把空值置零；R19 FireZombie override、RIP R5Boss特例 |
| 怪物战斗 | mob-combat | melee_base/skill/immune/children/Boss bar，与source Strength描述隔离 |
| 怪物外观 | mob-visuals/mob-head-textures | 24变体、1.8实体/装备/染色/头部/overlay，固定纹理hash |
| AI | ai-combat与工程算法 | 目标/寻路周期、攻击距离式、破窗范围；旧hitscan头盒被weapon-runtime当前上30%合同覆盖 |
| 武器 | weapon-runtime | 13族30状态、冷却/装填/范围/扩散/技能，通用值先合并后逐枪覆盖 |
| 金币 | economy | hit奖励、价格、最终floor、机器规则、修窗cap |
| 玩家 | perks-player/revive-death | 7技能、护甲购买、3种复活、倒地/无敌/持有技能规则 |
| 箱子 | chest-migration | 8项等权池、动画时间表、80出奖200领取、迁移候选及已付费锁 |
| 窗 | windows与spatial | 每板block state、owner/tick、对应出生/landing/vault |
| 地图 | spatial/map-models/map-conversion | 8region/8door/30window/5box、模型tileNBT、精确模板文件 |
| 道具 | powerups | 三种种类、掉落门槛/轮转、拾取、超时/闪烁、Boss清理 |
| UI | ui-catalog/ui-layouts/holograms/color-contract | 模板、slot、name/lore、31anchor、样式和placeholder resolver |
| 效果 | effects/particle-presets | 52事件、24预设、声音/粒子/颜色/听众/预算，特殊覆盖后去重 |

## 引用和默认规则

weapon level取当前id下连续数组；source_fixture只作证据，不参与选择运行等级。weapon_common只对缺失键提供默认，逐枪显式null表示不适用，不能被默认clip容量覆盖。所有13family共用的强化效果规则在编译后逐个level断言同profileId。

怪物每个wave的有效属性使用最后一个不晚于该round/wave的changed_fields，变化体现在spawn snapshot，已活怪不随新wave突然换装备/HP；对召唤child取实际生成时的当前round/wave，不用父亲刚生成时的旧阶段。早期未出现族不建立可生成定义；只有明确的RIP R5Bombie允许first available baseline。

mob_visual采用最新不晚于spawn的variant；armor_points是独立战斗数值，穿铁甲模型不覆盖已选armor。material名转1.8枚举，找不到是error，不用STONE占位。头颅texture引用必须在固定3份MHF目录中有值/hash；皮肤下载失败不能运行时替换为随机Steve。

## 文字与UI绑定

en_us/zh_cn必须所有基础键存在，占位符集合一致；已有颜色顺序按当前稿保持。工程reason默认键与operation-specific override全能resolve。菜单state_sets、描述键、物品名称键和hologram params均检查；缺少数值lore值是error而不是显示%damage%。350基线键中历史fixture允许不被游戏引用，但被运行引用的键必须有至少一个消费位置。

书本click/hover不使用任意json文本透传，编译为白名单动作；槽位和菜单size先检查再打包。packet材质和声音匹配1.8适配器能力表，不能以最新Bukkit枚举存在为依据。粒子geometry别名规范化：horizontal_ring->ring、actual_hit_ray->line、hit_point->point，保留原名sourceMap；parameter语义按效果细则一致。

## profileRevision和复现

revision=SHA256(按路径排序的规范输入文件hash清单 + 按ID排序的工程decision JSON + 编译器schemaVersion)，UTF8无平台换行差。不能用修改时间当revision；同内容不同电脑必须一致。生成产物也记录其hash；Java启动先验证产物revision和数据结构，不到一半发现缺某种Boss再崩。

复现包保存masterSeed、stream states、inputSequence命令序列、profileRevision和build SHA。视觉随机流独立，关闭粒子重放不能改变命中。日志用于诊断重放，不赋予崩溃后继续比赛或再次发奖权限。

## 素材叶字段的处理边界

41730个叶字段索引包含坐标分量、NBT、英文原文、颜色审计和研究来源；这些是完整追踪粒度，不应伪称41730条玩法规则。开发者可从输出sourceMap回到源pointer确认值，再由章节定位算法。新增运行参数必须在白名单schema登记，未登记字段视为编译错误；纯来源元数据新字段只发审阅提示，不自动改变玩法。

地图模型NBT等大对象可作为opaque resource复制，但必须整对象校验hash、保留全部键与类型；不要为了类型字典只列常见装备字段而丢旋转/姿态/TileEntity数据。门窗导出只是便读视图，原始完整NBT文件仍是规范性源。

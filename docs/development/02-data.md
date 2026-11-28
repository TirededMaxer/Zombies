# 数据与配置

## 唯一输入和编译产物

研发采用目录为 `docs/implementation-kit/working-profile/data`。它包含证据字段、解释文字和运行参数，不应把每个 JSON 原样当作无类型热配置。实现 `DefinitionCompiler`，将下列规范性源文件编译成 `ProfileSnapshot`；任何不认识的规范性字段报错，证据字段保留在 sidecar 索引中。

| 输入 | 运行定义 |
| --- | --- |
| spatial-adopted、map-models-adopted、map-conversion-report | ArenaDefinition、DoorDefinition、WindowDefinition、ModelDefinition |
| rounds-designed-normal/hard/rip、wave-design | RoundDefinition、WaveDefinition、SpawnPolicy、DifficultyModifiers |
| mob-attributes-adopted、mob-combat-adopted、mob-visuals-adopted、mob-head-textures | 已合并 MobDefinition、SkillDefinition、VisualVariant |
| weapon-runtime-adopted | WeaponDefinition、LevelDefinition、CollisionPolicy |
| economy-adopted、perks-player-adopted、powerups-adopted | EconomyDefinition、PerkDefinition、ArmorOffer、PowerupDefinition |
| revive-death、corpse-model、chest-migration、windows-adopted、match-flow-adopted | LifeRules、CorpseDefinition、ChestRules、WindowRules、MatchRules |
| ui-catalog、ui-layouts、holograms-adopted、color-contract | TextCatalog、MenuDefinition、InventoryLayout、HologramDefinition |
| effects-adopted、particle-presets | EffectEventDefinition、ParticlePreset、ListenerPolicy |

源文件、SHA256 和文档绑定见 [材料清单](contracts/source-manifest.json)。运行包携带采用参数和指纹，服主手动安装配套世界模板到插件数据目录的 `templates/dead_end`；Jar不携带世界文件，不能打包整个研究目录、重复录像或外部仓库。2026-10-11部署要求覆盖早期地图自动安装方案。

## 类型与标识

- 坐标：包含世界语义的 double XYZ，脚坐标与眼坐标明确区分；方块用 integer XYZ；方块状态为 1.8 ID/data 与可选完整 NBT。
- ID：定义 ID 为稳定字符串；`matchId` 为 UUID；`entityId` 为场次内单调 long；协议实体 ID 单独分配，不当作持久化 ID。
- `PlayerSession`：UUID、connectionGeneration、joinOrder、lifeState、wallet、loadout、perks、armor、downAnchor、bleedTicks、rescueOwner、immunityUntil、stats、restoreRecordId。
- `WeaponInstance`：instanceId、definitionId、level、clip、reserve、nextAttackTick、reloadEndTick、reloadGeneration、skillReadyTick。替换产生新 instanceId；切换物品不重置时钟。
- `MobState`：logicalId、family、spawnRound/wave、difficulty、primary/child、parentId、hp/maxHp、armor、movement、visualId、windowPhase、targetId、skillState、statusEffects、generation。
- `ChestTransaction`：receiptId、actor、sourceSite、roundId、prizeId、seed、debit、stage、awardTick、deadlineTick、claimed、expiredMessageState。
- `ArenaSession`：profileRevision、worldUUID、roster、state、roundId、roundTick、simulationTick、seedStreams、spawnQueues、activeHostiles、projectiles、teamBuffs、terminalRecord。

HP/伤害用 double，保持精度；金币用非负 long，安全加乘检查溢出。tick 用 long，持续时间定义用正整数。球形范围统一比较平方距离；不对坐标先取整。金币格式千位逗号，计时 UI 的进位按 catalog.number_format，绝不反向用 UI 秒数驱动模拟。

## 随机数

开局生成并记录 masterSeed；以固定哈希派生 spawn、chestPrize、chestMove、powerup、spread 五条独立随机流。粒子使用独立 visualSeed，观众数量和丢帧不会影响奖品。候选按稳定 ID 排序后抽样；不使用 HashMap 迭代顺序。保存每次箱子结果与流序号，播放抽奖动画不能再次抽取结果。

## 校验规则

每难度恰 30 回合，round 从 1 连续；每波配额和等于 scheduled_count，回合和等于 scheduled_count_sum；tick 非负、wave 递增；BOSS 波的 Boss 计入计划数量。全部引用怪物有合并属性、外观和战斗定义。RIP R5 Boss 允许明确登记的早期基线，不允许通用“找不到就取 Zombie”。

武器等级连续且只接受 30 个 adopted states；52 个历史外观 fixture 不作为额外武器。子弹 clip/reserve 容量非负，近战空弹药字段为无，不当作 0 发枪。技能价格和机器价格来自唯一经济定义；UI 价格从该定义渲染。

每个地图门板和窗板记录均须有合法方块状态，位置在模板范围，所属区域存在；出生脚下有支撑、身体空间足够；地图实体模型去重 ID 唯一。菜单槽位不重复且小于容量；350 个文本键双语齐全、占位符集合匹配、颜色码合法；active_weapon_items 均映射有效武器等级。

所有粒子、声音和材质必须存在于 1.8 适配器枚举。Effects 的静音覆盖优先于任何通用命中音；一个事件只能产生一个最终预设选择。配置检查生成 error/warning 报告；规范性缺失为 error，原版证据置信度为说明而不是阻止启动。

## 配置层次与安全加载

`config.yml` 包含 schemaVersion、languageDefault、maxConcurrentArenas、lobbyLocation、templatePath、logRetentionDays、diagnosticsEnabled、profileId 和 arenas；首版默认 zh_cn、1 场、30 天日志、诊断关闭。大厅位置必须由安装者配置并验证；未配置时只开放SETUP_ONLY管理入口，不能加入游戏。语言命令可按人覆盖。

玩法数值从编译 profile 导入，管理员可在完全空闲时切换 profile；不允许修改活跃对象底层定义。读文件先限制单文件 32 MiB、递归深度 64，禁止路径穿越、symlink 导出模板根目录。世界 ZIP 仅解压白名单路径且累计大小不超过 1 GiB，模板 SHA 校验失败禁止注册。

本规格的补充工程选择记录在 `design-decisions.json`，原始 v6 数据不被悄悄覆写。运行定义以“采用 JSON + 明确补充规则”编译；有明确冲突时按范围章权威顺序出诊断，不能让最后加载文件碰巧获胜。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/09-build-config.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

全部采用参数的编译绑定见[资料编译细则](details/12-definition-compiler.md)。

# 架构与依赖

## 平台和前置

| 项目 | 冻结选择 | 接入方法 |
| --- | --- | --- |
| 服务端 | Spigot 1.8.8，CraftBukkit 包 v1_8_R3 | 编译 API 与原生适配层一致，启动检查 |
| 客户端 | 原生 1.8.9 | 默认纹理；跨版本客户端不列入首版验收 |
| Java | 8 字节码，Java 8 服务运行环境 | 不使用现代 Java 语法或现代 Bukkit API |
| 前置 | ProtocolLib 4.8.0 | 玩法强制要求4.8.0；plugin.yml用`softdepend: [ProtocolLib]`保留独立原状恢复，Maven provided，独立安装 |
| 构建 | Maven，现有项目坐标和入口类 | 单 Jar，业务包分层，不为目录拆分引入多插件部署 |
| 数据 | UTF-8 JSON，平台 Bukkit YAML 用于运维配置 | Gson 2.10.1 私有重定位打包，实施时锁定依赖校验和 |
| 存储 | 本地追加日志与原子 JSON 快照 | 无数据库服务，无玩家金币外接经济 |

ProtocolLib 负责逐观察者协议数据、假玩家、标题、ActionBar、世界边界和浮空字包。它不负责救援状态、掉落、AI 或价格。其 [4.8.0 源码配置](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/pom.xml)使用 Java 8 编译目标；[项目文档](https://raw.githubusercontent.com/dmulloy2/ProtocolLib/4.8.0/Readme.md)提供 packet API 和依赖接法。本规格选择该固定版本，实际旧服协议兼容须在适配器阶段逐项验证，不把版本选择等同运行通过。

Gson 2.10.1 的[官方版本文档](https://raw.githubusercontent.com/google/gson/gson-parent-2.10.1/README.md)给出 Java 7 最低运行要求，适合此 Java 8 目标；只作为随 Jar 内置的库，不增加前置插件。

原生寻路、属性、碰撞形状集中在 `platform.v1_8_R3`。需要服务端构建产物时，按 [Spigot BuildTools](https://www.spigotmc.org/wiki/buildtools/)明确指定 `--rev 1.8.8`，放在项目独立工具目录；不自动寻找或调用用户本机 MC。采用 ZAP 的算法契约，重写 1.8 适配，不能直接复制它的现代版本 NMS 类。

Vault、Citizens、MythicMobs、WorldEdit、PlaceholderAPI 和第三方浮空字插件不作为前置。没有相应外部产品需求时，不加入其生命周期和兼容成本。素材使用许可、依赖 LICENSE 和来源清单随交付保留；算法参考与直接代码复用分别登记。

## 模块分层

所有新类以 `io.github.tirededmaxer.zombies` 为根包。

| 包 | 主要类型 | 唯一责任 |
| --- | --- | --- |
| bootstrap | ZombiesPlugin、ServiceGraph、StartupValidator | 按顺序启动和逆序销毁 |
| definition | DefinitionCompiler、ProfileSnapshot、DefinitionIndex | 从材料产生不可变类型定义 |
| arena | ArenaManager、ArenaSession、ArenaClock、ArenaEventLoop | 场次、成员、世界、模拟时钟 |
| match | MatchStateMachine、RoundController、TerminalArbiter | 开局、逐波、回合边界、唯一终局 |
| world | WorldTemplateService、RegionGraph、WindowService、DoorService | 世界副本和地图状态 |
| player | PlayerSession、LifeStateMachine、ReviveService、Loadout | 玩家与复活状态 |
| combat | DamageService、RayQuery、StatusService、ProjectileService | 唯一伤害、碰撞、状态效果 |
| mob | MobFactory、MobController、TargetSelector、SkillController | 自定义 AI、外观和分裂 |
| weapon | WeaponService、ReloadService、WeaponInstance | 攻击输入和武器状态 |
| economy | Wallet、TransactionService、ShopService、PerkService | 金币与原子购买 |
| chest | ChestController、ChestTransaction、MigrationController | 抽奖、领取与迁移 |
| powerup | PowerupController、TeamBuffs | 地上道具和团队限时效果 |
| presentation | UiService、LocaleService、CorpseService、EffectService | 仅投影既成状态，不决定伤害 |
| persistence | SessionJournal、PlayerRestoreStore、StatsStore | 异步写入、恢复和幂等结算 |
| platform | ServerAdapter、PacketAdapter、WorldAdapter | Bukkit/NMS/ProtocolLib 版本边界 |
| command | CommandRouter、PermissionGate | 指令解析为合法业务意图 |

状态只由所属模块写入。UI 不修改金钱，效果不修改生命，NMS 实体死亡事件不直接推进回合。跨模块通过带 `matchId` 和版本号的服务命令/领域事件交互。

## 最小接口契约

```java
interface ArenaCommand { UUID matchId(); long inputSequence(); }
interface SimulationClock { long tick(); boolean paused(); }
interface DamageService { DamageResult apply(DamageIntent intent); }
interface TransactionService { PurchaseResult execute(PurchaseIntent intent); }
interface ReviveService { ReviveResult revive(ReviveIntent intent); }
interface ServerAdapter {
    boolean supportsRuntime();
    CollisionSnapshot queryCollision(WorldRef world, Bounds bounds);
    void applyMobState(MobHandle mob, MobRenderState state);
    void setNavigation(MobHandle mob, NavigationIntent intent);
}
interface PacketAdapter {
    void present(ViewerId viewer, PresentationBatch batch);
    void restoreViewer(ViewerId viewer, ViewerSnapshot original);
}
```

这些是待实现接口规范，类型均须在项目中定义，不是可直接粘贴编译的现成 API。Result 必须含 accepted、reasonCode、stateRevision；伤害另含 appliedHp、killed、goldDelta，交易另含 receiptId、chargedGold、effectId。拒绝不能用空返回值隐含原因。

## 线程和输入

只允许服务端主线程读写 Bukkit 世界、实体、物品栏和所有比赛可变状态。异步线程只做文件复制、解析、序列化、日志/快照 IO；传递不可变 DTO，完成后投递主线程，复查 `matchId` 和 generation。旧比赛的异步回调必须直接丢弃。

协议线程只提取白名单输入并排队，不操作 Bukkit。使用主线程输入序号，不信任客户端坐标、价格、物品名字或 NBT。单人每 tick 接受最多 20 条交互意图；超出丢弃且不罚金币，枪械合法射速另由武器冷却判断。输入队列每人上限 100，过量记录限流指标。合法攻击不因包重复被额外触发。

每场只有一个 tick 入口。Bukkit 事件监听器负责取消原版行为并产生意图；纯领域状态变化由事件循环执行。对原版致死等无法等下一 tick 的情况，立即取消 vanilla 事件，记录待处理伤害；不让原版死亡先发生。外部插件取消的伤害不重新强行施加。

## 启动和关闭

启动次序为固定服务端版本检查 → 原状存储/锁监听/恢复循环 → 配置与资源编译 → 原状记录异步审计 → ProtocolLib玩法适配器 → 房间注册 → 玩法监听器/命令/主循环。任何玩法前置检查失败均禁止游戏入口；大厅未配置进入SETUP_ONLY并保留管理配置命令，服务端版本不匹配或原状恢复基础设施无法建立时才自禁用；玩法资源/配置/ProtocolLib验证失败进入RECOVERY_ONLY，不注册玩法入口并保留恢复。日志列出准确文件和字段，不创建半可玩的房间。

关闭先禁止新输入，再使所有场次技术中止，恢复玩家、协议外观和虚拟床，提交日志，卸载并回收自有世界，取消任务，移除 ProtocolLib 监听。所有清理方法须可重复调用；任何单项失败继续其他清理并写待恢复记录。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/02-models-interfaces.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

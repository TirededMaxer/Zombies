# 穷途末路插件开发规格

本规格覆盖 Dead End 从候场、开局、30 回合战斗到结算和世界回收的完整插件。开发目标是准确实现当前采用的材料与用户确认规则；允许项目设计补齐原版不确定部分。可以开始实现，材料取证不再作为开工前置条件。

材料基线日期为 2026 年 10 月 8 日，文档完全细化版修订于 2026 年 10 月 9 日。当前仓库已实现部分领域核心与平台基础，本目录描述完整目标，实际代码状态见[实现进展](implementation-progress.md)。所有时间除特别说明均为服务端模拟 tick，20 tick 对应正常 TPS 下的 1 秒；生命以 HP 计，2 HP 为一颗心；物品栏槽位从 0 开始。

直接阅读[完整开发文档](完整开发文档.md)：一份文件包含15个模块章、23个执行细则和13个完整附录，覆盖全部参数、颜色、文字、坐标、对象字段、56操作、事务和478项计划验收。原始参数与NBT通过规范JSON保持唯一来源，不另抄一套可漂移数值。

## 阅读入口

| 文档 | 开发职责 |
| --- | --- |
| [范围与决策](00-scope.md) | 权威顺序、必须保持的用户规则、补充设计边界 |
| [架构与依赖](01-architecture.md) | Java 模块、服务接口、线程模型、前置插件 |
| [数据与配置](02-data.md) | 配置编译、模型、单位、引用、资源打包 |
| [地图与区域](03-world.md) | 世界克隆、区域、门、窗、交互、保护 |
| [比赛与波次](04-match.md) | 状态机、tick 顺序、三难度、终局、故障 |
| [怪物与战斗](05-mobs.md) | 属性、模型、AI、Boss、子怪、伤害 |
| [武器](06-weapons.md) | 全武器、弹药、射击、装填、碰撞和升级 |
| [经济与交互](07-economy.md) | 金币、技能、护甲、机器、箱子、道具 |
| [玩家与救援](08-players.md) | 倒地、抢占救援、死亡、复活、重连、尸体 |
| [文字与界面](09-ui.md) | 双语、全部物品栏、菜单、浮空字、颜色 |
| [声音与粒子](10-effects.md) | 事件绑定、轨迹、颜色、接收人、预算 |
| [命令与运维](11-operations.md) | 命令、权限、房间、安装、管理、配置更新 |
| [持久化与故障](12-persistence.md) | 玩家还原、统计、崩溃、清理、性能 |
| [验收规格](13-acceptance.md) | 按场景验收及自动测试与客户端验证边界 |
| [开发任务](14-delivery.md) | 分阶段依赖、完成定义和交付清单 |

[数值与坐标附录](appendices/catalog.md)直接从工作材料生成，包含全部武器等级、逐波配额、地图交互、怪物配置、UI 和效果入口。[需求追踪表](appendices/traceability.md)逐条连接现有 260 个字段、负责章节、采用文件和验收场景。[126 个验收场景](appendices/acceptance-cases.md)覆盖成功、拒绝、并发、边界和恢复路径；[77 个事件文字绑定](contracts/event-bindings.json)列明通知通道与准确占位符。

原始 JSON 是规范性附件：正文描述算法与协作，附件提供完整参数，两者须同时实施。

## 开发基线

- 服务端 Spigot 1.8.8，客户端验证目标原生 Minecraft 1.8.9，Java 8 字节码；只提供 `v1_8_R3` 服务端适配器。
- 唯一必需前置插件选定 ProtocolLib 4.8.0；地图、AI、经济、浮空字、技能和尸体由本插件持有业务状态。
- 三难度各 30 回合；13 种正式武器、30 个有效武器等级状态；17 个怪物家族、28 个外观变体；8 区域、8 门、30 窗、5 箱位。
- 350 个双语文本键、4 个菜单、31 个静态交互浮空字锚点、52 个效果事件、24 个粒子预设。
- 原版证据、用户规则和项目设计保留各自来源，不把采用值称为原服实测结果。

## 维护文档

先读范围、架构与 tick 顺序，再按开发任务建立模块。实现时从配置编译器加载材料，不在多个 Java 类重复抄数值。修改采用值必须修改唯一输入及关联验收。材料直接使用展开目录；相同字节的资料副本通过相对链接引用唯一原件，不再重复保留整套ZIP。

下面的脚本仅在相关规范或采用材料变更后按需使用，不作为每次编码或构建的前置步骤：

```sh
python3 docs/development/scripts/build-reference.py
python3 docs/development/scripts/build-details.py
python3 docs/development/scripts/build-protocol-appendix.py
python3 docs/development/scripts/build-completion.py
python3 docs/development/scripts/build-failure-contracts.py
python3 docs/development/scripts/build-handbook.py
```

六个 build 脚本保留完整规格的生成能力。文档和资料层反复检查字段数量、链接和覆盖表的validate脚本及旧报告已删除。运行资料的指纹由配置编译器和构建检查负责；协议包、寻路、躺姿、颜色显示及多人时序按实际改动选择必要验证。

## 完全细化实施手册

以下23章与前面的15章合并使用，给出具体算法、对象字段、事件、包和持久化约束。

| 详细章 | 内容 |
| --- | --- |
| [内核时序](details/01-kernel.md) | 四种时钟、十阶段、倒地首tick、救援完成tick、DoT尾脉冲 |
| [类型和接口](details/02-models-interfaces.md) | 对象所有权、API封套、回执、事件、固定随机算法 |
| [全部操作分支](details/03-operation-branches.md) | 守卫顺序、付款、槽位、旧报价、动作冲突 |
| [战斗算法](details/04-combat-algorithms.md) | 射线/DDA/扫掠球、爆头、伤害算例、状态、击退 |
| [空间算法](details/05-spatial-algorithms.md) | 区域/门/窗精确锚点、安全搜索、出生/翻窗、世界回收 |
| [平台与协议](details/06-platform-packets.md) | Bukkit事件桥、旧版packet、尸体、床、Guardian、观战 |
| [UI渲染](details/07-ui-renderer.md) | 文本resolver、槽位/lore、菜单nonce、HUD仲裁、显示资源 |
| [存储与恢复](details/08-storage-recovery.md) | 写入格式、还原状态机、playerdata提交、重连、故障矩阵 |
| [构建与配置](details/09-build-config.md) | 完整配置Schema、首次设置、依赖/资源打包、升级回退 |
| [详细验收](details/10-verification.md) | 数学向量、故障注入、实际客户端和发布门槛 |
| [效果运行细则](details/11-effects-runtime.md) | 全部效果分派、坐标基底、几何采样、预算与延迟清理 |
| [参数编译细则](details/12-definition-compiler.md) | 全数据源绑定、继承/覆盖、类型、sourceMap与复现 |
| [服务组装与路由](details/13-service-assembly.md) | 启动次序、入场、回调、输入优先级、所有权与关闭 |
| [怪物逐帧执行](details/14-mob-execution.md) | 生成计划、导航、破窗/翻窗、每种技能、死亡/子怪 |
| [武器逐步执行](details/15-weapon-execution.md) | 上下文、特殊枪、延迟子发、弹体、命中、状态与金币 |
| [经济逐步执行](details/16-economy-execution.md) | 购买before/commit/undo、技能派生、团队机器、箱子/道具 |
| [玩家逐步执行](details/17-player-execution.md) | 生命/连接组合、救援归属、取消、三条复活、尸体交接 |
| [显示逐步执行](details/18-presentation-execution.md) | 逐viewer缓存、全部显示资源、包fixture、颜色和预算 |
| [原状恢复执行](details/19-restoration-execution.md) | 完整NBT/属性、资产锁、playerdata核验、崩溃/结果提交 |
| [完整联调验收](details/20-integration-verification.md) | 覆盖维度、20组交接序列、平台/客户/性能证据 |
| [敌方伤害与导航端口](details/21-enemy-combat.md) | 近战、技能、敌弹、爆炸、玩家模式火、原生方法与卡住恢复 |
| [完整实现责任](details/22-completion-contracts.md) | 35模块责任、全部入口/清理、证据等级与READY/发行门槛 |
| [逐拒绝与出生提交](details/23-rejection-placement.md) | 全部142专用失败分支、真实尺寸、稳定重试、注册回滚及11出生边界 |

附录包含[操作执行路由](appendices/execution-routing.md)、[联调场景](appendices/integration-cases.md)、[敌伤边界](appendices/enemy-acceptance.md)及[拒绝分支与出生边界](appendices/rejection-placement.md)。这些是设计预期，按改动选择相关场景，不要求逐项自动化测试。

可直接查看[完整字段字典](appendices/runtime-models.md)、[逐操作合同](appendices/operation-branches.md)、[所有门窗方块坐标](appendices/spatial-blocks.md)、[精确边界场景](appendices/detail-acceptance.md)。机器可读版还包括[state-transitions.json](contracts/state-transitions.json)、[config.schema.json](contracts/config.schema.json)与[资料来源清单](contracts/source-manifest.json)。

本次细化还修正了倒数取消、倒地广播、救援开始/完成、整窗修复和选枪槽的文字事件绑定；原始350键保留，新增32个工程文本键。全部变量见[文本解析合同](contracts/text-resolvers.json)。

Java实现已开始，当前已实现模块、验证范围和继续执行项见[实现进展](implementation-progress.md)。

固定平台细节见[19种协议包与26条元数据附录](appendices/protocol-reference.md)：存储字段与线上序列、条件mode、类型/index、负坐标编码和30份固定源码指纹。完整编码责任拆为[逐模块清单](14-delivery.md)，各行列入口、同步交接、失败/回收与证据边界。

[模块责任合同](appendices/implementation-contracts.md)列出输入、方法、守卫、提交、取消、故障和清理要求，配合字段字典指导实现。

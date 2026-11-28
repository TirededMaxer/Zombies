# 全插件实现责任与完成门槛

本章是逐项编码和交付检查入口。完整目标包含实际可玩的房间、所有内容和生命周期；某个类已存在、某次编译通过或文档已生成都不能单独满足相应模块。具体数值只取规范JSON，完整守卫/状态变更取56操作合同，避免重复抄出另一套参数。

## 每个模块的提交单位

[实现责任合同](../contracts/implementation-contracts.json)规定全部模块的输入、唯一写入者、方法责任、守卫、提交输出、取消、故障、清理和证据。[逐模块责任附录](../appendices/implementation-contracts.md)可直接按行执行。每项至少交付以下闭环：

1. 编译定义并保存sourceMap，类型/单位/引用/指纹拒绝准确到JSON Pointer；所有业务计算引用冻结ProfileSnapshot。
2. 实际入口将输入归一为命令，取消原版冲突路径，按固定阶段重验连接、生命、空间、对象revision与权限。
3. 先完整构造MutationPlan和before；普通拒绝保持金币、物品、HP、任务、随机流均不变。
4. 成功同步提交全部权威状态；新事件在提交后产生，有稳定match/类型/sequence/causation；消费者不再执行命令。
5. 输入重复、旧generation、关闭、掉线、倒地、暂停和终局都具有明确取消语义；已提交交易不因显示错误退款。
6. 每项自有资源进入registry，有owner和幂等清理方法；清理失败保留责任与重试，不虚报归零。
7. 用真实被测方法跑成功/拒绝/重复/边界/故障场景；涉及世界/包/真人的模块补适配器与客户端证据。

动作实现覆盖必须严格等于contracts/runtime-enums.json的Action集合；没有遗漏，也不暗加第五种复活、临时给钱或跳回合命令。一个动作可以跨多个服务，但implementation-contracts中的action_owner唯一；同步子操作只在调用者阶段执行。admin/读操作不收费，其命令权限仍独立核对。

## 全部玩家可见状态的覆盖方式

| 资源 | 唯一源 | 必须列出的实现行 | 验收快照 |
| --- | --- | --- | --- |
| 382个中英文本键 | ui-catalog + engineering-messages | 每键resolver、颜色token、变量格式、通道/事件 | 两语言最终渲染、无未解析token、无数字注色 |
| 库存与lore | ui-layouts + weapon/perk定义 | WAITING/COUNTDOWN/ALIVE/DOWNED/DEAD；0..35、4护甲、cursor | 同一状态40槽、名称/lore、手持与切枪 |
| 四类菜单 | ui-layouts + operations | 所有rawSlot与按钮disabled理由、price/revision/nonce | 双语、满弹/满级/无钱/无电/无槽与旧菜单 |
| 31静态锚点与动态浮空字 | holograms + spatial | 每行坐标/间距/颜色/viewer条件/图标click映射 | 每锚点混合语言viewer截图、跨区域可见性 |
| 怪物24模型 | mob-visuals + mob-head-textures | 原生种类/baby/size/头/上/下/靴/手持/纹理/附件 | 全变体默认材质，装备各面，出生/死亡/分裂 |
| 玩家尸体 | corpse-model + PlayerSnapshot外观 | DOWNED/DEAD、48格、chunk发送、皮肤/持物/护甲/床/Tab | 两viewer不同chunk、救起/跨回合/退出清理 |
| 声音与粒子 | effects + particle-presets + color-contract | 52事件、24preset、实际路径、预算/静音 | RecordingPort数量与真实客户端颜色/听感 |

颜色文件规定的§控制码和粒子种类直接采用；UI逻辑不得重新猜“相近颜色”。原生默认纹理中的视觉颜色不转成任意RGB。旧研究证据与本次工程选择保持独立，新的画面验收只证明插件符合采用设计，不回写original_verified。

## 完整服务图的安装条件

启动分四个可观察模式：DISABLED、RECOVERY_ONLY、SETUP_ONLY、READY。BootstrapState必须包含RECOVERY_ONLY，使诊断/配置状态与实际恢复行为一致。ProtocolLib只对完整Gameplay强制精确4.8.0；软依赖允许原状恢复先注册。

安装READY前依次完成：owner线程与资产保护 → durable原状存储和恢复审计 → 固定平台绑定探针 → profile/schema/text/hash → ProtocolLib packet探针 → 模板及81必需chunk验证 → 安全大厅 → 所有必需服务端口 → 命令/权限/事件监听 → 主循环 → 原子公开房间入口。任何未实现必需Port、测试no-op Port、伪geometry、缺失packet fixture均不得发布READY。

安装过程中只登记资源，不先让玩家join；失败逆序释放本次资源，原状恢复继续工作。完整服务图不得从全局静态获取另一场钱包或world。两个arena使用相同坐标也必须通过WorldRef区分。正式测试构建/发行构建的入口列表一致；调试入口若存在只能单独测试包且整场unranked。

## 拒绝与故障责任

| 类型 | 玩家表现 | 权威变化 | 服务处理 |
| --- | --- | --- | --- |
| 普通守卫拒绝 | 首个reason对应文本，20tick对象/原因限流 | 零扣费，无对象/任务/PRNG变化 | 可重试，不暂停场次 |
| 菜单过期/旧连接 | STALE_VIEW/STALE_SESSION | 不取旧成功回执继续动作 | 重建当前viewer，旧任务失效 |
| 纯呈现失败 | 当帧可能缺显示，后帧重建 | 已提交状态保持 | 保留desired与actual差异；关键销毁不被装饰预算丢弃 |
| 可恢复平台/IO错误 | 对应技术暂停提示 | 冻结simulation；安全leave继续 | 有界重试、generation守卫、记录cause |
| 不可恢复原生回滚/安全点/配额身份错误 | ABORTED，无正式胜败排行 | 唯一终局；无自由击杀/退款 | 清所有资源，保留orphan/待恢复责任 |
| 原状返还未完成 | 资产保持锁，未返还不让join | 原durable记录不被覆盖 | 20serviceTick重试；关闭有界等待后断开受保护玩家 |
| 结果/统计延迟 | 已冻结终局不改变 | immutable result保持 | 用同一resultId重试，不重复累计 |

玩家消息只使用规范键，不显示绝对路径、凭据、原生堆栈。管理员诊断可包含sourcePointer、hash、match和tick；日志不扫描用户.minecraft。所有异步完成回执在主线程重验generation，禁止IO线程改Inventory、World、Player、NMS。

## 接口完整性的机器检查

责任合同不是类存在性检测。校验器检查：模块ID唯一；依赖闭合且无环；模块责任字段非空；规范章节存在；56动作各一个owner；所有owner存在；用户固定规则仍由原validator检查。新增敌伤验收同时检查场景ID、预期与证据等级，已执行证据不能被生成器重置。

实现状态继续放implementation-progress与测试报告，不在责任合同自动写completed。target服务可以与现有Java名称不同，必须在报告列设计owner→实际类的映射；不得以名称恰好相同掩盖方法为空。源码数量、Jar存在、测例数量均不是完成率分母。

## 发行证据与完成判定

EvidenceRecord固定包含caseId、specRevision、buildSHA256、profileRevision、dependencyHashes、level(documentation/domain/adapter/client/performance/recovery)、environment、seed、inputs、expected、actual、artifacts、startedAt、endedAt、status、limitations。passed要求actual和可读artifact；blocked写具体未满足条件。测试口输出不能标为真实平台。

完整发行需要同时满足：规范覆盖闭合；纯Java和native数据codec检查；实际固定Spigot平台/ProtocolLib绑定与packet往返；原生1.8.9中英全UI/效果/尸体验收；三难度全部配额及完整游戏流程；至少一次四人完整通关；两场隔离；自有资源回收；崩溃恢复与完整原资产核验；源码/构建/许可/配置/安装/回退可交付。选取的必要检查应具有对应运行证据，场景目录用于选择检查而非要求机械重复全部用例。

实际运行使用已获准的隔离服务端、模拟玩家及仅连接本地测试服的隔离1.8.9客户端与临时截图/输入辅助。个人Minecraft目录、存档、模组和账号保持原有访问边界。文档、领域、平台与客户端证据分别记录。

## 修订与追溯

仅修改本章无法覆盖高优先级用户固定规则。工程新选择先登记design-decisions，改受影响合同/章节/场景，刷新对应profile-manifest资源hash后重新构建；27份研究采用输入保持指纹，未经实际材料变更不刷新53源基线。已通过场景发生语义变更时保留旧revision证据，新建场景版本，不抹掉历史失败。

分章文档是可编辑源，完整开发文档由脚本合并；完整字段/操作/门窗/协议/责任附录也由各自JSON生成。手工编辑生成附录后未改唯一源视为漂移，校验必须拒绝。重新生成按README的固定命令顺序执行，所有校验报告记录minecraft_executed=false直到真实环境运行证据存在。

# 命令与运维

## 指令和权限

命令根为 `/zombies`，别名 `/z`。控制台只可调用查询/管理，涉及自身玩家位置或语言的指令要求玩家执行。返回消息全部使用 catalog 或新增工程文案键；参数错误只显示对应子命令用法。

| 命令 | 权限默认 | 守卫和行为 |
| --- | --- | --- |
| join | zombies.play，所有玩家 | 自动匹配人最多且尚未满员的就绪WAITING房间；无候选时提示准备中/满员；普通玩家不指定房间 |
| leave | zombies.play | 候场离开；活动中按退出即 DEAD；退出并恢复原状态 |
| start | zombies.start，所有玩家 | 还必须是房主、WAITING、至少1人、地图加载完整 |
| difficulty normal/hard/rip | zombies.play | 房主 WAITING；不带参数开难度菜单 |
| language zh_cn/en_us | zombies.play | 保存偏好，下tick刷新所有当前界面 |
| stats [player] | zombies.stats，所有玩家 | 读取已完成正式场次统计；无数据明确显示0 |
| top rounds/winspeed [difficulty] | zombies.stats | 最多10条，winspeed按难度分别展示 |
| admin status [arena] | zombies.admin，OP | 状态、人数、tick、pending、实体/效果预算、配置revision |
| admin validate | zombies.admin | 只读检查配置和模板；不自动修图 |
| admin setlobby | zombies.admin，玩家 | 当前安全位置写运维配置，验证成功才替换 |
| admin reload | zombies.admin | 先完整验证；仅诊断开关变化可局内更新，其他变化要求无活动/倒数/准备中场次，成功原子换引用 |
| admin round <1-30> | zombies.admin，局内OP玩家 | 正在游戏时清场进入目标回合之前的200tick间歇；保留金币/装备/已开区域；不伪造被跳过成绩 |
| admin gold <player> <amount> | zombies.admin，OP | 正金额，在线本局成员，溢出拒绝；给予本局金币并标记unranked |
| admin stop | zombies.admin，局内OP玩家 | 技术中止、无胜败排行、完整还原 |
| admin diagnose <arena> | zombies.admin | 导出无凭证的当前状态和近期错误到本地文件 |
| admin join <player> [arena] | zombies.admin | NPC/控制台为在线玩家触发普通join，保留目标玩家权限及恢复/容量守卫 |
| admin leave <player> | zombies.admin | NPC/控制台为在线玩家触发普通leave，完成原状返还 |
| admin start <player> | zombies.admin | 为在线房主触发普通start，不越过房主/就绪守卫 |
| admin difficulty <player> normal/hard/rip | zombies.admin | 为在线房主触发普通difficulty，只在候场生效 |

stats省略player时查询自己，控制台必须指定UUID或已知玩家名；top省略difficulty时使用当前房间难度，不在房间则normal。玩家身份解析只查本服已知记录，不临时请求外部账号服务。

普通命令不能给予金币、杀怪跳波、刷新倒地或复活。正式包注册admin round与admin gold，默认仅OP；使用后整场unranked。标签补全按权限，隐藏不存在/无权管理场次；不在玩家聊天泄露服务器路径和堆栈。

内部书本动作使用独立 `zombies internal book <action> <nonce>`，玩家不能凭抄来的文字改变别人的显示；nonce属于当前玩家当前书UI、20秒过期，action仅hide/controls/back。它不出现在公开帮助，不接受任意命令或URL参数。

## 房间和大厅

首版默认一个房间 `dead_end_1`，模板ID为dead_end_v1；安装者可配置多个相同模板房间，每个新比赛唯一世界。join无参数优先补满已有玩家的就绪WAITING，同人数按房间ID排序；没有则说明满员/准备中，不把人塞进正在打的场次。

大厅是服务器已有安全位置，通过setlobby配置，不从用户MC存档猜测。玩家入场保存原位置/世界和所有需还原状态；正常退出优先原位置，原世界不可用则配置大厅。加入准备失败不扣外部资产，不留游戏工具。

新房间创建和首次模板复制异步，主线程只完成世界注册/分预算加载。服务器达到maxConcurrentArenas时拒绝新开场，不生成备用半世界。未开始的空候场房间保持可加入；管理员停用或插件关闭才回收。无跨服队列、外部账号登录或party服务依赖。

## 安装交付

交付包括 Zombies Jar、默认配置、固定模板/编译profile、ProtocolLib版本和官方下载说明、依赖许可、变更记录、材料指纹与验收报告。ProtocolLib不shade进Zombies，不向服务器发起自动更新。Gson私有重定位为项目内部命名空间，避免服务器附带旧版本覆盖。

部署步骤：准备独立Spigot1.8.8测试/正式环境 → 安装固定ProtocolLib → 放Zombies和资源 → 首次只做启动校验 → 配置大厅 → admin validate → 依照验收清单接入客户端。环境中已有其他插件时列出影响库存、伤害、世界、显示名的插件并做冲突测试，不能把问题归因于“默认应该兼容”。

2026-10-11用户部署要求覆盖早期自动打包地图方案：Jar不携带世界，服主手动将配套地图的level.dat与region目录放入`plugins/Zombies/templates/dead_end/`。启动异步只读校验地图；缺图时不创建游戏世界，管理/恢复仍可用，设置大厅后状态为MAP_REQUIRED。放图后执行admin validate或空闲reload，通过后才准备独立比赛副本。NPC使用玩家身份的join，或控制台admin join并代入点击玩家名；本插件不依赖NPC专有API。只清理有自身归属凭据的副本，保留服主模板、其他世界、其他插件及玩家原状。

卸载顺序：停用NPC入口 → admin stop中止现有比赛并等待玩家原状返还 → 正常停服 → 移出Zombies Jar。关闭过程仍推进已提交记录和自有资源清理。未完成恢复时保留插件数据目录，装回插件后继续恢复；不能将移除Jar视为恢复事务已经完成。模板由服主手动保管，不随插件卸载自动删除。

正常退出时，显示销毁、可见性和HUD的异步发送回执尚未完成属于待处理状态：保留原状资产锁并重试，不提示恢复失败。只有实际恢复/发送故障仍按既有规则记录和提示；待处理不允许提前写入RESTORE_APPLIED或解除保护。

使用BuildTools是构建服务器适配依赖，使用Minecraft服务端/客户端是实际运行；当前阶段正在实现代码。前置插件可以按用户授权选用，但仍不借此启动用户本机已有MC。

## 运行选项与更新

热更新只允许日志等级/诊断开关，不影响数值；语言切换按玩家立刻生效。地图、武器、波次、字体文案和价格修改均等房间完全空闲后全量校验再加载。reload失败保持旧快照，向管理员报告字段路径，不清空所有定义。

当前配置Schema只开放`diagnosticsEnabled`作为局内重载开关；日志等级沿用服务器Java Logger设置，不引入额外配置键。profileRevision及其余完整配置相等才走局内更新；包括大厅、房间列表、默认语言及日志保留天数的其他修改仍走空闲重载。

怪物诊断包含MobAiService当前只读View，以及原生导航状态、当前节点、实际终点、节点索引/数量、移动控制目标、onGround与FOLLOW_RANGE。仅在diagnose时采集，用于区分楼层间的部分路径、节点推进停滞和移动控制问题。

不支持Bukkit通用 `/reload` 作为正常运维路径；检测到插件disable必须执行正常清理和持久化恢复。服务端版本不是v1_8_R3时自禁用；ProtocolLib或玩法资料不可用时保留RECOVERY_ONLY原状恢复，完整游戏入口拒绝，不能把它称为缺尸体/缺颜色的可玩降级版。

日志显示 matchId、profileRevision、arena、tick、eventId、reasonCode、耗时和队列深度；玩家名可显示但以UUID关联。每天轮转，默认30天，crash/restore待处理记录不按日志保留期删除。管理员诊断包不带皮肤签名之外的账号凭据，也不读取用户.minecraft。

运维记录写入插件数据目录的`logs/operations-YYYY-MM-DD.jsonl`，日期以UTC为准，复用设置IO线程；启动、房间安装、配置重载、关闭及限频故障有结构化记录。`diagnosticsEnabled=true`时每200服务tick采样一次Runtime耗时和实际记录/设置队列深度；采样不是p95/p99性能验收。日志最多16条待写，积压不阻止玩法或正式记录提交，故障仍输出控制台。仅清理名称和日期有效的自有普通日志文件，保留未知文件及符号链接；当前日期计入`logRetentionDays`，正式结果、比赛journal及原状恢复由各自规则管理。

## 逐项实施细则

本章完整字段、事件边界及失败处理继续见[详细实施规格](details/09-build-config.md)；并结合[字段字典](appendices/runtime-models.md)、[操作分支](appendices/operation-branches.md)和[边界验收](appendices/detail-acceptance.md)。主文与细则属于同一版本规格。

停用也覆盖复制/加载和已经创建玩法对象但尚未登记的房间：停止新分配，对所有未登记房间标记回收，有loop则中止，没有loop则回收自有世界。持续推进返回、记录与资源释放；不能因为目录内尚无房间就漏掉准备中的对象。

2026-10-14：round和stop仅由局内玩家执行，自动选用执行者当前房间；控制台、局外玩家和旧的房间参数形式均不执行操作。status和diagnose仍可指定房间，gold仍指定在线局内玩家。

`/zombies admin pause`：仅局内管理员使用，切换当前房间暂停，冻结战斗及游戏时间；购买、强化、抽奖、领奖继续。不可由控制台指定其他房间。

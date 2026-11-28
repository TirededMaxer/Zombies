# 配置样例与工程交付细节

## 默认运行配置

[config.example.json](../contracts/config.example.json)和[config.schema.json](../contracts/config.schema.json)给出完整字段与限制。部署使用YAML解析后转同一schema校验；JSON样例便于自动验证。与旧七字段概要相比新增schemaVersion和arenas显式列表，不靠房间编号猜地图。

lobbyLocation=null表示首次尚未配置，插件进入SETUP_ONLY，保留admin setlobby/validate/status和必要restore监听，不注册可加入房间。服务版本不匹配则DISABLED并日志，玩法依赖/资料失败则RECOVERY_ONLY保留原状恢复；不能因大厅为空整个插件关闭导致setlobby无法执行。配置好大厅并validate成功进入READY。

arena.id唯一、小写字母数字下划线，profileId=dead_end_v1，enabled=true；maxConcurrentArenas默认1、最小1、最大16为配置保护上限，不代表已经压测支持16场。只允许enabled房间数量内开场，副本资源按需创建。languageDefault仅zh_cn/en_us；模板路径相对插件目录且不能穿越。

## 构建依赖和目录

保持现有Maven groupId/artifactId/mainClass；业务源码按主章包划分。提供spigot-api1.8.8-R0.1-SNAPSHOT与spigot同版原生依赖，均provided；ProtocolLib4.8.0 provided；Gson2.10.1打包并relocate到io.github.tirededmaxer.zombies.internal.gson。测试框架用JUnit4.13.2（只在test scope）；源/target8，不引入records、var、List.of或现代Bukkit。

构建阶段顺序validate资料hash → 编译选定profile → Java compile → 领域测试 → 资源schema与引用测试 → package → 解包检查。plugin.yml只过滤version字段，其他JSON、NBT、地图压缩包不做Maven文本过滤。Jar中不包含研究视频、完整外部仓库、日志、用户原状快照或测试作弊命令。

ProtocolLib已取得官方4.8.0发布Jar，4977063字节、SHA256为95d73b881b5184bbc9629b8b1a6828f0996b754bcaa37197f2d478031cce1683；plugin.yml和嵌入Maven坐标均为4.8.0，使用com.comphenix.protocol:ProtocolLib:4.8.0 provided，不打包进Zombies。安装工具先验证原件大小、SHA和版本，再调用Maven离线install-file；未取得依赖时按官方固定链接下载，不自动启动或安装到MC。固定依赖记录及来源见build/dependency-lock.json；接口字节码52只证明可被Java8编译读取，实际协议/1.8服务端绑定仍待运行探针。

预期plugin.yml关键字段为name Zombies、main io.github.tirededmaxer.zombies.ZombiesPlugin、version来自Maven、softdepend ProtocolLib（完整玩法仍强制4.8.0）、commands.zombies.aliases=[z]；1.8不添加现代api-version。permissions按运维章具体节点，zombies.admin默认op，普通play/start/stats默认true；start还必须服务内房主校验。

## 编译配置产物

ProfileSnapshot含profileId、schemaVersion、sourceFingerprint、designRevision和类型定义集合。源材料中的说明性字符串由显式编译规则转为算法枚举，不能Java运行时正则解析自然语言。比如invulnerability文本编译为playerDamageCooldownTicks=10与reviveInvulnerabilityTicks=60；windows board snapshots编译为BlockState arrays；color tokens编译为样式fragment。

[资料来源清单](../contracts/source-manifest.json)记录采用文件及其指纹；具体参数直接读取采用JSON，不再把全部叶字段复制到另一份索引。游戏字段由DefinitionCompiler白名单绑定，source、origin、confidence归证据侧。规范输入列表固定，随版本变更不得静默忽略新增游戏字段。

发布目录含Jar、profile+template、示例config、SHA256SUMS、DEPENDENCIES、CHANGELOG和acceptance-summary。外部Jar从官方固定版本取得并记录SHA；只有实际取得的构建产物可填写checksum，未取得字段不能填样例hash冒充实物。当前本地构建状态见[实现进展](../implementation-progress.md)，最终发行门槛仍按完整验收。

## 错误和日志

错误类StartupError、DefinitionError、CommandRejected、TransactionFault、AdapterFault、StorageFault、CleanupFault。用户看到稳定reasonCode对应消息，管理员日志包含精确jsonPointer/文件/类/异常cause。日志不得捕获login认证token或用户整个Minecraft目录。

事件日志severity：正常状态转换INFO；冷却/没钱拒绝DEBUG聚合；配置错误/资源超时ERROR；性能预算超标WARN限频60秒。diagnose输出当前profile、时钟、registry counts、pending tokens、最近100条业务事件、错误摘要，玩家原状ItemNBT不默认混进诊断包。

## 部署回退

升级前停止接入并等待活跃场次结束/管理员明确技术中止，再备份config、state和当前Jar/profile/template。替换后只校验新profile与版本，外层RestoreRecord按schema1读取、PlayerSnapshot按schema2及明确旧版策略处理；不可因版本升级删除pending还原。回退需要旧Jar可理解state schema，未知高版本只隔离而不覆盖。

本次范围是完整规格与可检验合同；Java实现进度独立记录，不能因文档覆盖而宣称全功能完成。依赖安装授权不等于获准启动用户既有MC；无MC领域和文件验证可继续，真实协议和游戏验收须在获准环境完成。

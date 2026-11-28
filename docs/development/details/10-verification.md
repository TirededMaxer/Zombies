# 精确验收与交付覆盖

主矩阵的每条场景都是待执行要求；本轮新增的[边界向量](../contracts/boundary-vectors.json)提供确定输入和预期值，[详细验收补充](../contracts/detail-cases.json)覆盖此前遗漏的并发和故障窗口。数学向量可以离线检查，但不能代替真实DamageService或客户端通过。

## 测试装置

领域测试提供ManualClock、DeterministicRng、InMemoryWorldCollision、RecordingPresentation、FailingJournal、FakeRoster等测试双；只替换IO/平台端口，不mock被测业务方法。输入用真实CommandEnvelope，输出核对完整ReadView和事件数量。seed固定且记录算法revision。

每例构造独立ArenaSession与对象，禁止跨测试复用静态钱包或PRNG。测试结束assert registry为空/没有未来任务；并发测试实际按各种主线程序列重放，不启动多个线程同时写业务状态违背设计。

## 精确边界

救援平方距离4含边界，4+epsilon拒绝；x=1.5,y=1.5平方4.5拒绝，不能按各轴<=2；上下±2可，墙后可。首尝试T有效，普通T+29完成、FastT+5；T+28取消普通不成功；倒地T无立即扣计时，T+500无owner才DEAD。

箱奖awardTick=80、deadline=280，79不可领取，80可、279可、280不可；同280即使输入阶段先于expire阶段也拒绝。清场时已有roll则禁止新单但允许旧单，并等claim/expire加20tick迁移，不能定时200硬删。

所有边界需测试外部回调重复、generation过期、双方同tick操作、玩家换世界和错误注入。不只检查聊天输出：必须核对生命、金币、owned/effectivePerks、弹药、窗口板、队列、统计和listener recipients。

## 文件恢复故障注入

在snapshot写前、fsync前、rename后、改变库存前、RESTORE_APPLIED后、playerdata save后、RESTORED durable前后逐点模拟crash。每个重启序列最多还原一次逻辑结果，不丢原库存、不把arena工具写成原状；恢复成功后允许玩家正常获得新物品，再重启不会用旧快照覆盖。

result与aggregate测试包含：result已写aggregate未写、aggregate临时文件半写、重复同result、hash错误中间日志行、最后截断行、未知schema。只允许可证的durable记录参与正式榜。

## 协议和UI矩阵

目标服务/客户端组合仅Spigot1.8.8、ProtocolLib4.8.0、原生1.8.9。测试GUI scale至少Normal/Large，语言zh_cn/en_us，默认资源包；不同客户端设置记录，不要求支持任意修改包的颜色。350基线+新增文本均渲染，长玩家名/rank同时出现、金币四位以上、120分钟时长。

尸体、Guardian装饰、图标、Wither条每类分别测试首次可见、进出范围、chunk加载、死亡/复活、重连、换世界、20次重复、两人同时观察。listener packet记录只包含对应场次UUID，任何错误跨场为失败。真实床块前后NBT一致；无错误Tab删除真人条目。

## 全局不变量检查

金币守恒=初始+有效命中+修窗+合法退款-已提交支出；每种弹药当前值不超过容量；任何DEAD无effectivePerks；技能最多3；每个箱receipt最多一个领取或过期最终态；primary tokens不丢不重复；主怪128子怪96总224；伤害来自唯一管线；无EGG模块/入口；所有effects静音过滤优先。

模型schema检查只证明结构字段存在，JSON pointer索引只证明源字段可追踪，读文档包含某个数字只证明文本覆盖。正式验收要测Java实现真正结果，不许把文档validator的检查次数搬成插件通过数量。

## 完成定义

所有细化合同和主文档不矛盾、源参数保持指纹、所有新增字段有类型/默认/owner、每操作有失败和幂等、所有状态有退出/清理、所有输入都有生命周期限制。然后实施阶段逐条执行planned验收，只有附actual/evidence后才能改为passed。

保留不可由文档保证的运行项目：旧版包序列、真实寻路/碰撞、光照和中文字宽、音效听感、粒子密度、负载时延、其他插件冲突。它们有明确方法和预期，不再作为未决定的设计让实施者随意选择。

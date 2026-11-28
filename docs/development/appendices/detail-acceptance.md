# 详细边界与故障验收

全部状态为planned；不能把规格的算术检验标为Java或客户端验证通过。

| ID | 前置 | 操作 | 必须结果 | 责任章节 |
| --- | --- | --- | --- | --- |
| DET-001 | 比赛terminal后simulationTick冻结 | 推进400serviceTick | 正常触发返还 | [详情](../details/01-kernel.md) |
| DET-002 | 箱子领取剩20且暂停200服务tick | 恢复比赛 | 领取仍剩20模拟tick | [详情](../details/01-kernel.md) |
| DET-003 | T首次倒地500 | 到T和T+1 | 分别500和499 | [详情](../details/01-kernel.md) |
| DET-004 | T首次有效普通/Fast救援 | 连续至T+29/T+5 | 恰好完成 | [详情](../details/01-kernel.md) |
| DET-005 | T火40毒60 | 到各endTick | 最后周期先伤再移除 | [详情](../details/01-kernel.md) |
| DET-006 | 输入队列已100 | 玩家断线 | 安全断线仍立即处理 | [详情](../details/01-kernel.md) |
| DET-007 | 旧Wrath菜单价3000现在4000 | 点旧项 | STALE_VIEW无扣费，刷新后再次点击 | [详情](../details/03-operation-branches.md) |
| DET-008 | 救援中成功开火和失败购买两分支 | 提交输入 | 前者取消后者不取消 | [详情](../details/03-operation-branches.md) |
| DET-009 | 两侧区已开而连接门关闭 | 右键 | 免费开门不加付费开门统计 | [详情](../details/03-operation-branches.md) |
| DET-010 | 子容量95两个父分裂 | 同tick预留 | 最多一个新增预留，没有超96 | [详情](../details/02-models-interfaces.md) |
| DET-011 | 一枪同时出现事件与packet | 单次右键 | 只一发一个ShotId | [详情](../details/06-platform-packets.md) |
| DET-012 | 临时断线同场回归 | 受保护重绑定 | 原restoreId不被DEAD工具覆盖 | [详情](../details/08-storage-recovery.md) |
| DET-013 | 原状已应用未存playerdata | 此处crash重连 | 重新覆盖和保存，未误标RESTORED | [详情](../details/08-storage-recovery.md) |
| DET-014 | 恢复已完成后获得新物品 | 重启 | 旧快照不覆盖新资产 | [详情](../details/08-storage-recovery.md) |
| DET-015 | lobby=null首次启动 | 管理员setlobby | 可配置；普通join在此前拒绝 | [详情](../details/09-build-config.md) |
| DET-016 | schemaVersion2数据 | 旧schema1读 | 隔离拒绝，不覆盖 | [详情](../details/09-build-config.md) |
| DET-017 | 停服IO阻塞 | 2秒到 | 保留durable还原记录，不无限阻塞 | [详情](../details/08-storage-recovery.md) |
| DET-018 | DEAD Adventure+flight | 点击指南针 | 工具可用但任何攻击无效 | [详情](../details/06-platform-packets.md) |
| DET-019 | window01内侧低楼面 | 在insideLanding潜行 | 修复可达；附近敌人AABB阻止 | [详情](../details/05-spatial-algorithms.md) |
| DET-020 | 原脚点实心块 | 安全搜索 | 确定性3格内，不进未开区域 | [详情](../details/05-spatial-algorithms.md) |
| DET-021 | x=-.2射线/区域 | 转换方块 | floor为-1 | [详情](../details/05-spatial-algorithms.md) |
| DET-022 | Elder默认radius.05与beam.12 | 查询 | 有效.12而非.17 | [详情](../details/04-combat-algorithms.md) |
| DET-023 | 同tickpowerup/round/win | render | 仅win标题，其他聊天按合同 | [详情](../details/07-ui-renderer.md) |
| DET-024 | 旧菜单close延迟至新菜单后 | 事件回调 | 旧nonce不关新菜单 | [详情](../details/07-ui-renderer.md) |
| DET-025 | 免费门已解锁状态 | 渲染 | 绿色免费提示，不显示收费 | [详情](../details/07-ui-renderer.md) |
| DET-026 | 两个buff结束tick相同 | bossbar选择 | 按ID稳定选择，退出无fake残留 | [详情](../details/07-ui-renderer.md) |
| DET-027 | 两尸体共享虚拟床块 | 释放一个再另一个 | 引用计数最后才还原live block | [详情](../details/06-platform-packets.md) |
| DET-028 | 相同战斗seed不同观众粒子 | 运行抽奖 | 奖品相同，无视觉消耗业务流 | [详情](../details/02-models-interfaces.md) |
| DET-029 | 间歇中装填修窗 | 下一回合 | 按时计进度但正式枪攻击拒绝 | [详情](../details/01-kernel.md) |
| DET-030 | result已durable且aggregate重放两遍 | 重启汇总 | 个人统计只加一次 | [详情](../details/08-storage-recovery.md) |
| DET-031 | 错误配置bool当integer/多余key | 解析 | 严格拒绝 | [详情](../details/09-build-config.md) |
| DET-032 | Zombie R10 Hard对无甲 | 近战 | 4.071HP只计算一次 | [详情](../details/04-combat-algorithms.md) |
| DET-033 | 倒数、倒地、救援启动和完成均有各自事件 | 依次执行上述转换 | 取消倒数不提示重启；倒地广播含攻击者；开始才显示正在救援；成功广播正确的救援者与目标 | [详情](../details/07-ui-renderer.md) |
| DET-034 | 窗缺两块板 | 逐块修复 | 第一块只有对应金币反馈；最后一块才提示整窗完成；金币不重复发放 | [详情](../details/07-ui-renderer.md) |
| DET-035 | 中英文模板与不可信玩家展示名、缺失placeholder上下文 | 渲染全部文本及失败样例 | 声明token全部有resolver；两语言同token；缺值不输出原token；玩家输入不能注入颜色；选枪槽错误不提示已拥有此枪 | [详情](../details/07-ui-renderer.md) |

## 数学边界向量

| ID | 算法 | 输入 | 预期 |
| --- | --- | --- | --- |
| V-001 | rescue_sphere | {"delta": [2, 0, 0]} | True |
| V-002 | rescue_sphere | {"delta": [0, 2, 0]} | True |
| V-003 | rescue_sphere | {"delta": [0, -2, 0]} | True |
| V-004 | rescue_sphere | {"delta": [2.001, 0, 0]} | False |
| V-005 | rescue_sphere | {"delta": [1.5, 1.5, 0]} | False |
| V-006 | rescue_sphere | {"delta": [1, 1, 1]} | True |
| V-007 | hit_gold | {"base": 7, "headshot": false, "double_gold": false} | 7 |
| V-008 | hit_gold | {"base": 7, "headshot": true, "double_gold": false} | 10 |
| V-009 | hit_gold | {"base": 7, "headshot": true, "double_gold": true} | 21 |
| V-010 | hit_gold | {"base": 30, "headshot": true, "double_gold": true} | 90 |
| V-011 | hit_gold | {"base": 8, "headshot": false, "double_gold": true} | 16 |
| V-012 | chest_claim_time | {"now": 79, "award": 80, "deadline": 280} | False |
| V-013 | chest_claim_time | {"now": 80, "award": 80, "deadline": 280} | True |
| V-014 | chest_claim_time | {"now": 279, "award": 80, "deadline": 280} | True |
| V-015 | chest_claim_time | {"now": 280, "award": 80, "deadline": 280} | False |
| V-016 | immunity | {"now": 100, "revive": 100, "duration": 60} | True |
| V-017 | immunity | {"now": 159, "revive": 100, "duration": 60} | True |
| V-018 | immunity | {"now": 160, "revive": 100, "duration": 60} | False |
| V-019 | quick_fire | {"base_ticks": 10} | 8 |
| V-020 | quick_fire | {"base_ticks": 4} | 3 |
| V-021 | quick_fire | {"base_ticks": 2} | 2 |
| V-022 | quick_fire | {"base_ticks": 28} | 21 |
| V-023 | quick_fire | {"base_ticks": 1} | 1 |
| V-024 | reload | {"clip": 2, "reserve": 20, "capacity": 10} | [10, 12] |
| V-025 | reload | {"clip": 2, "reserve": 3, "capacity": 10} | [5, 0] |
| V-026 | reload | {"clip": 10, "reserve": 3, "capacity": 10} | [10, 3] |
| V-027 | damage | {"raw": 6, "armor": 4, "headshot": false} | 5.04 |
| V-028 | damage | {"raw": 6, "armor": 4, "headshot": true} | 9 |
| V-029 | damage | {"raw": 8, "armor": 4, "headshot": false} | 6.72 |
| V-030 | damage | {"raw": 8, "armor": 4, "headshot": true} | 12 |
| V-031 | countdown_format | {"ticks": 500} | 25.0 |
| V-032 | countdown_format | {"ticks": 499} | 25.0 |
| V-033 | countdown_format | {"ticks": 498} | 24.9 |
| V-034 | countdown_format | {"ticks": 1} | 0.1 |

## TL-RESCUE

初始：`{"downTick": 100, "bleedRemaining": 500}`。

| tick | 事件 | 预期 |
| --- | --- | --- |
| 100 | downed | remaining500 |
| 101 | no owner | remaining499 |
| 110 | owner begins normal | progress1 and bleed491 |
| 139 | continuous valid owner | ALIVE fullHP immunityEnd199 |

## TL-CANCEL

初始：`{"attemptStart": 100, "requiredTicks": 30, "bleedRemaining": 40}`。

| tick | 事件 | 预期 |
| --- | --- | --- |
| 100 | accepted rescue | progress1 bleed40 |
| 128 | valid | progress29 bleed40 |
| 129 | positive damage to rescuer | progress0 bleed39 no revive |

## TL-BOX

初始：`{"rollStart": 100}`。

| tick | 事件 | 预期 |
| --- | --- | --- |
| 180 | award | CLAIMABLE deadline380 |
| 379 | owner claim | accepted if otherwise valid |
| 380 | alternative unclaimed expiry | EXPIRED and one private notification |

## TL-DOT

初始：`{"applyTick": 100, "duration": 40, "interval": 20}`。

| tick | 事件 | 预期 |
| --- | --- | --- |
| 120 | fire pulse | 1 rawHP |
| 140 | last fire pulse then expiry | 1 rawHP then status removed |

## TL-RESULT

初始：`{"terminalServiceTick": 1000, "simulationTick": 700}`。

| tick | 事件 | 预期 |
| --- | --- | --- |
| 1399 | service time | result still visible simulationTick700 |
| 1400 | service time | restore requested simulationTick700 |


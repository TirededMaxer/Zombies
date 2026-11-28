# 敌方伤害与导航精确验收

每例为独立预期，不由生成脚本运行或改写状态。planned不是通过；adapter证据必须包含真实原生端口，不能只使用测试Geometry。

| ID | 边界 | 前置 | 执行 | 必须结果 | 证据等级 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| E-ENEMY-01 | 免疫拒绝 | 玩家救援中、revive=T，敌攻T+59 | P6正伤害管线 | HP/救援/修窗/火/事件均不变；T+60可伤 | domain；adapter | planned |
| E-ENEMY-02 | 受击冷却 | T正伤害且玩家仍ALIVE | T+9/T+10再次攻 | 前者拒绝，后者接受；拒绝不重置回血 | domain；adapter | planned |
| E-ENEMY-03 | 护甲封顶 | raw6、armor10、HP2 | 敌方技能命中 | 理论3.6、applied2、DOWNED一次，无附火/击退 | domain；adapter | planned |
| E-ENEMY-04 | 近战首攻 | born=T、实际范围/LOS合法 | AI T至T+10 | T+9前无近战，T+10一次；拒绝无敌仍消耗攻击冷却 | domain；adapter | planned |
| E-ENEMY-05 | Blaze时间 | 技能T蓄力且目标全程合法 | 逐tick推进至T+112 | T+20/26/32三发，T+112可再技能 | domain；adapter | planned |
| E-ENEMY-06 | Inferno时间 | 技能T蓄力且目标全程合法 | 逐tick推进至T+140 | T+20/25/30/35/40五发，T+140可再技能 | domain；adapter | planned |
| E-ENEMY-07 | Skelefish时间 | T蓄力、合法目标 | 逐tick推进至T+50 | T+10一箭，T+50可再技能；重力位置后应用 | domain；adapter | planned |
| E-ENEMY-08 | 锁定失效 | 第一发后锁定玩家DOWNED且另一活人近旁 | 后续发射due | 取消未发、冷却从取消tick起，不把蓄力转给另人 | domain；adapter | planned |
| E-ENEMY-09 | LOS中断 | 蓄力期间门前有真实碰撞墙 | 到期AI帧 | 取消，不穿墙、不生成弹体；当前帧不新目标近战 | domain；adapter | planned |
| E-ENEMY-10 | 眩晕取消 | breaker/蓄力、已有一弹在飞 | 应用stun后P6 | 释放拆板owner/未发技能；已发弹继续，真实实体停止 | domain；adapter | planned |
| E-ENEMY-11 | 散布隔离 | 相同seed/输入，观众与粒子预算不同 | 发相同3敌弹 | enemy_spread相同；玩家combat_spread与箱子流不变 | domain | planned |
| E-ENEMY-12 | 球扫掠 | 高速敌弹跨过窄玩家盒/半砖边 | 一飞行帧 | 最早精确球接触；圆角外不误命中，不穿透玩家 | domain；adapter | planned |
| E-ENEMY-13 | 墙同距 | 墙与玩家同一首次接触距离 | 敌弹扫掠 | 墙优先，玩家不吃墙后直击 | domain；adapter | planned |
| E-ENEMY-14 | 玩家同距 | 两ALIVE AABB接触距离相同 | 敌弹扫掠 | UUID字符串稳定次序；单直击，不依赖map迭代 | domain；adapter | planned |
| E-ENEMY-15 | 射手亡 | 发弹后源COMBAT移除 | 后续飞行命中 | 弹仍用冻结rawHP/source；不要求源Entry仍在 | domain；adapter | planned |
| E-ENEMY-16 | 弹截止 | born=T且T+99仍飞 | T+100飞行阶段 | 静默移除，无飞行/末次爆炸，P9计数减少 | domain；adapter | planned |
| E-ENEMY-17 | 火球直击去重 | Inferno直击者脚在半径内，邻人也在 | 弹命中 | 直击者一次；邻人一次全额范围rawHP，各护甲一次 | domain；adapter | planned |
| E-ENEMY-18 | 脚在圈外直击 | 玩家AABB先触球但脚不在爆炸圈 | Inferno命中 | 直击仍有效；不额外范围伤害 | domain；adapter | planned |
| E-ENEMY-19 | 墙爆遮挡 | 火球撞墙，玩家分站前后 | 爆点回退0.0001后LOS | 前方合格者受伤、墙后拒绝；不破坏方块 | domain；adapter | planned |
| E-ENEMY-20 | 自爆归属 | Lil蓄力且目标无敌 | T+20爆炸 | SELF_EXPLOSION移除；无玩家击杀金币/分裂，不能卡主配额 | domain；adapter | planned |
| E-ENEMY-21 | Boss爆炸 | Bombie位于实际地板，圈内目标 | 蓄力完成 | 眼点LOS可伤不被脚下地板全挡；Bombie仍存活 | domain；adapter | planned |
| E-ENEMY-22 | 火尾脉冲 | T正点燃40且无后续冷却冲突 | T+20/T+40 | 各尝试1HP、无护甲/击退；T+40后清火 | domain；adapter | planned |
| E-ENEMY-23 | 火刷新 | T火、T+10有效续火40 | 逐tick至T+50 | next仍T+20；end延至T+50；不无限延后首脉冲 | domain；adapter | planned |
| E-ENEMY-24 | 火复活隔离 | 旧火尚在，DOWNED后机器救起 | 同tick随后敌伤维护 | 旧generation/epoch火清；60tick无敌不带旧火重伤 | domain | planned |
| E-ENEMY-25 | 间歇火 | 已清敌弹后进入INTERMISSION但玩家已有火 | 火due帧 | 已有火照常1HP；无新AI/敌弹，正伤害仍取消救援 | domain；adapter | planned |
| E-ENEMY-26 | 绝对减速 | base movement、两个不同slow与到期 | P4到期/P6投影 | 取最强slow且只乘一次；结束恢复冻结base | domain；adapter | planned |
| E-ENEMY-27 | 翻窗落点 | 全板缺、怪在spawn .5内，末落点受阻 | 12步弧线及后续重试 | 真实位置逐步；末帧VAULT_PENDING，20重试，未everExited | domain；adapter | planned |
| E-ENEMY-28 | 落点端口真实性 | landing返回合法盒但原生未移动 | 实际adapter探针 | 必须失败；不能用伪Geometry宣告INSIDE | domain；adapter | planned |
| E-ENEMY-29 | 卡住宽限 | 600tick无位移/正伤害 | 重算路径，20tick后仍卡住 | 一次恢复计数；同安全区域真实退让，HP/status/token不变 | domain；adapter | planned |
| E-ENEMY-30 | 卡住进展 | 宽限内移动.25或造成/收到正伤害 | 当帧AI监控 | 清recoveryDue、重设参考，不清历史恢复次数 | domain；adapter | planned |
| E-ENEMY-31 | 持续安全脱困 | 实体累计3次恢复后仍600tick卡住 | 第4次触发并经过20tick重寻路宽限 | 继续安全恢复，保留实体、HP与配额；击杀和金币只来自战斗 | domain；adapter | planned |
| E-ENEMY-32 | 暂停与终局 | 敌弹/火/蓄力/翻窗各有due，技术暂停 | 多serviceTick后resume/terminate | 暂停pin且due冻结；resume不补射；终局清所有业务飞弹/火 | domain；adapter | planned |


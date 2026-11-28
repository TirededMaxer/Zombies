# 穷途末路制作材料 · v6

本套是当前插件的**工作规格与素材输入**，尚未接入Java玩法。用户明确规则优先，其次采用已有来源；获准自行设计的值均与原服证据区分。只有Normal、Hard、RIP三档；彩蛋已从功能、模块和当前缺口清单移除，历史取证原件保留用于溯源。

## 从这里使用

|制作模块|直接输入|具体内容|
|---|---|---|
|当前范围|[采用范围](data/production-scope.json)、[260项对应](data/development-status.json)|版本策略、用户授权、字段到采用文件的映射|
|地图|[1.8.9世界ZIP](DeadEnd-1.8.9-converted.zip)、[转换报告](data/map-conversion-report.json)|256区块；游戏层Y≥16块ID/data保持；Y=8异常ID有替换明细|
|空间|[区域/门窗/落点](data/spatial-adopted.json)、[分层定位图](地图分层定位.svg)|8区域4147地面格、8门开关快照、30窗出生/翻越、5组实际双箱|
|地图装饰|[实体NBT](data/map-models-adopted.json)|148盔甲架、1幅画、115方块实体；机器归属为待视觉复核的近邻匹配|
|波次|[Normal](data/rounds-designed-normal.json)、[Hard](data/rounds-designed-hard.json)、[RIP](data/rounds-designed-rip.json)|90回合/266波，逐种数量、装备变体引用；保留来源波次tick和总量|
|刷怪与AI|[调度](data/wave-design.json)、[ZAP算法合同](data/ai-combat-adopted.json)|主怪上限128、子怪96、无有效窗/区块/异常恢复；需移植1.8导航|
|怪物|[属性](data/mob-attributes-adopted.json)、[战斗](data/mob-combat-adopted.json)、[模型](data/mob-visuals-adopted.json)、[3份头颅纹理](data/mob-head-textures.json)|17类、24装备变体；属性、实际伤害设计、表现分开，避免Strength/护甲重复叠加|
|武器|[采用参数](data/weapon-runtime-adopted.json)|13武器族30等级状态，伤害、备弹/弹匣、射击/装填tick、弹道与特殊效果|
|经济/技能/玩家|[经济](data/economy-adopted.json)、[技能和生存](data/perks-player-adopted.json)|命中金币、修窗、价格、交易顺序、七技能、护甲、回血与移动|
|箱子|[箱子配置](data/chest-migration.json)|8种等概率奖池；排除初始手枪、小刀、练习枪；200tick领取、私人过期提示、每回合迁移|
|倒地/死亡|[状态规则](data/revive-death.json)、[尸体模型合同](data/corpse-model.json)|2格球形救援、唯一救援者、取消归零、暂停倒地钟、技能清理、断线全死、平躺装备快照|
|界面|[350条双语文本](data/ui-catalog.json)、[菜单/库存](data/ui-layouts.json)、[31处浮空字](data/holograms-adopted.json)|4类菜单、分状态0–35格、30个采用武器物品、52份历史显示样本、名称/lore/坐标/状态|
|声音/粒子|[52事件](data/effects-adopted.json)、[24粒子预设](data/particle-presets.json)|13武器族强化前后同效果；指定静音、龙死亡结算声；音量/音高/听众/预算|
|补给/流程|[补给](data/powerups-adopted.json)、[对局](data/match-flow-adopted.json)、[修窗](data/windows-adopted.json)|三种DE补给、超时/故障/结算优先级、持久化、破窗与修窗竞争|
|真实剩余|[21项素材和验收检查](下一步仍缺的材料.md)|不把“有文件”和“允许设计”当作原服认证或代码已经实现|

## 全量颜色清单

[可搜索颜色总览](颜色总览.html) · [全部文字与特效颜色](全部文字与特效颜色.md) · [机器可读颜色合同](data/color-contract.json)。全部350条模板、24预设、52事件、290地图文字字段已盘点；观察证据、复刻来源采用和项目设计逐条区分。新增16份1.8.9粒子/字体源码参照和5份官方纹理。材料可用不等于所有原服颜色已确认。

## 录像与纹理核对

见[颜色与纹理定稿](颜色与纹理核对.md)：新增2023通关录像逐帧参照、39份Mojang官方1.8.9纹理、技能配色/强化后缀/附魔光效/占位图标/淘金者材质修正。地图按用户同年代一致的工作前提采用，不再等待逐块原服认证。

## 最新决定

- 奖池为Rocket Launcher、Flamethrower、Zombie Soaker、Elder Gun、Blow Dart、Gold Digger、The Puncher、Zombie Zapper，各1/8。Rifle/Shotgun/Sniper可直接购买；Pistol/Knife/PracticeGun按用户最新补充排除。
- 奖品显示后起算200tick，到期清除并私聊原拥有者。迁移等待已付款交易结束；每个非终局回合清场后选择另一已开启且有箱位的区域，无候选则不动。
- 地图旧第四箱位实际落在半砖装饰上，已纠正为办公室双箱；额外绑定发电站箱位。五组坐标确有箱子，不据此认证为某年原服箱位。
- 普通救援采用30tick、Fast Revive采用6tick、倒地500tick。这些是来源候选的工作选择；Fast Revive曾有0.3/0.5秒分歧，不冒充用户确认或原服实测。
- 球形救援半径2格，含垂直方向，允许隔墙/楼板；最先有效潜行者独占进度。松开、走远、受击、倒地、掉线即归零。救援中倒地钟暂停，取消后继续剩余时间。
- 救起满当前最大生命、60tick无敌，保留倒地前移速、弹药、技能。完全死亡后本回合保留技能，机器复活仍保留；仍完全死亡的玩家进入下一回合才清空，重连清空。额外武器技能真正清除时移除第三枪。
- 玩家退出立即完全死亡，重连保持死亡。队友仅能救DOWNED；团队机器可救DOWNED/DEAD；其余等回合边界。尸体在完全死亡/退出后保留，到复活、回合边界或整局结束才清理。
- 吸收是红心外额外的金色生命。当前没有启用授予吸收生命的机制，救起不额外送金心。
- 主怪实体上限指**同时在场、由波次表生成且仍存活的怪物数**，包括Boss；不是一回合总数。达到128时排队，不能扣掉应出怪配额。分裂/召唤子怪另限96；装饰、尸体、弹丸不占主怪名额。
- VER-01仅指录像/资料与公告时代是否一致；采用公告工作值、历史世界和明确项目覆盖，不等待无法取得的内部服版本。VER-04此前“用户提出第四档”的归因没有依据，已撤回。人数不改变波次、伤害、经济或刷怪参数。

## 使用边界

当前地图是历史文件的离线转换；Y=8的21001个异常扩展ID清为空气并逐位置记录。4147地面格是区域检测的保守代理，楼梯、半砖、栏杆等仍须真实1.8碰撞盒核验。世界文件没有因空间配置而修改。

武器显示值与真实伤害曾有版本冲突。工作文件选定具体值并标注出处；例如终极手枪14发弹匣/448备弹采用官方补丁覆盖，淘金者按五次强化形成六个等级状态。备用历史52份显示样本不可覆盖当前30个物品的采用参数。

已有来源色码在翻译中保持；新增分支采用相同色系并标注项目编写。**格式一致校验不能保证所有状态都与原服颜色完全一致。** 3份MHF头颅也仅是固定可用纹理，原服同纹理未证实。完整通关录像不必然展示每件物品悬停、错误态、断线或并发操作。

未启动本机Minecraft，未运行下载的第三方插件，没有将材料校验当作运行验收。

## 重建与校验

```sh
python3 docs/implementation-kit/working-profile/scripts/build-profile.py
python3 docs/implementation-kit/scripts/build-gaps.py
python3 docs/implementation-kit/scripts/build-guide.py
```

[未来运行场景](运行验收场景.md)。静态报告已移除；采用数据和原始来源保持。

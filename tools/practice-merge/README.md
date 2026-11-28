# Alley 与 Zombies 共服适配

基于 [Revere Group Alley 2.2.15](https://github.com/revere-group/alley-practice/releases/tag/v2.2.15)，作者 Remi、Hamza、Emmy。Alley 及其本地衍生修改遵循 **CC BY-NC-SA 4.0**，完整原许可证见 `LICENSE-Alley.md`。保留插件作者、版本及游戏内致谢。此目录不含 StrikePractice 的实现。

`PracticeBridge` 先载入原包的 `Arenas` 世界；Alley 启用后将其事件监听限制在 PVP 玩家和世界。Zombies 的入场事件阻止对局、队列、队伍成员重复加入；其玩家也不能同时操作 Alley。`/hub`、`/lobby`、`/spawn` 统一退出当前玩法并返回主城，公开返回指令不受 Alley 的管理员 `/spawn` 覆盖；管理员强制排队会检查目标是否仍在 Zombies。离开 Zombies 后重建大厅计分板，避免恢复旧连接的计分板残留。Soup 对局补充原包的右键喝汤回复 7 HP。

本地 Alley 修改：计分板在服务端主线程更新并跳过 Zombies 玩家；TAB、显隐、外观、音乐和珍珠冷却经验条跳过这些玩家；`Profile.isBusy` 包含 Zombies 占用。入场相互排除队列、对局、FFA、队伍和锦标赛；Alley 的入队、强制开局、拉人、旁观、FFA、队伍、重置、传送、热栏、菜单和界面包入口检查 Zombies 归属。箭矢及实体清理跳过 Zombies 世界，区块和天气事件也按世界隔离。离开 Zombies 后重建主城热栏和计分板；服务器人数统计保持原规则。

每个套装独立持有技能设置，防止 Build/Sumo 等设置串用；建造竞技场复制同步换算虚空判定高度和出生视角，粘贴完成且出生点可站立后才允许入场。没有修改任何授权验证。

重建需 JDK 17+（使用 `--release 8`）、本项目打包产物、Spigot 1.8.8、ASM 9.7 和未修改的官方 Alley 2.2.15 JAR：

```sh
python3 tools/practice-merge/build.py \
  --alley /absolute/path/Alley-2.2.15.jar \
  --spigot server/spigot-1.8.8.jar \
  --zombies target/zombies-0.1.0-SNAPSHOT.jar \
  --asm /absolute/path/asm-9.7.jar \
  --output /absolute/path/output
```

只对 SHA-256 `1f1972124f2a131af58d49c74ad83b295378c3bfe5c9f0047d9602b7aa226b3b` 的官方输入进行修改。构建结果必须与 `PracticeBridge.jar` 和本次新增入场 API 的 `Zombies.jar` 一起安装。原官方包的自动更新已关闭，避免更新覆盖适配。

迁移数据：原 18 套 StrikePractice 装备按排位／非排位合并为 9 种模式；装备、附魔、药水和允许地图保持原配置。47 张竞技场保留原出生点；边界取包含这两个点的连续地图区块，建造高度为地面以上 25 格。建造地图使用独立副本，非建造地图共享。生产配置位于 `server/plugins/Alley/storage`，不依赖旧插件运行。

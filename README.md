# Zombies

僵尸末日玩法插件，包含穷途末路（Dead End）、坏血之宫（Bad Blood）与监狱风云（Prison），支持兼容v1_8_R3的Spigot 1.8.8服务器、Java 8和Minecraft 1.8.9客户端。通过指令控制，可由NPC插件触发；配套地图由服主手动安装。当前为开发构建，验收记录见[实现进度](docs/development/implementation-progress.md)和[监狱制作进度](docs/development/prison/制作进度.md)。

- [完整开发文档](docs/development/完整开发文档.md)
- [当前实现进度](docs/development/implementation-progress.md)
- [采用资料](docs/implementation-kit/working-profile/README.md)

## 下载与构建

从 [GitHub 最新 Release](https://github.com/TirededMaxer/Zombies/releases/latest) 下载 `Zombies-three-maps.zip`。安装包包含插件、默认配置、三张地图模板和安装说明。服务端使用 Java 8、Spigot 1.8.8 和 [ProtocolLib 4.8.0](https://github.com/dmulloy2/ProtocolLib/releases/tag/4.8.0)。

[GitHub Actions](https://github.com/TirededMaxer/Zombies/actions/workflows/release.yml) 在每次推送到 `main` 后准备依赖、运行 Maven 测试、校验地图模板，并发布安装包和 SHA-256 校验文件。也可在 Actions 页面手动触发。新 Release 的安装包验证通过后，流程会清理旧 Release。

[安装和更新说明](docs/release-install.txt)

地图模板分开安装：

| 地图 | 配套目录 | 服务器目标目录 |
|---|---|---|
| 穷途末路 | `docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9` | `plugins/Zombies/templates/dead_end/` |
| 坏血之宫 | `docs/implementation-kit/bad-blood/worlds/BadBlood-1.8.9` | `plugins/Zombies/templates/bad_blood/` |
| 监狱风云 | `docs/implementation-kit/prison/worlds/Prison-1.8.9` | `plugins/Zombies/templates/prison/` |

复制各目录中的 `level.dat`、`region/` 等配套文件，保留结构。模板保持只读，每局使用独立副本。默认配置为三张地图各一个房间；各房间的 `profileId` 绑定各自模板、波次、商店与显示。缺少模板时对应房间不能匹配。坏血之宫资料、来源差异和检查范围见[采用说明](docs/implementation-kit/bad-blood/README.md)。

首次安装在服务器现有安全位置执行 `/zombies admin setlobby`，然后执行 `/zombies admin validate`。原状审计和日志初始化通过后，房间自动准备地图；可用 `/zombies admin status` 查询，再用 `/zombies join` 打开地图选择箱子菜单并选择匹配、房主用 `/zombies start` 开局。`/zombies leave` 返还原状；语言使用 `/zombies language zh_cn` 或 `en_us`。统计、排行榜、重载、中止及诊断命令见[操作规格](docs/development/11-operations.md)。

玩家使用`/zombies join`打开地图选择菜单，选择穷途末路、坏血之宫或监狱风云后，仅匹配该地图的等待房间。主城配置只保留一个匹配NPC。局内管理员可用`/zombies admin pause`暂停怪物和游戏时间，暂停期间购买、强化和抽奖继续。管理员可用`/zombies admin round 18`进入17→18回合间歇，`/zombies admin gold ItsRealTired 1000`给予本局金币。两项会将本局标记为不计排行。

NPC绑定可以以点击玩家身份执行`zombies join`打开地图菜单，也可以由NPC插件以控制台身份执行`zombies admin join <玩家名>`。玩家占位符使用对应NPC插件的语法。控制台还支持`admin leave <玩家名>`、`admin start <玩家名>`、`admin difficulty <玩家名> normal|hard|rip`；它们沿用该玩家的权限、房主与入场守卫。管理停局使用`zombies admin stop dead_end_1`，不需要额外NPC API或固定大厅插件。

等待阶段物品栏第五格放置难度选择箱子，右键打开普通／困难／RIP菜单，选择权限沿用房主规则。

游戏内的 `/hub`、`/lobby`、`/spawn` 与右键返回主城的床均直接请求正常退出，恢复入场前状态。床的操作优先于所点击方块的购买等交互。玩家不在游戏房间时，这三个指令交给服务器已有主城插件处理。

卸载时先停用NPC入口，执行`zombies admin stop dead_end_1`中止比赛，等待玩家回到原位置且原物品、装备和经验返还后，再正常停止服务器再移出Zombies Jar。插件数据目录保留到玩家原状恢复完成；下次装回Jar可继续处理未完成的恢复。地图模板由服主保管。服务器停止过程也会执行自有资源清理；不使用通用`/reload`卸载。

## 工程结构

- `src/main/java/`：玩法、原生适配与插件入口。
- `src/main/resources/`：插件描述、配置和资料清单。
- `src/test/java/`：关键玩法、交易、资产恢复和协议回归。
- `docs/development/`：完整规格与当前进度。
- `docs/implementation-kit/`：运行数据、地图模板与设计资料。
- `docs/research/`：保留的资料摘录和测试输入。

2026-10-20：补齐候场双浮空排行榜（回合榜生涯／周／月；最快胜利按三难度）、个人名次与独立切换、满格双增益条、名字下方生命值、倒地区域广播／全队副标题及尸体提示，训练用僵尸名称与强化僵尸生气粒子。修复15行记分板开局停更及其阻断其他提示的问题。

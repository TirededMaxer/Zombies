# 固定1.8协议字段与原生元数据

由[protocol-layouts.json](../contracts/protocol-layouts.json)生成。21种包与26条元数据已核对固定构建源码，37份源文件指纹列于末尾；这不是ProtocolLib结构accessor索引，也不是已运行的序列化/服务端/客户端测试。固定构建不涉及启动Minecraft。具体展示时序、所有权与销毁见[平台细则](../details/06-platform-packets.md)。

原生Jar SHA256：`fc5f0bc6965e407190c39e84c87ed6343b5219ec641ab9250c49dbac4b557ce7`。BuildData/Bukkit/CraftBukkit/Spigot提交与[构建来源](../../../build/compatibility-sources.json)一致。

## 全部输出包

| PacketType | 原生类 | 用途 | 存储字段 | 线上序列化顺序 | factory约束 |
| --- | --- | --- | --- | --- | --- |
| CHAT | PacketPlayOutChat | 聊天、ActionBar | a:component（components非null时走Spigot分支）; b:byte position | component/JSON string → position Byte | position0=聊天，1=系统，2=ActionBar；显式指定，不用默认构造的position1 |
| TITLE | PacketPlayOutTitle | 标题 | a:EnumTitleAction; b:component; c/d/e:int fadeIn/stay/fadeOut | action VarInt → TITLE/SUBTITLE时component；TIMES时3个Int；CLEAR/RESET无其余字段 | TIMES→SUBTITLE→TITLE；RESET清旧时长；不用不存在的现代标题包 |
| PLAYER_INFO | PacketPlayOutPlayerInfo | 假玩家皮肤/Tab | a:EnumPlayerInfoAction; b:List<PlayerInfoData> | action VarInt → count VarInt → 按action写各条UUID与对应字段 | ADD写UUID/name/properties签名/gameMode/ping/optional display；REMOVE只写UUID |
| NAMED_ENTITY_SPAWN | PacketPlayOutNamedEntitySpawn | 假玩家 | a:int ID; b:UUID; c/d/e:int XYZ; f/g:byte yaw/pitch; h:int heldItemId; i:DataWatcher | ID VarInt → UUID → XYZ Int → yaw/pitch Byte → heldItem Short → metadata | heldItem只有基础ID；完整装备随后单独发送ENTITY_EQUIPMENT；spawn元数据必须是玩家类型 |
| BED | PacketPlayOutBed | 假玩家睡姿 | a:int ID; b:BlockPosition | ID VarInt → position Long | 两块虚拟床先发；不调用真实玩家sleep，不改服务器方块 |
| ENTITY_EQUIPMENT | PacketPlayOutEntityEquipment | 装备 | a:int ID; b:int slot; c:ItemStack | ID VarInt → slot Short → ItemStack | 旧版单槽0手/1靴/2腿/3胸/4头；null为空；不得发现代装备列表 |
| ENTITY_METADATA | PacketPlayOutEntityMetadata | 元数据变更 | a:int ID; b:List<WatchableObject> | ID VarInt → metadata entries → terminator Byte127 | 首次全量、后续明确diff；不同实体继承不同表，不能通用现代pose索引 |
| SPAWN_ENTITY_LIVING | PacketPlayOutSpawnEntityLiving | 盔甲架/Wither/Guardian | a:int ID; b:int type; c/d/e:int XYZ; f/g/h:int velocity; i/j/k:byte yaw/pitch/headYaw; l:DataWatcher | ID VarInt → type Byte → XYZ Int → yaw/pitch/headYaw Byte → velocity XYZ Short → metadata | 存储声明顺序不等于wire顺序；type来自EntityTypes：30/64/68 |
| ENTITY_TELEPORT | PacketPlayOutEntityTeleport | 虚拟实体定位 | a:int ID; b/c/d:int XYZ; e/f:byte yaw/pitch; g:boolean onGround | ID VarInt → XYZ Int → yaw/pitch Byte → onGround Boolean | 实体固定点坐标；头朝向如需单独改变再发HEAD_ROTATION |
| ENTITY_HEAD_ROTATION | PacketPlayOutEntityHeadRotation | 虚拟实体头朝向 | a:int ID; b:byte headYaw | ID VarInt → headYaw Byte | 不能认为ENTITY_TELEPORT一定更新独立头朝向 |
| ENTITY_DESTROY | PacketPlayOutEntityDestroy | 销毁 | a:int[] IDs | count VarInt → IDs各VarInt | 只发当前viewer成功spawn过的ID；批量销毁仍逐角色释放引用 |
| BLOCK_CHANGE | PacketPlayOutBlockChange | 虚拟床与还原 | a:BlockPosition; block:IBlockData | position Long → Block.d registry state VarInt | state经固定native registry解析，不能用materialId代替完整blockData |
| WORLD_BORDER | PacketPlayOutWorldBorder | 倒地红边/恢复 | a:action; b:int portalBoundary; c/d:double center; e/f:double target/currentSize; g:long lerpMillis; h/i:int warningTime/distance | action VarInt → 对应条件字段；INITIALIZE=center2Double/current,target2Double/lerp VarLong/portal,warningDistance,warningTime3VarInt | 顺序特别是warningDistance先于warningTime；仅viewer投影，退出从当前真实world border恢复 |
| NAMED_SOUND_EFFECT | PacketPlayOutNamedSoundEffect | 声音 | a:String registryName; b/c/d:int XYZ; e:float volume; f:int pitchByte | name String → XYZ Int → volume Float → pitch Byte | XYZ为(int)(coord*8)，向零截断；pitch=(int)(pitch*63)，factory先合法范围检查 |
| WORLD_PARTICLES | PacketPlayOutWorldParticles | 粒子 | a:EnumParticle; b/c/d:float XYZ; e/f/g:float offsets; h:float speed; i:int count; j:boolean longDistance; k:int[] data | particleId Int → longDistance Boolean → XYZ/offset/speed共7Float → count Int → 该类型要求的data各VarInt | data长度=EnumParticle.d()；count_per_point>0；不能拿存储字段顺序直接写wire |
| SCOREBOARD_OBJECTIVE | PacketPlayOutScoreboardObjective | 侧栏目标 | a:String name; b:String display; c:render enum; d:int mode | name String → mode Byte → mode0/2时display String与render String | mode0创建/1删除/2更新；render为integer/hearts |
| SCOREBOARD_DISPLAY_OBJECTIVE | PacketPlayOutScoreboardDisplayObjective | 显示槽 | a:int slot; b:String objective | slot Byte → objective String | 比赛侧栏slot1；外部完整板仍保留0..18槽 |
| SCOREBOARD_SCORE | PacketPlayOutScoreboardScore | 侧栏排序分数 | a:String entry; b:String objective; c:int score; d:EnumScoreboardAction | entry String → action VarInt → objective String → CHANGE时score VarInt | CHANGE0/REMOVE1；空白行entry仍唯一；删除不发score |
| SCOREBOARD_TEAM | PacketPlayOutScoreboardTeam | 侧栏文字/样式 | a:name; b:display; c:prefix; d:suffix; e:nameTagVisibility; f:color int; g:entries; h:mode int; i:flags int | name String → mode Byte → mode0/2时display/prefix/suffix String,flags Byte,visibility String,color Byte → mode0/3/4时count VarInt及entries String | mode0建/1删/2改/3加成员/4移成员；death visibility在此旧包不序列化，外部板快照仍保存 |
| CUSTOM_PAYLOAD | PacketPlayOutCustomPayload | 原生书籍打开 | a:String channel; b:PacketDataSerializer payload | channel string(max20) → payload bytes(max1048576) | 本插件仅MC\|BOpen，1.8空payload，无现代hand byte；Unpooled.EMPTY_BUFFER不分配有主buffer，重复writer不消耗数据。打开是eventId动作。 |
| SET_SLOT | PacketPlayOutSetSlot | 受控玩法书槽更新 | a:int windowId; b:int slot; c:ItemStack clone | window Byte → native slot Short → legacy ItemStack | 书只更新window0/native slot36（玩家热键槽0），完整ItemStack深克隆；确认槽包后才发送打开事件。其他窗口不借此绕过资产锁。 |

## 全部元数据

子类叠加父类字段，同一index在不同实体类型中可以有不同类型/含义。本表按声明类列出，构造时必须显式选择目标实体类型的继承链。

| 声明类 | 父类 | index | Java类型 | 含义 | 本插件投影规则 |
| --- | --- | --- | --- | --- | --- |
| Entity | None | 0 | Byte | 实体flags | bit0燃烧/bit1潜行/bit3冲刺/bit4使用/bit5隐身；只改所属位 |
| Entity | None | 1 | Short | 剩余空气 | 原状保留signed short；假实体可用300 |
| Entity | None | 2 | String | custom name | 浮空字逐viewer已编译legacy文本 |
| Entity | None | 3 | Byte | custom name visible | 1显示，0隐藏 |
| Entity | None | 4 | Byte | silent | 纯显示实体1，不制造原生声音 |
| EntityLiving | Entity | 6 | Float | health | 视觉HP；实际战斗HP由领域持有；Wither条使用该值 |
| EntityLiving | Entity | 7 | Integer | potion color | 按视觉需；不能作为业务状态读取 |
| EntityLiving | Entity | 8 | Byte | ambient potion | 按视觉需，无效果设0 |
| EntityLiving | Entity | 9 | Byte | arrows count | 纯显示设0 |
| EntityHuman | EntityLiving | 10 | Byte | skin parts | 捕获原玩家皮肤部件mask；不要用现代17 |
| EntityHuman | EntityLiving | 16 | Byte | human flags | 按固定player fixture，不当睡姿pose字段 |
| EntityHuman | EntityLiving | 17 | Float | absorption | 尸体显示可0；外部真实吸收由原状恢复 |
| EntityHuman | EntityLiving | 18 | Integer | score | 假玩家0 |
| EntityArmorStand | EntityLiving | 10 | Byte | armor stand flags | bit0 small/bit1 NoGravity/bit2 arms/bit3 NoBasePlate/bit4 marker；浮空字采用0x1A并另设实体隐身 |
| EntityArmorStand | EntityLiving | 11 | Vector3f | head pose | 需要时读取原始展示定义，3个Float |
| EntityArmorStand | EntityLiving | 12 | Vector3f | body pose | 同上 |
| EntityArmorStand | EntityLiving | 13 | Vector3f | left arm pose | 同上 |
| EntityArmorStand | EntityLiving | 14 | Vector3f | right arm pose | 同上 |
| EntityArmorStand | EntityLiving | 15 | Vector3f | left leg pose | 同上 |
| EntityArmorStand | EntityLiving | 16 | Vector3f | right leg pose | 同上 |
| EntityGuardian | EntityLiving | 16 | Integer | guardian flags | bit1移动/bit2elder；本项目非elder，固定0 |
| EntityGuardian | EntityLiving | 17 | Integer | beam target ID | 本项目0，无激光 |
| EntityWither | EntityLiving | 17 | Integer | head target0 | fake条0 |
| EntityWither | EntityLiving | 18 | Integer | head target1 | fake条0 |
| EntityWither | EntityLiving | 19 | Integer | head target2 | fake条0 |
| EntityWither | EntityLiving | 20 | Integer | invulnerable time | fake条0，不生成原生出生爆炸 |

## 编码边界向量

以下为可独立重算的编码输入/预期，不能标成实际包fixture通过。

| ID | 编码 | 输入 | 预期整数 |
| --- | --- | --- | --- |
| P-ENC-01 | entity_coordinate | -0.1 | -4 |
| P-ENC-02 | sound_coordinate | -0.1 | 0 |
| P-ENC-03 | rotation_byte | -90 | -64 |
| P-ENC-04 | velocity_short | 4 | 31200 |
| P-ENC-05 | pitch_byte | 1 | 63 |

## 固定源码指纹

相对路径以独立BuildTools工作目录为根；映射反编译文件不是可脱离对应BuildData的公开源码提交。优先使用固定Spigot补丁输出，其次CraftBukkit补丁输出，最后映射原生源码。仅保存指纹及推导合同，不把原生源码复制进插件。

| 构建相对路径 | SHA256 |
| --- | --- |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/ChatModifier.java | bf5e67564c8ab01b4d50f8a2f8bce2341cfb177060c5ebf27eccedebcb1689b8 |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/ContainerPlayer.java | 343eb764378a5833940a7bb0fbdd3bc9b17976658a10b88b183dd91d1bd02f9e |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/DataWatcher.java | bc9eb51d03fcbe461361270a487f4c52957cf83fdcf76ef60da627a75ee2300b |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/Entity.java | b128cb3422d989113177eb7447513dbb735ec5249763b979b31f9d68b7674193 |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/EntityArmorStand.java | 583df4d92e8fb634be3ec82f9fc026785a24544b28b76b2053293dc79b34e07d |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/EntityHuman.java | 7e89c54d188b87d8e3009867dfed1c5197d4c9708efbc6be3fbc73bf9bc1f976 |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/EntityLiving.java | 20cc33caa742cd0c11816d5d7d7fe1e07387132449b99a8acb21e630cde989cf |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/EntityPlayer.java | ec5a4c65a8b19635122e567dfb1ae0b806e055df9294c83f160bfbaa91fbdccd |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/EntityWither.java | b134992d11e02754aa6569a1243e4185a37b8c08091aa3e9285abfa0499b79a0 |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/PacketDataSerializer.java | 929223d716418e37994c1765d6f4e25d2beada0f84ddc2eaa522272ebafbb1e6 |
| Spigot/Spigot-Server/src/main/java/net/minecraft/server/PacketPlayOutChat.java | dfbd911bc876050f0884ba257bd2d77f11e7a777a73ef1e6fbdb3af9584e31b4 |
| work/decompile-ba9a3cce/net/minecraft/server/BlockPosition.java | 91ad312fe8f88fa68a6ab06d3e8b399e823af1549df7395cf0e7d032061e14a6 |
| work/decompile-ba9a3cce/net/minecraft/server/ChatClickable.java | f9a7ce9df04d1f635c0949f7f22c2f9050784a8529c2cd86675029d485f3b4bf |
| work/decompile-ba9a3cce/net/minecraft/server/ChatHoverable.java | 3ea3dbf2ad07187ab22c17e27e8ff619d8fccb2f7ef63a066f56ff7083e00dc0 |
| work/decompile-ba9a3cce/net/minecraft/server/EntityGuardian.java | ce7452e198b94949179bf32762d80e1b1285489d12da6b1a4652ff0b77d277c8 |
| work/decompile-ba9a3cce/net/minecraft/server/EntityTypes.java | e38bedc669c02f1d481c6e6b1012a637c88a2a7bf02a2efcc6d14e34c62de463 |
| work/decompile-ba9a3cce/net/minecraft/server/EnumParticle.java | 1a611869f7aa01fd29b5aab8f13971b49d5bf9b92af3cda9d1fd89926820f9cb |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutBed.java | bf0ec56f7ceb50e746dce17260a2c149c546fa707f271086ea099cd03739c9a3 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutBlockChange.java | 9da2419536741ecedf88b1b11b0379f6797447fbbb323e0183f97732fd978bf6 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutCustomPayload.java | dba8db3ad6f3e02344515dbc64d953d975e1c410fd36d8c0b2feb67cd6dcef53 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutEntityDestroy.java | 0783a35e1dc1bb8aa61b04c2b95cb8b91d63dd96d7444d4d3611443d073531fe |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutEntityEquipment.java | efa17e615ffb38da1b8d8d21edde3506f1b6ba1613f62f2f2da75acee442fe34 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutEntityHeadRotation.java | ec3d63a7f067e75b79b85b1fe597079f2187fb325c6d6725aa5b80ff140fdabb |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutEntityMetadata.java | d870acde8643a04278c1803bd67f8d7dbdf9063c87c1a8e20a4aa7c5bf0336a5 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutEntityTeleport.java | 777b3aee6c3f0b8d5de955a689210f34d640f327b264bf219f8f56b749d35df8 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutNamedEntitySpawn.java | 92295bbd73aafaa2ee2a5c3dd4b9b76ab2eb895a3f25a958e0fc6f63cdeef4aa |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutNamedSoundEffect.java | a3625024b21e5c0fc1e8745bd7ab65f7f2eb944fcd4d2f0b4ce395be8d33028f |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutPlayerInfo.java | 1128e45f4b5054b30dfbe4835ebdf83bd63d2dcb6abc4cb17b9f3a245da2a888 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutScoreboardDisplayObjective.java | 6eb45a21d135eef4ed701f96849df088f6206e5ef6e5adc89faf15fd034dbc37 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutScoreboardObjective.java | 65483b6e7021e0a1d97311687814de8763f98316cacf76e1a21b8aba2bf41e5b |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutScoreboardScore.java | 40332ce9961a1eaf77167d9152bdb472255b4d42f6663bda9a9bd30782a28883 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutScoreboardTeam.java | 7dea032ddc299cec9962a20ceeb9991f0da7d666f53216a3833633e608128a87 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutSetSlot.java | 8ce0278112e6fdaf676ca74b735c7154ab6f666476704558b2a0606e7cb97e1d |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutSpawnEntityLiving.java | 8f4654449b35779211a96af67bcf257caee901c704ba8d45482aaa2a3eddcf52 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutTitle.java | ad59b348506cc54ce21aea50e072348d61fd5fdf826c508845d96a222d2fb294 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutWorldBorder.java | cb2bcbb0dad38b40db03981d9d68a7814745b0448f0d9c2c0b18326ffd8b31a2 |
| work/decompile-ba9a3cce/net/minecraft/server/PacketPlayOutWorldParticles.java | fe307d8d6fd6c954043f264bcb8065165519fd824e208472c5e707efe540ebd1 |


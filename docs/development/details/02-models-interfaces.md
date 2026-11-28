# 类型字典与服务接口

[字段字典](../contracts/runtime-models.json)是持久/临时状态的具体字段规范，包含类型、初值、写入者、空值与不变量。它是Java8类的设计输入，不是已实现的源码。禁止把Optional值用魔法0混同合法坐标、slot0或tick0。

## 值类型

UUID外部JSON为小写带连字符36字符，Java用UUID；内部逻辑ID为正long，JSON写十进制字符串防止工具丢大整数精度。tick非负long，null表示未设置，禁止-1兼作多个意思。definition ID使用小写ASCII加下划线；显示用的17怪族英文名通过编译器映射mobId，不能拿本地化名称作为关联键。

Vec3为三个有限double，输入NaN/Infinity拒绝；BlockPos三个int，不把Vec3强转截断而是floor，尤其-0.2对应-1。Yaw归一到[-180,180)，pitch限制[-90,90]。WorldRef绑定worldUUID、matchId和generation，不凭世界名称判断同场。

Money使用long和Math.addExact/multiplyExact，超过Long.MAX_VALUE失败TECHNICAL_ERROR，不wrap成负数；正常游戏远达不到此值但序列化必须守恒。HP用double，合法范围[0,maxHP]；只有appliedHp>0触发奖励，计算中不round，UI单独格式化。

ItemSnapshot记录materialName、legacyId、data、amount、damage、完整二进制NBT的base64及SHA256。restore不通过lore重建原物品；普通展示定义可用结构化NBT，最终打包必须序列化回同一1.8类型。皮肤textures/signature从已有GameProfile读取，缺签名可保留原皮肤机制，不临时伪造签名或请求玩家凭据。

PlayerSnapshot另保存attributesNbt/attributesSha256，完整恢复基础属性和modifier；有效maxHP数字仅核验，不能再次叠Health Boost。完整还原顺序、捕获资产锁和playerdata核验见[恢复执行](19-restoration-execution.md)。

## API总契约

```java
CommandResult submit(CommandEnvelope command);
DamageResult apply(DamageIntent damage);
PurchaseResult purchase(PurchaseIntent purchase);
ReviveResult revive(ReviveIntent revive);
ShotResult fire(AttackIntent attack);
ReloadResult requestReload(ReloadIntent reload);
SpawnResult trySpawn(SpawnToken token);
RestoreResult requestLeave(PlayerId id, LeaveReason reason);
PresentationBatch render(ViewerSnapshot viewer, ArenaReadView arena);
```

上述接口全部只能主线程调用，render读取不可变ReadView；方法返回值不包含可修改集合或Bukkit实体引用。CommandResult包含status=ACCEPTED/REJECTED/DEFERRED、reasonCode、commandId、resultRevision、eventIds。DEFERRED只用于入场IO/世界加载等明确异步过程，不用于普通付款已扣但效果未决定的半状态。

DamageResult另含rawHp、afterModifiersHp、appliedHp、overkillHp、killed、lifeTransition、goldAward；PurchaseResult含quotedPrice、chargedGold、receiptId、affectedIds、undoRequired=false（对调用者永远已原子完成或拒绝）；ReviveResult包含path、previousState、retainedPerkIds、destination、immunityEnd；ShotResult含shotId、ammoUsed、paths、hitResults、scheduledSubshots；SpawnResult含tokenId、entityId或retryAt/reason。

## 命令封套和回执

CommandEnvelope固定包含schemaVersion=1、commandId UUID、matchId、arenaGeneration、actor UUID可空（系统）、connectionGeneration可空、inputSequence、receivedServiceTick、action、payload、expectedObjectRevision可空。客户端不得直接填actor/matchId/金币；适配层依据连接附加。

server-only系统命令actor=null，action必须出自SystemAction白名单，玩家输入不能转换成SYSTEM_SPAWN或FORCE_REVIVE。expectedRevision适用于菜单/门/箱子，失配重校验；如果对象仍能执行合法交易可接受新价格，但价格变贵的Wrath旧菜单必须返回STALE_VIEW先刷新，不能暗中多收费。

Receipt包含commandId、effectId、actor、objectId、debit、refund、beforeRevision、afterRevision、committedTick、presentationPending。金币回执必须满足netDebit=debit-refund；退款上限原debit。一次已提交结果缓存至场次结束；拒绝不永久缓存，新的合法inputSequence可重试。

## 事件边界

DomainEvent在状态提交后创建，含eventId、causationId、correlationId、matchId、tick、emitter、targets和typedPayload。消费者为Stats、Journal、Presentation；三者不能反向重新执行命令。事件consumer失败按模块处理：显示失败重建，journal失败暂停，stats延迟从durable result重放。

DamageApplied只在正伤害创建；MobKilled只在首次有效战斗致死创建；PlayerFullyDead只在life变化时创建；BoardRepaired只在缺失->存在提交后创建。EntityRemoved不等于MobKilled，清理不应被统计模块误收。

## 模块依赖和资源所有权

Arena持有全部子service实例和registry；PlayerSession/WeaponInstance不持Bukkit Player对象，平台映射通过UUID查在线连接。MobHandle只有在主线程适配层解析真实实体；引擎状态不从metadata反读权威HP。

权威数量由registry维护，缓存计数只能从插入/删除更新并可重算核对，不能分别由AI和波次保存两个真相。对象销毁顺序为禁止新动作 → 取消任务/引用 → 提交业务移除 → 通知观察者销毁 → 释放资源引用。D50规定packet实体ID从原生Entity.entityCount序列分配，插件生命周期内不回退、不复用；达到溢出风险拒绝新显示，不能在200tick后复用旧ID。

状态序列化只包含稳定值，不保存线程、Runnable、InventoryHolder对象、NMS对象或随机数对象实例。PRNG状态记录state64与drawCount，输入snapshotRevision与profileRevision一起持久化。领域层单元测试只依赖这些DTO。

## 固定随机算法

masterSeed使用随机64位；派生seed为SHA256(UTF8("zombies-v1\n"+masterSeed的16位小写hex+"\n"+streamName))前8字节按big-endian读long。各流用SplitMix64：state+=0x9E3779B97F4A7C15；z=(z^(z>>>30))*0xBF58476D1CE4E5B9；z=(z^(z>>>27))*0x94D049BB133111EB；返回z^(z>>>31)，全部64位溢出按Java long自然回绕。

nextDouble=(nextLong>>>11)*2^-53。nextInt(n)要求n>0，取u=nextLong>>>1，r=u%n，仅在u-r+(n-1)不发生有符号溢出时接受，否则重抽。洗牌用Fisher-Yates从末位i递减，j=nextInt(i+1)交换；权重1的箱池只nextInt(8)一次。所有比较先稳定排序，保存state和drawCount可精确重放。

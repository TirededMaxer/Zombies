# 所有操作分支

每操作还受统一守卫顺序约束；顺序见操作详细章。该表为设计合同，不是运行测试结果。

## JOIN

| 项目 | 定义 |
| --- | --- |
| 模块 | ArenaManager |
| 允许阶段 | WAITING |
| 输入 | arenaId |
| 守卫 | not bound elsewhere；durable original snapshot；free seat |
| 原子修改 | reserve seat；bind arena；project waiting inventory |
| 事件 | PlayerJoined |
| 拒绝码 | NOT_READY, WRONG_STATE, IO_FAILURE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## REJOIN

| 项目 | 定义 |
| --- | --- |
| 模块 | LifeStateMachine |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | playerUuid |
| 守卫 | original seat；rejoinEligible；restore locked |
| 原子修改 | increment connection generation；clear perks and slot3；DEAD connected |
| 事件 | PlayerRejoined |
| 拒绝码 | STALE_SESSION, WRONG_STATE, IO_FAILURE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## LEAVE

| 项目 | 定义 |
| --- | --- |
| 模块 | ArenaManager |
| 允许阶段 | WAITING, COUNTDOWN, ROUND_ACTIVE, INTERMISSION, TECHNICAL_PAUSE, WON, LOST, ABORTED |
| 输入 | reason |
| 守卫 | bound UUID |
| 原子修改 | cancel actions；DEAD if active；mark not rejoinEligible；restore original |
| 事件 | PlayerLeft, RestoreRequested |
| 拒绝码 | STALE_SESSION, IO_FAILURE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | restoreId plus leave episode |

## DISCONNECT

| 项目 | 定义 |
| --- | --- |
| 模块 | LifeStateMachine |
| 允许阶段 | WAITING, COUNTDOWN, ROUND_ACTIVE, INTERMISSION, TECHNICAL_PAUSE, WON, LOST, ABORTED |
| 输入 | connectionGeneration |
| 守卫 | current generation；terminal disconnect only unbinds connection and preserves frozen result; no new Deaths |
| 原子修改 | DEAD if active；cancel rescue；retain reservation；freeze corpse appearance |
| 事件 | PlayerDisconnected, PlayerFullyDead |
| 拒绝码 | STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | connectionGeneration |

## START

| 项目 | 定义 |
| --- | --- |
| 模块 | MatchStateMachine |
| 允许阶段 | WAITING |
| 输入 | manual |
| 守卫 | leader；at least1；world ready |
| 原子修改 | lock difficulty；countdown400 |
| 事件 | CountdownStarted |
| 拒绝码 | NOT_LEADER, WRONG_STATE, NOT_READY |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## SELECT_DIFFICULTY

| 项目 | 定义 |
| --- | --- |
| 模块 | MatchStateMachine |
| 允许阶段 | WAITING |
| 输入 | difficulty |
| 守卫 | leader；normal hard rip |
| 原子修改 | set difficulty；revision++ |
| 事件 | DifficultySelected |
| 拒绝码 | NOT_LEADER, WRONG_STATE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## SET_LOCALE

| 项目 | 定义 |
| --- | --- |
| 模块 | LocaleService |
| 允许阶段 | WAITING, COUNTDOWN, ROUND_ACTIVE, INTERMISSION, WON, LOST |
| 输入 | locale |
| 守卫 | known locale |
| 原子修改 | set preference；invalidate own UI |
| 事件 | LocaleChanged |
| 拒绝码 | STALE_SESSION, CONFIG_ERROR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## SELECT_SLOT

| 项目 | 定义 |
| --- | --- |
| 模块 | WeaponService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | slot |
| 守卫 | 0..8；legal role |
| 原子修改 | cancel previous reload/burst；set selected |
| 事件 | SlotChanged |
| 拒绝码 | INVALID_ITEM |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## FIRE

| 项目 | 定义 |
| --- | --- |
| 模块 | WeaponService |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | weaponInstanceId |
| 守卫 | ALIVE；held instance；ready tick；clip positive |
| 原子修改 | cancel rescue；clip--；nextAttack；resolve shots |
| 事件 | ShotFired, DamageApplied |
| 拒绝码 | NOT_ALIVE, COOLDOWN, INVALID_ITEM |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## MELEE

| 项目 | 定义 |
| --- | --- |
| 模块 | WeaponService |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | weaponInstanceId, targetHint |
| 守卫 | ALIVE；held melee；cooldown；server geometry |
| 原子修改 | cancel rescue；nextAttack；resolve one hit and Puncher skill |
| 事件 | ShotFired, DamageApplied |
| 拒绝码 | NOT_ALIVE, COOLDOWN, INVALID_ITEM, INVALID_TARGET |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## RELOAD

| 项目 | 定义 |
| --- | --- |
| 模块 | ReloadService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | weaponInstanceId |
| 守卫 | ALIVE；reserve>0；clip not full |
| 原子修改 | cancel rescue；set reload generation/end |
| 事件 | ReloadStarted |
| 拒绝码 | NOT_ALIVE, NO_RESERVE, FULL_AMMO |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## RELOAD_COMPLETE

| 项目 | 定义 |
| --- | --- |
| 模块 | ReloadService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | instanceId, generation |
| 守卫 | same instance；valid timer；held and ALIVE |
| 原子修改 | move min missing/reserve；clear timer |
| 事件 | ReloadCompleted |
| 拒绝码 | STALE_SESSION, INVALID_ITEM |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## DAMAGE

| 项目 | 定义 |
| --- | --- |
| 模块 | DamageService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | DamageIntent |
| 守卫 | valid mode source；alive target；immunity and cooldown；INTERMISSION accepts already-applied player combat DoT only; no direct attacks, AI or new projectiles |
| 原子修改 | apply once；gold if allowed；down/death path |
| 事件 | DamageApplied |
| 拒绝码 | INVALID_TARGET, COOLDOWN |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | shot/pellet/target/part or skill instance |

## BUY_DOOR

| 项目 | 定义 |
| --- | --- |
| 模块 | DoorService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | doorId, quotedRevision |
| 守卫 | ALIVE；adjacent accessible；distance<=3；balance or free connector |
| 原子修改 | undo log blocks；debit if new region；open gate；unlock region |
| 事件 | DoorOpened |
| 拒绝码 | NOT_ALIVE, TOO_FAR, INSUFFICIENT_GOLD, TECHNICAL_ERROR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## BUY_WEAPON

| 项目 | 定义 |
| --- | --- |
| 模块 | ShopService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | shopId, selectedSlot |
| 守卫 | ALIVE；open region；distance；valid slot；balance |
| 原子修改 | replace/new instance base level full ammo；debit |
| 事件 | WeaponPurchased |
| 拒绝码 | NOT_ALIVE, TOO_FAR, NEED_WEAPON_SLOT, INSUFFICIENT_GOLD |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## REFILL

| 项目 | 定义 |
| --- | --- |
| 模块 | ShopService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | shopId |
| 守卫 | same weapon owned；not full；balance |
| 原子修改 | fill held matching weapon capacities；cancel reload；debit |
| 事件 | AmmoRefilled |
| 拒绝码 | FULL_AMMO, INVALID_ITEM, INSUFFICIENT_GOLD |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## BUY_ARMOR

| 项目 | 定义 |
| --- | --- |
| 模块 | ShopService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | shopId |
| 守卫 | ALIVE；pair upgrade；balance |
| 原子修改 | replace corresponding pair；debit |
| 事件 | ArmorPurchased |
| 拒绝码 | NOT_ALIVE, DOWNGRADE, ALREADY_OWNED, INSUFFICIENT_GOLD |
| 专用错误文案 | {"ALREADY_OWNED": "Shop/Armor/AlreadyWearing", "DOWNGRADE": "Shop/Armor/Downgrade"} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## BUY_PERK

| 项目 | 定义 |
| --- | --- |
| 模块 | PerkService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | perkId, selectedSlot |
| 守卫 | ALIVE；power；not duplicate；empty or selected perk slot；balance |
| 原子修改 | replace perk；derive maxHP speed slots；debit |
| 事件 | PerkPurchased |
| 拒绝码 | POWER_OFF, ALREADY_OWNED, NEED_PERK_SLOT, INSUFFICIENT_GOLD |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## POWER_ON

| 项目 | 定义 |
| --- | --- |
| 模块 | ShopService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | interactionId |
| 守卫 | ALIVE；open region；distance；not already on；balance |
| 原子修改 | powerOn=true；debit1000 |
| 事件 | PowerActivated |
| 拒绝码 | NOT_ALIVE, TOO_FAR, ALREADY_OWNED, INSUFFICIENT_GOLD |
| 专用错误文案 | {"ALREADY_OWNED": "PowerSwitch/AlreadyActivated"} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## UPGRADE

| 项目 | 定义 |
| --- | --- |
| 模块 | WeaponService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | instanceId |
| 守卫 | ALIVE；power；held supported；not max；balance |
| 原子修改 | level++；refill；cancel reload/burst；debit1500 |
| 事件 | WeaponUpgraded |
| 拒绝码 | POWER_OFF, INVALID_ITEM, MAX_LEVEL, INSUFFICIENT_GOLD |
| 专用错误文案 | {"POWER_OFF": "UltimateMachine/RequiresPower"} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## TEAM_AMMO

| 项目 | 定义 |
| --- | --- |
| 模块 | ShopService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | menuNonce, revision |
| 守卫 | buyer ALIVE；power；cooldown；at least one nonfull connected；balance |
| 原子修改 | fill all connected loadouts；debit1000；cooldown20 |
| 事件 | TeamAmmoPurchased |
| 拒绝码 | NO_TARGETS, COOLDOWN, POWER_OFF, INSUFFICIENT_GOLD |
| 专用错误文案 | {"POWER_OFF": "TeamMachine/RequiresPower"} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## TEAM_REVIVE

| 项目 | 定义 |
| --- | --- |
| 模块 | ReviveService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | menuNonce, revision |
| 守卫 | buyer ALIVE；power；cooldown；online DOWNED or DEAD targets；all destinations safe；balance |
| 原子修改 | revive entire planned set；retain owned perks；debit2000；cooldown20 |
| 事件 | TeamRevivePurchased |
| 拒绝码 | NO_TARGETS, NO_SAFE_POSITION, COOLDOWN, INSUFFICIENT_GOLD, POWER_OFF |
| 专用错误文案 | {"POWER_OFF": "TeamMachine/RequiresPower"} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## TEAM_WRATH

| 项目 | 定义 |
| --- | --- |
| 模块 | ShopService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | menuNonce, quotedRevision |
| 守卫 | buyer ALIVE；power；cooldown；live enemies；price current；balance |
| 原子修改 | snapshot anchor；debit price；wrath count++；schedule40；cooldown20 |
| 事件 | WrathPurchased |
| 拒绝码 | NO_TARGETS, STALE_VIEW, COOLDOWN, INSUFFICIENT_GOLD, POWER_OFF |
| 专用错误文案 | {"POWER_OFF": "TeamMachine/RequiresPower"} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## WRATH_RESOLVE

| 项目 | 定义 |
| --- | --- |
| 模块 | DamageService |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | effectId |
| 守卫 | nonterminal；due tick |
| 原子修改 | kill valid radius15 targets through death lifecycle |
| 事件 | WrathResolved |
| 拒绝码 | WRONG_STATE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | effectId |

## CHEST_ROLL

| 项目 | 定义 |
| --- | --- |
| 模块 | ChestController |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | siteId, selectedSlot |
| 守卫 | ALIVE；active open site；range；not busy；no pending migration；eligible slot；balance |
| 原子修改 | debit1000；select prize once；store transaction |
| 事件 | ChestOpened |
| 拒绝码 | OCCUPIED, NEED_WEAPON_SLOT, INSUFFICIENT_GOLD, TOO_FAR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## CHEST_AWARD

| 项目 | 定义 |
| --- | --- |
| 模块 | ChestController |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | receiptId |
| 守卫 | ROLLING；now>=start+80 |
| 原子修改 | stage CLAIMABLE；fixed deadline start+280 |
| 事件 | ChestAwarded |
| 拒绝码 | WRONG_STATE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | receiptId plus award |

## CHEST_CLAIM

| 项目 | 定义 |
| --- | --- |
| 模块 | ChestController |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | receiptId, selectedSlot |
| 守卫 | settle due award inline once when now >= awardTick before checking CLAIMABLE; deadline remains exclusive；owner ALIVE；range；CLAIMABLE；now<deadline；valid slot |
| 原子修改 | apply prize or duplicate refill；stage CLAIMED |
| 事件 | ChestClaimed |
| 拒绝码 | NOT_OWNER, NOT_ALIVE, EXPIRED, NEED_WEAPON_SLOT, TOO_FAR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | receiptId finalization |

## CHEST_EXPIRE

| 项目 | 定义 |
| --- | --- |
| 模块 | ChestController |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | receiptId |
| 守卫 | CLAIMABLE；now>=deadline |
| 原子修改 | stage EXPIRED；clear visual；queue or send one private message |
| 事件 | ChestExpired |
| 拒绝码 | WRONG_STATE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | receiptId finalization |

## CHEST_MIGRATE

| 项目 | 定义 |
| --- | --- |
| 模块 | ChestController |
| 允许阶段 | INTERMISSION |
| 输入 | roundId |
| 守卫 | pending round；transaction finalized |
| 原子修改 | pick other open region or stay；20tick migration；revision++ |
| 事件 | ChestMigrationStarted |
| 拒绝码 | OCCUPIED |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | roundId migration |

## REPAIR_START

| 项目 | 定义 |
| --- | --- |
| 模块 | WindowService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | windowId |
| 守卫 | ALIVE；sneaking；range2；missing board；no nearby hostile；free repair owner |
| 原子修改 | assign board and owner；progress0 |
| 事件 | RepairStarted |
| 拒绝码 | NOT_ALIVE, TOO_FAR, NO_MISSING_BOARD, REPAIR_BLOCKED, OCCUPIED |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## REPAIR_COMPLETE

| 项目 | 定义 |
| --- | --- |
| 模块 | WindowService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | windowId, revision |
| 守卫 | owner valid；board still missing；progress30 |
| 原子修改 | restore exact block；reward under cap；stats++ |
| 事件 | BoardRepaired |
| 拒绝码 | REPAIR_BLOCKED, STALE_VIEW, TECHNICAL_ERROR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | window revision plus board transition |

## BREAK_BOARD

| 项目 | 定义 |
| --- | --- |
| 模块 | WindowService |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | windowId, mobId |
| 守卫 | one owner；eye distanceSquared<9；20tick progress |
| 原子修改 | remove first existing block；revision++ |
| 事件 | BoardBroken |
| 拒绝码 | INVALID_TARGET, TOO_FAR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | window revision plus board transition |

## RESCUE_START

| 项目 | 定义 |
| --- | --- |
| 模块 | ReviveService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | targetUuid |
| 守卫 | rescuer ALIVE；sneak new attempt；feet sphere<=4；target DOWNED；not tookPositiveDamage；owner empty |
| 原子修改 | cancel repair/reload；assign owner；required30or6；progress starts this tick |
| 事件 | RescueStarted |
| 拒绝码 | NOT_ALIVE, TOO_FAR, OCCUPIED, INVALID_TARGET |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## RESCUE_CANCEL

| 项目 | 定义 |
| --- | --- |
| 模块 | ReviveService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION, TECHNICAL_PAUSE |
| 输入 | attemptId, reason |
| 守卫 | same target generation |
| 原子修改 | release both mappings；progress0；resume bleed same tick if sim advances |
| 事件 | RescueCancelled |
| 拒绝码 | STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | attemptId cancellation |

## RESCUE_COMPLETE

| 项目 | 定义 |
| --- | --- |
| 模块 | ReviveService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | attemptId |
| 守卫 | owner valid；target DOWNED；progress enough |
| 原子修改 | revive at down safe anchor；fullHP；60tick immunity；stats rescuer++；corpse destroy |
| 事件 | PlayerRevived |
| 拒绝码 | INVALID_TARGET, NO_SAFE_POSITION |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | target downGeneration revival |

## BLEED_EXPIRE

| 项目 | 定义 |
| --- | --- |
| 模块 | LifeStateMachine |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | playerUuid, downGeneration |
| 守卫 | DOWNED；no valid owner；remaining0 |
| 原子修改 | DEAD；owned perks retained effects disabled；deaths++；spectator |
| 事件 | PlayerFullyDead |
| 拒绝码 | INVALID_TARGET |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | downGeneration full death |

## ROUND_START

| 项目 | 定义 |
| --- | --- |
| 模块 | RoundController |
| 允许阶段 | COUNTDOWN, INTERMISSION |
| 输入 | nextRound |
| 守卫 | eligible roster；world ready；intermission chest done |
| 原子修改 | clear DEAD perks；online revive；reset repair caps；roundTick0；load schedule |
| 事件 | RoundStarted |
| 拒绝码 | WRONG_STATE, NOT_READY |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | matchId round start |

## SPAWN

| 项目 | 定义 |
| --- | --- |
| 模块 | MobFactory |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | spawnToken |
| 守卫 | due；capacity；valid window or boss site |
| 原子修改 | create configure register；move token PENDING to ALIVE |
| 事件 | MobSpawned |
| 拒绝码 | NO_SAFE_POSITION, TECHNICAL_ERROR |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | spawn token |

## POWERUP_PICKUP

| 项目 | 定义 |
| --- | --- |
| 模块 | PowerupController |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | dropId |
| 守卫 | ALIVE；distance<=1.5；available；not expired |
| 原子修改 | consume drop；apply team ammo or buff；cancel relevant reload |
| 事件 | PowerupPickedUp |
| 拒绝码 | NOT_ALIVE, TOO_FAR, EXPIRED |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | dropId |

## SPECTATOR_TELEPORT

| 项目 | 定义 |
| --- | --- |
| 模块 | UiService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | targetUuid, menuNonce |
| 守卫 | viewer DEAD；target connected ALIVE；safe stand |
| 原子修改 | teleport spectator only |
| 事件 | SpectatorMoved |
| 拒绝码 | INVALID_TARGET, NO_SAFE_POSITION |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## SPECTATOR_SPEED

| 项目 | 定义 |
| --- | --- |
| 模块 | UiService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | speedOption |
| 守卫 | DEAD；index1..4 |
| 原子修改 | set flySpeed .1 .2 .3 .4 |
| 事件 | SpectatorSettingChanged |
| 拒绝码 | WRONG_STATE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | commandId within match |

## TERMINATE

| 项目 | 定义 |
| --- | --- |
| 模块 | TerminalArbiter |
| 允许阶段 | PREPARING, WAITING, COUNTDOWN, ROUND_ACTIVE, INTERMISSION, TECHNICAL_PAUSE |
| 输入 | reason |
| 守卫 | terminal null；priority resolution；before active match only administrative/technical cancellation; never a ranked loss |
| 原子修改 | set terminal once；cancel tasks；cleanup；freeze result |
| 事件 | MatchTerminated |
| 拒绝码 | WRONG_STATE |
| 专用错误文案 | {} |
| 回滚 | restore before-state if precommit; postcommit presentation failure never refunds |
| 幂等 | matchId terminal |

## DO_DOWN

| 项目 | 定义 |
| --- | --- |
| 模块 | LifeStateMachine |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | ownerId, generation |
| 守卫 | legal lethal HP |
| 原子修改 | DOWNED HP1 bleed500 snapshot；cancel actions |
| 事件 | PlayerDowned |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## MOB_DEATH

| 项目 | 定义 |
| --- | --- |
| 模块 | MobController |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | ownerId, generation |
| 守卫 | live generation combat lethal |
| 原子修改 | reserve children before parent removal；record one kill |
| 事件 | MobKilled |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## CHILD_EXPIRE

| 项目 | 定义 |
| --- | --- |
| 模块 | MobController |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | ownerId, generation |
| 守卫 | child now>=end |
| 原子修改 | remove without reward or split |
| 事件 | EntityRemoved |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## REPAIR_CANCEL

| 项目 | 定义 |
| --- | --- |
| 模块 | WindowService |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | ownerId, generation |
| 守卫 | current owner |
| 原子修改 | progress0 owner null |
| 事件 | RepairCancelled |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## BREAK_CANCEL

| 项目 | 定义 |
| --- | --- |
| 模块 | WindowService |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | ownerId, generation |
| 守卫 | breaker dead or invalid reach |
| 原子修改 | breakProgress0 owner null |
| 事件 | BreakCancelled |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## VAULT_BEGIN

| 项目 | 定义 |
| --- | --- |
| 模块 | MobController |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | ownerId, generation |
| 守卫 | all boards absent and destination safe |
| 原子修改 | VAULT timed12 arc |
| 事件 | VaultStarted |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## VAULT_END

| 项目 | 定义 |
| --- | --- |
| 模块 | MobController |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | ownerId, generation |
| 守卫 | 12tick complete and landing safe |
| 原子修改 | INSIDE and normal movement |
| 事件 | VaultCompleted |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## BUFF_EXPIRE

| 项目 | 定义 |
| --- | --- |
| 模块 | PowerupController |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | ownerId, generation |
| 守卫 | now>=endTick |
| 原子修改 | remove effect and update HUD |
| 事件 | BuffExpired |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## DROP_EXPIRE

| 项目 | 定义 |
| --- | --- |
| 模块 | PowerupController |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | ownerId, generation |
| 守卫 | now>=endTick or Boss boundary |
| 原子修改 | remove pickup visual no reward |
| 事件 | DropExpired |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## ROUND_CLEAR

| 项目 | 定义 |
| --- | --- |
| 模块 | RoundController |
| 允许阶段 | ROUND_ACTIVE |
| 输入 | ownerId, generation |
| 守卫 | full predicate and round<30 |
| 原子修改 | stats once；INTERMISSION；request migration |
| 事件 | RoundCleared |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## MIGRATION_COMPLETE

| 项目 | 定义 |
| --- | --- |
| 模块 | ChestController |
| 允许阶段 | INTERMISSION |
| 输入 | ownerId, generation |
| 守卫 | migration due20 |
| 原子修改 | active site target；IDLE；clear round request |
| 事件 | ChestMoved |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## TECH_PAUSE

| 项目 | 定义 |
| --- | --- |
| 模块 | ArenaEventLoop |
| 允许阶段 | ROUND_ACTIVE, INTERMISSION |
| 输入 | ownerId, generation |
| 守卫 | recoverable fault |
| 原子修改 | freeze sim preserve prior state |
| 事件 | MatchPaused |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## TECH_RESUME

| 项目 | 定义 |
| --- | --- |
| 模块 | ArenaEventLoop |
| 允许阶段 | TECHNICAL_PAUSE |
| 输入 | ownerId, generation |
| 守卫 | resources recovered |
| 原子修改 | restore exact previous clocks and input guards |
| 事件 | MatchResumed |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## RESULT_RETURN

| 项目 | 定义 |
| --- | --- |
| 模块 | ArenaManager |
| 允许阶段 | WON, LOST, ABORTED |
| 输入 | ownerId, generation |
| 守卫 | result due or abort |
| 原子修改 | restore players then dispose |
| 事件 | RestoreRequested |
| 拒绝码 | WRONG_STATE, STALE_SESSION |
| 专用错误文案 | {} |
| 回滚 | No repeated state transition; fault during world update escalates technical recovery |
| 幂等 | ownerId generation plus action |

## 拒绝反馈字典

| code | 默认文字键 | 状态变化后可重试 | 拒绝收费 |
| --- | --- | --- | --- |
| OK | none | False | 0 |
| DEFERRED | operation.preparing | False | 0 |
| NOT_READY | operation.invalid_state | True | 0 |
| NO_PERMISSION | operation.no_permission | False | 0 |
| NOT_LEADER | menu.leader_only | False | 0 |
| STALE_SESSION | operation.invalid_state | False | 0 |
| STALE_VIEW | detail.stale_view | True | 0 |
| WRONG_STATE | operation.invalid_state | False | 0 |
| NOT_ALIVE | transaction.alive_only | False | 0 |
| NOT_ACCESSIBLE | operation.invalid_state | False | 0 |
| TOO_FAR | transaction.too_far | True | 0 |
| OCCUPIED | WeaponsChest/InUse | True | 0 |
| COOLDOWN | WeaponCooldownInformation | True | 0 |
| INSUFFICIENT_GOLD | NotEnoughGold | True | 0 |
| NO_TARGETS | transaction.no_targets | True | 0 |
| NO_SAFE_POSITION | transaction.failed | True | 0 |
| INVALID_ITEM | UltimateMachine/HoldingInvalidWeapon | False | 0 |
| NEED_WEAPON_SLOT | detail.select_gun_slot | True | 0 |
| NEED_PERK_SLOT | Shop/Perks/MaxPerks | True | 0 |
| ALREADY_OWNED | Shop/Perks/AlreadyPurchased | False | 0 |
| FULL_AMMO | Shop/Weapon/AlreadyMaxAmmo | False | 0 |
| MAX_LEVEL | UltimateMachine/AlreadyUpgraded | False | 0 |
| POWER_OFF | Shop/Perks/RequiresPower | True | 0 |
| DOWNGRADE | Shop/Armor/Downgrade | False | 0 |
| NOT_OWNER | detail.not_owner | False | 0 |
| EXPIRED | chest.expired | False | 0 |
| NO_RESERVE | none | False | 0 |
| NO_MISSING_BOARD | none | False | 0 |
| REPAIR_BLOCKED | WindowRepairFailed | True | 0 |
| INVALID_TARGET | operation.invalid_state | False | 0 |
| UNSUPPORTED_VERSION | operation.validation_failed | False | 0 |
| CONFIG_ERROR | operation.validation_failed | False | 0 |
| IO_FAILURE | operation.recovery_failed | True | 0 |
| TECHNICAL_ERROR | transaction.failed | False | 0 |


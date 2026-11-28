# 完整类型字段字典

由runtime-models.json生成；类型/初值/唯一写入者/生命周期共同约束实现。nullable为false时不得用null逃避初始化。

## CommandEnvelope

Owner：ArenaEventLoop；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| commandId | uuid | new UUID | False | unique |
| matchId | uuid | bound arena | False | server supplied |
| arenaGeneration | long | current | False | nonnegative |
| actor | uuid? | null | True | system only may be null |
| connectionGeneration | long? | null | True | required for player command |
| inputSequence | long | assigned | False | strictly increasing per server input |
| receivedServiceTick | long | current | False | nonnegative |
| action | Action | parsed | False | operations registry only |
| payload | object | validated | False | per action contract |
| expectedObjectRevision | long? | null | True | revalidate before commit |

## ArenaSession

Owner：ArenaEventLoop；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| matchId | uuid | new UUID | False | never reused |
| arenaId | id | configured | False | registered arena |
| generation | long | 1 | False | increment on teardown |
| profileRevision | string | manifest hash | False | immutable |
| state | ArenaState | PREPARING | False | state machine |
| pausedState | ArenaState? | null | True | only during technical pause |
| stateAge | long | 0 | False | reset on state transition |
| simulationTick | long | 0 | False | active or intermission only |
| roundTick | long | 0 | False | active round only |
| round | int | 0 | False | 0 before start then1..30 |
| difficulty | Difficulty | normal | False | locked at countdown |
| roster | map<uuid,PlayerSession> | empty | False | max4 seats |
| seedStreams | map<id,RngState> | derived | False | independent named streams |
| openedRegions | set<id> | alley | False | monotone per match |
| powerOn | boolean | false | False | monotone per match |
| wrathPurchases | int | 0 | False | successful purchase count |
| teamMachineReadyTick | long | 0 | False | success plus20 |
| pendingRoundStart | boolean | false | False | only intermission |
| terminal | TerminalRecord? | null | True | set once |
| resources | ResourceRegistry | empty | False | match owned |

## PlayerSession

Owner：LifeStateMachine；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| uuid | uuid | joining player | False | immutable |
| restoreId | uuid | new ingress | False | references durable original snapshot |
| connectionGeneration | long | 1 | False | increment each join |
| seat | int | lowest free | False | 0..3 retained on temporary quit |
| present | boolean | true | False | false after permanent leave |
| rejoinEligible | boolean | true | False | false after permanent leave |
| connected | boolean | true | False | network state independent of life |
| life | LifeState | ALIVE | False | WAITING separate arena gate |
| wallet | long | 0 | False | nonnegative |
| loadout | Loadout | initial at R1 | False | never vanilla inventory authority |
| ownedPerks | list<id> | empty | False | unique max3 |
| effectivePerks | set<id> | empty | False | empty while DEAD |
| hp | double | 20 | False | clamp0..maxHp |
| maxHp | double | 20 | False | 20 or30 derived |
| lastDamageTick | long | 0 | False | positive applied only |
| damageReadyTick | long | 0 | False | last hit plus10 |
| immunityEnd | long | 0 | False | exclusive |
| downGeneration | long | 0 | False | increment per down |
| downAnchor | Pose? | null | True | immutable during down |
| downTick | long? | null | True | first down tick |
| bleedRemaining | int | 0 | False | set500 when down |
| rescueOwner | uuid? | null | True | one owner |
| lastSafe | Pose | spawn | False | validated floor |
| locale | Locale | config default | False | zh_cn/en_us |
| stats | PlayerStats | zero | False | per match |

## Loadout

Owner：WeaponService；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| melee | WeaponInstance | knife0 | False | slot0 |
| guns | list<WeaponInstance?> | pistol0 null null | False | slots1..3 |
| selectedSlot | int | 0 | False | 0..8 |
| armor | list<ItemSnapshot?> | four null | False | boots legs chest helmet fixed |
| perkSlots | list<id?> | three null | False | slots6..8 |
| revision | long | 0 | False | increment on authoritative change |

## WeaponInstance

Owner：WeaponService；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| instanceId | long | allocated | False | positive arena unique |
| definitionId | id | selected | False | 13 formal families only |
| level | int | 0 | False | contiguous valid definition level |
| clip | int? | capacity | True | null for melee |
| reserve | int? | capacity | True | null for melee |
| nextAttackTick | long | 0 | False | persists on switch |
| reloadEndTick | long? | null | True | complete before same tick fire |
| reloadGeneration | long | 0 | False | increment on cancel |
| skillReadyTick | long | 0 | False | Puncher independent |
| burstGeneration | long | 0 | False | cancel unlaunched child shots |

## RescueAttempt

Owner：ReviveService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| target | uuid | requested | False | DOWNED |
| owner | uuid | accepted | False | connected ALIVE |
| targetDownGeneration | long | snapshot | False | must match |
| startedTick | long | current | False | first progress counts this tick |
| inputSequence | long | accepted | False | tie order |
| requiredTicks | int | 30 | False | 6 if owner FastRevive at start |
| progress | int | 0 | False | 0..requiredTicks |
| cancelReason | ReasonCode? | null | True | reset releases both mappings |

## MobState

Owner：MobController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | long | allocated | False | positive |
| familyId | id | from token | False | compiled family |
| origin | MobOrigin | PRIMARY | False | PRIMARY or CHILD |
| parentId | long? | null | True | required for child |
| spawnTick | long | current | False | first melee plus10 |
| spawnRound | int | current | False | 1..30 |
| spawnWave | int | token | False | positive |
| visualId | id | resolved | False | 24 variants |
| hp | double | resolved | False | 0..maxHp |
| maxHp | double | resolved | False | difficulty applied once |
| armor | double | resolved | False | 0..20 effective clamp |
| movement | double | resolved | False | difficulty once |
| windowId | id? | null | True | normal primary window |
| windowPhase | WindowPhase | APPROACH | False | boss starts INSIDE |
| target | uuid? | null | True | only online ALIVE |
| attackReadyTick | long | spawn plus10 | False | ordinary interval10 |
| skill | SkillState | READY | False | action lock |
| statusEffects | map<StatusKind,StatusState> | empty | False | one per kind |
| stuckStartTick | long | spawnTick | False | reset only real progress |
| recoveries | int | 0 | False | nonnegative diagnostic count; no lifetime abort threshold |
| lifetimeEnd | long? | null | True | child spawn plus600 |
| removedReason | RemovalReason? | null | True | set once |
| nextTargetTick | long | spawnTick | False | retarget20; invalid target replaced immediately |
| nextPathTick | long | spawnTick | False | normal10/off-path15; topology revision invalidates |
| navigationRevision | long? | null | True | last applied topology revision, never display revision |
| progressFeet | Vec3 | actual spawned feet | False | reference displacement squared>=0.0625 resets watchdog |
| progressDamageTick | long | spawnTick | False | last own positive dealt/received damage; zero hits do not update |
| recoveryDueTick | long? | null | True | 600 no progress then repath plus20; cleared on actual progress |
| nextVaultRetryTick | long? | null | True | VAULT_PENDING retry every20; does not exempt watchdog |
| vaultStep | int | 0 | False | 1..12 controlled steps; terminal landing physically applied |
| nativeWidth | double | actual controlled native entity width | False | finite positive; never guessed; current collision adapter remains geometry authority |
| nativeHeight | double | actual controlled native entity length | False | finite positive; after baby/size setters; full-body placement validation |

## SpawnToken

Owner：RoundController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | long | allocated | False | one per quota entity |
| round | int | definition | False | 1..30 |
| wave | int | definition | False | positive |
| mobId | id | quota | False | known family |
| visualId | id | resolved | False | known variant |
| origin | MobOrigin | PRIMARY | False | child separate pool |
| status | SpawnStatus | UNRELEASED | False | never loses token |
| plannedAt | long | wave tick | False | round clock |
| retryAt | long | plannedAt | False | simulation clock after release |
| retryCount | int | 0 | False | spawn exceptions only max10 |
| reserved | boolean | false | False | capacity accounted before create |
| parentId | long? | null | True | child linkage |
| logicalMobId | long? | null | True | reserved positive logical ID retained across precommit failures; released only on commit/cancel |
| preferredWindowId | id? | null | True | first nonempty eligible draw retained across retries; null for boss/child |
| parentAnchor | Vec3? | null | True | required captured parent feet for CHILD; not replaced by preferred offset; null for PRIMARY |

## ProjectileState

Owner：ProjectileService；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | long | allocated | False | unique |
| shotId | long | source | False | dedupe |
| owner | uuid? | null | True | player or emitterId |
| emitterId | long? | null | True | mob source |
| position | Vec3 | origin | False | finite |
| velocity | Vec3 | definition | False | finite |
| radius | double | definition | False | nonnegative |
| travelled | double | 0 | False | nonnegative |
| range | double | definition | False | positive |
| spawnTick | long | current | False | simulation clock |
| endTick | long | bounded | False | exclusive expiry |
| damageSnapshot | DamageIntent | captured | False | no live item lookup |
| hitIds | set<long> | empty | False | once per target |
| generation | long | 1 | False | invalidate on terminal |

## StatusState

Owner：StatusService；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| kind | StatusKind | applied | False | fire poison slow stun |
| sourcePlayer | uuid? | null | True | updated on refresh |
| sourceShot | long? | null | True | attribution |
| appliedTick | long | current | False | first application |
| endTick | long | current plus duration | False | refresh maximum |
| nextPulse | long? | null | True | DoT only |
| interval | int? | null | True | 20 for fire poison |
| magnitude | double | definition | False | HP or multiplier |
| generation | long | 1 | False | cancel on death |

## DamageIntent

Owner：DamageService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| intentId | uuid | new UUID | False | dedupe |
| sourcePlayer | uuid? | null | True | mode provenance |
| emitterId | long? | null | True | mob attack origin |
| shotId | long? | null | True | projectile family |
| pelletIndex | int | 0 | False | per pellet |
| targetId | string | requested | False | validated registry |
| rawHp | double | definition | False | finite nonnegative |
| kind | DamageKind | DIRECT | False | enum |
| hitPoint | Vec3 | collision | False | finite |
| headshot | boolean | false | False | actual box only |
| goldEligible | boolean | false | False | only direct weapon |
| sourceTick | long | current | False | replay attribution |

## ChestTransaction

Owner：ChestController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| receiptId | uuid | commit | False | unique |
| actor | uuid | buyer | False | only claimant |
| siteId | id | current site | False | immutable during roll |
| round | int | current | False | origin round |
| prizeId | id | selected once | False | eight prize IDs |
| debit | long | 1000 | False | once |
| stage | ChestStage | ROLLING | False | exclusive stages |
| startedTick | long | current | False | roll t0 |
| awardTick | long | start plus80 | False | fixed |
| deadlineTick | long | award plus200 | False | exclusive |
| seedDraw | long | recorded | False | no reroll |
| finalizedTick | long? | null | True | claim or expire |
| messageState | MessageState | NONE | False | queued delivered discarded |

## ChestController

Owner：ChestController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| activeSite | id | hotel | False | five valid sites |
| transaction | ChestTransaction? | null | True | at most one |
| pendingMigrationRound | int? | null | True | nonterminal clear |
| stage | ChestControllerStage | IDLE | False | idle rolling claimable migrating |
| migrationTarget | id? | null | True | other open region or stay |
| migrationEnd | long? | null | True | start plus20 |
| revision | long | 0 | False | changes on transitions |

## WindowState

Owner：WindowService；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | id | definition | False | thirty windows |
| presentBoards | bitset | all set | False | exact count |
| breakOwner | long? | null | True | one mob |
| breakProgress | int | 0 | False | 0..19 |
| repairOwner | uuid? | null | True | one player |
| repairBoard | int? | null | True | lowest missing in sorted list |
| repairProgress | int | 0 | False | 0..29 |
| revision | long | 0 | False | each committed block update |

## PowerupDrop

Owner：PowerupController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | long | allocated | False | unique |
| kind | PowerupKind | selected | False | three types |
| position | Vec3 | death plusY.7 | False | safe clamp |
| round | int | current | False | drop allowance once |
| spawnTick | long | current | False | simulation |
| blinkAt | long | spawn plus1000 | False | interval5 |
| endTick | long | spawn plus1200 | False | exclusive |
| claimedBy | uuid? | null | True | first accepted |
| stage | DropStage | AVAILABLE | False | claimed expired destroyed |

## TeamBuff

Owner：PowerupController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| kind | PowerupKind | pickup | False | insta_kill or double_gold |
| startedTick | long | current | False | simulation |
| duration | int | definition | False | 200 or600 |
| endTick | long | current plus duration | False | refresh not multiply |
| sourcePickupId | long | drop | False | once |

## CorpseState

Owner：CorpseService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| owner | uuid | down player | False | one per downGeneration |
| downGeneration | long | snapshot | False | must match |
| pose | Pose | down plusY.05 | False | immutable |
| profile | SkinSnapshot | player | False | actual textures |
| held | ItemSnapshot? | null | True | snapshot |
| armor | list<ItemSnapshot?> | four | False | immutable |
| fakeUuid | uuid | allocated | False | not real player UUID |
| logicalId | long | allocated | False | packet mapping external |

## ViewerState

Owner：UiService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| uuid | uuid | viewer | False | online |
| connectionGeneration | long | current | False | reset on rejoin |
| world | WorldRef | current | False | same match |
| visibleIds | map<long,int> | empty | False | logical to packet ID |
| virtualBlocks | map<BlockPos,VirtualBlockRef> | empty | False | reference counted |
| fakeTabEntries | set<uuid> | empty | False | never include real UUID |
| uiRevisions | map<id,long> | empty | False | per object |
| actionbar | string | empty | False | one final string |
| titlePriority | int | 0 | False | terminal highest |
| scoreboardHandle | string? | null | True | self-owned |
| bossbarId | int? | null | True | one fake Wither |

## VirtualBlockRef

Owner：PacketAdapter；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| position | BlockPos | chosen | False | viewer world |
| users | set<long> | empty | False | logical corpse IDs |
| sentState | BlockState | virtual bed | False | head or foot |
| worldGeneration | long | current | False | restore live world on final release |

## Receipt

Owner：TransactionService；持久化类别：journal。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | uuid | commandId | False | idempotent |
| actor | uuid | buyer | False | current roster |
| objectId | id | requested | False | registry |
| debit | long | price | False | nonnegative |
| refund | long | 0 | False | at most debit |
| beforeRevision | long | observed | False | plan base |
| afterRevision | long | committed | False | greater on success |
| committedTick | long | current | False | simulation |
| effectIds | list<uuid> | created | False | never replay business |
| presentationPending | boolean | true | False | does not affect commitment |

## PlayerStats

Owner：StatsService；持久化类别：result。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| zombiesKilled | long | 0 | False | combat attribution only |
| roundsSurvived | long | 0 | False | max30 per match |
| doorsOpened | long | 0 | False | paid unlock |
| windowsRepaired | long | 0 | False | boards not windows |
| teammatesRevived | long | 0 | False | manual rescue only |
| deaths | long | 0 | False | fully dead transitions |
| timeSurvivedTicks | long | 0 | False | connected active or intermission |

## RestoreRecord

Owner：PlayerRestoreStore；持久化类别：critical。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| restoreId | uuid | new ingress | False | stable per protected stay |
| playerUuid | uuid | joining | False | immutable |
| matchId | uuid | reserved | False | arena binding |
| schemaVersion | int | 1 | False | reject unknown |
| stage | RestoreStage | SNAPSHOT_PREPARING | False | monotonic |
| original | PlayerSnapshot | captured | False | never overwrite with game items |
| payloadSha256 | string | computed | False | 64hex |
| lastDurableSequence | long | 0 | False | monotone |
| playerDataSaved | boolean | false | False | before RESTORED mark |
| releasedAtUtc | string? | null | True | only fully released |

## TerminalRecord

Owner：TerminalArbiter；持久化类别：critical。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| resultId | uuid | matchId | False | unique |
| outcome | Outcome | resolved | False | WON LOST ABORTED |
| reason | TerminalReason | resolved | False | priority fixed |
| simulationTick | long | current | False | frozen |
| serviceTick | long | current | False | result return clock |
| ranked | boolean | true | False | false debug/aborted |
| profileRevision | string | current | False | immutable |
| rosterResults | map<uuid,PlayerStats> | snapshot | False | no later mutation |
| completedAtUtc | string | current | False | ISO8601 |

## RngState

Owner：ArenaEventLoop；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| stream | id | derived | False | spawn chestPrize chestMove powerup spread visual |
| state64 | long | derived | False | unsigned bitpattern serialized hex |
| drawCount | long | 0 | False | monotonic |
| algorithm | string | splitmix64-v1 | False | fixed algorithm |

## ResourceRegistry

Owner：ArenaSession；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| serverEntities | set<long> | empty | False | only own handles |
| packetEntities | set<long> | empty | False | viewer mappings |
| taskTokens | set<uuid> | empty | False | generation scoped |
| chunkLocks | set<string> | empty | False | world UUID plus x z |
| worldDirectory | string | managed | False | manifest validated |
| pendingIo | set<uuid> | empty | False | bounded |
| closed | boolean | false | False | idempotent cleanup |

## Vec3

Owner：ValueFactory；持久化类别：value。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| x | double | 0 | False | finite |
| y | double | 0 | False | finite |
| z | double | 0 | False | finite |

## BlockPos

Owner：ValueFactory；持久化类别：value。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| x | int | floor x | False | integer |
| y | int | floor y | False | integer |
| z | int | floor z | False | integer |

## Pose

Owner：ValueFactory；持久化类别：value。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| world | WorldRef | source | False | same arena |
| feet | Vec3 | source | False | finite |
| yaw | double | source | False | -180 inclusive to180 exclusive |
| pitch | double | source | False | -90..90 |

## WorldRef

Owner：WorldTemplateService；持久化类别：value。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| worldUuid | uuid | loaded | False | unique |
| matchId | uuid | owner | False | immutable |
| generation | long | current | False | reject stale |

## BlockState

Owner：WorldAdapter；持久化类别：value。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| legacyId | int | template | False | valid1.8 material |
| data | int | template | False | 0..15 |
| nbt | base64? | null | True | full tile entity when present |

## ItemSnapshot

Owner：WorldAdapter；持久化类别：critical。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| materialName | string | source | False | 1.8 enum |
| legacyId | int | source | False | nonnegative |
| data | int | source | False | legacy subtype |
| amount | int | source | False | valid item count |
| damage | int | source | False | durability |
| nbt | base64 | source | False | full serialized NBT |
| sha256 | string | computed | False | 64hex |

## SkinSnapshot

Owner：PacketAdapter；持久化类别：value。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| profileName | string | source | False | actual player |
| textureValue | string? | null | True | copy actual profile property |
| textureSignature | string? | null | True | copy actual signature |
| sourceUuid | uuid | player | False | never authenticate externally |

## PlayerSnapshot

Owner：PlayerRestoreStore；持久化类别：critical。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| inventory | list<ItemSnapshot?> | captured | False | 36 slots |
| armor | list<ItemSnapshot?> | captured | False | four slots |
| heldSlot | int | captured | False | 0..8 |
| hp | double | captured | False | nonnegative |
| maxHp | double | captured | False | positive |
| food | int | captured | False | 0..20 |
| saturation | double | captured | False | nonnegative |
| exp | double | captured | False | 0..1 |
| level | int | captured | False | nonnegative |
| totalExp | int | captured | False | nonnegative |
| potions | list<PotionSnapshot> | captured | False | exact duration amplifier flags |
| gamemode | GameMode | captured | False | 1.8 enum |
| allowFlight | boolean | captured | False | restore before flying |
| flying | boolean | captured | False | legal with allowFlight |
| flySpeed | double | captured | False | platform range |
| walkSpeed | double | captured | False | platform range |
| location | Pose | captured | False | safe restore or lobby |
| fireTicks | int | captured | False | exact signed platform int; native nonburning cooldown may be negative |
| fallDistance | double | captured | False | finite |
| absorption | double | captured | False | restore external original |
| scoreboard | ScoreboardSnapshot | captured | False | runtime handle plus reconstructible snapshot |
| hiddenByPlugin | set<uuid> | empty | False | only reverse own hide |
| restoreId | uuid | created | False | bind file ownership |
| attributesNbt | base64 | captured | False | complete fixed-version native attribute map, including base values and modifiers; restore without duplicate potion modifiers |
| attributesSha256 | string | captured | False | SHA256 of decoded attribute snapshot bytes |
| exhaustion | double | captured | False | finite nonnegative original hunger exhaustion; restore independently of food/saturation |
| healthScaled | boolean | captured | False | original Bukkit display scaling toggle; independent of native maxHP |
| healthScale | double | captured | False | finite positive original Bukkit display scale; restore scale then original toggle |
| remainingAir | int | captured | False | exact signed native air ticks; drowning countdown may be negative |
| maximumAir | int | captured | False | nonnegative original maximum air; restore before remainingAir |
| noDamageTicks | int | captured | False | nonnegative original native damage cooldown; distinct from arena immunity |
| maximumNoDamageTicks | int | captured | False | nonnegative original native damage window; restore before noDamageTicks |
| lastDamage | double | captured | False | finite nonnegative original native last damage used by damage window |
| invulnerableTicks | int | captured | False | exact signed native EntityPlayer counter; decremented unconditionally and may be negative; separate from noDamageTicks and arena immunity |
| velocity | Vec3 | captured | False | finite original native motion; restore after protected teleport; do not leave arena knockback on returned player |

## PotionSnapshot

Owner：PlayerRestoreStore；持久化类别：critical。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| type | string | captured | False | 1.8 enum |
| amplifier | int | captured | False | nonnegative |
| durationTicks | int | captured | False | nonnegative |
| ambient | boolean | captured | False | exact |
| particles | boolean | captured | False | exact if platform supports |

## ScoreboardSnapshot

Owner：PlayerRestoreStore；持久化类别：critical。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| originalHandleId | string? | null | True | runtime only |
| objectives | list<object> | captured | False | name, exact registered criteria, display name, integer/hearts render mode; no fallback to dummy |
| scores | list<object> | captured | False | only existing entry/objective pairs; signed integer and trigger Locked flag; support readonly criteria |
| teams | list<object> | captured | False | name/display/prefix/suffix, friendly flags, name/death visibility, color and unique membership |
| externalOwner | string? | null | True | integration hint not authority |
| displaySlots | list<id?> | captured | False | exactly 19 native slots; null is empty; an objective can occupy multiple slots |

## SkillState

Owner：SkillController；持久化类别：diagnostic。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| phase | SkillPhase | READY | False | exclusive |
| skillId | id | definition | False | known type |
| startedTick | long? | null | True | windup start |
| nextEmitTick | long? | null | True | burst schedule |
| emitted | int | 0 | False | 0..count |
| cooldownEnd | long | 0 | False | last emission or cancel plus duration |
| target | uuid? | null | True | current snapshot |
| generation | long | 1 | False | invalidate on parent death |

## PresentationBatch

Owner：UiService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| viewer | uuid | destination | False | same arena |
| connectionGeneration | long | current | False | drop stale |
| matchId | uuid | current | False | listener isolation |
| revision | long | current | False | render read view |
| commands | list<PresentationCommand> | empty | False | ordered |
| dedupeKeys | set<string> | empty | False | one event output |

## PresentationCommand

Owner：UiService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| kind | PresentationKind | resolved | False | packet intent not raw packet |
| objectId | string | logical | False | registered mapping |
| payload | object | typed | False | factory contract |
| priority | int | resolved | False | budget precedence |
| costParticles | int | 0 | False | actual count |
| costPackets | int | 1 | False | positive |
| costSounds | int | 0 | False | 0or1 |

## TaskToken

Owner：ArenaEventLoop；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | uuid | new UUID | False | unique |
| matchId | uuid | arena | False | bound |
| arenaGeneration | long | current | False | must match |
| ownerId | string | logical | False | resource owner |
| ownerGeneration | long | current | False | must match |
| clock | ClockType | SIMULATION | False | explicit |
| dueTick | long | scheduled | False | nonnegative |
| action | Action | system | False | registry whitelist |

## EnemyProjectileState

Owner：EnemyCombatService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| id | long | next positive sequence | False | never reused within match |
| matchId | uuid | spawn plan | False | must remain same match |
| arenaGeneration | long | current arena generation | False | invalidated on terminal |
| sourceId | long | emitter logical ID | False | emitter death does not cancel flight |
| familyId | id | emitter family | False | frozen |
| bornTick | long | emission tick | False | lifetime begins this tick |
| endTick | long | bornTick+100 | False | exclusive; no impact on expiry |
| position | Vec3 | actual emitter eye | False | updated only after swept segment |
| velocity | Vec3 | aim*speed | False | move first then subtract gravity |
| radius | double | 0.15 | False | precise sphere/AABB collision |
| rawHp | double | skill damage*difficulty | False | no round growth; never reread emitter |
| blastRadius | double | skill definition | False | 0 means direct only |
| gravity | double | skill definition | False | nonnegative; fixed |
| fireTicks | int | skill definition | False | positive applied hit and ALIVE target only |

## PlayerCombatFire

Owner：EnemyCombatService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| playerId | uuid | positive hit target | False | actual original roster object |
| sourceId | long | latest positive ignition source | False | may refer to removed emitter |
| downGeneration | long | target current generation | False | mismatch clears |
| reviveEpoch | long | target current immunity end | False | revival mismatch clears |
| endTick | long | appliedTick+duration | False | refresh max, tail pulse inclusive |
| nextPulseTick | long | appliedTick+20 | False | refresh never postpones; rejected pulse consumed |

## EnemyDamageEvent

Owner：EnemyCombatService；持久化类别：transient。

| 字段 | 类型 | 初值/初始化来源 | 可空 | 不变量 |
| --- | --- | --- | --- | --- |
| matchId | uuid | owner match | False | event dedupe includes match and stream kind |
| sequence | long | next positive event sequence | False | only committed positive damage |
| tick | long | actual simulated damage tick | False | not backdated service time |
| sourceId | long | emitter logical ID | False | not Bukkit entity ID |
| playerId | uuid | target UUID | False | original roster |
| kind | string | MELEE/PROJECTILE/BLAST/FIRE | False | closed four-value set |
| rawHp | double | frozen attack input | False | positive finite |
| appliedHp | double | actual LifeStateMachine result | False | positive and<=HP before |
| remainingHp | double | postcommit player HP | False | nonnegative |
| life | LifeState | postcommit life | False | ALIVE or DOWNED |


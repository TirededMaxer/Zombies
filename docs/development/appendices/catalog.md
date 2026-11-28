# 完整数值与坐标附录

本附录由采用JSON生成。数值表与完整参数链接共同构成规范，完整参数中的运行契约不可因表格省略而忽略。研究证据字段不当作额外运行功能。

## 所有武器等级

[完整参数 weapon-runtime-adopted](../../implementation-kit/working-profile/data/weapon-runtime-adopted.json)

资料字段reserve_capacity采用总弹药容量；实际备用容量为总容量减弹匣容量。

| 武器 | level | HP每弹或片 | 弹匣 | 总弹药容量 | 射击tick | 装填tick | 升级价 | 击退技能tick |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| blow_dart | 0 | 10.0 | 10 | 100 | 10 | 60 | 0 | — |
| blow_dart | 1 | 10.0 | 10 | 150 | 6 | 36 | 1500 | — |
| elder_gun | 0 | 15 | 4 | 60 | 18 | 40 | 0 | — |
| elder_gun | 1 | 20 | 4 | 100 | 16 | 40 | 1500 | — |
| flamethrower | 0 | 2 | 50 | 350 | 2 | 60 | 0 | — |
| flamethrower | 1 | 2 | 50 | 500 | 2 | 36 | 1500 | — |
| gold_digger | 0 | 6 | 7 | 70 | 10 | 30 | 0 | — |
| gold_digger | 1 | 8 | 10 | 100 | 10 | 28 | 1500 | — |
| gold_digger | 2 | 10 | 13 | 130 | 8 | 26 | 1500 | — |
| gold_digger | 3 | 12 | 16 | 160 | 6 | 24 | 1500 | — |
| gold_digger | 4 | 15 | 20 | 200 | 6 | 22 | 1500 | — |
| gold_digger | 5 | 20 | 25 | 250 | 4 | 20 | 1500 | — |
| knife | 0 | 4 | — | — | 10 | 0 | 0 | — |
| knife | 1 | 4 | — | — | 10 | 0 | 1500 | — |
| pistol | 0 | 6.0 | 10 | 300 | 10 | 30 | 0 | — |
| pistol | 1 | 6.0 | 14 | 448 | 8 | 20 | 1500 | — |
| rifle | 0 | 6 | 32 | 288 | 4 | 30 | 0 | — |
| rifle | 1 | 8 | 35 | 315 | 4 | 20 | 1500 | — |
| rocket_launcher | 0 | 13.0 | 4 | 20 | 40 | 60 | 0 | — |
| rocket_launcher | 1 | 18.0 | 4 | 32 | 30 | 40 | 1500 | — |
| shotgun | 0 | 4.5 | 5 | 65 | 28 | 30 | 0 | — |
| shotgun | 1 | 4.5 | 5 | 80 | 20 | 20 | 1500 | — |
| sniper | 0 | 30 | 4 | 40 | 20 | 40 | 0 | — |
| sniper | 1 | 40 | 5 | 60 | 20 | 30 | 1500 | — |
| the_puncher | 0 | 5 | — | — | 10 | 0 | 0 | 100 |
| the_puncher | 1 | 5 | — | — | 10 | 0 | 1500 | 60 |
| zombie_soaker | 0 | 5 | 32 | 256 | 4 | 30 | 0 | — |
| zombie_soaker | 1 | 8 | 32 | 320 | 4 | 20 | 1500 | — |
| zombie_zapper | 0 | 12 | 10 | 100 | 10 | 40 | 0 | — |
| zombie_zapper | 1 | 18 | 10 | 120 | 10 | 30 | 1500 | — |

| 武器 | 射程 | 弹片 | 散布度 | 穿透目标 | 爆头倍数 | 命中金币 |
| --- | --- | --- | --- | --- | --- | --- |
| blow_dart | 48 | 1 | 0 | 1 | 1.5 | 20 |
| elder_gun | 48 | 1 | 0 | 5 | 1.5 | 20 |
| flamethrower | 8 | 1 | 10 | 1 | 1 | 4 |
| gold_digger | 48 | 1 | 0 | 1 | 1.5 | 10 |
| knife | 3 | 1 | 0 | 1 | 1 | 10 |
| pistol | 48 | 1 | 0 | 1 | 1.5 | 10 |
| rifle | 48 | 1 | 0 | 1 | 1.5 | 7 |
| rocket_launcher | 40 | 1 | 0 | 1 | 1 | 20 |
| shotgun | 12 | 8 | 6 | 1 | 1.5 | 8 |
| sniper | 64 | 1 | 0 | 5 | 1.5 | 30 |
| the_puncher | 3 | 1 | 0 | 1 | 1 | 10 |
| zombie_soaker | 48 | 1 | 0 | 1 | 1.5 | 5 |
| zombie_zapper | 48 | 1 | 0 | 1 | 1.5 | 15 |

### 武器逐项特殊参数

#### blow_dart


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "poison_hp_per_tick": 1,
  "poison_interval_ticks": 20,
  "poison_duration_ticks": 60,
  "poison_stack": "refresh, no stacking; may kill; no additional gold",
  "slow_multiplier": 0.75,
  "slow_ticks": 40,
  "boss_status_immune": true
}
```

#### elder_gun


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 5,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "stun_ticks": 20,
  "stun_refresh": "max remaining,20; bosses immune",
  "beam_radius": 0.12
}
```

#### flamethrower


```json
{
  "range_blocks": 8,
  "pellets": 1,
  "cone_degrees": 10,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "fire_ticks": 40,
  "fire_damage_hp": 1,
  "fire_damage_interval_ticks": 20,
  "fire_family_multiplier": 0.5
}
```

#### gold_digger


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true
}
```

#### knife


```json
{
  "range_blocks": 3,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.35,
  "knockback_vertical": 0.2,
  "upgraded_same_effects": true,
  "undead_bonus_at_level1": 5,
  "bonus_origin": "Smite II +2.5HP per level on undead, custom handler once; no vanilla second hit",
  "material": "IRON_SWORD"
}
```

#### pistol


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "ultimate_burst": {
    "shots": 2,
    "offset_ticks": [
      0,
      1
    ],
    "ammo_each": 1,
    "one_remaining": "fire1 only",
    "damage_each": 6,
    "break_on_down": true
  }
}
```

#### rifle


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true
}
```

#### rocket_launcher


```json
{
  "range_blocks": 40,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "flight_blocks_per_tick": 1.0,
  "gravity": 0,
  "blast_radius": 3,
  "blast_falloff": "linear max(0,1-distance/3); direct target receives level damage once without an additional blast stack",
  "blast_los": true,
  "terrain_damage": false,
  "explode_on_expiry": false,
  "flight_max_ticks": 80
}
```

#### shotgun


```json
{
  "range_blocks": 12,
  "pellets": 8,
  "cone_degrees": 6,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.025,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true
}
```

#### sniper


```json
{
  "range_blocks": 64,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 5,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true
}
```

#### the_puncher


```json
{
  "range_blocks": 3,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.3,
  "knockback_vertical": 0.2,
  "upgraded_same_effects": true,
  "targets_by_level": [
    3,
    5
  ],
  "skill_horizontal": 1.4,
  "skill_vertical": 0.45,
  "selection": "nearest hostile to player feet; distance then entity ID; cone-free sphere",
  "normal_hit": "single target5HP every10ticks; area knockback skill on first valid melee hit when separate cooldown ready"
}
```

#### zombie_soaker


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "fire_family_multiplier": 3,
  "fire_family": [
    "Fire Zombie",
    "Magma Zombie",
    "Magma Cube",
    "Blaze",
    "Inferno"
  ],
  "source_conflict": "3x chosen from visible historical lore, not inferred from3/4block recognizer token"
}
```

#### zombie_zapper


```json
{
  "range_blocks": 48,
  "pellets": 1,
  "cone_degrees": 0,
  "penetration_targets": 1,
  "penetration_damage_multiplier": 1,
  "headshot_multiplier": 1.5,
  "headshot_bypass_armor": true,
  "projectile_radius": 0.05,
  "knockback_horizontal": 0.12,
  "knockback_vertical": 0.05,
  "upgraded_same_effects": true,
  "chain_radius": 5,
  "chain_extra_targets": 5,
  "chain_damage_multiplier": 0.5,
  "chain_headshot": false,
  "chain_recursive": false,
  "chain_dedupe": "direct target excluded; sort distance then ID; walls block secondary chain"
}
```

## 全部逐波配额

[完整参数 wave-design](../../implementation-kit/working-profile/data/wave-design.json)

以下的三难度配额是已授权的项目配置，运行时不重新随机分配怪种。tick从该回合开始计，配额中的Boss计入主怪。

### normal

[完整参数 rounds-designed-normal](../../implementation-kit/working-profile/data/rounds-designed-normal.json)

| 回合 | wave | 开始tick | 主怪数 | 怪种配额 | 外观映射 |
| --- | --- | --- | --- | --- | --- |
| 1 | 1 | 200 | 4 | {"Zombie":4} | {"Zombie":"mob_visual_01"} |
| 1 | 2 | 400 | 4 | {"Zombie":4} | {"Zombie":"mob_visual_01"} |
| 2 | 1 | 200 | 5 | {"Zombie":4,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 2 | 2 | 400 | 5 | {"Zombie":4,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 1 | 200 | 5 | {"Zombie":4,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 2 | 400 | 4 | {"Zombie":3,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 3 | 700 | 3 | {"Zombie":2,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 4 | 1 | 200 | 6 | {"Zombie":5,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 4 | 2 | 400 | 4 | {"Zombie":3,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 4 | 3 | 700 | 4 | {"Zombie":3,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 5 | 1 | 200 | 6 | {"Zombie":4,"Zombie Wolf":1,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 5 | 2 | 440 | 5 | {"Zombie":3,"Zombie Wolf":1,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 5 | 3 | 740 | 7 | {"Zombie":4,"Zombie Wolf":1,"Lil Bombie":2} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 6 | 1 | 200 | 6 | {"Zombie":4,"Pig Zombie":1,"Zombie Wolf":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 6 | 2 | 440 | 6 | {"Zombie":4,"Pig Zombie":1,"Zombie Wolf":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 6 | 3 | 880 | 6 | {"Zombie":4,"Pig Zombie":1,"Zombie Wolf":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 7 | 1 | 200 | 6 | {"Zombie":4,"Pig Zombie":1,"Empowered Zombie":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 7 | 2 | 500 | 5 | {"Zombie":3,"Pig Zombie":1,"Empowered Zombie":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 7 | 3 | 940 | 5 | {"Zombie":3,"Pig Zombie":1,"Empowered Zombie":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 8 | 1 | 200 | 7 | {"Zombie":4,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 8 | 2 | 500 | 7 | {"Zombie":4,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 8 | 3 | 1000 | 6 | {"Zombie":4,"Empowered Zombie":1,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 9 | 1 | 200 | 10 | {"Zombie":8,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 9 | 2 | 440 | 8 | {"Zombie":6,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 9 | 3 | 760 | 8 | {"Zombie":6,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 10 | 1 | 200 | 8 | {"Zombie":4,"Pig Zombie":1,"Zombie Wolf":1,"Lil Bombie":2} | {"Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 2 | 480 | 9 | {"Zombie":4,"Pig Zombie":2,"Zombie Wolf":1,"Lil Bombie":2} | {"Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 3 | 900 | 9 | {"Bombie":1,"Zombie":4,"Pig Zombie":1,"Zombie Wolf":1,"Lil Bombie":2} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 11 | 1 | 200 | 10 | {"Zombie":6,"Empowered Zombie":2,"Fire Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 11 | 2 | 500 | 9 | {"Zombie":5,"Empowered Zombie":2,"Fire Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 11 | 3 | 960 | 7 | {"Zombie":4,"Empowered Zombie":2,"Fire Zombie":1} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 12 | 1 | 200 | 15 | {"Zombie":9,"Empowered Zombie":3,"Magma Zombie":3} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 12 | 2 | 500 | 8 | {"Zombie":5,"Empowered Zombie":2,"Magma Zombie":1} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 12 | 3 | 1000 | 7 | {"Zombie":4,"Empowered Zombie":2,"Magma Zombie":1} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 13 | 1 | 200 | 15 | {"Zombie":9,"Pig Zombie":3,"Empowered Zombie":3} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 13 | 2 | 500 | 9 | {"Zombie":5,"Pig Zombie":2,"Empowered Zombie":2} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 13 | 3 | 1000 | 8 | {"Zombie":5,"Pig Zombie":1,"Empowered Zombie":2} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 14 | 1 | 200 | 18 | {"Zombie":11,"Fire Zombie":4,"Magma Zombie":3} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 14 | 2 | 500 | 9 | {"Zombie":5,"Fire Zombie":2,"Magma Zombie":2} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 14 | 3 | 900 | 8 | {"Zombie":5,"Fire Zombie":2,"Magma Zombie":1} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 15 | 1 | 200 | 20 | {"Zombie":10,"Lil Bombie":3,"Fire Zombie":3,"Blaze":4} | {"Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 15 | 2 | 500 | 10 | {"Zombie":5,"Lil Bombie":1,"Fire Zombie":2,"Blaze":2} | {"Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 15 | 3 | 920 | 8 | {"Zombie":4,"Lil Bombie":1,"Fire Zombie":1,"Blaze":2} | {"Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 16 | 1 | 200 | 15 | {"Zombie":7,"Pig Zombie":2,"Empowered Zombie":2,"Fire Zombie":2,"Magma Zombie":2} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 16 | 2 | 480 | 11 | {"Zombie":5,"Pig Zombie":1,"Empowered Zombie":2,"Fire Zombie":2,"Magma Zombie":1} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 16 | 3 | 940 | 11 | {"Zombie":5,"Pig Zombie":1,"Empowered Zombie":2,"Fire Zombie":2,"Magma Zombie":1} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 17 | 1 | 200 | 17 | {"Zombie":8,"Empowered Zombie":3,"Zombie Wolf":3,"Fire Zombie":3} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 17 | 2 | 480 | 12 | {"Zombie":6,"Empowered Zombie":2,"Zombie Wolf":2,"Fire Zombie":2} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 17 | 3 | 940 | 12 | {"Zombie":6,"Empowered Zombie":2,"Zombie Wolf":2,"Fire Zombie":2} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 18 | 1 | 200 | 15 | {"Zombie":9,"Magma Zombie":3,"Blaze":3} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 18 | 2 | 480 | 11 | {"Zombie":7,"Magma Zombie":2,"Blaze":2} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 18 | 3 | 940 | 11 | {"Zombie":7,"Magma Zombie":2,"Blaze":2} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 19 | 1 | 200 | 14 | {"Zombie":7,"Pig Zombie":2,"Fire Zombie":3,"Magma Zombie":2} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 19 | 2 | 480 | 14 | {"Zombie":7,"Pig Zombie":2,"Fire Zombie":3,"Magma Zombie":2} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 19 | 3 | 940 | 14 | {"Zombie":7,"Pig Zombie":2,"Fire Zombie":3,"Magma Zombie":2} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 1 | 200 | 17 | {"Fire Zombie":9,"Magma Zombie":8} | {"Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 2 | 480 | 17 | {"Fire Zombie":9,"Magma Zombie":8} | {"Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 3 | 980 | 16 | {"Inferno":1,"Fire Zombie":8,"Magma Zombie":7} | {"Inferno":"mob_visual_23","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 21 | 1 | 200 | 23 | {"Zombie":14,"Zombie Wolf":4,"Skelefish":5} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 21 | 2 | 460 | 19 | {"Zombie":11,"Zombie Wolf":4,"Skelefish":4} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 21 | 3 | 880 | 19 | {"Zombie":11,"Zombie Wolf":4,"Skelefish":4} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 22 | 1 | 200 | 22 | {"Guardian Zombie":22} | {"Guardian Zombie":"mob_visual_19"} |
| 22 | 2 | 460 | 22 | {"Guardian Zombie":22} | {"Guardian Zombie":"mob_visual_19"} |
| 22 | 3 | 900 | 21 | {"Guardian Zombie":21} | {"Guardian Zombie":"mob_visual_19"} |
| 23 | 1 | 200 | 19 | {"Zombie":14,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 23 | 2 | 460 | 18 | {"Zombie":13,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 23 | 3 | 840 | 18 | {"Zombie":13,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 24 | 1 | 200 | 24 | {"Zombie":14,"Skelefish":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 24 | 2 | 460 | 22 | {"Zombie":13,"Skelefish":4,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 24 | 3 | 860 | 22 | {"Zombie":13,"Skelefish":4,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 25 | 1 | 200 | 23 | {"Zombie":14,"Lil Bombie":4,"Guardian Zombie":5} | {"Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 25 | 2 | 460 | 23 | {"Zombie":14,"Lil Bombie":4,"Guardian Zombie":5} | {"Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 25 | 3 | 860 | 23 | {"Zombie":14,"Lil Bombie":4,"Guardian Zombie":5} | {"Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 26 | 1 | 200 | 26 | {"Zombie Wolf":26} | {"Zombie Wolf":"mob_visual_10"} |
| 26 | 2 | 460 | 26 | {"Zombie Wolf":26} | {"Zombie Wolf":"mob_visual_10"} |
| 26 | 3 | 720 | 26 | {"Zombie Wolf":26} | {"Zombie Wolf":"mob_visual_10"} |
| 27 | 1 | 200 | 26 | {"Zombie":16,"Guardian Zombie":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 27 | 2 | 480 | 25 | {"Zombie":15,"Guardian Zombie":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 27 | 3 | 880 | 25 | {"Zombie":15,"Guardian Zombie":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 1 | 200 | 32 | {"Zombie":16,"Skelefish":5,"Guardian Zombie":5,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 2 | 480 | 27 | {"Zombie":13,"Skelefish":4,"Guardian Zombie":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 3 | 840 | 27 | {"Zombie":13,"Skelefish":4,"Guardian Zombie":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 29 | 1 | 200 | 33 | {"Zombie":20,"Zombie Wolf":6,"Guardian Zombie":7} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 29 | 2 | 480 | 31 | {"Zombie":19,"Zombie Wolf":6,"Guardian Zombie":6} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 29 | 3 | 840 | 30 | {"Zombie":18,"Zombie Wolf":6,"Guardian Zombie":6} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 30 | 1 | 200 | 35 | {"Zombie":21,"Guardian Zombie":7,"Enderman Zombie":7} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 30 | 2 | 480 | 32 | {"Zombie":19,"Guardian Zombie":6,"Enderman Zombie":7} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 30 | 3 | 900 | 33 | {"The Broodmother":1,"Zombie":19,"Guardian Zombie":6,"Enderman Zombie":7} | {"The Broodmother":"mob_visual_24","Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |

### hard

[完整参数 rounds-designed-hard](../../implementation-kit/working-profile/data/rounds-designed-hard.json)

| 回合 | wave | 开始tick | 主怪数 | 怪种配额 | 外观映射 |
| --- | --- | --- | --- | --- | --- |
| 1 | 1 | 200 | 5 | {"Zombie":5} | {"Zombie":"mob_visual_01"} |
| 1 | 2 | 400 | 4 | {"Zombie":4} | {"Zombie":"mob_visual_01"} |
| 2 | 1 | 200 | 7 | {"Zombie":5,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 2 | 2 | 400 | 6 | {"Zombie":4,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 1 | 200 | 7 | {"Zombie":5,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 2 | 400 | 5 | {"Zombie":4,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 3 | 700 | 4 | {"Zombie":3,"Pig Zombie":1} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 4 | 1 | 200 | 6 | {"Zombie":5,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 4 | 2 | 400 | 5 | {"Zombie":4,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 4 | 3 | 700 | 5 | {"Zombie":4,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 5 | 1 | 200 | 9 | {"Zombie":6,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 5 | 2 | 440 | 7 | {"Zombie":5,"Zombie Wolf":1,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 5 | 3 | 740 | 8 | {"Zombie":5,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 6 | 1 | 200 | 8 | {"Zombie":5,"Pig Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 6 | 2 | 440 | 8 | {"Zombie":5,"Pig Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 6 | 3 | 880 | 10 | {"Zombie":6,"Pig Zombie":2,"Zombie Wolf":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 7 | 1 | 200 | 8 | {"Zombie":5,"Pig Zombie":2,"Empowered Zombie":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 7 | 2 | 500 | 7 | {"Zombie":4,"Pig Zombie":2,"Empowered Zombie":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 7 | 3 | 940 | 6 | {"Zombie":4,"Pig Zombie":1,"Empowered Zombie":1} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 8 | 1 | 200 | 8 | {"Zombie":5,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 8 | 2 | 500 | 7 | {"Zombie":4,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 8 | 3 | 1000 | 7 | {"Zombie":4,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 9 | 1 | 200 | 12 | {"Zombie":9,"Zombie Wolf":3} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 9 | 2 | 440 | 10 | {"Zombie":8,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 9 | 3 | 760 | 10 | {"Zombie":8,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 10 | 1 | 200 | 10 | {"Zombie":5,"Pig Zombie":2,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 2 | 480 | 10 | {"Zombie":5,"Pig Zombie":2,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 3 | 900 | 9 | {"Bombie":1,"Zombie":4,"Pig Zombie":2,"Zombie Wolf":1,"Lil Bombie":1} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 11 | 1 | 200 | 16 | {"Zombie":10,"Empowered Zombie":3,"Fire Zombie":3} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 11 | 2 | 500 | 12 | {"Zombie":7,"Empowered Zombie":2,"Fire Zombie":3} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 11 | 3 | 960 | 8 | {"Zombie":5,"Empowered Zombie":1,"Fire Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 12 | 1 | 200 | 17 | {"Zombie":10,"Empowered Zombie":3,"Magma Zombie":4} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 12 | 2 | 500 | 9 | {"Zombie":5,"Empowered Zombie":2,"Magma Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 12 | 3 | 1000 | 8 | {"Zombie":5,"Empowered Zombie":1,"Magma Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 13 | 1 | 200 | 21 | {"Zombie":12,"Pig Zombie":5,"Empowered Zombie":4} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 13 | 2 | 500 | 11 | {"Zombie":7,"Pig Zombie":2,"Empowered Zombie":2} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 13 | 3 | 1000 | 10 | {"Zombie":6,"Pig Zombie":2,"Empowered Zombie":2} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 14 | 1 | 200 | 20 | {"Zombie":12,"Fire Zombie":4,"Magma Zombie":4} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 14 | 2 | 500 | 13 | {"Zombie":8,"Fire Zombie":2,"Magma Zombie":3} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 14 | 3 | 900 | 13 | {"Zombie":8,"Fire Zombie":2,"Magma Zombie":3} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 15 | 1 | 200 | 22 | {"Zombie":9,"Lil Bombie":2,"Fire Zombie":3,"Blaze":8} | {"Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 15 | 2 | 500 | 11 | {"Bombie":1,"Zombie":4,"Lil Bombie":1,"Fire Zombie":1,"Blaze":4} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 15 | 3 | 920 | 8 | {"Zombie":3,"Lil Bombie":1,"Fire Zombie":1,"Blaze":3} | {"Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 16 | 1 | 200 | 21 | {"Zombie":9,"Pig Zombie":3,"Empowered Zombie":3,"Fire Zombie":3,"Magma Zombie":3} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 16 | 2 | 480 | 12 | {"Zombie":5,"Pig Zombie":2,"Empowered Zombie":1,"Fire Zombie":2,"Magma Zombie":2} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 16 | 3 | 940 | 12 | {"Zombie":5,"Pig Zombie":2,"Empowered Zombie":1,"Fire Zombie":2,"Magma Zombie":2} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 17 | 1 | 200 | 21 | {"Zombie":11,"Empowered Zombie":3,"Zombie Wolf":3,"Fire Zombie":4} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 17 | 2 | 480 | 14 | {"Zombie":7,"Empowered Zombie":2,"Zombie Wolf":2,"Fire Zombie":3} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 17 | 3 | 940 | 14 | {"Zombie":7,"Empowered Zombie":2,"Zombie Wolf":2,"Fire Zombie":3} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 18 | 1 | 200 | 20 | {"Zombie":9,"Magma Zombie":3,"Blaze":8} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 18 | 2 | 480 | 15 | {"Zombie":7,"Magma Zombie":2,"Blaze":6} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 18 | 3 | 940 | 13 | {"Zombie":6,"Magma Zombie":2,"Blaze":5} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 19 | 1 | 200 | 19 | {"Zombie":9,"Pig Zombie":4,"Fire Zombie":3,"Magma Zombie":3} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 19 | 2 | 480 | 19 | {"Zombie":9,"Pig Zombie":4,"Fire Zombie":3,"Magma Zombie":3} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 19 | 3 | 940 | 19 | {"Zombie":9,"Pig Zombie":4,"Fire Zombie":3,"Magma Zombie":3} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 1 | 200 | 21 | {"Fire Zombie":10,"Magma Zombie":11} | {"Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 2 | 480 | 21 | {"Fire Zombie":10,"Magma Zombie":11} | {"Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 3 | 980 | 19 | {"Inferno":1,"Fire Zombie":8,"Magma Zombie":10} | {"Inferno":"mob_visual_23","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 21 | 1 | 200 | 26 | {"Zombie":15,"Zombie Wolf":6,"Skelefish":5} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 21 | 2 | 460 | 21 | {"Zombie":12,"Zombie Wolf":5,"Skelefish":4} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 21 | 3 | 880 | 21 | {"Zombie":12,"Zombie Wolf":5,"Skelefish":4} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 22 | 1 | 200 | 23 | {"Guardian Zombie":23} | {"Guardian Zombie":"mob_visual_19"} |
| 22 | 2 | 460 | 23 | {"Guardian Zombie":23} | {"Guardian Zombie":"mob_visual_19"} |
| 22 | 3 | 900 | 22 | {"Guardian Zombie":22} | {"Guardian Zombie":"mob_visual_19"} |
| 23 | 1 | 200 | 24 | {"Zombie":17,"Enderman Zombie":7} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 23 | 2 | 460 | 22 | {"Zombie":16,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 23 | 3 | 840 | 22 | {"Zombie":16,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 24 | 1 | 200 | 26 | {"Zombie":15,"Skelefish":5,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 24 | 2 | 460 | 24 | {"Zombie":14,"Skelefish":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 24 | 3 | 860 | 24 | {"Zombie":14,"Skelefish":5,"Enderman Zombie":5} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 25 | 1 | 200 | 23 | {"Zombie":14,"Lil Bombie":4,"Guardian Zombie":5} | {"Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 25 | 2 | 460 | 23 | {"Zombie":14,"Lil Bombie":4,"Guardian Zombie":5} | {"Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 25 | 3 | 860 | 24 | {"Inferno":1,"Zombie":14,"Lil Bombie":4,"Guardian Zombie":5} | {"Inferno":"mob_visual_23","Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 26 | 1 | 200 | 29 | {"Zombie Wolf":29} | {"Zombie Wolf":"mob_visual_10"} |
| 26 | 2 | 460 | 29 | {"Zombie Wolf":29} | {"Zombie Wolf":"mob_visual_10"} |
| 26 | 3 | 720 | 29 | {"Zombie Wolf":29} | {"Zombie Wolf":"mob_visual_10"} |
| 27 | 1 | 200 | 27 | {"Zombie":15,"Guardian Zombie":6,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 27 | 2 | 480 | 25 | {"Zombie":14,"Guardian Zombie":5,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 27 | 3 | 880 | 25 | {"Zombie":14,"Guardian Zombie":5,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 1 | 200 | 34 | {"Zombie":16,"Skelefish":5,"Guardian Zombie":6,"Enderman Zombie":7} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 2 | 480 | 29 | {"Zombie":13,"Skelefish":5,"Guardian Zombie":5,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 3 | 840 | 29 | {"Zombie":13,"Skelefish":5,"Guardian Zombie":5,"Enderman Zombie":6} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 29 | 1 | 200 | 34 | {"Zombie":19,"Zombie Wolf":7,"Guardian Zombie":8} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 29 | 2 | 480 | 32 | {"Zombie":18,"Zombie Wolf":7,"Guardian Zombie":7} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 29 | 3 | 840 | 31 | {"Zombie":17,"Zombie Wolf":7,"Guardian Zombie":7} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 30 | 1 | 200 | 35 | {"Zombie":19,"Guardian Zombie":8,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 30 | 2 | 480 | 33 | {"The Broodmother":1,"Zombie":18,"Guardian Zombie":7,"Enderman Zombie":7} | {"The Broodmother":"mob_visual_24","Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 30 | 3 | 900 | 33 | {"The Broodmother":1,"Zombie":18,"Guardian Zombie":7,"Enderman Zombie":7} | {"The Broodmother":"mob_visual_24","Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |

### rip

[完整参数 rounds-designed-rip](../../implementation-kit/working-profile/data/rounds-designed-rip.json)

| 回合 | wave | 开始tick | 主怪数 | 怪种配额 | 外观映射 |
| --- | --- | --- | --- | --- | --- |
| 1 | 1 | 200 | 5 | {"Zombie":5} | {"Zombie":"mob_visual_01"} |
| 1 | 2 | 400 | 5 | {"Zombie":5} | {"Zombie":"mob_visual_01"} |
| 2 | 1 | 200 | 7 | {"Zombie":5,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 2 | 2 | 400 | 7 | {"Zombie":5,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 1 | 200 | 8 | {"Zombie":5,"Pig Zombie":3} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 2 | 400 | 5 | {"Zombie":3,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 3 | 3 | 700 | 5 | {"Zombie":3,"Pig Zombie":2} | {"Zombie":"mob_visual_02","Pig Zombie":"mob_visual_09"} |
| 4 | 1 | 200 | 7 | {"Zombie":5,"Zombie Wolf":2} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 4 | 2 | 400 | 6 | {"Zombie":5,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 4 | 3 | 700 | 6 | {"Zombie":5,"Zombie Wolf":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10"} |
| 5 | 1 | 200 | 8 | {"Zombie":5,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 5 | 2 | 440 | 8 | {"Zombie":5,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 5 | 3 | 740 | 10 | {"Bombie":1,"Zombie":6,"Zombie Wolf":2,"Lil Bombie":1} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_03","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 6 | 1 | 200 | 10 | {"Zombie":5,"Pig Zombie":3,"Zombie Wolf":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 6 | 2 | 440 | 10 | {"Zombie":5,"Pig Zombie":3,"Zombie Wolf":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 6 | 3 | 880 | 12 | {"Zombie":7,"Pig Zombie":3,"Zombie Wolf":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10"} |
| 7 | 1 | 200 | 10 | {"Zombie":5,"Pig Zombie":3,"Empowered Zombie":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 7 | 2 | 500 | 9 | {"Zombie":5,"Pig Zombie":2,"Empowered Zombie":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 7 | 3 | 940 | 8 | {"Zombie":4,"Pig Zombie":2,"Empowered Zombie":2} | {"Zombie":"mob_visual_04","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 8 | 1 | 200 | 10 | {"Zombie":6,"Empowered Zombie":2,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 8 | 2 | 500 | 8 | {"Zombie":5,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 8 | 3 | 1000 | 9 | {"Zombie":6,"Empowered Zombie":2,"Zombie Wolf":1} | {"Zombie":"mob_visual_05","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10"} |
| 9 | 1 | 200 | 14 | {"Zombie":11,"Zombie Wolf":3} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 9 | 2 | 440 | 12 | {"Zombie":10,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 9 | 3 | 760 | 12 | {"Zombie":10,"Zombie Wolf":2} | {"Zombie":"mob_visual_05","Zombie Wolf":"mob_visual_10"} |
| 10 | 1 | 200 | 12 | {"Zombie":6,"Pig Zombie":3,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 2 | 480 | 12 | {"Zombie":6,"Pig Zombie":3,"Zombie Wolf":2,"Lil Bombie":1} | {"Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 3 | 900 | 9 | {"Bombie":1,"Zombie":4,"Pig Zombie":2,"Zombie Wolf":1,"Lil Bombie":1} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_05","Pig Zombie":"mob_visual_09","Zombie Wolf":"mob_visual_10","Lil Bombie":"mob_visual_11"} |
| 10 | 4 | 960 | 1 | {"Bombie":1} | {"Bombie":"mob_visual_22"} |
| 11 | 1 | 200 | 18 | {"Zombie":11,"Empowered Zombie":3,"Fire Zombie":4} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 11 | 2 | 500 | 14 | {"Zombie":9,"Empowered Zombie":2,"Fire Zombie":3} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 11 | 3 | 960 | 10 | {"Zombie":6,"Empowered Zombie":2,"Fire Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13"} |
| 12 | 1 | 200 | 19 | {"Zombie":11,"Empowered Zombie":3,"Magma Zombie":5} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 12 | 2 | 500 | 11 | {"Zombie":6,"Empowered Zombie":2,"Magma Zombie":3} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 12 | 3 | 1000 | 10 | {"Zombie":6,"Empowered Zombie":2,"Magma Zombie":2} | {"Zombie":"mob_visual_06","Empowered Zombie":"mob_visual_12","Magma Zombie":"mob_visual_14"} |
| 13 | 1 | 200 | 24 | {"Zombie":14,"Pig Zombie":6,"Empowered Zombie":4} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 13 | 2 | 500 | 13 | {"Zombie":8,"Pig Zombie":3,"Empowered Zombie":2} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 13 | 3 | 1000 | 12 | {"Zombie":7,"Pig Zombie":3,"Empowered Zombie":2} | {"Zombie":"mob_visual_07","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12"} |
| 14 | 1 | 200 | 23 | {"Zombie":14,"Fire Zombie":4,"Magma Zombie":5} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 14 | 2 | 500 | 16 | {"Zombie":9,"Fire Zombie":3,"Magma Zombie":4} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 14 | 3 | 900 | 16 | {"Zombie":9,"Fire Zombie":3,"Magma Zombie":4} | {"Zombie":"mob_visual_07","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 15 | 1 | 200 | 24 | {"Zombie":6,"Lil Bombie":2,"Fire Zombie":2,"Blaze":14} | {"Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 15 | 2 | 500 | 13 | {"Bombie":1,"Zombie":3,"Lil Bombie":1,"Fire Zombie":1,"Blaze":7} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 15 | 3 | 920 | 11 | {"Bombie":1,"Zombie":2,"Lil Bombie":1,"Fire Zombie":1,"Blaze":6} | {"Bombie":"mob_visual_22","Zombie":"mob_visual_07","Lil Bombie":"mob_visual_11","Fire Zombie":"mob_visual_13","Blaze":"mob_visual_16"} |
| 16 | 1 | 200 | 24 | {"Zombie":10,"Pig Zombie":4,"Empowered Zombie":2,"Fire Zombie":4,"Magma Zombie":4} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 16 | 2 | 480 | 15 | {"Zombie":6,"Pig Zombie":2,"Empowered Zombie":2,"Fire Zombie":2,"Magma Zombie":3} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 16 | 3 | 940 | 15 | {"Zombie":6,"Pig Zombie":2,"Empowered Zombie":2,"Fire Zombie":2,"Magma Zombie":3} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Empowered Zombie":"mob_visual_12","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 17 | 1 | 200 | 24 | {"Zombie":13,"Empowered Zombie":3,"Zombie Wolf":3,"Fire Zombie":5} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 17 | 2 | 480 | 17 | {"Zombie":9,"Empowered Zombie":3,"Zombie Wolf":2,"Fire Zombie":3} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 17 | 3 | 940 | 17 | {"Zombie":9,"Empowered Zombie":3,"Zombie Wolf":2,"Fire Zombie":3} | {"Zombie":"mob_visual_08","Empowered Zombie":"mob_visual_12","Zombie Wolf":"mob_visual_10","Fire Zombie":"mob_visual_13"} |
| 18 | 1 | 200 | 23 | {"Zombie":6,"Magma Zombie":3,"Blaze":14} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 18 | 2 | 480 | 17 | {"Zombie":5,"Magma Zombie":2,"Blaze":10} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 18 | 3 | 940 | 15 | {"Zombie":4,"Magma Zombie":2,"Blaze":9} | {"Zombie":"mob_visual_08","Magma Zombie":"mob_visual_14","Blaze":"mob_visual_16"} |
| 19 | 1 | 200 | 25 | {"Zombie":11,"Pig Zombie":5,"Fire Zombie":4,"Magma Zombie":5} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 19 | 2 | 480 | 25 | {"Zombie":11,"Pig Zombie":5,"Fire Zombie":4,"Magma Zombie":5} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 19 | 3 | 940 | 25 | {"Zombie":11,"Pig Zombie":5,"Fire Zombie":4,"Magma Zombie":5} | {"Zombie":"mob_visual_08","Pig Zombie":"mob_visual_09","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 1 | 200 | 23 | {"Fire Zombie":10,"Magma Zombie":13} | {"Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 2 | 480 | 23 | {"Fire Zombie":10,"Magma Zombie":13} | {"Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 3 | 980 | 21 | {"Inferno":1,"Fire Zombie":9,"Magma Zombie":11} | {"Inferno":"mob_visual_23","Fire Zombie":"mob_visual_13","Magma Zombie":"mob_visual_14"} |
| 20 | 4 | 1040 | 1 | {"Inferno":1} | {"Inferno":"mob_visual_23"} |
| 21 | 1 | 200 | 28 | {"Zombie":16,"Zombie Wolf":6,"Skelefish":6} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 21 | 2 | 460 | 24 | {"Zombie":13,"Zombie Wolf":6,"Skelefish":5} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 21 | 3 | 880 | 24 | {"Zombie":13,"Zombie Wolf":6,"Skelefish":5} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Skelefish":"mob_visual_17"} |
| 22 | 1 | 200 | 23 | {"Guardian Zombie":23} | {"Guardian Zombie":"mob_visual_19"} |
| 22 | 2 | 460 | 23 | {"Guardian Zombie":23} | {"Guardian Zombie":"mob_visual_19"} |
| 22 | 3 | 900 | 23 | {"Guardian Zombie":23} | {"Guardian Zombie":"mob_visual_19"} |
| 23 | 1 | 200 | 27 | {"Zombie":18,"Enderman Zombie":9} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 23 | 2 | 460 | 26 | {"Zombie":17,"Enderman Zombie":9} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 23 | 3 | 840 | 26 | {"Zombie":17,"Enderman Zombie":9} | {"Zombie":"mob_visual_08","Enderman Zombie":"mob_visual_20"} |
| 24 | 1 | 200 | 30 | {"Zombie":16,"Skelefish":6,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 24 | 2 | 460 | 26 | {"Zombie":14,"Skelefish":5,"Enderman Zombie":7} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 24 | 3 | 860 | 26 | {"Zombie":14,"Skelefish":5,"Enderman Zombie":7} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Enderman Zombie":"mob_visual_20"} |
| 25 | 1 | 200 | 26 | {"Inferno":1,"Zombie":14,"Lil Bombie":4,"Guardian Zombie":7} | {"Inferno":"mob_visual_23","Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 25 | 2 | 460 | 26 | {"Inferno":1,"Zombie":14,"Lil Bombie":4,"Guardian Zombie":7} | {"Inferno":"mob_visual_23","Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 25 | 3 | 860 | 26 | {"Inferno":1,"Zombie":14,"Lil Bombie":4,"Guardian Zombie":7} | {"Inferno":"mob_visual_23","Zombie":"mob_visual_08","Lil Bombie":"mob_visual_11","Guardian Zombie":"mob_visual_19"} |
| 26 | 1 | 200 | 34 | {"Zombie Wolf":34} | {"Zombie Wolf":"mob_visual_10"} |
| 26 | 2 | 460 | 33 | {"Zombie Wolf":33} | {"Zombie Wolf":"mob_visual_10"} |
| 26 | 3 | 720 | 33 | {"Zombie Wolf":33} | {"Zombie Wolf":"mob_visual_10"} |
| 27 | 1 | 200 | 32 | {"Zombie":17,"Guardian Zombie":7,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 27 | 2 | 480 | 31 | {"Zombie":16,"Guardian Zombie":7,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 27 | 3 | 880 | 31 | {"Zombie":16,"Guardian Zombie":7,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 1 | 200 | 39 | {"Zombie":16,"Skelefish":6,"Guardian Zombie":8,"Enderman Zombie":9} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 2 | 480 | 34 | {"Zombie":14,"Skelefish":5,"Guardian Zombie":7,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 28 | 3 | 840 | 34 | {"Zombie":14,"Skelefish":5,"Guardian Zombie":7,"Enderman Zombie":8} | {"Zombie":"mob_visual_08","Skelefish":"mob_visual_17","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 29 | 1 | 200 | 38 | {"Zombie":19,"Zombie Wolf":9,"Guardian Zombie":10} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 29 | 2 | 480 | 37 | {"Zombie":19,"Zombie Wolf":9,"Guardian Zombie":9} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 29 | 3 | 840 | 36 | {"Zombie":18,"Zombie Wolf":9,"Guardian Zombie":9} | {"Zombie":"mob_visual_08","Zombie Wolf":"mob_visual_10","Guardian Zombie":"mob_visual_19"} |
| 30 | 1 | 200 | 39 | {"The Broodmother":1,"Zombie":19,"Guardian Zombie":9,"Enderman Zombie":10} | {"The Broodmother":"mob_visual_24","Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 30 | 2 | 480 | 36 | {"The Broodmother":1,"Zombie":18,"Guardian Zombie":8,"Enderman Zombie":9} | {"The Broodmother":"mob_visual_24","Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |
| 30 | 3 | 900 | 36 | {"The Broodmother":1,"Zombie":18,"Guardian Zombie":8,"Enderman Zombie":9} | {"The Broodmother":"mob_visual_24","Zombie":"mob_visual_08","Guardian Zombie":"mob_visual_19","Enderman Zombie":"mob_visual_20"} |

## 怪物逐阶段属性

[完整参数 mob-attributes-adopted](../../implementation-kit/working-profile/data/mob-attributes-adopted.json)

### Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 1 | 1 | {"attack_attribute":3.0,"health":20.0,"movement_attribute":0.25,"armor_points":4.0,"follow_range":35.0,"armor_description_ko":"가죽 바지","held_item_description_ko":"나무 도끼","status_effect_description_ko":"힘 8"} |
| 2 | 1 | {"armor_points":7.0,"armor_description_ko":"가죽 조끼/가죽 바지","status_effect_description_ko":"힘 9"} |
| 4 | 1 | {"armor_points":8.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","status_effect_description_ko":"힘 11"} |
| 6 | 1 | {"movement_attribute":0.26,"held_item_description_ko":"돌 도끼","status_effect_description_ko":"힘 12"} |
| 8 | 1 | {"movement_attribute":0.27,"armor_points":10.0,"armor_description_ko":"사슬 흉갑/가죽 바지/가죽 장화","held_item_description_ko":"철 도끼"} |
| 9 | 1 | {"status_effect_description_ko":"힘 13"} |
| 11 | 1 | {"movement_attribute":0.28,"armor_points":12.0,"armor_description_ko":"사슬 흉갑/사슬 레깅스/사슬 부츠","status_effect_description_ko":"힘 15"} |
| 13 | 1 | {"movement_attribute":0.29,"armor_points":13.0,"armor_description_ko":"철 흉갑/사슬 레깅스/사슬 부츠","status_effect_description_ko":"힘 16"} |
| 16 | 1 | {"movement_attribute":0.3,"armor_points":15.0,"armor_description_ko":"철 흉갑/철 레깅스/철 부츠","status_effect_description_ko":"힘 17"} |
| 21 | 1 | {"movement_attribute":0.31} |
| 24 | 1 | {"movement_attribute":0.32,"status_effect_description_ko":"힘 19"} |
| 27 | 1 | {"movement_attribute":0.33,"status_effect_description_ko":"힘 21"} |
| 30 | 1 | {"movement_attribute":0.34,"status_effect_description_ko":"힘 22"} |

### Pig Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 2 | 1 | {"attack_attribute":5.0,"health":18.0,"movement_attribute":0.31,"armor_points":11.0,"follow_range":35.0,"armor_description_ko":"금 흉갑/금 레깅스/금 부츠","held_item_description_ko":"금 검"} |
| 13 | 1 | {"health":20.0,"movement_attribute":0.33} |
| 19 | 1 | {"health":22.0,"movement_attribute":0.36,"status_effect_description_ko":"힘 9"} |

### Zombie Wolf

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 4 | 1 | {"attack_attribute":4.0,"health":16.0,"movement_attribute":0.36,"armor_points":0.0,"follow_range":16.0,"status_effect_description_ko":"힘 5"} |
| 21 | 1 | {"health":25.0,"movement_attribute":0.44,"status_effect_description_ko":"힘 33"} |
| 26 | 1 | {"health":30.0,"movement_attribute":0.47,"status_effect_description_ko":"힘 52"} |
| 29 | 1 | {"health":28.0,"movement_attribute":0.46,"status_effect_description_ko":"힘 44"} |

### Lil Bombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 5 | 1 | {"attack_attribute":3.0,"health":8.0,"movement_attribute":0.36,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화"} |
| 15 | 1 | {"health":14.0,"movement_attribute":0.405,"status_effect_description_ko":"힘 25"} |
| 25 | 1 | {"health":16.0,"movement_attribute":0.42,"status_effect_description_ko":"힘 30"} |

### Empowered Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 7 | 1 | {"attack_attribute":3.0,"health":18.0,"movement_attribute":0.3,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","held_item_description_ko":"다이아몬드 도끼"} |
| 17 | 1 | {"health":20.0,"status_effect_description_ko":"힘 15"} |

### Fire Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 11 | 1 | {"attack_attribute":3.0,"health":20.0,"movement_attribute":0.3,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화[1]","held_item_description_ko":"블레이즈 막대기[2]","status_effect_description_ko":"힘 17"} |
| 15 | 1 | {"movement_attribute":0.31,"status_effect_description_ko":"힘 22"} |
| 16 | 1 | {"health":22.0,"movement_attribute":0.34,"status_effect_description_ko":"힘 34"} |
| 17 | 1 | {"status_effect_description_ko":"힘 22"} |
| 19 | 1 | {"movement_attribute":"0.35/0.34","status_effect_description_ko":"힘 36/34"} |

### Magma Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 12 | 1 | {"attack_attribute":3.0,"health":20.0,"movement_attribute":0.3,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","held_item_description_ko":"금 검","status_effect_description_ko":"힘 6"} |
| 16 | 1 | {"health":22.0,"movement_attribute":0.31,"status_effect_description_ko":"힘 14"} |
| 18 | 1 | {"movement_attribute":0.32,"status_effect_description_ko":"힘 16"} |
| 19 | 1 | {"movement_attribute":0.31,"status_effect_description_ko":"힘 14"} |
| 20 | 1 | {"movement_attribute":0.32,"status_effect_description_ko":"힘 16"} |

### Magma Cube

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 12 | 1 | {"attack_attribute":0.0,"health":4.0,"movement_attribute":0.44,"armor_points":6.0,"follow_range":16.0} |

### Blaze

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 15 | 1 | {"attack_attribute":6.0,"health":40.0,"movement_attribute":0.7,"armor_points":0.0,"follow_range":48.0} |

### Skelefish

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 21 | 1 | {"attack_attribute":2.0,"health":24.0,"movement_attribute":0.3,"armor_points":6.0,"follow_range":16.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","held_item_description_ko":"활[3]"} |

### Silverfish

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 21 | 1 | {"attack_attribute":2.0,"health":5.0,"movement_attribute":0.25,"armor_points":0.0,"follow_range":16.0} |

### Guardian Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 22 | 1 | {"attack_attribute":3.0,"health":24.0,"movement_attribute":0.3,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","status_effect_description_ko":"힘 50"} |
| 25 | 1 | {"health":26.0,"status_effect_description_ko":"힘 55"} |
| 28 | 1 | {"health":28.0,"movement_attribute":0.31,"status_effect_description_ko":"힘 60"} |

### Enderman Zombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 23 | 1 | {"attack_attribute":3.0,"health":25.0,"movement_attribute":0.32,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","status_effect_description_ko":"힘 50"} |
| 28 | 1 | {"health":28.0,"status_effect_description_ko":"힘 53"} |

### Endermite

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 23 | 1 | {"attack_attribute":2.0,"health":10.0,"movement_attribute":0.25,"armor_points":0.0,"follow_range":16.0,"status_effect_description_ko":"힘 12"} |

### Bombie

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 10 | 1 | {"attack_attribute":3.0,"health":240.0,"movement_attribute":0.33,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","status_effect_description_ko":"힘 5"} |

### Inferno

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 20 | 1 | {"attack_attribute":3.0,"health":330.0,"movement_attribute":0.33,"armor_points":8.0,"follow_range":35.0,"armor_description_ko":"가죽 조끼/가죽 바지/가죽 장화","held_item_description_ko":"금 검","status_effect_description_ko":"힘 20"} |

### The Broodmother

| 生效round | 生效wave | 继承的字段增量 |
| --- | --- | --- |
| 30 | 1 | {"attack_attribute":3.0,"health":520.0,"movement_attribute":0.34,"armor_points":11.0,"follow_range":35.0,"armor_description_ko":"금 흉갑/금 레깅스/금 부츠","status_effect_description_ko":"힘 60"} |

## 怪物战斗与技能

[完整参数 mob-combat-adopted](../../implementation-kit/working-profile/data/mob-combat-adopted.json)

| 家族 | 近战基础HP | 首攻tick | 间隔tick | 免疫 | 技能 |
| --- | --- | --- | --- | --- | --- |
| Zombie | 3 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Pig Zombie | 5 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Zombie Wolf | 4 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Lil Bombie | 3 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | {"kind":"self_explosion","trigger_radius":2,"windup_ticks":20,"cooldown_ticks":0,"radius":2.5,"damage_hp":6,"kill_self":true,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick"} |
| Empowered Zombie | 6 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Fire Zombie | 4 | 10 | 10 | {"fire":true,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | {"kind":"melee_ignite","fire_ticks":40,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick"} |
| Magma Zombie | 4 | 10 | 10 | {"fire":true,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Magma Cube | 2 | 10 | 10 | {"fire":true,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Blaze | 6 | 10 | 10 | {"fire":true,"poison":false,"frozen":true,"stun":false,"knockback":true,"fall":true,"drowning":true,"explosion":false} | {"kind":"fireball_burst","range":16,"windup_ticks":20,"cooldown_ticks":80,"count":3,"interval_ticks":6,"spread_degrees":4,"speed":0.6,"gravity":0,"damage_hp":4,"blast_radius":0,"fire_ticks":40,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick"} |
| Skelefish | 2 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | {"kind":"arrow","range":18,"windup_ticks":10,"cooldown_ticks":40,"count":1,"speed":1.2,"gravity":0.05,"spread_degrees":2,"damage_hp":4,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick"} |
| Silverfish | 2 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Guardian Zombie | 6 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | {"kind":"hitscan","range":18,"windup_ticks":16,"cooldown_ticks":40,"count":1,"damage_hp":5,"source":"https://hypixel.net/threads/massive-guide-zombies-what-you-need-to-know-30-postitive-ratings-2-helpers-responses.1218161/","origin":"Eldergun-like shot from original gameplay guide; timing/range/damage project design"} |
| Enderman Zombie | 6 | 10 | 10 | {"fire":false,"poison":false,"frozen":true,"stun":false,"knockback":true,"fall":true,"drowning":true,"explosion":false,"dart_slow":true} | {"kind":"melee_only","teleport":false,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick"} |
| Endermite | 2 | 10 | 10 | {"fire":false,"poison":false,"frozen":false,"stun":false,"knockback":false,"fall":true,"drowning":true,"explosion":false} | — |
| Bombie | 6 | 10 | 10 | {"fire":false,"poison":true,"frozen":true,"stun":true,"knockback":true,"fall":true,"drowning":true,"explosion":false} | {"kind":"radial_explosion","trigger_radius":3,"windup_ticks":30,"cooldown_ticks":100,"radius":4,"damage_hp":10,"kill_self":false,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick","summon":{"mob":"Lil Bombie","count":2,"interval_ticks":200,"max_alive":4,"source":"https://hypixel.net/threads/massive-guide-zombies-what-you-need-to-know-30-postitive-ratings-2-helpers-responses.1218161/"}} |
| Inferno | 7 | 10 | 10 | {"fire":true,"poison":true,"frozen":true,"stun":true,"knockback":true,"fall":true,"drowning":true,"explosion":false} | {"kind":"fireball_burst","range":20,"windup_ticks":20,"cooldown_ticks":100,"count":5,"interval_ticks":5,"spread_degrees":5,"speed":0.7,"gravity":0,"damage_hp":6,"blast_radius":2,"fire_ticks":40,"origin":"source visual identity/lifecycle where available; missing timings/counts/damage authored fallback","windup_cancel":"cancel on death, downed target or invalid LOS/range before emission; recover target next AI tick"} |
| The Broodmother | 8 | 10 | 10 | {"fire":false,"poison":true,"frozen":true,"stun":true,"knockback":true,"fall":true,"drowning":true,"explosion":false} | {"kind":"hitscan","range":20,"windup_ticks":20,"cooldown_ticks":80,"count":1,"damage_hp":8,"all_targets":true,"origin":"Dead End source: Guardian-like all-player Eldergun attack; numerical project defaults","source":"https://w.atwiki.jp/hypixeljp/pages/225.html"} |

## 全部怪物外观

[完整参数 mob-visuals-adopted](../../implementation-kit/working-profile/data/mob-visuals-adopted.json)

| 变体 | 家族 | 生效round/wave | 主体/幼年 | 装备 | 手持 | 头部 |
| --- | --- | --- | --- | --- | --- | --- |
| mob_visual_01 | Zombie | [1,1] | ["ZOMBIE",false] | {"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":5848363}} | WOOD_AXE | — |
| mob_visual_02 | Zombie | [2,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":5848363},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":5848363}} | WOOD_AXE | — |
| mob_visual_03 | Zombie | [4,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":5848363},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":5848363},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":5848363}} | WOOD_AXE | — |
| mob_visual_04 | Zombie | [6,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":5848363},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":5848363},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":5848363}} | STONE_AXE | — |
| mob_visual_05 | Zombie | [8,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"CHAINMAIL_CHESTPLATE"},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":5848363},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":5848363}} | IRON_AXE | — |
| mob_visual_06 | Zombie | [11,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"CHAINMAIL_CHESTPLATE"},"LEGGINGS":{"material":"CHAINMAIL_LEGGINGS"},"BOOTS":{"material":"CHAINMAIL_BOOTS"}} | IRON_AXE | — |
| mob_visual_07 | Zombie | [13,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"IRON_CHESTPLATE"},"LEGGINGS":{"material":"CHAINMAIL_LEGGINGS"},"BOOTS":{"material":"CHAINMAIL_BOOTS"}} | IRON_AXE | — |
| mob_visual_08 | Zombie | [16,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"IRON_CHESTPLATE"},"LEGGINGS":{"material":"IRON_LEGGINGS"},"BOOTS":{"material":"IRON_BOOTS"}} | IRON_AXE | — |
| mob_visual_09 | Pig Zombie | [2,1] | ["PIG_ZOMBIE",false] | {"CHESTPLATE":{"material":"GOLD_CHESTPLATE"},"LEGGINGS":{"material":"GOLD_LEGGINGS"},"BOOTS":{"material":"GOLD_BOOTS"}} | GOLD_SWORD | — |
| mob_visual_10 | Zombie Wolf | [4,1] | ["WOLF",false] | {} | — | — |
| mob_visual_11 | Lil Bombie | [5,1] | ["ZOMBIE",true] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":1447446},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":1447446},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":1447446}} | — | {"material":"TNT"} |
| mob_visual_12 | Empowered Zombie | [7,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":11546150},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":11546150},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":11546150}} | DIAMOND_AXE | — |
| mob_visual_13 | Fire Zombie | [11,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":16351261},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":16351261},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":16351261}} | BLAZE_ROD | — |
| mob_visual_14 | Magma Zombie | [12,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":14460466},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":14460466},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":14460466}} | GOLD_SWORD | {"material":"SKULL_ITEM","data":3,"texture_ref":"MHF_LavaSlime"} |
| mob_visual_15 | Magma Cube | [12,1] | ["MAGMA_CUBE",false] | {} | — | — |
| mob_visual_16 | Blaze | [15,1] | ["BLAZE",false] | {} | — | — |
| mob_visual_17 | Skelefish | [21,1] | ["SKELETON",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":9276813},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":9276813},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":9276813}} | BOW | — |
| mob_visual_18 | Silverfish | [21,1] | ["SILVERFISH",false] | {} | — | — |
| mob_visual_19 | Guardian Zombie | [22,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":1481884},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":1481884},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":1481884}} | — | {"material":"SKULL_ITEM","data":3,"texture_ref":"MHF_Guardian"} |
| mob_visual_20 | Enderman Zombie | [23,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":4726879},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":4726879},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":4726879}} | — | {"material":"SKULL_ITEM","data":3,"texture_ref":"MHF_Enderman"} |
| mob_visual_21 | Endermite | [23,1] | ["ENDERMITE",false] | {} | — | — |
| mob_visual_22 | Bombie | [10,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":1447446},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":1447446},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":1447446}} | — | {"material":"TNT"} |
| mob_visual_23 | Inferno | [20,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"LEATHER_CHESTPLATE","display_color_rgb":10820636},"LEGGINGS":{"material":"LEATHER_LEGGINGS","display_color_rgb":10820636},"BOOTS":{"material":"LEATHER_BOOTS","display_color_rgb":10820636}} | GOLD_SWORD | {"material":"SKULL_ITEM","data":3,"texture_ref":"MHF_Blaze"} |
| mob_visual_24 | The Broodmother | [30,1] | ["ZOMBIE",false] | {"CHESTPLATE":{"material":"GOLD_CHESTPLATE"},"LEGGINGS":{"material":"GOLD_LEGGINGS"},"BOOTS":{"material":"GOLD_BOOTS"}} | — | {"material":"SKULL_ITEM","data":3,"texture_ref":"MHF_Guardian"} |

## 区域与地图绑定

[完整参数 spatial-adopted](../../implementation-kit/working-profile/data/spatial-adopted.json)

| 区域 | 英/中名称 | 地板格数 | 范围XYZ | 初始开启 |
| --- | --- | --- | --- | --- |
| alley | Alley/小巷 | 502 | [[10,40],[67,70],[15,44]] | True |
| hotel | Hotel/旅馆 | 828 | [[-11,24],[67,76],[-15,36]] | False |
| garden | Garden/花园 | 385 | [[5,29],[67,68],[-31,-9]] | False |
| apartments | Apartments/公寓 | 658 | [[-11,13],[75,77],[4,58]] | False |
| power_station | Power Station/发电站 | 419 | [[-13,13],[76,82],[31,58]] | False |
| gallery | Gallery/画廊 | 366 | [[14,39],[75,76],[45,73]] | False |
| office | Office/办公室 | 412 | [[27,56],[69,76],[35,57]] | False |
| rooftop | Rooftop/屋顶 | 577 | [[-45,-15],[82,82],[30,57]] | False |

### 八扇门

| 门 | 邻接区域 | 金币 | 方块数 | 完整块状态 |
| --- | --- | --- | --- | --- |
| door_1 | ["alley","hotel"] | 750 | 12 | spatial-adopted.json#/doors/0 |
| door_2 | ["alley","office"] | 500 | 12 | spatial-adopted.json#/doors/1 |
| door_3 | ["hotel","garden"] | 500 | 12 | spatial-adopted.json#/doors/2 |
| door_4 | ["hotel","apartments"] | 750 | 12 | spatial-adopted.json#/doors/3 |
| door_5 | ["apartments","power_station"] | 1000 | 12 | spatial-adopted.json#/doors/4 |
| door_6 | ["power_station","gallery"] | 750 | 15 | spatial-adopted.json#/doors/5 |
| door_7 | ["office","gallery"] | 750 | 12 | spatial-adopted.json#/doors/6 |
| door_8 | ["power_station","rooftop"] | 750 | 12 | spatial-adopted.json#/doors/7 |

### 三十窗口

| 窗口 | 区域 | 外侧出生XYZ | yaw/pitch | 内侧落点 | 板数 |
| --- | --- | --- | --- | --- | --- |
| window_01 | alley | [40.5,70,7.5] | [1.0504159,-0.74991184] | [36.5,69.0625,15.5] | 6 |
| window_02 | alley | [43.5,70,30.5] | [91.05019,0.90004617] | [36.5,69.0625,25.5] | 6 |
| window_03 | alley | [5.5,69,32.5] | [-89.70044,-4.650009] | [11.5,68.0625,27.5] | 6 |
| window_04 | alley | [3.5,69,44.5] | [-88.65094,-1.5000257] | [11.5,68.0625,39.5] | 6 |
| window_05 | hotel | [-10.5,68,13.5] | [2.2459106,7.799862] | [-6.5,67.0625,19.5] | 6 |
| window_06 | hotel | [1.5,68,47.5] | [-175.5028,9.149931] | [-3.5,67.0625,36.5] | 6 |
| window_07 | hotel | [25.5,69,2.5] | [90.747925,-2.4000418] | [24.5,68.0625,10.5] | 6 |
| window_08 | hotel | [26.5,69,-4.5] | [90.75043,-1.2000964] | [21.5,68.0625,-0.5] | 6 |
| window_09 | garden | [-1.5,68,-17.5] | [-90.45184,3.4499667] | [5.5,67.0625,-12.5] | 6 |
| window_10 | garden | [23.5,68,-35.5] | [-8.255005,15.899977] | [27.5,67.0625,-27.5] | 6 |
| window_11 | garden | [36.5,68,-17.5] | [90.59192,0.15002038] | [29.5,67.0625,-12.5] | 6 |
| window_12 | hotel | [-4.5,76,-22.5] | [2.3914795,2.699949] | [0.5,75.0625,-14.5] | 6 |
| window_13 | hotel | [26.5,76,-6.5] | [90.44104,-4.500019] | [19.5,75.0625,-0.5] | 6 |
| window_14 | apartments | [20.5,76,10.5] | [90.748535,3.7500052] | [13.5,75.0625,6.5] | 6 |
| window_15 | apartments | [-16.5,76,14.5] | [-89.40234,-1.3500451] | [-10.5,75.0625,21.5] | 6 |
| window_16 | apartments | [-14.5,76,52.5] | [-90.45535,-1.6499578] | [-8.5,75.0625,45.5] | 6 |
| window_17 | apartments | [-5.5,76,63.5] | [-178.65576,2.550055] | [2.5,75.0625,58.5] | 6 |
| window_18 | gallery | [30.5,76,55.5] | [91.6452,11.399728] | [26.5,75.0625,50.5] | 6 |
| window_19 | gallery | [12.5,76,64.5] | [178.49544,3.8998365] | [20.5,75.0625,62.5] | 6 |
| window_20 | gallery | [21.5,76,78.5] | [-89.55502,-1.6501523] | [26.5,75.0625,71.5] | 6 |
| window_21 | office | [58.5,76,65.5] | [-179.1095,5.099752] | [52.5,75.0625,57.5] | 6 |
| window_22 | office | [53.5,76,30.5] | [0.14038086,-1.6502324] | [47.5,75.0625,35.5] | 6 |
| window_23 | office | [43.5,76,25.5] | [0.28967285,-2.7002587] | [40.5,75.0625,35.5] | 6 |
| window_24 | rooftop | [-11.5,83,28.5] | [-1.063324,6.7497334] | [-18.5,82.0625,35.5] | 4 |
| window_25 | rooftop | [-14.5,83,66.5] | [-178.51215,0.44971025] | [-19.5,82.0625,57.5] | 6 |
| window_26 | rooftop | [-38.5,83,23.5] | [-1.0627441,-3.0002859] | [-32.5,82.0625,30.5] | 4 |
| window_27 | rooftop | [-51.5,83,39.5] | [-88.6629,-2.1002443] | [-44.5,82.0625,32.5] | 4 |
| window_28 | power_station | [-3.5,83,30.5] | [1.65015,-5.6999154] | [2.5,82.0625,37.5] | 6 |
| window_29 | power_station | [4.5,83,63.5] | [-176.3999,-2.9999862] | [-1.5,82.0625,58.5] | 6 |
| window_30 | power_station | [-4.5,83,67.5] | [-178.34909,-0.89999074] | [-9.5,82.0625,58.5] | 6 |

### 所有交互点

| ID | 类型 | 区域 | XYZ | 安全站位 | 商品源参数 |
| --- | --- | --- | --- | --- | --- |
| weapon_1 | weapon | apartments | [1,76,24] | [0.5,75,23.5] | {"position":{"x":1,"y":76,"z":24},"weaponType":"SNIPER","purchasePrice":700,"refillPrice":200} |
| weapon_2 | weapon | office | [45,76,46] | [45.5,75.0625,45.5] | {"position":{"x":45,"y":76,"z":46},"weaponType":"SHOTGUN","purchasePrice":500,"refillPrice":250} |
| weapon_3 | weapon | hotel | [-11,68,30] | [-10.5,67.0625,29.5] | {"position":{"x":-11,"y":68,"z":30},"weaponType":"RIFLE","purchasePrice":500,"refillPrice":250} |
| armor_1 | armor | hotel | [-3,76,-2] | [-2.5,75.0625,-2.5] | {"position":{"x":-3,"y":76,"z":-2},"price":50,"part":"UPPER_BODY","quality":"LEATHER"} |
| armor_2 | armor | apartments | [-5,76,58] | [-5.5,75,57.5] | {"position":{"x":-5,"y":76,"z":58},"price":700,"part":"LOWER_BODY","quality":"IRON"} |
| armor_3 | armor | rooftop | [-45,83,44] | [-44.5,82.0625,43.5] | {"position":{"x":-45,"y":83,"z":44},"price":800,"part":"UPPER_BODY","quality":"IRON"} |
| armor_4 | armor | gallery | [36,76,73] | [35.5,75,72.5] | {"position":{"x":36,"y":76,"z":73},"price":500,"part":"UPPER_BODY","quality":"GOLD"} |
| armor_5 | armor | office | [56,76,41] | [55.5,75,40.5] | {"position":{"x":56,"y":76,"z":41},"price":75,"part":"LOWER_BODY","quality":"LEATHER"} |
| perk_1 | perk | hotel | [16,76,-12] | [15.5,75,-12.5] | {"position":{"x":16,"y":76,"z":-12},"perk":"FROZEN_BULLETS","gold":1000} |
| perk_2 | perk | gallery | [15,76,48] | [15.5,75,47.5] | {"position":{"x":15,"y":76,"z":48},"perk":"SPEED","gold":500} |
| perk_3 | perk | rooftop | [-16,83,45] | [-16.5,82,44.5] | {"position":{"x":-16,"y":83,"z":45},"perk":"EXTRA_HEALTH","gold":1000} |
| perk_4 | perk | hotel | [9,69,5] | [8.5,68,4.5] | {"position":{"x":9,"y":69,"z":5},"perk":"FLAME_BULLETS","gold":750} |
| perk_5 | perk | office | [41,76,45] | [40.5,75,44.5] | {"position":{"x":41,"y":76,"z":45},"perk":"EXTRA_WEAPON","gold":1500} |
| perk_6 | perk | apartments | [-4,77,35] | [-3.5,76,34.5] | {"position":{"x":-4,"y":77,"z":35},"perk":"QUICK_FIRE","gold":1000} |
| perk_7 | perk | alley | [12,68,33] | [10.5,68,31.5] | {"position":{"x":11,"y":68,"z":33},"perk":"FAST_REVIVE","gold":500} |
| power_switch | power_switch | power_station | [6,83,43] | [5.5,82,42.5] | {"source_block":[69,2],"origin":"template"} |
| team_machine | team_machine | rooftop | [-40,83,51] | [-39.5,82.0625,50.5] | {"source_block":[77,1],"origin":"template"} |
| ultimate_machine | ultimate_machine | garden | [16,68,-32] | [16.5,67,-30.5] | {"source_block":[77,3],"origin":"Actual garden machine button flanked by anvils16/67/-33 and18/67/-33; hopper17/67/-32","click_blocks":[[16,68,-32],[16,67,-33],[18,67,-33],[17,67,-32]]} |
| weapon_4 | weapon | power_station | [3,83,58] | [3.5,82,57.5] | {"position":{"x":3,"y":83,"z":58},"weaponType":"ROCKET_LAUNCHER","purchasePrice":900,"refillPrice":400} |

### 玩家出生与五处箱位


```json
{
  "player_spawns": [
    {
      "position": [
        17.5,
        67,
        27.5
      ],
      "yaw": 180,
      "pitch": 0
    },
    {
      "position": [
        19.5,
        67,
        27.5
      ],
      "yaw": 180,
      "pitch": 0
    },
    {
      "position": [
        18.5,
        67,
        26.5
      ],
      "yaw": 180,
      "pitch": 0
    },
    {
      "position": [
        18.5,
        67,
        28.5
      ],
      "yaw": 180,
      "pitch": 0
    }
  ],
  "chest_sites": [
    {
      "site_id": "chest_hotel",
      "region_id": "hotel",
      "position": {
        "x": -9,
        "y": 67,
        "z": 23
      },
      "pair_blocks": [
        {
          "position": [
            -9,
            67,
            23
          ],
          "id": 54,
          "data": 5
        },
        {
          "position": [
            -9,
            67,
            24
          ],
          "id": 54,
          "data": 5
        }
      ],
      "interaction_stand": [
        -8.5,
        67,
        22.5
      ],
      "gold": 1000,
      "origin": "actual paired blocks in historical world + anchored region component",
      "original_server_location_certified": false
    },
    {
      "site_id": "chest_apartments",
      "region_id": "apartments",
      "position": {
        "x": -8,
        "y": 75,
        "z": 49
      },
      "pair_blocks": [
        {
          "position": [
            -8,
            75,
            49
          ],
          "id": 54,
          "data": 5
        },
        {
          "position": [
            -8,
            75,
            50
          ],
          "id": 54,
          "data": 5
        }
      ],
      "interaction_stand": [
        -7.5,
        75,
        48.5
      ],
      "gold": 1000,
      "origin": "actual paired blocks in historical world + anchored region component",
      "original_server_location_certified": false
    },
    {
      "site_id": "chest_office",
      "region_id": "office",
      "position": {
        "x": 34,
        "y": 75,
        "z": 47
      },
      "pair_blocks": [
        {
          "position": [
            34,
            75,
            47
          ],
          "id": 54,
          "data": 5
        },
        {
          "position": [
            34,
            75,
            48
          ],
          "id": 54,
          "data": 5
        }
      ],
      "interaction_stand": [
        34.5,
        75,
        46.5
      ],
      "gold": 1000,
      "origin": "actual paired blocks in historical world + anchored region component",
      "original_server_location_certified": false
    },
    {
      "site_id": "chest_gallery",
      "region_id": "gallery",
      "position": {
        "x": 39,
        "y": 75,
        "z": 65
      },
      "pair_blocks": [
        {
          "position": [
            39,
            75,
            65
          ],
          "id": 54,
          "data": 4
        },
        {
          "position": [
            39,
            75,
            66
          ],
          "id": 54,
          "data": 4
        }
      ],
      "interaction_stand": [
        37.5,
        76,
        64.5
      ],
      "gold": 1000,
      "origin": "actual paired blocks in historical world + anchored region component",
      "original_server_location_certified": false
    },
    {
      "site_id": "chest_power_station",
      "region_id": "power_station",
      "position": {
        "x": 5,
        "y": 82,
        "z": 49
      },
      "pair_blocks": [
        {
          "position": [
            5,
            82,
            49
          ],
          "id": 54,
          "data": 4
        },
        {
          "position": [
            5,
            82,
            50
          ],
          "id": 54,
          "data": 4
        }
      ],
      "interaction_stand": [
        4.5,
        82,
        49.5
      ],
      "gold": 1000,
      "origin": "actual paired blocks in historical world + anchored region component",
      "original_server_location_certified": false
    }
  ]
}
```

## 经济与机器参数

[完整参数 economy-adopted](../../implementation-kit/working-profile/data/economy-adopted.json)


```json
{
  "start_gold": 0,
  "rounding": "floor(base_gold * (1.5 if headshot and ranged else1) * (2 if DoubleGold active else1)) once at final step; Rifle headshot10 and DoubleGold headshot21",
  "event_unit": "one positive-damage hit per projectile/pellet per target; same projectile cannot reward same target twice; no reward after target already dead; penetration/chain distinct targets can reward separately",
  "kill_bonus": 0,
  "assist_bonus": 0,
  "dot_gold": 0,
  "child_rewards": {
    "Magma Cube": 0,
    "Silverfish": "weapon hit table",
    "Endermite": "weapon hit table"
  },
  "damage_overkill": "if target alive before valid hit and applied damage>0, use full event gold, not scaled by remainingHP",
  "repair": {
    "gold_per_board": 10,
    "per_player_per_round_cap": null,
    "cap_unit": "uncapped: each committed board pays10 base gold; DoubleGold pays20",
    "multiple_players": "first owner of current board gets reward; committed once when board restored"
  },
  "round_clear_gold": 0,
  "revive_gold": 0,
  "win_match_gold": 0,
  "shared_gold": false,
  "player_count_scaling": false,
  "prices": {
    "rifle": 500,
    "shotgun": 500,
    "sniper": 700,
    "ultimate_per_level": 1500,
    "chest": 1000,
    "power": 1000,
    "ammo_supply": 1000,
    "full_revive": 2000,
    "dragons_wrath_initial": 3000,
    "dragons_wrath_increment": 1000,
    "rocket_launcher": 900
  },
  "perk_prices": {
    "speed": 500,
    "extra_health": 1000,
    "fast_revive": 500,
    "flame_bullets": 750,
    "frozen_bullets": 1000,
    "extra_weapon": 1500,
    "quick_fire": 1000
  },
  "refill_prices": {
    "rifle": 250,
    "shotgun": 250,
    "sniper": 200,
    "rocket_launcher": 400
  },
  "refill_scope": "fills magazine and reserve to adopted capacities; no change to upgrades",
  "transaction": {
    "scope": "single-thread arena transaction + per-account ledger",
    "order": [
      "validate actor alive/region/power/item/state",
      "compute price and exact expected state revision",
      "check balance",
      "commit debit and effect atomically",
      "emit result UI",
      "record idempotency key"
    ],
    "failure": "no charge for invalid/no change; rollback on exception before commit; retries reuse transaction ID",
    "ledger": "integer Gold >=0; no client-authoritative amounts; append immutable transaction receipts",
    "wrath_price_scope": "per arena successful activations, reset next match",
    "ammo_machine_empty": "if every eligible target already full, reject without debit"
  },
  "arcade_rewards": "separate optional integration disabled by default; no fake Hypixel network currency",
  "author_choices": [
    "headshot rounding",
    "per-pellet unit",
    "kill/assist/DoT bonuses0",
    "repair cap100",
    "empty-effect transaction rejection",
    "uniform arena-wide Wrath escalation"
  ],
  "team_machine": {
    "shared_cooldown_ticks": 20,
    "ammo_targets": "all connected arena members including DOWNED/DEAD snapshots; no gold transfer",
    "wrath": {
      "delay_ticks": 40,
      "radius_blocks": 15,
      "center": "buyer feet XYZ captured at successful transaction",
      "distance": "3D squared<=225",
      "line_of_sight": false,
      "targets": "all live arena hostiles incl bosses and children in sphere at detonation",
      "effect": "lethal custom damage, no headshot; killer=buyer; no per-hit gold because not weapon hit",
      "buyer_dies_or_quits": "committed activation still resolves; match terminal cancels without retrospective refund"
    }
  },
  "insta_kill_reward": {
    "origin": "User2026-10-14 confirmed option1; project override of Wiki single-hit income",
    "rule": "ceil(remainingHP / resolved normal per-hit damage after headshot/family/part/armor) times floor(base gold * headshot1.5 * DoubleGold2); min1; bosses not instant; MagmaCube earns0; already paid hits not duplicated"
  }
}
```

## 技能和玩家参数

[完整参数 perks-player-adopted](../../implementation-kit/working-profile/data/perks-player-adopted.json)


```json
{
  "status": "evidence_first_with_marked_missing_edge_defaults",
  "perks": [
    {
      "id": "speed",
      "material": "SUGAR",
      "effect": {
        "potion": "SPEED",
        "amplifier": 0,
        "scope": "ALIVE only",
        "stack": "unique perk modifier"
      },
      "source": "source lore Speed I; vanilla equivalent +20% movement",
      "price": 500,
      "original_verified": false
    },
    {
      "id": "extra_health",
      "material": "GOLD_NUGGET",
      "effect": {
        "max_health_add": 10,
        "purchase_current_health": "add10 capped to new max; authored edge rule",
        "removal": "clamp current to reduced max, never reduce below1"
      },
      "source": "DE source+10HP",
      "price": 1000,
      "original_verified": false
    },
    {
      "id": "fast_revive",
      "material": "COOKIE",
      "effect": {
        "normal_ticks": 30,
        "fast_ticks": 6,
        "owner": "rescuer",
        "repeat_suppression": false
      },
      "source": "source candidate0.3s, user no suppression",
      "price": 500,
      "original_verified": false
    },
    {
      "id": "flame_bullets",
      "material": "BLAZE_POWDER",
      "effect": {
        "chance": 1,
        "fire_ticks": 40,
        "refresh": "max(current,40), no stacking",
        "damage": "vanilla1.8 burn ticker, no extra immediate damage",
        "immune_targets": "do not override explicit fire immunity"
      },
      "source": "lore ignition;40ticks selected from replica fire behavior, not original measurement",
      "price": 750,
      "original_verified": false
    },
    {
      "id": "frozen_bullets",
      "material": "GHAST_TEAR",
      "effect": {
        "chance": 1,
        "speed_multiplier": 0.75,
        "duration_ticks": 20,
        "refresh": "reset to20, one modifier",
        "boss_multiplier": 1,
        "immune_targets": [
          "Blaze"
        ]
      },
      "source": "source slow effect; exact duration/immunity authored fallback",
      "price": 1000,
      "original_verified": false
    },
    {
      "id": "extra_weapon",
      "material": "IRON_INGOT",
      "effect": {
        "slot": 3,
        "on_loss": "remove gun in slot3 when perk clears, no automatic replacement of slots1/2"
      },
      "source": "Japanese guide third-slot loss; user defers clearing until round boundary",
      "price": 1500,
      "original_verified": false
    },
    {
      "id": "quick_fire",
      "material": "REDSTONE",
      "effect": {
        "interval_multiplier": 0.75,
        "rounding": "ceil(base_fire_ticks*.75), minimum1",
        "reload_multiplier": 1,
        "change_weapon": "each gun independent cooldown; no reset on switching"
      },
      "source": "source25% fire rate wording; chooses25% shorter interval explicitly, source ambiguity retained; redstone from source icon rather than replica blaze rod",
      "price": 1000,
      "original_verified": false
    }
  ],
  "perk_limit": 3,
  "replace": "hold active perk slot6/7/8 and right-click different perk machine; charge new price, no refund; same perk no charge",
  "power_required": true,
  "player": {
    "base_max_health": 20,
    "absorption_sources": [],
    "walk_speed_bukkit": 0.2,
    "sprint": "vanilla",
    "sneak": "vanilla while alive",
    "held_gun_speed_modifier": 1,
    "hunger": 20,
    "saturation": 20,
    "food_depletion": false,
    "natural_regen": false,
    "regeneration": {
      "delay_after_applied_damage_ticks": 0,
      "heal_hp": 1,
      "interval_ticks": 12,
      "source": "Permanent Regeneration III: 1 HP every 12 simulation ticks (native 1.8.8 50 >> 2); no post-damage delay and damage does not reset the independent healing cadence. Native healing remains cancelled to avoid duplicate healing."
    },
    "environment_damage": {
      "fall": false,
      "drowning": false,
      "suffocation": false,
      "fire": "combat-applied fire only",
      "lava": false,
      "void": "safe-position recovery"
    },
    "friendly_fire": false,
    "self_explosion_damage": false,
    "spawn_invulnerability_ticks": 60,
    "death_effect_cleanup": "stop damage/regen/reload tasks, remove fire and temporary debuffs; retain owned perks according to user timing",
    "default_potions": {
      "mining_fatigue_amplifier": 4,
      "regeneration_amplifier": 2,
      "sources": [
        "https://hypixel.net/threads/massive-guide-zombies-what-you-need-to-know-30-postitive-ratings-2-helpers-responses.1218161/",
        "https://hypixel.net/threads/max-gold-digger.1297730/"
      ],
      "melee_pacing": "native 1.8 swing cycle, one accepted melee attack per swing; no weapon attack CD",
      "mining_fatigue_adoption": "Mining Fatigue V (amplifier 4), following recorded cast-downed-805.893 video HUD and replica tier 5. Historical forum claim of level I conflicts; V adopted for this implementation."
    }
  },
  "source_precedence": "observed icon/lore > legacy replica disagreement; all fallback edge values tagged here, not claimed official",
  "armor": {
    "shops": [
      {
        "source": {
          "position": {
            "x": -3,
            "y": 76,
            "z": -2
          },
          "price": 50,
          "part": "UPPER_BODY",
          "quality": "LEATHER"
        },
        "slots": [
          "HELMET",
          "CHESTPLATE"
        ]
      },
      {
        "source": {
          "position": {
            "x": -5,
            "y": 76,
            "z": 58
          },
          "price": 700,
          "part": "LOWER_BODY",
          "quality": "IRON"
        },
        "slots": [
          "LEGGINGS",
          "BOOTS"
        ]
      },
      {
        "source": {
          "position": {
            "x": -45,
            "y": 83,
            "z": 44
          },
          "price": 800,
          "part": "UPPER_BODY",
          "quality": "IRON"
        },
        "slots": [
          "HELMET",
          "CHESTPLATE"
        ]
      },
      {
        "source": {
          "position": {
            "x": 36,
            "y": 76,
            "z": 73
          },
          "price": 500,
          "part": "UPPER_BODY",
          "quality": "GOLD"
        },
        "slots": [
          "HELMET",
          "CHESTPLATE"
        ]
      },
      {
        "source": {
          "position": {
            "x": 56,
            "y": 76,
            "z": 41
          },
          "price": 75,
          "part": "LOWER_BODY",
          "quality": "LEATHER"
        },
        "slots": [
          "LEGGINGS",
          "BOOTS"
        ]
      }
    ],
    "durability_loss": false,
    "allow_downgrade": false,
    "mix": "each purchased pair replaces only its two slots",
    "protection": "vanilla1.8 armor points, no hidden enchantments",
    "purchase_full_price": true
  }
}
```

## 道具参数

[完整参数 powerups-adopted](../../implementation-kit/working-profile/data/powerups-adopted.json)


```json
{
  "status": "DE source kinds with explicit authored drop schedule",
  "types": {
    "max_ammo": {
      "material": "ARROW",
      "duration_ticks": 0,
      "effect": "all connected roster weapons, including DOWNED/DEAD inventory snapshots: fill clip/reserve; cancel reload; offline not affected"
    },
    "insta_kill": {
      "material": "SKULL_ITEM",
      "data": 0,
      "duration_ticks": 200,
      "effect": "valid positive hit kills nonboss hostile including children; boss uses normal damage; gold rewards one normal hit only"
    },
    "double_gold": {
      "material": "DOUBLE_PLANT",
      "data": 0,
      "duration_ticks": 600,
      "effect": "multiply eligible hit/repair gold by2; no purchases/refunds/stat rewards"
    }
  },
  "schedule": "every third nonboss round beginningR3: first eligible primary kill after50% of scheduled primaries spawned drops one item; rotate max_ammo,insta_kill,double_gold by match seeded offset; no child/boss drops",
  "drop_policy": "project fallback, not original probability claim",
  "position": "death position +Y0.7; floor-safe clamp",
  "pickup_radius": 1.5,
  "pickup_state": "ALIVE only; any teammate; first accepted touch",
  "lifetime_ticks": 1200,
  "blink_start_ticks": 1000,
  "blink_interval_ticks": 5,
  "stacking": "same effect refresh duration, no multiplication; different effects coexist",
  "boss_round_cleanup": "remove unclaimed drops at round-start with any BOSS-tagged wave",
  "recipients": "same arena only; spectators receive UI but cannot pick up"
}
```

## 菜单和物品

[完整参数 ui-layouts](../../implementation-kit/working-profile/data/ui-layouts.json)

| 武器 | 等级 | 材质:data | 名称键 | 描述键 | 附魔 | flags |
| --- | --- | --- | --- | --- | --- | --- |
| blow_dart | 0 | STONE_SPADE:0 | weapon.active.blow_dart.0 | ["legacy/Weapon/BlowDart/Lores/0","legacy/Weapon/BlowDart/Lores/1","legacy/Weapon/BlowDart/Lores/2"] | {} | 63 |
| blow_dart | 1 | STONE_SPADE:0 | weapon.active.blow_dart.1 | ["legacy/Weapon/BlowDart/Lores/0","legacy/Weapon/BlowDart/Lores/1","legacy/Weapon/BlowDart/Lores/2"] | {"DURABILITY":1} | 63 |
| elder_gun | 0 | SHEARS:0 | weapon.active.elder_gun.0 | ["legacy/Weapon/ElderGun/Lores/0","legacy/Weapon/ElderGun/Lores/1","legacy/Weapon/ElderGun/Lores/2"] | {} | 63 |
| elder_gun | 1 | SHEARS:0 | weapon.active.elder_gun.1 | ["legacy/Weapon/ElderGun/Lores/0","legacy/Weapon/ElderGun/Lores/1","legacy/Weapon/ElderGun/Lores/2"] | {"DURABILITY":1} | 63 |
| flamethrower | 0 | GOLD_HOE:0 | weapon.active.flamethrower.0 | ["legacy/Weapon/Flamethrower/Lores/0","legacy/Weapon/Flamethrower/Lores/1"] | {} | 63 |
| flamethrower | 1 | GOLD_HOE:0 | weapon.active.flamethrower.1 | ["legacy/Weapon/Flamethrower/Lores/0","legacy/Weapon/Flamethrower/Lores/1"] | {"DURABILITY":1} | 63 |
| gold_digger | 0 | GOLD_PICKAXE:0 | weapon.active.gold_digger.0 | ["weapon.gold_digger.description"] | {} | 63 |
| gold_digger | 1 | GOLD_PICKAXE:0 | weapon.active.gold_digger.1 | ["weapon.gold_digger.description"] | {"DURABILITY":1} | 63 |
| gold_digger | 2 | GOLD_PICKAXE:0 | weapon.active.gold_digger.2 | ["weapon.gold_digger.description"] | {"DURABILITY":1} | 63 |
| gold_digger | 3 | GOLD_PICKAXE:0 | weapon.active.gold_digger.3 | ["weapon.gold_digger.description"] | {"DURABILITY":1} | 63 |
| gold_digger | 4 | GOLD_PICKAXE:0 | weapon.active.gold_digger.4 | ["weapon.gold_digger.description"] | {"DURABILITY":1} | 63 |
| gold_digger | 5 | GOLD_PICKAXE:0 | weapon.active.gold_digger.5 | ["weapon.gold_digger.description"] | {"DURABILITY":1} | 63 |
| knife | 0 | IRON_SWORD:0 | weapon.active.knife.0 | [] | {} | 63 |
| knife | 1 | IRON_SWORD:0 | weapon.active.knife.1 | [] | {"DAMAGE_UNDEAD":2} | 63 |
| pistol | 0 | WOOD_HOE:0 | weapon.active.pistol.0 | ["legacy/Weapon/Pistol/Lores/0","legacy/Weapon/Pistol/Lores/1","legacy/Weapon/Pistol/Lores/2","legacy/Weapon/Pistol/Lores/3"] | {} | 63 |
| pistol | 1 | WOOD_HOE:0 | weapon.active.pistol.1 | ["legacy/Weapon/Pistol/Lores/0","legacy/Weapon/Pistol/Lores/1","legacy/Weapon/Pistol/Lores/2","legacy/Weapon/Pistol/Lores/3"] | {"DURABILITY":1} | 63 |
| rifle | 0 | STONE_HOE:0 | weapon.active.rifle.0 | ["legacy/Weapon/Rifle/Lores/0","legacy/Weapon/Rifle/Lores/1"] | {} | 63 |
| rifle | 1 | STONE_HOE:0 | weapon.active.rifle.1 | ["legacy/Weapon/Rifle/Lores/0","legacy/Weapon/Rifle/Lores/1"] | {"DURABILITY":1} | 63 |
| rocket_launcher | 0 | STONE_SPADE:0 | weapon.active.rocket_launcher.0 | ["legacy/Weapon/RocketLauncher/Lores/0","legacy/Weapon/RocketLauncher/Lores/1"] | {} | 63 |
| rocket_launcher | 1 | STONE_SPADE:0 | weapon.active.rocket_launcher.1 | ["legacy/Weapon/RocketLauncher/Lores/0","legacy/Weapon/RocketLauncher/Lores/1"] | {"DURABILITY":1} | 63 |
| shotgun | 0 | IRON_HOE:0 | weapon.active.shotgun.0 | ["legacy/Weapon/Shotgun/Lores/0","legacy/Weapon/Shotgun/Lores/1"] | {} | 63 |
| shotgun | 1 | IRON_HOE:0 | weapon.active.shotgun.1 | ["legacy/Weapon/Shotgun/Lores/0","legacy/Weapon/Shotgun/Lores/1"] | {"DURABILITY":1} | 63 |
| sniper | 0 | WOOD_SPADE:0 | weapon.active.sniper.0 | ["legacy/Weapon/Sniper/Lores/0","legacy/Weapon/Sniper/Lores/1","legacy/Weapon/Sniper/Lores/2"] | {} | 63 |
| sniper | 1 | WOOD_SPADE:0 | weapon.active.sniper.1 | ["legacy/Weapon/Sniper/Lores/0","legacy/Weapon/Sniper/Lores/1","legacy/Weapon/Sniper/Lores/2"] | {"DURABILITY":1} | 63 |
| the_puncher | 0 | DIAMOND_AXE:0 | weapon.active.the_puncher.0 | ["legacy/Weapon/ThePuncher/Lores/0","legacy/Weapon/ThePuncher/Lores/1","legacy/Weapon/ThePuncher/Lores/2"] | {} | 63 |
| the_puncher | 1 | DIAMOND_AXE:0 | weapon.active.the_puncher.1 | ["legacy/Weapon/ThePuncher/Lores/0","legacy/Weapon/ThePuncher/Lores/1","legacy/Weapon/ThePuncher/Lores/2"] | {"DURABILITY":1} | 63 |
| zombie_soaker | 0 | DIAMOND_HOE:0 | weapon.active.zombie_soaker.0 | ["legacy/Weapon/ZombieSoaker/Lores/0","legacy/Weapon/ZombieSoaker/Lores/1"] | {} | 63 |
| zombie_soaker | 1 | DIAMOND_HOE:0 | weapon.active.zombie_soaker.1 | ["legacy/Weapon/ZombieSoaker/Lores/0","legacy/Weapon/ZombieSoaker/Lores/1"] | {"DURABILITY":1} | 63 |
| zombie_zapper | 0 | DIAMOND_PICKAXE:0 | weapon.active.zombie_zapper.0 | ["legacy/Weapon/ZombieZapper/Lores/0","legacy/Weapon/ZombieZapper/Lores/1"] | {} | 63 |
| zombie_zapper | 1 | DIAMOND_PICKAXE:0 | weapon.active.zombie_zapper.1 | ["legacy/Weapon/ZombieZapper/Lores/0","legacy/Weapon/ZombieZapper/Lores/1"] | {"DURABILITY":1} | 63 |

### 菜单完整槽位和状态


```json
{
  "team": {
    "size": 27,
    "title_key": "TeamMachine/InventoryName",
    "items": [
      {
        "id": "ammo_supply",
        "slot": 11,
        "material": "ARROW",
        "data": 0,
        "amount": 1,
        "name_by_state": {
          "enabled": "team.ammo_supply.enabled",
          "insufficient_gold": "team.ammo_supply.insufficient_gold"
        },
        "lore": [
          "team.ammo_supply.lore.0",
          "blank",
          "menu.cost",
          "blank",
          "menu.purchase"
        ],
        "cost_initial": 1000,
        "action": "ammo_supply",
        "disabled_reasons": [
          "requires_power",
          "insufficient_gold",
          "no_targets",
          "not_alive"
        ],
        "disabled_last_line": "corresponding error key",
        "layout_origin": "27slot observed team machine, central golden apple confirmed; outer slots inherited source layout"
      },
      {
        "id": "full_revive",
        "slot": 13,
        "material": "GOLDEN_APPLE",
        "data": 0,
        "amount": 1,
        "name_by_state": {
          "enabled": "team.full_revive.enabled",
          "insufficient_gold": "team.full_revive.insufficient_gold"
        },
        "lore": [
          "team.full_revive.lore.0",
          "team.full_revive.lore.1",
          "blank",
          "menu.cost",
          "blank",
          "menu.purchase"
        ],
        "cost_initial": 2000,
        "action": "full_revive",
        "disabled_reasons": [
          "requires_power",
          "insufficient_gold",
          "no_targets",
          "not_alive"
        ],
        "disabled_last_line": "corresponding error key",
        "layout_origin": "27slot observed team machine, central golden apple confirmed; outer slots inherited source layout"
      },
      {
        "id": "dragons_wrath",
        "slot": 15,
        "material": "DRAGON_EGG",
        "data": 0,
        "amount": 1,
        "name_by_state": {
          "enabled": "team.dragons_wrath.enabled",
          "insufficient_gold": "team.dragons_wrath.insufficient_gold"
        },
        "lore": [
          "team.dragons_wrath.lore.0",
          "team.dragons_wrath.lore.1",
          "blank",
          "menu.cost",
          "blank",
          "menu.purchase"
        ],
        "cost_initial": 3000,
        "action": "dragons_wrath",
        "disabled_reasons": [
          "requires_power",
          "insufficient_gold",
          "no_targets",
          "not_alive"
        ],
        "disabled_last_line": "corresponding error key",
        "layout_origin": "27slot observed team machine, central golden apple confirmed; outer slots inherited source layout"
      },
      {
        "slot": 22,
        "material": "BARRIER",
        "name_key": "TeamMachine/CloseItem/DisplayName",
        "action": "close"
      }
    ],
    "visual_evidence": "video-visual-audit.json#team_layout"
  },
  "difficulty": {
    "size": 36,
    "title_key": "menu.difficulty",
    "items": [
      {
        "slot": 11,
        "material": "SKULL_ITEM",
        "data": 2,
        "name_key": "menu.difficulty.normal.name",
        "action": "select_normal",
        "lore": [
          "menu.select"
        ]
      },
      {
        "slot": 13,
        "material": "SKULL_ITEM",
        "data": 2,
        "name_key": "menu.difficulty.hard.name",
        "action": "select_hard",
        "lore": [
          "menu.select"
        ]
      },
      {
        "slot": 15,
        "material": "SKULL_ITEM",
        "data": 2,
        "name_key": "menu.difficulty.rip.name",
        "action": "select_rip",
        "lore": [
          "menu.select"
        ]
      },
      {
        "slot": 31,
        "material": "BARRIER",
        "name_key": "TeamMachine/CloseItem/DisplayName",
        "action": "close"
      }
    ],
    "slot_origin": "observed11/13/31 candidates;RIP15 chosen symmetry"
  },
  "teleport": {
    "size": 27,
    "title_key": "Spectator/Teleporter/InventoryName",
    "dynamic_player_slots": [
      10,
      12,
      14,
      16
    ],
    "material": "SKULL_ITEM",
    "data": 3,
    "skin": "target GameProfile",
    "name_template": "score.player",
    "action": "teleport to selected connected ALIVE teammate safe stand; remain spectator",
    "close_slot": 22
  },
  "spectator_settings": {
    "size": 9,
    "title_key": "spectator.settings",
    "items": [
      {
        "slot": 1,
        "material": "FEATHER",
        "name_key": "spectator.speed",
        "speed": 1,
        "fly_speed": 0.1,
        "action": "set_fly_speed"
      },
      {
        "slot": 3,
        "material": "FEATHER",
        "name_key": "spectator.speed",
        "speed": 2,
        "fly_speed": 0.2,
        "action": "set_fly_speed"
      },
      {
        "slot": 5,
        "material": "FEATHER",
        "name_key": "spectator.speed",
        "speed": 3,
        "fly_speed": 0.3,
        "action": "set_fly_speed"
      },
      {
        "slot": 7,
        "material": "FEATHER",
        "name_key": "spectator.speed",
        "speed": 4,
        "fly_speed": 0.4,
        "action": "set_fly_speed"
      }
    ]
  }
}
```

## 全部静态浮空字

[完整参数 holograms-adopted](../../implementation-kit/working-profile/data/holograms-adopted.json)

| ID | 区域 | 文字XYZ | 图标/XYZ | 文本键 | 参数 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| weapon_1 | apartments | [1.5,76.6,24.88] | ["WOOD_SPADE",[1.5,76.5,24.88]] | ["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"] | {"weaponName":"sniper","goldValue":700} | {"unowned":["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"],"owned":["Shop/Weapon/AmmoName","Shop/Weapon/NotUnlocked"]} |
| weapon_2 | office | [45.12,76.6,46.5] | ["IRON_HOE",[45.12,76.5,46.5]] | ["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"] | {"weaponName":"shotgun","goldValue":500} | {"unowned":["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"],"owned":["Shop/Weapon/AmmoName","Shop/Weapon/NotUnlocked"]} |
| weapon_3 | hotel | [-10.879999999999999,68.6,30.5] | ["STONE_HOE",[-10.879999999999999,68.5,30.5]] | ["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"] | {"weaponName":"rifle","goldValue":500} | {"unowned":["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"],"owned":["Shop/Weapon/AmmoName","Shop/Weapon/NotUnlocked"]} |
| armor_1 | hotel | [-2.88,75.5,-1.5] | ["LEATHER_CHESTPLATE",[-2.88,76.5,-1.5]] | ["armor.LEATHER.UPPER_BODY","Shop/Armor/NotUnlocked"] | {"goldValue":50} | {"unowned":["armor.LEATHER.UPPER_BODY","Shop/Armor/NotUnlocked"],"owned":["armor.LEATHER.UPPER_BODY","Shop/Armor/Unlocked"]} |
| armor_2 | apartments | [-4.5,75.5,58.88] | ["IRON_LEGGINGS",[-4.5,76.5,58.88]] | ["armor.IRON.LOWER_BODY","Shop/Armor/NotUnlocked"] | {"goldValue":700} | {"unowned":["armor.IRON.LOWER_BODY","Shop/Armor/NotUnlocked"],"owned":["armor.IRON.LOWER_BODY","Shop/Armor/Unlocked"]} |
| armor_3 | rooftop | [-44.88,82.5,44.5] | ["IRON_CHESTPLATE",[-44.88,83.5,44.5]] | ["armor.IRON.UPPER_BODY","Shop/Armor/NotUnlocked"] | {"goldValue":800} | {"unowned":["armor.IRON.UPPER_BODY","Shop/Armor/NotUnlocked"],"owned":["armor.IRON.UPPER_BODY","Shop/Armor/Unlocked"]} |
| armor_4 | gallery | [36.5,75.5,73.88] | ["GOLD_CHESTPLATE",[36.5,76.5,73.88]] | ["armor.GOLD.UPPER_BODY","Shop/Armor/NotUnlocked"] | {"goldValue":500} | {"unowned":["armor.GOLD.UPPER_BODY","Shop/Armor/NotUnlocked"],"owned":["armor.GOLD.UPPER_BODY","Shop/Armor/Unlocked"]} |
| armor_5 | office | [56.88,75.5,41.5] | ["LEATHER_LEGGINGS",[56.88,76.5,41.5]] | ["armor.LEATHER.LOWER_BODY","Shop/Armor/NotUnlocked"] | {"goldValue":75} | {"unowned":["armor.LEATHER.LOWER_BODY","Shop/Armor/NotUnlocked"],"owned":["armor.LEATHER.LOWER_BODY","Shop/Armor/Unlocked"]} |
| perk_1 | hotel | [16.38,76.85,-11.5] | ["GHAST_TEAR",[16.38,76.75,-11.5]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"frozen_bullets","goldValue":1000} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| perk_2 | gallery | [15.62,76.85,48.5] | ["SUGAR",[15.62,76.75,48.5]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"speed","goldValue":500} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| perk_3 | rooftop | [-15.62,83.85,45.5] | ["GOLD_NUGGET",[-15.62,83.75,45.5]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"extra_health","goldValue":1000} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| perk_4 | hotel | [9.5,69.85,5.62] | ["BLAZE_POWDER",[9.5,69.75,5.62]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"flame_bullets","goldValue":750} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| perk_5 | office | [41.38,76.85,45.5] | ["IRON_INGOT",[41.38,76.75,45.5]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"extra_weapon","goldValue":1500} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| perk_6 | apartments | [-3.38,77.85,35.5] | ["REDSTONE",[-3.38,77.75,35.5]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"quick_fire","goldValue":1000} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| perk_7 | alley | [12.62,68.85,33.5] | ["COOKIE",[12.62,68.75,33.5]] | ["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"] | {"perkName":"fast_revive","goldValue":500} | {"off":["Shop/Perks/HologramHeader","Shop/Perks/InactiveHologramFooter"],"on":["Shop/Perks/HologramHeader","Shop/Perks/ActiveHologramFooter"],"owned":["Shop/Perks/HologramHeader","Shop/Perks/Unlocked"]} |
| power_switch | power_station | [6.5,83.1,43.5] | [null,[6.5,83.0,43.5]] | ["PowerSwitch/HologramHeader","PowerSwitch/ActiveHologramFooter"] | {"goldValue":1000} | {"off":["PowerSwitch/HologramHeader","PowerSwitch/InactiveHologramFooter"],"on":["PowerSwitch/HologramHeader","PowerSwitch/ActiveHologramFooter"]} |
| team_machine | rooftop | [-39.5,83.1,51.5] | [null,[-39.5,83.0,51.5]] | ["TeamMachine/HologramHeader","TeamMachine/ActiveHologramFooter"] | {} | {"off":["TeamMachine/HologramHeader","TeamMachine/InactiveHologramFooter"],"on":["TeamMachine/HologramHeader","TeamMachine/ActiveHologramFooter"]} |
| ultimate_machine | garden | [17.5,69.1,-31.8] | [null,[17.5,69,-31.8]] | ["UltimateMachine/HologramHeader","UltimateMachine/ActiveHologramFooter"] | {"goldValue":1500} | {"off":["UltimateMachine/HologramHeader","UltimateMachine/InactiveHologramFooter"],"on":["UltimateMachine/HologramHeader","UltimateMachine/ActiveHologramFooter"]} |
| chest_hotel | hotel | [-8.5,69.1,24.0] | [null,null] | ["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"] | {"goldValue":1000} | {"Inactive":["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"],"Active":["WeaponsChest/Active/Hologram/0","WeaponsChest/Active/Hologram/1","WeaponsChest/Active/Hologram/2"],"ActiveFinished":["WeaponsChest/ActiveFinished/Hologram/0","WeaponsChest/ActiveFinished/Hologram/1","WeaponsChest/ActiveFinished/Hologram/2","WeaponsChest/ActiveFinished/Hologram/3","WeaponsChest/ActiveFinished/Hologram/4"]} |
| chest_apartments | apartments | [-7.5,77.1,50.0] | [null,null] | ["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"] | {"goldValue":1000} | {"Inactive":["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"],"Active":["WeaponsChest/Active/Hologram/0","WeaponsChest/Active/Hologram/1","WeaponsChest/Active/Hologram/2"],"ActiveFinished":["WeaponsChest/ActiveFinished/Hologram/0","WeaponsChest/ActiveFinished/Hologram/1","WeaponsChest/ActiveFinished/Hologram/2","WeaponsChest/ActiveFinished/Hologram/3","WeaponsChest/ActiveFinished/Hologram/4"]} |
| chest_office | office | [34.5,77.1,48.0] | [null,null] | ["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"] | {"goldValue":1000} | {"Inactive":["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"],"Active":["WeaponsChest/Active/Hologram/0","WeaponsChest/Active/Hologram/1","WeaponsChest/Active/Hologram/2"],"ActiveFinished":["WeaponsChest/ActiveFinished/Hologram/0","WeaponsChest/ActiveFinished/Hologram/1","WeaponsChest/ActiveFinished/Hologram/2","WeaponsChest/ActiveFinished/Hologram/3","WeaponsChest/ActiveFinished/Hologram/4"]} |
| chest_gallery | gallery | [39.5,77.1,66.0] | [null,null] | ["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"] | {"goldValue":1000} | {"Inactive":["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"],"Active":["WeaponsChest/Active/Hologram/0","WeaponsChest/Active/Hologram/1","WeaponsChest/Active/Hologram/2"],"ActiveFinished":["WeaponsChest/ActiveFinished/Hologram/0","WeaponsChest/ActiveFinished/Hologram/1","WeaponsChest/ActiveFinished/Hologram/2","WeaponsChest/ActiveFinished/Hologram/3","WeaponsChest/ActiveFinished/Hologram/4"]} |
| chest_power_station | power_station | [5.5,84.1,50.0] | [null,null] | ["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"] | {"goldValue":1000} | {"Inactive":["WeaponsChest/Inactive/Hologram/0","WeaponsChest/Inactive/Hologram/1"],"Active":["WeaponsChest/Active/Hologram/0","WeaponsChest/Active/Hologram/1","WeaponsChest/Active/Hologram/2"],"ActiveFinished":["WeaponsChest/ActiveFinished/Hologram/0","WeaponsChest/ActiveFinished/Hologram/1","WeaponsChest/ActiveFinished/Hologram/2","WeaponsChest/ActiveFinished/Hologram/3","WeaponsChest/ActiveFinished/Hologram/4"]} |
| door_1 | ["alley","hotel"] | [11.5,71.0,21.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"hotel","goldValue":750} | closed door only; localized target region from querying side |
| door_2 | ["alley","office"] | [26.5,71.0,43.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"office","goldValue":500} | closed door only; localized target region from querying side |
| door_3 | ["hotel","garden"] | [17.5,71.0,-7.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"garden","goldValue":500} | closed door only; localized target region from querying side |
| door_4 | ["hotel","apartments"] | [7.5,78.0,3.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"apartments","goldValue":750} | closed door only; localized target region from querying side |
| door_5 | ["apartments","power_station"] | [-7.5,79.0,30.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"power_station","goldValue":1000} | closed door only; localized target region from querying side |
| door_6 | ["power_station","gallery"] | [14.5,78.5,54.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"gallery","goldValue":750} | closed door only; localized target region from querying side |
| door_7 | ["office","gallery"] | [36.5,78.0,57.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"gallery","goldValue":750} | closed door only; localized target region from querying side |
| door_8 | ["power_station","rooftop"] | [-13.5,85.0,54.5] | [null,null] | ["door.name","door.cost"] | {"doorName":"rooftop","goldValue":750} | closed door only; localized target region from querying side |
| weapon_4 | power_station | [3.5,83.6,58.88] | ["STONE_SPADE",[3.5,83.5,58.88]] | ["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"] | {"weaponName":"rocket_launcher","goldValue":900} | {"unowned":["Shop/Weapon/Name","Shop/Weapon/NotUnlocked"],"owned":["Shop/Weapon/AmmoName","Shop/Weapon/NotUnlocked"]} |

## 全部声音和粒子事件

[完整参数 effects-adopted](../../implementation-kit/working-profile/data/effects-adopted.json)

| 事件 | 1.8声音 | 音量 | 音高 | delay/repeats | 听众 | 粒子 | 最终颜色绑定 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| weapon.pistol.attack | IRONGOLEM_HIT | 0.6 | 1.2 | [0,1] | arena_nearby_24 | bullet | {"particle_profiles":["bullet"],"colors":["米灰到棕橙"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.rifle.attack | FIREWORK_BLAST | 0.6 | 1.55 | [0,1] | arena_nearby_24 | rifle | {"particle_profiles":["rifle"],"colors":["白色闪光"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.shotgun.attack | EXPLODE | 0.6 | 1.2 | [0,1] | arena_nearby_24 | shotgun | {"particle_profiles":["shotgun"],"colors":["黑灰烟雾"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.flamethrower.attack | FIRE | 0.6 | 1.2 | [0,1] | arena_nearby_24 | fire | {"particle_profiles":["fire"],"colors":["橙黄火焰"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.zombie_soaker.attack | SLIME_ATTACK | 0.6 | 1.2 | [0,1] | arena_nearby_24 | water | {"particle_profiles":["water"],"colors":["蓝色水滴"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.rocket_launcher.attack | SHOOT_ARROW | 0.7 | 0.65 | [0,1] | arena_nearby_24 | rocket_trail | {"particle_profiles":["rocket_trail"],"colors":["黑灰烟雾"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.elder_gun.attack | GHAST_FIREBALL | 0.55 | 1.65 | [0,1] | arena_nearby_24 | elder | {"particle_profiles":["elder"],"colors":["青蓝到青绿"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.blow_dart.attack | SHOOT_ARROW | 0.45 | 1.8 | [0,1] | arena_nearby_24 | dart | {"particle_profiles":["dart"],"colors":["绿色黏液碎片"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.sniper.attack | FIREWORK_LARGE_BLAST | 0.8 | 0.65 | [0,1] | arena_nearby_24 | sniper | {"particle_profiles":["sniper"],"colors":["白色闪光"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.the_puncher.attack | IRONGOLEM_THROW | 0.65 | 0.8 | [0,1] | arena_nearby_24 | punch | {"particle_profiles":["punch"],"colors":["白灰云雾"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.zombie_zapper.attack | FIREWORK_TWINKLE | 0.6 | 1.1 | [0,1] | arena_nearby_24 | zapper | {"particle_profiles":["zapper"],"colors":["青蓝到青绿"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.knife.attack | — | 0 | 1.0 | [0,1] | arena_nearby_24 | knife | {"particle_profiles":["knife"],"colors":["米灰到棕橙"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.gold_digger.attack | DIG_STONE | 0.55 | 1.2 | [0,1] | arena_nearby_24 | gold | {"particle_profiles":["gold"],"colors":["米灰到棕橙"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.reload_start | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.reload_end | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.empty | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.headshot | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| rescue.start | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| rescue.progress | — | 0 | 1.0 | [0,1] | arena_all | rescue_progress | {"particle_profiles":["rescue_progress"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| rescue.cancel | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| rescue.success | — | 0 | 1.0 | [0,1] | arena_all | interaction | {"particle_profiles":["interaction"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| round.start | WITHER_SPAWN | 0.35 | 1.3 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| round.clear | LEVEL_UP | 0.8 | 1 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| match.win | ENDERDRAGON_DEATH | 0.8 | 1 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| match.lose | ENDERDRAGON_DEATH | 0.8 | 1 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| player.downed | HURT_FLESH | 0.9 | 1 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| player.fully_dead | HURT_FLESH | 0.9 | 1 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| player.round_respawn | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| player.machine_revive | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| player.reconnect | — | 0 | 1.0 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.open | CHEST_OPEN | 0.45 | 1 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.close | CHEST_CLOSE | 0.45 | 1 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.roll | ORB_PICKUP | 0.45 | 1.3 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.award | NOTE_PLING | 0.45 | 1.5 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.claim | ORB_PICKUP | 0.45 | 1.1 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.expire | CHEST_CLOSE | 0.45 | 0.8 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| chest.migrate | — | 0.45 | 0.8 | [0,1] | arena_all | chest_migrate | {"particle_profiles":["chest_migrate"],"colors":["微蓝白色符文"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| shop.success | ORB_PICKUP | 0.45 | 1.2 | [0,1] | arena_all | — | {"particle_profiles":["interaction"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| shop.no_money | NOTE_BASS | 0.45 | 0.8 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| shop.invalid | NOTE_BASS | 0.45 | 0.8 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| shop.cooldown | NOTE_STICKS | 0.45 | 0.8 | [0,1] | arena_all | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| door.open | DOOR_OPEN | 0.45 | 1 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| power.on | BLAZE_DEATH | 0.45 | 1 | [0,1] | arena_all | — | {"particle_profiles":["interaction"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| team_machine.purchase | ORB_PICKUP | 0.45 | 1.2 | [0,1] | arena_all | — | {"particle_profiles":["interaction"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| ultimate.purchase | ORB_PICKUP | 0.45 | 1.2 | [0,1] | arena_all | — | {"particle_profiles":["interaction"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| powerup.pickup | ORB_PICKUP | 0.45 | 1.3 | [0,1] | arena_all | — | {"particle_profiles":["interaction"],"colors":["绿色星形"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| window.break | ZOMBIE_WOOD | 0.45 | 0.8 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| window.repair | ZOMBIE_WOOD | 0.45 | 1.2 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| window.repaired | ANVIL_USE | 0.45 | 1.5 | [0,1] | arena_nearby_24 | — | {"particle_profiles":[],"colors":[],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| mob.skill | FIZZ | 0.3 | 0.9 | [0,1] | arena_nearby_24 | — | {"particle_profiles":["fire_charge","guardian_charge"],"colors":["橙黄火焰","青蓝到青绿"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| mob.split | FIZZ | 0.3 | 1.3 | [0,1] | arena_nearby_24 | — | {"particle_profiles":["ender_split","magma_split","silverfish_spawn"],"colors":["紫色末影粒子","橙黄火焰","紫红法术"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |
| weapon.rocket.impact | EXPLODE | 0.5 | 1 | [0,1] | arena_nearby_24 | rocket_impact | {"particle_profiles":["rocket_impact"],"colors":["白灰爆炸"],"when_empty":"no extra particle color; sound-only or native entity/UI effect","dispatch":"resolve registry and interaction/mob bindings together; deduplicate same preset/event/tick"} |

## 全部粒子预设

[完整参数 particle-presets](../../implementation-kit/working-profile/data/particle-presets.json)

### bullet


```json
{
  "particle_1_8": "CRIT",
  "geometry": "line",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.5,
  "max_points": 48,
  "duration_ticks": 1,
  "color": {
    "family_zh": "米灰到棕橙",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "s in[.6,.9);RGB=(s,s,s), green*=.96 and blue*=.9 each update",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### rifle


```json
{
  "particle_1_8": "FIREWORKS_SPARK",
  "geometry": "line",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.65,
  "max_points": 48,
  "duration_ticks": 1,
  "color": {
    "family_zh": "白色闪光",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "default SparkFX tint white; no server firework RGB NBT supplied by this particle packet",
    "source": "sources/particle-color-reference/EntityFirework.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### shotgun


```json
{
  "particle_1_8": "SMOKE_NORMAL",
  "geometry": "actual_pellet_lines",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 1,
  "max_points": 36,
  "duration_ticks": 1,
  "color": {
    "family_zh": "黑灰烟雾",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(s,s,s),s in[0,.3)",
    "source": "sources/particle-color-reference/EntitySmokeFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### fire


```json
{
  "particle_1_8": "FLAME",
  "geometry": "actual_hit_ray",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.35,
  "max_points": 28,
  "duration_ticks": 1,
  "color": {
    "family_zh": "橙黄火焰",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(1,1,1); orange/yellow comes from flame texture; brightness evolves",
    "source": "sources/particle-color-reference/EntityFlameFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### water


```json
{
  "particle_1_8": "WATER_DROP",
  "geometry": "actual_hit_ray",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.3,
  "max_points": 36,
  "duration_ticks": 1,
  "color": {
    "family_zh": "蓝色水滴",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(1,1,1); blue comes from particle atlas cells19..22",
    "source": "sources/particle-color-reference/EntityRainFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### rocket_trail


```json
{
  "particle_1_8": "SMOKE_NORMAL",
  "geometry": "projectile_position",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "interval_ticks": 2,
  "max_points": 2,
  "duration_ticks": "until impact or projectile removal",
  "color": {
    "family_zh": "黑灰烟雾",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(s,s,s),s in[0,.3)",
    "source": "sources/particle-color-reference/EntitySmokeFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### rocket_impact


```json
{
  "particle_1_8": "EXPLOSION_LARGE",
  "geometry": "point",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "max_points": 1,
  "duration_ticks": 1,
  "color": {
    "family_zh": "白灰爆炸",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(s,s,s),s in[.4,1); explosion animation texture",
    "source": "sources/particle-color-reference/EntityLargeExplodeFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### elder


```json
{
  "particle_1_8": "CRIT_MAGIC",
  "geometry": "line",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.35,
  "max_points": 64,
  "duration_ticks": 1,
  "color": {
    "family_zh": "青蓝到青绿",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "MagicFactory multiplies initial CRIT RGB by(.3,.8,1); client aging changes G/B",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### dart


```json
{
  "particle_1_8": "SLIME",
  "geometry": "line",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.7,
  "max_points": 24,
  "duration_ticks": 1,
  "color": {
    "family_zh": "绿色黏液碎片",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "SlimeFactory uses slime_ball item texture with white tint",
    "source": "sources/particle-color-reference/EntityBreakingFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### sniper


```json
{
  "particle_1_8": "FIREWORKS_SPARK",
  "geometry": "line",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.8,
  "max_points": 64,
  "duration_ticks": 1,
  "color": {
    "family_zh": "白色闪光",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "default SparkFX tint white; no server firework RGB NBT supplied by this particle packet",
    "source": "sources/particle-color-reference/EntityFirework.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### punch


```json
{
  "particle_1_8": "CLOUD",
  "geometry": "horizontal_ring",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius_start": 0.2,
  "radius_end": 1.2,
  "samples": 12,
  "duration_ticks": 4,
  "interval_ticks": 2,
  "max_points": 24,
  "color": {
    "family_zh": "白灰云雾",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(s,s,s),s in[.7,1]",
    "source": "sources/particle-color-reference/EntityCloudFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### knife


```json
{
  "particle_1_8": "CRIT",
  "geometry": "hit_point",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "max_points": 3,
  "duration_ticks": 1,
  "color": {
    "family_zh": "米灰到棕橙",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "s in[.6,.9);RGB=(s,s,s), green*=.96 and blue*=.9 each update",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### gold


```json
{
  "particle_1_8": "CRIT",
  "geometry": "line",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.5,
  "max_points": 48,
  "duration_ticks": 1,
  "color": {
    "family_zh": "米灰到棕橙",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "s in[.6,.9);RGB=(s,s,s), green*=.96 and blue*=.9 each update",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### zapper


```json
{
  "particle_1_8": "CRIT_MAGIC",
  "geometry": "segmented_chain",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "step_blocks": 0.35,
  "transverse_jitter": 0.08,
  "max_points": 64,
  "duration_ticks": 2,
  "seed": "shot_id; endpoints fixed to actual hit targets; no new target search for visuals",
  "color": {
    "family_zh": "青蓝到青绿",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "MagicFactory multiplies initial CRIT RGB by(.3,.8,1); client aging changes G/B",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### fire_charge


```json
{
  "particle_1_8": "FLAME",
  "geometry": "horizontal_ring",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius_start": 0.3,
  "radius_end": 1.3,
  "samples": 16,
  "duration_ticks": 20,
  "interval_ticks": 4,
  "max_points": 80,
  "color": {
    "family_zh": "橙黄火焰",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(1,1,1); orange/yellow comes from flame texture; brightness evolves",
    "source": "sources/particle-color-reference/EntityFlameFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### magma_split


```json
{
  "particle_1_8": "FLAME",
  "geometry": "horizontal_ring",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius_start": 0.2,
  "radius_end": 0.9,
  "samples": 12,
  "duration_ticks": 8,
  "interval_ticks": 2,
  "max_points": 48,
  "color": {
    "family_zh": "橙黄火焰",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(1,1,1); orange/yellow comes from flame texture; brightness evolves",
    "source": "sources/particle-color-reference/EntityFlameFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### ender_split


```json
{
  "particle_1_8": "PORTAL",
  "geometry": "double_helix",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius": 0.4,
  "height": 1.2,
  "turns": 1,
  "samples_per_strand": 10,
  "duration_ticks": 8,
  "interval_ticks": 2,
  "max_points": 80,
  "color": {
    "family_zh": "紫色末影粒子",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(.9s,.3s,s),s in[.4,1)",
    "source": "sources/particle-color-reference/EntityPortalFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### silverfish_spawn


```json
{
  "particle_1_8": "SPELL_WITCH",
  "geometry": "point",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "max_points": 5,
  "duration_ticks": 1,
  "color": {
    "family_zh": "紫红法术",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(s,0,s),s in[.35,.85)",
    "source": "sources/particle-color-reference/EntitySpellParticleFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### guardian_charge


```json
{
  "particle_1_8": "CRIT_MAGIC",
  "geometry": "horizontal_ring",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius_start": 0.2,
  "radius_end": 1,
  "samples": 12,
  "duration_ticks": 16,
  "interval_ticks": 4,
  "max_points": 48,
  "color": {
    "family_zh": "青蓝到青绿",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "MagicFactory multiplies initial CRIT RGB by(.3,.8,1); client aging changes G/B",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### mob_hit


```json
{
  "particle_1_8": "CRIT",
  "geometry": "hit_point",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "max_points": 2,
  "duration_ticks": 1,
  "color": {
    "family_zh": "米灰到棕橙",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "s in[.6,.9);RGB=(s,s,s), green*=.96 and blue*=.9 each update",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### mob_death


```json
{
  "particle_1_8": "SMOKE_NORMAL",
  "geometry": "point",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "max_points": 5,
  "duration_ticks": 1,
  "color": {
    "family_zh": "黑灰烟雾",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(s,s,s),s in[0,.3)",
    "source": "sources/particle-color-reference/EntitySmokeFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### interaction


```json
{
  "particle_1_8": "VILLAGER_HAPPY",
  "geometry": "horizontal_ring",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius_start": 0.35,
  "radius_end": 0.65,
  "samples": 8,
  "duration_ticks": 4,
  "interval_ticks": 2,
  "max_points": 16,
  "color": {
    "family_zh": "绿色星形",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "HappyVillagerFactory uses atlas82 with RGB=(1,1,1); color is in texture",
    "source": "sources/particle-color-reference/EntityAuraFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### chest_migrate


```json
{
  "particle_1_8": "ENCHANTMENT_TABLE",
  "geometry": "double_helix",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius": 0.45,
  "height": 1.4,
  "turns": 1.5,
  "samples_per_strand": 12,
  "duration_ticks": 20,
  "interval_ticks": 4,
  "max_points": 120,
  "color": {
    "family_zh": "微蓝白色符文",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "RGB=(.9s,.9s,s),s in[.4,1); atlas glyph225..250",
    "source": "sources/particle-color-reference/EntityEnchantmentTableParticleFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### rescue_progress


```json
{
  "particle_1_8": "VILLAGER_HAPPY",
  "geometry": "horizontal_ring",
  "count_per_point": 1,
  "offset": [
    0,
    0,
    0
  ],
  "speed": 0,
  "packet_data": [],
  "radius_start": 0.45,
  "radius_end": 0.45,
  "samples": 8,
  "duration_ticks": "while valid rescue owner",
  "interval_ticks": 10,
  "max_points": 8,
  "color": {
    "family_zh": "绿色星形",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "HappyVillagerFactory uses atlas82 with RGB=(1,1,1); color is in texture",
    "source": "sources/particle-color-reference/EntityAuraFX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### empowered_smoke


```json
{
  "particle_1_8": "SMOKE_NORMAL",
  "geometry": "point",
  "count_per_point": 4,
  "offset": [
    0.16,
    0.06,
    0.16
  ],
  "speed": 0.015,
  "packet_data": [],
  "max_points": 1,
  "duration_ticks": 1,
  "color": {
    "family_zh": "头顶灰黑烟雾",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "s in[.6,.9);RGB=(s,s,s), green*=.96 and blue*=.9 each update",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### head_flame


```json
{
  "particle_1_8": "FLAME",
  "geometry": "point",
  "count_per_point": 4,
  "offset": [
    0.16,
    0.06,
    0.16
  ],
  "speed": 0.015,
  "packet_data": [],
  "max_points": 1,
  "duration_ticks": 1,
  "color": {
    "family_zh": "头顶橙黄火焰",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "native FLAME texture and tint",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### head_guardian


```json
{
  "particle_1_8": "WATER_DROP",
  "geometry": "point",
  "count_per_point": 4,
  "offset": [
    0.16,
    0.06,
    0.16
  ],
  "speed": 0.015,
  "packet_data": [],
  "max_points": 1,
  "duration_ticks": 1,
  "color": {
    "family_zh": "头顶青蓝水滴",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "native WATER_DROP texture and tint",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### head_portal


```json
{
  "particle_1_8": "PORTAL",
  "geometry": "point",
  "count_per_point": 4,
  "offset": [
    0.16,
    0.06,
    0.16
  ],
  "speed": 0.015,
  "packet_data": [],
  "max_points": 1,
  "duration_ticks": 1,
  "color": {
    "family_zh": "头顶紫色传送粒子",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "native PORTAL texture and tint",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

### head_witch


```json
{
  "particle_1_8": "SPELL_WITCH",
  "geometry": "point",
  "count_per_point": 4,
  "offset": [
    0.16,
    0.06,
    0.16
  ],
  "speed": 0.015,
  "packet_data": [],
  "max_points": 1,
  "duration_ticks": 1,
  "color": {
    "family_zh": "头顶紫色魔法粒子",
    "mode": "native_1_8_9_texture_and_tint",
    "client_tint_rule": "native SPELL_WITCH texture and tint",
    "source": "sources/particle-color-reference/EntityCrit2FX.java",
    "server_rgb_override": null,
    "hypixel_original_verified": false,
    "adoption": "user_authorized_project_effect",
    "same_at_all_weapon_levels": true
  }
}
```

## 颜色字典

[完整参数 color-contract](../../implementation-kit/working-profile/data/color-contract.json)


```json
{
  "palette": {
    "0": {
      "name": "黑",
      "hex": "#000000"
    },
    "1": {
      "name": "深蓝",
      "hex": "#0000AA"
    },
    "2": {
      "name": "深绿",
      "hex": "#00AA00"
    },
    "3": {
      "name": "深青",
      "hex": "#00AAAA"
    },
    "4": {
      "name": "深红",
      "hex": "#AA0000"
    },
    "5": {
      "name": "紫",
      "hex": "#AA00AA"
    },
    "6": {
      "name": "金",
      "hex": "#FFAA00"
    },
    "7": {
      "name": "灰",
      "hex": "#AAAAAA"
    },
    "8": {
      "name": "深灰",
      "hex": "#555555"
    },
    "9": {
      "name": "蓝",
      "hex": "#5555FF"
    },
    "a": {
      "name": "绿",
      "hex": "#55FF55"
    },
    "b": {
      "name": "青",
      "hex": "#55FFFF"
    },
    "c": {
      "name": "红",
      "hex": "#FF5555"
    },
    "d": {
      "name": "浅紫",
      "hex": "#FF55FF"
    },
    "e": {
      "name": "黄",
      "hex": "#FFFF55"
    },
    "f": {
      "name": "白",
      "hex": "#FFFFFF"
    }
  },
  "styles": {
    "l": "bold",
    "o": "italic",
    "n": "underline",
    "m": "strikethrough",
    "k": "obfuscated",
    "r": "reset to container default and clear styles"
  },
  "dynamic_tokens": {
    "displayName/revivedDisplayName": "preserve trusted player display color/rank component; project fallback gray &7; never force white, never accept player-injected formatting",
    "name": "context-specific mob/boss or rescuer display component; ordinary mob chat name uses &f fallback, bosses use BombieName/InfernoName/TheBroodmotherName; Guardian &b and Lil Bombie &c visually supported. Restore following literal style explicitly",
    "weaponName": "plain localized name in shop heading/purchase/upgrade fragments where caller sets color; colored item name for chest reward/claim placeholders without color; Puncher/Knife green, other guns gold",
    "perkName/armorName/doorName": "plain localized string; outer template sets style",
    "effectName": "Double Gold &6, Max Ammo &9, Insta Kill &c",
    "status_color": "trusted player color for player name; state rendered separately: &6gold amount,&eREVIVE,&cDEAD/QUIT",
    "difficulty": "Normal &a,Hard &c,RIP &4; choice except Hard color corroborated",
    "numeric_and_other_tokens": "unformatted numeric/plain text, inherit exact surrounding fragment; no section-sign injection"
  },
  "native_nonparticle": [
    {
      "id": "bossbar_fill",
      "color": "vanilla1.8 purple/magenta GUI texture",
      "status": "visual_native",
      "evidence": "assets/reference/10134b9d6e50-sumo-second-double-gold-1801.280.jpg"
    },
    {
      "id": "entity_hurt",
      "color": "red overlay",
      "status": "native_client"
    },
    {
      "id": "enchant_glint",
      "color": "vanilla purple animated item overlay",
      "status": "video_corrob",
      "evidence": "video-visual-audit.json#weapon_upgrade"
    },
    {
      "id": "downed_vignette",
      "color": "red world-border warning vignette",
      "status": "project_authored"
    },
    {
      "id": "fire_overlay",
      "color": "orange/yellow flame texture",
      "status": "native_client"
    },
    {
      "id": "ammo_xp_number",
      "color": "native XP #80FF20 with black outline, GuiIngame.java:438",
      "status": "visual_native",
      "evidence": "working-profile/sources/video-visual-check/moon-0010-round1.jpg"
    },
    {
      "id": "match_win_lose",
      "color": "no added dragon beam/dragon entity; sound ENDERDRAGON_DEATH only; title Win&a/Lose&c",
      "status": "existing_project_contract"
    }
  ]
}
```

## 全部基础双语文本

[完整参数 ui-catalog](../../implementation-kit/working-profile/data/ui-catalog.json)

表内&色码是规范性源码，不应在文档渲染器替换成实际文字颜色。原版证据强弱详见源字段color_review。

| key | en_us | zh_cn | 采用颜色依据 |
| --- | --- | --- | --- |
| legacy/Weapon/Knife/DisplayName | &aKnife | &a小刀 | replica_source_adopted |
| legacy/Weapon/Pistol/DisplayName | &6Pistol | &6手枪 | replica_source_adopted |
| legacy/Weapon/Pistol/UltimateDisplayName | &6&lUltimate Pistol | &6&l强化手枪 | replica_source_adopted |
| legacy/Weapon/Pistol/Lores/0 | &7This is your starter gun. You're | &7这是你的初始武器。 | replica_source_adopted |
| legacy/Weapon/Pistol/Lores/1 | &7gonna want to upgrade this at | &7你迟早需要强化它， | replica_source_adopted |
| legacy/Weapon/Pistol/Lores/2 | &7some point, or may Notch save | &7否则就只能祈求Notch | replica_source_adopted |
| legacy/Weapon/Pistol/Lores/3 | &7your soul. | &7拯救你的灵魂了。 | replica_source_adopted |
| legacy/Weapon/Rifle/DisplayName | &6Rifle | &6步枪 | replica_source_adopted |
| legacy/Weapon/Rifle/UltimateDisplayName | &6&lUltimate Rifle | &6&l强化步枪 | replica_source_adopted |
| legacy/Weapon/Rifle/Lores/0 | &7Shoots at a faster rate than the | &7射击速度比手枪 | replica_source_adopted |
| legacy/Weapon/Rifle/Lores/1 | &7Pistol. | &7更快。 | replica_source_adopted |
| legacy/Weapon/Shotgun/DisplayName | &6Shotgun | &6霰弹枪 | replica_source_adopted |
| legacy/Weapon/Shotgun/UltimateDisplayName | &6&lUltimate Shotgun | &6&l强化霰弹枪 | replica_source_adopted |
| legacy/Weapon/Shotgun/Lores/0 | &7Shoots at barrage of bullets. | &7一次射出多发弹丸。 | replica_source_adopted |
| legacy/Weapon/Shotgun/Lores/1 | &7Good for close range combat. | &7适合近距离作战。 | replica_source_adopted |
| legacy/Weapon/Flamethrower/DisplayName | &6Flamethrower | &6火焰喷射器 | replica_source_adopted |
| legacy/Weapon/Flamethrower/UltimateDisplayName | &6&lUltimate Flamethrower | &6&l强化火焰喷射器 | replica_source_adopted |
| legacy/Weapon/Flamethrower/Lores/0 | &7Sprays fire on enemies. Less | &7向敌人喷射火焰， | replica_source_adopted |
| legacy/Weapon/Flamethrower/Lores/1 | &7effective on fire zombies. | &7对火焰僵尸效果较弱。 | replica_source_adopted |
| legacy/Weapon/ZombieSoaker/DisplayName | &6Zombie Soaker | &6僵尸水枪 | replica_source_adopted |
| legacy/Weapon/ZombieSoaker/UltimateDisplayName | &6&lUltimate Zombie Soaker | &6&l强化僵尸水枪 | replica_source_adopted |
| legacy/Weapon/ZombieSoaker/Lores/0 | &7Deals bonus damage to fire | &7对火焰僵尸造成 | replica_source_adopted |
| legacy/Weapon/ZombieSoaker/Lores/1 | &7zombies! | &7额外伤害！ | replica_source_adopted |
| legacy/Weapon/RocketLauncher/DisplayName | &6Rocket Launcher | &6火箭发射器 | replica_source_adopted |
| legacy/Weapon/RocketLauncher/UltimateDisplayName | &6&lUltimate Rocket Launcher | &6&l强化火箭发射器 | replica_source_adopted |
| legacy/Weapon/RocketLauncher/Lores/0 | &7Launches fire rockets that | &7发射火箭弹， | replica_source_adopted |
| legacy/Weapon/RocketLauncher/Lores/1 | &7explode on impact. | &7在撞击时爆炸。 | replica_source_adopted |
| legacy/Weapon/ElderGun/DisplayName | &6Elder Gun | &6远古守卫者枪 | replica_source_adopted |
| legacy/Weapon/ElderGun/UltimateDisplayName | &6&lUltimate Elder Gun | &6&l强化远古守卫者枪 | replica_source_adopted |
| legacy/Weapon/ElderGun/Lores/0 | &7Shoots a long beam that can | &7发射一道长光束， | replica_source_adopted |
| legacy/Weapon/ElderGun/Lores/1 | &7penetrate multiple enemies, | &7穿透多个敌人， | replica_source_adopted |
| legacy/Weapon/ElderGun/Lores/2 | &7stunning them. | &7并使它们眩晕。 | replica_source_adopted |
| legacy/Weapon/BlowDart/DisplayName | &6Blow Dart | &6吹箭 | replica_source_adopted |
| legacy/Weapon/BlowDart/UltimateDisplayName | &6&lUltimate Blow Dart | &6&l强化吹箭 | replica_source_adopted |
| legacy/Weapon/BlowDart/Lores/0 | &7Shoots poisonous darts, briefly | &7发射带毒吹箭， | replica_source_adopted |
| legacy/Weapon/BlowDart/Lores/1 | &7poisoning and slowing any hit | &7使命中的敌人短暂 | replica_source_adopted |
| legacy/Weapon/BlowDart/Lores/2 | &7enemies! | &7中毒并减速！ | replica_source_adopted |
| legacy/Weapon/Sniper/DisplayName | &6Sniper | &6狙击枪 | replica_source_adopted |
| legacy/Weapon/Sniper/UltimateDisplayName | &6&lUltimate Sniper | &6&l强化狙击枪 | replica_source_adopted |
| legacy/Weapon/Sniper/Lores/0 | &7Deals high damage from long | &7从远距离造成高额伤害， | replica_source_adopted |
| legacy/Weapon/Sniper/Lores/1 | &7distances. Bullets can penetrate | &7子弹可以穿透 | replica_source_adopted |
| legacy/Weapon/Sniper/Lores/2 | &7multiple enemies. | &7多个敌人。 | replica_source_adopted |
| legacy/Weapon/ThePuncher/DisplayName | &aThe Puncher | &a击退斧 | replica_source_adopted |
| legacy/Weapon/ThePuncher/UltimateDisplayName | &a&lThe Puncher Ultimate | &a&l强化击退斧 | replica_source_adopted |
| legacy/Weapon/ThePuncher/Lores/0 | &7Damages enemies within a small | &7伤害小范围内的敌人， | replica_source_adopted |
| legacy/Weapon/ThePuncher/Lores/1 | &7radius, knocking them back when | &7并在冷却结束时 | replica_source_adopted |
| legacy/Weapon/ThePuncher/Lores/2 | &7not cooling down. | &7将它们击退。 | replica_source_adopted |
| legacy/Weapon/ZombieZapper/DisplayName | &6Zombie Zapper | &6僵尸电击枪 | replica_source_adopted |
| legacy/Weapon/ZombieZapper/UltimateDisplayName | &6&lZombie Zapper Ultimate | &6&l强化僵尸电击枪 | replica_source_adopted |
| legacy/Weapon/ZombieZapper/Lores/0 | &7When you shoot an enemy, nearby | &7射中一个敌人时， | replica_source_adopted |
| legacy/Weapon/ZombieZapper/Lores/1 | &7enemies are electrified. | &7附近的敌人也会受到电击。 | replica_source_adopted |
| legacy/Perks/Speed/DisplayName | &9&lSpeed | &9&l速度 | replica_source_adopted |
| legacy/Perks/ExtraHealth/DisplayName | &9&lExtra Health | &9&l额外生命 | replica_source_adopted |
| legacy/Perks/FastRevive/DisplayName | &9&lFast Revive | &9&l快速救援 | replica_source_adopted |
| legacy/Perks/FlameBullets/DisplayName | &9&lFlame Bullets | &9&l火焰子弹 | replica_source_adopted |
| legacy/Perks/FrozenBullets/DisplayName | &9&lFrozen Bullets | &9&l冰冻子弹 | replica_source_adopted |
| legacy/Perks/ExtraWeapon/DisplayName | &9&lExtra Weapon | &9&l额外武器 | replica_source_adopted |
| legacy/Perks/QuickFire/DisplayName | &9&lQuick Fire | &9&l快速射击 | replica_source_adopted |
| Round | &c&lRound %round% | &c&l第 %round% 回合 | replica_source_adopted |
| GameOver | &c&lGame Over | &c&l游戏结束 | visual_color_roles |
| TitleWin | &aYou Win! | &a你胜利了！ | visual_color_roles |
| SubTitleWin | &7You made it to Round %round%! | &7你坚持到了第 %round% 回合！ | visual_color_roles |
| TitleLoose | &cGame Over! | &c游戏结束！ | visual_color_roles |
| SubTitleLoose | &7You made it to Round %round%! | &7你坚持到了第 %round% 回合！ | visual_color_roles |
| NotEnoughGold | %prefix%&cYou don't have enough Gold to purchase that! | %prefix%&c你没有足够的金币购买！ | replica_source_adopted |
| EarnGold | %prefix%&6+ %gold% Gold | %prefix%&6+ %gold% 金币 | replica_source_adopted |
| WindowRepairInformation | &eHold SNEAK to repair. | &e按住潜行以修复。 | replica_source_adopted |
| WindowRepair | %prefix%&aRepairing windows. Keep holding SNEAK to continue repairing. | %prefix%&a正在修复窗口。继续按住潜行以修复。 | replica_source_adopted |
| WindowRepairStopped | %prefix%&cStopped repairing. Hold SNEAK to continue repairing! | %prefix%&c修复已停止。按住潜行以继续！ | replica_source_adopted |
| WindowRepaired | %prefix%&aYou have fully repaired this window! | %prefix%&a你已完全修复这个窗口！ | replica_source_adopted |
| WindowRepairFailed | %prefix%&cYou can't repair windows while enemies are nearby! | %prefix%&c敌人在附近时无法修复窗口！ | replica_source_adopted |
| WeaponCooldownInformation | &c&lCOOLDOWN | &c&l冷却中 | replica_source_adopted |
| WeaponReloadInformation | &c&lRELOADING | &c&l装填中 | replica_source_adopted |
| GameStartCountdown | %prefix%&eThe game starts in %time% &eseconds! | %prefix%&e游戏将在 %time% &e秒后开始！ | replica_source_adopted |
| GameStopCountdown | %prefix%&cThe game restarts in %time% &cseconds! | %prefix%&c游戏将在 %time% &c秒后重新开始！ | replica_source_adopted |
| OpenDoor | %prefix%%displayName% &7opened &a&l%doorName%! | %prefix%%displayName% &7开启了 &a&l%doorName%！ | replica_source_adopted |
| EmptyPlayer | &7Empty | &7空位 | replica_source_adopted |
| QuitState | &cQUIT | &c离线 | visual_color_roles |
| DeadState | &cDEAD | &c死亡 | visual_color_roles |
| ReviveState | &eREVIVE | &e待救援 | visual_color_roles |
| BossSpawn | %prefix%%name% &7has spawned! | %prefix%%name% &7出现了！ | replica_source_adopted |
| BossKill | %prefix%%displayName% &7killed %name%&7! | %prefix%%displayName% &7击杀了 %name%&7！ | replica_source_adopted |
| BombieName | &6&lBombie | &6&l炸弹僵尸 | replica_source_adopted |
| InfernoName | &c&lInferno | &c&l炼狱 | replica_source_adopted |
| TheBroodmotherName | &5&lThe Broodmother | &5&l育母蜘蛛 | replica_source_adopted |
| KnockedDownTitle | %displayName% &7was knocked down! | %displayName% &7倒下了！ | visual_color_roles |
| ReviveTitle | &aYou are beeing revived... | &a正在救援你…… | replica_source_adopted |
| ReviveActionBar | &c&lYOU WILL DIE IN &e&l%time%s&c&l! | &c&l你将在 &e&l%time%秒&c&l后死亡！ | visual_color_roles |
| Revive | %prefix%%displayName% &ewas knocked down by &7%name%&e! You have &c%time%s &eto revive them! | %prefix%%displayName% &e被 &7%name%&e击倒了！你有 &c%time%秒 &e来救援！ | visual_color_roles |
| Revived | %prefix%%displayName% &erevived %revivedDisplayName%&e! | %prefix%%displayName% &e救起了 %revivedDisplayName%&e！ | visual_color_roles |
| ReviveDead | %prefix%%displayName% &7was killed by %name%&7! | %prefix%%displayName% &7被 %name%&7击杀！ | visual_color_roles |
| ReviveDeadUnknown | %prefix%%displayName% &7died. | %prefix%%displayName% &7死亡了。 | visual_color_roles |
| DeathTitle | &cYou died! | &c你死亡了！ | visual_color_roles |
| DeathSubTitle | &7You will respawn next round. | &7你将在下一回合复活。 | visual_color_roles |
| Shop/Armor/Unlocked | &6UNLOCKED | &6已解锁 | visual_color_roles |
| Shop/Armor/NotUnlocked | &6%goldValue% Gold | &6%goldValue% 金币 | replica_source_adopted |
| Shop/Armor/Purchase | %prefix%&aYou purchased &9%armorName%&a! | %prefix%&a你购买了 &9%armorName%&a！ | replica_source_adopted |
| Shop/Armor/AlreadyWearing | %prefix%&cYou are already wearing that armor! | %prefix%&c你已穿戴该护甲！ | replica_source_adopted |
| Shop/Armor/Downgrade | %prefix%&cThis armor is a downgrade from your current armor. | %prefix%&c该护甲弱于你当前的护甲。 | replica_source_adopted |
| Shop/Weapon/Name | &a%weaponName% | &a%weaponName% | replica_source_adopted |
| Shop/Weapon/NotUnlocked | &6%goldValue% Gold | &6%goldValue% 金币 | replica_source_adopted |
| Shop/Weapon/AmmoName | &a%weaponName% Ammo | &a%weaponName% 弹药 | replica_source_adopted |
| Shop/Weapon/Purchase | %prefix%&aYou purchased &9%weaponName%&a! | %prefix%&a你购买了 &9%weaponName%&a！ | replica_source_adopted |
| Shop/Weapon/AlreadyMaxAmmo | %prefix%&cYou already have max ammo for this weapon! | %prefix%&c这把武器的弹药已满！ | replica_source_adopted |
| Shop/Weapon/WrongClick | %prefix%&cClick with one of your gun slots to purchase a gun! | %prefix%&c请手持枪械槽位中的物品购买枪械！ | replica_source_adopted |
| Shop/Weapon/SwapWeapon | %prefix%&cYou already have this weapon! Swap to that weapon and click to refill your ammo. | %prefix%&c你已拥有该武器！切换到它并点击以补充弹药。 | replica_source_adopted |
| Shop/Perks/Purchase | %prefix%&eYou activated the &9%perkName% Perk&e! | %prefix%&e你激活了 &9%perkName% 技能&e！ | replica_source_adopted |
| Shop/Perks/AlreadyPurchased | %prefix%&cYou already have %perkName% activated! | %prefix%&c你已激活 %perkName%！ | replica_source_adopted |
| Shop/Perks/RequiresPower | %prefix%&cPerk Machines requires Power to use! Find and activate the &6Power Switch &cin the &a&lPower Station &cfirst! | %prefix%&c技能机器需要电力！先找到并激活 &6电源开关 &c所在的 &a&l发电站 &c！ | replica_source_adopted |
| Shop/Perks/MaxPerks | %prefix%&cYou can only have 3 Perks active at a time. Switch to an active Perk in your hotbar and click the Perk Machine again to replace that Perk! | %prefix%&c你最多同时拥有3个技能。切换到快捷栏中的技能后再次点击机器以替换！ | replica_source_adopted |
| Shop/Perks/Unlocked | &aACTIVE | &a已激活 | visual_color_roles |
| Shop/Perks/HologramHeader | &9%perkName% | &9%perkName% | visual_color_roles |
| Shop/Perks/InactiveHologramFooter | &7&oRequires power! | &7&o需要电力！ | replica_source_adopted |
| Shop/Perks/ActiveHologramFooter | &6%goldValue% Gold | &6%goldValue% 金币 | replica_source_adopted |
| PowerSwitch/Title | %displayName% &7activated the Power! | %displayName% &7接通了电力！ | replica_source_adopted |
| PowerSwitch/SubTitle | &7You can now use machines! | &7你现在可以使用机器！ | replica_source_adopted |
| PowerSwitch/HologramHeader | &6&lPower Switch | &6&l电源开关 | replica_source_adopted |
| PowerSwitch/InactiveHologramFooter | &6%goldValue% Gold | &6%goldValue% 金币 | replica_source_adopted |
| PowerSwitch/ActiveHologramFooter | &7&oActivated! | &7&o已激活！ | replica_source_adopted |
| PowerSwitch/AlreadyActivated | %prefix%&cThe Power has already been activated! | %prefix%&c电力已经接通！ | replica_source_adopted |
| WeaponsChest/Inactive/Hologram/0 | &5Lucky Chest | &5武器箱 | replica_source_adopted |
| WeaponsChest/Inactive/Hologram/1 | &e&l%goldValue% Gold | &e&l%goldValue% 金币 | replica_source_adopted |
| WeaponsChest/Active/Hologram/0 | &5Lucky Chest | &5武器箱 | replica_source_adopted |
| WeaponsChest/Active/Hologram/1 | &e&l%displayName% is rolling... | &e&l%displayName% 正在抽取…… | replica_source_adopted |
| WeaponsChest/Active/Hologram/2 | %weaponName% | %weaponName% | replica_source_adopted |
| WeaponsChest/ActiveFinished/Hologram/0 | &c%time%s | &c%time%秒 | replica_source_adopted |
| WeaponsChest/ActiveFinished/Hologram/1 |   |   | replica_source_adopted |
| WeaponsChest/ActiveFinished/Hologram/2 | &5Lucky Chest | &5武器箱 | replica_source_adopted |
| WeaponsChest/ActiveFinished/Hologram/3 | &eRIGHT-CLICK TO CLAIM | &e右键点击领取 | replica_source_adopted |
| WeaponsChest/ActiveFinished/Hologram/4 | %weaponName% | %weaponName% | replica_source_adopted |
| WeaponsChest/NotActive | %prefix%&cThis Lucky Chest is not active right now! | %prefix%&c这个武器箱当前不可用！ | replica_source_adopted |
| WeaponsChest/InUse | %prefix%&cSomeone else is using the Lucky Chest right now. Try again when they are finished! | %prefix%&c其他玩家正在使用武器箱，请稍后再试！ | replica_source_adopted |
| WeaponsChest/Moved | %prefix%&7The &5Lucky Chest &7has moved to a new location! | %prefix%&7这个 &5武器箱 &7已迁移到新位置！ | replica_source_adopted |
| WeaponsChest/FoundWeapon | %prefix%%displayName% &7found %weaponName% &7in the &5Lucky Chest&7! | %prefix%%displayName% &7找到了 %weaponName% &7来自 &5武器箱&7！ | replica_source_adopted |
| WeaponsChest/PersonalFoundWeapon | %prefix%&7You found %weaponName% &7in the &5Lucky Chest&7! &7You have &c%claimDuration%s &7to claim it before it disappears! | %prefix%&7你找到了 %weaponName% &7来自 &5武器箱&7！ &7你有 &c%claimDuration%秒 &7领取，随后它将消失！ | replica_source_adopted |
| WeaponsChest/Claimed | %prefix%&7You claimed %weaponName% &7in the &5Lucky Chest&7! | %prefix%&7你领取了 %weaponName% &7来自 &5武器箱&7！ | replica_source_adopted |
| WeaponsChest/WrongClick | %prefix%&cClick with one of your gun slots to claim the gun! | %prefix%&c请切换到枪械槽位领取枪械！ | replica_source_adopted |
| UltimateMachine/HologramHeader | &a&lUltimate Machine | &a&l终极强化机器 | visual_color_roles |
| UltimateMachine/InactiveHologramFooter | &7&oRequires power! | &7&o需要电力！ | replica_source_adopted |
| UltimateMachine/ActiveHologramFooter | &6%goldValue% Gold | &6%goldValue% 金币 | visual_color_roles |
| UltimateMachine/Upgraded | %prefix%&eYou have upgraded your &9%weaponName% &eto &9Ultimate&e! | %prefix%&e你强化了 &9%weaponName% &e至 &9终极等级&e！ | replica_source_adopted |
| UltimateMachine/AlreadyUpgraded | %prefix%&eYou already upgraded your weapon to &9Ultimate&e! | %prefix%&e你已将武器强化至 &9终极等级&e！ | replica_source_adopted |
| UltimateMachine/HoldingInvalidWeapon | %prefix%&cYou are not holding a weapon! | %prefix%&c你没有手持武器！ | replica_source_adopted |
| UltimateMachine/RequiresPower | %prefix%&cUltimate Machines requires Power to use! Find and activate the &6Power Switch &cin the &a&lPower Station &cfirst! | %prefix%&c终极强化机器需要电力！先激活 &6电源开关 &c所在的 &a&l发电站 &c！ | replica_source_adopted |
| TeamMachine/HologramHeader | &a&lTeam Machine | &a&l团队机器 | visual_color_roles |
| TeamMachine/InactiveHologramFooter | &7&oRequires power! | &7&o需要电力！ | replica_source_adopted |
| TeamMachine/ActiveHologramFooter | &eRIGHT-CLICK TO OPEN! | &e右键点击打开！ | visual_color_roles |
| TeamMachine/RequiresPower | %prefix%&cTeam Machines requires Power to use! Find and activate the &6Power Switch &cin the &a&lPower Station &cfirst! | %prefix%&c团队机器需要电力！先激活 &6电源开关 &c所在的 &a&l发电站 &c！ | replica_source_adopted |
| TeamMachine/InventoryName | Team Machine | 团队机器 | replica_source_adopted |
| TeamMachine/Activate | %prefix%%displayName% &7activated &a&l%purchasedType% &7from the &aTeam Machine&7! | %prefix%%displayName% &7激活了 &a&l%purchasedType% &7来自 &a团队机器&7！ | replica_source_adopted |
| TeamMachine/DragonsWrath/KillMessage | %prefix%&aKilled %killedEnemies% enemies! | %prefix%&a击杀了 %killedEnemies% 个敌人！ | replica_source_adopted |
| TeamMachine/CloseItem/DisplayName | &cClose | &c关闭 | visual_color_roles |
| Difficulty/Normal | &aNormal | &a普通 | replica_source_adopted |
| Difficulty/Hard | &cHard | &c困难 | visual_color_roles |
| Difficulty/RIP | &4RIP | &4安息 | replica_source_adopted |
| Spectator/Teleporter/InventoryName | &7Teleporter | &7传送器 | replica_source_adopted |
| Spectator/Teleporter/ItemName | &7Teleporter | &7传送器 | replica_source_adopted |
| PracticeDummy/Name | &cPractice Dummy | &c练习假人 | replica_source_adopted |
| PracticeDummy/HologramName | &e&lRIGHT-CLICK &7to shoot! | &e&l右键点击 &7射击！ | replica_source_adopted |
| Powerups/DOUBLE_GOLD/Title | &6Double Gold | &6双倍金币 | visual_color_roles |
| Powerups/DOUBLE_GOLD/Hologram | &6&lDOUBLE GOLD | &6&l双倍金币 | visual_color_roles |
| Powerups/DOUBLE_GOLD/Message | %prefix%%displayName% &eactivated &6&lDouble Gold &efor &c%duration%s&e! | %prefix%%displayName% &e激活了 &6&l双倍金币 &e持续 &c%duration%秒&e！ | replica_source_adopted |
| Powerups/MAX_AMMO/Title | &9Max Ammo | &9弹药补给 | visual_color_roles |
| Powerups/MAX_AMMO/Hologram | &9&lMAX AMMO | &9&l弹药补给 | visual_color_roles |
| Powerups/MAX_AMMO/Message | %prefix%%displayName% &eactivated &9&lMax Ammo&e! | %prefix%%displayName% &e激活了 &9&l弹药补给&e！ | replica_source_adopted |
| Powerups/INSTA_KILL/Title | &cInsta Kill | &c一击必杀 | visual_color_roles |
| Powerups/INSTA_KILL/Hologram | &c&lINSTA KILL | &c&l一击必杀 | visual_color_roles |
| Powerups/INSTA_KILL/Message | %prefix%%displayName% &eactivated &c&lInsta Kill &efor &c%duration%s&e! | %prefix%%displayName% &e激活了 &c&l一击必杀 &e持续 &c%duration%秒&e！ | replica_source_adopted |
| prefix |  |  | visual_absence_in_observed_game_chat |
| chest.expired | &cYour &6%weaponName%&c expired and was removed. | &c你的 &6%weaponName%&c已过期并被清除。 | project_authored_or_unverified |
| chest.duplicate | &a%weaponName% &7ammo refilled. | &a%weaponName% &7弹药已补满。 | project_authored_or_unverified |
| transaction.no_targets | &cThere are no eligible targets. | &c当前没有符合条件的目标。 | project_authored_or_unverified |
| transaction.failed | &cPurchase failed. No Gold was spent. | &c购买失败，未消耗金币。 | project_authored_or_unverified |
| transaction.alive_only | &cYou must be alive to use this. | &c只有存活时才能使用。 | project_authored_or_unverified |
| transaction.too_far | &cMove closer to use this. | &c请靠近后使用。 | project_authored_or_unverified |
| match.technical_abort | &cThe match could not continue. | &c本场游戏无法继续。 | project_authored_or_unverified |
| match.time_limit | &cTime limit reached! | &c已达到时间上限！ | project_authored_or_unverified |
| match.countdown_cancelled | &cCountdown cancelled. | &c倒计时已取消。 | project_authored_or_unverified |
| match.rejoined_dead | &7You rejoined as a spectator. | &7你以观战状态重新加入。 | project_authored_or_unverified |
| round.cleared | &aRound %round% cleared! | &a第 %round% 回合已完成！ | project_authored_or_unverified |
| round.next | &7Next round in &e%time%s | &7下一回合还有 &e%time%秒 | project_authored_or_unverified |
| revive.prompt | &eHold SNEAK to revive &f%displayName% | &e按住潜行救援 &f%displayName% | project_authored_or_unverified |
| revive.progress | &2Reviving %displayName% &7- &c%time%s | &2正在救援 %displayName% &7- &c%time%秒 | visual_color_roles |
| revive.cancelled | &cRevive interrupted. | &c救援中断。 | project_authored_or_unverified |
| revive.occupied | &eA teammate is already reviving this player. | &e已有队友正在救援该玩家。 | project_authored_or_unverified |
| inventory.empty_gun | &6Gun #%slotNumber% | &6枪械 #%slotNumber% | visual_color_roles |
| inventory.locked_gun | &8Requires Extra Weapon | &8需要额外武器技能 | project_authored_or_unverified |
| inventory.empty_perk | &7Empty Perk Slot | &7空技能槽 | project_authored_or_unverified |
| lobby.book | &aHow to Play | &a游戏玩法 | project_authored_or_unverified |
| lobby.leave | &cReturn to Lobby | &c返回大厅 | project_authored_or_unverified |
| spectator.settings | &cSpectator Settings | &c观战设置 | project_authored_or_unverified |
| spectator.again | &bPlay Again | &b再玩一局 | project_authored_or_unverified |
| spectator.speed | &aFlying Speed: %speed% | &a飞行速度：%speed% | project_authored_or_unverified |
| menu.difficulty | Select Difficulty | 选择难度 | project_authored_or_unverified |
| menu.select | &eClick to select! | &e点击选择！ | visual_color_roles |
| menu.leader_only | &cOnly the party leader can perform this action. | &c只有队长可以执行此操作。 | project_authored_or_unverified |
| score.title | &e&lZOMBIES | &e&l僵尸末日 | project_authored_or_unverified |
| score.gold | &6Gold: &e%gold% | &6金币: &e%gold% | project_authored_or_unverified |
| score.zombies | &fZombies Left: &a%count% | &f剩余怪物: &a%count% | project_authored_or_unverified |
| score.map | &fMap: &aDead End | &f地图: &a穷途末路 | project_authored_or_unverified |
| score.mode | &fDifficulty: %difficulty% | &f难度: %difficulty% | project_authored_or_unverified |
| score.player | %status_color%%displayName%&f: %state% | %status_color%%displayName%&f: %state% | project_authored_or_unverified |
| score.footer | &eNull.Null | &eNull.Null | project_authored_or_unverified |
| boss.health | &8[&c%health_bar%&8] | &8[&c%health_bar%&8] | source_visual_verified |
| ultimate.max | &cMaximum upgrade reached. | &c已达到最高强化等级。 | project_authored_or_unverified |
| perk.speed.lore | &7Gain Speed I. | &7获得速度I。 | project_authored_or_unverified |
| perk.extra_health.lore | &7Gain 10 maximum HP. | &7增加10点最大生命值。 | project_authored_or_unverified |
| perk.fast_revive.lore | &7Revive teammates in 0.3 seconds. | &7在0.3秒内救起队友。 | project_authored_or_unverified |
| perk.flame_bullets.lore | &7Bullets ignite vulnerable enemies. | &7子弹点燃可燃烧的敌人。 | project_authored_or_unverified |
| perk.frozen_bullets.lore | &7Bullets briefly slow enemies. | &7子弹使敌人短暂减速。 | project_authored_or_unverified |
| perk.extra_weapon.lore | &7Adds one weapon slot. | &7增加一个武器槽位。 | project_authored_or_unverified |
| perk.quick_fire.lore | &7Reduces time between shots by 25%. | &7缩短25%的射击间隔。 | project_authored_or_unverified |
| perk.lifecycle | &8&oLost after full death at the next round, or rejoin. | &8&o完全死亡后于下一回合或重连时失去。 | project_authored_or_unverified |
| weapon.fixture.skyline-00.name | &6Rifle | &6步枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-01.name | &6&lRifle Ultimate | &6&l强化步枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-02.name | &6&lSniper Ultimate | &6&l强化狙击枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-03.name | &6Pistol | &6手枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-04.name | &6&lPistol Ultimate | &6&l强化手枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-05.name | &6Shotgun | &6霰弹枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-06.name | &6&lShotgun Ultimate | &6&l强化霰弹枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-07.name | &6Knife | &6小刀 | indexed_original_tooltip_color |
| weapon.fixture.skyline-08.name | &6&lKnife Ultimate | &6&l强化小刀 | indexed_original_tooltip_color |
| weapon.fixture.skyline-09.name | &aThe Puncher | &a击退斧 | indexed_original_tooltip_color |
| weapon.fixture.skyline-10.name | &a&lThe Puncher Ultimate | &a&l强化击退斧 | indexed_original_tooltip_color |
| weapon.fixture.skyline-11.name | &6Rocket Launcher | &6火箭发射器 | indexed_original_tooltip_color |
| weapon.fixture.skyline-12.name | &6&lRocket Launcher Ultimate | &6&l强化火箭发射器 | indexed_original_tooltip_color |
| weapon.fixture.skyline-13.name | &6Zombie Zapper | &6僵尸电击枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-14.name | &6&lZombie Zapper Ultimate | &6&l强化僵尸电击枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-15.name | &6&lGold Digger Ultimate | &6&l强化淘金者 | indexed_original_tooltip_color |
| weapon.fixture.skyline-16.name | &6&lGold Digger Ultimate II | &6&l强化淘金者 | indexed_original_tooltip_color |
| weapon.fixture.skyline-17.name | &6&lGold Digger Ultimate III | &6&l强化淘金者 | indexed_original_tooltip_color |
| weapon.fixture.skyline-18.name | &6&lGold Digger Ultimate IV | &6&l强化淘金者 | indexed_original_tooltip_color |
| weapon.fixture.skyline-19.name | &6&lGold Digger Ultimate V | &6&l强化淘金者 | indexed_original_tooltip_color |
| weapon.fixture.skyline-20.name | &6Elder Gun | &6远古守卫者枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-21.name | &6&lElder Gun Ultimate | &6&l强化远古守卫者枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-22.name | &6Blow Dart | &6吹箭 | indexed_original_tooltip_color |
| weapon.fixture.skyline-23.name | &6&lBlow Dart Ultimate | &6&l强化吹箭 | indexed_original_tooltip_color |
| weapon.fixture.skyline-24.name | &6Flamethrower | &6火焰喷射器 | indexed_original_tooltip_color |
| weapon.fixture.skyline-25.name | &6&lFlamethrower Ultimate | &6&l强化火焰喷射器 | indexed_original_tooltip_color |
| weapon.fixture.skyline-26.name | &6Zombie Soaker | &6僵尸水枪 | indexed_original_tooltip_color |
| weapon.fixture.skyline-27.name | &6&lZombie Soaker Ultimate | &6&l强化僵尸水枪 | indexed_original_tooltip_color |
| weapon.fixture.littlephilip-00_base.name | &6Rifle | &6步枪 | replica_source_adopted |
| weapon.fixture.littlephilip-00_ultimate.name | &6&lRifle Ultimate | &6&l强化步枪 | replica_source_adopted |
| weapon.fixture.littlephilip-01_base.name | &6Sniper | &6狙击枪 | replica_source_adopted |
| weapon.fixture.littlephilip-01_ultimate.name | &6&lSniper Ultimate | &6&l强化狙击枪 | replica_source_adopted |
| weapon.fixture.littlephilip-02_base.name | &6Flamethrower | &6火焰喷射器 | replica_source_adopted |
| weapon.fixture.littlephilip-02_ultimate.name | &6&lFlamethrower Ultimate | &6&l强化火焰喷射器 | replica_source_adopted |
| weapon.fixture.littlephilip-03_base.name | &6Zombie Soaker | &6僵尸水枪 | replica_source_adopted |
| weapon.fixture.littlephilip-03_ultimate.name | &6&lZombie Soaker Ultimate | &6&l强化僵尸水枪 | replica_source_adopted |
| weapon.fixture.littlephilip-04_base.name | &6Zombie Zapper | &6僵尸电击枪 | replica_source_adopted |
| weapon.fixture.littlephilip-04_ultimate.name | &6&lZombie Zapper Ultimate | &6&l强化僵尸电击枪 | replica_source_adopted |
| weapon.fixture.littlephilip-05_base.name | &6Elder Gun | &6远古守卫者枪 | replica_source_adopted |
| weapon.fixture.littlephilip-05_ultimate.name | &6&lElder Gun Ultimate | &6&l强化远古守卫者枪 | replica_source_adopted |
| weapon.fixture.littlephilip-06_base.name | &6Gold Digger I | &6淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-06_ultimate.name | &6&lGold Digger I Ultimate | &6&l强化淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-07_base.name | &6Gold Digger II | &6淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-07_ultimate.name | &6&lGold Digger II Ultimate | &6&l强化淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-08_base.name | &6Gold Digger III | &6淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-08_ultimate.name | &6&lGold Digger III Ultimate | &6&l强化淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-09_base.name | &6Gold Digger IV | &6淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-09_ultimate.name | &6&lGold Digger IV Ultimate | &6&l强化淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-10_base.name | &6Gold Digger V | &6淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-10_ultimate.name | &6&lGold Digger V Ultimate | &6&l强化淘金者 | replica_source_adopted |
| weapon.fixture.littlephilip-11_base.name | &aThe Puncher | &a击退斧 | visual_color_roles |
| weapon.fixture.littlephilip-11_ultimate.name | &a&lThe Puncher Ultimate | &a&l强化击退斧 | visual_color_roles |
| weapon.stat.damage | &7• Damage: &a%value% | &7• 伤害：&a%value% | visual_color_roles |
| weapon.stat.ammo | &7• Ammo: &a%value% | &7• 弹药：&a%value% | visual_color_roles |
| weapon.stat.clip | &7• Clip Ammo: &a%value% | &7• 弹匣：&a%value% | visual_color_roles |
| weapon.stat.fire_interval | &7• Fire Rate: &a%value% | &7• 射击间隔：&a%value% | visual_color_roles |
| weapon.stat.reload | &7• Reload: &a%value% | &7• 装填：&a%value% | visual_color_roles |
| weapon.reload | &eLEFT-CLICK &7to reload. | &e左键点击 &7装填。 | project_authored_or_unverified |
| weapon.shoot | &eRIGHT-CLICK &7to shoot. | &e右键点击 &7射击。 | project_authored_or_unverified |
| weapon.active.blow_dart.0 | &6Blow Dart | &6吹箭 | project_authored_or_unverified |
| weapon.active.blow_dart.1 | &6&lBlow Dart Ultimate | &6&l吹箭终极强化 | project_authored_or_unverified |
| weapon.active.elder_gun.0 | &6Elder Gun | &6远古守卫者枪 | project_authored_or_unverified |
| weapon.active.elder_gun.1 | &6&lElder Gun Ultimate | &6&l远古守卫者枪终极强化 | project_authored_or_unverified |
| weapon.active.flamethrower.0 | &6Flamethrower | &6火焰喷射器 | project_authored_or_unverified |
| weapon.active.flamethrower.1 | &6&lFlamethrower Ultimate | &6&l火焰喷射器终极强化 | project_authored_or_unverified |
| weapon.active.gold_digger.0 | &6Gold Digger I | &6淘金者 I | project_authored_or_unverified |
| weapon.active.gold_digger.1 | &6&lGold Digger II | &6&l淘金者 II | project_authored_or_unverified |
| weapon.active.gold_digger.2 | &6&lGold Digger III | &6&l淘金者 III | project_authored_or_unverified |
| weapon.active.gold_digger.3 | &6&lGold Digger IV | &6&l淘金者 IV | project_authored_or_unverified |
| weapon.active.gold_digger.4 | &6&lGold Digger V | &6&l淘金者 V | project_authored_or_unverified |
| weapon.active.gold_digger.5 | &6&lGold Digger VI | &6&l淘金者 VI | project_authored_or_unverified |
| weapon.active.knife.0 | &aKnife | &a小刀 | replica_source_adopted |
| weapon.active.knife.1 | &a&lKnife Ultimate | &a&l小刀终极强化 | replica_source_adopted |
| weapon.active.pistol.0 | &6Pistol | &6手枪 | project_authored_or_unverified |
| weapon.active.pistol.1 | &6&lPistol Ultimate | &6&l手枪终极强化 | project_authored_or_unverified |
| weapon.active.rifle.0 | &6Rifle | &6步枪 | project_authored_or_unverified |
| weapon.active.rifle.1 | &6&lRifle Ultimate | &6&l步枪终极强化 | project_authored_or_unverified |
| weapon.active.rocket_launcher.0 | &6Rocket Launcher | &6火箭发射器 | project_authored_or_unverified |
| weapon.active.rocket_launcher.1 | &6&lRocket Launcher Ultimate | &6&l火箭发射器终极强化 | project_authored_or_unverified |
| weapon.active.shotgun.0 | &6Shotgun | &6霰弹枪 | project_authored_or_unverified |
| weapon.active.shotgun.1 | &6&lShotgun Ultimate | &6&l霰弹枪终极强化 | project_authored_or_unverified |
| weapon.active.sniper.0 | &6Sniper | &6狙击枪 | project_authored_or_unverified |
| weapon.active.sniper.1 | &6&lSniper Ultimate | &6&l狙击枪终极强化 | project_authored_or_unverified |
| weapon.active.the_puncher.0 | &aThe Puncher | &a击退斧 | visual_color_roles |
| weapon.active.the_puncher.1 | &a&lThe Puncher Ultimate | &a&l击退斧终极强化 | visual_color_roles |
| weapon.active.zombie_soaker.0 | &6Zombie Soaker | &6僵尸水枪 | project_authored_or_unverified |
| weapon.active.zombie_soaker.1 | &6&lZombie Soaker Ultimate | &6&l僵尸水枪终极强化 | project_authored_or_unverified |
| weapon.active.zombie_zapper.0 | &6Zombie Zapper | &6僵尸电击枪 | project_authored_or_unverified |
| weapon.active.zombie_zapper.1 | &6&lZombie Zapper Ultimate | &6&l僵尸电击枪终极强化 | project_authored_or_unverified |
| weapon.gold_digger.description | &7Upgrade repeatedly to increase its power. | &7可多次强化以提升威力。 | project_authored_or_unverified |
| team.ammo_supply.enabled | &a&lAmmo Supply | &a&l弹药补给 | visual_color_roles |
| team.ammo_supply.insufficient_gold | &cAmmo Supply | &c弹药补给 | project_authored_or_unverified |
| team.ammo_supply.lore.0 | &7Refills all of your team's weapons. | &7补满全体队友武器的弹药。 | visual_color_roles |
| team.full_revive.enabled | &aFull Revive | &a全体复活 | visual_color_roles |
| team.full_revive.insufficient_gold | &cFull Revive | &c全体复活 | project_authored_or_unverified |
| team.full_revive.lore.0 | &7Revives all downed and dead | &7复活所有倒地和死亡的 | visual_color_roles |
| team.full_revive.lore.1 | &7teammates. | &7队友。 | visual_color_roles |
| team.dragons_wrath.enabled | &aDragon's Wrath | &a龙之怒 | project_authored_or_unverified |
| team.dragons_wrath.insufficient_gold | &cDragon's Wrath | &c龙之怒 | project_authored_or_unverified |
| team.dragons_wrath.lore.0 | &7Kills enemies within 15 blocks | &7在2秒后击杀15格 | project_authored_or_unverified |
| team.dragons_wrath.lore.1 | &7after 2 seconds. | &7范围内的敌人。 | project_authored_or_unverified |
| blank |   |   | project_authored_or_unverified |
| menu.cost | &7Cost: &6%goldValue% Gold | &7价格：&6%goldValue% 金币 | visual_color_roles |
| menu.purchase | &eClick to purchase! | &e点击购买！ | visual_color_roles |
| armor.LEATHER.UPPER_BODY | &aLeather Helmet & Chestplate | &a皮革头盔与胸甲 | project_authored_or_unverified |
| armor.IRON.LOWER_BODY | &aIron Leggings & Boots | &a铁护腿与靴子 | project_authored_or_unverified |
| armor.IRON.UPPER_BODY | &aIron Helmet & Chestplate | &a铁头盔与胸甲 | project_authored_or_unverified |
| armor.GOLD.UPPER_BODY | &aGold Helmet & Chestplate | &a金头盔与胸甲 | project_authored_or_unverified |
| armor.LEATHER.LOWER_BODY | &aLeather Leggings & Boots | &a皮革护腿与靴子 | project_authored_or_unverified |
| door.name | &a&l%doorName% | &a&l%doorName% | source_visual_corroborated |
| book.0 | &0Work together to survive 30 rounds. | &0合作抵御30回合的怪物。 | project_authored_or_unverified |
| book.1 | &6RIGHT-CLICK &0to shoot. &6LEFT-CLICK &0to reload. | &6右键点击 &0射击。&6左键点击 &0装填。 | visual_palette_applied_to_project_text |
| book.2 | &0Sneak near windows to repair them. | &0靠近窗口并潜行修复。 | project_authored_or_unverified |
| book.3 | &0Sneak within 2 blocks of a downed teammate to revive them. | &0在倒地队友2格范围内潜行救援。 | project_authored_or_unverified |
| book.4 | &0Open rooms, buy equipment, and activate the power. | &0开启区域、购买装备并接通电力。 | project_authored_or_unverified |
| result.0 | &fZombies Killed: &a%value% | &f击杀怪物：&a%value% | visual_palette_applied_to_project_stat_labels |
| result.1 | &fRounds Survived: &a%value% | &f存活回合：&a%value% | visual_palette_applied_to_project_stat_labels |
| result.2 | &fDoors Opened: &a%value% | &f开启门数：&a%value% | visual_palette_applied_to_project_stat_labels |
| result.3 | &fWindows Repaired: &a%value% | &f修复窗口：&a%value% | visual_palette_applied_to_project_stat_labels |
| result.4 | &fTeammates Revived: &a%value% | &f救援队友：&a%value% | visual_palette_applied_to_project_stat_labels |
| result.5 | &fDeaths: &a%value% | &f死亡次数：&a%value% | visual_palette_applied_to_project_stat_labels |
| result.6 | &fTime Survived: &a%value% | &f存活时间：&a%value% | visual_palette_applied_to_project_stat_labels |
| death.actionbar | &e&lYOU WILL RESPAWN NEXT ROUND! | &e&l你将在下一回合复活！ | visual_color_roles |
| corpse.prompt | &e&lHOLD SNEAK TO REVIVE! | &e&l按住潜行进行救援！ | visual_color_roles |
| corpse.timer | &c%time%s | &c%time%秒 | visual_color_roles |
| corpse.decoration | &e&l•••••••••••••• | &e&l•••••••••••••• | visual_color_roles |
| weapon.stat.upgrade | &7• %label%: &8%old% -> &a%new% | &7• %label%：&8%old% -> &a%new% | visual_color_roles |
| powerup.bossbar | %effectName% &7- &a%time%s | %effectName% &7- &a%time%秒 | visual_color_roles |
| book.heading | &4&l&nHypixel Zombies | &4&l&nHypixel 僵尸末日 | visual_color_roles |
| book.controls | &0&l&nControls | &0&l&n操作说明 | visual_color_roles |
| book.hide | &4&lHIDE | &4&l隐藏 | visual_color_roles |
| book.back | &2&lGO BACK | &2&l返回 | visual_color_roles |
| book.controls_button | &2&lCONTROLS | &2&l操作说明 | visual_color_roles |
| book.controls_hover | &eClick to see a list of controls. | &e点击查看操作列表。 | visual_color_roles |
| book.back_hover | &eClick to go back. | &e点击返回。 | visual_color_roles |
| menu.difficulty.hard.name | &a&lDifficulty &7- &cHard | &a&l难度 &7- &c困难 | visual_color_roles |
| door.cost | &6%goldValue% Gold | &6%goldValue% 金币 | source_visual_corroborated |
| score.date | &7%date% | &7%date% | original_visual_verified |
| score.players | &fPlayers: &a%players%/%capacity% | &f玩家: &a%players%/%capacity% | original_visual_verified |
| score.starting | &fStarting in &a%seconds%s | &f将在 &a%seconds%秒后开始 | original_visual_verified |
| score.waiting | &fWaiting for players... | &f等待玩家加入…… | authored_palette |
| EarnGoldCritical | %prefix%&6+ %gold% Gold (Critical Hit) | %prefix%&6+ %gold% 金币 (暴击) | user_reference_image |
| menu.difficulty.normal.name | &a&lDifficulty &7- &aNormal | &a&l难度 &7- &a普通 | project_authored |
| menu.difficulty.rip.name | &a&lDifficulty &7- &4RIP | &a&l难度 &7- &4安息 | project_authored |
| score.kills | &fZombie Kills: &a%kills% | &f击杀僵尸: &a%kills% | user screenshot: white label, green value |
| score.time | &fTime: &a%time% | &f时间: &a%time% | user screenshot: white label, green value |
| score.area | &fArea: &a%area% | &f区域: &a%area% | user screenshot: white label, green value |

## 新增工程提示

[机器可读目录](../contracts/engineering-messages.json)

| key | en_us | zh_cn |
| --- | --- | --- |
| operation.no_permission | &cYou do not have permission. | &c你没有执行此操作的权限。 |
| operation.usage | &eUsage: %usage% | &e用法：%usage% |
| operation.players_only | &cOnly players can use this command. | &c此命令仅供玩家使用。 |
| operation.not_leader | &cOnly the party leader can do this. | &c只有房主可以执行此操作。 |
| operation.invalid_state | &cThis action is unavailable right now. | &c当前状态无法执行此操作。 |
| operation.no_arena | &cNo waiting game is available. | &c暂时没有可加入的候场房间。 |
| operation.preparing | &ePreparing the map... | &e正在准备地图…… |
| operation.already_joined | &cYou are already in a game. | &c你已在一场游戏中。 |
| operation.joined | &aJoined %arena%. | &a已加入%arena%。 |
| operation.left | &aYou left the game. | &a你已离开游戏。 |
| operation.locale | &aLanguage: %language% | &a语言：%language% |
| operation.admin_busy | &eAn administrative operation is in progress. Please try again shortly. | &e正在处理上一次管理操作，请稍后重试。 |
| operation.reload_busy | &cWait until all games are empty before reloading. | &c请等待全部游戏清空后再重新加载。 |
| operation.reload_ok | &aConfiguration loaded: %revision% | &a配置已加载：%revision% |
| operation.validation_failed | &cConfiguration check failed. See the server log. | &c配置检查失败，请查看服务器日志。 |
| operation.validation_ok | &aConfiguration and map checks passed. | &a配置和地图检查通过。 |
| operation.setlobby_ok | &aLobby location saved. | &a大厅位置已保存。 |
| operation.recovery | &eRestoring your saved state... | &e正在恢复你的原有状态…… |
| operation.recovery_failed | &cRestoration is pending. Please contact an administrator. | &c状态恢复尚未完成，请联系管理员。 |
| operation.pause | &eThe game is paused while the map recovers. | &e地图恢复期间，游戏已暂停。 |
| operation.resume | &aThe game has resumed. | &a游戏已恢复。 |
| operation.aborted | &cThe game ended because of a technical problem. This game will not count toward rankings. | &c游戏因技术问题中止，本场不计入排行榜。 |
| operation.diagnostic | &aDiagnostic report saved: %reportId% | &a诊断报告已保存：%reportId% |
| operation.stats | &f%player% &7- &a%stat%: %value% | &f%player% &7- &a%stat%：%value% |
| operation.top | &e%rank%. &f%player% &7- &a%value% | &e%rank%. &f%player% &7- &a%value% |
| operation.top_empty | &7No results yet. | &7暂无成绩。 |
| operation.status | &f%arena% &7%state% &e%players% &7tick=%tick% pending=%pending% hostiles=%hostiles% profile=%revision% | &f%arena% &7%state% &e%players% &7tick=%tick% pending=%pending% hostiles=%hostiles% profile=%revision% |
| detail.stale_view | &eThe price changed. Please check and click again. | &e价格已变化，请查看后再次点击。 |
| detail.not_owner | &cThis prize belongs to another player. | &c这份奖品属于另一位玩家。 |
| detail.connector | &aRIGHT-CLICK to open. | &a右键点击开启。 |
| detail.selected | &aSelected | &a已选中 |
| detail.revived | &aRevived! | &a你已被救起！ |
| detail.select_gun_slot | &eSelect an unlocked gun slot to replace its weapon. | &e请选中一个已解锁的枪械槽位，以替换其中的武器。 |
| weapon.stat.targets | &7• Enemies Affected: &a%value% | &7• 影响敌人数：&a%value% |
| weapon.stat.knockback | &7• Knockback Cooldown: &a%value% | &7• 击退冷却：&a%value% |
| weapon.label.damage | Damage | 伤害 |
| weapon.label.ammo | Ammo | 弹药 |
| weapon.label.clip | Clip Ammo | 弹匣 |
| weapon.label.fire_interval | Fire Rate | 射击间隔 |
| weapon.label.reload | Reload | 装填 |
| weapon.label.targets | Enemies Affected | 影响敌人数 |
| weapon.label.knockback | Knockback Cooldown | 击退冷却 |
| practice.gun.name | &6PracticeGun | &6练习枪 |
| practice.gun.lore | &7Practice with this gun! | &7使用这把枪进行练习！ |
| mob.name.zombie | Zombie | 僵尸 |
| mob.name.pig_zombie | Pig Zombie | 猪人僵尸 |
| mob.name.zombie_wolf | Zombie Wolf | 僵尸狼 |
| mob.name.lil_bombie | Lil Bombie | 小邦比 |
| mob.name.empowered_zombie | Empowered Zombie | 强化僵尸 |
| mob.name.fire_zombie | Fire Zombie | 火焰僵尸 |
| mob.name.magma_zombie | Magma Zombie | 熔岩僵尸 |
| mob.name.magma_cube | Magma Cube | 熔岩怪 |
| mob.name.blaze | Blaze | 烈焰人 |
| mob.name.skelefish | Skelefish | 骷髅蠹虫 |
| mob.name.silverfish | Silverfish | 蠹虫 |
| mob.name.guardian_zombie | Guardian Zombie | 守卫者僵尸 |
| mob.name.enderman_zombie | Enderman Zombie | 末影人僵尸 |
| mob.name.endermite | Endermite | 末影螨 |
| operation.connection_failed | &cConnection update failed. Please reconnect. | &c连接更新失败，请重新连接服务器。 |
| practice.hit | &cHit! | &c命中！ |
| operation.round_jump | &aWaiting for Round %round% to start. | &a已进入第%round%回合开始前的间歇。 |
| operation.gold_granted | &aGranted %displayName% %gold% gold. | &a已给予%displayName% %gold%金币。 |
| result.border | &a&m----------------------------------------------------- | &a&m----------------------------------------------------- |
| result.won |            &f&lZOMBIES &8- &6&lVICTORY! |             &f&l僵尸末日 &8- &6&l胜利！ |
| result.lost |           &f&lZOMBIES &8- &c&lGAME OVER |            &f&l僵尸末日 &8- &c&l游戏结束 |
| result.aborted |          &f&lZOMBIES &8- &c&lSTOPPED |           &f&l僵尸末日 &8- &c&l比赛已停止 |
| result.overview |   &7Dead End &8\| &e%difficulty% &8\| &7Time: &a%time% |   &7穷途末路 &8\| &e%difficulty% &8\| &7用时：&a%time% |
| result.space |   |   |
| result.team_entry |   &eTop Slayer: &f%displayName% &7- &a%value% kills |   &e击杀之星：&f%displayName% &7- &a%value% 击杀 |
| result.unranked |   &8This match does not count towards leaderboards. |   &8本局不计入排行榜。 |
| result.personal_combat |   &fKills: &a%value% &8\| &fRounds: &a%round% |   &f击杀：&a%value% &8\| &f存活回合：&a%round% |
| result.personal_building |   &fDoors: &a%value% &8\| &fBoards: &a%count% |   &f开门：&a%value% &8\| &f修窗：&a%count% |
| result.personal_life |   &fRevives: &a%value% &8\| &fDeaths: &a%count% &8\| &fSurvived: &a%time% |   &f救援：&a%value% &8\| &f死亡：&a%count% &8\| &f存活：&a%time% |
| operation.paused | &eMatch paused. Shops, upgrades and the Lucky Chest remain available. | &e对局已暂停。购买、强化和抽奖仍可使用。 |
| operation.resumed | &aMatch resumed. | &a对局已继续。 |

## 全部采用文件与指纹

[JSON清单](../contracts/source-manifest.json)。文件位于原材料目录，校验时读取实际文件，不复制另一份可漂移的数值。

| 文件 | 字节 | SHA256 |
| --- | --- | --- |
| [phloxz-config-1.8.json](../../../docs/implementation-kit/replica-supplement/data/phloxz-config-1.8.json) | 31700 | efe0969a08024d1c36468d8ec117d145da6269d14867fdd42d93ffaca0e7e4dd |
| [adoption-policy.json](../../../docs/implementation-kit/working-profile/data/adoption-policy.json) | 1357 | 1b1becfc17ff8de2a41db97271d40e2da32ffdbc2bb85afb912122fea11771e9 |
| [ai-combat-adopted.json](../../../docs/implementation-kit/working-profile/data/ai-combat-adopted.json) | 2224 | 4ee8215157fb94f93425b52e6e0f0de944a959a412c30c5ab51946399e7d0f7c |
| [bilingual-starter.json](../../../docs/implementation-kit/working-profile/data/bilingual-starter.json) | 30488 | eef8c202838f2acfb092a3746fdead1ced1633189ca3e605166d23649b696d45 |
| [chest-migration.json](../../../docs/implementation-kit/working-profile/data/chest-migration.json) | 7833 | 7ce35e908eb612f43c71a7e369c38a05bc8dc5dea0647f564f2c3a6afe5de9db |
| [color-audit-summary.json](../../../docs/implementation-kit/working-profile/data/color-audit-summary.json) | 4237 | 0ee01905808ad138902efad07fd491f313b1a77302a933d63d2a21f3e32a97e8 |
| [color-contract.json](../../../docs/implementation-kit/working-profile/data/color-contract.json) | 10087 | 8dabb3ae64a1d045fbda0638db77857814e267656c1d8a8dc6ce6fc08d4f40e2 |
| [corpse-model.json](../../../docs/implementation-kit/working-profile/data/corpse-model.json) | 1707 | 81fa567872917f0ef8c43039d771f1ebdf78769af3ff4443ef37561f8742d54e |
| [development-status.json](../../../docs/implementation-kit/working-profile/data/development-status.json) | 159596 | 260e91a30a365d26bfc418261cb4c6f4b19d9af844737ab9bb4421ccf99b8b95 |
| [economy-adopted.json](../../../docs/implementation-kit/working-profile/data/economy-adopted.json) | 4552 | 26f108e93691622af87397ebc3d9e61123ed75cd7b74ab0bacae2b39b07c1ce5 |
| [effects-adopted.json](../../../docs/implementation-kit/working-profile/data/effects-adopted.json) | 38037 | 51f57fd8b9ce8ea671cb065c78b0972eee6321cf9d89048d0c96a99158310148 |
| [format-sources.json](../../../docs/implementation-kit/working-profile/data/format-sources.json) | 1577 | d45f101611e402603b8f6b16444b535fac7b6e3f1151557710be919b4bad3853 |
| [gameplay-decisions.json](../../../docs/implementation-kit/working-profile/data/gameplay-decisions.json) | 1878 | 9e160a2d08c3a037489bc5ff763889a002156ddb682a7f2e5835b7c4ba6cfaa3 |
| [holograms-adopted.json](../../../docs/implementation-kit/working-profile/data/holograms-adopted.json) | 27441 | cab854f67bb58959cb625176ab696268fce76779080a1e81a38daf826ba0b35d |
| [map-conversion-report.json](../../../docs/implementation-kit/working-profile/data/map-conversion-report.json) | 2685 | c5d5bed19a8723db8ae7651d576474e60e0371fef84e0273c7bae59e9a949a1f |
| [map-models-adopted.json](../../../docs/implementation-kit/working-profile/data/map-models-adopted.json) | 379262 | ef37740c47e3dbb103324cd77ca6737a30c2c1a182f1929f36d9cddefd7f596e |
| [map-preserved-chunk-hashes.json](../../../docs/implementation-kit/working-profile/data/map-preserved-chunk-hashes.json) | 34771 | e5eeaa74e2230a878a23485bd3a43917a5825986d166e5b865553cc298b1a07f |
| [map-text-color-audit.json](../../../docs/implementation-kit/working-profile/data/map-text-color-audit.json) | 51775 | 96652aab569b2449b017887b1c98e9739fe09d8d6c90c726e9ebf442d25b3da1 |
| [map-y8-replacements.json](../../../docs/implementation-kit/working-profile/data/map-y8-replacements.json) | 3768186 | d44d44ff10088b1d4c0cd8df7d6f4408b61b315beeff00b1b9923db853fbd089 |
| [match-flow-adopted.json](../../../docs/implementation-kit/working-profile/data/match-flow-adopted.json) | 2461 | 982825c0568c69f9a0d8a6ba0508fc627c2da1fc5a85272b786c783fbe170cfc |
| [mob-attributes-adopted.json](../../../docs/implementation-kit/working-profile/data/mob-attributes-adopted.json) | 31014 | ae6bd248f87bd175af5b128010d8f3a6911c9e50e6676110e23992a038bc256e |
| [mob-combat-adopted.json](../../../docs/implementation-kit/working-profile/data/mob-combat-adopted.json) | 25309 | ff6eaf07177262df164251c8b238ed8a9ab1dd7e5a21acda3ae1b64c32937984 |
| [mob-head-textures.json](../../../docs/implementation-kit/working-profile/data/mob-head-textures.json) | 6423 | d7e28695490336f7c372b2c322310ed7009f3b106d9ff951fbc4c197d9a86d0f |
| [mob-visuals-adopted.json](../../../docs/implementation-kit/working-profile/data/mob-visuals-adopted.json) | 27424 | 83c9d048adf7aec94a6665d5a23fb5f7975097a7cdde81cf06f7dd1fd5b1bd03 |
| [particle-presets.json](../../../docs/implementation-kit/working-profile/data/particle-presets.json) | 27353 | 388a94dd48b14ed0faa09ddc5938394717e6ad864ace2e713d748c91bd9a924c |
| [perks-player-adopted.json](../../../docs/implementation-kit/working-profile/data/perks-player-adopted.json) | 6814 | d395baff148b7dfc36e9b256e01f3e6d830a926bee2bc73b64d72f4abf4089fa |
| [powerups-adopted.json](../../../docs/implementation-kit/working-profile/data/powerups-adopted.json) | 1538 | bc6a8144a6c1580550c93dbbd722c4b5c983b5ca9199091642c0a37bc811503a |
| [production-scope.json](../../../docs/implementation-kit/working-profile/data/production-scope.json) | 2557 | b320aabcbe505afaaa45f91864f6ad9aa83eabf53e58ef3f456749cd4230825b |
| [remaining-checks.json](../../../docs/implementation-kit/working-profile/data/remaining-checks.json) | 6491 | 33e456724415bd4b7224402c308f6ef3c0783b42388e18fe7f6a66675071f1de |
| [revive-death.json](../../../docs/implementation-kit/working-profile/data/revive-death.json) | 7064 | 3c1ba98778b6dcad9fae6ec7e76e800e0bc24fea2a78e2c7203a6d85eb7827df |
| [rounds-designed-hard.json](../../../docs/implementation-kit/working-profile/data/rounds-designed-hard.json) | 58674 | f64400774b646c5675dc90c26cead08dcbf394c78becd8e9f771664337d6be4e |
| [rounds-designed-normal.json](../../../docs/implementation-kit/working-profile/data/rounds-designed-normal.json) | 58477 | fb160df9fab425f3f47a755e8511f3e9caf53f4b29970281d69e5678a8d923db |
| [rounds-designed-rip.json](../../../docs/implementation-kit/working-profile/data/rounds-designed-rip.json) | 59965 | 20c41c0d161e63e2e4aaa653da639fbb8cbed5617fe4a530c65cd03e07c7559d |
| [source-recheck-2026-10-08.json](../../../docs/implementation-kit/working-profile/data/source-recheck-2026-10-08.json) | 1723 | 1c4946e6793e5edd4854e2a035d3ed97f656041b5471f84d029624d37d17a9e8 |
| [spatial-adopted.json](../../../docs/implementation-kit/working-profile/data/spatial-adopted.json) | 377682 | f5f88a4152713bae74f97c3a261878dea33ba7f920bb6db4c408591a1bd31713 |
| [ui-catalog.json](../../../docs/implementation-kit/working-profile/data/ui-catalog.json) | 294998 | e45cca1bd84dff4969247d739cf43ec5f5fd44baee4f913568f33d31d2efd43e |
| [ui-layouts.json](../../../docs/implementation-kit/working-profile/data/ui-layouts.json) | 133925 | 1ac917ee07f805678ca84ef2e93583e8960a2e964b95d1809164754de592ba2c |
| [video-visual-audit.json](../../../docs/implementation-kit/working-profile/data/video-visual-audit.json) | 14781 | e2d953557fe66ffa8e618916e1488c31fd6ef23798abc1e4ecfad082ce905a4b |
| [wave-design.json](../../../docs/implementation-kit/working-profile/data/wave-design.json) | 6419 | e24d06a04b481e4fcf591c89dab2f00d1f6fb88063c34ae070ae6bae329f8d51 |
| [weapon-runtime-adopted.json](../../../docs/implementation-kit/working-profile/data/weapon-runtime-adopted.json) | 32257 | 9552a6dd4b68174b6b4b6c4c697890111d898f08a5d71427b1badfb6e04b6f3a |
| [wiki-recheck.json](../../../docs/implementation-kit/working-profile/data/wiki-recheck.json) | 758 | 86e4e0932723c8ea96b686fc3049dec592c5c6fa6118a12ea0b1f465ab598c1e |
| [windows-adopted.json](../../../docs/implementation-kit/working-profile/data/windows-adopted.json) | 2408 | 01556b55133b8e84efaaab1498d6227a9a76ac0ee3d15626126f3891b70f0e6a |
| [MHF_Blaze.json](../../../docs/implementation-kit/working-profile/sources/mob-heads/MHF_Blaze.json) | 1292 | bf2b068df62bcb47aba3d19bb5a290e7f86589669c7f9a9fa8efaeb9f8db704e |
| [MHF_Enderman.json](../../../docs/implementation-kit/working-profile/sources/mob-heads/MHF_Enderman.json) | 1299 | 9c5182e7ffb43146d60f369fa4e5eebcb8368de956179ddeb580c7b1cd6dd5ae |
| [MHF_Guardian.json](../../../docs/implementation-kit/working-profile/sources/mob-heads/MHF_Guardian.json) | 1364 | 1f4526eee7f1354764ba02a018e08ed07140db2d3b847be1906914da031cb506 |
| [MHF_LavaSlime.json](../../../docs/implementation-kit/working-profile/sources/mob-heads/MHF_LavaSlime.json) | 1300 | 4655a77c7dbe9c8bcae510b3d4556850731245f4d29a0c87388a6c4eae703aa1 |
| [level.dat](../../../docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9/level.dat) | 545 | 8f57d19f20ad143b36025483d82ec7f28f1e08b4ccc1b069d475fce34f282530 |
| [r.-1.-1.mca](../../../docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9/region/r.-1.-1.mca) | 180224 | f151e8b8ddaadbef4d8a7a280a4cddefefb16f934e0eeb8c82ab0701b0bab1ed |
| [r.-1.0.mca](../../../docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9/region/r.-1.0.mca) | 303104 | c66db486939b660740dc4a77c0a740a41734977bb9677bf3bb2ad1e8e195ea27 |
| [r.0.-1.mca](../../../docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9/region/r.0.-1.mca) | 237568 | 79ddf5141ed57d9bec9cc43402f4fc25a14c0c36720b5dd476035cf8d8a82cba |
| [r.0.0.mca](../../../docs/implementation-kit/working-profile/worlds/DeadEnd-1.8.9/region/r.0.0.mca) | 413696 | c95e3fcd4aaf36091dd420e8ebc2ffaa8b6754d3ca0f1ff5408d3595b71b4316 |


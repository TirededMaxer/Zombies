"""Build active UI data; legacy evidence is immutable, project overrides are explicit."""
from pathlib import Path
import json,re,copy
P=Path(__file__).resolve().parents[1];K=P.parent;D=P/'data'
def rd(p):return json.loads(p.read_text())
def save(n,x):(D/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
source=rd(K/'replica-supplement/data/phloxz-config-1.8.json');sp=rd(D/'spatial-adopted.json');rows=[]
def put(key,en,zh,origin='project wording using adopted source palette',pointer=None):
 assert re.findall(r'[&§][0-9a-fk-or]',en,re.I)==re.findall(r'[&§][0-9a-fk-or]',zh,re.I),(key,'format')
 assert re.findall(r'%[^%]+%|\{[^}]+\}',en)==re.findall(r'%[^%]+%|\{[^}]+\}',zh),(key,'tokens')
 rows.append(dict(key=key,en_us=en,zh_cn=zh,origin=origin,source_pointer=pointer,original_hypixel_color_verified=False))
def fromsrc(key,path,zh):
 v=source
 for x in path.split('/'):v=v[int(x)] if isinstance(v,list) else v[x]
 put(key,v,zh,'verbatim adopted replica text; self-translated Chinese','/'+path)
# Names/lore retain the source color codes; active lore overrides conflicting historic behavior.
for x in rd(D/'bilingual-starter.json')['entries']:
 if '/PracticeGun/' in x['key']:continue
 if '/Perks/' in x['key'] and '/Lores/' in x['key']:continue
 put('legacy'+x['key'],x['en_us'],x['zh_cn'],'verbatim adopted replica text; self-translated Chinese',x['key'])
translations='''Round|&c&l第 %round% 回合
GameOver|&c&l游戏结束
TitleWin|&a你胜利了！
SubTitleWin|&7你坚持到了第 %round% 回合！
TitleLoose|&c游戏结束！
SubTitleLoose|&7你坚持到了第 %round% 回合！
NotEnoughGold|%prefix%&c你没有足够的金币购买！
EarnGold|%prefix%&6+ %gold% 金币
WindowRepairInformation|&e按住潜行以修复。
WindowRepair|%prefix%&a正在修复窗口。继续按住潜行以修复。
WindowRepairStopped|%prefix%&c修复已停止。按住潜行以继续！
WindowRepaired|%prefix%&a你已完全修复这个窗口！
WindowRepairFailed|%prefix%&c敌人在附近时无法修复窗口！
WeaponCooldownInformation|&c&l冷却中
WeaponReloadInformation|&c&l装填中
GameStartCountdown|%prefix%&e游戏将在 %time% &e秒后开始！
GameStopCountdown|%prefix%&c游戏将在 %time% &c秒后重新开始！
OpenDoor|%prefix%%displayName% &7开启了 &a&l%doorName%
EmptyPlayer|&7空位
QuitState|&c离线
DeadState|&c死亡
ReviveState|&e待救援
BossSpawn|%prefix%%name% &7出现了！
BossKill|%prefix%%displayName% &7击杀了 %name%&7！
BombieName|&6&l炸弹僵尸
InfernoName|&c&l炼狱
TheBroodmotherName|&5&l育母蜘蛛
KnockedDownTitle|&f%displayName% &7倒下了！
ReviveTitle|&a正在救援你……
ReviveActionBar|&a你将在 &c%time%秒后死亡
Revive|%prefix%%displayName%&e在&a%area%&e被&7%name%&e击倒了！你有&c%time%秒&e可以救援他们！
Revived|%prefix%&f%displayName% &e救起了 &f%revivedDisplayName%&e！
ReviveDead|%prefix%&f%displayName% &7被 %name%&7击杀！
ReviveDeadUnknown|%prefix%&f%displayName% &7死亡了。
DeathTitle|&c你死亡了！
DeathSubTitle|&7你将在下一回合复活。
Shop/Armor/Unlocked|&6已解锁
Shop/Armor/NotUnlocked|&6%goldValue% 金币
Shop/Armor/Purchase|%prefix%&a你购买了 &9%armorName%&a！
Shop/Armor/AlreadyWearing|%prefix%&c你已穿戴该护甲！
Shop/Armor/Downgrade|%prefix%&c该护甲弱于你当前的护甲。
Shop/Weapon/Name|&a%weaponName%
Shop/Weapon/NotUnlocked|&6%goldValue% 金币
Shop/Weapon/AmmoName|&a%weaponName% 弹药
Shop/Weapon/Purchase|%prefix%&a你购买了 &9%weaponName%&a！
Shop/Weapon/AlreadyMaxAmmo|%prefix%&c这把武器的弹药已满！
Shop/Weapon/WrongClick|%prefix%&c请手持枪械槽位中的物品购买枪械！
Shop/Weapon/SwapWeapon|%prefix%&c你已拥有该武器！切换到它并点击以补充弹药。
Shop/Perks/Purchase|%prefix%&e你激活了 &9%perkName% 技能&e！
Shop/Perks/AlreadyPurchased|%prefix%&c你已激活 %perkName%！
Shop/Perks/RequiresPower|%prefix%&c技能机器需要电力！先找到并激活 &6电源开关 &c所在的 &a&l发电站 &c！
Shop/Perks/MaxPerks|%prefix%&c你最多同时拥有3个技能。切换到快捷栏中的技能后再次点击机器以替换！
Shop/Perks/Unlocked|&6已解锁
Shop/Perks/HologramHeader|&b%perkName%
Shop/Perks/InactiveHologramFooter|&7&o需要电力！
Shop/Perks/ActiveHologramFooter|&6%goldValue% 金币
PowerSwitch/Title|%displayName% &7接通了电力！
PowerSwitch/SubTitle|&7你现在可以使用机器！
PowerSwitch/HologramHeader|&6&l电源开关
PowerSwitch/InactiveHologramFooter|&6%goldValue% 金币
PowerSwitch/ActiveHologramFooter|&7&o已激活！
PowerSwitch/AlreadyActivated|%prefix%&c电力已经接通！
WeaponsChest/Inactive/Hologram/0|&5武器箱
WeaponsChest/Inactive/Hologram/1|&e&l%goldValue% 金币
WeaponsChest/Active/Hologram/0|&5武器箱
WeaponsChest/Active/Hologram/1|&e&l%displayName% 正在抽取……
WeaponsChest/Active/Hologram/2|%weaponName%
WeaponsChest/ActiveFinished/Hologram/0|&c%time%秒
WeaponsChest/ActiveFinished/Hologram/1| 
WeaponsChest/ActiveFinished/Hologram/2|&5武器箱
WeaponsChest/ActiveFinished/Hologram/3|&e右键点击领取
WeaponsChest/ActiveFinished/Hologram/4|%weaponName%
WeaponsChest/NotActive|%prefix%&c这个武器箱当前不可用！
WeaponsChest/InUse|%prefix%&c其他玩家正在使用武器箱，请稍后再试！
WeaponsChest/Moved|%prefix%&7这个 &5武器箱 &7已迁移到新位置！
WeaponsChest/FoundWeapon|%prefix%%displayName% &7找到了 %weaponName% &7来自 &5武器箱&7！
WeaponsChest/PersonalFoundWeapon|%prefix%&7你找到了 %weaponName% &7来自 &5武器箱&7！ &7你有 &c%claimDuration%秒 &7领取，随后它将消失！
WeaponsChest/Claimed|%prefix%&7你领取了 %weaponName% &7来自 &5武器箱&7！
WeaponsChest/WrongClick|%prefix%&c请切换到枪械槽位领取枪械！
UltimateMachine/HologramHeader|&a&l终极强化机器
UltimateMachine/InactiveHologramFooter|&7&o需要电力！
UltimateMachine/ActiveHologramFooter|&6%goldValue% 金币
UltimateMachine/Upgraded|%prefix%&e你强化了 &9%weaponName% &e至 &9终极等级&e！
UltimateMachine/AlreadyUpgraded|%prefix%&e你已将武器强化至 &9终极等级&e！
UltimateMachine/HoldingInvalidWeapon|%prefix%&c你没有手持武器！
UltimateMachine/RequiresPower|%prefix%&c终极强化机器需要电力！先激活 &6电源开关 &c所在的 &a&l发电站 &c！
TeamMachine/HologramHeader|&a&l团队机器
TeamMachine/InactiveHologramFooter|&7&o需要电力！
TeamMachine/ActiveHologramFooter|&e右键点击打开！
TeamMachine/RequiresPower|%prefix%&c团队机器需要电力！先激活 &6电源开关 &c所在的 &a&l发电站 &c！
TeamMachine/InventoryName|团队机器
TeamMachine/Activate|%prefix%%displayName% &7激活了 &a&l%purchasedType% &7来自 &a团队机器&7！
TeamMachine/DragonsWrath/KillMessage|%prefix%&a击杀了 %killedEnemies% 个敌人！
TeamMachine/CloseItem/DisplayName|&c关闭
Difficulty/Normal|&a普通
Difficulty/Hard|&c困难
Difficulty/RIP|&4安息
Spectator/Teleporter/InventoryName|&7传送器
Spectator/Teleporter/ItemName|&7传送器
PracticeDummy/Name|&c训练用僵尸
PracticeDummy/HologramName|&e&l右键点击 &7射击！'''
for line in translations.splitlines():
 path,zh=line.split('|',1);fromsrc(path,'Messages/'+path,zh)
for typ,name,color in [('DOUBLE_GOLD','双倍金币','6'),('MAX_AMMO','弹药补给','9'),('INSTA_KILL','一击必杀','c')]:
 for leaf in ['Title','Hologram']:
  fromsrc('Powerups/'+typ+'/'+leaf,'Messages/Powerups/'+typ+'/'+leaf,'&'+color+('&l' if leaf=='Hologram' else '')+name)
 if typ=='MAX_AMMO':zh='%prefix%%displayName% &e激活了 &9&l弹药补给&e！'
 else:zh=f'%prefix%%displayName% &e激活了 &{color}&l{name} &e持续 &c%duration%秒&e！'
 fromsrc('Powerups/'+typ+'/Message','Messages/Powerups/'+typ+'/Message',zh)
for key,en,zh in [
 ('prefix','&7[&6Zombies&7] ','&7[&6僵尸末日&7] '),
 ('chest.expired','&cYour &6%weaponName%&c expired and was removed.','&c你的 &6%weaponName%&c已过期并被清除。'),
 ('chest.duplicate','&a%weaponName% &7ammo refilled.','&a%weaponName% &7弹药已补满。'),
 ('transaction.no_targets','&cThere are no eligible targets.','&c当前没有符合条件的目标。'),
 ('transaction.failed','&cPurchase failed. No Gold was spent.','&c购买失败，未消耗金币。'),
 ('transaction.alive_only','&cYou must be alive to use this.','&c只有存活时才能使用。'),
 ('transaction.too_far','&cMove closer to use this.','&c请靠近后使用。'),
 ('match.technical_abort','&cThe match could not continue.','&c本场游戏无法继续。'),
 ('match.time_limit','&cTime limit reached!','&c已达到时间上限！'),
 ('match.countdown_cancelled','&cCountdown cancelled.','&c倒计时已取消。'),
 ('match.rejoined_dead','&7You rejoined as a spectator.','&7你以观战状态重新加入。'),
 ('round.cleared','&aRound %round% cleared!','&a第 %round% 回合已完成！'),
 ('round.next','&7Next round in &e%time%s','&7下一回合还有 &e%time%秒'),
 ('revive.prompt','&eHold SNEAK to revive &f%displayName%','&e按住潜行救援 &f%displayName%'),
 ('revive.progress','&aReviving &f%displayName% &e%progress%%','&a正在救援 &f%displayName% &e%progress%%'),
 ('revive.cancelled','&cRevive interrupted.','&c救援中断。'),
 ('revive.occupied','&eA teammate is already reviving this player.','&e已有队友正在救援该玩家。'),
 ('inventory.empty_gun','&7Empty Weapon Slot','&7空武器槽'),
 ('inventory.locked_gun','&8Requires Extra Weapon','&8需要额外武器技能'),
 ('inventory.empty_perk','&7Empty Perk Slot','&7空技能槽'),
 ('lobby.book','&aHow to Play','&a游戏玩法'),
 ('lobby.leave','&cReturn to Lobby','&c返回大厅'),
 ('spectator.settings','&cSpectator Settings','&c观战设置'),
 ('spectator.again','&bPlay Again','&b再玩一局'),
 ('spectator.speed','&aFlying Speed: %speed%','&a飞行速度：%speed%'),
 ('menu.difficulty','Select Difficulty','选择难度'),
 ('menu.select','&eClick to select!','&e点击选择！'),
 ('menu.leader_only','&cOnly the party leader can change difficulty.','&c只有队长可以更改难度。'),
 ('score.title','&e&lZOMBIES','&e&l僵尸末日'),
 ('score.gold','&6Gold: &e%gold%','&6金币：&e%gold%'),
 ('score.zombies','&fZombies Left: &a%count%','&f剩余怪物：&a%count%'),
 ('score.map','&fMap: &aDead End','&f地图：&a穷途末路'),
 ('score.date','&7%date%','&7%date%'),
 ('score.players','&fPlayers: &a%players%/%capacity%','&f玩家：&a%players%/%capacity%'),
 ('score.starting','&fStarting in &a%seconds%s','&f将在 &a%seconds%秒后开始'),
 ('score.waiting','&fWaiting for players...','&f等待玩家加入……'),
 ('score.mode','&fDifficulty: %difficulty%','&f难度：%difficulty%'),
 ('score.player','%status_color%%displayName% &7%state%','%status_color%%displayName% &7%state%'),
 ('score.footer','&ewww.hypixel.net','&ewww.hypixel.net'),
 ('ammo.counter','&e%clip%&7/&e%reserve%','&e%clip%&7/&e%reserve%'),
 ('boss.health','%name% &c%health% HP','%name% &c%health% 生命'),
 ('ultimate.max','&cMaximum upgrade reached.','&c已达到最高强化等级。')]:put(key,en,zh)
# Active perk descriptions state the adopted mechanics rather than conflicting old lore.
pl={'speed':('Gain Speed I.','获得速度I。'),'extra_health':('Gain 10 maximum HP.','增加10点最大生命值。'),'fast_revive':('Revive teammates in 0.3 seconds.','在0.3秒内救起队友。'),'flame_bullets':('Bullets ignite vulnerable enemies.','子弹点燃可燃烧的敌人。'),'frozen_bullets':('Bullets briefly slow enemies.','子弹使敌人短暂减速。'),'extra_weapon':('Adds one weapon slot.','增加一个武器槽位。'),'quick_fire':('Reduces time between shots by 25%.','缩短25%的射击间隔。')}
for id,(en,zh) in pl.items():put('perk.'+id+'.lore','&7'+en,'&7'+zh)
put('perk.lifecycle','&8&oLost after full death at the next round, or rejoin.','&8&o完全死亡后于下一回合或重连时失去。')
# Weapon item variants: data values derive from selected image fixtures, not legacy config damage.
namezh={'knife':'小刀','pistol':'手枪','rifle':'步枪','shotgun':'霰弹枪','sniper':'狙击枪','rocket_launcher':'火箭发射器','elder_gun':'远古守卫者枪','flamethrower':'火焰喷射器','zombie_soaker':'僵尸水枪','gold_digger':'淘金者','the_puncher':'击退斧','zombie_zapper':'僵尸电击枪','blow_dart':'吹箭'}
nameen={x['weapon_id']:x['name_visible'].replace('Ultimate ','').replace(' Ultimate','') for x in rd(K/'data/weapons.json')['entries']}
mat={re.sub('[^a-z]','',x.lower()):v['Material'] for x,v in source['Weapon'].items()}
weapons=[]
fixtures=[]
for raw in rd(K/'data/weapons.json')['entries']:
 if 'state' in raw:fixtures.append(raw)
 else:
  for kind,field in [('base','base_display'),('ultimate','upgrade_display')]:
   if raw.get(field):fixtures.append(dict(raw,id=raw['id']+'_'+kind,state=kind,stats=raw[field],name_visible=raw['name_visible']+(' Ultimate' if kind=='ultimate' else '')))
for i,x in enumerate(fixtures):
 id=x['weapon_id'];pref='&6&l' if x['state']!='base' else '&6';key='weapon.fixture.'+x['id'];put(key+'.name',pref+x['name_visible'],pref+('强化' if x['state']!='base' else '')+namezh[id], 'source visible gold name family; exact bold/color code selected',x['source_snapshot']+x['source_pointer'])
 material=mat.get(re.sub('[^a-z]','',id),'GOLD_HOE' if id=='gold_digger' else None);assert material,id
 weapons.append(dict(id=x['id'],weapon_id=id,state=x['state'],material=material,data=0,name_key=key+'.name',display_stats=copy.deepcopy(x['stats']),source=x['source_snapshot']+x['source_pointer'],unbreakable=True,hide_flags=63,amount='clip clamped1..64 for guns;1 for melee; true ammo tracked in server state',identity='internal NBT stable weapon_id + upgrade_level; never use visible name',lore_order=['description','blank','damage','ammo','clip','fire_interval','reload','blank','controls'],attribute_modifiers='suppress vanilla item attack attributes; authoritative weapon combat handler',runtime_stats='must bind to combat parameters separately; fixtures can conflict by era'))
for id,en,zh in [('damage','Damage','伤害'),('ammo','Ammo','弹药'),('clip','Clip Ammo','弹匣'),('fire_interval','Fire Rate','射击间隔'),('reload','Reload','装填')]:put('weapon.stat.'+id,'&7• '+en+': &a%value%','&7• '+zh+'：&a%value%')
put('weapon.reload','&eLEFT-CLICK &7to reload.','&e左键点击 &7装填。');put('weapon.shoot','&eRIGHT-CLICK &7to shoot.','&e右键点击 &7射击。')
# Active items bind every selected runtime level, including six Gold Digger states.
active_items=[]
legacy_by_id={re.sub('[^a-z]','',x.lower()):(x,v) for x,v in source['Weapon'].items()}
for w in rd(D/'weapon-runtime-adopted.json')['weapons']:
 id=w['weapon_id'];pair=legacy_by_id.get(re.sub('[^a-z]','',id));label=pair[1]['DisplayName'] if pair else '&6Gold Digger';material=pair[1]['Material'] if pair else 'GOLD_HOE'
 for lev in w['levels']:
  n=lev['level'];pref='&6&l' if n else '&6';en=re.sub(r'[&§][0-9a-fk-or]','',label,flags=re.I);en=('Ultimate '+en if n else en);zh=('强化' if n else '')+namezh[id]
  if id=='gold_digger':en='Gold Digger '+['I','II','III','IV','V','VI'][n];zh='淘金者 '+['I','II','III','IV','V','VI'][n]
  key=f'weapon.active.{id}.{n}';put(key,pref+en,pref+zh)
  desc=[r['key'] for r in rows if pair and r['key'].startswith('legacy/Weapon/'+pair[0]+'/Lores/')]
  if id=='gold_digger':desc=['weapon.gold_digger.description']
  active_items.append(dict(weapon_id=id,level=n,material=material,data=0,display_name_key=key,description_keys=desc,runtime_stats_ref=f'weapon-runtime-adopted.json#weapons/{id}/levels/{n}',numeric_lore='render adopted level damage, magazine/reserve and tick/20 seconds; Puncher target count/cooldown instead of ammo; no stats from alternate fixtures',unbreakable=True,hide_flags=63,enchantments={'DAMAGE_UNDEAD':2} if id=='knife' and n else {},identity_nbt={'zombies.weapon':id,'zombies.level':n},origin='adopted source material/name palette with working level values'))
put('weapon.gold_digger.description','&7Upgrade repeatedly to increase its power.','&7可多次强化以提升威力。')
# All menu slots are zero-based Bukkit upper-inventory indexes.
team=[]
for id,slot,material,cost,en,zh,descen,desczh in [
 ('ammo_supply',11,'ARROW',1000,'Ammo Supply','弹药补给',['Refills all of your team\'s weapons.'],['补满全体队友武器的弹药。']),
 ('full_revive',13,'GOLDEN_APPLE',2000,'Full Revive','全体复活',['Revives all downed and dead','teammates.'],['复活所有倒地和死亡的','队友。']),
 ('dragons_wrath',15,'DRAGON_EGG',3000,"Dragon's Wrath",'龙之怒',['Kills enemies within 15 blocks','after 2 seconds.'],['在2秒后击杀15格','范围内的敌人。'])]:
 for state,col in [('enabled','a'),('insufficient_gold','c')]:put('team.'+id+'.'+state,'&'+col+en,'&'+col+zh)
 lore=[]
 for j,(e,z) in enumerate(zip(descen,desczh)):
  key='team.'+id+'.lore.'+str(j);put(key,'&7'+e,'&7'+z);lore.append(key)
 team.append(dict(id=id,slot=slot,material=material,data=0,amount=1,name_by_state={s:'team.'+id+'.'+s for s in ['enabled','insufficient_gold']},lore=lore+['blank','menu.cost','blank','menu.purchase'],cost_initial=cost,action=id,disabled_reasons=['requires_power','insufficient_gold','no_targets','not_alive'],disabled_last_line='corresponding error key',layout_origin='27slot observed team machine, central golden apple confirmed; outer slots inherited source layout'))
put('blank',' ',' ');put('menu.cost','&7Cost: &6%goldValue% Gold','&7价格：&6%goldValue% 金币');put('menu.purchase','&eClick to purchase!','&e点击购买！')
menus=dict(team=dict(size=27,title_key='TeamMachine/InventoryName',items=team+[dict(slot=22,material='BARRIER',name_key='TeamMachine/CloseItem/DisplayName',action='close')]),difficulty=dict(size=36,title_key='menu.difficulty',items=[dict(slot=s,material='SKULL_ITEM',data=2,name_key='Difficulty/'+id,action='select_'+id.lower(),lore=['menu.select']) for s,id in [(11,'Normal'),(13,'Hard'),(15,'RIP')]]+[dict(slot=31,material='BARRIER',name_key='TeamMachine/CloseItem/DisplayName',action='close')],slot_origin='observed11/13/31 candidates;RIP15 chosen symmetry'),teleport=dict(size=27,title_key='Spectator/Teleporter/InventoryName',dynamic_player_slots=[10,12,14,16],material='SKULL_ITEM',data=3,skin='target GameProfile',name_template='score.player',action='teleport to selected connected ALIVE teammate safe stand; remain spectator',close_slot=22),spectator_settings=dict(size=9,title_key='spectator.settings',items=[dict(slot=i*2+1,material='FEATHER',name_key='spectator.speed',speed=i+1,fly_speed=[.1,.2,.3,.4][i],action='set_fly_speed') for i in range(4)]))
# Holograms have concrete world anchors with relative line placement.
holos=[]
for x in sp['interactions']:
 kind=x['kind'];src=x.get('source',{});params={};icon=None
 if kind=='weapon':keys=['Shop/Weapon/Name','Shop/Weapon/NotUnlocked'];params=dict(weaponName=src['weaponType'].lower(),goldValue=src['purchasePrice']);icon=mat[re.sub('[^a-z]','',src['weaponType'].lower())]
 elif kind=='armor':
  keys=['armor.'+src['quality']+'.'+src['part'],'Shop/Armor/NotUnlocked'];params=dict(goldValue=src['price']);icon=src['quality']+'_CHESTPLATE' if src['part']=='UPPER_BODY' else src['quality']+'_LEGGINGS'
  qualities={'LEATHER':('Leather','皮革'),'GOLD':('Gold','金'),'IRON':('Iron','铁'),'DIAMOND':('Diamond','钻石')};e,z=qualities[src['quality']];e+=' Helmet & Chestplate' if src['part']=='UPPER_BODY' else ' Leggings & Boots';z+='头盔与胸甲' if src['part']=='UPPER_BODY' else '护腿与靴子';put(keys[0],'&a'+e,'&a'+z)
 elif kind=='perk':keys=['Shop/Perks/HologramHeader','Shop/Perks/ActiveHologramFooter'];params=dict(perkName=src['perk'].lower(),goldValue=src['gold']);icon=next(p['material'] for p in rd(D/'perks-player-adopted.json')['perks'] if p['id']==src['perk'].lower())
 else:
  prefix={'power_switch':'PowerSwitch','team_machine':'TeamMachine','ultimate_machine':'UltimateMachine'}[x['id']];keys=[prefix+'/HologramHeader',prefix+'/ActiveHologramFooter'];params={'goldValue':1000 if prefix=='PowerSwitch' else 1500} if prefix!='TeamMachine' else {}
 holos.append(dict(id=x['id'],region_id=x['region_id'],anchor=[x['position'][0]+.5,x['position'][1]+1.6,x['position'][2]+.5],line_keys=keys,params=params,icon=icon,icon_anchor=[x['position'][0]+.5,x['position'][1]+.6,x['position'][2]+.5],requires_power=kind=='perk' or x['id'] in ['team_machine','ultimate_machine'],unpowered_footer='Shop/Perks/InactiveHologramFooter',anchor_origin='map template binding + authored display offset; visual verification pending'))
# Wall alcoves have solid blocks above their purchase anchor. Display in the adjacent room air.
wall_display_offsets={'weapon_1': (0, -1), 'weapon_2': (1, 0), 'weapon_3': (1, 0), 'armor_1': (1, 0), 'armor_2': (0, -1), 'armor_3': (1, 0), 'armor_4': (0, -1), 'armor_5': (-1, 0), 'perk_5': (-1, 0)}
for h in holos:
 if h["id"] in wall_display_offsets:
  dx,dz=wall_display_offsets[h["id"]]
  for key in ["anchor","icon_anchor"]:h[key][0]+=dx;h[key][2]+=dz
  h["anchor_origin"]="Authored front-face offset from bundled map: wall/ceiling block clearance checked offline; native Rifle render checked separately."
for h in holos:
 x=next(q for q in sp['interactions'] if q['id']==h['id'])
 if x['kind']=='power_switch':h['state_sets']={'off':['PowerSwitch/HologramHeader','PowerSwitch/InactiveHologramFooter'],'on':['PowerSwitch/HologramHeader','PowerSwitch/ActiveHologramFooter']}
 elif x['kind']=='perk':h['state_sets']={'off':['Shop/Perks/HologramHeader','Shop/Perks/InactiveHologramFooter'],'on':h['line_keys'],'owned':['Shop/Perks/HologramHeader','Shop/Perks/Unlocked']}
 elif x['kind'] in ['team_machine','ultimate_machine']:
  prefix='TeamMachine' if x['kind']=='team_machine' else 'UltimateMachine';h['state_sets']={'off':[prefix+'/HologramHeader',prefix+'/InactiveHologramFooter'],'on':h['line_keys']}
 elif x['kind']=='weapon':h['state_sets']={'unowned':h['line_keys'],'owned':['Shop/Weapon/AmmoName','Shop/Weapon/NotUnlocked']};h['owned_price']=x['source']['refillPrice']
 elif x['kind']=='armor':h['state_sets']={'unowned':h['line_keys'],'owned':[h['line_keys'][0],'Shop/Armor/Unlocked']}
for x in sp['chest_sites']:
 pos=x.get('position') or x.get('blocks',[None])[0]
 # Spatial chest sites explicitly provide pair block coordinates.
 if isinstance(pos,dict):pos=[pos[k] for k in ['x','y','z']]
 if pos is None:pos=x['pair_blocks'][0]['position']
 holos.append(dict(id=x['site_id'],anchor=[pos[0]+.5,pos[1]+2.1,pos[2]+.5],region_id=x['region_id'],line_keys=['WeaponsChest/Inactive/Hologram/0','WeaponsChest/Inactive/Hologram/1'],params={'goldValue':1000},state_sets={s:['WeaponsChest/'+s+'/Hologram/'+str(i) for i in range(n)] for s,n in [('Inactive',2),('Active',3),('ActiveFinished',5)]},visibility='active chest only'))
for door in sp['doors']:
 ps=[b['position'] for b in door['closed_blocks']];a=[sum(p[i] for p in ps)/len(ps)+.5 for i in range(3)];a[1]+=1.0
 holos.append(dict(id=door['id'],anchor=a,line_keys=['door.name','door.cost'],params={'doorName':door['regions'][1],'goldValue':door['price']},visibility='closed door only; localized target region from querying side'))
put('door.name','&a&l%doorName%','&a&l%doorName%')
put('door.cost','&6%goldValue% Gold','&6%goldValue% 金币','door image corroboration + user correction; Chinese project translation')
# Complete slot maps make empty slots explicit.
def inv(bind):return [dict(slot=i,content=bind.get(i,'EMPTY')) for i in range(36)]
inventory=dict(alive=inv({0:'owned_melee',1:'primary_gun',2:'secondary_gun_or_placeholder',3:'extra_weapon_or_locked_placeholder',6:'perk0_or_placeholder',7:'perk1_or_placeholder',8:'perk2_or_placeholder'}),downed=inv({}),dead_spectator=inv({0:'COMPASS:teleporter',4:'REDSTONE:spectator_settings',7:'PAPER:play_again',8:'BED:return_lobby'}),waiting=inv({0:'WRITTEN_BOOK:how_to_play',1:'WOOD_HOE:practice_gun',8:'BED:return_lobby'}),placeholder=dict(material='STAINED_GLASS_PANE',data=7,name_keys=['inventory.empty_gun','inventory.locked_gun','inventory.empty_perk']),inventory_click='cancel all vanilla move/drop/drag/number-key/double-click actions; route only declared menu actions',armor='live purchased armor slots maintained outside hotbar; spectator equipment invisible but corpse snapshot retains it',slot_origin='source layout candidates + explicit project filler/actions; practice and spectator options partly authored')
books=[]
for i,(en,zh) in enumerate([('Work together to survive 30 rounds.','合作抵御30回合的怪物。'),('Right-click to shoot. Left-click to reload.','右键射击，左键装填。'),('Sneak near windows to repair them.','靠近窗口并潜行修复。'),('Sneak within 2 blocks of a downed teammate to revive them.','在倒地队友2格范围内潜行救援。'),('Open rooms, buy equipment, and activate the power.','开启区域、购买装备并接通电力。')]):put('book.'+str(i),'&0'+en,'&0'+zh);books.append('book.'+str(i))
for i,en in enumerate(rd(D/'match-flow-adopted.json')['results']['seven_statistics']):put('result.'+str(i),'&7'+en+': &e%value%','&7'+['击杀怪物','存活回合','开启门数','修复窗口','救援队友','死亡次数','存活时间'][i]+'：&e%value%')
# Deduplicate identical armor names while forbidding conflicting duplicate keys.
unique={}
for r in rows:
 if r['key'] in unique:assert unique[r['key']]==r,r['key']
 if 'Weapons Chest' in r['en_us']:
  r['en_us']=r['en_us'].replace('Weapons Chest','Lucky Chest');r['origin']+='; Sep2018 official Lucky Chest rename applied without changing color codes'
 unique[r['key']]=r
save('ui-catalog.json',dict(status='active_project_catalog_not_official_translation',entries=list(unique.values()),fallback='en_US then visible key logged once; missing keys must fail build',locale='per player, update open menus/scoreboard/holograms next tick on locale change; names from fixed IDs',formatting='translate whole styled fragments; preserve color/format token order and placeholders',number_format=dict(gold='integer no grouping',countdown='ceil(ticks/2)/10; one decimal while down/claim',round='integer',time='mm:ss'),source_boundary='Replica strings retain adopted colors exactly. Authored new strings borrow palette. This is not proof of original color for every screen.'))
save('ui-layouts.json',dict(menus=menus,inventory=inventory,weapon_item_fixtures=weapons,active_weapon_items=active_items,weapon_default_selection='weapon-runtime-adopted.json is authoritative for active items; these52 historical fixtures are research/render references only',perk_lore=pl,book=dict(title_key='lobby.book',author='Zombies',page_keys=[books[:3],books[3:]],pagination='vanilla written book2pages',hide_controls='project fallback: HIDE toggles waiting instructional holograms for viewer until match starts; CONTROLS opens page2; GO BACK returns page1; Done closes vanilla book; exact original component style unverified'),scoreboard=dict(title='score.title',waiting_lines=['score.date','blank','score.map','score.players','blank','score.waiting_state','blank','score.footer'],waiting_evidence='https://www.youtube.com/watch?v=46p5Cv_nwhA&t=5s',waiting_date='MM/dd/yy server local date captured once per match HUD',lines=['Round','score.zombies','blank','score.gold','blank','score.player:0','score.player:1','score.player:2','score.player:3','blank','score.map','score.mode','blank','score.footer'],refresh_ticks=10,legacy_protocol='15 entries max; split team prefix/suffix each<=16chars without splitting color tokens or surrogate pairs; unique invisible score entries; shorten long player labels only'),title_timing=dict(fade_in=5,stay=40,fade_out=10,round_stay=40,win_lose_stay=100),actionbar_priority=['downed countdown','rescue progress','reload/cooldown','ammo'],results=dict(title_keys=['TitleWin','TitleLoose'],subtitle_keys=['SubTitleWin','SubTitleLoose'],chat_keys=['result.'+str(i) for i in range(7)]),practice={'weapon': 'PracticeGun legacy config', 'damage_to_living_players': False, 'positions': 'single stationary adult zombie on Alley road beside the front of the white vehicle; not a window landing', 'count': 1, 'entity_type': 'ZOMBIE', 'position': [18.5, 67.0, 26.5], 'yaw': 90.0, 'equipment': ['AIR', 'AIR', 'AIR', 'AIR', 'AIR'], 'no_ai': True, 'source_url': 'https://www.youtube.com/watch?v=46p5Cv_nwhA&t=5s', 'source_time_seconds': 5, 'source_game_date': '02/03/24', 'position_origin': 'mapped from vehicle front at(20,67,26), west window and white road mark at(17,66,26); block-center working binding, exact source F3 coordinates not shown', 'entity_origin': 'user correction and original-server video: one bare adult zombie, no armor/hand item', 'position_exact_original_proven': False},menu_state_logic='ALIVE required for purchases; team menu stays open and refreshes on success; close if player downs/moves>3blocks/power unavailable; cancel all unauthorized moves; no implicit vanilla chest inventory'))
save('holograms-adopted.json',dict(entries=holos,line_spacing=.25,render='per-viewer packet armor stands; NoGravity,Invisible,Marker,CustomNameVisible; icons are packet item/stand models, no pickup',icon_rotation_degrees_per_tick=3,icon_bob_amplitude=.08,icon_bob_period_ticks=60,view_distance=32,update_ticks=5,static_display_refresh='only on purchase/power/locale/region/box state change',name_substitutions='resolve region/weapon/perk IDs to current locale before formatting',model_dedup='disable/remove source template label entities within adopted interactive spots before spawning dynamic labels; retain unrelated decoration; model catalog IDs used for restoration',remaining='vanilla1.8.9 image comparison for offsets, icon orientation and glyph wrapping'))
print(json.dumps(dict(ui_strings=len(unique),weapon_fixtures=len(weapons),holograms=len(holos))))

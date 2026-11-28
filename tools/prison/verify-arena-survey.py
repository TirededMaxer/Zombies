"""Verify stopped production-graph probe artifacts, recording their exact source snapshot."""
from pathlib import Path
import argparse,ast,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--probe',default='native-complete-profile-arena-v3');p.add_argument('--report',default='native-managed-arena-result');p.add_argument('--completed-secret-only',action='store_true');a=p.parse_args()
assert a.probe.replace('-','').isalnum();probe=ROOT/'build/prison'/a.probe
assert a.report.replace('-','').isalnum()
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
r=json.loads((probe/'native-arena-result.json').read_text())
if a.completed_secret_only:
    assert r['status']=='failed' and r['phase']==41 and r['native_acquired_secret_progression_validated']
    assert r['error']=='java.lang.IllegalStateException: Native gun prize not installed at base level'
else:assert r['status']=='passed' and r['graph_retired']
assert r['graph_ready'] and r['native_encounter_cleanup']
assert r['source_model_uuids_retained']==96 and r['actual_graph_chest_blocks']==12 and r['native_family_bodies']==35 and r['native_body_stable_ticks']>=20
assert not r.get('native_player_game_validated',False) and not r.get('client_render_validated',False)
clients=[]
if r.get('native_player_transport_validated'):
    assert r['native_player_admission_count']==r['native_group_transported']==2 and r['native_use_entity_input']
    assert r['teleporter_total_debit']==250 and r['adopted_charge_ticks_observed']==60 and r['native_second_passenger_rejection_rollback']
    assert r['native_teleporter_centers']==6 and r['native_teleporter_input_models']==72 and r['native_teleporter_input_blocks']==54
    for name,interactions in [('PrisonProbeA',2),('PrisonProbeB',0)]:
        path=probe/(name+'-client.json');client=json.loads(path.read_text())
        assert client['login'] and client['interactions']==interactions and len(client['pose_receipts'])>=4,client
        clients.append(dict(path=str(path.relative_to(ROOT)),sha256=sha(path),result=client))
if r.get('native_electrocution_stopped_after_drain'):
    assert r['native_owned_flood_body_contact']==2 and r['native_electrical_damage_per_player']==4 and r['native_continuous_electrocution_down']
    assert len(clients)==2
    for client in clients:
        chat='\n'.join(client['result']['chat'])
        assert 'You are being electrocuted! Get out of the water!' in chat and 'Electrocution' in chat,client
if r.get('native_three_skill_inputs_validated'):
    assert r['native_heal_self_skill_amount']==16 and r['native_heal_teammate_skill_amount']==8
    assert r['native_lightning_flat_gold']==50 and r['native_lightning_damage']>0
    assert r['native_turret_killed_armored_target'] and r['native_turret_lifetime_ticks']==400
    assert r['native_six_pad_turret_progress']==6 and r['native_quest_teleport_debit']==1500
    assert r['native_secret_wall_blocks_opened']==12 and r['native_quantum_owner_tier']
    client_a=next(c['result']for c in clients if c['result']['name']=='PrisonProbeA')
    client_b=next(c['result']for c in clients if c['result']['name']=='PrisonProbeB')
    assert [i['step']for i in client_a['skill_inputs']]==[1,2,3,10,11,12,13,14,15,99],client_a['skill_inputs']
    assert [i['step']for i in client_a['teleporter_inputs']]==list(range(100,106)),client_a['teleporter_inputs']
    assert not client_b['skill_inputs'] and not client_b['teleporter_inputs']
    assert all(i['packets']==2 for i in client_a['skill_inputs']+client_a['teleporter_inputs'])
if r.get('native_acquisition_progression_validated'):
    assert r['native_parts_collected']==19 and r['native_part_team_gold_per_player']==1900
    assert r['native_manual_recipes_crafted']==4 and r['native_keyed_and_paid_doors']==24
    assert r['native_boiler_drain_ticks']==300 and r['native_boiler_blazes']==9
    assert r['native_progression_shop_count']==30
    steps=r['native_progression_steps'];assert len(steps)==r['native_progression_completed']==79
    assert sum(s['kind']=='part'for s in steps)==19 and sum(s['kind']=='craft'for s in steps)==4
    assert sum(s['kind']=='door'for s in steps)==24
    for name in ['PrisonProbeA','PrisonProbeB']:
        path=probe/(name+'-client.json');client=json.loads(path.read_text())
        assert client['login'] and client['pose_receipts'],name
        inputs=client['progression_inputs']
        if name=='PrisonProbeA':
            acquisition_inputs=[i for i in inputs if i['step']<1000]
            assert len(acquisition_inputs)==87 and [i['step']for i in acquisition_inputs]==list(range(1,88))
            assert sum(i['kind']=='entity'and i['packets']==2 for i in acquisition_inputs)==19
            assert sum(i['kind']=='menu'for i in acquisition_inputs)==sum(i['kind']=='close'for i in acquisition_inputs)==4
            assert sum(i['kind']=='block'and i['packets']==1 for i in acquisition_inputs)==60
        elif r.get('native_survival_game_validated'):
            assert all(i['step']>5000 and i['tag']=='survival/ammo'and i['kind']=='block'and i['packets']==1 for i in inputs)
        else:assert not inputs
        clients.append(dict(path=str(path.relative_to(ROOT)),sha256=sha(path),result=client))
if r.get('native_team_menu_commerce_validated'):
    assert r['native_chest_weapon_and_two_skills_claimed']
    rolls=r['native_chest_rolls'];assert 3<=len(rolls)<=36
    claimed={e['prize']for e in rolls if e['claimed']}
    assert {'heal','lightning_rod'}<=claimed and claimed-{'heal','lightning_rod','the_puncher'}
    assert all(e['price']==1000 and e['award_ticks']==80 and e['claim_ticks']==200 for e in rolls)
    assert r['native_team_ammo_players']==2 and r['native_team_revived_players']==1
    assert r['native_team_wrath_casts']==2 and r['native_team_wrath_delay_ticks']==40
    client_a=next(c['result']for c in clients if c['result']['name']=='PrisonProbeA')
    inputs=[i for i in client_a['progression_inputs']if 1000<=i['step']<2000]
    assert len(inputs)==2*len(rolls)+12
    assert sum(i['tag']=='chest/open'and i['kind']=='block' for i in inputs)==len(rolls)
    assert sum(i['tag']=='chest/claim'and i['kind']=='entity'and i['packets']==2 for i in inputs)==len(rolls)
    assert [i['tag']for i in inputs if i['kind']=='menu']==['team/ammo_supply','team/full_revive','team/dragons_wrath','team/dragons_wrath']
    assert 40<=r['native_team_wrath_observed_delay_ticks']<1400
if r.get('native_acquired_secret_progression_validated'):
    assert r['native_acquisition_progression_validated']
    deployments=r['native_acquired_turret_deployments'];assert len(deployments)==7
    assert len({d['pad']for d in deployments[:6]})==6 and deployments[-1]['pad']=='secret_wall'
    assert all(not d['quantum']for d in deployments[:6])and deployments[-1]['quantum']
    assert all(b['tick']-a['tick']>=1200 for a,b in zip(deployments,deployments[1:]))
    assert r['native_acquired_secret_wall_blocks']==12 and r['native_acquired_turret_owner_cooldown_ticks']==1200
    assert r['native_acquired_six_pad_debit']==1500 and r['native_acquired_bhg_price']==2150
    assert r['native_acquired_bhg_shot_and_wall_refill_rejection']and 139<=r['native_acquired_bhg_lifetime_ticks']<=141
    client_a=next(c['result']for c in clients if c['result']['name']=='PrisonProbeA')
    assert [i['step']for i in client_a['skill_inputs']]==list(range(2000,2007))
    assert all(i['packets']==2 for i in client_a['skill_inputs'])
    inputs=[i for i in client_a['progression_inputs']if i['step']>=2000]
    assert len(inputs)==9 and sum(i['tag'].startswith('secret/charge/')and i['packets']==2 for i in inputs)==6
    assert [i['tag']for i in inputs[-3:]]==['secret/bhg_purchase','secret/bhg_fire','secret/bhg_refill_denied']
if r.get('native_skill_lifecycle_validated'):
    assert r['native_replacement_turret_cooldown_retained']and r['native_disconnected_owner_turret_continues']
    assert r['native_reconnect_cleared_skill_stayed_dead']and r['native_disconnected_turret_lifetime_ticks']==400
    assert r['native_reconnect_new_generation']>r['native_reconnect_old_generation']>0
    for name,attempt in [('PrisonProbeA',1),('PrisonProbeB',0)]:
        path=probe/(name+'-client.json');client=json.loads(path.read_text())
        assert client['login']and client['connection_attempt']==attempt and client['pose_receipts']
        assert not client['skill_inputs']and not client['progression_inputs']
        clients.append(dict(path=str(path.relative_to(ROOT)),sha256=sha(path),result=client))
    path=probe/'PrisonProbeA-first-client.json';first=json.loads(path.read_text())
    assert first['login']and first['requested_disconnect']and first['connection_attempt']==0
    assert [i['step']for i in first['skill_inputs']]==[3000,3001]and all(i['packets']==2 for i in first['skill_inputs'])
    clients.append(dict(path=str(path.relative_to(ROOT)),sha256=sha(path),result=first))
if r.get('native_escape_game_validated'):
    assert not any(' ERROR' in line and '[Zombies]'in line for line in (probe/'probe-console.log').read_text().splitlines()),'Native Zombies error remains in escape log'
    assert r['native_acquisition_progression_validated'] and r['native_escape_seal_blocks']==12
    assert 2400<=r['native_escape_game_observed_ticks']<=2402
    assert r['native_escape_game_encounters']==161 and r['native_escape_game_waves']==8 and r['native_escape_game_wardens']==1
    assert r['native_escape_downed_teammate_won']
    assert r['native_escape_game_locales']['PrisonProbeA']=='en_us'
    assert r['native_escape_game_locales']['PrisonProbeB']in ['en_us','zh_cn']
    keys=r['native_escape_encounter_keys'];assert len(keys)==len(set(keys))==161
    rows=[k.split('/')for k in keys];assert all(row[:2]==['prison','escape']for row in rows)
    assert len({row[2]for row in rows})==1
    assert sum(len(row)==4 and row[-1]=='warden'for row in rows)==1
    for wave in range(8):
        for window in ['window_11','window_12','window_28','window_29']:
            group=[row for row in rows if len(row)==6 and row[3:5]==[str(wave),window]]
            assert {row[5]for row in group}==set(map(str,range(5)))and len(group)==5
    record=r['native_escape_match_record']
    assert record['profileId']=='prison_v1'and record['outcome']=='WON'and record['terminalReason']=='PRISON_ESCAPE'and not record['ranked']
    assert r['native_escape_purchase_price']=={'normal':3250,'hard':5000,'rip':7500}[record['difficulty']]
    assert len(record['roster'])==2 and sum(member['zombiesKilled']for member in record['roster'])>0
    for client in clients:
        assert client['result']['combat_inputs']>0 and client['result']['combat_target_samples']
    client_a=next(c['result']for c in clients if c['result']['name']=='PrisonProbeA')
    assert [i['tag']for i in client_a['progression_inputs']if i['step']>=4000]==['escape/terminal']
if r.get('native_survival_game_validated'):
    assert not any(' ERROR'in line and '[Zombies]'in line for line in (probe/'probe-console.log').read_text().splitlines()),'Native Zombies error remains in survival log'
    assert r['native_acquisition_progression_validated']and r['native_round_skill_cleanup_validated']
    assert 500<=r['native_survival_bleedout_ticks']<=502
    record=r['native_survival_match_record'];difficulty=record['difficulty']
    assert record['profileId']=='prison_v1'and record['outcome']=='WON'and record['terminalReason']=='ROUND30_CLEAR'and not record['ranked']
    assert len(record['roster'])==2
    source=json.loads((ROOT/'src/main/resources/profiles/prison_v1/data'/('rounds-designed-'+difficulty+'.json')).read_text())
    expected=[dict(round=row['round'],wave=wave['wave'],actual=wave['scheduled_count'])for row in source['rounds']for wave in row['waves']]
    assert len(expected)==91 and r['native_survival_wave_counts']==expected
    quota=sum(row['actual']for row in expected)
    assert quota=={'normal':1220,'hard':1343,'rip':1583}[difficulty]
    assert r['native_survival_primaries']==r['native_survival_primary_kills']==quota
    assert sum(member['zombiesKilled']for member in record['roster'])>=quota
    samples=r['native_survival_samples'];assert {s['round']for s in samples}==set(range(1,31))
    assert all(s['state']in ['ROUND_ACTIVE','INTERMISSION','TECHNICAL_PAUSE']for s in samples)
    purchases=r['native_survival_paid_ammo'];assert purchases and all(row['price']==400 and row['level']==3 and row.get('item','rail_gun')=='rail_gun'and row['player']in ['PrisonProbeA','PrisonProbeB']for row in purchases)
    assert len({row['receipt']for row in purchases})==len(purchases)
    receipts=[]
    for client in clients:
        c=client['result'];assert c['combat_inputs']>0 and c['combat_target_samples']
        ammo=[i for i in c['progression_inputs']if i['step']>5000]
        assert all(i['tag']=='survival/ammo'and i['kind']=='block'and i['packets']==1 for i in ammo)
        receipts.extend((c['name'],i['step'])for i in ammo)
    assert len(receipts)==len(set(receipts))
    paid_steps={(row['player'],row['step'])for row in purchases if row['step']>5000}
    assert paid_steps<=set(receipts)
    for row in r.get('native_survival_cancelled_restock',[]):
        assert row['max_ammo_tick']<=row['tick'] and any(e['tick']==row['max_ammo_tick']and e['kind']=='MAX_AMMO'for e in r['native_survival_powerup_pickups'])
sources=json.loads((probe/'arena-source-hashes.json').read_text());artifacts=json.loads((probe/'arena-artifact-hashes.json').read_text())
runtime_properties=[]
for e in artifacts:
    if e['path']!='server.properties':assert sha(probe/e['path'])==e['sha256'],e;continue
    # Spigot rewrites this mutable file with defaults, ordering and a startup timestamp.
    # Recover the exact prepared bytes from the unchanged template, prove their recorded SHA,
    # and then check that every prepared property kept its effective value.
    tree=ast.parse((ROOT/'tools/prison/native-survey/prepare.py').read_text())
    templates=[n.value for n in ast.walk(tree)if isinstance(n,ast.Constant)and isinstance(n.value,str)and n.value.startswith('server-ip=127.0.0.1\n')]
    assert len(templates)==1
    selected_host=json.loads((probe/'arena-host.json').read_text())
    prepared=templates[0].replace('server-port=59668','server-port='+str(selected_host['port']))
    if(probe/'player-transport.flag').exists():prepared=prepared.replace('max-players=1','max-players=4')
    assert hashlib.sha256(prepared.encode()).hexdigest()==e['sha256'],'Cannot reconstruct prepared properties'
    def properties(raw):return dict(line.split('=',1)for line in raw.splitlines()if line and not line.startswith(('#','!'))and'='in line)
    before=properties(prepared);after=properties((probe/e['path']).read_text())
    assert all(after.get(k)==v for k,v in before.items()),'Effective server properties changed'
    runtime_properties.append(dict(path=e['path'],prepared_sha256=e['sha256'],runtime_sha256=sha(probe/e['path']),all_prepared_values_retained=True,normalization='Spigot startup defaults/order/timestamp; exact original bytes reconstructed and SHA checked'))
host=json.loads((probe/'arena-host.json').read_text())if(probe/'arena-host.json').exists()else dict(host='127.0.0.1',port=59668)
assert host['host']=='127.0.0.1'and 1024<=host['port']<=65535
port=subprocess.run(['lsof','-nP','-iTCP:'+str(host['port']),'-sTCP:LISTEN'],capture_output=True,text=True)
assert port.returncode==1 and not port.stdout
assert not list(probe.glob('zombies_*')),'Owned world remains'
out=dict(status='completed_acquisition_and_secret_milestone_only_later_commerce_suite_failed'if a.completed_secret_only else 'production_managed_graph_and35_native_candidate_bodies_passed',probe=str(probe.relative_to(ROOT)),result=r,
    source_snapshot=sources,current_sources_match=all(sha(ROOT/e['path'])==e['sha256']for e in sources),artifacts=artifacts,
    current_production_sources_match=all(sha(ROOT/e['path'])==e['sha256']for e in sources if e['path'].startswith('src/')),
    completed_secret_milestone_only=a.completed_secret_only,whole_probe_passed=r['status']=='passed',graph_retirement_flag_recorded=r.get('graph_retired',False),
    result_sha256=sha(probe/'native-arena-result.json'),closed=True,owned_world_removed=True,clients=clients,
    scope='Actual ZombiesPlugin+ProtocolLib, production factory and managed-world ownership;96 original model UUIDs,12 chest scene blocks,35 native ENCOUNTER bodies/equipment/armor/movement/custom HP/disabled native attack stable20ticks, encounter cleanup and graph retirement. If native_player_transport_validated=true, two real headless47connections joined through the admin room entrance and started round1; source wire right-click,250debit/duplicate-gesture defense,60tick same-destination group movement and second-passenger cancellation rollback passed. Region unlock/power/wallet/source-pose are explicit test setup. Nonterminal probes intentionally stopRoom and record TECHNICAL_ERROR/ABORTED; a native_escape_game_validated run instead commits its recordedWON/PRISON_ESCAPE outcome before retirement. No renderer or general full combat/route/wave/whole-game acceptance.',
    electrical_scope='If native_electrocution_stopped_after_drain=true: both admitted players remain inside declared native water and lose4HP after adopted entry grace; one remains immersed untilDOWNED, dry teammate staysALIVE, native chat receives source warning and localized environmental revive cause, direct native drain stops damage. Owned-water traversal and dry-safe destinations are separate. Original damage/cadence, exact flood geometry and actual boiler-button progression remain unverified.',
    skill_scope='If native_three_skill_inputs_validated=true: actual duplicate BLOCK_PLACE air-use packets with server-published skill NBT cast Heal16/8 with existing independent regeneration accounted for, Lightning ordinary-armor80base with50Gold once, and a native textured turret killing that armored foe and expiring at400ticks. Six additional duplicate USE_ENTITY charges with own active turrets debit1500, unlock per-owner Quantum and a final deployment opens12secret-wall blocks plus shared region/navigation. Skill grants, HP setup, frozen foe movement, owner cooldown resets between quest deployments and native source relocations are explicit fixtures. Original ranges/falloff/owner progression/Quantum model and full acquisition/gameplay/renderer remain unverified.',
    acquisition_scope='If native_acquisition_progression_validated=true: two real47clients start with only Cell Block open and no keys/parts/recipes/power/skills granted. Actual duplicate native-part clicks collect19types and credit1900Gold to each teammate; actual crafting-table GUI clicks craft4recipes, with Green Key and Baller unlocked automatically. Actual source gate clicks buy24regular doors; actual boiler button spawns9Blaze and drains176candidate flood cells after300ticks, then power is purchased. Thirty unique nonsecret products commit with exact prices, correct weapon/melee/skill slots, armor pairs, perk replacement and Ultimate level. Funds100000each, admin regeneration, frozen foes and native-safe owned relocations in already-open rooms are fixtures. Secret quest/BHG, chests, team machine, full combat/route/game and renderer are separate acceptance.',
    commerce_scope='If native_team_menu_commerce_validated=true: continues the actual acquisition run, paid random chest draws use80tick animation and200tick claim window; actual duplicate virtual-entity prize clicks equip at least one base-level gun and both Heal/Lightning in the proper slots. No result is forced. Actual team-menu clicks debit1000/2000/3000/4000 for two-player ammo refill, downed teammate revival at buyer and two40tick Wrath casts removing actual native Tanks. Ammo depletion, teammate injury and Tank target spawns are explicit fixtures, alongside safe source relocation/frozen foe movement/admin regeneration. No full combat/game/renderer claim.',
    acquired_secret_scope='If native_acquired_secret_progression_validated=true: the actually crafted/purchased turret completes six actual paid pad charges and a final Quantum deployment at the secret wall, preserving ordinary1200tick owner cooldowns between all seven deployments. No skill grants, cooldown resets or direct quest/door unlock. Twelve wall blocks and shared region open, then actual2150Gold BHG wall purchase equips1loaded/7reserve(total8), real air-use fires a native black hole configured140ticks, and wall refill rejects without debit or ammunition gain. The raw lifetime field is the Bukkit observer delay from authoritative bornTick;139..141is allowed for observer scheduling, not an altered production lifetime. Funding/regeneration/frozen foes and safe relocations within open regions remain fixtures. Chest/team commerce follows this run when enabled; full walking combat/game/renderer remain separate.',
    lifecycle_scope='If native_skill_lifecycle_validated=true: two real47clients start round1; actual duplicate air-use packets deploy an owned native turret, then a newly granted replacement instance cannot bypass its owner cooldown. The owner socket closes and makes a fresh offline login; actual production durable recovery rebinds a higher connection generation, clears the skill and keeps the player DEAD. The deployed native turret survives disconnect/rebind and expires at its original400tick deadline; owner cooldown remains. Skill grants/replacement, admin regeneration and frozen foes are explicit fixtures. Native next-round skill cleanup, admin-round boundaries, full games and renderer are not certified by this probe.',
    escape_game_scope='If native_escape_game_validated=true: continues real79step acquisition and actual boiler/power; two real47clients enter Head Manager Office and click the original candidate terminal. Exact difficulty price and12native iron-bar seal commit. Both clients use server-published gun NBT with actual look/air-use packets; native foe movement/combat runs without freeze or direct kills/ammo changes. Eight300tick waves register five foes at each of four windows plus one Warden(161distinct registered encounter keys), ordinary planned-wave dispatch stays unchanged, the unaccelerated2400tick timer commitsWON/PRISON_ESCAPE, and the durable unranked result includes both participants and actual kills. A last preterminalALIVE/DOWNED roster is observed; ordinary terminal cleanup then projects bothDEAD. Initial Ultimate Zombie Zapper/diamond armor/Extra Health7/Quick Fire/Fast Revive and admin regeneration are explicit loadout/health fixtures; the teammate is directly injured at2300ticks to exercise downed victory. No original-server balance,30round survival or renderer acceptance.',
    full_gameplay_validated=False,client_validated=False,released=False)
out['native_dual_language_escape_validated']=r.get('native_escape_game_validated',False)and r.get('native_escape_game_locales')=={'PrisonProbeA':'en_us','PrisonProbeB':'zh_cn'}
out['survival_game_scope']='If native_survival_game_validated=true: two real47clients continue actual79step closed-room acquisition, restore native foe movement, fire real published Rail GunIII NBT with look/air-use packets and buy actual400Gold wall ammunition without changing its tier. All30rounds and91waves dispatch without skips or clock acceleration; committed primary spawn/death events equal the recorded difficulty quota and durableWON/ROUND30_CLEAR result. Round2 teammate injury and suspended fire exercise ordinary500tick bleedout, same-round skill retention, automatic round3 revival and skill clearing. Diamond/EH7/Quick Fire/Mega Critical loadout, funding/admin regeneration and source-safe target-assisted player relocation are explicit fixtures. This controlled native combat/lifecycle validation does not certify original balance, walking routes or renderer.'
out['host']=host
out['runtime_properties_normalization']=runtime_properties
target=ROOT/'docs/research/prison/extracted'/(a.report+'.json');target.write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(status=out['status'],current_sources_match=out['current_sources_match'],closed=True)))

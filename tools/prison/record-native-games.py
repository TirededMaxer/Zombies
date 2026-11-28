"""Refresh current regression/profile evidence while preserving each native run's exact snapshot."""
from pathlib import Path
import hashlib,json,xml.etree.ElementTree as ET,zipfile
ROOT=Path(__file__).resolve().parents[2]
def read(path):return json.loads((ROOT/path).read_text())
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def save(path,value):(ROOT/path).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n')
tests={k:0 for k in ['tests','failures','errors','skipped']}
for file in(ROOT/'target/surefire-reports').glob('TEST-*.xml'):
    suite=ET.parse(file).getroot()
    for key in tests:tests[key]+=int(suite.get(key,'0'))
assert tests==dict(tests=919,failures=0,errors=0,skipped=0),tests
protected=[r for r in read('docs/development/prison/baseline.json')['files']if r['path']=='build/Zombies.jar'or r['path'].startswith(('docs/implementation-kit/','server/plugins/Zombies/','src/main/resources/'))]
assert len(protected)==84 and all(sha(ROOT/r['path'])==r['sha256']for r in protected)
manifest_path='src/main/resources/profiles/prison_v1/profile-manifest.json';manifest=read(manifest_path)
assert len(manifest['files'])==44
def resource(path):
    if path.startswith('profile/data/'):return ROOT/'docs/implementation-kit/working-profile/data'/path.rsplit('/',1)[1]
    if path.startswith('profile/contracts/'):return ROOT/'docs/development/contracts'/path.rsplit('/',1)[1]
    return ROOT/'src/main/resources'/path
for row in manifest['files']:
    assert sha(resource(row['path']))==sha(ROOT/'target/classes'/row['path'])==row['sha256'],row
java={str(p.relative_to(ROOT))for p in(ROOT/'src/main/java').rglob('*.java')}
ui_path='profiles/prison_v1/data/ui-catalog.json';current_ui=read('src/main/resources/'+ui_path)
skill_name_keys={'skill.heal.name','skill.lightning_rod.name','skill.deployable_turret.name'}
reference_path='docs/research/prison/extracted/native-escape-game-hard-result.json';reference=read(reference_path)
reference_sources={r['path']:r['sha256']for r in reference['source_snapshot']}
input_fix_path='build/prison/native-input-click-verification.json';input_fix=read(input_fix_path)
assert input_fix['status']=='passed'
locator_path='build/prison/native-chest-locator-verification.json';locator=read(locator_path)
assert locator['status']=='passed'
performance_path='build/performance/native-performance-verification.json'
performance=read(performance_path)
assert performance['status']=='passed'
performance_sources={row['path']:row for row in performance['changed_sources']}
input_sources={}
for evidence in [input_fix,locator,performance]:
    for row in evidence['changed_sources']:
        assert sha(ROOT/row['retained_before'])==row['before_sha256']
        previous=input_sources.get(row['path'])
        if previous:
            assert row['before_sha256']==previous['after_sha256']
            input_sources[row['path']]=dict(previous,after_sha256=row['after_sha256'])
        else:input_sources[row['path']]=row
assert set(input_sources)=={'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/'+name+'.java'for name in ['BukkitArenaInput','BukkitArenaViewers','BukkitArenaMessages','AcknowledgedPacketOutput']}
assert java<=reference_sources.keys()
for path in java:
    if path in input_sources:
        row=input_sources[path]
        assert sha(ROOT/path)==row['after_sha256']
        assert sha(ROOT/row['retained_before'])==row['before_sha256']==reference_sources[path]
    else:assert sha(ROOT/path)==reference_sources[path]
def classes(path):
    with zipfile.ZipFile(path)as jar:return {name:hashlib.sha256(jar.read(name)).hexdigest()for name in jar.namelist()if name.endswith('.class')}
reference_jar=ROOT/reference['probe']/'plugins/ZombiesCandidate.jar';reference_classes=classes(reference_jar)
current_jar=ROOT/locator['candidate_jar']['path'];assert sha(current_jar)==locator['candidate_jar']['sha256']
locator_classes=classes(current_jar)
current_jar=ROOT/performance['candidate_jar']['path']
assert sha(current_jar)==performance['candidate_jar']['sha256']
current_classes=classes(current_jar)
assert {name for name in current_classes.keys()|locator_classes.keys()if current_classes.get(name)!=locator_classes.get(name)}==set(performance['changed_class_names'])
part_display_path='build/prison/native-part-display-verification.json'
part_display=read(part_display_path)
assert part_display['status']=='passed'
part_path='profiles/prison_v1/data/prison-parts.json'
part_before=read(part_display['retained_before_parts']['path'])
part_after=json.loads(resource(part_path).read_text())
assert sha(ROOT/part_display['retained_before_parts']['path'])==part_display['retained_before_parts']['sha256']
assert sha(resource(part_path))==part_display['current_parts']['sha256']
expected_parts=json.loads(json.dumps(part_before))
changed_parts=set()
for model in expected_parts['parts']:
    if model['id']in {'turret_head','turret_muzzle'}:
        assert len(model['sites'])==1
        site=model['sites'][0]
        site['origin'][1]=round(site['origin'][1]-.5,2)
        site['selection_offset'][1]=round(site['selection_offset'][1]+.5,2)
        changed_parts.add(model['id'])
assert changed_parts=={'turret_head','turret_muzzle'}and expected_parts==part_after
assert part_display['native_client']['parts_collected']==19 and part_display['native_client']['gold']==1900
assert all(sha(ROOT/row['path'])==row['sha256']for row in part_display['inputs'])
assert all(sha(ROOT/row['screenshot']['path'])==row['screenshot']['sha256']for row in part_display['views'])
assert all(sha(ROOT/row['screenshot']['path'])==row['screenshot']['sha256']for row in part_display['diagnostic_views'])
assert sha(ROOT/part_display['candidate_jar']['path'])==part_display['candidate_jar']['sha256']
assert classes(ROOT/part_display['candidate_jar']['path'])==current_classes
chest_positions_path='build/prison/native-source-chest-positions-verification.json'
chest_positions=read(chest_positions_path)
assert chest_positions['status']=='passed'
position_jar=ROOT/chest_positions['candidate_jar']['path']
assert sha(position_jar)==chest_positions['candidate_jar']['sha256']
assert classes(position_jar)==locator_classes
with zipfile.ZipFile(position_jar)as jar:
    assert json.loads(jar.read(part_path))==part_before
    assert all(jar.read(row['path'])==resource(row['path']).read_bytes()for row in manifest['files']if row['path']!=part_path)
chest_references={row['site_id']:row for row in read('docs/research/prison/extracted/chest-reference-anchors.json')['sites']}
assert set(chest_references)=={'chest_cell_block','chest_stockage'}
input_classes=set(input_fix['changed_class_names'])|set(locator['changed_class_names'])|set(performance['changed_class_names'])
assert len(input_classes)==9
assert {name for name in current_classes.keys()|reference_classes.keys()if current_classes.get(name)!=reference_classes.get(name)}==input_classes
prepared_sources={row['path']:row['sha256']for row in read(locator['probe']+'/arena-source-hashes.json')}
assert java<=prepared_sources.keys()and all(sha(ROOT/path)==(performance_sources[path]['after_sha256']if path in performance_sources else prepared_sources[path])for path in java)
stockage_path='build/prison/native-stockage-active-chest-verification.json'
stockage=read(stockage_path)
assert stockage['status']=='passed'and len(stockage['views'])==8
stockage_jar=ROOT/stockage['candidate_jar']['path']
assert sha(stockage_jar)==stockage['candidate_jar']['sha256']and classes(stockage_jar)==current_classes
assert all(sha(ROOT/row['screenshot']['path'])==row['screenshot']['sha256']for row in stockage['views'])
assert all(sha(ROOT/row['path'])==row['sha256']for row in stockage['inputs'])
crafting_path='build/prison/native-crafting-menu-verification.json'
crafting=read(crafting_path)
assert crafting['status']=='passed'and crafting['parts_collected_by_actual_native_client']==19
assert len(crafting['manual_recipes'])==4 and len(crafting['automatic_unlocks'])==2
crafting_jar=ROOT/crafting['candidate_jar']['path']
assert sha(crafting_jar)==crafting['candidate_jar']['sha256']and classes(crafting_jar)==current_classes
assert all(sha(ROOT/row['screenshot']['path'])==row['screenshot']['sha256']for row in crafting['views'])
assert all(sha(ROOT/row['path'])==row['sha256']for row in crafting['inputs'])
snapshots=[]
names=['native-escape-game-'+mode+'-result'for mode in ['normal','hard','rip']]
names+=['native-survival-game-'+mode+'-result'for mode in ['normal','hard','rip']]
names+=['native-acquisition-commerce-result','native-skill-lifecycle-result','native-acquired-secret-milestone']
for name in names:
    path='docs/research/prison/extracted/'+name+'.json'
    if not(ROOT/path).exists():continue
    report=read(path);probe=ROOT/report['probe'];result=report['result']
    assert report['closed']and report['owned_world_removed']and sha(probe/'native-arena-result.json')==report['result_sha256']
    for artifact in report['artifacts']:
        if artifact['path']=='server.properties':
            normalization=next(r for r in report['runtime_properties_normalization']if r['path']==artifact['path'])
            assert sha(probe/artifact['path'])==normalization['runtime_sha256']and normalization['all_prepared_values_retained']
        else:assert sha(probe/artifact['path'])==artifact['sha256']
    sources={r['path']:r['sha256']for r in report['source_snapshot']}
    code_current=java<=sources.keys()and all(sha(ROOT/p)==sources[p]for p in java)
    core_code_current=java<=sources.keys()and all(sources[p]==(input_sources[p]['before_sha256']if p in input_sources else sha(ROOT/p))for p in java)
    recorded_classes=classes(probe/'plugins/ZombiesCandidate.jar')
    binary_equivalent=recorded_classes==current_classes
    core_binary_equivalent={k:v for k,v in recorded_classes.items()if k not in input_classes}=={k:v for k,v in current_classes.items()if k not in input_classes}
    manifest_current=sources.get(manifest_path)==sha(ROOT/manifest_path)
    ui_only_difference=False
    with zipfile.ZipFile(probe/'plugins/ZombiesCandidate.jar')as jar:
        old_ui=json.loads(jar.read(ui_path))
        corrected_keys={'score.map','Shop/Perks/RequiresPower','UltimateMachine/RequiresPower','TeamMachine/RequiresPower','perk.extra_health.lore','WeaponsChest/NotActive'}
        armor_keys=set(read('docs/research/prison/extracted/prison-armor-localization.json')['labels'])
        assert len(armor_keys)==10
        corrected_keys|=armor_keys
        corrected_keys|=skill_name_keys
        corrected={r['key']:r for r in current_ui['entries']if r['key']in corrected_keys};assert len(corrected)==len(corrected_keys)
        old_ui['entries']=[corrected.get(row['key'],row)for row in old_ui['entries']]
        layout_path='profiles/prison_v1/data/ui-layouts.json';old_layout=json.loads(jar.read(layout_path));new_layout=json.loads(resource(layout_path).read_text())
        for key in ['rounds_anchor','winspeed_anchor','placement']:old_layout['leaderboards'][key]=new_layout['leaderboards'][key]
        for key in ['position','yaw','positions','position_origin','entity_origin','source_url','source_time_seconds','source_game_date','shared_type_reference','position_exact_original_proven']:
            if key in new_layout['practice']:old_layout['practice'][key]=new_layout['practice'][key]
            else:old_layout['practice'].pop(key,None)
        old_layout['perk_lore']['extra_health']=new_layout['perk_lore']['extra_health']
        hologram_path='profiles/prison_v1/data/holograms-adopted.json'
        old_holograms=json.loads(jar.read(hologram_path));new_holograms=json.loads(resource(hologram_path).read_text())
        spatial=read('docs/implementation-kit/prison/data/spatial-adopted.json')
        shop_ids={row['id']for row in spatial['interactions']}
        shop_displays={row['id']:row for row in new_holograms['entries']if row['id']in shop_ids}
        assert len(shop_ids)==len(shop_displays)==32
        chest_ids={row['site_id']for row in spatial['chest_sites']}
        chest_displays={row['id']:row for row in new_holograms['entries']if row['id']in chest_ids}
        assert len(chest_ids)==len(chest_displays)==7
        for row in old_holograms['entries']:
            if row['id']in shop_displays:
                for key in ['anchor','icon_anchor','anchor_origin']:
                    row[key]=shop_displays[row['id']][key]
            elif row['id']in chest_displays:
                if row['id']=='chest_cell_block':row['anchor']=chest_displays[row['id']]['anchor']
                else:row['anchor'][1]=chest_displays[row['id']]['anchor'][1]
                row['anchor_origin']=chest_displays[row['id']]['anchor_origin']
        deep_index=next(i for i,row in enumerate(old_holograms['entries'])if row['id']=='chest_the_deep')
        old_holograms['entries'].insert(deep_index,chest_displays['chest_stockage'])
        skills_path='profiles/prison_v1/data/prison-skills.json'
        old_skills=json.loads(jar.read(skills_path));new_skills=json.loads(resource(skills_path).read_text())
        translated_skills={row['key']:row['zh_cn']for row in new_skills['texts']if row['key']in skill_name_keys}
        assert set(translated_skills)==skill_name_keys
        for row in old_skills['texts']:
            if row['key']in translated_skills:row['zh_cn']=translated_skills[row['key']]
        chest_path='profiles/prison_v1/data/chest-migration.json'
        old_chest=json.loads(jar.read(chest_path));new_chest=json.loads(resource(chest_path).read_text())
        initial_selection_unchanged=all(old_chest[key]==new_chest[key]for key in ['initial_site','initial_sites'])
        assert new_chest['initial_site']in new_chest['initial_sites']
        assert new_chest['initial_sites']==[row['site_id']for row in spatial['chest_sites']if row['region_id']!='cell_block']
        for key in ['initial_site','initial_sites']:old_chest[key]=new_chest[key]
        spatial_path='profiles/prison_v1/data/spatial-adopted.json'
        old_spatial=json.loads(jar.read(spatial_path))
        old_sites={row['site_id']:row for row in old_spatial['chest_sites']}
        assert len(old_sites)==6 and set(chest_ids)-set(old_sites)=={'chest_stockage'}
        positions_unchanged=old_spatial['chest_sites']==spatial['chest_sites']
        for site in spatial['chest_sites']:
            assert site==(chest_references[site['site_id']]if site['site_id']in chest_references else old_sites[site['site_id']])
        assert old_spatial['scene_blocks']==[block for site in old_spatial['chest_sites']for block in site['pair_blocks']]
        assert spatial['scene_blocks']==[block for site in spatial['chest_sites']for block in site['pair_blocks']]
        old_spatial['chest_sites']=spatial['chest_sites'];old_spatial['scene_blocks']=spatial['scene_blocks']
        assert old_chest['candidate_sites']==list(old_sites.values())
        assert new_chest['candidate_sites']==spatial['chest_sites']
        old_chest['candidate_sites']=new_chest['candidate_sites'];old_chest['status']=new_chest['status']
        conversion_path='profiles/prison_v1/data/map-conversion-report.json'
        old_conversion=json.loads(jar.read(conversion_path));new_conversion=json.loads(resource(conversion_path).read_text())
        assert new_conversion['note']=='Scene installs only14air-substrate chest blocks. Original chest locations/count remain unverified.'
        old_conversion['note']=new_conversion['note']
        event_path='profiles/prison_v1/data/event-bindings.json'
        old_events=json.loads(jar.read('profile/contracts/event-bindings.json'));new_events=json.loads(resource(event_path).read_text())
        for binding in old_events['bindings']:
            if binding['text_key']=='WeaponsChest/NotActive':binding['required_placeholders']=['prefix','area']
        assert json.loads(jar.read(part_path))==part_before
        bounded_resource_difference=old_ui==current_ui and old_layout==new_layout and old_holograms==new_holograms and old_skills==new_skills and old_chest==new_chest and old_events==new_events and old_spatial==spatial and old_conversion==new_conversion and all(jar.read(row['path'])==resource(row['path']).read_bytes()for row in manifest['files']if row['path']not in [ui_path,layout_path,hologram_path,skills_path,chest_path,event_path,spatial_path,conversion_path,part_path])
        ui_only_difference=bounded_resource_difference and initial_selection_unchanged and positions_unchanged and part_before==part_after
    snapshots.append(dict(path=path,sha256=sha(ROOT/path),probe=report['probe'],status=result['status'],whole_probe_passed=report['whole_probe_passed'],
        escape=result.get('native_escape_game_validated',False),survival=result.get('native_survival_game_validated',False),
        difficulty=result.get('native_test_difficulty',result.get('native_escape_match_record',result.get('native_survival_match_record',{})).get('difficulty')),all_current_main_java_covered_and_matching=code_current,
        production_class_bytes_equal_full_current_java_snapshot=binary_equivalent,
        core_source_matches_except_verified_input_fix=core_code_current,
        core_class_bytes_equal_except_verified_input_fix=core_binary_equivalent,
        native_input_fix_verification=dict(path=input_fix_path,sha256=sha(ROOT/input_fix_path)),
        native_chest_locator_verification=dict(path=locator_path,sha256=sha(ROOT/locator_path)),
        native_source_chest_positions_verification=dict(path=chest_positions_path,sha256=sha(ROOT/chest_positions_path)),
        native_part_display_verification=dict(path=part_display_path,sha256=sha(ROOT/part_display_path)),
        class_byte_reference=dict(path=reference_path,jar_sha256=sha(reference_jar)),
        exact_current_manifest=manifest_current,current_resources_equal_except_documented_ui_bindings_and_manifest=ui_only_difference,
        resources_match_except_documented_display_chest_initial_rule_and_source_positions=bounded_resource_difference,
        initial_chest_selection_matches_historical_run=initial_selection_unchanged,
        source_chest_positions_match_historical_run=positions_unchanged,
        part_display_positions_match_historical_run=part_before==part_after,
        gameplay_logic_snapshot_applicable=(code_current or binary_equivalent)and ui_only_difference,
        gameplay_core_snapshot_applicable=(core_code_current or core_binary_equivalent)and bounded_resource_difference,
        fixture=result.get('survival_fixture',result.get('escape_fixture',report.get('escape_game_scope','')))))
escapes=[r for r in snapshots if r['escape']and r['whole_probe_passed']]
survivals=[r for r in snapshots if r['survival']and r['whole_probe_passed']]
assert {r['difficulty']for r in escapes}=={'normal','hard','rip'}
assert all(r['gameplay_core_snapshot_applicable']for r in escapes+survivals)
inputs=sorted(java|{str(p.relative_to(ROOT))for p in(ROOT/'src/test/java').rglob('*.java')}|{str(resource(row['path']).relative_to(ROOT))for row in manifest['files']}|{str(p.relative_to(ROOT))for p in(ROOT/'src/main/resources/profiles/prison_v1').rglob('*')if p.is_file()}|{str(p.relative_to(ROOT))for folder in ['tools/prison/native-arena','tools/prison/mac-client']for p in(ROOT/folder).glob('*')if p.is_file()}|{'tools/prison/build-profile.py','tools/prison/record-native-games.py','tools/prison/verify-arena-survey.py','docs/research/prison/extracted/prison-waiting-scene-candidates.json','docs/research/prison/extracted/prison-armor-localization.json'})
inputs=sorted(set(inputs)|{input_fix_path,locator_path,performance_path}|{row['retained_before']for report in [input_fix,locator,performance]for row in report['changed_sources']})
inputs=sorted(set(inputs)|{'build/prison/native-three-map-input-verification.json'}|{str(p.relative_to(ROOT))for p in(ROOT/'tools/performance').glob('*')if p.is_file()})
inputs=sorted(set(inputs)|{stockage_path,crafting_path,part_display_path,'docs/research/prison/extracted/chest-source-followup.json','docs/research/prison/extracted/chest-source-review.json','docs/research/prison/extracted/part-visibility-review.json'})
inputs=sorted(set(inputs)|{'build/prison/native-wall-height-visual-result.json','build/prison/native-chest-visual-result.json','build/prison/native-shop-state-visual-result.json',chest_positions_path,'docs/research/prison/extracted/chest-reference-anchors.json'})
missing_survival=sorted({'normal','hard','rip'}-{r['difficulty']for r in survivals})
remaining=([f'Complete controlled native survival: {", ".join(missing_survival)}']if missing_survival else[])+[
    'Actual macOS client visual/input/source comparison for both languages, map models, products, skills and enemy states',
    'Shared Corridors/Cafeteria window routing source review and fire-kill split version scope; complete native map displays/player-input acceptance',
    'Private three-map coexistence and native old-map input regressions passed. Public selector/admission, current-core combined gameplay and final package/install documentation remain',
    'Source-uncertain positions/models/parameters remain explicit adopted approximations']
summary=dict(status='candidate44_three_native_escape_wins_survival_and_macos_visual_in_progress',tests=tests,
    new_tests=1,strengthened_tests=1,full_regression_log='build/performance/full-tests.log',manifest_sha256=sha(ROOT/manifest_path),full_profile_compiled=True,
    compile_scope='44 current SHA-checked classloader documents and919 passing offline tests. Historical simulation/combat Java/class bytes differ in three native-verified input/message sources plus the separately four-client performance-verified packet receipt poller, nine class files total. The performance candidate differs from the locator/position/three-map input build only in the three receipt-poller classes. Resource differences are bounded to documented UI/layout translations,32shop anchors, chest vertical labels, the source-aligned Cell Block relocation, Stockage site/label/initial eligibility addition,14chest scene blocks and conversion note, initial-site choices, the Prison-local inactive-chest area token and manifest. Five other chest sites remain byte-identical engineering candidates.',
    native_game_snapshots=snapshots,native_three_difficulty_escape_logic_validated=True,
    native_survival_difficulties_validated=sorted(r['difficulty']for r in survivals),
    native_round_skill_cleanup_validated=bool(survivals),native_macos_client_started=True,
    native_body_gate_verification='docs/research/prison/extracted/native-prison-body-gate-result.json',
    native_body_window_verification='docs/research/prison/extracted/native-prison-body-window-result.json',
    native_shared_window_cross_outlet_verification='docs/research/prison/extracted/native-shared-window-motion-result.json',
    native_window_repair_verification='docs/research/prison/extracted/native-prison-window-repair-result.json',
    native_shop_single_view_verification='build/prison/native-panel-visual-result.json',
    native_round_board_cycle_verification='build/prison/native-round-board-cycle-result.json',
    native_input_click_verification=input_fix_path,
    native_three_map_input_verification='build/prison/native-three-map-input-verification.json',
    native_four_player_performance_verification=performance_path,
    native_shop_state_verification='build/prison/native-shop-state-visual-result.json',
    native_wall_height_verification='build/prison/native-wall-height-visual-result.json',
    native_chest_state_verification='build/prison/native-chest-visual-result.json',
    native_chest_locator_verification=locator_path,
    native_source_chest_positions_verification=chest_positions_path,
    native_stockage_active_chest_verification=stockage_path,
    native_crafting_menu_verification=crafting_path,
    native_part_display_verification=part_display_path,
    native_current_chest_sites_all_states_validated=False,
    native_body_routes_scope='Seven source-profile entity/age forms pass336gate and434window routes using actual production native subclasses and collision. Window boards are removed before route tests and restored after each case; speed.25 is a fixture. Separate62window native block transactions pass248breaks/repairs and2480Gold with logical player/hostile fixtures. Player network input and combined live combat retain their separate evidence.',
    native_macos_visual_scope='ARM Java8/LWJGL2.9.4, vanilla official1.8.9/default resources, actual title and Prison waiting-world PNGs inspected; initial wrong map label discovered and corrected. Temporary screenshot/input helper was explicitly authorized in the original chat and remains outside delivery.',
    shared_projection_fix_scope='Full22region bilingualP10HUD captures pass; oversized area names ellipsize within protocol limits. Native HP uses exact float storage and logical damage remains double. Six historical games retain exact snapshots. Current simulation/combat comparison excludes three separately revalidated input/message sources and the packet receipt poller, nine class files total. Display bindings, chest initial-site choices and two source-landmark chest placements are bounded separately.',
    skill_lifecycle_scope='Actual socket disconnect/relogin snapshot validates cleared skill and DEAD rebind, persistent owner cooldown and original turret lifetime. Three complete survival games separately validate native500tick bleedout, same-round DEAD skill retention and automatic round3 revival/skill cleanup. Admin-round boundaries retain domain-test scope; the independent probes keep their own source/JAR snapshots.',
    secret_snapshot_note='The acquired-secret-v4 milestone completed before a later commerce harness assertion treated The Puncher as a ranged gun. Its raw whole-probe status remains failed. The separate acquisition-commerce-v4 subsequently passed in full; no combined-suite success is asserted.',
    protected_old_files_unchanged=84,production_jar_sha256=sha(ROOT/'build/Zombies.jar'),
    native_skill_lifecycle_current_build_validated=False,native_escape_game_current_build_validated=False,
    snapshot_note='Earlier commerce/secret/lifecycle proofs retain historical scope. Six clean games retain their original simulation/combat snapshots. Current input/message deltas have native click/locator and three-map regressions. The shared packet receipt polling change has independent four-client native normal/RIP and firing comparisons. Cell Block initial exclusion, source-landmark relocation and Stockage site addition change chest behavior/bindings. These have independent current-candidate native evidence, while whole-game exact-current-source/class and UI-only resource flags remain false. Two shelf-part origin/selection-offset changes have a separate native19pickup/22site-access proof. Original chest coordinates/count and five other engineering sites remain explicit gaps.',
    inputs=[dict(path=p,sha256=sha(ROOT/p))for p in inputs],remaining=remaining,
    full_gameplay_validated=False,native_complete_arena_validated=False,client_validated=False,released=False)
for path in ['build/prison/complete-profile-verification.json','build/prison/prison-profile-content-verification.json']:
    previous=read(path);previous.update(summary);previous.pop('native_escape_retest',None);save(path,previous)
save('build/prison/native-games-verification.json',summary)
print(json.dumps(dict(tests=tests,escaped=[r['difficulty']for r in escapes],survived=summary['native_survival_difficulties_validated'],protected=84)))

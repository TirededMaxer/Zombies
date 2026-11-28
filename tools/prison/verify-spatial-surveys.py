"""Retain native scene/motion evidence and bind it to measured template and probe inputs."""
import argparse
import hashlib
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'docs/research/prison/extracted'
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--scene',default='native-scene-power-switch')
parser.add_argument('--gates',default='native-gate-motion-drop')
parser.add_argument('--windows',default='native-window-motion-all-centered')
parser.add_argument('--workbenches',default='native-workbench-enclosure')
parser.add_argument('--parts',default='native-parts-regression-boiler-assembly')
args=parser.parse_args()
def read(p): return json.loads(p.read_text())
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def save(p,d): p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def hashes(rows): return {r['path']:r['sha256'] for r in rows}
prepared=read(E/'gameplay-map-preparation.json')
current=read(ROOT/'docs/implementation-kit/prison/data/spatial-survey.json')

def retain(folder,name):
    folder=ROOT/'build/prison'/folder
    assert not (folder/'native-survey-failed.txt').exists()
    log=(folder/'logs/latest.log').read_text()
    assert 'Stopping server' in log and 'Saving chunks' in log
    assert 'ERROR' not in log and 'Exception' not in log
    assert hashes(read(folder/'input-world-hashes.json'))==hashes(prepared['files'])
    candidate=read(folder/'spatial-candidate.json')
    # Older scene reports predate landing-navigation metadata, which they did not exercise.
    for key in (('regions',) if name=='native-gate-motion-result.json' else ('regions','windows')):
        assert candidate[key]==current[key],key
    for old,new in zip(candidate['doors'],current['doors']):
        for key in ('id','regions','closed_blocks','open_blocks'): assert old[key]==new[key],key
    evidence=read(folder/name)
    evidence['evidence_inputs']={
        'world_hashes':read(folder/'input-world-hashes.json'),
        'spatial_sha256':sha(folder/'spatial-candidate.json'),
        'probe_source_hashes':read(folder/'probe-source-hashes.json'),
        'probe_jar_sha256':sha(folder/'plugins/PrisonMapSurvey.jar'),
        'log_sha256':sha(folder/'logs/latest.log'),
        'folder':str(folder.relative_to(ROOT)),
    }
    save(E/name,evidence)
    return evidence

scene=retain(args.scene,'native-scene-result.json')
assert {r['id'] for r in scene['interactions']}=={r['id'] for r in current['interactions']}
assert len(scene['interactions'])==4
for row in scene['interactions']:
    assert row['stand_safe'] and row['expected_region']==row['actual_region']
    assert any(ray['selected_machine'] for ray in row['native_selection_rays'])

assert scene['region_floor_samples']==12428 and not scene['region_failures']
assert len(scene['windows'])==62 and all(w['spawn_safe'] and w['approach_safe'] and w['landing_safe']
    and w['landing_region']==w['expected_region'] for w in scene['windows'])
assert len(scene['teleporters'])==6 and all(t['safe'] and t['actual_region']==t['expected_region'] for t in scene['teleporters'])
assert len(scene['doors'])==25 and all(d['all_closed_blocks_restored'] for d in scene['doors'])
gates=retain(args.gates,'native-gate-motion-result.json')
assert gates['cases']==48 and gates['teleports_after_spawn']==0
assert all(o['reached_with_native_motion'] for o in gates['observations'])
windows=retain(args.windows,'native-window-motion-result.json')
assert windows['cases']==62 and windows['teleports_after_spawn']==0
failed=[o['window'] for o in windows['observations'] if not o['reached_with_native_motion']]
workbenches=retain(args.workbenches,'native-workbench-result.json')
folder=ROOT/'build/prison'/args.workbenches
content_path=ROOT/'docs/implementation-kit/prison/data/prison-workbenches.json'
assert sha(folder/'prison-workbenches.json')==sha(content_path)
assert read(folder/'workbench-survey-candidates.json')['source_content_sha256']==sha(content_path)
assert workbenches['tables']==34 and workbenches['reachable_tables']==31
hidden=[]
for row in workbenches['observations']:
    if row['reachable']:
        assert row['closed_region_guard']=='NOT_ACCESSIBLE'
        assert row['replaced_table_guard']=='INVALID_TARGET'
        assert row['restored_guard']=='OK'
    else:
        assert row['fully_enclosed_by_native_neighbor_boxes']
        hidden.append(row['id'])
assert set(hidden)=={'workbench_06','workbench_23','workbench_24'}
workbenches['evidence_inputs']['workbench_content_sha256']=sha(content_path)
save(E/'native-workbench-result.json',workbenches)
parts=retain(args.parts,'native-parts-result.json')
folder=ROOT/'build/prison'/args.parts
part_inputs={
    'prison-parts-fixture.json':E/'part-scene-native-fixture.json',
    'prison-part-site-candidates.json':E/'prison-part-site-candidates.json',
    'prison-parts-candidate.json':ROOT/'docs/implementation-kit/prison/data/prison-parts-candidate.json',
    'prison-buildables.json':ROOT/'src/main/resources/profiles/prison_v1/data/prison-buildables.json',
    'prison-workbenches.json':content_path,
}
for filename,path in part_inputs.items(): assert sha(folder/filename)==sha(path),filename
source_sites={r['id']:r for r in read(E/'prison-part-site-candidates.json')['sites']}
compiled_sites={}
for model in read(part_inputs['prison-parts-candidate.json'])['parts']:
    for site in model['sites']:
        source=source_sites[site['id']]
        assert model['id']==source['part_id']
        for key in ('material','data','display_name'): assert model[key]==source[key]
        assert model.get('texture')==source.get('texture')
        for key in ('region_id','origin','stand','yaw','selection_offset'): assert site.get(key)==source.get(key)
        compiled_sites[site['id']]=site
assert set(compiled_sites)==set(source_sites)
for row in read(folder/'probe-source-hashes.json'):
    assert sha(ROOT/row['path'])==row['sha256'],row['path']
assert parts['models_after_start']==3 and len(parts['native_models'])==3
assert {r['native_item_id'] for r in parts['native_models']}=={2257,2264,2266}
for row in parts['native_models']:
    assert row['part']==row['mapped_part']
    assert all(row[k] for k in ('invisible','small','no_gravity','invulnerable'))
    assert row['disabled_slots']==0x1F1F1F
expected=dict(before_start_guard='WRONG_STATE',far_guard='TOO_FAR',blocked_guard='NOT_ACCESSIBLE',
    green_receipt='OK',closed_region_guard='NOT_ACCESSIBLE',partial_remove_rollback='TECHNICAL_ERROR',
    wallet_after_rollback=100,white_receipt='OK',actor_gold=200,teammate_gold=200,
    models_after_green=2,models_after_rollback=2,models_after_both=1,closed_guard='WRONG_STATE',
    owned_models_after_close=0)
for key,value in expected.items(): assert parts[key]==value,(key,parts[key])
for key in ('green_unlocked','same_receipt_reused','removed_id_retired','restored_native_model','native_model_count_restored'):
    assert parts[key],key
assert parts['unscoped_spawn_rejected'] and parts['no_model_after_rejected_spawn'] and parts['spawn_permission_released']
assert parts['unscoped_spawn_events_blocked']==1 and parts['scoped_spawn_events_permitted']==5+len(parts['source_indicated_sites'])+19
assert parts['outside_body_selection_rejected'] and parts['no_model_after_invalid_selection']
assert parts['native_models_immediately_after_close']==parts['original_native_models']==parts['native_models_after_cleanup_ticks']==96
assert len(parts['source_indicated_sites'])==len(source_sites)
assert {r['site'] for r in parts['source_indicated_sites']}==set(source_sites)
for site in parts['source_indicated_sites']:
    assert site['support_matches'] and site['neighbor_landmarks_match'] and site['still_uncollected']
    source=source_sites[site['site']]
    assert site.get('native_texture')==source.get('texture')
    region=next(r for r in current['regions'] if r['id']==source['region_id'])
    assert site['initially_open']==region['initially_open']
    assert site['closed_region_guard']==('OK' if region['initially_open'] else 'NOT_ACCESSIBLE')
    assert site['open_region_guard']=='OK'
recess=next(r for r in parts['source_indicated_sites'] if r['site']=='library_recess_video_95')
assert not recess['whole_native_body_clear'] and not recess['native_center_ray_clear']
assert next(r for r in parts['source_indicated_sites'] if r['site']=='visitors_table_video_64')['native_item_data']==11
printer=next(r for r in parts['source_indicated_sites'] if r['site']=='monitor_shelf_video_115')
assert printer['native_item_id']==417 and printer['native_item_data']==0
assert not printer['native_center_ray_clear']
for site_id,item_id in (('medical_partition_video_125',331),
                       ('offices_corridor_shelf_video_194',371),('offices_desk_video_218',2263),
                       ('alley_table_video_337',280),('quarters_shelf_video_410',101),
                       ('boiler_shelf_video_441',76),('cell_table_video_20',2257),
                       ('offices_plant_video_233',353)):
    row=next(r for r in parts['source_indicated_sites'] if r['site']==site_id)
    assert row['native_item_id']==item_id and row['native_item_data']==0
    assert 'selection_obstruction' not in row
for site_id in ('isolation_shelf_video_363','courts_under_stairs_video_285',
                'courts_high_ledge_video_275','courts_window_recess_video_279',
                'courts_anvil_corner_video_271'):
    head=next(r for r in parts['source_indicated_sites'] if r['site']==site_id)
    assert head['native_item_id']==397 and head['native_item_data']==3 and head['native_texture']
    assert 'selection_obstruction' not in head
# Full type coverage is tested in an all-regions-open native fixture, not a full arena.
rules=read(part_inputs['prison-buildables.json'])
assert parts['bulk_models_at_start']==19
assert parts['bulk_models_after_collection']==parts['bulk_models_after_close']==0
assert len(parts['bulk_collections'])==19
assert {r['part'] for r in parts['bulk_collections']}=={r['id'] for r in rules['parts']}
assert all(r['result']=='OK' and r['collected'] for r in parts['bulk_collections'])
assert len(parts['bulk_crafts'])==4
assert parts['bulk_baller_unlocked_before_crafting']
assert parts['bulk_baller_craft_rejected']=='INVALID_TARGET'
assert {r['recipe'] for r in parts['bulk_crafts']}=={r['id'] for r in rules['recipes'] if not r['automatic']}
assert all(r['result']=='OK' and r['unlocked'] and r['repeat']=='ALREADY_OWNED' for r in parts['bulk_crafts'])
assert parts['bulk_all_recipes_unlocked']
assert parts['bulk_actor_gold_delta']==parts['bulk_teammate_gold_delta']==1900
assert not any(parts[k] for k in ('original_sites_or_visuals_verified','client_or_protocol_interaction_validated','full_profile_or_gameplay_validated'))
parts['evidence_inputs']['content_sha256']={filename:sha(path) for filename,path in part_inputs.items()}
parts['evidence_inputs']['process_fixture_profile_hashes']=read(folder/'process-fixture-profile-hashes.json')
save(E/'native-parts-result.json',parts)
report=dict(status='native_scene_gate_and_window_motion_passed' if not failed else 'native_scene_and_gate_passed_window_motion_incomplete',region_floor_samples=12428,regions=22,
    window_standing_points=62,teleporter_standing_points=6,door_connections=25,
    gate_motion_directions=48,gate_motion_passed=48,window_motion_cases=62,
    window_motion_passed=62-len(failed),window_motion_failures=failed,
    perk_interaction_candidates=2,perk_machine_native_selection_passed=2,perk_purchases_validated=False,
    weapon_interaction_candidates=1,weapon_terminal_native_selection_passed=1,weapon_terminal_purchase_validated=False,
    power_interaction_candidates=1,power_machine_native_selection_passed=1,power_purchase_validated=False,
    workbench_blocks=34,selectable_workbench_blocks=31,fully_enclosed_workbench_blocks=hidden,
    native_crafting_transactions_validated=True,native_crafting_scope='All regions explicitly open in isolated native fixture; 19 collections, four manual recipes at workbench_01, automatic green key and Baller and team rewards. No full arena, GUI or original-site certification.',
    native_part_types_collected=19,native_manual_recipes_crafted=4,
    native_part_fixture_models=3,native_part_fixture_collection_and_rollback_validated=True,
    video_indicated_part_support_site_candidates=len(source_sites),native_part_candidate_access_validated=True,
    native_part_probe_spawn_guard_validated=True,
    original_part_sites_or_visuals_validated=False,native_part_protocol_input_validated=False,
    motion_body='production adult Zombie, native float dimensions .6 x 1.95, probe movement .25',
    window_boards_removed_before_motion=True,window_breaking_and_repairs_validated=False,
    teleports_after_spawn=0,full_profile_compiled=False,full_gameplay_validated=False,
    client_validated=False,released=False)
save(E/'native-spatial-verification.json',report)
print(json.dumps(report,ensure_ascii=False))

for filename,fields in (('spatial-build-report.json',{'native_region_resolution_tested':True,
    'native_door_mutation_tested':True}),('map-door-survey.json',{'native_connection_tested':True})):
    d=read(E/filename);d.update(fields);d['native_evidence']='native-spatial-verification.json';save(E/filename,d)

windows_geometry=read(E/'map-window-survey.json')
windows_geometry['native_traversal_tested']=not failed
windows_geometry['native_traversal_scope']='Adult production Zombie, boards removed beforehand; no breaking, repairs or other-body certification.'
windows_geometry['native_traversal_report']='native-window-motion-result.json'
for window in windows_geometry['windows']:
    if window['id']=='window_48':
        window['route_note']='Inside low beam prevents a level straight sweep, but the production adult Zombie naturally crosses and descends to its landing in the retained movement probe.'
save(E/'map-window-survey.json',windows_geometry)

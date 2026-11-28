"""Verify native escape candidate geometry evidence; no complete arena/client claim."""
from pathlib import Path
import argparse,hashlib,json
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--folder',default='native-escape-equipment-bindings');args=p.parse_args()
folder=ROOT/'build/prison'/args.folder
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def read(p):return json.loads(p.read_text())
assert not (folder/'native-escape-failed.txt').exists()
props={s.split('=',1)[0]:s.split('=',1)[1] for s in (folder/'native-escape-result.properties').read_text().splitlines() if s and not s.startswith('#')}
assert props['status']=='native_escape_candidate_access_and_seal_passed'
for key in ['native_eye_reach_and_room_guard_passed','intervening_native_block_rejected','native_warden_site_safe','all_original_states_restored']:assert props[key]=='true',key
assert props['native_safe_windows']=='4' and props['native_seal_cells']=='12' and props['native_stable_ticks']=='20'
assert props['native_complete_arena_or_player_validated']=='false' and props['original_terminal_seal_and_warden_site_certified']=='false'
assert props['native_equipment_registry_and_nbt_passed']=='true'
assert props['native_equipment_model_states']=='46' and props['native_equipment_items']=='124' and props['native_equipment_materials']=='31'
log=folder/'logs/latest.log';text=log.read_text();assert 'ESCAPE SURVEY COMPLETE' in text and 'Stopping server' in text and 'Saving chunks' in text
assert 'ERROR' not in text and 'Exception' not in text
inputs=read(folder/'probe-source-hashes.json')
for row in inputs:assert sha(ROOT/row['path'])==row['sha256'],row['path']
jar=folder/'plugins/PrisonMapSurvey.jar';assert sha(jar)==(folder/'probe-jar-sha256.txt').read_text().strip()
candidate=ROOT/'docs/implementation-kit/prison/data/prison-escape-candidate.json'
assert read(folder/'escape-candidate.json')==read(candidate)
assert read(folder/'spatial-candidate.json')==read(ROOT/'docs/implementation-kit/prison/data/spatial-survey.json')
for name in ['mob-visuals-candidate.json','mob-head-textures-candidate.json']:
 assert read(folder/name)==read(ROOT/'docs/implementation-kit/prison/data'/name)
template=read(ROOT/'docs/research/prison/extracted/gameplay-map-preparation.json')
assert {r['path']:r['sha256'] for r in read(folder/'input-world-hashes.json')}=={r['path']:r['sha256'] for r in template['files']}
report=dict(status=props['status'],native_candidate_terminal_access_validated=True,native_safe_window_sites=4,native_safe_warden_site=True,
 native_iron_bar_seal_cells=12,native_stable_ticks=20,all_original_states_restored=True,
 native_equipment_definitions=46,native_equipment_items=124,native_equipment_materials=31,native_equipment_registry_and_nbt_validated=True,
 native_enemy_bodies_combat_or_visuals_validated=False,original_enemy_heads_certified=False,
 native_bukkit_input_or_complete_arena_validated=False,original_terminal_seal_and_warden_site_certified=False,
 full_profile_compiled=False,client_validated=False,released=False,
 evidence_inputs=dict(folder=str(folder.relative_to(ROOT)),probe_source_hashes=inputs,probe_jar_sha256=sha(jar),log_sha256=sha(log),
 result_sha256=sha(folder/'native-escape-result.properties'),world_hashes=template['files'],candidate_sha256=sha(candidate)))
(ROOT/'docs/research/prison/extracted/native-escape-result.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({k:v for k,v in report.items() if k!='evidence_inputs'}))

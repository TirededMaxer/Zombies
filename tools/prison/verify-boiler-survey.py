"""Verify narrow native candidate access evidence without promoting it to original gameplay."""
from pathlib import Path
import argparse
import hashlib
import json
ROOT=Path(__file__).resolve().parents[2]
parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--folder',default='native-boiler-power-scene');args=parser.parse_args()
folder=ROOT/'build/prison'/args.folder
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def read(p):return json.loads(p.read_text())
assert not (folder/'native-boiler-failed.txt').exists()
props={line.split('=',1)[0]:line.split('=',1)[1] for line in (folder/'native-boiler-result.properties').read_text().splitlines() if line and not line.startswith('#')}
assert props['status']=='native_boiler_candidate_access_passed'
for key in ['closed_room_rejected','eye_reach_and_native_ray_passed','pressed_button_and_replacement_guard_passed','intervening_native_block_rejected','all_original_states_restored']:
    assert props[key]=='true',key
assert props['native_safe_blaze_sites']=='9' and props['candidate_flood_cells']=='176' and props['native_stable_ticks']=='300'
assert props['native_complete_arena_or_player_validated']=='false' and props['original_switch_and_spawn_sites_certified']=='false'
log=folder/'logs/latest.log';text=log.read_text()
assert 'Stopping server' in text and 'Saving chunks' in text and 'BOILER SURVEY COMPLETE' in text
assert 'ERROR' not in text and 'Exception' not in text
inputs=read(folder/'probe-source-hashes.json')
for row in inputs:assert sha(ROOT/row['path'])==row['sha256'],row['path']
jar=folder/'plugins/PrisonMapSurvey.jar';assert sha(jar)==(folder/'probe-jar-sha256.txt').read_text().strip()
candidate=ROOT/'docs/implementation-kit/prison/data/prison-boiler-candidate.json'
assert read(folder/'boiler-candidate.json')==read(candidate)
assert read(folder/'spatial-candidate.json')==read(ROOT/'docs/implementation-kit/prison/data/spatial-survey.json')
template=read(ROOT/'docs/research/prison/extracted/gameplay-map-preparation.json')
assert {r['path']:r['sha256'] for r in read(folder/'input-world-hashes.json')}=={r['path']:r['sha256'] for r in template['files']}
report=dict(status=props['status'],native_switch_candidate_access_validated=True,native_safe_candidate_blaze_sites=9,
    candidate_flood_cells=176,native_stable_ticks=300,all_original_states_restored=True,
    native_bukkit_input_or_complete_arena_validated=False,native_player_or_damage_validated=False,
    original_switch_and_spawn_sites_certified=False,original_flood_shape_certified=False,
    full_profile_compiled=False,client_validated=False,released=False,
    evidence_inputs=dict(folder=str(folder.relative_to(ROOT)),probe_source_hashes=inputs,probe_jar_sha256=sha(jar),
        log_sha256=sha(log),result_sha256=sha(folder/'native-boiler-result.properties'),world_hashes=template['files'],candidate_sha256=sha(candidate)))
out=ROOT/'docs/research/prison/extracted/native-boiler-result.json';out.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({k:v for k,v in report.items() if k!='evidence_inputs'}))

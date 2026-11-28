"""Retain the narrow native flood mutation proof without certifying original flood shape or damage."""
from pathlib import Path
import argparse
import hashlib
import json
ROOT=Path(__file__).resolve().parents[2]
parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--folder',default='native-flood-boiler-assembly');args=parser.parse_args()
folder=ROOT/'build/prison'/args.folder
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def read(p):return json.loads(p.read_text())
assert not (folder/'native-flood-failed.txt').exists()
props={}
for line in (folder/'native-flood-result.properties').read_text().splitlines():
    if line and not line.startswith('#'):
        key,value=line.split('=',1);props[key]=value
assert props['status']=='native_flood_candidate_mutation_passed'
assert int(props['candidate_cells'])==176
assert int(props['stable_native_ticks'])==300
for key in ['all_initial_cells_air','all_cells_stable','outside_cells_unchanged','original_states_restored','native_hazard_projection']:
    assert props[key]=='true',key
assert props['native_player_or_damage_validated']=='false' and props['original_flood_shape_certified']=='false'
log=folder/'logs/latest.log';text=log.read_text()
assert 'Stopping server' in text and 'Saving chunks' in text and 'FLOOD SURVEY COMPLETE' in text
assert 'ERROR' not in text and 'Exception' not in text
inputs=read(folder/'probe-source-hashes.json')
for row in inputs:assert sha(ROOT/row['path'])==row['sha256'],row['path']
jar=folder/'plugins/PrisonMapSurvey.jar';assert sha(jar)==(folder/'probe-jar-sha256.txt').read_text().strip()
candidate=ROOT/'docs/implementation-kit/prison/data/prison-flood-candidate.json'
assert read(folder/'flood-candidate.json')==read(candidate)
template=read(ROOT/'docs/research/prison/extracted/gameplay-map-preparation.json')
assert {r['path']:r['sha256'] for r in read(folder/'input-world-hashes.json')}=={r['path']:r['sha256'] for r in template['files']}
report=dict(status=props['status'],candidate_cells=176,stable_native_ticks=300,native_hazard_projection=True,
    all_original_states_restored=True,outside_cells_unchanged=True,flow_events_blocked=int(props['flow_events_blocked']),
    flow_policy_scope=props['flow_guard_scope'],production_managed_world_guard_validated=False,
    native_player_or_damage_validated=False,original_flood_shape_certified=False,full_profile_compiled=False,released=False,
    evidence_inputs=dict(folder=str(folder.relative_to(ROOT)),probe_source_hashes=inputs,probe_jar_sha256=sha(jar),
        log_sha256=sha(log),result_sha256=sha(folder/'native-flood-result.properties'),world_hashes=template['files'],candidate_sha256=sha(candidate)))
out=ROOT/'docs/research/prison/extracted/native-flood-result.json';out.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({k:v for k,v in report.items() if k!='evidence_inputs'}))

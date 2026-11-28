"""Verify the narrow native body-visibility result and its current input/packaged-code hashes."""
from pathlib import Path
import argparse,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--probe',default='native-shady-visibility');args=p.parse_args()
assert args.probe.replace('-','').isalnum();probe=ROOT/'build/prison'/args.probe
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
properties={}
for line in(probe/'enemy-behavior-result.properties').read_text().splitlines():
    if line and not line.startswith('#'):
        k,v=line.split('=',1);properties[k]=v.replace('\\:',':')
expected=dict(status='passed',native_ticks='60',hide_reveal_hide_effect_and_flag_persisted='true',
    candidate_head_id_data_preserved='397:0',spawned_entity_removed='true',native_complete_arena_validated='false',client_render_validated='false')
assert all(properties.get(k)==v for k,v in expected.items()),properties
assert sha(probe/'plugins/PrisonMapSurvey.jar')==(probe/'probe-jar-sha256.txt').read_text().strip()
inputs=json.loads((probe/'probe-source-hashes.json').read_text())
assert all(sha(ROOT/r['path'])==r['sha256']for r in inputs),'Probe inputs changed; keep this result as a historical snapshot.'
port=subprocess.run(['lsof','-nP','-iTCP:59668','-sTCP:LISTEN'],capture_output=True,text=True)
assert port.returncode==1 and not port.stdout,'Disposable port still listening'
report=dict(status='native_body_visibility_persistence_passed',probe=str(probe.relative_to(ROOT)),properties=properties,
    closed=True,native_complete_arena_validated=False,client_render_validated=False,original_shady_head_certified=False,released=False,
    scope='Actual NativeMobPlatform.setBodyInvisible on a native Skeleton for60world ticks; hide/reveal/hide and candidate skull397:0 equipment survive effect refresh. No player proximity input, original texture, client rendering or complete mob battle is certified.',
    probe_jar_sha256=sha(probe/'plugins/PrisonMapSurvey.jar'),result_sha256=sha(probe/'enemy-behavior-result.properties'),inputs=inputs)
target=ROOT/'docs/research/prison/extracted/native-enemy-behavior-result.json';target.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(status=report['status'],native_ticks=60,closed=True)))

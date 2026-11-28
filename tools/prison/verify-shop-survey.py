"""Verify all32shop access candidates and six working double-chest overlays in a stopped native probe."""
from pathlib import Path
import argparse,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--probe',default='native-profile-shop-scene-v2');args=p.parse_args()
assert args.probe.replace('-','').isalnum();probe=ROOT/'build/prison'/args.probe
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
result=json.loads((probe/'native-shop-result.json').read_text())
assert result['status']=='passed'and result['total']==result['passed']==32,result
assert result['chest_candidates']==result['chest_candidates_passed']==6 and result['scene_blocks']==12,result
assert result['all_scene_substrates_restored']and not result['native_purchase_validated']and not result['client_input_validated']
assert sha(probe/'plugins/PrisonMapSurvey.jar')==(probe/'probe-jar-sha256.txt').read_text().strip()
inputs=json.loads((probe/'probe-source-hashes.json').read_text())
assert all(sha(ROOT/r['path'])==r['sha256']for r in inputs),'Probe inputs changed; this result is a historical snapshot.'
port=subprocess.run(['lsof','-nP','-iTCP:59668','-sTCP:LISTEN'],capture_output=True,text=True)
assert port.returncode==1 and not port.stdout,'Disposable port remains live'
report=dict(status='native32_shop_access_and_six_working_chest_overlays_passed',probe=str(probe.relative_to(ROOT)),closed=True,result=result,
    scope='Production native collision/standing/ray queries on32candidate interactions, after installing12air-substrate blocks as6native54slot double chests. Chest half-face rays, reach, region and standing checks pass. All scene substrate blocks restored. This is not a purchase/player-input, original shop identity/count/placement, actual BukkitArenaGraph creation or full native match acceptance.',
    original_shop_identities_certified=False,original_chest_sites_certified=False,full_native_arena_validated=False,client_validated=False,released=False,
    probe_jar_sha256=sha(probe/'plugins/PrisonMapSurvey.jar'),result_sha256=sha(probe/'native-shop-result.json'),inputs=inputs)
target=ROOT/'docs/research/prison/extracted/native-shop-binding-result.json';target.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(status=report['status'],shops=32,chests=6,closed=True)))

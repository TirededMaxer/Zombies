"""Record a stopped, verified acquisition/secret/commerce snapshot without changing shipped assets."""
from pathlib import Path
import argparse, hashlib, json, xml.etree.ElementTree as ET, zipfile

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--native-report', default='native-acquisition-commerce-result')
parser.add_argument('--secret-report', default='native-acquired-secret-milestone')
parser.add_argument('--lifecycle-report', default='native-skill-lifecycle-result')
parser.add_argument('--expected-tests', type=int, default=910)
args = parser.parse_args()
assert args.native_report.replace('-', '').isalnum()
assert args.secret_report.replace('-', '').isalnum()
assert args.lifecycle_report.replace('-', '').isalnum()

def read(path):
    return json.loads((ROOT / path).read_text())

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def save(path, value):
    (ROOT / path).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

native_path = 'docs/research/prison/extracted/' + args.native_report + '.json'
native = read(native_path)
result = native['result']
assert native['closed'] and native['owned_world_removed'] and result['status'] == 'passed'
for flag in ['native_acquisition_progression_validated',
             'native_team_menu_commerce_validated', 'native_chest_weapon_and_two_skills_claimed']:
    assert result[flag], flag
probe = ROOT / native['probe']
assert sha(probe / 'native-arena-result.json') == native['result_sha256']
for item in native['artifacts']:
    assert sha(probe / item['path']) == item['sha256'], item
for item in native['source_snapshot']:
    if item['path'].startswith('src/'):
        assert sha(ROOT / item['path']) == item['sha256'], item
secret_path = 'docs/research/prison/extracted/' + args.secret_report + '.json'
secret = read(secret_path)
assert secret['closed'] and secret['owned_world_removed'] and secret['current_production_sources_match']
assert secret['completed_secret_milestone_only'] and not secret['whole_probe_passed']
assert secret['result']['native_acquired_secret_progression_validated']
assert sha(ROOT / secret['probe'] / 'native-arena-result.json') == secret['result_sha256']
for item in secret['artifacts']:
    assert sha(ROOT / secret['probe'] / item['path']) == item['sha256'], item
for item in secret['source_snapshot']:
    if item['path'].startswith('src/'):
        assert sha(ROOT / item['path']) == item['sha256'], item
lifecycle_path = 'docs/research/prison/extracted/' + args.lifecycle_report + '.json'
lifecycle = read(lifecycle_path)
assert lifecycle['closed'] and lifecycle['owned_world_removed'] and lifecycle['result']['status'] == 'passed'
assert lifecycle['result']['native_skill_lifecycle_validated']
assert sha(ROOT / lifecycle['probe'] / 'native-arena-result.json') == lifecycle['result_sha256']
for item in lifecycle['artifacts']:
    assert sha(ROOT / lifecycle['probe'] / item['path']) == item['sha256'], item
for item in lifecycle['source_snapshot']:
    assert sha(ROOT / item['path']) == item['sha256'], item

xml = [ET.parse(p).getroot() for p in (ROOT / 'target/surefire-reports').glob('TEST-*.xml')]
tests = {key: sum(int(x.get(key, '0')) for x in xml)
         for key in ['tests', 'failures', 'errors', 'skipped']}
assert tests == dict(tests=args.expected_tests, failures=0, errors=0, skipped=0), tests
protected = [e for e in read('docs/development/prison/baseline.json')['files']
             if e['path'] == 'build/Zombies.jar' or e['path'].startswith(
                 ('docs/implementation-kit/', 'server/plugins/Zombies/', 'src/main/resources/'))]
assert len(protected) == 84 and all(sha(ROOT / e['path']) == e['sha256'] for e in protected)
manifest_path = 'src/main/resources/profiles/prison_v1/profile-manifest.json'
manifest = read(manifest_path)
assert len(manifest['files']) == 44
assert all(sha(ROOT / 'target/classes' / e['path']) == e['sha256'] for e in manifest['files'])
with zipfile.ZipFile(probe / 'plugins/ZombiesCandidate.jar') as jar:
    assert jar.read('profiles/prison_v1/profile-manifest.json') == (ROOT / manifest_path).read_bytes()

remaining = [
    'Native next-round/admin-boundary skill cleanup within full games; reconnect/replacement/owned lifetime passed separately',
    'Native Normal/Hard/RIP full survival and escape games, failure/reconnect/restart and final old-map regression',
    'Client visual acceptance and source comparison; original model/pose/color details and six same-room shop identities remain adopted candidates',
    'Six installed chest sites remain engineering placements rather than authenticated original locations',
]
complete = read('build/prison/complete-profile-verification.json')
complete.update(
    status='candidate44_documents_native_acquisition_secret_bhg_chest_and_team_commerce_passed',
    tests=tests, new_tests=5, full_regression_log='build/prison/prison-skill-lifecycle-full-tests.log',
    native_managed_verification=lifecycle_path, native_acquisition_verification=native_path,
    native_acquired_secret_verification=secret_path, native_commerce_verification=native_path,
    native_scope=lifecycle['scope'], acquisition_scope=native['acquisition_scope'],
    acquired_secret_scope=secret['acquired_secret_scope'], commerce_scope=native['commerce_scope'],
    native_acquisition_progression_validated=True, native_acquired_secret_progression_validated=True,
    native_chest_commerce_validated=True, native_team_menu_commerce_validated=True,
    native_shop_products_purchased=31,
    compile_scope='Actual44SHA-checked classloader documents and'+str(tests['tests'])+'passing offline regression tests. '
                  'Two real47clients acquire19parts/4manual recipes/24regular gates/boiler/power, '
                  'buy all31ShopProducts, use the acquired turret with ordinary1200tick cooldowns '
                  'to open the secret, fire BHG and receive wall-refill rejection in a separate completed milestone; '
                  'claim random gun/Heal/Lightning prizes, and use actual team menus. '
                  'Funding/regeneration/frozen foes/safe relocation and isolated injury/ammo/target fixtures are explicit.',
    protected_old_files_unchanged=84, production_jar_sha256=sha(ROOT / 'build/Zombies.jar'),
    remaining=remaining, full_gameplay_validated=False, native_complete_arena_validated=False,
    client_validated=False, released=False)
complete['secret_snapshot_note'] = ('The acquired-secret-v4 milestone completed before a later commerce '
    'harness assertion treated The Puncher as a ranged gun. Raw suite status remains failed; '
    'normal graph-retirement flag was not reached. Process/owned world cleanup was checked after stop. '
    'Production sources match; the commerce helper was subsequently corrected. '
    'Separate acquisition-commerce run must pass in full; no combined-suite success is asserted.')
complete['native_skill_lifecycle_current_build_validated'] = True
complete['native_skill_lifecycle_verification'] = lifecycle_path
complete['native_round_skill_cleanup_validated'] = False
complete['native_lifecycle_scope'] = lifecycle['lifecycle_scope']
complete['skill_lifecycle_scope'] = ('Three actual LifeStateMachine/loadout tests validate skill retention '
    'for living/downed round transition and same-round machine revival, clearing fully-DEAD skills '
    'on next round and clearing on reconnect while remaining DEAD. Commerce/secret native JARs '
    'precede this two-file lifecycle fix; their source matches cover only recorded input paths. '
    'A fresh44document production native JAR passes actual socket disconnect/login, dead rebind '
    'from connection1to3 with cleared skill, replacement cooldown retention and deployed turret '
    'continuation until its original400tick deadline. Native next-round/admin-boundary cleanup '
    'remains within full-game acceptance; separate snapshots are not one combined run.')
extra = [native_path, secret_path, lifecycle_path, 'docs/research/prison/extracted/native-commerce-source-review.json',
         'tools/prison/native-arena/PrisonProgressionProbe.java',
         'tools/prison/native-arena/PrisonSecretProbe.java',
         'tools/prison/native-arena/PrisonCommerceProbe.java',
         'tools/prison/native-arena/PrisonLifecycleProbe.java',
         'tools/prison/native-arena/clients.py', 'tools/prison/native-arena/prepare.py',
         'tools/prison/verify-arena-survey.py', 'tools/prison/record-native-commerce.py']
extra += ['src/main/java/io/github/tirededmaxer/zombies/player/LifeStateMachine.java',
          'src/main/java/io/github/tirededmaxer/zombies/player/Loadout.java',
          'src/test/java/io/github/tirededmaxer/zombies/PrisonSkillLifecycleTest.java']
complete['inputs'] = [dict(path=p, sha256=sha(ROOT / p)) for p in dict.fromkeys(
    [i['path'] for i in complete['inputs']] + extra)]
save('build/prison/complete-profile-verification.json', complete)
content = read('build/prison/prison-profile-content-verification.json')
for key in ['status', 'tests', 'inputs', 'native_managed_verification', 'native_acquisition_verification',
            'native_acquired_secret_verification', 'native_commerce_verification',
            'native_acquisition_progression_validated', 'native_acquired_secret_progression_validated',
            'native_chest_commerce_validated', 'native_team_menu_commerce_validated',
            'native_shop_products_purchased', 'acquisition_scope', 'acquired_secret_scope',
            'commerce_scope', 'skill_lifecycle_scope', 'native_skill_lifecycle_current_build_validated',
            'native_skill_lifecycle_verification', 'native_round_skill_cleanup_validated', 'native_lifecycle_scope', 'remaining']:
    content[key] = complete[key]
content['complete_profile_scope'] = complete['compile_scope']
save('build/prison/prison-profile-content-verification.json', content)
print(json.dumps(dict(tests=tests, documents=44, protected_files=84, shop_products=31,
                      secret_wall_blocks=12, chest_rolls=len(result['native_chest_rolls']), released=False)))

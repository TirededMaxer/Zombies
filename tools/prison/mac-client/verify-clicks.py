"""Regress real Mac chest clicks and left-click reloads in an active private visual host."""
from pathlib import Path
import argparse
import json
import math
import subprocess
import time
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
args = parser.parse_args()
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
log = ROOT / 'build/prison/mac-client-1.8.9/logs/latest.log'
trace = host / 'visual-native-input-events.jsonl'
records = []
run_id = args.host + '-clicks-' + uuid.uuid4().hex[:8]
output = host / 'visual-click-verification.json'


def save():
    output.write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')


def client(action, suffix, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action,
               '--id', run_id + '-' + suffix]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    response = json.loads(subprocess.check_output(command, text=True))
    records.append(response)
    save()
    return response


def status():
    return json.loads((host / 'visual-host-status.json').read_text())


def wait_for(predicate, seconds=8):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.1)
    raise TimeoutError('Native click regression did not reach the expected state')


def position(tag, **parameters):
    request = dict(id=run_id + '-' + tag, power=True, **parameters)
    temporary = host / 'visual-review-request.tmp'
    temporary.write_text(json.dumps(request) + '\n')
    temporary.replace(host / 'visual-review-request.json')
    response_file = host / 'visual-review-response.json'
    wait_for(lambda: response_file.exists() and json.loads(response_file.read_text()).get('id') == request['id'])
    response = json.loads(response_file.read_text())
    records.append(dict(fixture=request, response=response))
    save()
    assert 'error' not in response, response
    x, y, z = map(float, response['feet'].split(','))
    for attempt in range(60):
        feet = client('state', tag + '-position-' + str(attempt))['result']
        if abs(feet['s'] - x) < .1 and abs(feet['u'] - z) < .1:
            return feet, response
        time.sleep(.1)
    raise TimeoutError('Fixture position did not reach the Mac client')


def look_at(feet, target, tag):
    x, y, z = feet['s'], feet['t'], feet['u']
    tx, ty, tz = target
    client('look', tag, yaw=math.degrees(math.atan2(x - tx, tz - z)),
           pitch=-math.degrees(math.atan2(ty - y - 1.62, math.hypot(tx - x, tz - z))))
    time.sleep(.3)


def observed_click(action, tag, expected_action, full_ammo):
    log_offset = log.stat().st_size
    trace_offset = trace.stat().st_size if trace.exists() else 0
    client(action, tag)
    time.sleep(1.3)
    with log.open('rb') as stream:
        stream.seek(log_offset)
        messages = stream.read().decode('utf-8')
    with trace.open('rb') as stream:
        stream.seek(trace_offset)
        events = [json.loads(line) for line in stream.read().decode('utf-8').splitlines()]
    observed = dict(tag=tag, expected_action=expected_action, events=events,
                    expected_full_ammo_refusals=full_ammo,
                    actual_full_ammo_refusals=messages.count('already have max ammo'), client_log=messages)
    records.append(observed)
    save()
    assert any(row['action'] == expected_action for row in events), observed
    assert observed['actual_full_ammo_refusals'] == full_ammo, observed


assert status()['flow'] == 'ROUND_ACTIVE'
profile_id = status().get('profile_id', 'prison_v1')
with zipfile.ZipFile(host / 'plugins/ZombiesCandidate.jar') as jar:
    catalog = json.loads(jar.read('map-catalog.json'))
    map_profile = next(row for row in catalog['maps'] if row['id'] == profile_id)
    manifest = json.loads(jar.read(map_profile['manifest']))
    spatial_path = next(row['path'] for row in manifest['files']
                        if row['path'].endswith('/spatial-adopted.json'))
    spatial = json.loads(jar.read(spatial_path))
client('close', 'close-menu')
client('chat', 'locale', text='/zombies language en_us')
feet, response = position('chest', chest='active', fund=True)
site = next(row for row in spatial['chest_sites'] if row['site_id'] == response['chest_site'])
block = site['position']
center = [sum(part['position'][i] + .5 for part in site['pair_blocks']) / 2
          for i in range(3)]
client('slot', 'select', slot=1)
look_at(feet, center, 'chest-look')
wait_for(lambda: status()['chest_stage'] == 'IDLE')
wait_for(lambda: status()['visual_gold'] == 100000)
balance = status()['visual_gold']
observed_click('use', 'right-chest', 'RIGHT_CLICK_BLOCK', 0)
wait_for(lambda: status()['chest_stage'] == 'ROLLING')
assert status()['visual_gold'] == balance - 1000, status()
wait_for(lambda: status()['chest_stage'] == 'CLAIMABLE')
prize = status()['chest_prize']
deadline = status()['chest_deadline']
look_at(feet, [center[0], block['y'] + 1.1, center[2]], 'claim-look')
client('use', 'claim')
wait_for(lambda: status()['chest_stage'] == 'IDLE', 3)
claimed = status()
assert claimed['commerce_tick'] < deadline, claimed
assert prize == claimed.get('visual_skill') or any(item['id'] == prize for item in claimed['visual_weapons']), claimed
records.append(dict(actual_chest_prize_claimed=prize, before_deadline=True, state=claimed))
save()
look_at(feet, center, 'left-block-look')
observed_click('attack', 'left-chest', 'ARM_SWING', 1)

# Give one full ranged weapon, then return to the map spawn without changing that loadout.
rifle_shop = next(row['id'] for row in spatial['interactions']
                  if row['kind'] == 'weapon' and row['source']['weaponType'].lower() == 'rifle')
position('rifle', shop=rifle_shop, owned=True, level=0)
position('open-air', pose=spatial['player_spawns'][0]['position'])
client('slot', 'rifle-slot', slot=1)
client('look', 'sky', yaw=0, pitch=-90)
time.sleep(.3)
observed_click('attack', 'left-air', 'LEFT_CLICK_AIR', 1)
client('chat', 'resume-for-shot', text='/zombies admin pause')
time.sleep(.7)
client('use', 'rifle-shot')
wait_for(lambda: any(item['id'] == 'rifle' and item['clip'] == 31 for item in status()['visual_weapons']), 3)
observed_click('attack', 'reload-after-shot', 'LEFT_CLICK_AIR', 0)
wait_for(lambda: any(item['id'] == 'rifle' and item['clip'] == 32 and item['reload_end'] < 0
                     for item in status()['visual_weapons']), 5)
client('chat', 'pause-after-shot', text='/zombies admin pause')
records.append(dict(status='passed', profile_id=profile_id, actual_right_chest_without_reload=True,
                    left_block_and_left_air_reload=True, actual_rifle_shot_and_reload=True,
                    fixture='Explicit region/power/funds/native-position setup, full Rifle and admin regeneration.'))
save()
print('Actual chest click/claim, block/air left-clicks, Rifle shot and reload passed')

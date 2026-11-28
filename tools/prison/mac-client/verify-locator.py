"""Check the initial chest and real inactive-chest clicks on the native Mac client."""
from pathlib import Path
import argparse
import json
import math
import re
import subprocess
import time
import uuid

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
parser.add_argument('--existing', action='store_true')
parser.add_argument('--site', default='chest_cell_block')
args = parser.parse_args()
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
log = ROOT / 'build/prison/mac-client-1.8.9/logs/latest.log'
trace = host / 'visual-native-input-events.jsonl'
records = []
run_id = args.host + '-locator-' + uuid.uuid4().hex[:8]
output = host / ('visual-chest-locator-inputs.json' if args.site == 'chest_cell_block'
                 else 'visual-chest-locator-' + args.site + '.json')


def save():
    output.write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')


def client(action, suffix, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action,
               '--id', run_id + '-' + suffix]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    response = json.loads(subprocess.check_output(command, text=True))
    assert 'error' not in response, response
    records.append(response)
    save()
    return response['result']


def status():
    return json.loads((host / 'visual-host-status.json').read_text())


def wait_for(predicate, seconds=35):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.1)
    raise TimeoutError('Native chest locator did not reach its expected state')


if not args.existing:
    wait_for(lambda: (host / 'visual-host-status.json').exists())
    join_log_offset = log.stat().st_size
    client('connect', 'connect', port=59671)

    def joined_current_connection():
        with log.open('rb') as stream:
            stream.seek(join_log_offset)
            return 'Joined prison_1.' in stream.read().decode('utf-8')

    wait_for(lambda: status().get('admitted_visual_clients', 0) > 0 and joined_current_connection())
    client('close', 'close')
    client('chat', 'start', text='/zombies start')
    wait_for(lambda: status()['flow'] == 'ROUND_ACTIVE')
initial = status()
records.append({('initial_after_previous_display_fixtures' if args.existing
                 else 'initial_before_display_fixtures'): initial})
save()
assert initial['chest_site'] != 'chest_cell_block', initial
assert initial['chest_site'] != args.site, initial
if not args.existing:
    client('chat', 'regeneration', text='/zombies admin regeneration PrisonVisual')
    client('chat', 'pause', text='/zombies admin pause')

request = dict(id=run_id + '-position', chest=args.site, power=True, fund=True)
temporary = host / 'visual-review-request.tmp'
temporary.write_text(json.dumps(request) + '\n')
temporary.replace(host / 'visual-review-request.json')
response_file = host / 'visual-review-response.json'
wait_for(lambda: response_file.exists() and json.loads(response_file.read_text()).get('id') == request['id'])
response = json.loads(response_file.read_text())
records.append(dict(fixture=request, response=response))
save()
assert 'error' not in response, response
wait_for(lambda: status()['visual_gold'] == 100000)
x, y, z = map(float, response['feet'].split(','))
for attempt in range(60):
    feet = client('state', 'position-' + str(attempt))
    if abs(feet['s'] - x) < .1 and abs(feet['u'] - z) < .1:
        break
    time.sleep(.1)
else:
    raise TimeoutError('Client did not receive the inactive chest position')
time.sleep(.8)
feet = client('state', 'settled-position')
spatial = json.loads((ROOT / 'docs/implementation-kit/prison/data/spatial-adopted.json').read_text())
site = next(row for row in spatial['chest_sites'] if row['site_id'] == args.site)
active = next(row for row in spatial['chest_sites'] if row['site_id'] == initial['chest_site'])
region = next(row for row in spatial['regions'] if row['id'] == active['region_id'])
client('slot', 'full-pistol', slot=1)
for half, locale in enumerate(['zh_cn', 'en_us']):
    target_block = site['pair_blocks'][half]['position']
    tx, ty, tz = [coordinate + .5 for coordinate in target_block]
    yaw = math.degrees(math.atan2(feet['s'] - tx, tz - feet['u']))
    pitch = -math.degrees(math.atan2(ty - feet['t'] - 1.62,
                                   math.hypot(tx - feet['s'], tz - feet['u'])))
    client('chat', locale + '-language', text='/zombies language ' + locale)
    client('close', locale + '-close')
    client('look', locale + '-aim', yaw=yaw, pitch=pitch)
    time.sleep(1.1)
    before = status()
    log_offset = log.stat().st_size
    trace_offset = trace.stat().st_size if trace.exists() else 0
    client('use', locale + '-right-click')
    time.sleep(1.3)
    with log.open('rb') as stream:
        stream.seek(log_offset)
        messages = stream.read().decode('utf-8')
    with trace.open('rb') as stream:
        stream.seek(trace_offset)
        events = [json.loads(line) for line in stream.read().decode('utf-8').splitlines()]
    text = re.sub('\u00a7.', '', messages)
    after = status()
    observation = dict(locale=locale, site=args.site, target_block=target_block,
                       before=before, after=after, events=events,
                       client_log=messages, expected_region=region['zh_name' if locale == 'zh_cn' else 'en_name'])
    records.append(observation)
    save()
    assert any(event['action'] == 'RIGHT_CLICK_BLOCK' for event in events), observation
    assert observation['expected_region'] in text, observation
    assert ('当前启用的武器箱' if locale == 'zh_cn' else 'Find the active Lucky Chest') in text, observation
    assert 'already have max ammo' not in text and '弹药已满' not in text, observation
    assert before['visual_gold'] == after['visual_gold'], observation
    assert after['chest_stage'] == 'IDLE' and after['chest_site'] == initial['chest_site'], observation
    client('screenshot', locale + '-result')

records.append(dict(status='passed', initial_cell_block_excluded=True,
                    bilingual_inactive_locator=True, no_charge_or_roll=True,
                    no_false_reload=True))
save()
print('Native initial chest exclusion and bilingual inactive-chest locator passed')

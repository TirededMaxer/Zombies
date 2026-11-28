"""Inspect an explicitly selected active chest through native Mac inputs and timed commerce."""
from pathlib import Path
import argparse
import json
import math
import subprocess
import time
import uuid

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
parser.add_argument('--site', required=True)
parser.add_argument('--existing', action='store_true')
parser.add_argument('--backoff', type=float, default=0)
args = parser.parse_args()
assert 0 <= args.backoff <= 1.5
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
log = ROOT / 'build/prison/mac-client-1.8.9/logs/latest.log'
run_id = args.host + '-active-chest-' + uuid.uuid4().hex[:8]
records = []
capture_sequence = 0
output = host / 'visual-active-chest-inputs.json'


def save():
    output.write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')


def client(action, tag, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action, '--id', run_id + '-' + tag]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    response = json.loads(subprocess.check_output(command, text=True))
    records.append(response)
    save()
    assert 'error' not in response, response
    return response['result']


def status():
    return json.loads((host / 'visual-host-status.json').read_text())


def wait_for(predicate, seconds=35):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.05)
    raise TimeoutError('Active chest did not reach the requested native state')


def look_at(target, tag):
    x, y, z = position['s'], position['t'], position['u']
    tx, ty, tz = target
    client('look', tag, yaw=math.degrees(math.atan2(x - tx, tz - z)),
           pitch=-math.degrees(math.atan2(ty - y - 1.62, math.hypot(tx - x, tz - z))))


def captures(stage):
    global capture_sequence
    capture_sequence += 1
    tag = stage + '-' + str(capture_sequence)
    for locale in ['zh_cn', 'en_us']:
        client('chat', tag + '-' + locale + '-language', text='/zombies language ' + locale)
        look_at([center[0], base_y + 1.9, center[2]], tag + '-' + locale + '-look')
        time.sleep(.12)
        before = status()
        capture = client('screenshot', tag + '-' + locale)
        assert before['chest_stage'] == stage and status()['chest_stage'] == stage
        assert 'gui' not in capture
        records.append(dict(stage=stage, locale=locale, server=before, capture=capture))
        save()
        print(stage, locale, 'captured', flush=True)


if not args.existing:
    log_offset = log.stat().st_size
    client('connect', 'connect', port=59671)

    def joined():
        with log.open('rb') as stream:
            stream.seek(log_offset)
            return 'Joined prison_1.' in stream.read().decode('utf-8')

    wait_for(joined)
    client('close', 'close-menu')
    client('chat', 'start', text='/zombies start')
    wait_for(lambda: status()['flow'] == 'ROUND_ACTIVE')
    client('chat', 'regeneration', text='/zombies admin regeneration PrisonVisual')
    client('chat', 'pause', text='/zombies admin pause')
initial = status()
spatial = json.loads((ROOT / 'docs/implementation-kit/prison/data/spatial-adopted.json').read_text())
site = next(row for row in spatial['chest_sites'] if row['site_id'] == args.site)
base_y = site['position']['y']
center = [sum(block['position'][axis] + .5 for block in site['pair_blocks']) / 2 for axis in range(3)]
request = dict(id=run_id + '-fixture', chest=args.site, active_chest=args.site,
               fund=True, power=True, open_doors=False)
if args.backoff:
    stand = site['interaction_stand']
    dx, dz = stand[0] - center[0], stand[2] - center[2]
    distance = math.hypot(dx, dz)
    request['pose'] = [stand[0] + dx / distance * args.backoff, stand[1],
                       stand[2] + dz / distance * args.backoff]
temporary = host / 'visual-review-request.tmp'
temporary.write_text(json.dumps(request) + '\n')
temporary.replace(host / 'visual-review-request.json')
response_file = host / 'visual-review-response.json'
wait_for(lambda: response_file.exists() and json.loads(response_file.read_text()).get('id') == request['id'])
response = json.loads(response_file.read_text())
assert 'error' not in response, response
records.append(dict(fixture=request, initial=initial, response=response))
x, y, z = map(float, response['feet'].split(','))
wait_for(lambda: abs(client('state', 'fixture-position')['s'] - x) < .1)
position = client('state', 'fixture-settled')
assert abs(position['t'] - y) < .2 and abs(position['u'] - z) < .1
wait_for(lambda: status()['chest_site'] == args.site and status()['visual_gold'] == 100000)
client('slot', 'empty-hand', slot=8)
captures('IDLE')
trace = host / 'visual-native-input-events.jsonl'
trace_offset = trace.stat().st_size if trace.exists() else 0
look_at(center, 'purchase-look')
client('use', 'purchase')
wait_for(lambda: status()['chest_stage'] == 'ROLLING', 3)
assert status()['visual_gold'] == 99000
captures('ROLLING')
wait_for(lambda: status()['chest_stage'] == 'CLAIMABLE', 6)
captures('CLAIMABLE')
prize = status()['chest_prize']
deadline = status()['chest_deadline']
client('slot', 'claim-replacement-slot', slot=1)
look_at([center[0], base_y + 1.1, center[2]], 'claim-look')
client('use', 'claim')
wait_for(lambda: status()['chest_stage'] == 'IDLE', 3)
claimed = status()
assert claimed['commerce_tick'] < deadline
assert claimed['visual_gold'] == 99000
assert prize == claimed.get('visual_skill') or any(item['id'] == prize for item in claimed['visual_weapons'])
with trace.open('rb') as stream:
    stream.seek(trace_offset)
    events = [json.loads(line) for line in stream.read().decode('utf-8').splitlines()]
assert any(event.get('action') == 'RIGHT_CLICK_BLOCK' for event in events)
client('slot', 'claimed-empty-hand', slot=8)
captures('IDLE')
result = dict(status='passed', site=args.site, states=['IDLE', 'ROLLING', 'CLAIMABLE'],
              locales=['zh_cn', 'en_us'], claimed_prize=prize, gold_before=100000,
              gold_after=claimed['visual_gold'], claimed_before_deadline=True,
              events=events, claimed_state=claimed,
              fixture='Private active-site selection and revision update while idle, logical region unlock, funds, power, pause, regeneration and owned native transport. Physical doors remain intact. Timed roll, charge, prize and claim use production commerce and actual Mac client inputs.',
              original_site_exact_coordinates_verified=False, whole_match_verified=False)
(host / 'visual-active-chest-verification.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print(json.dumps(result, ensure_ascii=False), flush=True)

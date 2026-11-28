"""Inspect representative shop-state branches on the isolated native Mac client."""
from pathlib import Path
import argparse
import json
import math
import subprocess
import time

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
parser.add_argument('--existing', action='store_true')
parser.add_argument('--horizontal', action='store_true')
parser.add_argument('--kind', choices=['all', 'wall'], default='all')
args = parser.parse_args()
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
records = []


def client(action, identifier, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action, '--id', identifier]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    return json.loads(subprocess.check_output(command, text=True))


def wait_for(predicate, seconds=35):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.1)
    raise TimeoutError('Shop-state fixture did not reach its requested state')


status = host / 'visual-host-status.json'
if not args.existing:
    client('connect', args.host + '-states-connect', port=59671)
    wait_for(lambda: status.exists() and json.loads(status.read_text()).get('admitted_visual_clients', 0))
    client('close', args.host + '-states-close')
    client('chat', args.host + '-states-start', text='/zombies start')
    wait_for(lambda: json.loads(status.read_text())['flow'] == 'ROUND_ACTIVE')
    client('chat', args.host + '-states-regen', text='/zombies admin regeneration PrisonVisual')
    client('chat', args.host + '-states-pause', text='/zombies admin pause')
    time.sleep(3)

cases = [
    ('armor_leather_chest_and_boots', True, True, 0),
    ('armor_diamond_helmet', True, True, 0),
    ('weapon_rifle', True, True, 0),
    ('weapon_rifle', True, True, 1),
    ('weapon_rail_gun', True, True, 3),
    ('skill_deployable_turret', True, True, 0),
    ('perk_quick_fire', True, True, 1),
    ('perk_extra_health', True, False, 0),
    ('perk_extra_health', True, True, 1),
    ('perk_extra_health', True, True, 6),
    ('perk_extra_health', True, True, 7),
    ('power_switch', False, False, 0),
    ('perk_fast_revive', False, False, 0),
    ('ultimate_machine', False, False, 0),
    ('team_machine', False, False, 0),
]
data = ROOT / 'docs/implementation-kit/prison/data/holograms-adopted.json'
displays = {row['id']: row for row in json.loads(data.read_text())['entries']}
for locale in ['zh_cn', 'en_us']:
    client('chat', args.host + '-states-' + locale, text='/zombies language ' + locale)
    for index, (shop, power, owned, level) in enumerate(cases):
        if args.kind == 'wall' and not shop.startswith(('armor_', 'weapon_', 'skill_')):
            continue
        identifier = args.host + '-states-' + locale + '-' + str(index)
        attempts = []
        for backoff in [1.5, .75, 0]:
            request = dict(id=identifier + '-' + str(backoff), shop=shop, power=power,
                           owned=owned, level=level, backoff=backoff)
            temporary = host / 'visual-review-request.tmp'
            temporary.write_text(json.dumps(request) + '\n')
            temporary.replace(host / 'visual-review-request.json')
            response_file = host / 'visual-review-response.json'
            wait_for(lambda: response_file.exists() and json.loads(response_file.read_text()).get('id') == request['id'])
            response = json.loads(response_file.read_text())
            attempts.append(response)
            if 'error' not in response:
                break
        assert 'error' not in response, response
        time.sleep(.8)
        x, y, z = map(float, response['feet'].split(','))
        for attempt in range(60):
            position = client('state', identifier + '-position-' + str(attempt))['result']
            if abs(position['s'] - x) < .1 and abs(position['u'] - z) < .1 and abs(position['t'] - y) < 2:
                break
            time.sleep(.1)
        else:
            raise TimeoutError('Client did not receive fixture position for ' + shop)
        x, y, z = position['s'], position['t'], position['u']
        tx, ty, tz = displays[shop]['anchor']
        yaw = math.degrees(math.atan2(x - tx, tz - z))
        pitch = -math.degrees(math.atan2(ty + .65 - y - 1.62, math.hypot(tx - x, tz - z)))
        if args.horizontal:
            pitch = 0
        for attempt in range(8):
            client('look', identifier + '-look-' + str(attempt), yaw=yaw, pitch=pitch)
            client('close', identifier + '-close-' + str(attempt))
            time.sleep(.3)
            camera = client('state', identifier + '-camera-' + str(attempt))['result']
            if abs((camera['y'] - yaw + 180) % 360 - 180) < .1 and abs(camera['z'] - pitch) < .1:
                break
        else:
            raise TimeoutError('Client camera did not settle for ' + shop)
        capture = client('screenshot', identifier + '-screenshot')
        assert 'gui' not in capture['result'], capture
        assert abs((capture['result']['y'] - yaw + 180) % 360 - 180) < .1, capture
        assert abs(capture['result']['z'] - pitch) < .1, capture
        assert abs(capture['result']['t'] - camera['t']) < .2, capture
        records.append(dict(request=request, attempts=attempts, client_position=position,
                            camera=camera, horizontal_view=args.horizontal, capture=capture))
        (host / 'visual-shop-state-inputs.json').write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')
        print(locale, shop, 'power', power, 'owned', owned, 'level', level, flush=True)

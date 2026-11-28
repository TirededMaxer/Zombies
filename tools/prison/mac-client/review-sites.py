"""Drive the authorized isolated Mac client through measured display fixtures."""
from pathlib import Path
import argparse
import json
import math
import subprocess
import time

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
parser.add_argument('--kind', default='all')
parser.add_argument('--horizontal', action='store_true')
args = parser.parse_args()
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
status = host / 'visual-host-status.json'
records = []


def client(action, identifier, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action, '--id', identifier]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    response = json.loads(subprocess.check_output(command, text=True))
    assert 'error' not in response, response
    return response


def wait_for(predicate, seconds=30):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.1)
    raise TimeoutError('Visual fixture did not reach the requested state')


client('connect', args.host + '-connect', port=59671)
wait_for(lambda: status.exists() and json.loads(status.read_text()).get('admitted_visual_clients', 0))
client('close', args.host + '-close-menu')
client('chat', args.host + '-language', text='/zombies language zh_cn')
client('chat', args.host + '-start', text='/zombies start')
wait_for(lambda: json.loads(status.read_text())['flow'] == 'ROUND_ACTIVE')
client('chat', args.host + '-regeneration', text='/zombies admin regeneration PrisonVisual')
client('chat', args.host + '-pause', text='/zombies admin pause')
time.sleep(3)

data = ROOT / 'docs/implementation-kit/prison/data'
spatial = json.loads((data / 'spatial-adopted.json').read_text())
displays = {row['id']: row for row in json.loads((data / 'holograms-adopted.json').read_text())['entries']}
for shop in spatial['interactions']:
    if args.kind == 'wall' and shop['kind'] not in ('weapon', 'armor', 'skill'):
        continue
    if args.kind not in ('all', 'wall') and shop['kind'] != args.kind:
        continue
    identifier = args.host + '-' + shop['id']
    attempts = []
    for backoff in [1.5, .75, 0]:
        request = dict(id=identifier + '-' + str(backoff), shop=shop['id'], power=True, backoff=backoff)
        temporary = host / 'visual-review-request.tmp'
        temporary.write_text(json.dumps(request) + '\n')
        temporary.replace(host / 'visual-review-request.json')
        response_file = host / 'visual-review-response.json'
        wait_for(lambda: response_file.exists() and json.loads(response_file.read_text()).get('id') == request['id'])
        response = json.loads(response_file.read_text())
        attempts.append(response)
        if 'error' not in response:
            break
    record = dict(shop=shop['id'], attempts=attempts)
    records.append(record)
    if 'error' not in response:
        x, y, z = map(float, response['feet'].split(','))
        for attempt in range(60):
            position = client('state', identifier + '-position-' + str(attempt))['result']
            if abs(position['s'] - x) < .1 and abs(position['u'] - z) < .1 and abs(position['t'] - y) < 2:
                record['client_position'] = position
                x, y, z = position['s'], position['t'], position['u']
                break
            time.sleep(.1)
        else:
            raise TimeoutError('Client did not receive the display-fixture position for ' + shop['id'])
        tx, ty, tz = displays[shop['id']]['anchor']
        yaw = math.degrees(math.atan2(x - tx, tz - z))
        pitch = -math.degrees(math.atan2(ty + .65 - y - 1.62, math.hypot(tx - x, tz - z)))
        if args.horizontal:
            pitch = 0
        for attempt in range(8):
            client('look', identifier + '-look-' + str(attempt), yaw=yaw, pitch=pitch)
            client('close', identifier + '-close-menu-' + str(attempt))
            time.sleep(.3)
            camera = client('state', identifier + '-camera-' + str(attempt))['result']
            if abs((camera['y'] - yaw + 180) % 360 - 180) < .1 and abs(camera['z'] - pitch) < .1:
                record['camera'] = camera
                break
        else:
            raise TimeoutError('Client camera did not settle for ' + shop['id'])
        record['horizontal_view'] = args.horizontal
        record['capture'] = client('screenshot', identifier + '-screenshot')
        captured = record['capture']['result']
        assert abs((captured['y'] - yaw + 180) % 360 - 180) < .1, record
        assert abs(captured['z'] - pitch) < .1, record
    (host / 'visual-site-inputs.json').write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')
    print(shop['id'], 'captured' if 'capture' in record else response['error'], flush=True)

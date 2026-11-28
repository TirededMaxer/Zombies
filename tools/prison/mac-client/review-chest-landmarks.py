"""Capture source-aligned chest landmarks and the retired engineering site."""
from pathlib import Path
import argparse
import json
import math
import subprocess
import time

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
parser.add_argument('--start', action='store_true')
args = parser.parse_args()
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
records = []
cases = [
    ('cell_block_context', [90.5, 71, 1.5], [93.5, 73, 5.5]),
    ('cell_block_front', [91.5, 71, 6], [93.5, 72, 6]),
    ('retired_cell_block_site', [56, 71, -2.5], [56, 71.5, -.5]),
]
spatial = json.loads((ROOT / 'docs/implementation-kit/prison/data/spatial-adopted.json').read_text())
if any(site['site_id'] == 'chest_stockage' for site in spatial['chest_sites']):
    cases.append(('stockage_secret_wall', [100.5, 64, -17.5], [98.5, 65, -19.5]))


def client(action, identifier, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action, '--id', identifier]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    response = json.loads(subprocess.check_output(command, text=True))
    assert 'error' not in response, response
    return response['result']


if args.start:
    log = ROOT / 'build/prison/mac-client-1.8.9/logs/latest.log'
    offset = log.stat().st_size
    client('connect', args.host + '-landmarks-connect', port=59671)
    deadline = time.monotonic() + 35
    while time.monotonic() < deadline:
        with log.open('rb') as stream:
            stream.seek(offset)
            joined = 'Joined prison_1.' in stream.read().decode('utf-8')
        if joined:
            break
        time.sleep(.1)
    else:
        raise TimeoutError('Current client connection did not enter the room')
    client('close', args.host + '-landmarks-close')
    client('chat', args.host + '-landmarks-start', text='/zombies start')
    deadline = time.monotonic() + 35
    while time.monotonic() < deadline:
        status = json.loads((host / 'visual-host-status.json').read_text())
        if status['flow'] == 'ROUND_ACTIVE':
            records.append(dict(initial_before_display_fixtures=status))
            break
        time.sleep(.1)
    else:
        raise TimeoutError('Chest landmark room did not start')
    client('chat', args.host + '-landmarks-regeneration', text='/zombies admin regeneration PrisonVisual')
    client('chat', args.host + '-landmarks-pause', text='/zombies admin pause')

client('chat', args.host + '-landmarks-locale', text='/zombies language en_us')
client('slot', args.host + '-landmarks-empty-hand', slot=8)
for name, pose, target in cases:
    identifier = args.host + '-landmarks-' + name
    request = dict(id=identifier, pose=pose, power=True, open_doors=False)
    temporary = host / 'visual-review-request.tmp'
    temporary.write_text(json.dumps(request) + '\n')
    temporary.replace(host / 'visual-review-request.json')
    response_file = host / 'visual-review-response.json'
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        if response_file.exists() and json.loads(response_file.read_text()).get('id') == identifier:
            break
        time.sleep(.1)
    else:
        raise TimeoutError('Chest landmark position was not acknowledged')
    response = json.loads(response_file.read_text())
    assert 'error' not in response, response
    x, y, z = map(float, response['feet'].split(','))
    time.sleep(.8)
    feet = client('state', identifier + '-position')
    assert abs(feet['s'] - x) < .1 and abs(feet['t'] - y) < .2 and abs(feet['u'] - z) < .1, feet
    tx, ty, tz = target
    yaw = math.degrees(math.atan2(x - tx, tz - z))
    pitch = -math.degrees(math.atan2(ty - y - 1.62, math.hypot(tx - x, tz - z)))
    for attempt in range(8):
        client('look', identifier + '-look-' + str(attempt), yaw=yaw, pitch=pitch)
        client('close', identifier + '-close-' + str(attempt))
        time.sleep(.3)
        camera = client('state', identifier + '-camera-' + str(attempt))
        if abs((camera['y'] - yaw + 180) % 360 - 180) < .1 and abs(camera['z'] - pitch) < .1:
            break
    else:
        raise TimeoutError('Chest landmark camera did not settle')
    capture = client('screenshot', identifier + '-screenshot')
    assert 'gui' not in capture, capture
    records.append(dict(name=name, fixture=request, response=response, camera=camera, capture=capture))
    (host / 'visual-chest-landmark-inputs.json').write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')
    print(name, 'captured', flush=True)

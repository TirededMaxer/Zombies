"""Run real Mac click/shot/reload checks across three coexisting production rooms."""
from pathlib import Path
import argparse
import json
import subprocess
import time
import uuid

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host', required=True)
args = parser.parse_args()
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
log = ROOT / 'build/prison/mac-client-1.8.9/logs/latest.log'
output = host / 'visual-three-map-inputs.json'
records = []
run_id = args.host + '-three-maps-' + uuid.uuid4().hex[:8]
rooms = [('dead_end_1', 'dead_end_v1'), ('bad_blood_1', 'bad_blood_v1'), ('prison_1', 'prison_v1')]


def save():
    output.write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')


def status():
    return json.loads((host / 'visual-host-status.json').read_text())


def wait_for(predicate, seconds=60):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.1)
    raise TimeoutError('Three-map native input review did not reach its requested state')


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


def joined_after(offset, room):
    with log.open('rb') as stream:
        stream.seek(offset)
        return 'Joined ' + room + '.' in stream.read().decode('utf-8')


wait_for(lambda: (host / 'visual-host-status.json').exists(), 120)
wait_for(lambda: len(status()['rooms']) == 3 and all(row['ready'] for row in status()['rooms']), 120)
before = status()
assert {row['profile'] for row in before['rooms']} == {profile for _, profile in rooms}, before
assert len({row['world'] for row in before['rooms']}) == 3, before
assert len({row['match'] for row in before['rooms']}) == 3, before
records.append(dict(three_ready_rooms_before_admission=before))
save()
offset = log.stat().st_size
client('connect', 'connect', port=59671)

for index, (room, profile) in enumerate(rooms):
    if index:
        pause = host / 'visual-admission-paused.flag'
        pause.touch()
        client('chat', room + '-leave-previous', text='/zombies leave')
        time.sleep(1)
        offset = log.stat().st_size
        temporary = host / 'visual-room.tmp'
        temporary.write_text(room + '\n')
        temporary.replace(host / 'visual-room.txt')
        pause.unlink()
    wait_for(lambda: status().get('room_id') == room and joined_after(offset, room))
    client('close', room + '-close')
    client('chat', room + '-start', text='/zombies start')
    wait_for(lambda: status().get('room_id') == room and status()['flow'] == 'ROUND_ACTIVE')
    wait_for(lambda: len(status().get('visual_weapons', [])) == 2)
    initial = status()
    assert initial['profile_id'] == profile, initial
    assert initial['visual_gold'] == 0, initial
    assert {item['id'] for item in initial['visual_weapons']} == {'knife', 'pistol'}, initial
    assert 'visual_skill' not in initial, initial
    assert sum(row.get('visual_roster_member', False) for row in initial['rooms']) == 1, initial
    records.append(dict(room=room, initial_before_fixtures=initial))
    save()
    client('chat', room + '-regeneration', text='/zombies admin regeneration PrisonVisual')
    client('chat', room + '-pause', text='/zombies admin pause')
    time.sleep(1)
    capture = client('screenshot', room + '-active')
    records.append(dict(room=room, active_screenshot=capture))
    save()
    result = subprocess.run(['python3', str(Path(__file__).with_name('verify-clicks.py')),
                             '--host', args.host], capture_output=True, text=True)
    (host / (room + '-click-driver.log')).write_text(result.stdout + result.stderr)
    raw = host / 'visual-click-verification.json'
    copied = host / (room + '-click-verification.json')
    copied.write_bytes(raw.read_bytes())
    records.append(dict(room=room, click_driver_exit=result.returncode,
                        click_records=str(copied.relative_to(ROOT))))
    save()
    assert result.returncode == 0, result.stdout + result.stderr
    clicks = json.loads(copied.read_text())
    assert clicks[-1]['status'] == 'passed' and clicks[-1]['profile_id'] == profile, clicks[-1]
    native_events = [event for row in clicks for event in row.get('events', [])]
    assert native_events and all(event['world'] == initial['managed_world'] for event in native_events)
    records.append(dict(room=room, passed=True, after_clicks=status()))
    save()
    print(room, 'native clicks, prize, shot and reload passed', flush=True)

(host / 'visual-admission-paused.flag').touch()
client('chat', 'leave-final', text='/zombies leave')
records.append(dict(status='passed', maps=3, real_native_input_regressions=3,
                    clean_loadout_and_wallet_after_each_admission=True,
                    three_distinct_ready_worlds=True,
                    fixture='Private three-room config, explicit funds/power/region opening, Rifle, pause and regeneration.'))
save()
print('Three-map native input and sequential admission checks passed')

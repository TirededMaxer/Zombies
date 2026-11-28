"""Review native Prison recipe progress, crafting inputs and part displays."""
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
parser.add_argument('--existing', action='store_true')
parser.add_argument('--part-views', nargs='+', help='Inspect uncollected parts after native tracker settling')
parser.add_argument('--part-render-offsets', nargs='+', type=float, default=[0])
parser.add_argument('--part-backoff', type=float, default=0)
parser.add_argument('--collect-part-views', action='store_true')
parser.add_argument('--recipes', nargs='+', default=['yellow_key_pass'],
                    choices=['green_key_pass', 'yellow_key_pass', 'red_key_pass',
                             'black_key_pass', 'deployable_turret', 'the_baller'])
args = parser.parse_args()
assert not args.collect_part_views or args.part_views and args.part_render_offsets == [0]
assert args.host.startswith('native-visual-macos-') and args.host.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.host
run_id = args.host + '-craft-' + uuid.uuid4().hex[:8]
records = []
output = host / 'visual-crafting-inputs.json'
if args.part_views:
    output = host / ('visual-part-views-' + run_id + '.json')


def save():
    output.write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n')


def client(action, tag, **parameters):
    command = ['python3', str(Path(__file__).with_name('request.py')), action, '--id', run_id + '-' + tag]
    for key, value in parameters.items():
        command.extend(['--' + key.replace('_', '-'), str(value)])
    response = json.loads(subprocess.check_output(command, text=True))
    assert 'error' not in response, response
    records.append(response)
    save()
    return response['result']


def status():
    return json.loads((host / 'visual-host-status.json').read_text())


def wait_for(predicate, seconds=20):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(.1)
    raise TimeoutError('Native crafting review did not reach its expected state')


def fixture(tag, **parameters):
    client('close', tag + '-close')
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
    for attempt in range(30):
        position = client('state', tag + '-position-' + str(attempt))
        if abs(position['s'] - x) < .1 and abs(position['t'] - y) < .2 and abs(position['u'] - z) < .1:
            return position, response
        time.sleep(.1)
    raise TimeoutError('Native transport did not settle')


def look(position, target, tag):
    x, y, z = position['s'], position['t'], position['u']
    tx, ty, tz = target
    client('look', tag, yaw=math.degrees(math.atan2(x - tx, tz - z)),
           pitch=-math.degrees(math.atan2(ty - y - 1.62, math.hypot(tx - x, tz - z))))
    time.sleep(.2)


def slot_coordinates(gui, slot):
    left = (gui['guiWidth'] - 176) // 2
    top = (gui['guiHeight'] - 168) // 2
    return left + 8 + slot % 9 * 18 + 8, top + 18 + slot // 9 * 18 + 8


def open_menu(stage, locale):
    position, response = fixture(stage + '-' + locale + '-table', table='workbench_29')
    client('chat', stage + '-' + locale + '-locale', text='/zombies language ' + locale)
    client('slot', stage + '-' + locale + '-empty-hand', slot=8)
    look(position, [110.5, 72.5, 6.5], stage + '-' + locale + '-table-look')
    client('use', stage + '-' + locale + '-open')
    wait_for(lambda: client('state', stage + '-' + locale + '-menu-wait').get('gui') is not None, 5)
    return client('state', stage + '-' + locale + '-menu')


def inspect_menu(stage, selected_recipe, all_recipes=False):
    for locale in ['zh_cn', 'en_us']:
        gui = open_menu(stage, locale)
        for recipe, slot in (recipe_slots.items() if all_recipes else [(selected_recipe, recipe_slots[selected_recipe])]):
            x, y = slot_coordinates(gui, slot)
            capture = client('hover', stage + '-' + locale + '-' + recipe, x=x, y=y)
            records.append(dict(stage=stage, locale=locale, recipe=recipe,
                                server=status(), capture=capture))
            save()
            print(stage, locale, recipe, 'captured', flush=True)
        client('close', stage + '-' + locale + '-close')


if not args.existing:
    log = ROOT / 'build/prison/mac-client-1.8.9/logs/latest.log'
    offset = log.stat().st_size
    client('connect', 'connect', port=59671)
    def joined():
        with log.open('rb') as stream:
            stream.seek(offset)
            return 'Joined prison_1.' in stream.read().decode('utf-8')
    wait_for(joined, 35)
    client('close', 'close-selector')
    client('chat', 'start', text='/zombies start')
    wait_for(lambda: status()['flow'] == 'ROUND_ACTIVE', 35)
    client('chat', 'regeneration', text='/zombies admin regeneration PrisonVisual')
    client('chat', 'pause', text='/zombies admin pause')
initial = status()
if not args.existing:
    assert not initial['collected_parts'] and not initial['unlocked_recipes'], initial
    assert initial['visual_gold'] == 0
if args.part_views:
    expected_parts = set(initial['collected_parts'])
    expected_gold = initial['visual_gold']
    for part in args.part_views:
        for offset in args.part_render_offsets:
            tag = 'settled-part-' + part + '-offset-' + str(offset).replace('.', '_')
            position, response = fixture(tag, part=part, part_render_y_offset=offset,
                                         part_backoff=args.part_backoff)
            client('slot', tag + '-empty-hand', slot=8)
            look(position, response['part_target'], tag + '-look')
            # Teleport acknowledgement can precede the native entity tracker's spawn update.
            time.sleep(2.5)
            capture = client('screenshot', tag + '-model')
            records.append(dict(part=part, fixture=response, server=status(), capture=capture,
                                settle_seconds=2.5, pickup_attempted=False))
            save()
            print(part, offset, 'settled capture', flush=True)
        if args.collect_part_views:
            assert part not in expected_parts
            client('use', 'settled-part-' + part + '-collect')
            wait_for(lambda: part in status()['collected_parts'], 5)
            expected_parts.add(part)
            expected_gold += 100
            assert set(status()['collected_parts']) == expected_parts
            assert status()['visual_gold'] == expected_gold
            records.append(dict(actual_part_collected=part, server=status()))
            save()
    assert set(status()['collected_parts']) == expected_parts
    assert status()['visual_gold'] == expected_gold
    (host / ('visual-part-views-result-' + run_id + '.json')).write_text(json.dumps(dict(
        status='passed', parts_collected=status()['collected_parts'], gold=expected_gold,
        native_pickups=args.collect_part_views, render_offsets=args.part_render_offsets,
        backoff=args.part_backoff, fixture='Private opened regions/doors, power, pause, regeneration and safe native transport.',
        part_positions_original_certified=False), indent=2) + '\n')
    raise SystemExit(0)
recipe_slots = {'yellow_key_pass': 11, 'red_key_pass': 12, 'black_key_pass': 13, 'deployable_turret': 14}
content = json.loads((ROOT / 'src/main/resources/profiles/prison_v1/data/prison-buildables.json').read_text())
definitions = {recipe['id']: recipe for recipe in content['recipes']}
expected_gold = initial['visual_gold']
completed = []
for recipe in args.recipes:
    definition = definitions[recipe]
    automatic = definition['automatic']
    assert recipe not in status()['unlocked_recipes'], recipe
    if not automatic:
        inspect_menu(recipe + '-missing', recipe, all_recipes=not args.existing)
        gui = open_menu(recipe + '-missing-click', 'en_us')
        x, y = slot_coordinates(gui, recipe_slots[recipe])
        before_unlocks = status()['unlocked_recipes']
        client('gui_click', recipe + '-missing-click', x=x, y=y)
        time.sleep(.6)
        assert status()['visual_gold'] == expected_gold and status()['unlocked_recipes'] == before_unlocks
        client('close', recipe + '-missing-click-close')
    for index, part in enumerate(definition['parts']):
        assert part not in status()['collected_parts'], part
        position, response = fixture('part-' + part, part=part)
        client('slot', 'part-' + part + '-empty-hand', slot=8)
        look(position, response['part_target'], 'part-' + part + '-look')
        capture = client('screenshot', 'part-' + part + '-model')
        records.append(dict(part=part, fixture=response, server_before=status(), capture=capture))
        client('use', 'part-' + part + '-collect')
        wait_for(lambda: part in status()['collected_parts'], 5)
        expected_gold += 100
        assert status()['visual_gold'] == expected_gold, status()
        if not automatic:
            assert recipe not in status()['unlocked_recipes']
        records.append(dict(actual_part_collected=part, server=status()))
        save()
        if index == 0 and not automatic:
            inspect_menu(recipe + '-partial', recipe)
    if automatic:
        wait_for(lambda: recipe in status()['unlocked_recipes'], 5)
    else:
        inspect_menu(recipe + '-ready', recipe)
        gui = open_menu(recipe + '-craft-commit', 'en_us')
        x, y = slot_coordinates(gui, recipe_slots[recipe])
        client('gui_click', recipe + '-craft-commit', x=x, y=y)
        wait_for(lambda: recipe in status()['unlocked_recipes'], 5)
        assert status()['visual_gold'] == expected_gold
        client('close', recipe + '-craft-commit-close')
        inspect_menu(recipe + '-crafted', recipe)
    completed.append(dict(recipe=recipe, automatic=automatic, server=status()))
# Close button uses the same actual inventory click path as the recipe.
gui = open_menu('close-button', 'en_us')
x, y = slot_coordinates(gui, 22)
client('gui_click', 'close-button-click', x=x, y=y)
wait_for(lambda: client('state', 'close-button-state').get('gui') is None, 3)
result = dict(status='passed', requested_recipes=args.recipes, completed=completed,
              parts=status()['collected_parts'], unlocked=status()['unlocked_recipes'],
              gold_before=initial['visual_gold'], gold_after=expected_gold,
              parts_collected_by_native_inputs=True, manual_crafts_committed_by_native_inventory_click=True,
              missing_click_preserved_wallet_and_unlocks=True, close_button=True,
              fixture='Private opened regions/doors, power, pause, regeneration and safe native transport. No parts, keys, recipes or gold granted. Pickups and manual crafting use actual Mac client inputs and production guards. Current menu layout and adopted part models retain their source-certification scope.',
              original_menu_layout_certified=False, whole_match_verified=False)
(host / 'visual-crafting-verification.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print(json.dumps(result, ensure_ascii=False), flush=True)

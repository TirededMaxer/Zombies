"""Build a source-linked Prison layout worklist, keeping unknown physical coordinates empty.

Run with the bundled lxml Python runtime after extract-wiki.py. This is research
input for the actual Prison world/Profile, never a renamed legacy-map profile.
"""
from collections import Counter, defaultdict
from pathlib import Path
import hashlib
import json
import re
from lxml import html

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'docs/research/prison/sources/jp-wiki-prison.html'
OUT = ROOT / 'docs/research/prison/extracted/prison-map-content-candidates.json'
WIKI = 'https://w.atwiki.jp/hypixeljp/pages/225.html'

REGIONS = {
    'Cell Block(独房棟)': 'cell_block', 'Corridors': 'corridors',
    "Visitor's Room": 'visitors_room', 'Cafeteria': 'cafeteria',
    'Kichen(厨房)': 'kitchen', 'Shower Room': 'shower_room',
    'Library(図書館)': 'library', 'Monitor Room': 'monitor_room',
    'Medical Bay': 'medical_bay', 'Yard': 'yard', 'The Courts': 'the_courts',
    'Alleyway': 'alleyway', 'Basement Corridor': 'basement_corridor',
    'Stockage': 'stockage', 'The Deep': 'the_deep', 'Boiler Room': 'boiler_room',
    "Guard's Gunroom": 'guards_gunroom', "Guard's Quarters": 'guards_quarters',
    'Isoration': 'isolation', 'Offices': 'offices',
    "Head Manager's Office": 'head_managers_office',
}
ITEMS = {
    'Fast Revive': ('perk', 'fast_revive'), 'Rifle': ('weapon', 'rifle'),
    'Shotgun': ('weapon', 'shotgun'), 'Sniper': ('weapon', 'sniper'),
    'Quick Fire': ('perk', 'quick_fire'), 'Flame Bullet': ('perk', 'flame_bullets'),
    'Frozen Bullet': ('perk', 'frozen_bullets'), 'Extra weapon': ('perk', 'extra_weapon'),
    'Extra Health': ('perk', 'extra_health'),
    'Mega Critical Bullets': ('perk', 'mega_critical_bullets'),
    'Golden Bullets': ('perk', 'golden_bullets'),
    'Rocket Launcher': ('weapon', 'rocket_launcher'),
    'Double Barrel Shotgun': ('weapon', 'double_barrel_shotgun'),
    'The Baller': ('weapon', 'the_baller'), 'Nail Gun': ('weapon', 'nail_gun'),
    'Rail Gun': ('weapon', 'rail_gun'), 'Black Hole Gun': ('weapon', 'black_hole_gun'),
    'Telepoter': ('teleporter', 'teleporter'), 'Ultimate': ('machine', 'ultimate_machine'),
    'Team Machine': ('machine', 'team_machine'), 'Power Switch': ('machine', 'power_switch'),
    'The Boiler': ('machine', 'boiler'), 'The Helicopter': ('machine', 'helicopter'),
    'Deployable Turret': ('skill', 'deployable_turret'),
}
PARTS = {
    'Green Key Pass': 'green_key_pass', 'Faded Yellow Key Pass': 'faded_yellow_key_pass',
    'Yellow Ink': 'yellow_ink', 'Sharpened "Tool"': 'sharpened_tool',
    'Key Blueprint': 'key_pass_blueprint', 'Old Key Printer': 'old_key_pass_printer',
    'Red Ink': 'red_ink', 'Broken Key Pass': 'broken_key_pass',
    'NFC Chip': 'nfc_chip', 'Black Key Pass Fragment': 'black_key_pass_fragment',
    'Prison-Grade Key Pass Glue': 'prison_grade_key_pass_glue',
    'Turret Base': 'turret_base', 'Turret Zombie Sensor': 'turret_zombie_sensor',
    'Turret Muzzle': 'turret_muzzle', 'Turret Head': 'turret_head',
    'Orange Basketball': 'orange_basketball', 'Striped Basketball': 'striped_basketball',
    'Basketball-Flavored Basketball': 'basketball_flavored_basketball',
    'Basketball(バスケットボール)': 'basketball',
}


def text(node):
    return ' '.join(node.text_content().split())


def product(name):
    if name in ITEMS:
        kind, item = ITEMS[name]
        return {'kind': kind, 'item_id': item}
    for prefix, quality in [('革防具', 'LEATHER'), ('チェーン防具', 'CHAINMAIL'),
                            ('チェーン', 'CHAINMAIL'), ('鉄防具', 'IRON')]:
        if name.startswith(prefix):
            pair = name[len(prefix):].strip()
            assert pair in ('C&B', 'H&L'), name
            part = 'CHEST_AND_BOOTS' if pair == 'C&B' else 'HELMET_AND_LEGGINGS'
            return {'kind': 'armor', 'quality': quality, 'part': part,
                    'item_id': (quality + '_' + part).lower()}
    for suffix, part in [('ブーツ', 'BOOTS'), ('ヘルメット', 'HELMET'),
                         ('レギンス', 'LEGGINGS'), ('チェストプレート', 'CHESTPLATE')]:
        if name == 'ダイヤモンドの' + suffix:
            return {'kind': 'armor', 'quality': 'DIAMOND', 'part': part,
                    'item_id': 'diamond_' + part.lower()}
    raise ValueError('Unmapped Prison product: ' + name)


document = html.fromstring(SOURCE.read_text())
shops, parts, regions = [], defaultdict(list), {}
for index, table in enumerate(document.xpath('//table[not(.//table)]')):
    previous_section = table.xpath('preceding::h3[1]')
    if not previous_section or text(previous_section[0]) != 'Map(Prison)':
        continue
    heading = text(table.xpath('preceding::h4[1]')[0])
    region = REGIONS[heading]
    regions[region] = {'id': region, 'heading_as_stated': heading}
    rows = [[text(c) for c in tr.xpath('./th|./td')]
            for tr in table.xpath('./tr|./tbody/tr')]
    mode = None
    for row in rows:
        if row[:2] == ['買えるもの', '種類']:
            mode = 'shop'
            continue
        if row[:2] == ['パーツ', '完成品']:
            mode = 'part'
            continue
        if len(row) != 4 or mode is None:
            continue
        if mode == 'part':
            part = PARTS[row[0]]
            parts[part].append({'region_id': region, 'appearance_as_stated': row[2],
                                'location_as_stated': row[3], 'raw': row,
                                'source_table': index, 'physical_candidates': None})
            continue
        entry = product(row[0])
        number = re.fullmatch(r'(\d+)(?:Gold)?', row[2])
        entry.update({'id': region + '/' + entry['item_id'], 'region_id': region,
                      'price_gold': int(number[1]) if number else None,
                      'price_as_stated': row[2], 'location_as_stated': row[3],
                      'physical_position': None, 'source_table': index, 'raw': row})
        if entry['item_id'] in ('the_baller', 'deployable_turret'):
            entry['required_buildable'] = entry['item_id']
        shops.append(entry)

# JP omits this row. KR names the region, and the retained original film shows the machine and price.
shops.append(dict(kind='perk',item_id='speed',id='corridors/speed',region_id='corridors',
    price_gold=500,price_as_stated='500金币',location_as_stated='White wool/anvil machine beside the corridor closet',
    physical_position=None,source_table=None,raw=['迅捷','500金币'],
    source_video='docs/research/prison/video/normal-playthrough-original.mp4',source_seconds=2466))

tables = json.loads((OUT.parent / 'jp-prison-tables.json').read_text())['tables']
health = next(t for t in tables if t and t[0] == ['回数', '必要Gold'])
helicopter = next(t for t in tables if t and t[0] == ['難易度', '必要Gold'])
for shop in shops:
    if shop['item_id'] == 'extra_health':
        shop['level_prices_gold'] = [int(r[1]) for r in health[1:]]
    elif shop['item_id'] == 'helicopter':
        shop['difficulty_prices_gold'] = {r[0].lower(): int(r[1]) for r in helicopter[1:]}

buildables = json.loads((ROOT / 'src/main/resources/profiles/prison_v1/data/prison-buildables.json').read_text())
assert set(parts) == {p['id'] for p in buildables['parts']}, 'Missing/unknown part identity'
for part in buildables['parts']:
    assert {site['region_id'] for site in parts[part['id']]} == set(part['regions']), part['id']
assert len({s['id'] for s in shops}) == len(shops), 'Duplicate physical shop identity'
shotgun = [s for s in shops if s['item_id'] == 'shotgun']
assert {s['region_id'] for s in shotgun} == {'corridors', 'shower_room'}
assert all(s['price_gold'] == 500 for s in shotgun)
teleporters = [s['region_id'] for s in shops if s['kind'] == 'teleporter']
assert len(teleporters) == 6

result = {
    'status': 'source_candidates_not_runtime_profile', 'profileId': 'prison_v1',
    'source_url': WIKI, 'source_file': str(SOURCE.relative_to(ROOT)),
    'sha256': hashlib.sha256(SOURCE.read_bytes()).hexdigest(),
    'regions': list(regions.values()), 'shops': shops, 'parts': dict(parts),
    'issues': [
        {'kind': 'omitted_shop_in_jp_region_table', 'item_id': 'speed',
         'region_id': 'corridors', 'source': 'KR Prison region overview explicitly lists 신속',
         'note': 'Resolved by original film at2466s showing迅捷500金币 on the retained white wool/anvil machine. Separate source row and native binding are included.'},
        {'kind': 'price_source_conflict', 'item_id': 'rifle',
         'note': 'JP Prison table 500; Fandom page 400. Retained as a candidate pending wall image.'},
        {'kind': 'price_source_conflict', 'item_id': 'rocket_launcher',
         'note': 'JP Prison region table 900; same Wiki general weapon table 800.'},
        {'kind': 'secret_condition_unresolved', 'item_id': 'black_hole_gun',
         'note': 'Physical teleporters: six. Tutorial 5/5 overlay is not a proven unlock counter.'},
    ],
    'scope': 'Region/item/location-hint inventory only. No door coordinates, window spawn feet, buildable sites or hologram anchors are inferred from hints.',
}
OUT.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print(json.dumps({'regions': len(regions), 'shop_rows': len(shops),
                  'kinds': dict(Counter(s['kind'] for s in shops)),
                  'part_ids': len(parts), 'teleporter_regions': teleporters,
                  'issues': len(result['issues'])}, ensure_ascii=False))

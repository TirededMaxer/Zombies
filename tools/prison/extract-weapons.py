"""Retain Prison weapon/skill rows with explicit map availability and source conflicts.

The output deliberately keeps stat expressions, merged cells and footnotes rather
than deciding ambiguous damage, pellet counts or currency rounding for the engine.
"""
from pathlib import Path
import hashlib
import json
import re
from lxml import html

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'docs/research/prison/sources/kr-weapons.html'
OUT = ROOT / 'docs/research/prison/extracted/kr-weapons-and-skills-candidates.json'
IDS = {
    '5.1.1.': 'knife', '5.1.2.': 'the_puncher', '5.1.3.': 'the_baller',
    '5.2.1.': 'pistol', '5.2.2.': 'shotgun', '5.2.3.': 'rifle',
    '5.2.4.': 'sniper', '5.2.5.': 'rocket_launcher', '5.2.6.': 'nail_gun',
    '5.2.7.': 'rail_gun', '5.2.8.': 'black_hole_gun', '5.2.9.': 'flamethrower',
    '5.2.10.': 'blow_dart', '5.2.11.': 'elder_gun', '5.2.12.': 'zombie_soaker',
    '5.2.13.': 'zombie_zapper', '5.2.14.': 'gold_digger', '5.2.15.': 'rainbow_rifle',
    '5.2.16.': 'double_barrel_shotgun', '5.3.1.': 'heal',
    '5.3.2.': 'lightning_rod', '5.3.3.': 'deployable_turret',
}


def text(node):
    return ' '.join(node.text_content().split())


def grid(table):
    pending, result = {}, []
    for tr in table.xpath('./tr|./tbody/tr|./thead/tr'):
        row, after = {}, {}
        for col, (remaining, value) in pending.items():
            row[col] = value
            if remaining > 1:
                after[col] = (remaining - 1, value)
        col = 0
        for cell in tr.xpath('./th|./td'):
            while col in row:
                col += 1
            value = text(cell)
            width, height = int(cell.get('colspan', 1)), int(cell.get('rowspan', 1))
            for offset in range(width):
                row[col + offset] = value
                if height > 1:
                    after[col + offset] = (height - 1, value)
            col += width
        result.append([row.get(i, '') for i in range(max(row, default=-1) + 1)])
        pending = after
    return result


document = html.fromstring(SOURCE.read_text())
sections = {}
for table in document.xpath('//table[not(.//table)]'):
    heading = table.xpath('preceding::h4[1]')
    if not heading:
        continue
    title = text(heading[0])
    number = title.split()[0]
    if number not in IDS:
        continue
    rows = grid(table)
    if not any(row and row[0] == '분류' for row in rows):
        continue
    item = IDS[number]
    assert item not in sections, 'Duplicate weapon main table: ' + item
    stat_rows, acquisition = {}, {}
    levels = None
    in_classification = False
    for row in rows:
        if row and row[0].endswith('목록'):
            levels = row[1:]
            continue
        if row and row[0] == '분류':
            in_classification = True
            continue
        if in_classification:
            if len(row) > 1:
                acquisition[row[0]] = row[1]
        elif levels and len(row) == len(levels) + 1:
            stat_rows[row[0]] = row[1:]
    prison = [value for key, value in acquisition.items()
              if key == '모든 맵'
              or any(part.strip() in ('Prison', 'PR') for part in key.split('/'))]
    assert len(prison) == 1, (item, acquisition)
    available = '미등장' not in prison[0]
    section_nodes = []
    for sibling in heading[0].itersiblings():
        if sibling.tag in ('h2', 'h3', 'h4'):
            break
        section_nodes.append(text(sibling))
    sections[item] = {
        'id': item, 'heading_as_stated': title,
        'levels_as_stated': levels, 'stat_rows_as_stated': stat_rows,
        'prison_available': available, 'prison_acquisition_as_stated': prison[0],
        'classification_as_stated': acquisition, 'raw_rows': rows,
        'description_as_stated': ' '.join(section_nodes),
    }
assert len(sections) == 22, len(sections)
included = [value for value in sections.values() if value['prison_available']]
excluded = [key for key, value in sections.items() if not value['prison_available']]
assert set(excluded) == {'blow_dart', 'elder_gun', 'zombie_soaker', 'rainbow_rifle'}
assert len(included) == 18
for skill in ('heal', 'lightning_rod'):
    assert '행운의 상자' in sections[skill]['prison_acquisition_as_stated']
footnotes = {}
for node in document.xpath('//*[@id]'):
    identity = node.get('id')
    if identity.startswith('fn-'):
        footnotes[identity] = text(node.getparent())
result = {
    'status': 'source_candidates_not_runtime_profile',
    'source_url': 'https://www.namu.moe/w/%ED%95%98%EC%9D%B4%ED%94%BD%EC%85%80/Zombies/%EB%AC%B4%EA%B8%B0',
    'source_file': str(SOURCE.relative_to(ROOT)),
    'sha256': hashlib.sha256(SOURCE.read_bytes()).hexdigest(),
    'prison_items': included, 'excluded_from_prison': excluded, 'footnotes': footnotes,
    'conflicts': [
        {'id': 'double_barrel_shotgun', 'field': 'pellets', 'jp': 9, 'kr': 10},
        {'id': 'double_barrel_shotgun', 'field': 'base_total_ammo', 'jp': 30, 'kr': 20,
         'note': 'JP own upgrade-I row says 20->30, conflicting with its base row.'},
        {'id': 'the_baller', 'field': 'damage', 'jp': '3.0', 'kr': '4(6)',
         'note': 'Do not interpret the parentheses as an upgrade without source evidence.'},
        {'id': 'nail_gun', 'field': 'headshot_gold', 'jp': '3(4)', 'kr': '3(5)'},
    ],
    'integration_requirements': [
        'Keep Heal and Lightning Rod as skill prizes, not guns; skill slot is hotbar index 4.',
        'Prison has fifteen weapons plus three skills in this source, not a copy of the old thirteen-weapon definition.',
        'Rail Gun source gold is 5(10); existing global 1.5x gold cannot represent that pair. Verify and bind an explicit per-weapon reward rule.',
        'The source does not establish every projectile range, spread, damage falloff, armor rule or native model.',
    ],
}
OUT.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print(json.dumps({'prison_items': len(included), 'excluded': excluded,
                  'footnotes': len(footnotes), 'conflicts': len(result['conflicts'])}, ensure_ascii=False))

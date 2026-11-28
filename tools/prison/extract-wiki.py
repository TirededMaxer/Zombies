"""Extract retained Prison sources without promoting ambiguous rows to runtime data.

Run with the bundled Python runtime (lxml). Inputs are browser-read public Wiki
sections; raw text, rowspans, source hashes and count conflicts remain inspectable.
"""
from pathlib import Path
import hashlib
import json
import re
from lxml import html

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'docs/research/prison/sources'
OUT = ROOT / 'docs/research/prison/extracted'
OUT.mkdir(parents=True, exist_ok=True)


def text(node):
    return ' '.join(node.text_content().split())


def write(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


def grid(table):
    """Expand real HTML row/col spans; nested folding tables are not data rows."""
    pending = {}
    result = []
    for tr in table.xpath('./tr|./tbody/tr|./thead/tr'):
        row = {}
        next_pending = {}
        for col, (remaining, value) in pending.items():
            row[col] = value
            if remaining > 1:
                next_pending[col] = (remaining - 1, value)
        col = 0
        for cell in tr.xpath('./th|./td'):
            while col in row:
                col += 1
            value = text(cell)
            for offset in range(int(cell.get('colspan', 1))):
                row[col + offset] = value
                remaining = int(cell.get('rowspan', 1)) - 1
                if remaining:
                    next_pending[col + offset] = (remaining, value)
            col += int(cell.get('colspan', 1))
        result.append([row.get(i, '') for i in range(max(row, default=-1) + 1)])
        pending = next_pending
    return result


sections = {}
for name in ['prison', 'weapons', 'perks', 'skills']:
    path = SOURCE / ('jp-wiki-' + name + '.html')
    document = html.fromstring(path.read_text(encoding='utf-8'))
    sections[name] = document
    write('jp-' + name + '-tables.json', {
        'source_url': 'https://w.atwiki.jp/hypixeljp/pages/225.html',
        'source_file': str(path.relative_to(ROOT)),
        'sha256': hashlib.sha256(path.read_bytes()).hexdigest(),
        'tables': [grid(t) for t in document.xpath('//table')
                   if not t.xpath('.//table')],
    })
    # Keep descriptive behavior and spatial notes, not just numerical tables.
    (OUT / ('jp-' + name + '.txt')).write_text(document.text_content())

tables = [grid(t) for t in sections['prison'].xpath('//table')
          if not t.xpath('.//table')]
round_table = next(t for t in tables if t and t[0][:2] == ['Round', 'wave'])
rounds = {}
issues = []
events = []
for row in round_table[1:]:
    if len(row) < 6 or not re.fullmatch(r'Round\d+', row[0]):
        events.append({'label_as_stated': row[0] if row else '', 'raw': row})
        continue
    number = int(row[0][5:])
    wave = int(row[1])
    minutes, seconds = map(int, row[2].split(':'))
    mobs = []
    # Parenthetical minions describe children, not additional primary quota.
    primary_text = re.sub(r'\([^)]*[A-Za-z][^)]*\)', '', row[3])
    for item in primary_text.split('、'):
        match = re.fullmatch(r'(.+?)(?:×(\d+)(?:\((\d+)\))?)?', item.strip())
        if not match:
            issues.append({'kind': 'unparsed_mob', 'round': number, 'wave': wave, 'raw': item})
            continue
        mobs.append({'name_as_stated': match[1], 'count': int(match[2] or 1),
                     'subset_as_stated': int(match[3]) if match[3] else None})
    total_match = re.fullmatch(r'(\d+)(?:\(([^)]+)\))?', row[4])
    if not total_match:
        issues.append({'kind': 'unparsed_total', 'row': row})
        continue
    total = int(total_match[1])
    if sum(m['count'] for m in mobs) != total:
        issues.append({'kind': 'wave_count_conflict', 'round': number, 'wave': wave,
                       'listed_total': total, 'computed_total': sum(m['count'] for m in mobs),
                       'raw': row})
    r = rounds.setdefault(number, {'round': number, 'total_as_stated': row[5], 'waves': []})
    r['waves'].append({'wave': wave, 'ticks_as_stated': (minutes * 60 + seconds) * 20,
                       'mobs': mobs, 'total_as_stated': total,
                       'total_parenthesis_as_stated': total_match[2],
                       'notes_as_stated': row[6] if len(row) > 6 else '', 'raw': row})

# Community timer categories are independent evidence for release time/spawn type,
# not mob amounts or difficulty equivalence (all three upstream files share a blob).
timers = json.loads((SOURCE / 'zu-PRISON_NORMAL.json').read_text())
for number, r in rounds.items():
    for wave in r['waves']:
        index = wave['wave'] - 1
        timer = timers[number - 1]['waves']
        if index >= len(timer) or timer[index]['ticks'] != wave['ticks_as_stated']:
            issues.append({'kind': 'timer_conflict', 'round': number, 'wave': wave['wave'],
                           'wiki_ticks': wave['ticks_as_stated'],
                           'timer': timer[index] if index < len(timer) else None})
        else:
            wave['timer_categories'] = timer[index]['prefixes']

write('normal-wave-candidates.json', {
    'status': 'source_candidates_not_runtime_profile', 'difficulty': 'normal',
    'source_url': 'https://w.atwiki.jp/hypixeljp/pages/225.html',
    'rounds': list(rounds.values()), 'other_events_as_stated': events, 'issues': issues,
    'scope': 'Only explicitly labelled Prison Normal rows; never copied into Hard/RIP.',
})

kr_path = SOURCE / 'kr-wiki.html'
kr = html.fromstring(kr_path.read_text(encoding='utf-8'))
kr_rounds = []
kr_health = []
for index, table in enumerate(kr.xpath('//table')):
    rows = grid(table)
    raw = text(table)
    title = rows[0][0] if rows and rows[0] else ''
    round_match = re.match(r'라운드\s*(\d+)', title)
    if round_match:
        entry = {'round': int(round_match[1]), 'raw_rows': rows, 'difficulties': {}}
        for row in rows[1:]:
            for label, mode in [('일반', 'normal'), ('어려움', 'hard'), ('RIP', 'rip')]:
                if label not in row:
                    continue
                at = row.index(label) + 1
                if at >= len(row):
                    continue
                stated = re.sub(r'\[[^]]+\]', '', row[at])
                quota = re.search(r'/\s*(\d+)$', stated)
                if quota:
                    entry['difficulties'][mode] = {
                        'total_as_stated': int(quota[1]),
                        'mob_list_as_stated': stated[:quota.start()].strip()}
        kr_rounds.append(entry)
    elif re.search(r'\bHP\b', raw):
        cleaned = re.sub(r'\[[^]]+\]', '', raw)
        triples = [list(map(int, match)) for match in re.findall(
            r'(\d+),\s*(\d+),\s*(\d+)\s*HP', cleaned)]
        if triples:
            kr_health.append({'source_table': index, 'raw_rows': rows,
                              'normal_hard_rip_hp_triples': triples})

cross_checks = []
for r in kr_rounds:
    if r['round'] not in rounds or 'normal' not in r['difficulties']:
        continue
    jp = rounds[r['round']]
    primary = sum(w['total_as_stated'] for w in jp['waves'])
    other = r['difficulties']['normal']['total_as_stated']
    cross_checks.append({'round': r['round'], 'jp_primary_total': primary,
                         'kr_total': other, 'agrees': primary == other})
write('kr-round-and-health-candidates.json', {
    'status': 'source_candidates_not_runtime_profile',
    'source_url': 'https://www.namu.moe/w/Prison(%ED%95%98%EC%9D%B4%ED%94%BD%EC%85%80/Zombies)',
    'sha256': hashlib.sha256(kr_path.read_bytes()).hexdigest(),
    'rounds': kr_rounds, 'health_tables': kr_health,
    'normal_total_comparisons': cross_checks,
    'scope': 'Round totals do not supply individual Hard/RIP wave quotas; footnotes and stage variants remain in raw rows.',
})
print(json.dumps({'rounds': len(rounds), 'waves': sum(len(r['waves']) for r in rounds.values()),
                  'issue_count': len(issues), 'issues': issues[:6],
                  'kr_rounds': len(kr_rounds), 'kr_health_tables': len(kr_health),
                  'normal_total_conflicts': [c for c in cross_checks if not c['agrees']]},
                 ensure_ascii=False))

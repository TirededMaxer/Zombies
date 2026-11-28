"""Compare shipped gameplay inputs with retained source records, preserving unknowns."""
from pathlib import Path
import collections, json, re

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / 'docs/implementation-kit/working-profile/data'
BB = ROOT / 'docs/implementation-kit/bad-blood/data'
SRC = ROOT / 'docs/research/bad-blood/sources'
load = lambda p: json.loads(p.read_text())
issues, checked = [], collections.Counter()
def equal(label, actual, expected):
    checked[label.split('/')[0]] += 1
    if actual != expected:
        issues.append(dict(field=label, actual=actual, expected=expected))

# Read raw recording lines independently of the extraction/generation scripts.
aliases = {'Wolf':'Zombie Wolf', 'Zombie Pigman':'Pig Zombie',
           'Herobrine Minion':"Herobrine's Minion", 'Cave Spiders':'Cave Spider'}
summaries = {}
for mode in ['normal', 'hard', 'rip']:
    source, adopted = load(BB/f'source-rounds-{mode}.json'), load(BB/f'rounds-designed-{mode}.json')
    r = w = 0; misc = False; quotas = {}; numeric = {}
    for line_no, text in enumerate((SRC/f'pastebin-{mode}.txt').read_text().splitlines(), 1):
        if text.startswith('Round '): r = int(re.search(r'\d+', text)[0])
        elif text.startswith('Wave '): w = int(re.search(r'\d+', text)[0]); quotas[r,w] = {}
        elif text.startswith('Miscellaneous:'): misc = True
        elif text.strip() and not text.startswith('If a mob'):
            line = text.strip()
            if not misc and not line.startswith('>'):
                match = re.match(r'(\d+)x (.+?)(?: - |$)', line)
                if match:
                    name = aliases.get(match[2].strip(), match[2].strip())
                    quotas[r,w][name] = int(match[1])
            fields = {}
            for word, key in [('health','health'),('speed','movement_attribute'),('armour','armor_points'),('attack damage','attack_attribute')]:
                match = re.search(r'\b'+word+r' ([0-9.]+)', line)
                if match: fields[key] = float(match[1])
            if fields: numeric[line_no] = fields
    for row in source['attribute_deltas'] + source['area_triggered_mobs']:
        for key, value in numeric.get(row['source_line'], {}).items():
            equal('bb_raw_fields/'+mode+'/'+str(row['source_line'])+'/'+key, row['fields'].get(key), value)
    count = 0
    timing = load(SRC/f'zu-BAD_BLOOD_{mode.upper()}.json')
    for rd in adopted['rounds']:
        for wave in rd['waves']:
            label = mode+'/'+str(rd['round'])+'/'+str(wave['wave'])
            equal('bb_quotas/'+label, wave['mob_quotas'], quotas[rd['round'],wave['wave']])
            equal('bb_wave_times/'+label, wave['tick'], timing[rd['round']-1]['waves'][wave['wave']-1]['ticks'])
            count += sum(wave['mob_quotas'].values())
    summaries['bad_blood/'+mode] = dict(rounds=len(adopted['rounds']), waves=len(quotas), primary=count)

# Compare all selected historical weapon fixtures and the explicit pistol patch.
fixtures = {x['id']:x for x in load(ROOT/'docs/implementation-kit/data/weapons.json')['entries']}
weapons = load(BASE/'weapon-runtime-adopted.json')['weapons']
mapping = {'damage_hp':'damage_hp_display','magazine_capacity':'clip_display',
           'reserve_capacity':'ammo_display','fire_ticks':'fire_interval_seconds_display',
           'reload_ticks':'reload_seconds_display'}
for weapon in weapons:
    for level in weapon['levels']:
        fixture = fixtures[level['source_fixture'].split(' ')[0]]
        if 'stats' in fixture:
            expected = {k:v['display_value'] for k,v in fixture['stats'].items()}
        else:
            upgrade = level['level']>0
            if weapon['weapon_id']=='gold_digger': upgrade = ' upgrade' in level['source_fixture']
            expected = fixture['upgrade_display' if upgrade else 'base_display']
        if weapon['weapon_id']=='pistol' and level['level']==1:
            expected = dict(expected, clip_display=14, ammo_display=448)
        for key, source_key in mapping.items():
            if source_key not in expected: continue
            value = expected[source_key] * (20 if key.endswith('_ticks') else 1)
            equal('weapon_fixtures/'+weapon['weapon_id']+'/'+str(level['level'])+'/'+key, level[key], value)
        if weapon['weapon_id']=='the_puncher':
            equal('weapon_fixtures/puncher_targets/'+str(level['level']),weapon['targets_by_level'][level['level']],expected['enemies_affected_display'])
            equal('weapon_fixtures/puncher_cooldown/'+str(level['level']),level['knockback_skill_ticks'],expected['knockback_cooldown_seconds_display']*20)

# Dead End source supports timing and wave totals, not full species partitions.
de_attributes = {f['name']:f for f in load(BASE/'mob-attributes-adopted.json')['families']}
for family in load(ROOT/'docs/implementation-kit/data/mobs.json')['attribute_changes']:
    target = de_attributes.get(family['name_as_source'])
    if target is None: continue
    for source in family['changes']:
        actual = next(c for c in target['changes'] if c['round_as_stated']==source['round_as_stated']
                      and c['wave_as_stated']==source['wave_as_stated'])
        for key, value in source['changed_fields_only'].items():
            equal('de_attribute_records/'+family['name_as_source']+'/'+str(source['round_as_stated'])+'/'+key,
                  actual['changed_fields_only'].get(key),value)
for mode in ['normal','hard','rip']:
    source=load(ROOT/f'docs/implementation-kit/data/rounds-{mode}.json')
    adopted=load(BASE/f'rounds-designed-{mode}.json')
    count=waves=0
    for original, actual in zip(source['rounds'],adopted['rounds']):
        equal('de_rounds/'+mode+'/'+str(original['round']),len(actual['waves']),len(original['waves']))
        for ow, aw in zip(original['waves'],actual['waves']):
            key=mode+'/'+str(original['round'])+'/'+str(ow['wave'])
            equal('de_wave_times/'+key,aw['tick'],ow['tick'])
            equal('de_wave_totals/'+key,sum(aw['mob_quotas'].values()),ow['source_mob_count'])
            count += sum(aw['mob_quotas'].values());waves += 1
    summaries['dead_end/'+mode]=dict(rounds=len(adopted['rounds']),waves=waves,primary=count)

report = dict(status='passed' if not issues else 'failed', comparisons=dict(checked),
    maps=summaries, weapons=len(weapons), weapon_levels=sum(len(w['levels']) for w in weapons),
    issues=issues, scope='Source text numeric extraction, every Bad Blood wave quota/time, every Dead End wave time/total, all available selected weapon fixture fields. Compiled runtime stages/visuals tested separately.',
    gaps=['Dead End mixed-wave species partitions remain designed; original per-species quantities unavailable.',
          'Effective monster melee damage, attack cadence and some skill values are adopted, not derived from raw attack/Strength labels.',
          'Weapon tooltip fixtures span historical versions; ranges, spread, secondary effects and actual damage need original-server controlled measurements.',
          'Normal Gertrude source row is empty; selected fallback is explicitly retained.',
          'Normal regional undead wardrobe descriptions missing; existing reconstruction palette retained.'])
(ROOT/'build/game-data-source-audit.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(report,ensure_ascii=False,indent=2))
raise SystemExit(bool(issues))

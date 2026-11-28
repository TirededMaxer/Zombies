#!/usr/bin/env python3
"""Render declared failure branches; never execute or manufacture acceptance evidence."""
import json
from pathlib import Path

DOC = Path(__file__).resolve().parents[1]
CONTRACT = DOC / 'contracts'


def read(name):
    return json.loads((CONTRACT / (name + '.json')).read_text())


def build_cases():
    spec = read('rejection-fixtures')
    overrides = {(x['action'], x['reason']): x['condition'] for x in spec['overrides']}
    reasons = {x['code']: x for x in read('reason-codes')['codes']}
    cases = []
    for index, op in enumerate(read('operations')['operations']):
        for reason in op['failures']:
            if reason not in spec['conditions'] or reason in ('OK', 'DEFERRED'):
                raise ValueError('Missing failure fixture ' + op['action'] + '/' + reason)
            condition = overrides.get((op['action'], reason), spec['conditions'][reason])
            category = ('asset_io_fault' if reason == 'IO_FAILURE' else
                        'precommit_platform_fault' if reason == 'TECHNICAL_ERROR' else
                        'placement_retry' if op['action'] == 'SPAWN' else 'guard_rejection')
            consequence = {
                'asset_io_fault': 'Protect durable originals and asset lock; apply documented leave/rejoin safety transitions; no duplicate original snapshot or successful entry.',
                'precommit_platform_fault': 'Undo authoritative before-state and temporary native/block resources; failed undo escalates fatal recovery with orphan ownership retained.',
                'placement_retry': 'Keep pending quota, stable logical ID and window preference; clean unregistered handle; no new draw for empty candidates.',
                'guard_rejection': 'No debit, reward, item/ammo/HP/perk change, random draw or successful domain event; preserve unrelated valid action and deadlines.',
            }[category]
            cases.append(dict(
                id='REJECT-' + op['action'] + '-' + reason, action=op['action'], reason=reason,
                owner=op['owner'], category=category,
                operation_pointer='/operations/' + str(index),
                chapter='details/23-rejection-placement.md',
                given=dict(allowed_states=op['allowed_arena_states'], valid_inputs=op['inputs'],
                           guards=op['guards'], earlier_guards_pass=True, invalid_condition=condition),
                when='Execute the actual owner method at its declared phase; inject actual IO/platform failure for fault cases.',
                then=dict(first_reason=reason, consequence=consequence,
                          feedback_key=op.get('reason_text_overrides', {}).get(reason, reasons[reason]['default_text_key']),
                          feedback_rule='actor only when a current actor exists; system task records rejection without fictional player audience',
                          dedupe_ticks=reasons[reason]['dedupe_ticks']),
                assertions=['before/after complete authoritative state', 'receipt and committed event multiplicity',
                            'clock and deadline', 'random stream drawCount', 'native/block/task resources',
                            'correct localized feedback and recipient'],
                status='planned', actual=None, evidence=[]))
    return dict(schema_version=1, scope='One planned fixture per declared action failure; common entry guards remain mandatory.', cases=cases)


def render(cases, placement):
    def cell(value):
        return str(value).replace('|', '\\|').replace('\n', '<br>')

    def table(headers, rows):
        return '\n'.join(['| ' + ' | '.join(headers) + ' |',
                          '| ' + ' | '.join(['---'] * len(headers)) + ' |'] +
                         ['| ' + ' | '.join(cell(x) for x in row) + ' |' for row in rows]) + '\n\n'
    return ('# 全部逐拒绝分支与出生边界验收\n\n'
            '由rejection-fixtures、operations和spawn-placement生成。失败用例按首守卫隔离，IO/undo失败遵循安全恢复规则；全部初始planned，不是运行结果。现有actual/evidence保留，规格变动必须显式版本化。共同入口守卫见[详情](../details/23-rejection-placement.md)。\n\n'
            '## 逐拒绝分支\n\n' +
            table(['ID', 'owner', '失败构造', '分类', '必须结果', '准确文本键', '状态'],
                  [[c['id'], c['owner'], c['given']['invalid_condition'], c['category'],
                    c['then']['consequence'], c['then']['feedback_key'], c['status']] for c in cases]) +
            '## 出生提交边界\n\n' +
            table(['ID', '前置', '执行', '必须结果', '状态'],
                  [[c[k] for k in ('id', 'given', 'when', 'then', 'status')] for c in placement]))


def build():
    spec = build_cases()
    path = CONTRACT / 'rejection-cases.json'
    if path.exists():
        previous = {c['id']: c for c in read('rejection-cases')['cases']}
        current = {c['id'] for c in spec['cases']}
        for old in previous.values():
            recorded = old.get('status') != 'planned' or old.get('actual') is not None or old.get('evidence')
            if recorded and old['id'] not in current:
                raise ValueError('Cannot remove recorded case ' + old['id'])
        for case in spec['cases']:
            old = previous.get(case['id'])
            if old and (old.get('status') != 'planned' or old.get('actual') is not None or old.get('evidence')):
                if any(old.get(k) != v for k, v in case.items() if k not in ('status', 'actual', 'evidence')):
                    raise ValueError('Version changed recorded case explicitly: ' + case['id'])
                for key in ('status', 'actual', 'evidence'):
                    case[key] = old[key]
    path.write_text(json.dumps(spec, ensure_ascii=False, indent=2) + '\n')
    placement = read('spawn-placement')['cases']
    (DOC / 'appendices/rejection-placement.md').write_text(render(spec['cases'], placement))
    print(json.dumps(dict(rejection_cases=len(spec['cases']), placement_cases=len(placement))))


if __name__ == '__main__':
    build()

#!/usr/bin/env python3
"""Generate execution reference and a complete local handbook; never run Minecraft."""
import json
import re
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
DOC = ROOT / 'docs/development'
CONTRACT = DOC / 'contracts'


def read(name):
    return json.loads((CONTRACT / (name + '.json')).read_text())


def write(name, value):
    (CONTRACT / (name + '.json')).write_text(
        json.dumps(value, ensure_ascii=False, indent=2) + '\n')


def table(headers, rows):
    def cell(value):
        if isinstance(value, (list, dict)):
            value = json.dumps(value, ensure_ascii=False, separators=(',', ':'))
        return str(value).replace('|', '\\|').replace('\n', '<br>')
    return '\n'.join(['| ' + ' | '.join(headers) + ' |',
                      '| ' + ' | '.join(['---'] * len(headers)) + ' |'] +
                     ['| ' + ' | '.join(cell(x) for x in row) + ' |'
                      for row in rows]) + '\n\n'


# Automatic/synchronous children retain their caller phase instead of requeueing.
GROUPS = [
    ('SERVICE', 'SERVICE', 'safety_or_completion',
     'JOIN REJOIN LEAVE DISCONNECT SET_LOCALE TECH_PAUSE TECH_RESUME RESULT_RETURN',
     'details/13-service-assembly.md'),
    ('SERVICE', 'STATE_AGE', 'player_command', 'START',
     'details/13-service-assembly.md'),
    ('P1', 'SERVICE', 'player_command', 'SELECT_DIFFICULTY',
     'details/13-service-assembly.md'),
    ('P3', 'SIMULATION', 'system_boundary', 'ROUND_START', 'details/01-kernel.md'),
    ('P4', 'SIMULATION', 'system_due', 'RELOAD_COMPLETE BUFF_EXPIRE',
     'details/15-weapon-execution.md'),
    ('P5', 'SIMULATION', 'player_command', 'SELECT_SLOT FIRE MELEE RELOAD UPGRADE',
     'details/15-weapon-execution.md'),
    ('P5', 'SIMULATION', 'player_command',
     'BUY_DOOR BUY_WEAPON REFILL BUY_ARMOR BUY_PERK POWER_ON TEAM_AMMO TEAM_REVIVE TEAM_WRATH CHEST_ROLL CHEST_CLAIM',
     'details/16-economy-execution.md'),
    ('P5', 'SIMULATION', 'player_command', 'SPECTATOR_TELEPORT SPECTATOR_SPEED',
     'details/18-presentation-execution.md'),
    ('P5', 'SIMULATION', 'player_command', 'RESCUE_START REPAIR_START',
     'details/17-player-execution.md'),
    ('INLINE', 'SIMULATION', 'synchronous_domain',
     'DAMAGE DO_DOWN RESCUE_CANCEL RESCUE_COMPLETE MOB_DEATH REPAIR_CANCEL BREAK_CANCEL VAULT_BEGIN VAULT_END',
     'details/01-kernel.md'),
    ('P6', 'ROUND', 'system_due', 'SPAWN', 'details/14-mob-execution.md'),
    ('P6', 'SIMULATION', 'system_due', 'BREAK_BOARD WRATH_RESOLVE',
     'details/14-mob-execution.md'),
    ('P7', 'SIMULATION', 'system_progress', 'REPAIR_COMPLETE BLEED_EXPIRE',
     'details/17-player-execution.md'),
    ('P8', 'SIMULATION', 'system_due',
     'CHILD_EXPIRE POWERUP_PICKUP CHEST_AWARD CHEST_EXPIRE CHEST_MIGRATE DROP_EXPIRE MIGRATION_COMPLETE',
     'details/16-economy-execution.md'),
    ('P9', 'SIMULATION', 'system_clear', 'ROUND_CLEAR', 'details/01-kernel.md'),
    ('INLINE', 'SERVICE', 'terminal_arbiter', 'TERMINATE', 'details/01-kernel.md'),
]

OVERRIDES = {
    'JOIN': ('Before inventory mutation require durable original snapshot; completion rechecks restore/connection/match generations.', 'reservation, original snapshot, player binding'),
    'REJOIN': ('Preserve original restoreId; rebind as DEAD, clear owned perks; never capture arena items as originals.', 'binding, loadout, corpse, viewer'),
    'LEAVE': ('Safety path bypasses ordinary rate limit; permanent leave revokes rejoin eligibility.', 'rescue/window locks, binding, restore'),
    'DISCONNECT': ('Safety path bypasses rate limit. In terminal states preserve frozen result and do not add Deaths.', 'connection, rescue locks, pending restore'),
    'DAMAGE': ('Execute in caller P1/P5/P6, never one tick later. Intermission only accepts existing player combat DoT.', 'HP, immunity/cooldown, wallet, death children'),
    'DO_DOWN': ('Synchronous lethal transition; new down tick preserves bleed500; terminal check precedes later machines.', 'life, locks, corpse, pending weapon tasks'),
    'RESCUE_START': ('Entry input claims first owner; valid P7 frame counts first progress tick.', 'bidirectional rescue ownership'),
    'RESCUE_CANCEL': ('May execute P1/P5/P6/P7 immediately; pause alone freezes rather than cancels.', 'both rescue indexes, progress'),
    'RESCUE_COMPLETE': ('Execute P7 before target bleed decrement; full HP, immunity60 and current authoritative ammo.', 'life, corpse, border, rescue locks'),
    'REPAIR_COMPLETE': ('P7 follows enemy break/damage and rescue processing; reward base cap before DoubleGold.', 'board block, owner, wallet, repair cap'),
    'MOB_DEATH': ('Synchronous lethal removal; child reservations precede parent count decrement.', 'hostile registry, child capacity, killer stats, drops'),
    'SPAWN': ('Wave eligibility uses round clock; entity lifetime/AI use simulation clock; primary budget4/tick.', 'pending token, capacity reservation, native entity'),
    'CHEST_AWARD': ('Normally P8; also settle inline before P5 claim guard on award tick; same transaction idempotence.', 'fixed prize display, stage'),
    'CHEST_CLAIM': ('Inline settleDueAward first, then require now<deadline; failure does not extend deadline.', 'loadout, prize display, finalized transaction'),
    'CHEST_EXPIRE': ('Deadline is exclusive even before this P8 cleanup; one private message, discard at teardown.', 'prize, message delivery state'),
    'CHEST_MIGRATE': ('Nonterminal clear only; wait paid transaction, uniform region then site; no candidate keeps site.', 'site, click mapping, old/new displays'),
    'WRATH_RESOLVE': ('No alive targets after early clear: close pending task harmlessly without deferred next-round damage or refund.', 'scheduled spell, normal combat-death lifecycle'),
    'ROUND_START': ('Initial countdown uses stateAge; later boundary P3 precedes machines; clear DEAD perks and repair cap.', 'life/perks, corpse, drop cleanup, quotas'),
    'TERMINATE': ('Called from P2/P7/P9 or administrative safety path, set terminal once; preparing/waiting cancellation unranked.', 'all gameplay generations, result, recovery'),
    'RESULT_RETURN': ('Due at terminalServiceTick+400; abort returns promptly; never wait on frozen simulation clock.', 'restore locks, owned world, all displays'),
}


def routing(operations):
    by_action = {}
    for phase, clock, trigger, actions, chapter in GROUPS:
        for action in actions.split():
            if action in by_action:
                raise ValueError('duplicate action route ' + action)
            by_action[action] = dict(phase=phase, clock=clock, trigger=trigger, chapter=chapter)
    if set(by_action) != {o['action'] for o in operations}:
        raise ValueError('route action coverage differs from operation contract')
    rows = []
    for index, op in enumerate(operations):
        row = dict(action=op['action'], owner=op['owner'], **by_action[op['action']])
        row['operation_pointer'] = '/operations/' + str(index)
        row['allowed_states'] = op['allowed_arena_states']
        row['invalidation'] = 'match/generation, actor connection where applicable, owner/instance generation for deferred work'
        row['presentation_stage'] = 'P10 after commit; service-only safety output may flush immediately'
        row['event_consumer_rule'] = 'journal/stats/presentation consume committed events, never execute this command again'
        row['boundary'], row['resources'] = OVERRIDES.get(op['action'], (
            'Revalidate guards in execution phase; reject changes nothing; committed duplicate follows operation idempotence.',
            'operation atomic_changes and its owning service registry'))
        rows.append(row)
    return dict(schema_version=1, status='specified_not_implemented', phases=[
        'SERVICE', 'INLINE'] + ['P' + str(i) for i in range(1, 11)], routes=rows)


def cases(operations):
    result = []
    for op in operations:
        for kind in ['success', 'duplicate']:
            result.append(dict(
                id='INT-' + op['action'] + '-' + kind.upper(), kind=kind,
                actions=[op['action']], chapter='appendices/operation-branches.md',
                given={'allowed_states': op['allowed_arena_states'], 'guards': op['guards'],
                       'input_fields': op['inputs'], 'fresh_owned_generations': True},
                when='Execute typed intent once' if kind == 'success' else
                     'Execute committed logical action again using exactly its idempotency key: ' + op['idempotency'],
                then={'atomic_changes': op['atomic_changes'], 'events': op['events'],
                      'duplicate_rule': 'no second committed debit, reward, life transition or resource creation'
                      if kind == 'duplicate' else 'one logical commit; inline children finish before return'},
                assertions=['state before/after', 'wallet delta', 'event IDs and multiplicity',
                            'owner/generation validity', 'resources and scheduled tasks'],
                status='planned', actual=None, evidence=[]))
    chapter = DOC / 'details/20-integration-verification.md'
    content = chapter.read_text().split('## 必测跨模块序列\n', 1)[1].split('\n## ', 1)[0]
    sequences = re.findall(r'^\d+\. (.+)$', content, re.M)
    cross_actions = [
        ['JOIN','DISCONNECT','REJOIN'], ['JOIN','START','LEAVE'], ['BUY_DOOR','FIRE'],
        ['DAMAGE','MOB_DEATH'], ['FIRE','SELECT_SLOT','DO_DOWN'], ['RELOAD_COMPLETE','FIRE','TEAM_AMMO'],
        ['DAMAGE','RESCUE_CANCEL','BLEED_EXPIRE'], ['ROUND_START','TEAM_REVIVE'],
        ['BLEED_EXPIRE','TEAM_REVIVE','REJOIN'], ['CHEST_ROLL','ROUND_CLEAR','CHEST_MIGRATE','CHEST_CLAIM'],
        ['CHEST_CLAIM','RELOAD_COMPLETE'], ['TEAM_WRATH','DO_DOWN','WRATH_RESOLVE'],
        ['SPAWN','MOB_DEATH','ROUND_CLEAR'], ['CHILD_EXPIRE','MOB_DEATH','TERMINATE'],
        ['MOB_DEATH','POWERUP_PICKUP','ROUND_START'], ['BUY_WEAPON','SET_LOCALE'],
        ['DO_DOWN','RESCUE_COMPLETE'], ['TECH_PAUSE','LEAVE','TECH_RESUME'],
        ['ROUND_CLEAR','DO_DOWN','TERMINATE'], ['TERMINATE','RESULT_RETURN'],
    ]
    if len(sequences) != len(cross_actions):
        raise ValueError('integration scenario/action mapping mismatch')
    for index, (scenario, actions) in enumerate(zip(sequences, cross_actions), 1):
        result.append(dict(id='INT-CROSS-' + str(index).zfill(2), kind='cross_module',
                           actions=actions, chapter='details/20-integration-verification.md',
                           given='Build fresh fixed-profile arena and prerequisite state for this sequence.',
                           when=scenario, then='All stated outcomes must hold; compare the full state/event/resource result.',
                           assertions=['ordered phase trace', 'full read view', 'receipt/events',
                                       'asset restoration safety', 'registry cleanup and recipients'],
                           status='planned', actual=None, evidence=[]))
    return dict(schema_version=1, scope='Planned operation and cross-module acceptance requirements; no run results.', cases=result)


def build():
    operations = read('operations')['operations']
    routes = routing(operations)
    integration = cases(operations)
    previous_cases_path = CONTRACT / 'integration-cases.json'
    if previous_cases_path.exists():
        previous = {c['id']: c for c in read('integration-cases')['cases']}
        for case in integration['cases']:
            old = previous.get(case['id'])
            if old and (old.get('actual') is not None or old.get('evidence') or old.get('status') != 'planned'):
                unchanged = all(old.get(k) == value for k, value in case.items()
                                if k not in ['status', 'actual', 'evidence'])
                if not unchanged:
                    raise ValueError('Specification changed for recorded case ' + case['id'] +
                                     '; retain its old evidence and explicitly version the case before generation')
                for key in ['status', 'actual', 'evidence']:
                    case[key] = old[key]
        removed_with_evidence = [c['id'] for c in previous.values()
                                 if c['id'] not in {x['id'] for x in integration['cases']} and
                                 (c.get('evidence') or c.get('actual') is not None or c.get('status') != 'planned')]
        if removed_with_evidence:
            raise ValueError('Cannot remove recorded acceptance cases: ' + ', '.join(removed_with_evidence))
    write('execution-routing', routes)
    write('integration-cases', integration)
    (DOC / 'appendices/execution-routing.md').write_text(
        '# 全部操作的执行路由\n\n由规范合同生成。INLINE在调用者阶段同步执行；SERVICE仅安全控制/资源完成。完整守卫、回滚和幂等仍见[操作合同](operation-branches.md)。\n\n' +
        table(['操作','负责服务','阶段','时钟','触发','状态','关键边界','资源'],
              [[r[k] for k in ['action','owner','phase','clock','trigger','allowed_states','boundary','resources']]
               for r in routes['routes']]))
    (DOC / 'appendices/integration-cases.md').write_text(
        '# 全部操作与跨模块联调场景\n\n初始场景为planned。自动生成说明预期覆盖，不证明对应Java方法或平台已经通过；已有实际结果和证据在重生成时保留，规格变化须显式版本化。\n\n' +
        table(['ID','类型','动作','前置','执行','预期'],
              [[c[k] for k in ['id','kind','actions','given','when','then']] for c in integration['cases']]))
    sources = sorted(DOC.glob('[0-9][0-9]-*.md')) + sorted((DOC / 'details').glob('*.md')) + sorted((DOC / 'appendices').glob('*.md'))
    anchors = {p.resolve(): 'doc-' + str(p.relative_to(DOC).with_suffix('')).replace('/', '-') for p in sources}
    counts = dict(main_chapters=len(list(DOC.glob('[0-9][0-9]-*.md'))),
                  detail_chapters=len(list((DOC / 'details').glob('*.md'))),
                  appendices=len(list((DOC / 'appendices').glob('*.md'))),
                  actions=len(operations), planned_integration_cases=len(integration['cases']))
    out = ['# 穷途末路插件完整开发文档\n\n',
           '固定目标为Spigot 1.8.8、v1_8_R3、原生1.8.9客户端和Java8。本文合并全部模块设计、执行细则、参数、文字颜色、坐标、字段、操作与验收附件；逻辑遵循已确认用户规则和当前采用profile。实现进度单独见[实现进展](implementation-progress.md)，文档不代替真实运行验收。\n\n',
           f'生成日期：{date.today().isoformat()}。本文由分章规范生成，修改请写回相应源章或合同后重新生成。采用材料和叶字段仍通过唯一原始JSON追踪；EGG不在产品范围。\n\n',
           '## 目录\n\n']
    for p in sources:
        title = p.read_text().splitlines()[0].lstrip('# ')
        out.append('- [' + title + '](#' + anchors[p.resolve()] + ')\n')
    out.append('\n')
    for p in sources:
        content = p.read_text()
        def rewrite(match):
            label, dest = match.groups()
            if '://' in dest or dest.startswith('#'):
                return match.group(0)
            path, sep, fragment = dest.strip('<>').partition('#')
            target = (p.parent / path).resolve()
            if target in anchors and not fragment:
                dest = '#' + anchors[target]
            else:
                dest = str(Path(__import__('os').path.relpath(target, DOC))) + (sep + fragment if sep else '')
            return '[' + label + '](' + dest + ')'
        content = re.sub(r'\[([^\]\n]*)\]\(([^)\n]+)\)', rewrite, content)
        content = re.sub(r'^(#{1,5}) ', r'\1# ', content, flags=re.M)
        out.append('<a id="' + anchors[p.resolve()] + '"></a>\n\n' + content.rstrip() + '\n\n')
    handbook = DOC / '完整开发文档.md'
    handbook.write_text(''.join(out))
    print(json.dumps(counts, ensure_ascii=False))


if __name__ == '__main__':
    build()

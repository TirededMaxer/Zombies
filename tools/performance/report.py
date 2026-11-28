"""Bind native four-client CPU comparisons to exact source, binary and fixture evidence."""
from pathlib import Path
import hashlib
import json
import socket
import statistics
import xml.etree.ElementTree as ET
import zipfile
from collections import Counter

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/performance'
def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
def record(path):
    return dict(path=str(path.relative_to(ROOT)), sha256=digest(path))
def read(path):
    return json.loads(path.read_text())
def interval(rows, start, end):
    selected = [row for row in rows if start <= row['elapsed_ms'] <= end]
    assert len(selected) >= 12
    return dict(samples=len(selected), mean_mspt=statistics.mean(row['mean_mspt'] for row in selected),
                p95_mspt_mean=statistics.mean(row['p95_mspt'] for row in selected),
                hostiles_min=min(row['hostiles'] for row in selected),
                hostiles_max=max(row['hostiles'] for row in selected))
def case(name):
    host = ROOT / 'build/prison' / name
    rows = [json.loads(line) for line in (host / 'performance-samples.jsonl').read_text().splitlines()]
    assert rows[-1]['elapsed_ms'] >= 145000 and all(row['players'] == 4 for row in rows)
    clients = [read(host / (name + '-client.json')) for name in ['PrisonProbeA', 'PrisonProbeB', 'PrisonProbeC', 'PrisonProbeD']]
    shutdown_resets = []
    for client in clients:
        assert client['login']
        if client.get('error'):
            assert client['error'] == "ConnectionResetError(54, 'Connection reset by peer')"
            receipt = host / (client['name'] + '-client.json')
            after_sample = receipt.stat().st_mtime - (host / 'performance-samples.jsonl').stat().st_mtime
            assert 0 <= after_sample <= 15
            assert client['pose_receipts'][0][:3] == client['pose_receipts'][-1][:3]
            shutdown_resets.append(dict(client=client['name'], error=client['error'],
                                        seconds_after_last_sample=after_sample, lobby_restored=True))
    assert not list(host.glob('zombies_*'))
    assert 'Thread method sampler crashed' not in (host / 'performance-console.log').read_text()
    files = ['plugins/ZombiesCandidate.jar', 'plugins/PerformanceHost.jar', 'plugins/Zombies/config.yml',
             'performance-samples.jsonl', 'cpu-stacks.tsv', 'profile.jfr', 'performance-console.log',
             'server.properties', 'spigot-1.8.8.jar', 'plugins/ProtocolLib.jar']
    files += [client['name'] + '-client.json' for client in clients]
    files += ['prepared-tools/PerformanceHost.java']
    return dict(host=str(host.relative_to(ROOT)), room=rows[0]['room'], difficulty=rows[0]['difficulty'],
                early=interval(rows, 50000, 70000), late=interval(rows, 130000, 150000),
                maximum_hostiles=max(row['hostiles'] for row in rows),
                last_event_history=rows[-1].get('event_history'),
                last_pending_receipts=rows[-1].get('pending_receipts'),
                actual_client_fire_inputs=[client['combat_inputs'] for client in clients],
                client_socket_resets_after_lobby_restore_and_sampling=shutdown_resets,
                evidence=[record(host / file) for file in files])

names = ['performance-de-rip-baseline', 'performance-de-normal-baseline',
         'performance-bb-rip-before', 'performance-bb-normal-before',
         'performance-de-rip-after', 'performance-de-normal-after',
         'performance-bb-rip-after', 'performance-bb-normal-after',
         'performance-bb-rip-fire-before', 'performance-bb-rip-fire-after']
cases = {name: case(name) for name in names}
pairs = [('de_rip', names[0], names[4]), ('de_normal', names[1], names[5]),
         ('bb_rip', names[2], names[6]), ('bb_normal', names[3], names[7]),
         ('bb_rip_firing', names[8], names[9])]
comparisons = []
for label, before, after in pairs:
    first = cases[before]['late']['mean_mspt']
    second = cases[after]['late']['mean_mspt']
    comparisons.append(dict(case=label, before=before, after=after,
                            before_late_mspt=first, after_late_mspt=second,
                            reduction_percent=100 * (first - second) / first))
assert comparisons[0]['reduction_percent'] > 30
assert comparisons[-1]['reduction_percent'] > 30
assert all(n > 100 for name in names[-2:] for n in cases[name]['actual_client_fire_inputs'])
base = ROOT / 'build/prison/native-visual-macos-v26/plugins/ZombiesCandidate.jar'
candidate = OUT / 'Zombies-performance-candidate.jar'
with zipfile.ZipFile(base) as first, zipfile.ZipFile(candidate) as second:
    changed = sorted(name for name in first.namelist() if first.read(name) != second.read(name))
    assert set(first.namelist()) == set(second.namelist())
assert set(changed) == {'io/github/tirededmaxer/zombies/platform/v1_8_R3/AcknowledgedPacketOutput' + suffix + '.class' for suffix in ['', '$Scope', '$1']}
source = ROOT / 'src/main/java/io/github/tirededmaxer/zombies/platform/v1_8_R3/AcknowledgedPacketOutput.java'
before_source = OUT / 'before/AcknowledgedPacketOutput.java'
tests = dict(tests=0, failures=0, errors=0, skipped=0)
for file in (ROOT / 'target/surefire-reports').glob('TEST-*.xml'):
    suite = ET.parse(file).getroot()
    for key in tests:
        tests[key] += int(suite.get(key, 0))
assert tests == dict(tests=919, failures=0, errors=0, skipped=0)
def stacks(path):
    return Counter({line.split('\t')[1]: int(line.split('\t')[0])
                    for line in path.read_text().splitlines()[2:]})
baseline_host = ROOT / 'build/prison/performance-de-rip-baseline'
late_stacks = stacks(baseline_host / 'cpu-stacks.tsv') - stacks(baseline_host / 'cpu-stacks-midpoint.tsv')
active = sum(count for stack, count in late_stacks.items() if 'MinecraftServer.B;' in stack)
polling = sum(count for stack, count in late_stacks.items()
              if 'MinecraftServer.B;' in stack and 'AcknowledgedPacketOutput.tick;' in stack)
with zipfile.ZipFile(ROOT / 'build/Zombies.jar') as installed, zipfile.ZipFile(base) as baseline:
    poller = 'io/github/tirededmaxer/zombies/platform/v1_8_R3/AcknowledgedPacketOutput.class'
    assert installed.read(poller) == baseline.read(poller)
for port in [59671, 59995]:
    with socket.socket() as probe:
        assert probe.connect_ex(('127.0.0.1', port)) != 0
report = dict(status='passed', tests=tests, cases=cases, comparisons=comparisons,
              candidate_jar=record(candidate), baseline_jar=record(base),
              changed_class_names=changed,
              changed_sources=[dict(path=str(source.relative_to(ROOT)),
                                    retained_before=str(before_source.relative_to(ROOT)),
                                    before_sha256=digest(before_source), after_sha256=digest(source))],
              baseline_late_sampler=dict(runnable_samples=active, poller_samples=polling,
                                         poller_fraction=polling / active),
              protected_production_poller_equals_baseline=True,
              root_cause='AcknowledgedPacketOutput.tick repeatedly inspects completed event receipts retained for event-ID idempotency. Per-tick work grows with total emitted events. Only unresolved receipts are polled after the fix. Completed event identity and delivery history remain available.',
              fixture='Native ARM Java8, Spigot1.8.8, ProtocolLib4.8.0, four offline47 connections, one owned arena, 2GB heap, view-distance3. All regions and doors opened, players invulnerable, admin jump to round25. Natural spawn and AI clocks. No attacks in the main matrix. Extra Bad Blood pair grants Rifle and refills once per second while all four clients send real .12-second fire inputs aimed upward. No player rendering or ordinary-match balance acceptance.',
              profiler='Private 5ms wall-clock stack sampler with RUNNABLE samples. JFR method sampling disabled following macOS Java8 sampler errors. JFR allocation and GC events retained. Earlier de-rip-before and de-normal-before runs excluded.',
              remote_server_confirmed=False, production_installed=False,
              cleanup=dict(native_hosts_closed=True, managed_worlds_remaining=[], ports_closed=[59671,59995]),
              inputs=[record(path) for path in [Path(__file__), OUT/'full-tests.log', OUT/'packet-tests.log']])
(OUT / 'native-performance-verification.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
print(json.dumps(comparisons, ensure_ascii=False, indent=2))

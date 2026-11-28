"""Run previously prepared private hosts sequentially and retain native JFR recordings."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
JAVA = Path('/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home')
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('hosts', nargs='+')
args = parser.parse_args()
config = ET.parse(JAVA / 'jre/lib/jfr/profile.jfc')
for event in config.getroot().findall('event'):
    if event.get('name') in ['jdk.ExecutionSample', 'jdk.NativeMethodSample']:
        for setting in event.findall('setting'):
            if setting.get('name') == 'enabled':
                setting.text = 'false'
                setting.attrib.pop('control', None)
settings = ROOT / 'build/prison/performance-profile.jfc'
config.write(settings, encoding='utf-8', xml_declaration=True)
for name in args.hosts:
    assert name.startswith('performance-') and name.replace('-', '').isalnum()
    host = ROOT / 'build/prison' / name
    assert host.is_dir() and not (host / 'performance-ready.txt').exists()
    sources = [Path(__file__), host / 'prepared-tools/PerformanceHost.java',
               Path(__file__).with_name('ServerSampler.java'),
               ROOT / 'tools/prison/native-arena/clients.py']
    (host / 'executed-tools').mkdir()
    for source in sources:
        (host / 'executed-tools' / source.name).write_bytes(source.read_bytes())
    with (host / 'performance-console.log').open('w') as log:
        process = subprocess.Popen([str(JAVA / 'bin/java'), '-Xms512M', '-Xmx2G', '-XX:FlightRecorderOptions=stackdepth=128', '-javaagent:' + str(ROOT / 'build/prison/performance-sampler/sampler.jar') + '=' + str(host / 'cpu-stacks.tsv'), '-jar', 'spigot-1.8.8.jar', 'nogui'], cwd=host, stdout=log, stderr=subprocess.STDOUT)
        clients = subprocess.Popen(['python3', str(ROOT / 'tools/prison/native-arena/clients.py'), '--probe', name, '--players', '4', '--duration-seconds', '240'], stdout=log, stderr=subprocess.STDOUT)
        deadline = time.monotonic() + 100
        while not (host / 'performance-ready.txt').exists():
            if process.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError('Performance host failed to become ready: ' + name)
            time.sleep(1)
        subprocess.run([str(JAVA / 'bin/jcmd'), str(process.pid), 'JFR.start', 'name=cpu', 'settings=' + str(settings), 'duration=140s', 'filename=' + str(host / 'profile.jfr')], check=True, stdout=log, stderr=subprocess.STDOUT)
        print(name + ' profiling', flush=True)
        deadline = time.monotonic() + 240
        next_snapshot = time.monotonic() + 60
        snapshot = 0
        while process.poll() is None:
            if time.monotonic() > deadline:
                (host / 'performance-stop.flag').touch()
                raise RuntimeError('Performance host exceeded its deadline: ' + name)
            if time.monotonic() >= next_snapshot:
                stack = host / 'cpu-stacks.tsv'
                if stack.exists():
                    (host / ('cpu-stacks-checkpoint-' + str(snapshot) + '.tsv')).write_bytes(stack.read_bytes())
                    snapshot += 1
                next_snapshot += 60
            time.sleep(1)
        clients.wait(timeout=30)
        samples = host / 'performance-samples.jsonl'
        (host / 'performance-complete.json').write_text(json.dumps(dict(
            server_exit=process.returncode, clients_exit=clients.returncode,
            samples_sha256=hashlib.sha256(samples.read_bytes()).hexdigest()), indent=2) + '\n')
        print(name + ' finished', flush=True)

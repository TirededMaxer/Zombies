"""Prepare three production map profiles in one isolated native-Mac review server."""
from pathlib import Path
import argparse
import hashlib
import json
import os
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--output', required=True)
args = parser.parse_args()
assert args.output.startswith('native-visual-macos-') and args.output.replace('-', '').isalnum()
subprocess.run(['python3', str(ROOT / 'tools/prison/native-arena/prepare.py'),
                '--output', args.output, '--player-transport'], check=True,
               env={**os.environ, 'PRISON_PROBE_PORT': '59671'})
host = ROOT / 'build/prison' / args.output
data = host / 'plugins/Zombies'
rooms = ['dead_end_1', 'bad_blood_1', 'prison_1']
profiles = ['dead_end_v1', 'bad_blood_v1', 'prison_v1']
config = json.loads((data / 'config.yml').read_text())
config['maxConcurrentArenas'] = 3
config['arenas'] = [dict(id=room, profileId=profile, enabled=True)
                    for room, profile in zip(rooms, profiles)]
(data / 'config.yml').write_text(json.dumps(config, indent=2) + '\n')
templates = []
for name in ['dead_end', 'bad_blood']:
    source = ROOT / 'server/plugins/Zombies/templates' / name
    destination = data / 'templates' / name
    shutil.copytree(source, destination)
    for original in sorted(source.rglob('*')):
        if original.is_file():
            copied = destination / original.relative_to(source)
            digest = hashlib.sha256(original.read_bytes()).hexdigest()
            assert hashlib.sha256(copied.read_bytes()).hexdigest() == digest
            templates.append(dict(source=str(original.relative_to(ROOT)),
                                  copied=str(copied.relative_to(host)), sha256=digest))
(host / 'visual-rooms.json').write_text(json.dumps(rooms, indent=2) + '\n')
(host / 'visual-room.txt').write_text(rooms[0] + '\n')
subprocess.run(['python3', str(Path(__file__).with_name('prepare-host.py')),
                '--output', args.output], check=True)
inputs = [Path(__file__), data / 'config.yml', host / 'visual-rooms.json',
          host / 'visual-room.txt', host / 'plugins/ZombiesCandidate.jar']
report = dict(status='prepared', rooms=config['arenas'], max_concurrent_arenas=3,
              old_template_files=templates,
              inputs=[dict(path=str(path.relative_to(ROOT)),
                           sha256=hashlib.sha256(path.read_bytes()).hexdigest()) for path in inputs],
              production_install_modified=False)
(host / 'three-map-preparation.json').write_text(json.dumps(report, indent=2) + '\n')
print('Three-map private host prepared')

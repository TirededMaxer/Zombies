"""Prepare a private old-map CPU host using a separately built candidate jar."""
from pathlib import Path
import argparse
import json
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--output', required=True)
parser.add_argument('--map', choices=['dead_end', 'bad_blood'], required=True)
parser.add_argument('--difficulty', choices=['normal', 'rip'], required=True)
parser.add_argument('--candidate', default='build/prison/native-visual-macos-v26/plugins/ZombiesCandidate.jar')
args = parser.parse_args()
assert args.output.startswith('performance-') and args.output.replace('-', '').isalnum()
host = ROOT / 'build/prison' / args.output
host.mkdir()
base = ROOT / 'build/prison/native-visual-macos-v26'
for name in ['spigot-1.8.8.jar', 'server.properties', 'eula.txt', 'bukkit.yml', 'spigot.yml', 'arena-host.json']:
    shutil.copy2(base / name, host / name)
shutil.copytree(base / 'Prison', host / 'Prison')
data = host / 'plugins/Zombies'
data.mkdir(parents=True)
shutil.copy2(base / 'plugins/ProtocolLib.jar', host / 'plugins/ProtocolLib.jar')
shutil.copy2(ROOT / args.candidate, host / 'plugins/ZombiesCandidate.jar')
shutil.copytree(ROOT / 'server/plugins/Zombies/templates' / args.map, data / 'templates' / args.map)
config = json.loads((base / 'plugins/Zombies/config.yml').read_text())
room = args.map + '_1'
config['maxConcurrentArenas'] = 1
config['arenas'] = [dict(id=room, profileId=args.map + '_v1', enabled=True)]
(data / 'config.yml').write_text(json.dumps(config, indent=2) + '\n')
(host / 'performance-room.txt').write_text(room)
(host / 'difficulty.txt').write_text(args.difficulty)
classes = host / 'performance-classes'
classes.mkdir()
(host / 'prepared-tools').mkdir()
shutil.copy2(Path(__file__).with_name('PerformanceHost.java'), host / 'prepared-tools/PerformanceHost.java')
java = '/Users/mac/Library/Java/JavaVirtualMachines/corretto-1.8.0_452/Contents/Home/bin/'
subprocess.run([java + 'javac', '-source', '8', '-target', '8', '-encoding', 'UTF-8', '-cp', str(host / 'plugins/ZombiesCandidate.jar') + ':' + str(host / 'spigot-1.8.8.jar'), '-d', str(classes), str(Path(__file__).with_name('PerformanceHost.java'))], check=True)
with zipfile.ZipFile(host / 'plugins/PerformanceHost.jar', 'w', zipfile.ZIP_DEFLATED) as jar:
    jar.writestr('plugin.yml', 'name: PerformanceHost\nversion: 1\nmain: PerformanceHost\ndepend: [Zombies]\n')
    for file in classes.rglob('*.class'):
        jar.write(file, str(file.relative_to(classes)))
print(host)

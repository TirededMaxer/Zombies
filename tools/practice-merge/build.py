#!/usr/bin/env python3
"""Build the local Alley integration from the unmodified official 2.2.15 JAR."""
import argparse
import hashlib
import pathlib
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--alley', type=pathlib.Path, required=True)
parser.add_argument('--spigot', type=pathlib.Path, required=True)
parser.add_argument('--zombies', type=pathlib.Path, required=True)
parser.add_argument('--asm', type=pathlib.Path, required=True)
parser.add_argument('--output', type=pathlib.Path, required=True)
args = parser.parse_args()
for key, value in vars(args).items():
    setattr(args, key, value.resolve())
if hashlib.sha256(args.alley.read_bytes()).hexdigest() != '1f1972124f2a131af58d49c74ad83b295378c3bfe5c9f0047d9602b7aa226b3b':
    raise SystemExit('Expected the unmodified official Alley 2.2.15 release JAR.')
source = pathlib.Path(__file__).resolve().parent
args.output.mkdir(parents=True, exist_ok=True)

def run(*command):
    subprocess.run([str(arg) for arg in command], check=True)

with tempfile.TemporaryDirectory(prefix='practice-merge-') as temporary:
    work = pathlib.Path(temporary)
    bridge, patch, tool = (work / name for name in ('bridge', 'patch', 'tool'))
    for folder in (bridge, patch, tool):
        folder.mkdir()
    base = ['javac', '--release', '8', '-proc:none']
    run(*base, '-cp', f'{args.spigot}:{args.zombies}:{args.alley}',
        '-d', bridge, source / 'PracticeBridge.java')
    run(*base, '-cp', f'{args.spigot}:{args.alley}:{bridge}',
        '-d', patch, source / 'AssembleThread.java')
    run(*base, '-cp', args.asm, '-d', tool, source / 'PatchAlley.java')
    run('java', '-cp', f'{tool}:{args.asm}', 'PatchAlley', args.alley, patch,
        args.output / 'Alley-2.2.15-local.jar')
    run('jar', 'cf', args.output / 'PracticeBridge.jar', '-C', bridge, '.',
        '-C', source, 'plugin.yml')
for name in ('Alley-2.2.15-local.jar', 'PracticeBridge.jar'):
    print(hashlib.sha256((args.output / name).read_bytes()).hexdigest(), name)

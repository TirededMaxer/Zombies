#!/usr/bin/env python3
"""Verify and install the official ProtocolLib provided API into the Maven local repository."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import zipfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--jar', required=True, type=Path)
parser.add_argument('--repo-local', type=Path)
parser.add_argument('--settings', type=Path)
parser.add_argument('--java-home', type=Path)
parser.add_argument('--online', action='store_true', help='Resolve Maven installer dependencies on a clean runner')
args = parser.parse_args()
path = args.jar.resolve(strict=True)
expected_size = 4977063
expected_sha = '95d73b881b5184bbc9629b8b1a6828f0996b754bcaa37197f2d478031cce1683'
if path.stat().st_size != expected_size or hashlib.sha256(path.read_bytes()).hexdigest() != expected_sha:
    raise SystemExit('ProtocolLib official 4.8.0 artifact size/SHA mismatch; nothing installed')
with zipfile.ZipFile(path) as artifact:
    if 'version: 4.8.0' not in artifact.read('plugin.yml').decode().splitlines():
        raise SystemExit('ProtocolLib plugin version mismatch')
    properties = dict(line.split('=', 1) for line in
                      artifact.read('META-INF/maven/com.comphenix.protocol/ProtocolLib/pom.properties').decode().splitlines()
                      if '=' in line and not line.startswith('#'))
    if properties != dict(artifactId='ProtocolLib', groupId='com.comphenix.protocol', version='4.8.0'):
        raise SystemExit('ProtocolLib embedded coordinate mismatch')
command = ['mvn', '-B']
if not args.online:
    command.append('-o')
if args.settings:
    command += ['-s', str(args.settings.resolve(strict=True))]
if args.repo_local:
    command += ['-Dmaven.repo.local=' + str(args.repo_local.resolve())]
command += ['org.apache.maven.plugins:maven-install-plugin:3.1.2:install-file',
            '-Dfile=' + str(path), '-DgroupId=com.comphenix.protocol', '-DartifactId=ProtocolLib',
            '-Dversion=4.8.0', '-Dpackaging=jar', '-DgeneratePom=true']
env = dict(os.environ)
if args.java_home:
    env['JAVA_HOME'] = str(args.java_home.resolve(strict=True))
subprocess.run(command, env=env, check=True)
print('Verified official ProtocolLib 4.8.0 installed as provided API.')

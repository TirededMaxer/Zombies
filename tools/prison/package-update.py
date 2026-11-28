"""Package the built plugin with the three checked-in map templates."""
import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[2]
KIT = ROOT / 'docs/implementation-kit'
WORLD_SOURCES = {
    'dead_end_v1': KIT / 'working-profile/worlds/DeadEnd-1.8.9',
    'bad_blood_v1': KIT / 'bad-blood/worlds/BadBlood-1.8.9',
    'prison_v1': KIT / 'prison/worlds/Prison-1.8.9',
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jar', type=Path, help='Override the Maven-built plugin path')
    parser.add_argument('--output', type=Path, default=Path('dist/Zombies-three-maps.zip'))
    args = parser.parse_args()

    if args.jar is None:
        jars = list((ROOT / 'target').glob('zombies-*.jar'))
        if len(jars) != 1:
            raise SystemExit('Expected one Maven-built Zombies JAR in target/')
        args.jar = jars[0]

    files = {
        'plugins/Zombies.jar': args.jar.read_bytes(),
        '安装说明.txt': (ROOT / 'docs/release-install.txt').read_bytes(),
    }
    with ZipFile(args.jar) as plugin:
        config = plugin.read('config.yml')
        settings = json.loads('\n'.join(line for line in config.decode().splitlines()
                                       if not line.lstrip().startswith('#')))
        enabled = {room['profileId'] for room in settings['arenas'] if room['enabled']}
        if enabled != WORLD_SOURCES.keys() or settings['maxConcurrentArenas'] < len(enabled):
            raise SystemExit('Default configuration must enable all three maps')
        files['plugins/Zombies/config.yml'] = config
        catalog = json.loads(plugin.read('map-catalog.json'))['maps']
        if len(catalog) != len(enabled) or {entry['id'] for entry in catalog} != enabled:
            raise SystemExit('Plugin catalog must contain all three maps')
        for profile in catalog:
            manifest = json.loads(plugin.read(profile['templateManifest']))
            source = WORLD_SOURCES[profile['id']]
            for entry in manifest['files']:
                relative = PurePosixPath(entry['path'])
                if relative.is_absolute() or '..' in relative.parts:
                    raise SystemExit(f'Invalid template path: {relative}')
                data = (source / relative).read_bytes()
                if (len(data) != entry['bytes']
                        or hashlib.sha256(data).hexdigest() != entry['sha256']):
                    raise SystemExit(f'Template verification failed: {source / relative}')
                files[f"plugins/Zombies/{profile['templatePath']}/{relative}"] = data

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, 'w', ZIP_DEFLATED) as bundle:
        for name, data in sorted(files.items()):
            bundle.writestr(name, data)
    with ZipFile(args.output) as bundle:
        if bundle.testzip() is not None:
            raise SystemExit('Corrupt release ZIP')
    print(f'{args.output} contains the plugin, default configuration and three verified templates')


if __name__ == '__main__':
    main()

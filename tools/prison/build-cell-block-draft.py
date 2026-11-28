#!/usr/bin/env python3
"""Build the first independent Prison room study as Java 1.8 Anvil, without running MC.

Only Cell Block is present. Dimensions are reconstruction candidates; this world is
not a released template and is never written into a server installation/catalogue.
"""
from pathlib import Path
import argparse
import collections
import gzip
import hashlib
import importlib.util
import json

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--include-corridors', action='store_true',
    help='Extend the room study with the source-reviewed two-level Corridors candidate.')
args = parser.parse_args()
OUT = ROOT / 'build/prison/world-draft' / (
    'CellBlock-Corridors-1.8.9' if args.include_corridors else 'CellBlock-1.8.9')
spec = importlib.util.spec_from_file_location(
    'legacy_nbt', ROOT / 'docs/implementation-kit/working-profile/scripts/convert-map.py')
nbt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(nbt)
T = nbt.Tag

# Source: Cell Block references plus original BV1U4421S71a 15/57/72/84/87 seconds.
# These are explicit candidate construction choices, not measured original blocks.
X0, X1, Z0, Z1 = 54, 96, -12, 12
FLOOR, UPPER, ROOF = 70, 77, 85
blocks = {}
features = []


def setblock(x, y, z, bid, data=0):
    if bid:
        blocks[x, y, z] = (bid, data)
    else:
        blocks.pop((x, y, z), None)


def box(x0, y0, z0, x1, y1, z1, bid, data=0):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                setblock(x, y, z, bid, data)


def feature(kind, at, **detail):
    features.append(dict(kind=kind, at=list(at), **detail))


# Ground texture/curb study: central bottom stone slabs, raised full-slab sides.
box(X0, FLOOR - 1, Z0, X1, FLOOR - 1, Z1, 1)
box(X0, FLOOR, Z0, X1, FLOOR, Z1, 43)
box(X0 + 1, FLOOR, -3, X1 - 1, FLOOR, 3, 44)
for z in [-4, 4]:
    box(X0 + 1, FLOOR, z, X1 - 1, FLOOR, z, 13)

# Cyan clay body, stone brick bands and end walls; no material copied from old maps.
for side in [Z0, Z1]:
    box(X0, FLOOR + 1, side, X1, ROOF, side, 98)
for side in [X0, X1]:
    box(side, FLOOR + 1, Z0, side, ROOF, Z1, 98)
box(X0, ROOF, Z0, X1, ROOF, Z1, 98)
box(X0 + 5, ROOF, -1, X1 - 5, ROOF, 1, 20)

# Two rows of cells at each height. Five-block bay pitch is an initial study value.
for level in [FLOOR, UPPER]:
    for sign in [-1, 1]:
        front, rear = sign * 7, sign * 11
        low, high = sorted([front, rear])
        if level == UPPER:
            box(X0 + 1, level, low, X1 - 1, level, high, 43)
        for center in range(58, 94, 5):
            for edge in [center - 2, center + 2]:
                box(edge, level + 1, low, edge, level + 5, high, 159, 9)
            box(center - 2, level + 1, front, center + 2, level + 4, front, 159, 9)
            # Enterable centre and iron bars around the opening.
            box(center, level + 1, front, center, level + 3, front, 0)
            for x in [center - 1, center + 1]:
                box(x, level + 2, front, x, level + 4, front, 101)
            box(center - 2, level + 5, front, center + 2, level + 5, front, 98)
            setblock(center, level + 4, front, 169)
            # Bunk beds and wooden upper support; both use actual legacy bed metadata.
            foot, head = sign * 10, sign * 9
            direction = 0 if sign < 0 else 2
            for y in [level + 1, level + 4]:
                setblock(center + 1, y, foot, 26, direction)
                setblock(center + 1, y, head, 26, direction | 8)
            for z in [foot, head]:
                setblock(center + 1, level + 3, z, 126, 9)
            # Back support makes ladder attachment explicit rather than floating.
            for y in range(level + 1, level + 4):
                setblock(center + 2, y, sign * 9, 5, 1)
                setblock(center + 2, y, sign * 8, 65, 3 if sign < 0 else 2)
            feature('cell_bay', (center, level + 1, front), side=sign)

# Upper side galleries, open centre and cross bridges at the two ends.
for lo, hi in [(-6, -4), (4, 6)]:
    box(X0 + 1, UPPER, lo, X1 - 1, UPPER, hi, 43)
for x in [X0 + 1, X1 - 2]:
    box(x, UPPER, -6, x + 1, UPPER, 6, 43)
for z in [-4, 4]:
    box(X0 + 3, UPPER + 1, z, X1 - 3, UPPER + 1, z, 101)
    box(X0 + 3, UPPER + 2, z, X1 - 3, UPPER + 2, z, 44)

# End stair flights. Slope/depth/landings will be adjusted against the video survey.
for end, start, step, metadata in [('west', 63, -1, 1), ('east', 87, 1, 0)]:
    for i in range(8):
        x, y = start + step * i, FLOOR + i
        for z in [0, 1]:
            setblock(x, y, z, 67, metadata)
            # Fill under the first steps; retain passage under elevated sections.
            if i < 2:
                box(x, FLOOR + 1, z, x, y - 1, z, 4)
    feature('stair_candidate', (start, FLOOR, 0), end=end, upward_x=step)

# Four candidate window patches follow the community coordinates. No spawn/landing
# positions are inferred from these patches, and no window controller is bound yet.
anchors = json.loads((ROOT / 'docs/research/prison/extracted/window-reference-anchors.json').read_text())
room = next(r for r in anchors['rooms'] if r['name_as_stated'] == 'Cell Blocks')
for w in room['windows']:
    a = w['source_anchor_blocks']
    x, y, z = int(a[0]), int(a[1]), int(a[2] // 1)
    for dz in [-1, 0, 1]:
        for dy in [0, 1]:
            setblock(x, y + dy, z + dz, 126)
    feature('unbound_window_reference', a, ordinal=w['ordinal_as_stated'])

# End shop/door substrates are separate candidates, with no invented floating text.
for x, target in [(X0, 'shower_room'), (X1, 'corridors')]:
    box(x, FLOOR + 1, -2, x, FLOOR + 4, 2, 42)
    button_x = x + (1 if x == X0 else -1)
    setblock(button_x, FLOOR + 2, 0, 77, 1 if x == X0 else 2)
    feature('unbound_door_candidate', (x, FLOOR + 1, 0), target=target)

if args.include_corridors:
    # Keep the measured observations and chosen construction dimensions separate.
    # Wiki: Corridors follows Cell Block; six paid room entrances; a guard-like
    # side room contains Faded Yellow Key Pass. Video 140/160/180 s shows the
    # white entry passage; 155/165/185/240 s the orange lobby and barred stairs;
    # 245/250/275/674 s the wooden upper gallery and teleporter.
    def shell(x0, z0, x1, z1, floor, ceiling, wall, data=0, flooring=98):
        box(x0, floor, z0, x1, ceiling, z1, wall, data)
        box(x0 + 1, floor + 1, z0 + 1, x1 - 1, ceiling - 1, z1 - 1, 0)
        box(x0, floor, z0, x1, floor, z1, flooring)
        box(x0, ceiling, z0, x1, ceiling, z1, 98)

    # Lower lobby and its T branches. These dimensions remain candidate values;
    # no coordinates are promoted into an active spatial profile here.
    shell(104, -8, 125, 13, FLOOR, 76, 159, 1)
    shell(110, -24, 117, -7, FLOOR, 76, 159, 1)
    shell(124, -3, 136, 4, FLOOR, 76, 159, 1)
    for x0, z0, x1, z1 in [(110, -8, 117, -7), (124, -3, 125, 4)]:
        box(x0 + 1, FLOOR + 1, z0, x1 - 1, 75, z1, 0)
    # White/black entry vestibule, flush with the Cell Block end wall.
    shell(96, -3, 105, 3, FLOOR, 75, 155)
    for z in [-3, 3]:
        box(97, FLOOR + 1, z, 104, FLOOR + 2, z, 159, 15)
    box(96, FLOOR + 1, -1, 105, FLOOR + 4, 1, 0)
    # Widen the central lower lobby without erasing the perimeter walls.
    for z in [-8, 13]:
        box(105, 74, z, 124, 75, z, 24)
        box(105, 71, z, 124, 71, z, 5)
    for x in [104, 125]:
        box(x, 74, -7, x, 75, 12, 24)
        box(x, 71, -7, x, 71, 12, 5)
    box(104, 71, -1, 105, 74, 1, 0)
    box(125, 71, -2, 125, 75, 3, 0)
    box(111, 71, -8, 116, 75, -7, 0)

    # Barred side room, on the right of the entry in this candidate orientation.
    # The Wiki identifies a room, not a single fixed part spawn coordinate.
    shell(105, 5, 110, 12, FLOOR, 76, 159, 1)
    box(105, 72, 6, 105, 74, 11, 101)
    box(105, 71, 7, 105, 73, 8, 0)
    box(107, 71, 10, 109, 71, 10, 126, 8)
    feature('part_search_room_candidate', (107, 71, 8),
        part='faded_yellow_key_pass', fixed_spawn=False, source_seconds=[140, 145])

    # Upper wooden corridor. Iron trapdoor lighting and pale ceiling strips are
    # visible in the footage; exact palette/block orientation is still a study.
    shell(110, -24, 119, 14, UPPER, 83, 159, 12, flooring=5)
    shell(118, -5, 138, 3, UPPER, 83, 159, 12, flooring=5)
    box(118, UPPER + 1, -4, 119, 82, 2, 0)
    for z in range(-21, 13, 5):
        box(111, 83, z, 118, 83, z, 24)
        setblock(114, 82, z, 169)
        setblock(114, 81, z, 167, 8)
    for z in [-24, 14]:
        box(111, 78, z, 118, 78, z, 5)

    # Seven full rises between candidate floors Y70/Y77. Clear the shaft after
    # making both floors so the flight is physically connected to the gallery.
    box(112, 71, -1, 114, 82, 7, 0)
    box(112, 70, 0, 114, 70, 7, 98)
    for i in range(7):
        z, y = 6 - i, 71 + i
        box(112, 71, z, 114, y - 1, z, 98)
        box(112, y, z, 114, y, z, 109, 3)
    box(112, UPPER, -2, 114, UPPER, -1, 5)
    for z in range(0, 7):
        setblock(115, 72 + 6 - z, z, 101)
    feature('corridors_stair_candidate', (113, 71, 7),
        upper_landing=[113, 78, -2], source_seconds=[150, 165, 170, 670, 672])

    # Only the entrances are represented. Their rooms await their own surveys.
    # Key/price is sourced independently of these candidate physical positions.
    door_specs = [
        ('visitors_room', (136, 71, 0), 'green_key_pass', 750, 'x'),
        ('cafeteria', (121, 71, 13), 'green_key_pass', 750, 'z'),
        ('library', (119, 78, -17), 'yellow_key_pass', 750, 'x'),
        ('monitor_room', (110, 78, 0), 'yellow_key_pass', 750, 'x'),
        ('medical_bay', (114, 78, 14), 'yellow_key_pass', 750, 'z'),
    ]
    for target, (x, y, z), key, price, axis in door_specs:
        box(x if axis == 'x' else x - 1, y, z if axis == 'z' else z - 1,
            x if axis == 'x' else x + 1, y + 3, z if axis == 'z' else z + 1, 42)
        feature('unbound_door_candidate', (x, y, z), target=target,
            key=key, price_gold=price)
    for kind, at, seconds in [
        ('leather_chest_boots_shop', (120, 71, 8), [155, 160, 260]),
        ('shotgun_shop', (117, 71, 9), [170, 175]),
        ('sniper_shop', (134, 78, -4), [250, 275]),
        ('teleporter', (114, 78, -12), [250, 676]),
    ]:
        feature('unbound_' + kind, at, source_seconds=seconds)
    feature('open_cell_block_corridors_connection', (96, 71, 0),
        scope='Construction study only; an actual keyed door is required in the final profile.',
        key='green_key_pass', price_gold=500, source_seconds=[130, 140, 180])
    feature('room_dependency', (121, 71, 13), target='kitchen', via='cafeteria',
        key='green_key_pass', price_gold=500,
        scope='Wiki adjacency only; the Kitchen entrance geometry is not built yet.')

# Encode only this new geometry; import the established NBT codec, never an old world.
chunk_blocks = collections.defaultdict(dict)
for (x, y, z), state in blocks.items():
    chunk_blocks[x // 16, z // 16][x, y, z] = state
regions = collections.defaultdict(dict)
expected = {}
for (cx, cz), values in sorted(chunk_blocks.items()):
    sections = []
    for sy in sorted({p[1] // 16 for p in values}):
        ids, data = bytearray(4096), bytearray(2048)
        for (x, y, z), (bid, meta) in values.items():
            if y // 16 != sy:
                continue
            i = ((y % 16) << 8) | ((z % 16) << 4) | (x % 16)
            ids[i] = bid
            data[i // 2] |= meta << (4 * (i % 2))
        sections.append(T(10, dict(Y=T(1, sy), Blocks=T(7, bytes(ids)), Data=T(7, bytes(data)),
            BlockLight=T(7, bytes(2048)), SkyLight=T(7, bytes([255]) * 2048))))
    heights = [max((y + 1 for x, y, z in values if x % 16 == lx and z % 16 == lz), default=0)
        for lz in range(16) for lx in range(16)]
    level = dict(xPos=T(3, cx), zPos=T(3, cz), LastUpdate=T(4, 0), InhabitedTime=T(4, 0),
        TerrainPopulated=T(1, 1), LightPopulated=T(1, 0), Sections=T(9, (10, sections)),
        HeightMap=T(11, heights), Biomes=T(7, bytes([1]) * 256),
        Entities=T(9, (10, [])), TileEntities=T(9, (10, [])))
    root = T(10, {'Level': T(10, level)})
    encoded = nbt.encode('', root)
    assert nbt.encode(*nbt.Reader(encoded).root()) == encoded
    regions[cx // 32, cz // 32][(cx % 32) + (cz % 32) * 32] = encoded
    expected[cx, cz] = nbt.signature(level)

data = dict(LevelName=T(8, 'Prison room study - incomplete'), version=T(3, 19133),
    RandomSeed=T(4, 0), generatorName=T(8, 'flat'), generatorVersion=T(3, 0),
    generatorOptions=T(8, '3;0;1;'), GameType=T(3, 2), initialized=T(1, 1), allowCommands=T(1, 1),
    SpawnX=T(3, 75), SpawnY=T(3, 71), SpawnZ=T(3, 0), Time=T(4, 6000), DayTime=T(4, 6000),
    SizeOnDisk=T(4, 0), LastPlayed=T(4, 0), Difficulty=T(1, 2), raining=T(1, 0), thundering=T(1, 0))
data['GameRules'] = T(10, {k: T(8, v) for k, v in dict(doMobSpawning='false',
    doDaylightCycle='false', doFireTick='false', randomTickSpeed='0', mobGriefing='false',
    keepInventory='true', commandBlockOutput='false').items()})
OUT.mkdir(parents=True, exist_ok=True)
(OUT / 'region').mkdir(exist_ok=True)
(OUT / 'level.dat').write_bytes(gzip.compress(nbt.encode('', T(10, {'Data': T(10, data)})), mtime=0))
for (rx, rz), chunks in regions.items():
    (OUT / 'region' / f'r.{rx}.{rz}.mca').write_bytes(nbt.write_region(chunks))

# Read emitted Anvil chunks back through the existing codec and compare every block/data.
actual = {}
for path in (OUT / 'region').glob('*.mca'):
    raw = path.read_bytes()
    for i in range(1024):
        row = nbt.loadchunk(raw, i)
        if not row:
            continue
        level = row[1].v['Level'].v
        key = nbt.val(level, 'xPos'), nbt.val(level, 'zPos')
        assert nbt.signature(level) == expected[key]
        for section in nbt.members(level, 'Sections'):
            s = section.v
            for i, bid in enumerate(s['Blocks'].v):
                if bid:
                    pos = (key[0] * 16 + (i & 15), nbt.val(s, 'Y') * 16 + (i >> 8),
                        key[1] * 16 + ((i >> 4) & 15))
                    actual[pos] = bid, nbt.nib(s['Data'].v, i)
assert actual == blocks
prefix = 'cell-block-corridors' if args.include_corridors else 'cell-block'
report = dict(status='partial_room_construction_candidate', original_world=False,
    minecraft_executed=False, released=False,
    region='cell_block_and_corridors' if args.include_corridors else 'cell_block', blocks=len(blocks),
    chunks=len(expected), block_roundtrip_identical=True,
    included_regions=['cell_block', 'corridors'] if args.include_corridors else ['cell_block'],
    bounds=[min(p[0] for p in blocks), min(p[1] for p in blocks), min(p[2] for p in blocks),
        max(p[0] for p in blocks), max(p[1] for p in blocks), max(p[2] for p in blocks)],
    source_frames_seconds=[15, 33, 36, 57, 72, 84, 87],
    sources=['https://www.bilibili.com/video/BV1U4421S71a/', anchors['source_url']],
    assumptions=['Floor Y70 and upper floor Y77 need original feet-height verification.',
        'Cell bay pitch/count, widths, steps and curb heights are reconstruction candidates.',
        'Palette matched visually to vanilla 1.8.9 textures, not a decoded original block list.',
        'Door/window patches are unbound candidates; no gameplay/shop positions are adopted.',
        'Included rooms are construction studies; complete Prison and native acceptance remain required.'],
    features=features)
if args.include_corridors:
    report['source_frames_seconds'] = sorted(set(report['source_frames_seconds'] +
        [second for f in features for second in f.get('source_seconds', [])]))
    report['sources'].append('https://w.atwiki.jp/hypixeljp/pages/225.html')
    report['source_files'] = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
        for p in [ROOT / 'docs/research/prison/extracted/jp-prison.txt',
            ROOT / 'docs/research/prison/extracted/prison-map-content-candidates.json',
            ROOT / 'docs/research/prison/extracted/normal-video-area-samples.json']}
    report['assumptions'].append('Corridors footprints, stair orientation, material IDs and door '
        'coordinates are reconstruction candidates. Source observations are recorded in '
        'docs/research/prison/走廊施工核对.md. No neighboring room is represented by a doorway alone.')
nbt.jsonsave(OUT.parent / (prefix + '-report.json'), report)
nbt.jsonsave(OUT.parent / (prefix + '-blocks.json'), [[*p, *v] for p, v in sorted(blocks.items())])
print(json.dumps({k: report[k] for k in ['status', 'blocks', 'chunks', 'block_roundtrip_identical',
    'minecraft_executed', 'released']}, indent=2))

#!/usr/bin/env python3
"""Inspect the downloaded Prison world offline, without altering source blocks."""
import collections
import datetime
import gzip
import hashlib
import importlib.util
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / 'docs/research/prison'
SOURCE = BASE / 'assets/Prison.zip'
OUT = BASE / 'extracted'
WORLD = ROOT / 'build/prison/downloaded-world/Prison'
EXPECTED_SHA = '43bbf131933d77096cf1ba624d75455d3248c5df03d0298be1187c74e2b0eb50'
spec = importlib.util.spec_from_file_location(
    'legacy_nbt', ROOT / 'docs/implementation-kit/working-profile/scripts/convert-map.py')
n = importlib.util.module_from_spec(spec)
spec.loader.exec_module(n)


def plain(tag):
    if tag.t == 10:
        return {k: plain(v) for k, v in tag.v.items()}
    if tag.t == 9:
        return [plain(v) for v in tag.v[1]]
    if tag.t == 7:
        return list(tag.v)
    return tag.v


def text_line(raw):
    if not raw:
        return ''
    value = json.loads(raw)

    def flatten(v):
        if isinstance(v, str):
            return v
        if isinstance(v, list):
            return ''.join(flatten(x) for x in v)
        return v.get('text', '') + flatten(v.get('extra', []))
    return flatten(value)


assert hashlib.sha256(SOURCE.read_bytes()).hexdigest() == EXPECTED_SHA
blocks = {}
chunks = []
entities = []
tiles = []
ids = collections.Counter()
versions = collections.Counter()
with zipfile.ZipFile(SOURCE) as archive:
    assert archive.testzip() is None
    assert set(archive.namelist()) == {
        'Prison/region/', 'Prison/region/r.-1.-1.mca', 'Prison/region/r.-1.0.mca',
        'Prison/region/r.0.-1.mca', 'Prison/region/r.0.0.mca', 'Prison/level.dat'}
    WORLD.mkdir(parents=True, exist_ok=True)
    for entry in archive.infolist():
        if entry.is_dir():
            continue
        target = WORLD / Path(entry.filename).relative_to('Prison')
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(archive.read(entry))
        if not entry.filename.endswith('.mca'):
            continue
        raw = archive.read(entry)
        for index in range(1024):
            row = n.loadchunk(raw, index)
            if row is None:
                continue
            name, root = row
            encoded = n.encode(name, root)
            assert n.encode(*n.Reader(encoded).root()) == encoded
            c = root.v['Level'].v
            cx, cz = n.val(c, 'xPos'), n.val(c, 'zPos')
            region_x, region_z = map(int, Path(entry.filename).name.split('.')[1:3])
            assert cx // 32 == region_x and cz // 32 == region_z
            assert index == cx % 32 + (cz % 32) * 32
            versions[str(n.val(root.v, 'DataVersion', n.val(c, 'DataVersion')))]+=1
            block_count = 0
            for section in n.members(c, 'Sections'):
                s = section.v
                assert len(s['Blocks'].v) == 4096 and len(s['Data'].v) == 2048
                for i, low in enumerate(s['Blocks'].v):
                    bid = low + (n.nib(n.val(s, 'Add', b''), i) << 8)
                    assert 0 <= bid <= 197, (cx, cz, bid)
                    if bid:
                        p = cx * 16 + (i & 15), n.val(s, 'Y') * 16 + (i >> 8), cz * 16 + ((i >> 4) & 15)
                        assert p not in blocks
                        blocks[p] = bid, n.nib(s['Data'].v, i)
                        ids[bid] += 1
                        block_count += 1
            chunks.append(dict(chunk=[cx, cz], blocks=block_count, block_state_sha256=n.signature(c)))
            entities.extend(plain(e) for e in n.members(c, 'Entities'))
            tiles.extend(plain(t) for t in n.members(c, 'TileEntities'))
    level = plain(n.Reader(gzip.decompress(archive.read('Prison/level.dat'))).root()[1])

signs = [dict(position=[t['x'], t['y'], t['z']],
              lines=[text_line(t.get('Text' + str(i), '')) for i in range(1, 5)])
         for t in tiles if t['id'] == 'Sign']
anchors = json.loads((OUT / 'window-reference-anchors.json').read_text())
window_checks = []
for room in anchors['rooms']:
    for window in room['windows']:
        x, y, z = window['source_anchor_blocks']
        nearby = [[px, py, pz, bid, data]
                  for (px, py, pz), (bid, data) in blocks.items()
                  if abs(px + .5 - x) <= 1 and abs(py - y) <= 1 and abs(pz + .5 - z) <= 1]
        # These observations establish coordinate overlap, not a spawn/repair binding.
        window_checks.append(dict(room=room['name_as_stated'], ordinal=window['ordinal_as_stated'],
                                  source_anchor=[x, y, z], nearby_blocks=nearby))

files = [dict(path=str(p.relative_to(WORLD)), bytes=p.stat().st_size,
              sha256=hashlib.sha256(p.read_bytes()).hexdigest())
         for p in sorted(WORLD.rglob('*')) if p.is_file()]
report = dict(
    status='downloaded_world_offline_audit_passed',
    source_url='https://mega.nz/folder/zigm2SIb#tYUOFzpdng-PBsOx5cr85Q',
    discovery_url='https://github.com/nightlibra/hypixel-assets',
    archive_path='Hypixel Map Archive/!Hypixel Maps/Arcade Games/Regular Games/Zombies Maps/Prison.zip',
    archive_handle='KuxGxbQD', source_archive_sha256=EXPECTED_SHA,
    archive_node_timestamp_utc=datetime.datetime.fromtimestamp(1745005134, datetime.timezone.utc).isoformat(),
    timestamp_scope='Archive upload metadata; not the game/map version.',
    source_identity='Community archive; not an authenticated official world or certified June 2024 revision.',
    format='Legacy numeric Blocks/Data Anvil; no DataVersion; all block IDs <=197; legacy entity/tile IDs.',
    chunks=len(chunks), nonempty_chunks=sum(c['blocks'] > 0 for c in chunks),
    nonair_blocks=len(blocks), block_ids=dict(sorted(ids.items())), data_versions=dict(versions),
    bounds={axis:[min(p[i] for p in blocks), max(p[i] for p in blocks)] for i, axis in enumerate('xyz')},
    entity_ids=dict(collections.Counter(e['id'] for e in entities)),
    tile_entity_ids=dict(collections.Counter(t['id'] for t in tiles)),
    window_reference_anchors=len(window_checks),
    window_anchors_with_nearby_blocks=sum(bool(w['nearby_blocks']) for w in window_checks),
    original_level=level, original_world=str(WORLD.relative_to(ROOT)), files=files,
    source_world_bytes_preserved=True, native_loaded_in_this_offline_check=False,
    native_validation_report='native-map-survey.json',
    remaining=['Original-server revision and complete block fidelity not certified.',
               'Downloaded spawn is Y256; gameplay spawn must be surveyed before use.',
               'Author floor-plan outlines at Y30..47 and model samples near Y56 remain in source template.',
               'Window spawn/repair sides, shop/part bindings and native lighting not accepted yet.'])
n.jsonsave(OUT / 'downloaded-map-audit.json', report)
n.jsonsave(OUT / 'downloaded-map-chunks.json', chunks)
n.jsonsave(OUT / 'downloaded-map-signs.json', signs)
n.jsonsave(OUT / 'downloaded-map-entities.json', entities)
n.jsonsave(OUT / 'downloaded-map-tile-entities.json', tiles)
n.jsonsave(OUT / 'downloaded-map-window-overlap.json', window_checks)
n.jsonsave(OUT / 'downloaded-map-template-manifest.json',
           dict(schemaVersion=1, templateId='prison_v1', files=files))

# Saved armor-stand assemblies provide measured model poses, including six real
# teleporter pads and a separate author sample. Never infer active pad bounds.
pad_parts=collections.defaultdict(list)
for index,e in enumerate(entities):
    helmet=e['Equipment'][4]
    if helmet.get('id') in ('minecraft:coal_block', 'minecraft:stained_hardened_clay'):
        x,y,z=e['Pos']; pad_parts[round(y, 4)].append((index,e))
pad_models=[]
for height,remaining in pad_parts.items():
    remaining=remaining[:]
    while remaining:
        group=[remaining.pop(0)]
        changed=True
        while changed:
            changed=False
            for item in remaining[:]:
                if any(sum((item[1]['Pos'][i]-other[1]['Pos'][i])**2 for i in (0,2)) < 2
                       for other in group):
                    group.append(item); remaining.remove(item); changed=True
        assert len(group)==12, (height,len(group))
        center=[sum(e['Pos'][i] for _,e in group)/12 for i in range(3)]
        pad_models.append(dict(armor_stand_centroid=center, entity_indices=[i for i,_ in group],
                               role='author_sample' if height<58 else 'map_pad',
                               interaction_bounds_verified=False))
assert len(pad_models)==7 and sum(p['role']=='map_pad' for p in pad_models)==6
n.jsonsave(OUT / 'downloaded-map-model-survey.json',
           dict(status='saved_geometry_only', native_model_visual_acceptance=False, teleporter_models=pad_models,
                all_poses_and_equipment='downloaded-map-entities.json',
                turret_and_quantum_turret_samples='Author sample entities near (12.5,56,-24.5) and (28.5,56,-24.5).'))

# Coordinate cutaways omit barriers from the image only. Source world is untouched.
from PIL import Image, ImageDraw
columns = collections.defaultdict(list)
for (x, y, z), (bid, data) in blocks.items():
    if bid != 166:
        columns[x, z].append((y, bid, data))
palette = {1:(138,138,138), 2:(95,135,60), 3:(110,85,55), 5:(155,120,75),
           18:(55,115,50), 17:(95,75,45), 12:(215,205,150), 35:(150,130,130),
           42:(210,215,220), 43:(160,160,160), 44:(160,160,160), 45:(155,80,65),
           95:(130,175,185), 98:(125,130,125), 101:(180,185,195), 112:(80,40,40),
           155:(225,220,210), 159:(140,120,105), 168:(80,140,125), 169:(185,225,220)}
xmin, xmax = report['bounds']['x']; zmin, zmax = report['bounds']['z']
scale = 3; width=(xmax-xmin+1)*scale; height=(zmax-zmin+1)*scale
for floor, limits in [('surface', [72, 79, 107]), ('underground', [63, 65, 68]),
                      ('author-study', [35, 43, 58])]:
    canvas=Image.new('RGB', (3*(width+36), height+70), (24,26,31)); draw=ImageDraw.Draw(canvas)
    for panel, limit in enumerate(limits):
        ox=panel*(width+36)+18; oz=35
        draw.text((ox,10), f'Prison: cut Y <= {limit} (barriers hidden)', fill='white')
        for (x,z), values in columns.items():
            best=max((v for v in values if v[0] <= limit), default=None)
            if best:
                y,bid,data=best; color=palette.get(bid,(110,120,125))
                shade=max(.35,min(1,.65+(y-limit)*.015));color=tuple(int(v*shade) for v in color)
                px=ox+(x-xmin)*scale;pz=oz+(z-zmin)*scale
                draw.rectangle((px,pz,px+scale-1,pz+scale-1),fill=color)
        for x in range(0,xmax+1,25):
            px=ox+(x-xmin)*scale;draw.text((px,oz+height+5),str(x),fill='white')
        for z in range(-50,zmax+1,25):
            pz=oz+(z-zmin)*scale;draw.text((ox,pz),str(z),fill='white')
    canvas.save(BASE / f'assets/downloaded-map-{floor}.png')
print(json.dumps({k:report[k] for k in ['status','chunks','nonempty_chunks','nonair_blocks','bounds',
                                      'entity_ids','tile_entity_ids','window_anchors_with_nearby_blocks']},ensure_ascii=False))

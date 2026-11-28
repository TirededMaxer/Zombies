"""Retain only getP() anchors from the pinned community client source.

These positions locate window references. They are not mob spawn feet, board
blocks, safe landings or reconstructed-world evidence.
"""
from pathlib import Path
import hashlib
import json
import re

root = Path(__file__).resolve().parents[2]
source = root / 'docs/research/prison/sources/zu-Room.java.txt'
text = source.read_text()
consumer = root / 'docs/research/prison/sources/zu-SLA.java.txt'
consumer_text = consumer.read_text()
assert re.search(r'playerCoords\[i\]\s*\*\s*2\s*-\s*window\.getXYZ\(\)\[i\]', consumer_text), \
    'Window coordinate unit convention needs rechecking'
section = text.split('getP() {', 1)[1].split('public String getName()', 1)[0]
rooms = []
for match in re.finditer(r'new Room\("([^"]+)", "([^"]+)", new Window\[\]\{(.*?)\}\)',
                         section, re.S):
    points = []
    for window in re.finditer(r'new Window\((\d+),\s*(-?\d+),\s*(-?\d+),\s*(-?\d+)\)', match[3]):
        raw = list(map(int, window.groups()[1:]))
        points.append({'ordinal_as_stated': int(window[1]),
                       'reference_anchor': raw,
                       'source_anchor_blocks': [value / 2 for value in raw]})
    rooms.append({'name_as_stated': match[1], 'alias_as_stated': match[2], 'windows': points})
assert len(rooms) == 22, 'Incomplete Prison room extraction'
out = {
    'status': 'community_reference_anchors_not_runtime_geometry',
    'source_url': 'https://github.com/Stachelbeere1248/zombies-utils/blob/485607b3245c7889cc897fd232c2098a05476eac/src/main/java/com/github/stachelbeere1248/zombiesutils/game/windows/Room.java',
    'source_sha256': hashlib.sha256(source.read_bytes()).hexdigest(),
    'coordinate_convention': {
        'raw_units_per_block': 2,
        'proof_source': str(consumer.relative_to(root)),
        'proof_sha256': hashlib.sha256(consumer.read_bytes()).hexdigest(),
        'normalization': 'source_anchor_blocks = reference_anchor / 2',
        'origin_rotation_mirror': 'Not independently verified against the original Prison world.',
        'runtime_limit': 'At this pinned revision SLA selects an empty room array for PRISON. getP() is dormant reference data, not proof of live Prison window coverage.',
    },
    'rooms': rooms,
    'scope': 'Prison getP() only. Raw integers are half-block units, not block coordinates. Source aliases are not unique IDs. No assumptions about current window coverage, board states, spawn feet or landing clearance.',
}
target = root / 'docs/research/prison/extracted/window-reference-anchors.json'
target.write_text(json.dumps(out, ensure_ascii=False, indent=2) + '\n')
print(json.dumps({'rooms': len(rooms), 'window_references': sum(len(r['windows']) for r in rooms)}))

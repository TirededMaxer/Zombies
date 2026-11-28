#!/usr/bin/env python3
"""Check construction-study routes using emitted legacy block states.

This is an offline 0.6 x 1.8 player clearance check with half-block horizontal
steps. It does not replace native collision, mob navigation or source comparison.
"""
import collections
import functools
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / 'build/prison/world-draft'
blocks = {(x, y, z): (b, d) for x, y, z, b, d in
          json.loads((BASE / 'cell-block-corridors-blocks.json').read_text())}


@functools.lru_cache(None)
def shapes(x, y, z):
    b, d = blocks.get((x, y, z), (0, 0))
    if b in (0, 65, 77):
        return ()
    if b in (44, 126):
        return ((x, y + (.5 if d & 8 else 0), z,
                 x + 1, y + (1 if d & 8 else .5), z + 1),)
    if b in (67, 109):
        assert not d & 4, 'Upside-down stairs not used in this route study'
        a = (x, y, z, x + 1, y + .5, z + 1)
        x0, z0, x1, z1 = x, z, x + 1, z + 1
        direction = d & 3
        if direction == 0:
            x0 += .5
        elif direction == 1:
            x1 -= .5
        elif direction == 2:
            z0 += .5
        else:
            z1 -= .5
        return (a, (x0, y + .5, z0, x1, y + 1, z1))
    if b == 26:
        return ((x, y, z, x + 1, y + .5625, z + 1),)
    if b == 167:
        assert not d & 4, 'Open trapdoors need a separate shape'
        return ((x, y + (.8125 if d & 8 else 0), z,
                 x + 1, y + (1 if d & 8 else .1875), z + 1),)
    # Bars are deliberately full cubes for this conservative route check. None
    # of the intended routes needs to squeeze around their narrow native shape.
    return ((x, y, z, x + 1, y + 1, z + 1),)


def nearby(px, pz, lo, hi):
    for x in range(math.floor(px - .3), math.floor(px + .3) + 1):
        for z in range(math.floor(pz - .3), math.floor(pz + .3) + 1):
            for y in range(math.floor(lo) - 1, math.floor(hi) + 1):
                for s in shapes(x, y, z):
                    if s[0] < px + .3 and s[3] > px - .3 and s[2] < pz + .3 and s[5] > pz - .3:
                        yield s


def standing(ix, iz, previous):
    px, pz = ix / 2 + .25, iz / 2 + .25
    faces = [s[4] for s in nearby(px, pz, previous - .6, previous + .6)
             if previous - .60001 <= s[4] <= previous + .60001]
    if not faces:
        return None
    feet = max(faces)
    if any(s[1] < feet + 1.8 - 1e-6 and s[4] > feet + 1e-6
           for s in nearby(px, pz, feet, feet + 1.8)):
        return None
    return feet


def route(name, start, target):
    start = (round((start[0] - .25) * 2), round((start[2] - .25) * 2), start[1])
    assert standing(*start) == start[2], ('Blocked route start', name, start)
    queue = collections.deque([start])
    parents = {start: None}
    found = None
    while queue:
        node = queue.popleft()
        x, z, y = node
        if abs(x / 2 + .25 - target[0]) < .3 and abs(z / 2 + .25 - target[2]) < .3 and abs(y - target[1]) < .01:
            found = node
            break
        for dx, dz in [(1, 0), (-1, 0), (0, 1), (0, -1)]:
            nx, nz = x + dx, z + dz
            if not (88 <= nx / 2 <= 138 and -24 <= nz / 2 <= 14):
                continue
            ny = standing(nx, nz, y)
            candidate = (nx, nz, ny)
            if ny is not None and candidate not in parents:
                parents[candidate] = node
                queue.append(candidate)
    assert found is not None, ('No clear construction route', name, len(parents))
    path = []
    while found is not None:
        x, z, y = found
        path.append([x / 2 + .25, y, z / 2 + .25])
        found = parents[found]
    return dict(name=name, steps=len(path) - 1, path=path[::-1])


paths = [
    route('cell_block_to_lower_lobby', (90.25, 70.5, -1.75), (122.25, 71, 7.25)),
    route('lower_lobby_to_upper_gallery', (122.25, 71, 7.25), (114.25, 78, -10.75)),
    route('upper_gallery_to_lower_lobby', (114.25, 78, -10.75), (122.25, 71, 7.25)),
]
report = dict(status='offline_player_clearance_only', player_width=.6, player_height=1.8,
    max_step=.6, native_executed=False, source_fidelity_verified=False, routes=paths)
(BASE / 'cell-block-corridors-clearance.json').write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(dict(status=report['status'], routes=[dict(name=p['name'], steps=p['steps'])
    for p in paths]), indent=2))

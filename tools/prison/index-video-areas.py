#!/usr/bin/env python3
"""Turn retained HUD OCR into a source-frame index, keeping uncertain matches explicit."""
import argparse
import collections
import difflib
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
REGIONS = {
    'Cell Block': 'cell_block', 'Corridors': 'corridors', "Visitor's Room": 'visitors_room',
    'Cafeteria': 'cafeteria', 'Kitchen': 'kitchen', 'Shower Room': 'shower_room',
    'Library': 'library', 'Monitor Room': 'monitor_room', 'Medical Bay': 'medical_bay',
    'Yard': 'yard', 'The Courts': 'the_courts', 'Offices': 'offices',
    "Head Manager's Office": 'head_managers_office', 'Alleyway': 'alleyway',
    'Isolation': 'isolation', "Guard's Gunroom": 'guards_gunroom',
    "Guard's Quarters": 'guards_quarters', 'Boiler Room': 'boiler_room',
    'The Deep': 'the_deep', 'Basement Corridor': 'basement_corridor', 'Stockage': 'stockage',
}


def normalized(value):
    return re.sub(r'[^a-z0-9]', '', value.lower())


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--ocr', required=True, type=Path)
parser.add_argument('--video', required=True, type=Path)
parser.add_argument('--url', required=True)
parser.add_argument('--interval', required=True, type=int)
parser.add_argument('--out', required=True, type=Path)
args = parser.parse_args()
samples = []
counts = collections.Counter()
for raw in args.ocr.read_text().splitlines():
    row = json.loads(raw)
    ordinal = int(Path(row['file']).stem.rsplit('-', 1)[1])
    sample = dict(seconds=(ordinal - 1) * args.interval, source_frame=row['file'],
        region_id=None, match='unread', ocr=None)
    if 'error' in row:
        sample['ocr_error'] = row['error']
    candidates = []
    for line in row.get('lines', []):
        # Long Head Manager's Office labels shift the whole sidebar left, sometimes
        # clipping the initial A in the first-pass HUD crop. Retain that distinction.
        match = re.search(r'(?:Area|rea)\s*:\s*(.*)', line['text'], re.IGNORECASE)
        if not match:
            continue
        value = match[1].strip()
        for name, region in REGIONS.items():
            score = difflib.SequenceMatcher(None, normalized(value), normalized(name)).ratio()
            candidates.append((score, name, region, line))
    if candidates:
        score, name, region, line = max(candidates, key=lambda c: c[0])
        sample.update(ocr=line['text'], ocr_confidence=line['confidence'],
            name_similarity=round(score, 5))
        if score >= .82:
            sample.update(region_id=region, name=name,
                match='exact_normalized' if score == 1 else 'fuzzy_candidate')
            counts[region] += 1
    samples.append(sample)
assert len({s['seconds'] for s in samples}) == len(samples)
report = dict(status='ocr_navigation_index_not_geometry_proof', source_url=args.url,
    source_video=str(args.video), source_sha256=hashlib.sha256(args.video.read_bytes()).hexdigest(),
    sampling_interval_seconds=args.interval,
    timing='CFR 30fps, select n=30*interval*k; filename ordinal starts at 1 for time 0.',
    scope='Sampled sidebar labels locate footage for manual building review. Fuzzy candidates '
        'require source-frame inspection. No continuous movement or complete room coverage inferred.',
    region_samples=dict(sorted(counts.items())),
    regions_not_identified=sorted(set(REGIONS.values()) - counts.keys()), samples=samples)
args.out.parent.mkdir(parents=True, exist_ok=True)
args.out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
print(json.dumps(dict(samples=len(samples), identified_regions=len(counts),
    missing=report['regions_not_identified']), indent=2))

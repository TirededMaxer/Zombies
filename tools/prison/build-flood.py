"""Measure a dry basin candidate for source-visible dynamic electrified water; do not fill the world."""
from pathlib import Path
import csv
import hashlib
import json
ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'docs/research/prison/extracted'
floors=E/'region-floor-samples.json'
native=ROOT/'build/prison/native-prepared-map-survey/native-blocks.csv'
blocks={(int(r['x']),int(r['y']),int(r['z'])):(int(r['id']),int(r['data'])) for r in csv.DictReader(native.open())}
samples=[r['feet'] for r in json.loads(floors.read_text()) if r['region_id']=='the_deep' and r['feet'][1]==60]
cells=sorted({(int(p[0]//1),60,int(p[2]//1)) for p in samples})
assert len(cells)==176
assert all(blocks.get(p,(0,0))==(0,0) and blocks.get((p[0],59,p[2]),(0,0))[0] for p in cells)
out=dict(schemaVersion=1,profileId='prison_v1',status='measured_dry_basin_candidate_source_water_boundary_not_certified',
    region_id='the_deep',candidate_surface_blocks_y=60,candidate_water_state=dict(id=9,data=0),cells=[list(p) for p in cells],
    initial_state='All candidate cells are AIR in the downloaded native block survey; buildings/support are preserved.',
    source_observations='docs/research/prison/extracted/boiler-drain-observations.json',
    source_files=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in (floors,native)],
    drain_ticks_candidate=300,drain_timing_scope='KR15 seconds corroborated by visible2026 transition boundaries; not an exact server tick measurement.',
    unresolved=['Candidate is the176 safe dry floor cells at Y60 in The Deep; not all source flood edges/under-furniture cells are certified.',
      'Water surface height and progressive versus instantaneous draining require native/source comparison.',
      'No original electrical damage or warning cooldown is invented here.',
      'Boiler switch and nine original Blaze positions still require binding.'],
    initial_water_native_validated=False,original_flood_cells_certified=False,full_profile_compiled=False,released=False)
path=ROOT/'docs/implementation-kit/prison/data/prison-flood-candidate.json'
path.write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(cells=len(cells),output=str(path.relative_to(ROOT)))))

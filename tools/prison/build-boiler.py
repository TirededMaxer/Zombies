"""Build explicit working boiler bindings; source switch/spawn coordinates remain candidates."""
from pathlib import Path
import hashlib
import json
ROOT=Path(__file__).resolve().parents[2]
floor=ROOT/'docs/research/prison/extracted/region-floor-samples.json'
samples={tuple(r['feet']) for r in json.loads(floor.read_text()) if r['region_id']=='boiler_room'}
sites=[[56.5,62,z] for z in [-7.5,-3.5,3.5,7.5]]+[[60.5,62,z] for z in [-7.5,-3.5]]+[[64.5,62,z] for z in [-3.5,.5,3.5]]
stand=[67.5,62,9.5]
assert tuple(stand) in samples and all(tuple(p) in samples for p in sites)
flood=ROOT/'docs/implementation-kit/prison/data/prison-flood-candidate.json'
out=dict(schemaVersion=1,profileId='prison_v1',status='explicit_working_candidate_original_switch_and_blaze_sites_unconfirmed',
    region_id='boiler_room',button=[68,65,9],button_data=2,selection=[68.9375,65.5,9.5],stand=stand,
    interaction_reach=4.5,drain_ticks=300,blaze_sites=sites,flood_cells=json.loads(flood.read_text())['cells'],
    electrocution=dict(damage=4,entry_grace_ticks=20,damage_period_ticks=20,warning_period_ticks=40,
        scope='Explicit working values, not original measured damage/cadence. Owned dynamic water body contact;4HP per20ticks after20tick continuous-entry grace, no armor reduction, ordinary hurt cooldown/revive immunity. Immediate warning then40tick repeats. Exit/down/disconnect/drain resets exposure.',
        warning_source='You are being electrocuted! Get out of the water!',
        evidence='build/prison/boiler-drain-boundaries/frame-0021.png'),
    provenance='Top of three native wall buttons is a working candidate, not identified as the original source boiler. Nine dry standing samples are engineering encounter placements, not measured source spawns.',
    source_observations='docs/research/prison/extracted/boiler-drain-observations.json',
    inputs=[dict(path=str(p.relative_to(ROOT)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in [floor,flood]],
    original_switch_certified=False,original_blaze_sites_certified=False,original_flood_cells_certified=False,
    native_switch_access_validated=False,native_complete_arena_validated=False,full_profile_compiled=False,released=False)
path=ROOT/'docs/implementation-kit/prison/data/prison-boiler-candidate.json'
path.write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(output=str(path.relative_to(ROOT)),blaze_sites=len(sites),flood_cells=len(out['flood_cells']))))

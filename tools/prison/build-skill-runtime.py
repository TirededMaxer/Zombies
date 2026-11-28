"""Explicit native skill/progression choices, separate from original tooltip identities."""
from pathlib import Path
import json,hashlib
R=Path(__file__).resolve().parents[2]
texture=json.loads((R/'docs/research/prison/extracted/turret-archive-texture-candidate.json').read_text())
value=texture['sample_equipment'][4]['tag']['SkullOwner']['Properties']['textures'][0]['Value']
out=dict(schemaVersion=1,profileId='prison_v1',heal_radius=8,lightning_aim_range=48,lightning_radius=8,
 lightning_max_damage=80,lightning_edge_damage=20,lightning_gold=50,turret_head_texture=value,
 adopted=['Heal radius8, no LOS; source16HP self/8HP nearby living teammates,600tick cooldown.',
 'Lightning uses first visible enemy on native crosshair and its feet as fixed cast center. Radius8 and linear80to20HP falloff; splash LOS, ordinary armor, no headshots/instakill/hit-gold. These geometry/damage interactions are engineering choices.',
 'Lightning50base Gold once per successful committed cast, independently of enemy count; Double Gold doubles this base as shared economy policy. Empty crosshair rejects without cooldown/reward.',
 'Turret placed at current safe feet.5HP ordinary armor, no hit-gold/headshot/instakill, normal kill credit; lifetime persists through owner down/disconnect/round clear until400ticks. Owner cooldown1200ticks persists through skill replacement.',
 'Turret progression is per owner: complete charge while own live turret is on each of six source pads; zero passengers still counts when powered and another destination is available. After all six, that owner has Quantum6shots/sec. Deploy near declared secret wall in open Stockage to unlock shared secret room.',
 'Normal head reuses retained archive candidate matching official photo. Quantum reuses that head with tier label; exact original Quantum texture and poses remain unverified.'],
 sources=['https://w.atwiki.jp/hypixeljp/pages/225.html','https://hypixel.net/threads/june-arcade-zombies-prison-patch-notes.5701277/','docs/research/prison/sources/lightning-skill-original-tooltip.png','docs/research/prison/extracted/kr-weapons-and-skills-candidates.json'],
 original_heal_radius_certified=False,original_lightning_falloff_certified=False,original_progress_scope_certified=False,released=False)
p=R/'docs/implementation-kit/prison/data/prison-skill-runtime.json';p.write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n');print('saved explicit skill runtime')

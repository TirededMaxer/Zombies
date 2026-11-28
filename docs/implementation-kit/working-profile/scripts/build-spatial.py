"""Derive gameplay geometry from the bundled world; never launch Minecraft."""
from pathlib import Path
import json,runpy,collections,math,hashlib
P=Path(__file__).resolve().parents[1];K=P.parent;D=P/'data';lib=runpy.run_path(str(P/'scripts/convert-map.py'))
read=lambda p:json.loads(p.read_text())
def save(n,v):(D/n).write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n')
B={};entities=[];tiles=[];chunks=[]
def plain(t):
 if t.t==10:return {k:plain(v) for k,v in t.v.items()}
 if t.t==9:return [plain(x) for x in t.v[1]]
 if t.t==7:return list(t.v)
 return t.v
for f in sorted((P/'worlds/DeadEnd-1.8.9/region').glob('*.mca')):
 raw=f.read_bytes()
 for i in range(1024):
  q=lib['loadchunk'](raw,i)
  if not q:continue
  c=q[1].v['Level'].v;cx=c['xPos'].v;cz=c['zPos'].v;chunks.append([cx,cz]);entities += [plain(x) for x in lib['members'](c,'Entities')];tiles += [plain(x) for x in lib['members'](c,'TileEntities')]
  for st in lib['members'](c,'Sections'):
   s=st.v;sy=s['Y'].v
   for j,bid in enumerate(s['Blocks'].v):
    if bid:B[(cx*16+(j&15),sy*16+(j>>8),cz*16+((j>>4)&15))]=(bid,lib['nib'](s['Data'].v,j))
def block(n):return B.get(tuple(n),(0,0))
# Conservative grid proxy: retain exact source block states separately for runtime AABB checks.
passable={0,6,27,28,31,32,37,38,39,40,50,55,59,63,65,66,68,69,70,72,75,76,77,83,104,105,106,111,115,131,132,141,142,143,147,148,149,150,157,171,175,176,177}
nodes={(x,y,z) for x in range(-48,59) for z in range(-31,77) for y in range(66,87) if block((x,y-1,z))[0] not in passable|{8,9,10,11,30,81} and block((x,y,z))[0] in passable and block((x,y+1,z))[0] in passable}
def adjacent(n):
 x,y,z=n
 for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
  for dy in [0,1,-1]:
   nn=(x+dx,y+dy,z+dz)
   if nn not in nodes:continue
   if dy==1 and block((x,y+2,z))[0] not in passable:continue
   if dy==-1 and block((nn[0],nn[1]+2,nn[2]))[0] not in passable:continue
   yield nn
components=[];idx={}
for n in sorted(nodes):
 if n in idx:continue
 ci=len(components);q=[n];idx[n]=ci;cells=[]
 while q:
  a=q.pop();cells.append(a)
  for b in adjacent(a):
   if b not in idx:idx[b]=ci;q.append(b)
 components.append(cells)
def nearest(p,cells=nodes):return min(cells,key=lambda n:((n[0]+.5-p[0])**2+4*(n[1]-p[1])**2+(n[2]+.5-p[2])**2,n))
T=read(K/'data/map-layout.json')['template'];labels=collections.defaultdict(collections.Counter)
for w in T['windows']:
 a=w['repairArea']['position1'];b=w['repairArea']['position2'];p=[(a[k]+b[k])/2+(.5 if k!='y' else 1) for k in ['x','y','z']];labels[idx[nearest(p)]][w['area']]+=1
regions=[];regionnodes={};canonical={'Alley':'alley','Hotel':'hotel','Garden':'garden','Apartment':'apartments','Power Station':'power_station','Gallery':'gallery','Office':'office','Roof Top':'rooftop'}
zh={'Alley':'小巷','Hotel':'旅馆','Garden':'花园','Apartment':'公寓','Power Station':'发电站','Gallery':'画廊','Office':'办公室','Roof Top':'屋顶'}
for name,rid in canonical.items():
 candidates=[i for i,c in enumerate(components) if labels[i][name] and len(c)>100]
 assert candidates,(name,'no anchored main component')
 ci=max(candidates,key=lambda i:len(components[i]));cells=sorted(components[ci]);regionnodes[rid]=cells
 regions.append(dict(id=rid,en_name={'Alley':'Alley','Apartment':'Apartments','Roof Top':'Rooftop'}.get(name,name),zh_name=zh[name],name_origin='source names + project translation',component_anchor_votes=dict(labels[ci]),floor_cells=cells,bounds=[[min(n[j] for n in cells),max(n[j] for n in cells)] for j in range(3)],geometry_status='offline connected floor grid; exact movement collision still runtime AABB',initially_open=rid=='alley'))
assert len({idx[tuple(r['floor_cells'][0])] for r in regions})==8
allcells=set(n for cells in regionnodes.values() for n in cells)
def nearest_region(p):
 rows=[(sum((n[j]+(.5 if j!=1 else 0)-p[j])**2*(4 if j==1 else 1) for j in range(3)),rid,n) for rid,cells in regionnodes.items() for n in [nearest(p,cells)]]
 return min(rows)[1:]
def feet(n):return [n[0]+.5,n[1]+(.0625 if block(n)[0]==171 else 0),n[2]+.5]
def volume(v):
 a=v['position1'];b=v['position2']
 return [(x,y,z) for x in range(min(a['x'],b['x']),max(a['x'],b['x'])+1) for y in range(min(a['y'],b['y']),max(a['y'],b['y'])+1) for z in range(min(a['z'],b['z']),max(a['z'],b['z'])+1)]
doors=[]
for i,x in enumerate(T['doors']):
 points=volume(x['position']);doors.append(dict(id='door_'+str(i+1),regions=[canonical[x['area1']],canonical[x['area2']]],price=x['gold'],closed_blocks=[dict(position=p,id=block(p)[0],data=block(p)[1]) for p in points],open_blocks=[dict(position=p,id=0,data=0) for p in points],origin='exact source door volume sampled from converted map; opening to air is project choice',transaction='arena lock; recheck already-open and balance; debit once; clear all blocks same tick; persist opened regions; no repeat charge'))
windows=[]
for i,w in enumerate(T['windows']):
 rid=canonical[w['area']];a=w['repairArea']['position1'];b=w['repairArea']['position2'];p=[(a[k]+b[k])/2+(.5 if k!='y' else 1) for k in ['x','y','z']];landing=nearest(p,regionnodes[rid]);points=volume(w['blocks']);spawn=w['spawnLocation'];start=[spawn[k] for k in ['x','y','z']]
 windows.append(dict(id=f'window_{i+1:02d}',region_id=rid,spawn=start,spawn_yaw=spawn['yaw'],spawn_pitch=spawn['pitch'],source_spawn_block=block([math.floor(c) for c in start]),inside_landing=feet(landing),board_blocks=[dict(position=p,id=block(p)[0],data=block(p)[1]) for p in points],board_order='ascending y, then x, then z; one block per step',origin='modern template placement corroborated against historical world; landing chosen from its connected interior',vault=dict(duration_ticks=12,arc_height=.35,damageable=True,collision='disable ordinary movement only for scheduled vault; endpoint must pass live AABB or retry',trajectory='lerp(spawn,inside_landing,t)+Y(4*.35*t*(1-t))')))
# Five actual paired chest models inside anchored playable rooms. Exclude external template and ordinary scenery chests.
chestpos=[('hotel',[-9,67,23],[-9,67,24]),('apartments',[-8,75,49],[-8,75,50]),('office',[34,75,47],[34,75,48]),('gallery',[39,75,65],[39,75,66]),('power_station',[5,82,49],[5,82,50])]
chests=[]
for rid,a,b in chestpos:
 assert block(a)[0]==block(b)[0]==54
 n=nearest([a[0]+.5,a[1]+1,a[2]+.5],regionnodes[rid]);chests.append(dict(site_id='chest_'+rid,region_id=rid,position=dict(zip(['x','y','z'],a)),pair_blocks=[dict(position=p,id=block(p)[0],data=block(p)[1]) for p in [a,b]],interaction_stand=feet(n),gold=1000,origin='actual paired blocks in historical world + anchored region component',original_server_location_certified=False))
interactions=[]
for kind,key in [('weapon','weaponShops'),('armor','armorShops'),('perk','perkMachines')]:
 for i,x in enumerate(T[key]):
  p=[x['position'][k] for k in ['x','y','z']];rid,n=nearest_region(p)
  interactions.append(dict(id=f'{kind}_{i+1}',kind=kind,region_id=rid,position=p,stand=feet(n),source=x,source_block=block(p)))
for name,p in [('power_switch',[6,83,43]),('team_machine',[-40,83,51]),('ultimate_machine',[16,68,-22])]:
 rid,n=nearest_region(p);interactions.append(dict(id=name,kind=name,region_id=rid,position=p,stand=feet(n),source_block=block(p),origin='template' if name in ['power_switch','team_machine'] else 'project selected location in source region; exact original interaction anchor not measured'))
# Match existing armor-stand geometry to nearest interaction; never substitute decorative skulls for mobs.
models=[]
for i,e in enumerate(entities):
 if e['id']!='ArmorStand':continue
 matches=sorted((sum((e['Pos'][j]-x['position'][j])**2 for j in range(3)),x['id']) for x in interactions)
 d,id=matches[0];models.append(dict(id=f'decoration_{i:03d}',nbt=e,interaction_id=id if d<=9 else None,matching_method='nearest interaction within3 blocks; inspect ambiguous decorations during visual acceptance'))
spawnbase=nearest([18.5,68,27.5],regionnodes['alley']);spawns=[]
for off in [[-1,0,0],[1,0,0],[0,0,-1],[0,0,1]]:
 n=nearest([spawnbase[j]+off[j]+(.5 if j!=1 else 0) for j in range(3)],regionnodes['alley']);spawns.append(dict(position=feet(n),yaw=180,pitch=0))
out=dict(status='map_derived_working_geometry',minecraft_executed=False,regions=regions,doors=doors,windows=windows,chest_sites=chests,interactions=interactions,player_spawns=spawns,
 region_query='for grounded foot XYZ: find exact XZ floor cell within vertical span [surface,surface+2.9); otherwise nearest floor cell <=3 blocks in 3D, only if live collision path is unobstructed; tie region ID; outside if none. Floor grid is an offline proxy, not exact vanilla collision.',
 collision_policy='retain every original ID/data; use live1.8.8 block AABBs for movement/spawn clearance, stairs/slabs/fences/trapdoors. Do not implement collision using this coarse plot.',
 gameplay_bounds=dict(x=[-48,58],y=[65,89],z=[-31,76]),outside_action='return living player to last validated interior foot position; reset fall distance; never make out-of-bounds a shortcut',
 corrected_chest=dict(rejected_position=[33,75,54],actual_block=[126,9],replacement_position=[34,75,47],additional_actual_pair=[5,82,49],reason='old fourth point is a slab; five candidate paired chest sites selected from real world blocks'),
 model_catalog='map-models-adopted.json',world_reset='clone immutable bundled template to unique match directory; restore door/window states from saved exact IDs/data; remove arena-tagged entities only; discard match copy after all players leave',lighting='fixed time18000, clear weather; let1.8 engine recompute marked lighting on preload; do not infer RGB from screenshots',templates='outside-playable machine mockups at x43..50,z-23..2,y81+ remain archival world geometry but are unreachable and have no handlers',
 remaining_runtime_checks=['exact slab/stair collision and head clearance','all vault paths','skin/head rendering','floor-grid query near door thresholds and jumping','ultimate/rocket exact visual anchor refinement'])
save('spatial-adopted.json',out);save('map-models-adopted.json',dict(status='actual_converted_entity_nbt',armor_stands=models,paintings=[e for e in entities if e['id']=='Painting'],tile_entities=tiles,model_reference='Equipment order hand,boots,leggings,chestplate,helmet; preserve Pose/Rotation/SkullOwner exactly',render_policy='retain archive decorations; spawn gameplay labels separately; do not display external template signs as game UI'))
# Lightweight engineering plot derived from exact blocks; no AI-generated reconstruction.
colors={'alley':'#d1ac5a','hotel':'#638ecc','garden':'#619a65','apartments':'#b183bb','power_station':'#ce735d','gallery':'#63b8b4','office':'#b6b981','rooftop':'#aaaee4'}
s=5;panel=116*s;svg=[f'<svg xmlns="http://www.w3.org/2000/svg" width="{panel*3}" height="650" viewBox="0 0 {panel*3} 650"><rect width="100%" height="100%" fill="#17212a"/>']
for j,y in enumerate([68,76,83]):
 ox=j*panel;svg.append(f'<text x="{ox+12}" y="20" fill="white" font-family="sans-serif">World blocks Y={y} / offline floor regions</text>')
 for x in range(-50,66):
  for z in range(-34,84):
   bid=block((x,y,z))[0]
   if bid:svg.append(f'<rect x="{ox+(x+50)*s}" y="{35+(z+34)*s}" width="{s}" height="{s}" fill="'+('#f08050' if bid==54 else '#66717b')+'"/>')
 for rid,cells in regionnodes.items():
  for x,fy,z in cells:
   if abs(fy-y)<=1:svg.append(f'<rect x="{ox+(x+50)*s}" y="{35+(z+34)*s}" width="{s}" height="{s}" fill="{colors[rid]}" opacity=".65"/>')
 for rid,a,b in chestpos:
  if abs(a[1]+1-y)<=1:svg.append(f'<text x="{ox+(a[0]+50)*s}" y="{35+(a[2]+34)*s}" fill="white" font-size="10">{rid} chest</text>')
svg.append('</svg>');(P/'地图分层定位.svg').write_text(''.join(svg))
print(json.dumps(dict(regions=len(regions),floor_cells=len(allcells),doors=len(doors),windows=len(windows),chest_sites=len(chests),armor_stands=len(models))))

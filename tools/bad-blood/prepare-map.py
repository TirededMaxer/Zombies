"""Convert the public pre-flattening Bad Blood reconstruction without launching Minecraft."""
from pathlib import Path
import importlib.util, zipfile, gzip, json, hashlib, collections
ROOT=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location('legacy_nbt',ROOT/'docs/implementation-kit/working-profile/scripts/convert-map.py')
n=importlib.util.module_from_spec(spec);spec.loader.exec_module(n)
SOURCE=ROOT/'docs/research/bad-blood/assets/Zombies-Bad-Blood-1.2.zip'
OUT=ROOT/'docs/implementation-kit/bad-blood/worlds/BadBlood-1.8.9'
REPORT=ROOT/'docs/research/bad-blood/sources'
TILES={'skull':'Skull','chest':'Chest','sign':'Sign','hopper':'Hopper','banner':'Banner','noteblock':'Music','bed':None,'dropper':'Dropper','dispenser':'Trap','command_block':'Control','furnace':'Furnace','jukebox':'RecordPlayer'}
counts=collections.Counter();checks=[];points=collections.defaultdict(list);chunks={};allblocks={}
with zipfile.ZipFile(SOURCE) as z:
 for name in z.namelist():
  if not name.startswith('Zombies Bad Blood/region/') or not name.endswith('.mca'):continue
  raw=z.read(name);encoded={}
  for i in range(1024):
   row=n.loadchunk(raw,i)
   if not row:continue
   rootname,root=row;c=root.v['Level'].v
   x=n.val(c,'xPos');zz=n.val(c,'zPos')
   nonempty=any(any(st.v['Blocks'].v) for st in n.members(c,'Sections'))
   if not nonempty and not (-6<=x<=3 and -5<=zz<=4):continue
   counts['nonempty_chunks' if nonempty else 'required_empty_chunks_preserved']+=1
   before=n.signature(c)
   for st in n.members(c,'Sections'):
    s=st.v;add=n.val(s,'Add',b'');y0=n.val(s,'Y')*16
    for j,b in enumerate(s['Blocks'].v):
     bid=b+(n.nib(add,j)<<8);assert bid<=197,(x,zz,y0,bid)
     if bid:
      pos=(x*16+(j&15),y0+(j>>8),zz*16+((j>>4)&15));allblocks[pos]=(bid,n.nib(s['Data'].v,j))
      if bid in [54,69,77,143,171,95,160,101]:points[str(bid)].append([*pos,n.nib(s['Data'].v,j)])
    s.pop('Add',None)
   for entity in n.members(c,'Entities'):
    e=entity.v;eid=n.val(e,'id');e['id']=n.Tag(8,{'minecraft:armor_stand':'ArmorStand'}.get(eid,eid))
    if 'HandItems' in e or 'ArmorItems' in e:
     h=n.members(e,'HandItems');a=n.members(e,'ArmorItems')
     e['Equipment']=n.Tag(9,(10,[(h[0] if h else n.Tag(10,{}))]+(a if a else [n.Tag(10,{}) for _ in range(4)])))
     for key in ['HandItems','ArmorItems','HandDropChances','ArmorDropChances']:e.pop(key,None)
    counts['entities_preserved']+=1
   tiles=[]
   for t in n.members(c,'TileEntities'):
    tv=t.v;old=n.val(tv,'id');key=old.removeprefix('minecraft:');converted=TILES.get(key,old)
    if converted is None:counts['obsolete_bed_tile_removed']+=1;continue
    tv['id']=n.Tag(8,converted)
    if converted=='Control':tv['Command']=n.Tag(8,'');counts['command_blocks_disabled']+=1
    if converted in ['Chest','Hopper','Dropper','Trap']:
     counts['container_items_removed']+=len(n.members(tv,'Items'));tv['Items']=n.Tag(9,(10,[]))
    tiles.append(t)
   c['TileEntities']=n.Tag(9,(10,tiles));c.pop('TileTicks',None)
   c['TerrainPopulated']=n.Tag(1,1);c['LightPopulated']=n.Tag(1,0)
   root.v.pop('DataVersion',None);c.pop('DataVersion',None)
   assert before==n.signature(c)
   checks.append({'chunk':[x,zz],'block_state_sha256':before})
   encoded[i]=n.encode(rootname,root)
  if encoded:chunks[Path(name).name]=encoded
 levelname,level=n.Reader(gzip.decompress(z.read('Zombies Bad Blood/level.dat'))).root();data=level.v['Data'].v
 for key in ['Player','Version','DataVersion']:data.pop(key,None)
 data.update(LevelName=n.Tag(8,'Bad Blood 1.8.9'),version=n.Tag(3,19133),generatorName=n.Tag(8,'flat'),generatorVersion=n.Tag(3,0),generatorOptions=n.Tag(8,'3;0;1;'),GameType=n.Tag(3,2),initialized=n.Tag(1,1),allowCommands=n.Tag(1,1))
 data['GameRules']=n.Tag(10,{k:n.Tag(8,v) for k,v in {'doMobSpawning':'false','doDaylightCycle':'false','doFireTick':'false','randomTickSpeed':'0','mobGriefing':'false','keepInventory':'true','commandBlockOutput':'false'}.items()})
 OUT.mkdir(parents=True,exist_ok=True);(OUT/'region').mkdir(exist_ok=True)
 (OUT/'level.dat').write_bytes(gzip.compress(n.encode(levelname,level),mtime=0))
 for name,cs in chunks.items():(OUT/'region'/name).write_bytes(n.write_region(cs))
 # Read output independently and confirm every retained chunk's block states.
 expected={tuple(c['chunk']):c['block_state_sha256'] for c in checks};verified=0
 for f in (OUT/'region').glob('*.mca'):
  raw=f.read_bytes()
  for i in range(1024):
   row=n.loadchunk(raw,i)
   if row:
    c=row[1].v['Level'].v;assert n.signature(c)==expected[(n.val(c,'xPos'),n.val(c,'zPos'))];verified+=1
 assert verified==len(expected)
 files=[{'path':str(p.relative_to(OUT)),'bytes':p.stat().st_size,'sha256':n.hashdata(p.read_bytes())} for p in sorted(OUT.rglob('*')) if p.is_file()]
 report={'source':'https://www.planetminecraft.com/project/zombies-bad-blood/','source_type':'community rebuild by O f f l i n e, not authenticated original world','source_archive_sha256':n.hashdata(SOURCE.read_bytes()),'source_version':'1.12.2 / DataVersion 1343','target':'Java 1.8.9 / Spigot 1.8.8','minecraft_executed':False,'all_retained_block_states_identical':True,'counts':dict(counts),'verified_chunks':verified,'files':files,'chunks':checks}
 n.jsonsave(REPORT/'map-conversion-report.json',report);n.jsonsave(REPORT/'map-points.json',dict(points))
 n.jsonsave(Path('/private/tmp/zombies-bad-blood-blocks.json'),[[*p,*v] for p,v in allblocks.items()])
 n.jsonsave(ROOT/'docs/implementation-kit/bad-blood/template-manifest.json',{'schemaVersion':1,'templateId':'bad_blood_v1','files':files})
 print(json.dumps({k:v for k,v in report.items() if k not in ['files','chunks']},ensure_ascii=False,indent=2))

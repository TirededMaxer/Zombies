"""Offline typed-NBT converter for the bundled pre-flattening public map. No Minecraft is invoked."""
from pathlib import Path
import io,struct,gzip,zlib,zipfile,json,hashlib,collections
K=Path(__file__).resolve().parents[2];O=K/'working-profile';W=O/'worlds/DeadEnd-1.8.9'
class Tag:
 def __init__(self,t,v):self.t,self.v=t,v
class Reader:
 def __init__(self,b):self.f=io.BytesIO(b)
 def n(self,f):return struct.unpack('>'+f,self.f.read(struct.calcsize('>'+f)))[0]
 def s(self):return self.f.read(self.n('H')).decode('utf-8')
 def tag(self,t):
  if t in range(1,7):v=self.n({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
  elif t==7:v=self.f.read(self.n('i'))
  elif t==8:v=self.s()
  elif t==9:
   k=self.n('b');v=(k,[self.tag(k) for _ in range(self.n('i'))])
  elif t==10:
   v={}
   while (k:=self.n('b')):
    name=self.s();v[name]=self.tag(k)
  elif t in (11,12):v=[self.n('i' if t==11 else 'q') for _ in range(self.n('i'))]
  else:raise ValueError(t)
  return Tag(t,v)
 def root(self):t=self.n('b');name=self.s();return name,self.tag(t)
def string(s):b=s.encode('utf-8');return struct.pack('>H',len(b))+b
def payload(t):
 k,v=t.t,t.v
 if k in range(1,7):return struct.pack('>'+{1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[k],v)
 if k==7:return struct.pack('>i',len(v))+v
 if k==8:return string(v)
 if k==9:return bytes([v[0]])+struct.pack('>i',len(v[1]))+b''.join(payload(a) for a in v[1])
 if k==10:return b''.join(bytes([x.t])+string(n)+payload(x) for n,x in v.items())+b'\0'
 if k in (11,12):return struct.pack('>i',len(v))+b''.join(struct.pack('>i' if k==11 else '>q',x) for x in v)
 raise ValueError(k)
def encode(name,t):return bytes([t.t])+string(name)+payload(t)
def val(c,n,default=None):return c[n].v if n in c else default
def members(c,n):return c[n].v[1] if n in c else []
def nib(b,i):return (b[i//2]>>(4*(i%2)))&15 if b else 0
def hashdata(b):return hashlib.sha256(b).hexdigest()
def jsonsave(p,v):p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n')
def loadchunk(raw,i):
 off=int.from_bytes(raw[4*i:4*i+3],'big')*4096
 if not off:return None
 n=int.from_bytes(raw[off:off+4],'big');typ=raw[off+4];b=raw[off+5:off+4+n]
 return Reader(zlib.decompress(b) if typ==2 else gzip.decompress(b) if typ==1 else b).root()
def write_region(chunks):
 head=bytearray(8192);out=[];off=2
 for i,b in sorted(chunks.items()):
  packed=zlib.compress(b);blob=struct.pack('>I',len(packed)+1)+b'\2'+packed;n=(len(blob)+4095)//4096
  assert n<256;head[4*i:4*i+4]=off.to_bytes(3,'big')+bytes([n]);out.append(blob+bytes(n*4096-len(blob)));off+=n
 return bytes(head)+b''.join(out)
def signature(c,min_y=0):
 h=hashlib.sha256()
 for st in sorted(members(c,'Sections'),key=lambda a:a.v['Y'].v):
  s=st.v;sy=s['Y'].v;b=s['Blocks'].v;d=s['Data'].v;a=val(s,'Add',b'')
  for i,v in enumerate(b):
   y=sy*16+(i>>8)
   if y>=min_y:h.update(struct.pack('>HB',v+(nib(a,i)<<8),nib(d,i)))
 return h.hexdigest()
if __name__=='__main__':
 src=K/'assets/maps/60397a241742-Zombies-2017-09-26.zip';registry=json.loads((K/'evidence/current-historical-map-block-registry-audit.json').read_text());allowed={x['numeric_id'] for x in registry['entries']}
 # All valid non-air IDs in this archive are vanilla 1.8 IDs (1..197); use the pinned registry for encountered building blocks.
 regpath=K.parent/'research/evidence-2026-10-04/sources/minecraft-1.8-blocks.json'
 if regpath.exists():
  registry_bytes=regpath.read_bytes();(O/'sources/minecraft-1.8-blocks.json').write_bytes(registry_bytes)
 allowed={x['id'] for x in json.loads((O/'sources/minecraft-1.8-blocks.json').read_text())}
 changes=[];checks=[];regions=collections.defaultdict(dict);counts=collections.Counter();items=collections.Counter();entities_before=[];tiles_before=[];equipment_before=[];equipment_after=[]
 tilemap={'minecraft:skull':'Skull','minecraft:chest':'Chest','minecraft:sign':'Sign','minecraft:hopper':'Hopper','minecraft:banner':'Banner','minecraft:end_portal':'Airportal','minecraft:comparator':'Comparator','minecraft:furnace':'Furnace','minecraft:jukebox':'RecordPlayer'}
 with zipfile.ZipFile(src) as archive:
  for rx in [-1,0]:
   for rz in [-1,0]:
    raw=archive.read(f'world/region/r.{rx}.{rz}.mca')
    for i in range(1024):
     data=loadchunk(raw,i)
     if not data:continue
     name,root=data;c=root.v['Level'].v;x,z=c['xPos'].v,c['zPos'].v
     if not(-7<=x<=8 and -6<=z<=9):continue
     # Validate typed parser/writer before touching fields.
     assert encode(name,Reader(encode(name,root)).root()[1])==encode(name,root)
     before=signature(c,16);counts['chunks']+=1
     for st in members(c,'Sections'):
      s=st.v;b=bytearray(s['Blocks'].v);d=bytearray(s['Data'].v);add=val(s,'Add',b'')
      assert len(b)==4096 and len(d)==2048
      for j,v in enumerate(b):
       bid=v+(nib(add,j)<<8);y=s['Y'].v*16+(j>>8)
       if bid not in allowed:
        # Only the previously audited corrupt layer may be replaced; fail closed anywhere else.
        assert y==8 and bid>255,(x,z,y,bid)
        changes.append({'pos':[x*16+(j&15),y,z*16+((j>>4)&15)],'from_id':bid,'from_data':nib(d,j),'to_id':0,'to_data':0,'reason':'unsupported_legacy_Add_at_y8'})
        b[j]=0;d[j//2]&=~(15<<(4*(j%2)))
      s['Blocks']=Tag(7,bytes(b));s['Data']=Tag(7,bytes(d));s.pop('Add',None)
     for e in members(c,'Entities'):
      ev=e.v;eid=ev['id'].v;counts[eid]+=1;entities_before.append((eid,encode('',Tag(10,{k:v for k,v in ev.items() if k in ['Pos','Rotation','Pose']}))))
      ev['id']=Tag(8,{'minecraft:armor_stand':'ArmorStand','minecraft:painting':'Painting'}[eid])
      if eid=='minecraft:armor_stand':
       hands=members(ev,'HandItems');armor=members(ev,'ArmorItems');assert len(hands)==2 and len(armor)==4 and not hands[1].v
       ev['Equipment']=Tag(9,(10,[hands[0]]+armor));equipment_before.append(payload(ev['Equipment']));ev.pop('HandItems');ev.pop('ArmorItems')
       for it in ev['Equipment'].v[1]:
        if it.v:items[it.v['id'].v]+=1
       if 'HandDropChances' in ev or 'ArmorDropChances' in ev:
        h=members(ev,'HandDropChances');a=members(ev,'ArmorDropChances')
        ev['DropChances']=Tag(9,(5,[(h[0] if h else Tag(5,0.085))]+(a if a else [Tag(5,0.085) for _ in range(4)])))
        ev.pop('HandDropChances',None);ev.pop('ArmorDropChances',None)
     for t in members(c,'TileEntities'):
      tv=t.v;old=tv['id'].v;counts[old]+=1;tv['id']=Tag(8,tilemap[old]);tiles_before.append(encode('',t))
     root.v.pop('DataVersion',None);c.pop('DataVersion',None);c['TerrainPopulated']=Tag(1,1);c['LightPopulated']=Tag(1,0)
     # All building blocks and metadata at Y >= 16 must be byte-for-byte equivalent.
     after=signature(c,16);assert before==after
     checks.append(dict(x=x,z=z,block_state_sha256_y16_plus=after))
     encoded=encode(name,root);assert encode(*Reader(encoded).root())==encoded
     regions[(rx,rz)][i]=encoded
  name,root=Reader(gzip.decompress(archive.read('world/level.dat'))).root();c=root.v['Data'].v
  for key in ['Player','Version','DataVersion']:c.pop(key,None)
  c.update(LevelName=Tag(8,'Dead End 1.8.9 converted'),version=Tag(3,19133),generatorName=Tag(8,'flat'),generatorVersion=Tag(3,0),generatorOptions=Tag(8,'3;0;1;'),GameType=Tag(3,2),initialized=Tag(1,1),allowCommands=Tag(1,1))
  c['GameRules']=Tag(10,{k:Tag(8,v) for k,v in {'doMobSpawning':'false','doDaylightCycle':'false','doFireTick':'false','randomTickSpeed':'0','mobGriefing':'false','keepInventory':'true'}.items()})
  W.mkdir(parents=True,exist_ok=True);(W/'level.dat').write_bytes(gzip.compress(encode(name,root),mtime=0));(W/'region').mkdir(exist_ok=True)
  for (rx,rz),cs in regions.items():(W/'region'/f'r.{rx}.{rz}.mca').write_bytes(write_region(cs))
 # Independently read the final region files and check positions, equipment, textures and text survived.
 outcounts=collections.Counter();all_items=[];outentities=[];outtiles=[]
 for p in (W/'region').glob('*.mca'):
  raw=p.read_bytes()
  for i in range(1024):
   row=loadchunk(raw,i)
   if not row:continue
   c=row[1].v['Level'].v;outcounts['chunks']+=1
   check=next(a for a in checks if (a['x'],a['z'])==(c['xPos'].v,c['zPos'].v));assert signature(c,16)==check['block_state_sha256_y16_plus']
   for s in members(c,'Sections'):
    assert 'Add' not in s.v and set(s.v['Blocks'].v)<=allowed
   for e in members(c,'Entities'):
    outcounts[e.v['id'].v]+=1;outentities.append(({'ArmorStand':'minecraft:armor_stand','Painting':'minecraft:painting'}[e.v['id'].v],encode('',Tag(10,{k:v for k,v in e.v.items() if k in ['Pos','Rotation','Pose']}))))
    if e.v['id'].v=='ArmorStand':
     assert len(members(e.v,'Equipment'))==5
     equipment_after.append(payload(e.v['Equipment']))
   for t in members(c,'TileEntities'):outcounts[t.v['id'].v]+=1;outtiles.append(encode('',t))
 assert sorted(outentities)==sorted(entities_before) and sorted(outtiles)==sorted(tiles_before) and sorted(equipment_before)==sorted(equipment_after)
 assert outcounts['ArmorStand']==148 and outcounts['Painting']==1 and sum(outcounts[k] for k in tilemap.values())==115
 report=dict(status='offline_structural_conversion_passed',input=str(src.relative_to(K)),input_sha256=hashdata(src.read_bytes()),output=str(W.relative_to(K)),source_saved_version='1.12.1',target='Java 1.8.9 / Spigot 1.8.8 Anvil',chunk_bounds={'x':[-7,8],'z':[-6,9]},preserved= dict(blocks_and_metadata_y16_plus=True,entity_positions_rotations_poses=True,equipment_item_NBT_including_head_textures=True,tile_entity_payloads_except_id=True),source_counts=dict(counts),output_counts=dict(outcounts),invalid_y8_replacements=len(changes),replacement_policy='Only unsupported numeric IDs >255 at Y8 changed to air; every position logged. Valid Y8 blocks retained. No change at Y>=16.',world_options='void flat; adventure; disable natural mobs/daylight/fire/random ticks; relight requested',runtime_tested=False,original_server_same_version_certified=False,remaining=['实际1.8.9加载/光照/头颅渲染未运行验证','地图为历史下载存档，未认证2024同版逐方块','Y8异常已做显式替换，不宣称原样无损'],files=[dict(file=str(p.relative_to(K)),sha256=hashdata(p.read_bytes())) for p in sorted(W.rglob('*')) if p.is_file()])
 jsonsave(O/'data/map-conversion-report.json',report);jsonsave(O/'data/map-y8-replacements.json',changes);jsonsave(O/'data/map-preserved-chunk-hashes.json',checks)
 zipout=O/'DeadEnd-1.8.9-converted.zip'
 with zipfile.ZipFile(zipout,'w',zipfile.ZIP_DEFLATED) as z:
  for p in sorted(W.rglob('*')):
   if p.is_file():z.write(p,Path(W.name)/p.relative_to(W))
 print(json.dumps({'status':report['status'],'chunks':outcounts['chunks'],'entities':149,'tile_entities':115,'y8_replacements':len(changes),'zip':str(zipout)},ensure_ascii=False))

"""Build map-bound runtime geometry from the converted block states.

Gate planes and room identities are reconstruction choices. Board snapshots,
shop panels and chest coordinates are measured from the public world.
"""
from pathlib import Path
import json,collections,math,csv
R=Path(__file__).resolve().parents[2]; O=R/'docs/implementation-kit/bad-blood/data'
B={tuple(r[:3]):tuple(r[3:]) for r in json.load(open('/private/tmp/zombies-bad-blood-blocks.json'))}
P={0,6,27,28,31,32,37,38,39,40,50,55,59,63,65,66,68,69,70,72,75,76,77,83,104,105,106,111,115,131,132,141,142,143,147,148,149,150,157,171,175,176,177}
def at(p):return B.get(p,(0,0))[0]
N={(x,y,z) for x in range(-56,29) for z in range(-52,47) for y in range(66,79) if at((x,y-1,z)) not in P|{8,9,10,11,30,81} and at((x,y,z)) in P and at((x,y+1,z)) in P}
def adj(a):
 x,y,z=a
 for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
  for dy in [0,1,-1]:
   bb=(x+dx,y+dy,z+dz)
   if bb in N and (dy!=1 or at((x,y+2,z)) in P) and (dy!=-1 or at((bb[0],bb[1]+2,bb[2])) in P):yield bb
# Surveyed portal cross sections. Each becomes a removable wooden barrier.
G=[('courtyard','mansion',500,[-3,73,-2],[-3,77,2]),('mansion','library',750,[-13,73,-10],[-3,77,-10]),('mansion','crypts',500,[-9,67,17],[-5,71,17]),('library','dungeon',750,[-35,67,-29],[-29,77,-29]),('crypts','dungeon',750,[-35,67,-11],[-14,71,-11]),('library','balcony',1000,[-47,73,-23],[-45,77,-23]),('crypts','balcony',1000,[-38,67,6],[-38,72,16]),('crypts','graveyard',750,[-28,67,25],[-20,71,25]),('mansion','great_hall',100000,[-14,73,-3],[-14,77,2]),('balcony','great_hall',100000,[-38,73,-9],[-38,77,-3])]
seeds={'courtyard':(16,68,-4),'mansion':(-7,73,0),'library':(-8,73,-33),'crypts':(-20,67,10),'dungeon':(-18,67,-37),'balcony':(-45,73,-5),'great_hall':(-27,73,0),'graveyard':(-18,67,36)}
names={'courtyard':('Courtyard','庭院'),'mansion':('Mansion','宅邸'),'library':('Library','图书馆'),'crypts':('Crypts','地窖'),'dungeon':('Dungeon','地牢'),'balcony':('Balcony','露台'),'great_hall':('Great Hall','大厅'),'graveyard':('Graveyard','墓地')}
cut=set();doors=[]
for a,bb,price,lo,hi in G:
 cells=[(x,y,z) for x in range(lo[0],hi[0]+1) for y in range(lo[1],hi[1]+1) for z in range(lo[2],hi[2]+1)]
 # Only fill existing portal air; retain the stone frame and ceiling.
 blocks=[p for p in cells if at(p) in P and (p in N or (p[0],p[1]-1,p[2]) in N or (p[0],p[1]-2,p[2]) in N or (p[0],p[1]-3,p[2]) in N)]
 assert blocks,(a,bb)
 for p in blocks:cut.add(p);cut.add((p[0],p[1]-1,p[2]))
 def state(p,closed):return {'position':list(p),'id':5 if closed else B.get(p,(0,0))[0],'data':1 if closed else B.get(p,(0,0))[1]}
 doors.append({'id':'door_'+a+'_'+bb,'regions':[a,bb],'price':price,'closed_blocks':[state(p,True) for p in sorted(blocks)],'open_blocks':[state(p,False) for p in sorted(blocks)]})
native_floor=R/'docs/research/bad-blood/sources/native-floor.csv'
if native_floor.exists():
 N={(int(r['x']),int(float(r['y'])),int(r['z'])) for r in csv.DictReader(native_floor.open())}
N-=cut
# Label from all eight seeds after closing portals. Multiple seeds in a component
# are reported explicitly so an accidental bypass cannot be silently accepted.
labels={};q=collections.deque()
for k,p in seeds.items():
 n=min(N,key=lambda n:sum((n[i]+(.5 if i!=1 else 0)-p[i])**2 for i in range(3)));labels[n]=k;q.append(n)
while q:
 p=q.popleft()
 for v in adj(p):
  if v not in labels:labels[v]=labels[p];q.append(v)
assert all(labels.get(v,labels[p])==labels[p] for p in labels for v in adj(p)), 'Gate bypass connects two region seeds'
regions=[{'id':k,'en_name':names[k][0],'zh_name':names[k][1],'initially_open':k=='courtyard','floor_cells':[list(p) for p in sorted(labels) if labels[p]==k]} for k in seeds]
# Gate cells remain valid floor proxies after opening.
for d in doors:
 for st in d['open_blocks']:
  p=tuple(st['position'])
  if p[1]==min(s['position'][1] for s in d['open_blocks']):
   region=min(d['regions'],key=lambda k:sum((p[i]-seeds[k][i])**2 for i in range(3)))
   next(r for r in regions if r['id']==region)['floor_cells'].append(list(p))
# All rectangular vertical wooden slab patches, excluding the separate museum
# window and the two multi-storey bed railings beside the balcony staircase.
cs=json.load(open('/private/tmp/zombies-bb-board-candidates.json'));windows=[]
for i,c in enumerate(cs):
 if i in [0,17,18,20,26]:continue
 blocks=[r for r in c['blocks'] if r[1]>=c['hi'][1]-1];lo=c['lo'];hi=c['hi'];center=[(lo[j]+hi[j]+1)/2 for j in range(3)];axis=0 if lo[0]==hi[0] else 2
 normal=[0,0,0]
 # Pick the side with the nearest labelled interior standing surface.
 options=[]
 for sign in [-1,1]:
  want=center[:];want[axis]+=sign*2;want[1]=lo[1]-1
  near=min(labels,key=lambda p:(p[0]+.5-want[0])**2+(p[2]+.5-want[2])**2+4*(p[1]-want[1])**2)
  distance=(near[0]+.5-want[0])**2+(near[2]+.5-want[2])**2+4*(near[1]-want[1])**2
  options.append((distance,sign,near))
 _,sign,inside=min(options);region=labels[inside];normal[axis]=sign
 land=[inside[0]+.5,inside[1],inside[2]+.5]
 # Select the connected exterior tunnel, excluding every reachable player room.
 # Native collision samples retain slab/carpet support heights instead of rounded Y guesses.
 if native_floor.exists():
  floors={(int(r['x']),float(r['y']),int(r['z'])) for r in csv.DictReader(native_floor.open())}
  def actual(cell):
   choices=[p for p in floors if p[0]==cell[0] and p[2]==cell[2] and int(p[1])==cell[1]]
   return min(choices,key=lambda p:abs(p[1]-cell[1])) if choices else cell
  ip=actual(inside);land=[ip[0]+.5,ip[1],ip[2]+.5]
  lateral=2 if axis==0 else 0
  def outside_point(p):
   point=[p[0]+.5,p[1],p[2]+.5]
   depth=(center[axis]-point[axis])*sign
   return .7<=depth<=8 and abs(point[lateral]-center[lateral])<=4 and abs(p[1]-(lo[1]-1))<=4 and (p[0],int(p[1]),p[2]) not in labels
  candidates={p for p in floors if outside_point(p)}
  desired=center[:];desired[axis]-=sign*1.5;desired[1]=lo[1]-1
  if not candidates:raise ValueError(('no native exterior',i))
  mouth=min(candidates,key=lambda p:(p[0]+.5-desired[0])**2+(p[2]+.5-desired[2])**2+2*(p[1]-desired[1])**2)
  columns=collections.defaultdict(list)
  for p in candidates:columns[p[0],p[2]].append(p)
  connected={mouth:0};queue=collections.deque([mouth])
  while queue:
   p=queue.popleft()
   for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
    for v in columns[p[0]+dx,p[2]+dz]:
     if v not in connected and abs(v[1]-p[1])<=1.01:
      connected[v]=connected[p]+1;queue.append(v)
  spawn=max(connected,key=lambda p:((center[axis]-(p[axis]+.5))*sign,connected[p],-abs(p[lateral]+.5-center[lateral])))
  depth=(center[axis]-(spawn[axis]+.5))*sign
  approach=[mouth[0]+.5,mouth[1],mouth[2]+.5]
 else:
  raise ValueError('Native floor survey is required before compiling runtime windows')
 windows.append({'id':f'window_{len(windows)+1:02}','region_id':region,'spawn':[spawn[0]+.5,spawn[1],spawn[2]+.5],'approach':approach,'spawn_yaw':(-90 if sign>0 else 90) if axis==0 else (0 if sign>0 else 180),'spawn_pitch':0,'inside_landing':land,'board_blocks':[{'position':r[:3],'id':r[3],'data':r[4]} for r in blocks],'vault':{'duration_ticks':12,'arc_height':.5},'survey_patch':i,'outside_depth':depth})
assert len(windows)==30
survey=json.load(open(R/'docs/research/bad-blood/sources/spatial-survey.json'));sites=[]
for c in survey['chests']:
 ps=c['blocks'];p=ps[0];r=c['region_candidate'];sites.append({'site_id':'chest_'+r,'region_id':r,'position':dict(zip(['x','y','z'],p)),'pair_blocks':[{'position':a,'id':54,'data':B[tuple(a)][1]} for a in ps],'interaction_stand':c.get('interaction_stand',[p[0]+1.5,p[1],p[2]+.5]),'gold':1000})
spatial={'status':'converted community geometry; room and gate reconstruction choices awaiting native survey','regions':regions,'doors':doors,'windows':windows,'chest_sites':sites,'interactions':[],'player_spawns':[{'position':[14.5+i%2,68,-1.5+i//2],'yaw':90,'pitch':0} for i in range(4)],'gameplay_bounds':{'x':[-65,38],'y':[60,100],'z':[-60,55]}}
O.mkdir(parents=True,exist_ok=True);(O/'spatial-adopted.json').write_text(json.dumps(spatial,ensure_ascii=False,indent=2)+'\n')
print('Region floors:',{r['id']:len(r['floor_cells']) for r in regions});print('Windows:',dict(collections.Counter(w['region_id'] for w in windows)));print('Doors:',{d['id']:len(d['closed_blocks']) for d in doors})

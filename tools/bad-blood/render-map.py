"""Development cutaway drawings from the converted map's block states."""
from pathlib import Path
from PIL import Image,ImageDraw
import json,collections
root=Path(__file__).resolve().parents[2]
blocks=json.load(open('/private/tmp/zombies-bad-blood-blocks.json'))
columns=collections.defaultdict(list)
for x,y,z,b,d in blocks:
 if -80<=x<=85 and -50<=z<=115:columns[x,z].append((y,b,d))
palette={1:(110,110,110),3:(95,70,45),5:(130,95,55),35:(100,60,85),45:(155,75,65),47:(130,90,40),54:(255,180,0),69:(255,0,0),77:(255,60,60),95:(150,190,220),98:(125,125,125),101:(155,155,165),113:(60,25,35),159:(100,80,80),160:(150,190,220),166:(20,30,50),171:(180,35,35),173:(35,35,35)}
canvas=Image.new('RGB',(3*680,2*705),(22,23,26));draw=ImageDraw.Draw(canvas)
for k,limit in enumerate([58,63,67,71,75,100]):
 ox=(k%3)*680+15;oz=(k//3)*705+30
 draw.text((ox,oz-20),'CUT Y <= '+str(limit),fill='white')
 for (x,z),vals in columns.items():
  best=max((v for v in vals if 20<=v[0]<=limit),default=None)
  if best:
   y,b,d=best;c=palette.get(b,(90,115,95));shade=.55+.45*(y-45)/max(1,limit-45);shade=max(.2,min(1,shade));c=tuple(int(v*shade) for v in c)
   px=ox+(x+80)*4;pz=oz+(z+50)*4
   draw.rectangle((px,pz,px+3,pz+3),fill=c)
 for x in range(-80,86,20):
  px=ox+(x+80)*4;draw.line((px,oz,px,oz+660),fill=(45,45,55));draw.text((px,oz+662),str(x),fill='white')
 for z in range(-40,116,20):
  pz=oz+(z+50)*4;draw.line((ox,pz,ox+660,pz),fill=(45,45,55));draw.text((ox,pz),str(z),fill='white')
canvas.save(root/'docs/research/bad-blood/assets/map-cutaways.png')

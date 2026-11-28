from pathlib import Path
from PIL import Image,ImageDraw
import json,collections
root=Path(__file__).resolve().parents[2];a=json.load(open('/private/tmp/zombies-bad-blood-blocks.json'));b={tuple(r[:3]):tuple(r[3:]) for r in a}
# Air/decorations only; slab/stair movement is audited separately, not inferred as full blocks.
passable={0,6,31,32,37,38,39,40,50,63,68,69,75,76,77,78,83,90,104,105,106,115,119,127,131,132,140,141,142,143,171,175,176,177}
def at(p):return b.get(p,(0,0))[0]
canvas=Image.new('RGB',(3*800,2*800),(18,20,24));d=ImageDraw.Draw(canvas)
for k,y in enumerate([62,67,68,73,74,78]):
 ox=(k%3)*800+35;oz=(k//3)*800+30;d.text((ox,oz-20),'Walkable FEET Y='+str(y),fill='white')
 for x in range(-70,71):
  for z in range(-60,81):
   h=at((x,y-1,z));f=at((x,y,z));head=at((x,y+1,z))
   if h and h not in passable and f in passable and head in passable:
    c=(120,145,150) if h in [1,4,98] else (180,135,80) if h in [5,125,126] else (140,90,130)
    d.rectangle((ox+(x+70)*5,oz+(z+60)*5,ox+(x+70)*5+4,oz+(z+60)*5+4),fill=c)
 for x in range(-70,71,10):
  px=ox+(x+70)*5;d.line((px,oz,px,oz+700),fill=(38,40,45));d.text((px,oz+705),str(x),fill='white')
 for z in range(-60,81,10):
  pz=oz+(z+60)*5;d.line((ox,pz,ox+700,pz),fill=(38,40,45));d.text((ox-22,pz),str(z),fill='white')
 for x,yy,z,bb,dd in a:
  if bb in [69,77,54] and yy in [y,y+1] and -70<x<71 and -60<z<81:
   px=ox+(x+70)*5;pz=oz+(z+60)*5;d.ellipse((px-3,pz-3,px+4,pz+4),fill=(255,220,0) if bb==54 else (255,50,50))
   if bb!=54:d.text((px+3,pz-6),f'{x},{yy},{z}',fill=(255,100,80))
canvas.save(root/'docs/research/bad-blood/assets/walkable-floors.png')

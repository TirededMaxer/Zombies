"""Freeze public account texture properties for the community model references."""
from pathlib import Path
import json,urllib.request,concurrent.futures
R=Path(__file__).resolve().parents[2];O=R/'docs/implementation-kit/bad-blood/data/mob-head-textures.json';rows=json.loads(O.read_text());names={x['name'] for x in rows}
accounts=['MHF_Herobrine','MHF_Wither','MHF_LavaSlime','scraftbrothers9','scraftbrothers11','zippie007']
def fetch(name):
 if name in names:return None
 def get(url):
  with urllib.request.urlopen(url,timeout=15) as r:return json.load(r)
 try:
  p=get('https://api.mojang.com/users/profiles/minecraft/'+name)
  x=get('https://sessionserver.mojang.com/session/minecraft/profile/'+p['id']+'?unsigned=false')
  t=next(i for i in x['properties'] if i['name']=='textures')
  return {'name':name,'uuid':x['id'],'textures_property':t,'origin':'community map named account; current public account skin, original Hypixel identity unverified'}
 except Exception as e:return {'failed':name,'error':str(e)}
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
 for x in pool.map(fetch,accounts):
  if x and 'failed' not in x:rows.append(x)
  print(None if x is None else {k:v for k,v in x.items() if k not in ['textures_property']})
O.write_text(json.dumps(rows,indent=2)+'\n')

"""Normalize all three source recordings, retaining primary/child boundaries and raw deltas."""
from pathlib import Path
import re,json,collections
R=Path(__file__).resolve().parents[2];S=R/'docs/research/bad-blood/sources';O=R/'docs/implementation-kit/bad-blood/data';O.mkdir(parents=True,exist_ok=True)
ALIASES={'Wolf':'Zombie Wolf','Zombie Pigman':'Pig Zombie','Herobrine Minion':"Herobrine's Minion",'Cave Spiders':'Cave Spider'}
URLS={'normal':'https://pastebin.com/QvfhgZuT','hard':'https://pastebin.com/Vbe040pF','rip':'https://pastebin.com/2zkTRprC'}
F={'attack damage':'attack_attribute','health':'health','speed':'movement_attribute','armour':'armor_points'}
summary={};families=set();attributes={};misc={}
for mode,url in URLS.items():
 text=(S/f'pastebin-{mode}.txt').read_text();timing=json.loads((S/f'zu-BAD_BLOOD_{mode.upper()}.json').read_text());rounds=[];states={};deltas=[];other=[];round_no=wave_no=0;in_misc=False;parent=None
 for lineno,line in enumerate(text.splitlines(),1):
  line=line.strip()
  if not line or line.startswith('If a mob'):continue
  m=re.fullmatch(r'Round (\d+):',line)
  if m:
   round_no=int(m[1]);assert round_no==len(rounds)+1;rounds.append({'round':round_no,'waves':[]});continue
  m=re.fullmatch(r'Wave (\d+):',line)
  if m:
   wave_no=int(m[1]);assert wave_no==len(rounds[-1]['waves'])+1
   source=timing[round_no-1]['waves'][wave_no-1]
   rounds[-1]['waves'].append({'wave':wave_no,'tick':source['ticks'],'source_prefixes':source['prefixes'],'mob_quotas':{},'spawn_children':[]});continue
  if line=='Miscellaneous:':in_misc=True;continue
  child=line.startswith('> Spawns ')
  if in_misc:
   m=re.fullmatch(r'(.+?)\s*-\s*(.*)',line);assert m,(mode,lineno,line);amount=1;name=m[1].strip();detail=m[2]
  else:
   m=re.fullmatch(r'(?:> Spawns )?(\d+)x ([^-]+?)(?:\s+-\s+(.+))?',line);assert m,(mode,lineno,line)
   amount=int(m[1]);name=m[2].strip();detail=m[3] or ''
  name=ALIASES.get(name,name);families.add(name);delta={}
  for source,key in F.items():
   match=re.search(r'\b'+source+r' ([\d.]+)',detail)
   if match:delta[key]=float(match[1])
  for pattern,key in [(r'has strength (\d+)','strength_as_recorded'),(r'has invisibility (\d+)','invisibility_as_recorded')]:
   match=re.search(pattern,detail)
   if match:delta[key]=int(match[1])
  for pattern,key in [(r'wears (.+?)(?:, holds|, has|$)','equipment_as_recorded'),(r'holds (.+?)(?:, has|$)','hand_as_recorded')]:
   match=re.search(pattern,detail)
   if match:delta[key]=match[1]
  states.setdefault(name,{}).update(delta)
  if in_misc:
   other.append({'mob':name,'source_line':lineno,'fields':delta,'verbatim':detail});continue
  if delta:
   deltas.append({'mob':name,'round':round_no,'wave':wave_no,'child_of':parent if child else None,'fields':delta,'source_line':lineno,'verbatim':detail})
  wave=rounds[-1]['waves'][-1]
  if child:wave['spawn_children'].append({'parent':parent,'mob':name,'count_per_parent':amount,'source_line':lineno,'attributes':dict(states[name])})
  else:
   assert name not in wave['mob_quotas'],(mode,lineno,name)
   wave['mob_quotas'][name]=amount;parent=name
 for row in rounds:
  assert len(row['waves'])==len(timing[row['round']-1]['waves'])
  for wave in row['waves']:wave['scheduled_count']=sum(wave['mob_quotas'].values())
  row['scheduled_count_sum']=sum(w['scheduled_count'] for w in row['waves'])
 assert len(rounds)==30
 doc={'difficulty':mode,'source':url,'source_date':'Normal paste displays 2023-10-15; Hard/RIP paste dates not yet verified; no server build ID','status':'community_recorded_quotas_and_attributes; runtime not yet integrated','child_rule':'Spawns lines are separate parent-child evidence, excluded from primary quotas; exact trigger/interval comes from mechanic evidence','rounds':rounds,'attribute_deltas':deltas,'area_triggered_mobs':other}
 (O/f'source-rounds-{mode}.json').write_text(json.dumps(doc,ensure_ascii=False,indent=2)+'\n')
 summary[mode]={'rounds':len(rounds),'waves':sum(len(x['waves']) for x in rounds),'scheduled_primary_count':sum(x['scheduled_count_sum'] for x in rounds),'round_totals':[x['scheduled_count_sum'] for x in rounds],'child_records':sum(len(w['spawn_children']) for r in rounds for w in r['waves'])}
 attributes[mode]=deltas;misc[mode]=other
(S/'combat-extraction-summary.json').write_text(json.dumps({'families':sorted(families),'difficulties':summary},ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'families':len(families),'difficulties':summary},ensure_ascii=False,indent=2))

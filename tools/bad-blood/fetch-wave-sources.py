"""Fetch pinned community wave tables; they describe timing/categories, not official quotas."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import json,base64,subprocess
r=Path(__file__).resolve().parents[2];out=r/'docs/research/bad-blood/sources';tree=json.loads((out/'zu-tree.json').read_text())
def fetch(f):
 raw=subprocess.check_output(['curl','-L','--fail','--max-time','30','-s',f['url']]);j=json.loads(raw);data=base64.b64decode(j['content']);p=out/('zu-'+Path(f['path']).name);p.write_bytes(data);return p.name
files=[f for f in tree['tree'] if 'BAD_BLOOD' in f['path'] and f['path'].endswith('.json')]
with ThreadPoolExecutor(max_workers=3) as pool:
 for p in pool.map(fetch,files):print(p)

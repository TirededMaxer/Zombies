"""Send one user-authorized test input to the project-owned macOS client helper."""
from pathlib import Path
import argparse,json,re,time,uuid
ROOT=Path(__file__).resolve().parents[3]/'build/prison/mac-client-1.8.9/control'
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('action',choices=['state','screenshot','connect','chat','look','inventory','close','hover','use','attack','slot','gui_click','walk'])
p.add_argument('--id');p.add_argument('--port',type=int);p.add_argument('--text');p.add_argument('--yaw',type=float);p.add_argument('--pitch',type=float);p.add_argument('--x',type=int);p.add_argument('--y',type=int);p.add_argument('--slot',type=int);p.add_argument('--button',type=int);p.add_argument('--duration-ms',type=int);p.add_argument('--key-code',type=int)
a=p.parse_args();assert ROOT.is_dir()
request={k:v for k,v in vars(a).items()if v is not None};request['id']=a.id or uuid.uuid4().hex
assert re.fullmatch('[A-Za-z0-9_-]+',request['id'])
if a.action=='connect':assert a.port is not None and 1024<=a.port<=65535
temp=ROOT/'request.tmp';temp.write_text(json.dumps(request)+'\n');temp.replace(ROOT/'request.json')
deadline=time.monotonic()+20
while time.monotonic()<deadline:
    response=ROOT/'response.json'
    if response.exists():
        result=json.loads(response.read_text())
        if result['id']==request['id']:
            print(json.dumps(result,ensure_ascii=False));raise SystemExit(1 if'error'in result else 0)
    time.sleep(.1)
raise TimeoutError('No matching client response; inspect the existing client process before retrying')

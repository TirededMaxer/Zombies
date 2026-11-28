"""Resume checksum-verified segments of the exact previously successful official macOS JDK."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import hashlib,urllib.request,time
ROOT=Path(__file__).resolve().parents[3]/'build/prison/mac-client-1.8.9'
URL='https://corretto.aws/downloads/resources/8.504.04.1/amazon-corretto-8.504.04.1-macosx-x64.tar.gz'
SHA='8f8fc4975487ab9cf636c826942fff65cc56b0a91bdc5a2bd91a3d8849e7a3f4'
SIZE=102827414;CHUNK=8*1024*1024
parts=ROOT/'runtime-parts';parts.mkdir(exist_ok=True)
def part(index):
    start=index*CHUNK;end=min(SIZE,start+CHUNK)-1;target=parts/str(index)
    if target.exists()and target.stat().st_size==end-start+1:return target
    for attempt in range(5):
        try:
            request=urllib.request.Request(URL,headers={'Range':f'bytes={start}-{end}','Accept-Encoding':'identity'})
            with urllib.request.urlopen(request,timeout=45)as response:
                assert response.status==206 and response.headers.get('Content-Range')==f'bytes {start}-{end}/{SIZE}'
                data=response.read()
            assert len(data)==end-start+1
            target.write_bytes(data);print('Runtime segment complete:',index,len(data),flush=True);return target
        except Exception:
            if attempt==4:raise
            time.sleep(attempt+1)
with ThreadPoolExecutor(max_workers=8)as pool:paths=list(pool.map(part,range((SIZE+CHUNK-1)//CHUNK)))
target=ROOT/'java8-x64.tar.gz.parts-complete';digest=hashlib.sha256()
with target.open('wb')as stream:
    for path in paths:
        data=path.read_bytes();stream.write(data);digest.update(data)
assert digest.hexdigest()==SHA,digest.hexdigest()
target.replace(ROOT/'java8-x64.tar.gz');print('Recovered exact prior runtime SHA256:',SHA,flush=True)

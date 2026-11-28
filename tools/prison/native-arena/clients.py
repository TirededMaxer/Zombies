"""Two headless offline1.8 connections for the isolated loopback transport probe; no renderer."""
from pathlib import Path
import argparse,json,socket,struct,threading,time,math
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--probe',required=True);p.add_argument('--players',type=int,choices=[2,4],default=2);p.add_argument('--duration-seconds',type=int);a=p.parse_args()
ROOT=Path(__file__).resolve().parents[3];folder=ROOT/'build/prison'/a.probe
assert folder.is_dir() and a.probe.replace('-','').isalnum()
host=json.loads((folder/'arena-host.json').read_text())if(folder/'arena-host.json').exists()else dict(host='127.0.0.1',port=59668)
assert host['host']=='127.0.0.1'and 1024<=host['port']<=65535
def vi(n):
    out=bytearray();n&=0xffffffff
    while True:
        b=n&127;n>>=7;out.append(b|128 if n else b)
        if not n:return bytes(out)
def string(s):
    b=s.encode();return vi(len(b))+b
def read_vi(data,offset=0):
    n=0
    for i in range(5):
        if offset+i>=len(data):return None
        b=data[offset+i];n|=(b&127)<<(7*i)
        if not b&128:return n,offset+i+1
    raise ValueError('Oversized VarInt')
def nbt_end(data,offset,tag):
    if tag in (1,2,3,4,5,6):return offset+{1:1,2:2,3:4,4:8,5:4,6:8}[tag]
    if tag==8:return offset+2+struct.unpack_from('>H',data,offset)[0]
    if tag in (7,11,12):return offset+4+struct.unpack_from('>i',data,offset)[0]*{7:1,11:4,12:8}[tag]
    if tag==9:
        item=data[offset];count=struct.unpack_from('>i',data,offset+1)[0];offset+=5
        for _ in range(count):offset=nbt_end(data,offset,item)
        return offset
    if tag==10:
        while data[offset]:
            child=data[offset];offset+=1;size=struct.unpack_from('>H',data,offset)[0];offset+=2+size;offset=nbt_end(data,offset,child)
        return offset+1
    raise ValueError('Unsupported NBT tag'+str(tag))
def item_end(data,offset):
    id=struct.unpack_from('>h',data,offset)[0]
    if id<0:return offset+2
    offset+=5;tag=data[offset];offset+=1
    if tag:
        size=struct.unpack_from('>H',data,offset)[0];offset+=2+size;offset=nbt_end(data,offset,tag)
    return offset
def run(name,attempt=0):
    result=dict(name=name,connection_attempt=attempt,login=False,pose_receipts=[],interactions=0,skill_inputs=[],teleporter_inputs=[],progression_inputs=[],combat_inputs=0,combat_target_samples=[],chat=[],disconnect=None);sock=None
    try:
        deadline=time.monotonic()+(a.duration_seconds if a.duration_seconds else 7200 if (folder/'survival-game.flag').exists() else 1200 if (folder/'acquired-secret.flag').exists() else 600 if (folder/'progression.flag').exists() else 180 if (folder/'lifecycle.flag').exists() else 120)
        while sock is None and time.monotonic()<deadline:
            try:sock=socket.create_connection((host['host'],host['port']),timeout=1)
            except OSError:time.sleep(.25)
        if sock is None:raise RuntimeError('Isolated server unavailable')
        sock.settimeout(.2)
        def send(id,payload=b''):
            body=vi(id)+payload;sock.sendall(vi(len(body))+body)
        send(0,vi(47)+string(host['host'])+struct.pack('>H',host['port'])+vi(2));send(0,string(name))
        buffer=b'';play=False;pose=None;last_move=0;last_combat=0;clicked=False;slots={};windows={0:slots};open_window=0;window_title='';click_numbers={};skill_steps=set();teleporter_steps=set();progression_steps=set();prepared=None;prepared_at=0
        while time.monotonic()<deadline:
            try:
                b=sock.recv(65536)
                if not b:break
                buffer+=b
            except socket.timeout:pass
            while True:
                length=read_vi(buffer)
                if length is None or len(buffer)-length[1]<length[0]:break
                n,start=length;packet=buffer[start:start+n];buffer=buffer[start+n:];id,offset=read_vi(packet);body=packet[offset:]
                if not play:
                    if id==0:result['disconnect']=body.decode(errors='replace');return
                    if id==3:raise RuntimeError('Unexpected compression; probe requires network-compression-threshold=-1')
                    if id==2:
                        play=True;result['login']=True
                    continue
                if id==0:send(0,body)
                elif id==1:
                    # Wait for Join Game: Login Success alone can precede the PLAY listener.
                    send(0x15,string('en_US')+bytes([3,0,1,127]));send(0x09,struct.pack('>h',1))
                    if name=='PrisonProbeB'and (folder/'escape-game.flag').exists()and not (folder/'chinese-teammate.flag').exists():
                        send(0x01,string('/zombies language zh_cn'));result['language_command']='zh_cn'
                elif id==0x08:
                    x,y,z,yaw,pitch,flags=struct.unpack('>dddffB',body)
                    old=pose or (0,0,0,0,0)
                    pose=tuple(v+old[i] if flags&(1<<i) else v for i,v in enumerate((x,y,z,yaw,pitch)))
                    result['pose_receipts'].append(list(pose));send(0x06,struct.pack('>dddff?',*pose,True))
                elif id==2:
                    text=read_vi(body)
                    if text and len(result['chat'])<300:result['chat'].append(body[text[1]:text[1]+text[0]].decode(errors='replace'))
                elif id==0x2d:
                    open_window,offset=read_vi(body);size,offset=read_vi(body,offset);offset+=size
                    size,offset=read_vi(body,offset);window_title=body[offset:offset+size].decode(errors='replace');windows[open_window]={}
                elif id==0x2e:open_window=0;window_title=''
                elif id==0x2f:
                    window=body[0];slot=struct.unpack_from('>h',body,1)[0];end=item_end(body,3);windows.setdefault(window,{})[slot]=body[3:end]
                    if window in (0,254):slots[slot]=body[3:end]
                elif id==0x30:
                    count=struct.unpack_from('>h',body,1)[0];offset=3
                    for slot in range(count):
                        end=item_end(body,offset);windows.setdefault(body[0],{})[slot]=body[offset:end]
                        if body[0]==0:slots[slot]=body[offset:end]
                        offset=end
                elif id==0x32 and not body[3]:send(0x0f,body[:3]+bytes([1]))
                elif id==0x40:result['disconnect']=body.decode(errors='replace');return
            if play and pose and time.monotonic()-last_move>.05:
                send(0x06,struct.pack('>dddff?',*pose,True));last_move=time.monotonic()
            lifecycle_plan=folder/'lifecycle-client-plan.json'
            if attempt==0 and lifecycle_plan.exists():
                command=json.loads(lifecycle_plan.read_text())
                if command['target']==name and command['action']=='disconnect':
                    result['requested_disconnect']=True;return
            plan=folder/'transport-client-plan.json'
            if name=='PrisonProbeA' and not clicked and plan.exists() and pose:
                target=json.loads(plan.read_text())
                if sum((pose[i]-target['source'][i])**2 for i in range(3))<.01:
                    send(0x02,vi(target['entity_id'])+vi(0))
                    #1.8 may send both INTERACT and INTERACT_AT for the same right-click.
                    send(0x02,vi(target['entity_id'])+vi(2)+struct.pack('>fff',0,1,0))
                    result['interactions']=2;clicked=True
            skill_plan=folder/'skill-client-plan.json'
            if name=='PrisonProbeA' and play and pose and skill_plan.exists():
                plan=json.loads(skill_plan.read_text());step=plan['step'];raw=slots.get(40,b'')
                if step not in skill_steps and plan['skill'].encode() in raw and plan.get('instance','').encode() in raw:
                    if prepared!=step:
                        prepared=step;prepared_at=time.monotonic();send(0x09,struct.pack('>h',4))
                        if 'yaw' in plan:
                            pose=(*pose[:3],plan['yaw'],plan['pitch']);send(0x06,struct.pack('>dddff?',*pose,True))
                    elif time.monotonic()-prepared_at>=.25:
                        # PacketPlayInBlockPlace: air sentinel, actual server-published held stack and cursors.
                        for _ in range(2):send(0x08,struct.pack('>qB',-1,255)+raw+bytes([0,0,0]))
                        skill_steps.add(step);result['skill_inputs'].append(dict(step=step,skill=plan['skill'],packets=2))
                        if (folder/'lifecycle.flag').exists():
                            ack=folder/'lifecycle-skill-ack.json';temporary=folder/'lifecycle-skill-ack.json.next'
                            temporary.write_text(json.dumps(dict(step=step)));temporary.replace(ack)
            quest_plan=folder/'teleporter-client-plan.json'
            if name=='PrisonProbeA' and play and pose and quest_plan.exists():
                plan=json.loads(quest_plan.read_text());step=plan['step']
                if step not in teleporter_steps and sum((pose[i]-plan['source'][i])**2 for i in range(3))<.01:
                    send(0x02,vi(plan['entity_id'])+vi(0));send(0x02,vi(plan['entity_id'])+vi(2)+struct.pack('>fff',0,1,0))
                    teleporter_steps.add(step);result['teleporter_inputs'].append(dict(step=step,packets=2))
            personal_plan=folder/('input-'+name+'-plan.json')
            progression_plan=personal_plan if personal_plan.exists() else folder/'progression-client-plan.json'
            combat_plan=folder/('combat-'+name+'-plan.json');combat_stop=folder/'combat-client-plan.json'
            if play and pose and combat_plan.exists() and not (combat_stop.exists() and not json.loads(combat_stop.read_text()).get('enabled',True)):
                combat=json.loads(combat_plan.read_text());held=combat.get('held_slot',1);raw=slots.get(36+held,b'')
                if combat.get('enabled') and combat['weapon'].encode() in raw and time.monotonic()-last_combat>=combat['interval_seconds']:
                    target=combat['target'];dx=target[0]-pose[0];dy=target[1]-pose[1]-1.62;dz=target[2]-pose[2]
                    yaw=math.degrees(math.atan2(-dx,dz));pitch=-math.degrees(math.atan2(dy,math.hypot(dx,dz)));pose=(*pose[:3],yaw,pitch)
                    send(0x09,struct.pack('>h',held));send(0x06,struct.pack('>dddff?',*pose,True));send(0x08,struct.pack('>qB',-1,255)+raw+bytes([0,0,0]));last_combat=time.monotonic();result['combat_inputs']+=1
                    if len(result['combat_target_samples'])<8:result['combat_target_samples'].append(dict(target=target,pose=pose))
            if (name=='PrisonProbeA'or personal_plan.exists())and play and pose and progression_plan.exists():
                plan=json.loads(progression_plan.read_text());step=plan['step'];kind=plan['kind'];ready=sum((pose[i]-plan['source'][i])**2 for i in range(3))<.01
                if plan.get('enabled',True) and step not in progression_steps and ready:
                    held=plan.get('held_slot',1);raw=slots.get(36+held)
                    if prepared!=('progression',step):
                        prepared=('progression',step);prepared_at=time.monotonic()
                        if kind in ('entity','block','air'):send(0x09,struct.pack('>h',held))
                    elif time.monotonic()-prepared_at>=.25:
                        sent=False;packets=plan.get('packets',1)
                        if kind=='entity':
                            send(0x02,vi(plan['entity_id'])+vi(0))
                            if packets==2:send(0x02,vi(plan['entity_id'])+vi(2)+struct.pack('>fff',0,1,0))
                            sent=True
                        elif kind=='block' and raw is not None:
                            x,y,z=plan['block'];packed=((int(x)&0x3ffffff)<<38)|((int(y)&0xfff)<<26)|(int(z)&0x3ffffff)
                            send(0x08,struct.pack('>QB',packed,plan.get('face',1))+raw+bytes([8,8,8]));sent=True
                        elif kind=='air' and raw is not None:
                            send(0x09,struct.pack('>h',held))
                            send(0x08,struct.pack('>qB',-1,255)+raw+bytes([0,0,0]));sent=True
                        elif kind=='menu' and open_window and plan['menu_title'] in window_title:
                            slot=plan['slot'];item=windows.get(open_window,{}).get(slot)
                            if item is not None:
                                number=click_numbers.get(open_window,0)+1;click_numbers[open_window]=number
                                send(0x0e,struct.pack('>BhBhB',open_window,slot,0,number,0)+item);sent=True
                        elif kind=='close':
                            if open_window:send(0x0d,bytes([open_window]));open_window=0;window_title=''
                            sent=True
                        if sent:
                            progression_steps.add(step);result['progression_inputs'].append(dict(step=step,kind=kind,tag=plan['tag'],packets=packets))
    except Exception as e:result['error']=repr(e)
    finally:
        if sock:sock.close()
        (folder/(name+'-client.json')).write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
def member(name):
    run(name)
    path=folder/(name+'-client.json');first=json.loads(path.read_text())
    if not first.get('requested_disconnect'):return
    (folder/(name+'-first-client.json')).write_text(json.dumps(first,ensure_ascii=False,indent=2)+'\n')
    until=time.monotonic()+60
    while time.monotonic()<until:
        command=json.loads((folder/'lifecycle-client-plan.json').read_text())
        if command['target']==name and command['action']=='reconnect':run(name,1);return
        time.sleep(.1)
    raise RuntimeError('Native lifecycle reconnect was not requested')
names=['PrisonProbeA','PrisonProbeB','PrisonProbeC','PrisonProbeD'][:a.players]
threads=[threading.Thread(target=member,args=(n,))for n in names]
for t in threads:t.start()
for t in threads:t.join()
print(json.dumps({n:json.loads((folder/(n+'-client.json')).read_text())['login']for n in names}))

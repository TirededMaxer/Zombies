#!/usr/bin/env python3
"""Generate field, operation, boundary and spatial reference views."""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[3];D=R/'docs/development';C=D/'contracts';P=R/'docs/implementation-kit/working-profile/data'
def rd(p):return json.loads(p.read_text())
def write(p,d):p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def cell(x):return str(x).replace('|','\\|').replace('\n','<br>')
def table(head,rows):return '\n'.join(['| '+' | '.join(head)+' |','| '+' | '.join(['---']*len(head))+' |']+['| '+' | '.join(cell(x) for x in row)+' |' for row in rows])+'\n\n'
s=rd(P/'spatial-adopted.json');blocks={'schema_version':1,'doors':[{'id':v['id'],'regions':v['regions'],'price':v['price'],'closed':v['closed_blocks'],'open':v['open_blocks']} for v in s['doors']],'windows':[{'id':v['id'],'region':v['region_id'],'spawn':v['spawn'],'inside_landing':v['inside_landing'],'boards':v['board_blocks'],'vault':v['vault']} for v in s['windows']]}
write(C/'spatial-blocks.json',blocks)
text='# 完整类型字段字典\n\n由runtime-models.json生成；类型/初值/唯一写入者/生命周期共同约束实现。nullable为false时不得用null逃避初始化。\n\n'
for m in rd(C/'runtime-models.json')['models']:
 text+='## '+m['name']+'\n\nOwner：'+m['owner']+'；持久化类别：'+m['persistence']+'。\n\n'+table(['字段','类型','初值/初始化来源','可空','不变量'],[[f['name'],f['type'],f['initial'],f['nullable'],f['invariant']] for f in m['fields']])
(D/'appendices/runtime-models.md').write_text(text)
text='# 所有操作分支\n\n每操作还受统一守卫顺序约束；顺序见操作详细章。该表为设计合同，不是运行测试结果。\n\n'
for o in rd(C/'operations.json')['operations']:
 text+='## '+o['action']+'\n\n'+table(['项目','定义'],[['模块',o['owner']],['允许阶段',', '.join(o['allowed_arena_states'])],['输入',', '.join(o['inputs'])],['守卫','；'.join(o['guards'])],['原子修改','；'.join(o['atomic_changes'])],['事件',', '.join(o['events'])],['拒绝码',', '.join(o['failures'])],['专用错误文案',json.dumps(o.get('reason_text_overrides',{}),ensure_ascii=False)],['回滚',o['rollback']],['幂等',o['idempotency']]])
text+='## 拒绝反馈字典\n\n'+table(['code','默认文字键','状态变化后可重试','拒绝收费'],[[v['code'],v['default_text_key'],v['retry_after_state_change'],v['charge_on_rejection']] for v in rd(C/'reason-codes.json')['codes']])
(D/'appendices/operation-branches.md').write_text(text)
text='# 详细边界与故障验收\n\n全部状态为planned；不能把规格的算术检验标为Java或客户端验证通过。\n\n'+table(['ID','前置','操作','必须结果','责任章节'],[[v['id'],v['given'],v['when'],v['then'],f"[详情](../{v['chapter']})"] for v in rd(C/'detail-cases.json')['cases']])
text+='## 数学边界向量\n\n'+table(['ID','算法','输入','预期'],[[v['id'],v['kind'],json.dumps(v['input'],ensure_ascii=False),v['expected']] for v in rd(C/'boundary-vectors.json')['vectors']])
for t in rd(C/'timelines.json')['timelines']:
 text+='## '+t['id']+'\n\n初始：`'+json.dumps(t['initial'])+'`。\n\n'+table(['tick','事件','预期'],[[v['tick'],v['event'],v['expect']] for v in t['steps']])
(D/'appendices/detail-acceptance.md').write_text(text)
text='# 全部门窗方块坐标\n\n以下由地图采用配置直接生成，关门和修窗恢复此ID/data；门打开状态逐块另列。更改位置必须同步源配置。\n\n'
for door in blocks['doors']:
 text+='## '+door['id']+'\n\n'+table(['XYZ','关闭ID/data','打开ID/data'],[[a['position'],f"{a['id']}:{a['data']}",f"{b['id']}:{b['data']}"] for a,b in zip(door['closed'],door['open'])])
for window in blocks['windows']:
 text+='## '+window['id']+'\n\n'+table(['XYZ','完整板ID','data'],[[a['position'],a['id'],a['data']] for a in window['boards']])
(D/'appendices/spatial-blocks.md').write_text(text)
print(json.dumps({'model_fields':sum(len(m['fields']) for m in rd(C/'runtime-models.json')['models']),'models':len(rd(C/'runtime-models.json')['models'])}))

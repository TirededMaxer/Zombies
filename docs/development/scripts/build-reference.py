#!/usr/bin/env python3
"""Generate documentation views from adopted inputs."""
import argparse, hashlib, json
from pathlib import Path
ROOT = Path(__file__).resolve().parents[3]
DOC = ROOT / 'docs/development'
PROFILE = ROOT / 'docs/implementation-kit/working-profile'
DATA = PROFILE / 'data'

def read(name): return json.loads((DATA / (name+'.json')).read_text())
def dump(path, value): path.write_text(json.dumps(value, ensure_ascii=False, indent=2)+'\n')
def cell(v):
    if isinstance(v, (dict, list)): v=json.dumps(v,ensure_ascii=False,separators=(',',':'))
    if v is None: v='—'
    return str(v).replace('|', '\\|').replace('\n','<br>')
def table(headers, rows):
    return '\n'.join(['| '+' | '.join(headers)+' |','| '+' | '.join(['---']*len(headers))+' |']+['| '+' | '.join(cell(x) for x in row)+' |' for row in rows])+'\n\n'
def source(n): return f'[完整参数 {n}](../../implementation-kit/working-profile/data/{n}.json)'
def block(v): return '\n```json\n'+json.dumps(v,ensure_ascii=False,indent=2)+'\n```\n\n'

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--refresh-baseline',action='store_true');args=parser.parse_args()
    paths=[ROOT/'docs/implementation-kit/replica-supplement/data/phloxz-config-1.8.json']+list(DATA.glob('*.json'))+list((PROFILE/'worlds/DeadEnd-1.8.9').rglob('*'))+list((PROFILE/'sources/mob-heads').glob('*.json'))
    files=[{'path':str(p.relative_to(ROOT)), 'bytes':p.stat().st_size,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in sorted(set(paths)) if p.is_file()]
    manifest={'schema_version':1,'baseline_date':'2026-10-08','authority':'working-profile adopted values plus documentation decisions','files':files}
    lock=DOC/'contracts/source-manifest.json'
    if lock.exists() and not args.refresh_baseline and json.loads(lock.read_text()) != manifest:
        raise SystemExit('Source drift detected. Review changes before explicitly using --refresh-baseline.')
    dump(lock,manifest)
    out=['# 完整数值与坐标附录\n\n本附录由采用JSON生成。数值表与完整参数链接共同构成规范，完整参数中的运行契约不可因表格省略而忽略。研究证据字段不当作额外运行功能。\n\n']
    def add(x):out.append(x)
    def heading(s,n):add(f'## {s}\n\n{source(n)}\n\n')
    w=read('weapon-runtime-adopted');economy=read('economy-adopted')
    heading('所有武器等级','weapon-runtime-adopted')
    add('资料字段reserve_capacity采用总弹药容量；实际备用容量为总容量减弹匣容量。\n\n')
    add(table(['武器','level','HP每弹或片','弹匣','总弹药容量','射击tick','装填tick','升级价','击退技能tick'],[[a['weapon_id'],l['level'],l['damage_hp'],l['magazine_capacity'],l['reserve_capacity'],l['fire_ticks'],l['reload_ticks'],l['upgrade_price'],l.get('knockback_skill_ticks')] for a in w['weapons'] for l in a['levels']]))
    add(table(['武器','射程','弹片','散布度','穿透目标','爆头倍数','命中金币'],[[a['weapon_id'],a['range_blocks'],a['pellets'],a['cone_degrees'],a['penetration_targets'],a['headshot_multiplier'],economy['hit_gold_all_levels'][a['weapon_id']]] for a in w['weapons']]))
    add('### 武器逐项特殊参数\n\n')
    for a in w['weapons']:
        add('#### '+a['weapon_id']+'\n\n')
        add(block({k:v for k,v in a.items() if k not in ['levels','stats_selection','runtime_integrated','weapon_id']}))
    heading('全部逐波配额','wave-design')
    add('以下的三难度配额是已授权的项目配置，运行时不重新随机分配怪种。tick从该回合开始计，配额中的Boss计入主怪。\n\n')
    for difficulty in ['normal','hard','rip']:
        name='rounds-designed-'+difficulty;d=read(name)
        add(f'### {difficulty}\n\n{source(name)}\n\n')
        add(table(['回合','wave','开始tick','主怪数','怪种配额','外观映射'],[[r['round'],wa['wave'],wa['tick'],wa['scheduled_count'],wa['mob_quotas'],wa['equipment_variants']] for r in d['rounds'] for wa in r['waves']]))
    heading('怪物逐阶段属性','mob-attributes-adopted')
    for family in read('mob-attributes-adopted')['families']:
        add('### '+family['name']+'\n\n')
        add(table(['生效round','生效wave','继承的字段增量'],[[c['round_as_stated'],c.get('wave_as_stated') or c.get('source_default_wave'),c['changed_fields_only']] for c in family['changes']]))
    heading('怪物战斗与技能','mob-combat-adopted')
    add(table(['家族','近战基础HP','首攻tick','间隔tick','免疫','技能'],[[m['name'],m['melee_base_hp'],m['first_attack_delay_ticks'],m['attack_ticks'],m['immune'],m['skill']] for m in read('mob-combat-adopted')['mobs']]))
    heading('全部怪物外观','mob-visuals-adopted')
    add(table(['变体','家族','生效round/wave','主体/幼年','装备','手持','头部'],[[v['id'],v['mob'],[v['from_round'],v['from_wave']],[v['entity_type_1_8'],v['baby']],v['equipment'],v['main_hand'],v['head']] for v in read('mob-visuals-adopted')['variants']]))
    heading('区域与地图绑定','spatial-adopted');s=read('spatial-adopted')
    add(table(['区域','英/中名称','地板格数','范围XYZ','初始开启'],[[r['id'],r['en_name']+'/'+r['zh_name'],len(r['floor_cells']),r['bounds'],r['initially_open']] for r in s['regions']]))
    add('### 八扇门\n\n')
    add(table(['门','邻接区域','金币','方块数','完整块状态'],[[d['id'],d['regions'],d['price'],len(d['closed_blocks']),'spatial-adopted.json#/doors/'+str(i)] for i,d in enumerate(s['doors'])]))
    add('### 三十窗口\n\n')
    add(table(['窗口','区域','外侧出生XYZ','yaw/pitch','内侧落点','板数'],[[v['id'],v['region_id'],v['spawn'],[v['spawn_yaw'],v['spawn_pitch']],v['inside_landing'],len(v['board_blocks'])] for v in s['windows']]))
    add('### 所有交互点\n\n')
    add(table(['ID','类型','区域','XYZ','安全站位','商品源参数'],[[i['id'],i['kind'],i['region_id'],i['position'],i['stand'],i.get('source',{k:v for k,v in i.items() if k not in ['id','kind','region_id','position','stand']})] for i in s['interactions']]))
    add('### 玩家出生与五处箱位\n\n'+block({'player_spawns':s['player_spawns'],'chest_sites':s['chest_sites']}))
    heading('经济与机器参数','economy-adopted')
    add(block({k:v for k,v in economy.items() if k not in ['hit_gold_all_levels','hit_source','price_sources','status']}))
    heading('技能和玩家参数','perks-player-adopted');add(block(read('perks-player-adopted')))
    heading('道具参数','powerups-adopted');add(block(read('powerups-adopted')))
    heading('菜单和物品','ui-layouts');u=read('ui-layouts')
    add(table(['武器','等级','材质:data','名称键','描述键','附魔','flags'],[[a['weapon_id'],a['level'],a['material']+':'+str(a['data']),a['display_name_key'],a['description_keys'],a['enchantments'],a['hide_flags']] for a in u['active_weapon_items']]))
    add('### 菜单完整槽位和状态\n\n'+block(u['menus']))
    heading('全部静态浮空字','holograms-adopted')
    add(table(['ID','区域','文字XYZ','图标/XYZ','文本键','参数','状态'],[[h['id'],h.get('region_id',next((d['regions'] for d in s['doors'] if d['id']==h['id']),None)),h['anchor'],[h.get('icon'),h.get('icon_anchor')],h['line_keys'],h.get('params'),h.get('state_sets',h.get('visibility'))] for h in read('holograms-adopted')['entries']]))
    heading('全部声音和粒子事件','effects-adopted')
    add(table(['事件','1.8声音','音量','音高','delay/repeats','听众','粒子','最终颜色绑定'],[[e['id'],e.get('bukkit_sound_1_8'),e.get('volume'),e.get('pitch'),[e.get('delay_ticks'),e.get('repeats')],e.get('listeners'),e.get('particle_profile'),e.get('color_binding')] for e in read('effects-adopted')['events']]))
    heading('全部粒子预设','particle-presets')
    for key,value in read('particle-presets')['presets'].items():add('### '+key+'\n\n'+block(value))
    heading('颜色字典','color-contract');col=read('color-contract');add(block({k:col[k] for k in ['palette','styles','dynamic_tokens','native_nonparticle']}))
    heading('全部基础双语文本','ui-catalog')
    add('表内&色码是规范性源码，不应在文档渲染器替换成实际文字颜色。原版证据强弱详见源字段color_review。\n\n')
    add(table(['key','en_us','zh_cn','采用颜色依据'],[[e['key'],e['en_us'],e['zh_cn'],e['color_review']['status']] for e in read('ui-catalog')['entries']]))
    add('## 新增工程提示\n\n[机器可读目录](../contracts/engineering-messages.json)\n\n')
    add(table(['key','en_us','zh_cn'],[[e['key'],e['en_us'],e['zh_cn']] for e in json.loads((DOC/'contracts/engineering-messages.json').read_text())['entries']]))
    add('## 全部采用文件与指纹\n\n[JSON清单](../contracts/source-manifest.json)。文件位于原材料目录，校验时读取实际文件，不复制另一份可漂移的数值。\n\n')
    add(table(['文件','字节','SHA256'],[[f"[{Path(f['path']).name}](../../../{f['path']})",f['bytes'],f['sha256']] for f in files]))
    (DOC/'appendices/catalog.md').write_text(''.join(out))
    routing=json.loads((DOC/'contracts/group-routing.json').read_text());trace=[]
    for item in read('development-status')['items']:
        g=item['gap_id'].split('-')[0];route=routing[g]
        trace.append({'gap_id':item['gap_id'],'field':item['field'],'chapter':route['chapter'],'source_files':item['adoption_files'],'acceptance_cases':route['acceptance_cases'],'original_verified':item['original_verified'],'implementation_status':'specified_not_implemented'})
    dump(DOC/'contracts/traceability.json',{'items':trace,'meaning':'Each material field mapped to responsible specification and scenario family; mapping is not proof of semantic implementation.'})
    (DOC/'appendices/traceability.md').write_text('# 材料字段开发追踪\n\n共260项现有字段，逐条列出采用文件、责任章节和验收场景族。表中“有映射”不代表已实现，也不代表原服证据已认证。验收场景中的数值循环测试必须逐项实例化参数。\n\n'+table(['字段','内容','责任章节','采用文件','验收场景'],[[i['gap_id'],i['field'],f"[{i['chapter']}](../{i['chapter']})",'<br>'.join(source(n.removesuffix('.json')) for n in i['source_files']),', '.join(i['acceptance_cases'])] for i in trace]))
    cases=json.loads((DOC/'contracts/acceptance-cases.json').read_text())['cases']
    text='# 完整验收场景\n\n以下全部为待执行计划。每条必须保存实际状态和证据，领域测试与客户端测试分开报告。\n\n'
    for g,route in routing.items():
        text+=f'## {g}\n\n[责任规格](../{route["chapter"]})\n\n'+table(['ID','前置条件','操作','必须结果'],[[c['id'],c['given'],c['when'],c['then']] for c in cases if c['group']==g])
    text+='## 原材料后续检查\n\nsource_fidelity项允许工作版本采用现有设计；其余列入客户端和实战验收。\n\n'+table(['ID','字段','检查','类型','细节'],[[c['id'],c['gap_id'],c['title'],c['type'],c['detail']] for c in read('remaining-checks')['items']])
    (DOC/'appendices/acceptance-cases.md').write_text(text)
    print(json.dumps({'source_files':len(files),'trace_fields':len(trace),'scenarios':len(cases),'catalog_bytes':(DOC/'appendices/catalog.md').stat().st_size}))
if __name__=='__main__':main()

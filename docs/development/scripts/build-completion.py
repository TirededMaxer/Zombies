#!/usr/bin/env python3
"""Render responsibility and enemy-boundary contracts without changing evidence."""
import json
from pathlib import Path

DOC = Path(__file__).resolve().parents[1]


def read(name):
    return json.loads((DOC / 'contracts' / (name + '.json')).read_text())


def table(headers, rows):
    def cell(value):
        if isinstance(value, list):
            value = '；'.join(value)
        return str(value).replace('|', '\\|').replace('\n', '<br>')
    return '\n'.join(['| ' + ' | '.join(headers) + ' |',
                      '| ' + ' | '.join(['---'] * len(headers)) + ' |'] +
                     ['| ' + ' | '.join(cell(x) for x in row) + ' |' for row in rows]) + '\n\n'


def render_responsibilities(spec):
    out = ['# 完整插件逐模块责任合同\n\n',
           '由implementation-contracts.json生成。每项必须同时实现成功、拒绝、取消、故障、回收与指定等级证据；本表不标记现有Java代码完成。依赖表示构造能力顺序，运行时回调统一在ServiceGraph绑定。\n\n']
    for module in spec['modules']:
        out.append('## ' + module['id'] + '\n\n')
        out.append(table(['项目', '合同'], [
            ['详细规范', '[详情](../' + module['chapter'] + ')'],
            ['依赖', module['depends_on'] or ['无']],
            ['唯一负责动作', module['actions'] or ['能力服务，不持命令入口']],
            ['输入', module['inputs']], ['方法责任', module['methods']],
            ['守卫', module['guards']], ['提交', module['commit']],
            ['取消', module['cancel']], ['故障', module['failure']],
            ['清理', module['cleanup']], ['必需证据等级', module['verification_levels']]]))
    out.append('## 全部动作唯一负责者\n\n')
    out.append(table(['Action', '规范owner'], sorted(spec['action_owner'].items())))
    return ''.join(out)


def render_enemy(cases):
    text = '# 敌方伤害与导航精确验收\n\n每例为独立预期，不由生成脚本运行或改写状态。planned不是通过；adapter证据必须包含真实原生端口，不能只使用测试Geometry。\n\n'
    text += table(['ID', '边界', '前置', '执行', '必须结果', '证据等级', '状态'],
                  [[c[k] for k in ['id', 'topic', 'given', 'when', 'then',
                                   'verification_levels', 'status']] for c in cases])
    return text


def build():
    spec = read('implementation-contracts')
    cases = read('enemy-cases')['cases']
    (DOC / 'appendices/implementation-contracts.md').write_text(render_responsibilities(spec))
    (DOC / 'appendices/enemy-acceptance.md').write_text(render_enemy(cases))
    print(json.dumps(dict(modules=len(spec['modules']), action_owners=len(spec['action_owner']),
                          enemy_cases=len(cases)), ensure_ascii=False))


if __name__ == '__main__':
    build()

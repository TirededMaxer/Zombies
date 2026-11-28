#!/usr/bin/env python3
"""Render the frozen 1.8 protocol reference; optional source-hash check is read-only."""
import argparse
import hashlib
import json
from pathlib import Path

DOC = Path(__file__).resolve().parents[1]


def table(headers, rows):
    def cell(value):
        return str(value).replace('|', '\\|').replace('\n', '<br>')
    return '\n'.join(['| ' + ' | '.join(headers) + ' |',
                      '| ' + ' | '.join(['---'] * len(headers)) + ' |'] +
                     ['| ' + ' | '.join(cell(x) for x in row) + ' |' for row in rows]) + '\n\n'


def build(buildtools_root=None):
    contract = json.loads((DOC / 'contracts/protocol-layouts.json').read_text())
    sources = {}
    for row in contract['packets'] + contract['metadata'] + contract['supporting_sources']:
        name, sha = row['source'], row['source_sha256']
        if name in sources and sources[name] != sha:
            raise ValueError('Conflicting frozen source fingerprint: ' + name)
        sources[name] = sha
    if buildtools_root:
        root = Path(buildtools_root).resolve()
        for name, sha in sources.items():
            path = (root / name).resolve()
            if root not in path.parents or hashlib.sha256(path.read_bytes()).hexdigest() != sha:
                raise ValueError('Fixed native source differs: ' + name)
    out = ['# 固定1.8协议字段与原生元数据\n\n',
           f"由[protocol-layouts.json](../contracts/protocol-layouts.json)生成。{len(contract['packets'])}种包与{len(contract['metadata'])}条元数据已核对固定构建源码，"
           f"{len(sources)}份源文件指纹列于末尾；这不是ProtocolLib结构accessor索引，也不是已运行的序列化/服务端/客户端测试。"
           '固定构建不涉及启动Minecraft。具体展示时序、所有权与销毁见[平台细则](../details/06-platform-packets.md)。\n\n',
           '原生Jar SHA256：`' + contract['native_artifact_sha256'] + '`。'
           'BuildData/Bukkit/CraftBukkit/Spigot提交与[构建来源](../../../build/compatibility-sources.json)一致。\n\n',
           '## 全部输出包\n\n',
           table(['PacketType', '原生类', '用途', '存储字段', '线上序列化顺序', 'factory约束'],
                 [[p[k] for k in ['packet_type', 'native_class', 'use', 'storage_fields', 'wire_order', 'factory_rule']]
                  for p in contract['packets']]),
           '## 全部元数据\n\n',
           '子类叠加父类字段，同一index在不同实体类型中可以有不同类型/含义。'
           '本表按声明类列出，构造时必须显式选择目标实体类型的继承链。\n\n',
           table(['声明类', '父类', 'index', 'Java类型', '含义', '本插件投影规则'],
                 [[m[k] for k in ['entity_class', 'parent', 'index', 'java_type', 'meaning', 'projection_rule']]
                  for m in contract['metadata']]),
           '## 编码边界向量\n\n',
           '以下为可独立重算的编码输入/预期，不能标成实际包fixture通过。\n\n',
           table(['ID', '编码', '输入', '预期整数'],
                 [[v[k] for k in ['id', 'kind', 'input', 'expected']] for v in contract['encoding_vectors']]),
           '## 固定源码指纹\n\n',
           '相对路径以独立BuildTools工作目录为根；映射反编译文件不是可脱离对应BuildData的公开源码提交。'
           '优先使用固定Spigot补丁输出，其次CraftBukkit补丁输出，最后映射原生源码。仅保存指纹及推导合同，不把原生源码复制进插件。\n\n',
           table(['构建相对路径', 'SHA256'], sorted(sources.items()))]
    (DOC / 'appendices/protocol-reference.md').write_text(''.join(out))
    print(json.dumps(dict(packets=len(contract['packets']), metadata=len(contract['metadata']),
                          sources=len(sources), fixed_sources_checked=bool(buildtools_root))))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--buildtools-root', help='Optional fixed build source directory; read-only hash check')
    args = parser.parse_args()
    build(args.buildtools_root)

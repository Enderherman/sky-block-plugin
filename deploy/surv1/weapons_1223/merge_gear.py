"""把新武器合并进线上 gear.yml：只插入，不改原有任何一行。可重复运行。
用法：python merge_gear.py <线上 gear.yml> <仓库 sg-rpg/src/main/resources/gear.yml> [--write]
不带 --write 只检查，不写。写之前备份成 gear.yml.bak_20261223_weapons。"""
import os
import re
import shutil
import sys

live, src = sys.argv[1], sys.argv[2]
raw = open(live, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
new = open(src, encoding='utf-8').read().replace('\r\n', '\n')

if 'lm_spear:' in text:
    sys.exit('已经合并过，没有改动')


def cut(s, start, end):
    i = s.index(start)
    return s[i:s.index(end, i)]


def insert(s, pattern, add, after=False):
    m = list(re.finditer(pattern, s, re.M))
    if len(m) != 1:
        sys.exit(f'找不到唯一的插入位置：{pattern}（{len(m)} 处），没有改动')
    p = m[0].end() if after else m[0].start()
    return s[:p] + add + s[p:]


block = cut(new, '  # ===== 矛、重锤、三叉戟', '  # 不可损坏工具')
out = text
if 'SG_WangZheJingHua' not in out:
    out = insert(out, r'^  SG_ShenYuanHe: .*\n', '  SG_WangZheJingHua: "&6王者精华"\n', after=True)
out = insert(out, r'^  # 不可损坏工具', block)
if not re.search(r'^weapon-ability-worlds:', out, re.M):   # 注释里也有这个词，要按行首找
    out = insert(out, r'^shenqi-disabled-worlds:', '# 重锤腾空、三叉戟落雷只在这些世界能用\n'
                 'weapon-ability-worlds: [shuaguai, shenyuan, ziyuan, ziyuan_nether, ziyuan_the_end, lingdi, lingdi_nether, lingdi_the_end, jianzhu, gonghui]\n')

# 核对：去掉新增行后必须和原文一样
old, it = text.split('\n'), iter(out.split('\n'))
if not all(any(a == b for b in it) for a in old):
    sys.exit('核对失败：原有内容变了，没有改动')
try:
    import yaml
    a, b = yaml.safe_load(text), yaml.safe_load(out)
    assert all(b['pieces'][k] == v for k, v in a['pieces'].items())
    print('YAML 检查通过：装备', len(a['pieces']), '->', len(b['pieces']))
    print('新武器金币：', {k: v['gold'] for k, v in b['pieces'].items() if k not in a['pieces']})
except ImportError:
    print('没有 PyYAML，跳过 YAML 检查')
if '--write' in sys.argv:
    bak = live + '.bak_20261223_weapons'
    if not os.path.exists(bak):
        shutil.copy2(live, bak)
    with open(live, 'w', encoding='utf-8', newline='') as f:
        f.write(out.replace('\n', nl))
    print('已写入', live)
else:
    print('只检查，没有写入')

"""线上 SG-RPG 配置加上圣光档、弩、圣光换券，套装加的生命改成所有世界生效。
用法：python -X utf8 add_shengguang.py <线上 SG-RPG 目录> <仓库 resources 目录> [--write]
要用装了 PyYAML 的 Python。先检查，加 --write 才写；写前备份成 *.bak_20261224_shengguang。
只插入新内容；写之前解析一遍，去掉新加的以后必须和原来完全一样（线上的价格不会被仓库盖掉）。"""
import copy
import os
import re
import shutil
import sys

import yaml

live, src = sys.argv[1], sys.argv[2]
MATS = ('SG_ShuangPo', 'SG_XingHui', 'SG_ShengHui', 'SG_ShengXin')
write = []


def read(d, name):
    raw = open(os.path.join(d, name), encoding='utf-8', newline='').read()
    return raw.replace('\r\n', '\n'), '\r\n' if '\r\n' in raw else '\n'


def once(pattern, text):
    m = list(re.finditer(pattern, text, re.M))
    if len(m) != 1:
        sys.exit(f'{pattern} 找到 {len(m)} 处，应为 1 处，停下，不要手改')
    return m[0].start()


# gear.yml
text, nl = read(live, 'gear.yml')
new, _ = read(src, 'gear.yml')
before = yaml.safe_load(text)
if 6 in before['tiers'] or 'sg_sword' in before['pieces']:
    sys.exit('gear.yml 已经有圣光档，没有改动')
mats = ''.join(re.search(rf'^  {m}: .*\n', new, re.M)[0] for m in MATS)
tier = new[new.index('  # 档位号 4、5 已经给了'):new.index('\n# 装备。slot')]
pieces = new[new.index('  # ===== 弩（2026-12-24'):new.index('  # 不可损坏工具（先只做镐）')]
p = once(r'^  "?minecraft:diamond_pickaxe"?:', text)
text = text[:p] + mats + text[p:]
p = once(r'^pieces:', text)
# 档位段后面可能跟着给 pieces 写的注释，新档位要插在这些注释和空行之前
head = text[:p].split('\n')
i = len(head) - 1
while head[i].strip() == '' or head[i].startswith('#'):
    i -= 1
text = '\n'.join(head[:i + 1]) + '\n' + tier.rstrip('\n') + '\n' + '\n'.join(head[i + 1:]) + text[p:]
p = once(r'^  # 不可损坏工具（先只做镐）', text)
text = text[:p] + pieces + text[p:]
# 套装加的生命改成所有世界生效
text, n = re.subn(r'^    set-health: 10\b.*$', re.search(r'^    set-health-global: 10\b.*$', new, re.M)[0].replace('\\', r'\\'), text, flags=re.M)
if n != 1:
    sys.exit(f'set-health: 10 找到 {n} 处，应为 1 处，停下，不要手改')
after = yaml.safe_load(text)
want = yaml.safe_load(new)
same = copy.deepcopy(after)
assert same['tiers'][1].pop('set-health-global') == 10
same['tiers'][1]['set-health'] = 10
for m in MATS:
    del same['materials'][m]
assert same['tiers'].pop(6) == want['tiers'][6]
added = [k for k in same['pieces'] if k not in before['pieces']]
for k in added:
    assert same['pieces'].pop(k) == want['pieces'][k], k
assert same == before, 'gear.yml 其他内容变了，没有改动'
assert len(added) == 13, added
print('gear.yml 装备', len(before['pieces']), '->', len(after['pieces']), added)
write.append(('gear.yml', text, nl))

# skill-tickets.yml
text, nl = read(live, 'skill-tickets.yml')
new, _ = read(src, 'skill-tickets.yml')
before = yaml.safe_load(text)
if 'da_shengguang' in before['recipes']:
    sys.exit('skill-tickets.yml 已经有圣光换券，没有改动')
if any(r['slot'] == 40 for r in before['recipes'].values()):
    sys.exit('技能页 40 格已经被占了，停下')
line = re.search(r'^  da_shengguang: .*\n', new, re.M)[0]
p = once(r'^  da_shenyuan: ', text)
end = text.find('\n', p)
text = (text + '\n' + line) if end < 0 else text[:end + 1] + line + text[end + 1:]
same = yaml.safe_load(text)
assert same['recipes'].pop('da_shengguang') == yaml.safe_load(new)['recipes']['da_shengguang']
assert same == before, 'skill-tickets.yml 其他内容变了，没有改动'
print('skill-tickets.yml 配方', len(before['recipes']), '->', len(before['recipes']) + 1)
write.append(('skill-tickets.yml', text, nl))

if '--write' not in sys.argv:
    sys.exit('检查通过，加 --write 写入')
for name, body, nl in write:
    f = os.path.join(live, name)
    if not os.path.exists(f + '.bak_20261224_shengguang'):
        shutil.copy2(f, f + '.bak_20261224_shengguang')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as o:
        o.write(body.replace('\n', nl))
    os.replace(f + '.tmp', f)
    print('已写入', f)

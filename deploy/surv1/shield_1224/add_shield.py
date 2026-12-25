"""线上 gear.yml 加上玄铁重盾。用法：python -X utf8 add_shield.py <线上 gear.yml> <仓库 gear.yml> [--write]
要用装了 PyYAML 的 Python。先检查，加 --write 才写；写前备份成 gear.yml.bak_20261224_shield。
只插入重盾一段、在「其他」标签后面补名字，其余内容不动；写之前解析一遍，除了这两处都必须和原来一样。"""
import copy
import os
import re
import shutil
import sys

import yaml

live, src = sys.argv[1], sys.argv[2]
raw = open(live, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
new = open(src, encoding='utf-8').read().replace('\r\n', '\n')
before = yaml.safe_load(text)

if 'xuantie_dun' in before['pieces']:
    sys.exit('已经有玄铁重盾，没有改动')
for m in ('SG_ShenYuanHe', 'SG_WangZheJingHua'):
    if m not in before['materials']:
        sys.exit(f'materials 里没有 {m}，停下，不要手改')
used = [k for k, v in before['pieces'].items() if v.get('menu-slot') == 40]
if used:
    sys.exit(f'兑换界面 40 格已经被 {used} 占了，停下')

start = new.index('  # 玄铁重盾：')
block = new[start:new.index('\n\n', start)] + '\n'
spot = list(re.finditer(r'^  # ===== 金币神器', text, re.M)) or list(re.finditer(r'^  baibao_dai:', text, re.M))
if len(spot) != 1:
    sys.exit('找不到唯一的插入位置，停下，不要手改')
p = spot[0].start()
out = text[:p] + block + '\n' + text[p:]
out, n = re.subn(r'^(  "36": ".*旋风棒)"', r'\1、玄铁重盾"', out, flags=re.M)

after = yaml.safe_load(out)
same = copy.deepcopy(after)
piece = same['pieces'].pop('xuantie_dun')
if n:
    same['shenqi-labels']['36'] = before['shenqi-labels']['36']
assert same == before, '其他内容变了，没有改动'
print('装备', len(before['pieces']), '->', len(after['pieces']), '标签改了', n, '处')
print(piece)
if '--write' not in sys.argv:
    sys.exit('检查通过，加 --write 写入')
bak = live + '.bak_20261224_shield'
if not os.path.exists(bak):
    shutil.copy2(live, bak)
with open(live + '.tmp', 'w', encoding='utf-8', newline='') as f:
    f.write(out.replace('\n', nl))
os.replace(live + '.tmp', live)
print('已写入，备份', bak)

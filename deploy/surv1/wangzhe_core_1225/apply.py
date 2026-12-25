"""「王者精华」改名「王者之核」，加「1 个核换 2 张中券，每人每周 5 次」。
用法：python -X utf8 apply.py <plugins 目录> [--write]
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；加 --write 才写，写前备份成 *.bak_20261225_wangzhe。
内部名 SG_WangZheJingHua 不变。"""
import os
import re
import shutil
import sys

import yaml

P = sys.argv[1]
OLD, NEW = '王者精华', '王者之核'
CORE = 'SG_WangZheJingHua'
out = []


def load(rel):
    raw = open(os.path.join(P, rel), encoding='utf-8', newline='').read()
    return raw.replace('\r\n', '\n'), '\r\n' if '\r\n' in raw else '\n'


def rename(rel, extra=None):
    text, nl = load(rel)
    lines = [i for i, s in enumerate(text.split('\n')) if OLD in s and not s.lstrip().startswith('#')]
    if len(lines) != 1:
        sys.exit(f'{rel} 有 {len(lines)} 行「{OLD}」，应为 1 行，停下')
    want = yaml.safe_load(text.replace(OLD, NEW))
    text = text.replace(OLD, NEW)
    if extra:
        text = extra(text, want)
    assert yaml.safe_load(text) == want, rel + ' 其他内容变了，没有改动'
    out.append((rel, text, nl))


def gear(text, want):
    if 'refresh-materials' in want:
        sys.exit('gear.yml 已经有 refresh-materials，停下')
    want['refresh-materials'] = [CORE]
    add = ('# 改过名字或说明的材料：旧物品在进服、开箱子、捡起来时自动换成新样子，能和新的叠在一起\n'
           f'refresh-materials: [{CORE}]\n\n')
    m = list(re.finditer(r'^(#[^\n]*\n)?materials:', text, re.M))
    assert len(m) == 1, 'materials 段找不到'
    return text[:m[0].start()] + add + text[m[0].start():]


def item(text, want):
    lore = want[CORE]['Lore']
    old = '留着！以后用于装备强化'
    assert text.count(old) == 1 and any(old in s for s in lore), '物品说明对不上'
    new = '换圣光装备、王者武器和技能经验券用'
    want[CORE]['Lore'] = [s.replace(old, new) for s in lore]
    return text.replace(old, new)


rename('SG-RPG/gear.yml', gear)
rename('MythicMobs/Items/shengguang_ta.yml', item)
rename('SG-PvE/config.yml')
rename('DecentHolograms/holograms/shuaguai_ta8_boss.yml')

rel = 'SG-RPG/skill-tickets.yml'
text, nl = load(rel)
want = yaml.safe_load(text)
if 'zhong_wangzhe' in want['recipes'] or any(r['slot'] == 32 for r in want['recipes'].values()):
    sys.exit('skill-tickets.yml 已经有这条或 32 格被占，停下')
m = list(re.finditer(r'^  da_shenyuan: [^\n]*(\n|$)', text, re.M))
assert len(m) == 1, 'da_shenyuan 找不到'
line = f'  zhong_wangzhe: {{ ticket: zhong, slot: 32, amount: 2, weekly-limit: 5, cost: {{ {CORE}: 1 }} }}\n'
head = text[:m[0].end()]
text = head + ('' if head.endswith('\n') else '\n') + line + text[m[0].end():]
want['recipes']['zhong_wangzhe'] = {'ticket': 'zhong', 'slot': 32, 'amount': 2, 'weekly-limit': 5, 'cost': {CORE: 1}}
assert yaml.safe_load(text) == want, 'skill-tickets.yml 其他内容变了，没有改动'
out.append((rel, text, nl))

print('检查通过：', [r for r, _, _ in out])
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(P, rel)
    if not os.path.exists(f + '.bak_20261225_wangzhe'):
        shutil.copy2(f, f + '.bak_20261225_wangzhe')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as o:
        o.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
    print('已写入', rel)

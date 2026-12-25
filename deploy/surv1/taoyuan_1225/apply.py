"""共建桃花源 + 农夫厨房的配置：放食谱、施工图，把食谱接进尖塔首领和野外遗迹，主菜单加「共建」「食肆」。
用法：python -X utf8 apply.py <plugins 目录> [--write]
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；加 --write 才写，写前备份成 *.bak_20261225_taoyuan。
只在原来的内容里插入，不动别的。"""
import glob
import os
import re
import shutil
import sys

import yaml

P = sys.argv[1]
HERE = os.path.dirname(os.path.abspath(__file__))
SCROLLS = ['SG_ShiPu_ChangShou', 'SG_ShiPu_TieGuo', 'SG_ShiPu_LuoSong', 'SG_ShiPu_YuFu']
RUIN = '0.03'    # 每座遗迹每种食谱的机会，四种合起来约 11%
BOSS = '0.05'    # 尖塔首领每只每种食谱的机会，四种合起来约 19%
out = []


def load(rel):
    raw = open(os.path.join(P, rel), encoding='utf-8', newline='').read()
    text = raw.replace('\r\n', '\n')
    if 'SG_ShiPu' in text or 'gongjian' in text:
        sys.exit(rel + ' 已经改过，停下')
    return text, '\r\n' if '\r\n' in raw else '\n'


def one(text, pattern, repl, what):
    n = len(re.findall(pattern, text, re.M))
    if n != 1:
        sys.exit(f'{what} 找到 {n} 处，应为 1 处，停下')
    return re.sub(pattern, repl, text, count=1, flags=re.M)


def check(rel, text, want):
    if yaml.safe_load(text) != want:
        sys.exit(rel + ' 其他内容变了，停下')


# ---------- 野外遗迹 ----------
rel = 'SG-Yewai/config.yml'
text, nl = load(rel)
want = yaml.safe_load(text)
add = [f'{s} 1 {RUIN}' for s in SCROLLS]
for kind, k in want['ruins']['kinds'].items():
    text = one(text, r'^(    ' + re.escape(kind) + r': +\{ loot: \[[^\]\n]*)\]', r'\1, ' + ', '.join(f'"{a}"' for a in add) + ']', '遗迹 ' + kind)
    k['loot'] += add
check(rel, text, want)
out.append((rel, text, nl))

# ---------- 尖塔首领 ----------
todo = {'SG_T_Drop_Boss4', 'SG_T_Drop_Boss8', 'SG_T_Drop_Boss10'}
add = [f'{s} 1 {BOSS}' for s in SCROLLS]
for f in sorted(glob.glob(os.path.join(P, 'MythicMobs/DropTables/**/*.yml'), recursive=True)):
    rel = os.path.relpath(f, P)
    raw = open(f, encoding='utf-8').read()
    here = [t for t in sorted(todo) if re.search(r'^' + t + r':\s*$', raw, re.M)]
    if not here:
        continue
    text, nl = load(rel)
    want = yaml.safe_load(text)
    for t in here:
        text = one(text, r'^(' + t + r':\s*\n(?:  (?!Drops:)[^\n]*\n)*  Drops:\n)', r'\1' + ''.join(f'  - {a}\n' for a in add), t)
        want[t]['Drops'] = add + want[t]['Drops']
        todo.remove(t)
    check(rel, text, want)
    out.append((rel, text, nl))
if todo:
    sys.exit(f'没找到首领掉落表 {sorted(todo)}，停下')
# 6F 首领和旧首领共用一张掉落表，食谱直接写在 6F 首领自己的 Drops 里，旧首领不掉
rel, boss6 = 'MythicMobs/Mobs/shengguang_ta.yml', 'SG_T6_Boss_ShenYuan'
text, nl = load(rel)
want = yaml.safe_load(text)
text = one(text, r'^(' + boss6 + r':[ \t]*\n(?:(?:  [^\n]*|[ \t]*|#[^\n]*)\n)*?  Drops:[ \t]*\n)', r'\1' + ''.join(f'  - {a}\n' for a in add), boss6)
want[boss6]['Drops'] = add + want[boss6]['Drops']
check(rel, text, want)
out.append((rel, text, nl))

# ---------- 主菜单：功能那一行空着的 37、43 ----------
rel = 'zMenu/inventories/caidan.yml'
text, nl = load(rel)
want = yaml.safe_load(text)
used = set()
for it in want['items'].values():
    used |= set(it.get('slots') or [it['slot']])
if used & {37, 43}:
    sys.exit('主菜单 37 或 43 已经有东西，停下')
new = open(os.path.join(HERE, 'caidan_add.yml'), encoding='utf-8').read()
text = text.rstrip('\n') + '\n' + new
want['items'].update(yaml.safe_load('items:\n' + new)['items'])
check(rel, text, want)
out.append((rel, text, nl))

# ---------- 新文件 ----------
SRC = os.path.join(HERE, 'plugins')
new = [os.path.relpath(f, SRC) for f in glob.glob(SRC + '/**/*', recursive=True) if os.path.isfile(f)]
for rel in new:
    if os.path.exists(os.path.join(P, rel)):
        sys.exit(rel + ' 已经存在，停下')

print('检查通过，要改：', [r for r, _, _ in out], '要加：', new)
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(P, rel)
    if not os.path.exists(f + '.bak_20261225_taoyuan'):
        shutil.copy2(f, f + '.bak_20261225_taoyuan')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
for rel in new:
    os.makedirs(os.path.dirname(os.path.join(P, rel)), exist_ok=True)
    shutil.copyfile(os.path.join(SRC, rel), os.path.join(P, rel))
print('已写入')

"""宝石镶嵌的配置：放 gems.yml 和宝石物品，并把宝石接进野外奇遇、每日委托、钓鱼大赛。
用法：python -X utf8 apply.py <plugins 目录> [--write]
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；加 --write 才写，写前备份成 *.bak_20261225_gems。
只在原来的行里插入，不动别的内容。"""
import os
import re
import shutil
import sys

import yaml

P = sys.argv[1]
HERE = os.path.dirname(os.path.abspath(__file__))
GEM = 'SG_BaoShi_SuiJi'
out = []


def load(rel):
    raw = open(os.path.join(P, rel), encoding='utf-8', newline='').read()
    return raw.replace('\r\n', '\n'), '\r\n' if '\r\n' in raw else '\n'


def one(text, pattern, repl, what):
    """pattern 必须正好出现一次。"""
    n = len(re.findall(pattern, text, re.M))
    if n != 1:
        sys.exit(f'{what} 找到 {n} 处，应为 1 处，停下')
    return re.sub(pattern, repl, text, count=1, flags=re.M)


def check(rel, text, want):
    if yaml.safe_load(text) != want:
        sys.exit(rel + ' 其他内容变了，停下')


# ---------- 野外奇遇：精英 30%，遗迹 40%，陨石、空投每人 1 颗，空投再按伤害占比抽 1 颗 ----------
rel = 'SG-Yewai/config.yml'
text, nl = load(rel)
want = yaml.safe_load(text)
if GEM in text:
    sys.exit(rel + ' 已经有宝石，停下')
for mob, m in want['mobs'].items():
    text = one(text, r'^(  ' + re.escape(mob) + r':[^\n]*\n[^\n]*\bloot: \[[^\]\n]*)\]', rf'\1, "{GEM} 1 0.3"]', mob)
    m['loot'].append(GEM + ' 1 0.3')
for kind, k in want['ruins']['kinds'].items():
    text = one(text, r'^(    ' + re.escape(kind) + r': +\{ loot: \[[^\]\n]*)\]', rf'\1, "{GEM} 1 0.4"]', '遗迹 ' + kind)
    k['loot'].append(GEM + ' 1 0.4')
for ev in ('yunshi', 'kongtou'):
    m = re.search(r'^    ' + ev + r':\n(?:      [^\n]*\n|\n)+', text, re.M)
    if not m:
        sys.exit('找不到事件 ' + ev)
    seg = m[0]
    for key in ('loot', 'pool'):
        if key in want['event']['types'][ev]:
            seg = one(seg, r'^(      ' + key + r': \[[^\]\n]*)\]', rf'\1, "{GEM} 1 1"]', f'{ev} {key}')
            want['event']['types'][ev][key].append(GEM + ' 1 1')
    text = text[:m.start()] + seg + text[m.end():]
check(rel, text, want)
out.append((rel, text, nl))

# ---------- 每日委托：开幸运箱另外必得一个自选宝石袋 ----------
rel = 'SG-Quest/daily.yml'
text, nl = load(rel)
want = yaml.safe_load(text)
if 'chest-bonus' in want['daily']:
    sys.exit(rel + ' 已经有 chest-bonus，停下')
bonus = {'commands': ['dh givegem {player} zixuan 1'], 'text': ['&6自选宝石袋 ×1']}
text = one(text, r'^  chest:\n', "  # 开幸运箱时，抽奖之外必得的\n"
           "  chest-bonus: {commands: ['dh givegem {player} zixuan 1'], text: ['&6自选宝石袋 ×1']}\n  chest:\n", '幸运箱')
want['daily']['chest-bonus'] = bonus
check(rel, text, want)
out.append((rel, text, nl))

# ---------- 钓鱼大赛：前三 3/2/1 颗，其余够分的 1 颗 ----------
rel = 'SG-Quest/config.yml'
text, nl = load(rel)
want = yaml.safe_load(text)
rw = want['fishing']['rewards']
seg0 = re.search(r'^fishing:\n(?:[ #][^\n]*\n|\n)+', text, re.M)
if not seg0:
    sys.exit('找不到 fishing 段')
seg = seg0[0]
for key, n in (('1', 3), ('2', 2), ('3', 1), ('join', 1)):
    if 'commands' in rw[key] or 'text' in rw[key]:
        sys.exit(f'钓鱼大赛奖励 {key} 已经有 commands，停下')
    rw[key]['commands'] = [f'dh givegem {{player}} suiji {n}']
    rw[key]['text'] = [f'&d未鉴定的宝石 ×{n}']
    q = f'"{key}"' if key != 'join' else key
    seg = one(seg, r'^(    ' + q + r': \{money: [^\n]*)\}$',
               rf"\1, commands: ['dh givegem {{player}} suiji {n}'], text: ['&d未鉴定的宝石 ×{n}']}}", '钓鱼大赛 ' + key)
text = text[:seg0.start()] + seg + text[seg0.end():]
check(rel, text, want)
out.append((rel, text, nl))

# ---------- 新文件 ----------
new = [('gems.yml', 'SG-RPG/gems.yml'), ('shengguang_baoshi.yml', 'MythicMobs/Items/shengguang_baoshi.yml')]
for _, rel in new:
    if os.path.exists(os.path.join(P, rel)):
        sys.exit(rel + ' 已经存在，停下')

print('检查通过：', [r for r, _, _ in out] + [r for _, r in new])
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(P, rel)
    if not os.path.exists(f + '.bak_20261225_gems'):
        shutil.copy2(f, f + '.bak_20261225_gems')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
for src, rel in new:
    shutil.copyfile(os.path.join(HERE, src), os.path.join(P, rel))
print('已写入')

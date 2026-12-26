"""钓鱼体系的配置：大赛改成比最大的一条，稀有鱼物品和回收价，主菜单按钮，全服称号「江湖钓客」。
用法：python -X utf8 apply.py <dev 目录> [--write]
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；加 --write 才写，写前备份成 *.bak_20261225_yu。
只在原来的内容里插入，不动别的。屏幕上不打印文件内容（SG-Title 的配置里有数据库密码）。"""
import glob
import os
import re
import shutil
import sys

import yaml

DEV = sys.argv[1]
HERE = os.path.dirname(os.path.abspath(__file__))
S = 'surv1/plugins/'
out = []


def add(name):
    return open(os.path.join(HERE, name), encoding='utf-8').read()


def load(rel, mark):
    raw = open(os.path.join(DEV, rel), encoding='utf-8', newline='').read()
    text = raw.replace('\r\n', '\n')
    if mark in text:
        sys.exit(rel + ' 已经改过，停下')
    return text, '\r\n' if '\r\n' in raw else '\n'


def done(rel, text, nl, want):
    if yaml.safe_load(text) != want:
        sys.exit(rel + ' 其他内容变了，停下')
    out.append((rel, text, nl))


# ---------- 大赛 ----------
rel = S + 'SG-Quest/config.yml'
text, nl = load(rel, 'participation-min-fish')
want = yaml.safe_load(text)
new = add('fishing_add.yml')
want['fishing'].update(yaml.safe_load('x:\n' + new)['x'])
if len(re.findall(r'^fishing:\n  enabled: true\n', text, re.M)) != 1:
    sys.exit('找不到 fishing 段开头，停下')
done(rel, re.sub(r'^fishing:\n  enabled: true\n', lambda m: m[0] + new, text, count=1, flags=re.M), nl, want)

# ---------- 回收价：groups 是最后一段，接在文件末尾 ----------
rel = S + 'SG-Shop/recycle.yml'
text, nl = load(rel, 'yu_xun')
want = yaml.safe_load(text)
new = add('recycle_add.yml')
if list(want)[-1] != 'groups' or 'animal' not in want['categories']:
    sys.exit(rel + ' 结构和预想的不一样，停下')
want['groups'].update(yaml.safe_load('x:\n' + new)['x'])
done(rel, text.rstrip('\n') + '\n' + new, nl, want)

# ---------- 主菜单最后一行 48 格 ----------
rel = S + 'zMenu/inventories/caidan.yml'
text, nl = load(rel, 'yutu')
want = yaml.safe_load(text)
new = add('caidan_add.yml')
old = 'slots: [1,2,3,5,6,7,45,46,48,50,52]'
if text.count(old) != 1:
    sys.exit('主菜单背景那一行变了，停下')
text = text.replace(old, old.replace('48,', ''))
want['items']['background']['slots'].remove(48)
if any(48 in (i.get('slots') or [i['slot']]) for i in want['items'].values()):
    sys.exit('主菜单 48 已经有东西，停下')
want['items'].update(yaml.safe_load('x:\n' + new)['x'])
done(rel, text.rstrip('\n') + '\n' + new, nl, want)

# ---------- 称号：各服同一份 ----------
new = add('title_add.yml')
files = sorted(glob.glob(os.path.join(DEV, '*/plugins/SG-Title/config.yml')))
if os.path.join(DEV, S + 'SG-Title/config.yml').replace('\\', '/') not in [f.replace('\\', '/') for f in files]:
    sys.exit('找不到 surv1 的 SG-Title 配置，停下')
for f in files:
    rel = os.path.relpath(f, DEV)
    text, nl = load(rel, 'diaoke')
    want = yaml.safe_load(text)
    if list(want)[-1] != 'titles':
        sys.exit(rel + ' 最后一段不是 titles，停下')
    want['titles'].update(yaml.safe_load('x:\n' + new)['x'])
    done(rel, text.rstrip('\n') + '\n' + new, nl, want)

# ---------- 新文件 ----------
fresh = [('plugins/MythicMobs/Items/shengguang_yu.yml', S + 'MythicMobs/Items/shengguang_yu.yml')]
for _, rel in fresh:
    if os.path.exists(os.path.join(DEV, rel)):
        sys.exit(rel + ' 已经存在，停下')

print('检查通过，要改：', [r for r, _, _ in out], '要加：', [r for _, r in fresh])
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(DEV, rel)
    if not os.path.exists(f + '.bak_20261225_yu'):
        shutil.copy2(f, f + '.bak_20261225_yu')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
for src, rel in fresh:
    shutil.copyfile(os.path.join(HERE, src), os.path.join(DEV, rel))
print('已写入')

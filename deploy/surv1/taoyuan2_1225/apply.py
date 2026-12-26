"""桃源后续玩法：酒坊、码头、珍宝阁、温泉、每月主题。都锁着，盖好自动开。
用法：python -X utf8 apply.py <dev 目录> [--write]
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；加 --write 才写，写前备份成 *.bak_20261225_ty2。
屏幕上不打印文件内容（SG-Title 的配置里有数据库密码）。"""
import glob
import os
import shutil
import sys

import yaml

DEV = sys.argv[1]
HERE = os.path.dirname(os.path.abspath(__file__))
S = 'surv1/plugins/'
out = []


def here(name):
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


# ---------- 共建的配置：线上没人改过才整份换 ----------
rel = S + 'SG-Taoyuan/config.yml'
text, nl = load(rel, 'phase-order')
now, old = yaml.safe_load(text), yaml.safe_load(here('config_old.yml'))
now['phases']['shisi'].pop('unlock', None)
if now != old:
    sys.exit(rel + ' 和当初放的不一样，有人改过，停下')
new = here('config.yml')
out.append((rel, new, nl))

# ---------- 地皮评选的每月主题 ----------
rel = S + 'SG-Quest/config.yml'
text, nl = load(rel, 'month-themes')
want = yaml.safe_load(text)
add = here('themes_add.yml')
lines = text.split('\n')
at = [i for i, l in enumerate(lines) if l.startswith('  themes: [')]
key = [k for k, v in want.items() if isinstance(v, dict) and 'themes' in v]
if len(at) != 1 or len(key) != 1:
    sys.exit(rel + ' 找不到 themes 那一行，停下')
want[key[0]].update(yaml.safe_load('x:\n' + add)['x'])
lines[at[0] + 1:at[0] + 1] = add.rstrip('\n').split('\n')
done(rel, '\n'.join(lines), nl, want)

# ---------- 称号：各服同一份 ----------
add = here('title_add.yml')
files = sorted(glob.glob(os.path.join(DEV, '*/plugins/SG-Title/config.yml')))
if os.path.join(DEV, S + 'SG-Title/config.yml').replace('\\', '/') not in [f.replace('\\', '/') for f in files]:
    sys.exit('找不到 surv1 的 SG-Title 配置，停下')
for f in files:
    rel = os.path.relpath(f, DEV)
    text, nl = load(rel, 'chungeng')
    want = yaml.safe_load(text)
    if list(want)[-1] != 'titles':
        sys.exit(rel + ' 最后一段不是 titles，停下')
    want['titles'].update(yaml.safe_load('x:\n' + add)['x'])
    done(rel, text.rstrip('\n') + '\n' + add, nl, want)

# ---------- 鱼王榜：SG-Yu 已经跑过一次才有配置，没跑过的 jar 自己会带上 ----------
rel = S + 'SG-Yu/config.yml'
if os.path.exists(os.path.join(DEV, rel)):
    text, nl = load(rel, 'king-board')
    want = yaml.safe_load(text)
    add = '\n# 码头墙上的鱼王榜：need 那座盖好才出现，每十秒翻一种水域\nking-board: {need: matou, at: "zhucheng 57.9 67.2 -38.5 90"}   # 世界 x y z 朝向\n'
    want.update(yaml.safe_load(add))
    done(rel, text.rstrip('\n') + '\n' + add, nl, want)

# ---------- 新文件：施工图和酿酒插件的配置 ----------
fresh = []
for root, _, names in os.walk(os.path.join(HERE, 'plugins')):
    for n in names:
        src = os.path.join(root, n)
        rel = 'surv1/' + os.path.relpath(src, HERE).replace('\\', '/')
        if os.path.exists(os.path.join(DEV, rel)):
            sys.exit(rel + ' 已经存在，停下')
        fresh.append((src, rel))
if len(fresh) != 31:
    sys.exit('部署包不完整，新文件 %d 个，应该 31 个' % len(fresh))

print('检查通过，要改：', [r for r, _, _ in out], '要加 %d 个新文件' % len(fresh))
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(DEV, rel)
    if not os.path.exists(f + '.bak_20261225_ty2'):
        shutil.copy2(f, f + '.bak_20261225_ty2')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
for src, rel in fresh:
    f = os.path.join(DEV, rel)
    os.makedirs(os.path.dirname(f), exist_ok=True)
    shutil.copyfile(src, f)
print('已写入')

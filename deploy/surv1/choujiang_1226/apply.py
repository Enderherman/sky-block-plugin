"""抽奖的配置。
用法：python -X utf8 -I apply.py <dev 目录> prepare|open [--write]
prepare：各服 SG-Title 加三个没有加成的称号；食肆主题订单交满时多送 2 张抽奖券。
open：开放那天用，主菜单 28 号格加「抽奖」按钮。
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；写前备份成 *.bak_20261226_choujiang。
屏幕上不打印文件内容（SG-Title 的配置里有数据库密码）。"""
import glob
import os
import re
import shutil
import sys

import yaml

DEV, STEP = sys.argv[1:3]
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


def append(rel, mark, section, new):
    """section 是最后一段，新内容接在文件末尾。"""
    text, nl = load(rel, mark)
    want = yaml.safe_load(text)
    if list(want)[-1] != section:
        sys.exit(rel + ' 最后一段不是 ' + section + '，停下')
    want[section].update(yaml.safe_load('x:\n' + new)['x'])
    done(rel, text.rstrip('\n') + '\n' + new, nl, want)


if STEP == 'prepare':
    files = sorted(glob.glob(os.path.join(DEV, '*/plugins/SG-Title/config.yml')))
    if not any(f.replace('\\', '/').endswith(S + 'SG-Title/config.yml') for f in files):
        sys.exit('找不到 surv1 的 SG-Title 配置，停下')
    for f in files:
        append(os.path.relpath(f, DEV), 'ouhuang', 'titles', add('title_add.yml'))
    rel = S + 'SG-Taoyuan/config.yml'
    text, nl = load(rel, 'sgchoujiang')
    want = yaml.safe_load(text)
    cmd = 'sgchoujiang ticket {player} 2'
    for m in want['months'].values():
        m['goal-commands'].append(cmd)
    text, n = re.subn(r"^(    goal-commands: \[.*)\]$", lambda m: m[1] + ", '" + cmd + "']", text, flags=re.M)
    if n != len(want['months']):
        sys.exit('主题订单的奖励写法变了，停下')
    done(rel, text, nl, want)
elif STEP == 'open':
    rel = S + 'zMenu/inventories/caidan.yml'
    text, _ = load(rel, 'choujiang')
    if any(28 in (i.get('slots') or [i['slot']]) for i in yaml.safe_load(text)['items'].values()):
        sys.exit('主菜单 28 号格已经有东西，停下')
    append(rel, 'choujiang', 'items', add('open/caidan_add.yml'))
else:
    sys.exit(__doc__)

print('检查通过，要改：', [r for r, _, _ in out])
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(DEV, rel)
    if not os.path.exists(f + '.bak_20261226_choujiang'):
        shutil.copy2(f, f + '.bak_20261226_choujiang')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
print('已写入')

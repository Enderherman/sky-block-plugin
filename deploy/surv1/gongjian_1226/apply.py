"""共建桃花源二级菜单（SG-Taoyuan 1.2.0）和主菜单调整。
用法：python -X utf8 -I apply.py <dev 目录> [--write]，要用装了 PyYAML 的 Python。对不上就不改，写前备份成 .bak_20261226_gongjian。
主菜单写完在控制台 zm reload 就生效；共建界面要重启生存一区。回退：还原备份和旧 jar。"""
import filecmp
import os
import re
import shutil
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
SURV = os.path.join(sys.argv[1], 'surv1')
out = []


def read(rel):
    raw = open(os.path.join(SURV, rel), encoding='utf-8', newline='').read()
    return raw.replace('\r\n', '\n'), '\r\n' if '\r\n' in raw else '\n'


def done(rel, text, nl, want):
    if yaml.safe_load(text) != want:
        sys.exit(rel + ' 其他内容变了，停下')
    out.append((rel, text.replace('\n', nl)))


def sub(pattern, new, s):
    s, n = re.subn(pattern, new, s, flags=re.M)
    if n != 1:
        sys.exit('找不到要改的地方，停下：' + pattern)
    return s


# ---------- 主菜单：食肆收进共建，图鉴放到 43，排行榜右移一格 ----------
rel = 'plugins/zMenu/inventories/caidan.yml'
text, nl = read(rel)
want = yaml.safe_load(text)
items = want['items']
if [items.get(k, {}).get('slot') for k in ('gongjian', 'shisi', 'paihang', 'yutu')] != [37, 43, 47, 48]:
    sys.exit('主菜单和预想的不一样，停下')
del items['shisi']
items['yutu']['slot'] = 43
items['paihang']['slot'] = 48
items['background']['slots'] = sorted(items['background']['slots'] + [47])
OLD = '&f每盖好一座，就多一样新玩法'
NEW = ['&f食肆、酒坊、码头、珍宝阁、温泉都从这里进', '&f盖好一座，就多一样新玩法']
lore = items['gongjian']['item']['lore']
at = lore.index(OLD)
lore[at:at + 1] = NEW
text = sub(r'^  shisi:\n(?:    .*\n)+', '', text)
text = sub(r'^(  yutu:\n    slot: )48$', r'\g<1>43', text)
text = sub(r'^(  paihang:\n    slot: )47$', r'\g<1>48', text)
text = sub(r'^(  background:\n    slots: )\[.*\]$', r'\g<1>[' + ','.join(map(str, items['background']['slots'])) + ']', text)
text = sub('^        - "' + OLD + '"\n', ''.join('        - "%s"\n' % x for x in NEW), text)
used = [s for i in items.values() for s in (i.get('slots') or [i['slot']])]
if len(used) != len(set(used)):
    sys.exit('有两个按钮占了同一格，停下')
done(rel, text, nl, want)

# ---------- SG-Taoyuan 配置：加共建菜单里的五座楼 ----------
rel = 'plugins/SG-Taoyuan/config.yml'
text, nl = read(rel)
want = yaml.safe_load(text)
if 'halls' in want:
    sys.exit('config.yml 里已经有 halls，停下')
add = open(os.path.join(HERE, 'halls_add.yml'), encoding='utf-8').read().replace('\r\n', '\n')
want.update(yaml.safe_load(add))
done(rel, text.rstrip('\n') + '\n\n' + add, nl, want)

# ---------- jar 和更新日志 ----------
copies = [('bin/SG-Taoyuan-1.0.0.jar', 'plugins/update/SG-Taoyuan-1.0.0.jar'),
          ('updates/2026-12-26-gongjian.yml', 'plugins/SG-Gengxin/updates/2026-12-26-gongjian.yml')]
if not os.path.exists(os.path.join(SURV, 'plugins/SG-Taoyuan-1.0.0.jar')):
    sys.exit('线上没有 plugins/SG-Taoyuan-1.0.0.jar，停下')
for _, dst in copies:
    if os.path.exists(os.path.join(SURV, dst)):
        sys.exit(dst + ' 已经存在，停下')

print('检查通过，要改：', [r for r, _ in out], '要放：', [d for _, d in copies])
if '--write' not in sys.argv:
    sys.exit()
bak = os.path.join(sys.argv[1], '_build/gongjian_1226/bak')
os.makedirs(bak, exist_ok=True)
for name in ('SG-Taoyuan-1.0.0.jar', 'SG-Taoyuan/state.yml'):
    shutil.copy2(os.path.join(SURV, 'plugins', name), os.path.join(bak, os.path.basename(name)))
for rel, text in out:
    f = os.path.join(SURV, rel)
    shutil.copy2(f, f + '.bak_20261226_gongjian')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text)
    os.replace(f + '.tmp', f)
for src, dst in copies:
    f = os.path.join(SURV, dst)
    os.makedirs(os.path.dirname(f), exist_ok=True)
    shutil.copyfile(os.path.join(HERE, src), f)
    if not filecmp.cmp(os.path.join(HERE, src), f, shallow=False):
        sys.exit(dst + ' 复制不完整')
print('已写入')

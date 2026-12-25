# -*- coding: utf-8 -*-
"""把 build_sync.py 做好的包放进区服，下次重启生效。不停服、不重启，放完线上当时不变。
python -X utf8 -I place.py <区服目录> <包目录> <备份目录> [--write]
先逐个核对：原文件和做包时一样、新文件校验值对、没有别人待生效的东西；有一条不对就什么都不写。"""
import glob
import hashlib
import os
import shutil
import sys

ROOT, PKG, BAK = sys.argv[1:4]
PL = os.path.join(ROOT, 'plugins')
bad = []


def sha(p): return hashlib.sha256(open(p, 'rb').read()).hexdigest()


def j(*a): return os.path.join(*a)


steps = [l.split('\t') for l in open(j(PKG, 'move/list.txt'), encoding='utf-8').read().splitlines()]
for how, old, new, rel in steps:
    t = j(ROOT, rel)
    if sha(j(PKG, 'move/files', rel)) != new: bad.append('包里的文件坏了 ' + rel)
    if how == 'NEW' and os.path.exists(t): bad.append('本来不该有 ' + rel)
    if how != 'NEW' and not os.path.exists(t): bad.append('线上没有 ' + rel)
    elif old not in '-*' and sha(t) != old: bad.append('线上和做包时不一样 ' + rel)
up, add = sorted(os.listdir(j(PKG, 'update'))), sorted(os.listdir(j(PKG, 'plugins')))
for n in up:
    same = [os.path.basename(f) for f in glob.glob(j(PL, n.rsplit('-', 1)[0] + '-[0-9]*.jar'))]
    if same != [n]: bad.append(f'{n} 线上是 {same}')
    if os.path.exists(j(PL, 'update', n)): bad.append('update 里已经有 ' + n)
for n in add:
    if os.path.exists(j(PL, n)) and sha(j(PL, n)) != sha(j(PKG, 'plugins', n)): bad.append('已经装了别的 ' + n)
# 退回过一次的区服会留下换完的 move（没有 list.txt），挪开就行；有 list.txt 是还没生效的，不能碰
MOVE = j(PL, 'SG-PvE/move')
if os.path.exists(j(MOVE, 'list.txt')) or os.path.exists(MOVE) and not os.path.exists(j(MOVE, 'list.done.txt')): bad.append('SG-PvE/move 里有还没生效的东西')
if os.path.exists(BAK): bad.append('备份目录已经有了 ' + BAK)
print('要换', sum(s[0] != 'NEW' for s in steps), '个，新增', sum(s[0] == 'NEW' for s in steps), '个；换 jar', up, '；新 jar', add)
if bad: sys.exit('\n'.join(bad) + '\n停：什么都没写')
if '--write' not in sys.argv: sys.exit('核对通过，加 --write 才放')

keep = [r for h, _, _, r in steps if h != 'NEW'] + ['plugins/' + n for n in up]
keep += ['zhucheng/dimensions/minecraft/shuaguai/entities/' + os.path.basename(f) for f in glob.glob(j(ROOT, 'zhucheng/dimensions/minecraft/shuaguai/entities/r.*.mca'))]
for r in keep:
    os.makedirs(os.path.dirname(j(BAK, r)), exist_ok=True)
    shutil.copy2(j(ROOT, r), j(BAK, r))
open(j(BAK, 'jars.txt'), 'w', encoding='utf-8').write('\n'.join(['换 ' + n for n in up] + ['新 ' + n for n in add]) + '\n')
# 实体文件会被运行中的服改写，不比；其余备份要和线上一样
if [r for r in keep if '/entities/' not in r and '/Spawners/' not in r and sha(j(BAK, r)) != sha(j(ROOT, r))]: sys.exit('备份和线上对不上，停：还没放任何新文件')
print('备份', len(keep), '个 →', BAK)


def cp(a, b):
    os.makedirs(os.path.dirname(b), exist_ok=True)
    shutil.copy2(a, b + '.tmp')
    if sha(b + '.tmp') != sha(a): sys.exit('拷坏了 ' + b)
    os.replace(b + '.tmp', b)


if os.path.exists(MOVE):
    k = 1
    while os.path.exists(f'{MOVE}_old{k}'): k += 1
    os.rename(MOVE, f'{MOVE}_old{k}')
    if os.path.exists(MOVE + '_done'): os.rename(MOVE + '_done', f'{MOVE}_done{k}')
shutil.copytree(j(PKG, 'move'), MOVE)
wrong = [r for h, _, n, r in steps if sha(j(PL, 'SG-PvE/move/files', r)) != n]
if wrong or sha(j(PL, 'SG-PvE/move/list.txt')) != sha(j(PKG, 'move/list.txt')): sys.exit(f'拷坏了 {wrong}')
for n in up: cp(j(PKG, 'update', n), j(PL, 'update', n))
for n in add:
    if not os.path.exists(j(PL, n)): cp(j(PKG, 'plugins', n), j(PL, n))
print('放好了，下次重启生效')

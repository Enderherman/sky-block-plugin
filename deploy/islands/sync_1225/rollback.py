# -*- coding: utf-8 -*-
"""退回 place.py 之前。python -X utf8 -I rollback.py <区服目录> <备份目录> [--write]

还没重启过：把待生效的东西收走就行，线上本来就没变。
已经重启过：做一份反向清单，再重启一次时换回去（SG-PvE 启动时做）；旧 jar 放进 update。
  SG-PvE 留在新版：反向清单要靠它执行，用旧配置也能正常跑旧塔。PacketEvents、SG-ChunkFix 运行中删不掉，留着不影响，要去掉就停服后手动删。
  更新后玩家换到的圣光装备、霜魄等会留在背包里，只是旧版不认识。"""
import hashlib
import os
import shutil
import sys

ROOT, BAK = sys.argv[1:3]
WRITE = '--write' in sys.argv
PL = os.path.join(ROOT, 'plugins')
MOVE = os.path.join(PL, 'SG-PvE', 'move')
jars = [l.split(' ', 1) for l in open(os.path.join(BAK, 'jars.txt'), encoding='utf-8').read().splitlines()]


def sha(p): return hashlib.sha256(open(p, 'rb').read()).hexdigest()


def free(p):
    if os.path.exists(p): sys.exit(p + ' 已经有了，先挪开')
    return p


if os.path.exists(os.path.join(MOVE, 'list.txt')):
    if os.path.exists(os.path.join(MOVE, 'backup')): sys.exit('上次换到一半，先看日志')
    away = free(BAK + '_withdrawn')
    print('还没生效，收走待生效的文件 →', away)
    if WRITE:
        os.makedirs(away)
        shutil.move(MOVE, os.path.join(away, 'move'))
        for k, n in jars:
            p = os.path.join(PL, 'update', n) if k == '换' else os.path.join(PL, n)
            if os.path.exists(p): shutil.move(p, os.path.join(away, n))
    sys.exit()

if not os.path.exists(os.path.join(MOVE, 'list.done.txt')): sys.exit('没有换过，不用退')
old, lines, files = free(MOVE + '_done'), [], []
for l in open(os.path.join(MOVE, 'list.done.txt'), encoding='utf-8').read().splitlines():
    how, _, _, rel = l.split('\t')
    b, there = os.path.join(MOVE, 'backup', rel), os.path.exists(os.path.join(ROOT, rel))
    if os.path.exists(b):
        files.append(rel); lines.append('\t'.join(('SET' if there else 'NEW', '*', sha(b), rel)))
    elif how == 'NEW':
        lines.append('\t'.join(('DEL', '*', '-', rel)))
back = [n for k, n in jars if k == '换' and not n.startswith('SG-PvE-')]
for n in back: free(os.path.join(PL, 'update', n))
print('反向清单', len(lines), '项，换回 jar', back)
if WRITE:
    os.rename(MOVE, old)
    for rel in files:
        p = os.path.join(MOVE, 'files', rel); os.makedirs(os.path.dirname(p), exist_ok=True)
        shutil.copy2(os.path.join(old, 'backup', rel), p)
    os.makedirs(os.path.join(PL, 'update'), exist_ok=True)
    for n in back: shutil.copy2(os.path.join(BAK, 'plugins', n), os.path.join(PL, 'update', n))
    open(os.path.join(MOVE, 'list.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')
    print('写好了，下次重启生效')

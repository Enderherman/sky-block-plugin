# -*- coding: utf-8 -*-
"""退回搬塔前。python -X utf8 rollback.py <surv1 目录>
把 plugins/SG-PvE/move/backup 里的原文件做成一份反向清单，下次重启时换回去。换回后玩家在新塔里的位置不用管，进来会送回大厅。
SG-PvE 1.3.0 用旧配置也能正常跑旧塔，不必换回旧 jar。"""
import hashlib
import os
import shutil
import sys

ROOT = sys.argv[1]
MOVE = os.path.join(ROOT, 'plugins', 'SG-PvE', 'move')
DONE = os.path.join(MOVE, 'list.done.txt')
if not os.path.exists(DONE): sys.exit('没有搬过，不用退')
old = MOVE + '_done'
if os.path.exists(old): sys.exit(old + ' 已经有了，先挪开')
os.rename(MOVE, old)
lines = []
for l in open(os.path.join(old, 'list.done.txt'), encoding='utf-8'):
    how, _, _, rel = l.rstrip('\n').split('\t')
    b = os.path.join(old, 'backup', rel)
    if os.path.exists(b):
        p = os.path.join(MOVE, 'files', rel); os.makedirs(os.path.dirname(p), exist_ok=True); shutil.copy2(b, p)
        sha = hashlib.sha256(open(p, 'rb').read()).hexdigest()
        lines.append('\t'.join(('SET' if os.path.exists(os.path.join(ROOT, rel)) else 'NEW', '*', sha, rel)))
    elif how == 'NEW':
        lines.append('\t'.join(('DEL', '*', '-', rel)))
open(os.path.join(MOVE, 'list.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')
print('写好反向清单', len(lines), '项，重启后生效')

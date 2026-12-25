# -*- coding: utf-8 -*-
"""世界 BOSS 不叠招、金圈能活（12-25）。python -X utf8 apply.py <surv1 的 plugins 目录> [--write]
只换 SG-PvE/bosses.yml 里 SG_World_DuoLuo 一段；这段和 boss_old.yml 不一样就不写。
要和 SG-PvE 1.4.2 同一次重启生效；写完不要 sgpve reload。"""
import os, sys
root, here = sys.argv[1], os.path.dirname(os.path.abspath(__file__))
raw = open(os.path.join(root, 'SG-PvE', 'bosses.yml'), encoding='utf-8', newline='').read()
crlf, t = '\r\n' in raw, raw.replace('\r\n', '\n')
rd = lambda n: open(os.path.join(here, n), encoding='utf-8').read().rstrip('\n') + '\n'
old, new = rd('boss_old.yml'), rd('boss.yml')
t = t.rstrip('\n') + '\n'
if t.count(old) != 1:
    sys.exit('世界首领一段和预期不一样，没写')
t = t.replace(old, new)
print('对，换掉世界首领一段', old.count('\n'), '行 →', new.count('\n'), '行')
if '--write' in sys.argv:
    with open(os.path.join(root, 'SG-PvE', 'bosses.yml'), 'w', encoding='utf-8', newline='') as h:
        h.write(t.replace('\n', '\r\n') if crlf else t)
    print('已写')

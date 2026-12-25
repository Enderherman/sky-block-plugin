# -*- coding: utf-8 -*-
"""世界 BOSS 全方位加强（用户 12-24 22:16）。python -X utf8 apply_hard.py <surv1 的 plugins 目录> [--write]
要和 SG-PvE 1.4.0 同一次重启生效；写完不要 mm reload / sgpve reload。每处对不上就一个文件都不写。"""
import os, re, sys
root, here = sys.argv[1], os.path.dirname(os.path.abspath(__file__))
rd = lambda p: open(p, encoding='utf-8', newline='').read().replace('\r\n', '\n')
out = {}

p = os.path.join(root, 'SG-PvE', 'bosses.yml')
t, block = rd(p), rd(os.path.join(here, 'boss.yml'))
m = re.search(r'(?m)^  SG_World_DuoLuo:\n(?:(?:    .*|[ ]*)\n)*', t + '\n')
if not m:
    sys.exit('bosses.yml 里没有 SG_World_DuoLuo')
out[p] = (t[:m.start()] + block + t[m.end():]).rstrip('\n') + '\n'
print('bosses.yml 换掉世界首领一段，原', m.group(0).count('\n'), '行，新', block.count('\n'), '行')

p = os.path.join(root, 'SG-PvE', 'config.yml')
t = rd(p)
if t.count('\nmob-damage:\n') != 1 or 'SG_World_DuoLuo: { hit' in t:
    sys.exit('config.yml 的 mob-damage 对不上')
# 全套王者保护四：首领普攻实扣约 20，盾卫 12，弓手、祭司 6，骑士 5（会成群）
out[p] = t.replace('\nmob-damage:\n', '''\nmob-damage:
  SG_World_DuoLuo: { hit: 358 }
  SG_World_DunWei: { hit: 267 }
  SG_World_QiShi: { hit: 156 }
  SG_World_GongShou: { hit: 175 }
  SG_World_JiSi: { hit: 175 }
''')
print('config.yml mob-damage 加 5 行')

p = os.path.join(root, 'MythicMobs', 'Mobs', 'sg_world_boss.yml')
t = rd(p)
if 'SG_World_WangHun' in t:
    sys.exit('sg_world_boss.yml 已经改过')
for mob, a, b in [('SG_World_QiShi', 60, 350), ('SG_World_ZhuZi', 600, 1300), ('SG_World_QiuLong', 120, 450)]:
    t, n = re.subn(rf"(?m)^({mob}:\n(?:  .*\n)*?  Health: ){a}$", rf'\g<1>{b}', t)
    print(mob, '血', a, '→', b, n, '处')
    if n != 1:
        sys.exit('对不上，没写')
out[p] = t.rstrip('\n') + '\n' + rd(os.path.join(here, 'mobs_new.yml'))
print('sg_world_boss.yml 加 5 种召唤物')
if '--write' in sys.argv:
    for p, t in out.items():
        open(p, 'w', encoding='utf-8', newline='').write(t)
    print('已写', len(out), '个文件')

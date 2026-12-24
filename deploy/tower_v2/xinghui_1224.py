# -*- coding: utf-8 -*-
"""星辉碎片（紫水晶碎片，和深渊之核重复）换成萤石粉（用户 12-24 21:29、21:34）。
python -X utf8 xinghui_1224.py <surv1 的 plugins 目录> [--write]

内部名不变，旧的照样能兑换。要和 SG-PvE 1.3.1 同一次重启生效（星辉碎片、圣光之心不能合成/酿造/上铁砧，旧外观换新），
写完不要 mm reload。
"""
import os, re, sys
path = os.path.join(sys.argv[1], 'MythicMobs', 'Items', 'shengguang_ta910.yml')
t = open(path, encoding='utf-8', newline='').read()
t, n = re.subn(r'(?m)^(SG_XingHui:\r?\n  Id: )AMETHYST_SHARD(?=\r?$)', r'\g<1>GLOWSTONE_DUST', t)
print('SG_XingHui AMETHYST_SHARD → GLOWSTONE_DUST', n, '处')
if n != 1:
    sys.exit('对不上，没写')
if '--write' in sys.argv:
    with open(path, 'w', encoding='utf-8', newline='') as h:
        h.write(t)
    print('已写')

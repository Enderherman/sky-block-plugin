# -*- coding: utf-8 -*-
"""尖塔 12-24 21:28 的三处调整（用户定）。python -X utf8 tune_1224.py <surv1 的 plugins 目录> [--write]

1. 连杀、词缀怪、血月的掉落加成也作用于霜魄、星辉碎片、圣光徽记
2. 10F 首领 45 → 30 分钟：这里改文字；刷怪点用指令改：mm spawners set sg_t10_boss cooldown 1800
3. 9F、10F 怪的普攻：全套王者保护四实际扣 10 / 14 / 18（原来 8 / 12 / 16）。图鉴里的伤害数字不动，也不公告
每处原文必须正好出现指定次数，对不上就一个文件都不写。放完执行：mm reload、sgpve reload、zm reload、decentholograms reload
"""
import os, sys

HITS = [('SG_T9_JuXiong: { hit: 209 }', 'SG_T9_JuXiong: { hit: 239 }'),
        ('SG_T9_NvWu: { hit: 209, magic: 111 }', 'SG_T9_NvWu: { hit: 239, magic: 139 }'),
        ('SG_T9_JY: { hit: 267 }', 'SG_T9_JY: { hit: 292 }'),
        ('SG_T10_MoZhu: { hit: 209 }', 'SG_T10_MoZhu: { hit: 239 }'),
        ('SG_T10_YouLing: { hit: 209 }', 'SG_T10_YouLing: { hit: 239 }'),
        ('SG_T10_JY: { hit: 267 }', 'SG_T10_JY: { hit: 292 }'),
        ('SG_T10_SuiHe: { hit: 209 }', 'SG_T10_SuiHe: { hit: 239 }'),
        ('SG_T10_Boss_XingYuan: { hit: 316, sonic: 80 }', 'SG_T10_Boss_XingYuan: { hit: 338, sonic: 90 }'),
        ('SG_T10_Boss_XingWei: { hit: 209 }', 'SG_T10_Boss_XingWei: { hit: 239 }')]
EDITS = {
    'SG-PvE/config.yml': [('SG_HuiJi_JJ, SG_ShenYuanHe]', 'SG_HuiJi_JJ, SG_ShenYuanHe, SG_ShuangPo, SG_XingHui, SG_ShengHui]')] + HITS,
    'MythicMobs/Mobs/shengguang_ta910.yml': [('下一只 45 分钟内出现', '下一只 30 分钟内出现')],
    'zMenu/inventories/ta.yml': [('星渊监守者（45 分钟）', '星渊监守者（30 分钟）')],
    'DecentHolograms/holograms/shuaguai_ta10_boss.yml': [('45 分钟一只', '30 分钟一只')],
}

root, out, bad = sys.argv[1], {}, 0
for f, pairs in EDITS.items():
    path = os.path.join(root, *f.split('/'))
    t = open(path, encoding='utf-8', newline='').read()
    for a, b in pairs:
        n = t.count(a)
        print('对' if n == 1 else f'不对（{n} 处）', f, a, '→', b)
        bad += n != 1
        t = t.replace(a, b)
    out[path] = t
if bad:
    sys.exit('有对不上的，没写')
if '--write' in sys.argv:
    for path, t in out.items():
        with open(path, 'w', encoding='utf-8', newline='') as h:
            h.write(t)
    print('已写', len(out), '个文件')

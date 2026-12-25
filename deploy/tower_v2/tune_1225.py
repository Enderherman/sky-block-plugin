# -*- coding: utf-8 -*-
"""尖塔 12-25 09:35（用户定，数值我定）。python -X utf8 tune_1225.py <surv1 的 plugins 目录> [--write]

1. 系统商店回收：霜魄 20、星辉碎片 25（圣光徽记、圣光之心不收）
2. 小怪调强，只动偏弱的两种，北极熊、恶魂、精英、首领不动：
   陨铁魔猪 600→720 血，普攻全套王者保护四实扣 10→12（面板 267），跑得更快，会冲撞，更容易把人顶飞
   寒潮女巫 440→540 血，新招冰锥（前摇 0.8 秒，能躲），给同伴回血 40→60
每处原文必须正好出现指定次数，对不上就一个文件都不写。没有 SG-Shop 目录时跳过回收。
放完执行：mm reload、sgpve reload、decentholograms reload、SG-Shop 重载
"""
import os, sys

M, K, H = 'MythicMobs/Mobs/shengguang_ta910.yml', 'MythicMobs/skills/shengguang_ta910.yml', 'DecentHolograms/holograms/shuaguai_ta%s.yml'
PIG = "  Type: ZOGLIN\n  Display: '&c陨铁魔猪'\n  Health: %s\n"
WITCH = "  Type: WITCH\n  Display: '&3寒潮女巫'\n  Health: %s\n"
EDITS = {
    M: [(PIG % 600, PIG % 720, 2),
        ('    MovementSpeed: 0.3\n', '    MovementSpeed: 0.34\n', 2),
        ('  - throw{velocity=4;velocityY=7} @target ~onAttack 0.35\n',
         '  - throw{velocity=4;velocityY=7} @target ~onAttack 0.5\n  - skill{s=SG_T10_ChongZhuang} @target ~onTimer:120\n', 2),
        (WITCH % 440, WITCH % 540, 2),
        ('  - skill{s=SG_T9_BingWu} @target ~onTimer:160\n',
         '  - skill{s=SG_T9_BingWu} @target ~onTimer:160\n  - skill{s=SG_T9_BingZhui} @target ~onTimer:150\n', 2)],
    K: [('  - heal{a=40} @MobsInRadius{r=8;types=SG_T9_NvWu_W,SG_T9_NvWu_E}\n',
         '  - heal{a=60} @MobsInRadius{r=8;types=SG_T9_NvWu_W,SG_T9_NvWu_E}\n', 1),
        ('SG_T9_BingWu:\n', '''SG_T10_ChongZhuang:
  TargetConditions:
  - distance{d=>4} true
  - distance{d=<14} true
  Skills:
  - sound{s=entity.zoglin.angry;v=1.5;p=0.7} @self
  - particles{p=flame;amount=20;hS=0.5;vS=0.2;speed=0.03} @self
  - delay 12
  - leap{velocity=110} @target
SG_T9_BingZhui:
  TargetConditions:
  - distance{d=<16} true
  Skills:
  - sound{s=block.amethyst_block.chime;v=1.5;p=0.6} @self
  - particles{p=snowflake;amount=20;hS=0.4;vS=0.4;y=2} @self
  - delay 16
  - sound{s=entity.snow_golem.shoot;v=1.2;p=0.6} @self
  - projectile{onTick=SG_T9_BingZhui_T;onHit=SG_T9_BingZhui_H;velocity=14;interval=1;hR=0.8;vR=1;maxRange=20;startYOffset=1.4;targetYOffset=1;hitPlayers=true;hitNonPlayers=false;stopAtBlock=true;stopAtEntity=true} @target
SG_T9_BingZhui_T:
  Skills:
  - particles{p=snowflake;amount=4;hS=0.1;vS=0.1;speed=0} @origin
SG_T9_BingZhui_H:
  Skills:
  - damage{a=34} @target
SG_T9_BingWu:
''', 1)],
    'SG-PvE/config.yml': [('SG_T10_MoZhu: { hit: 239 }', 'SG_T10_MoZhu: { hit: 267 }', 1),
                          ('name: "&3寒潮女巫", hp: 440,', 'name: "&3寒潮女巫", hp: 540,', 1),
                          ('name: "&c陨铁魔猪", hp: 600,', 'name: "&c陨铁魔猪", hp: 720,', 1)],
}
for r in ('9_w', '9_e'):
    EDITS[H % r] = [('寒潮女巫 &7440 血', '寒潮女巫 &7540 血', 1)]
for r in ('10_n', '10_s'):
    EDITS[H % r] = [('陨铁魔猪 &7600 血', '陨铁魔猪 &7720 血', 1)]

GROUP = '''  loot_%s:
    name: %s
    category: loot
    unit: 1
    price: %d
    quota: %d
    decay: false
    icon: %s
    mythic:
    - id: %s
      material: %s
      name: %s
'''
NEW = (GROUP % ('shuangpo', '霜魄', 20, 100, 'BLUE_ICE', 'SG_ShuangPo', 'BLUE_ICE', '霜魄')
       + GROUP % ('xinghui', '星辉碎片', 25, 100, 'GLOWSTONE_DUST', 'SG_XingHui', 'GLOWSTONE_DUST', '星辉碎片'))

root, out, bad = sys.argv[1], {}, 0
rd = lambda p: open(p, encoding='utf-8', newline='').read()
for f, pairs in EDITS.items():
    path = os.path.join(root, *f.split('/'))
    raw = rd(path)
    crlf, t = '\r\n' in raw, raw.replace('\r\n', '\n')
    for a, b, want in pairs:
        n = t.count(a)
        print('对' if n == want else f'不对（{n} 处，应 {want}）', f, repr(a[:50]))
        bad += n != want
        t = t.replace(a, b)
    out[path] = t.replace('\n', '\r\n') if crlf else t

path = os.path.join(root, 'SG-Shop', 'recycle.yml')
if os.path.exists(path):
    raw = rd(path)
    crlf, t = '\r\n' in raw, raw.replace('\r\n', '\n')
    i = t.find('\n  loot_shenyuanhe:\n')
    if i < 0 or 'SG_ShuangPo' in t or 'SG_XingHui' in t:
        bad += 1
        print('不对 recycle.yml：没有深渊之核一段，或者已经加过')
    else:
        t = t[:i + 1] + NEW + t[i + 1:]
        print('对 recycle.yml 加霜魄 20、星辉碎片 25')
    out[path] = t.replace('\n', '\r\n') if crlf else t
else:
    print('没有 SG-Shop/recycle.yml，跳过回收')
if bad:
    sys.exit('有对不上的，没写')
if '--write' in sys.argv:
    for p, t in out.items():
        with open(p, 'w', encoding='utf-8', newline='') as h:
            h.write(t)
    print('已写', len(out), '个文件')

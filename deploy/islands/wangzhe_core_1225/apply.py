"""空岛 sky1、酸岛 acid1：「王者精华」改名「王者之核」、圣光每件加 1 核、核换经验券；
顺带同步生存一区 12-25 的重锤冷却 8→5、弓名（射日、后羿）、王座斧卫深渊之核 8/11/14/16% → 10/13/16/18%。
用法：python -X utf8 apply.py <plugins 目录> [--write]
要用装了 PyYAML 的 Python。先全部检查，任何一处对不上就一个文件都不改；加 --write 才写，写前备份成 *.bak_20261225_wangzhe。"""
import copy
import os
import re
import shutil
import sys

import yaml

P = sys.argv[1]
OLD, NEW = '王者精华', '王者之核'
CORE = 'SG_WangZheJingHua'
bad, out = [], []


def edit(rel, reps, change=None, extra=None):
    """reps: (旧, 新, 应有几处)。change(前) 给出改完后应有的内容，和实际解析结果逐项比。"""
    raw = open(os.path.join(P, rel), encoding='utf-8', newline='').read()
    nl = '\r\n' if '\r\n' in raw else '\n'
    text = raw.replace('\r\n', '\n')
    before = yaml.safe_load(text)
    for old, new, n in reps:
        if text.count(old) != n:
            bad.append(f'{rel}: 「{old.strip()[:40]}」应有 {n} 处，实际 {text.count(old)} 处')
        text = text.replace(old, new)
    if bad:
        return
    if extra:
        text = extra(text)
    if change:
        want = copy.deepcopy(before)
        change(want)
        if yaml.safe_load(text) != want:
            bad.append(rel + ': 改完和预期不一样')
    out.append((rel, text, nl))


def gear_text(text):
    for k in SG:
        text, n = re.subn(rf'^(  {k}: .*?cost: \{{ [^}}]*?)( \}})', rf'\g<1>, {CORE}: 1\2', text, flags=re.M)
        if n != 1:
            bad.append(f'gear.yml: {k} 找到 {n} 处')
    add = ('# 改过名字或说明的材料：旧物品在进服、开箱子、捡起来时自动换成新样子，能和新的叠在一起\n'
           f'refresh-materials: [{CORE}]\n\n')
    m = list(re.finditer(r'^(#[^\n]*\n)?materials:', text, re.M))
    if len(m) != 1:
        bad.append('gear.yml: materials 段对不上')
        return text
    return text[:m[0].start()] + add + text[m[0].start():]


SG = ['sg_sword', 'sg_bow', 'sg_crossbow', 'sg_spear', 'sg_mace', 'sg_trident', 'sg_helmet', 'sg_chest', 'sg_legs', 'sg_boots']


def gear_want(g):
    assert [k for k, p in g['pieces'].items() if p['tier'] == 6] == SG and 'refresh-materials' not in g
    g['refresh-materials'] = [CORE]
    g['materials'][CORE] = '&6' + NEW
    g['pieces']['wz_bow']['name'], g['pieces']['sg_bow']['name'] = '射日', '后羿'
    for k in ('ay_mace', 'wz_mace', 'sg_mace'):
        g['pieces'][k]['params']['leap-cooldown'] = 5
    for k in SG:
        assert CORE not in g['pieces'][k]['cost']
        g['pieces'][k]['cost'][CORE] = 1


edit('SG-RPG/gear.yml', [(OLD, NEW, 1), ('leap-cooldown: 8 }', 'leap-cooldown: 5 }', 3),
                         ('name: 王者长弓,', 'name: 射日,    ', 1), ('name: 圣光长弓,', 'name: 后羿,    ', 1)], gear_want, gear_text)

RECIPE = {'ticket': 'zhong', 'slot': 32, 'amount': 2, 'weekly-limit': 5, 'cost': {CORE: 1}}
LINE = f'  zhong_wangzhe: {{ ticket: zhong, slot: 32, amount: 2, weekly-limit: 5, cost: {{ {CORE}: 1 }} }}\n'


def ticket_want(t):
    assert 'zhong_wangzhe' not in t['recipes'] and all(r['slot'] != 32 for r in t['recipes'].values())
    t['recipes']['zhong_wangzhe'] = RECIPE


SHENYUAN = '  da_shenyuan:   { ticket: da,    slot: 31, cost: { SG_ShenYuanHe: 10 } }\n'
edit('SG-RPG/skill-tickets.yml', [(SHENYUAN, SHENYUAN + LINE, 1)], ticket_want)


def item_want(t):
    t[CORE]['Display'] = '&6&l' + NEW
    t[CORE]['Lore'][1] = '&e换圣光装备、王者武器和技能经验券用'


edit('MythicMobs/Items/shengguang_ta.yml', [("Display: '&6&l" + OLD, "Display: '&6&l" + NEW, 1),
                                            ('留着！以后用于装备强化', '换圣光装备、王者武器和技能经验券用', 1)], item_want)
edit('MythicMobs/DropTables/shengguang_ta.yml',
     [(f'  - SG_ShenYuanHe 1 0.{a}\n', f'  - SG_ShenYuanHe 1 0.{b}\n', 1) for a, b in (('16', '18'), ('14', '16'), ('11', '13'), ('08', '10'))])
RATE = ('深渊之核 8%~16%（看抢夺）', '深渊之核 10%~18%（看抢夺，8F 小怪只有它掉）', 1)
edit('SG-PvE/config.yml', [(OLD, NEW, 1), RATE])
edit('zMenu/inventories/ta.yml', [RATE])
edit('DecentHolograms/holograms/shuaguai_ta8_boss.yml', [(OLD, NEW, 1)])

if bad:
    sys.exit('什么都没改：\n' + '\n'.join(bad))
print('检查通过：', [r for r, _, _ in out])
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
for rel, text, nl in out:
    f = os.path.join(P, rel)
    if not os.path.exists(f + '.bak_20261225_wangzhe'):
        shutil.copy2(f, f + '.bak_20261225_wangzhe')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as o:
        o.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
    print('已写入', rel)

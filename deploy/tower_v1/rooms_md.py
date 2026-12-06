# -*- coding: utf-8 -*-
"""逐房间配置表 ⇄ rooms.yml
python3 rooms_md.py export <md路径>      用当前 rooms.yml（没有就用默认值）生成可填写的 md
python3 rooms_md.py import <md路径>      读用户填好的 md，写 rooms.yml（之后跑 gen_tower.py）
"""
import os, re, sys, runpy, yaml
HERE = os.path.dirname(os.path.abspath(__file__))

def load():
    sys.argv = ['gen_tower.py', '/tmp/_rooms_md_out']
    return runpy.run_path(os.path.join(HERE, 'gen_tower.py'))

RN = {'N': '北房', 'S': '南房', 'W': '西房', 'E': '东房'}
BOSSES = {2: [('SG_T2_Boss_ShiWang', '腐化尸王', 2000, 25), ('SG_T2_Boss_JunZhu', '骸骨君主', 1000, 10), ('SG_T2_Boss_MuChao', '剧毒母巢', 1500, 8)],
          4: [('SG_T4_Boss_RongYu', '熔狱之主', 3000, 14)], 6: [('SG_T6_Boss_ShenYuan', '深渊领主', 4000, 16)], 8: [('SG_T8_Boss_WangZuo', '王座之主', 6000, 24)]}
NOMELEE = {'SKELETON', 'STRAY', 'ILLUSIONER', 'CREEPER', 'WITCH'}

def export(md):
    G = load(); F = G['F']; strip = G['strip']
    L = ['# 分层刷怪塔 · 逐房间配置表（可直接填）', '',
         '> 每个房间单独设置。**只改数字列**，改完把这个文件发回给我，我导入后不停服热更新。表里现在填的是线上正在用的值。',
         '> 「ID」列别改，我靠它对应到服务器里的怪。', '',
         '填写说明：', '',
         '- **血量**：怪物最大生命值（2 点 = 1 颗心）。',
         '- **伤害**：近战每下打玩家的伤害（不穿甲时）。远程怪（射手、法师）、苦力怕、女巫这一项不生效，它们的伤害由原版弓箭、爆炸、药水决定。',
         '- **刷新间隔（秒）**：普通怪 = 房间里每个刷怪点补一次怪的间隔（每房 4 个点，各自计时）；精英 = 每隔多久检查一次、本层精英不够就补；首领 = 被打死后多久刷下一只。',
         '- **每次刷几只**：普通怪每个刷怪点一次补几只。精英和首领固定 1。',
         '- **房间同时最多**：普通怪 = 这个房间最多同时存在几只（平均分给 4 个点，比如 6 = 2+2+1+1；小于 4 时多出来的点不刷）；精英 = 整层同时最多几只；首领固定 1。',
         '- 有玩家在刷怪点 22 格内才会刷普通怪。', '']
    for n in range(1, 9):
        f = F[n]
        L += [f'## {n}F {f["name"]}', '', '| 房间 | 怪物 | 血量 | 伤害 | 刷新间隔（秒） | 每次刷几只 | 房间同时最多 | ID |', '|---|---|---|---|---|---|---|---|']
        for r in 'NSWE':
            m = f['mobs'][f['rooms'][r]]; c = G['room_cfg'](n, r)
            dm = c['damage'] if m[1] not in NOMELEE else f"{c['damage']}（不生效）"
            L.append(f"| {RN[r]} | {strip(m[2])} | {c['hp']} | {dm} | {c['cooldown']} | {c['per-spawn']} | {c['max']} | {m[0]}_{r} |")
        e = f['elite']; c = G['elite_cfg'](n)
        L.append(f"| 精英（随机一房） | {strip(e[2])} | {c['hp']} | {c['damage']} | {c['check']} | 1（固定） | {c['max']}（整层） | {e[0]} |")
        for mid, name, hp, dmg in BOSSES.get(n, []):
            c = G['boss_cfg'](n, mid, hp, dmg)
            dm = c['damage'] if mid != 'SG_T2_Boss_JunZhu' else f"{c['damage']}（不生效）"
            L.append(f"| 首领房{'（三选一）' if n == 2 else ''} | {name} | {c['hp']} | {dm} | {G['boss_cd'](n)} | 1（固定） | 1（固定） | {mid} |")
        L.append('')
    L += ['2F 三只首领共用一个刷新间隔，以第一行（腐化尸王）为准。', '']
    open(md, 'w', encoding='utf-8').write('\n'.join(L) + '\n')

def num(s):
    m = re.match(r'\s*(\d+(?:\.\d+)?)', s)
    if not m: raise ValueError(s)
    v = float(m.group(1)); return int(v) if v == int(v) else v

def imp(md):
    floors = {}; n = None
    for line in open(md, encoding='utf-8'):
        h = re.match(r'##\s*(\d)F', line)
        if h: n = int(h.group(1)); continue
        if not line.startswith('|') or n is None: continue
        c = [x.strip() for x in line.strip().strip('|').split('|')]
        if len(c) < 8 or c[0] in ('房间',) or set(c[0]) <= set('-'): continue
        fl = floors.setdefault(n, {}); mid = c[7]
        hp, dmg, cd = num(c[2]), num(c[3]), num(c[4])
        if c[0] in RN.values():
            r = [k for k, v in RN.items() if v == c[0]][0]
            fl[r] = {'hp': hp, 'damage': dmg, 'cooldown': cd, 'per-spawn': num(c[5]), 'max': num(c[6])}
        elif c[0].startswith('精英'):
            fl['elite'] = {'hp': hp, 'damage': dmg, 'check': cd, 'max': num(c[6])}
        elif c[0].startswith('首领'):
            b = fl.setdefault('boss', {})
            b.setdefault('cooldown', cd)
            b[mid] = {'hp': hp, 'damage': dmg}
    yaml.safe_dump({'floors': floors}, open(os.path.join(HERE, 'rooms.yml'), 'w', encoding='utf-8'), allow_unicode=True, sort_keys=False)
    print('rooms.yml 写好：', sum(len(v) for v in floors.values()), '项')

if __name__ == '__main__':
    {'export': export, 'import': imp}[sys.argv[1]](sys.argv[2])

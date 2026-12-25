# -*- coding: utf-8 -*-
"""杀戮尖塔重排：1F 从 y=-63 起每层 24 格，9F、10F 新建，世界 BOSS 场地顶到 y=274（2026-12-24）。
python3 gen_place.py <输出目录>    生成数据包 sg_ta10
函数（按顺序）：
  sg_ta10:start   常加载塔区，然后自己一步接一步：搬场地 → 搬 1F~8F → 清旧位置 → 建 9F、10F，完了在控制台打一行
  sg_ta10:done    取消常加载
1F~8F 和世界 BOSS 场地用 clone 原样搬，不重新生成，线上手改过的方块也会留着。
"""
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1]
sys.path.insert(0, os.path.join(HERE, '..', 'tower_v1'))
import gen_decor_v2 as d  # noqa: E402  （它也读 sys.argv[1] 当输出目录）


def FY(n):
    return -63 + 24 * (n - 1)


d.FY = FY
X1, X2, Z1, Z2 = -46, 49, 254, 346
DOWN, UP = 127, 18
sb, fill = d.sb, d.fill
cmd = d.cmd


def take():
    out = list(cmd)
    cmd.clear()
    return out


# ---------- 搬 ----------
def clone(y1, y2, dy):
    d.ex(f'clone {X1} {y1} {Z1} {X2} {y2} {Z2} {X1} {y1 + dy} {Z1} strict replace force')


steps = []
for y in range(299, 253, -3):  # 场地 254~301，从上往下
    clone(y, y + 2, UP)
    steps.append(take())
for y in range(63, 243, 3):  # 1F~8F 63~242，从下往上
    clone(y, y + 2, -DOWN)
    steps.append(take())
for y in range(116, 272, 3):  # 清旧位置，272 起是新场地
    fill(X1, y, Z1, X2, y + 2, Z2, 'air', 'strict')
    steps.append(take())

# ---------- 9F、10F ----------
d.TH[(9, 'A')] = dict(name='霜寂圣堂', wall='polished_diorite', trim='quartz_pillar', light='sea_lantern',
                      floor=[('snow_block', 6), ('packed_ice', 1), ('polished_diorite', 3), ('light_blue_terracotta', 1)],
                      relief='snow_block', carpet=None, props='chapel')
d.TH[(9, 'B')] = dict(name='寒潮药庐', wall='dark_prismarine', trim='stripped_warped_stem', light='sea_lantern',
                      floor=[('prismarine_bricks', 4), ('snow_block', 3), ('warped_planks', 2), ('packed_ice', 1)],
                      relief='snow_block', carpet=None, props='brew')
d.TH[(10, 'A')] = dict(name='陨铁坑', wall='blackstone', trim='polished_basalt[axis=y]', light='shroomlight',
                       floor=[('smooth_basalt', 3), ('tuff', 3), ('deepslate', 3), ('raw_iron_block', 1)],
                       relief='tuff', carpet=None, props='crater')
d.TH[(10, 'B')] = dict(name='星火回廊', wall='obsidian', trim='crying_obsidian', light='pearlescent_froglight',
                       floor=[('blue_concrete', 4), ('black_concrete', 2), ('purple_concrete', 2), ('amethyst_block', 1)],
                       relief='purple_concrete', carpet=None, props='star')
d.HALL[9] = ('polished_diorite', ['snow_block', 'polished_diorite'], 'sea_lantern')
d.HALL[10] = ('blackstone', ['blue_concrete', 'purple_terracotta'], 'pearlescent_froglight')
OLD_WALLS = {9: ('tuff_bricks', 'deepslate_tiles', 'waxed_copper_bulb', 'iron_block', 'waxed_oxidized_cut_copper',
                 'waxed_weathered_copper', 'polished_deepslate', 'purpur_block'),
             10: ('polished_blackstone_bricks', 'gilded_blackstone', 'cracked_polished_blackstone_bricks')}
OLD_LIGHT = ('waxed_copper_bulb', 'shroomlight', 'glowstone', 'sea_lantern')
d.KIND14 = d.KIND14 + ('chapel', 'brew', 'crater', 'star')
old_prop, old_feature = d.prop14, d.feature14


def prop14(kind, x, y, z, rnd):
    k = rnd.random()
    if kind == 'chapel':
        if k < 0.35: sb(x, y, z, 'snow[layers=%d]' % rnd.randint(2, 6))
        elif k < 0.6: h = rnd.randint(1, 4); fill(x, y, z, x, y + h, z, 'packed_ice'); sb(x, y + h + 1, z, 'blue_ice')
        elif k < 0.8: sb(x, y, z, 'diorite_wall'); sb(x, y + 1, z, 'soul_lantern')
        else: sb(x, y, z, 'white_candle[candles=%d,lit=true]' % rnd.randint(1, 4))
    elif kind == 'brew':
        if k < 0.3: sb(x, y, z, 'cauldron')
        elif k < 0.5: sb(x, y, z, 'brewing_stand')
        elif k < 0.7: sb(x, y, z, 'barrel[facing=up]')
        elif k < 0.85: sb(x, y, z, 'warped_fence'); sb(x, y + 1, z, 'soul_lantern')
        else: sb(x, y, z, 'snow[layers=%d]' % rnd.randint(2, 5))
    elif kind == 'crater':
        if k < 0.3: sb(x, y, z, 'raw_iron_block')
        elif k < 0.55: sb(x, y, z, 'magma_block')
        elif k < 0.8: fill(x, y, z, x, y + rnd.randint(1, 3), z, 'basalt[axis=y]')
        else: sb(x, y, z, 'heavy_core')
    elif kind == 'star':
        if k < 0.35: sb(x, y, z, 'end_rod[facing=up]')
        elif k < 0.6: sb(x, y - 1, z, 'amethyst_block'); sb(x, y, z, 'amethyst_cluster[facing=up]')
        elif k < 0.8: fill(x, y, z, x, y + rnd.randint(1, 3), z, 'crying_obsidian')
        else: sb(x, y, z, 'purple_stained_glass')
    else:
        old_prop(kind, x, y, z, rnd)


def feature14(n, r, kind, cx, cz, y, strips, rnd):
    if kind not in ('chapel', 'brew', 'crater', 'star'):
        return old_feature(n, r, kind, cx, cz, y, strips, rnd)

    def ok(x, z):
        return not any(d.in_strips(a, b, strips, 1) for a in range(x - 1, x + 2) for b in range(z - 1, z + 2))
    corners = [(cx + a, cz + b) for a in (-9, 9) for b in (-9, 9) if ok(cx + a, cz + b)]
    for i, (x, z) in enumerate(corners):
        fill(x - 1, y, z - 1, x + 1, y + 8, z + 1, 'air')
        fill(x - 1, y - 1, z - 1, x + 1, y - 1, z + 1, d.TH[(n, 'A' if r in 'NS' else 'B')]['relief'])
        if kind == 'chapel':  # 冰封的圣像：石英底座 + 冰柱里一团灯
            fill(x - 1, y, z - 1, x + 1, y, z + 1, 'smooth_quartz')
            fill(x, y + 1, z, x, y + 5, z, 'blue_ice'); sb(x, y + 3, z, 'sea_lantern')
            for (a, b) in [(1, 0), (-1, 0), (0, 1), (0, -1)]: fill(x + a, y + 1, z + b, x + a, y + 2, z + b, 'packed_ice')
        elif kind == 'brew':  # 药柜
            fill(x - 1, y, z - 1, x + 1, y + 2, z + 1, 'warped_planks'); fill(x - 1, y + 1, z, x + 1, y + 1, z, 'bookshelf')
            fill(x, y + 1, z - 1, x, y + 1, z + 1, 'bookshelf'); sb(x, y + 3, z, 'brewing_stand')
        elif kind == 'crater':  # 陨石：岩浆块芯
            fill(x - 1, y, z - 1, x + 1, y + 2, z + 1, 'blackstone'); fill(x, y, z - 1, x, y + 2, z + 1, 'magma_block')
            fill(x - 1, y + 1, z, x + 1, y + 1, z, 'magma_block'); sb(x, y + 3, z, 'raw_iron_block')
        else:  # 星柱
            fill(x, y, z, x, y + 7, z, 'crying_obsidian'); sb(x, y + 8, z, 'pearlescent_froglight')
            for (a, b, h) in [(1, 0, 2), (-1, 0, 4), (0, 1, 5), (0, -1, 3)]: sb(x + a, y + h, z + b, 'amethyst_block')
    # 天花板：圣堂挂冰棱，星空两种都点星
    for _ in range(18):
        x, z = cx + rnd.randint(-11, 11), cz + rnd.randint(-11, 11)
        if kind in ('chapel', 'brew'): fill(x, y + 10 - rnd.randint(1, 2), z, x, y + 9, z, 'packed_ice')
        else: sb(x, y + 10, z, 'sea_lantern' if rnd.random() < 0.5 else 'pearlescent_froglight')
    if kind == 'crater':  # 中间一圈撞击痕
        for x in range(cx - 7, cx + 8):
            for z in range(cz - 7, cz + 8):
                r2 = (x - cx) ** 2 + (z - cz) ** 2
                if 36 <= r2 <= 49: sb(x, y - 1, z, 'raw_iron_block' if rnd.random() < 0.5 else 'gray_concrete')
                elif r2 < 9: sb(x, y - 1, z, 'cracked_deepslate_tiles')


_strips = d.door_strips
d.door_strips = lambda n, r: _strips(8 if n == 10 else n, r)  # 10F 和 8F 一样有首领房
d.prop14, d.feature14 = prop14, feature14


def shell(src, n):
    """把 7F/8F 的壳搬上来当底子（门洞、走廊、天花板都现成）。"""
    dy = FY(n) - FY(src)
    for y in range(FY(src) - 2, FY(src) + 11, 3):
        clone(y, y + 2, dy)


def boss10(rnd):
    n = 10; y = FY(n); cx, cz = d.BOSS_C; x1, z1, x2, z2 = d.BOSS_BOX
    fill(x1 + 1, y, z1 + 1, x2 - 1, y + 9, z2 - 1, 'air')
    for x in range(x1 + 1, x2):
        for z in range(z1 + 1, z2):
            r = ((x - cx) ** 2 + (z - cz) ** 2) ** 0.5
            if r < 1.5: b = 'crying_obsidian'
            elif 5.5 <= r <= 6.5: b = 'amethyst_block'
            elif r > 11: b = 'sculk' if rnd.random() < 0.5 else 'obsidian'
            else: b = rnd.choices(['black_concrete', 'blue_concrete', 'purple_terracotta', 'pearlescent_froglight'], [40, 38, 16, 6])[0]
            sb(x, y - 1, z, b)
    for (a, b) in [(-11, -11), (11, -11), (-11, 11), (11, 11)]:
        fill(cx + a, y, cz + b, cx + a, y + 8, cz + b, 'crying_obsidian'); sb(cx + a, y + 9, cz + b, 'pearlescent_froglight')
    for x in range(x1 + 1, x2):
        for z in range(z1 + 1, z2):
            k = rnd.random()
            sb(x, y + 10, z, 'sea_lantern' if k < 0.04 else 'pearlescent_froglight' if k < 0.08 else 'black_concrete')


shell(7, 9); shell(8, 10)
steps.append(take())
for n in (8, 9):  # 塔身竖井
    fill(-9, FY(n) + 11, 291, 9, FY(n) + 22, 309, 'deepslate_bricks', 'hollow')
rnd = random.Random(20261225)
for n in (9, 10):
    d.OLD_THEME[n] = d.OLD_THEME[n - 2]
    x1, z1, x2, z2 = d.HALL_BOX
    boxes = [d.HALL_BOX, (-3, 287, 3, 291), (-3, 309, 3, 313), (-13, 297, -9, 303), (9, 297, 13, 303)]
    if n == 10: boxes += [(13, 267, 19, 273), d.BOSS_BOX]
    for (a, b, c, e) in boxes:  # 大厅、走廊、首领房的墙
        for w in OLD_WALLS[n]:
            fill(a, FY(n) - 1, b, c, FY(n) + 10, e, d.HALL[n][0], f'replace minecraft:{w}')
    # 旧层的大厅摆件清掉（门洞高度以下的墙不动）
    fill(x1 + 1, FY(n), z1 + 1, x2 - 1, FY(n) + 9, z2 - 1, 'air')
    d.decorate_hall(n, rnd)
    for r in 'NSWE':
        steps.append(take())
        d.decorate_room(n, r, d.TH[(n, 'A' if r in 'NS' else 'B')], rnd, old=OLD_WALLS[n] + OLD_LIGHT)
    # 房间换墙会把共用的走廊墙带成房间材质，大厅一侧再统一一次
steps.append(take())
boss10(rnd)
# door_strips 只认 2/4/6/8 层有首领房，10F 北房通往首领房的门口再清一次
y = FY(10); fill(8, y, 267, 13, y + 4, 273, 'air'); fill(13, y, 268, 20, y + 4, 272, 'air')
fill(8, y - 1, 267, 12, y - 1, 273, 'black_concrete')
for (a, b, c, e) in [(-13, 261, 49, 291), (-39, 292, 39, 339)]:  # 8F 留下的红毯
    fill(a, y, b, c, y, e, 'air', 'replace minecraft:red_carpet')
x1, z1, x2, z2 = d.BOSS_BOX
fill(x1, y - 1, z1, x2, y + 9, z2, 'pearlescent_froglight', 'replace minecraft:glowstone')
steps.append(take())

# ---------- 写数据包 ----------
base = os.path.join(OUT, 'sg_ta10', 'data', 'sg_ta10', 'function')
os.makedirs(base, exist_ok=True)


def w(name, lines):
    open(os.path.join(base, name + '.mcfunction'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')


open(os.path.join(OUT, 'sg_ta10', 'pack.mcmeta'), 'w', encoding='utf-8').write(
    '{"pack": {"description": "杀戮尖塔重排", "min_format": [101, 0], "max_format": 9999}}\n')
FL = 'execute in minecraft:shuaguai run forceload %s -48 240 64 352'
w('start', [FL % 'add', 'schedule function sg_ta10:s0 40t'])
for i, s in enumerate(steps):
    nxt = f'schedule function sg_ta10:s{i + 1} 3t' if i + 1 < len(steps) else 'say [sg_ta10] 塔重排完成'
    w(f's{i}', s + [nxt])
w('done', [FL % 'remove'])
print('步数', len(steps), '命令', sum(map(len, steps)), '单步最多', max(map(len, steps)))

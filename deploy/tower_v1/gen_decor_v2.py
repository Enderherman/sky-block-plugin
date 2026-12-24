# -*- coding: utf-8 -*-
"""杀戮尖塔 1F~8F 主题重铺 + 首领房机制地形 + 9F 世界首领「圣光审判庭」（2026-12-22 重做）。
python3 gen_decor_v2.py <输出目录>
写出：
  装饰v2-1到4F.txt     1F~4F 四个房间、大厅、2F 首领房（按每间房的怪物定主题，2026-12-23 用户要求）
  装饰v2-5到8F.txt     5F~8F 四个房间、大厅、首领房（4F/6F/8F 首领房也在这里）
  装饰v2-7F傀儡工坊.txt 7F 南北两房改成「傀儡工坊」（2026-12-23 潜影贝换铁傀儡），在 5到8F 之后跑
  装饰v2-9F审判庭.txt   拆掉 9F 方盒子，建直径约 81 格的圆厅
开着服用控制台/RCON 逐条执行即可，不用停服；执行前先备份塔区（部署说明里有）。
只动墙里面：墙体换材质用 replace，不动门洞、电梯 NPC、悬浮字和刷怪点坐标。
每个房间中心 8 格内是刷怪区，只换地面材质、不放挡路的东西。
"""
import sys, os, math, random
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)

def FY(n): return 64 + 24 * (n - 1)
ROOM_C = {'N': (0, 274), 'S': (0, 326), 'W': (-26, 300), 'E': (26, 300)}
ROOM_BOX = {'N': (-13, 261, 13, 287), 'S': (-13, 313, 13, 339), 'W': (-39, 287, -13, 313), 'E': (13, 287, 39, 313)}
HALL_BOX = (-9, 291, 9, 309)
BOSS_C = (34, 270)
BOSS_BOX = (19, 255, 49, 285)
OLD_THEME = {1: ('mossy_stone_bricks', 'podzol', 'shroomlight'),
             2: ('bone_block', 'packed_mud', 'glowstone'),
             3: ('mossy_cobblestone', 'moss_block', 'ochre_froglight'),
             4: ('nether_bricks', 'netherrack', 'glowstone'),
             5: ('polished_blackstone_bricks', 'polished_blackstone', 'verdant_froglight'),
             6: ('deepslate_tiles', 'sculk', 'pearlescent_froglight'),
             7: ('purpur_block', 'end_stone_bricks', 'sea_lantern'),
             8: ('quartz_bricks', 'smooth_quartz', 'glowstone')}
cmd = []
def ex(c): cmd.append(f'execute in minecraft:shuaguai run {c}')
def sb(x, y, z, b): ex(f'setblock {x} {y} {z} minecraft:{b}')
def fill(x1, y1, z1, x2, y2, z2, b, mode=''):
    x1, x2 = sorted((x1, x2)); y1, y2 = sorted((y1, y2)); z1, z2 = sorted((z1, z2))
    ex(f'fill {x1} {y1} {z1} {x2} {y2} {z2} minecraft:{b}' + (f' {mode}' if mode else ''))

# ---------- 小工具 ----------
def noise2(seed):
    """平滑的二维值噪声（0~1）。"""
    r = random.Random(seed)
    g = {}
    def v(ix, iz):
        if (ix, iz) not in g: g[(ix, iz)] = r.random()
        return g[(ix, iz)]
    def f(x, z, s=6.0):
        x, z = x / s, z / s
        ix, iz = math.floor(x), math.floor(z); fx, fz = x - ix, z - iz
        fx, fz = fx * fx * (3 - 2 * fx), fz * fz * (3 - 2 * fz)
        a = v(ix, iz) + (v(ix + 1, iz) - v(ix, iz)) * fx
        b = v(ix, iz + 1) + (v(ix + 1, iz + 1) - v(ix, iz + 1)) * fx
        return a + (b - a) * fz
    return f

def door_strips(n, r):
    """房间中心到门的通道（保持平地）。"""
    s = {'N': [(-3, 274, 3, 287)] + ([(0, 266, 13, 274)] if n in (2, 4, 6, 8) else []), 'S': [(-3, 313, 3, 326)],
         'W': [(-26, 296, -13, 304)], 'E': [(13, 296, 26, 304)]}[r]
    return s

def in_strips(x, z, strips, pad=0):
    return any(x1 - pad <= x <= x2 + pad and z1 - pad <= z <= z2 + pad for (x1, z1, x2, z2) in strips)

# ---------- 主题 ----------
# floor: [(方块, 权重)] 地面随机；wall 墙；trim 墙脚/柱；light 天花板灯；relief 地形方块；props 摆件函数
TH = {
 (1, 'A'): dict(name='荒芜墓地', wall='mossy_stone_bricks', trim='stripped_dark_oak_log', light='shroomlight',
                floor=[('podzol', 5), ('coarse_dirt', 3), ('rooted_dirt', 2), ('moss_block', 1)], relief='podzol',
                carpet=None, props='grave'),
 (1, 'B'): dict(name='蛛网洞窟', wall='stone', trim='mossy_cobblestone', light='shroomlight',
                floor=[('stone', 4), ('andesite', 3), ('moss_block', 2), ('cobblestone', 2)], relief='andesite',
                carpet=None, props='cave'),
 (2, 'A'): dict(name='枯骨礼堂', wall='bone_block', trim='chiseled_tuff_bricks', light='sea_lantern',
                floor=[('tuff_bricks', 4), ('calcite', 3), ('polished_diorite', 2), ('tuff', 2)], relief='tuff',
                carpet=None, props='ossuary'),
 (2, 'B'): dict(name='火药矿库', wall='spruce_planks', trim='stripped_spruce_log', light='glowstone',
                floor=[('packed_mud', 3), ('cobblestone', 3), ('spruce_planks', 3), ('coarse_dirt', 2)], relief='cobblestone',
                carpet=None, props='powder'),
 (3, 'A'): dict(name='黄沙古冢', wall='cut_sandstone', trim='chiseled_sandstone', light='ochre_froglight',
                floor=[('smooth_sandstone', 4), ('sandstone', 4), ('cut_sandstone', 2), ('packed_mud', 1)], relief='sandstone',
                carpet=None, props='tomb'),
 (3, 'B'): dict(name='剧毒蛛巢', wall='mossy_cobblestone', trim='warped_stem', light='verdant_froglight',
                floor=[('moss_block', 4), ('green_terracotta', 3), ('warped_nylium', 2), ('mossy_cobblestone', 2)], relief='moss_block',
                carpet=None, props='nest'),
 (3, 'C'): dict(name='霜蛛冰窟', wall='packed_ice', trim='blue_ice', light='sea_lantern',
                floor=[('snow_block', 6), ('light_blue_terracotta', 1), ('calcite', 2), ('packed_ice', 1)], relief='snow_block',
                carpet=None, props='ice'),
 (4, 'A'): dict(name='熔火圣殿', wall='red_nether_bricks', trim='polished_basalt[axis=y]', light='shroomlight',
                floor=[('blackstone', 4), ('netherrack', 4), ('nether_bricks', 3), ('crimson_nylium', 1)], relief='blackstone',
                carpet=None, props='forge'),
 (4, 'B'): dict(name='掠夺者营地', wall='dark_oak_planks', trim='dark_oak_log', light='glowstone',
                floor=[('coarse_dirt', 4), ('packed_mud', 3), ('dark_oak_planks', 2), ('rooted_dirt', 2)], relief='coarse_dirt',
                carpet=None, props='camp'),
 (5, 'A'): dict(name='苍白林地', wall='stripped_pale_oak_wood', trim='pale_oak_log', light='pearlescent_froglight',
                floor=[('pale_moss_block', 6), ('moss_block', 1), ('coarse_dirt', 1), ('podzol', 1)], relief='pale_moss_block',
                carpet='pale_moss_carpet', props='pale'),
 (5, 'B'): dict(name='腐沼', wall='mud_bricks', trim='mangrove_log', light='verdant_froglight',
                floor=[('mud', 5), ('packed_mud', 2), ('muddy_mangrove_roots', 2), ('moss_block', 1)], relief='mud',
                carpet='moss_carpet', props='swamp'),
 (6, 'A'): dict(name='焦土沙丘', wall='cut_red_sandstone', trim='chiseled_red_sandstone', light='ochre_froglight',
                floor=[('red_sandstone', 4), ('orange_terracotta', 3), ('cut_red_sandstone', 1), ('smooth_red_sandstone', 2), ('coarse_dirt', 1)], relief='smooth_red_sandstone',
                carpet=None, props='dune'),
 (6, 'B'): dict(name='骸骨荒原', wall='smooth_sandstone', trim='bone_block', light='ochre_froglight',
                floor=[('sandstone', 3), ('coarse_dirt', 3), ('packed_mud', 2), ('terracotta', 2)], relief='sandstone',
                carpet=None, props='bones'),
 (7, 'A'): dict(name='裂隙试炼厅', wall='tuff_bricks', trim='waxed_oxidized_cut_copper', light='waxed_copper_bulb[lit=true]',
                floor=[('polished_tuff', 5), ('chiseled_tuff', 1), ('tuff_bricks', 2)], relief='tuff',
                carpet=None, props='trial'),
 (7, 'C'): dict(name='傀儡工坊', wall='deepslate_tiles', trim='iron_block', light='shroomlight',
                floor=[('smooth_stone', 5), ('polished_andesite', 4), ('waxed_cut_copper', 1), ('stone_bricks', 2)], relief='andesite',
                carpet=None, props='golem'),
 (7, 'B'): dict(name='风暴浮岛', wall='tuff_bricks', trim='waxed_weathered_copper', light='waxed_copper_bulb[lit=true]',
                floor=[('polished_tuff', 4), ('waxed_copper_grate', 1), ('tuff', 2)], relief='end_stone',
                carpet=None, props='float'),
 (8, 'A'): dict(name='王庭', wall='polished_blackstone_bricks', trim='gilded_blackstone', light='glowstone',
                floor=[('polished_blackstone', 4), ('quartz_bricks', 4)], relief='polished_blackstone',
                carpet='red_carpet', props='court', checker=('polished_blackstone', 'quartz_bricks')),
 (8, 'B'): dict(name='王庭箭塔', wall='polished_blackstone_bricks', trim='gilded_blackstone', light='glowstone',
                floor=[('polished_blackstone', 4), ('quartz_bricks', 4)], relief='polished_blackstone',
                carpet='red_carpet', props='archer', checker=('polished_blackstone', 'quartz_bricks')),
}
HALL = {1: ('mossy_stone_bricks', ['stone_bricks', 'podzol'], 'shroomlight'),
        2: ('bone_block', ['tuff_bricks', 'packed_mud'], 'glowstone'),
        3: ('mossy_cobblestone', ['moss_block', 'smooth_sandstone'], 'ochre_froglight'),
        4: ('red_nether_bricks', ['blackstone', 'nether_bricks'], 'shroomlight'),
        5: ('stripped_pale_oak_wood', ['pale_moss_block', 'mud'], 'pearlescent_froglight'),
        6: ('cut_red_sandstone', ['red_sandstone', 'smooth_red_sandstone'], 'ochre_froglight'),
        7: ('tuff_bricks', ['polished_tuff', 'chiseled_tuff'], 'waxed_copper_bulb[lit=true]'),
        8: ('polished_blackstone_bricks', ['polished_blackstone', 'quartz_bricks'], 'glowstone')}

def patch(lst, v):
    """按噪声值成片选材质：第一个是主材质，后面的按权重成块出现。"""
    t = sum(w for _, w in lst); acc = 0
    for b, w in lst:
        acc += w / t
        if v <= acc: return b
    return lst[-1][0]

def weighted(rnd, lst):
    t = sum(w for _, w in lst); x = rnd.random() * t
    for b, w in lst:
        x -= w
        if x <= 0: return b
    return lst[-1][0]

# ---------- 摆件 ----------
def tree_pale(x, y, z, h, rnd):
    fill(x, y, z, x, y + h - 1, z, 'pale_oak_log')
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) + abs(dz) <= 3:
                sb(x + dx, y + h, z + dz, 'pale_oak_leaves[persistent=true]')
                if abs(dx) + abs(dz) <= 1: sb(x + dx, y + h + 1, z + dz, 'pale_oak_leaves[persistent=true]')
                if abs(dx) + abs(dz) == 3 and rnd.random() < 0.6:
                    sb(x + dx, y + h - 1, z + dz, 'pale_hanging_moss[tip=true]')

def prop(kind, x, y, z, rnd, maxh):
    if kind == 'pale':
        k = rnd.random()
        if k < 0.25 and maxh >= 7: tree_pale(x, y, z, rnd.randint(4, 5), rnd)
        elif k < 0.6: sb(x, y, z, rnd.choice(['closed_eyeblossom', 'open_eyeblossom', 'pale_moss_carpet']))
        else: sb(x, y, z, 'pale_moss_carpet')
    elif kind == 'swamp':
        k = rnd.random()
        if k < 0.2: fill(x, y, z, x, y + rnd.randint(1, 3), z, 'mangrove_log'); sb(x, y + 4, z, 'mangrove_leaves[persistent=true]')
        elif k < 0.5: sb(x, y, z, 'mangrove_roots')
        elif k < 0.8: sb(x, y, z, 'moss_carpet')
        else: sb(x, y - 1, z, 'moss_block'); sb(x, y, z, 'azalea')
    elif kind == 'dune':
        k = rnd.random()
        if k < 0.3: sb(x, y - 1, z, 'red_terracotta'); sb(x, y, z, 'dead_bush')
        elif k < 0.45: fill(x, y, z, x, y + rnd.randint(1, 3), z, 'cut_red_sandstone'); sb(x, y + 4, z, 'red_sandstone_slab')
        elif k < 0.6: sb(x, y, z, 'decorated_pot')
        else: sb(x, y, z, 'cut_red_sandstone')
    elif kind == 'bones':
        k = rnd.random()
        if k < 0.3: sb(x, y, z, 'bone_block[axis=x]' if rnd.random() < 0.5 else 'bone_block[axis=z]')
        elif k < 0.5: sb(x, y, z, 'skeleton_skull[rotation=%d]' % rnd.randint(0, 15))
        elif k < 0.75: sb(x, y - 1, z, 'coarse_dirt'); sb(x, y, z, 'dead_bush')
        else: sb(x, y, z, 'coarse_dirt')
    elif kind == 'trial':
        k = rnd.random()
        if k < 0.3: sb(x, y, z, 'waxed_copper_grate')
        elif k < 0.45: sb(x, y, z, 'decorated_pot')
        elif k < 0.6: fill(x, y, z, x, y + 2, z, 'waxed_oxidized_cut_copper'); sb(x, y + 3, z, 'waxed_lightning_rod')
        else: sb(x, y, z, 'chiseled_tuff')
    elif kind == 'float':
        k = rnd.random()
        if k < 0.5: sb(x, y, z, 'tuff')
        else: sb(x, y, z, 'waxed_copper_grate')
    elif kind in ('court', 'archer'):
        k = rnd.random()
        if k < 0.3: sb(x, y, z, 'gold_block')
        elif k < 0.5: sb(x, y, z, 'polished_blackstone_brick_wall'); sb(x, y + 1, z, 'lantern')
        else: sb(x, y, z, 'red_carpet')

def prop14(kind, x, y, z, rnd):
    """1F~4F 的小摆件，占一格。"""
    k = rnd.random()
    if kind == 'grave':
        if k < 0.35: sb(x, y - 1, z, 'coarse_dirt'); sb(x, y, z, 'dead_bush')
        elif k < 0.6: sb(x, y, z, 'cobblestone_wall'); sb(x, y + 1, z, 'lantern')
        elif k < 0.8: sb(x, y, z, 'mossy_cobblestone_slab')
        else: sb(x, y, z, 'zombie_head[rotation=%d]' % rnd.randint(0, 15))
    elif kind == 'cave':
        if k < 0.45: sb(x, y, z, 'cobweb')
        elif k < 0.75: fill(x, y, z, x, y + rnd.randint(1, 3), z, 'andesite_wall')
        else: sb(x, y, z, 'mossy_cobblestone')
    elif kind == 'ossuary':
        if k < 0.35: sb(x, y, z, 'skeleton_skull[rotation=%d]' % rnd.randint(0, 15))
        elif k < 0.6: fill(x, y, z, x, y + 1, z, 'bone_block'); sb(x, y + 2, z, 'skeleton_skull[rotation=%d]' % rnd.randint(0, 15))
        elif k < 0.8: sb(x, y, z, 'diorite_wall'); sb(x, y + 1, z, 'soul_lantern')
        else: sb(x, y, z, 'bone_block[axis=%s]' % rnd.choice('xz'))
    elif kind == 'powder':
        if k < 0.5: fill(x, y, z, x, y + rnd.randint(0, 1), z, 'barrel[facing=up]')
        elif k < 0.7: sb(x, y, z, 'spruce_fence'); sb(x, y + 1, z, 'lantern')
        elif k < 0.85: sb(x, y, z, 'creeper_head[rotation=%d]' % rnd.randint(0, 15))
        else: sb(x, y, z, 'coal_block')
    elif kind == 'tomb':
        if k < 0.35: sb(x, y, z, 'decorated_pot')
        elif k < 0.6: fill(x, y, z, x, y + rnd.randint(1, 3), z, 'cut_sandstone')
        elif k < 0.8: sb(x, y - 1, z, 'terracotta'); sb(x, y, z, 'dead_bush')
        else: sb(x, y, z, 'sandstone_slab')
    elif kind == 'nest':
        if k < 0.5: sb(x, y, z, 'cobweb')
        elif k < 0.75: sb(x, y, z, 'white_wool'); sb(x, y + 1, z, 'cobweb')
        else: sb(x, y - 1, z, 'moss_block'); sb(x, y, z, 'azalea')
    elif kind == 'ice':
        if k < 0.5: h = rnd.randint(2, 5); fill(x, y, z, x, y + h - 1, z, 'packed_ice'); sb(x, y + h, z, 'blue_ice')
        elif k < 0.8: sb(x, y, z, 'snow[layers=%d]' % rnd.randint(2, 5))
        else: sb(x, y, z, 'cobweb')
    elif kind == 'forge':
        if k < 0.4: h = rnd.randint(1, 4); fill(x, y, z, x, y + h, z, 'basalt[axis=y]')
        elif k < 0.65: sb(x, y, z, 'nether_brick_fence'); sb(x, y + 1, z, 'lantern')
        elif k < 0.85: sb(x, y, z, 'magma_block')
        else: sb(x, y, z, 'chiseled_nether_bricks')
    elif kind == 'camp':
        if k < 0.3: sb(x, y, z, 'hay_block')
        elif k < 0.55: sb(x, y, z, 'barrel[facing=up]')
        elif k < 0.75: sb(x, y, z, 'dark_oak_fence'); sb(x, y + 1, z, 'lantern')
        elif k < 0.9: sb(x, y, z, 'dark_oak_fence'); sb(x, y + 1, z, 'target')
        else: sb(x, y, z, 'cartography_table')
    elif kind == 'golem':
        if k < 0.2: sb(x, y - 1, z, 'moss_block'); sb(x, y, z, 'poppy')
        elif k < 0.35: sb(x, y, z, 'heavy_core')
        elif k < 0.5: sb(x, y, z, 'cauldron')
        elif k < 0.7: sb(x, y, z, 'iron_bars'); sb(x, y + 1, z, 'lantern')
        elif k < 0.85: sb(x, y, z, 'barrel[facing=up]')
        else: sb(x, y, z, 'raw_iron_block')

KIND14 = ('grave', 'cave', 'ossuary', 'powder', 'tomb', 'nest', 'ice', 'forge', 'camp', 'golem')

def feature14(n, r, kind, cx, cz, y, strips, rnd):
    """1F~4F 每间房两三个大件，放在离中心 9 格以外的角落和墙边，不挡门。"""
    def ok(x1, z1, x2, z2):
        return not any(in_strips(x, z, strips, 1) for x in range(x1, x2 + 1) for z in range(z1, z2 + 1))
    def base(x1, z1, x2, z2, b):  # 大件脚下铲平
        fill(x1, y, z1, x2, y + 8, z2, 'air'); fill(x1, y - 1, z1, x2, y - 1, z2, b)
    corners = [(-9, -9), (9, -9), (-9, 9), (9, 9)]
    corners = [(cx + a, cz + b) for a, b in corners if ok(cx + a - 1, cz + b - 1, cx + a + 1, cz + b + 1)]
    if kind == 'grave':
        # 墓碑排 + 两棵枯树
        for (x, z) in corners[:2]:
            base(x - 1, z - 1, x + 1, z + 1, 'podzol')
            fill(x, y, z, x, y + 5, z, 'stripped_dark_oak_log')
            for (dx, dz, dy, ax) in [(1, 0, 3, 'x'), (2, 0, 4, 'x'), (-1, 0, 4, 'x'), (0, 1, 5, 'z'), (0, -1, 4, 'z')]:
                if abs(x + dx - cx) <= 12 and abs(z + dz - cz) <= 12: sb(x + dx, y + dy, z + dz, f'stripped_dark_oak_wood[axis={ax}]')
        for d in (-7, -4, 4, 7):
            for s in (-1, 1):
                x, z = (cx + d, cz + 10 * s) if r in 'WE' else (cx + 10 * s, cz + d)
                a = (0, 1) if r in 'NS' else (1, 0)
                if not ok(x - 1, z - 1, x + 1, z + 1): continue
                fill(x, y, z, x + a[1], y + 3, z + a[0], 'air')
                sb(x, y - 1, z, 'stone_bricks'); sb(x, y, z, 'chiseled_stone_bricks'); sb(x, y + 1, z, 'stone_brick_slab')
    elif kind in ('cave', 'nest'):
        # 天花板四角大蛛网 + 蛛卵堆
        for (sx, sz) in [(-1, -1), (1, -1), (-1, 1), (1, 1)]:
            for i in range(5):
                for j in range(5 - i):
                    sb(cx + sx * (12 - i), y + 9 - min(i, j), cz + sz * (12 - j), 'cobweb') if (i, j) != (1, 1) else None
        for (x, z) in corners[:3]:
            base(x - 1, z - 1, x + 1, z + 1, 'mossy_cobblestone')
            egg = 'white_wool' if kind == 'nest' else 'cobblestone'
            fill(x - 1, y, z, x + 1, y + 1, z, egg); fill(x, y, z - 1, x, y + 1, z + 1, egg); sb(x, y + 2, z, egg)
            sb(x - 1, y, z - 1, 'cobweb'); sb(x + 1, y, z + 1, 'cobweb')
            if kind == 'nest': sb(x, y + 1, z, 'verdant_froglight')
    elif kind == 'ossuary':
        # 巨兽肋骨拱 + 骨塔
        for d in (-6, 0, 6):
            for s in (-1, 1):
                x, z = (cx + d, cz + 11 * s) if r in 'WE' else (cx + 11 * s, cz + d)
                if not ok(x - 1, z - 1, x + 1, z + 1): continue
                fill(x, y, z, x, y + 5, z, 'bone_block')
                ix, iz = (0, -s) if r in 'WE' else (-s, 0)
                ax = 'z' if r in 'WE' else 'x'
                fill(*sorted((x + ix, x + 3 * ix))[:1], y + 6, sorted((z + iz, z + 3 * iz))[0], sorted((x + ix, x + 3 * ix))[1], y + 6, sorted((z + iz, z + 3 * iz))[1], f'bone_block[axis={ax}]')
                sb(x, y + 6, z, 'bone_block')
        for (x, z) in corners[:2]:
            base(x - 1, z - 1, x + 1, z + 1, 'tuff_bricks')
            fill(x - 1, y, z - 1, x + 1, y + 2, z + 1, 'bone_block'); sb(x, y + 3, z, 'skeleton_skull')
    elif kind == 'powder':
        # 木桶垛 + 矿道支架 + 铁轨
        for (x, z) in corners[:3]:
            base(x - 1, z - 1, x + 1, z + 1, 'spruce_planks')
            fill(x - 1, y, z - 1, x + 1, y + 1, z + 1, 'barrel[facing=up]'); fill(x - 1, y + 2, z, x + 1, y + 2, z, 'barrel[facing=up]')
            sb(x, y + 3, z, 'creeper_head')
        for d in (-6, 6):
            fill(cx - 12, y + 9, cz + d, cx + 12, y + 9, cz + d, 'stripped_spruce_log[axis=x]')
            for s in (-1, 1): sb(cx + 6 * s, y + 8, cz + d, 'lantern[hanging=true]')
    elif kind == 'tomb':
        # 石棺 + 方尖碑
        for i, (x, z) in enumerate(corners):
            base(x - 1, z - 1, x + 1, z + 1, 'chiseled_sandstone')
            if i % 2 == 0:
                fill(x - 1, y, z, x + 1, y, z, 'gold_block'); fill(x - 1, y + 1, z, x + 1, y + 1, z, 'smooth_sandstone_slab'); sb(x - 1, y, z, 'lapis_block')
            else:
                fill(x, y, z, x, y + 5, z, 'cut_sandstone'); sb(x, y + 6, z, 'gold_block')
                for (a, b) in [(1, 0), (-1, 0), (0, 1), (0, -1)]: sb(x + a, y, z + b, 'sandstone_wall')
    elif kind == 'ice':
        # 大冰锥 + 倒挂冰棱
        for (x, z) in corners[:3]:
            base(x - 1, z - 1, x + 1, z + 1, 'packed_ice')
            fill(x - 1, y, z, x + 1, y + 1, z, 'packed_ice'); fill(x, y, z - 1, x, y + 1, z + 1, 'packed_ice'); fill(x, y + 2, z, x, y + 5, z, 'blue_ice')
        for _ in range(16):
            x, z = cx + rnd.randint(-11, 11), cz + rnd.randint(-11, 11); h = rnd.randint(1, 2)
            fill(x, y + 10 - h, z, x, y + 9, z, 'packed_ice')
    elif kind == 'forge':
        # 熔炉：岩浆块炉心 + 橙玻璃，不放真岩浆
        for (x, z) in corners[:3]:
            base(x - 1, z - 1, x + 1, z + 1, 'nether_bricks')
            fill(x - 1, y, z - 1, x + 1, y + 3, z + 1, 'polished_blackstone_bricks'); fill(x, y + 1, z, x, y + 3, z, 'shroomlight')
            for (a, b) in [(1, 0), (-1, 0), (0, 1), (0, -1)]: fill(x + a, y + 1, z + b, x + a, y + 2, z + b, 'orange_stained_glass')
            fill(x, y + 4, z, x, y + 9, z, 'polished_basalt[axis=y]')
        for d in (-6, 6):
            for s in (-1, 1): fill(cx + d, y + 7, cz + 6 * s, cx + d, y + 9, cz + 6 * s, 'iron_chain'); sb(cx + d, y + 6, cz + 6 * s, 'lantern[hanging=true]')
    elif kind == 'camp':
        # 帐篷 + 熄灭的营火 + 旗杆
        for i, (x, z) in enumerate(corners):
            base(x - 1, z - 1, x + 1, z + 1, 'coarse_dirt')
            if i < 2:
                for (a, h) in [(-2, 0), (-1, 1), (0, 2), (1, 1), (2, 0)]:
                    fill(x + a, y, z - 1, x + a, y + h, z + 1, 'air'); fill(x + a, y + h, z - 1, x + a, y + h, z + 1, 'gray_wool' if a else 'red_wool')
                sb(x, y, z, 'red_bed[part=foot,facing=north]'); sb(x, y, z - 1, 'red_bed[part=head,facing=north]')
            elif i == 2:
                fill(x, y, z, x, y + 5, z, 'dark_oak_fence'); sb(x, y + 6, z, 'black_banner')
            else:
                sb(x, y, z, 'campfire[lit=false]')
                for (a, b) in [(1, 0), (-1, 0)]: sb(x + a, y, z + b, 'dark_oak_stairs[facing=%s]' % ('east' if a > 0 else 'west'))
    elif kind == 'golem':
        # 没造完的铁傀儡 ×2（头用侦测器，不用雕刻南瓜，免得真的召出傀儡）+ 熔铁炉 ×2 + 工作台 + 吊链
        for i, (x, z) in enumerate(corners):
            sx, sz = (1 if x > cx else -1), (1 if z > cz else -1)
            base(x - 1, z - 1, x + 1, z + 1, 'polished_deepslate')
            if i in (0, 3):
                fill(x - 2, y, z, x + 2, y + 6, z, 'air')
                for a in (-1, 1): fill(x + a, y, z, x + a, y + 1, z, 'iron_block')
                fill(x - 1, y + 2, z, x + 1, y + 3, z, 'iron_block')
                fill(x - 2, y + 1, z, x - 2, y + 3, z, 'iron_block')
                if i == 0: fill(x + 2, y + 1, z, x + 2, y + 3, z, 'iron_block')  # 另一只还缺一条胳膊
                sb(x, y + 4, z, 'observer[facing=%s]' % ('north' if sz > 0 else 'south'))
                fill(x, y + 5, z, x, y + 9, z, 'iron_chain')
            else:
                fill(x - 1, y, z - 1, x + 1, y + 3, z + 1, 'deepslate_bricks'); fill(x, y + 1, z, x, y + 3, z, 'shroomlight')
                for (a, b) in [(1, 0), (-1, 0), (0, 1), (0, -1)]: fill(x + a, y + 1, z + b, x + a, y + 2, z + b, 'orange_stained_glass')
                fill(x, y + 4, z, x, y + 9, z, 'deepslate_brick_wall')
        back = -1 if r in 'NW' else 1  # 门对面那面墙
        for d, b in [(-5, 'anvil'), (-4, 'smithing_table'), (-2, 'blast_furnace[facing=%s,lit=true]'), (-1, 'blast_furnace[facing=%s,lit=true]'),
                     (1, 'grindstone[face=floor]'), (3, 'crafting_table'), (4, 'anvil')]:
            x, z = cx + d, cz + 11 * back
            fill(x, y, z, x, y + 3, z, 'air'); sb(x, y - 1, z, 'polished_deepslate')
            sb(x, y, z, b % ('south' if back < 0 else 'north') if '%s' in b else b)
        for d in (-6, 6):
            for s in (-1, 1):
                fill(cx + d, y + 7, cz + 6 * s, cx + d, y + 9, cz + 6 * s, 'iron_chain')
                sb(cx + d, y + 6, cz + 6 * s, 'lantern[hanging=true]' if d * s > 0 else 'iron_block')
        for a in range(0, 360, 15):  # 地上一圈铜环 + 十字传送带
            sb(cx + round(6 * math.cos(math.radians(a))), y - 1, cz + round(6 * math.sin(math.radians(a))), 'waxed_copper_block')
        for d in range(-3, 4):
            sb(cx + d, y - 1, cz, 'iron_block' if abs(d) < 2 else 'polished_deepslate'); sb(cx, y - 1, cz + d, 'iron_block' if abs(d) < 2 else 'polished_deepslate')

# ---------- 房间 ----------
def decorate_room(n, r, th, rnd, old=()):
    y = FY(n); cx, cz = ROOM_C[r]; x1, z1, x2, z2 = ROOM_BOX[r]; half = 12
    old_wall, old_floor, old_light = OLD_THEME[n]
    strips = door_strips(n, r)
    nz = noise2(n * 100 + ord(r))
    nf = noise2(n * 1000 + ord(r) * 7)
    # 1) 清空墙里面（y..y+9），旧装饰一起清掉
    fill(x1 + 1, y, z1 + 1, x2 - 1, y + 9, z2 - 1, 'air')
    # 2) 墙换材质（只换旧墙方块和旧装饰嵌灯，门洞是空气不受影响）
    for b in (old_wall, 'deepslate_bricks') + tuple(old):
        fill(x1, y - 1, z1, x2, y + 10, z2, th['wall'], f'replace minecraft:{b}')
    fill(x1, y + 10, z1, x2, y + 10, z2, th['wall'], 'replace minecraft:' + old_light)
    # 旧版装饰嵌在墙上的灯也换掉
    for b in ('verdant_froglight', 'pearlescent_froglight', 'sea_lantern', 'glowstone', 'shroomlight', 'ochre_froglight', 'soul_lantern', 'lantern'):
        fill(x1, y - 1, z1, x2, y + 10, z2, th['wall'], f'replace minecraft:{b}')
    # 3) 地面
    for x in range(x1 + 1, x2):
        for z in range(z1 + 1, z2):
            if th.get('checker') and (max(abs(x - cx), abs(z - cz)) <= 8):
                b = th['checker'][(x + z) % 2]
            else:
                b = patch(th['floor'], nf(x, z, 3.2) + (rnd.random() - 0.5) * 0.12)
            sb(x, y - 1, z, b)
    # 4) 地形起伏：外圈（离中心 9 格以上、不在通道上）按噪声堆 0~3 格
    for x in range(x1 + 1, x2):
        for z in range(z1 + 1, z2):
            d = max(abs(x - cx), abs(z - cz))
            if d < 9 or in_strips(x, z, strips, 1): continue
            h = int(nz(x, z) * 4.2 - 0.6 + (d - 9) * 0.35)
            h = max(0, min(3, h))
            if th['props'] == 'float': h = min(h, 1)
            if h > 0: fill(x, y, z, x, y + h - 1, z, th['relief'])
            if th['carpet'] and h > 0 and rnd.random() < 0.25 and th['props'] in ('pale', 'swamp'):
                sb(x, y + h, z, th['carpet'])
    # 5) 四角主题柱（高到天花板）+ 柱顶灯
    for sx in (-1, 1):
        for sz in (-1, 1):
            px, pz = cx + sx * 11, cz + sz * 11
            fill(px, y, pz, px, y + 9, pz, th['trim'])
            sb(px, y + 9, pz, th['light'])
    # 6) 摆件：外圈随机，中心 4 格到 8 格之间少量地毯/花
    band = [(x, z) for x in range(x1 + 2, x2 - 1) for z in range(z1 + 2, z2 - 1)
            if max(abs(x - cx), abs(z - cz)) >= 9 and not in_strips(x, z, strips, 1)]
    for (x, z) in rnd.sample(band, min(len(band), 22)):
        # 落在地形顶上
        top = y
        h = int(nz(x, z) * 4.2 - 0.6 + (max(abs(x - cx), abs(z - cz)) - 9) * 0.35)
        top = y + max(0, min(3, h)) if th['props'] != 'float' else y + max(0, min(1, h))
        if th['props'] in KIND14: prop14(th['props'], x, top, z, rnd)
        else: prop(th['props'], x, top, z, rnd, y + 9 - top)
    inner = [(x, z) for x in range(cx - 8, cx + 9) for z in range(cz - 8, cz + 9) if max(abs(x - cx), abs(z - cz)) >= 4]
    if th['carpet']:
        for (x, z) in rnd.sample(inner, 14):
            sb(x, y, z, th['carpet'])
    # 7) 特色
    if th['props'] in KIND14: feature14(n, r, th['props'], cx, cz, y, strips, rnd)
    if th['props'] == 'float':
        # 风暴浮岛：半空 3 块小浮岛（旋风人爱在上面跳），离地 4~6 格
        for (dx, dz) in [(-9, -9), (9, 9), (-9, 9)]:
            fx, fz, fy = cx + dx, cz + dz, y + rnd.randint(4, 5)
            fill(fx - 1, fy, fz - 1, fx + 1, fy, fz + 1, 'end_stone')
            sb(fx, fy - 1, fz, 'end_stone'); sb(fx, fy + 1, fz, 'waxed_copper_bulb[lit=true]')
    if th['props'] == 'trial':
        # 裂隙试炼厅：中心一圈铜格栅地面
        for a in range(0, 360, 15):
            x = cx + round(6 * math.cos(math.radians(a))); z = cz + round(6 * math.sin(math.radians(a)))
            sb(x, y - 1, z, 'waxed_oxidized_copper')
    if th['props'] in ('court', 'archer'):
        # 王庭：门口到中心铺红毯，两边金柱
        for (sx1, sz1, sx2, sz2) in strips:
            if sx2 - sx1 >= sz2 - sz1: fill(sx1, y, (sz1 + sz2) // 2 - 1, sx2, y, (sz1 + sz2) // 2 + 1, 'red_carpet')
            else: fill((sx1 + sx2) // 2 - 1, y, sz1, (sx1 + sx2) // 2 + 1, y, sz2, 'red_carpet')
    if th['props'] == 'archer':
        # 箭塔：两座 3x3 高台（高 3），弩手爱站上面
        for (dx, dz) in [(-9, -9), (9, 9)]:
            tx, tz = cx + dx, cz + dz
            fill(tx - 1, y, tz - 1, tx + 1, y + 2, tz + 1, 'polished_blackstone_bricks')
            fill(tx - 1, y + 3, tz - 1, tx + 1, y + 3, tz + 1, 'polished_blackstone_brick_wall')
            sb(tx, y + 3, tz, 'air'); sb(tx, y + 4, tz, 'lantern')
    # 8) 天花板灯（每 4 格）
    for dx in range(-12, 13, 4):
        for dz in range(-12, 13, 4):
            sb(cx + dx, y + 10, cz + dz, th['light'] if 'bulb' not in th['light'] else 'waxed_copper_bulb[lit=true]')

def decorate_hall(n, rnd):
    y = FY(n); x1, z1, x2, z2 = HALL_BOX
    wall, floors, light = HALL[n]
    old_wall, old_floor, old_light = OLD_THEME[n]
    for b in (old_wall,):
        fill(x1, y - 1, z1, x2, y + 10, z2, wall, f'replace minecraft:{b}')
    for x in range(x1 + 1, x2):
        for z in range(z1 + 1, z2):
            if (x, z) == (0, 300): continue  # 电梯落点标记
            d = max(abs(x), abs(z - 300))
            sb(x, y - 1, z, floors[(d // 2) % 2])
    sb(0, y - 1, 300, light if 'bulb' not in light else 'waxed_copper_bulb[lit=true]')
    # 大厅四角灯柱（原位，换材质）
    for b in ('verdant_froglight', 'pearlescent_froglight', 'sea_lantern', 'glowstone', 'shroomlight'):
        fill(x1, y - 1, z1, x2, y + 10, z2, wall, f'replace minecraft:{b}')
    # 走廊：墙换材质、地面换大厅材质
    cors = [((-3, 287, 3, 291), (-2, 287, 2, 291)), ((-3, 309, 3, 313), (-2, 309, 2, 313)),
            ((-13, 297, -9, 303), (-13, 298, -9, 302)), ((9, 297, 13, 303), (9, 298, 13, 302))]
    if n in (2, 4, 6, 8): cors.append(((13, 267, 19, 273), (13, 268, 19, 272)))
    for (a1, b1) in cors:
        fill(a1[0], y - 1, a1[1], a1[2], y + 5, a1[3], wall, f'replace minecraft:{old_wall}')
        fill(b1[0], y - 1, b1[1], b1[2], y - 1, b1[3], floors[0])
    for (x, z) in [(-7, 292), (7, 292), (-7, 308), (7, 308)]:
        fill(x, y, z, x, y + 8, z, TH[(n, 'A')]['trim']); sb(x, y + 9, z, light)
    for dx in (-4, 4):
        for dz in (-4, 4):
            sb(dx, y + 10, 300 + dz, light)

# ---------- 首领房 ----------
def boss_room(n, rnd):
    y = FY(n); cx, cz = BOSS_C; x1, z1, x2, z2 = BOSS_BOX
    old_wall = OLD_THEME[n][0] if n in OLD_THEME else None
    fill(x1 + 1, y, z1 + 1, x2 - 1, y + 9, z2 - 1, 'air')
    if n == 2:
        # 尸骨祭坛：三位首领轮换（尸王/骸骨君主/剧毒母巢），中间留空，四角骨柱，墙边一圈起伏
        for x in range(x1 + 1, x2):
            for z in range(z1 + 1, z2):
                d = math.hypot(x - cx, z - cz)
                if d < 2.5: b = 'chiseled_tuff_bricks'
                elif 6.5 <= d <= 7.5: b = 'bone_block'
                elif d < 6.5: b = 'tuff_bricks' if rnd.random() < 0.7 else 'polished_tuff'
                else: b = rnd.choice(['packed_mud', 'coarse_dirt', 'tuff', 'moss_block'])
                sb(x, y - 1, z, b)
        for (dx, dz) in [(-10, -10), (10, -10), (-10, 10), (10, 10)]:
            fill(cx + dx, y, cz + dz, cx + dx, y + 8, cz + dz, 'bone_block'); sb(cx + dx, y + 9, cz + dz, 'glowstone')
            for (a, b) in [(1, 0), (-1, 0), (0, 1), (0, -1)]: sb(cx + dx + a, y, cz + dz + b, 'skeleton_skull')
        for d in (-6, 0, 6):  # 东墙前三口石棺，对应三位首领
            fill(46, y, cz + d - 1, 47, y, cz + d + 1, 'chiseled_stone_bricks'); fill(46, y + 1, cz + d - 1, 47, y + 1, cz + d + 1, 'stone_brick_slab')
        light = 'glowstone'
    elif n == 4:
        # 熔狱：中间一圈岩浆槽（盖玻璃）、四角高台给火灵
        for x in range(x1 + 1, x2):
            for z in range(z1 + 1, z2):
                d = math.hypot(x - cx, z - cz)
                b = 'blackstone' if rnd.random() < 0.6 else 'nether_bricks'  # 地面不用岩浆块，踩上去一直掉血
                if 10.5 <= d <= 11.5: b = 'orange_stained_glass'
                sb(x, y - 1, z, b)
        for x in range(x1 + 1, x2):
            for z in range(z1 + 1, z2):
                if 10.5 <= math.hypot(x - cx, z - cz) <= 11.5: sb(x, y - 2, z, 'magma_block')
        for (dx, dz) in [(-8, -8), (8, -8), (-8, 8), (8, 8)]:
            fill(cx + dx - 1, y, cz + dz - 1, cx + dx + 1, y, cz + dz + 1, 'polished_blackstone_bricks')
            sb(cx + dx, y, cz + dz, 'magma_block')
            fill(cx + dx, y + 1, cz + dz, cx + dx, y + 1, cz + dz, 'iron_bars')
        light = 'shroomlight'
    elif n == 6:
        # 深渊之底：4 根挡视线的深板岩柱（2x2，顶到天花板）+ 4 块回响灯（3x3 珠光蛙明灯，黑暗潮汐时站上去）
        fill(x1, y - 1, z1, x2, y + 10, z2, 'deepslate_tiles', f'replace minecraft:{old_wall}')
        for x in range(x1 + 1, x2):
            for z in range(z1 + 1, z2):
                k = rnd.random()
                sb(x, y - 1, z, 'sculk' if k < 0.45 else 'deepslate_bricks' if k < 0.8 else 'cracked_deepslate_tiles' if k < 0.92 else 'cracked_deepslate_bricks')
        for (dx, dz) in [(-6, -6), (6, -6), (-6, 6), (6, 6)]:
            px, pz = cx + dx, cz + dz
            fill(px, y, pz, px + 1, y + 9, pz + 1, 'deepslate_tiles')
            fill(px, y + 3, pz, px + 1, y + 3, pz + 1, 'chiseled_deepslate')
            fill(px, y + 7, pz, px + 1, y + 7, pz + 1, 'chiseled_deepslate')
        for (dx, dz) in [(-9, -9), (9, -9), (-9, 9), (9, 9)]:
            fill(cx + dx - 1, y - 1, cz + dz - 1, cx + dx + 1, y - 1, cz + dz + 1, 'pearlescent_froglight')
            for (ox, oz) in [(-2, -2), (2, -2), (-2, 2), (2, 2)]:
                sb(cx + dx + ox, y, cz + dz + oz, 'sculk_sensor') if rnd.random() < 0.3 else None
        # 回响之种的位置标一下（发光的幽匿感测体底座）
        for (dx, dz) in [(-11, -11), (11, -11), (0, 12)]:
            sb(cx + dx, y - 1, cz + dz, 'reinforced_deepslate')
        light = 'pearlescent_froglight'
    elif n == 8:
        # 王座殿堂：中间棋盘地面，外圈裂开的黑石（王座崩塌时那一圈要塌），东墙前金台阶王座
        fill(x1, y - 1, z1, x2, y + 10, z2, 'polished_blackstone_bricks', f'replace minecraft:{old_wall}')
        for x in range(x1 + 1, x2):
            for z in range(z1 + 1, z2):
                d = math.hypot(x - cx, z - cz)
                if d > 7.5: b = 'cracked_polished_blackstone_bricks' if rnd.random() < 0.55 else 'polished_blackstone_bricks'
                elif d > 6.5: b = 'gold_block'
                else: b = ('polished_blackstone', 'quartz_bricks')[(x + z) % 2]
                sb(x, y - 1, z, b)
        fill(45, y, 266, 48, y, 274, 'gold_block'); fill(46, y + 1, 267, 48, y + 1, 273, 'gold_block')
        fill(47, y + 2, 268, 48, y + 2, 272, 'gold_block'); sb(48, y + 3, 270, 'quartz_stairs[facing=east]')
        sb(48, y + 3, 268, 'gold_block'); sb(48, y + 3, 272, 'gold_block')
        for (dx, dz) in [(-9, -9), (9, -9), (-9, 9), (9, 9)]:
            fill(cx + dx, y, cz + dz, cx + dx, y + 7, cz + dz, 'gilded_blackstone')
            sb(cx + dx, y + 8, cz + dz, 'gold_block'); sb(cx + dx, y + 9, cz + dz, 'glowstone')
        # 门口到中心红毯
        fill(20, y, 269, 33, y, 271, 'red_carpet')
        light = 'glowstone'
    else:
        return
    for dx in range(-12, 13, 4):
        for dz in range(-12, 13, 4):
            sb(cx + dx, y + 10, cz + dz, light)

# ---------- 9F 圣光审判庭 ----------
def arena9():
    c = []
    global cmd
    keep = cmd; cmd = []
    Y = 256; CX, CZ = 0, 300; R = 40
    ex('forceload add -48 252 48 348')
    # 拆旧盒子（含 41x41 方盒子），清出整块空间
    for yy in range(Y - 1, Y + 50, 10):
        for xx in range(-46, 47, 31):
            fill(xx, yy, 254, min(xx + 30, 46), min(yy + 9, Y + 49), 346, 'air')
    # 地基
    fill(-46, Y - 2, 254, 46, Y - 2, 346, 'polished_deepslate')
    for x in range(-46, 47):
        zs = []
        for z in range(254, 347):
            d = math.hypot(x + 0.5 - (CX + 0.5), z + 0.5 - (CZ + 0.5))
            if d <= R:
                ang = (math.degrees(math.atan2(z - CZ, x - CX)) + 360) % 360
                if d < 3.5: b = 'gold_block' if d < 1.5 else 'chiseled_quartz_block'
                elif any(abs(((ang - a + 180) % 360) - 180) < 2.2 for a in range(0, 360, 45)) and d < R - 2: b = 'gold_block'
                elif int(d) % 8 == 0: b = 'chiseled_quartz_block'
                elif int(d) % 8 in (1, 7): b = 'quartz_bricks'
                else: b = 'smooth_quartz'
            elif d <= R + 3: b = 'orange_stained_glass'
            elif d <= R + 5: b = 'quartz_bricks'
            else: continue
            zs.append((z, b))
        # 合并同一行连续相同方块
        i = 0
        while i < len(zs):
            j = i
            while j + 1 < len(zs) and zs[j + 1][1] == zs[i][1] and zs[j + 1][0] == zs[j][0] + 1: j += 1
            fill(x, Y - 1, zs[i][0], x, Y - 1, zs[j][0], zs[i][1])
            i = j + 1
    # 「岩浆槽」：橙色玻璃下面垫岩浆块，只发光不伤人（地板下面是空的，放真岩浆会流下去）
    for x in range(-46, 47):
        for z in range(254, 347):
            d = math.hypot(x - CX, z - CZ)
            if R < d <= R + 3: sb(x, Y - 2, z, 'magma_block')
    # 外墙：圆环 r 44~45，高到 Y+44，每隔 22.5° 一扇彩窗
    for x in range(-46, 47):
        for z in range(254, 347):
            d = math.hypot(x - CX, z - CZ)
            if R + 4 <= d <= R + 5.6:
                ang = (math.degrees(math.atan2(z - CZ, x - CX)) + 360) % 360
                win = abs(((ang % 22.5) - 11.25)) < 3.2
                fill(x, Y, z, x, Y + 44, z, 'quartz_bricks')
                if win:
                    fill(x, Y + 6, z, x, Y + 30, z, 'yellow_stained_glass' if int(ang // 22.5) % 2 else 'white_stained_glass')
                sb(x, Y + 5, z, 'gold_block'); sb(x, Y + 31, z, 'gold_block')
    # 天花板 + 发光图案
    for x in range(-46, 47):
        zs = [z for z in range(254, 347) if math.hypot(x - CX, z - CZ) <= R + 5.6]
        if zs: fill(x, Y + 45, zs[0], x, Y + 45, zs[-1], 'smooth_quartz')
    for a in range(0, 360, 15):
        for rr in (10, 20, 30, 38):
            x = round(CX + rr * math.cos(math.radians(a))); z = round(CZ + rr * math.sin(math.radians(a)))
            sb(x, Y + 45, z, 'glowstone')
    # 吊灯：链子 + 灯笼
    for a in range(0, 360, 30):
        for rr in (14, 28):
            x = round(CX + rr * math.cos(math.radians(a + 15))); z = round(CZ + rr * math.sin(math.radians(a + 15)))
            fill(x, Y + 34, z, x, Y + 44, z, 'iron_chain'); sb(x, Y + 33, z, 'lantern[hanging=true]')
    # 8 根大柱（3x3 石英柱，r=30，22.5°+45°k，挡冲锋和视线）
    for k in range(8):
        a = math.radians(22.5 + 45 * k)
        px, pz = round(CX + 30 * math.cos(a)), round(CZ + 30 * math.sin(a))
        fill(px - 1, Y, pz - 1, px + 1, Y + 44, pz + 1, 'quartz_pillar')
        for yy in (Y, Y + 12, Y + 24, Y + 36):
            fill(px - 1, yy, pz - 1, px + 1, yy, pz + 1, 'chiseled_quartz_block')
        fill(px - 2, Y, pz - 2, px + 2, Y, pz + 2, 'quartz_bricks', 'replace minecraft:air')
        sb(px, Y + 13, pz - 2, 'glowstone'); sb(px, Y + 13, pz + 2, 'glowstone')
        sb(px - 2, Y + 13, pz, 'glowstone'); sb(px + 2, Y + 13, pz, 'glowstone')
    # 4 个高台（正东/西/北，南边是入口落点不放），5x5 高 2，四面台阶
    for (dx, dz) in [(24, 0), (-24, 0), (0, -24)]:
        tx, tz = CX + dx, CZ + dz
        fill(tx - 2, Y, tz - 2, tx + 2, Y + 1, tz + 2, 'quartz_bricks')
        fill(tx - 2, Y + 1, tz - 2, tx + 2, Y + 1, tz + 2, 'smooth_quartz')
        fill(tx - 1, Y + 2, tz - 1, tx + 1, Y + 2, tz + 1, 'white_carpet')
        fill(tx - 3, Y, tz - 1, tx - 3, Y, tz + 1, 'quartz_stairs[facing=east]'); fill(tx + 3, Y, tz - 1, tx + 3, Y, tz + 1, 'quartz_stairs[facing=west]')
        fill(tx - 1, Y, tz - 3, tx + 1, Y, tz - 3, 'quartz_stairs[facing=south]'); fill(tx - 1, Y, tz + 3, tx + 1, Y, tz + 3, 'quartz_stairs[facing=north]')
    # 4 个圣盾光圈（堕落新星时躲进去，SG-PvE safe points (±16, ±16) 半径 3.5）
    for (dx, dz) in [(-16, -16), (16, -16), (-16, 16), (16, 16)]:
        for a in range(0, 360, 12):
            x = round(CX + dx + 3.5 * math.cos(math.radians(a))); z = round(CZ + dz + 3.5 * math.sin(math.radians(a)))
            sb(x, Y - 1, z, 'gold_block')
        sb(CX + dx, Y - 1, CZ + dz, 'sea_lantern')
    # 4 根圣光柱底座（SG-PvE 护盾在 (±22, ±22) 召唤）
    for (dx, dz) in [(-22, -22), (22, -22), (-22, 22), (22, 22)]:
        fill(CX + dx - 1, Y - 1, CZ + dz - 1, CX + dx + 1, Y - 1, CZ + dz + 1, 'chiseled_quartz_block')
        sb(CX + dx, Y - 1, CZ + dz, 'glowstone')
    # 南门：入口拱门 + 落点平台（落点 0.5 256 335.5，朝北）
    fill(-3, Y, 340, 3, Y + 7, 346, 'quartz_bricks'); fill(-2, Y, 340, 2, Y + 6, 345, 'air')
    fill(-2, Y - 1, 336, 2, Y - 1, 345, 'gold_block')
    sb(-3, Y + 8, 343, 'gold_block'); sb(3, Y + 8, 343, 'gold_block')
    # 中心圣坛：一圈矮台阶（首领刷在 0.5 257 300.5）
    for a in range(0, 360, 10):
        x = round(CX + 4.5 * math.cos(math.radians(a))); z = round(CZ + 4.5 * math.sin(math.radians(a)))
        sb(x, Y, z, 'quartz_slab')
    ex('forceload remove -48 252 48 348')
    out = cmd; cmd = keep
    return out

if __name__ == '__main__':
    rnd = random.Random(20261222)
    ex('forceload add -48 240 64 352')
    for n in (5, 6, 7, 8):
        for r in 'NSWE':
            decorate_room(n, r, TH[(n, 'A' if r in 'NS' else 'B')], rnd)
        decorate_hall(n, rnd)
    for n in (4, 6, 8):
        boss_room(n, rnd)
    ex('forceload remove -48 240 64 352')
    open(os.path.join(OUT, '装饰v2-5到8F.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(cmd) + '\n')
    n58 = len(cmd); cmd.clear()
    # 1F~4F 用单独的随机种子，不影响已经给用户看过的 5F~8F
    r14 = random.Random(20261223)
    ex('forceload add -48 240 64 352')
    for n in (1, 2, 3, 4):
        for r in 'NSWE':
            t = {'N': 'A', 'S': 'B', 'W': 'C', 'E': 'C'}[r] if n == 3 else ('A' if r in 'NS' else 'B')
            decorate_room(n, r, TH[(n, t)], r14)
        decorate_hall(n, r14)
    boss_room(2, r14)
    ex('forceload remove -48 240 64 352')
    open(os.path.join(OUT, '装饰v2-1到4F.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(cmd) + '\n')
    print('1~4F', len(cmd), '条')
    # 7F 南北房：潜影贝换铁傀儡后的新主题，盖在 5到8F 的结果上（单独种子，其它房间不变）
    cmd.clear()
    r7 = random.Random(20261224)
    ex('forceload add -16 256 16 344')
    for r in 'NS':
        decorate_room(7, r, TH[(7, 'C')], r7, old=('tuff_bricks', 'waxed_copper_bulb'))
    ex('forceload remove -16 256 16 344')
    open(os.path.join(OUT, '装饰v2-7F傀儡工坊.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(cmd) + '\n')
    print('7F 傀儡工坊', len(cmd), '条')
    a9 = arena9()
    open(os.path.join(OUT, '装饰v2-9F审判庭.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(a9) + '\n')
    print('5~8F', n58, '条；9F', len(a9), '条')

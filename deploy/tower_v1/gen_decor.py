# -*- coding: utf-8 -*-
"""刷怪塔房间装饰 + 地形（2026-12-06 用户要求：每个房间按怪物做出特色、更亮）。
python3 gen_decor.py <输出文件>   开着服用 RCON/控制台逐条执行，不用停服。
只动每个房间的「外圈」（离房间中心 9~12 格）和墙、天花板；中心 8 格内（刷怪点、拉回点）和通门的路保持空地。
"""
import sys, random
OUT = sys.argv[1]
W = 'shuaguai'
def FY(n): return 64 + 24 * (n - 1)
ROOM_C = {'N': (0, 274), 'S': (0, 326), 'W': (-26, 300), 'E': (26, 300)}
BOSS_C = (34, 270)
ROOMS_F = {1: 'AABB', 2: 'AABB', 3: 'ABCC', 4: 'AABB', 5: 'AABB', 6: 'AABB', 7: 'AABB', 8: 'AABB'}  # N S W E
BOSS_FLOORS = (2, 4, 6, 8)
cmd = []
def ex(c): cmd.append(f'execute in minecraft:{W} run {c}')
def sb(x, y, z, b): ex(f'setblock {x} {y} {z} minecraft:{b}')
def fill(x1, y1, z1, x2, y2, z2, b, mode=''): ex(f'fill {x1} {y1} {z1} {x2} {y2} {z2} minecraft:{b}' + (f' {mode}' if mode else ''))

def door_strips(kind, r):
    """返回 (x1,z1,x2,z2) 列表：从房间中心到门的通道，保持空地。"""
    if kind == 'B': return [(20, 266, 34, 274)]
    cx, cz = ROOM_C[r]
    s = {'N': [(-3, 274, 3, 286)] + ([(0, 266, 13, 274)] if CUR_N in BOSS_FLOORS else []), 'S': [(-3, 314, 3, 326)], 'W': [(-25, 296, -14, 304)], 'E': [(14, 296, 26, 304)]}[r]
    return s
def free(x, z, cx, cz, strips, half):
    d = max(abs(x - cx), abs(z - cz))
    if d < 9 or d > half: return False
    for (x1, z1, x2, z2) in strips:
        if x1 <= x <= x2 and z1 <= z <= z2: return False
    return True

# 主题：pillar 角柱方块, cap 柱顶灯, wall 墙上嵌灯, hang 吊灯, patch 地面拼花[(方块,个数)], scatter 地面摆件[(方块,个数)], web 天花板角落蛛网
T = {
 # 1F 荒芜墓园
 (1, 'A'): dict(name='墓地', pillar='stone_brick_wall', cap='lantern', wall='shroomlight', hang='lantern[hanging=true]',
               patch=[('coarse_dirt', 30), ('rooted_dirt', 15)], scatter=[('dead_bush', 10)], graves=8),
 (1, 'B'): dict(name='蛛洞', pillar='mossy_cobblestone_wall', cap='lantern', wall='shroomlight', hang='lantern[hanging=true]',
               patch=[('moss_block', 25), ('coarse_dirt', 15)], scatter=[('cobweb', 14)], web=True),
 # 2F 枯骨回廊
 (2, 'A'): dict(name='骨堂', pillar='bone_block', cap='soul_lantern', wall='glowstone', hang='soul_lantern[hanging=true]',
               patch=[('bone_block', 20), ('tuff', 20)], scatter=[('skeleton_skull', 10)], towers=True),
 (2, 'B'): dict(name='火药库', pillar='stripped_spruce_log', cap='lantern', wall='glowstone', hang='lantern[hanging=true]',
               patch=[('tuff', 25), ('coarse_dirt', 15)], scatter=[('barrel', 12), ('creeper_head', 4)]),
 # 3F 毒蛛巢穴
 (3, 'A'): dict(name='沙冢', pillar='cut_sandstone', cap='lantern', wall='ochre_froglight', hang='lantern[hanging=true]',
               patch=[('sandstone', 35), ('smooth_sandstone', 15)], scatter=[('dead_bush', 0)], sand=True),
 (3, 'B'): dict(name='毒巢', pillar='mossy_stone_brick_wall', cap='verdant_froglight', wall='verdant_froglight', hang='lantern[hanging=true]',
               patch=[('moss_block', 20), ('slime_block', 6)], scatter=[('cobweb', 18)], web=True),
 (3, 'C'): dict(name='冰窟', pillar='packed_ice', cap='sea_lantern', wall='sea_lantern', hang='lantern[hanging=true]',
               patch=[('snow_block', 25), ('blue_ice', 10)], scatter=[('powder_snow', 0)]),
 # 4F 熔火炼狱
 (4, 'A'): dict(name='熔炉', pillar='nether_brick_fence', cap='magma_block', wall='shroomlight', hang='lantern[hanging=true]',
               patch=[('magma_block', 22), ('blackstone', 15)], scatter=[], lavawin=True),
 (4, 'B'): dict(name='营地', pillar='dark_oak_log', cap='lantern', wall='glowstone', hang='lantern[hanging=true]',
               patch=[('dark_oak_planks', 25), ('coarse_dirt', 15)], scatter=[('barrel', 8), ('hay_block', 6), ('fletching_table', 2)]),
 # 5F 暗影圣所
 (5, 'A'): dict(name='暗影殿', pillar='polished_blackstone_brick_wall', cap='soul_lantern', wall='verdant_froglight', hang='soul_lantern[hanging=true]',
               patch=[('soul_soil', 20), ('gilded_blackstone', 6)], scatter=[('wither_skeleton_skull', 6)], chains=True),
 (5, 'B'): dict(name='炼药房', pillar='stripped_crimson_stem', cap='lantern', wall='verdant_froglight', hang='lantern[hanging=true]',
               patch=[('mycelium', 20), ('purple_terracotta', 12)], scatter=[('cauldron', 6), ('brewing_stand', 4), ('red_mushroom_block', 4)]),
 # 6F 深渊回廊
 (6, 'A'): dict(name='深渊哨所', pillar='deepslate_tile_wall', cap='pearlescent_froglight', wall='pearlescent_froglight', hang='soul_lantern[hanging=true]',
               patch=[('crying_obsidian', 10), ('sculk', 20)], scatter=[('reinforced_deepslate', 4)], chains=True),
 (6, 'B'): dict(name='星晶室', pillar='amethyst_block', cap='end_rod', wall='pearlescent_froglight', hang='soul_lantern[hanging=true]',
               patch=[('amethyst_block', 15), ('calcite', 15)], scatter=[('amethyst_cluster[facing=up]', 12)]),
 # 7F 虚空裂隙
 (7, 'A'): dict(name='裂隙', pillar='obsidian', cap='end_rod', wall='sea_lantern', hang='end_rod',
               patch=[('obsidian', 20), ('end_stone', 15)], scatter=[('end_rod', 8)], pits=True),
 (7, 'B'): dict(name='风洞', pillar='waxed_oxidized_cut_copper', cap='sea_lantern', wall='sea_lantern', hang='end_rod',
               patch=[('waxed_oxidized_copper_grate', 25), ('purpur_block', 10)], scatter=[]),
 # 8F 王者之座
 (8, 'A'): dict(name='王廷', pillar='quartz_pillar', cap='glowstone', wall='glowstone', hang='lantern[hanging=true]',
               patch=[('gold_block', 8), ('red_carpet', 0)], scatter=[], carpet='red_carpet'),
 (8, 'B'): dict(name='秘法殿', pillar='bookshelf', cap='sea_lantern', wall='glowstone', hang='lantern[hanging=true]',
               patch=[('lapis_block', 12), ('polished_deepslate', 15)], scatter=[('enchanting_table', 2)], carpet='blue_carpet'),
}
FLOOR_WALL = {1: 'mossy_stone_bricks', 2: 'bone_block', 3: 'mossy_cobblestone', 4: 'nether_bricks', 5: 'polished_blackstone_bricks',
              6: 'deepslate_tiles', 7: 'purpur_block', 8: 'quartz_bricks'}
FLOOR_LIGHT = {1: 'shroomlight', 2: 'glowstone', 3: 'ochre_froglight', 4: 'glowstone', 5: 'verdant_froglight', 6: 'pearlescent_froglight', 7: 'sea_lantern', 8: 'glowstone'}

def decorate_room(n, kind, r, th, rnd):
    y = FY(n)
    if kind == 'B': cx, cz, half = BOSS_C[0], BOSS_C[1], 14
    else: cx, cz = ROOM_C[r]; half = 12
    strips = door_strips(kind, r)
    band = [(x, z) for x in range(cx - half, cx + half + 1) for z in range(cz - half, cz + half + 1) if free(x, z, cx, cz, strips, half)]
    # 1) 更亮：天花板每 4 格一盏灯，墙上 y+6 每 4 格嵌一块灯
    for dx in range(-half, half + 1, 4):
        for dz in range(-half, half + 1, 4):
            sb(cx + dx, y + 10, cz + dz, FLOOR_LIGHT[n])
    wl = th['wall'] if th else FLOOR_LIGHT[n]
    for d in range(-half + 2, half - 1, 4):
        for (x, z) in [(cx + d, cz - half - 1), (cx + d, cz + half + 1), (cx - half - 1, cz + d), (cx + half + 1, cz + d)]:
            sb(x, y + 6, z, wl)
    if not th: return
    # 2) 地面拼花
    for b, k in th.get('patch', []):
        for (x, z) in rnd.sample(band, min(k, len(band))):
            sb(x, y - 1, z, b)
    if th.get('carpet'):
        # 王廷/秘法殿：从门口到中心铺地毯
        for (x1, z1, x2, z2) in strips:
            fill(x1 + 2, y, z1, x2 - 2, y, z2, th['carpet']) if x2 - x1 >= 6 else fill(x1, y, z1 + 2, x2, y, z2 - 2, th['carpet'])
    # 3) 四角柱子（高 9 格）+ 柱顶灯 + 吊灯
    for sx in (-1, 1):
        for sz in (-1, 1):
            x, z = cx + sx * (half - 2), cz + sz * (half - 2)
            fill(x, y, z, x, y + 8, z, th['pillar'])
            sb(x, y + 9, z, th['cap'] if th['cap'] not in ('lantern', 'soul_lantern') else th['cap'] + '[hanging=true]')
            if th.get('chains'):
                for (ox, oz) in [(sx * -3, 0), (0, sz * -3)]:
                    fill(x + ox, y + 6, z + oz, x + ox, y + 9, z + oz, 'iron_chain')
                    sb(x + ox, y + 5, z + oz, th['hang'].replace('[hanging=true]', '[hanging=true]'))
    for (dx, dz) in [(-6, -6), (6, -6), (-6, 6), (6, 6), (0, 0)]:
        sb(cx + dx, y + 9, cz + dz, th['hang'])
    # 4) 摆件
    used = set()
    for b, k in th.get('scatter', []):
        if k <= 0: continue
        for (x, z) in rnd.sample(band, min(k, len(band))):
            if (x, z) in used: continue
            used.add((x, z)); sb(x, y, z, b)
    # 5) 特色
    if th.get('graves'):
        for (x, z) in rnd.sample(band, th['graves']):
            if (x, z) in used or (x, z + 1) in used: continue
            used.add((x, z)); sb(x, y, z, 'stone_brick_wall'); sb(x, y + 1, z, 'mossy_stone_brick_slab'); sb(x, y - 1, z + 1, 'coarse_dirt')
    if th.get('web'):
        for sx in (-1, 1):
            for sz in (-1, 1):
                x, z = cx + sx * half, cz + sz * half
                fill(x - sx * 2 if sx > 0 else x, y + 7, z - sz * 2 if sz > 0 else z, x if sx > 0 else x - sx * 2, y + 9, z if sz > 0 else z - sz * 2, 'cobweb', 'replace air')
    if th.get('towers'):
        # 骨堂：两个 3x3 高台（高 3），骷髅爱站上面
        for (dx, dz) in [(-10, -10), (10, 10)]:
            x, z = cx + dx, cz + dz
            if not free(x, z, cx, cz, strips, half): continue
            fill(x - 1, y, z - 1, x + 1, y + 2, z + 1, 'bone_block'); fill(x - 1, y + 3, z - 1, x + 1, y + 3, z + 1, 'polished_diorite_slab')
    if th.get('sand'):
        for (x, z) in rnd.sample(band, 10):
            if (x, z) not in used: sb(x, y, z, 'sandstone_slab')
    if th.get('lavawin'):
        # 熔炉：墙上岩浆窗（玻璃挡着，只发光）
        for d in (-6, 0, 6):
            for (x, z, ox, oz) in [(cx + d, cz - half - 1, 0, -1), (cx + d, cz + half + 1, 0, 1), (cx - half - 1, cz + d, -1, 0), (cx + half + 1, cz + d, 1, 0)]:
                if any(x1 - 1 <= x <= x2 + 1 and z1 - 1 <= z <= z2 + 1 for (x1, z1, x2, z2) in strips): continue
                fill(x, y + 2, z, x, y + 3, z, 'orange_stained_glass')
                fill(x + ox, y + 2, z + oz, x + ox, y + 3, z + oz, 'lava')
                fill(x + 2 * ox, y + 1, z + 2 * oz, x + 2 * ox, y + 4, z + 2 * oz, FLOOR_WALL[n])
                fill(x + ox, y + 1, z + oz, x + ox, y + 1, z + oz, FLOOR_WALL[n]); fill(x + ox, y + 4, z + oz, x + ox, y + 4, z + oz, FLOOR_WALL[n])
                for (px, pz) in ([(x + ox - 1, z + oz), (x + ox + 1, z + oz)] if ox == 0 else [(x + ox, z + oz - 1), (x + ox, z + oz + 1)]):
                    fill(px, y + 1, pz, px, y + 4, pz, FLOOR_WALL[n])
    if th.get('pits'):
        # 裂隙：外圈几处 1 格深的坑（底下是黑曜石），走路要绕
        for (x, z) in rnd.sample(band, 8):
            if (x, z) in used: continue
            sb(x, y - 1, z, 'air'); sb(x, y - 2, z, 'crying_obsidian')

BOSS_T = {2: dict(name='骸骨王座', pillar='bone_block', cap='soul_lantern', wall='glowstone', hang='soul_lantern[hanging=true]',
                  patch=[('coarse_dirt', 40), ('bone_block', 20)], scatter=[('skeleton_skull', 12)], graves=10),
          4: dict(name='熔狱', pillar='nether_brick_fence', cap='magma_block', wall='shroomlight', hang='lantern[hanging=true]',
                  patch=[('magma_block', 30), ('blackstone', 30)], scatter=[], lavawin=True),
          6: dict(name='深渊之底', pillar='crying_obsidian', cap='pearlescent_froglight', wall='pearlescent_froglight', hang='soul_lantern[hanging=true]',
                  patch=[('sculk', 40), ('crying_obsidian', 15)], scatter=[('amethyst_cluster[facing=up]', 10)], chains=True),
          8: dict(name='王座', pillar='gold_block', cap='glowstone', wall='glowstone', hang='lantern[hanging=true]',
                  patch=[('gold_block', 12), ('polished_blackstone', 20)], scatter=[], carpet='red_carpet')}

rnd = random.Random(20261206)
CUR_N = 0
ex('forceload add -48 240 64 352')
for n in range(1, 9):
    y = FY(n); CUR_N = n
    for i, r in enumerate('NSWE'):
        decorate_room(n, 'R', r, T[(n, ROOMS_F[n][i])], rnd)
    if n in BOSS_FLOORS:
        decorate_room(n, 'B', None, BOSS_T[n], rnd)
        if n == 8:
            # 王座：首领房东墙前三级金台阶 + 王座
            fill(45, y, 266, 48, y, 274, 'gold_block'); fill(46, y + 1, 267, 48, y + 1, 273, 'gold_block')
            fill(47, y + 2, 268, 48, y + 2, 272, 'gold_block'); sb(48, y + 3, 270, 'quartz_stairs[facing=east]')
    # 大厅：墙灯 + 四角灯柱
    for d in range(-6, 7, 4):
        for (x, z) in [(d, 290 + 1 - 1 + 1 - 1), (d, 309), (-9, 300 + d), (9, 300 + d)]:
            pass
    for d in (-6, -2, 2, 6):
        for (x, z) in [(d, 291), (d, 309), (-9, 300 + d), (9, 300 + d)]:
            if abs(d) <= 2 and True: continue  # 门口上方不嵌
            sb(x, y + 6, z, FLOOR_LIGHT[n])
    for (x, z) in [(-7, 292 + 1 - 1), (7, 292), (-7, 308), (7, 308)]:
        fill(x, y, z, x, y + 8, z, FLOOR_WALL[n]); sb(x, y + 9, z, FLOOR_LIGHT[n])
ex('forceload remove -48 240 64 352')
open(OUT, 'w', encoding='utf-8', newline='\n').write('\n'.join(cmd) + '\n')
print(len(cmd))

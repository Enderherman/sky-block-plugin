# -*- coding: utf-8 -*-
"""圣光之城 小游戏服 mini1 主城「霓虹圣诞乐园」生成器（v2 2026-12-07，v1 2026-12-06）。
主城世界 zhucheng 为虚空，地面 y64（人站 y65）。v2 收紧到约 x,z -80..90，空地补了建筑。
- 中央广场：大圣诞树（树下能走进去、礼物堆）、8 间圣诞市集小木屋、拐杖糖路灯、弹跳垫、礼物塔
- 北：霓虹大道（出生点 0.5 65 -64.5 朝南）、拱门、街机厅、热可可小馆、雪景球（背后有暗门）、雪橇、回大厅传送门 z-74
- 西：跑酷乐园（两座传送门 x-73 z±14 + 4 块排行榜 z±32、练习场、霓虹塔、冰屋、领奖台）
- 东：台球厅 x46..76（4 个桌位、胜场榜、吧台、沙发、VIP 包间、屋顶 8 号球）
- 南：圣诞小镇（溜冰场、旋转木马、姜饼屋、圣诞老人工坊、雪人）
- 四角浮岛（栈桥连过去）：大雪人、冰雪城堡、霓虹摩天轮、驯鹿牧场
输出：主城命令.txt、holo.json、hub.json（给 SG-Mini 的传送门/彩蛋/弹跳垫/台球桌位置）、model.json
用法：python3 gen_mini_hub.py <输出目录> [世界key，默认 minecraft:zhucheng]
"""
import json, math, os, random, sys
from collections import defaultdict

OUT = sys.argv[1]
WORLD = sys.argv[2] if len(sys.argv) > 2 else "minecraft:zhucheng"
os.makedirs(OUT, exist_ok=True)
R = random.Random(20261225)
W = {}
HOLO = {}
HUB = {"portals": {}, "eggs": {}, "pads": [], "tables": [], "firework_plates": {}}
G = 64

def put(x, y, z, b): W[(x, y, z)] = b
def get(x, y, z): return W.get((x, y, z))
def box(x0, y0, z0, x1, y1, z1, b):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                put(x, y, z, b)
def clear(x0, y0, z0, x1, y1, z1):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                W.pop((x, y, z), None)
def holo(name, x, y, z, lines, actions=None): HOLO[name] = [x, y, z, lines, actions]

NEON = ["magenta_concrete", "cyan_concrete", "lime_concrete", "light_blue_concrete", "pink_concrete", "yellow_concrete", "orange_concrete", "purple_concrete"]
GLOW = ["sea_lantern", "ochre_froglight", "pearlescent_froglight", "verdant_froglight", "glowstone", "shroomlight"]

# =====================================================================
# v2（2026-12-07）：整体收紧到约 x,z -80..90，空地补建筑
# =====================================================================
def in_plaza(x, z): return x * x + z * z <= 32 * 32
def in_north(x, z): return -18 <= x <= 18 and -78 <= z <= -28
def in_west(x, z): return (-78 <= x <= -46 and -34 <= z <= 34) or (-48 <= x <= -30 and -5 <= z <= 5)
def in_east(x, z): return (44 <= x <= 78 and -24 <= z <= 24) or (30 <= x <= 46 and -5 <= z <= 5)
def in_south(x, z): return (-36 <= x <= 36 and 44 <= z <= 86) or (-5 <= x <= 5 and 30 <= z <= 46)
ISLES = [(-50, -52, 13), (52, -50, 13), (-52, 54, 13), (54, 52, 13)]
def in_isle(x, z): return any((x - a) ** 2 + (z - b) ** 2 <= r * r for a, b, r in ISLES)
# 四座角落浮岛各有一条木栈桥连到旁边的区
WALKS = [(-40, -56, -18, -52),   # 西北岛 → 北大道
         (18, -56, 42, -52),     # 东北岛 → 北大道
         (-42, 52, -36, 56),     # 西南岛 → 小镇
         (36, 50, 44, 54)]       # 东南岛 → 小镇
def in_walk(x, z): return any(a <= x <= c and b <= z <= d for a, b, c, d in WALKS)
def zone_main(x, z): return in_plaza(x, z) or in_north(x, z) or in_west(x, z) or in_east(x, z) or in_south(x, z)
def land(x, z): return zone_main(x, z) or in_isle(x, z) or in_walk(x, z)

LAND = {(x, z) for x in range(-92, 92) for z in range(-92, 92) if land(x, z)}
def edge_dist(x, z, maxd=10):
    for d in range(1, maxd + 1):
        for dx, dz in ((d, 0), (-d, 0), (0, d), (0, -d), (d, d), (-d, d), (d, -d), (-d, -d)):
            if (x + dx, z + dz) not in LAND: return d - 1
    return maxd
ED = {c: edge_dist(*c) for c in LAND}

def floor_block(x, z):
    if in_plaza(x, z):
        r = math.hypot(x, z)
        if 27.3 <= r <= 28.4: return "cyan_concrete" if int(math.degrees(math.atan2(z, x)) // 15) % 2 == 0 else "magenta_concrete"
        if 17.6 <= r <= 18.4: return "pink_concrete"
        if r > 18.4 and (abs(x) <= 1 or abs(z) <= 1): return "light_blue_concrete"
        return "snow_block"
    if in_north(x, z):
        if abs(x) in (8, 9): return "sea_lantern" if z % 4 == 0 else ("magenta_concrete" if x < 0 else "cyan_concrete")
        if abs(x) < 8: return "black_concrete" if (z // 3) % 2 == 0 else "gray_concrete"
        return "snow_block"
    if in_west(x, z):
        if x > -46: return "lime_concrete" if abs(z) == 5 else "black_concrete"
        if (x + 78) % 8 == 0 or (z + 34) % 8 == 0: return "lime_concrete" if (x + z) % 2 == 0 else "verdant_froglight"
        return "black_concrete"
    if in_east(x, z):
        if x < 44: return "orange_concrete" if abs(z) == 5 else "black_concrete"
        return "snow_block"
    if in_south(x, z):
        if 30 <= z <= 46 and abs(x) <= 5: return "red_concrete" if abs(x) == 5 else "white_concrete"
        if abs(x) <= 2 and z > 46: return "red_concrete" if z % 2 else "white_concrete"   # 小镇主街：糖果路
        return "snow_block"
    if in_walk(x, z) and not in_isle(x, z): return "spruce_planks"
    return "snow_block"

for (x, z) in LAND:
    e = ED[(x, z)]
    put(x, G, z, floor_block(x, z))
    depth = 2 + min(14, int(e * 0.9 + R.random() * 3))
    if in_walk(x, z) and not in_isle(x, z) and not zone_main(x, z): depth = 1
    for d in range(1, depth + 1):
        y = G - d
        if d <= 1: b = "packed_ice" if e < 2 else "snow_block"
        elif d <= 3: b = "packed_ice" if R.random() < 0.3 else "stone"
        else: b = R.choice(["stone", "stone", "andesite", "packed_ice", "blue_ice", "deepslate"]) if d > depth - 2 else "stone"
        put(x, y, z, b)
    # 冰锥：边缘下面挂几根
    if e == 0 and R.random() < 0.05:
        for d in range(depth + 1, depth + 1 + R.randint(2, 5)): put(x, G - d, z, "packed_ice")

# 边缘：一格高的彩色玻璃矮墙 + 灯柱；栈桥两侧用云杉栅栏
for (x, z) in LAND:
    if ED[(x, z)] != 0: continue
    if in_walk(x, z) and not zone_main(x, z) and not in_isle(x, z):
        put(x, G + 1, z, "spruce_fence")
        if (x + z) % 6 == 0: put(x, G + 2, z, "spruce_fence"); put(x, G + 3, z, "lantern")
        continue
    if in_isle(x, z) and not zone_main(x, z):
        put(x, G + 1, z, "snow[layers=2]") if (x + z) % 5 else (put(x, G + 1, z, "spruce_fence"), put(x, G + 2, z, "lantern"))
        continue
    if (x + z) % 7 == 0:
        put(x, G + 1, z, "polished_blackstone_wall"); put(x, G + 2, z, R.choice(GLOW)); put(x, G + 3, z, "end_rod[facing=up]")
    else:
        put(x, G + 1, z, ["magenta_stained_glass", "cyan_stained_glass", "light_blue_stained_glass", "pink_stained_glass"][((x + 200) // 3 + (z + 200) // 3) % 4])
# 区与区相接处打通：只要这格四邻里同时有两块不同的区，就把矮墙拆了
def zid(x, z):
    if in_plaza(x, z): return 1
    if in_north(x, z): return 2
    if in_west(x, z): return 3
    if in_east(x, z): return 4
    if in_south(x, z): return 5
    if in_isle(x, z): return 6
    if in_walk(x, z): return 7
    return 0
def open_gap(x0, z0, x1, z1):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for y in (G + 1, G + 2, G + 3): W.pop((x, y, z), None)
open_gap(-48, -4, -28, 4); open_gap(28, -4, 48, 4); open_gap(-4, 28, 4, 48); open_gap(-17, -36, 17, -26)
# 栈桥两端开口
for a, b, c, d in WALKS:   # 栈桥中间几列一路打通（含两头伸进区/岛 4 格）
    if c - a > d - b: open_gap(a - 4, b + 1, c + 4, d - 1)
    else: open_gap(a + 1, b - 4, c - 1, d + 4)

# 长椅（沿 z 方向）
def bench(x, z0, z1, facing):
    for z in range(z0, z1 + 1): put(x, G + 1, z, f"spruce_stairs[facing={facing},half=bottom]")
    put(x, G + 1, z0 - 1, "spruce_trapdoor[facing=north,half=bottom,open=true]"); put(x, G + 1, z1 + 1, "spruce_trapdoor[facing=south,half=bottom,open=true]")

def small_tree(x, z, h=7, base=G):
    for y in range(base + 1, base + 3): put(x, y, z, "spruce_log")
    for y in range(base + 3, base + h):
        r = (base + h - y) * 0.55
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if dx * dx + dz * dz <= r * r + 0.3 and (dx, dz) != (0, 0) or (dx, dz) == (0, 0):
                    put(x + dx, y, z + dz, "spruce_leaves[persistent=true]" if R.random() > 0.12 else R.choice(["red_concrete", "glowstone", "sea_lantern"]))
    put(x, base + h, z, "glowstone")

def present(cx, cz, w, h, col, rib, base=G):
    for x in range(cx, cx + w):
        for z in range(cz, cz + w):
            for y in range(base + 1, base + 1 + h):
                on_rib = (x - cx == w // 2) or (z - cz == w // 2)
                put(x, y, z, rib if on_rib else col)
    put(cx + w // 2, base + 1 + h, cz + w // 2, rib.replace("wool", "carpet") if "wool" in rib else "yellow_carpet")
PCOL = [("red_wool", "yellow_wool"), ("green_wool", "red_wool"), ("blue_wool", "white_wool"), ("purple_wool", "yellow_wool"),
        ("white_wool", "red_wool"), ("cyan_wool", "magenta_wool"), ("orange_wool", "lime_wool"), ("pink_wool", "white_wool")]

def candy_cane(x, z, h=8, dx=1, dz=0):
    for i, y in enumerate(range(G + 1, G + 1 + h)):
        put(x, y, z, "red_concrete" if (i // 2) % 2 == 0 else "white_concrete")
    top = G + h
    put(x + dx, top + 1, z + dz, "white_concrete"); put(x + 2 * dx, top + 1, z + 2 * dz, "red_concrete"); put(x + 2 * dx, top, z + 2 * dz, "white_concrete")
    put(x + 2 * dx, top - 1, z + 2 * dz, "lantern[hanging=true]")

def snowman(x, z, face="north", s=1):
    if s == 1:
        box(x - 1, G + 1, z - 1, x + 1, G + 2, z + 1, "snow_block")
        box(x, G + 3, z, x, G + 4, z, "snow_block")
        put(x, G + 5, z, f"carved_pumpkin[facing={face}]")
        put(x - 2, G + 3, z, "spruce_fence"); put(x + 2, G + 3, z, "spruce_fence")
        return
    # 大雪人：三个球
    y = G + 1
    for rr in (4.5, 3.4, 2.4):
        cy = y + rr - 0.5
        for dx in range(-5, 6):
            for dy in range(-5, 6):
                for dz in range(-5, 6):
                    if dx * dx + dy * dy + dz * dz <= rr * rr and cy + dy >= G + 1: put(x + dx, int(cy + dy), z + dz, "snow_block")
        y = int(cy + rr * 0.8)
    hy = y - 2
    # 眼睛、胡萝卜鼻子、纽扣、帽子（脸朝南 +z）
    put(x - 1, hy + 1, z + 2, "coal_block"); put(x + 1, hy + 1, z + 2, "coal_block")
    put(x, hy, z + 3, "orange_concrete"); put(x, hy, z + 4, "orange_terracotta")
    for k in (G + 9, G + 7, G + 5): put(x, k, z + 3 if k > G + 6 else z + 4, "coal_block")
    box(x - 2, y, z - 2, x + 2, y, z + 2, "black_concrete"); box(x - 1, y + 1, z - 1, x + 1, y + 3, z + 1, "black_concrete")
    box(x - 1, y + 1, z - 1, x + 1, y + 1, z + 1, "red_concrete")
    # 围巾
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            if 2.2 <= math.hypot(dx, dz) <= 3.2: put(x + dx, hy - 2, z + dz, "red_wool")
    box(x + 2, hy - 3, z + 3, x + 2, hy - 5, z + 3, "red_wool")

OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}
def stall(cx, cz, face, roof, sign_col):
    """圣诞市集小木屋 5x5，face 是开口朝向（向广场中心）。坡屋顶（楼梯）+ 条纹遮阳棚 + 柜台货品。"""
    def W2(u, v):   # 本地坐标 u（沿柜台）v（-2 是柜台那面）→ 世界坐标
        return {"north": (cx + u, cz + v), "south": (cx - u, cz - v), "west": (cx + v, cz + u), "east": (cx - v, cz - u)}[face]
    wood, stairs = roof
    up_dir, down_dir = OPP[face], face
    for u in range(-2, 3):
        for v in range(-2, 3):
            x, z = W2(u, v)
            put(x, G, z, "spruce_planks")
            corner = abs(u) == 2 and abs(v) == 2
            for y in range(G + 1, G + 4):
                if corner: put(x, y, z, "stripped_spruce_log")
                elif v == 2: put(x, y, z, wood)
                elif abs(u) == 2 and v > -2: put(x, y, z, wood)
            if v == -2 and not corner:
                put(x, G + 1, z, "spruce_slab[type=top]")
                deco = R.choice(["red_candle[lit=true,candles=3]", "flower_pot", "cake", None, "potted_spruce_sapling", "green_candle[lit=true,candles=2]"])
                if deco: put(x, G + 2, z, deco)
            if v == 1 and abs(u) <= 1: put(x, G + 1, z, "barrel[facing=up]" if u else "chest[facing=%s]" % face)
    # 坡屋顶：前后各 3 排楼梯，屋脊雪块，两头山墙
    for u in range(-3, 4):
        for v in range(-3, 4):
            x, z = W2(u, v)
            h = G + 4 + (3 - abs(v))
            if v == 0: put(x, h, z, "snow_block")
            else: put(x, h, z, f"{stairs}[facing={up_dir if v < 0 else down_dir},half=bottom]")
    for u in (-2, 2):
        for v in range(-1, 2):
            x, z = W2(u, v)
            for y in range(G + 4, G + 4 + (3 - abs(v))): put(x, y, z, wood)
    # 条纹遮阳棚（柜台外一格）+ 挂灯
    for u in range(-2, 3):
        x, z = W2(u, -3)
        put(x, G + 3, z, "red_wool" if u % 2 == 0 else "white_wool")
    for u in (-2, 2):
        x, z = W2(u, -3)
        put(x, G + 2, z, "lantern[hanging=true]")
    x, z = W2(0, -3); put(x, G + 4, z, sign_col)
    x, z = W2(0, 0); put(x, G + 3, z, "lantern[hanging=true]")
    # 两侧小花箱
    for u in (-3, 3):
        x, z = W2(u, -1); put(x, G + 1, z, "spruce_leaves[persistent=true]"); put(x, G + 2, z, "snow[layers=2]")

# =====================================================================
# 中央：大圣诞树（同 v1）+ 树下礼物 + 圣诞市集
# =====================================================================
for y in range(G + 1, G + 36):
    box(-1, y, -1, 1, y, 1, "spruce_log")
TREE_TOP = G + 37
for y in range(G + 4, TREE_TOP):
    t = (y - (G + 4)) / (TREE_TOP - (G + 4))
    tier = ((y - (G + 4)) % 6) / 5.0
    r = (15.5 * (1 - t) + 1.2) * (1.0 - 0.33 * tier)
    for x in range(-16, 17):
        for z in range(-16, 17):
            d = math.hypot(x, z)
            if d <= r and not (abs(x) <= 1 and abs(z) <= 1):
                surface = d > r - 1.3
                if surface and R.random() < 0.10:
                    b = R.choice(["red_concrete", "gold_block", "ochre_froglight", "pearlescent_froglight", "sea_lantern", "red_concrete", "shroomlight"])
                elif d > r - 2.5 or y - (G + 4) < 1 or tier == 0:
                    b = "spruce_leaves[persistent=true]"
                else:
                    continue
                put(x, y, z, b)
for i in range(0, 900):
    a = i * 0.045
    y = G + 5 + i * 0.034
    if y >= TREE_TOP - 1: break
    t = (y - (G + 4)) / (TREE_TOP - (G + 4))
    tier = ((int(y) - (G + 4)) % 6) / 5.0
    r = (15.5 * (1 - t) + 1.2) * (1.0 - 0.33 * tier) + 0.3
    x, z = int(round(math.cos(a) * r)), int(round(math.sin(a) * r))
    put(x, int(y), z, "yellow_stained_glass" if i % 9 else "glowstone")
SY = TREE_TOP + 2
for d in range(-4, 5):
    put(d, SY, 0, "gold_block"); put(0, SY + d, 0, "gold_block")
for d in range(-2, 3):
    put(d, SY + d, 0, "gold_block"); put(d, SY - d, 0, "gold_block")
put(0, SY, 0, "glowstone"); put(0, SY, 1, "glowstone"); put(0, SY, -1, "glowstone")
for x, y in ((5, SY), (-5, SY), (0, SY + 5)):
    put(x, y, 0, "end_rod[facing=up]")
box(0, TREE_TOP, 0, 0, SY - 5, 0, "spruce_log")
for x, z in ((4, 4), (-4, 4), (4, -4), (-4, -4), (6, 0), (-6, 0), (0, 6), (0, -6)):
    put(x, G + 3, z, "iron_chain"); put(x, G + 2, z, "lantern[hanging=true]")
put(3, G + 1, 3, "red_wool"); put(3, G + 2, 3, "yellow_carpet")
HUB["eggs"]["tree"] = {"at": f"3 {G + 2} 3", "name": "树下的秘密礼物"}
# 树下一圈礼物（树冠底下，r 8~13）
for i in range(12):
    a = i * (2 * math.pi / 12) + 0.26
    rr = 9 + (i % 3) * 1.6
    w = R.choice([2, 2, 3])
    cx, cz = int(round(math.cos(a) * rr)) - w // 2, int(round(math.sin(a) * rr)) - w // 2
    if min(abs(cx), abs(cx + w - 1)) <= 1 and cx <= 1 <= cx + w or min(abs(cz), abs(cz + w - 1)) <= 1 and cz <= 1 <= cz + w: continue
    present(cx, cz, w, R.choice([1, 2, 2]), *PCOL[i % len(PCOL)])
# 圣诞市集：8 间小木屋，开口朝树
STALLS = [("热可可", "&6"), ("姜饼人", "&6"), ("烤栗子", "&c"), ("棉花糖", "&d"), ("圣诞袜", "&c"), ("雪花球", "&b"), ("拐杖糖", "&c"), ("圣诞帽", "&a")]
for i in range(8):
    a = math.radians(22.5 + 45 * i)
    cx, cz = int(round(math.cos(a) * 23.5)), int(round(math.sin(a) * 23.5))
    vx, vz = -math.cos(a), -math.sin(a)
    face = ("east" if vx > 0 else "west") if abs(vx) > abs(vz) else ("south" if vz > 0 else "north")
    roof = [("spruce_planks", "dark_oak_stairs"), ("stripped_spruce_wood", "spruce_stairs")][i % 2]
    stall(cx, cz, face, roof, "red_concrete" if i % 2 else "lime_concrete")
    nm, c = STALLS[i]
    holo(f"zc_stall{i + 1}", cx + 0.5, G + 8.8, cz + 0.5, [f"{c}&l{nm}"])
# 弹跳垫：四条对角线 r≈17（两间木屋之间）——在树冠外沿下方，弹上去能看到树上的彩灯
PADS = []
for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
    px, pz = sx * 15, sz * 15
    box(px - 1, G, pz - 1, px + 1, G, pz + 1, "slime_block")
    for x in range(px - 2, px + 3):
        for z in range(pz - 2, pz + 3):
            if max(abs(x - px), abs(z - pz)) == 2: put(x, G, z, "lime_concrete" if (x + z) % 2 else "verdant_froglight")
    HUB["pads"].append(f"{px - 1} {G + 1} {pz - 1};{px + 1} {G + 1} {pz + 1}")
# 拐杖糖路灯：四条辐射路两侧
for k in range(4):
    for r0 in (20, 26):
        for side in (-3, 3):
            if k == 0: candy_cane(r0, side, 7, 0, 1 if side > 0 else -1)
            if k == 1: candy_cane(-r0, side, 7, 0, 1 if side > 0 else -1)
            if k == 2: candy_cane(side, r0, 7, 1 if side > 0 else -1, 0)
            if k == 3: candy_cane(side, -r0, 7, 1 if side > 0 else -1, 0)
# 云端礼物塔（东北，两间木屋之间 r≈26 方向 -45°）→ 彩蛋 2
tx, tz = 17, -24
for k, (w, h) in enumerate(((5, 4), (4, 4), (3, 3))):
    y0 = G + 1 + sum(hh for _, hh in ((5, 4), (4, 4), (3, 3))[:k])
    col, rib = PCOL[(k + 2) % len(PCOL)]
    off = (5 - w) // 2
    for x in range(tx + off, tx + off + w):
        for z in range(tz + off, tz + off + w):
            for y in range(y0, y0 + h):
                put(x, y, z, rib if (x - tx - off == w // 2 or z - tz - off == w // 2) else col)
put(tx + 2, G + 12, tz + 2, "gold_block"); put(tx + 2, G + 13, tz + 2, "yellow_carpet")
HUB["eggs"]["tower"] = {"at": f"{tx + 2} {G + 13} {tz + 2}", "name": "云端礼物塔"}

holo("zc_welcome", 0.5, G + 6.0, -33.5, [
    "&d&l✦ &b&l圣光之城 &f· &e&l小游戏 &d&l✦",
    "&f往前走是 &a圣诞树广场 &f和 &6圣诞市集",
    "&a西 &f跑酷乐园　&6东 &f台球厅　&c南 &f圣诞小镇",
    "&f主城藏着 &c6 &f个&e圣诞彩蛋&f，找齐有惊喜~",
    "&f右键 &e时钟 &f打开菜单"])
holo("zc_tree", 0.5, G + 4.2, -17.5, ["&a&l🎄 圣诞快乐 🎄", "&f树下可以钻进去哦"])

# =====================================================================
# 北：霓虹大道（出生点 0.5 65 -64.5 朝南）
# =====================================================================
SPAWN = (0.5, G + 1, -64.5, 0)
def arch(z, c1, c2):
    for y in range(G + 1, G + 12):
        for x in (-12, -11, 11, 12):
            put(x, y, z, c1 if (y + x) % 2 else c2)
    for x in range(-12, 13):
        put(x, G + 12, z, c1 if x % 2 else c2)
        put(x, G + 13, z, "sea_lantern" if x % 3 == 0 else c1)
    for x in range(-10, 11, 4):
        put(x, G + 11, z, "iron_chain"); put(x, G + 10, z, "lantern[hanging=true]")
arch(-56, "magenta_concrete", "cyan_concrete")
arch(-40, "pink_concrete", "light_blue_concrete")
# 广场入口两边的长椅（朝大道）
bench(-14, -38, -36, "west"); bench(14, -38, -36, "east")
holo("zc_arch", 0.5, G + 15.5, -55.5, ["&d&l圣光之城 &b&l小游戏", "&e&lMERRY CHRISTMAS"])
for z in range(-76, -28, 6):
    for x in (-10, 10):
        if z in (-52, -46): continue
        put(x, G + 1, z, "polished_blackstone_wall"); put(x, G + 2, z, "polished_blackstone_wall")
        put(x, G + 3, z, "magenta_concrete" if x < 0 else "cyan_concrete"); put(x, G + 4, z, "end_rod[facing=up]")
def portal_frame(cx, y0, z, w, h, axis, neon, frame="obsidian"):
    half = w // 2
    for i in range(-half - 1, half + 2):
        for y in range(y0, y0 + h + 2):
            edge = abs(i) == half + 1 or y == y0 or y == y0 + h + 1
            pos = (cx + i, y, z) if axis == "x" else (z, y, cx + i)
            put(*pos, frame if edge else f"nether_portal[axis={axis}]")
    for i in range(-half - 2, half + 3):
        for y in range(y0 - 1, y0 + h + 3):
            if abs(i) == half + 2 or y == y0 + h + 2:
                pos = (cx + i, y, z) if axis == "x" else (z, y, cx + i)
                put(*pos, neon[(i + y) % len(neon)])
portal_frame(0, G, -74, 5, 6, "x", ["red_concrete", "white_concrete", "sea_lantern"])
HUB["portals"]["lobby"] = {"from": f"-2 {G + 1} -75", "to": f"2 {G + 6} -73", "command": "huidating", "message": "&f正在回到登录大厅..."}
holo("zc_lobby", 0.5, G + 7.5, -73.5, ["&c&l返回大厅", "&f走进传送门回大厅换区"])

def shop_front(x0, z0, x1, z1, face, wall, trim, glass, title_key, title, sub):
    """大道两边的霓虹小楼。face=east/west 是门朝向。"""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            put(x, G, z, "dark_oak_planks")
            edge = x in (x0, x1) or z in (z0, z1)
            for y in range(G + 1, G + 9):
                if edge:
                    corner = x in (x0, x1) and z in (z0, z1)
                    win = not corner and y in (G + 2, G + 3, G + 6, G + 7) and (z % 3 != 0 if x in (x0, x1) else x % 3 != 0)
                    put(x, y, z, trim if y in (G + 5, G + 8) or corner else (glass if win else wall))
                else:
                    W.pop((x, y, z), None)
            put(x, G + 9, z, trim if edge else "white_concrete")
            put(x, G + 10, z, "snow[layers=3]") if not edge else put(x, G + 10, z, "white_concrete")
    # 楼上地板 + 楼梯
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            if not (x == x0 + 1 and z <= z0 + 4): put(x, G + 5, z, "spruce_planks")
    for k in range(4): put(x0 + 1, G + 1 + k, z0 + 1 + k, "spruce_planks")
    # 门（2 宽）
    dx = x1 if face == "east" else x0
    mz = (z0 + z1) // 2
    for z in (mz, mz + 1):
        for y in (G + 1, G + 2, G + 3): W.pop((dx, y, z), None)
    # 屋檐霓虹招牌底板
    sx = dx + (1 if face == "east" else -1)
    for z in range(mz - 3, mz + 5):
        put(sx, G + 6, z, "black_concrete"); put(sx, G + 7, z, "black_concrete")
    put(x0 + (x1 - x0) // 2, G + 4, mz, "lantern[hanging=true]"); put(x0 + (x1 - x0) // 2, G + 8, mz, "lantern[hanging=true]")
    inward = "west" if face == "east" else "east"
    d = 1 if face == "east" else -1
    # 檐口：一圈倒置石英楼梯
    for z in range(z0, z1 + 1): put(sx, G + 9, z, f"quartz_stairs[facing={inward},half=top]")
    # 门口条纹遮阳棚
    for z in range(mz - 1, mz + 3):
        put(sx, G + 4, z, "red_wool" if z % 2 else "white_wool")
        put(sx + d, G + 4, z, ("red_nether_brick_stairs" if z % 2 else "smooth_quartz_stairs") + f"[facing={inward},half=bottom]")
    # 一楼窗下花箱 + 两边壁灯
    for z in range(z0 + 1, z1):
        if mz - 1 <= z <= mz + 2: continue
        if z % 3 != 0: put(sx, G + 1, z, "spruce_leaves[persistent=true]"); put(sx, G + 2, z, "snow[layers=1]")
        else: put(sx, G + 1, z, "spruce_fence"); put(sx, G + 2, z, "lantern")
    # 屋顶：女儿墙（楼梯）+ 空调外机 + 小圣诞树
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x in (x0, x1) or z in (z0, z1): put(x, G + 10, z, "white_concrete" if (x + z) % 2 else trim)
    put(x0 + 2, G + 10, z0 + 3, "smoker[facing=%s,lit=false]" % face); put(x0 + 2, G + 10, z1 - 3, "smoker[facing=%s,lit=false]" % face)
    holo(title_key, sx + (1.1 if face == "east" else -0.1), G + 7.3, mz + 1.0, [title, sub])

# 西侧：街机厅（霓虹）
shop_front(-18, -76, -12, -60, "east", "purple_concrete", "magenta_concrete", "magenta_stained_glass", "zc_arcade", "&d&l🕹 街机厅", "&f装修中 · 敬请期待")
for (x, z, c) in ((-16, -73, "cyan"), (-16, -70, "lime"), (-16, -67, "yellow"), (-16, -64, "magenta")):
    put(x, G + 1, z, f"{c}_concrete"); put(x, G + 2, z, f"{c}_stained_glass"); put(x, G + 3, z, "redstone_lamp[lit=true]")
# 东侧：热可可咖啡馆
shop_front(12, -76, 18, -60, "west", "brown_concrete", "white_concrete", "orange_stained_glass", "zc_cafe", "&6&l☕ 热可可小馆", "&f坐下来暖暖手")
for z in (-73, -69, -65):
    put(15, G + 1, z, "spruce_fence"); put(15, G + 2, z, "spruce_pressure_plate")
    put(16, G + 1, z, "spruce_stairs[facing=west]"); put(14, G + 1, z, "spruce_stairs[facing=east]")
put(17, G + 1, -62, "barrel[facing=up]"); put(17, G + 1, -61, "smoker[facing=west,lit=true]")

# 雪景球（大道西侧中段，两道拱门之间），背后（北面）有暗门 → 彩蛋 3
gx, gz, gr = -13, -46, 5
for x in range(gx - gr, gx + gr + 1):
    for z in range(gz - gr, gz + gr + 1):
        for y in range(G, G + gr + 1):
            d = math.sqrt((x - gx) ** 2 + (z - gz) ** 2 + (y - G) ** 2)
            if d <= gr:
                W.pop((x, y, z), None)
                if gr - 1 < d <= gr: put(x, y, z, "glass")
                elif y == G: put(x, y, z, "snow_block")
for x in range(gx - gr, gx + gr + 1):
    for z in range(gz - gr, gz + gr + 1):
        dd = math.hypot(x - gx, z - gz)
        if gr - 0.5 < dd <= gr + 1.2 and (x, z) in LAND: put(x, G, z, "red_concrete")
        elif dd <= gr - 0.5: put(x, G, z, "snow_block")
box(gx - 1, G + 1, gz - 1, gx + 1, G + 2, gz + 1, "spruce_planks"); clear(gx, G + 1, gz, gx, G + 2, gz + 1)
for x in range(gx - 2, gx + 3):
    put(x, G + 3, gz - 1, "red_concrete"); put(x, G + 3, gz + 1, "red_concrete"); put(x, G + 4, gz, "white_concrete")
put(gx + 3, G + 1, gz + 2, "spruce_leaves[persistent=true]"); put(gx + 3, G + 2, gz + 2, "snow_block")
put(gx, G + 1, gz, "lantern")
HUB["eggs"]["globe"] = {"at": f"{gx} {G + 1} {gz}", "name": "雪景球里的小屋"}
for y in (G + 1, G + 2):
    for z in range(gz - gr - 1, gz - gr + 2):
        W.pop((gx, y, z), None)
holo("zc_globe", gx + 0.5, G + gr + 2.5, gz + 0.5, ["&b&l雪景球", "&f好像能进去？"])
# 雪橇 + 驯鹿（大道东侧中段）
sx0, sz0 = 11, -48
box(sx0, G + 1, sz0, sx0 + 2, G + 1, sz0 + 4, "red_concrete")
box(sx0, G + 2, sz0, sx0, G + 2, sz0 + 4, "red_concrete"); box(sx0 + 2, G + 2, sz0, sx0 + 2, G + 2, sz0 + 4, "red_concrete")
box(sx0, G + 2, sz0 + 4, sx0 + 2, G + 3, sz0 + 4, "red_concrete")
box(sx0 - 1, G + 1, sz0 - 1, sx0 - 1, G + 1, sz0 + 5, "gold_block"); box(sx0 + 3, G + 1, sz0 - 1, sx0 + 3, G + 1, sz0 + 5, "gold_block")
put(sx0 + 1, G + 2, sz0 + 2, "chest[facing=north]")
present(sx0, sz0 + 1, 1, 1, "lime_wool", "lime_wool", base=G + 1)
for k, rz in enumerate((sz0 - 4, sz0 - 8)):
    for rx in (sx0, sx0 + 2):
        put(rx, G + 1, rz, "spruce_fence"); put(rx, G + 1, rz + 2, "spruce_fence")
        box(rx, G + 2, rz, rx, G + 2, rz + 2, "brown_terracotta")
        put(rx, G + 3, rz - 1, "brown_terracotta"); put(rx, G + 4, rz - 1, "spruce_fence")
        if k == 1 and rx == sx0: put(rx, G + 3, rz - 2, "redstone_block")
holo("zc_sleigh", sx0 + 1.5, G + 5.5, sz0 + 1.5, ["&c&l圣诞老人的雪橇", "&f礼物已经送到广场啦"])

# =====================================================================
# 西：跑酷乐园
# =====================================================================
def neon_portal(zc, neon, title, cid):
    portal_frame(zc, G, -73, 7, 8, "z", neon)
    HUB["portals"][cid] = {"from": f"-74 {G + 1} {zc - 3}", "to": f"-72 {G + 8} {zc + 3}", "command": f"pk join {cid}", "message": ""}
    holo("pk_" + cid, -69.5, G + 9.5, zc + 0.5, title)
neon_portal(-14, ["lime_concrete", "green_concrete", "verdant_froglight"], ["&a&l🌲 螺旋大树 🌲", "&f72 关 · 原作者 &eHielke", "&f走进传送门开始"], "spiral")
neon_portal(14, ["orange_concrete", "yellow_concrete", "ochre_froglight"], ["&6&l🚪 百屋跑酷 🚪", "&f100 关 · 原作者 &eKornelkoma", "&c&l⚠ 极难 &f建议先通关螺旋大树", "&6通关得全服称号 &6&l[百屋传说]", "&f走进传送门开始"], "rooms")
put(-76, G + 1, -14, "lime_wool"); put(-76, G + 2, -14, "red_carpet")
HUB["eggs"]["behind"] = {"at": f"-76 {G + 2} -14", "name": "传送门背后"}
def board(x0, z):
    neon = ["lime_concrete", "verdant_froglight"] if z < 0 else ["orange_concrete", "ochre_froglight"]
    for x in range(x0, x0 + 11):
        for y in range(G + 1, G + 11):
            edge = x in (x0, x0 + 10) or y in (G + 1, G + 10)
            put(x, y, z, neon[(x + y) % len(neon)] if edge else "black_concrete")
for cid, nm, nz, hz in (("spiral", "螺旋大树", -32, -30.5), ("rooms", "百屋跑酷", 32, 30.5)):
    board(-74, nz); board(-60, nz)
    holo(f"top_{cid}_level", -68.5, G + 7.7, hz, [f"&b&l{nm} · 关数榜"] + [f"%sgmini_toplevel_{cid}_{k}%" for k in range(1, 11)])
    holo(f"top_{cid}_time", -54.5, G + 7.7, hz, [f"&d&l{nm} · 通关耗时榜"] + [f"%sgmini_toptime_{cid}_{k}%" for k in range(1, 11)])
holo("pk_help", -40.5, G + 4.5, 0.5, ["&a&l跑酷乐园", "&f每关都有记录点 · 输入 &e/pk &f选关传送",
                                       "&f掉下去用 &e/back &f回记录点 · 离开地图计时暂停", "&f/pk restart 重新开始 · /pk top 看排行"])
# 中间：霓虹练习场（一小段跑酷，掉下来就是地面，安全）
CP = [(-50, 1, 0), (-53, 1, 0), (-56, 2, 0), (-59, 2, 2), (-62, 3, 2), (-62, 3, -1), (-62, 4, -4), (-59, 5, -5), (-56, 5, -7),
      (-53, 6, -7), (-53, 6, -10), (-56, 7, -12), (-59, 7, -12), (-62, 8, -12), (-65, 8, -10)]
for i, (x, dy, z) in enumerate(CP):
    put(x, G + dy, z, NEON[i % len(NEON)])
x, dy, z = CP[-1]
box(x - 1, G + dy, z - 1, x + 1, G + dy, z + 1, "gold_block"); put(x, G + dy + 1, z, "light_weighted_pressure_plate")
HUB["firework_plates"]["practice"] = {"at": f"{x} {G + dy + 1} {z}", "message": "&e热身完成！&f去传送门挑战真正的跑酷吧~"}
for dx2, dz2 in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
    put(x + dx2, G + dy + 1, z + dz2, "end_rod[facing=up]")
holo("pk_practice", -49.5, G + 3.2, 0.5, ["&e&l练习场", "&f先在这里热热身~"])
# 跑酷乐园两侧的「霓虹高塔」+ 小树
def neon_tower(cx, cz, h, c1, c2):
    for y in range(G + 1, G + h):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if abs(dx) + abs(dz) == 2: put(cx + dx, y, cz + dz, "black_concrete")
                elif dx == 0 and dz == 0: put(cx, y, cz, "sea_lantern" if y % 4 == 0 else "black_concrete")
                else: put(cx + dx, y, cz + dz, c1 if (y // 2) % 2 else c2)
    for dx in range(-2, 3):
        for dz in range(-2, 3): put(cx + dx, G + h, cz + dz, c1 if (dx + dz) % 2 else c2)
    put(cx, G + h + 1, cz, "end_rod[facing=up]")
neon_tower(-52, -24, 16, "lime_concrete", "cyan_concrete"); neon_tower(-52, 24, 16, "orange_concrete", "magenta_concrete")
for (x, z) in ((-76, -24), (-76, -4), (-76, 4), (-76, 24), (-48, -14), (-48, 14)):
    small_tree(x, z)
# 冰屋休息站（西南）
IX, IZ = -63, 22
for dx in range(-5, 6):
    for dy in range(0, 6):
        for dz in range(-5, 6):
            d = math.sqrt(dx * dx + (dy * 1.15) ** 2 + dz * dz)
            if d <= 4.6:
                if d > 3.6: put(IX + dx, G + 1 + dy, IZ + dz, "packed_ice" if (dx + dy + dz) % 4 else "snow_block")
                else: W.pop((IX + dx, G + 1 + dy, IZ + dz), None)
for dz in (-1, 0, 1):
    for dy in (0, 1):
        for dx in range(-6, -2): W.pop((IX + dx, G + 1 + dy, IZ + dz), None)
put(IX, G + 1, IZ, "campfire[lit=true]"); put(IX + 2, G + 1, IZ + 2, "white_wool"); put(IX + 2, G + 1, IZ - 2, "white_wool")
holo("pk_igloo", IX + 0.5, G + 7.8, IZ + 0.5, ["&b&l冰屋休息站", "&f跑累了进来烤烤火"])
# 领奖台（西北）
PX, PZ = -63, -22
box(PX - 1, G + 1, PZ - 1, PX + 1, G + 3, PZ + 1, "gold_block")
box(PX - 1, G + 1, PZ - 4, PX + 1, G + 2, PZ - 2, "iron_block")
box(PX - 1, G + 1, PZ + 2, PX + 1, G + 1, PZ + 4, "copper_block")
put(PX, G + 4, PZ, "light_weighted_pressure_plate");
HUB["firework_plates"]["podium"] = {"at": f"{PX} {G + 4} {PZ}", "message": "&6冠军就是你！"}
put(PX, G + 3, PZ - 3, "light_gray_carpet"); put(PX, G + 2, PZ + 3, "orange_carpet")
holo("pk_podium", PX + 0.5, G + 7.0, PZ + 0.5, ["&6&l🏆 冠军领奖台", "&f通关了就上来拍张照吧"])

# =====================================================================
# 东：台球厅（x 46..76，z -22..22）——台球桌等换 LobbyGames 再放，先空出四个桌位
# =====================================================================
X0, X1, Z0, Z1 = 46, 76, -22, 22
for x in range(X0, X1 + 1):
    for z in range(Z0, Z1 + 1):
        put(x, G, z, "polished_blackstone" if (x + z) % 2 else "polished_blackstone_bricks")
        wall = x in (X0, X1) or z in (Z0, Z1)
        for y in range(G + 1, G + 11):
            if wall:
                win = 3 <= y - G <= 7 and ((x % 4 != 0) if z in (Z0, Z1) else (z % 4 != 0)) and not (x in (X0, X1) and z in (Z0, Z1))
                put(x, y, z, "light_blue_stained_glass" if win else "white_concrete")
            else:
                W.pop((x, y, z), None)
        put(x, G + 11, z, ("sea_lantern" if (x % 5 == 0 and z % 5 == 0) else "white_concrete") if not (x in (X0, X1) or z in (Z0, Z1)) else NEON[(x + z) % 2])
for x in range(X0, X1 + 1):
    for z in (Z0, Z1): put(x, G + 12, z, "magenta_concrete" if x % 2 else "cyan_concrete")
for z in range(Z0, Z1 + 1):
    for x in (X0, X1): put(x, G + 12, z, "magenta_concrete" if z % 2 else "cyan_concrete")
# 屋顶：一颗大 8 号球，白圈朝西（朝门口）
BX, BY = 61, G + 17
for dx in range(-5, 6):
    for dy in range(-5, 6):
        for dz in range(-5, 6):
            if dx * dx + dy * dy + dz * dz <= 4.3 ** 2:
                put(BX + dx, BY + dy, dz, "white_concrete" if dx <= -2 and dy * dy + dz * dz <= 2.3 ** 2 else "black_concrete")
for (dy, dz) in ((2, -1), (2, 0), (2, 1), (1, -1), (1, 1), (0, -1), (0, 0), (0, 1), (-1, -1), (-1, 1), (-2, -1), (-2, 0), (-2, 1)):
    for dx in range(-5, -1):
        if (BX + dx, BY + dy, dz) in W and W[(BX + dx, BY + dy, dz)] == "white_concrete" and (BX + dx - 1, BY + dy, dz) not in W:
            W[(BX + dx, BY + dy, dz)] = "black_concrete"; break
for z in range(-3, 4):
    for y in range(G + 1, G + 5): W.pop((X0, y, z), None)
box(X0 + 1, G, -1, X1 - 1, G, 1, "red_wool")
# 外墙：石英壁柱 + 檐口；门口雨棚
for x in range(X0, X1 + 1, 5):
    for z in (Z0 - 1, Z1 + 1):
        for y in range(G + 1, G + 11): put(x, y, z, "quartz_pillar[axis=y]")
        put(x, G + 11, z, "chiseled_quartz_block")
for z in list(range(Z0, Z1 + 1, 5)) + [Z1]:
    if abs(z) <= 4: continue
    for x in (X0 - 1, X1 + 1):
        for y in range(G + 1, G + 11): put(x, y, z, "quartz_pillar[axis=y]")
        put(x, G + 11, z, "chiseled_quartz_block")
for x in range(X0 - 1, X1 + 2):
    if (x - X0) % 5:
        put(x, G + 11, Z0 - 1, "quartz_stairs[facing=south,half=top]"); put(x, G + 11, Z1 + 1, "quartz_stairs[facing=north,half=top]")
for z in range(Z0, Z1 + 1):
    if (z - Z0) % 5 and z != Z1:
        put(X0 - 1, G + 11, z, "quartz_stairs[facing=east,half=top]"); put(X1 + 1, G + 11, z, "quartz_stairs[facing=west,half=top]")
for x in range(X0 - 4, X0):
    for z in range(-5, 6):
        put(x, G + 6, z, "black_concrete" if abs(z) < 5 and x > X0 - 4 else ("magenta_concrete" if (x + z) % 2 else "cyan_concrete"))
for z in (-4, 4):
    for y in range(G + 1, G + 6): put(X0 - 4, y, z, "polished_blackstone_wall")
    put(X0 - 4, G + 5, z, "sea_lantern")
for z in (-2, 2): put(X0 - 2, G + 5, z, "lantern[hanging=true]")
holo("pool_sign", X0 - 2.5, G + 6.0, 0.5, ["&6&l🎱 台球厅 🎱", "&f四张球桌 · 中式八球"])
TABLES = [(55, -12), (67, -12), (55, 12), (67, 12)]
for i, (cx, cz) in enumerate(TABLES):
    # 地毯 + 抬高一格的实体球桌：台面 5×3 绿羊毛（顶面 y=G+2，即 DummyPool 台面），四周深色橡木台边 + 台阶垫边，6 个黑色球袋
    for x in range(cx - 4, cx + 5):
        for z in range(cz - 3, cz + 4):
            if max(abs(x - cx) / 4, abs(z - cz) / 3) >= 0.99: put(x, G, z, "gold_block" if (x + z) % 2 else "dark_oak_planks")
            else: put(x, G, z, "red_concrete")
    pockets = {(cx - 3, cz - 2), (cx + 3, cz - 2), (cx - 3, cz + 2), (cx + 3, cz + 2), (cx, cz - 2), (cx, cz + 2)}
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 2, cz + 3):
            if abs(x - cx) <= 2 and abs(z - cz) <= 1: put(x, G + 1, z, "green_wool")
            elif (x, z) in pockets: put(x, G + 1, z, "black_concrete")
            else:
                put(x, G + 1, z, "dark_oak_planks")
                put(x, G + 2, z, "dark_oak_slab[type=bottom]")
    for x in (cx - 1, cx + 1):
        put(x, G + 10, cz, "iron_chain"); put(x, G + 9, cz, "iron_chain"); put(x, G + 8, cz, "lantern[hanging=true]")
    HUB["tables"].append({"name": f"t{i + 1}", "x": cx + 0.5, "y": G + 2, "z": cz + 0.5})
    holo(f"pool_t{i + 1}", cx + 0.5, G + 4.8, cz + 0.5, [f"&a&l🎱 {i + 1} 号桌 · 中式八球", "&e右键 &f开局对战", "&e左键 &f和 AI 练习"],
         {"RIGHT": [f"COMMAND:/dummypool game t{i + 1} menu"], "LEFT": [f"COMMAND:/dummypool game t{i + 1} aifight"]})
holo("top_pool", 61.5, G + 9.5, 0.5, ["&6&l🎱 台球胜场榜"] + [f"%sgmini_toppool_{k}%" for k in range(1, 11)])
# 吧台（东墙）+ 高脚凳
for z in range(-6, 7):
    put(X1 - 2, G + 1, z, "dark_oak_planks"); put(X1 - 2, G + 2, z, "dark_oak_slab[type=bottom]")
    if z % 3 == 0: put(X1 - 1, G + 1, z, "barrel[facing=up]"); put(X1 - 1, G + 3, z, "sea_lantern")
    if z % 2 == 0: put(X1 - 4, G + 1, z, "dark_oak_fence"); put(X1 - 4, G + 2, z, "red_carpet")
holo("pool_bar", X1 - 2.5, G + 5.0, 0.5, ["&e&l🍹 小吧台", "&f今日特饮：热红酒（无酒精版）"])
# 沙发区（西墙两侧）
for zc in (-17, 17):
    for z in range(zc - 3, zc + 4):
        put(X0 + 1, G + 1, z, "red_wool"); put(X0 + 2, G + 1, z, "red_carpet")
    put(X0 + 4, G + 1, zc, "dark_oak_fence"); put(X0 + 4, G + 2, zc, "white_carpet")
# 墙上挂圣诞花环（绿叶 + 红点）
for x in range(X0 + 2, X1 - 1, 6):
    for z in (Z0 + 1, Z1 - 1):
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                if dx or dy: put(x + dx, G + 8 + dy, z, "spruce_leaves[persistent=true]")
        put(x, G + 7, z, "red_concrete")
# VIP 包间（东北角）→ 彩蛋 5
box(X1 - 6, G + 1, Z0 + 1, X1 - 6, G + 4, Z0 + 6, "dark_oak_planks")
box(X1 - 5, G + 1, Z0 + 6, X1 - 1, G + 4, Z0 + 6, "dark_oak_planks")
put(X1 - 6, G + 1, Z0 + 3, "dark_oak_door[facing=west,half=lower,hinge=left]"); put(X1 - 6, G + 2, Z0 + 3, "dark_oak_door[facing=west,half=upper,hinge=left]")
box(X1 - 5, G, Z0 + 1, X1 - 1, G, Z0 + 5, "red_wool")
put(X1 - 2, G + 1, Z0 + 2, "gold_block"); put(X1 - 2, G + 2, Z0 + 2, "lime_carpet")
put(X1 - 3, G + 4, Z0 + 3, "glowstone")
HUB["eggs"]["vip"] = {"at": f"{X1 - 2} {G + 2} {Z0 + 2}", "name": "台球厅 VIP 包间"}
holo("pool_help", X0 + 3.5, G + 5.2, -5.5, ["&e&l怎么打台球", "&f进门自动发球杆，出门收回", "&f点球桌边的字开局（右键对战 · 左键 AI）",
                                           "&f主手拿杆对准母球：&e右键蓄力 &f→ &e左键出杆", "&f低头高杆 · 抬头低杆 · 左右看加塞", "&f赢真人才算胜场"])
HUB["pool_hall"] = {"from": f"{X0} {G} {Z0}", "to": f"{X1} {G + 12} {Z1}"}

# =====================================================================
# 南：圣诞小镇（z 44..86）
# =====================================================================
# 溜冰场（主街西侧）
RCX, RCZ = -18, 58
for x in range(RCX - 13, RCX + 14):
    for z in range(RCZ - 10, RCZ + 11):
        d = ((x - RCX) / 12.0) ** 2 + ((z - RCZ) / 9.0) ** 2
        if d <= 1: put(x, G, z, "packed_ice" if d < 0.8 else "blue_ice")
        elif d <= 1.2:
            put(x, G, z, "white_concrete")
            if (x + z) % 3 == 0 and not (RCX + 8 <= x and abs(z - RCZ) <= 1): put(x, G + 1, z, "spruce_fence"); put(x, G + 2, z, R.choice(["sea_lantern", "ochre_froglight", "pearlescent_froglight"]))
small_tree(RCX, RCZ, 9)
holo("town_rink", RCX + 0.5, G + 11.5, RCZ + 0.5, ["&b&l❄ 溜冰场 ❄", "&f冰面很滑，小心别摔~"])
# 旋转木马（主街东侧，静态）
CX, CZ = 18, 58
for x in range(CX - 8, CX + 9):
    for z in range(CZ - 8, CZ + 9):
        d = math.hypot(x - CX, z - CZ)
        if d <= 7.5: put(x, G, z, "pink_concrete" if d > 6.5 else ("white_concrete" if int(math.degrees(math.atan2(z - CZ, x - CX)) // 30) % 2 else "light_blue_concrete"))
        if d <= 8.4:
            ring = d > 7.4
            put(x, G + 7, z, ("red_concrete" if int(math.degrees(math.atan2(z - CZ, x - CX)) // 20) % 2 else "white_concrete") if d > 1 else "gold_block")
            if d <= 6: put(x, G + 8, z, "red_concrete" if d > 3 else "gold_block")
            if d <= 3: put(x, G + 9, z, "gold_block")
            if ring and (x + z) % 2: put(x, G + 6, z, "lantern[hanging=true]")
put(CX, G + 10, CZ, "end_rod[facing=up]")
box(CX - 1, G + 1, CZ - 1, CX + 1, G + 6, CZ + 1, "gold_block")
for k in range(8):
    a = k * math.pi / 4
    hx, hz = CX + int(round(math.cos(a) * 5)), CZ + int(round(math.sin(a) * 5))
    for y in range(G + 3, G + 7): put(hx, y, hz, "end_rod[facing=up]")
    put(hx, G + 1, hz, "white_wool")
    put(hx, G + 2, hz, ["white_wool", "pink_wool", "light_blue_wool", "yellow_wool"][k % 4])
    put(hx + (1 if math.cos(a) > 0.3 else -1 if math.cos(a) < -0.3 else 0), G + 2, hz + (1 if math.sin(a) > 0.3 else -1 if math.sin(a) < -0.3 else 0), "white_wool")
holo("town_carousel", CX + 0.5, G + 12.5, CZ + 0.5, ["&d&l🎠 旋转木马 🎠", "&f（坐不上去，看看就好）"])
# 姜饼屋 4 座 + 圣诞老人工坊
def ginger(x0, z0, door_side):
    box(x0, G + 1, z0, x0 + 8, G + 5, z0 + 6, "brown_terracotta")
    clear(x0 + 1, G + 1, z0 + 1, x0 + 7, G + 4, z0 + 5)
    for x in (x0 + 2, x0 + 6):
        for z in (z0, z0 + 6): put(x, G + 3, z, "yellow_stained_glass")
    dz = z0 if door_side == "north" else z0 + 6
    W.pop((x0 + 4, G + 1, dz), None); W.pop((x0 + 4, G + 2, dz), None)
    # 糖霜边
    for x in range(x0, x0 + 9):
        for z in (z0, z0 + 6): put(x, G + 5, z, "white_concrete")
    for k in range(0, 5):
        mat = "red_nether_brick_stairs" if k % 2 else "smooth_quartz_stairs"
        for x in range(x0 - 1 + k, x0 + 10 - k):
            if k == 4: put(x, G + 6 + k, z0 + 3, "white_concrete"); continue
            put(x, G + 6 + k, z0 - 1 + k, f"{mat}[facing=south,half=bottom]")
            put(x, G + 6 + k, z0 + 7 - k, f"{mat}[facing=north,half=bottom]")
        for z in range(z0 + k, z0 + 7 - k):
            if k < 4: put(x0 - 1 + k, G + 6 + k, z, f"{mat}[facing=east,half=bottom]"); put(x0 + 9 - k, G + 6 + k, z, f"{mat}[facing=west,half=bottom]")
        # 屋顶下面填满，免得从下往上看是空的
        if k < 4:
            for x in range(x0 + k, x0 + 9 - k):
                for z in range(z0 + k, z0 + 7 - k): put(x, G + 6 + k, z, "brown_terracotta")
    # 窗：白色窗台 + 红色窗楣；门：拐杖糖门框 + 门上花环 + 两边灯
    for x in (x0 + 2, x0 + 6):
        for z in (z0, z0 + 6):
            put(x, G + 2, z, "white_concrete"); put(x, G + 4, z, "red_concrete")
    out = -1 if door_side == "north" else 1
    for y in (G + 1, G + 2, G + 3):
        put(x0 + 3, y, dz, "red_concrete" if y % 2 else "white_concrete"); put(x0 + 5, y, dz, "white_concrete" if y % 2 else "red_concrete")
    put(x0 + 4, G + 3, dz, "white_concrete")
    put(x0 + 4, G + 4, dz + out, "spruce_leaves[persistent=true]")
    for xx in (x0 + 2, x0 + 6):
        put(xx, G + 1, dz + out, "spruce_fence"); put(xx, G + 2, dz + out, "lantern")
    put(x0 + 4, G + 4, z0 + 3, "glowstone")
    # 屋里：小床 + 桌子 + 小圣诞树
    put(x0 + 1, G + 1, z0 + 1, "red_wool"); put(x0 + 1, G + 1, z0 + 2, "red_wool")
    put(x0 + 7, G + 1, z0 + 1, "potted_spruce_sapling"); put(x0 + 7, G + 1, z0 + 5, "crafting_table")
    put(x0 + 4, G + 1, z0 + 3, "spruce_fence"); put(x0 + 4, G + 2, z0 + 3, "white_carpet")
for (x0, z0, ds) in ((-36, 72, "north"), (-24, 74, "north"), (16, 74, "north"), (28, 72, "north")):
    ginger(x0, z0, ds)
# 圣诞老人工坊（小镇尽头，主街正对）
WX0, WX1, WZ0, WZ1 = -9, 9, 74, 85
for x in range(WX0, WX1 + 1):
    for z in range(WZ0, WZ1 + 1):
        put(x, G, z, "spruce_planks")
        edge = x in (WX0, WX1) or z in (WZ0, WZ1)
        for y in range(G + 1, G + 8):
            if edge:
                corner = x in (WX0, WX1) and z in (WZ0, WZ1)
                win = not corner and y in (G + 3, G + 4) and ((x % 3 != 0) if z in (WZ0, WZ1) else (z % 3 != 0))
                put(x, y, z, "stripped_spruce_log" if corner or y == G + 7 else ("yellow_stained_glass" if win else "red_terracotta"))
            else:
                W.pop((x, y, z), None)
# 屋顶（东西向的人字顶）
for k in range(0, 8):
    for x in range(WX0 - 1, WX1 + 2):
        z_a, z_b = WZ0 - 1 + k, WZ1 + 1 - k
        if z_a > z_b: break
        if k == 6: put(x, G + 8 + k, z_a, "snow_block"); put(x, G + 8 + k, z_b, "snow_block"); continue
        mat = "dark_oak_stairs" if k % 2 else "spruce_stairs"
        put(x, G + 8 + k, z_a, f"{mat}[facing=south,half=bottom]"); put(x, G + 8 + k, z_b, f"{mat}[facing=north,half=bottom]")
    for z in range(WZ0 - 1 + k, WZ1 + 2 - k):
        if WZ0 - 1 + k > WZ1 + 1 - k: break
        put(WX0, G + 8 + k, z, "red_terracotta"); put(WX1, G + 8 + k, z, "red_terracotta")
# 烟囱
box(5, G + 8, 80, 6, G + 16, 81, "bricks"); put(5, G + 17, 80, "campfire[lit=true]")
# 门（北面中间，3 宽 4 高）
for x in (-1, 0, 1):
    for y in range(G + 1, G + 5): W.pop((x, y, WZ0), None)
# 工坊里面：长桌 + 礼物堆 + 驯鹿马厩一角
for x in range(-6, 7):
    put(x, G + 1, 79, "spruce_planks"); put(x, G + 2, 79, "spruce_slab[type=bottom]") if x % 3 else put(x, G + 2, 79, "red_candle[lit=true,candles=2]")
for x in (-6, -3, 3, 6):
    put(x, G + 1, 81, "spruce_stairs[facing=north]"); put(x, G + 1, 77, "spruce_stairs[facing=south]")
for i, (px, pz) in enumerate(((-8, 83), (-7, 83), (-8, 82), (7, 83), (8, 83), (8, 82), (-8, 76), (8, 76))):
    put(px, G + 1, pz, PCOL[i % len(PCOL)][0]); put(px, G + 2, pz, PCOL[i % len(PCOL)][1].replace("wool", "carpet"))
for x in range(-6, 7, 3): put(x, G + 6, 80, "lantern[hanging=true]")
holo("town_workshop", 0.5, G + 10.5, WZ0 - 1.5, ["&c&l🎅 圣诞老人工坊 🎅", "&f今年的礼物都在这里打包"])
# 主街两边的拐杖糖 + 雪人 + 小树
for z in (50, 58, 66):
    candy_cane(-4, z, 6, -1, 0); candy_cane(4, z, 6, 1, 0)
for (x, z) in ((-30, 50), (30, 50), (-33, 62), (33, 62)):
    snowman(x, z, "south")
for (x, z) in ((-12, 67), (12, 67)):
    small_tree(x, z, 7)
# 彩蛋 6：西边姜饼屋屋顶（礼物盒台阶爬上去）
present(-35, 68, 2, 2, "red_wool", "yellow_wool")
present(-33, 68, 2, 3, "green_wool", "red_wool")
put(-31, G + 4, 70, "cyan_wool"); put(-30, G + 5, 70, "cyan_wool")
put(-32, G + 11, 75, "gold_block"); put(-32, G + 12, 75, "red_carpet")
HUB["eggs"]["roof"] = {"at": f"-32 {G + 12} 75", "name": "姜饼屋屋顶"}
# 主街长椅
for z0 in (53, 61):
    bench(-6, z0, z0 + 2, "west"); bench(6, z0, z0 + 2, "east")
holo("town_sign", 0.5, G + 5.5, 45.5, ["&c&l🎅 圣诞小镇 🎅", "&f溜冰 · 旋转木马 · 姜饼屋 · 工坊"])
# 小镇地面零星积雪
for (x, z) in list(LAND):
    if in_south(x, z) and not (abs(x) <= 2) and get(x, G, z) == "snow_block" and get(x, G + 1, z) is None and R.random() < 0.18:
        put(x, G + 1, z, "snow[layers=1]")

# =====================================================================
# 四座角落浮岛
# =====================================================================
# 西北：大雪人
a, b, _ = ISLES[0]
snowman(a, b, "south", s=2)
holo("isle_snowman", a + 0.5, G + 21.5, b + 0.5, ["&f&l☃ 大雪人 ☃", "&f鼻子是真胡萝卜做的"])
# 东北：冰雪城堡 v2（2026-12-08 重做）：城门朝西对着栈桥（栈桥 z -56..-52）
a, b, _ = ISLES[1]
RC = random.Random(1208)
CX, CZ = a + 1, -54          # 城堡中心 (53,-54)；城门在西墙 x=CX-7，正对栈桥
HW = 7                       # 外墙半宽
def ice_mix(x, y, z): return "blue_ice" if (x * 3 + y * 5 + z * 7) % 11 == 0 else ("packed_ice" if (x + y + z) % 4 else "ice")
def cone(cx, cz, y0, r, h, mat, tip):
    for k in range(h):
        rr = r * (1 - k / h)
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                d = dx * dx + dz * dz
                if d <= rr * rr + 0.4 and d >= (rr - 1.2) ** 2 - 0.4: put(cx + dx, y0 + k, cz + dz, mat)
    put(cx, y0 + h, cz, tip); put(cx, y0 + h + 1, cz, "end_rod[facing=up]")
def round_tower(cx, cz, r, top):
    for y in range(G - 3, top + 1):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                d = dx * dx + dz * dz
                if d <= r * r + 0.5:
                    if y < G + 1 or d >= (r - 1) ** 2 + 0.5 or y == top: put(cx + dx, y, cz + dz, ice_mix(cx + dx, y, cz + dz))
                    else: W.pop((cx + dx, y, cz + dz), None)
        if y % 4 == 2 and y > G + 2:   # 窗
            for dx, dz in ((r, 0), (-r, 0), (0, r), (0, -r)): put(cx + dx, y, cz + dz, "light_blue_stained_glass")
    for dx in range(-r - 1, r + 2):   # 雉堞
        for dz in range(-r - 1, r + 2):
            d = dx * dx + dz * dz
            if (r + 0.5) ** 2 <= d <= (r + 1.4) ** 2 and (dx + dz) % 2 == 0: put(cx + dx, top + 1, cz + dz, "packed_ice")
    cone(cx, cz, top + 1, r, r * 3, "light_blue_concrete", "sea_lantern")
    put(cx, top, cz, "sea_lantern")
# 底座扩到城堡下面：以城堡中心补一圈浮岛（雪面 + 往下收窄的冰石底），和原来的岛连成一体
EXR = 12.6
ia, ib, ir = ISLES[1]
for x in range(CX - 13, CX + 14):
    for z in range(CZ - 13, CZ + 14):
        de = math.hypot(x - CX, z - CZ)
        if de > EXR: continue
        e = max(EXR - de, ir - math.hypot(x - ia, z - ib), 0)
        depth = 2 + min(14, int(e * 0.9 + RC.random() * 3))
        if get(x, G, z) is None: put(x, G, z, "snow_block")
        for d in range(1, depth + 1):
            if get(x, G - d, z) is not None: continue
            if d <= 1: b = "packed_ice" if e < 2 else "snow_block"
            elif d <= 3: b = "packed_ice" if RC.random() < 0.3 else "stone"
            else: b = RC.choice(["stone", "stone", "andesite", "packed_ice", "blue_ice", "deepslate"]) if d > depth - 2 else "stone"
            put(x, G - d, z, b)
        if e < 0.8 and RC.random() < 0.06:
            for d in range(depth + 1, depth + 1 + RC.randint(2, 5)): put(x, G - d, z, "packed_ice")
        if e < 1.0 and get(x, G + 1, z) is None and RC.random() < 0.5: put(x, G + 1, z, "snow[layers=2]")
# 清场 + 地面：庭院冰地砖
clear(CX - HW - 3, G + 1, CZ - HW - 3, CX + HW + 3, G + 30, CZ + HW + 3)
for dx in range(-HW, HW + 1):
    for dz in range(-HW, HW + 1):
        put(CX + dx, G, CZ + dz, "packed_ice" if (dx + dz) % 2 else "snow_block")
# 外墙：高 7，蓝冰腰线，顶上雉堞 + 冰灯
WH = 7
for dx in range(-HW, HW + 1):
    for dz in range(-HW, HW + 1):
        if max(abs(dx), abs(dz)) != HW: continue
        for y in range(G - 2, G + WH + 1):
            put(CX + dx, y, CZ + dz, "blue_ice" if y == G + 4 else ice_mix(CX + dx, y, CZ + dz))
        if (dx + dz) % 2 == 0: put(CX + dx, G + WH + 1, CZ + dz, "packed_ice")
        elif (dx * dz) % 3 == 0: put(CX + dx, G + WH + 1, CZ + dz, "sea_lantern")
# 墙上箭窗
for k in range(-HW + 2, HW - 1, 3):
    for (x, z) in ((CX + k, CZ - HW), (CX + k, CZ + HW), (CX + HW, CZ + k)):
        put(x, G + 3, z, "light_blue_stained_glass"); put(x, G + 2, z, "light_blue_stained_glass")
# 四角圆塔
for sx in (-1, 1):
    for sz in (-1, 1):
        round_tower(CX + sx * HW, CZ + sz * HW, 2, G + 11)
# 西门楼：两座小塔夹着 3 宽 5 高拱门，门洞正对栈桥
GX = CX - HW
for z in (CZ - 3, CZ + 3):
    round_tower(GX, z, 1, G + 10)
for z in range(CZ - 2, CZ + 3):
    for y in range(G + 1, G + 6): W.pop((GX, y, z), None)
    for y in range(G + 6, G + 10): put(GX, y, z, ice_mix(GX, y, z))
    put(GX, G + 10, z, "packed_ice" if z % 2 else "sea_lantern")
for z in (CZ - 2, CZ + 2): put(GX, G + 5, z, "packed_ice")          # 拱角
for z in range(CZ - 1, CZ + 2): put(GX, G + 6, z, "iron_bars")        # 闸门
put(GX - 1, G + 4, CZ - 2, "lantern[hanging=false]"); put(GX - 1, G + 4, CZ + 2, "lantern[hanging=false]")
for z in (CZ - 2, CZ + 2): put(GX - 1, G + 3, z, "packed_ice")
# 门前冰桥地毯：从栈桥一路铺到主楼
for x in range(42, CX - 3):
    for z in range(CZ - 1, CZ + 2):
        put(x, G, z, "blue_ice" if z == CZ else "light_blue_concrete")
        if get(x, G + 1, z) in ("snow[layers=2]", "spruce_fence", "lantern"): W.pop((x, G + 1, z), None)
# 主楼（中间偏东）：9×9，高 13，四角小尖塔 + 中央大尖顶
KX, KZ, KH = CX + 2, CZ, 4
for dx in range(-KH, KH + 1):
    for dz in range(-KH, KH + 1):
        edge = max(abs(dx), abs(dz)) == KH
        for y in range(G + 1, G + 14):
            if edge or y in (G + 7, G + 13): put(KX + dx, y, KZ + dz, ice_mix(KX + dx, y, KZ + dz))
        if edge and (dx + dz) % 2 == 0: put(KX + dx, G + 14, KZ + dz, "packed_ice")
        if not edge: put(KX + dx, G + 1, KZ + dz, "blue_carpet" if abs(dz) <= 1 else "white_carpet")
for y in (G + 3, G + 4, G + 9, G + 10):     # 大窗
    for k in (-2, 0, 2):
        for (x, z) in ((KX + k, KZ - KH), (KX + k, KZ + KH), (KX + KH, KZ + k)):
            put(x, y, z, "light_blue_stained_glass")
for z in range(KZ - 1, KZ + 2):              # 主楼大门（朝西）
    for y in range(G + 1, G + 5): W.pop((KX - KH, y, z), None)
for z in (KZ - 1, KZ + 1): put(KX - KH, G + 5, z, "packed_ice")
put(KX - KH - 1, G + 6, KZ, "sea_lantern")
for sx in (-1, 1):
    for sz in (-1, 1):
        cone(KX + sx * KH, KZ + sz * KH, G + 15, 1, 4, "white_concrete", "sea_lantern")
cone(KX, KZ, G + 14, 4, 10, "light_blue_concrete", "sea_lantern")
for y in range(G + 14, G + 24): put(KX, y, KZ, "sea_lantern" if y % 3 == 0 else "blue_ice")
# 大厅里：冰王座 + 吊灯 + 两侧冰柱
put(KX + KH - 1, G + 1, KZ, "quartz_block"); put(KX + KH - 1, G + 2, KZ, "quartz_stairs[facing=west]")
put(KX + KH - 1, G + 2, KZ - 1, "quartz_slab"); put(KX + KH - 1, G + 2, KZ + 1, "quartz_slab")
for y in (G + 12, G + 11): put(KX, y, KZ, "iron_chain")
put(KX, G + 10, KZ, "sea_lantern")
for dx in (-2, 2):
    for dz in (-2, 2):
        for y in range(G + 1, G + 7): put(KX + dx, y, KZ + dz, "packed_ice")
        put(KX + dx, G + 7, KZ + dz, "sea_lantern")
# 庭院：小圣诞树、冰刺、雪堆
for (dx, dz) in ((-4, -5), (-4, 5)):
    small_tree(CX + dx, CZ + dz, 7)
for (dx, dz, h) in ((-5, -3, 3), (-5, 3, 2), (5, -6, 2), (5, 6, 3)):
    for y in range(G + 1, G + 1 + h): put(CX + dx, y, CZ + dz, "packed_ice")
    put(CX + dx, G + 1 + h, CZ + dz, "end_rod[facing=up]")
for dx in range(-HW + 1, HW):
    for dz in range(-HW + 1, HW):
        x, z = CX + dx, CZ + dz
        if get(x, G + 1, z) is None and abs(dz) > 1 and RC.random() < 0.15: put(x, G + 1, z, "snow[layers=1]")
holo("isle_castle", KX + 0.5, G + 28.5, KZ + 0.5, ["&b&l❄ 冰雪城堡 ❄", "&f冰雪女王的宫殿"])
# 西南：霓虹摩天轮（竖在 x-y 平面上）
a, b, _ = ISLES[2]
WR = 10; HY = G + 13
for k in range(360):
    t = math.radians(k)
    put(a + int(round(math.cos(t) * WR)), HY + int(round(math.sin(t) * WR)), b, NEON[(k // 15) % len(NEON)])
for k in range(8):
    t = k * math.pi / 4
    for s in range(1, WR):
        put(a + int(round(math.cos(t) * s)), HY + int(round(math.sin(t) * s)), b, "white_concrete")
    cx2, cy2 = a + int(round(math.cos(t) * (WR + 1))), HY + int(round(math.sin(t) * (WR + 1)))
    box(cx2 - 1, cy2 - 2, b - 1, cx2 + 1, cy2 - 1, b + 1, ["red_stained_glass", "yellow_stained_glass", "lime_stained_glass", "light_blue_stained_glass"][k % 4])
    put(cx2, cy2, b, "iron_chain")
put(a, HY, b, "sea_lantern")
for y in range(G + 1, HY):
    off = (HY - y) * 0.55
    put(a - int(round(off)), y, b - 1, "polished_blackstone_wall"); put(a + int(round(off)), y, b - 1, "polished_blackstone_wall")
    put(a - int(round(off)), y, b + 1, "polished_blackstone_wall"); put(a + int(round(off)), y, b + 1, "polished_blackstone_wall")
holo("isle_wheel", a + 0.5, HY + WR + 4.5, b + 0.5, ["&d&l🎡 霓虹摩天轮"])
# 东南：驯鹿小牧场（栅栏 + 草垛 + 小屋）
a, b, _ = ISLES[3]
for dx in range(-7, 8):
    for dz in range(-7, 8):
        if max(abs(dx), abs(dz)) == 7 and not (dx == -7 and abs(dz) <= 1): put(a + dx, G + 1, b + dz, "spruce_fence")
for (dx, dz) in ((-3, 2), (-2, 2), (-3, 3), (4, -3)):
    put(a + dx, G + 1, b + dz, "hay_block")
box(a + 2, G + 1, b + 2, a + 6, G + 3, b + 6, "spruce_planks"); clear(a + 3, G + 1, b + 3, a + 5, G + 2, b + 5)
W.pop((a + 4, G + 1, b + 2), None); W.pop((a + 4, G + 2, b + 2), None)
box(a + 1, G + 4, b + 1, a + 7, G + 4, b + 7, "red_concrete"); box(a + 2, G + 5, b + 2, a + 6, G + 5, b + 6, "white_concrete")
for k, (dx, dz) in enumerate(((-4, -2), (0, -3), (-1, 3))):
    x, z = a + dx, b + dz
    put(x, G + 1, z, "spruce_fence"); put(x, G + 1, z + 2, "spruce_fence")
    box(x, G + 2, z, x, G + 2, z + 2, "brown_terracotta")
    put(x, G + 3, z - 1, "brown_terracotta"); put(x, G + 4, z - 1, "spruce_fence")
    if k == 0: put(x, G + 3, z - 2, "redstone_block")
holo("isle_ranch", a + 0.5, G + 7.5, b + 0.5, ["&6&l🦌 驯鹿牧场", "&f鲁道夫今天休息"])

# =====================================================================
# 输出
# =====================================================================
P = f"execute in {WORLD} run "
cmds = [P + "forceload add -104 -104 104 104"]
# 先把旧主城（v1 到 ±101）整块清空
for bx in range(-112, 112, 16):
    for bz in range(-112, 112, 16):
        cmds.append(P + f"fill {bx} 40 {bz} {bx + 15} 167 {bz + 15} minecraft:air")
LATE_KEYS = ("lantern", "iron_chain", "carpet", "door", "fence", "wall", "end_rod", "chest", "snow[", "nether_portal", "pumpkin", "glass_pane")
def is_late(b): return any(k in b for k in LATE_KEYS)
solid = defaultdict(lambda: defaultdict(set)); late = []
for (x, y, z), b in W.items():
    if is_late(b): late.append((x, y, z, b))
    else: solid[y][b].add((x, z))
def fillc(x0, y0, z0, x1, y1, z1, b): cmds.append(P + f"fill {x0} {y0} {z0} {x1} {y1} {z1} minecraft:{b}")
for y in sorted(solid):
    for b, cs in solid[y].items():
        left = set(cs)
        for (x, z) in sorted(cs, key=lambda c: (c[1], c[0])):
            if (x, z) not in left: continue
            x1 = x
            while (x1 + 1, z) in left: x1 += 1
            z1 = z
            while all((xx, z1 + 1) in left for xx in range(x, x1 + 1)): z1 += 1
            for xx in range(x, x1 + 1):
                for zz in range(z, z1 + 1): left.discard((xx, zz))
            if x == x1 and z == z1: cmds.append(P + f"setblock {x} {y} {z} minecraft:{b}")
            else: fillc(x, y, z, x1, y, z1, b)
def late_key(t):
    x, y, z, b = t
    return (1 if "hanging=true" in b else 2 if "nether_portal" in b else 0, y, z, x)
for x, y, z, b in sorted(late, key=late_key):
    cmds.append(P + f"setblock {x} {y} {z} minecraft:{b}")
# 天气和群系：下雪的夜晚
for bx in range(-112, 112, 16):
    for bz in range(-112, 112, 16):
        cmds.append(P + f"fillbiome {bx} 40 {bz} {bx + 15} 167 {bz + 15} minecraft:snowy_taiga")
cmds.append(P + "forceload remove -104 -104 104 104")
open(os.path.join(OUT, "主城命令.txt"), "w", encoding="utf-8").write("\n".join(cmds) + "\n")
json.dump(HOLO, open(os.path.join(OUT, "holo.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
HUB["spawn"] = "%s %s %s %s 0" % SPAWN
json.dump(HUB, open(os.path.join(OUT, "hub.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
json.dump({"blocks": [[x, y, z, b] for (x, y, z), b in W.items()]}, open(os.path.join(OUT, "model.json"), "w"))
print("blocks", len(W), "cmds", len(cmds), "holo", len(HOLO), "eggs", len(HUB["eggs"]))

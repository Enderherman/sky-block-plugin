# -*- coding: utf-8 -*-
"""圣光之城 小游戏服 mini1 主城「霓虹圣诞乐园」生成器（2026-12-06）。
主城世界 zhucheng 为虚空，地面 y64（人站 y65）。范围约 x,z -100..100。
- 中央广场：大圣诞树（树下能走进去）、礼物盒、拐杖糖灯、弹跳垫
- 北：霓虹大道（出生点 0.5 65 -80.5 朝南）、拱门、雪景球（背后有暗门）、雪橇、回大厅传送门
- 西：跑酷乐园（两座传送门 + 4 块排行榜）
- 东：台球厅（4 张中式八球桌 + 胜场榜 + VIP 包间）
- 南：圣诞小镇（溜冰场、姜饼屋、雪人）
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
HUB = {"portals": {}, "eggs": {}, "pads": [], "tables": []}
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
def holo(name, x, y, z, lines): HOLO[name] = [x, y, z, lines, None]

NEON = ["magenta_concrete", "cyan_concrete", "lime_concrete", "light_blue_concrete", "pink_concrete", "yellow_concrete", "orange_concrete", "purple_concrete"]
GLOW = ["sea_lantern", "ochre_froglight", "pearlescent_froglight", "verdant_froglight", "glowstone", "shroomlight"]

# =====================================================================
# 平台形状
# =====================================================================
def in_plaza(x, z): return x * x + z * z <= 44 * 44
def in_north(x, z): return -22 <= x <= 22 and -100 <= z <= -40
def in_west(x, z): return (-100 <= x <= -56 and -42 <= z <= 42) or (-58 <= x <= -40 and -5 <= z <= 5)
def in_east(x, z): return (56 <= x <= 100 and -36 <= z <= 36) or (40 <= x <= 58 and -5 <= z <= 5)
def in_south(x, z): return (-42 <= x <= 42 and 56 <= z <= 100) or (-5 <= x <= 5 and 40 <= z <= 58)
ISLES = [(-74, -74, 13), (74, -74, 13), (-74, 74, 13), (74, 74, 13)]
def in_isle(x, z): return any((x - a) ** 2 + (z - b) ** 2 <= r * r for a, b, r in ISLES)
def land(x, z): return in_plaza(x, z) or in_north(x, z) or in_west(x, z) or in_east(x, z) or in_south(x, z) or in_isle(x, z)

LAND = {(x, z) for x in range(-101, 102) for z in range(-101, 102) if land(x, z)}
def edge_dist(x, z, maxd=10):
    for d in range(1, maxd + 1):
        for dx, dz in ((d, 0), (-d, 0), (0, d), (0, -d), (d, d), (-d, d), (d, -d), (-d, -d)):
            if (x + dx, z + dz) not in LAND: return d - 1
    return maxd
ED = {c: edge_dist(*c) for c in LAND}

def floor_block(x, z):
    e = ED[(x, z)]
    if in_plaza(x, z):
        r = math.hypot(x, z)
        if 29.3 <= r <= 30.4: return "cyan_concrete" if int(math.degrees(math.atan2(z, x)) // 15) % 2 == 0 else "magenta_concrete"
        if 17.4 <= r <= 18.3: return "pink_concrete"
        if r > 18.3 and r < 29.3 and (abs(x) <= 1 or abs(z) <= 1): return "light_blue_concrete"   # 四条辐射路
        return "snow_block"
    if in_north(x, z):
        if abs(x) in (8, 9): return "sea_lantern" if z % 4 == 0 else ("magenta_concrete" if x < 0 else "cyan_concrete")
        if abs(x) < 8: return "black_concrete" if (z // 3) % 2 == 0 else "gray_concrete"
        return "snow_block"
    if in_west(x, z):
        if x > -58: return "lime_concrete" if abs(z) == 5 else "black_concrete"
        if (x + 100) % 8 == 0 or (z + 42) % 8 == 0: return "lime_concrete" if (x + z) % 2 == 0 else "verdant_froglight"
        return "black_concrete"
    if in_east(x, z):
        if x < 58: return "orange_concrete" if abs(z) == 5 else "black_concrete"
        return "snow_block"
    if in_south(x, z):
        if 40 <= z <= 58 and abs(x) <= 5: return "red_concrete" if abs(x) == 5 else "white_concrete"
        return "snow_block"
    return "snow_block"

for (x, z) in LAND:
    e = ED[(x, z)]
    put(x, G, z, floor_block(x, z))
    # 浮岛底部：越往中间越厚，像倒挂的冰山
    depth = 2 + min(14, int(e * 0.9 + R.random() * 3))
    for d in range(1, depth + 1):
        y = G - d
        if d <= 1: b = "packed_ice" if e < 2 else "snow_block"
        elif d <= 3: b = "packed_ice" if R.random() < 0.3 else "stone"
        else: b = R.choice(["stone", "stone", "andesite", "packed_ice", "blue_ice", "deepslate"]) if d > depth - 2 else "stone"
        put(x, y, z, b)

# 边缘：一格高的玻璃矮墙 + 灯柱（桥口留出）
def is_bridge(x, z):
    return (-58 <= x <= -40 and -5 <= z <= 5) or (40 <= x <= 58 and -5 <= z <= 5) or (-5 <= x <= 5 and 40 <= z <= 58) or (abs(x) <= 22 and -44 <= z <= -38)
for (x, z) in LAND:
    if ED[(x, z)] != 0: continue
    if in_isle(x, z) and not (in_plaza(x, z) or in_north(x, z) or in_west(x, z) or in_east(x, z) or in_south(x, z)):
        put(x, G + 1, z, "snow[layers=2]"); continue
    if is_bridge(x, z) and not ((-58 <= x <= -40 and abs(z) == 5) or (40 <= x <= 58 and abs(z) == 5) or (-5 <= x <= 5 and 40 <= z <= 58 and abs(x) == 5)):
        pass
    if (x + z) % 7 == 0:
        put(x, G + 1, z, "polished_blackstone_wall"); put(x, G + 2, z, R.choice(GLOW)); put(x, G + 3, z, "end_rod[facing=up]")
    else:
        put(x, G + 1, z, ["magenta_stained_glass", "cyan_stained_glass", "light_blue_stained_glass", "pink_stained_glass"][((x + 200) // 3 + (z + 200) // 3) % 4])
# 桥两侧已经有矮墙；桥与平台相接处打通（平台边缘落在桥上的部分）
def open_gap(x0, z0, x1, z1):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for y in (G + 1, G + 2, G + 3): W.pop((x, y, z), None)
open_gap(-58, -4, -38, 4); open_gap(38, -4, 58, 4); open_gap(-4, 38, 4, 58); open_gap(-21, -46, 21, -38)

# =====================================================================
# 中央：大圣诞树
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
                    continue   # 树心空着，省方块
                put(x, y, z, b)
# 彩带：螺旋金线
for i in range(0, 900):
    a = i * 0.045
    y = G + 5 + i * 0.034
    if y >= TREE_TOP - 1: break
    t = (y - (G + 4)) / (TREE_TOP - (G + 4))
    tier = ((int(y) - (G + 4)) % 6) / 5.0
    r = (15.5 * (1 - t) + 1.2) * (1.0 - 0.33 * tier) + 0.3
    x, z = int(round(math.cos(a) * r)), int(round(math.sin(a) * r))
    put(x, int(y), z, "yellow_stained_glass" if i % 9 else "glowstone")
# 树顶星星
SY = TREE_TOP + 2
for d in range(-4, 5):
    put(d, SY, 0, "gold_block"); put(0, SY + d, 0, "gold_block")
for d in range(-2, 3):
    put(d, SY + d, 0, "gold_block"); put(d, SY - d, 0, "gold_block")
put(0, SY, 0, "glowstone"); put(0, SY, 1, "glowstone"); put(0, SY, -1, "glowstone")
for x, y in ((5, SY), (-5, SY), (0, SY + 5)):
    put(x, y, 0, "end_rod[facing=up]")
box(0, TREE_TOP, 0, 0, SY - 5, 0, "spruce_log")
# 树下空间：挂灯
for x, z in ((4, 4), (-4, 4), (4, -4), (-4, -4), (6, 0), (-6, 0), (0, 6), (0, -6)):
    put(x, G + 3, z, "iron_chain"); put(x, G + 2, z, "lantern[hanging=true]")
# 树下的礼物（彩蛋 1）
put(3, G + 1, 3, "red_wool"); put(3, G + 2, 3, "yellow_carpet")
HUB["eggs"]["tree"] = {"at": f"3 {G + 2} 3", "name": "树下的秘密礼物"}

# 礼物盒围一圈
def present(cx, cz, w, h, col, rib):
    for x in range(cx, cx + w):
        for z in range(cz, cz + w):
            for y in range(G + 1, G + 1 + h):
                on_rib = (x - cx == w // 2) or (z - cz == w // 2)
                put(x, y, z, rib if on_rib else col)
    put(cx + w // 2, G + 1 + h, cz + w // 2, rib.replace("wool", "carpet") if "wool" in rib else "yellow_carpet")
PCOL = [("red_wool", "yellow_wool"), ("green_wool", "red_wool"), ("blue_wool", "white_wool"), ("purple_wool", "yellow_wool"),
        ("white_wool", "red_wool"), ("cyan_wool", "magenta_wool"), ("orange_wool", "lime_wool"), ("pink_wool", "white_wool")]
for i in range(10):
    a = i * (2 * math.pi / 10) + 0.3
    w = R.choice([2, 3, 3, 4])
    cx, cz = int(math.cos(a) * 20) - w // 2, int(math.sin(a) * 20) - w // 2
    if abs(cx) <= 3 or abs(cz) <= 3: cx += 4 if cx >= 0 else -4
    col, rib = PCOL[i % len(PCOL)]
    present(cx, cz, w, R.choice([2, 2, 3]), col, rib)

# 拐杖糖路灯（对角线）
def candy_cane(x, z, h=8, dx=1):
    for i, y in enumerate(range(G + 1, G + 1 + h)):
        put(x, y, z, "red_concrete" if (i // 2) % 2 == 0 else "white_concrete")
    top = G + h
    put(x + dx, top + 1, z, "white_concrete"); put(x + 2 * dx, top + 1, z, "red_concrete"); put(x + 2 * dx, top, z, "white_concrete")
    put(x + 2 * dx, top - 1, z, "lantern[hanging=true]")
for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
    candy_cane(sx * 24, sz * 24, 8, -sx)
    candy_cane(sx * 12, sz * 34, 6, sx)

# 弹跳垫（4 个），旁边一座「云端礼物塔」，塔顶彩蛋 2
for i, (px, pz) in enumerate(((36, 0), (-36, 0), (0, 36), (25, -25))):
    box(px - 1, G, pz - 1, px + 1, G, pz + 1, "slime_block")
    for x in range(px - 2, px + 3):
        for z in range(pz - 2, pz + 3):
            if max(abs(x - px), abs(z - pz)) == 2: put(x, G, z, "lime_concrete" if (x + z) % 2 else "verdant_froglight")
    HUB["pads"].append(f"{px - 1} {G + 1} {pz - 1};{px + 1} {G + 1} {pz + 1}")
# 礼物塔（在东南弹跳垫旁）
tx, tz = 28, -32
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

# 广场悬浮字
holo("zc_welcome", 0.5, G + 7.5, -46.5, [
    "&d&l✦ &b&l圣光之城 &f· &e&l小游戏 &d&l✦",
    "&f往前走是 &a圣诞树广场",
    "&a西 &f跑酷乐园　&6东 &f台球厅　&c南 &f圣诞小镇",
    "&f主城藏着 &c6 &f个&e圣诞彩蛋&f，找齐有惊喜~",
    "&f右键 &e时钟 &f或 &eShift+F &f打开菜单"])
holo("zc_tree", 0.5, G + 4.2, -17.5, ["&a&l🎄 圣诞快乐 🎄", "&f树下可以钻进去哦"])

# =====================================================================
# 北：霓虹大道 + 出生点 + 回大厅传送门
# =====================================================================
SPAWN = (0.5, G + 1, -80.5, 0)
# 拱门（z=-70 和 z=-52）
def arch(z, c1, c2):
    for y in range(G + 1, G + 12):
        for x in (-12, -11, 11, 12):
            put(x, y, z, c1 if (y + x) % 2 else c2)
    for x in range(-12, 13):
        put(x, G + 12, z, c1 if x % 2 else c2)
        put(x, G + 13, z, "sea_lantern" if x % 3 == 0 else c1)
    for x in range(-10, 11, 4):
        put(x, G + 11, z, "iron_chain"); put(x, G + 10, z, "lantern[hanging=true]")
arch(-70, "magenta_concrete", "cyan_concrete")
arch(-52, "pink_concrete", "light_blue_concrete")
holo("zc_arch", 0.5, G + 15.5, -69.5, ["&d&l圣光之城 &b&l小游戏", "&e&lMERRY CHRISTMAS"])
# 大道灯柱
for z in range(-98, -40, 6):
    for x in (-15, 15):
        put(x, G + 1, z, "polished_blackstone_wall"); put(x, G + 2, z, "polished_blackstone_wall")
        put(x, G + 3, z, "magenta_concrete" if x < 0 else "cyan_concrete"); put(x, G + 4, z, "end_rod[facing=up]")
# 回大厅传送门（出生点背后 z=-96，人朝南出生，背对它）
def portal_frame(cx, y0, z, w, h, axis, neon, frame="obsidian"):
    """竖着的下界门：axis=x 门面朝南北；中心 cx（axis x 时 cx 是 x，门在平面 z）"""
    half = w // 2
    for i in range(-half - 1, half + 2):
        for y in range(y0, y0 + h + 2):
            edge = abs(i) == half + 1 or y == y0 or y == y0 + h + 1
            pos = (cx + i, y, z) if axis == "x" else (z, y, cx + i)
            put(*pos, frame if edge else f"nether_portal[axis={axis}]")
    # 外圈霓虹
    for i in range(-half - 2, half + 3):
        for y in range(y0 - 1, y0 + h + 3):
            if abs(i) == half + 2 or y == y0 + h + 2:
                pos = (cx + i, y, z) if axis == "x" else (z, y, cx + i)
                put(*pos, neon[(i + y) % len(neon)])
portal_frame(0, G, -96, 5, 6, "x", ["red_concrete", "white_concrete", "sea_lantern"])
HUB["portals"]["lobby"] = {"from": f"-2 {G + 1} -97", "to": f"2 {G + 6} -95", "command": "huidating", "message": "&f正在回到登录大厅..."}
holo("zc_lobby", 0.5, G + 10.5, -95.5, ["&c&l返回大厅", "&f走进传送门回大厅换区"])

# 雪景球（西侧），背后（北面）有暗门，里面的小屋是彩蛋 3
gx, gz, gr = -14, -62, 6
for x in range(gx - gr, gx + gr + 1):
    for z in range(gz - gr, gz + gr + 1):
        for y in range(G, G + gr + 1):
            d = math.sqrt((x - gx) ** 2 + (z - gz) ** 2 + (y - G) ** 2)
            if d <= gr:
                W.pop((x, y, z), None)
                if gr - 1 < d <= gr: put(x, y, z, "glass")
                elif y == G: put(x, y, z, "snow_block")
box(gx - gr - 1, G, gz - gr - 1, gx + gr + 1, G, gz + gr + 1, "red_concrete")   # 底座
for x in range(gx - gr - 1, gx + gr + 2):
    for z in range(gz - gr - 1, gz + gr + 2):
        if math.hypot(x - gx, z - gz) > gr + 1.2: W.pop((x, G, z), None); put(x, G, z, floor_block(x, z) if (x, z) in LAND else "snow_block")
for x in range(gx - gr, gx + gr + 1):
    for z in range(gz - gr, gz + gr + 1):
        if math.hypot(x - gx, z - gz) <= gr - 0.5: put(x, G, z, "snow_block")
# 小屋
box(gx - 2, G + 1, gz - 1, gx + 2, G + 3, gz + 1, "spruce_planks")
box(gx - 1, G + 1, gz, gx + 1, G + 2, gz, "air")
clear(gx - 1, G + 1, gz, gx + 1, G + 2, gz)
for x in range(gx - 3, gx + 4):
    put(x, G + 4, gz - 1, "red_concrete"); put(x, G + 4, gz + 1, "red_concrete"); put(x, G + 5, gz, "white_concrete")
put(gx, G + 1, gz + 1, "air"); W.pop((gx, G + 1, gz + 1), None); W.pop((gx, G + 2, gz + 1), None)
put(gx + 4, G + 1, gz + 3, "spruce_leaves[persistent=true]"); put(gx + 4, G + 2, gz + 3, "spruce_leaves[persistent=true]"); put(gx + 4, G + 3, gz + 3, "snow_block")
put(gx, G + 1, gz, "lantern")
HUB["eggs"]["globe"] = {"at": f"{gx} {G + 1} {gz}", "name": "雪景球里的小屋"}
# 暗门：北面（z 小）贴地开 1x2 洞
for y in (G + 1, G + 2):
    for z in range(gz - gr - 1, gz - gr + 2):
        W.pop((gx, y, z), None)
holo("zc_globe", gx + 0.5, G + gr + 2.5, gz + 0.5, ["&b&l雪景球", "&f好像能进去？"])
# 雪橇和驯鹿（东侧）
sx0, sz0 = 10, -64
box(sx0, G + 1, sz0, sx0 + 2, G + 1, sz0 + 4, "red_concrete")
box(sx0, G + 2, sz0, sx0, G + 2, sz0 + 4, "red_concrete"); box(sx0 + 2, G + 2, sz0, sx0 + 2, G + 2, sz0 + 4, "red_concrete")
box(sx0, G + 2, sz0 + 4, sx0 + 2, G + 3, sz0 + 4, "red_concrete")
box(sx0 - 1, G + 1, sz0 - 1, sx0 - 1, G + 1, sz0 + 5, "gold_block"); box(sx0 + 3, G + 1, sz0 - 1, sx0 + 3, G + 1, sz0 + 5, "gold_block")
put(sx0 + 1, G + 2, sz0 + 2, "chest[facing=north]")
for k, rz in enumerate((sz0 - 4, sz0 - 8)):
    for rx in (sx0, sx0 + 2):
        box(rx, G + 1, rz, rx, G + 1, rz, "spruce_fence"); box(rx, G + 1, rz + 2, rx, G + 1, rz + 2, "spruce_fence")
        box(rx, G + 2, rz, rx, G + 2, rz + 2, "brown_terracotta")
        put(rx, G + 3, rz - 1, "brown_terracotta"); put(rx, G + 4, rz - 1, "dead_bush" if False else "spruce_fence")
        if k == 1 and rx == sx0: put(rx, G + 3, rz - 2, "redstone_block")   # 红鼻子鲁道夫
holo("zc_sleigh", sx0 + 1.5, G + 5.5, sz0 + 1.5, ["&c&l圣诞老人的雪橇", "&f礼物已经送到广场啦"])

# =====================================================================
# 西：跑酷乐园
# =====================================================================
def neon_portal(zc, neon, title, cid):
    portal_frame(zc, G, -95, 7, 8, "z", neon)
    HUB["portals"][cid] = {"from": f"-96 {G + 1} {zc - 3}", "to": f"-93 {G + 8} {zc + 3}", "command": f"pk join {cid}",
                           "message": ""}
    holo("pk_" + cid, -91.5, G + 13.5, zc + 0.5, title)
neon_portal(-20, ["lime_concrete", "green_concrete", "verdant_froglight"], ["&a&l🌲 螺旋大树 🌲", "&f72 关 · 原作者 &eHielke", "&f走进传送门开始"], "spiral")
neon_portal(20, ["orange_concrete", "yellow_concrete", "ochre_froglight"], ["&6&l🚪 百屋跑酷 🚪", "&f100 关 · 原作者 &eKornelkoma", "&f走进传送门开始"], "rooms")
# 彩蛋 4：螺旋传送门背后
put(-98, G + 1, -20, "lime_wool"); put(-98, G + 2, -20, "red_carpet")
HUB["eggs"]["behind"] = {"at": "-98 %d -20" % (G + 2), "name": "传送门背后"}
# 排行榜底板
def board(x0, z, facing_south, neon):
    for x in range(x0, x0 + 11):
        for y in range(G + 1, G + 11):
            edge = x in (x0, x0 + 10) or y in (G + 1, G + 10)
            put(x, y, z, neon[(x + y) % len(neon)] if edge else "black_concrete")
for i, (cid, nm, nz, hz, neon) in enumerate((("spiral", "螺旋大树", -40, -38.5, ["lime_concrete", "verdant_froglight"]),
                                            ("rooms", "百屋跑酷", 40, 38.5, ["orange_concrete", "ochre_froglight"]))):
    board(-84, nz, nz < 0, neon); board(-68, nz, nz < 0, neon)
    holo(f"top_{cid}_level", -78.5, G + 9.7, hz, [f"&b&l{nm} · 关数榜"] + [f"%sgmini_toplevel_{cid}_{k}%" for k in range(1, 11)])
    holo(f"top_{cid}_time", -62.5, G + 9.7, hz, [f"&d&l{nm} · 通关耗时榜"] + [f"%sgmini_toptime_{cid}_{k}%" for k in range(1, 11)])
holo("pk_help", -50.5, G + 4.5, 0.5, ["&a&l跑酷乐园", "&f每关都有记录点 · 输入 &e/pk &f选关传送",
                                       "&f离开地图计时暂停，回来接着跑", "&f/pk restart 重新开始 · /pk top 看排行"])
# 跑酷乐园中间的小练习台阶（装饰）
for i in range(8):
    put(-78 + i * 2, G + 1 + i // 2, (i % 2) * 2 - 1, NEON[i % len(NEON)])
# 小圣诞树
def small_tree(x, z, h=7):
    for y in range(G + 1, G + 3): put(x, y, z, "spruce_log")
    for y in range(G + 3, G + h):
        r = (G + h - y) * 0.55
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if dx * dx + dz * dz <= r * r + 0.3 and (dx, dz) != (0, 0) or (dx, dz) == (0, 0):
                    put(x + dx, y, z + dz, "spruce_leaves[persistent=true]" if R.random() > 0.12 else R.choice(["red_concrete", "glowstone", "sea_lantern"]))
    put(x, G + h, z, "glowstone")
for (x, z) in ((-90, -32), (-90, -8), (-90, 8), (-90, 32), (-60, -30), (-60, 30)):
    small_tree(x, z)

# =====================================================================
# 东：台球厅
# =====================================================================
X0, X1, Z0, Z1 = 60, 98, -30, 30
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
# 屋顶霓虹边
for x in range(X0, X1 + 1):
    for z in (Z0, Z1): put(x, G + 12, z, "magenta_concrete" if x % 2 else "cyan_concrete")
for z in range(Z0, Z1 + 1):
    for x in (X0, X1): put(x, G + 12, z, "magenta_concrete" if z % 2 else "cyan_concrete")
# 门
for z in range(-3, 4):
    for y in range(G + 1, G + 5): W.pop((X0, y, z), None)
box(X0 + 1, G, -1, X1 - 8, G, 1, "red_carpet")
for x in range(X0 + 1, X1 - 7): put(x, G + 1, 0, "red_carpet")
for x in range(X0 + 1, X1 - 7): W.pop((x, G + 1, 0), None)
box(X0 + 1, G, -1, X1 - 8, G, 1, "red_wool")
holo("pool_sign", X0 - 2.5, G + 7.5, 0.5, ["&6&l🎱 台球厅 🎱", "&f中式八球 · 四张球桌"])
# 球桌：毛毡 3x5 与地面齐平，长边沿 x；外圈木边（半砖），六个袋口
TABLES = [(70, -14), (88, -14), (70, 14), (88, 14)]
for i, (cx, cz) in enumerate(TABLES):
    box(cx - 2, G, cz - 1, cx + 2, G, cz + 1, "green_wool")
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 2, cz + 3):
            if abs(x - cx) == 3 or abs(z - cz) == 2:
                pocket = (abs(x - cx) == 3 and abs(z - cz) == 2) or (x == cx and abs(z - cz) == 2)
                put(x, G, z, "black_concrete" if pocket else "dark_oak_planks")
    # 吊灯
    for x in (cx - 1, cx + 1):
        put(x, G + 10, cz, "iron_chain"); put(x, G + 9, cz, "iron_chain"); put(x, G + 8, cz, "lantern[hanging=true]")
    HUB["tables"].append({"name": f"t{i + 1}", "x": cx + 0.5, "y": G + 1, "z": cz + 0.5})
    holo(f"pool_t{i + 1}", cx + 0.5, G + 6.2, cz + 0.5, [f"&a&l{i + 1} 号桌", "&f中式八球"])
holo("top_pool", 79.5, G + 9.5, 0.5, ["&6&l🎱 台球胜场榜"] + [f"%sgmini_toppool_{k}%" for k in range(1, 11)])
holo("pool_help", X0 + 3.5, G + 5.2, -5.5, ["&e&l怎么打台球", "&f副手拿球杆 · &e/dump cue get default &f领球杆",
                                                  "&f站在球桌短边外按 &eShift &f加入", "&f只有赢真人才算胜场"])
# VIP 包间（彩蛋 5）：东北角，门是木门
box(X1 - 6, G + 1, Z0 + 1, X1 - 6, G + 4, Z0 + 7, "dark_oak_planks")
box(X1 - 5, G + 1, Z0 + 7, X1 - 1, G + 4, Z0 + 7, "dark_oak_planks")
put(X1 - 6, G + 1, Z0 + 4, "dark_oak_door[facing=west,half=lower,hinge=left]"); put(X1 - 6, G + 2, Z0 + 4, "dark_oak_door[facing=west,half=upper,hinge=left]")
box(X1 - 5, G, Z0 + 1, X1 - 1, G, Z0 + 6, "red_wool")
put(X1 - 2, G + 1, Z0 + 3, "gold_block"); put(X1 - 2, G + 2, Z0 + 3, "lime_carpet")
put(X1 - 3, G + 4, Z0 + 4, "glowstone")
HUB["eggs"]["vip"] = {"at": f"{X1 - 2} {G + 2} {Z0 + 3}", "name": "台球厅 VIP 包间"}

# =====================================================================
# 南：圣诞小镇
# =====================================================================
# 溜冰场
for x in range(-16, 17):
    for z in range(66, 91):
        d = (x / 15.0) ** 2 + ((z - 78) / 11.0) ** 2
        if d <= 1: put(x, G, z, "packed_ice" if d < 0.82 else "blue_ice")
        elif d <= 1.18:
            put(x, G, z, "white_concrete")
            if (x + z) % 3 == 0: put(x, G + 1, z, "spruce_fence"); put(x, G + 2, z, R.choice(["sea_lantern", "ochre_froglight", "pearlescent_froglight"]))
holo("town_rink", 0.5, G + 5.5, 78.5, ["&b&l❄ 溜冰场 ❄", "&f冰面很滑，小心别摔~"])
# 姜饼屋
def ginger(x0, z0, door_side):
    box(x0, G + 1, z0, x0 + 8, G + 5, z0 + 6, "brown_terracotta")
    box(x0 + 1, G + 1, z0 + 1, x0 + 7, G + 4, z0 + 5, "air"); clear(x0 + 1, G + 1, z0 + 1, x0 + 7, G + 4, z0 + 5)
    for x in (x0 + 2, x0 + 6):
        for z in (z0, z0 + 6): put(x, G + 3, z, "yellow_stained_glass")
    dz = z0 if door_side == "north" else z0 + 6
    W.pop((x0 + 4, G + 1, dz), None); W.pop((x0 + 4, G + 2, dz), None)
    for k in range(0, 5):
        for x in range(x0 - 1 + k, x0 + 10 - k):
            put(x, G + 6 + k, z0 - 1 + k, "white_concrete" if k == 0 else "red_concrete" if k % 2 else "white_concrete")
            put(x, G + 6 + k, z0 + 7 - k, "white_concrete" if k == 0 else "red_concrete" if k % 2 else "white_concrete")
        for z in range(z0 - 1 + k, z0 + 8 - k):
            if k < 4: put(x0 - 1 + k, G + 6 + k, z, "white_concrete"); put(x0 + 9 - k, G + 6 + k, z, "white_concrete")
    put(x0 + 4, G + 4, z0 + 3, "glowstone")
    for x in range(x0, x0 + 9, 2): put(x, G + 5, z0 - 1, "lantern[hanging=true]") if False else None
for (x0, z0, ds) in ((-38, 60, "south"), (30, 60, "south"), (-38, 92, "north"), (30, 92, "north")):
    ginger(x0, z0, ds)
# 彩蛋 6：西北姜饼屋屋顶（用礼物盒台阶爬上去）
present(-44, 70, 2, 2, "red_wool", "yellow_wool")
present(-44, 66, 2, 3, "green_wool", "red_wool")
put(-41, G + 4, 64, "cyan_wool"); put(-40, G + 5, 63, "cyan_wool")
put(-34, G + 11, 63, "gold_block"); put(-34, G + 12, 63, "red_carpet")
HUB["eggs"]["roof"] = {"at": f"-34 {G + 12} 63", "name": "姜饼屋屋顶"}
# 雪人
def snowman(x, z):
    box(x - 1, G + 1, z - 1, x + 1, G + 2, z + 1, "snow_block")
    box(x, G + 3, z, x, G + 4, z, "snow_block")
    put(x, G + 5, z, "carved_pumpkin[facing=north]")
    put(x, G + 2, z - 2, "black_concrete") if False else None
    put(x - 2, G + 3, z, "spruce_fence"); put(x + 2, G + 3, z, "spruce_fence")
for (x, z) in ((-24, 80), (24, 80), (-8, 96), (8, 96)):
    snowman(x, z)
for (x, z) in ((-30, 74), (30, 74), (-30, 86), (30, 86), (0, 62)):
    small_tree(x, z, 6)
holo("town_sign", 0.5, G + 6.5, 58.5, ["&c&l🎅 圣诞小镇 🎅", "&f溜冰 · 姜饼屋 · 雪人"])

# 四个角的装饰浮岛：礼物 + 拐杖糖 + 小树
for (a, b, r) in ISLES:
    small_tree(a, b, 8)
    candy_cane(a + 5, b - 4, 7, 1)
    present(a - 6, b + 3, 3, 2, *PCOL[(a + b) % len(PCOL)])

# =====================================================================
# 输出
# =====================================================================
P = f"execute in {WORLD} run "
cmds = [P + "forceload add -104 -104 104 104"]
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

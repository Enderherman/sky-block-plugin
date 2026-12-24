#!/usr/bin/env python3
"""生存一区主城「桃花源」和四周群山美化（2026-12-23）。

    python3 gen_beautify.py <线上 region 目录> <输出目录>

读线上地图（zhucheng，维度 minecraft:overworld），在内存里改好，再和原图比较，只输出有变化的方块：
  after.pkl   改完的世界（渲染效果图用）
  diff.npz    每一格的旧方块、新方块（make_cmds.py 用来生成施工和还原命令）

规则：村里只动草地、花草、树、旧路灯；房屋、商店街、公告栏、交易所、村塾、悬浮字和 NPC 周围一格都不碰。
"""
import math
import pickle
import random
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
import anvil

R = random.Random(20261223)
G = 64
W = anvil.World()
W.load(sorted(Path(sys.argv[1]).glob("*.mca")))
OUT = Path(sys.argv[2]); OUT.mkdir(parents=True, exist_ok=True)
OLD = W.a.copy()
X0, Y0, Z0 = W.x0, W.y0, W.z0
NY, NZ, NX = W.a.shape
get, put = W.get, W.set
name = lambda b: b.partition("[")[0]

# ---------- 噪声（和当初生成主城的脚本同一套，山谷边界才对得上） ----------
def hash2(i, j, seed):
    h = (i * 374761393 + j * 668265263 + seed * 982451653) & 0xffffffff
    h = (h ^ (h >> 13)) * 1274126177 & 0xffffffff
    return ((h ^ (h >> 16)) & 0xffff) / 65535.0
def vnoise(x, z, scale, seed):
    x /= scale; z /= scale
    i, j = math.floor(x), math.floor(z); fx, fz = x - i, z - j
    sx, sz = fx * fx * (3 - 2 * fx), fz * fz * (3 - 2 * fz)
    a, b = hash2(i, j, seed), hash2(i + 1, j, seed)
    c, d = hash2(i, j + 1, seed), hash2(i + 1, j + 1, seed)
    return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz
def fbm(x, z, seed, s=40):
    return 0.55 * vnoise(x, z, s, seed) + 0.3 * vnoise(x, z, s * .43, seed + 1) + 0.15 * vnoise(x, z, s * .18, seed + 2)
def anoise(theta, seed, n=12):
    t = (theta / (2 * math.pi)) * n
    i = math.floor(t); f = t - i; s = f * f * (3 - 2 * f)
    a, b = hash2(i % n, 0, seed), hash2((i + 1) % n, 0, seed)
    return a + (b - a) * s
def valley_r(th): return 88 + (anoise(th, 11, 10) - 0.5) * 10
def ridge_w(th): return 32 + anoise(th, 41, 7) * 10
def sm(t): t = min(1, max(0, t)); return t * t * (3 - 2 * t)

# ---------- 现状 ----------
TERRAIN = {"stone", "grass_block", "dirt", "coarse_dirt", "snow_block", "andesite", "tuff", "podzol", "moss_block"}
FLORA = {"air", "short_grass", "fern", "dandelion", "poppy", "cornflower", "azure_bluet", "oxeye_daisy", "allium", "lily_of_the_valley",
         "pink_tulip", "white_tulip", "orange_tulip", "red_tulip", "pink_petals", "wildflowers", "snow", "firefly_bush", "moss_carpet"}
TREE = {"cherry_log", "birch_log", "oak_log", "spruce_leaves", "cherry_leaves", "birch_leaves", "oak_leaves",
        "azalea_leaves", "flowering_azalea_leaves"}
def ids(s): return [i for i, p in enumerate(W.pal) if name(p) in s]
is_ter = np.isin(W.a, ids(TERRAIN))
H = np.where(is_ter.any(0), NY - 1 - is_ter[::-1].argmax(0) + Y0, 0).astype(int)
HOLOS = [(-45.5, 43.5), (-42.5, 40.5), (-48.5, 46.5), (-36.5, 34.5), (-39.5, 37.5), (50.5, -19), (41.5, -18.5), (26.5, -40.5), (-14.5, -10.5),
         (-25.5, 29.5), (71.5, -5.5), (50.5, 24.5), (-33.5, 32.5), (18, -18.5), (-22.5, -14.5), (-16.5, -14.5), (-43.5, -5), (-35.5, -5),
         (-27.5, -5), (-19.5, -5), (-43.5, 6), (-35.5, 6), (-27.5, 6), (-19.5, 6), (-13.5, .5), (.5, 56.5), (-19.5, -18.6), (.5, 17.4),
         (.5, -9.5), (27.5, .5), (.5, -120.5), (.5, -80.5), (-21, 39.6)]
RECTS = [(27, -29, 80, 21), (28, 21, 72, 41), (-51, -11, -11, 11), (-28, -20, -11, -3), (-6, 54, 6, 60), (-8, -126, 8, -84), (10, -20, 24, -15),
         (-8, 12, 8, 32)]
# 村里已有的建筑：地面以上出现「不是花草树木」的方块，就连同外面一圈保护起来
nat = np.isin(W.a, ids(FLORA | TREE | {"bamboo", "sugar_cane", "azalea"} | TERRAIN | {"barrier"}))
built = (~nat[G + 1 - Y0:G + 30 - Y0]).any(0)
LAMPS = []          # 旧路灯：两节去皮深色橡木 + 灯笼
for z in range(-95, 60):
    for x in range(-95, 95):
        if get(x, 67, z) == "lantern" and name(get(x, 66, z)) == name(get(x, 65, z)) == "stripped_dark_oak_log" and get(x, 68, z) in ("air",) + tuple(p for p in W.pal if name(p) in TREE):
            if not (-50 <= x <= -14 and abs(z) <= 10) and not (27 <= x <= 80):
                LAMPS.append((x, z)); built[z - Z0, x - X0] = False
only_log = np.isin(W.a, ids(FLORA | TREE | {"bamboo", "sugar_cane", "azalea", "spruce_log"} | TERRAIN | {"barrier"}))[G + 1 - Y0:G + 30 - Y0].all(0)
for z in range(-158, 159):                      # 山脚和山上的云杉是树，不是建筑
    for x in range(-158, 159):
        if only_log[z - Z0, x - X0] and math.hypot(x, z) > 72: built[z - Z0, x - X0] = False
prot = built.copy()
for _ in range(2):
    q = prot.copy(); q[1:] |= prot[:-1]; q[:-1] |= prot[1:]; q[:, 1:] |= prot[:, :-1]; q[:, :-1] |= prot[:, 1:]; prot = q
for (a, b, c, d) in RECTS: prot[b - Z0:d + 1 - Z0, a - X0:c + 1 - X0] = True
near_holo = np.zeros_like(prot)
for (hx, hz) in HOLOS:
    for x in range(int(hx) - 4, int(hx) + 5):
        for z in range(int(hz) - 4, int(hz) + 5):
            if math.hypot(x + .5 - hx, z + .5 - hz) <= 3.6: near_holo[z - Z0, x - X0] = True

RV, RW, D = {}, {}, np.full((NZ, NX), -999.0)
for z in range(-158, 159):
    for x in range(-158, 159):
        r = math.hypot(x, z)
        if r > 157: continue
        th = math.atan2(z, x); D[z - Z0, x - X0] = r - valley_r(th)
d_ = lambda x, z: D[z - Z0, x - X0]
used = set()                                  # 这次新东西占用的地面格
def natural(x, z, pad=0):
    for i in range(-pad, pad + 1):
        for j in range(-pad, pad + 1):
            if prot[z + j - Z0, x + i - X0] or (x + i, z + j) in used: return False
            if name(get(x + i, G, z + j)) not in ("grass_block", "podzol"): return False
            if name(get(x + i, G + 1, z + j)) not in FLORA: return False
    return True
def flora(x, z): return name(get(x, G + 1, z)) in FLORA
def clear_flora(x, y, z):
    if name(get(x, y, z)) in FLORA: put(x, y, z, "air")

# =====================================================================
# 一、群山
# =====================================================================
MOUNT = (D > 0.5) & (H > 40)
def in_cave(x, z): return abs(x - 1) < 13 and z < -76
# 1. 清掉山上原来的树和零碎，整片重做
ty = np.isin(W.a, ids(TREE | FLORA | {"spruce_log", "azalea"} | {"snow"}) )
for z in range(-158, 159):
    for x in range(-158, 159):
        if d_(x, z) > -2 and H[z - Z0, x - X0] > 0 and not prot[z - Z0, x - X0] and not in_cave(x, z):
            col = ty[:, z - Z0, x - X0].copy(); col[:H[z - Z0, x - X0] + 1 - Y0] = False
            W.a[col, z - Z0, x - X0] = 0
logs = np.isin(W.a, ids({"cherry_log", "birch_log", "oak_log", "spruce_log"}))
def orphan():
    lv = np.isin(W.a, ids(TREE - {"cherry_log", "birch_log", "oak_log"}))
    n = logs.copy()
    for _ in range(5):
        m = n.copy()
        for ax in (0, 1, 2):
            m |= np.roll(n, 1, ax) | np.roll(n, -1, ax)
        n = m
    kill = lv & ~n
    kill[:, (D < -12) | prot] = False; kill[:G + 2 - Y0] = False
    W.a[kill] = 0
orphan()

# 2. 新山形：加山梁和沟，南边起一座主峰
N = H.astype(float).copy()
for z in range(-158, 159):
    for x in range(-158, 159):
        d = d_(x, z)
        if d <= 0.5 or H[z - Z0, x - X0] < 50: continue
        r = math.hypot(x, z); th = math.atan2(z, x)
        w = th + (fbm(x, z, 61, 34) - .5) * .5
        sp = 1 - abs(2 * anoise(w, 71, 26) - 1)                      # 山梁
        sp2 = fbm(x, z, 81, 22)
        k = sm((d - 1) / 16) * (1 - sm((r - 132) / 18))
        delta = ((sp - .5) * 17 + (sp2 - .5) * 16) * k
        s = sm((44 - abs(x)) / 16) if z > 60 else 0                       # 主峰
        peak = 33 * math.exp(-(x / 46.0) ** 2 - ((z - 120) / 19.0) ** 2)
        delta = delta * (1 - s * .8) + peak
        c = sm((abs(x - 1) - 10) / 14) if z < -70 else 1                   # 山洞上方不动
        v = H[z - Z0, x - X0] + delta * c
        N[z - Z0, x - X0] = max(v, G + min(d * .55, 3) if d < 40 else 50)
        if in_cave(x, z) and abs(x - 1) < 7: N[z - Z0, x - X0] = H[z - Z0, x - X0]      # 洞口和山洞正上方原样
N = np.minimum(N, 150)
def nh(x, z): return N[z - Z0, x - X0]
FIX = {}                                        # 已定高度的格子（路、平台），山皮和树都要让开
def site(cx, cz, rx, rz, h, soft=5, round_=True):
    for x in range(cx - rx - soft, cx + rx + soft + 1):
        for z in range(cz - rz - soft, cz + rz + soft + 1):
            if d_(x, z) < 0.5: continue
            e = (math.hypot((x - cx) / (rx + .5), (z - cz) / (rz + .5)) - 1) * min(rx, rz) if round_ else max(abs(x - cx) - rx, abs(z - cz) - rz)
            if e <= 0: N[z - Z0, x - X0] = h; FIX[(x, z)] = h
            elif e < soft and (x, z) not in FIX:
                t = sm(min(1, max(0, e / soft + (fbm(x, z, 17, 9) - .5) * .9))); N[z - Z0, x - X0] = h * (1 - t) + nh(x, z) * t

# 3. 登山小路：沿等高线慢慢上升
TRAIL = {}
def trail(t0, t1, h0, h1, prof=None):
    pts = []; n = 500
    for i in range(n + 1):
        t = i / n; th = math.radians(t0 + (t1 - t0) * t); h = h0 + (h1 - h0) * (prof(t) if prof else t)
        r = valley_r(th) + .5
        while r < 128:
            x, z = math.cos(th) * r, math.sin(th) * r
            if nh(round(x), round(z)) >= h: break
            r += .5
        pts.append([th, r, h])
    rs = np.array([p[1] for p in pts]); k = 41
    rs = np.convolve(np.pad(rs, k // 2, mode="edge"), np.ones(k) / k, "valid")
    line = [(math.cos(p[0]) * r, math.sin(p[0]) * r, p[2]) for p, r in zip(pts, rs)]
    cells = {}
    for (x, z, h) in line:
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                q = (round(x) + dx, round(z) + dz); e = math.hypot(q[0] - x, q[1] - z)
                if e <= 1.7 and (q not in cells or e < cells[q][1]): cells[q] = (int(math.floor(h)), e)
    for (q, (h, e)) in cells.items():
        if d_(*q) < .5: continue
        TRAIL[q] = h; FIX[q] = h; N[q[1] - Z0, q[0] - X0] = h
    for (x, z) in list(cells):                   # 路两边修一下坡，别出现陡墙
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                q = (x + dx, z + dz); e = math.hypot(dx, dz)
                if q in FIX or e > 4 or d_(*q) < .5: continue
                h = cells[(x, z)][0]; v = nh(*q)
                N[q[1] - Z0, q[0] - X0] = min(max(v, h - e * 1.6), h + e * 2.2)
    return line

# 4. 瀑布：每一级先整成平台，水面都是水源，水帘是下落水，放下去不会乱流
WATER = {}; ROCK = set()
def waterfall(ox, oz, dx, dz, tiers, end):
    """(ox,oz) 最上游，(dx,dz) 往山谷走的方向；tiers=[(起点距离, 水面高度)...]，最后一级高度 64。"""
    def cell(t, s): return ox + dx * t - dz * s, oz + dz * t + dx * s
    ts = [t for t, _ in tiers] + [end]
    for t in range(-20, 0):                       # 源头后面的山壁往后退成坡，别立成一堵墙
        for s in range(-14, 15):
            x, z = cell(t, s)
            if d_(x, z) < .5 or (x, z) in FIX: continue
            cap = tiers[0][1] + 2 - t * 1.7 + max(0, abs(s) - 5) * 2.2 + (fbm(x, z, 23, 9) - .5) * 9
            N[z - Z0, x - X0] = min(nh(x, z), cap)
    for i, (t0, y) in enumerate(tiers):
        for t in range(t0, ts[i + 1]):
            for s in range(-9, 10):
                x, z = cell(t, s)
                if d_(x, z) < .5: continue
                a = abs(s) + (hash2(t // 3, s, 5) - .5) * 1.5
                v = nh(x, z)
                if abs(s) <= 4: h = y
                elif a < 8: h = y + (max(v, y + 1 + 2 * hash2(x // 2, z // 2, 9)) - y) * sm((a - 3.6) / 4)
                else: continue
                N[z - Z0, x - X0] = h; FIX[(x, z)] = int(round(h))
                if abs(s) <= 7: ROCK.add((x, z))
        last = i == len(tiers) - 1
        for t in range(t0 + (0 if i else 1), ts[i + 1]):
            pool = 0 < t - t0 < min(6, ts[i + 1] - t0 - 1)
            for s in range(-3, 4):
                if abs(s) <= (3 if pool else 2): WATER[(*cell(t, s), y)] = "water"
        if not last:
            y2 = tiers[i + 1][1]
            for s in (-2, -1, 0, 1, 2):
                x, z = cell(ts[i + 1], s)
                WATER[(x, z, y)] = "water[level=1]"
                for yy in range(y2 + 1, y): WATER[(x, z, yy)] = "water[level=8]"

PAG = (56, 101)
TY = 100       # 山寺地面
L1 = trail(90, 176, 0, 1, lambda t: float(np.interp(t * 86, [0, 65, 78.5, 83], [65, 95, 95, TY])))
site(-113, 0, 13, 12, TY, 15, False)
site(*PAG, 10, 10, 104, 11)
L2 = trail(17, 57, 65, 104)
def on(L, th):
    return min(L, key=lambda p: abs(math.degrees(math.atan2(p[1], p[0])) - th))
def pav_site(L, th, back=5):
    x, z, h = on(L, th); r = math.hypot(x, z)
    cx, cz = round(x * (r - back) / r), round(z * (r - back) / r)
    site(cx, cz, 4, 4, int(h), 10); return cx, cz, int(h)
PV1 = pav_site(L1, 128); PV2 = pav_site(L2, 36)
PV3 = (30, -101, 92); site(30, -101, 5, 5, 92, 10)
waterfall(-122, 34, 1, 0, [(0, 106), (8, 94), (17, 79), (27, 64)], 34)
waterfall(60, -104, 0, 1, [(0, 105), (9, 93), (18, 80), (27, 64)], 34)
BRIDGE = {q for q in TRAIL if 28 <= q[1] <= 40 and q[0] < -90}          # 小路在瀑布前面走木桥，桥下是空的
for q in BRIDGE: TRAIL[q] = 95
for q, h in TRAIL.items():
    if q not in BRIDGE: N[q[1] - Z0, q[0] - X0] = h

# 5. 茶田（东坡，下半截改成一级一级的梯田）
TEA = {}
for z in range(-30, 12):
    for x in range(80, 125):
        v = nh(x, z)
        if d_(x, z) > .5 and G + 1 < v < 88 + (fbm(x, z, 15, 12) - .5) * 8 and (x, z) not in FIX:
            k = sm(min(z + 30, 11 - z) / 6.0)
            h = G + 2 + 3 * int((v - G - 1) // 3)
            if k > .5: N[z - Z0, x - X0] = h; TEA[(x, z)] = h

# 6. 落地形
NI = np.rint(N).astype(int)
STONE = id
for z in range(-158, 159):
    for x in range(-158, 159):
        if not MOUNT[z - Z0, x - X0]: continue
        if in_cave(x, z) and abs(x - 1) < 9 and z < -84 + 200 and z > -127 and z < -84: hh = max(H[z - Z0, x - X0], NI[z - Z0, x - X0]); NI[z - Z0, x - X0] = hh
def H2(x, z): return NI[z - Z0, x - X0] if MOUNT[z - Z0, x - X0] else H[z - Z0, x - X0]
def rock(x, y, z):
    n = fbm(x + y * .7, z - y * .5, 91, 16)
    if n < .40: return "tuff"
    if n > .60: return "andesite"
    return "mossy_cobblestone" if y < 100 and hash2(x * 3 + y, z, 3) < .10 else "stone"
snow_line = lambda x, z: 126 + (fbm(x, z, 33, 24) - .5) * 26
ROCKY = np.zeros((NZ, NX), bool)
cave_air = {}
for z in range(-158, 159):
    for x in range(-158, 159):
        if not MOUNT[z - Z0, x - X0]: continue
        h = NI[z - Z0, x - X0]; o = H[z - Z0, x - X0]
        low = min(H2(x + 1, z), H2(x - 1, z), H2(x, z + 1), H2(x, z - 1)); drop = h - low
        r = math.hypot(x, z); inner = d_(x, z) < 52
        if not inner and h == o: continue
        n = fbm(x, z, 45, 14)
        rocky = (x, z) not in TEA and ((drop >= 4) or ((x, z) in ROCK and drop >= 2) or (h > 84 and n > .60 and drop >= 2) or (h > 104 and n > .52))
        snowy = h > snow_line(x, z) and not (abs(x) < 40 and z > 90)
        ROCKY[z - Z0, x - X0] = rocky or snowy
        for y in range(max(low - 3, BOT := 50), h + 1):
            old = get(x, y, z)
            if in_cave(x, z) and y <= o and name(old) not in TERRAIN: continue          # 山洞里的东西不动
            if in_cave(x, z) and y < o - 3 and h == o: continue
            depth = h - y
            if snowy: b = "snow_block" if depth <= 1 + (drop < 3) * 1 else rock(x, y, z)
            elif rocky: b = rock(x, y, z)
            elif depth == 0: b = "moss_block" if drop >= 2 or fbm(x, z, 47, 11) > (.62 if drop == 0 else .46) else "grass_block"
            elif y >= low: b = "moss_block" if hash2(x + y * 7, z, 8) < .82 else "mossy_cobblestone"
            else: b = "dirt"
            put(x, y, z, b)
        if h < o:
            W.a[h + 1 - Y0:o + 1 - Y0, z - Z0, x - X0] = 0

# 7. 摩崖石刻「桃花源」：主峰朝村子这一面，一块平整的灰色岩面，红字
from PIL import Image, ImageDraw, ImageFont
font = ImageFont.truetype("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc", 21)
SC_Y, SC_W = 119, 72
im = Image.new("L", (SC_W, 22), 0); dr = ImageDraw.Draw(im)
for i, ch in enumerate("桃花源"): dr.text((2 + i * 24, -1), ch, 255, font=font)
glyph = np.asarray(im) > 105
SCRIPT = set()
def front(x, y):
    for z in range(78, 140):
        if d_(x, z) > .5 and NI[z - Z0, x - X0] >= y: return z
for u in range(-3, SC_W + 3):
    for v in range(-3, 25):
        x, y = SC_W // 2 - u, SC_Y - v
        z = front(x, y)
        if z is None: continue
        ink = 0 <= u < SC_W and 0 <= v < 22 and glyph[v, u]
        if not ink and min(u + 3, SC_W + 2 - u, v + 3, 24 - v) < 4 * vnoise(x, y, 4, 6): SCRIPT.add((x, z)); continue        # 岩面边缘不规则
        put(x, y, z, "red_concrete" if ink else "calcite" if vnoise(x, y, 5, 4) < .55 else "diorite")
        SCRIPT.add((x, z))

# 8. 水和路
for (x, z, y), b in WATER.items():
    if b == "water":
        put(x, y, z, b); put(x, y - 1, z, "stone" if y > G else "gravel")
        for yy in range(y + 1, y + 4):
            if (x, z, yy) not in WATER and name(get(x, yy, z)) != "air": put(x, yy, z, "air")
        if y == G: H[z - Z0, x - X0] = G
    else: put(x, y, z, b)
WC = {(x, z) for (x, z, y) in WATER}
def deck():
    for (x, z) in BRIDGE:
        for q in range(96, 100): put(x, q, z, "air")
        put(x, 95, z, "spruce_planks")
    side = [(x, 96, z) for (x, z) in BRIDGE if (x + 1, z) not in TRAIL or (x - 1, z) not in TRAIL]
    link_fences(side, "spruce_fence")
    for (x, y, z) in side:
        if z in (29, 34, 39): put(x, 97, z, "lantern")
for (x, z), h in TRAIL.items():
    if (x, z) in BRIDGE: continue
    q = hash2(x, z, 12)
    put(x, h, z, "dirt_path" if q < .55 else "coarse_dirt" if q < .7 else "packed_mud" if q < .88 else "mossy_cobblestone")
    put(x, h - 1, z, "dirt")
for (x, z), h in TRAIL.items():
    if (x, z) not in BRIDGE and any(TRAIL.get(q) == h + 1 for q in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1))):
        put(x, h, z, "dirt"); put(x, h + 1, z, "spruce_slab[type=bottom]")

# =====================================================================
# 二、树
# =====================================================================
def leaf(x, y, z, kind):
    b = get(x, y, z)
    if b == "air" or name(b) in FLORA: put(x, y, z, f"{kind}_leaves[persistent=true]")
def log(x, y, z, kind, axis="y"):
    b = get(x, y, z)
    if b == "air" or name(b) in FLORA or name(b).endswith("leaves"): put(x, y, z, f"{kind}_log" + ("" if axis == "y" else f"[axis={axis}]"))
def blob(cx, cy, cz, rx, ry, kind, seed=0, flat=True):
    for x in range(int(cx - rx) - 1, int(cx + rx) + 2):
        for y in range(int(cy - ry) - 1, int(cy + ry) + 2):
            for z in range(int(cz - rx) - 1, int(cz + rx) + 2):
                ey = (y - cy) / ry
                if flat and ey < 0: ey *= 1.5
                e = ((x - cx) / rx) ** 2 + ey ** 2 + ((z - cz) / rx) ** 2
                if e <= .72 + .42 * hash2(x * 5 + y * 3, z * 7 + y, seed): leaf(x, y, z, kind)
def branch(x, y, z, dx, dy, dz, n, kind):
    for i in range(1, n + 1):
        log(round(x + dx * i), round(y + dy * i), round(z + dz * i), kind, "x" if abs(dx) > abs(dz) else "z")
    return x + dx * n, y + dy * n, z + dz * n
def round_tree(x, y, z, s, trunk, kind):
    """一棵自然点的阔叶树：主干 + 3~4 根枝，每根枝头一团叶子。"""
    h = int(3 + 2.4 * s)
    for i in range(h): log(x, y + i, z, trunk)
    seed = R.randint(0, 9999)
    blob(x, y + h + .6, z, 2.3 * s, 1.7 * s, kind, seed)
    a0 = R.random() * 6.28; n = 3 if s < 1.1 else 4
    for i in range(n):
        a = a0 + i * 6.283 / n + R.uniform(-.3, .3)
        ex, ey, ez = branch(x, y + h - 1 - i % 2, z, math.cos(a) * .85, .45, math.sin(a) * .85, max(2, int(2.2 * s)), trunk)
        blob(ex, ey + .6, ez, 1.9 * s, 1.25 * s, kind, seed + i)
def spruce(x, y, z, h):
    for i in range(h): log(x, y + i, z, "spruce")
    seed = R.randint(0, 999)
    for i in range(2, h + 2):
        f = (h + 1 - i) / (h - 1); rr = f * h * .30 * (1.0 if i % 2 == 0 else .62) + .5
        k = int(rr) + 1
        for dx in range(-k, k + 1):
            for dz in range(-k, k + 1):
                if math.hypot(dx, dz) <= rr + .35 * hash2(dx + i * 9, dz, seed): leaf(x + dx, y + i, z + dz, "spruce")
def pine(x, y, z, s=1.0):
    """迎客松：歪脖子主干，几层平平的松针。"""
    a = R.random() * 6.28; px, pz = x, z; h = int(6 * s)
    for i in range(h + 1):
        px, pz = x + math.cos(a) * i * .28, z + math.sin(a) * i * .28
        log(round(px), y + i, round(pz), "spruce")
        if i >= 2 and i % 2 == 0:
            b = a + (i // 2) * 2.3
            ex, ey, ez = branch(px, y + i, pz, math.cos(b) * .95, .15, math.sin(b) * .95, 2 + (h - i) // 3, "spruce")
            pad(ex, round(ey) + 1, ez, 2.5 * s, "spruce")
    pad(px, y + h + 1, pz, 3.0 * s, "spruce"); pad(px, y + h + 2, pz, 1.7 * s, "spruce")
def pad(cx, y, cz, r, kind):
    for x in range(int(cx - r) - 1, int(cx + r) + 2):
        for z in range(int(cz - r) - 1, int(cz + r) + 2):
            if math.hypot(x - cx, z - cz) <= r + .5 * hash2(x, z, 2) - .2: leaf(x, y, z, kind)
def willow(x, y, z):
    h = 6
    for i in range(h): log(x, y + i, z, "oak")
    blob(x, y + h, z, 3.6, 1.8, "oak", R.randint(0, 99))
    for dx in range(-5, 6):
        for dz in range(-5, 6):
            if 2.6 < math.hypot(dx, dz) < 4.3 and hash2(x + dx, z + dz, 44) < .55:
                yy = y + h
                while yy > y and name(get(x + dx, yy, z + dz)) != "oak_leaves": yy -= 1
                if yy <= y: continue
                for i in range(1, 2 + int(4 * hash2(x + dx, z + dz, 45))):
                    if yy - i > y and get(x + dx, yy - i, z + dz) == "air": leaf(x + dx, yy - i, z + dz, "oak")
def bamboo(x, y, z, h):
    for i in range(h):
        if get(x, y + i, z) != "air" and name(get(x, y + i, z)) not in FLORA: return
    for i in range(h): put(x, y + i, z, "bamboo[age=1,leaves=%s]" % ("large" if i > h - 3 else "small" if i > h - 5 else "none"))

spots = []
def far(x, z, gap):
    return all((x - a) ** 2 + (z - b) ** 2 >= gap * gap for a, b in spots)
def tree_ok(x, z, h):
    if built[z - Z0 - 5:z - Z0 + 6, x - X0 - 5:x - X0 + 6].any(): return False      # 别长到房顶上
    if (x, z) in FIX or (x, z) in WC or (x, z) in TEA or in_cave(x, z) and abs(x - 1) < 6: return False
    if abs(x) < 41 and z > 80 and h > 88: return False                     # 石刻前面不种树
    if ROCKY[z - Z0, x - X0] and h > 84: return False
    for (a, b) in [(x + i, z + j) for i in range(-3, 4) for j in range(-3, 4)]:
        if (a, b) in FIX and ((a, b) not in TRAIL or max(abs(a - x), abs(b - z)) < 3) or (a, b) in TEA and max(abs(a - x), abs(b - z)) < 3: return False
    return True
cand = [(x, z) for z in range(-140, 141) for x in range(-140, 141) if MOUNT[z - Z0, x - X0] and d_(x, z) < 44]
R.shuffle(cand)
nt = 0
for (x, z) in cand:
    h = NI[z - Z0, x - X0]
    if h > 124 or not tree_ok(x, z, h): continue
    th = math.degrees(math.atan2(z, x)); q = fbm(x, z, 101, 30); lower = h < 86 + (q - .5) * 30
    dens = fbm(x, z, 111, 26)
    gap = (4.6 if lower else 5.4) + (3.5 if dens < .42 else 0) + max(0, h - 100) * .12
    if not far(x, z, gap): continue
    if th > 150 or th < -165:                                              # 西坡下半截是竹海
        if h < 82 and q > .40: continue
    spots.append((x, z)); y = h + 1; c = R.random(); nt += 1
    if h > 104: spruce(x, y, z, R.randint(5, 9)) if c < .8 else pine(x, y, z, R.uniform(.7, 1))
    elif lower:
        maple = fbm(x, z, 121, 34)
        if maple > .56: round_tree(x, y, z, R.uniform(.8, 1.25), "oak", R.choice(["red_poplar", "red_poplar", "orange_poplar", "yellow_poplar"]))
        elif c < .62: round_tree(x, y, z, R.uniform(.85, 1.35), "cherry", "cherry")
        elif c < .80: round_tree(x, y, z, R.uniform(.8, 1.1), "oak", "azalea" if c < .72 else "flowering_azalea")
        else: spruce(x, y, z, R.randint(8, 13))
    else:
        if c < .72: spruce(x, y, z, R.randint(8, 14))
        elif c < .84: pine(x, y, z, R.uniform(.9, 1.2))
        else: round_tree(x, y, z, R.uniform(.8, 1.1), "oak", R.choice(["orange_poplar", "yellow_poplar", "red_poplar"]))
# 西坡竹海
for (x, z) in cand:
    h = NI[z - Z0, x - X0]; th = math.degrees(math.atan2(z, x))
    if (th > 150 or th < -165) and h < 84 and (x, z) not in FIX and (x, z) not in WC and not ROCKY[z - Z0, x - X0] and hash2(x, z, 77) < .20 and get(x, h + 1, z) == "air":
        put(x, h, z, "podzol"); bamboo(x, h + 1, z, R.randint(6, 12))
# 茶田：一行茶树一行小道，田埂上点缀花
for (x, z), h in TEA.items():
    edge = any(H2(*q) < h for q in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)))
    if edge or get(x, h + 1, z) != "air": continue
    if hash2(x, z, 21) < .72: put(x, h + 1, z, "azalea_leaves[persistent=true]" if hash2(x, z, 22) < .93 else "flowering_azalea_leaves[persistent=true]")
# 山坡花草、灌木、大石头
for (x, z) in cand:
    h = NI[z - Z0, x - X0]
    if (x, z) in WC or (x, z) in TRAIL or (x, z) in TEA or (x, z) in SCRIPT: continue
    top = name(get(x, h, z))
    if top not in ("grass_block", "moss_block") or get(x, h + 1, z) != "air": continue
    q = R.random(); f = fbm(x, z, 131, 12)
    if q < .16: put(x, h + 1, z, "short_grass")
    elif q < .20: put(x, h + 1, z, "fern")
    elif f > .60 and q < .55: put(x, h + 1, z, "pink_petals[facing=%s,flower_amount=%d]" % (R.choice(["north", "south", "east", "west"]), R.randint(2, 4)))
    elif f < .36 and q < .40: put(x, h + 1, z, R.choice(["azure_bluet", "oxeye_daisy", "cornflower", "allium"]))
    elif q > .985 and (x, z) not in FIX: put(x, h + 1, z, "azalea" if q < .993 else "flowering_azalea")

# =====================================================================
# 三、建筑
# =====================================================================
TILE = "deepslate_tile"
def hip_roof(cx, cz, hw, hd, y, tip=None, up=True):
    """四面坡屋顶，四个角翘起来，角上挂灯笼。hw/hd 是檐口半宽。返回最高一层 y。"""
    a, b, yy, first = hw, hd, y, True
    while a >= 0 and b >= 0:
        for x in range(cx - a, cx + a + 1):
            for z in range(cz - b, cz + b + 1):
                ex, ez = abs(x - cx) == a, abs(z - cz) == b
                if not (ex or ez): continue
                if a == 0 or b == 0: put(x, yy, z, f"{TILE}_slab[type=bottom]" if not first else f"{TILE}s")
                elif ex and ez: put(x, yy, z, f"{TILE}s" if not first else f"{TILE}_slab[type=top]")
                elif ez: put(x, yy, z, f"{TILE}_stairs[facing={'south' if z < cz else 'north'}]")
                else: put(x, yy, z, f"{TILE}_stairs[facing={'east' if x < cx else 'west'}]")
        if first and up:
            for sx in (-1, 1):
                for sz in (-1, 1):
                    put(cx + sx * a, yy + 1, cz + sz * b, f"{TILE}_slab[type=bottom]")
                    put(cx + sx * a, yy - 1, cz + sz * b, "lantern[hanging=true]")
        a -= 1; b -= 1; yy += 1; first = False
    if tip: put(cx, yy, cz, tip)
    return yy
RED, WALL = "stripped_mangrove_log", "white_terracotta"
def fence(x, y, z, kind="dark_oak_fence"): put(x, y, z, kind)
def link_fences(cells, kind):
    s = set(cells)
    for (x, y, z) in cells:
        f = {k: str((x + a, y, z + b) in s).lower() for k, a, b in (("east", 1, 0), ("north", 0, -1), ("south", 0, 1), ("west", -1, 0))}
        put(x, y, z, f"{kind}[east={f['east']},north={f['north']},south={f['south']},west={f['west']}]")
def pavilion(cx, cz, y, hw=2, posts=4, roof=1, open_=()):
    """凉亭：y 是地板那一层。open_ 是哪几面留出入口。"""
    for x in range(cx - hw, cx + hw + 1):
        for z in range(cz - hw, cz + hw + 1):
            put(x, y, z, "spruce_planks")
            for yy in range(y + 1, y + posts + 1): put(x, yy, z, "air")
    for sx in (-1, 1):
        for sz in (-1, 1):
            for yy in range(y + 1, y + posts + 1): put(cx + sx * hw, yy, cz + sz * hw, RED)
    for i in range(-hw + 1, hw):
        for side, (x, z), f in (("north", (cx + i, cz - hw), "north"), ("south", (cx + i, cz + hw), "south"), ("west", (cx - hw, cz + i), "west"), ("east", (cx + hw, cz + i), "east")):
            put(x, y + posts, z, "stripped_dark_oak_log[axis=%s]" % ("x" if side in ("north", "south") else "z"))
            if side not in open_: put(x, y + 1, z, f"dark_oak_stairs[facing={f}]")
    top = hip_roof(cx, cz, hw + 1 + (roof > 1), hw + 1 + (roof > 1), y + posts + 1)
    put(cx, top - 1, cz, "gold_block"); put(cx, top, cz, "end_rod[facing=up]")
    put(cx, y + posts + 1, cz, "stripped_dark_oak_log[axis=x]"); put(cx, y + posts, cz, "lantern[hanging=true]")
def lamp(x, z, y=G, arm=(1, 0)):
    """新路灯：深色木杆挑出一根横木，下面挂灯笼。"""
    clear_flora(x, y + 1, z)
    dx, dz = arm
    for i in (1, 2, 3): put(x, y + i, z, "dark_oak_fence")
    link_fences([(x, y + 4, z), (x + dx, y + 4, z + dz)], "dark_oak_fence")
    put(x + dx, y + 3, z + dz, "lantern[hanging=true]"); used.add((x, z))

# 1. 望山塔（七层宝塔），东南山头
px, pz = PAG; y = 104
for x in range(px - 8, px + 9):
    for z in range(pz - 8, pz + 9):
        e = max(abs(x - px), abs(z - pz))
        if e == 8 and abs(abs(x - px) - abs(z - pz)) < 3: continue
        put(x, y, z, "stone_bricks" if e >= 7 else "polished_andesite" if e == 6 else "spruce_planks")
hws = [5, 5, 4, 4, 3, 3, 2]; yy = y + 1
for i, w in enumerate(hws):
    hh = 4 if i == 0 else 3
    for x in range(px - w, px + w + 1):
        for z in range(pz - w, pz + w + 1):
            ex, ez = abs(x - px) == w, abs(z - pz) == w
            for q in range(yy, yy + hh):
                if ex and ez or ((ex or ez) and (min(abs(x - px), abs(z - pz)) == 2 and w > 3)): b = RED
                elif ex or ez:
                    m = min(abs(x - px), abs(z - pz)) if not (ex and ez) else 9
                    if m <= 1 and i == 0 and q < yy + 3: b = "air"
                    elif m == 0 and q == yy + 1: b = "shroomlight" if i else "air"
                    elif m <= 1: b = "red_terracotta"
                    else: b = WALL
                else: b = "air"
                put(x, q, z, b)
            if not (ex or ez): put(x, yy + hh, z, "dark_oak_planks")
    q = yy + hh
    for e, hgt in ((w + 2, q), (w + 1, q)):
        for x in range(px - e, px + e + 1):
            for z in range(pz - e, pz + e + 1):
                ex, ez = abs(x - px) == e, abs(z - pz) == e
                if not (ex or ez): continue
                if ex and ez: put(x, hgt, z, f"{TILE}_slab[type=top]" if e == w + 2 else f"{TILE}s")
                elif e == w + 1: put(x, hgt, z, f"{TILE}s"); put(x, hgt + 1, z, f"{TILE}_stairs[facing=%s]" % (("south" if z < pz else "north") if ez else ("east" if x < px else "west")))
                else: put(x, hgt, z, f"{TILE}_stairs[facing=%s]" % (("south" if z < pz else "north") if ez else ("east" if x < px else "west")))
    for sx in (-1, 1):
        for sz in (-1, 1):
            put(px + sx * (w + 2), q + 1, pz + sz * (w + 2), f"{TILE}_slab[type=bottom]"); put(px + sx * (w + 1), q + 1, pz + sz * (w + 1), f"{TILE}s")
            put(px + sx * (w + 2), q - 1, pz + sz * (w + 2), "lantern[hanging=true]")
    for x in range(px - w, px + w + 1):
        for z in range(pz - w, pz + w + 1): put(x, q, z, "dark_oak_planks" if max(abs(x - px), abs(z - pz)) < w else "stripped_dark_oak_log[axis=x]")
    yy = q + 1
    if i + 1 < len(hws):
        for x in range(px - w, px + w + 1):
            for z in range(pz - w, pz + w + 1):
                e = max(abs(x - px), abs(z - pz))
                if e > hws[i + 1]: put(x, yy, z, f"{TILE}_slab[type=bottom]")
yy = hip_roof(px, pz, 2, 2, yy, up=False)
for q in range(4): put(px, yy + q, pz, "gold_block" if q % 2 == 0 else "waxed_cut_copper")
put(px, yy + 4, pz, "end_rod[facing=up]")
put(px, y + 4, pz, "lantern[hanging=true]")
for (a, b) in ((-3, -3), (3, -3), (-3, 3), (3, 3)): put(px + a, y + 1, pz + b, "potted_azalea_bush")

# 2. 山寺（西山腰）：坐西朝东，正对村子
tx, tz, ty0 = -113, 0, TY
for x in range(tx - 13, tx + 14):
    for z in range(tz - 12, tz + 13):
        if (x, z) in WC: continue
        for q in range(ty0 + 1, ty0 + 14): put(x, q, z, "air")
        e = max(abs(x - tx) - 13, abs(z - tz) - 12)
        put(x, ty0, z, "stone_bricks" if e == 0 else "spruce_planks" if abs(z - tz) <= 1 else "grass_block" if hash2(x // 3, z // 3, 14) < .45 else "packed_mud")
wall = []
for x in range(tx - 13, tx + 14):
    for z in range(tz - 12, tz + 13):
        if (abs(x - tx) == 13 or abs(z - tz) == 12) and not (x == tx + 13 and abs(z - tz) <= 2):
            put(x, ty0 + 1, z, "red_terracotta"); put(x, ty0 + 2, z, "red_terracotta"); put(x, ty0 + 3, z, f"{TILE}_slab[type=bottom]")
side = sorted(x for (x, z) in TRAIL if z == tz + 12 and abs(x - tx) < 13)       # 小路从南墙的侧门进来
print("侧门", side)
for x in side:
    for q in range(1, 5): put(x, ty0 + q, tz + 12, "air")
for x in (side[0] - 1, side[-1] + 1):
    for q in range(1, 4): put(x, ty0 + q, tz + 12, RED)
    put(x, ty0 + 4, tz + 12, "lantern")
def hall(cx, cz, hw, hd, y, h, door, two=False):
    for x in range(cx - hw - 1, cx + hw + 2):
        for z in range(cz - hd - 1, cz + hd + 2): put(x, y, z, "stone_bricks" if abs(x - cx) == hw + 1 or abs(z - cz) == hd + 1 else "dark_oak_planks")
    for x in range(cx - hw, cx + hw + 1):
        for z in range(cz - hd, cz + hd + 1):
            ex, ez = abs(x - cx) == hw, abs(z - cz) == hd
            for q in range(y + 1, y + h + 1):
                if not (ex or ez): put(x, q, z, "air"); continue
                post = ex and ez or (ex and abs(z - cz) % 3 == 2) or (ez and abs(x - cx) % 3 == 2)
                isdoor = {"east": ex and x > cx and abs(z - cz) <= 1, "south": ez and z > cz and abs(x - cx) <= 1, "north": ez and z < cz and abs(x - cx) <= 1}[door]
                if isdoor and q < y + 4: b = "air"
                elif post: b = RED
                elif q == y + h: b = "stripped_dark_oak_log[axis=%s]" % ("x" if ez else "z")
                elif q == y + 1: b = "stone_bricks"
                elif q == y + 3: b = "spruce_trapdoor[facing=%s,half=bottom,open=true]" % ("east" if ex and x > cx else "west" if ex else "south" if z > cz else "north")
                else: b = "red_terracotta"
                put(x, q, z, b)
    for x in range(cx - hw, cx + hw + 1):
        for z in range(cz - hd, cz + hd + 1): put(x, y + h + 1, z, "dark_oak_planks")
    if two:
        hip_low(cx, cz, hw + 2, hd + 2, y + h + 1)
        for x in range(cx - hw + 1, cx + hw):
            for z in range(cz - hd + 1, cz + hd):
                e = abs(x - cx) == hw - 1 or abs(z - cz) == hd - 1
                for q in (2, 3): put(x, y + h + q, z, ("red_terracotta" if (x + z) % 3 else RED) if e else "air")
                put(x, y + h + 4, z, "dark_oak_planks")
        return hip_roof(cx, cz, hw + 1, hd + 1, y + h + 4)
    return hip_roof(cx, cz, hw + 2, hd + 2, y + h + 1)
def hip_low(cx, cz, a, b, y):
    for k in range(3):
        for x in range(cx - a + k, cx + a - k + 1):
            for z in range(cz - b + k, cz + b - k + 1):
                ex, ez = abs(x - cx) == a - k, abs(z - cz) == b - k
                if not (ex or ez): continue
                yy = y + min(k, 1)
                if k == 2: put(x, y + 1, z, f"{TILE}s"); continue
                if ex and ez: put(x, yy, z, f"{TILE}s" if k else f"{TILE}_slab[type=top]")
                else: put(x, yy, z, f"{TILE}_stairs[facing=%s]" % (("south" if z < cz else "north") if ez else ("east" if x < cx else "west")))
    for sx in (-1, 1):
        for sz in (-1, 1): put(cx + sx * a, y + 1, cz + sz * b, f"{TILE}_slab[type=bottom]"); put(cx + sx * a, y - 1, cz + sz * b, "lantern[hanging=true]")
hall(tx - 5, tz, 4, 6, ty0, 5, "east", True)
for z in range(tz - 4, tz + 5, 2): put(tx - 8, ty0 + 1, z, "gold_block" if z == tz else "chiseled_stone_bricks"); put(tx - 8, ty0 + 2, z, "red_candle[candles=3,lit=true]")
put(tx - 5, ty0 + 5, tz, "lantern[hanging=true]")
for (dx, dz) in ((3, -8), (3, 8)):                      # 钟亭、鼓亭
    pavilion(tx + dx, tz + dz, ty0, 2, 4, open_=("south",) if dz < 0 else ("north",))
put(tx + 3, ty0 + 4, tz - 8, "bell[attachment=ceiling,facing=north]")
put(tx + 3, ty0 + 1, tz, "cauldron"); put(tx + 3, ty0, tz, "stone_bricks")
for dz in (-3, 3): put(tx + 5, ty0 + 1, tz + dz, "chiseled_stone_bricks"); put(tx + 5, ty0 + 2, tz + dz, "lantern")
for z in (tz - 3, tz + 3):                               # 山门
    for q in range(1, 6): put(tx + 13, ty0 + q, z, RED)
for z in range(tz - 2, tz + 3): put(tx + 13, ty0 + 5, z, "stripped_dark_oak_log[axis=z]"); put(tx + 13, ty0 + 4, z, "air")
for z in range(tz - 5, tz + 6):
    put(tx + 13, ty0 + 6, z, f"{TILE}s"); put(tx + 12, ty0 + 6, z, f"{TILE}_stairs[facing=east]"); put(tx + 14, ty0 + 6, z, f"{TILE}_stairs[facing=west]"); put(tx + 13, ty0 + 7, z, f"{TILE}_slab[type=bottom]")
for z in (tz - 5, tz + 5): put(tx + 13, ty0 + 7, z, f"{TILE}s"); put(tx + 13, ty0 + 8, z, f"{TILE}_slab[type=bottom]")
for z in (tz - 2, tz + 2): put(tx + 13, ty0 + 3, z, "lantern[hanging=true]") ; put(tx + 13, ty0 + 4, z, "stripped_dark_oak_log[axis=z]")
pine(tx + 8, ty0 + 1, tz - 7, 1.0); pine(tx + 8, ty0 + 1, tz + 7, 1.0)

# 3. 山腰三座凉亭 + 小路两边的矮灯
pavilion(PV1[0], PV1[1], PV1[2], open_=("south", "west")); pavilion(PV2[0], PV2[1], PV2[2], open_=("south", "east")); pavilion(PV3[0], PV3[1], PV3[2], open_=("north", "south", "west", "east"))
for L in (L1, L2):
    acc = 0; prev = L[0]
    for p in L:
        acc += math.hypot(p[0] - prev[0], p[1] - prev[1]); prev = p
        if acc < 11: continue
        r = math.hypot(p[0], p[1])
        for off in (-2.6, -3.4):
            x, z = round(p[0] * (r + off) / r), round(p[1] * (r + off) / r)
            if (x, z) in TRAIL or (x, z) in WC or d_(x, z) < 1 or (x, z) in FIX and (x, z) not in TRAIL: continue
            h = H2(x, z)
            if abs(h - p[2]) > 4: continue
            if name(get(x, h + 1, z)) in FLORA:
                put(x, h + 1, z, "spruce_fence"); put(x, h + 2, z, "spruce_fence"); put(x, h + 3, z, "lantern"); acc = 0; break
# 路上方留出 3 格净空
for (x, z), h in TRAIL.items():
    for q in range(h + 1, h + 4):
        b = name(get(x, q, z))
        if b.endswith("leaves") or b.endswith("_log") and b != RED or b in FLORA: put(x, q, z, "air")
deck()

# =====================================================================
# 四、村里
# =====================================================================
# 1. 路灯换新
for (x, z) in LAMPS:
    for q in (1, 2, 3): put(x, G + q, z, "air")
    if abs(x) == 5 and abs(z) == 5: arm = (-1 if x > 0 else 1, 0)
    elif abs(x) <= 3: arm = (-1 if x > 0 else 1, 0)
    else: arm = (0, -1)
    if near_holo[z - Z0, x + arm[0] - X0]: arm = (-arm[0], 0)                 # 别挑到悬浮字前面
    lamp(x, z, G, arm)
# 2. 老桃树：旧树整棵换掉，粗树干，树冠撑开，下面挂灯笼
for x in range(-9, 10):
    for z in range(-9, 10):
        for q in range(G + 1, G + 20):
            if name(get(x, q, z)) in ("cherry_log", "cherry_leaves"): put(x, q, z, "air")
for (dx, dz) in ((0, 0), (1, 0), (0, 1), (1, 1)):
    for q in range(1, 8): put(dx, G + q, dz, "cherry_log")
for (dx, dz) in ((-1, 0), (2, 1), (0, 2), (1, -1), (-1, 1), (2, 0)): put(dx, G + 1, dz, "cherry_wood")
for i in range(7):
    a = i * 6.283 / 7 + .3; n = 5 + i % 3
    ex, ey, ez = branch(.5, G + 6 + i % 2, .5, math.cos(a) * .92, .42, math.sin(a) * .92, n, "cherry")
    blob(ex, ey + 1, ez, 3.3, 1.7, "cherry", i)
blob(.5, G + 11, .5, 4.6, 2.6, "cherry", 50)
for (x, z) in ((-4, -2), (4, 3), (-3, 4), (4, -3), (0, 5), (-5, 1)):
    q = G + 12
    while q > G + 4 and not (name(get(x, q, z)).endswith("leaves") and get(x, q - 1, z) == "air"): q -= 1
    if q > G + 6: put(x, q - 1, z, "iron_chain"); put(x, q - 2, z, "lantern[hanging=true]")
for x in range(-3, 5):                                                    # 树下花坛
    for z in range(-3, 5):
        e = math.hypot(x - .5, z - .5)
        if e < 3.3:
            put(x, G, z, "moss_block")
            if get(x, G + 1, z) == "air": put(x, G + 1, z, R.choice(["pink_petals[facing=north,flower_amount=4]", "pink_petals[facing=east,flower_amount=3]", "pink_tulip", "azure_bluet", "short_grass"]))
# 3. 给路镶花边
paths = [(x, z) for z in range(-90, 90) for x in range(-90, 90) if get(x, G, z) in ("dirt_path", "coarse_dirt", "gravel")]
pset = set(paths)
def roadcell(x, z):
    if natural(x, z) or (flora(x, z) and not prot[z - Z0, x - X0] and (x, z) not in used and name(get(x, G, z)) in ("grass_block", "moss_block")):
        put(x, G + 1, z, "air"); q = hash2(x, z, 31)
        put(x, G, z, "dirt_path" if q < .8 else "packed_mud" if q < .92 else "coarse_dirt"); used.add((x, z)); pset.add((x, z))
def road(pts, w=1.3):
    for (a, b), (c, d) in zip(pts, pts[1:]):
        n = int(max(abs(c - a), abs(d - b)) * 2) + 1
        for i in range(n + 1):
            x, z = a + (c - a) * i / n, b + (d - b) * i / n
            for q in range(round(x) - 2, round(x) + 3):
                for s in range(round(z) - 2, round(z) + 3):
                    if math.hypot(q - x, s - z) <= w:
                        if name(get(q, G + 1, s)) == "bamboo":
                            for k in range(G + 1, G + 14):
                                if name(get(q, k, s)) == "bamboo": put(q, k, s, "air")
                        roadcell(q, s)
road([(0, 61), (0, 74), (2, 82), (0, 91)])                                # 演武场 → 上山路口（去山寺）
road([(1, 72), (22, 66), (42, 58), (58, 44), (76, 42), (84, 30), (86, 25)])  # → 东南上山路口（去宝塔）
road([(-51, 0), (-58, 1), (-65, 0), (-70, 0)])                            # 村塾 → 竹林茶亭
for (x, z) in sorted(pset):
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1)):
        q = (x + dx, z + dz)
        if q in pset or not natural(*q) or near_holo[q[1] - Z0, q[0] - X0]: continue
        c = hash2(*q, 41)
        if c < .60: put(q[0], G + 1, q[1], "pink_petals[facing=%s,flower_amount=%d]" % (("north", "south", "east", "west")[int(c * 1000) % 4], 2 + int(c * 100) % 3))
        elif c < .72: put(q[0], G + 1, q[1], "azure_bluet")
        elif c < .79: put(q[0], G + 1, q[1], "pink_tulip")
        used.add(q)
# 4. 竹林茶亭
if all(not prot[z - Z0, x - X0] for x in range(-76, -69) for z in range(-3, 4)):
    for x in range(-77, -68):
        for z in range(-4, 5):
            if d_(x, z) < 0:
                for q in range(G + 1, G + 14): put(x, q, z, "air")
    pavilion(-73, 0, G, 2, 4, open_=("east",)); used |= {(x, z) for x in range(-76, -69) for z in range(-3, 4)}
    put(-73, G + 1, 0, "spruce_fence"); put(-73, G + 2, 0, "spruce_pressure_plate")
for z in range(-20, 21):
    for x in range(-88, -52):
        if d_(x, z) < 0 and natural(x, z) and hash2(x, z, 78) < .16 and not any((x + i, z + j) in pset for i in (-1, 0, 1) for j in (-1, 0, 1)):
            put(x, G, z, "podzol"); bamboo(x, G + 1, z, R.randint(6, 11)); used.add((x, z))
# 5. 溪流：两条瀑布流进湖和池塘
def brook(pts):
    out = []
    for (a, b), (c, d) in zip(pts, pts[1:]):
        n = int(max(abs(c - a), abs(d - b)) * 2) + 1
        for i in range(n + 1):
            x, z = a + (c - a) * i / n, b + (d - b) * i / n
            for q in (round(x), round(x) + 1):
                for s in (round(z), round(z) + 1):
                    if get(q, G, s) == "water" or (q, s) in pset and name(get(q, G + 1, s)) != "air": continue
                    if prot[s - Z0, q - X0] or name(get(q, G + 1, s)) not in FLORA and not name(get(q, G + 1, s)).startswith("bamboo"): continue
                    for k in range(G + 1, G + 14):
                        if name(get(q, k, s)) == "bamboo": put(q, k, s, "air")
                    put(q, G + 1, s, "air"); put(q, G, s, "water"); put(q, G - 1, s, "gravel" if hash2(q, s, 1) < .6 else "clay"); used.add((q, s)); out.append((q, s))
    return out
B = brook([(-89, 34), (-82, 35), (-74, 38), (-66, 42), (-59, 45)]) + brook([(60, -71), (59, -64), (56, -54), (49, -50), (42, -47)])
banks = {(x, z) for z in range(-86, 86) for x in range(-90, 90) if get(x, G, z) == "water" and math.hypot(x, z) < 95}
for (x, z) in sorted(banks):
    for dx in (-2, -1, 0, 1, 2):
        for dz in (-2, -1, 0, 1, 2):
            q = (x + dx, z + dz)
            if q in banks or q in used or not natural(*q): continue
            c = hash2(*q, 51); one = abs(dx) + abs(dz) == 1
            if one and c < .16: put(q[0], G, q[1], "mossy_cobblestone")
            elif one and c < .40: put(q[0], G, q[1], "moss_block")
            elif c > .90: put(q[0], G + 1, q[1], "fern")
            elif c > .84: put(q[0], G + 1, q[1], "lily_of_the_valley")
            elif c > .81: put(q[0], G + 1, q[1], "firefly_bush")
# 6. 荷塘水榭（钓鱼的地方留在南岸和西岸）
wx, wz = 38, -48
if all(get(x, G, z) == "water" for x in range(wx - 2, wx + 3) for z in range(wz - 2, wz + 3)):
    for sx in (-1, 1):
        for sz in (-1, 1):
            for q in (G - 1, G): put(wx + sx * 2, q, wz + sz * 2, "spruce_log")
    pavilion(wx, wz, G + 1, 2, 4, open_=("south",))
    cells = [(wx, wz + 3), (wx, wz + 4), (wx + 1, wz + 4), (wx + 1, wz + 5), (wx + 1, wz + 6), (wx, wz + 6), (wx, wz + 7), (wx, wz + 8), (wx, wz + 9), (wx, wz + 10), (wx, wz + 11)]
    for i, (x, z) in enumerate(cells):
        for k in (0, 1):
            if get(x + k, G, z) == "water" or i < 9 and get(x + k, G + 1, z) in ("air",) and name(get(x + k, G, z)) in ("sand", "gravel", "mud"):
                put(x + k, G + 1, z, "spruce_slab[type=bottom]" if i else "spruce_slab[type=top]")
for (x, z) in sorted(banks):
    c = hash2(x, z, 61); pond = math.hypot(x - 34, z + 45) < 9.5; lake = math.hypot(x + 46, z - 46) < 14.5
    dock = abs(x + z) < 7 and lake                                      # 码头和船旁边不放荷叶
    if (pond or lake) and not dock and get(x, G + 1, z) == "air" and get(x, G, z) == "water":
        if vnoise(x, z, 5, 62) > (.60 if pond else .74) and c < .6: put(x, G + 1, z, "lily_pad")
# 7. 水边柳树
for (x, z) in ((24, -52), (44, -38), (46, -52), (-62, 40), (-58, 57), (-33, 52), (-46, 62), (-52, 31)):
    best = [(a, b) for a in range(x - 4, x + 5) for b in range(z - 4, z + 5) if natural(a, b, 1) and not near_holo[b - Z0, a - X0] and d_(a, b) < -3]
    best.sort(key=lambda q: math.hypot(q[0] - x, q[1] - z))
    if best: willow(best[0][0], G + 1, best[0][1]); used.add(best[0])
# 8. 炊烟：村屋屋脊加烟囱，营火冒烟
HOUSES = [(-66, -34, -58, -26), (-48, -50, -40, -43), (-70, 20, -62, 28), (-26, 40, -18, 47), (8, 44, 16, 51), (24, 46, 32, 53), (62, -50, 70, -43),
          (44, -64, 52, -57), (66, 46, 73, 53)]
for (a, b, c, d) in HOUSES:
    x, z = a + 2, (b + d) // 2 + 2
    q = G + 14
    while q > G + 3 and not name(get(x, q, z)).startswith("deepslate_tile"): q -= 1
    if q <= G + 3: continue
    for k in (0, 1, 2): put(x, q + k, z, "bricks")
    put(x, q + 3, z, "campfire[facing=north,lit=true]")
    # 院子：柴堆、干草、花盆、菜坛子
    yard = [(x2, z2) for x2 in range(a - 4, c + 5) for z2 in range(b - 4, d + 5) if natural(x2, z2) and (x2, z2) not in pset]
    R.shuffle(yard)
    items = ["hay_block", "pumpkin", "composter", "spruce_log[axis=x]", "melon", "flowering_azalea", "hay_block[axis=x]", "bee_nest[facing=south]"]
    for (x2, z2), it in zip(yard, items):
        put(x2, G + 1, z2, it); used.add((x2, z2))
        if it.startswith("spruce_log"): put(x2, G + 2, z2, "spruce_log[axis=x]") if R.random() < .5 else None
# 9. 谷边过渡：灌木、石头、几棵大树
ring = [(x, z) for z in range(-90, 91) for x in range(-90, 91) if -7 < d_(x, z) < -1]
R.shuffle(ring)
for (x, z) in ring:
    if not natural(x, z) or near_holo[z - Z0, x - X0] or in_cave(x, z): continue
    c = R.random()
    if c < .012 and natural(x, z, 2):
        for dx in (0, 1):
            for dz in (0, 1):
                for k in range(1, 2 + (dx + dz) % 2): put(x + dx, G + k, z + dz, R.choice(["mossy_cobblestone", "stone", "andesite"])); used.add((x + dx, z + dz))
    elif c < .05: blob(x, G + 1, z, 1.5, 1.0, R.choice(["azalea", "flowering_azalea", "azalea"]), int(c * 1e5)); used.add((x, z))
    elif c < .058 and natural(x, z, 2) and far(x, z, 6) and d_(x, z) < -3:
        spots.append((x, z)); used.add((x, z)); round_tree(x, G + 1, z, R.uniform(1, 1.4), "cherry", "cherry")
# 10. 草地：成片的花，不是一颗一颗撒胡椒面
for z in range(-88, 89):
    for x in range(-88, 89):
        if d_(x, z) > -1 or not natural(x, z) or near_holo[z - Z0, x - X0]: continue
        f = vnoise(x, z, 9, 141); c = hash2(x, z, 142)
        if f > .70 and c < .5: put(x, G + 1, z, ["cornflower", "allium", "oxeye_daisy", "pink_tulip"][int(vnoise(x, z, 25, 143) * 3.99)])
        elif f < .24 and c < .55: put(x, G + 1, z, "pink_petals[facing=%s,flower_amount=%d]" % (("north", "south", "east", "west")[int(c * 97) % 4], 1 + int(c * 1000) % 4))
# 11. 山洞口：垂下来的藤蔓和杜鹃，走出来先穿过一道花门
for x in range(-5, 7):
    for z in (-86, -85, -84, -83):
        for q in range(76, 66, -1):
            if name(get(x, q, z)) in ("grass_block", "moss_block", "stone", "dirt", "mossy_cobblestone", "andesite", "tuff") and get(x, q - 1, z) == "air" and hash2(x, z, 71) < .45:
                for k in range(1, 2 + int(hash2(x, z, 72) * 2)):
                    if get(x, q - k, z) == "air" and q - k > G + 3: put(x, q - k, z, "cave_vines_plant[berries=true]" if k == 1 and get(x, q - 2, z) == "air" and hash2(x, z, 72) >= .5 else "cave_vines[berries=true]")
                break
if natural(-3, -70) or get(-3, G, -70) == "grass_block":
    for x in (-3, 3):
        for k in (1, 2, 3, 4, 5):
            put(x, G + k, -70, "stripped_cherry_log")
        clear = [(x + i, z) for i in (-1, 1) for z in (-70,)]
    for x in range(-4, 5): put(x, G + 6, -70, "stripped_cherry_log[axis=x]")
    for x in range(-4, 5):
        for dz in (-1, 0, 1):
            if hash2(x, dz, 73) < .8: leaf(x, G + 7, -70 + dz, "cherry")
            if dz and hash2(x, dz, 74) < .5: leaf(x, G + 6, -70 + dz, "cherry")
            if dz and hash2(x, dz, 75) < .2: leaf(x, G + 5, -70 + dz, "cherry")
    for x in (-2, 2): put(x, G + 5, -70, "lantern[hanging=true]")

# ---------- 输出 ----------
diff = W.a != OLD
import collections
bad = collections.Counter()
for y, z, x in np.argwhere(diff):
    if built[z, x]: bad[(name(W.pal[OLD[y, z, x]]), name(W.pal[W.a[y, z, x]]))] += 1
print("原有建筑格子里的改动", dict(bad))
print("改动方块", int(diff.sum()), "山上的树", nt, "路灯", len(LAMPS), "凉亭", PV1, PV2, PV3)
ys, zs, xs = np.nonzero(diff)
np.savez_compressed(OUT / "diff.npz", x=xs + X0, y=ys + Y0, z=zs + Z0, old=OLD[diff], new=W.a[diff], pal=np.array(W.pal))
pickle.dump(TRAIL, open(OUT / "trail.pkl", "wb"))
pickle.dump(W, open(OUT / "after.pkl", "wb"))

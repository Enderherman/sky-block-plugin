"""桃源食肆（共建第一期）图纸。局部坐标 u 向右、v 向里、y 向上；front 指门朝哪边。
stages() 返回每一截「盖到这一步时」的样子，逐截只会往上加。"""
DIRS = ["north", "east", "south", "west"]


class Local:
    def __init__(s, ox, oy, oz, front):
        s.o = (ox, oy, oz); s.r = {"north": 0, "east": 1, "south": 2, "west": 3}[front]; s.b = {}
    # front=north：u→东、v→南（门朝北，站在门口往里走是向南）
    def pos(s, u, y, v):
        for _ in range(s.r): u, v = -v, u
        return s.o[0] + u, s.o[1] + y, s.o[2] + v
    def turn(s, d): return DIRS[(DIRS.index(d) + s.r) % 4] if d in DIRS else d
    def put(s, u, y, v, b, over=True):
        n, _, p = b.partition("[")
        if p:
            q = dict(x.split("=") for x in p[:-1].split(","))
            if "facing" in q: q["facing"] = s.turn(q["facing"])
            if "axis" in q and q["axis"] != "y" and s.r % 2: q["axis"] = "z" if q["axis"] == "x" else "x"
            q = {(s.turn(k) if k in DIRS else k): x for k, x in q.items()}
            b = n + "[" + ",".join(f"{k}={x}" for k, x in sorted(q.items())) + "]"
        k = s.pos(u, y, v)
        if over or k not in s.b: s.b[k] = b


STAIR = lambda m, f, h="bottom", sh="straight": f"{m}[facing={f},half={h},shape={sh},waterlogged=false]"
SLAB = lambda m, t="bottom": f"{m}[type={t},waterlogged=false]"
LOG = lambda m, a="y": f"{m}[axis={a}]"
RED, DARK, TILE = "stripped_mangrove_log", "stripped_dark_oak_log", "deepslate_tile"
LANT = "lantern[hanging=true,waterlogged=false]"
TRAP = lambda f, m="spruce_trapdoor": f"{m}[facing={f},half=bottom,open=true,powered=false,waterlogged=false]"
W, D = 20, 13          # u 0..20，v 0..13（v 0~2 是前廊，墙从 v=3 开始）
COL = [0, 4, 8, 12, 16, 20]


def eave(L, u0, u1, v0, v1, y, rings):
    """一圈往里收的瓦檐：rings 圈，最外圈在 y，每往里一圈高一格；四角翘起来。"""
    for i in range(rings):
        a, b, c, d, h = u0 + i, u1 - i, v0 + i, v1 - i, y + i
        for u in range(a, b + 1):
            L.put(u, h, c, STAIR(TILE + "_stairs", "south", sh="outer_left" if u == b else "outer_right" if u == a else "straight"))
            L.put(u, h, d, STAIR(TILE + "_stairs", "north", sh="outer_right" if u == b else "outer_left" if u == a else "straight"))
        for v in range(c + 1, d):
            L.put(a, h, v, STAIR(TILE + "_stairs", "east"))
            L.put(b, h, v, STAIR(TILE + "_stairs", "west"))
        if i:
            for u in range(a, b + 1):
                for v in (c, d): L.put(u, h - 1, v, "dark_oak_planks", False)
            for v in range(c, d + 1):
                for u in (a, b): L.put(u, h - 1, v, "dark_oak_planks", False)
    for u, su in ((u0, -1), (u1, 1)):
        for v, sv in ((v0, -1), (v1, 1)):
            L.put(u, y, v, SLAB(TILE + "_slab", "double"))
            L.put(u, y + 1, v, SLAB(TILE + "_slab"))
            L.put(u + su, y + 1, v + sv, SLAB(TILE + "_slab"))
            L.put(u, y - 1, v, LANT)


def stages(ox, oy, oz, front, ground):
    """ground(x,z)：把这一格清空地面植物、换成空地；由调用方负责。"""
    L = Local(ox, oy, oz, front); out = []
    snap = lambda: out.append(dict(L.b))
    # ---- 0 工地：石灰线、木桩、脚手架、材料堆 ----
    for u in range(-3, W + 4):
        for v in range(-5, D + 4):
            L.put(u, 0, v, "coarse_dirt" if (u * 7 + v * 13) % 5 else "gravel")
    for u in range(-3, W + 4, 1):
        for v in (-5, D + 3):
            if not (v == -5 and 7 <= u <= 13): L.put(u, 1, v, f"dark_oak_fence[east={'true' if u < W + 3 and not (v == -5 and u == 6) else 'false'},north=false,south=false,waterlogged=false,west={'true' if u > -3 and not (v == -5 and u == 14) else 'false'}]")
    for v in range(-4, D + 3):
        for u in (-3, W + 3): L.put(u, 1, v, "dark_oak_fence[east=false,north=true,south=true,waterlogged=false,west=false]")
    piles = [((1, 9), "stone_bricks"), ((2, 9), "stone_bricks"), ((1, 10), "stone_bricks"), ((17, 9), LOG("dark_oak_log", "x")), ((18, 9), LOG("dark_oak_log", "x")), ((18, 10), LOG("dark_oak_log", "x")), ((17, 3), "deepslate_tiles"), ((18, 3), "deepslate_tiles")]
    for (u, v), b in piles: L.put(u, 1, v, b)
    L.put(1, 2, 9, "stone_bricks"); L.put(18, 2, 9, LOG("dark_oak_log", "x")); L.put(3, 1, 3, "crafting_table"); L.put(4, 1, 3, "stonecutter[facing=north]")
    site = set(L.b); snap()
    # ---- 1 台基 ----
    for k in [k for k in L.b if k[1] == oy + 1]: del L.b[k]
    air = [k for k in site if k[1] > oy]
    for k in air: L.b[k] = "air"
    for u in range(-3, W + 4):
        for v in range(-5, D + 4): L.put(u, 0, v, "grass_block[snowy=false]")
    for u in range(-1, W + 2):
        for v in range(-1, D + 2):
            edge = u in (-1, W + 1) or v in (-1, D + 1)
            L.put(u, 0, v, "stone_bricks"); L.put(u, 1, v, "polished_andesite" if edge else "stone_bricks" if v < 3 else "spruce_planks")
    for u in range(8, 13):
        L.put(u, 1, -2, STAIR("stone_brick_stairs", "south"))
        for v in (-3, -4, -5): L.put(u, 0, v, "stone_bricks" if (u + v) % 3 else "polished_andesite")
    for u in (7, 13): L.put(u, 1, -2, "stone_brick_wall[east=none,north=none,south=low,up=true,waterlogged=false,west=none]"); L.put(u, 2, -2, "lantern[hanging=false,waterlogged=false]")
    snap()
    # ---- 2 一层：红柱、白墙、花窗 ----
    for u in COL:
        for y in range(2, 6): L.put(u, y, 0, LOG(RED))
        L.put(u, 2, 0, "polished_blackstone")
    for u in range(0, W + 1): L.put(u, 6, 0, LOG(DARK, "x"))
    for v in (3, 13):
        for u in range(0, W + 1):
            for y in range(2, 6):
                door = v == 3 and 9 <= u <= 11
                if u in COL: b = LOG(RED)
                elif door: b = None if y < 5 else "dark_oak_planks"
                elif y in (3, 4) and u % 4 in (1, 2, 3): b = TRAP("north" if v == 3 else "south") if u % 4 == 2 or v == 3 else "white_terracotta"
                else: b = "stone_bricks" if y == 2 else "white_terracotta"
                if b: L.put(u, y, v, b)
            L.put(u, 6, v, LOG(DARK, "x"))
    for u in (0, 20):
        for v in range(1, 13):
            if v < 3: L.put(u, 6, v, LOG(DARK, "z")); continue
            for y in range(2, 6):
                b = LOG(RED) if v in (3, 8, 13) else "stone_bricks" if y == 2 else TRAP("west" if u == 0 else "east") if y in (3, 4) and v in (5, 6, 10, 11) else "white_terracotta"
                L.put(u, y, v, b)
            L.put(u, 6, v, LOG(DARK, "z"))
    for u in COL[1:-1]:
        for v in (1, 2): L.put(u, 6, v, LOG(DARK, "z"))
    for u in COL:                                     # 雀替
        if u > 0: L.put(u - 1, 5, 0, STAIR("dark_oak_stairs", "east", "top"))
        if u < W: L.put(u + 1, 5, 0, STAIR("dark_oak_stairs", "west", "top"))
    snap()
    # ---- 3 一层瓦檐和二层楼板、二层柱 ----
    for u in range(1, W):
        for v in range(4, 13): L.put(u, 6, v, "dark_oak_planks")
    eave(L, -2, W + 2, -2, D + 2, 6, 4)
    for u in range(1, W):
        for v in range(1, 3): L.put(u, 6, v, "dark_oak_planks", False)
    U0, U1, V0, V1 = 2, 18, 2, 11
    for u in (2, 6, 10, 14, 18):
        for v in (V0, V1):
            for y in range(8, 14): L.put(u, y, v, LOG(RED))
    for v in (5, 8):
        for u in (U0, U1):
            for y in range(8, 14): L.put(u, y, v, LOG(RED))
    for u in range(U0, U1 + 1):
        for v in range(V0, V1 + 1):
            if (u, v) in [(x, z) for x in range(12, 18) for z in (10,)]: continue
            L.put(u, 9, v, "dark_oak_planks") if (u in (U0, U1) or v in (V0, V1)) and (u not in (2, 6, 10, 14, 18) or v not in (V0, V1)) and not (u in (U0, U1) and v in (5, 8)) else None
    snap()
    # ---- 4 二层花窗和大屋顶 ----
    for u in range(U0, U1 + 1):
        for v in (V0, V1):
            if u in (2, 6, 10, 14, 18): continue
            f = "north" if v == V0 else "south"
            for y in range(10, 13): L.put(u, y, v, TRAP(f, "mangrove_trapdoor") if u % 4 == 0 or y == 11 else "white_terracotta" if y == 12 else TRAP(f, "mangrove_trapdoor"))
    for v in range(V0, V1 + 1):
        for u in (U0, U1):
            if v in (V0, 5, 8, V1): continue
            for y in range(10, 13): L.put(u, y, v, "white_terracotta" if y != 11 else TRAP("west" if u == U0 else "east", "mangrove_trapdoor"))
    for u in range(U0, U1 + 1):
        for v in (V0, V1): L.put(u, 13, v, LOG(DARK, "x"))
    for v in range(V0 + 1, V1):
        for u in (U0, U1): L.put(u, 13, v, LOG(DARK, "z"))
    eave(L, U0 - 2, U1 + 2, V0 - 2, V1 + 2, 13, 3)
    # 歇山：两坡接着往上收到正脊，两头是山墙
    a, b = U0 + 1, U1 - 1; lo, hi, y = V0 + 1, V1 - 1, 16
    while lo < hi:
        for u in range(a - 1, b + 2):
            L.put(u, y, lo, STAIR(TILE + "_stairs", "south")); L.put(u, y, hi, STAIR(TILE + "_stairs", "north"))
            L.put(u, y - 1, lo, "dark_oak_planks", False); L.put(u, y - 1, hi, "dark_oak_planks", False)
        for v in range(lo + 1, hi):
            for u in (a, b): L.put(u, y, v, "white_terracotta" if y == 16 else "dark_oak_planks")
        lo += 1; hi -= 1; y += 1
    for u in range(a - 1, b + 2):
        for v in (lo - 1, hi + 1): L.put(u, y, v, SLAB(TILE + "_slab"))
    for u in (a - 2, b + 2):
        for v in (lo - 1, hi + 1): L.put(u, y, v, SLAB(TILE + "_slab", "top"))
    for u in (a - 1, b + 1): L.put(u, y + 1, lo - 1, "deepslate_tile_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]", True); L.put(u, y + 1, hi + 1, "deepslate_tile_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]")
    snap()
    # ---- 5 里外陈设 ----
    for v in range(4, 13):                              # 左边是厨房，柜台隔开
        L.put(6, 2, v, "spruce_planks" if v not in (4, 5) else "air")
        if v > 5: L.put(6, 3, v, SLAB("dark_oak_slab"))
    kit = {4: "barrel[facing=up,open=false]", 5: "smoker[facing=east,lit=true]", 6: "furnace[facing=east,lit=false]", 7: "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]", 8: "smoker[facing=east,lit=true]", 9: "water_cauldron[level=3]", 10: "crafting_table", 11: "barrel[facing=up,open=false]", 12: "composter[level=5]"}
    for v, x in kit.items(): L.put(1, 2, v, x)
    for v in (5, 6, 8, 10): L.put(1, 4, v, STAIR("bricks".replace("bricks", "brick_stairs"), "west", "top"))
    for u in (2, 3, 4): L.put(u, 2, 12, "barrel[facing=up,open=false]"); L.put(u, 3, 12, ["potted_red_tulip", "cake[bites=0]", "potted_bamboo"][u - 2])
    for u, v in ((9, 6), (9, 10), (14, 6)):             # 一楼桌椅
        L.put(u, 2, v, "dark_oak_fence[east=false,north=false,south=false,waterlogged=false,west=false]"); L.put(u, 3, v, "red_carpet")
        L.put(u - 1, 2, v, STAIR("spruce_stairs", "west")); L.put(u + 1, 2, v, STAIR("spruce_stairs", "east"))
    for i in range(5):                                  # 靠后墙的楼梯
        L.put(13 + i, 2 + i, 12, STAIR("spruce_stairs", "east"))
        for y in range(2, 2 + i): L.put(13 + i, y, 12, "spruce_planks")
    for u in range(12, 17):
        for y in (6,): L.put(u, y, 12, "air") if u < 17 else None
    for u, v in ((5, 6), (9, 6), (13, 6)):
        L.put(u, 7, v, "dark_oak_fence[east=false,north=false,south=false,waterlogged=false,west=false]"); L.put(u, 8, v, "red_carpet")
        L.put(u - 1, 7, v, STAIR("spruce_stairs", "west")); L.put(u + 1, 7, v, STAIR("spruce_stairs", "east"))
    for u, v in ((4, 9), (9, 8), (14, 9), (17, 6)): L.put(u, 5, v, LANT)
    for u in (6, 10, 14):
        L.put(u, 13, 6, "dark_oak_planks"); L.put(u, 12, 6, LANT)
    for u in (2, 6, 14, 18): L.put(u, 5, 1, "air"); L.put(u, 6, 1, "dark_oak_planks", False); L.put(u, 5, 1, LANT)
    for u, b in ((1, "potted_cherry_sapling"), (19, "potted_cherry_sapling"), (5, "potted_bamboo"), (15, "potted_bamboo")): L.put(u, 2, 1, b)
    for u, v, b in ((-2, -3, "pink_petals[facing=north,flower_amount=4]"), (0, -3, "peony"), (3, -3, "azalea"), (5, -4, "pink_petals[facing=east,flower_amount=3]"), (16, -3, "azalea"), (18, -4, "pink_petals[facing=west,flower_amount=4]"), (22, -3, "flowering_azalea"), (-3, 5, "flowering_azalea"), (-3, 9, "azalea"), (23, 4, "azalea"), (23, 10, "flowering_azalea")):
        if b == "peony": continue
        L.put(u, 1, v, b)
    for u in (9, 10, 11): L.put(u, 6, -1, "air", False)
    snap()
    return out, L


if __name__ == "__main__":
    s, _ = stages(0, 64, 0, "north", None); print([len(x) for x in s])

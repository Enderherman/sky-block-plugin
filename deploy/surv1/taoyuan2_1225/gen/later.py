"""酒坊、渔港码头、珍宝阁、温泉的图纸。画法和食肆同一套（见 shisi.py），每座返回逐截累加的样子和几个点位。"""
from shisi import Local, STAIR, SLAB, LOG, RED, DARK, TILE, LANT, TRAP, eave
FENCE = lambda m="dark_oak", **k: f"{m}_fence[" + ",".join(f"{d}={'true' if k.get(d) else 'false'}" for d in ("east", "north", "south")) + f",waterlogged=false,west={'true' if k.get('west') else 'false'}]"
BARREL = "barrel[facing=up,open=false]"
GLAMP = "lantern[hanging=false,waterlogged=false]"
CAMP = "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]"
SMOKE = "campfire[facing=north,lit=true,signal_fire=true,waterlogged=false]"


def site(L, W, D, out, front=5, gap=(7, 13), base=True, stuff=("stone_bricks", LOG("dark_oak_log", "x"), "deepslate_tiles")):
    """第 0 截工地，再把工地收掉铺台基（第 1 截）。"""
    c = W // 2
    for u in range(-3, W + 4):
        for v in range(-front, D + 4): L.put(u, 0, v, "coarse_dirt" if (u * 7 + v * 13) % 5 else "gravel")
    door = range(c - 3, c + 4)
    for u in range(-3, W + 4):
        for v in (-front, D + 3):
            if v == -front and u in door: continue
            e = u < W + 3 and not (v == -front and u + 1 in door); w = u > -3 and not (v == -front and u - 1 in door)
            L.put(u, 1, v, FENCE(east=e, west=w, south=v < 0 and u in (-3, W + 3), north=v > 0 and u in (-3, W + 3)))
    for v in range(-front + 1, D + 3):
        for u in (-3, W + 3): L.put(u, 1, v, FENCE(north=True, south=True))
    for i, b in enumerate(stuff):
        u = 1 + i * (W - 3) // max(1, len(stuff) - 1)
        for p in ((u, 1, 5), (u + 1, 1, 5), (u, 1, 6), (u, 2, 5)): L.put(*p, b)
    L.put(c, 1, 3, "crafting_table"); L.put(c + 1, 1, 3, "stonecutter[facing=north]")
    out.append(dict(L.b))
    for k in list(L.b):
        if k[1] > L.o[1]: L.b[k] = "air"
    for u in range(-3, W + 4):
        for v in range(-front, D + 4): L.put(u, 0, v, "grass_block[snowy=false]")
    if base:
        for u in range(-1, W + 2):
            for v in range(-1, D + 2):
                edge = u in (-1, W + 1) or v in (-1, D + 1)
                L.put(u, 0, v, "stone_bricks"); L.put(u, 1, v, "polished_andesite" if edge else "spruce_planks")
        for u in range(c - 2, c + 3):
            L.put(u, 1, -2, STAIR("stone_brick_stairs", "south"))
            for v in range(-front, -2): L.put(u, 0, v, "stone_bricks" if (u + v) % 3 else "polished_andesite")
        for u in (c - 3, c + 3):
            L.put(u, 1, -2, "stone_brick_wall[east=none,north=none,south=low,up=true,waterlogged=false,west=none]"); L.put(u, 2, -2, GLAMP)
        out.append(dict(L.b))


def room(L, u0, u1, v0, v1, y0, y1, door=None, wall="white_terracotta", trap="spruce_trapdoor", open_sides=()):
    """一层：四角和每隔 4 格一根红柱，中间墙和花窗，顶上一圈梁在 y1。open_sides 里的面不砌墙。"""
    def cell(u, v, face, i, n):
        side = {"n": "north", "s": "south", "w": "west", "e": "east"}[face]
        if i % 4 == 0 or i == n:
            for y in range(y0, y1): L.put(u, y, v, LOG(RED))
        elif face in open_sides:
            L.put(u, y1 - 1, v, STAIR("dark_oak_stairs", {"n": "east", "s": "east", "w": "south", "e": "south"}[face] if i % 4 == 3 else {"n": "west", "s": "west", "w": "north", "e": "north"}[face], "top")) if i % 4 != 2 else None
        elif door and face == "n" and abs(u - door) <= 1:
            L.put(u, y1 - 1, v, "dark_oak_planks")
        else:
            for y in range(y0, y1): L.put(u, y, v, "stone_bricks" if y == y0 and y0 < 3 else TRAP(side, trap) if i % 4 == 2 and y < y1 - 1 or y == y1 - 2 and y1 - y0 > 3 else wall)
    for u in range(u0, u1 + 1):
        cell(u, v0, "n", u - u0, u1 - u0); cell(u, v1, "s", u - u0, u1 - u0)
        for v in (v0, v1): L.put(u, y1, v, LOG(DARK, "x"))
    for v in range(v0 + 1, v1):
        cell(u0, v, "w", v - v0, v1 - v0); cell(u1, v, "e", v - v0, v1 - v0)
        for u in (u0, u1): L.put(u, y1, v, LOG(DARK, "z"))


def gable(L, U0, U1, V0, V1, y):
    """歇山顶的上半截：两坡收到正脊，两头山墙。"""
    a, b, lo, hi = U0 + 1, U1 - 1, V0 + 1, V1 - 1
    while lo < hi:
        for u in range(a - 1, b + 2):
            L.put(u, y, lo, STAIR(TILE + "_stairs", "south")); L.put(u, y, hi, STAIR(TILE + "_stairs", "north"))
            L.put(u, y - 1, lo, "dark_oak_planks", False); L.put(u, y - 1, hi, "dark_oak_planks", False)
        for v in range(lo + 1, hi):
            for u in (a, b): L.put(u, y, v, "white_terracotta" if y % 2 == 0 else "dark_oak_planks")
        lo += 1; hi -= 1; y += 1
    ridge = {lo, hi} if lo == hi else {lo - 1, hi + 1}
    for u in range(a - 2, b + 3):
        for v in ridge: L.put(u, y, v, SLAB(TILE + "_slab", "top" if u in (a - 2, b + 2) else "bottom"))
    return y


def roof(L, U0, U1, V0, V1, y):
    eave(L, U0 - 2, U1 + 2, V0 - 2, V1 + 2, y, 3)


def small_barrel(L, u, v, wood):
    """酿酒插件认的小木桶：两层楼梯背对背，长 2 格。"""
    for i in (0, 1):
        for y, h in ((2, "top"), (3, "bottom")):
            L.put(u, y, v + i, STAIR(wood + "_stairs", "east", h)); L.put(u + 1, y, v + i, STAIR(wood + "_stairs", "west", h))


def still(L, u, v):
    """酿酒插件认的蒸馏器：饰纹陶罐三个、竹栅栏三根。"""
    P = "decorated_pot[cracked=false,facing=east,waterlogged=false]"
    for y, z, b in ((2, 0, P), (2, 1, P), (3, 0, P), (3, 1, FENCE("bamboo")), (4, 0, FENCE("bamboo", south=True)), (4, 1, FENCE("bamboo", north=True))): L.put(u, y, v + z, b)


def table(L, u, v, y=2):
    L.put(u, y, v, FENCE()); L.put(u, y + 1, v, "red_carpet")
    L.put(u - 1, y, v, STAIR("spruce_stairs", "west")); L.put(u + 1, y, v, STAIR("spruce_stairs", "east"))


def jiufang():
    """酒坊：食肆后院的敞棚，煮锅、蒸馏器、木桶各一套，照着搭就能用。只有一截。"""
    L = Local(-33, 64, 62, "east"); W, D = 12, 9; out = []
    site(L, W, D, out, front=3)
    room(L, 0, W, 0, D, 2, 6, open_sides="n")
    roof(L, 0, W, 0, D, 6); gable(L, 0, W, 0, D, 9)
    for u in (1, 3):                                   # 煮锅
        L.put(u, 1, 6, CAMP); L.put(u, 2, 6, "water_cauldron[level=3]")
        L.put(u, 2, 7, BARREL)
    L.put(2, 2, 7, "crafting_table"); L.put(2, 2, 6, "smooth_stone_slab[type=bottom,waterlogged=false]")
    still(L, 5, 6); still(L, 7, 6)                      # 蒸馏器
    small_barrel(L, 9, 6, "cherry"); small_barrel(L, 9, 3, "birch")
    for u, v, b in ((1, 1, "potted_cherry_sapling"), (11, 1, "potted_bamboo"), (1, 8, BARREL), (11, 8, BARREL), (11, 7, BARREL)): L.put(u, 2, v, b)
    L.put(11, 3, 8, "cake[bites=0]"); L.put(1, 3, 8, GLAMP)
    table(L, 4, 2); table(L, 8, 1)
    for u in (4, 8): L.put(u, 5, 4, LANT); L.put(u, 6, 4, "dark_oak_planks")
    for v in range(1, D):
        for u in range(1, W): L.put(u, 6, v, "dark_oak_planks", False)
    out.append(dict(L.b))
    return [out[-1]], L, dict(npc=(6, 2, 4, "north"), gate=(6, 1, -5, "south"), label=(6, 8.2, -2.6, "north"))


def matou():
    """渔港码头：靠河的渔行，门前一条木栈道伸进水里，尽头一座石灯塔。"""
    L = Local(50, 64, -33, "west"); W, D = 12, 8; out = []
    site(L, W, D, out, front=3, stuff=("spruce_planks", LOG("spruce_log", "x"), "deepslate_tiles"))
    def pier():
        for v in range(-9, -2):
            for u in range(3, 10):
                L.put(u, 1, v, "spruce_planks" if u not in (3, 9) else LOG("stripped_spruce_log", "z"))
                if v % 3 == 0 and u in (3, 9):
                    for y in (0, -1): L.put(u, y, v, LOG("spruce_log"))
        for u in range(4, 9): L.put(u, 1, -2, "spruce_planks")
        for v in range(-9, -1):
            for u in (3, 9): L.put(u, 2, v, FENCE("spruce", north=v > -9, south=v < -2))
        for u in (3, 9):
            for v in (-9, -6, -3): L.put(u, 2, v, LOG("stripped_spruce_log")); L.put(u, 3, v, GLAMP)
    pier(); out[-1] = dict(L.b)
    room(L, 0, W, 0, D, 2, 6, door=6); out.append(dict(L.b))
    roof(L, 0, W, 0, D, 6); out.append(dict(L.b))
    gable(L, 0, W, 0, D, 9)
    for v in range(1, D):
        for u in range(1, W): L.put(u, 6, v, "dark_oak_planks", False)
    for y in range(2, 9): L.put(10 if y > 2 else 10, y, -5, "stone_bricks" if y < 7 else "polished_andesite") # 灯塔柱
    for u, v in ((9, -5), (11, -5), (10, -4), (10, -6)):
        L.put(u, 0, v, "stone_bricks"); L.put(u, 1, v, "stone_bricks"); L.put(u, 2, v, "stone_bricks"); L.put(u, 9, v, SLAB("deepslate_tile_slab"))
    L.put(10, 0, -5, "stone_bricks"); L.put(10, 1, -5, "stone_bricks"); L.put(10, 8, -5, "sea_lantern"); L.put(10, 9, -5, "deepslate_tiles"); L.put(10, 10, -5, "deepslate_tile_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]")
    out.append(dict(L.b))
    for u in range(1, 5): L.put(u, 2, 7, BARREL)
    for u in (1, 2, 4): L.put(u, 3, 7, ["", BARREL, "potted_blue_orchid", "", GLAMP][u])
    for v in (2, 3, 4): L.put(1, 2, v, SLAB("spruce_slab", "top")); 
    L.put(1, 3, 2, "tube_coral_fan[waterlogged=false]".replace("tube_coral_fan", "dead_tube_coral_fan")); L.put(1, 3, 4, "sea_pickle[pickles=3,waterlogged=false]")
    for u in range(8, 12): L.put(u, 2, 7, "water_cauldron[level=3]" if u < 11 else "crafting_table")
    table(L, 9, 3); L.put(6, 5, 4, LANT); L.put(2, 5, 4, LANT); L.put(10, 5, 4, LANT)
    for u in (4, 8): L.put(u, 2, 1, BARREL)
    for u, v, b in ((-2, -2, "azalea"), (14, -2, "flowering_azalea"), (-2, 4, "flowering_azalea"), (14, 6, "azalea")): L.put(u, 1, v, b)
    out.append(dict(L.b))
    return out, L, dict(npc=(6, 2, 5, "north"), foreman=(1, 1, -4, "north"), display=(0, 2, -4, "north"), gate=(0, 1, -7, "north"), label=(6, 8.2, -2.6, "north"), board=(6, 3.2, 7.4, "north"))


def zhenbao():
    """珍宝阁：三层八角翘檐的楼阁，一层是展厅。"""
    L = Local(-38, 64, 8, "east"); W, D = 16, 14; out = []
    site(L, W, D, out, front=5)
    room(L, 0, W, 0, D, 2, 6, door=8); out.append(dict(L.b))
    for u in range(1, W):
        for v in range(1, D): L.put(u, 6, v, "dark_oak_planks")
    eave(L, -2, W + 2, -2, D + 2, 6, 4)
    room(L, 2, W - 2, 2, D - 2, 9, 13, trap="mangrove_trapdoor")
    for u in range(3, W - 2):
        for v in range(3, D - 2): L.put(u, 13, v, "dark_oak_planks")
    for u in range(2, W - 1):
        for v in (2, D - 2): L.put(u, 8, v, "dark_oak_planks", False)
    for v in range(2, D - 1):
        for u in (2, W - 2): L.put(u, 8, v, "dark_oak_planks", False)
    out.append(dict(L.b))
    eave(L, 0, W, 0, D, 13, 4)
    for u in range(4, W - 3):
        for v in (4, D - 4): L.put(u, 15, v, "dark_oak_planks", False)
    for v in range(4, D - 3):
        for u in (4, W - 4): L.put(u, 15, v, "dark_oak_planks", False)
    room(L, 4, W - 4, 4, D - 4, 16, 20, trap="mangrove_trapdoor")
    roof(L, 4, W - 4, 4, D - 4, 20); t = gable(L, 4, W - 4, 4, D - 4, 23)
    out.append(dict(L.b))
    for i, (u, v) in enumerate([(3, 4), (3, 7), (3, 10), (13, 4), (13, 7), (13, 10), (6, 11), (10, 11)]):   # 展台
        L.put(u, 2, v, "chiseled_quartz_block"); L.put(u, 3, v, ["amethyst_cluster[facing=up,waterlogged=false]", "decorated_pot[cracked=false,facing=north,waterlogged=false]", "lodestone", "dragon_egg", "conduit[waterlogged=false]", "bell[attachment=floor,facing=north,powered=false]", "enchanting_table", "beacon"][i] if i != 3 else "sniffer_egg[hatch=0]")
    for u in range(5, 12):
        for v in range(3, 9): L.put(u, 2, v, "red_carpet" if 6 < u < 10 else "air")
    for u in (4, 12):
        for v in (4, 7, 10): L.put(u, 5, v, LANT)
    L.put(8, 5, 7, LANT)
    for u in (1, 15):
        for v in (1, 13): L.put(u, 2, v, "potted_bamboo")
    for u, v in ((-2, -3), (18, -3), (-2, -5), (18, -5)): L.put(u, 1, v, "flowering_azalea" if v == -3 else "azalea")
    out.append(dict(L.b))
    return out, L, dict(npc=(8, 2, 9, "north"), foreman=(3, 1, -4, "north"), display=(1, 2, -4, "north"), gate=(8, 1, -7, "north"), label=(8, 8.4, -2.6, "north"))


def wenquan():
    """温泉：前面一口大池子，石头砌边，后面是更衣的长廊。"""
    L = Local(-17, 64, -61, "south"); W, D = 20, 16; out = []
    site(L, W, D, out, front=3, base=False, stuff=("smooth_stone", LOG("spruce_log", "x"), "deepslate_tiles"))
    out.append(None); c = W // 2
    pool = lambda u, v: ((u - c) / 7.6) ** 2 + ((v - 4.5) / 4.6) ** 2 <= 1
    rim = lambda u, v: not pool(u, v) and any(pool(u + a, v + b) for a in (-1, 0, 1) for b in (-1, 0, 1))
    for u in range(0, W + 1):
        for v in range(-1, 11):
            if pool(u, v):
                L.put(u, -2, v, "smooth_basalt"); L.put(u, -1, v, "water[level=0]"); L.put(u, 0, v, "water[level=0]")
            elif rim(u, v):
                for y in (-1, 0): L.put(u, y, v, "stone")
                L.put(u, 1, v, ["stone_brick_slab[type=bottom,waterlogged=false]", "andesite_slab[type=bottom,waterlogged=false]", "mossy_stone_brick_slab[type=bottom,waterlogged=false]"][(u * 5 + v * 3) % 3])
    for u in range(-1, W + 2):                          # 后廊台基
        for v in range(10, D + 2):
            L.put(u, 0, v, "stone_bricks"); L.put(u, 1, v, "polished_andesite" if u in (-1, W + 1) or v in (10, D + 1) else "spruce_planks")
    for u in range(8, 13): L.put(u, 1, 9 + 1, STAIR("stone_brick_stairs", "south"))
    for u in range(c - 1, c + 2):
        for v in range(-3, -1): L.put(u, 0, v, "stone_bricks" if (u + v) % 3 else "polished_andesite")
    out[1] = dict(L.b)
    room(L, 0, W, 11, D, 2, 6, open_sides="n"); out.append(dict(L.b))
    roof(L, 0, W, 11, D, 6); out.append(dict(L.b))
    gable(L, 0, W, 11, D, 9)
    for v in range(12, D):
        for u in range(1, W): L.put(u, 6, v, "dark_oak_planks", False)
    out.append(dict(L.b))
    for u in range(2, 19, 4):                           # 长凳、灯
        L.put(u, 2, 15, STAIR("spruce_stairs", "south")); L.put(u + 1, 2, 15, STAIR("spruce_stairs", "south")); L.put(u, 5, 13, LANT)
    for u in (1, 19): L.put(u, 2, 15, BARREL); L.put(u, 2, 14, "potted_bamboo"); L.put(u, 3, 15, "potted_cherry_sapling")
    for u, v in ((0, 0), (20, 0), (0, 9), (20, 9)):      # 石灯笼
        L.put(u, 1, v, "stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]"); L.put(u, 2, v, "chiseled_stone_bricks"); L.put(u, 3, v, GLAMP)
    for u in range(-3, W + 4):                          # 竹篱
        for v in range(-3, 10):
            if u in (-3, W + 3) or v == -3 and not c - 3 <= u <= c + 3:
                L.put(u, 1, v, FENCE("bamboo", north=u in (-3, W + 3) and v > -3, south=u in (-3, W + 3) and v < 9, east=v == -3 and u < W + 3 and u + 1 != c - 3, west=v == -3 and u > -3 and u - 1 != c + 3))
    for u, v, b in ((-1, 3, "flowering_azalea"), (21, 5, "azalea"), (-2, 7, "azalea"), (22, 1, "flowering_azalea"), (1, -2, "pink_petals[facing=north,flower_amount=4]"), (18, -2, "pink_petals[facing=west,flower_amount=4]"), (-1, 6, "pink_petals[facing=east,flower_amount=3]"), (21, 8, "pink_petals[facing=east,flower_amount=4]")): L.put(u, 1, v, b)
    out.append(dict(L.b))
    return out, L, dict(foreman=(4, 1, -5, "north"), display=(2, 2, -5, "north"), gate=(10, 1, -6, "north"), label=(10, 8.4, 8.6, "north"), pool0=(1, -1, -1, "north"), pool1=(19, 1, 10, "north"))


ALL = dict(jiufang=jiufang, matou=matou, zhenbao=zhenbao, wenquan=wenquan)

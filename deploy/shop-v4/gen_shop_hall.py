# -*- coding: utf-8 -*-
"""主城系统商店 v4「花园市集」生成器（融入主城 v2 云端花园风格）。
占地仍是原商店大厅 x30..76 z-16..16（屋檐 x29..77 z-17..17），整块拆掉重建。
- 西门（z=0）拱门进来，中间木栈道直通东头「回收站」。
- 北边 5 个摊位、南边 4 个摊位 + 导购台；每个摊位一种分类，彩色条纹遮阳棚 = 分类颜色。
- 每个摊位：悬浮字（点击打开 /sd 分类）、柜台告示牌（右键打开）、后墙 3 个发光展示框。
输出: 商店命令.txt（RCON 逐行执行）、holo.json（悬浮字）、model.json（预览）。
用法: python3 gen_shop_hall.py <输出目录>
"""
import json, math, os, random, sys

OUT = sys.argv[1] if len(sys.argv) > 1 else "."
os.makedirs(OUT, exist_ok=True)
RND = random.Random(4040)
W = {}
SIGNS = []
FRAMES = []
HOLO = {}
X0, X1, Z0, Z1 = 30, 76, -16, 16
FLOOR = 64

def put(x, y, z, b): W[(x, y, z)] = b
def get(x, y, z): return W.get((x, y, z))
def air(x, y, z): return (x, y, z) not in W
def q(s): return json.dumps(s, ensure_ascii=False)

def sign_nbt(lines, cmd=None):
    msgs = []
    for i, t in enumerate((lines + [("", "white")] * 4)[:4]):
        txt, col = t[0], t[1]
        bold = len(t) > 2 and t[2]
        m = "{text:%s,color:\"%s\"%s" % (q(txt), col, ",bold:true" if bold else "")
        if cmd and i == 0:
            m += ",click_event:{action:\"run_command\",command:%s}" % q(cmd)
        msgs.append(m + "}")
    s = ",".join(msgs)
    return "{is_waxed:1b,front_text:{has_glowing_text:1b,messages:[%s]},back_text:{has_glowing_text:1b,messages:[%s]}}" % (s, s)
def wall_sign(x, y, z, facing, lines, cmd=None, wood="spruce"):
    SIGNS.append((x, y, z, f"{wood}_wall_sign[facing={facing}]" + sign_nbt(lines, cmd)))
    W[(x, y, z)] = "@sign"
def hang_sign(x, y, z, rot, lines, cmd=None, wood="cherry"):
    SIGNS.append((x, y, z, f"{wood}_hanging_sign[rotation={rot}]" + sign_nbt(lines, cmd)))
    W[(x, y, z)] = "@sign"
FACING_NUM = {"down": 0, "up": 1, "north": 2, "south": 3, "west": 4, "east": 5}
def frame(x, y, z, facing, item):
    FRAMES.append((x, y, z, FACING_NUM[facing], item))
    W[(x, y, z)] = "@frame"

# ---------------- 小工具（和主城 v2 一个味道） ----------------
def leaf(x, y, z, kind):
    if air(x, y, z): put(x, y, z, f"{kind}_leaves[persistent=true]")
def blob(cx, cy, cz, rx, ry, rz, kind, holes=0.18):
    for x in range(int(cx - rx) - 1, int(cx + rx) + 2):
        for y in range(int(cy - ry) - 1, int(cy + ry) + 2):
            for z in range(int(cz - rz) - 1, int(cz + rz) + 2):
                d = ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 + ((z - cz) / rz) ** 2
                if d <= 1 and not (d > 0.62 and RND.random() < holes): leaf(x, y, z, kind)
def tree_cherry(x, y, z, s=1.0):
    h = int(5 * s)
    for i in range(h): put(x, y + i, z, "cherry_log[axis=y]")
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        put(x + dx, y + h - 1, z + dz, "cherry_log[axis=%s]" % ("x" if dx else "z"))
    blob(x, y + h + 0.5, z, 3.6 * s, 2.0 * s, 3.6 * s, "cherry")
    for _ in range(int(10 * s)):
        a = RND.random() * 6.28; r = RND.uniform(1.5, 3.3 * s)
        hx, hz = round(x + math.cos(a) * r), round(z + math.sin(a) * r)
        for yy in range(y + h + 2, y + h - 3, -1):
            if not air(hx, yy, hz) and air(hx, yy - 1, hz):
                put(hx, yy - 1, hz, "cherry_leaves[persistent=true]"); break
def tree_azalea(x, y, z):
    for i in range(4): put(x, y + i, z, "oak_log[axis=y]")
    blob(x, y + 4.5, z, 2.6, 1.6, 2.6, "flowering_azalea", 0.1)
    blob(x, y + 4.0, z, 2.9, 1.3, 2.9, "azalea", 0.35)
def bush(x, y, z):
    put(x, y, z, RND.choice(["azalea_leaves[persistent=true]", "flowering_azalea_leaves[persistent=true]", "oak_leaves[persistent=true]"]))
def lamp(x, z, h=2):
    for i in range(h): put(x, FLOOR + 1 + i, z, "spruce_fence")
    put(x, FLOOR + 1 + h, z, "lantern")
FLOWERS = ["dandelion", "poppy", "cornflower", "azure_bluet", "oxeye_daisy", "allium", "lily_of_the_valley",
           "pink_tulip", "white_tulip", "orange_tulip", "blue_orchid"]

# ---------------- 1. 地基：整片草地 ----------------
for x in range(X0, X1 + 1):
    for z in range(Z0, Z1 + 1):
        put(x, FLOOR - 1, z, "dirt")
        put(x, FLOOR, z, "grass_block")
GARDEN = set((x, z) for x in range(X0, X1 + 1) for z in range(Z0, Z1 + 1))
def used(x, z): GARDEN.discard((x, z))

# ---------------- 2. 路 ----------------
def path(x, z, kind=None):
    r = RND.random()
    put(x, FLOOR, z, kind or ("coarse_dirt" if r < 0.12 else "dirt_path"))
    used(x, z)
for x in range(X0, 70):          # 中间木栈道（西门 → 回收站）
    for z in (-1, 0, 1): put(x, FLOOR, z, "spruce_planks" if z == 0 else "stripped_spruce_log[axis=x]"); used(x, z)
for x in range(31, 70):          # 摊位前的小路
    for z in (-10, -9, 9, 10): path(x, z)
for xc in (34, 50, 66):          # 南北连通小路
    for z in range(-8, 9):
        for w in (-1, 0, 1):
            if (xc + w, z) in GARDEN: path(xc + w, z)

# ---------------- 3. 西门拱门 ----------------
for z in (-3, 3):
    for y in range(FLOOR + 1, FLOOR + 6): put(X0, y, z, "stripped_spruce_log[axis=y]")
    put(X0, FLOOR + 1, z, "spruce_log[axis=y]")
for z in range(-4, 5): put(X0, FLOOR + 6, z, "spruce_log[axis=z]")
for z in range(-4, 5):
    leaf(X0, FLOOR + 7, z, "flowering_azalea")
    for dx in (-1, 1):
        if abs(z) <= 3 and RND.random() < 0.7: leaf(X0 + dx, FLOOR + 7, z, "cherry")
for z in (-4, 4): leaf(X0, FLOOR + 5, z, "cherry"); leaf(X0, FLOOR + 4, z, "cherry")
put(X0, FLOOR + 5, -1, "lantern[hanging=true]"); put(X0, FLOOR + 5, 1, "lantern[hanging=true]")
hang_sign(X0, FLOOR + 5, 0, 4, [("✿ 系统商店 ✿", "dark_purple", True), ("花园市集", "dark_green"), ("右键打开商店", "dark_aqua"), ("", "white")], "/sd")
# 西边围篱（门两侧）
for z in range(Z0, Z1 + 1):
    if abs(z) <= 3: continue
    put(X0, FLOOR + 1, z, "flowering_azalea_leaves[persistent=true]" if RND.random() < 0.4 else "azalea_leaves[persistent=true]")
    used(X0, z)
    if z % 4 == 0: put(X0, FLOOR + 2, z, "lantern"); put(X0, FLOOR + 1, z, "spruce_fence")

# ---------------- 4. 摊位 ----------------
# (分类id, 标题, 副标题, 遮阳棚颜色, 后墙方块(2种交替), 展示框物品, 柜台方块)
STALLS_N = [
    ("farm", "农业种子", "种子 · 作物 · 树苗 · 花", "lime", ("hay_block[axis=y]", "composter"), ("wheat", "carrot", "cherry_sapling"), "barrel[facing=up]"),
    ("blocks", "基础方块", "泥土 · 沙子 · 冰 · 下界方块", "brown", ("podzol", "packed_ice"), ("grass_block", "blue_ice", "soul_soil"), "coarse_dirt"),
    ("build", "建筑石材", "石砖 · 深板岩 · 砂岩 · 石英", "orange", ("stone_bricks", "chiseled_stone_bricks"), ("deepslate_bricks", "quartz_block", "prismarine_bricks"), "polished_andesite"),
    ("color", "彩色方块", "羊毛 · 陶瓦 · 混凝土 · 玻璃", "magenta", ("magenta_glazed_terracotta", "light_blue_glazed_terracotta"), ("pink_wool", "lime_concrete", "orange_glazed_terracotta"), "white_concrete"),
    ("wood", "木头树叶", "原木 · 竹块 · 菌柄 · 树叶", "green", ("cherry_log[axis=y]", "birch_log[axis=y]"), ("oak_log", "bamboo_block", "azalea_leaves"), "stripped_oak_log[axis=x]"),
]
STALLS_S = [
    ("material", "稀缺材料", "皮革 · 线 · 火药 · 烈焰棒", "light_blue", ("barrel[facing=north]", "bookshelf"), ("leather", "gunpowder", "blaze_rod"), "barrel[facing=up]"),
    ("minerals", "矿物", "煤 · 铁 · 金 · 钻石 · 绿宝石", "cyan", ("deepslate_diamond_ore", "deepslate_emerald_ore"), ("diamond", "iron_ingot", "emerald"), "polished_deepslate"),
    (None, None, None, None, None, None, None),   # 中间是导购台
    ("tools", "功能与增益", "熔岩桶 · 信标 · 飞行卡", "blue", ("bookshelf", "chiseled_bookshelf"), ("lava_bucket", "name_tag", "beacon"), "spruce_planks"),
    ("mobs", "生物", "刷怪蛋 · 刷怪笼", "red", ("red_nether_bricks", "nether_wart_block"), ("cow_spawn_egg", "villager_spawn_egg", "sniffer_spawn_egg"), "red_nether_bricks"),
]
STALL_X = [31, 39, 47, 55, 63]   # 每个摊位 x0..x0+6
ICON = {"farm": "WHEAT", "blocks": "GRASS_BLOCK", "build": "STONE_BRICKS", "color": "MAGENTA_GLAZED_TERRACOTTA", "wood": "CHERRY_LOG",
        "material": "LEATHER", "minerals": "DIAMOND", "tools": "LAVA_BUCKET", "mobs": "COW_SPAWN_EGG"}
TCOL = {"lime": "&a", "brown": "&6", "orange": "&6", "magenta": "&d", "green": "&2", "light_blue": "&b", "cyan": "&3", "blue": "&9", "red": "&c"}
SIGN_COL = {"lime": "dark_green", "brown": "gold", "orange": "gold", "magenta": "dark_purple", "green": "dark_green", "light_blue": "dark_aqua",
            "cyan": "dark_aqua", "blue": "blue", "red": "dark_red"}

def stall(x0, north, spec):
    cid, title, sub, color, back, items, counter = spec
    s = -1 if north else 1                    # 朝外的方向（北摊位往北是后墙）
    zb = Z0 if north else Z1                  # 后墙 z
    zf = zb - 5 * s                           # 前沿 z（柱子、遮阳棚边）
    inward = "south" if north else "north"    # 朝院子
    x1 = x0 + 6
    xc = x0 + 3
    zs = sorted((zb, zf))
    for x in range(x0, x1 + 1):
        for z in range(zs[0], zs[1] + 1):
            put(x, FLOOR, z, "spruce_planks"); used(x, z)
    # 后墙（3 高）+ 两侧矮墙
    for x in range(x0, x1 + 1):
        for y in range(FLOOR + 1, FLOOR + 4):
            if x in (x0, x1): put(x, y, zb, "stripped_spruce_log[axis=y]")
            else: put(x, y, zb, back[(x + y) % 2])
        put(x, FLOOR + 4, zb, "spruce_slab[type=bottom]")
    for x in (x0, x1):
        for z in range(zs[0], zs[1] + 1):
            if z == zb: continue
            put(x, FLOOR + 1, z, "spruce_fence" if z != zf else "stripped_spruce_log[axis=y]")
        for y in range(FLOOR + 1, FLOOR + 4): put(x, y, zf, "stripped_spruce_log[axis=y]")
    # 遮阳棚：分类颜色 + 白色条纹，比前沿再往外伸一格，外沿垂一排彩条
    for x in range(x0, x1 + 1):
        wool = f"{color}_wool" if (x - x0) % 2 == 0 else "white_wool"
        for z in range(zs[0], zs[1] + 1): put(x, FLOOR + 4, z, wool)
        put(x, FLOOR + 4, zf - s, wool)
        if (x - x0) % 2 == 0 and x not in (x0, x1): put(x, FLOOR + 3, zf - s, wool)
    # 棚顶上的花叶
    for x in range(x0, x1 + 1):
        for z in range(zs[0], zs[1] + 1):
            if abs(z - zb) <= 2 and RND.random() < 0.55: leaf(x, FLOOR + 5, z, RND.choice(["cherry", "flowering_azalea", "azalea"]))
    # 吊灯
    for x in (x0 + 2, x1 - 2):
        put(x, FLOOR + 3, zb - 2 * s, "lantern[hanging=true]")
    # 柜台（前沿往里一格），中间放告示牌
    zc = zf + s                                # 柜台 z
    for x in range(x0 + 1, x1):
        put(x, FLOOR + 1, zc, counter)
    put(xc, FLOOR + 1, zc, counter)
    wall_sign(xc, FLOOR + 1, zf, inward, [(f"【{title}】", SIGN_COL[color], True), ("右键打开", "black"), (sub.split(" · ")[0] + " 等", "dark_gray"), ("", "white")], f"/sd {cid}")
    # 柜台上的花盆、桶
    put(x0 + 1, FLOOR + 2, zc, "potted_azalea_bush"); put(x1 - 1, FLOOR + 2, zc, "potted_flowering_azalea_bush")
    put(xc, FLOOR + 2, zc, "lantern")
    # 后墙展示框
    for i, it in enumerate(items):
        frame(x0 + 1 + 2 * i, FLOOR + 2, zb + s * -1, inward, it)
    # 悬浮字（点击打开）
    HOLO[f"sd_{cid}"] = (xc + 0.5, FLOOR + 3.9, zf + 0.5,
                         [f"#ICON: {ICON[cid]}", f"{TCOL[color]}&l✿ {title} ✿", f"&f{sub}", "&e▶ 点我打开"], [f"COMMAND:/sd {cid}"])

for x0, spec in zip(STALL_X, STALLS_N): stall(x0, True, spec)
for x0, spec in zip(STALL_X, STALLS_S):
    if spec[0]: stall(x0, False, spec)

# ---------------- 5. 导购台（南边中间） ----------------
gx0, gx1 = 47, 53
for x in range(gx0, gx1 + 1):
    for z in range(11, 17): put(x, FLOOR, z, "stripped_birch_log[axis=x]" if z % 2 else "birch_planks"); used(x, z)
for x, z in ((gx0, 11), (gx1, 11), (gx0, 16), (gx1, 16)):
    for y in range(FLOOR + 1, FLOOR + 5): put(x, y, z, "stripped_birch_log[axis=y]")
for x in range(gx0, gx1 + 1):
    for z in range(11, 17):
        put(x, FLOOR + 5, z, "birch_planks" if x in (gx0, gx1) or z in (11, 16) else "glass")
    put(x, FLOOR + 5, 10, "birch_slab[type=bottom]")
for x in range(gx0, gx1 + 1):
    for z in range(11, 17):
        if RND.random() < 0.5 and (x in (gx0, gx1) or z in (11, 16)): leaf(x, FLOOR + 6, z, "cherry")
for x in range(gx0 + 1, gx1):
    for y in range(FLOOR + 1, FLOOR + 4): put(x, y, 16, "bookshelf" if y < FLOOR + 3 else "birch_planks")
put(50, FLOOR + 1, 14, "lectern[facing=north]")
for x in (gx0 + 1, gx1 - 1): put(x, FLOOR + 1, 12, "potted_cherry_sapling")
put(gx0 + 2, FLOOR + 4, 13, "lantern[hanging=true]"); put(gx1 - 2, FLOOR + 4, 13, "lantern[hanging=true]")
HOLO["sd_daogou"] = (50.5, FLOOR + 4.6, 13.5, [
    "&b&l❀ 导 购 台 ❀",
    "&f点各个摊位的&e悬浮字&f或&e告示牌&f打开商店",
    "&f找不到东西？输入 &e/sd 名字 &f搜索，比如 &e/sd 陶瓦",
    "&f在哪都能用 &e/sd &f买、&e/hs &f卖（主城卖免手续费）",
    "&e▶ 点我打开商店"], ["COMMAND:/sd"])

# ---------------- 6. 回收站（东头） ----------------
rx0, rx1, rz0, rz1 = 70, 76, -7, 7
for x in range(rx0, rx1 + 1):
    for z in range(rz0, rz1 + 1): put(x, FLOOR, z, "spruce_planks"); used(x, z)
for x, z in ((rx0, rz0), (rx0, rz1), (rx1, rz0), (rx1, rz1), (rx0, -2), (rx0, 2)):
    for y in range(FLOOR + 1, FLOOR + 5): put(x, y, z, "stripped_dark_oak_log[axis=y]")
for z in range(rz0, rz1 + 1):
    for y in range(FLOOR + 1, FLOOR + 5):
        if z in (rz0, rz1): continue
        put(rx1, y, z, ("barrel[facing=west]", "hay_block[axis=y]", "composter")[(z + y) % 3] if y < FLOOR + 4 else "dark_oak_planks")
for x in range(rx0, rx1):
    for z in (rz0, rz1):
        put(x, FLOOR + 1, z, "spruce_fence")
# 屋顶：深色橡木 + 叶子
for x in range(rx0 - 1, rx1 + 2):
    for z in range(rz0 - 1, rz1 + 2):
        put(x, FLOOR + 5, z, "dark_oak_slab[type=bottom]" if x in (rx0 - 1, rx1 + 1) or z in (rz0 - 1, rz1 + 1) else "dark_oak_planks")
for x in range(rx0, rx1 + 1):
    for z in range(rz0, rz1 + 1):
        if RND.random() < 0.6: leaf(x, FLOOR + 6, z, RND.choice(["oak", "azalea", "flowering_azalea"]))
for z in (-4, 0, 4): put(73, FLOOR + 4, z, "lantern[hanging=true]")
# 回收柜台（漏斗 + 桶）
for z in range(-4, 5):
    put(72, FLOOR + 1, z, "hopper[facing=down]" if z % 2 == 0 else "barrel[facing=up]")
wall_sign(71, FLOOR + 1, 0, "west", [("【回收箱】", "dark_green", True), ("右键打开", "black"), ("放进去关掉就卖", "dark_gray"), ("主城免手续费", "dark_aqua")], "/hs")
wall_sign(71, FLOOR + 1, -2, "west", [("【回收价目表】", "gold", True), ("右键打开", "black"), ("点物品输入数量卖", "dark_gray"), ("", "white")], "/hs list")
wall_sign(71, FLOOR + 1, 2, "west", [("【回收价目表】", "gold", True), ("右键打开", "black"), ("点物品输入数量卖", "dark_gray"), ("", "white")], "/hs list")
for i, it in enumerate(("cobblestone", "cactus", "wheat", "rotten_flesh", "iron_ingot")):
    frame(75, FLOOR + 2, -4 + 2 * i, "west", it)
HOLO["hs_huishou"] = (71.5, FLOOR + 4.1, 0.5, [
    "#ICON: HOPPER", "&a&l♻ 回 收 站 ♻", "&f把东西卖给系统 · &a主城免手续费", "&e▶ 点我打开回收箱"], ["COMMAND:/hs"])
HOLO["hs_jiage"] = (71.5, FLOOR + 3.4, -5.5, ["&6&l回收价目表", "&f卖得越多越便宜，24 小时慢慢恢复", "&e▶ 点我查看"], ["COMMAND:/hs list"])

# ---------------- 7. 花园 ----------------
# 池塘（院子西半）
PX, PZ = 42, 4
for x in range(PX - 3, PX + 4):
    for z in range(PZ - 2, PZ + 3):
        if ((x - PX) / 3.4) ** 2 + ((z - PZ) / 2.4) ** 2 <= 1 and (x, z) in GARDEN:
            put(x, FLOOR - 1, z, "clay"); put(x, FLOOR, z, "water"); used(x, z)
            if RND.random() < 0.25: put(x, FLOOR + 1, z, "lily_pad")
for (x, z) in list(GARDEN):
    if get(x, FLOOR, z) == "grass_block" and any(get(x + dx, FLOOR, z + dz) == "water" for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
        if RND.random() < 0.5: put(x, FLOOR + 1, z, RND.choice(["sugar_cane", "fern", "short_grass"]))
        used(x, z)
# 树
tree_cherry(58, FLOOR + 1, -5, 1.0); used(58, -5)
tree_cherry(42, FLOOR + 1, -5, 0.8); used(42, -5)
tree_azalea(58, FLOOR + 1, 5); used(58, 5)
# 路灯、长椅
for x in range(33, 70, 6):
    for z in (-2, 2):
        if (x, z) in GARDEN: lamp(x, z); used(x, z)
for (x, z, f) in ((46, -3, "south"), (54, 3, "north"), (62, -3, "south"), (38, 3, "north")):
    if (x, z) in GARDEN and (x + 1, z) in GARDEN:
        put(x, FLOOR + 1, z, f"spruce_stairs[facing={f}]"); put(x + 1, FLOOR + 1, z, f"spruce_stairs[facing={f}]"); used(x, z); used(x + 1, z)
# 东侧（回收站两边）空地：灌木
for z in list(range(Z0, rz0 - 1)) + list(range(rz1 + 2, Z1 + 1)):
    for x in range(70, X1 + 1):
        if (x, z) in GARDEN and RND.random() < 0.35: bush(x, FLOOR + 1, z); used(x, z)
# 随机花草
for (x, z) in sorted(GARDEN):
    if get(x, FLOOR, z) != "grass_block" or not air(x, FLOOR + 1, z): continue
    r = RND.random()
    if r < 0.08: put(x, FLOOR + 1, z, RND.choice(FLOWERS))
    elif r < 0.13: put(x, FLOOR + 1, z, "pink_petals[flower_amount=%d]" % RND.randint(2, 4))
    elif r < 0.17: put(x, FLOOR + 1, z, "wildflowers[flower_amount=%d]" % RND.randint(1, 4))
    elif r < 0.33: put(x, FLOOR + 1, z, "short_grass")
    elif r < 0.35: put(x, FLOOR + 1, z, "firefly_bush")
    elif r < 0.40: bush(x, FLOOR + 1, z)

for k in [k for k, v in W.items() if v == "air_slot"]: del W[k]

# 门口大悬浮字（替换旧的 zc_shop_door）
HOLO["zc_shop_door"] = (27.5, 69.6, 0.5, [
    "&d&l✿ 系 统 商 店 · 花 园 市 集 ✿",
    "&a北边&f：农业种子 · 基础方块 · 建筑石材 · 彩色方块 · 木头树叶",
    "&b南边&f：稀缺材料 · 矿物 · 导购台 · 功能与增益 · 生物",
    "&e东边尽头&f：回收站（主城卖免手续费）",
    "&f找不到？输入 &e/sd 名字 &f搜索"], None)
OLD_HOLO = ["zc_buy_1", "zc_buy_2", "zc_buy_3", "zc_buy_4", "zc_sell_1", "zc_sell_2", "zc_sell_3", "zc_sell_4"]

# =====================================================================
# 输出命令
# =====================================================================
P = "execute in minecraft:overworld run "
cmds = [P + "forceload add 16 -32 96 32"]
def fillc(x0, y0, z0, x1, y1, z1, b): cmds.append(P + f"fill {x0} {y0} {z0} {x1} {y1} {z1} minecraft:{b}")
# 旧展示框、旧大厅拆掉（含屋檐 x29..77 z-17..17）
cmds.append(P + "minecraft:kill @e[type=minecraft:glow_item_frame,x=28,y=58,z=-18,dx=50,dy=30,dz=36]")
cmds.append(P + "minecraft:kill @e[type=minecraft:item_frame,x=28,y=58,z=-18,dx=50,dy=30,dz=36]")
for y0 in range(63, 83, 5):
    fillc(29, y0, -17, 77, min(y0 + 4, 82), 17, "air")
cmds.append(P + "minecraft:kill @e[type=minecraft:item,x=28,y=58,z=-18,dx=50,dy=30,dz=36]")
LATE_KEYS = ("water", "lily_pad", "sugar_cane", "short_grass", "fern", "_sapling", "dandelion", "poppy", "cornflower", "azure_bluet",
             "oxeye_daisy", "allium", "lily_of_the_valley", "tulip", "orchid", "wildflowers", "pink_petals", "firefly_bush",
             "lantern", "potted_", "carpet", "hopper", "lectern", "stairs", "slab", "fence", "composter", "barrel", "chiseled_bookshelf")
def is_late(b): return any(k in b for k in LATE_KEYS)
from collections import defaultdict
solid = defaultdict(lambda: defaultdict(set)); late = []
for (x, y, z), b in W.items():
    if b.startswith("@"): continue
    if is_late(b): late.append((x, y, z, b))
    else: solid[y][b].add((x, z))
for y in sorted(solid):
    for b, cells in solid[y].items():
        left = set(cells)
        for (x, z) in sorted(cells, key=lambda c: (c[1], c[0])):
            if (x, z) not in left: continue
            x1 = x
            while (x1 + 1, z) in left: x1 += 1
            z1 = z
            while all((xx, z1 + 1) in left for xx in range(x, x1 + 1)): z1 += 1
            for xx in range(x, x1 + 1):
                for zz in range(z, z1 + 1): left.discard((xx, zz))
            if x == x1 and z == z1: cmds.append(P + f"setblock {x} {y} {z} minecraft:{b}")
            else: fillc(x, y, z, x1, y, z1, b)
HANG = ("lantern[hanging=true]",)
def late_key(t):
    x, y, z, b = t
    return (2 if b == "water" else 0, 1 if any(h in b for h in HANG) else 0, y, z, x)
for x, y, z, b in sorted(late, key=late_key):
    cmds.append(P + f"setblock {x} {y} {z} minecraft:{b}")
for x, y, z, s in SIGNS:
    cmds.append(P + f"setblock {x} {y} {z} minecraft:{s}")
for x, y, z, f, item in FRAMES:
    cmds.append(P + f'summon minecraft:glow_item_frame {x} {y} {z} {{Facing:{f}b,Fixed:1b,Invulnerable:1b,Item:{{id:"minecraft:{item}",count:1}}}}')
cmds.append(P + "forceload remove 16 -32 96 32")
open(os.path.join(OUT, "商店命令.txt"), "w", encoding="utf-8").write("\n".join(cmds) + "\n")
json.dump(HOLO, open(os.path.join(OUT, "holo.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
json.dump({"remove": OLD_HOLO}, open(os.path.join(OUT, "holo_remove.json"), "w", encoding="utf-8"), ensure_ascii=False)
json.dump({"blocks": [[x, y, z, b] for (x, y, z), b in W.items() if not b.startswith("@")], "holo": HOLO},
          open(os.path.join(OUT, "model.json"), "w"), ensure_ascii=False)
print("blocks", len(W), "cmds", len(cmds), "signs", len(SIGNS), "frames", len(FRAMES), "holo", len(HOLO))

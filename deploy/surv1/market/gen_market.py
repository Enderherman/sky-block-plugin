#!/usr/bin/env python3
"""圣光集市：主街两边八间店，中间一条南北大道，北头领地公告栏、南头村民交易所，东头回收站。

    python3 -I gen_market.py <输出目录>

产出 build.txt（一行一条控制台命令，按顺序执行）、remove.txt（只删招牌实体）、npcs.yml（村民新位置）。
范围 x 31~68、z -16~24、y 64~84；入口两块目录牌在 x 29、|z| 4~7、y 65~70。
公告栏的墙和 24 块牌子、交易所的商人、回收站、西口牌坊都不拆，只在外面加统一的招牌。
"""
import json
import random
import sys
from pathlib import Path

DIM = "minecraft:overworld"   # zhucheng 是 surv1 的主世界，维度名就是 overworld
TAG = "sg_market"
X1, X2, Z = 31, 68, 16
ZS = 24       # 南边一直清到交易所门口
AX = 50       # 南北大道中线
BOARD_X = 29  # 入口目录牌，在西口牌坊外面
Y = 64  # 地面那层

# 店：中心 x、哪一边（-1 北 / 1 南）、名字、小字、主色、指令、NPC、柜台和背墙陈列
SHOPS = [
    (34, -1, "商店总目录", "不知道买什么，先看这里", "white", "sd", "sg_sd_daogou", ["bookshelf", "chiseled_bookshelf", "bookshelf"]),
    (40, -1, "工具与药水", "工具 · 鞘翅烟花 · 增益", "orange", "sd tools", "sg_sd_tools", ["smithing_table", "crafting_table", "blast_furnace"]),
    (34, 1, "农业种子", "种子 · 树苗 · 花", "lime", "sd farm", "sg_sd_farm", ["hay_block", "composter", "pumpkin"]),
    (40, 1, "生物刷怪蛋", "友好生物 · 生电用", "red", "sd mobs", "sg_sd_mobs", ["target", "bee_nest", "target"]),
    (60, -1, "基础方块", "泥土 · 玻璃 · 树叶", "brown", "sd blocks", "sg_sd_blocks", ["mossy_cobblestone", "glass", "clay"]),
    (66, -1, "建筑石材", "石砖 · 石英 · 装饰", "light_gray", "sd build", "sg_sd_build", ["quartz_block", "stone_bricks", "polished_diorite"]),
    (60, 1, "染色方块", "羊毛 · 混凝土 · 玻璃", "magenta", "sd color", "sg_sd_color", ["magenta_glazed_terracotta", "light_blue_concrete", "yellow_wool"]),
    (66, 1, "稀缺材料", "红石件 · 合成杂项", "light_blue", "sd material", "sg_sd_material", ["amethyst_block", "redstone_lamp", "prismarine_bricks"]),
]
SHORT = {"sg_sd_daogou": "总目录", "sg_sd_tools": "工具", "sg_sd_farm": "种子", "sg_sd_mobs": "刷怪蛋",
         "sg_sd_blocks": "方块", "sg_sd_build": "石材", "sg_sd_color": "染色", "sg_sd_material": "材料"}
TEXT_COLOR = {"white": "#FFFFFF", "orange": "#FFB84D", "lime": "#9BE34A", "red": "#FF7B6B", "brown": "#E0B88A",
              "light_gray": "#DADADA", "magenta": "#F28AE8", "light_blue": "#7FD4FF"}


class World:
    def __init__(self):
        self.cmds, self.blocks, self.after = [], {}, []

    def fill(self, x1, y1, z1, x2, y2, z2, block):
        x1, x2 = sorted((x1, x2)); y1, y2 = sorted((y1, y2)); z1, z2 = sorted((z1, z2))
        size = (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1)
        assert size <= 32768, size
        b = "minecraft:" + block
        self.cmds.append(f"execute in {DIM} run fill {x1} {y1} {z1} {x2} {y2} {z2} {b}" if size > 1
                         else f"execute in {DIM} run setblock {x1} {y1} {z1} {b}")
        for x in range(x1, x2 + 1):
            for y in range(y1, y2 + 1):
                for z in range(z1, z2 + 1):
                    if block == "air":
                        self.blocks.pop((x, y, z), None)
                    else:
                        self.blocks[(x, y, z)] = block

    def set(self, x, y, z, block):
        self.fill(x, y, z, x, y, z, block)

    def text(self, x, y, z, yaw, scale, lines, background="0"):
        """钉在墙上的字（不跟着人转）。lines: [(文字, 颜色, 粗体)]"""
        parts = []
        for i, (s, color, bold) in enumerate(lines):
            parts.append({"text": ("\n" if i else "") + s, "color": color, "bold": bold})
        snbt = json.dumps(parts, ensure_ascii=False)
        self.after.append(
            f"execute in {DIM} run summon minecraft:text_display {x} {y} {z} "
            f"{{Tags:[\"{TAG}\"],billboard:\"fixed\",Rotation:[{yaw}f,0f],background:{background},shadow:1b,line_width:400,"
            f"brightness:{{sky:15,block:15}},view_range:1.5f,text:{snbt},"
            f"transformation:{{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[{scale}f,{scale}f,{scale}f]}}}}")


def ground(w):
    w.fill(X1, Y, -Z, X2, Y, ZS, "grass_block")
    # 主街 9 格宽：中间三格木板路（和进城的路同一种），两边石砖人行道
    for s in (-1, 1):
        w.fill(X1, Y, 2 * s, X2, Y, 3 * s, "stone_bricks")
        w.fill(X1, Y, s, X2, Y, s, "stripped_spruce_log[axis=x]")
        w.fill(X1, Y, 4 * s, X2, Y, 4 * s, "polished_andesite")
    w.fill(X1, Y, 0, X2, Y, 0, "spruce_planks")
    # 南北大道 9 格宽，同样的铺法，从公告栏一直通到交易所，站在路口两头都看得见
    for z1, z2 in ((-Z, -5), (5, ZS)):
        for s in (-1, 1):
            w.fill(AX + 2 * s, Y, z1, AX + 3 * s, Y, z2, "stone_bricks")
            w.fill(AX + s, Y, z1, AX + s, Y, z2, "stripped_spruce_log[axis=z]")
            w.fill(AX + 4 * s, Y, z1, AX + 4 * s, Y, z2, "polished_andesite")
        w.fill(AX, Y, z1, AX, Y, z2, "spruce_planks")
    # 路口小广场
    w.fill(AX - 7, Y, -4, AX + 7, Y, 4, "stone_bricks")
    w.fill(AX - 4, Y, -4, AX + 4, Y, 4, "polished_andesite")
    w.fill(AX - 2, Y, -2, AX + 2, Y, 2, "chiseled_stone_bricks")
    w.fill(AX - 1, Y, -1, AX + 1, Y, 1, "gold_block")
    w.set(AX, Y, 0, "sea_lantern")


def shop(w, cx, side, name, sub, color, wares):
    """5 宽 6 深，红柱、灰瓦，和公告栏、祠堂同一套样子。side=-1 在路北、门朝南；柜台 |z|=5，村民站 |z|=7。"""
    z = lambda d: side * d
    face, back = ("south", "north") if side < 0 else ("north", "south")
    x1, x2 = cx - 2, cx + 2
    w.fill(x1, Y, z(5), x2, Y, z(10), "spruce_planks")
    # 店门口一块主色地面，远远就能认出是哪家
    w.fill(cx - 1, Y, z(4), cx + 1, Y, z(4), f"{color}_concrete")
    for x in (x1, x2):
        for d in (5, 10):
            w.set(x, Y + 1, z(d), "chiseled_stone_bricks")
            w.fill(x, Y + 2, z(d), x, Y + 4, z(d), "stripped_mangrove_log")
        w.fill(x, Y + 1, z(6), x, Y + 1, z(9), "dark_oak_planks")
        w.fill(x, Y + 2, z(6), x, Y + 2, z(9), "dark_oak_fence")
    # 后墙：木框里一块主色
    w.fill(x1 + 1, Y + 1, z(10), x2 - 1, Y + 4, z(10), "spruce_planks")
    w.fill(x1 + 1, Y + 2, z(10), x2 - 1, Y + 3, z(10), f"{color}_terracotta")
    # 货架摆这家卖的东西，上面挂灯
    for i, x in enumerate((cx - 1, cx, cx + 1)):
        w.set(x, Y + 1, z(9), wares[i])
    w.set(cx, Y + 2, z(9), "lantern")
    # 柜台
    for x in (cx - 1, cx, cx + 1):
        w.set(x, Y + 1, z(5), "spruce_slab[type=top]")
    # 灰瓦屋顶：前后两坡
    w.fill(x1, Y + 5, z(6), x2, Y + 5, z(10), "dark_oak_planks")
    w.fill(x1, Y + 5, z(11), x2, Y + 5, z(11), f"deepslate_tile_stairs[facing={face}]")
    w.fill(x1, Y + 6, z(10), x2, Y + 6, z(10), f"deepslate_tile_stairs[facing={face}]")
    w.fill(x1, Y + 6, z(7), x2, Y + 6, z(9), "dark_oak_planks")
    w.fill(x1, Y + 7, z(9), x2, Y + 7, z(9), f"deepslate_tile_stairs[facing={face}]")
    w.fill(x1, Y + 7, z(8), x2, Y + 7, z(8), "deepslate_tiles")
    w.fill(x1, Y + 7, z(7), x2, Y + 7, z(7), f"deepslate_tile_stairs[facing={back}]")
    w.fill(x1, Y + 6, z(6), x2, Y + 6, z(6), "deepslate_tiles")
    # 遮阳棚：主色和白色相间
    for x in range(x1, x2 + 1):
        c = color if (x - x1) % 2 == 0 else ("light_gray" if color == "white" else "white")
        w.set(x, Y + 4, z(4), f"{c}_wool")
    # 招牌：一整块深色木板，字钉在板上
    w.fill(x1, Y + 5, z(5), x2, Y + 6, z(5), "stripped_dark_oak_log[axis=x]")
    fz = round(side * 5 + 0.5 - side * 0.52, 2)
    yaw = 0 if side < 0 else 180
    w.text(cx + 0.5, Y + 5.6, fz, yaw, 3.2 if len(name) < 5 else 2.9, [(name, TEXT_COLOR[color], True)])
    w.text(cx + 0.5, Y + 5.15, fz, yaw, 1.15, [(sub, "#FFFFFF", False)])


def blade(w, x, side, name, color):
    """竖招牌：从店面伸到街上，两面有字，沿街走过来就能看见店名。"""
    z = side * 4
    w.fill(x, Y + 5, z, x, Y + 7, z, "stripped_dark_oak_log")
    w.set(x, Y + 8, z, "lantern")
    lines = [(c, TEXT_COLOR[color], True) for c in name]
    scale = 2.6
    bottom = Y + 5 + (3 - 0.25 * scale * len(name)) / 2
    w.text(round(x - 0.02, 2), round(bottom, 2), z + 0.5, 90, scale, lines)
    w.text(round(x + 1.02, 2), round(bottom, 2), z + 0.5, -90, scale, lines)


def lamp(w, x, z):
    w.set(x, Y, z, "stone_bricks")
    w.fill(x, Y + 1, z, x, Y + 3, z, "dark_oak_fence")
    w.set(x, Y + 4, z, "lantern")


def garden(w):
    rnd = random.Random(1222)
    flowers = ["pink_petals", "cornflower", "oxeye_daisy", "azure_bluet", "allium", "short_grass", "short_grass"]
    leaf = lambda i: "flowering_azalea_leaves[persistent=true]" if i % 4 == 0 else "azalea_leaves[persistent=true]"
    # 大道两边的花坛和灯：把人从路口带到公告栏、交易所门口
    for s, zs in ((-1, range(6, Z + 1)), (1, range(6, ZS + 1))):
        for x in (AX - 6, AX + 6):
            for d in zs:
                if (d - 6) % 5 == 0:
                    lamp(w, x, s * d)
                else:
                    w.set(x, Y + 1, s * d, leaf(d))
    # 店后面的草地：零散的花
    for s, end in ((-1, Z), (1, ZS)):
        for x in range(X1, X2 + 1):
            for d in range(13, end + 1):
                if abs(x - AX) > 6 and rnd.random() < 0.16:
                    w.set(x, Y + 1, s * d, rnd.choice(flowers))
    for x in (31, 37, 63):
        for s in (-1, 1):
            lamp(w, x, s * 5)


def signs(w):
    # 路口四角的指路牌：两面都有字，进来、出去都看得懂
    notice, trade = ("领地公告栏", "#FFD966", True), ("村民交易所", "#7FE0A0", True)
    for x, west in ((AX - 6, True), (AX + 6, False)):
        for z in (-5, 5):
            w.fill(x, Y + 1, z, x, Y + 2, z, "stripped_mangrove_log")
            w.fill(x, Y + 3, z - 1, x, Y + 4, z + 1, "stripped_dark_oak_log[axis=z]")
            w.set(x, Y + 5, z, "lantern")
            north = z < 0
            goal = notice if north else trade
            # 朝西的面给往东走的人看（北在左手），朝东的面给往西走的人看（北在右手）
            for yaw, px, left in ((90, x - 0.02, north), (-90, x + 1.02, not north)):
                ahead = "直走 回收站" if yaw == 90 else "直走 出口"
                t = ("← " + goal[0]) if left else (goal[0] + " →")
                w.text(round(px, 2), Y + 3.35, z + 0.5, yaw, 1.7, [(t, goal[1], True), (ahead, "#FFFFFF", False)])
    # 入口目录牌：立在西口牌坊外面（x 29），人还没进来就能看全
    for side, title, lines in ((-1, "左手边", ["总目录 · 工具与药水", "基础方块 · 建筑石材", "路口左转 → 领地公告栏"]),
                               (1, "右手边", ["农业种子 · 生物刷怪蛋", "染色方块 · 稀缺材料", "路口右转 → 村民交易所"])):
        w.fill(BOARD_X, Y + 1, side * 4, BOARD_X, Y + 4, side * 8, "stripped_dark_oak_log[axis=z]")
        w.fill(BOARD_X, Y + 5, side * 4, BOARD_X, Y + 5, side * 8, "deepslate_tile_slab[type=bottom]")
        for z in (side * 4, side * 8):
            w.fill(BOARD_X, Y + 1, z, BOARD_X, Y + 5, z, "stripped_mangrove_log")
            w.set(BOARD_X, Y + 6, z, "lantern")
        w.text(BOARD_X - 0.02, Y + 1.45, side * 6 + 0.5, 90, 1.75,
               [(title, "#FFD966", True)] + [(t, "#7FD4FF" if "→" in t else "#FFFFFF", False) for t in lines]
               + [("一直走到头：回收站", "#9BE34A", False)])


def gate(w, axis, at, c, half, title, sub, color, faces):
    """门楼：红柱灰瓦大匾，跨在路上。axis=路的走向，at=立在路的哪一格，c=路中线，half=柱子离中线几格。"""
    p = (lambda a, y, d=0: (a, y, at + d)) if axis == "z" else (lambda a, y, d=0: (at + d, y, a))
    log, up = ("x", ("south", "north")) if axis == "z" else ("z", ("east", "west"))
    for a in (c - half, c + half):
        w.set(*p(a, Y + 1), "chiseled_stone_bricks")
        w.fill(*p(a, Y + 2), *p(a, Y + 7), "stripped_mangrove_log")
    w.fill(*p(c - half + 1, Y + 5), *p(c + half - 1, Y + 7), f"stripped_dark_oak_log[axis={log}]")
    w.fill(*p(c - half - 1, Y + 8, -1), *p(c + half + 1, Y + 8, -1), f"deepslate_tile_stairs[facing={up[0]}]")
    w.fill(*p(c - half - 1, Y + 8, 1), *p(c + half + 1, Y + 8, 1), f"deepslate_tile_stairs[facing={up[1]}]")
    w.fill(*p(c - half - 1, Y + 8), *p(c + half + 1, Y + 9), "deepslate_tiles")
    for a in (c - half + 1, c + half - 1):
        w.set(*p(a, Y + 4), "lantern[hanging=true]")
    for yaw in faces:
        off = 1.02 if yaw in (0, -90) else -0.02
        pos = (c + 0.5, at + off) if axis == "z" else (at + off, c + 0.5)
        w.text(pos[0], Y + 6.05, pos[1], yaw, 5, [(title, color, True)])
        w.text(pos[0], Y + 5.3, pos[1], yaw, 1.8, [(sub, "#FFFFFF", False)])


# 交易所 8 个商人（原版村民，不动他们，只在身后红棚子上写卖什么）
MERCHANTS = ["海洋之心", "锻造模板", "经验修补", "效率·时运", "鞘翅", "稀有工具", "稀有唱片", "刷怪蛋"]


def landmarks(w):
    gate(w, "z", 24, AX, 6, "村民交易所", "拿东西跟村民换稀有货", "#7FE0A0", (180,))
    gate(w, "z", -16, AX, 6, "领地公告栏", "看店铺 · 传送 · 租牌子打广告", "#FFD966", (0,))
    gate(w, "x", 68, 0, 5, "回收站", "手里的东西卖成金币", "#9BE34A", (90,))
    # 交易所外面一圈柱子换成红柱，和店铺、公告栏统一
    for x in (34, 38, 42, 46, 54, 58, 62, 66):
        for z in (26, 36):
            w.fill(x, Y + 1, z, x, Y + 4, z, "stripped_mangrove_log")
    for i, name in enumerate(MERCHANTS):
        w.text(36.5 + 4 * i, Y + 4.2, 34.98, 180, 2.4, [(name, "#7FE0A0", True)])


def main(out):
    out = Path(out); out.mkdir(parents=True, exist_ok=True)
    w = World()
    head = [f"execute in {DIM} run forceload add {BOARD_X} {-Z} {X2} 37",
            f"execute in {DIM} run minecraft:kill @e[type=minecraft:text_display,tag={TAG}]",
            # 旧摊位后墙上的展示框
            f"execute in {DIM} run minecraft:kill @e[type=minecraft:glow_item_frame,x={X1},y=64,z={-Z},dx={X2 - X1},dy=5,dz={2 * Z}]"]
    for y in range(Y + 1, Y + 21, 10):
        w.fill(X1, y, -Z, X2, y + 9, ZS, "air")
    head.append(f"execute in {DIM} run minecraft:kill @e[type=minecraft:item,x={X1},y=60,z={-Z},dx={X2 - X1},dy=30,dz={Z + ZS}]")
    ground(w)
    for cx, side, name, sub, color, _, npc_id, wares in SHOPS:
        shop(w, cx, side, name, sub, color, wares)
        blade(w, cx - 2, side, SHORT[npc_id], color)
    garden(w)
    signs(w)
    landmarks(w)
    tail = [f"execute in {DIM} run minecraft:kill @e[type=minecraft:item,x={X1},y=60,z={-Z},dx={X2 - X1},dy=30,dz={Z + ZS}]",
            f"execute in {DIM} run forceload remove {BOARD_X} {-Z} {X2} 37"]
    cmds = head + w.cmds + w.after + tail
    (out / "build.txt").write_text("\n".join(cmds) + "\n", encoding="utf-8")
    (out / "remove.txt").write_text(f"execute in {DIM} run minecraft:kill @e[type=minecraft:text_display,tag={TAG}]\n", encoding="utf-8")
    npc = ["# 村民新位置（FancyNpcs，世界 zhucheng）：站在柜台后面，脸朝主街"]
    for cx, side, name, _, _, cmd, npc_id, _ in SHOPS:
        npc.append(f"{npc_id}: {{x: {cx + 0.5}, y: {Y + 1}.0, z: {side * 7 + 0.5}, yaw: {0 if side < 0 else 180}, command: \"/{cmd}\", shop: {name}}}")
    (out / "npcs.yml").write_text("\n".join(npc) + "\n", encoding="utf-8")
    print(f"{len(cmds)} 条命令，{len(w.after)} 块字")
    return w


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out")

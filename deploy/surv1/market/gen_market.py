#!/usr/bin/env python3
"""花园市集重建：一条主街、两排八间店、中间十字路口。

    python3 -I gen_market.py <输出目录>

产出 build.txt（一行一条控制台命令，按顺序执行）、remove.txt（只删招牌实体）、npcs.yml（村民新位置）。
范围 x 31~68、z -16~16、y 64~84；南北两条支路只换地面（y64，x 49~51）；
入口两块目录牌在 x 29、|z| 4~7、y 65~70。告示亭、交易所、回收站、西口牌坊都不碰。
"""
import json
import random
import sys
from pathlib import Path

DIM = "minecraft:zhucheng"
TAG = "sg_market"
X1, X2, Z = 31, 68, 16
BOARD_X = 29  # 入口目录牌，在西口牌坊外面
Y = 64  # 地面那层

# 店：中心 x、哪一边（-1 北 / 1 南）、名字、小字、主色、指令、NPC、柜台和背墙陈列
SHOPS = [
    (35, -1, "商店总目录", "不知道买什么，先看这里", "white", "sd", "sg_sd_daogou", ["bookshelf", "chiseled_bookshelf", "bookshelf"]),
    (43, -1, "工具与药水", "工具 · 鞘翅烟花 · 增益", "orange", "sd tools", "sg_sd_tools", ["smithing_table", "crafting_table", "blast_furnace"]),
    (35, 1, "农业种子", "种子 · 树苗 · 花", "lime", "sd farm", "sg_sd_farm", ["hay_block", "composter", "pumpkin"]),
    (43, 1, "生物刷怪蛋", "友好生物 · 生电用", "red", "sd mobs", "sg_sd_mobs", ["target", "bee_nest", "target"]),
    (57, -1, "基础方块", "泥土 · 玻璃 · 树叶", "brown", "sd blocks", "sg_sd_blocks", ["mossy_cobblestone", "glass", "clay"]),
    (65, -1, "建筑石材", "石砖 · 石英 · 装饰", "light_gray", "sd build", "sg_sd_build", ["quartz_block", "stone_bricks", "polished_diorite"]),
    (57, 1, "染色方块", "羊毛 · 混凝土 · 玻璃", "magenta", "sd color", "sg_sd_color", ["magenta_glazed_terracotta", "light_blue_concrete", "yellow_wool"]),
    (65, 1, "稀缺材料", "红石件 · 合成杂项", "light_blue", "sd material", "sg_sd_material", ["amethyst_block", "redstone_lamp", "prismarine_bricks"]),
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
    w.fill(X1, Y, -Z, X2, Y, Z, "grass_block")
    # 主街 7 格宽：中间三格沿用原来的木板路，两边石砖人行道
    for s in (-1, 1):
        w.fill(X1, Y, 2 * s, X2, Y, 3 * s, "stone_bricks")
        w.fill(X1, Y, s, X2, Y, s, "stripped_spruce_log[axis=x]")
        w.fill(X1, Y, 4 * s, X2, Y, 4 * s, "polished_andesite")
    w.fill(X1, Y, 0, X2, Y, 0, "spruce_planks")
    # 十字路口：7×7 石砖小广场，南北支路和主街同一种材料，一直接到告示亭和交易所
    w.fill(47, Y, -4, 53, Y, 4, "stone_bricks")
    w.fill(48, Y, -3, 52, Y, 3, "polished_andesite")
    w.fill(49, Y, -2, 51, Y, 2, "chiseled_stone_bricks")
    for z1, z2 in ((-16, -5), (5, 24)):
        w.fill(50, Y, z1, 50, Y, z2, "spruce_planks")
        w.fill(49, Y, z1, 49, Y, z2, "stripped_spruce_log[axis=z]")
        w.fill(51, Y, z1, 51, Y, z2, "stripped_spruce_log[axis=z]")


def shop(w, cx, side, name, sub, color, wares):
    """7 宽 6 深。side=-1 在路北、门朝南；柜台在 |z|=5，村民站 |z|=7。"""
    z = lambda d: side * d
    face, back = ("south", "north") if side < 0 else ("north", "south")
    x1, x2 = cx - 3, cx + 3
    w.fill(x1, Y, z(5), x2, Y, z(10), "spruce_planks")
    # 店门口一块主色地面，远远就能认出是哪家
    w.fill(cx - 1, Y, z(4), cx + 1, Y, z(4), f"{color}_concrete")
    # 四角柱子、后墙、半截侧墙
    for x in (x1, x2):
        for d in (5, 10):
            w.fill(x, Y + 1, z(d), x, Y + 4, z(d), "stripped_dark_oak_log")
        w.fill(x, Y + 1, z(6), x, Y + 1, z(9), "dark_oak_planks")
        w.fill(x, Y + 2, z(6), x, Y + 2, z(9), "dark_oak_fence")
    w.fill(x1 + 1, Y + 1, z(10), x2 - 1, Y + 4, z(10), "spruce_planks")
    w.fill(x1 + 1, Y + 2, z(10), x2 - 1, Y + 3, z(10), f"{color}_terracotta")
    # 货架：靠后墙摆这家卖的东西
    for i, x in enumerate((cx - 2, cx, cx + 2)):
        w.set(x, Y + 1, z(9), wares[i])
        w.set(x, Y + 2, z(9), "lantern")
    for x in (cx - 1, cx + 1):
        w.set(x, Y + 1, z(9), "barrel[facing=up]")
    # 柜台：两头开口能看进去，中间低柜台
    for x in range(cx - 2, cx + 3):
        w.set(x, Y + 1, z(5), f"{color}_glazed_terracotta" if x in (cx - 2, cx + 2) else f"spruce_slab[type=top]")
    # 屋顶
    w.fill(x1, Y + 5, z(6), x2, Y + 5, z(10), "dark_oak_planks")
    w.fill(x1 + 1, Y + 6, z(7), x2 - 1, Y + 6, z(9), "dark_oak_slab[type=bottom]")
    # 遮阳棚：主色和白色相间，伸出来一格
    for x in range(x1, x2 + 1):
        c = color if (x - x1) % 2 == 0 else ("light_gray" if color == "white" else "white")
        w.set(x, Y + 4, z(4), f"{c}_wool")
    # 招牌：棚子上面一整块深色木板，字钉在板上
    w.fill(x1, Y + 5, z(5), x2, Y + 6, z(5), "stripped_dark_oak_log[axis=x]")
    for x in (x1, x2):
        w.set(x, Y + 7, z(5), "lantern")
    fz = side * 5 + 0.5 - side * 0.52
    w.text(cx + 0.5, Y + 5.55, round(fz, 2), 0 if side < 0 else 180, 3.2, [(name, TEXT_COLOR[color], True)])
    w.text(cx + 0.5, Y + 5.15, round(fz, 2), 0 if side < 0 else 180, 1.3, [(sub, "#FFFFFF", False)])


def blade(w, x, side, name, color):
    """竖招牌：从店面伸到街上，两面有字，沿街走过来就能看见店名。"""
    z = side * 4
    w.fill(x, Y + 5, z, x, Y + 7, z, "stripped_dark_oak_log")
    w.set(x, Y + 8, z, "lantern")
    lines = [(c, TEXT_COLOR[color], True) for c in name]
    scale = 2.6
    bottom = Y + 5 + (3 - 0.25 * scale * len(name)) / 2
    w.text(x - 0.02, round(bottom, 2), z + 0.5, 90, scale, lines)
    w.text(x + 1.02, round(bottom, 2), z + 0.5, -90, scale, lines)


def lamp(w, x, z):
    w.set(x, Y, z, "stone_bricks")
    w.fill(x, Y + 1, z, x, Y + 3, z, "dark_oak_fence")
    w.set(x, Y + 4, z, "lantern")


def garden(w):
    rnd = random.Random(1222)
    flowers = ["pink_petals", "cornflower", "oxeye_daisy", "azure_bluet", "allium", "short_grass", "short_grass"]
    for s in (-1, 1):
        # 店后面一排矮树篱，把集市和外面的草地隔开；支路留口
        for x in range(X1, X2 + 1):
            if not 47 <= x <= 53:
                w.set(x, Y + 1, s * 12, "flowering_azalea_leaves[persistent=true]" if x % 5 == 0 else "azalea_leaves[persistent=true]")
        for x in range(X1, X2 + 1):
            for d in (11, 13, 14, 15):
                if not 48 <= x <= 52 and rnd.random() < 0.22:
                    w.set(x, Y + 1, s * d, rnd.choice(flowers))
        # 支路两边的灯
        for d in (7, 11, 15):
            for x in (48, 52):
                lamp(w, x, s * d)
        # 店和店之间的灯
        for x in (31, 39, 61):
            lamp(w, x, s * 5)


def signs(w):
    # 十字路口四角：指路柱
    arrows = [
        (47, -4, 135, [("← 告示亭", "#FFD966", True), ("直走 建材区 · 回收站", "#FFFFFF", False)]),
        (47, 4, 45, [("村民交易所 →", "#FFD966", True), ("直走 建材区 · 回收站", "#FFFFFF", False)]),
        (53, -4, -135, [("告示亭 →", "#FFD966", True), ("直走 生活区 · 出口", "#FFFFFF", False)]),
        (53, 4, -45, [("← 村民交易所", "#FFD966", True), ("直走 生活区 · 出口", "#FFFFFF", False)]),
    ]
    for x, z, _, lines in arrows:
        west = x == 47
        w.fill(x, Y + 1, z, x, Y + 2, z, "stripped_dark_oak_log")
        w.fill(x, Y + 3, z, x, Y + 4, z, "dark_oak_planks")
        w.set(x, Y + 5, z, "lantern")
        w.text(x - 0.02 if west else x + 1.02, Y + 3.3, z + 0.5, 90 if west else -90, 1.0, lines, background="-1728053248")
    # 入口目录牌：立在西口牌坊外面（x 29），人还没进来就能看全
    for side, title, lines in ((-1, "北侧（左手边）", ["商店总目录", "工具与药水", "→ 告示亭", "基础方块", "建筑石材"]),
                               (1, "南侧（右手边）", ["农业种子", "生物刷怪蛋", "→ 村民交易所", "染色方块", "稀缺材料"])):
        w.fill(BOARD_X, Y + 1, side * 4, BOARD_X, Y + 4, side * 7, "stripped_dark_oak_log")
        w.fill(BOARD_X, Y + 5, side * 4, BOARD_X, Y + 5, side * 7, "dark_oak_slab[type=bottom]")
        for z in (side * 4, side * 7):
            w.set(BOARD_X, Y + 6, z, "lantern")
            w.set(BOARD_X, Y + 5, z, "dark_oak_planks")
        w.text(BOARD_X - 0.02, Y + 1.25, side * 5.5 + 0.5, 90, 1.9,
               [(title, "#FFD966", True)] + [(t, "#7FD4FF" if t[0] == "→" else "#FFFFFF", False) for t in lines] + [("尽头 · 回收站", "#9BE34A", True)])


def main(out):
    out = Path(out); out.mkdir(parents=True, exist_ok=True)
    w = World()
    head = [f"execute in {DIM} run forceload add {BOARD_X} {-Z} {X2} 24",
            f"execute in {DIM} run kill @e[type=minecraft:text_display,tag={TAG}]"]
    for y in range(Y + 1, Y + 21, 10):
        w.fill(X1, y, -Z, X2, y + 9, Z, "air")
    head.append(f"execute in {DIM} run kill @e[type=minecraft:item,x={X1},y=60,z={-Z},dx={X2 - X1},dy=30,dz={2 * Z}]")
    ground(w)
    for cx, side, name, sub, color, _, npc_id, wares in SHOPS:
        shop(w, cx, side, name, sub, color, wares)
        blade(w, cx - 3, side, SHORT[npc_id], color)
    garden(w)
    signs(w)
    tail = [f"execute in {DIM} run kill @e[type=minecraft:item,x={X1},y=60,z={-Z},dx={X2 - X1},dy=30,dz={2 * Z}]",
            f"execute in {DIM} run forceload remove {BOARD_X} {-Z} {X2} 24"]
    cmds = head + w.cmds + w.after + tail
    (out / "build.txt").write_text("\n".join(cmds) + "\n", encoding="utf-8")
    (out / "remove.txt").write_text(f"execute in {DIM} run kill @e[type=minecraft:text_display,tag={TAG}]\n", encoding="utf-8")
    npc = ["# 村民新位置（FancyNpcs，世界 zhucheng）：站在柜台后面，脸朝主街"]
    for cx, side, name, _, _, cmd, npc_id, _ in SHOPS:
        npc.append(f"{npc_id}: {{x: {cx + 0.5}, y: {Y + 1}.0, z: {side * 7 + 0.5}, yaw: {0 if side < 0 else 180}, command: \"/{cmd}\", shop: {name}}}")
    (out / "npcs.yml").write_text("\n".join(npc) + "\n", encoding="utf-8")
    print(f"{len(cmds)} 条命令，{len(w.after)} 块字")
    return w


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out")

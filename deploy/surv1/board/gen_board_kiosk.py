#!/usr/bin/env python3
"""告示亭生成器（公告栏 SG-Board 用）。

用法：
  python3 -X utf8 -I gen_board_kiosk.py <输出目录> --x X --y Y --z Z --facing south [--world zhucheng] [--no-clear]

X Y Z：墙正中、墙脚下那块地面方块（人站在 Y+1）。
facing：牌子朝向，也就是玩家站在墙的哪一边看。

输出：
  告示亭命令.txt   控制台命令（forceload + fill/setblock），run_board_kiosk.py 逐行执行
  还原命令.txt     占地范围原样备份要靠 RC 先 clone 到别处，这里只给 forceload remove
  holo/*.yml       DecentHolograms：gaoshiting（招牌大字）、gaoshiting_help（怎么用）
  slots.yml        24 块牌子坐标，给 SG-Board
  预览.txt         正面和俯视的字符预览
  占地.txt         占地范围（世界坐标）

局部坐标：u = 玩家面对墙时向右，d = 从墙往玩家那边（墙面 d=0，牌子挂在 d=1），h = 离地高度（地面 h=0）。
"""
import argparse
import os

DIRS = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}

# 占地：u -10..10（21 宽），d -3..7（11 深），h 0..15
U0, U1, D0, D1, H1 = -10, 10, -3, 7, 15

SIGN_COLS = [-5, -3, -1, 1, 3, 5]      # 6 列，横向隔 1 格
SIGN_ROWS = [8, 6, 4, 2]               # 4 行，最上离地 8，最下离地 2


class Kiosk:
    def __init__(self, x, y, z, facing, world):
        self.x, self.y, self.z, self.world = x, y, z, world
        self.facing = facing
        fx, fz = DIRS[facing]
        self.F = (fx, fz)
        self.R = (fz, -fx)       # 玩家面朝 -F 时的右手方向
        self.back = OPP[facing]
        # 右手方向的名字（楼梯/原木朝向用）
        self.right = [k for k, v in DIRS.items() if v == self.R][0]
        self.left = OPP[self.right]
        self.cmds = []

    def w(self, u, d, h):
        return (self.x + u * self.R[0] + d * self.F[0], self.y + h, self.z + u * self.R[1] + d * self.F[1])

    def box(self, u0, d0, h0, u1, d1, h1):
        a, b = self.w(u0, d0, h0), self.w(u1, d1, h1)
        return a, b

    def fill(self, u0, d0, h0, u1, d1, h1, block, mode=""):
        a, b = self.box(u0, d0, h0, u1, d1, h1)
        self.cmds.append(f"execute in minecraft:{self.world} run fill {a[0]} {a[1]} {a[2]} {b[0]} {b[1]} {b[2]} {block}{(' ' + mode) if mode else ''}")

    def set(self, u, d, h, block):
        p = self.w(u, d, h)
        self.cmds.append(f"execute in minecraft:{self.world} run setblock {p[0]} {p[1]} {p[2]} {block}")

    def axis_u(self):
        return "x" if self.R[0] != 0 else "z"


def build(k: Kiosk, clear: bool):
    f, b = k.facing, k.back
    au = k.axis_u()
    a, c = k.box(U0, D0, -3, U1, D1, H1)
    k.cmds.append(f"execute in minecraft:{k.world} run forceload add {min(a[0], c[0])} {min(a[2], c[2])} {max(a[0], c[0])} {max(a[2], c[2])}")
    if clear:
        k.fill(U0, D0, 1, U1, D1, H1, "minecraft:air")
    # 地基：地下 3 层只补空洞，地面换石砖，墙前小广场安山岩
    k.fill(U0, D0, -3, U1, D1, -1, "minecraft:stone_bricks", "replace minecraft:air")
    k.fill(U0, D0, 0, U1, D1, 0, "minecraft:stone_bricks")
    k.fill(-7, 1, 0, 7, D1, 0, "minecraft:polished_andesite")
    k.fill(-2, 5, 0, 2, D1, 0, "minecraft:andesite")
    # 墙：正面深色橡木，背面云杉，13 宽（u -6..6）两侧各多 1 格收边
    k.fill(-7, -1, 1, 7, -1, 10, "minecraft:spruce_planks")
    k.fill(-7, 0, 1, 7, 0, 10, "minecraft:dark_oak_planks")
    k.fill(-7, 0, 1, 7, 0, 1, "minecraft:stone_bricks")
    # 牌子之间的小字行留深色（视觉分隔），h=1/3/5/7 用深色橡木木头横带
    for h in (1, 3, 5, 7, 9):
        if h == 1:
            continue
        k.fill(-6, 0, h, 6, 0, h, f"minecraft:stripped_dark_oak_log[axis={au}]")
    # 两端红柱 + 前檐红柱（去皮红树原木），錾制石砖柱脚
    for u in (-8, 8):
        for d in (0, 4):
            k.set(u, d, 1, "minecraft:chiseled_stone_bricks")
            k.fill(u, d, 2, u, d, 10, "minecraft:stripped_mangrove_log[axis=y]")
        k.fill(u, -1, 1, u, -1, 10, "minecraft:stripped_spruce_log[axis=y]")
    # 横梁
    k.fill(-8, 4, 10, 8, 4, 10, f"minecraft:stripped_dark_oak_log[axis={au}]")
    k.fill(-8, 0, 10, 8, 0, 10, f"minecraft:stripped_dark_oak_log[axis={au}]")
    for u in (-8, 8):
        k.fill(u, 1, 10, u, 3, 10, f"minecraft:stripped_dark_oak_log[axis={'z' if au == 'x' else 'x'}]")
    # 墙顶到屋脊之间封板
    k.fill(-9, -1, 11, 9, -1, 11, "minecraft:dark_oak_planks")
    k.fill(-9, 0, 11, 9, 0, 12, "minecraft:dark_oak_planks")
    k.fill(-9, 1, 11, 9, 1, 13, "minecraft:dark_oak_planks")
    # 屋顶：深板岩瓦，两坡，屋脊 d=1 h=14
    front = [(5, 10), (4, 11), (3, 12), (2, 13)]
    backs = [(-3, 10), (-2, 11), (-1, 12), (0, 13)]
    for d, h in front:
        k.fill(U0, d, h, U1, d, h, f"minecraft:deepslate_tile_stairs[facing={b}]")
    for d, h in backs:
        k.fill(U0, d, h, U1, d, h, f"minecraft:deepslate_tile_stairs[facing={f}]")
    k.fill(U0, 1, 14, U1, 1, 14, "minecraft:deepslate_tiles")
    # 前檐再伸出半格
    k.fill(U0, 6, 10, U1, 6, 10, f"minecraft:deepslate_tile_slab[type=bottom]")
    # 四角起翘
    for u in (U0, U1):
        k.set(u, 6, 11, f"minecraft:deepslate_tile_stairs[facing={f},half=top]")
        k.set(u, -3, 11, f"minecraft:deepslate_tile_stairs[facing={b},half=top]")
        # 屋脊两头鸱吻
        k.set(u, 1, 15, "minecraft:deepslate_tile_wall")
    # 招牌：前梁下，红底金边，u -4..4，h 9
    k.fill(-4, 4, 9, 4, 4, 9, "minecraft:gold_block")
    k.fill(-3, 4, 9, 3, 4, 9, "minecraft:red_concrete")
    # 灯笼 4 盏
    for u in (-7, -5, 5, 7):
        k.set(u, 4, 9, "minecraft:lantern[hanging=true]")
    # 两边花盆竹子
    for u in (-9, 9):
        for d in (1, 2):
            k.set(u, d, 1, "minecraft:potted_bamboo")
    # 前檐柱子两边各一块石凳（台阶）
    for u in (-6, 6):
        k.set(u, 6, 1, f"minecraft:spruce_stairs[facing={b}]")
    # 24 块空白牌子（SG-Board 也会自己补）
    slots = {}
    n = 0
    for h in SIGN_ROWS:
        for u in SIGN_COLS:
            n += 1
            p = k.w(u, 1, h)
            k.set(u, 1, h, f"minecraft:dark_oak_wall_sign[facing={f}]")
            slots[n] = f"{k.world},{p[0]},{p[1]},{p[2]},{f.upper()}"
    return slots


def holo(k: Kiosk):
    # 招牌大字：招牌前面半格
    px, py, pz = k.w(0, 4, 9)
    sx = px + 0.5 + 0.55 * k.F[0]
    sz = pz + 0.5 + 0.55 * k.F[1]
    big = {
        "name": "gaoshiting",
        "loc": f"{k.world}:{sx}:{py + 0.75}:{sz}",
        "lines": ["&6&l告 示 亭"],
        "range": 32,
    }
    hx, hy, hz = k.w(-9, 5, 1)
    help_ = {
        "name": "gaoshiting_help",
        "loc": f"{k.world}:{hx + 0.5}:{hy + 2.6}:{hz + 0.5}",
        "lines": [
            "&6&l告示亭怎么用",
            "&f右键牌子：&e站 3 秒传到店门口",
            "&f左键牌子：&e看店铺详情",
            "&f想打广告：&e到自己店门口输入 /ggl zu",
            "&71000 金币 / 14 天 · 每人一块",
            "&f全部店铺：&e/ggl",
        ],
        "range": 24,
    }
    return [big, help_]


def holo_yml(h):
    lines = "\n".join(f"  - content: '{s}'" for s in h["lines"])
    return (f"location: {h['loc']}\nenabled: true\ndisplay-range: {h['range']}\nupdate-range: {h['range']}\n"
            f"update-interval: 20\nfacing: 0.0\ndown-origin: false\npages:\n- lines:\n{lines}\n")


def preview(k: Kiosk):
    rows = []
    rows.append("正面（玩家视角，左 → 右，上 → 下；S=牌子 #=墙 |=红柱）")
    for h in range(15, 0, -1):
        line = ""
        for u in range(U0, U1 + 1):
            if h in SIGN_ROWS and u in SIGN_COLS:
                line += "S"
            elif abs(u) == 8 and h <= 10:
                line += "|"
            elif abs(u) <= 7 and h <= 10:
                line += "#"
            elif h == 9 and abs(u) <= 4:
                line += "="
            elif h >= 10:
                line += "^"
            else:
                line += " "
        rows.append(f"h{h:2d} {line}")
    rows.append("")
    rows.append("牌子编号：")
    n = 0
    for h in SIGN_ROWS:
        rows.append("  " + "  ".join(f"{n + i + 1:02d}" for i in range(6)))
        n += 6
    return "\n".join(rows) + "\n"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("out")
    ap.add_argument("--x", type=int, required=True)
    ap.add_argument("--y", type=int, required=True)
    ap.add_argument("--z", type=int, required=True)
    ap.add_argument("--facing", choices=list(DIRS), required=True)
    ap.add_argument("--world", default="zhucheng")
    ap.add_argument("--no-clear", action="store_true")
    a = ap.parse_args()
    k = Kiosk(a.x, a.y, a.z, a.facing, a.world)
    slots = build(k, not a.no_clear)
    os.makedirs(os.path.join(a.out, "holo"), exist_ok=True)
    with open(os.path.join(a.out, "告示亭命令.txt"), "w", encoding="utf-8") as fp:
        fp.write("\n".join(k.cmds) + "\n")
    with open(os.path.join(a.out, "slots.yml"), "w", encoding="utf-8") as fp:
        fp.write("# SG-Board 告示牌位置：编号: \"世界,x,y,z,朝向\"（gen_board_kiosk.py 生成）\n")
        for n, v in slots.items():
            fp.write(f"{n}: \"{v}\"\n")
    for h in holo(k):
        with open(os.path.join(a.out, "holo", h["name"] + ".yml"), "w", encoding="utf-8") as fp:
            fp.write(holo_yml(h))
    a0, a1 = k.box(U0, D0, -3, U1, D1, H1)
    with open(os.path.join(a.out, "占地.txt"), "w", encoding="utf-8") as fp:
        fp.write(f"世界 {a.world}\n"
                 f"x {min(a0[0], a1[0])}..{max(a0[0], a1[0])}  y {min(a0[1], a1[1])}..{max(a0[1], a1[1])}  z {min(a0[2], a1[2])}..{max(a0[2], a1[2])}\n"
                 f"牌子朝 {a.facing}，玩家站在墙的 {a.facing} 边\n"
                 f"备份：execute in minecraft:{a.world} run clone 这个范围 到 一块空地（RC 部署前做）\n")
    with open(os.path.join(a.out, "预览.txt"), "w", encoding="utf-8") as fp:
        fp.write(preview(k))
    print(f"{len(k.cmds)} 条命令，24 块牌子，输出在 {a.out}")


if __name__ == "__main__":
    main()

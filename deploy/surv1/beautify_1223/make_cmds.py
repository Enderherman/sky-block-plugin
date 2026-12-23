#!/usr/bin/env python3
"""把 gen_beautify.py 算出来的差异变成一个数据包：分批施工、分批还原，不卡在线玩家。

    python3 make_cmds.py <gen 的输出目录> <数据包目录> [每批最多改多少格，默认 1500]

控制台：
  function sg_meihua:build   开始施工    function sg_meihua:undo   原样还原
固体方块用 strict（不触发周围更新，不掉东西），水最后放、正常更新。每 2 tick 跑一批。
"""
import json
import shutil
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

src, dst = Path(sys.argv[1]), Path(sys.argv[2])
LIMIT = int(sys.argv[3]) if len(sys.argv) > 3 else 1500
d = np.load(src / "diff.npz", allow_pickle=False)
pal = d["pal"]
P = "execute in minecraft:overworld run "
FN = "function"
SAY = {"build": ("主城开始美化施工，大约 35 秒，山上的朋友先别乱动哦", "主城美化完工，欢迎上山逛逛"),
       "undo": ("主城开始还原，大约 35 秒", "主城还原完成")}


def boxes(cells):
    left = set(cells)
    for c in sorted(cells):
        if c not in left:
            continue
        y, z, x = c
        x1 = x
        while (y, z, x1 + 1) in left: x1 += 1
        z1 = z
        while all((y, z1 + 1, i) in left for i in range(x, x1 + 1)): z1 += 1
        y1 = y
        while all((y1 + 1, k, i) in left for k in range(z, z1 + 1) for i in range(x, x1 + 1)): y1 += 1
        for j in range(y, y1 + 1):
            for k in range(z, z1 + 1):
                for i in range(x, x1 + 1): left.discard((j, k, i))
        yield x, y, z, x1, y1, z1


def commands(col):
    by = defaultdict(list)
    for x, y, z, b in zip(d["x"].tolist(), d["y"].tolist(), d["z"].tolist(), d[col].tolist()):
        by[b].append((y, z, x))
    solid, water = [], []
    for b, cells in by.items():
        name = str(pal[b]); w = name.startswith("water")
        for x, y, z, x1, y1, z1 in boxes(cells):
            n = (x1 - x + 1) * (y1 - y + 1) * (z1 - z + 1)
            # 水：先放水源，再放下落水；从上往下
            c = f"setblock {x} {y} {z} minecraft:{name}" if n == 1 else f"fill {x} {y} {z} {x1} {y1} {z1} minecraft:{name}"
            if w: water.append(((name != "water", -y), n, P + c))
            else: solid.append(((x // 32, z // 32, y), n, P + c + " strict"))
    solid.sort(key=lambda t: t[0]); water.sort(key=lambda t: t[0])
    return solid + water


def pack(name, cmds):
    out = dst / "data/sg_meihua" / FN / name
    out.mkdir(parents=True)
    batches, cur, size = [], [], 0
    for _, n, c in cmds:
        if cur and (size + n > LIMIT or len(cur) >= 400):
            batches.append(cur); cur, size = [], 0
        cur.append(c); size += n
    batches.append(cur)
    for i, b in enumerate(batches):
        nxt = f"schedule function sg_meihua:{name}/{i + 1} 2t replace" if i + 1 < len(batches) else f"schedule function sg_meihua:{name}/end 40t replace"
        (out / f"{i}.mcfunction").write_text("\n".join(b + [nxt]) + "\n", encoding="utf-8")
    areas = [(x, z) for x in (-176, -48, 80) for z in (-176, -48, 80)]
    size = lambda a: a + (127 if a < 80 else 95)
    load = [P + f"forceload add {x} {z} {size(x)} {size(z)}" for x, z in areas]
    (out.parent / f"{name}.mcfunction").write_text("\n".join(load + [f"schedule function sg_meihua:{name}/0 100t replace", "say " + SAY[name][0]]) + "\n")
    (out / "end.mcfunction").write_text("\n".join([c.replace("add", "remove") for c in load] + ["say " + SAY[name][1]]) + "\n")
    print(name, "命令", len(cmds), "批", len(batches), "约", len(batches) * 2 / 20 + 7, "秒")


if dst.exists(): shutil.rmtree(dst)
dst.mkdir(parents=True)
(dst / "pack.mcmeta").write_text(json.dumps({"pack": {"description": "SG meihua", "min_format": 101, "max_format": 121}}))
pack("build", commands("new")); pack("undo", commands("old"))

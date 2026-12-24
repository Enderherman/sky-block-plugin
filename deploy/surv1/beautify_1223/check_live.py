#!/usr/bin/env python3
"""核对线上地图：check_live.py <region 目录> <diff.npz> old|new
old：施工前，要改的格子是不是还和取图时一样；new：施工后，是不是都变成了设计的样子。
草皮蔓延、竹子生长、耕地干湿、树叶距离这类自然变化不算。有别的差异时退出码 1。"""
import collections
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
import anvil

NAT = {"grass_block", "dirt", "bamboo", "farmland"}
d = np.load(sys.argv[2]); col = sys.argv[3]
w = anvil.World(); w.load(sorted(Path(sys.argv[1]).glob("r.*.mca")))
name = lambda s: str(s).partition("[")[0]
want = np.array([name(p) for p in d["pal"]])[d[col]]
have = np.array([name(p) for p in w.pal])[w.a[d["y"] - w.y0, d["z"] - w.z0, d["x"] - w.x0]]
bad = collections.Counter(); ex = {}
for i in np.nonzero(want != have)[0]:
    a, b = str(want[i]), str(have[i])
    if {a, b} <= NAT or {a, b} == {"air", "bamboo"}: continue
    bad[(a, b)] += 1; ex.setdefault((a, b), (int(d["x"][i]), int(d["y"][i]), int(d["z"][i])))
print("核对", len(want), "格，不一致", sum(bad.values()))
for k, n in bad.most_common(40): print(n, "应为", k[0], "实际", k[1], "例", ex[k])
sys.exit(bool(bad))

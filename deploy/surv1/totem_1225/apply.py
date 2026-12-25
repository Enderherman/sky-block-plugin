#!/usr/bin/env python3
"""给线上 SG-Abyss/config.yml 加 totem-limit。python -X utf8 -I apply.py <surv1 目录> <备份目录>"""
import shutil
import sys
from pathlib import Path

A = "# 塔里能用的指令（第一个词），其余拦下"
NEW = "# 每人每局最多用几个不死图腾，用完后手里有也不起作用（不会消耗）；0 = 塔里不能用\ntotem-limit: 5\n\n"

f = Path(sys.argv[1]) / "plugins/SG-Abyss/config.yml"
raw = f.read_bytes().decode("utf-8")
s = raw.replace("\r\n", "\n")
if "totem-limit:" in s:
    sys.exit("已经有了，没改")
if s.count(A) != 1:
    sys.exit("没找到要插入的位置，没改")
bak = Path(sys.argv[2])
bak.mkdir(parents=True, exist_ok=True)
shutil.copy2(f, bak / "SG-Abyss_config.yml")
s = s.replace(A, NEW + A)
f.write_bytes((s.replace("\n", "\r\n") if "\r\n" in raw else s).encode("utf-8"))
print("写好了")
